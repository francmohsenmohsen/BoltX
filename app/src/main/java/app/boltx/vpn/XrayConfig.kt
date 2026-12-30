package app.boltx.vpn

import app.boltx.data.XrayLinkParser
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/**
 * Everything from the Xray settings sheet that shapes a generated config. Xray is also the router in front of
 * every other core (WARP/MASQUE, Lantern), so the DNS / routing / inbound parts apply to all of them.
 */
data class XrayTuning(
    val fingerprint: String = "chrome",
    val fpForce: Boolean = false,
    val sniOverride: String = "",
    val alpn: String = "link",
    val allowInsecure: Boolean = false,
    val fragment: Boolean = true,
    val fragPackets: String = "tlshello",
    val fragLength: String = "10-20",
    val fragInterval: String = "10-20",
    val mux: Boolean = false,
    val muxConcurrency: Int = 8,
    val xudpConcurrency: Int = 16,
    val dnsRemote: String = DEFAULT_DNS_REMOTE,
    val dnsDirect: String = "localhost",
    val blockAds: Boolean = false,
    val domainStrategy: String = "AsIs",
    val directList: List<String> = emptyList(),
    val blockList: List<String> = emptyList(),
    val sniffing: Boolean = true,
    val routeOnly: Boolean = true,
    val ipv6: Boolean = false,
    val socksPort: Int = XrayConfig.SOCKS_PORT,
    val httpPort: Int = 0,
    val allowLan: Boolean = false,
    val logLevel: String = "warning",
    val logFile: String? = null,
    val bypassIran: Boolean = true,
    /**
     * "Allow insecure" for TLS: Xray 26 removed `allowInsecure`, so the server's own certificate is pinned instead
     * (its SHA-256, fetched with Libv2ray.fetchTlsCertSha256). Returns null when the certificate could not be read.
     */
    val pinCert: ((host: String, port: Int, sni: String) -> String?)? = null,
) {
    companion object {
        /** Plain DNS to 1.1.1.1, asked through the proxy (as v2rayNG does); DoH endpoints are often blocked in Iran. */
        const val DEFAULT_DNS_REMOTE = "1.1.1.1"

        /** From the sheet's string values (defaults filled in by CoreSettingsSchema.values). */
        fun from(v: (String) -> String, bypassIran: Boolean, logFile: String?): XrayTuning {
            fun b(k: String) = v(k) == "true"
            fun i(k: String, d: Int, range: IntRange) = (v(k).toIntOrNull() ?: d).coerceIn(range)
            fun list(k: String) = v(k).lines().map { it.trim() }.filter { it.isNotEmpty() }
            return XrayTuning(
                fingerprint = v("fp").ifBlank { "chrome" },
                fpForce = b("fpForce"),
                sniOverride = v("sni").lines().firstOrNull()?.trim().orEmpty(),
                alpn = v("alpn").ifBlank { "link" },
                allowInsecure = b("insecure"),
                fragment = b("fragment"),
                fragPackets = v("fragPackets").ifBlank { "tlshello" },
                fragLength = v("fragLen").ifBlank { "10-20" },
                fragInterval = v("fragInt").ifBlank { "10-20" },
                mux = b("mux"),
                muxConcurrency = i("muxConc", 8, 1..1024),
                xudpConcurrency = i("xudpConc", 16, 1..1024),
                dnsRemote = v("dnsRemote").trim().ifBlank { DEFAULT_DNS_REMOTE },
                dnsDirect = v("dnsDirect").trim().ifBlank { "localhost" },
                blockAds = b("blockAds"),
                domainStrategy = v("domainStrategy").ifBlank { "AsIs" },
                directList = list("directList"),
                blockList = list("blockList"),
                sniffing = v("sniffing") != "false",
                routeOnly = v("routeOnly") != "false",
                ipv6 = b("ipv6"),
                socksPort = i("socksPort", XrayConfig.SOCKS_PORT, 1025..65535),
                httpPort = i("httpPort", 0, 0..65535),
                allowLan = b("allowLan"),
                logLevel = v("logLevel").ifBlank { "warning" },
                logFile = logFile,
                bypassIran = bypassIran,
            )
        }
    }
}

/** A registered WARP device (free account or WARP+ via license) plus the user's WireGuard tuning. */
data class WarpProfile(
    val privateKey: String,
    val peerPublicKey: String,
    val addressV4: String,
    val addressV6: String?,
    val reserved: List<Int>,
    val endpoint: String = "engage.cloudflareclient.com:2408",
    val mtu: Int = 1280,
    /** «مبهم‌سازی»: junk packets before the handshake (engine, light, balanced, heavy) or "off" for plain WireGuard. */
    val obfs: String = "engine",
    val ipv6: Boolean = false,
    val keepAlive: Int = 25,
    val id: String = "",
    val token: String = "",
)

/** How a proxy's own connection is dialed when it is chained. */
sealed interface Dialer {
    /** Through a WARP WireGuard outbound built into the same config. */
    data class Wg(val w: WarpProfile) : Dialer
    /** Through a local SOCKS5 port (e.g. the MASQUE engine). */
    data class Socks(val port: Int) : Dialer
}

/**
 * Builds Xray JSON configs: a local SOCKS inbound (what hev-socks5-tunnel feeds), the DNS module, routing, and a
 * proxy outbound made from a share link, a WireGuard outbound for WARP, or a SOCKS upstream for cores that run
 * as a separate process (MASQUE, Lantern). Pure JSON so it can be unit tested on the JVM.
 */
object XrayConfig {
    const val SOCKS_PORT = 10808
    const val TEST_URL = "https://www.gstatic.com/generate_204"

    fun forLink(raw: String, t: XrayTuning, via: Dialer? = null): String {
        if (XrayLinkParser.isJson(raw)) {
            require(via == null) { "a full JSON config cannot be chained" }
            return forJson(raw, t)
        }
        val proxy = outboundFromLink(raw, t) ?: throw IllegalArgumentException("unsupported link")
        val extra = mutableListOf<JSONObject>()
        val ss = proxy.optJSONObject("streamSettings")
        val sockopt = ss?.let { it.optJSONObject("sockopt") ?: JSONObject().also { o -> it.put("sockopt", o) } }
        when {
            via is Dialer.Wg -> { sockopt?.put("dialerProxy", "warp"); extra += warpOutbounds(via.w, tag = "warp") }
            via is Dialer.Socks -> { sockopt?.put("dialerProxy", "upstream"); extra += socksOutbound("upstream", via.port) }
            t.fragment && ss?.optString("security") == "tls" -> {
                sockopt?.put("dialerProxy", "fragment")
                extra += JSONObject()
                    .put("tag", "fragment")
                    .put("protocol", "freedom")
                    .put("settings", JSONObject().put("fragment", JSONObject()
                        .put("packets", t.fragPackets).put("length", t.fragLength).put("interval", t.fragInterval)))
                    .put("streamSettings", JSONObject().put("sockopt", JSONObject().put("tcpNoDelay", true)))
            }
        }
        return full(proxy, extra, t)
    }

    /** WARP over WireGuard; with [chainLink] the WireGuard UDP itself goes through that Xray config. */
    fun forWarp(w: WarpProfile, t: XrayTuning, chainLink: String? = null): String {
        val outs = warpOutbounds(w, tag = "proxy", dialVia = if (chainLink != null) "chain" else null).toMutableList()
        if (chainLink != null) {
            val hop = outboundFromLink(chainLink, t) ?: throw IllegalArgumentException("unsupported link")
            hop.put("tag", "chain")
            outs += hop
        }
        return full(outs.first(), outs.drop(1), t)
    }

    /** Xray in front of a core that exposes a local SOCKS5 port: routing, DNS and Iran bypass stay in Xray. */
    fun forSocksUpstream(port: Int, t: XrayTuning): String = full(socksOutbound("proxy", port), emptyList(), t)

    /** Config for Libv2ray.measureOutboundDelay: just the proxy outbound(s), no inbounds. */
    fun forPing(raw: String, t: XrayTuning): String? {
        if (XrayLinkParser.isJson(raw)) return runCatching { jsonPing(raw, t) }.getOrNull()
        outboundFromLink(raw, t) ?: return null
        val cfg = JSONObject(forLink(raw, t.copy(bypassIran = false, blockAds = false)))
        cfg.remove("inbounds")
        cfg.remove("routing")
        cfg.remove("dns")
        return cfg.toString()
    }

    private fun socksOutbound(tag: String, port: Int) = JSONObject()
        .put("tag", tag).put("protocol", "socks")
        .put("settings", JSONObject().put("address", "127.0.0.1").put("port", port))

    private fun isIpRule(s: String) = s.startsWith("geoip:") || Regex("^[0-9a-fA-F:.]+(/\\d+)?$").matches(s) && (s.contains('.') || s.contains(':'))

    private fun full(proxy: JSONObject, extra: List<JSONObject>, t: XrayTuning): String {
        val outbounds = JSONArray().put(proxy)
        extra.forEach { outbounds.put(it) }
        // Xray 26: domainStrategy lives in sockopt, and "blackhole" is a freedom outbound with a block firewall rule.
        outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom").put("settings", JSONObject())
            .put("streamSettings", JSONObject().put("sockopt", JSONObject().put("domainStrategy", if (t.ipv6) "UseIP" else "UseIPv4"))))
        outbounds.put(JSONObject().put("tag", "block").put("protocol", "freedom")
            .put("settings", JSONObject().put("firewall", JSONArray().put(JSONObject().put("action", "block")))))
        outbounds.put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))

        val inbounds = inbounds(t)
        val inboundTags = JSONArray().apply { for (i in 0 until inbounds.length()) put(inbounds.getJSONObject(i).getString("tag")) }

        // DNS module: remote resolver through the tunnel; Iranian names through the direct resolver.
        val servers = JSONArray().put(t.dnsRemote)
        if (t.bypassIran) {
            servers.put(JSONObject().put("address", t.dnsDirect)
                .put("domains", JSONArray().put("geosite:category-ir").put("domain:ir")).put("skipFallback", true))
        }
        val dns = JSONObject().put("tag", "dns-in").put("servers", servers)
            .put("queryStrategy", if (t.ipv6) "UseIP" else "UseIPv4")

        val rules = JSONArray()
        // DNS packets from the tunnel (hev sends them to the TUN's 1.1.1.1) are answered by Xray's DNS module.
        rules.put(JSONObject().put("type", "field").put("inboundTag", inboundTags).put("port", "53").put("network", "udp").put("outboundTag", "dns-out"))
        // The DNS module's own queries (DoH to the remote resolver) go through the tunnel.
        rules.put(JSONObject().put("type", "field").put("inboundTag", JSONArray().put("dns-in")).put("outboundTag", "proxy"))
        rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("geoip:private")).put("outboundTag", "direct"))
        fun addList(list: List<String>, to: String) {
            val ips = list.filter(::isIpRule); val domains = list - ips.toSet()
            if (domains.isNotEmpty()) rules.put(JSONObject().put("type", "field").put("domain", JSONArray(domains)).put("outboundTag", to))
            if (ips.isNotEmpty()) rules.put(JSONObject().put("type", "field").put("ip", JSONArray(ips)).put("outboundTag", to))
        }
        addList(t.blockList, "block")
        if (t.blockAds) rules.put(JSONObject().put("type", "field").put("domain", JSONArray().put("geosite:category-ads-all")).put("outboundTag", "block"))
        addList(t.directList, "direct")
        if (t.bypassIran) {
            rules.put(JSONObject().put("type", "field").put("domain", JSONArray().put("geosite:category-ir").put("domain:ir")).put("outboundTag", "direct"))
            rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("geoip:ir")).put("outboundTag", "direct"))
        }
        if (!t.ipv6) rules.put(JSONObject().put("type", "field").put("ip", JSONArray().put("::/0")).put("outboundTag", "block"))

        return JSONObject()
            .put("log", log(t))
            .put("dns", dns)
            .put("inbounds", inbounds)
            .put("outbounds", outbounds)
            .put("routing", JSONObject().put("domainStrategy", t.domainStrategy).put("rules", rules))
            .toString()
    }

    private fun log(t: XrayTuning): JSONObject {
        val log = JSONObject().put("loglevel", t.logLevel)
        t.logFile?.let { if (t.logLevel != "none") log.put("error", it) }
        return log
    }

    /** BoltX's own inbounds: the SOCKS port hev-socks5-tunnel feeds (tag "socks"), plus an optional HTTP port. */
    private fun inbounds(t: XrayTuning): JSONArray {
        val listen = if (t.allowLan) "0.0.0.0" else "127.0.0.1"
        val sniff = JSONObject().put("enabled", t.sniffing).put("routeOnly", t.routeOnly)
            .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
        val inbounds = JSONArray().put(JSONObject()
            .put("tag", "socks").put("listen", listen).put("port", t.socksPort).put("protocol", "socks")
            .put("settings", JSONObject().put("auth", "noauth").put("udp", true))
            .put("sniffing", sniff))
        if (t.httpPort in 1..65535 && t.httpPort != t.socksPort) {
            inbounds.put(JSONObject().put("tag", "http").put("listen", listen).put("port", t.httpPort).put("protocol", "http")
                .put("sniffing", JSONObject(sniff.toString())))
        }
        return inbounds
    }

    // ---- full JSON config (imported, or one element of a JSON subscription) ----

    /**
     * Runs a user's full Xray config as it is (outbounds, balancers, loopback hops, observatory, routing, DNS), with
     * three changes: legacy "vnext"/"servers" settings become the flat form Xray 26 requires, the config's own
     * inbounds are replaced by BoltX's SOCKS inbound (the port hev-socks5-tunnel feeds), and the log goes to BoltX.
     */
    fun forJson(raw: String, t: XrayTuning): String {
        val cfg = JSONObject(raw)
        cfg.remove("remarks")
        val outs = cfg.optJSONArray("outbounds") ?: throw IllegalArgumentException("config has no outbounds")
        for (i in 0 until outs.length()) outs.optJSONObject(i)?.let { flatten(it, t) }
        cfg.put("inbounds", inbounds(t))
        cfg.put("log", log(t))
        return cfg.toString()
    }

    /**
     * Delay test of a full JSON config as it really runs: the whole converted config (balancers, loopback hops,
     * observatory, routing) with BoltX's SOCKS inbound on [port]; the caller fetches generate_204 through it.
     * The one-outbound form (measureOutboundDelay) breaks configs whose proxy is reached through loopback hops.
     */
    fun forJsonTest(raw: String, t: XrayTuning, port: Int): String =
        forJson(raw, t.copy(socksPort = port, httpPort = 0, allowLan = false, logFile = null, logLevel = "warning"))

    /** False for entries with no real server (subscription info lines such as remaining quota point at 127.0.0.1). */
    fun hasUsableProxy(raw: String): Boolean = runCatching {
        val outs = JSONObject(raw).optJSONArray("outbounds") ?: return false
        (0 until outs.length()).mapNotNull { outs.optJSONObject(it) }.any { o ->
            if (o.optString("protocol") !in XrayLinkParser.proxyProtocols) return@any false
            val st = o.optJSONObject("settings") ?: return@any false
            val ep = (st.optJSONArray("vnext") ?: st.optJSONArray("servers"))?.optJSONObject(0) ?: st
            val host = ep.optString("address").ifBlank {
                st.optJSONArray("peers")?.optJSONObject(0)?.optString("endpoint")?.substringBeforeLast(':')?.trim('[', ']').orEmpty()
            }
            host.isNotBlank() && host != "0.0.0.0" && host != "::" && host != "::1" && host != "localhost" && !host.startsWith("127.")
        }
    }.getOrDefault(false)

    /** Delay-test config for a full JSON config: its first proxy outbound first (plus the rest for dialer chains), no inbounds/routing. */
    private fun jsonPing(raw: String, t: XrayTuning): String? {
        val cfg = JSONObject(forJson(raw, t))
        val outs = cfg.getJSONArray("outbounds")
        val proxy = XrayLinkParser.firstProxy(cfg) ?: return null
        cfg.put("outbounds", JSONArray(listOf(proxy) + (0 until outs.length()).map { outs.getJSONObject(it) }.filter { it !== proxy }))
        listOf("inbounds", "routing", "dns", "observatory", "burstObservatory").forEach { cfg.remove(it) }
        return cfg.toString()
    }

    /** Legacy nested outbound settings -> Xray 26's flat settings; "allowInsecure" -> certificate pin (as for links). */
    private fun flatten(o: JSONObject, t: XrayTuning) {
        o.remove("mux") // ignored by Xray 26; multiplexing lives in settings.multiplex
        if (o.optString("protocol") == "blackhole") { // deprecated in Xray 26: freedom with a block rule, same tag
            o.put("protocol", "freedom").put("settings", JSONObject().put("firewall", JSONArray().put(JSONObject().put("action", "block"))))
        }
        val proto = o.optString("protocol")
        val st = o.optJSONObject("settings")
        if (st != null) {
            val legacy = st.optJSONArray("vnext") ?: st.optJSONArray("servers")
            val first = legacy?.optJSONObject(0)
            if (first != null && proto in setOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http")) {
                st.remove("vnext"); st.remove("servers")
                val users = first.optJSONArray("users")
                first.keys().forEach { k -> if (k != "users") st.put(k, first.get(k)) }
                users?.optJSONObject(0)?.let { u -> u.keys().forEach { k -> st.put(k, u.get(k)) } }
                st.remove("alterId")
                if (proto == "vless") st.remove("security")
                if (st.optString("flow", "x").isEmpty()) st.remove("flow")
            }
        }
        val tls = o.optJSONObject("streamSettings")?.optJSONObject("tlsSettings") ?: return
        if (tls.has("allowInsecure")) {
            val insecure = tls.optBoolean("allowInsecure")
            tls.remove("allowInsecure")
            if ((insecure || t.allowInsecure) && !tls.has("pinnedPeerCertSha256") && st != null) {
                val host = st.optString("address"); val port = st.optInt("port", 443)
                t.pinCert?.invoke(host, port, tls.optString("serverName").ifBlank { host })?.let { tls.put("pinnedPeerCertSha256", it) }
            }
        }
    }

    /** WireGuard outbound for WARP; with noise, its UDP is sent through a freedom outbound that adds junk packets. */
    fun warpOutbounds(w: WarpProfile, tag: String, dialVia: String? = null): List<JSONObject> {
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
                    .put("keepAlive", w.keepAlive)
                    .put("allowedIPs", JSONArray().put("0.0.0.0/0").put("::/0"))))
                .put("reserved", JSONArray(w.reserved))
                .put("mtu", w.mtu)
                .put("noKernelTun", true)
                .put("domainStrategy", if (w.ipv6 || w.endpoint.startsWith("[")) "ForceIP" else "ForceIPv4"))
        if (dialVia != null) {
            wg.put("streamSettings", JSONObject().put("sockopt", JSONObject().put("dialerProxy", dialVia)))
            return listOf(wg)
        }
        val noises = obfsNoises(w.obfs) ?: return listOf(wg)
        val noiseTag = "$tag-noise"
        wg.put("streamSettings", JSONObject().put("sockopt", JSONObject().put("dialerProxy", noiseTag)))
        val noise = JSONObject()
            .put("tag", noiseTag)
            .put("protocol", "freedom")
            .put("streamSettings", JSONObject().put("sockopt", JSONObject().put("domainStrategy", if (w.endpoint.startsWith("[")) "ForceIP" else "ForceIPv4")))
            .put("settings", JSONObject()
                .put("noises", noises))
        return listOf(wg, noise)
    }

    /** Freedom «noises» for each obfuscation level (null = plain WireGuard). */
    fun obfsNoises(level: String): JSONArray? {
        fun n(count: Int, packet: String, delay: String) = JSONArray().apply {
            repeat(count) { put(JSONObject().put("type", "rand").put("packet", packet).put("delay", delay)) }
        }
        return when (level) {
            "off" -> null
            "light" -> n(1, "10-50", "5-10")
            "balanced" -> n(3, "50-150", "10-30")
            "heavy" -> n(5, "100-250", "20-60")
            else -> n(2, "50-100", "10-20") // engine default
        }
    }

    /** WARP WireGuard config for Libv2ray.measureOutboundDelay (endpoint scan): outbounds only, no inbounds. */
    fun forWarpPing(w: WarpProfile, t: XrayTuning, chainLink: String? = null): String {
        val cfg = JSONObject(forWarp(w, t.copy(bypassIran = false, blockAds = false, logFile = null), chainLink))
        cfg.remove("inbounds"); cfg.remove("routing"); cfg.remove("dns")
        return cfg.toString()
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
            // Xray 26 (the Patt core) only takes flat outbound settings; "vnext"/"servers" fail to load.
            val u = JSONObject().put("address", host).put("port", port).put("id", user)
                .put("encryption", q["encryption"]?.ifBlank { null } ?: "none").put("level", 8)
            q["flow"]?.takeIf { it.isNotBlank() }?.let { u.put("flow", it) }
            u
        } else {
            JSONObject().put("address", host).put("port", port).put("password", user).put("level", 8)
        }
        val security = q["security"]?.ifBlank { null } ?: if (proto == "trojan") "tls" else "none"
        val ss = stream(
            network = q["type"] ?: "tcp", security = security, host = q["host"], path = q["path"],
            serviceName = q["servicename"], mode = q["mode"], headerType = q["headertype"],
            sni = q["sni"] ?: q["peer"], fp = q["fp"], alpn = q["alpn"], pbk = q["pbk"], sid = q["sid"], spx = q["spx"],
            insecure = q["allowinsecure"] == "1" || q["insecure"] == "1", t = t, fallbackSni = host, fallbackPort = port,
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
        // Flat settings (Xray 26). VMess AEAD only: alterId is gone from the core.
        val settings = JSONObject().put("address", host).put("port", port).put("id", j.getString("id"))
            .put("security", j.optString("scy").ifBlank { "auto" }).put("level", 8)
        val ss = stream(
            network = j.optString("net").ifBlank { "tcp" }, security = j.optString("tls").ifBlank { "none" },
            host = j.optString("host"), path = j.optString("path"), serviceName = j.optString("path"),
            mode = j.optString("mode").ifBlank { null }, headerType = j.optString("type"), sni = j.optString("sni").ifBlank { null },
            fp = j.optString("fp").ifBlank { null }, alpn = j.optString("alpn").ifBlank { null }, pbk = j.optString("pbk").ifBlank { null },
            sid = j.optString("sid").ifBlank { null }, spx = j.optString("spx").ifBlank { null }, insecure = false, t = t, fallbackSni = host, fallbackPort = port,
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
        val settings = JSONObject().put("address", host).put("port", port).put("method", method).put("password", password).put("level", 8)
        val out = JSONObject().put("tag", "proxy").put("protocol", "shadowsocks").put("settings", settings)
            .put("streamSettings", JSONObject().put("network", "tcp"))
        maybeMux(out, out.getJSONObject("streamSettings"), null, t)
        return out
    }

    /** Xray 26 ignores the outbound-level "mux"; Multiplex lives in settings.multiplex of VLESS / VMess. */
    private fun maybeMux(out: JSONObject, ss: JSONObject, flow: String?, t: XrayTuning) {
        val net = ss.optString("network")
        val proto = out.optString("protocol")
        if (t.mux && (proto == "vless" || proto == "vmess") && flow.isNullOrBlank() && ss.optString("security") != "reality" && net != "xhttp") {
            out.getJSONObject("settings").put("multiplex", JSONObject()
                .put("maxInnerConns", t.muxConcurrency.coerceIn(1, 1024))
                .put("xudpMaxInnerConns", t.xudpConcurrency.coerceIn(1, 1024)))
        }
    }

    private fun stream(
        network: String, security: String, host: String?, path: String?, serviceName: String?, mode: String?,
        headerType: String?, sni: String?, fp: String?, alpn: String?, pbk: String?, sid: String?, spx: String?,
        insecure: Boolean, t: XrayTuning, fallbackSni: String, fallbackPort: Int = 443,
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
        val serverName = t.sniOverride.ifBlank { null } ?: sni?.takeIf { it.isNotBlank() } ?: h ?: fallbackSni
        val fingerprint = if (t.fpForce) t.fingerprint else fp?.takeIf { it.isNotBlank() } ?: t.fingerprint
        val alpnList = if (t.alpn != "link") t.alpn else alpn
        when (security.lowercase()) {
            "tls" -> {
                ss.put("security", "tls")
                val tls = JSONObject().put("serverName", serverName).put("fingerprint", fingerprint)
                if (insecure || t.allowInsecure) {
                    // Xray 26 rejects "allowInsecure"; pin the certificate the server shows instead.
                    t.pinCert?.invoke(fallbackSni, fallbackPort, serverName)?.let { tls.put("pinnedPeerCertSha256", it) }
                }
                alpnList?.takeIf { it.isNotBlank() }?.let { a -> tls.put("alpn", JSONArray(a.split(',').map { it.trim() })) }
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
