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
        assertTrue(a.containsAll(listOf("--masque", "--h2", "--quick-reconnect")))
        assertEquals("127.0.0.1:10890", a[a.indexOf("--bind") + 1])
        assertEquals("/d/aether.toml", a[a.indexOf("--config") + 1])
        assertEquals("balanced", a[a.indexOf("--scan") + 1])
        assertEquals("v4", a[a.indexOf("--ip") + 1])
        assertFalse("--noize" in a); assertFalse("--peer" in a); assertFalse("--masque-sni" in a); assertFalse("--fragment" in a)
    }

    @Test fun everySettingIsAFlag() {
        val a = args(AetherOptions(protocol = "gool", transport = "h3", scan = "ironclad", noize = "gfw", ip = "both",
            peer = "162.159.198.1:443", sni = "www.speedtest.net", fragment = true, dns = "9.9.9.9"))
        assertTrue("--gool" in a && "--h3" in a && "--fragment" in a)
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
        assertEquals("mim", o.protocol); assertEquals("h3", o.transport); assertEquals("", o.noize); assertEquals("1.1.1.1,8.8.8.8", o.dns)
        // every stored field of the sheet is read by AetherOptions.from (only wired settings are shown)
        val read = setOf("protocol", "transport", "scan", "noize", "ip", "peer", "sni", "fragment", "dns")
        assertEquals(read, v.keys)
    }

    @Test fun engineLines() {
        assertTrue(AetherArgs.isListening("[INFO  aether::socks] [+] socks5 server listening on 127.0.0.1:10890"))
        assertEquals("US 104.28.233.155", AetherArgs.exitOf("[+] masque-in-masque exit: 104.28.233.155, US via SJC, 233ms to cloudflare, warp on"))
    }

    @Test fun smokeDump() {
        val dir = System.getenv("AETHER_SMOKE_DIR") ?: return
        val cmds = listOf(
            AetherOptions(),
            AetherOptions(protocol = "gool", transport = "h3", scan = "turbo", noize = "gfw", sni = "www.speedtest.net"),
            AetherOptions(protocol = "mim", scan = "turbo", ip = "both", fragment = true),
            AetherOptions(protocol = "wg", scan = "turbo", noize = "balanced"),
        ).mapIndexed { i, o -> JSONArray(AetherArgs.build("aether", "__DIR__/$i", 18890 + i, o)).toString() }
        File(dir, "cmds.txt").writeText(cmds.joinToString("\n") + "\n")
    }
}
