package app.boltx.vpn

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Foxx: the Arman VPN core (armanlife/arman-vpn-client core/, GPL-3.0) as the executable libfoxx.so with
 * BoltX's launcher (native/foxx). The user signs in with their own Firefox Account in the core's own panel
 * (opened in-app, already signed in to the panel through the core's local token); the core gets a Guardian
 * ProxyPass and serves SOCKS5 through Mozilla's Fastly proxies within that account's quota. One instance per
 * process, shared by the VPN service and the settings panel.
 */
object Foxx {
    /** The core's SOCKS5 port this run (Ports.FOXX_SOCKS: 10850 unless taken). */
    @Volatile var socksPort: Int = Ports.FOXX_SOCKS.default; private set
    /** The side WARP for the ports Mozilla refuses (853, 5222, 8883, …): off | unavailable | starting | ready | core | error. */
    @Volatile var sideWarp: String = ""; private set
    @Volatile private var proc: NativeProc? = null
    @Volatile var dashboard: String = ""; private set
    @Volatile var proxy: String = ""; private set
    @Volatile var error: String = ""; private set
    @Volatile private var proxyOn = false
    @Volatile private var tail: Thread? = null

    fun bin(ctx: Context) = File(ctx.applicationInfo.nativeLibraryDir, "libfoxx.so")
    fun available(ctx: Context) = bin(ctx).exists()
    fun dir(ctx: Context) = File(ctx.filesDir, "foxx").apply { mkdirs() }
    val alive: Boolean get() = proc?.alive == true

    @Volatile var runningUpstream: String = ""; private set

    /**
     * Starts the core (or keeps it) with its proxy [on] or off (panel only). [upstream] = "127.0.0.1:port" of another
     * BoltX core's SOCKS5 (WARP, or the running VPN) for Mozilla's sign-in, API and proxy connections; "" = none.
     */
    @Synchronized
    fun ensure(ctx: Context, on: Boolean, upstream: String = "", avoid: Set<Int> = setOf(XrayConfig.SOCKS_PORT)): NativeProc {
        proc?.let { if (it.alive && upstream == runningUpstream && (proxyOn == on || (proxyOn && !on))) return it }
        stop()
        if (!available(ctx)) throw IllegalStateException("Foxx engine missing from this build")
        dashboard = ""; proxy = ""; error = ""; sideWarp = ""
        // Fixed ports of its own (build.14): SOCKS, its WARP engines and its dashboard never share a port with another core.
        socksPort = Ports.pickLogged("foxx", Ports.FOXX_SOCKS, avoid)
        val warpPort = runCatching { Ports.pick(Ports.FOXX_WARP, avoid) }.getOrDefault(Ports.FOXX_WARP.default)
        val dashPort = runCatching { Ports.pick(Ports.FOXX_DASHBOARD, avoid) }.getOrDefault(0)
        val args = mutableListOf(bin(ctx).absolutePath, "-data", dir(ctx).absolutePath, "-socks", "127.0.0.1:$socksPort",
            "-warp-port", warpPort.toString())
        if (dashPort > 0) args += listOf("-dashboard", "127.0.0.1:$dashPort")
        File(ctx.applicationInfo.nativeLibraryDir, "libaether.so").takeIf { it.exists() }?.let { args += listOf("-warp-engine", it.absolutePath) }
        if (!on) args += "-off" else args += "-side-warp"
        VpnBus.log("foxx", "ports: SOCKS 127.0.0.1:$socksPort, WARP engine from $warpPort, dashboard ${if (dashPort > 0) "127.0.0.1:$dashPort" else "any free"}")
        // Only an upstream BoltX set is ever removed again; one the user typed in the panel stays.
        val prefs = ctx.getSharedPreferences("foxx", Context.MODE_PRIVATE)
        val mine = prefs.getString("upstream", "").orEmpty()
        if (upstream.isNotBlank()) { args += listOf("-upstream", upstream); prefs.edit().putString("upstream", upstream).apply() }
        else if (mine.isNotBlank()) { args += listOf("-clear-upstream-if", mine); prefs.edit().remove("upstream").apply() }
        runningUpstream = upstream
        val p = NativeProc("foxx", args, dir(ctx), mapOf("HOME" to dir(ctx).absolutePath, "TMPDIR" to ctx.cacheDir.absolutePath)) { line ->
            if (line.startsWith("{")) runCatching {
                val j = JSONObject(line)
                when (j.optString("event")) {
                    "status" -> { dashboard = j.optString("dashboard"); proxy = j.optString("proxy"); error = j.optString("error") }
                    "error", "exit" -> error = j.optString("msg")
                    "side_warp" -> {
                        sideWarp = j.optString("state")
                        VpnBus.log("foxx", when (sideWarp) {
                            "ready" -> "ports besides 80/443/8080/8443 (853 Private DNS, 5222 WhatsApp/XMPP, 8883 MQTT, …): through Foxx's WARP (${j.optString("detail")})"
                            "starting" -> "ports besides 80/443/8080/8443: starting Foxx's WARP for them (${j.optString("detail")})"
                            "core" -> "ports besides 80/443/8080/8443: through Foxx's WARP that carries the connection"
                            "off" -> "ports besides 80/443/8080/8443: «پورت‌های غیر از وب از WARP» is off; they cannot go out through Mozilla"
                            "unavailable" -> "ports besides 80/443/8080/8443: no WARP engine in this build; they cannot go out through Mozilla"
                            else -> "ports besides 80/443/8080/8443: WARP failed (${j.optString("detail")}); they cannot go out through Mozilla"
                        })
                    }
                }
            }
        }.start()
        proc = p; proxyOn = on
        startTail(ctx)
        return p
    }

    @Synchronized
    fun stop() {
        proc?.stop(); proc = null
        tail?.interrupt(); tail = null
        dashboard = ""; proxy = ""; sideWarp = ""
    }

    /** The core's last renewal failure (status.json last_error), e.g. no_usable_account. */
    fun lastError(ctx: Context): String = runCatching { JSONObject(File(dir(ctx), "status.json").readText()).optString("last_error") }.getOrDefault("")

    fun hasAccount(ctx: Context): Boolean = File(dir(ctx), "accounts").listFiles()?.any { it.isDirectory } == true

    /** A one-time sign-in link to the core's panel (POST /api/session/link with the local token). */
    fun panelUrl(ctx: Context, timeoutMs: Long = 20000): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (dashboard.isBlank() && System.currentTimeMillis() < deadline) Thread.sleep(200)
        val d = dashboard.ifBlank { throw IllegalStateException("Foxx panel did not start: $error") }
        val token = File(dir(ctx), "local-api.token").let { f ->
            while (!f.exists() && System.currentTimeMillis() < deadline) Thread.sleep(200)
            f.readText().trim()
        }
        val c = URL("http://$d/api/session/link").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 5000; c.readTimeout = 10000
        c.setRequestProperty("X-Local-Token", token)
        c.setRequestProperty("Content-Type", "application/json")
        c.doOutput = true
        c.outputStream.use { it.write("{}".toByteArray()) }
        val body = (if (c.responseCode in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
        if (c.responseCode !in 200..299) throw IllegalStateException("Foxx panel: HTTP ${c.responseCode} $body")
        return "http://$d" + JSONObject(body).getString("path")
    }

    /** Mirrors the core's own log file into the Foxx log tab while it runs. */
    private fun startTail(ctx: Context) {
        tail?.interrupt()
        tail = Thread {
            var file: File? = null; var pos = 0L
            try {
                while (!Thread.currentThread().isInterrupted) {
                    val newest = File(dir(ctx), "logs").listFiles()?.filter { it.name.endsWith(".log") }?.maxByOrNull { it.lastModified() }
                    if (newest != null && newest != file) { file = newest; pos = maxOf(0, newest.length() - 4000) }
                    file?.let { f ->
                        if (f.length() > pos) RandomAccessFile(f, "r").use { r ->
                            r.seek(pos)
                            val buf = ByteArray((f.length() - pos).toInt().coerceAtMost(64000)); r.readFully(buf); pos += buf.size
                            String(buf).lines().filter { it.isNotBlank() }.forEach { VpnBus.log("foxx", it.take(400)) }
                        }
                    }
                    Thread.sleep(1000)
                }
            } catch (_: InterruptedException) {}
        }.apply { isDaemon = true; start() }
    }
}
