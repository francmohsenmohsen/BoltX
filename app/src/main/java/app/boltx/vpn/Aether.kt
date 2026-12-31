package app.boltx.vpn

import android.content.Context
import java.io.File

/** The «اتر» sheet's settings; every one is a flag of the shipped Aether engine (arman-v2.5.0-1 --help). */
data class AetherOptions(
    /** masque | gool (WireGuard WARP inside MASQUE: another exit) | mim (MASQUE in MASQUE) | wg (classic WireGuard). */
    val protocol: String = "masque",
    /** MASQUE transport: h3 (QUIC) or h2 (HTTP/2 over TCP). */
    val transport: String = "h3",
    /** turbo | balanced | thorough | verified | ironclad. */
    val scan: String = "turbo",
    /** "" (engine's) | off | light | firewall | balanced | gfw | aggressive. */
    val noize: String = "firewall",
    /** v4 | v6 | both. */
    val ip: String = "v4",
    /** A fixed gateway ip:port ("" = scan). */
    val peer: String = "",
    /** --masque-sni: one name, a comma list, or auto ("" = not passed). */
    val sni: String = "",
    /** Split the TLS ClientHello (HTTP/2 transport only). */
    val fragment: Boolean = false,
    /** Resolvers inside the tunnel. */
    val dns: String = "1.1.1.1,1.0.0.1",
    /** --handshake-via: a region (DE…) or a socks5:// / http:// URL; HTTP/3 over IPv4/both only. */
    val handshakeVia: String = "",
    /** --opener auto | stun | quic-v2 | off ("" = not passed). */
    val opener: String = "",
    /** --ech auto ("" = off). */
    val ech: String = "",
    /** --nat64 for gool: auto | US | FI | GB | NL ("" = not passed). */
    val nat64: String = "",
    /** --startup-secs (0 = engine default). */
    val startupSecs: Int = 0,
    val quickReconnect: Boolean = true,
) {
    /** Short name for the one log line per attempt. */
    fun label(): String = buildString {
        append(protocol.uppercase())
        if (protocol != "wg") append(if (transport == "h2") " H2" else " H3")
        if (peer.isNotBlank()) append(" peer $peer")
        if (sni.isNotBlank()) append(" SNI $sni")
        append(" scan $scan ip $ip")
        if (noize.isNotBlank()) append(" noize $noize")
        if (handshakeVia.isNotBlank()) append(" via $handshakeVia")
        if (fragment) append(" fragment")
        if (nat64.isNotBlank()) append(" nat64 $nat64")
        if (ech.isNotBlank()) append(" ECH")
    }

    companion object {
        val protocols = setOf("masque", "gool", "mim", "wg")
        val scans = setOf("turbo", "balanced", "thorough", "verified", "ironclad")
        val noizes = setOf("", "off", "light", "firewall", "balanced", "gfw", "aggressive")
        val ips = setOf("v4", "v6", "both")
        val openers = setOf("", "auto", "stun", "quic-v2", "off")
        val nat64s = setOf("", "auto", "US", "FI", "GB", "NL")
        val DEFAULT_SNIS = listOf("chat.openai.com", "ws.chatgpt.com", "android.chat.openai.com", "tcr9i.chat.openai.com",
            "chess.com", "cloudflareinsights.com", "grok.com", "elsevier.com", "app.hubspot.com")
        const val DEFAULT_SNI = "android.chat.openai.com"
        const val AUTO_PEER = "162.159.199.2:4443"
        private val viaRx = Regex("""^([A-Za-z]{2}|(socks5|http)://\S+)$""")

        fun from(v: (String) -> String) = AetherOptions(
            protocol = v("protocol").takeIf { it in protocols } ?: "masque",
            transport = if (v("transport") == "h2") "h2" else "h3",
            scan = v("scan").takeIf { it in scans } ?: "turbo",
            noize = v("noize").takeIf { it in noizes } ?: "firewall",
            ip = v("ip").takeIf { it in ips } ?: "v4",
            peer = v("peer").trim(),
            sni = v("sni").trim().let { if (it == "auto" || it.isEmpty()) it else it.split(',', ' ', '\n').filter { n -> n.isNotBlank() }.joinToString(",") },
            fragment = v("fragment") == "true",
            dns = v("dns").split(',', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",").ifBlank { "1.1.1.1,1.0.0.1" },
            handshakeVia = v("handshakeVia").trim().let { if (viaRx.matches(it)) (if (it.length == 2) it.uppercase() else it) else "" },
            opener = v("opener").takeIf { it in openers } ?: "",
            ech = if (v("ech") == "auto") "auto" else "",
            nat64 = v("nat64").takeIf { it in nat64s } ?: "",
            startupSecs = v("startupSecs").toIntOrNull()?.coerceIn(5, 120) ?: 20,
            quickReconnect = v("quickReconnect") != "false",
        )

        /** The SNI list of the sheet (one per line), default list when empty. */
        fun sniList(raw: String): List<String> =
            raw.split('\n', ',', ' ').map { it.trim() }.filter { it.matches(Regex("""[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")) }.distinct()
                .ifEmpty { DEFAULT_SNIS }

        /**
         * The «خودکار» order: saved winner first (if any), then H3 + fixed peer + SNI + turbo + firewall, the same through
         * the handshake helper DE, HTTP/2 with fragment, gool with NAT64 auto. [snis] = names to use, rotated one per
         * attempt when [rotate] (else always the first). Every attempt carries the startup cap.
         */
        fun autoAttempts(base: AetherOptions, snis: List<String>, rotate: Boolean, winner: String?): List<Pair<String, AetherOptions>> {
            var i = 0
            fun next(): String = if (snis.isEmpty()) "" else if (rotate) snis[(i++) % snis.size] else snis[0]
            val h3 = { s: String -> base.copy(protocol = "masque", transport = "h3", peer = AUTO_PEER, sni = s, scan = "turbo",
                ip = "v4", noize = "firewall", fragment = false, handshakeVia = "", nat64 = "") }
            val list = mutableListOf(
                "h3" to h3(next()),
                "h3-de" to h3(next()).copy(handshakeVia = "DE"),
                "h2" to base.copy(protocol = "masque", transport = "h2", peer = "", sni = next(), fragment = true, handshakeVia = "", nat64 = ""),
                "gool" to base.copy(protocol = "gool", transport = "h3", peer = "", sni = "", fragment = false, handshakeVia = "", nat64 = base.nat64.ifBlank { "auto" }),
            )
            winner?.let { w -> list.indexOfFirst { it.first == w }.takeIf { it > 0 }?.let { list.add(0, list.removeAt(it)) } }
            return list
        }
    }
}

/**
 * Command line for the shipped Aether build (arman-org/Aether arman-v2.5.0-1, the engine the Foxx core also runs):
 * every question the engine would ask has its flag here, so it never waits on a terminal.
 */
object AetherArgs {
    fun build(bin: String, dir: String, port: Int, o: AetherOptions): List<String> {
        val a = mutableListOf(bin, "--bind", "127.0.0.1:$port", "--config", "$dir/aether.toml",
            if (o.quickReconnect) "--quick-reconnect" else "--no-quick-reconnect")
        a += when (o.protocol) { "gool" -> "--gool"; "mim" -> "--mim"; "wg" -> "--wg"; else -> "--masque" }
        val masque = o.protocol != "wg"
        if (masque) a += if (o.transport == "h2") "--h2" else "--h3"
        a += listOf("--scan", o.scan)
        a += listOf("--ip", o.ip)
        if (o.noize.isNotBlank()) a += listOf("--noize", o.noize)
        if (o.peer.isNotBlank()) a += listOf("--peer", o.peer)
        if (o.sni.isNotBlank() && masque) a += listOf("--masque-sni", o.sni)
        // The helper makes the HTTP/3 handshake only; the engine refuses it with HTTP/2 and IPv6-only.
        if (o.handshakeVia.isNotBlank() && masque && o.transport == "h3" && o.ip != "v6") a += listOf("--handshake-via", o.handshakeVia)
        if (o.opener.isNotBlank() && masque && o.transport == "h3") a += listOf("--opener", o.opener)
        if (o.fragment && masque && o.transport == "h2") a += "--fragment"
        if (o.ech.isNotBlank() && masque) a += listOf("--ech", o.ech)
        if (o.nat64.isNotBlank() && o.protocol == "gool") a += listOf("--nat64", o.nat64)
        if (o.startupSecs > 0) a += listOf("--startup-secs", o.startupSecs.toString())
        a += listOf("--dns", o.dns)
        return a
    }

    /** One line of the engine's log that says its SOCKS5 is up (the engine's own words). */
    fun isListening(line: String) = line.contains("socks5 server listening", ignoreCase = true)

    /** The exit the engine reports (e.g. «masque exit: 104.28.201.159, US via PDX, …»). */
    fun exitOf(line: String): String? = Regex("""exit:\s*([0-9a-fA-F:.]+),\s*([A-Z]{2})""").find(line)?.let { "${it.groupValues[2]} ${it.groupValues[1]}" }
}

/**
 * Aether (github.com/CluvexStudio/Aether, AGPL-3.0) as built by arman-org/Aether (release arman-v2.5.0-1, without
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
