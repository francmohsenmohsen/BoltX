package app.boltx

import app.boltx.data.Subscription
import app.boltx.data.XrayLinkParser
import app.boltx.vpn.XrayConfig
import app.boltx.vpn.XrayTuning
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Full-JSON Xray configs and JSON subscriptions (array of full configs), using the masked e2e fixture. */
class XrayJsonTest {
    private val fixture = listOf("../scripts/xray-e2e/json-sub.json", "scripts/xray-e2e/json-sub.json").map(::File).first { it.exists() }.readText()
        .replace("__UUID__", "00000000-0000-4000-8000-000000000000").replace("__PIN__", "ab".repeat(32))

    @Test fun subscriptionArrayGivesOneProfilePerElement() {
        val list = XrayLinkParser.parseAny(fixture, "sub")
        assertEquals(4, list.size)
        assertEquals("⚡ auto (balancer + loopback)", list[0].remark)
        assertEquals("VLESS", list[0].protocol); assertEquals("xhttp", list[0].network); assertEquals("tls", list[0].security)
        assertEquals("127.0.0.1", list[0].host); assertEquals(24443, list[0].port)
        assertEquals("tr", list[1].countryCode)
        // Stored raw reloads (saved servers are parsed again with parseLine).
        assertEquals(list[1].remark, XrayLinkParser.parseLine(list[1].raw, "sub")!!.remark)
    }

    @Test fun delayTestRunsTheWholeConfigAndSkipsInfoEntries() {
        val list = XrayLinkParser.parseAny(fixture, "sub")
        // Info lines point at loopback; a real server address makes it testable.
        assertFalse(XrayConfig.hasUsableProxy(list[3].raw))
        assertTrue(XrayConfig.hasUsableProxy(list[3].raw.replace("127.0.0.1", "203.0.113.5")))
        val c = JSONObject(XrayConfig.forJsonTest(list[2].raw, XrayTuning(), 10905))
        val inb = c.getJSONArray("inbounds")
        assertEquals(1, inb.length()); assertEquals(10905, inb.getJSONObject(0).getInt("port"))
        assertEquals(2, c.getJSONObject("routing").getJSONArray("balancers").length())
        assertTrue(c.has("burstObservatory"))
        val outs = c.getJSONArray("outbounds")
        val tags = (0 until outs.length()).map { outs.getJSONObject(it).getString("tag") }
        assertTrue("hop_01" in tags)
        // Deprecated blackhole becomes freedom + block, same tag.
        val block = (0 until outs.length()).map { outs.getJSONObject(it) }.first { it.getString("tag") == "block" }
        assertEquals("freedom", block.getString("protocol"))
    }

    @Test fun singleObjectImportAndRemarkEdit() {
        val one = org.json.JSONArray(fixture).getJSONObject(1).toString(2)
        val list = XrayLinkParser.parseAny(one)
        assertEquals(1, list.size)
        val renamed = XrayLinkParser.withRemark(list[0].raw, "mine")
        assertEquals("mine", XrayLinkParser.parseLine(renamed)!!.remark)
        assertEquals(XrayLinkParser.identity(list[0].raw), XrayLinkParser.identity(renamed))
    }

    @Test fun runConfigIsFlatKeepsEverythingElseAndUsesBoltxInbound() {
        val raw = XrayLinkParser.parseAny(fixture)[0].raw
        val c = JSONObject(XrayConfig.forLink(raw, XrayTuning(socksPort = 10901)))
        val outs = c.getJSONArray("outbounds")
        val p = outs.getJSONObject(0)
        assertEquals("proxy_00", p.getString("tag"))
        val st = p.getJSONObject("settings")
        assertFalse(st.has("vnext")); assertFalse(p.has("mux")); assertFalse(st.has("alterId")); assertFalse(st.has("flow"))
        assertEquals("127.0.0.1", st.getString("address")); assertEquals(24443, st.getInt("port"))
        assertEquals("00000000-0000-4000-8000-000000000000", st.getString("id")); assertEquals("none", st.getString("encryption"))
        assertTrue(p.getJSONObject("streamSettings").getJSONObject("xhttpSettings").getJSONObject("extra").has("xmux"))
        assertEquals("loopback", outs.getJSONObject(2).getString("protocol"))
        assertEquals(2, c.getJSONObject("routing").getJSONArray("balancers").length())
        assertTrue(c.has("burstObservatory")); assertTrue(c.has("dns")); assertFalse(c.has("remarks"))
        val inb = c.getJSONArray("inbounds")
        assertEquals(1, inb.length())
        assertEquals("socks", inb.getJSONObject(0).getString("tag")); assertEquals(10901, inb.getJSONObject(0).getInt("port"))
        assertEquals("127.0.0.1", inb.getJSONObject(0).getString("listen"))
    }

    @Test fun legacyServersAndAllowInsecure() {
        val cfg = """{"outbounds":[
            {"tag":"t","protocol":"trojan","settings":{"servers":[{"address":"h.example","port":8443,"password":"pw"}]},
             "streamSettings":{"network":"tcp","security":"tls","tlsSettings":{"serverName":"s.example","allowInsecure":true}}},
            {"tag":"so","protocol":"socks","settings":{"servers":[{"address":"1.2.3.4","port":1080,"users":[{"user":"u","pass":"p"}]}]}},
            {"tag":"ss","protocol":"shadowsocks","settings":{"servers":[{"address":"5.6.7.8","port":8388,"method":"aes-128-gcm","password":"x"}]}}]}"""
        var asked: Triple<String, Int, String>? = null
        val c = JSONObject(XrayConfig.forJson(cfg, XrayTuning(pinCert = { h, p, sni -> asked = Triple(h, p, sni); "cd".repeat(32) })))
        val outs = c.getJSONArray("outbounds")
        val tr = outs.getJSONObject(0)
        assertEquals("pw", tr.getJSONObject("settings").getString("password")); assertEquals(8443, tr.getJSONObject("settings").getInt("port"))
        val tls = tr.getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertFalse(tls.has("allowInsecure")); assertEquals("cd".repeat(32), tls.getString("pinnedPeerCertSha256"))
        assertEquals(Triple("h.example", 8443, "s.example"), asked)
        val so = outs.getJSONObject(1).getJSONObject("settings")
        assertEquals("u", so.getString("user")); assertEquals("p", so.getString("pass")); assertFalse(so.has("users")); assertFalse(so.has("servers"))
        assertEquals("aes-128-gcm", outs.getJSONObject(2).getJSONObject("settings").getString("method"))
    }

    @Test fun pingConfigPutsFirstProxyFirstWithoutInboundsOrRouting() {
        val raw = XrayLinkParser.parseAny(fixture)[0].raw
        val c = JSONObject(XrayConfig.forPing(raw, XrayTuning())!!)
        assertEquals("proxy_00", c.getJSONArray("outbounds").getJSONObject(0).getString("tag"))
        listOf("inbounds", "routing", "burstObservatory").forEach { assertFalse(it, c.has(it)) }
    }

    @Test fun subscriptionHeaders() {
        val s = Subscription.withHeaders(Subscription("a", "u"), mapOf(
            "Profile-Title" to "base64:" + java.util.Base64.getEncoder().encodeToString("My Sub".toByteArray()),
            "subscription-userinfo" to "upload=100; download=900; total=10000; expire=1800000000",
        ))
        assertEquals("My Sub", s.title); assertEquals(1000L, s.used); assertEquals(10000L, s.total); assertEquals(1800000000L, s.expire)
        assertEquals(-1L, Subscription.withHeaders(Subscription("a", "u"), emptyMap()).used)
    }
}
