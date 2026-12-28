package app.boltx

import app.boltx.vpn.B64
import app.boltx.vpn.Dialer
import app.boltx.vpn.WarpProfile
import app.boltx.vpn.X25519
import app.boltx.vpn.XrayConfig
import app.boltx.vpn.XrayTuning
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigTest {
    private val t = XrayTuning()

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test fun x25519Rfc7748Vector() {
        // RFC 7748 §6.1 Alice
        val priv = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val pub = X25519.publicKey(priv)
        assertEquals("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a", pub.joinToString("") { "%02x".format(it) })
        assertEquals(44, B64.encode(pub).length)
        assertTrue(B64.decode(B64.encode(pub)).contentEquals(pub))
    }

    @Test fun vlessRealityLink() {
        val link = "vless://11111111-2222-3333-4444-555555555555@example.com:443?type=tcp&security=reality&sni=www.speedtest.net&fp=chrome&pbk=PUBKEY&sid=ab12&flow=xtls-rprx-vision#DE"
        val cfg = JSONObject(XrayConfig.forLink(link, t))
        val proxy = cfg.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vless", proxy.getString("protocol"))
        val user = proxy.getJSONObject("settings")
        assertEquals("xtls-rprx-vision", user.getString("flow"))
        val ss = proxy.getJSONObject("streamSettings")
        assertEquals("reality", ss.getString("security"))
        assertEquals("PUBKEY", ss.getJSONObject("realitySettings").getString("publicKey"))
        assertEquals(XrayConfig.SOCKS_PORT, cfg.getJSONArray("inbounds").getJSONObject(0).getInt("port"))
    }

    @Test fun vlessWsTlsGetsFragment() {
        val link = "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=ws&security=tls&sni=a.example.com&host=a.example.com&path=%2Fws#x"
        val cfg = JSONObject(XrayConfig.forLink(link, t))
        val outs = cfg.getJSONArray("outbounds")
        val ss = outs.getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("/ws", ss.getJSONObject("wsSettings").getString("path"))
        assertEquals("fragment", ss.getJSONObject("sockopt").getString("dialerProxy"))
        assertEquals("fragment", outs.getJSONObject(1).getString("tag"))
    }

    @Test fun trojanVmessSs() {
        assertNotNull(XrayConfig.outboundFromLink("trojan://pass@t.example.com:443?sni=t.example.com#t", t))
        val vm = """{"v":"2","ps":"x","add":"v.example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","net":"ws","type":"none","host":"v.example.com","path":"/p","tls":"tls"}"""
        val vmess = XrayConfig.outboundFromLink("vmess://" + B64.encode(vm.toByteArray()), t)
        assertEquals("vmess", vmess!!.getString("protocol"))
        val ss = XrayConfig.outboundFromLink("ss://" + B64.encode("aes-256-gcm:secret".toByteArray()).trimEnd('=') + "@s.example.com:8388#s", t)
        assertEquals("aes-256-gcm", ss!!.getJSONObject("settings").getString("method"))
    }

    @Test fun warpAndFallbackChain() {
        val w = WarpProfile("cHJpdg==", "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=", "172.16.0.2", "2606:4700::1", listOf(1, 2, 3))
        val warp = JSONObject(XrayConfig.forWarp(w, t))
        assertEquals("wireguard", warp.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
        val link = "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=ws&security=tls#x"
        val chained = JSONObject(XrayConfig.forLink(link, t, Dialer.Wg(w)))
        val sock = chained.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings").getJSONObject("sockopt")
        assertEquals("warp", sock.getString("dialerProxy"))
        assertNotNull(XrayConfig.forPing(link, t))
    }

    @Test fun masqueUpstreamRoutesDnsAndIran() {
        val cfg = JSONObject(XrayConfig.forSocksUpstream(10809, t.copy(blockAds = true, directList = listOf("example.ir", "10.0.0.0/8"))))
        val proxy = cfg.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("socks", proxy.getString("protocol"))
        assertEquals(10809, proxy.getJSONObject("settings").getInt("port"))
        val rules = cfg.getJSONObject("routing").getJSONArray("rules").toString()
        assertTrue(rules.contains("dns-out")); assertTrue(rules.contains("geosite:category-ads-all")); assertTrue(rules.contains("geoip:ir"))
        assertTrue(rules.contains("10.0.0.0/8")); assertTrue(rules.contains("example.ir"))
        assertEquals("1.1.1.1", cfg.getJSONObject("dns").getJSONArray("servers").getString(0))
    }

    @Test fun overridesAndInbounds() {
        val link = "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=ws&security=tls&sni=a.com&fp=firefox&alpn=http/1.1#x"
        val tt = t.copy(sniOverride = "b.com", fpForce = true, fingerprint = "safari", alpn = "h2", mux = true, muxConcurrency = 4, httpPort = 10811, allowLan = true, socksPort = 2080)
        val cfg = JSONObject(XrayConfig.forLink(link, tt))
        val tls = cfg.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertEquals("b.com", tls.getString("serverName")); assertEquals("safari", tls.getString("fingerprint"))
        assertEquals("h2", tls.getJSONArray("alpn").getString(0))
        assertEquals(4, cfg.getJSONArray("outbounds").getJSONObject(0).getJSONObject("settings").getJSONObject("multiplex").getInt("maxInnerConns"))
        val inb = cfg.getJSONArray("inbounds")
        assertEquals(2, inb.length()); assertEquals(2080, inb.getJSONObject(0).getInt("port")); assertEquals("0.0.0.0", inb.getJSONObject(0).getString("listen"))
        assertEquals(10811, inb.getJSONObject(1).getInt("port"))
    }

    @Test fun warpInsideXray() {
        val w = WarpProfile("cHJpdg==", "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=", "172.16.0.2", null, listOf(1, 2, 3))
        val link = "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=ws&security=tls#x"
        val cfg = JSONObject(XrayConfig.forWarp(w, t, chainLink = link))
        val outs = cfg.getJSONArray("outbounds")
        assertEquals("chain", outs.getJSONObject(0).getJSONObject("streamSettings").getJSONObject("sockopt").getString("dialerProxy"))
        assertEquals("chain", outs.getJSONObject(1).getString("tag"))
    }

    /** Xray 26 (the Patt core) refuses the legacy nested formats; none may appear in any generated config. */
    @Test fun noLegacyFormats() {
        val w = WarpProfile("cHJpdg==", "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=", "172.16.0.2", null, listOf(1, 2, 3))
        val vm = """{"v":"2","ps":"x","add":"v.example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","net":"tcp","type":"none","tls":""}"""
        val links = listOf(
            "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=tcp&security=reality&sni=a.com&pbk=K&sid=1&flow=xtls-rprx-vision#r",
            "vmess://" + B64.encode(vm.toByteArray()),
            "trojan://p@t.example.com:443?sni=t.example.com#t",
            "ss://" + B64.encode("aes-256-gcm:secret".toByteArray()).trimEnd('=') + "@s.example.com:8388#s",
        )
        val all = t.copy(mux = true, blockAds = true, allowInsecure = true)
        val cfgs = links.map { XrayConfig.forLink(it, all) } + links.map { XrayConfig.forPing(it, all)!! } +
            XrayConfig.forSocksUpstream(10809, all) + XrayConfig.forWarp(w, all) + XrayConfig.forLink(links[0], all, Dialer.Socks(10809))
        for (c in cfgs) {
            for (bad in listOf("\"vnext\"", "\"servers\":[{\"address\"", "\"mux\"", "blackhole", "allowInsecure")) {
                assertTrue("$bad in $c", !c.contains(bad))
            }
        }
    }
}
