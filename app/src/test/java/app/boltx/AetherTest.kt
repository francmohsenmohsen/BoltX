package app.boltx

import app.boltx.data.CoreSettingsSchema
import app.boltx.vpn.AetherArgs
import app.boltx.vpn.AetherOptions
import app.boltx.vpn.Ports
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** «اتر» command lines from its sheet's settings; also writes the ones scripts/aether-smoke.sh runs on the host build. */
class AetherTest {
    private fun args(o: AetherOptions) = AetherArgs.build("aether", "/d", Ports.AETHER.default, o)

    @Test fun defaults() {
        val a = args(AetherOptions())
        assertTrue(a.containsAll(listOf("--masque", "--h3", "--quick-reconnect")))
        assertEquals("127.0.0.1:10890", a[a.indexOf("--bind") + 1])
        assertEquals("/d/aether.toml", a[a.indexOf("--config") + 1])
        assertEquals("turbo", a[a.indexOf("--scan") + 1])
        assertEquals("v4", a[a.indexOf("--ip") + 1])
        assertEquals("firewall", a[a.indexOf("--noize") + 1]); assertFalse("--peer" in a); assertFalse("--masque-sni" in a); assertFalse("--fragment" in a)
    }

    @Test fun everySettingIsAFlag() {
        val a = args(AetherOptions(protocol = "gool", transport = "h3", scan = "ironclad", noize = "gfw", ip = "both",
            peer = "162.159.198.1:443", sni = "www.speedtest.net", fragment = true, dns = "9.9.9.9", nat64 = "NL", ech = "auto",
            opener = "stun", handshakeVia = "DE", startupSecs = 25, quickReconnect = false))
        assertTrue("--gool" in a && "--h3" in a && "--no-quick-reconnect" in a); assertFalse("--fragment" in a) // fragment is HTTP/2 only
        assertEquals("NL", a[a.indexOf("--nat64") + 1]); assertEquals("auto", a[a.indexOf("--ech") + 1])
        assertEquals("stun", a[a.indexOf("--opener") + 1]); assertEquals("DE", a[a.indexOf("--handshake-via") + 1])
        assertEquals("25", a[a.indexOf("--startup-secs") + 1])
        // handshake helper: never with HTTP/2 or IPv6-only
        assertFalse("--handshake-via" in args(AetherOptions(transport = "h2", handshakeVia = "DE")))
        assertFalse("--handshake-via" in args(AetherOptions(ip = "v6", handshakeVia = "DE")))
        assertTrue("--fragment" in args(AetherOptions(transport = "h2", fragment = true)))
        assertEquals("ironclad", a[a.indexOf("--scan") + 1]); assertEquals("gfw", a[a.indexOf("--noize") + 1])
        assertEquals("both", a[a.indexOf("--ip") + 1]); assertEquals("162.159.198.1:443", a[a.indexOf("--peer") + 1])
        assertEquals("www.speedtest.net", a[a.indexOf("--masque-sni") + 1]); assertEquals("9.9.9.9", a[a.indexOf("--dns") + 1])
        // classic WireGuard: no MASQUE transport and no MASQUE server name
        val wg = args(AetherOptions(protocol = "wg", sni = "x.com"))
        assertTrue("--wg" in wg); assertFalse("--h2" in wg || "--h3" in wg); assertFalse("--masque-sni" in wg)
    }

    @Test fun sheetFieldsMapToOptions() {
        val v = CoreSettingsSchema.values("aether", mapOf("protocol" to "mim", "transport" to "h3", "noize" to "bogus", "dns" to " 1.1.1.1 \n8.8.8.8"))
        val o = AetherOptions.from { v[it].orEmpty() }
        assertEquals("mim", o.protocol); assertEquals("h3", o.transport); assertEquals("firewall", o.noize); assertEquals("1.1.1.1,8.8.8.8", o.dns)
        // every stored field of the sheet is read by AetherOptions.from (only wired settings are shown)
        val read = setOf("protocol", "transport", "scan", "noize", "ip", "peer", "sni", "fragment", "dns", "handshakeVia", "opener",
            "ech", "nat64", "startupSecs", "quickReconnect", "sniList", "sniRotate")
        assertEquals(read, v.keys)
        assertEquals("auto", CoreSettingsSchema.values("aether", emptyMap())["protocol"])
        assertEquals(AetherOptions.DEFAULT_SNI, CoreSettingsSchema.values("aether", emptyMap())["sni"])
    }

    @Test fun autoOrder() {
        val base = AetherOptions.from { "" }
        val snis = AetherOptions.sniList("")
        assertEquals(9, snis.size)
        val at = AetherOptions.autoAttempts(base, listOf(AetherOptions.DEFAULT_SNI), false, null)
        assertEquals(listOf("h3", "h3-de", "h2", "gool"), at.map { it.first })
        val h3 = args(at[0].second)
        assertTrue("--h3" in h3); assertEquals("162.159.199.2:4443", h3[h3.indexOf("--peer") + 1])
        assertEquals("android.chat.openai.com", h3[h3.indexOf("--masque-sni") + 1]); assertEquals("turbo", h3[h3.indexOf("--scan") + 1])
        assertEquals("v4", h3[h3.indexOf("--ip") + 1]); assertEquals("firewall", h3[h3.indexOf("--noize") + 1])
        assertEquals("20", h3[h3.indexOf("--startup-secs") + 1]); assertFalse("--handshake-via" in h3)
        val de = args(at[1].second); assertEquals("DE", de[de.indexOf("--handshake-via") + 1])
        val h2 = args(at[2].second); assertTrue("--h2" in h2 && "--fragment" in h2)
        val gool = args(at[3].second); assertTrue("--gool" in gool); assertEquals("auto", gool[gool.indexOf("--nat64") + 1])
        // saved winner first; rotation gives each attempt the next name
        assertEquals("h2", AetherOptions.autoAttempts(base, snis, true, "h2")[0].first)
        val rot = AetherOptions.autoAttempts(base, listOf("a.com", "b.com"), true, null)
        assertEquals(listOf("a.com", "b.com", "a.com"), rot.take(3).map { it.second.sni })
        assertEquals("auto", AetherOptions.from { if (it == "sni") "auto" else "" }.sni)
        assertEquals("", AetherOptions.from { if (it == "handshakeVia") "DE; rm" else "" }.handshakeVia)
    }

    @Test fun engineLines() {
        assertTrue(AetherArgs.isListening("[INFO  aether::socks] [+] socks5 server listening on 127.0.0.1:10890"))
        assertEquals("US 104.28.233.155", AetherArgs.exitOf("[+] masque-in-masque exit: 104.28.233.155, US via SJC, 233ms to cloudflare, warp on"))
    }

    @Test fun smokeDump() {
        val dir = System.getenv("AETHER_SMOKE_DIR") ?: return
        val cmds = listOf(
            AetherOptions(),
            AetherOptions.autoAttempts(AetherOptions.from { "" }, listOf(AetherOptions.DEFAULT_SNI), false, null)[0].second.copy(startupSecs = 0),
            AetherOptions(protocol = "gool", transport = "h3", scan = "turbo", noize = "gfw", sni = "www.speedtest.net"),
            AetherOptions(protocol = "mim", scan = "turbo", ip = "both", fragment = true),
            AetherOptions(protocol = "wg", scan = "turbo", noize = "balanced"),
        ).mapIndexed { i, o -> JSONArray(AetherArgs.build("aether", "__DIR__/$i", 18890 + i, o)).toString() }
        File(dir, "cmds.txt").writeText(cmds.joinToString("\n") + "\n")
    }
}
