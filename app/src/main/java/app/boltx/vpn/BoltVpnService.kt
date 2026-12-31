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
        /** Error prefix: Lantern's chosen country did not connect and the user asked to be asked (MainActivity shows the prompt). */
        const val LANTERN_COUNTRY_FAILED = "LANTERN_COUNTRY_FAILED:"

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
    /** Single-flight: a duplicate of the running connect request is ignored (build.13 started Foxx twice per connect). */
    private val gate = ConnectGate()
    /** Connect / disconnect / switch requests run one after another here, off the main thread. */
    private val ctl = Executors.newSingleThreadExecutor { r -> Thread(r, "boltx-vpn-ctl").apply { isDaemon = true } }
    @Volatile private var stepFuture: java.util.concurrent.Future<*>? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            gate.end()
            generation++; running = false
            ctl.execute { shutdown(null) }
            return START_NOT_STICKY
        }
        val plan = intent?.getStringExtra(EXTRA_PLAN) ?: run { stopSelf(); return START_NOT_STICKY }
        goForeground(getString(R.string.vpn_connecting))
        if (!gate.begin(plan.hashCode().toString() + ":" + plan.length)) {
            VpnBus.log("vpn", "connect request ignored: the same connection is already ${if (VpnBus.status.value.state == ConnState.Connected) "up" else "starting"} (single start per connect)")
            return START_NOT_STICKY
        }
        // The previous connection's thread is stopped first; its cores end before the chosen one starts.
        val gen = ++generation
        running = false
        ctl.execute {
            stopPrevious()
            if (gen != generation) return@execute
            running = true
            worker = Thread({ runPlan(JSONObject(plan), gen) }, "boltx-vpn").also { it.start() }
        }
        return START_NOT_STICKY
    }

    /** Ends the previous connect thread (up to 3 s) and every core process it or anything else left running. */
    private fun stopPrevious() {
        stepFuture?.cancel(true); stepFuture = null
        worker?.let { w -> w.interrupt(); w.join(NativeProc.STOP_CAP_MS); if (w.isAlive) VpnBus.log("vpn", "previous connect thread still busy after 3 s; its cores are stopped anyway") }
        worker = null
        shutdownEngines()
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
        /** Ports BoltX's own router holds (the user's SOCKS / HTTP ports): no core takes them. */
        val avoid: Set<Int>,
    ) {
        /** Local SOCKS port of BoltX's WARP-over-MASQUE engine (Ports.WARP_MASQUE), picked when it starts. */
        @Volatile var upstreamPort: Int = Ports.WARP_MASQUE.default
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
        val avoid = setOf(tuning.socksPort, tuning.httpPort).filter { it in 1..65535 }.toSet()
        val net = NetKey.current(this)
        val c = Ctx(plan, gen, plan.optInt("timeout", 12).coerceIn(4, 120) * 1000, tuning, net, avoid)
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
                "Iran direct ${tuning.bypassIran}, fragment ${tuning.fragment}, mux ${tuning.mux}; core ports: " +
                Ports.all.filter { it != Ports.XRAY }.joinToString { "${it.id} ${it.first}–${it.last}" })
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
                        "aether" -> connectAether(c)
                        else -> throw IllegalStateException("$core not attached")
                    }
                })
                stepFuture = fut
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
                if (steps.size > 1) NativeProc.stopAll()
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
        "aether" -> maxOf(c.timeoutMs, 90_000) + c.timeoutMs + 10_000L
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
        c.upstreamPort = Ports.pickLogged("warp", Ports.WARP_MASQUE, c.avoid)
        val perTry = if (method == "masque_h3") minOf(c.timeoutMs, 9000).coerceAtLeast(WARP_TRY_MIN_MS) else c.timeoutMs.coerceIn(WARP_TRY_MIN_MS, WARP_TRY_MAX_MS)
        VpnBus.log("warp", "MASQUE ($method): ${perTry / 1000} s per endpoint, ${WARP_TOTAL_MS / 1000} s in all")
        val started = System.currentTimeMillis()
        // Same race as WARP-as-core: each endpoint is bounded, a try that hangs is abandoned, 60 s in all.
        val race = EndpointRace<WarpRoute>(perTry, WARP_TOTAL_MS, onHung = { r, b ->
            VpnBus.log("warp", "endpoint ${r.label()}: no result in ${b / 1000} s (try hung) → next endpoint")
            stopProcs()
        })
        val out = race.run(routesToTry(c, method, fresh), keepGoing = { live(c) }) { route, budget ->
            detail(route.label())
            VpnBus.log("warp", "trying ${route.label()} (${budget / 1000} s)")
            stopProcs()
            val (rx0, tx0) = appBytes()
            val t0 = System.currentTimeMillis()
            val proc = masque.start(route, o, c.upstreamPort) {}
            synchronized(lock) { procs += proc }
            val ok = waitSocks(c, c.upstreamPort, budget, "warp", proc, throwOnFail = false)
            val (rx1, tx1) = appBytes()
            val bytes = bytesNote(rx0, tx0, rx1, tx1)
            if (ok) {
                if (c.w("learn", "true") == "true") learnedRoutes.remember("warp", c.net, route.encode())
                VpnBus.log("warp", "endpoint ${route.label()}: OK, traffic in ${System.currentTimeMillis() - t0} ms; $bytes")
            } else {
                val why = if (!proc.alive) "usque exited: ${proc.lastLine}" else "no traffic within ${budget / 1000} s (${proc.lastLine.ifBlank { "no handshake reported" }})"
                VpnBus.log("warp", "endpoint ${route.label()}: FAILED, $why; $bytes")
                if (c.w("learn", "true") == "true") learnedRoutes.forget("warp", c.net, route.encode())
                proc.stop()
            }
            ok
        }
        out.winner?.let { return it }
        VpnBus.log("warp", "MASQUE: no endpoint carried traffic in ${(System.currentTimeMillis() - started) / 1000} s (${out.tried.size} tried)${if (out.timedOut) "; 60 s budget spent" else ""}")
        return null
    }

    /** Bytes the app moved on the real network (all its sockets) between two readings: shows whether anything came back. */
    private fun appBytes(): Pair<Long, Long> {
        val uid = android.os.Process.myUid()
        return android.net.TrafficStats.getUidRxBytes(uid) to android.net.TrafficStats.getUidTxBytes(uid)
    }

    private fun bytesNote(rx0: Long, tx0: Long, rx1: Long, tx1: Long): String =
        if (rx0 < 0 || rx1 < 0) "bytes n/a" else "app sent ${(tx1 - tx0).coerceAtLeast(0)} B, received ${(rx1 - rx0).coerceAtLeast(0)} B"

    private fun xrayLogSize(): Long = runCatching { xrayLogFile(this).length() }.getOrDefault(0L)

    /** The last WireGuard handshake line Xray logged since [from] (its log level decides whether it logs one). */
    private fun handshakeNote(from: Long): String = runCatching {
        val f = xrayLogFile(this)
        val len = f.length()
        if (len <= from) return "handshake: no Xray log lines"
        val text = java.io.RandomAccessFile(f, "r").use { r ->
            val start = maxOf(from, len - 200_000); r.seek(start)
            val b = ByteArray((len - start).toInt()); r.readFully(b); String(b)
        }
        val lines = text.lines()
        lines.lastOrNull { it.contains("handshake", true) }?.let { "handshake: " + it.trim().takeLast(140) }
            ?: lines.lastOrNull { it.contains("wireguard", true) }?.let { "wireguard: " + it.trim().takeLast(140) }
            ?: "handshake: none logged"
    }.getOrDefault("handshake: ?")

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
        val race = EndpointRace<WarpRoute>(perTry, WARP_TOTAL_MS, onHung = { r, b ->
            VpnBus.log("warp", "endpoint ${r.label()}: no result in ${b / 1000} s (try hung) → next endpoint")
            stopXray()
        })
        val started = System.currentTimeMillis()
        val mode = WarpScanMode.of(c.w("scan", "turbo"))
        val ipv = c.w("ipVersion", "v4")
        VpnBus.log("warp", "WireGuard: obfuscation ${base.obfs}, MTU ${base.mtu}, scan ${mode.id}, address $ipv, ${perTry / 1000} s per endpoint, ${WARP_TOTAL_MS / 1000} s in all")
        val tried = mutableListOf<String>()
        val candidates: Sequence<WarpRoute> = sequence {
            if (c.w("endpointMode") == "manual") { yieldAll(manualRoutes(c, "wireguard")); return@sequence }
            // Routes learned by older builds on ports outside Cloudflare's WARP list (8854) are skipped.
            val learned = if (learnOn) learnedRoutes.get("warp", c.net).mapNotNull { WarpRoute.decode(it) }
                .filter { it.method == "wireguard" && (it.port in Scanner.WG_PORTS) } else emptyList()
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
            val (rx0, tx0) = appBytes(); val log0 = xrayLogSize(); val t0 = System.currentTimeMillis()
            val ok = tryXray(XrayConfig.forWarp(base.copy(endpoint = route.hostPort), c.tuning, chain), budget, c)
            val (rx1, tx1) = appBytes()
            val note = "${handshakeNote(log0)}; ${bytesNote(rx0, tx0, rx1, tx1)}"
            if (ok) {
                VpnBus.log("warp", "endpoint ${route.label()}: OK, data in ${System.currentTimeMillis() - t0} ms; $note")
                if (learnOn) learnedRoutes.remember("warp", c.net, route.encode())
            } else {
                VpnBus.log("warp", "endpoint ${route.label()}: FAILED, no data within ${budget / 1000} s; $note → next endpoint")
                if (learnOn) learnedRoutes.forget("warp", c.net, route.encode())
            }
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
        val failLogs = java.util.concurrent.atomic.AtomicInteger()
        fun probe(r: WarpRoute): Pair<WarpRoute, Long>? {
            val cfg = XrayConfig.forWarpPing(base.copy(endpoint = r.hostPort), c.tuning, chain)
            var best = Long.MAX_VALUE
            repeat(mode.passes) {
                val t0 = System.currentTimeMillis()
                val res = runCatching { Libv2ray.measureOutboundDelay(cfg, XrayConfig.TEST_URL) }
                val ms = res.getOrDefault(-1L)
                if (ms <= 0) {
                    if (failLogs.incrementAndGet() <= 40) VpnBus.log("warp", "scan: ${r.hostPort} no data after ${System.currentTimeMillis() - t0} ms (" +
                        (res.exceptionOrNull()?.message ?: "timeout / no handshake reply").take(120) + ")")
                    return null
                }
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
            country = c.lj.optString("country").lowercase(),
            onFail = c.lj.optString("onFail", "ask"),
            smartRouting = c.lj.optString("smartRouting") == "true",
            adBlock = c.lj.optString("adBlock") == "true",
            telemetry = c.lj.optString("telemetry") == "true",
        )
        if (o.country.isNotBlank()) VpnBus.log("lantern", "country ${o.country.uppercase()}, if it does not connect: ${if (o.onFail == "auto") "another country automatically" else "ask (never switch by itself)"}")
        val first = runLantern(c, lantern, o)
        if (first != null || o.country.isBlank() || !live(c)) return first
        // The chosen country's servers carried no traffic.
        if (o.onFail == "auto") {
            VpnBus.log("lantern", "${o.country.uppercase()} did not carry traffic; «کشور دیگر خودکار»: Lantern picks another country")
            stopAll()
            return runLantern(c, lantern, o.copy(country = ""))
        }
        VpnBus.log("lantern", "${o.country.uppercase()} did not carry traffic; asking the user (country and core stay as chosen)")
        throw IllegalStateException(LANTERN_COUNTRY_FAILED + o.country)
    }

    private fun runLantern(c: Ctx, lantern: Lantern, o: LanternOptions): Win? {
        detail("Lantern" + if (o.country.isNotBlank()) " · ${o.country.uppercase()}" else "")
        var failed: String? = null
        var countryFailed = false
        val lanternPort = Ports.pickLogged("lantern", Ports.LANTERN, c.avoid)
        if (!live(c)) return null
        val proc = lantern.start(lanternPort, o) { ev, j ->
            when (ev) {
                "status" -> detail("Lantern · " + j.optString("msg"))
                "error" -> failed = j.optString("msg")
                "country_failed" -> { countryFailed = true; VpnBus.log("lantern", "country ${j.optString("country")}: ${j.optString("reason")}") }
                "datacap" -> VpnBus.log("lantern", "free data: enabled=${j.optBoolean("enabled")} used=${j.optString("used")} allotted=${j.optString("allotted")} exhausted=${j.optBoolean("exhausted")}")
            }
        }
        synchronized(lock) { procs += proc }
        // First start signs up and fetches Lantern's config through its own fronting; Zhian allows 180 s.
        val ok = runCatching { waitSocks(c, lanternPort, maxOf(c.timeoutMs, 180000), "lantern", proc) { failed != null || countryFailed } }
            .getOrElse { e -> failed?.let { throw IllegalStateException("Lantern: $it") }; throw IllegalStateException("Lantern: ${e.message} (${proc.lastLine})") }
        if (!ok) {
            if (countryFailed) { proc.stop(); return null }
            failed?.let { throw IllegalStateException("Lantern: $it") }
            return null
        }
        detail("Xray → Lantern")
        return if (tryXray(XrayConfig.forSocksUpstream(lanternPort, c.tuning), c.timeoutMs, c, proc)) Win("lantern") else { proc.stop(); null }
    }

    // ---------------------------------------------------------------- Geph

    private fun connectGeph(c: Ctx): Win? {
        val geph = Geph(this)
        if (!geph.available) throw IllegalStateException("Geph engine missing from this build")
        val gj = c.plan.optJSONObject("geph") ?: JSONObject()
        // Its own SOCKS + control pair (Ports.GEPH), checked free first: never 10830, which the Foxx core's WARP used.
        val port = Ports.pickLogged("geph", Ports.GEPH, c.avoid, count = 2)
        val control = port + 1
        // First use: Geph's own free sign-up, then the free exit list for the settings sheet.
        geph.ensureAccount(control) { detail(it) }
        if (!geph.hasExits) runCatching { geph.refreshExits(control) { detail(it) } }
            .onFailure { VpnBus.log("geph", "exit list: ${it.message}") }
        if (!live(c)) return null
        val exit = gj.optString("exit")
        detail("Geph" + if (exit.isNotBlank()) " · $exit" else "")
        if (!live(c)) return null
        val proc = geph.start(port, control, exit) {}
        synchronized(lock) { procs += proc }
        // Geph picks a bridge and builds its session through the broker's fronting; give it as long as Lantern.
        val ok = runCatching { waitSocks(c, port, maxOf(c.timeoutMs, 120000), "geph", proc) }
            .getOrElse { throw IllegalStateException("Geph: ${it.message} (${proc.lastLine})") }
        if (!ok) return null
        detail("Xray → Geph")
        return if (tryXray(XrayConfig.forSocksUpstream(port, c.tuning), c.timeoutMs, c, proc)) Win("geph") else null
    }

    // ---------------------------------------------------------------- Foxx (Arman VPN core)

    private fun connectFoxx(c: Ctx): Win? {
        if (!Foxx.available(this)) throw IllegalStateException("Foxx engine missing from this build")
        if (!Foxx.hasAccount(this)) throw IllegalStateException("Foxx: add your Firefox account in Foxx settings first")
        // Foxx reaches Mozilla directly, through the user's relay, or through the Foxx core's own WARP (Cloudflare
        // MASQUE via its Aether engine, set in Foxx › WARP); BoltX's WireGuard WARP core is never brought up for it.
        // One start per connect: every earlier Foxx core (the settings screens' one included) was stopped before this
        // connection began, and ensure() starts it once with the proxy on.
        val upstream = ""
        detail("Foxx")
        if (!live(c)) return null
        // A renewal error left in status.json by an earlier run must not end this one before the core even started
        // (build.13 logged «gave up after 120 s» one second after the start): only errors written by this run count.
        val statusFile = java.io.File(Foxx.dir(this), "status.json")
        val startedAt = System.currentTimeMillis()
        fun freshError(): String = if (statusFile.lastModified() >= startedAt) Foxx.lastError(this) else ""
        val proc = Foxx.ensure(this, true, upstream, c.avoid)
        synchronized(lock) { procs += proc }
        val port = Foxx.socksPort
        val ok = runCatching {
            waitSocks(c, port, maxOf(c.timeoutMs, 120000), "foxx", proc) {
                freshError().let { it == "no_usable_account" || it == "reauth_required" || it == "quota_exhausted" }
            }
        }.getOrElse { throw IllegalStateException("Foxx: ${it.message} (${Foxx.error.ifBlank { proc.lastLine }})") }
        if (!ok) {
            val e = freshError()
            if (e.isNotBlank()) throw IllegalStateException("Foxx: $e")
            return null
        }
        detail("Xray → Foxx")
        return if (tryXray(XrayConfig.forSocksUpstream(port, c.tuning), c.timeoutMs, c, proc)) Win("mozilla") else null
    }

    // ---------------------------------------------------------------- Aether «اتر»

    private fun connectAether(c: Ctx): Win? {
        val aether = Aether(this)
        if (!aether.available) throw IllegalStateException("Aether engine missing from this build")
        val aj = c.plan.optJSONObject("aether") ?: JSONObject()
        val base = AetherOptions.from { aj.optString(it) }
        val snis = AetherOptions.sniList(aj.optString("sniList")).let { l ->
            val pick = base.sni
            if (pick.isBlank() || pick == "auto") listOf(pick.ifBlank { "auto" }) else (listOf(pick) + l.filter { it != pick })
        }
        val rotate = aj.optString("sniRotate") != "false"
        val prefs = getSharedPreferences("aether", MODE_PRIVATE)
        val auto = aj.optString("protocol", "auto").ifBlank { "auto" } == "auto"
        val attempts = if (auto) AetherOptions.autoAttempts(base, snis, rotate, prefs.getString("winner", null))
        else if (rotate && snis.size > 1 && base.protocol != "wg") snis.take(3).map { "manual" to base.copy(sni = it) }
        else listOf("manual" to base.copy(sni = snis.first().takeIf { base.protocol != "wg" } ?: ""))
        var lastErr: Throwable? = null
        for ((i, at) in attempts.withIndex()) {
            val (name, o) = at
            if (!live(c)) return null
            val port = Ports.pickLogged("aether", Ports.AETHER, c.avoid)
            VpnBus.log("aether", "attempt ${i + 1}/${attempts.size} [$name]: ${o.label()}, cap ${o.startupSecs}s; SOCKS 127.0.0.1:$port")
            detail("Aether · ${i + 1}/${attempts.size} $name")
            var exit: String? = null
            val proc = aether.start(port, o) { line ->
                AetherArgs.exitOf(line)?.let { exit = it; detail("Aether · $it") }
                if (AetherArgs.isListening(line)) detail("Aether · " + (exit ?: "tunnel up"))
            }
            synchronized(lock) { procs += proc }
            val capMs = (o.startupSecs.coerceAtLeast(5) + 15) * 1000
            val ok = runCatching { waitSocks(c, port, if (attempts.size > 1) capMs else maxOf(c.timeoutMs, 90000), "aether", proc) }
                .getOrElse { lastErr = it; VpnBus.log("aether", "attempt ${i + 1} [$name] failed: ${it.message} (${proc.lastLine})"); proc.stop(); false }
            if (!ok) { proc.stop(); continue }
            detail("Xray → Aether")
            val route = listOf("Aether", o.protocol.uppercase(), if (o.protocol != "wg") (if (o.transport == "h3") "HTTP/3" else "HTTP/2") else null, exit)
                .filterNotNull().joinToString(" · ")
            if (tryXray(XrayConfig.forSocksUpstream(port, c.tuning), c.timeoutMs, c, proc)) {
                if (auto) prefs.edit().putString("winner", name).apply()
                VpnBus.log("aether", "attempt ${i + 1} [$name] connected${if (auto) "; saved as winner" else ""}")
                return Win("aether", route = route)
            }
            proc.stop()
        }
        lastErr?.let { if (attempts.size == 1) throw IllegalStateException("Aether: ${it.message}") }
        return null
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

    /**
     * Waits until the core's listener is up on [port] and a real HTTPS request gets through it (ProbeGate).
     * [proc] = the core's process: «connected» needs it alive and without a bind error after the probe, so another
     * program answering on the port is never taken for this core. A core that exits or cannot bind throws a clear
     * error ([throwOnFail]) instead of looking like «no traffic yet»; [failed] ends the wait early.
     */
    private fun waitSocks(c: Ctx, port: Int, timeoutMs: Int, tag: String = "probe", proc: NativeProc? = null,
                          throwOnFail: Boolean = true, failed: () -> Boolean = { false }): Boolean {
        val gate = ProbeGate(tag, port, alive = proc?.let { p -> { p.alive } }, bindError = { proc?.bindError })
        return when (val r = gate.run(timeoutMs, keepGoing = { live(c) }, stepDeadline = { c.stepDeadline }, failed = failed)) {
            is ProbeGate.Outcome.Ok -> { c.lastProbeMs = r.ms; true }
            is ProbeGate.Outcome.Failed -> {
                proc?.stop()
                if (throwOnFail) throw IllegalStateException(r.reason)
                false
            }
            is ProbeGate.Outcome.NoTraffic -> false
        }
    }

    /** Starts Xray with [config] and checks a real request gets through its SOCKS port within [timeoutMs]. */
    private fun tryXray(config: String, timeoutMs: Int, c: Ctx, upstream: NativeProc? = null): Boolean {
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
        // Xray runs in-process; when it forwards to a core's process, that process must still be alive for «connected».
        val ok = if (upstream == null) waitSocks(c, c.tuning.socksPort, timeoutMs, "xray")
            else waitSocks(c, c.tuning.socksPort, timeoutMs, "xray", throwOnFail = false) { !upstream.alive || upstream.bindError != null }
                && (upstream.alive && upstream.bindError == null).also { alive ->
                    if (!alive) VpnBus.log("xray", "FAILED: the chosen core's process exited (${upstream.lastLine}); not connected")
                }
        if (ok) return true
        if (upstream != null && (!upstream.alive || upstream.bindError != null)) {
            stopXray()
            throw IllegalStateException("${upstream.name.removePrefix("lib").removeSuffix(".so")} exited: ${upstream.bindError ?: upstream.lastLine}")
        }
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

    /** Stops the running Xray; a stop that hangs (seen with WireGuard outbounds) is left behind after 3 s, never waited on. */
    private fun stopXray() {
        val c = synchronized(lock) { controller.also { controller = null } } ?: return
        val t = Thread({ runCatching { c.stopLoop() } }, "xray-stop").apply { isDaemon = true; start() }
        t.join(3000)
        if (t.isAlive) VpnBus.log("xray", "core did not stop within 3 s; left behind, going on")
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
        // Every core process (foxx, geph5, aether, lantern, usque), and engines their parents left behind, ends
        // before another core starts: SIGTERM, up to 3 s, then SIGKILL.
        val n = NativeProc.stopAll()
        val orphans = runCatching { Reaper.killOrphans(applicationInfo.nativeLibraryDir) }.getOrDefault(emptyList())
        if (n + orphans.size > 0) VpnBus.log("vpn", "stopped $n core process(es)${if (orphans.isNotEmpty()) " and ${orphans.size} leftover(s)" else ""}")
        synchronized(lock) { runCatching { tun?.close() }; tun = null }
    }

    private fun shutdown(error: String?) {
        gate.end()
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
