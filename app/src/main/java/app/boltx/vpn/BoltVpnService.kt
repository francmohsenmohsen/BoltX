package app.boltx.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.boltx.BuildConfig
import app.boltx.MainActivity
import app.boltx.R
import app.boltx.data.ConnState
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The real tunnel: Android VpnService (TUN) -> hev-socks5-tunnel -> Xray's local SOCKS5 port. Xray is the router
 * in front of every core: it carries Xray links itself, WARP-over-WireGuard as an outbound, and forwards to the
 * SOCKS port of cores that run as their own process (WARP-over-MASQUE via usque, Lantern).
 * BoltX's own app (and so its child processes) is excluded from the VPN, so the cores reach the internet directly.
 */
class BoltVpnService : VpnService() {
    companion object {
        const val ACTION_CONNECT = "app.boltx.action.CONNECT"
        const val ACTION_STOP = "app.boltx.action.STOP"
        const val EXTRA_PLAN = "plan"
        private const val CHANNEL = "vpn"
        private const val NOTE_ID = 7
        private const val TAG = "BoltX"
        /** WARP WireGuard: each endpoint 10–15 s, all of them within 60 s. */
        const val WARP_TRY_MIN_MS = 10_000
        const val WARP_TRY_MAX_MS = 15_000
        const val WARP_TOTAL_MS = 60_000

        fun start(ctx: Context, planJson: String) {
            val i = Intent(ctx, BoltVpnService::class.java).setAction(ACTION_CONNECT).putExtra(EXTRA_PLAN, planJson)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, BoltVpnService::class.java).setAction(ACTION_STOP))
        }

        fun xrayLogFile(ctx: Context) = File(File(ctx.filesDir, "xray"), "error.log")
    }

    @Volatile private var running = false
    @Volatile private var generation = 0
    private var worker: Thread? = null
    private var controller: CoreController? = null
    private var tun: ParcelFileDescriptor? = null
    private var hevStarted = false
    private val procs = mutableListOf<NativeProc>()
    private val lock = Any()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown(null)
            return START_NOT_STICKY
        }
        val plan = intent?.getStringExtra(EXTRA_PLAN) ?: run { stopSelf(); return START_NOT_STICKY }
        goForeground(getString(R.string.vpn_connecting))
        shutdownEngines()
        val gen = ++generation
        running = true
        worker = Thread({ runPlan(JSONObject(plan), gen) }, "boltx-vpn").also { it.start() }
        return START_NOT_STICKY
    }

    override fun onRevoke() = shutdown(null)

    override fun onDestroy() {
        shutdownEngines()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- plan

    private data class Win(val core: String, val via: String? = null, val route: String? = null)

    private class Ctx(
        val plan: JSONObject,
        val gen: Int,
        val timeoutMs: Int,
        val tuning: XrayTuning,
        val net: String,
        val upstreamPort: Int,
        val lanternPort: Int,
    ) {
        /** Hard end of the current core's attempt (every wait inside a core checks it). */
        @Volatile var stepDeadline: Long = Long.MAX_VALUE
        /** Delay of the last successful traffic check (shown as the ping right after connecting). */
        @Volatile var lastProbeMs: Int? = null
        /** Number of the current core attempt; a timed-out attempt's thread sees another number and stops. */
        @Volatile var stepSeq: Int = 0
        val wj: JSONObject = plan.optJSONObject("warp") ?: JSONObject()
        val lj: JSONObject = plan.optJSONObject("lantern") ?: JSONObject()
        fun w(k: String, d: String = "") = wj.optString(k, d)
    }

    private fun detail(s: String?) = VpnBus.set { it.copy(detail = s) }

    private fun runPlan(plan: JSONObject, gen: Int) {
        val started = System.currentTimeMillis()
        val xj = plan.optJSONObject("xray") ?: JSONObject()
        val logFile = xrayLogFile(this).also { it.parentFile?.mkdirs(); runCatching { it.writeText("") } }
        val tuning = XrayTuning.from({ xj.optString(it) }, plan.optBoolean("bypassIran", true), logFile.absolutePath)
            .copy(pinCert = XrayCert::sha256)
        val upstream = if (tuning.socksPort == 10809) 10819 else 10809
        val lanternPort = if (tuning.socksPort == 10810) 10820 else 10810
        val net = NetKey.current(this)
        val c = Ctx(plan, gen, plan.optInt("timeout", 12).coerceIn(4, 120) * 1000, tuning, net, upstream, lanternPort)
        val steps = (0 until plan.getJSONArray("steps").length()).map { plan.getJSONArray("steps").getJSONObject(it) }.toMutableList()
        // Smart auto: the core that won on this network last time goes first.
        if (plan.optString("launched") == "auto" && plan.optBoolean("smart")) {
            getSharedPreferences("smart", MODE_PRIVATE).getString(net, null)?.let { winner ->
                steps.indexOfFirst { it.getString("core") == winner }.takeIf { it > 0 }?.let { steps.add(0, steps.removeAt(it)) }
            }
        }
        VpnBus.log("vpn", "connect: ${steps.joinToString(" → ") { it.getString("core") }} on ${NetKey.label(net)}")
        VpnBus.set { VpnBus.Status(ConnState.Connecting, coreId = steps.firstOrNull()?.getString("core"), socksPort = tuning.socksPort) }
        try {
            prepareXrayEnv()
            VpnBus.log("vpn", "xray: SOCKS 127.0.0.1:${tuning.socksPort}, DNS remote ${tuning.dnsRemote} / direct ${tuning.dnsDirect}, " +
                "Iran direct ${tuning.bypassIran}, fragment ${tuning.fragment}, mux ${tuning.mux}; upstream ports $upstream (WARP) $lanternPort (Lantern)")
            // The TUN comes up first (key icon at once); BoltX's own uid is excluded, so the cores dial out directly
            // and the TUN only carries other apps' traffic into Xray's SOCKS port.
            // Foxx (Mozilla's MASQUE proxies) runs best with a 1280 TUN; the default 1500 is lowered for it, a value the user set stays.
            val tunMtu = xj.optString("tunMtu").toIntOrNull()?.coerceIn(1280, 9000) ?: 1500
            establishTunnel(if (tunMtu == 1500 && steps.all { it.getString("core") == "mozilla" }) 1280 else tunMtu, tuning.socksPort)
            var won: Win? = null
            var lastError = "no core connected"
            for (step in steps) {
                if (!alive(gen)) return
                val core = step.getString("core")
                VpnBus.set { it.copy(coreId = core, via = null) }
                val budget = stepBudgetMs(core, c)
                c.stepDeadline = System.currentTimeMillis() + budget
                val seq = ++c.stepSeq
                VpnBus.log("vpn", "trying $core (up to ${budget / 1000} s)")
                VpnBus.log(core, "connecting (only $core; up to ${budget / 1000} s)")
                val fut = stepPool.submit(java.util.concurrent.Callable<Win?> {
                    stepOfThread.set(seq)
                    when (core) {
                        "xray" -> connectXray(c, step)
                        "warp" -> connectWarp(c)
                        "lantern" -> connectLantern(c)
                        "geph" -> connectGeph(c)
                        "mozilla" -> connectFoxx(c)
                        else -> throw IllegalStateException("$core not attached")
                    }
                })
                // Watchdog: a core that neither connects nor fails in its budget is stopped, never left «connecting».
                val r = runCatching { fut.get(budget + 15_000L, TimeUnit.MILLISECONDS) }.recoverCatching { e ->
                    when (e) {
                        is java.util.concurrent.TimeoutException -> { fut.cancel(true); throw IllegalStateException("$core: no connection within ${budget / 1000} s") }
                        is java.util.concurrent.ExecutionException -> throw (e.cause ?: e)
                        else -> throw e
                    }
                }
                c.stepDeadline = Long.MAX_VALUE
                r.exceptionOrNull()?.let { lastError = it.message ?: it.javaClass.simpleName; VpnBus.log(core, "failed: $lastError") }
                won = r.getOrNull()
                if (won != null) break
                if (r.isSuccess) { lastError = "$core: no traffic within ${budget / 1000} s"; VpnBus.log(core, "failed: $lastError") }
                stopAll()
            }
            if (!alive(gen)) return
            val w = won ?: run { VpnBus.log("vpn", "no core connected: $lastError"); shutdown(lastError); return }
            if (plan.optString("launched") == "auto") getSharedPreferences("smart", MODE_PRIVATE).edit().putString(net, w.core).apply()
            val ms = System.currentTimeMillis() - started
            VpnBus.log("vpn", "connected with ${w.core}${w.via?.let { " via $it" } ?: ""}${w.route?.let { " · $it" } ?: ""} in $ms ms")
            VpnBus.set { it.copy(state = ConnState.Connected, coreId = w.core, via = w.via, error = null, detail = null, route = w.route, connectMs = ms,
                ping = c.lastProbeMs, connectedAt = System.currentTimeMillis(), rxBytes = 0, txBytes = 0) }
            goForeground(getString(R.string.vpn_connected, w.core.replaceFirstChar { ch -> ch.uppercase() }))
            monitor(gen, tuning.socksPort)
        } catch (t: Throwable) {
            Log.e(TAG, "connect failed", t)
            VpnBus.log("vpn", "error: ${t.message}")
            if (alive(gen)) shutdown(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun alive(gen: Int) = running && gen == generation

    /** Still this connection and still inside the current core's budget. */
    private fun live(c: Ctx) = alive(c.gen) && System.currentTimeMillis() < c.stepDeadline &&
        (stepOfThread.get() ?: c.stepSeq) == c.stepSeq

    private val stepOfThread = ThreadLocal<Int?>()

    private val stepPool = Executors.newCachedThreadPool()

    /** How long one core may take before it is reported as failed (WARP: 60 s of endpoints plus account setup). */
    private fun stepBudgetMs(core: String, c: Ctx): Long = when (core) {
        "xray" -> c.timeoutMs * 2L + 20_000
        "warp" -> 90_000
        "lantern" -> maxOf(c.timeoutMs, 180_000) + c.timeoutMs + 10_000L
        "mozilla" -> 90_000L + maxOf(c.timeoutMs, 60_000) + c.timeoutMs + 10_000L
        "geph" -> if (Geph(this).secret.isBlank()) 11 * 60_000L else maxOf(c.timeoutMs, 120_000) + c.timeoutMs + 20_000L
        else -> 60_000
    }

    // ---------------------------------------------------------------- Xray links

    private fun connectXray(c: Ctx, step: JSONObject): Win? {
        val link = step.getString("link")
        detail("Xray")
        if (tryXray(XrayConfig.forLink(link, c.tuning), c.timeoutMs, c)) return Win("xray")
        if (!step.optBoolean("fallback") || !live(c)) return null
        if (app.boltx.data.XrayLinkParser.isJson(link)) { VpnBus.log("xray", "full JSON config: no WARP retry (it has its own outbounds)"); return null }
        VpnBus.log("xray", "direct timed out; retrying through WARP")
        VpnBus.set { it.copy(via = "warp") }
        val dialer = if (c.w("method", "wireguard") == "wireguard") {
            Dialer.Wg(wgProfile(c).copy(endpoint = c.w("endpoint").takeIf { c.w("endpointMode") == "manual" && it.isNotBlank() } ?: "engage.cloudflareclient.com:2408"))
        } else {
            masqueUp(c) ?: return null
            Dialer.Socks(c.upstreamPort)
        }
        return if (tryXray(XrayConfig.forLink(link, c.tuning, dialer), c.timeoutMs + 6000, c)) Win("xray", via = "warp") else null
    }

    // ---------------------------------------------------------------- WARP

    private fun routesToTry(c: Ctx, method: String, fresh: () -> List<WarpRoute>): Sequence<WarpRoute> = sequence {
        val learned = if (c.w("learn", "true") == "true")
            LearnedRoutes(this@BoltVpnService).get("warp", c.net).mapNotNull { WarpRoute.decode(it) }.filter { it.method == method }
        else emptyList()
        val manual = c.w("endpointMode") == "manual"
        if (!manual) yieldAll(learned)
        val seen = learned.map { it.encode() }.toMutableSet()
        for (r in fresh()) if (manual || seen.add(r.encode())) yield(r)
    }

    private fun snis(c: Ctx) = c.w("sni").lines().map { it.trim() }.filter { it.isNotEmpty() }
        .ifEmpty { listOf("chatgpt.com", "www.chess.com", "auth.vercel.com", "hcaptcha.com") }

    private fun manualRoutes(c: Ctx, method: String): List<WarpRoute> {
        val (h, p) = WarpRoute.splitHostPort(c.w("endpoint")) ?: throw IllegalStateException("WARP: manual endpoint must be ip:port")
        return if (method == "wireguard") listOf(WarpRoute(method, h, p)) else snis(c).map { WarpRoute(method, h, p, it) }
    }

    private fun scanLevel(c: Ctx) = Scanner.masqueIntensity(c.w("scan", "turbo"))

    private fun want(c: Ctx) = when (scanLevel(c)) { "fast" -> 3; "deep" -> 8; else -> 5 }

    private fun connectWarp(c: Ctx): Win? {
        val method = c.w("method", "wireguard")
        if (method == "wireguard") return connectWarpWg(c)
        val route = masqueUp(c) ?: return null
        detail("Xray → MASQUE")
        return if (tryXray(XrayConfig.forSocksUpstream(c.upstreamPort, c.tuning), c.timeoutMs, c)) Win("warp", route = route.label()) else null
    }

    /** Brings up usque on the upstream port with the first route that carries traffic; null if none did. */
    private fun masqueUp(c: Ctx): WarpRoute? {
        val method = c.w("method", "wireguard").let { if (it == "wireguard") "masque_h2" else it }
        val masque = Masque(this)
        detail(getString(R.string.warp_registering))
        masque.ensureAccount(c.w("license")) { VpnBus.log("warp", "account: $it") }
        val o = MasqueOptions(
            mtu = c.w("mtuMasque").toIntOrNull()?.coerceIn(1200, 1500) ?: 1280,
            keepaliveSec = c.w("keepalive").toIntOrNull()?.coerceIn(5, 300) ?: 25,
            dns = c.w("dns", "1.1.1.1,1.0.0.1").split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("1.1.1.1") },
            tunnelV6 = c.w("tunnelV6") == "true",
            fragment = c.w("fragment") == "true",
            fragLen = c.w("fragLen", "8-64").ifBlank { "8-64" },
            fragInterval = c.w("fragInt", "5-20").ifBlank { "5-20" },
            quicNoise = c.w("quicNoise", "2").toIntOrNull()?.coerceIn(0, 10) ?: 2,
        )
        val ipv = c.w("ipVersion", "v4")
        val fresh: () -> List<WarpRoute> = {
            when {
                c.w("endpointMode") == "manual" -> manualRoutes(c, method)
                method == "masque_h3" -> Scanner.h3Candidates(scanLevel(c), ipv).map { (h, p) -> WarpRoute(method, h, p, snis(c).first()) }
                else -> scanH2(c, masque, ipv)
            }
        }
        val learnedRoutes = LearnedRoutes(this)
        val perTry = if (method == "masque_h3") minOf(c.timeoutMs, 9000) else maxOf(c.timeoutMs, 10000)
        for (route in routesToTry(c, method, fresh)) {
            if (!live(c)) return null
            detail(route.label())
            VpnBus.log("warp", "trying ${route.label()}")
            stopProcs()
            val proc = masque.start(route, o, c.upstreamPort) {}
            synchronized(lock) { procs += proc }
            if (waitSocks(c, c.upstreamPort, perTry, "warp") { !proc.alive }) {
                if (c.w("learn", "true") == "true") learnedRoutes.remember("warp", c.net, route.encode())
                VpnBus.log("warp", "carried traffic: ${route.label()}")
                return route
            }
            VpnBus.log("warp", "no traffic through ${route.label()}: ${proc.lastLine}")
            if (c.w("learn", "true") == "true") learnedRoutes.forget("warp", c.net, route.encode())
            proc.stop()
        }
        return null
    }

    private fun scanH2(c: Ctx, masque: Masque, ipv: String): List<WarpRoute> {
        var mismatch = 0
        fun run(): List<Scanner.Hit> = Scanner.scanH2(
            Scanner.h2Candidates(scanLevel(c), ipv), snis(c), masque.pinnedKey(), want(c),
            alive = { live(c) },
            onProgress = { sni -> detail(getString(R.string.warp_scanning, sni)); VpnBus.log("warp", "scanning HTTP/2 endpoints with SNI $sni") },
            keyMismatch = { mismatch++ },
        )
        var hits = run()
        if (hits.isEmpty() && mismatch > 0 && live(c)) {
            VpnBus.log("warp", "$mismatch endpoints showed another key; re-enrolling to refresh it")
            masque.reenroll()
            hits = run()
        }
        VpnBus.log("warp", "scan found ${hits.size}: ${hits.joinToString { "${it.host}:${it.port} ${it.ms}ms" }}")
        return hits.map { WarpRoute("masque_h2", it.host, it.port, it.sni) }
    }

    /**
     * WARP over WireGuard (with «مبهم‌سازی» junk packets unless switched off). Each endpoint gets a real-traffic check
     * of at most 10–15 s; one that passes no data is dropped and the next is tried: first the route remembered for
     * this network («نزدیک‌ترین»), then a scan of Cloudflare's WARP ranges. After 60 s in total WARP fails with a
     * clear error (logged in the WARP tab); it never waits forever and never hands over to another core.
     */
    private fun connectWarpWg(c: Ctx): Win? {
        val base = wgProfile(c)
        val chain = if (c.w("chain") == "xray") c.wj.optString("chainLink").ifBlank { throw IllegalStateException("WARP chain: add an Xray config first") } else null
        val learnOn = c.w("learn", "true") == "true"
        val learnedRoutes = LearnedRoutes(this)
        val perTry = c.timeoutMs.coerceIn(WARP_TRY_MIN_MS, WARP_TRY_MAX_MS)
        val race = EndpointRace<WarpRoute>(perTry, WARP_TOTAL_MS)
        val started = System.currentTimeMillis()
        val mode = WarpScanMode.of(c.w("scan", "turbo"))
        val ipv = c.w("ipVersion", "v4")
        VpnBus.log("warp", "WireGuard: obfuscation ${base.obfs}, MTU ${base.mtu}, scan ${mode.id}, address $ipv, ${perTry / 1000} s per endpoint, ${WARP_TOTAL_MS / 1000} s in all")
        val tried = mutableListOf<String>()
        val candidates: Sequence<WarpRoute> = sequence {
            if (c.w("endpointMode") == "manual") { yieldAll(manualRoutes(c, "wireguard")); return@sequence }
            val learned = if (learnOn) learnedRoutes.get("warp", c.net).mapNotNull { WarpRoute.decode(it) }.filter { it.method == "wireguard" } else emptyList()
            yieldAll(learned.take(2))
            // Scan: real data probes in parallel; leaves time for connecting the best ones.
            val until = started + WARP_TOTAL_MS - perTry
            val seen = learned.take(2).map { it.encode() }.toSet()
            yieldAll(scanWg(c, base, chain, mode, ipv, until).filter { it.encode() !in seen })
        }
        val out = race.run(candidates, keepGoing = { live(c) }) { route, budget ->
            tried += route.label()
            detail(route.label())
            VpnBus.log("warp", "trying ${route.label()} (${budget / 1000} s)")
            val ok = tryXray(XrayConfig.forWarp(base.copy(endpoint = route.hostPort), c.tuning, chain), budget, c)
            if (ok) { if (learnOn) learnedRoutes.remember("warp", c.net, route.encode()) }
            else { VpnBus.log("warp", "no data through ${route.label()} within ${budget / 1000} s; next endpoint"); if (learnOn) learnedRoutes.forget("warp", c.net, route.encode()) }
            ok
        }
        out.winner?.let { return Win("warp", via = if (chain != null) "xray" else null, route = it.label()) }
        if (!live(c)) return null
        val secs = (System.currentTimeMillis() - started) / 1000
        throw IllegalStateException("WARP: no endpoint passed data in $secs s (${tried.size} tried${if (tried.isNotEmpty()) ": " + tried.take(4).joinToString() else ""})")
    }

    /**
     * Real-data scan of WARP WireGuard endpoints: each candidate runs in its own Xray instance
     * (Libv2ray.measureOutboundDelay through a WireGuard outbound to it, same obfuscation), several at once.
     * Ends when the mode has enough endpoints or at [untilMs]; returns endpoints best first.
     */
    private fun scanWg(c: Ctx, base: WarpProfile, chain: String?, mode: WarpScanMode, ipv: String, untilMs: Long): List<WarpRoute> {
        val cands = Scanner.wgCandidates(mode.id, ipv).map { (h, p) -> WarpRoute("wireguard", h, p) }
        if (cands.isEmpty()) return emptyList()
        detail(getString(R.string.warp_scanning, "WireGuard"))
        VpnBus.log("warp", "scanning ${cands.size} WireGuard endpoints (${mode.id}, ${mode.parallel} at a time, real data test)")
        val pool = Executors.newFixedThreadPool(mode.parallel)
        val ecs = java.util.concurrent.ExecutorCompletionService<Pair<WarpRoute, Long>?>(pool)
        fun probe(r: WarpRoute): Pair<WarpRoute, Long>? {
            val cfg = XrayConfig.forWarpPing(base.copy(endpoint = r.hostPort), c.tuning, chain)
            var best = Long.MAX_VALUE
            repeat(mode.passes) {
                val ms = runCatching { Libv2ray.measureOutboundDelay(cfg, XrayConfig.TEST_URL) }.getOrDefault(-1L)
                if (ms <= 0) return null
                best = minOf(best, ms)
            }
            return r to best
        }
        val hits = mutableListOf<Pair<WarpRoute, Long>>()
        var next = 0; var inFlight = 0; var finished = 0
        try {
            while (next < cands.size && inFlight < mode.parallel) { val r = cands[next++]; ecs.submit { probe(r) }; inFlight++ }
            while (inFlight > 0 && live(c) && !mode.done(hits.size, finished, cands.size)) {
                val left = untilMs - System.currentTimeMillis()
                if (left <= 0) break
                val f = ecs.poll(minOf(left, 1000L), TimeUnit.MILLISECONDS) ?: continue
                inFlight--; finished++
                runCatching { f.get() }.getOrNull()?.let { h -> hits += h; VpnBus.log("warp", "scan: ${h.first.label()} passed data in ${h.second} ms") }
                if (next < cands.size && !mode.done(hits.size, finished, cands.size)) { val r = cands[next++]; ecs.submit { probe(r) }; inFlight++ }
            }
        } finally {
            pool.shutdownNow()
        }
        VpnBus.log("warp", "scan: ${hits.size} of $finished tested endpoints passed data")
        return mode.rank(hits)
    }

    private fun wgProfile(c: Ctx): WarpProfile {
        val prefs = getSharedPreferences("warp", MODE_PRIVATE)
        var base = prefs.getString("profile", null)?.let { Warp.fromJson(it) }?.takeIf { it.token.isNotBlank() }
        if (base == null) {
            detail(getString(R.string.warp_registering))
            base = Warp.register().also { prefs.edit().putString("profile", Warp.toJson(it)).putString("license", "").apply() }
        }
        val license = c.w("license").trim()
        if (license.isNotBlank() && license != prefs.getString("license", "")) {
            Warp.applyLicense(base.id, base.token, license)
            prefs.edit().putString("license", license).apply()
            VpnBus.log("warp", "WARP+ key bound to the WireGuard device")
        }
        return base.copy(
            mtu = c.w("mtu").toIntOrNull()?.coerceIn(1200, 1500) ?: 1420,
            obfs = c.w("obfs", "engine").ifBlank { "engine" },
            ipv6 = c.w("tunnelV6") == "true",
            keepAlive = c.w("keepalive").toIntOrNull()?.coerceIn(5, 300) ?: 25,
        )
    }

    // ---------------------------------------------------------------- Lantern

    private fun connectLantern(c: Ctx): Win? {
        val lantern = Lantern(this)
        if (!lantern.available) throw IllegalStateException("Lantern engine missing from this build")
        val o = LanternOptions(
            location = c.lj.optString("location"),
            smartRouting = c.lj.optString("smartRouting") == "true",
            adBlock = c.lj.optString("adBlock") == "true",
            telemetry = c.lj.optString("telemetry") == "true",
        )
        detail("Lantern")
        var failed: String? = null
        val proc = lantern.start(c.lanternPort, o) { ev, j ->
            when (ev) {
                "status" -> detail("Lantern · " + j.optString("msg"))
                "error" -> failed = j.optString("msg")
            }
        }
        synchronized(lock) { procs += proc }
        // First start fetches Lantern's config (through its own fronting); give it longer than one attempt.
        // First start signs up and fetches Lantern's config through its own fronting; Zhian allows 180 s.
        val ok = waitSocks(c, c.lanternPort, maxOf(c.timeoutMs, 180000), "lantern") { !proc.alive || failed != null }
        if (!ok) {
            failed?.let { throw IllegalStateException("Lantern: $it") }
            if (!proc.alive) throw IllegalStateException("Lantern exited: ${proc.lastLine}")
            return null
        }
        detail("Xray → Lantern")
        return if (tryXray(XrayConfig.forSocksUpstream(c.lanternPort, c.tuning), c.timeoutMs, c)) Win("lantern") else null
    }

    // ---------------------------------------------------------------- Geph

    private fun connectGeph(c: Ctx): Win? {
        val geph = Geph(this)
        if (!geph.available) throw IllegalStateException("Geph engine missing from this build")
        val gj = c.plan.optJSONObject("geph") ?: JSONObject()
        val port = if (c.tuning.socksPort == 10830) 10840 else 10830
        val control = port + 1
        // First use: Geph's own free sign-up, then the free exit list for the settings sheet.
        geph.ensureAccount(control) { detail(it) }
        if (!geph.hasExits) runCatching { geph.refreshExits(control) { detail(it) } }
            .onFailure { VpnBus.log("geph", "exit list: ${it.message}") }
        if (!live(c)) return null
        val exit = gj.optString("exit")
        detail("Geph" + if (exit.isNotBlank()) " · $exit" else "")
        val proc = geph.start(port, control, exit) {}
        synchronized(lock) { procs += proc }
        // Geph picks a bridge and builds its session through the broker's fronting; give it as long as Lantern.
        val ok = waitSocks(c, port, maxOf(c.timeoutMs, 120000), "geph") { !proc.alive }
        if (!ok) {
            if (!proc.alive) throw IllegalStateException("Geph exited: ${proc.lastLine}")
            return null
        }
        detail("Xray → Geph")
        return if (tryXray(XrayConfig.forSocksUpstream(port, c.tuning), c.timeoutMs, c)) Win("geph") else null
    }

    // ---------------------------------------------------------------- Foxx (Arman VPN core)

    private fun connectFoxx(c: Ctx): Win? {
        if (!Foxx.available(this)) throw IllegalStateException("Foxx engine missing from this build")
        if (!Foxx.hasAccount(this)) throw IllegalStateException("Foxx: add your Firefox account in Foxx settings first")
        val fj = c.plan.optJSONObject("foxx") ?: JSONObject()
        val viaWarp = fj.optString("warpMode") == "true"
        Foxx.stop()
        var upstream = ""
        if (viaWarp) {
            // WARP mode: Mozilla's sign-in, API and proxy connections go through BoltX's WARP (its own sheet's settings).
            VpnBus.set { it.copy(via = "warp") }
            masqueUp(c) ?: throw IllegalStateException("Foxx: WARP did not connect")
            upstream = "127.0.0.1:${c.upstreamPort}"
        }
        detail("Foxx")
        val proc = Foxx.ensure(this, true, upstream)
        synchronized(lock) { procs += proc }
        val ok = waitSocks(c, Foxx.SOCKS_PORT, maxOf(c.timeoutMs, 60000), "foxx") {
            !proc.alive || Foxx.lastError(this).let { it == "no_usable_account" || it == "reauth_required" || it == "quota_exhausted" }
        }
        if (!ok) {
            val e = Foxx.lastError(this)
            if (e.isNotBlank()) throw IllegalStateException("Foxx: $e")
            if (!proc.alive) throw IllegalStateException("Foxx exited: ${Foxx.error.ifBlank { proc.lastLine }}")
            return null
        }
        detail("Xray → Foxx")
        return if (tryXray(XrayConfig.forSocksUpstream(Foxx.SOCKS_PORT, c.tuning), c.timeoutMs, c)) Win("mozilla", via = if (viaWarp) "warp" else null) else null
    }

    // ---------------------------------------------------------------- engine helpers

    private fun prepareXrayEnv() {
        val dir = File(filesDir, "xray").apply { mkdirs() }
        val marker = File(dir, "version")
        val stamp = BuildConfig.VERSION_CODE.toString()
        val fresh = marker.exists() && marker.readText() == stamp
        for (name in listOf("geoip.dat", "geosite.dat")) {
            val f = File(dir, name)
            if (!fresh || !f.exists()) {
                assets.open(name).use { input -> f.outputStream().use { input.copyTo(it) } }
            }
        }
        marker.writeText(stamp)
        Libv2ray.initCoreEnv(dir.absolutePath, "")
    }

    /** Waits until a real HTTPS request gets through SOCKS [port]; [failed] ends the wait early. */
    private fun waitSocks(c: Ctx, port: Int, timeoutMs: Int, tag: String = "probe", failed: () -> Boolean = { false }): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        var tries = 0; var lastErr = ""
        while (live(c) && System.currentTimeMillis() < deadline && !failed()) {
            val left = minOf(deadline, c.stepDeadline).minus(System.currentTimeMillis()).toInt().coerceIn(1000, 8000)
            val r = Probe.check(port, left)
            tries++
            if (r.isSuccess) { c.lastProbeMs = r.getOrNull(); VpnBus.log(tag, "traffic OK through 127.0.0.1:$port (${r.getOrNull()} ms, try $tries)"); return true }
            val err = r.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName } ?: "?"
            if (err != lastErr || tries % 5 == 0) VpnBus.log(tag, "no traffic yet through 127.0.0.1:$port: $err")
            lastErr = err
            Thread.sleep(400)
        }
        VpnBus.log(tag, "gave up on 127.0.0.1:$port after ${timeoutMs / 1000} s: $lastErr")
        return false
    }

    /** Starts Xray with [config] and checks a real request gets through its SOCKS port within [timeoutMs]. */
    private fun tryXray(config: String, timeoutMs: Int, c: Ctx): Boolean {
        stopXray()
        val ctl = Libv2ray.newCoreController(object : CoreCallbackHandler {
            override fun startup(): Long = 0
            override fun shutdown(): Long = 0
            override fun onEmitStatus(p0: Long, p1: String?): Long = 0
        })
        synchronized(lock) { controller = ctl }
        try {
            ctl.startLoop(config, 0)
            VpnBus.log("xray", "core started (${Libv2ray.checkVersionX()}), config ${config.length} bytes")
        } catch (t: Throwable) {
            // A config the core rejects is not a timeout: say exactly why.
            VpnBus.log("xray", "core refused the config: ${t.message}")
            stopXray()
            throw IllegalStateException("xray: ${t.message}")
        }
        if (waitSocks(c, c.tuning.socksPort, timeoutMs, "xray")) return true
        runCatching { xrayLogFile(this).readLines().takeLast(5).forEach { VpnBus.log("xray-log", it) } }
        stopXray()
        return false
    }

    private fun establishTunnel(mtu: Int, socksPort: Int) {
        val b = Builder()
            .setSession("BoltX")
            .setMtu(mtu)
            .addAddress("172.19.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addAddress("fdfe:dcba:9876::1", 126)
            .addRoute("::", 0)
            .addDnsServer("1.1.1.1")
            .setBlocking(false)
        runCatching { b.addDisallowedApplication(packageName) }.onFailure { VpnBus.log("vpn", "could not exclude BoltX from its own VPN: ${it.message}") }
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
        b.setConfigureIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        val pfd = b.establish()
        VpnBus.log("vpn", "establish(): ${if (pfd != null) "TUN up, fd ${pfd.fd}, mtu $mtu, app excluded" else "returned null (VPN permission missing)"}")
        if (pfd == null) throw IllegalStateException("VPN permission missing")
        synchronized(lock) { tun = pfd }
        val conf = File(filesDir, "hev.yml")
        conf.writeText(
            """
            tunnel:
              mtu: $mtu
              ipv4: 172.19.0.1
              ipv6: 'fdfe:dcba:9876::1'
            socks5:
              port: $socksPort
              address: 127.0.0.1
              udp: 'udp'
            misc:
              task-stack-size: 81920
              log-level: warn
            """.trimIndent() + "\n",
        )
        val hevOk = TProxyService.TProxyStartService(conf.absolutePath, pfd.fd)
        VpnBus.log("vpn", "hev-socks5-tunnel → 127.0.0.1:$socksPort: ${if (hevOk) "started" else "FAILED"}")
        if (!hevOk) throw IllegalStateException("tun2socks failed to start")
        hevStarted = true
    }

    /** Live stats: download rate and totals every second, latency every 5 s, exit IP until known (then every 2 min). */
    private fun monitor(gen: Int, port: Int) {
        val pool = Executors.newFixedThreadPool(2)
        var lastRx = -1L; var tick = 0L; var rx0 = -1L; var tx0 = -1L
        var traceAt = 0L
        val traced = java.util.concurrent.atomic.AtomicBoolean(false)
        fun trace() { pool.submit { Probe.trace(port)?.let { t -> traced.set(true); VpnBus.set { it.copy(ip = t.ip, country = t.country) } } } }
        try {
            trace()
            while (alive(gen)) {
                val stats = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                val rx = stats?.getOrNull(3) ?: 0L
                val tx = stats?.getOrNull(1) ?: 0L
                if (rx0 < 0) { rx0 = rx; tx0 = tx }
                val rate = if (lastRx < 0) 0 else (rx - lastRx).coerceAtLeast(0)
                lastRx = rx
                tick++
                VpnBus.set { it.copy(rxRate = rate, sample = tick, rxBytes = (rx - rx0).coerceAtLeast(0), txBytes = (tx - tx0).coerceAtLeast(0)) }
                if (tick % 5 == 1L) pool.submit { Probe.latency(port)?.let { p -> VpnBus.set { it.copy(ping = p) } } }
                if ((!traced.get() && tick - traceAt >= 10) || tick % 120 == 0L) { traceAt = tick; trace() }
                val dead = synchronized(lock) { procs.firstOrNull { !it.alive } }
                if (dead != null) { VpnBus.log("vpn", "a core process exited: ${dead.lastLine}"); shutdown("core exited: ${dead.lastLine}"); return }
                Thread.sleep(1000)
            }
        } finally {
            pool.shutdownNow()
            runCatching { pool.awaitTermination(1, TimeUnit.SECONDS) }
        }
    }

    // ---------------------------------------------------------------- teardown

    private fun stopXray() {
        val c = synchronized(lock) { controller.also { controller = null } } ?: return
        runCatching { c.stopLoop() }
    }

    private fun stopProcs() {
        val list = synchronized(lock) { procs.toList().also { procs.clear() } }
        list.forEach { it.stop() }
    }

    private fun stopAll() { stopXray(); stopProcs() }

    private fun shutdownEngines() {
        running = false
        runCatching { Foxx.stop() }
        if (hevStarted) { runCatching { TProxyService.TProxyStopService() }; hevStarted = false }
        stopAll()
        synchronized(lock) { runCatching { tun?.close() }; tun = null }
    }

    private fun shutdown(error: String?) {
        generation++
        shutdownEngines()
        VpnBus.set { VpnBus.Status(ConnState.Idle, error = error) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------------------------------------------------------------- notification

    private fun goForeground(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.vpn_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BoltVpnService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle("BoltX")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.vpn_disconnect), stop)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTE_ID, n, type)
    }
}
