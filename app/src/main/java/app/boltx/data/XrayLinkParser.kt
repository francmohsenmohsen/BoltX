package app.boltx.data

import java.net.URLDecoder

/** One Xray server entry, parsed at UI level only (no connection yet). */
data class XrayServer(
    val id: String,
    val protocol: String,   // VLESS, VMESS, TROJAN, SS
    val remark: String,
    val host: String,
    val port: Int,
    val network: String,    // tcp, ws, grpc, xhttp, ...
    val security: String,   // tls, reality, none
    val countryCode: String?,
    val subscription: String?, // null = manual
    val raw: String,
    val pingMs: Int? = null,   // real delay through Xray; null = untested, -1 = timeout
    val tcpMs: Int? = null,    // TCPing; null = untested, -1 = timeout
)

object XrayLinkParser {

    /** Parses clipboard text: one or many share links, or a base64 subscription body. */
    fun parseAny(text: String, subscription: String? = null): List<XrayServer> {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) parseJsonConfigs(trimmed, subscription).let { if (it.isNotEmpty()) return it }
        val direct = splitLinks(trimmed).mapNotNull { parseLine(it, subscription) }
        if (direct.isNotEmpty()) return direct
        // Maybe a base64 subscription body.
        val decoded = b64(trimmed.replace("\n", "").replace("\r", "").replace(" ", "")) ?: return emptyList()
        return decoded.lines().mapNotNull { parseLine(it.trim(), subscription) }
    }

    private val linkStart = Regex("(?i)(?<![a-z0-9])(vless|vmess|trojan|ss)://")

    /** Splits text that holds several links (one per line, or pasted back to back) at each link's scheme. */
    fun splitLinks(text: String): List<String> {
        val starts = linkStart.findAll(text).map { it.range.first }.toList()
        return starts.mapIndexed { i, st -> text.substring(st, if (i + 1 < starts.size) starts[i + 1] else text.length).trim() }
            .map { it.lineSequence().first().trim() }
            .filter { it.isNotEmpty() }
    }

    /** The link with its remark replaced (vmess keeps it inside the JSON as "ps"). */
    fun withRemark(raw: String, remark: String): String {
        if (remark.isBlank()) return raw
        if (isJson(raw)) return runCatching { org.json.JSONObject(raw).put("remarks", remark).toString() }.getOrDefault(raw)
        if (raw.startsWith("vmess://", true)) {
            val json = b64(raw.substringAfter("://").substringBefore('#')) ?: return raw
            return runCatching {
                val o = org.json.JSONObject(json).put("ps", remark)
                "vmess://" + java.util.Base64.getEncoder().encodeToString(o.toString().toByteArray())
            }.getOrDefault(raw)
        }
        return raw.substringBefore('#') + "#" + java.net.URLEncoder.encode(remark, "UTF-8").replace("+", "%20")
    }

    /** What makes two links the same server, ignoring the remark. */
    fun identity(raw: String): String {
        if (isJson(raw)) return runCatching { org.json.JSONObject(raw).apply { remove("remarks") }.toString() }.getOrDefault(raw)
        if (raw.startsWith("vmess://", true)) {
            val json = b64(raw.substringAfter("://").substringBefore('#')) ?: return raw
            return runCatching { org.json.JSONObject(json).apply { remove("ps") }.toString() }.getOrDefault(raw)
        }
        return raw.substringBefore('#').trim()
    }

    fun parseLine(line: String, subscription: String? = null): XrayServer? = try {
        when {
            line.startsWith("vless://", true) -> parseUriStyle(line, "VLESS", subscription)
            line.startsWith("trojan://", true) -> parseUriStyle(line, "TROJAN", subscription)
            line.startsWith("vmess://", true) -> parseVmess(line, subscription)
            line.startsWith("ss://", true) -> parseSs(line, subscription)
            isJson(line) -> parseJsonConfig(org.json.JSONObject(line), subscription)
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    /** A full Xray JSON config (one profile) rather than a share link. */
    fun isJson(raw: String) = raw.trimStart().startsWith("{")

    private val proxyProtocols = setOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard", "hysteria")

    /** A full Xray config, or an array of them (a JSON subscription): one profile per config, named by "remarks". */
    fun parseJsonConfigs(text: String, subscription: String?): List<XrayServer> = try {
        // One config, an array of them, or several configs back to back (e.g. an exported group, one per line).
        val tok = org.json.JSONTokener(text)
        val items = mutableListOf<org.json.JSONObject>()
        while (tok.nextClean() != 0.toChar()) {
            tok.back()
            when (val v = tok.nextValue()) {
                is org.json.JSONArray -> (0 until v.length()).mapNotNullTo(items) { v.optJSONObject(it) }
                is org.json.JSONObject -> items += v
            }
        }
        items.mapNotNull { runCatching { parseJsonConfig(it, subscription) }.getOrNull() }
    } catch (_: Exception) {
        emptyList()
    }

    /** The first proxy outbound of a JSON config, or null when it has none. */
    fun firstProxy(cfg: org.json.JSONObject): org.json.JSONObject? {
        val outs = cfg.optJSONArray("outbounds") ?: return null
        return (0 until outs.length()).mapNotNull { outs.optJSONObject(it) }.firstOrNull { it.optString("protocol") in proxyProtocols }
    }

    private fun parseJsonConfig(cfg: org.json.JSONObject, sub: String?): XrayServer? {
        val proxy = firstProxy(cfg) ?: return null
        val st = proxy.optJSONObject("settings") ?: org.json.JSONObject()
        val legacy = st.optJSONArray("vnext") ?: st.optJSONArray("servers")
        val ep = legacy?.optJSONObject(0) ?: st
        var host = ep.optString("address"); var port = ep.optInt("port")
        if (host.isBlank()) st.optJSONArray("peers")?.optJSONObject(0)?.optString("endpoint")?.let { e ->
            host = e.substringBeforeLast(':').trim('[', ']'); port = e.substringAfterLast(':').toIntOrNull() ?: 0
        }
        val ss = proxy.optJSONObject("streamSettings")
        val remark = cfg.optString("remarks").ifBlank { host }
        val proto = proxy.optString("protocol").let { if (it == "shadowsocks") "SS" else it.uppercase() }
        return XrayServer(
            id = "JSON-$host-$port-${remark.hashCode()}",
            protocol = proto, remark = remark, host = host, port = port,
            network = ss?.optString("network")?.ifBlank { null } ?: "tcp", security = ss?.optString("security")?.ifBlank { null } ?: "none",
            countryCode = guessCountry(remark), subscription = sub, raw = cfg.toString(),
        )
    }

    private fun splitFragment(s: String): Pair<String, String> {
        val i = s.indexOf('#')
        return if (i < 0) s to "" else s.substring(0, i) to decode(s.substring(i + 1))
    }

    private fun parseQuery(q: String): Map<String, String> =
        q.split('&').filter { it.contains('=') }.associate {
            val k = it.substringBefore('=')
            k.lowercase() to decode(it.substringAfter('='))
        }

    private fun hostPort(hp: String): Pair<String, Int> {
        if (hp.startsWith("[")) { // IPv6
            val end = hp.indexOf(']')
            return hp.substring(1, end) to hp.substring(end + 2).toInt()
        }
        val i = hp.lastIndexOf(':')
        return hp.substring(0, i) to hp.substring(i + 1).trimEnd('/').toInt()
    }

    private fun parseUriStyle(line: String, proto: String, sub: String?): XrayServer? {
        val (body, remark) = splitFragment(line.substringAfter("://"))
        val beforeQ = body.substringBefore('?')
        val query = if (body.contains('?')) parseQuery(body.substringAfter('?')) else emptyMap()
        val hp = beforeQ.substringAfterLast('@').trimEnd('/')
        val (host, port) = hostPort(hp)
        val net = query["type"] ?: "tcp"
        val sec = query["security"] ?: if (proto == "TROJAN") "tls" else "none"
        return XrayServer(
            id = "${proto}-${host}-${port}-${remark.hashCode()}",
            protocol = proto, remark = remark.ifBlank { host }, host = host, port = port,
            network = net, security = sec, countryCode = guessCountry(remark), subscription = sub, raw = line,
        )
    }

    private fun parseVmess(line: String, sub: String?): XrayServer? {
        val json = b64(line.substringAfter("://").substringBefore('#')) ?: return null
        fun field(name: String): String? {
            val r = Regex("\"$name\"\\s*:\\s*(\"((?:[^\"\\\\]|\\\\.)*)\"|(-?\\d+))")
            val m = r.find(json) ?: return null
            return m.groups[2]?.value ?: m.groups[3]?.value
        }
        val host = field("add") ?: return null
        val port = field("port")?.toIntOrNull() ?: return null
        val remark = unescapeJson(field("ps") ?: host)
        val tls = field("tls").orEmpty()
        return XrayServer(
            id = "VMESS-$host-$port-${remark.hashCode()}",
            protocol = "VMESS", remark = remark, host = host, port = port,
            network = field("net") ?: "tcp", security = tls.ifBlank { "none" },
            countryCode = guessCountry(remark), subscription = sub, raw = line,
        )
    }

    private fun parseSs(line: String, sub: String?): XrayServer? {
        val (body0, remark) = splitFragment(line.substringAfter("://"))
        val body = body0.substringBefore('?').substringBefore("/?")
        val hostPart = if (body.contains('@')) body.substringAfterLast('@')
        else (b64(body) ?: return null).substringAfterLast('@')
        val (host, port) = hostPort(hostPart)
        return XrayServer(
            id = "SS-$host-$port-${remark.hashCode()}",
            protocol = "SS", remark = remark.ifBlank { host }, host = host, port = port,
            network = "tcp", security = "none", countryCode = guessCountry(remark), subscription = sub, raw = line,
        )
    }

    private fun decode(s: String): String = try { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") } catch (_: Exception) { s }

    private fun unescapeJson(s: String): String {
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                if (n == 'u' && i + 5 < s.length) { sb.append(s.substring(i + 2, i + 6).toInt(16).toChar()); i += 6; continue }
                sb.append(when (n) { 'n' -> '\n'; 't' -> '\t'; else -> n }); i += 2; continue
            }
            sb.append(c); i++
        }
        return sb.toString()
    }

    /** Lenient base64 / base64url decode (padding optional). Pure Kotlin so it works on every API level and in JVM tests. */
    fun b64(input: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val clean = input.trim().replace('-', '+').replace('_', '/').trimEnd('=')
        if (clean.isEmpty() || clean.any { alphabet.indexOf(it) < 0 }) return null
        val out = java.io.ByteArrayOutputStream()
        var buf = 0; var bits = 0
        for (ch in clean) {
            buf = (buf shl 6) or alphabet.indexOf(ch); bits += 6
            if (bits >= 8) { bits -= 8; out.write((buf shr bits) and 0xFF) }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private val nameHints = listOf(
        "germany" to "de", "deutsch" to "de", "آلمان" to "de", "netherlands" to "nl", "holland" to "nl", "هلند" to "nl",
        "united states" to "us", "usa" to "us", "america" to "us", "آمریکا" to "us", "turkey" to "tr", "türkiye" to "tr", "ترکیه" to "tr",
        "france" to "fr", "فرانسه" to "fr", "finland" to "fi", "فنلاند" to "fi", "japan" to "jp", "ژاپن" to "jp",
        "united kingdom" to "gb", "england" to "gb", "london" to "gb", "انگلیس" to "gb", "canada" to "ca", "کانادا" to "ca",
        "sweden" to "se", "سوئد" to "se", "singapore" to "sg", "سنگاپور" to "sg", "emirates" to "ae", "dubai" to "ae", "امارات" to "ae",
        "russia" to "ru", "روسیه" to "ru", "poland" to "pl", "لهستان" to "pl", "austria" to "at", "اتریش" to "at",
        "armenia" to "am", "ارمنستان" to "am", "iran" to "ir", "ایران" to "ir", "hong kong" to "hk", "هنگ کنگ" to "hk",
    )

    /** Country from a flag emoji, an ISO-ish token like "NL-02", or a name in the remark. */
    fun guessCountry(remark: String): String? {
        val cps = remark.codePoints().toArray()
        for (i in 0 until cps.size - 1) {
            val a = cps[i]; val b = cps[i + 1]
            if (a in 0x1F1E6..0x1F1FF && b in 0x1F1E6..0x1F1FF) {
                return "${'a' + (a - 0x1F1E6)}${'a' + (b - 0x1F1E6)}"
            }
        }
        val low = remark.lowercase()
        nameHints.firstOrNull { low.contains(it.first) }?.let { return it.second }
        Regex("(?:^|[^a-z])([a-z]{2})(?:[-_ ]?\\d|$)").find(low)?.groupValues?.get(1)?.let { code ->
            if (code in Countries.knownCodes) return code
        }
        return null
    }
}
