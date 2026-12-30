package app.boltx

import app.boltx.data.FoxxSettings
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «پورت‌های غیر از وب از WARP» is the core's routing.warp_other_ports (on by default) and round-trips. */
class FoxxRoutingTest {
    @Test fun defaultOnAndWired() {
        assertTrue(FoxxSettings.from(JSONObject()).warpOtherPorts)
        val cfg = FoxxSettings(warpOtherPorts = false).applyTo(JSONObject().put("routing", JSONObject().put("geosite_url", "x")))
        assertFalse(cfg.getJSONObject("routing").getBoolean("warp_other_ports"))
        assertEquals("x", cfg.getJSONObject("routing").getString("geosite_url"))
        assertFalse(FoxxSettings.from(cfg).warpOtherPorts)
        assertTrue(FoxxSettings.from(FoxxSettings().applyTo(cfg)).warpOtherPorts)
    }
}
