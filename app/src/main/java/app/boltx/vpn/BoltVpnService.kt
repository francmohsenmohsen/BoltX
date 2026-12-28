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
 * The real tunnel: Android VpnService (TUN) -> hev-socks5-tunnel -> local SOCKS5 of the running core.
 * BoltX's own app is excluded from the VPN, so the cores' sockets reach the internet directly (no loop).
 */
class BoltVpnService : VpnService() {
    companion object {
        const val ACTION_CONNECT = "app.boltx.action.CONNECT"
        const val ACTION_STOP = "app.boltx.action.STOP"
        const val EXTRA_PLAN = "plan"
        private const val CHANNEL = "vpn"
        private const val NOTE_ID = 7
        private const val TAG = "BoltX"

        fun start(ctx: Context, planJson: String) {
            val i = Intent(ctx, BoltVpnService::class.java).setAction(ACTION_CONNECT).putExtra(EXTRA_PLAN, planJson)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, BoltVpnService::class.java).setAction(ACTION_STOP))
        }
    }

    @Volatile private var running = false
    @Volatile private var generation = 0
    private var worker: Thread? = null
    private var controller: CoreController? = null
    private var tun: ParcelFileDescriptor? = null
    private var hevStarted = false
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

    // ---------------------------------------------------------------- connect

    private fun runPlan(plan: JSONObject, gen: Int) {
        val steps = plan.getJSONArray("steps")
        val timeoutMs = plan.optInt("timeout", 12) * 1000
        val bypass = plan.optBoolean("bypassIran", true)
        val tj = plan.getJSONObject("tuning")
        val tuning = XrayTuning(
            fingerprint = tj.optString("fp", "chrome").ifBlank { "chrome" },
            fragment = tj.optBoolean("fragment", true),
            fragLength = tj.optString("fragLen", "10-20").ifBlank { "10-20" },
            fragInterval = tj.optString("fragInt", "10-20").ifBlank { "10-20" },
            mux = tj.optBoolean("mux"),
            allowInsecure = tj.optBoolean("insecure"),
            bypassIran = bypass,
        )
        val wj = plan.getJSONObject("warp")
        VpnBus.set { VpnBus.Status(ConnState.Connecting, coreId = steps.getJSONObject(0).getString("core")) }
        try {
            prepareXrayEnv()
            var connected: Pair<String, String?>? = null
            var lastError = "no core connected"
            for (i in 0 until steps.length()) {
                if (!alive(gen)) return
                val step = steps.getJSONObject(i)
                val core = step.getString("core")
                VpnBus.set { it.copy(coreId = core, via = null) }
                val direct = runCatching {
                    when (core) {
                        "xray" -> XrayConfig.forLink(step.getString("link"), tuning)
                        "warp" -> XrayConfig.forWarp(warpProfile(wj), bypass)
                        else -> throw IllegalStateException("$core not attached")
                    }
                }
                val cfg = direct.getOrElse { lastError = it.message ?: it.javaClass.simpleName; null }
                if (cfg != null && tryCore(cfg, timeoutMs, gen)) { connected = core to null; break }
                if (cfg != null) lastError = "$core: timeout"
                if (step.optBoolean("fallback") && core != "warp" && alive(gen)) {
                    VpnBus.set { it.copy(via = "warp") }
                    val chained = runCatching { XrayConfig.forLink(step.getString("link"), tuning, warpFallback = warpProfile(wj)) }
                        .getOrElse { lastError = it.message ?: "warp"; null }
                    if (chained != null && tryCore(chained, timeoutMs + 6000, gen)) { connected = core to "warp"; break }
                }
            }
            if (!alive(gen)) return
            val won = connected ?: run { shutdown(lastError); return }
            establishTunnel(plan)
            VpnBus.set { it.copy(state = ConnState.Connected, coreId = won.first, via = won.second, error = null) }
            goForeground(getString(R.string.vpn_connected, won.first.replaceFirstChar { c -> c.uppercase() }))
            monitor(gen)
        } catch (t: Throwable) {
            Log.e(TAG, "connect failed", t)
            if (alive(gen)) shutdown(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun alive(gen: Int) = running && gen == generation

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

    private fun warpProfile(wj: JSONObject): WarpProfile {
        val prefs = getSharedPreferences("warp", MODE_PRIVATE)
        val base = prefs.getString("profile", null)?.let { Warp.fromJson(it) } ?: Warp.register().also {
            prefs.edit().putString("profile", Warp.toJson(it)).apply()
        }
        val endpoint = wj.optString("endpoint").ifBlank { base.endpoint }
        return base.copy(endpoint = endpoint, mtu = wj.optInt("mtu", 1280), noise = wj.optBoolean("noise", true), ipv6 = wj.optBoolean("ipv6"))
    }

    /** Starts Xray with [config] and checks a real request gets through its SOCKS port within [timeoutMs]. */
    private fun tryCore(config: String, timeoutMs: Int, gen: Int): Boolean {
        stopXray()
        val c = Libv2ray.newCoreController(object : CoreCallbackHandler {
            override fun startup(): Long = 0
            override fun shutdown(): Long = 0
            override fun onEmitStatus(p0: Long, p1: String?): Long = 0
        })
        synchronized(lock) { controller = c }
        try {
            c.startLoop(config, 0)
        } catch (t: Throwable) {
            Log.w(TAG, "xray start failed: ${t.message}")
            stopXray(); return false
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (alive(gen) && System.currentTimeMillis() < deadline) {
            val left = (deadline - System.currentTimeMillis()).toInt().coerceAtLeast(1000)
            if (Probe.latency(XrayConfig.SOCKS_PORT, left) != null) return true
            Thread.sleep(400)
        }
        stopXray()
        return false
    }

    private fun establishTunnel(plan: JSONObject) {
        val b = Builder()
            .setSession("BoltX")
            .setMtu(1500)
            .addAddress("172.19.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addAddress("fdfe:dcba:9876::1", 126)
            .addRoute("::", 0)
            .addDnsServer("1.1.1.1")
            .setBlocking(false)
        runCatching { b.addDisallowedApplication(packageName) }
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
        b.setConfigureIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        val pfd = b.establish() ?: throw IllegalStateException("VPN permission missing")
        synchronized(lock) { tun = pfd }
        val conf = File(filesDir, "hev.yml")
        conf.writeText(
            """
            tunnel:
              mtu: 1500
              ipv4: 172.19.0.1
              ipv6: 'fdfe:dcba:9876::1'
            socks5:
              port: ${XrayConfig.SOCKS_PORT}
              address: 127.0.0.1
              udp: 'udp'
            misc:
              task-stack-size: 81920
              log-level: warn
            """.trimIndent() + "\n",
        )
        if (!TProxyService.TProxyStartService(conf.absolutePath, pfd.fd)) throw IllegalStateException("tun2socks failed to start")
        hevStarted = true
    }

    /** Live stats: download rate every second, latency every 5 s, exit IP once (then every 2 min). */
    private fun monitor(gen: Int) {
        val pool = Executors.newSingleThreadExecutor()
        var lastRx = -1L; var tick = 0L
        try {
            pool.submit { Probe.trace(XrayConfig.SOCKS_PORT)?.let { t -> VpnBus.set { it.copy(ip = t.ip, country = t.country) } } }
            while (alive(gen)) {
                val stats = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                val rx = stats?.getOrNull(3) ?: 0L
                val rate = if (lastRx < 0) 0 else (rx - lastRx).coerceAtLeast(0)
                lastRx = rx
                tick++
                VpnBus.set { it.copy(rxRate = rate, sample = tick) }
                if (tick % 5 == 1L) pool.submit { Probe.latency(XrayConfig.SOCKS_PORT)?.let { p -> VpnBus.set { it.copy(ping = p) } } }
                if (tick % 120 == 0L) pool.submit { Probe.trace(XrayConfig.SOCKS_PORT)?.let { t -> VpnBus.set { it.copy(ip = t.ip, country = t.country) } } }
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

    private fun shutdownEngines() {
        running = false
        if (hevStarted) { runCatching { TProxyService.TProxyStopService() }; hevStarted = false }
        stopXray()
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
