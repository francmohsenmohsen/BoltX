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
import app.boltx.ui.theme.Look
import app.boltx.data.Appearance
import app.boltx.data.Design
import app.boltx.data.ThemeMode
import app.boltx.data.NoirPrefs
import app.boltx.data.ConnectStyle
import app.boltx.data.NoirHero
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

    private fun shot(name: String, tab: Tab, lang: Lang = Lang.FA, advanced: Boolean = false, sheetMore: Boolean = false, logs: Boolean = false,
                     look: Appearance = Appearance(), appearance: Boolean = false, check: () -> Unit = {}, setup: AppState.() -> Unit = {}) {
        app.boltx.vpn.Plan.lanternShipped = true
        Look.store = null
        Look.systemDark = true
        Look.a = look
        val st = AppState(null).apply {
            if (lang == Lang.EN) setLanguage(Lang.EN)
            seedDemoServers()
            setup()
        }
        rule.setContent {
            CompositionLocalProvider(LocalUseShaders provides false, LocalFrozenTime provides 3.2f) {
                BoltXTheme { BoltXApp(st, startTab = tab, settingsAdvancedOpen = advanced, coreSheetMoreOpen = sheetMore, logsOpen = logs, appearanceOpen = appearance) }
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

    // ------------------------------------------------------------ «رابط کاربری» (appearance)
    private val noirLight = Appearance(design = Design.Noir, theme = ThemeMode.Light)

    /** The new settings page in the BoltX design (tall window so the whole page is in one image). */
    @Config(sdk = [34], qualifiers = "w411dp-h2300dp-xhdpi")
    @Test fun appearanceBoltX() = shot("appearance-boltx", Tab.Settings, appearance = true, check = {
        rule.onNodeWithText("مقیاس همه‌چیز").assertExists()
        rule.onNodeWithText("پرچم پس‌زمینه").assertExists()
        assert(rule.onAllNodesWithText("بازنشانی نوآر").fetchSemanticsNodes().isEmpty()) { "Noir settings must hide in BoltX" }
    })

    /** Same page with Noir active: its own settings appear, BoltX's flag toggle hides. */
    @Config(sdk = [34], qualifiers = "w411dp-h5600dp-xhdpi")
    @Test fun appearanceNoir() = shot("appearance-noir", Tab.Settings, look = noirLight, appearance = true, check = {
        rule.onNodeWithText("بازنشانی نوآر").assertExists()
        rule.onNodeWithText("گردی گوشه‌ها").assertExists()
        rule.onNodeWithText("رنگ پرچم هنگام اتصال").assertExists()
        assert(rule.onAllNodesWithText("پرچم پس‌زمینه").fetchSemanticsNodes().isEmpty()) { "BoltX settings must hide in Noir" }
    })

    @Config(sdk = [34], qualifiers = "w411dp-h2300dp-xhdpi")
    @Test fun appearanceBoltXLight() = shot("appearance-boltx-light", Tab.Settings, look = Appearance(theme = ThemeMode.Light), appearance = true)

    @Test fun noirHome() = shot("noir-home", Tab.Home, look = noirLight) {
        conn = ConnState.Connected; livePing = 84; exitIp = "185.220.101.42"; liveCountry = "de"; liveRx = 12_800_000
        speedHistory.addAll(List(32) { i -> 0.4f + 0.3f * kotlin.math.sin(i * 0.6f) })
    }
    @Test fun noirHomeDarkRing() = shot("noir-home-dark-ring", Tab.Home,
        look = Appearance(design = Design.Noir, theme = ThemeMode.Dark, noir = NoirPrefs(connect = ConnectStyle.Ring, hero = NoirHero.Tunnel, stars = true)))
    @Test fun noirHomeSlide() = shot("noir-home-slide", Tab.Home, look = noirLight.copy(noir = NoirPrefs(connect = ConnectStyle.Slide, hero = NoirHero.Simple)))
    /** Flag colours on connect: Germany (dark, glow) and Netherlands (light, tunnel). */
    @Test fun noirHomeConnectedDE() = shot("noir-home-connected-de", Tab.Home, look = Appearance(design = Design.Noir, theme = ThemeMode.Dark)) {
        conn = ConnState.Connected; livePing = 84; exitIp = "185.220.101.42"; liveCountry = "de"; liveRx = 12_800_000
    }
    @Test fun noirHomeConnectedNL() = shot("noir-home-connected-nl", Tab.Home, look = noirLight.copy(noir = NoirPrefs(hero = NoirHero.Tunnel))) {
        conn = ConnState.Connected; livePing = 61; exitIp = "185.107.56.10"; liveCountry = "nl"; liveRx = 9_400_000
    }
    @Test fun noirHomeConnectedSimpleUS() = shot("noir-home-connected-us-simple", Tab.Home, look = noirLight.copy(noir = NoirPrefs(hero = NoirHero.Simple))) {
        conn = ConnState.Connected; livePing = 140; exitIp = "104.28.211.7"; liveCountry = "us"
    }
    @Test fun noirXray() = shot("noir-xray", Tab.Xray, look = noirLight)
    @Test fun boltxLightHome() = shot("boltx-light-home", Tab.Home, look = Appearance(theme = ThemeMode.Light))
    @Test fun scaled130() = shot("scale-130", Tab.Settings, look = Appearance(scale = 130))

    // ---------------------------------------------------------------- build.13

    private fun has(text: String) = assert(rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) { "missing on screen: $text" }

    /** Noir home uses the same real data as BoltX's card: Smart winner, ping, exit country/IP, server, duration, bytes. */
    @Config(sdk = [34], qualifiers = "w411dp-h1400dp-xxhdpi")
    @Test fun noirHomeConnectedSmart() = shot("noir-home-connected-smart", Tab.Home, look = Appearance(design = Design.Noir, theme = ThemeMode.Dark), check = {
        has("هوشمند ← وارپ")
        has("\u200E↓ 46.3 MB   ↑ 3.1 MB")
    }) {
        selectCore("auto"); launchedCore = "auto"; connectedCore = "warp"
        conn = ConnState.Connected; livePing = 182; exitIp = "104.28.211.7"; liveCountry = "de"; connectedRoute = "WireGuard · 162.159.192.7:2408"
        connectedAt = 1_000_000L; rxTotal = 48_500_000L; txTotal = 3_200_000L
    }

    /** Foxx chosen without an account: the «ورود به حساب Firefox» button is on Home. */
    @Test fun homeFoxxNoAccount() = shot("home-foxx-signin", Tab.Home, check = {
        has("ورود به حساب Firefox")
    }) { selectCore("mozilla"); foxxHasAccount = false }

    @Test fun noirHomeFoxxNoAccount() = shot("noir-home-foxx-signin", Tab.Home, look = noirLight, check = {
        has("ورود به حساب Firefox")
    }) { selectCore("mozilla"); foxxHasAccount = false }

    @Test fun sheetFoxx() = shot("sheet-foxx", Tab.Protocols, check = {
        has("ورود به حساب Firefox")
        has("حساب‌ها، سرور، WARP و تنظیمات Foxx")
    }) { selectCore("mozilla"); settingsCoreId = "mozilla"; coreInfo["mozilla/account"] = "حسابی ندارد" }

    private fun AppState.demoFoxx(page: app.boltx.data.FoxxPage) {
        selectCore("mozilla")
        foxx.open = true; foxx.page = page
        foxx.accounts += app.boltx.data.FoxxAccount("a1", "jansnojan@gmail.com", 0, true, true, "ready", "", true, 0, 0, "")
        foxx.accounts += app.boltx.data.FoxxAccount("a2", "second.fox@example.com", 1, true, false, "ready", "", false, 50_000_000_000, 31_400_000_000, "")
        foxx.locations += app.boltx.data.FoxxLocation("DE", "Germany", "Frankfurt", true, 96, "")
        foxx.locations += app.boltx.data.FoxxLocation("NL", "Netherlands", "Amsterdam", false, 118, "")
        foxx.locations += app.boltx.data.FoxxLocation("US", "United States", "New York", false, 0, "timeout")
        foxx.selection = "DE"
        foxx.config = org.json.JSONObject("{}")
        foxx.warpSniNow = "android.chat.openai.com"
    }

    @Config(sdk = [34], qualifiers = "w411dp-h2000dp-xxhdpi")
    @Test fun foxxScreen() = shot("foxx", Tab.Protocols, check = {
        has("ورود به حساب Firefox")
        has("فعال")
        has("∞ حجم نامحدود")
    }) { demoFoxx(app.boltx.data.FoxxPage.Main) }

    @Config(sdk = [34], qualifiers = "w411dp-h2300dp-xxhdpi")
    @Test fun foxxWarp() = shot("foxx-warp", Tab.Protocols, check = {
        has("حالت WARP")
        has("تست WARP")
    }) { demoFoxx(app.boltx.data.FoxxPage.Warp) }

    /** Lantern: «کشور» from Lantern's own list, «اگر کشور انتخابی وصل نشد», «حجم رایگان» from its data-cap report, and the explainer. */
    @Config(sdk = [34], qualifiers = "w411dp-h1600dp-xxhdpi")
    @Test fun sheetLanternCountry() = shot("sheet-lantern-country", Tab.Protocols, check = {
        has("اگر کشور انتخابی وصل نشد")
        has("لنترن الان برای شما سقف حجم ندارد")
        has("این چطور کار می‌کند")
    }) {
        selectCore("lantern"); settingsCoreId = "lantern"
        dynamicOptions["lantern/country"] = listOf(app.boltx.data.Opt("", app.boltx.data.L("خودکار", "Auto"))) +
            listOf("de" to "آلمان", "nl" to "هلند", "us" to "آمریکا", "gb" to "انگلستان").map { (cc, n) -> app.boltx.data.Opt(cc, app.boltx.data.L(n, cc)) }
        setCoreValue("lantern", app.boltx.data.CoreSettingsSchema.fields("lantern").first { it.key == "country" }, "de")
        coreInfo["lantern/quota"] = "لنترن الان برای شما سقف حجم ندارد"
    }

    @Test fun lanternPrompt() = shot("lantern-prompt", Tab.Home, check = {
        has("کشور انتخابی وصل نشد")
        has("این بار کشور خودکار")
    }) { selectCore("lantern"); lanternPrompt = "de" }
}
