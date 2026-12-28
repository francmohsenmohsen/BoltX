package app.boltx

import app.boltx.vpn.B64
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
        val user = proxy.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0).getJSONArray("users").getJSONObject(0)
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
        assertEquals("aes-256-gcm", ss!!.getJSONObject("settings").getJSONArray("servers").getJSONObject(0).getString("method"))
    }

    @Test fun warpAndFallbackChain() {
        val w = WarpProfile("cHJpdg==", "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo=", "172.16.0.2", "2606:4700::1", listOf(1, 2, 3))
        val warp = JSONObject(XrayConfig.forWarp(w, true))
        assertEquals("wireguard", warp.getJSONArray("outbounds").getJSONObject(0).getString("protocol"))
        val link = "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=ws&security=tls#x"
        val chained = JSONObject(XrayConfig.forLink(link, t, warpFallback = w))
        val sock = chained.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings").getJSONObject("sockopt")
        assertEquals("warp", sock.getString("dialerProxy"))
        assertNotNull(XrayConfig.forPing(link, t))
    }
}
