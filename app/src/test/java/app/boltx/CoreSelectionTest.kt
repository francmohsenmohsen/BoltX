package app.boltx

import app.boltx.data.AppState
import app.boltx.data.Cores
import app.boltx.data.CoreSettingsSchema
import app.boltx.data.XrayLinkParser
import app.boltx.data.migrateBuild12
import app.boltx.ui.home.bytes
import app.boltx.ui.home.connectedServer
import app.boltx.ui.home.connectedTitle
import app.boltx.ui.home.duration
import app.boltx.vpn.Plan
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Strict core selection: a chosen core runs alone; only «هوشمند» walks the auto order. Plus the Home card's labels. */
class CoreSelectionTest {
    private val all = setOf("auto", "xray", "warp", "lantern", "geph")
    private val order = listOf("xray", "warp", "lantern", "geph")
    private val link = "vless://11111111-2222-3333-4444-555555555555@1.2.3.4:443?type=ws&security=tls#x"

    @Before fun shipAll() { Plan.lanternShipped = true; Plan.gephShipped = true }

    private fun state(): AppState = AppState().apply { addServers(listOf(XrayLinkParser.parseLine(link, null)!!)) }

    private fun plan(s: AppState, core: String): JSONObject = JSONObject((Plan.build(s, core) as Plan.Result.Ok).json)

    private fun steps(p: JSONObject) = (0 until p.getJSONArray("steps").length()).map { p.getJSONArray("steps").getJSONObject(it).getString("core") }

    @Test fun chosenCoreIsTheWholePlan() {
        for (core in listOf("xray", "warp", "lantern", "geph")) {
            assertEquals(core, listOf(core), Plan.stepsFor(core, order, hasLink = true, attached = all))
        }
        // No silent switch: a core that cannot run gives an empty plan (an error), never another core.
        assertEquals(emptyList<String>(), Plan.stepsFor("xray", order, hasLink = false, attached = all))
        assertEquals(emptyList<String>(), Plan.stepsFor("geph", order, hasLink = true, attached = setOf("auto", "xray", "warp")))
    }

    @Test fun smartWalksTheAutoOrder() {
        assertEquals(order, Plan.stepsFor("auto", order, hasLink = true, attached = all))
        assertEquals(listOf("geph", "warp"), Plan.stepsFor("auto", listOf("geph", "warp"), hasLink = true, attached = all))
        assertEquals(listOf("warp", "geph"), Plan.stepsFor("auto", order, hasLink = false, attached = setOf("auto", "xray", "warp", "geph")))
    }

    @Test fun builtPlanCarriesOnlyTheChosenCore() {
        val s = state()
        for (core in listOf("xray", "warp", "lantern", "geph")) {
            val p = plan(s, core)
            assertEquals(listOf(core), steps(p))
            assertFalse(core, p.getBoolean("smart"))
            for (other in listOf("warp", "lantern", "geph").filter { it != core }) assertFalse("$other settings leaked into $core", p.has(other))
        }
        assertFalse(plan(s, "warp").getJSONObject("warp").has("chainLink"))
        assertFalse(plan(s, "xray").getJSONArray("steps").getJSONObject(0).getBoolean("fallback"))
    }

    @Test fun explicitWarpOptionsStayOnlyWhenOn() {
        val s = state()
        s.setCoreValue("xray", CoreSettingsSchema.fields("xray").first { it.key == "warpFallback" }, "true")
        val p = plan(s, "xray")
        assertEquals(listOf("xray"), steps(p))
        assertTrue(p.getJSONArray("steps").getJSONObject(0).getBoolean("fallback"))
        assertTrue(p.has("warp"))
        s.setCoreValue("warp", CoreSettingsSchema.fields("warp").first { it.key == "chain" }, "xray")
        assertEquals(link, plan(s, "warp").getJSONObject("warp").getString("chainLink"))
    }

    @Test fun smartPlanUsesAutoOrder() {
        val s = state()
        val p = plan(s, "auto")
        assertEquals(order, steps(p))
        assertEquals("auto", p.getString("launched"))
        assertTrue(p.getBoolean("smart"))
    }

    @Test fun gephLabel() {
        assertEquals("گپ", Cores.byId("geph").nameFa)
        assertTrue(Cores.all.none { it.nameFa == "جف" })
    }

    @Test fun homeCardNamesTheConnectedCore() {
        val s = state()
        s.selectCore("warp"); s.launchedCore = "warp"; s.connectedCore = "warp"
        assertEquals("وارپ", connectedTitle(s, true))
        s.selectCore("auto"); s.launchedCore = "auto"; s.connectedCore = "geph"
        assertEquals("هوشمند ← گپ", connectedTitle(s, true))
        assertEquals("Auto → Geph", connectedTitle(s, false))
        s.launchedCore = "xray"; s.connectedCore = "xray"
        assertEquals("x", connectedServer(s, true))
        s.connectedRoute = "WireGuard · 162.159.192.7:2408"
        assertEquals("WireGuard · 162.159.192.7:2408", connectedServer(s, true))
        assertEquals("1.5 MB", bytes(1572864)); assertEquals("00:12:34", duration(754_000))
    }

    @Test fun build12Migration() {
        val m = CoreSettingsSchema.migrateBuild12(mapOf("warp" to mapOf("scan" to "fast", "noise" to "false", "mtu" to "1280"), "xray" to mapOf("mtu" to "1280")))
        assertEquals(mapOf("scan" to "turbo", "obfs" to "off"), m["warp"])
        assertEquals(mapOf("mtu" to "1280"), m["xray"])
        assertEquals("engine", CoreSettingsSchema.values("warp", null)["obfs"])
        assertEquals("turbo", CoreSettingsSchema.values("warp", null)["scan"])
        assertEquals("1420", CoreSettingsSchema.values("warp", null)["mtu"])
        assertEquals("wireguard", CoreSettingsSchema.values("warp", null)["method"])
    }
}
