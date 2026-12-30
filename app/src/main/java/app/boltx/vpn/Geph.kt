package app.boltx.vpn

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Locale

/**
 * Geph5's official client (geph-official/geph5, geph5-client, MPL-2.0) as its own process (libgeph5.so).
 * First use signs up a free account with the client's own flow (start_registration: the broker hands out a
 * proof-of-work puzzle, the client solves it and gets an account secret); no user steps, no captcha. The free
 * exit list comes from the client's net_status. Connected, it serves SOCKS5 on loopback for Xray → TUN.
 */
class Geph(private val ctx: Context) {
    private val bin = File(ctx.applicationInfo.nativeLibraryDir, "libgeph5.so")
    private val dir = File(ctx.filesDir, "geph").apply { mkdirs() }
    private val prefs = ctx.getSharedPreferences("geph", Context.MODE_PRIVATE)

    val available: Boolean get() = bin.exists()
    val secret: String get() = prefs.getString("secret", "") ?: ""

    private fun env(): Map<String, String> {
        val ca = File(dir, "ca-bundle.pem")
        runCatching { if (!ca.exists() || ca.length() == 0L) writeCaBundle(ca) }
        val e = mutableMapOf("HOME" to dir.absolutePath, "TMPDIR" to ctx.cacheDir.absolutePath, "RUST_LOG" to "geph5_client=info,warn")
        if (ca.length() > 0) e["SSL_CERT_FILE"] = ca.absolutePath
        return e
    }

    private fun launch(cfg: JSONObject, name: String, onLine: (String) -> Unit = {}): NativeProc {
        if (!available) throw IllegalStateException("Geph engine missing from this build")
        val f = File(dir, name).apply { writeText(cfg.toString()) }
        return NativeProc("geph", listOf(bin.absolutePath, "--config", f.absolutePath), dir, env(),
            unsetEnv = listOf("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "http_proxy", "https_proxy", "all_proxy"), onLine = onLine).start()
    }

    /** One JSON-RPC call on geph5-client's control port; retries the connect while the client starts. */
    fun rpc(port: Int, method: String, params: JSONArray = JSONArray(), timeoutMs: Int = 60000): Any? {
        var last: Exception? = null
        repeat(30) {
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress("127.0.0.1", port), 1000)
                    s.soTimeout = timeoutMs
                    s.getOutputStream().apply { write(GephConfig.rpcRequest(method, params).toByteArray()); flush() }
                    val line = s.getInputStream().bufferedReader().readLine() ?: throw IllegalStateException("$method: no answer")
                    return GephConfig.rpcResult(line)
                }
            } catch (e: java.net.ConnectException) { last = e; Thread.sleep(300) }
        }
        throw IllegalStateException("Geph control port did not open: ${last?.message}")
    }

    /** Runs [block] against a dry-run client (control port only, no tunnel). */
    private fun <T> withControl(port: Int, secret: String, block: () -> T): T {
        val p = launch(GephConfig.build(secret, null, port, dryRun = true, cache = File(dir, "control.db").absolutePath), "control.yaml")
        try { return block() } finally { p.stop() }
    }

    /** Free account: created once with Geph's own puzzle signup, then kept. */
    fun ensureAccount(port: Int, onStatus: (String) -> Unit): String {
        secret.takeIf { it.isNotBlank() }?.let { return it }
        VpnBus.log("geph", "no account yet: signing up a free account (Geph's own puzzle signup)")
        onStatus("Geph · sign-up")
        return withControl(port, "") {
            val idx = rpc(port, "start_registration")
            val deadline = System.currentTimeMillis() + 10 * 60_000
            var s = ""
            while (System.currentTimeMillis() < deadline) {
                val r = rpc(port, "poll_registration", JSONArray().put(idx)) as? JSONObject
                val sec = r?.optString("secret").orEmpty().takeIf { it.isNotBlank() && it != "null" }
                if (sec != null) { s = sec; break }
                val pct = ((r?.optDouble("progress", 0.0) ?: 0.0) * 100).toInt()
                onStatus("Geph · sign-up $pct%")
                Thread.sleep(1000)
            }
            if (s.isBlank()) throw IllegalStateException("Geph free sign-up did not finish")
            prefs.edit().putString("secret", s).apply()
            VpnBus.log("geph", "free account created")
            s
        }
    }

    /** Free exits from the broker, each with a TCP ping to its address; saved for the settings list. */
    fun refreshExits(port: Int, onStatus: (String) -> Unit): List<Pair<GephConfig.Exit, Int>> {
        val sec = ensureAccount(port, onStatus)
        onStatus("Geph · servers")
        val exits = withControl(port, sec) {
            GephConfig.freeExits(rpc(port, "net_status") as? JSONObject ?: JSONObject())
        }
        val pinged = exits.map { e -> e to ping(e.addr) }
        val a = JSONArray()
        pinged.forEach { (e, ms) ->
            a.put(JSONObject().put("host", e.host).put("country", e.country).put("city", e.city).put("load", e.load).put("ping", ms))
        }
        prefs.edit().putString("exits", a.toString()).putLong("exitsAt", System.currentTimeMillis()).apply()
        VpnBus.log("geph", "${exits.size} free exits loaded")
        return pinged
    }

    private fun ping(addr: String): Int = runCatching {
        val host = addr.substringBeforeLast(':').trim('[', ']'); val port = addr.substringAfterLast(':').toInt()
        val t0 = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), 2500) }
        ((System.nanoTime() - t0) / 1_000_000).toInt().coerceAtLeast(1)
    }.getOrDefault(-1)

    /** Exit picker rows from the last saved list: (country code, "🇩🇪 آلمان (DE) · 85 ms"), grouped by country. */
    fun exitCountries(fa: Boolean): List<Pair<String, String>> = runCatching {
        val a = JSONArray(prefs.getString("exits", "[]"))
        val rows = List(a.length()) { i -> a.getJSONObject(i).let { alpha2(it.optString("country")) to it.optInt("ping", -1) } }
        GephConfig.byCountry(rows).map { c ->
            val name = app.boltx.data.Countries.name(c.code.lowercase(), fa).ifBlank { c.code }
            c.code to listOf("${GephConfig.flag(c.code)} $name (${c.code})", if (c.bestPing > 0) "${c.bestPing} ms" else "—").joinToString(" · ")
        }
    }.getOrDefault(emptyList())

    val hasExits: Boolean get() = (prefs.getString("exits", "[]") ?: "[]").length > 2

    /** Starts the tunnel client with SOCKS5 on 127.0.0.1:[socksPort]. */
    fun start(socksPort: Int, controlPort: Int, exitHost: String, onLine: (String) -> Unit): NativeProc =
        launch(GephConfig.build(secret, socksPort, controlPort, exitHost, cache = File(dir, "cache.db").absolutePath), "client.yaml", onLine)

    /** Sign out: the saved account goes (the exit list stays); the next guest sign-in creates a new account. */
    fun signOut() { prefs.edit().remove("secret").apply(); File(dir, "cache.db").delete(); File(dir, "control.db").delete() }

    val hasAccount: Boolean get() = secret.isNotBlank()

    private fun writeCaBundle(target: File) {
        val sb = StringBuilder()
        val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        for (alias in store.aliases()) {
            if (!alias.startsWith("system:")) continue
            val cert = store.getCertificate(alias) as? X509Certificate ?: continue
            sb.append("-----BEGIN CERTIFICATE-----\n")
            sb.append(Base64.encodeToString(cert.encoded, Base64.NO_WRAP).chunked(64).joinToString("\n"))
            sb.append("\n-----END CERTIFICATE-----\n")
        }
        if (sb.isNotEmpty()) target.writeText(sb.toString())
    }

    companion object {
        private val iso3 by lazy { Locale.getISOCountries().mapNotNull { a2 -> runCatching { Locale("", a2).getISO3Country().uppercase() to a2 }.getOrNull() }.toMap() }
        fun alpha2(c: String): String = if (c.length == 3) iso3[c.uppercase()] ?: c else c.uppercase()
    }
}
