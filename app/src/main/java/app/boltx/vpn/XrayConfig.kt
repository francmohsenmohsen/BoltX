package app.boltx.vpn

import app.boltx.data.XrayLinkParser
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/** Settings that shape a generated Xray config (values come from the per-core settings sheet). */
data class XrayTuning(
    val fingerprint: String = "chrome",
    val fragment: Boolean = true,
    val fragLength: String = "10-20",
    val fragInterval: String = "10-20",
    val mux: Boolean = false,
    val allowInsecure: Boolean = false,
    val bypassIran: Boolean = true,
)

/** A registered WARP device (free account) plus the user's WARP tuning. */
data class WarpProfile(
    val privateKey: String,
    val peerPublicKey: String,
    val addressV4: String,
    val addressV6: String?,
    val reserved: List<Int>,
    val endpoint: String = "engage.cloudflareclient.com:2408",
    val mtu: Int = 1280,
    val noise: Boolean = true,
    val ipv6: Boolean = false,
)

/**
 * Builds Xray JSON configs: one local SOCKS inbound (what hev-socks5-tunnel feeds) and a proxy outbound
 * made from a share link, or a WireGuard outbound for WARP. Pure JSON so it can be unit tested on the JVM.
 */
object XrayConfig {
    const val SOCKS_PORT = 10808
    const val TEST_URL = "https://www.gstatic.com/generate_204"

    fun forLink(raw: String, t: XrayTuning, warpFallback: WarpProfile? = null): String {
        val proxy = outboundFromLink(raw, t) ?: throw IllegalArgumentException("unsupported link")
        val extra = mutableListOf<JSONObject>()
        val sockopt = proxy.optJSONObject("streamSettings")?.let { ss ->
            ss.optJSONObject("sockopt") ?: JSONObject().also { ss.put("sockopt", it) }
        }
        if (warpFallback != null) {
            // Chain: the proxy's own connection is dialed through WARP.
            sockopt?.put("dialerProxy", "warp")
            extra += warpOutbounds(warpFallback, tag = "warp")
        } else if (t.fragment && proxy.optJSONObject("streamSettings")?.optString("security") == "tls") {
            sockopt?.put("dialerProxy", "fragment")
            extra += JSONObject()
                .put("tag", "fragment")
                .put("protocol", "freedom")
                .put("settings", JSONObject().put("fragment", JSONObject()
                    .put("packets", "tlshello").put("length", t.fragLength).put("interval", t.fragInterval)))
                .put("streamSettings", JSONObject().put("sockopt", JSONObject().put("tcpNoDelay", true)))
        }
        return full(proxy, extra, t.bypassIran)
    }

    fun forWarp(w: WarpProfile, bypassIran: Boolean): String {
        val outs = warpOutbounds(w, tag = "proxy")
        return full(outs.first(), outs.drop(1), bypassIran)
    }

    /** Config for Libv2ray.measureOutboundDelay: just the proxy outbound(s), no inbounds. */
    fun forPing(raw: String, t: XrayTuning): String? {
        outboundFromLink(raw, t) ?: return null
        val cfg = JSONObject(forLink(raw, t))
        cfg.remove("inbounds")
        cfg.remove("routing")
        return cfg.toString()
    }

    private fun full(proxy: JSONObject, extra: List<JSONObject>, bypassIran: Boolean): String {
        val outbounds = JSONArray().put(proxy)
        extra.forEach { outbounds.put(it) }
        outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        outbounds.put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        val rules = JSONArray()
        rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("geoip:private")).put("outboundTag", "direct"))
        if (bypassIran) {
            rules.put(JSONObject().put("type", "field").put("domain", JSONArray().put("geosite:category-ir").put("domain:ir")).put("outboundTag", "direct"))
            rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("geoip:ir")).put("outboundTag", "direct"))
        }
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("inbounds", JSONArray().put(JSONObject()
                .put("tag", "socks").put("listen", "127.0.0.1").put("port", SOCKS_PORT).put("protocol", "socks")
                .put("settings", JSONObject().put("auth", "noauth").put("udp", true))
                .put("sniffing", JSONObject().put("enabled", true).put("routeOnly", true)
                    .put("destOverride", JSONArray().put("http").put("tls")))))
            .put("outbounds", outbounds)
            .put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
            .toString()
    }

    /** WireGuard outbound for WARP; with noise, its UDP is sent through a freedom outbound that adds junk packets. */
    fun warpOutbounds(w: WarpProfile, tag: String): List<JSONObject> {
        val addr = JSONArray().put("${w.addressV4}/32")
        if (w.ipv6 && !w.addressV6.isNullOrBlank()) addr.put("${w.addressV6}/128")
        val wg = JSONObject()
            .put("tag", tag)
            .put("protocol", "wireguard")
            .put("settings", JSONObject()
                .put("secretKey", w.privateKey)
                .put("address", addr)
                .put("peers", JSONArray().put(JSONObject()
                    .put("publicKey", w.peerPublicKey)
                    .put("endpoint", w.endpoint)
                    .put("keepAlive", 25)
                    .put("allowedIPs", JSONArray().put("0.0.0.0/0").put("::/0"))))
                .put("reserved", JSONArray(w.reserved))
                .put("mtu", w.mtu)
                .put("noKernelTun", true)
                .put("domainStrategy", if (w.ipv6) "ForceIP" else "ForceIPv4"))
        if (!w.noise) return listOf(wg)
        val noiseTag = "$tag-noise"
        wg.put("streamSettings", JSONObject().put("sockopt", JSONObject().put("dialerProxy", noiseTag)))
        val noise = JSONObject()
            .put("tag", noiseTag)
            .put("protocol", "freedom")
            .put("settings", JSONObject()
                .put("domainStrategy", "ForceIPv4")
                .put("noises", JSONArray()
                    .put(JSONObject().put("type", "rand").put("packet", "50-100").put("delay", "10-20"))
                    .put(JSONObject().put("type", "rand").put("packet", "50-100").put("delay", "10-20"))))
        return listOf(wg, noise)
    }

    // ---- share link -> outbound ----

    fun outboundFromLink(raw: String, t: XrayTuning): JSONObject? = try {
        val line = raw.trim()
        when {
            line.startsWith("vless://", true) -> uriStyle(line, "vless", t)
            line.startsWith("trojan://", true) -> uriStyle(line, "trojan", t)
            line.startsWith("vmess://", true) -> vmess(line, t)
            line.startsWith("ss://", true) -> shadowsocks(line, t)
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    private fun dec(s: String): String = try { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") } catch (_: Exception) { s }

    private fun query(q: String): Map<String, String> = q.split('&').filter { it.contains('=') }
        .associate { it.substringBefore('=').lowercase() to dec(it.substringAfter('=')) }

    private fun hostPort(hp: String): Pair<String, Int> {
        if (hp.startsWith("[")) {
            val end = hp.indexOf(']')
            return hp.substring(1, end) to hp.substring(end + 2).trimEnd('/').toInt()
        }
        val i = hp.lastIndexOf(':')
        return hp.substring(0, i) to hp.substring(i + 1).trimEnd('/').toInt()
    }

    private fun uriStyle(line: String, proto: String, t: XrayTuning): JSONObject {
        val body = line.substringAfter("://").substringBefore('#')
        val main = body.substringBefore('?')
        val q = if (body.contains('?')) query(body.substringAfter('?')) else emptyMap()
        val user = dec(main.substringBeforeLast('@'))
        val (host, port) = hostPort(main.substringAfterLast('@').trimEnd('/'))
        val settings = if (proto == "vless") {
            val u = JSONObject().put("id", user).put("encryption", q["encryption"]?.ifBlank { null } ?: "none")
            q["flow"]?.takeIf { it.isNotBlank() }?.let { u.put("flow", it) }
            JSONObject().put("vnext", JSONArray().put(JSONObject().put("address", host).put("port", port).put("users", JSONArray().put(u))))
        } else {
            JSONObject().put("servers", JSONArray().put(JSONObject().put("address", host).put("port", port).put("password", user)))
        }
        val security = q["security"]?.ifBlank { null } ?: if (proto == "trojan") "tls" else "none"
        val ss = stream(
            network = q["type"] ?: "tcp", security = security, host = q["host"], path = q["path"],
            serviceName = q["servicename"], mode = q["mode"], headerType = q["headertype"],
            sni = q["sni"] ?: q["peer"], fp = q["fp"], alpn = q["alpn"], pbk = q["pbk"], sid = q["sid"], spx = q["spx"],
            insecure = q["allowinsecure"] == "1" || q["insecure"] == "1", t = t, fallbackSni = host,
        )
        val out = JSONObject().put("tag", "proxy").put("protocol", proto).put("settings", settings).put("streamSettings", ss)
        maybeMux(out, ss, q["flow"], t)
        return out
    }

    private fun vmess(line: String, t: XrayTuning): JSONObject? {
        val js = XrayLinkParser.b64(line.substringAfter("://").substringBefore('#')) ?: return null
        val j = JSONObject(js)
        val host = j.getString("add")
        val port = j.get("port").toString().toInt()
        val user = JSONObject().put("id", j.getString("id")).put("alterId", j.opt("aid")?.toString()?.toIntOrNull() ?: 0)
            .put("security", j.optString("scy").ifBlank { "auto" })
        val settings = JSONObject().put("vnext", JSONArray().put(JSONObject().put("address", host).put("port", port).put("users", JSONArray().put(user))))
        val ss = stream(
            network = j.optString("net").ifBlank { "tcp" }, security = j.optString("tls").ifBlank { "none" },
            host = j.optString("host"), path = j.optString("path"), serviceName = j.optString("path"),
            mode = j.optString("mode").ifBlank { null }, headerType = j.optString("type"), sni = j.optString("sni").ifBlank { null },
            fp = j.optString("fp").ifBlank { null }, alpn = j.optString("alpn").ifBlank { null }, pbk = j.optString("pbk").ifBlank { null },
            sid = j.optString("sid").ifBlank { null }, spx = j.optString("spx").ifBlank { null }, insecure = false, t = t, fallbackSni = host,
        )
        val out = JSONObject().put("tag", "proxy").put("protocol", "vmess").put("settings", settings).put("streamSettings", ss)
        maybeMux(out, ss, null, t)
        return out
    }

    private fun shadowsocks(line: String, t: XrayTuning): JSONObject? {
        val body = line.substringAfter("://").substringBefore('#').substringBefore("/?").substringBefore('?')
        val (userInfo, hp) = if (body.contains('@')) {
            body.substringBeforeLast('@') to body.substringAfterLast('@')
        } else {
            val d = XrayLinkParser.b64(body) ?: return null
            d.substringBeforeLast('@') to d.substringAfterLast('@')
        }
        val creds = if (userInfo.contains(':')) dec(userInfo) else (XrayLinkParser.b64(dec(userInfo)) ?: return null)
        val method = creds.substringBefore(':')
        val password = creds.substringAfter(':')
        val (host, port) = hostPort(hp.trimEnd('/'))
        val settings = JSONObject().put("servers", JSONArray().put(JSONObject()
            .put("address", host).put("port", port).put("method", method).put("password", password)))
        return JSONObject().put("tag", "proxy").put("protocol", "shadowsocks").put("settings", settings)
            .put("streamSettings", JSONObject().put("network", "tcp"))
    }

    private fun maybeMux(out: JSONObject, ss: JSONObject, flow: String?, t: XrayTuning) {
        val net = ss.optString("network")
        if (t.mux && flow.isNullOrBlank() && ss.optString("security") != "reality" && net != "xhttp") {
            out.put("mux", JSONObject().put("enabled", true).put("concurrency", 8))
        }
    }

    private fun stream(
        network: String, security: String, host: String?, path: String?, serviceName: String?, mode: String?,
        headerType: String?, sni: String?, fp: String?, alpn: String?, pbk: String?, sid: String?, spx: String?,
        insecure: Boolean, t: XrayTuning, fallbackSni: String,
    ): JSONObject {
        val net = when (network.lowercase()) {
            "raw", "tcp", "" -> "tcp"
            "splithttp" -> "xhttp"
            "h2", "http" -> "xhttp"
            else -> network.lowercase()
        }
        val ss = JSONObject().put("network", net)
        val h = host?.takeIf { it.isNotBlank() }
        val p = path?.takeIf { it.isNotBlank() } ?: "/"
        when (net) {
            "tcp" -> if (headerType == "http") {
                ss.put("tcpSettings", JSONObject().put("header", JSONObject().put("type", "http")
                    .put("request", JSONObject().put("path", JSONArray().put(p))
                        .put("headers", JSONObject().apply { if (h != null) put("Host", JSONArray().put(h)) }))))
            }
            "ws" -> ss.put("wsSettings", JSONObject().put("path", p).apply { if (h != null) put("host", h) })
            "httpupgrade" -> ss.put("httpupgradeSettings", JSONObject().put("path", p).apply { if (h != null) put("host", h) })
            "grpc" -> ss.put("grpcSettings", JSONObject().put("serviceName", serviceName ?: "").put("multiMode", mode == "multi"))
            "xhttp" -> ss.put("xhttpSettings", JSONObject().put("path", p).put("mode", mode?.ifBlank { null } ?: "auto").apply { if (h != null) put("host", h) })
            "kcp" -> ss.put("kcpSettings", JSONObject().put("header", JSONObject().put("type", headerType?.ifBlank { null } ?: "none")))
        }
        val serverName = sni?.takeIf { it.isNotBlank() } ?: h ?: fallbackSni
        val fingerprint = fp?.takeIf { it.isNotBlank() } ?: t.fingerprint
        when (security.lowercase()) {
            "tls" -> {
                ss.put("security", "tls")
                val tls = JSONObject().put("serverName", serverName).put("fingerprint", fingerprint)
                    .put("allowInsecure", insecure || t.allowInsecure)
                alpn?.takeIf { it.isNotBlank() }?.let { a -> tls.put("alpn", JSONArray(a.split(',').map { it.trim() })) }
                ss.put("tlsSettings", tls)
            }
            "reality" -> {
                ss.put("security", "reality")
                ss.put("realitySettings", JSONObject().put("serverName", serverName).put("fingerprint", fingerprint)
                    .put("publicKey", pbk ?: "").put("shortId", sid ?: "").put("spiderX", spx ?: ""))
            }
            else -> ss.put("security", "none")
        }
        return ss
    }
}
