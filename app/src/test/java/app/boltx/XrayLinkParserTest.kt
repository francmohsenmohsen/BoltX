package app.boltx

import app.boltx.data.XrayLinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class XrayLinkParserTest {
    @Test fun vless() {
        val s = XrayLinkParser.parseLine("vless://uuid@nl.example.com:443?type=ws&security=tls&sni=a.com#Netherlands%20NL-02")
        assertNotNull(s); s!!
        assertEquals("VLESS", s.protocol); assertEquals("ws", s.network); assertEquals("tls", s.security)
        assertEquals(443, s.port); assertEquals("Netherlands NL-02", s.remark); assertEquals("nl", s.countryCode)
    }

    @Test fun vmess() {
        val json = """{"v":"2","ps":"Germany 1","add":"1.2.3.4","port":"8080","id":"x","net":"grpc","tls":"tls"}"""
        val link = "vmess://" + java.util.Base64.getEncoder().encodeToString(json.toByteArray())
        val s = XrayLinkParser.parseLine(link)!!
        assertEquals("1.2.3.4", s.host); assertEquals(8080, s.port); assertEquals("grpc", s.network); assertEquals("de", s.countryCode)
    }

    @Test fun trojanFlagEmoji() {
        val s = XrayLinkParser.parseLine("trojan://pw@h.com:443#%F0%9F%87%BA%F0%9F%87%B8%20US")!!
        assertEquals("us", s.countryCode); assertEquals("tls", s.security)
    }

    @Test fun shadowsocks() {
        val s = XrayLinkParser.parseLine("ss://YWVzLTI1Ni1nY206cGFzcw@fi.example.com:8388#Finland")!!
        assertEquals("SS", s.protocol); assertEquals(8388, s.port); assertEquals("fi", s.countryCode)
    }

    @Test fun base64Subscription() {
        val body = "vless://a@h1.com:443?type=tcp#one\ntrojan://b@h2.com:443#two\n"
        val sub = java.util.Base64.getEncoder().encodeToString(body.toByteArray())
        assertEquals(2, XrayLinkParser.parseAny(sub).size)
    }

    @Test fun backToBackLinksAndRemarks() {
        val text = "vless://a@h1.com:443?type=tcp#one two vless://b@h2.com:443#2\r\ntrojan://c@h3.com:443#three"
        val list = XrayLinkParser.parseAny(text)
        assertEquals(3, list.size)
        assertEquals("one two", list[0].remark)
        val renamed = XrayLinkParser.withRemark("vless://a@h1.com:443?type=tcp#one", "Germany 2")
        assertEquals("Germany 2", XrayLinkParser.parseLine(renamed)!!.remark)
        assertEquals(XrayLinkParser.identity("vless://a@h1.com:443#x"), XrayLinkParser.identity("vless://a@h1.com:443#y"))
    }
}
