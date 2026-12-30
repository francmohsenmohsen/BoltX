package app.boltx

import app.boltx.vpn.GephConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** geph5-client config + control-RPC parsing; also writes the configs scripts/geph-smoke.sh starts (GEPH_SMOKE_DIR). */
class GephConfigTest {
    @Test fun config() {
        val c = GephConfig.build("s3cret", 10830, 10831, exitHost = "us-hio-01.exits.geph.io", cache = "/tmp/c.db")
        assertEquals("127.0.0.1:10830", c.getString("socks5_listen"))
        assertEquals("us-hio-01.exits.geph.io", c.getJSONObject("exit_constraint").getString("hostname"))
        assertEquals("s3cret", c.getJSONObject("credentials").getString("secret"))
        assertEquals("auto", GephConfig.build("", null, 1, dryRun = true).getString("exit_constraint"))
        assertTrue(GephConfig.build("", null, 1).isNull("socks5_listen"))
        assertEquals("DE", GephConfig.build("", 1, 2, exitHost = "de").getJSONObject("exit_constraint").getString("country"))
    }

    @Test fun exitCountries() {
        val c = GephConfig.byCountry(listOf("DE" to 120, "DE" to 85, "NL" to -1, "LT" to 60, "xx.host" to 5))
        assertEquals(listOf("LT", "DE", "NL"), c.map { it.code })
        assertEquals(85, c[1].bestPing); assertEquals(2, c[1].exits); assertEquals(-1, c[2].bestPing)
        assertEquals("\uD83C\uDDE9\uD83C\uDDEA", GephConfig.flag("DE"))
    }

    @Test fun rpc() {
        assertEquals(3, GephConfig.rpcResult("""{"jsonrpc":"2.0","result":{"Ok":3},"id":1}"""))
        assertEquals("Disconnected", GephConfig.rpcResult("""{"jsonrpc":"2.0","result":"Disconnected","id":1}"""))
        val err = runCatching { GephConfig.rpcResult("""{"jsonrpc":"2.0","result":{"Err":"no"},"id":1}""") }.exceptionOrNull()
        assertEquals("no", err?.message)
        assertTrue(GephConfig.rpcRequest("poll_registration").endsWith("\n"))
    }

    @Test fun freeExits() {
        val ns = JSONObject("""{"exits":{
          "a.exits":["pk",{"c2e_listen":"1.2.3.4:443","b2e_listen":"1.2.3.4:444","country":"CA","city":"Montreal","load":0.2,"expiry":1},{"allowed_levels":["Free","Plus"],"category":"core"}],
          "b.exits":["pk",{"c2e_listen":"5.6.7.8:443","b2e_listen":"5.6.7.8:444","country":"DE","city":"Frankfurt","load":0.5,"expiry":1},{"allowed_levels":["Plus"],"category":"core"}]}}""")
        val e = GephConfig.freeExits(ns)
        assertEquals(listOf("a.exits"), e.map { it.host })
        assertEquals("1.2.3.4:443", e[0].addr)
    }

    @Test fun smokeDump() {
        val dir = System.getenv("GEPH_SMOKE_DIR") ?: return
        val out = File(dir).apply { mkdirs() }
        out.resolve("dry.json").writeText(GephConfig.build("", null, 18831, dryRun = true, cache = "$dir/dry.db").toString())
        // A country exit (what the «لوکیشن خروجی» list sets): geph5-client must accept {"country": "CA"}.
        out.resolve("run.json").writeText(GephConfig.build("__SECRET__", 18830, 18832, exitHost = "CA", cache = "$dir/run.db").toString())
    }
}
