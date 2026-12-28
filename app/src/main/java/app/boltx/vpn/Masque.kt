package app.boltx.vpn

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec

/** One way to reach WARP: transport + endpoint + the server name shown in the TLS hello. */
data class WarpRoute(val method: String, val host: String, val port: Int, val sni: String = "") {
    val hostPort: String get() = if (host.contains(':')) "[$host]:$port" else "$host:$port"
    fun encode() = "$method|$hostPort|$sni"
    fun label(): String {
        val m = when (method) { "masque_h2" -> "MASQUE · HTTP/2"; "masque_h3" -> "MASQUE · HTTP/3"; else -> "WireGuard" }
        return listOf(m, hostPort, sni).filter { it.isNotBlank() }.joinToString(" · ")
    }

    companion object {
        fun decode(s: String): WarpRoute? = runCatching {
            val parts = s.split('|')
            val (h, p) = splitHostPort(parts[1])!!
            WarpRoute(parts[0], h, p, parts.getOrElse(2) { "" })
        }.getOrNull()

        fun splitHostPort(s: String): Pair<String, Int>? = runCatching {
            val t = s.trim()
            if (t.startsWith("[")) t.substring(1, t.indexOf(']')) to t.substringAfterLast("]:").toInt()
            else if (t.count { it == ':' } == 1) t.substringBefore(':') to t.substringAfter(':').toInt()
            else null
        }.getOrNull()
    }
}

/** Settings of the WARP sheet that the MASQUE engine (usque) reads. */
data class MasqueOptions(
    val mtu: Int = 1280,
    val keepaliveSec: Int = 25,
    val dns: List<String> = listOf("1.1.1.1", "1.0.0.1"),
    val tunnelV6: Boolean = false,
    val fragment: Boolean = false,
    val fragLen: String = "8-64",
    val fragInterval: String = "5-20",
    val quicNoise: Int = 2,
)

/**
 * Cloudflare WARP over MASQUE (connect-ip) through usque (github.com/Diniboy1123/usque, MIT) with BoltX's
 * small patch (TLS record fragmentation for HTTP/2, STUN packets before QUIC). usque runs as its own
 * process and exposes a SOCKS5 port.
 */
class Masque(private val ctx: Context) {
    private val bin = File(ctx.applicationInfo.nativeLibraryDir, "libusque.so")
    val dir = File(ctx.filesDir, "masque").apply { mkdirs() }
    private val cfg = File(dir, "config.json")
    private val prefs = ctx.getSharedPreferences("masque", Context.MODE_PRIVATE)

    val available: Boolean get() = bin.exists()

    private fun run(vararg args: String, timeoutMs: Long = 45000): Pair<Int?, String> {
        val p = NativeProc("usque", listOf(bin.absolutePath, "-c", cfg.absolutePath) + args, dir).start()
        val code = p.waitFor(timeoutMs)
        return code to p.lastLine
    }

    /** Registers a free WARP device with a MASQUE key (usque register), then binds the WARP+ key if one is set. */
    fun ensureAccount(license: String, onStatus: (String) -> Unit) {
        if (!available) throw IllegalStateException("MASQUE engine missing from this build")
        val applied = prefs.getString("license", "") ?: ""
        if (applied.isNotBlank() && license.isBlank()) {
            // Key removed: go back to a fresh free account.
            cfg.delete(); prefs.edit().putString("license", "").apply()
        }
        if (!cfg.exists() || runCatching { JSONObject(cfg.readText()).getString("private_key") }.isFailure) {
            onStatus("register")
            val (code, last) = run("register", "-a", "-n", "BoltX")
            if (code != 0 || !cfg.exists()) throw IllegalStateException("WARP registration failed: ${last.ifBlank { "timeout" }}")
        }
        if (license.isNotBlank() && license != applied) {
            onStatus("license")
            val (code, last) = run("account", "set", license.trim())
            if (code != 0) throw IllegalStateException("WARP+ key rejected: $last")
            run("enroll")
            prefs.edit().putString("license", license).apply()
        }
    }

    /** Re-enrolls the device key; refreshes the endpoint key Cloudflare expects us to pin. */
    fun reenroll() { run("enroll") }

    fun resetAccount() { cfg.delete(); prefs.edit().clear().apply() }

    /** The endpoint public key usque pins (from the registration answer). */
    fun pinnedKey(): PublicKey? = runCatching {
        val pem = JSONObject(cfg.readText()).getString("endpoint_pub_key")
        val b64 = pem.lines().filter { !it.startsWith("-----") }.joinToString("")
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(B64.decode(b64)))
    }.getOrNull()

    /** Starts `usque socks` on 127.0.0.1:[socksPort] for [route]. */
    fun start(route: WarpRoute, o: MasqueOptions, socksPort: Int, onLine: (String) -> Unit): NativeProc {
        val j = JSONObject(cfg.readText())
        val v6 = route.host.contains(':')
        val h2 = route.method == "masque_h2"
        val field = when { h2 && v6 -> "endpoint_h2_v6"; h2 -> "endpoint_h2_v4"; v6 -> "endpoint_v6"; else -> "endpoint_v4" }
        j.put(field, route.host)
        cfg.writeText(j.toString(2))
        val args = mutableListOf(bin.absolutePath, "-c", cfg.absolutePath)
        args += listOf("socks", "-b", "127.0.0.1", "-p", socksPort.toString(), "-P", route.port.toString(),
            "-m", o.mtu.toString(), "-k", "${o.keepaliveSec}s", "-r", "1s")
        if (route.sni.isNotBlank()) args += listOf("-s", route.sni)
        if (h2) args += "--http2"
        if (v6) args += "-6"
        if (!o.tunnelV6) args += "-S"
        o.dns.forEach { args += listOf("-d", it) }
        if (h2 && o.fragment) args += listOf("--tls-frag", o.fragLen, "--tls-frag-interval", o.fragInterval)
        if (!h2 && o.quicNoise > 0) args += listOf("--quic-noise", o.quicNoise.toString())
        return NativeProc("usque", args, dir, onLine = onLine).start()
    }
}
