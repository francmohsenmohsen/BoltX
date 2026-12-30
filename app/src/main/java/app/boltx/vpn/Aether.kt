package app.boltx.vpn

import android.content.Context
import java.io.File

/** The «اتر» sheet's settings; every one is a flag of the shipped Aether engine. */
data class AetherOptions(
    /** masque | gool (WireGuard WARP inside MASQUE: another exit) | mim (MASQUE in MASQUE) | wg (classic WireGuard). */
    val protocol: String = "masque",
    /** MASQUE transport: h2 (HTTP/2 over TCP; networks that block Mozilla tend to block QUIC too) or h3 (QUIC). */
    val transport: String = "h2",
    /** turbo | balanced | thorough | verified | ironclad. */
    val scan: String = "balanced",
    /** "" (engine's) | off | light | firewall | balanced | gfw | aggressive. */
    val noize: String = "",
    /** v4 | v6 | both. */
    val ip: String = "v4",
    /** A fixed gateway ip:port ("" = scan). */
    val peer: String = "",
    /** The server name of the MASQUE handshakes ("" = the engine's own). */
    val sni: String = "",
    /** Split the TLS ClientHello (HTTP/2 transport and the WARP API calls). */
    val fragment: Boolean = false,
    /** Resolvers inside the tunnel. */
    val dns: String = "1.1.1.1,1.0.0.1",
) {
    companion object {
        val protocols = setOf("masque", "gool", "mim", "wg")
        val scans = setOf("turbo", "balanced", "thorough", "verified", "ironclad")
        val noizes = setOf("", "off", "light", "firewall", "balanced", "gfw", "aggressive")
        val ips = setOf("v4", "v6", "both")

        fun from(v: (String) -> String) = AetherOptions(
            protocol = v("protocol").takeIf { it in protocols } ?: "masque",
            transport = if (v("transport") == "h3") "h3" else "h2",
            scan = v("scan").takeIf { it in scans } ?: "balanced",
            noize = v("noize").takeIf { it in noizes } ?: "",
            ip = v("ip").takeIf { it in ips } ?: "v4",
            peer = v("peer").trim(),
            sni = v("sni").trim(),
            fragment = v("fragment") == "true",
            dns = v("dns").split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",").ifBlank { "1.1.1.1,1.0.0.1" },
        )
    }
}

/**
 * Command line for the shipped Aether build (arman-org/Aether arman-v2.4.0-1, the engine the Foxx core also runs):
 * every question the engine would ask has its flag here, so it never waits on a terminal.
 */
object AetherArgs {
    fun build(bin: String, dir: String, port: Int, o: AetherOptions): List<String> {
        val a = mutableListOf(bin, "--bind", "127.0.0.1:$port", "--config", "$dir/aether.toml", "--quick-reconnect")
        a += when (o.protocol) { "gool" -> "--gool"; "mim" -> "--mim"; "wg" -> "--wg"; else -> "--masque" }
        if (o.protocol != "wg") a += if (o.transport == "h3") "--h3" else "--h2"
        a += listOf("--scan", o.scan)
        a += listOf("--ip", o.ip)
        if (o.noize.isNotBlank()) a += listOf("--noize", o.noize)
        if (o.peer.isNotBlank()) a += listOf("--peer", o.peer)
        if (o.sni.isNotBlank() && o.protocol != "wg") a += listOf("--masque-sni", o.sni)
        if (o.fragment) a += "--fragment"
        a += listOf("--dns", o.dns)
        return a
    }

    /** One line of the engine's log that says its SOCKS5 is up (the engine's own words). */
    fun isListening(line: String) = line.contains("socks5 server listening", ignoreCase = true)

    /** The exit the engine reports (e.g. «masque exit: 104.28.201.159, US via PDX, …»). */
    fun exitOf(line: String): String? = Regex("""exit:\s*([0-9a-fA-F:.]+),\s*([A-Z]{2})""").find(line)?.let { "${it.groupValues[2]} ${it.groupValues[1]}" }
}

/**
 * Aether (github.com/CluvexStudio/Aether, AGPL-3.0) as built by arman-org/Aether (release arman-v2.4.0-1, without
 * Tor / Psiphon), shipped as libaether.so: Cloudflare WARP over MASQUE (or gool / MASQUE-in-MASQUE / WireGuard)
 * served as SOCKS5 on loopback, which Xray → TUN uses. Its identity lives in its own folder (not the Foxx core's).
 */
class Aether(private val ctx: Context) {
    private val libDir = ctx.applicationInfo.nativeLibraryDir
    private val bin = File(libDir, "libaether.so")
    val dir = File(ctx.filesDir, "aether").apply { mkdirs() }
    val available: Boolean get() = bin.exists()

    fun start(port: Int, o: AetherOptions, onLine: (String) -> Unit): NativeProc =
        NativeProc("aether", AetherArgs.build(bin.absolutePath, dir.absolutePath, port, o), dir,
            mapOf("HOME" to dir.absolutePath, "TMPDIR" to ctx.cacheDir.absolutePath, "NO_COLOR" to "1", "LD_LIBRARY_PATH" to libDir),
            unsetEnv = listOf("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "http_proxy", "https_proxy", "all_proxy"), onLine = onLine).start()

    /** A new identity next time (the old one is deleted). */
    fun reset() { dir.deleteRecursively(); dir.mkdirs() }
}
