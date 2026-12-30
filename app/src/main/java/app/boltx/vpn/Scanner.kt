package app.boltx.vpn

import java.net.InetSocketAddress
import java.net.Socket
import java.security.PublicKey
import java.security.cert.X509Certificate
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.random.Random

/**
 * Finds Cloudflare WARP endpoints that answer on this network. Address pools and ports are what Cloudflare
 * serves today (MASQUE over HTTP/2: all of 162.159.198.0/24 and 162.159.199.0/24 on TCP; over HTTP/3 only the
 * first two addresses of each; WireGuard: 162.159.192-195.0/24 and 188.114.96-99.0/24).
 */
object Scanner {
    data class Hit(val host: String, val port: Int, val sni: String, val ms: Long)

    val MASQUE_PORTS = listOf(443, 500, 1701, 4500, 4443, 8443, 8095)
    /**
     * WireGuard ports: Cloudflare's documented WARP ports first (default UDP 2408, fallbacks 500 / 1701 / 4500,
     * developers.cloudflare.com/cloudflare-one/.../deployment/firewall), then the other ports WARP's ingress is known to
     * answer on. 8854 is not in Cloudflare's list and is never scanned.
     */
    val WG_DOCUMENTED_PORTS = listOf(2408, 500, 1701, 4500)
    val WG_PORTS = WG_DOCUMENTED_PORTS + listOf(
        854, 859, 864, 878, 880, 890, 891, 894, 903, 908, 928, 934, 939, 942, 943, 945, 946, 955, 968, 987, 988,
        1002, 1010, 1014, 1018, 1070, 1074, 1180, 1387, 1843, 2371, 2506, 3138, 3476, 3581, 3854, 4177, 4198, 4233,
        5279, 5956, 7103, 7152, 7156, 7281, 7559, 8319, 8742, 8886,
    )

    /** Half of the scanned endpoints use a documented port, the rest any port of [WG_PORTS]. */
    fun wgPort(rnd: Random): Int = if (rnd.nextBoolean()) WG_DOCUMENTED_PORTS[rnd.nextInt(WG_DOCUMENTED_PORTS.size)] else WG_PORTS[rnd.nextInt(WG_PORTS.size)]

    private fun budget(intensity: String, fast: Int, balanced: Int, deep: Int) =
        when (intensity) { "fast" -> fast; "deep" -> deep; else -> balanced }

    /** HTTP/2 candidates: known gateways first, then random addresses of both /24s (and their IPv6 /48s). */
    fun h2Candidates(intensity: String, ipVersion: String, rnd: Random = Random.Default): List<Pair<String, Int>> {
        val n = budget(intensity, 24, 64, 128)
        val out = LinkedHashSet<Pair<String, Int>>()
        val v4 = ipVersion != "v6"; val v6 = ipVersion != "v4"
        if (v4) listOf("162.159.199.2", "162.159.198.2", "162.159.199.1").forEach { out += it to 443 }
        if (v6) listOf("2606:4700:103::2", "2606:4700:104::2").forEach { out += it to 443 }
        if (intensity == "deep") {
            for (p in MASQUE_PORTS.drop(1)) {
                if (v4) { out += "162.159.199.2" to p; out += "162.159.198.2" to p }
                if (v6) out += "2606:4700:103::2" to p
            }
        }
        var guard = 0
        while (out.size < n && guard++ < n * 20) {
            if (v4 && (!v6 || rnd.nextInt(4) != 0)) {
                val net = if (rnd.nextBoolean()) "162.159.199" else "162.159.198"
                out += "$net.${rnd.nextInt(2, 255)}" to 443
            } else if (v6) {
                out += "2606:4700:${if (rnd.nextBoolean()) "103" else "104"}::${Integer.toHexString(rnd.nextInt(2, 0xffff))}" to 443
            }
        }
        return out.toList()
    }

    /** HTTP/3 (QUIC) answers only on four IPv4 / two IPv6 addresses, on any of the MASQUE ports. */
    fun h3Candidates(intensity: String, ipVersion: String): List<Pair<String, Int>> {
        val n = budget(intensity, 4, 10, 28)
        val hosts = buildList {
            if (ipVersion != "v6") addAll(listOf("162.159.198.1", "162.159.199.2", "162.159.198.2", "162.159.199.1"))
            if (ipVersion != "v4") addAll(listOf("2606:4700:103::1", "2606:4700:103::2"))
        }
        return MASQUE_PORTS.flatMap { p -> hosts.map { it to p } }.take(n)
    }

    /** WireGuard endpoints of WARP's published pools (IPv4 162.159.192-195.0/24, 188.114.96-99.0/24; IPv6 2606:4700:d0/d1::/48). */
    fun wgCandidates(mode: String, ipVersion: String = "v4", rnd: Random = Random.Default): List<Pair<String, Int>> {
        val m = WarpScanMode.of(mode)
        val n = m.candidates
        val v4pools = listOf("162.159.192", "162.159.193", "162.159.195", "188.114.96", "188.114.97", "188.114.98", "188.114.99")
        fun v4(): Pair<String, Int> = "${v4pools[rnd.nextInt(v4pools.size)]}.${rnd.nextInt(1, 255)}" to wgPort(rnd)
        fun v6(): Pair<String, Int> = "2606:4700:${if (rnd.nextBoolean()) "d0" else "d1"}::${Integer.toHexString(rnd.nextInt(1, 0xffff))}:${Integer.toHexString(rnd.nextInt(1, 0xffff))}" to wgPort(rnd)
        fun fill(out: LinkedHashSet<Pair<String, Int>>, size: Int, gen: () -> Pair<String, Int>) {
            var guard = 0
            while (out.size < size && guard++ < size * 20) out += gen()
        }
        val out = LinkedHashSet<Pair<String, Int>>()
        when (ipVersion) {
            // IPv6 first; IPv4 follows automatically when IPv6 does not answer on this network.
            "v6" -> { out += "2606:4700:d0::a29f:c001" to 2408; fill(out, n, ::v6); val v6n = out.size; out += "engage.cloudflareclient.com" to 2408; fill(out, v6n + n, ::v4) }
            "both" -> { out += "engage.cloudflareclient.com" to 2408; out += "2606:4700:d0::a29f:c001" to 2408; var i = 0; fill(out, n) { if (i++ % 2 == 0) v4() else v6() } }
            else -> { out += "engage.cloudflareclient.com" to 2408; fill(out, n, ::v4) }
        }
        return out.toList()
    }

    /** MASQUE scans keep their three intensities; the WARP scan modes map onto them. */
    fun masqueIntensity(mode: String): String = when (mode) {
        "turbo", "stealth", "fast" -> "fast"
        "full", "guaranteed", "deep" -> "deep"
        else -> "balanced"
    }

    /**
     * TLS probe with the given server name: succeeds when the endpoint shows the WARP key that usque pins.
     * Returns the time to the server's certificate, or null. [keyMismatch] is called when the handshake got through
     * but the endpoint showed another key.
     */
    fun probeTls(host: String, port: Int, sni: String, pinned: PublicKey?, timeoutMs: Int, keyMismatch: () -> Unit = {}): Long? {
        val start = System.nanoTime()
        var seen: PublicKey? = null
        var seenAt = 0L
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                seen = chain?.firstOrNull()?.publicKey
                seenAt = System.nanoTime()
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val raw = Socket()
        try {
            raw.soTimeout = timeoutMs
            raw.connect(InetSocketAddress(host, port), timeoutMs)
            val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
            val s = ctx.socketFactory.createSocket(raw, sni.ifBlank { host }, port, true) as SSLSocket
            s.soTimeout = timeoutMs
            val params = s.sslParameters
            if (sni.isNotBlank()) params.serverNames = listOf(SNIHostName(sni))
            runCatching { params.applicationProtocols = arrayOf("h2") }
            s.sslParameters = params
            runCatching { s.startHandshake() }
            runCatching { s.close() }
        } catch (_: Exception) {
        } finally {
            runCatching { raw.close() }
        }
        val key = seen ?: return null
        if (pinned != null && !key.encoded.contentEquals(pinned.encoded)) { keyMismatch(); return null }
        return (seenAt - start) / 1_000_000
    }

    /**
     * Probes [cands] with each server name in turn until some answer; returns the answering endpoints fastest
     * first (at most [want]). Stops early 1.5 s after the first answer once [want] were found.
     */
    fun scanH2(
        cands: List<Pair<String, Int>>, snis: List<String>, pinned: PublicKey?, want: Int,
        alive: () -> Boolean, onProgress: (String) -> Unit, keyMismatch: () -> Unit,
    ): List<Hit> {
        val pool = Executors.newFixedThreadPool(16)
        try {
            for (sni in snis.ifEmpty { listOf("") }) {
                if (!alive()) return emptyList()
                onProgress(sni)
                val cs = ExecutorCompletionService<Hit?>(pool)
                val futures = cands.map { (h, p) -> cs.submit { probeTls(h, p, sni, pinned, 2500, keyMismatch)?.let { Hit(h, p, sni, it) } } }
                val hits = mutableListOf<Hit>()
                var firstAt = 0L
                for (i in futures.indices) {
                    if (!alive()) break
                    val f = cs.poll(3000, TimeUnit.MILLISECONDS) ?: break
                    f.get()?.let { hit -> hits += hit; if (firstAt == 0L) firstAt = System.currentTimeMillis() }
                    if (hits.size >= want && System.currentTimeMillis() - firstAt > 1500) break
                }
                futures.forEach { it.cancel(true) }
                if (hits.isNotEmpty()) return hits.sortedBy { it.ms }.take(want)
            }
            return emptyList()
        } finally {
            pool.shutdownNow()
        }
    }
}
