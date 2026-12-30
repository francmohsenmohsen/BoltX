package app.boltx.vpn

import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Real checks through a core's local SOCKS5 port (BoltX's own process is excluded from the VPN, so it has to
 * dial the proxy explicitly). Hostnames are resolved remotely by the core (SOCKS5 ATYP=domain).
 */
object Probe {
    data class Trace(val ip: String, val country: String?)

    /** HTTPS GET through SOCKS; returns (milliseconds to first response line, body). */
    fun httpsGet(host: String, path: String, socksPort: Int, timeoutMs: Int = 10000): Pair<Long, String> {
        val start = System.nanoTime()
        val raw = Socket()
        raw.soTimeout = timeoutMs
        raw.connect(InetSocketAddress("127.0.0.1", socksPort), timeoutMs)
        try {
            val o = raw.getOutputStream(); val i = raw.getInputStream()
            o.write(byteArrayOf(5, 1, 0)); o.flush()
            val greet = readN(i, 2)
            require(greet[0].toInt() == 5 && greet[1].toInt() == 0) { "socks auth refused" }
            val hb = host.toByteArray()
            o.write(byteArrayOf(5, 1, 0, 3, hb.size.toByte()) + hb + byteArrayOf((443 shr 8).toByte(), (443 and 0xFF).toByte())); o.flush()
            val head = readN(i, 4)
            require(head[1].toInt() == 0) { "socks connect failed (${head[1]})" }
            when (head[3].toInt()) { 1 -> readN(i, 4 + 2); 4 -> readN(i, 16 + 2); 3 -> readN(i, (readN(i, 1)[0].toInt() and 0xFF) + 2) }
            val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, 443, true) as SSLSocket
            tls.soTimeout = timeoutMs
            tls.startHandshake()
            tls.outputStream.apply {
                write("GET $path HTTP/1.1\r\nHost: $host\r\nUser-Agent: BoltX\r\nConnection: close\r\n\r\n".toByteArray()); flush()
            }
            val reader = tls.inputStream.bufferedReader()
            val status = reader.readLine() ?: throw IllegalStateException("empty response")
            val ms = (System.nanoTime() - start) / 1_000_000
            require(status.contains(" 2") || status.contains(" 3")) { status }
            val text = runCatching { reader.readText() }.getOrDefault("")
            tls.close()
            return ms to text.substringAfter("\r\n\r\n", text)
        } finally {
            runCatching { raw.close() }
        }
    }

    /** Exit IP + country via Cloudflare's trace page (two hosts, in case one is refused by the exit). */
    fun trace(socksPort: Int): Trace? {
        for (host in listOf("www.cloudflare.com", "one.one.one.one")) {
            val t = runCatching {
                val body = httpsGet(host, "/cdn-cgi/trace", socksPort, 8000).second
                val map = body.lines().filter { it.contains('=') }.associate { it.substringBefore('=') to it.substringAfter('=') }
                map["ip"]?.let { Trace(it, map["loc"]?.lowercase()?.takeIf { l -> l.length == 2 && l != "xx" }) }
            }.getOrNull()
            if (t != null) return t
        }
        return null
    }

    /** Real request through the tunnel within [timeoutMs] in all; keeps the reason of a failure for the logs. */
    fun check(socksPort: Int, timeoutMs: Int = 6000): Result<Int> {
        val start = System.currentTimeMillis()
        val first = runCatching { httpsGet("www.gstatic.com", "/generate_204", socksPort, timeoutMs.coerceAtMost(10000)).first.toInt() }
        if (first.isSuccess) return first
        // A second, independent target: gstatic can be refused by a server's own outbound policy.
        val left = timeoutMs - (System.currentTimeMillis() - start).toInt()
        if (left < 1000) return first
        return runCatching { httpsGet("www.cloudflare.com", "/cdn-cgi/trace", socksPort, left.coerceAtMost(10000)).first.toInt() }
    }

    /** Round-trip latency of a tiny HTTPS request through the tunnel (either target), or null on failure. */
    fun latency(socksPort: Int, timeoutMs: Int = 6000): Int? = check(socksPort, timeoutMs).getOrNull()

    private fun readN(i: InputStream, n: Int): ByteArray {
        val b = ByteArray(n); var off = 0
        while (off < n) { val r = i.read(b, off, n - off); if (r < 0) throw IllegalStateException("eof"); off += r }
        return b
    }
}
