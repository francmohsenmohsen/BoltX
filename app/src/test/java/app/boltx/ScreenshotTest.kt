package app.boltx

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.ui.BoltXApp
import app.boltx.ui.Lang
import app.boltx.ui.Tab
import app.boltx.ui.theme.BoltXTheme
import app.boltx.ui.theme.LocalFrozenTime
import app.boltx.ui.theme.LocalUseShaders
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Rule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders every tab to build/outputs/roborazzi/boltx-*.png (Canvas fallbacks; AGSL is device-only). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String, tab: Tab, lang: Lang = Lang.FA, advanced: Boolean = false, sheetMore: Boolean = false, logs: Boolean = false, check: () -> Unit = {}, setup: AppState.() -> Unit = {}) {
        app.boltx.vpn.Plan.lanternShipped = true
        val st = AppState(null).apply {
            if (lang == Lang.EN) setLanguage(Lang.EN)
            seedDemoServers()
            setup()
        }
        rule.setContent {
            CompositionLocalProvider(LocalUseShaders provides false, LocalFrozenTime provides 3.2f) {
                BoltXTheme { BoltXApp(st, startTab = tab, settingsAdvancedOpen = advanced, coreSheetMoreOpen = sheetMore, logsOpen = logs) }
            }
        }
        rule.mainClock.advanceTimeBy(2500)
        check()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/boltx-$name.png")
    }

    @Test fun homeIdle() = shot("home", Tab.Home)
    @Test fun homeConnected() = shot("home-connected", Tab.Home) {
        conn = ConnState.Connected; livePing = 96; exitIp = "185.220.101.42"; liveCountry = "de"; connectedRoute = "MASQUE · HTTP/2 · 162.159.199.2:443 · chatgpt.com"
        speedHistory.addAll(List(32) { i -> 0.4f + 0.3f * kotlin.math.sin(i * 0.6f) + if (i > 22) 0.2f else 0f })
    }
    @Test fun homeConnectedSmart() = shot("home-connected-smart", Tab.Home) {
        selectCore("auto"); launchedCore = "auto"; connectedCore = "warp"
        conn = ConnState.Connected; livePing = 182; exitIp = "104.28.211.7"; liveCountry = "de"; connectedRoute = "WireGuard · 162.159.192.7:2408"
        connectedAt = 1_000_000L; rxTotal = 48_500_000L; txTotal = 3_200_000L
        speedHistory.addAll(List(32) { i -> 0.4f + 0.3f * kotlin.math.sin(i * 0.6f) })
    }
    @Test fun sheetGeph() = shot("sheet-geph", Tab.Protocols) {
        selectCore("geph"); settingsCoreId = "geph"
        coreInfo["geph/account"] = "حساب گپ ذخیره شده ✅"; coreInfo["geph/refreshServers"] = "6"
        dynamicOptions["geph/exit"] = listOf(app.boltx.data.Opt("", app.boltx.data.L("خودکار (بهترین خروجی)", "Auto (best exit)"))) +
            listOf("LT" to "لیتوانی", "DE" to "آلمان", "NL" to "هلند", "CH" to "سوئیس", "JP" to "ژاپن", "US" to "آمریکا").mapIndexed { i, (cc, n) ->
                val l = "${app.boltx.vpn.GephConfig.flag(cc)} $n ($cc) · ${60 + i * 40} ms"
                app.boltx.data.Opt(cc, app.boltx.data.L(l, l))
            }
        setCoreValue("geph", app.boltx.data.CoreSettingsSchema.fields("geph").first { it.key == "exit" }, "DE")
    }
    @Test fun sheetWarpWg() = shot("sheet-warp-wg", Tab.Protocols, sheetMore = true) { selectCore("warp"); settingsCoreId = "warp" }
    @Test fun protocols() = shot("protocols", Tab.Protocols)
    @Test fun sheetXray() = shot("sheet-xray", Tab.Protocols) { selectCore("xray"); settingsCoreId = "xray" }
    @Test fun sheetXrayOpen() = shot("sheet-xray-open", Tab.Protocols, sheetMore = true) { selectCore("xray"); settingsCoreId = "xray" }
    @Test fun sheetWarp() = shot("sheet-warp", Tab.Protocols) { selectCore("warp"); settingsCoreId = "warp"; coreInfo["warp/forgetRoutes"] = "3" }
    @Test fun sheetWarpOpen() = shot("sheet-warp-open", Tab.Protocols, sheetMore = true) { selectCore("warp"); settingsCoreId = "warp" }
    @Test fun sheetLantern() = shot("sheet-lantern", Tab.Protocols) { selectCore("lantern"); settingsCoreId = "lantern" }
    @Test fun protocolsWarp() = shot("protocols-warp", Tab.Protocols) { selectCore("warp") }
    @Test fun xrayConnected() = shot("xray-connected", Tab.Xray) {
        conn = ConnState.Connected; connectMs = 1240; exitIp = "104.28.211.7"; liveCountry = "de"; livePing = 96
    }
    @Test fun xray() = shot("xray", Tab.Xray)
    @Test fun settings() = shot("settings", Tab.Settings, advanced = true)
    /** Logs must be reachable without opening Advanced (build.9 hid it there). */
    @Test fun settingsLogsVisible() = shot("settings-collapsed", Tab.Settings, Lang.EN, check = {
        rule.onNodeWithText("Logs").assertExists()
    })
    @Test fun logsSheet() = shot("logs", Tab.Settings, Lang.EN, logs = true, check = {
        // "Xray" also labels the bottom tab, so allow several matches.
        listOf("Xray", "WARP", "Lantern", "App/VPN").forEach { assert(rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()) { "missing log tab $it" } }
    }) {
        app.boltx.vpn.VpnBus.log("xray", "core started"); app.boltx.vpn.VpnBus.log("warp", "trying MASQUE")
    }
    /** Every core logo in a grid at carousel and list sizes, to eyeball crispness and alignment. */
    @Test fun logos() {
        rule.setContent {
            CompositionLocalProvider(LocalUseShaders provides false, LocalFrozenTime provides 3.2f) {
                BoltXTheme {
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier.fillMaxSize().background(app.boltx.ui.theme.BX.Midnight).padding(12.dp),
                    ) {
                        app.boltx.data.Cores.all.chunked(4).forEach { row ->
                            androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.padding(vertical = 4.dp)) {
                                row.forEach { core ->
                                    androidx.compose.foundation.layout.Column(
                                        androidx.compose.ui.Modifier.width(96.dp),
                                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                    ) {
                                        app.boltx.ui.components.CoreLogo(core, 56.dp)
                                        app.boltx.ui.theme.T(core.nameEn, size = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/boltx-logos.png")
    }

    @Test fun homeEnglish() = shot("home-en", Tab.Home, Lang.EN) { conn = ConnState.Connected; livePing = 84; exitIp = "185.220.101.42"; liveCountry = "nl" }
    @Test fun homeConnecting() = shot("home-connecting", Tab.Home) { selectCore("warp"); conn = ConnState.Connecting; connectDetail = "MASQUE · HTTP/2 · 162.159.199.2:443 · chatgpt.com" }
}
