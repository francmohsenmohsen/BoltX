package app.boltx.vpn

import org.json.JSONObject
import java.math.BigInteger
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Free Cloudflare WARP device registration (the same public endpoint the 1.1.1.1 app uses for a free account)
 * and a pure-Kotlin X25519 for the WireGuard key pair (minSdk 24 has no X25519 in the platform).
 */
object Warp {
    private const val API = "https://api.cloudflareclient.com/v0a2158/reg"

    fun register(): WarpProfile {
        val priv = ByteArray(32).also { SecureRandom().nextBytes(it) }
        clamp(priv)
        val pub = X25519.publicKey(priv)
        val tos = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        val body = JSONObject()
            .put("key", B64.encode(pub)).put("install_id", "").put("fcm_token", "")
            .put("tos", tos).put("model", "PC").put("serial_number", "").put("locale", "en_US")
        return runCatching { registerOnce(body, priv, fragment = true) }.getOrElse { e ->
            VpnBus.log("warp", "registration with a fragmented TLS hello failed (${e.message}); trying a plain one")
            registerOnce(body, priv, fragment = false)
        }
    }

    private fun registerOnce(body: JSONObject, priv: ByteArray, fragment: Boolean): WarpProfile {
        val c = open(API, fragment)
        c.requestMethod = "POST"
        c.connectTimeout = 15000; c.readTimeout = 15000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.setRequestProperty("User-Agent", "okhttp/3.12.1")
        c.setRequestProperty("CF-Client-Version", "a-6.11-2223")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        c.disconnect()
        if (code !in 200..299) throw IllegalStateException("WARP registration HTTP $code")
        VpnBus.log("warp", "free WireGuard device registered${if (fragment) " (fragmented TLS hello)" else ""}")
        return parse(text, B64.encode(priv))
    }

    /**
     * The WARP API over HTTPS with the TLS ClientHello sent in 8–16 byte pieces 2–10 ms apart (what makes the
     * registration go through on Iranian networks, per the working reference app). Host and SNI stay the same.
     */
    private fun open(url: String, fragment: Boolean): HttpURLConnection {
        val c = URL(url).openConnection() as HttpsURLConnection
        if (fragment) c.sslSocketFactory = FragmentingFactory(SSLSocketFactory.getDefault() as SSLSocketFactory)
        return c
    }

    private class FragmentingFactory(private val base: SSLSocketFactory) : SSLSocketFactory() {
        override fun getDefaultCipherSuites(): Array<String> = base.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = base.supportedCipherSuites
        private fun raw(host: String, port: Int): Socket = FragSocket().apply {
            tcpNoDelay = true
            connect(InetSocketAddress(host, port), 15000)
        }
        override fun createSocket(s: Socket?, host: String, port: Int, autoClose: Boolean): Socket =
            base.createSocket(raw(host, port), host, port, true).also { runCatching { s?.close() } }
        override fun createSocket(host: String, port: Int): Socket = base.createSocket(raw(host, port), host, port, true)
        override fun createSocket(host: String, port: Int, localHost: InetAddress?, localPort: Int): Socket = createSocket(host, port)
        override fun createSocket(host: InetAddress, port: Int): Socket = base.createSocket(raw(host.hostAddress!!, port), host.hostAddress, port, true)
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress?, localPort: Int): Socket = createSocket(address, port)
    }

    /** A plain socket whose first write (the ClientHello) leaves in small, spaced pieces. */
    private class FragSocket : Socket() {
        private var out: OutputStream? = null
        override fun getOutputStream(): OutputStream {
            out?.let { return it }
            val inner: OutputStream = super.getOutputStream()
            return object : OutputStream() {
            private var first = true
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (!first) { inner.write(b, off, len); return }
                first = false
                val rnd = java.util.Random()
                var i = 0
                while (i < len) {
                    val n = minOf(len - i, 8 + rnd.nextInt(9))
                    inner.write(b, off + i, n); inner.flush()
                    i += n
                    if (i < len) Thread.sleep(2L + rnd.nextInt(9))
                }
            }
            override fun flush() = inner.flush()
            override fun close() = inner.close()
            }.also { out = it }
        }
    }

    /**
     * Binds a WARP+ license key to the registered device (PUT /reg/{id}/account), the same call the 1.1.1.1 app
     * makes when a key is pasted. Throws with the API's message on failure.
     */
    fun applyLicense(id: String, token: String, license: String) {
        val c = open("$API/$id/account", fragment = true)
        c.requestMethod = "PUT"
        c.connectTimeout = 15000; c.readTimeout = 15000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.setRequestProperty("User-Agent", "okhttp/3.12.1")
        c.setRequestProperty("CF-Client-Version", "a-6.11-2223")
        c.setRequestProperty("Authorization", "Bearer $token")
        c.outputStream.use { it.write(JSONObject().put("license", license).toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        c.disconnect()
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).getJSONArray("errors").getJSONObject(0).getString("message") }.getOrNull()
            throw IllegalStateException("WARP+ key rejected: ${msg ?: "HTTP $code"}")
        }
    }

    fun parse(json: String, privateKeyB64: String): WarpProfile {
        val root = JSONObject(json)
        val cfg = root.getJSONObject("config")
        val peer = cfg.getJSONArray("peers").getJSONObject(0)
        val addrs = cfg.getJSONObject("interface").getJSONObject("addresses")
        val reserved = B64.decode(cfg.optString("client_id")).take(3).map { it.toInt() and 0xFF }
        return WarpProfile(
            privateKey = privateKeyB64,
            peerPublicKey = peer.getString("public_key"),
            addressV4 = addrs.getString("v4"),
            addressV6 = addrs.optString("v6").ifBlank { null },
            reserved = if (reserved.size == 3) reserved else listOf(0, 0, 0),
            id = root.optString("id"),
            token = root.optString("token"),
        )
    }

    fun toJson(w: WarpProfile): String = JSONObject()
        .put("priv", w.privateKey).put("peer", w.peerPublicKey).put("v4", w.addressV4).put("v6", w.addressV6 ?: "")
        .put("reserved", org.json.JSONArray(w.reserved)).put("id", w.id).put("token", w.token).toString()

    fun fromJson(s: String): WarpProfile? = runCatching {
        val o = JSONObject(s)
        val r = o.getJSONArray("reserved")
        WarpProfile(
            o.getString("priv"), o.getString("peer"), o.getString("v4"), o.optString("v6").ifBlank { null }, List(r.length()) { r.getInt(it) },
            id = o.optString("id"), token = o.optString("token"),
        )
    }.getOrNull()

    private fun clamp(k: ByteArray) {
        k[0] = (k[0].toInt() and 248).toByte()
        k[31] = ((k[31].toInt() and 127) or 64).toByte()
    }
}

/** RFC 7748 X25519 (Montgomery ladder over BigInteger; only used once per registration). */
object X25519 {
    private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val A24 = BigInteger.valueOf(121665)

    fun publicKey(priv: ByteArray): ByteArray = scalarMult(priv, ByteArray(32).also { it[0] = 9 })

    fun scalarMult(scalar: ByteArray, u: ByteArray): ByteArray {
        val k = scalar.copyOf()
        k[0] = (k[0].toInt() and 248).toByte()
        k[31] = ((k[31].toInt() and 127) or 64).toByte()
        val uc = u.copyOf().also { it[31] = (it[31].toInt() and 127).toByte() }
        val x1 = le(uc)
        var x2 = BigInteger.ONE; var z2 = BigInteger.ZERO
        var x3 = x1; var z3 = BigInteger.ONE
        var swap = 0
        for (t in 254 downTo 0) {
            val kt = (k[t ushr 3].toInt() ushr (t and 7)) and 1
            swap = swap xor kt
            if (swap == 1) { val a = x2; x2 = x3; x3 = a; val b = z2; z2 = z3; z3 = b }
            swap = kt
            val a = x2.add(z2).mod(P); val aa = a.multiply(a).mod(P)
            val b = x2.subtract(z2).mod(P); val bb = b.multiply(b).mod(P)
            val e = aa.subtract(bb).mod(P)
            val c = x3.add(z3).mod(P); val d = x3.subtract(z3).mod(P)
            val da = d.multiply(a).mod(P); val cb = c.multiply(b).mod(P)
            x3 = da.add(cb).pow(2).mod(P)
            z3 = x1.multiply(da.subtract(cb).pow(2)).mod(P)
            x2 = aa.multiply(bb).mod(P)
            z2 = e.multiply(aa.add(A24.multiply(e))).mod(P)
        }
        if (swap == 1) { val a = x2; x2 = x3; x3 = a; val b = z2; z2 = z3; z3 = b }
        val r = x2.multiply(z2.modPow(P.subtract(BigInteger.valueOf(2)), P)).mod(P)
        return toLe(r)
    }

    private fun le(b: ByteArray): BigInteger = BigInteger(1, b.reversedArray())

    private fun toLe(v: BigInteger): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(32)
        for (i in 0 until minOf(32, be.size)) out[i] = be[be.size - 1 - i]
        return out
    }
}

/** Minimal standard Base64 (works on API 24 and in JVM tests). */
object B64 {
    private const val A = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun encode(b: ByteArray): String {
        val sb = StringBuilder()
        var i = 0
        while (i < b.size) {
            val n = ((b[i].toInt() and 0xFF) shl 16) or
                ((if (i + 1 < b.size) b[i + 1].toInt() and 0xFF else 0) shl 8) or
                (if (i + 2 < b.size) b[i + 2].toInt() and 0xFF else 0)
            sb.append(A[(n shr 18) and 63]).append(A[(n shr 12) and 63])
            sb.append(if (i + 1 < b.size) A[(n shr 6) and 63] else '=')
            sb.append(if (i + 2 < b.size) A[n and 63] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decode(s: String): ByteArray {
        val clean = s.trim().replace('-', '+').replace('_', '/').trimEnd('=')
        val out = java.io.ByteArrayOutputStream()
        var buf = 0; var bits = 0
        for (ch in clean) {
            val v = A.indexOf(ch); if (v < 0) continue
            buf = (buf shl 6) or v; bits += 6
            if (bits >= 8) { bits -= 8; out.write((buf shr bits) and 0xFF) }
        }
        return out.toByteArray()
    }
}
