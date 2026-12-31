package app.boltx

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import app.boltx.data.Appearance
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.data.Design
import app.boltx.data.NoirAccent
import app.boltx.data.NoirBg
import app.boltx.data.NoirHero
import app.boltx.data.NoirPrefs
import app.boltx.data.ThemeMode
import app.boltx.ui.BoltXApp
import app.boltx.ui.Lang
import app.boltx.ui.Tab
import app.boltx.ui.noir.flagPalette
import app.boltx.ui.theme.BoltXTheme
import app.boltx.ui.theme.LocalFrozenTime
import app.boltx.ui.theme.LocalUseShaders
import app.boltx.ui.theme.Look
import androidx.compose.ui.graphics.Color
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** build.14 screens: Noir flag colours for any exit (Foxx · Belgium), the app designs, Noir's own settings, «اتر», Foxx's non-web ports. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class Build14ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun has(text: String) = assert(rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) { "missing on screen: $text" }

    private fun shot(name: String, tab: Tab, look: Appearance, appearance: Boolean = false, check: () -> Unit = {}, setup: AppState.() -> Unit = {}) {
        app.boltx.vpn.Plan.lanternShipped = true
        app.boltx.vpn.Plan.foxxShipped = true
        app.boltx.vpn.Plan.aetherShipped = true
        Look.store = null
        Look.systemDark = true
        Look.a = look
        val st = AppState(null).apply { seedDemoServers(); setup() }
        rule.setContent {
            CompositionLocalProvider(LocalUseShaders provides false, LocalFrozenTime provides 3.2f) {
                BoltXTheme { BoltXApp(st, startTab = tab, appearanceOpen = appearance) }
            }
        }
        rule.mainClock.advanceTimeBy(2500)
        check()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/boltx-b14-$name.png")
    }

    /** The phone's case: connected through Foxx with a Belgian exit. */
    private fun AppState.foxxBelgium() {
        selectCore("mozilla"); launchedCore = "mozilla"; connectedCore = "mozilla"; foxxHasAccount = true
        conn = ConnState.Connected; livePing = 570; exitIp = "2a00:8c40:f09d:9b41::bcd:9b41"; liveCountry = "be"
        connectedAt = 1_000_000L; rxTotal = 180_000L; txTotal = 97_000L
    }

    private fun AppState.aetherNl() {
        selectCore("aether"); launchedCore = "aether"; connectedCore = "aether"
        conn = ConnState.Connected; livePing = 132; exitIp = "104.28.233.155"; liveCountry = "nl"; connectedRoute = "Aether · MASQUE · HTTP/2 · NL 104.28.233.155"
        connectedAt = 1_000_000L; rxTotal = 23_400_000L; txTotal = 1_900_000L
    }

    // ---- A: flag colours for every exit, from any core

    @Test fun belgiumHasFlagColours() {
        val p = flagPalette("be", Color.White, Color.Black)
        assertNotNull("Belgium must have flag colours", p)
        assertTrue(p!!.size >= 3)
        // every country BoltX has a flag for gets colours, so no exit stays white
        app.boltx.data.Countries.let { _ ->
            listOf("be", "ie", "ro", "pt", "dk", "no", "cz", "hu", "ua", "ir", "ae", "br", "in", "kr", "hk", "tw", "au").forEach {
                assertTrue("no flag colours for $it", (app.boltx.data.FlagColors.of(it)?.size ?: 0) >= 1)
            }
        }
        assertTrue(app.boltx.data.FlagColors.vertical("BE"))
    }

    @Test fun noirFoxxBelgiumDark() = shot("noir-foxx-be-dark", Tab.Home, Appearance(design = Design.Noir, theme = ThemeMode.Dark, noir = NoirPrefs(hero = NoirHero.Glow)),
        check = { has("فاکس"); has("570 ms") }) { foxxBelgium() }
    @Test fun noirFoxxBelgiumFlagHero() = shot("noir-foxx-be-flag", Tab.Home, Appearance(design = Design.Noir, theme = ThemeMode.Dark)) { foxxBelgium() }
    @Test fun noirFoxxBelgiumLightGlobe() = shot("noir-foxx-be-globe-light", Tab.Home,
        Appearance(design = Design.Noir, theme = ThemeMode.Light, noir = NoirPrefs(hero = NoirHero.Globe, stars = true))) { foxxBelgium() }
    @Test fun noirIdle() = shot("noir-idle", Tab.Home, Appearance(design = Design.Noir, theme = ThemeMode.Dark)) { selectCore("mozilla"); foxxHasAccount = true }
    @Test fun noirAccentBluePaper() = shot("noir-blue-paper", Tab.Home,
        Appearance(design = Design.Noir, theme = ThemeMode.Light, noir = NoirPrefs(accent = NoirAccent.Blue, background = NoirBg.Paper, glow = true, statusIndicator = true))) { foxxBelgium() }

    // ---- B: app designs, connected and disconnected

    @Test fun pixelConnected() = shot("pixel-connected", Tab.Home, Appearance(design = Design.Pixel), check = { has("570 ms"); has("بلژیک") }) { foxxBelgium() }
    @Test fun pixelIdle() = shot("pixel-idle", Tab.Home, Appearance(design = Design.Pixel), check = { has("اتصال") })
    @Test fun asciiConnected() = shot("ascii-connected", Tab.Home, Appearance(design = Design.Ascii), check = { has("132 ms") }) { aetherNl() }
    @Test fun asciiIdle() = shot("ascii-idle", Tab.Home, Appearance(design = Design.Ascii))
    @Test fun xpConnected() = shot("xp-connected", Tab.Home, Appearance(design = Design.Xp), check = { has("570 ms") }) { foxxBelgium() }
    @Test fun xpIdle() = shot("xp-idle", Tab.Home, Appearance(design = Design.Xp))

    @Config(sdk = [34], qualifiers = "w411dp-h1800dp-xhdpi")
    @Test fun appearancePixel() = shot("appearance-pixel", Tab.Settings, Appearance(design = Design.Pixel), appearance = true, check = {
        has("طراحی اپ"); has("هر طراحی تنظیمات خودش را دارد"); has("پرچم روی برج")
        assert(rule.onAllNodesWithText("بازنشانی نوآر").fetchSemanticsNodes().isEmpty()) { "Noir settings must hide in 8-bit" }
    })
    @Config(sdk = [34], qualifiers = "w411dp-h1800dp-xhdpi")
    @Test fun appearanceAscii() = shot("appearance-ascii", Tab.Settings, Appearance(design = Design.Ascii), appearance = true, check = { has("رنگ فسفر") })
    @Config(sdk = [34], qualifiers = "w411dp-h1800dp-xhdpi")
    @Test fun appearanceXp() = shot("appearance-xp", Tab.Settings, Appearance(design = Design.Xp), appearance = true, check = { has("نوار پیشرفت متحرک") })

    // ---- C: Noir's own settings

    @Config(sdk = [34], qualifiers = "w411dp-h6400dp-xhdpi")
    @Test fun appearanceNoirSettings() = shot("appearance-noir", Tab.Settings, Appearance(design = Design.Noir, theme = ThemeMode.Light), appearance = true, check = {
        listOf("رنگ اصلی", "پس‌زمینه", "درخشش", "مثل گوشی", "کره", "تونل", "ستاره‌ها", "درخشش اتصال", "تابلوی خروج",
            "پنهان شدن هنگام اسکرول", "نشانگر وضعیت", "سرور نمونه", "نوار سیگنال", "تراکم", "فونت").forEach(::has)
    })
    @Config(sdk = [34], qualifiers = "w411dp-h6400dp-xhdpi")
    @Test fun appearanceNoirSettingsDark() = shot("appearance-noir-dark", Tab.Settings,
        Appearance(design = Design.Noir, theme = ThemeMode.Dark, noir = NoirPrefs(accent = NoirAccent.Orange, background = NoirBg.Mist, hero = NoirHero.Tunnel)), appearance = true)

    // ---- D: «اتر»

    @Test fun aetherHome() = shot("aether-home-connected", Tab.Home, Appearance(), check = { has("اتر"); has("132 ms") }) { aetherNl() }
    @Config(sdk = [34], qualifiers = "w411dp-h1600dp-xxhdpi")
    @Test fun aetherSheet() = shot("sheet-aether", Tab.Protocols, Appearance(), check = { has("حالت"); has("فهرست SNI"); has("چرخش SNI") }) {
        selectCore("aether"); settingsCoreId = "aether"
    }

    // build.15: «اتر» › MASQUE with its own settings and the Handshake Helper
    @Config(sdk = [34], qualifiers = "w411dp-h2300dp-xxhdpi")
    @Test fun aetherMasqueSheet() = shot("sheet-aether-masque", Tab.Protocols, Appearance(), check = { has("Handshake Helper"); has("اسکن گیت‌وی"); has("بازکننده HTTP/3") }) {
        selectCore("aether"); settingsCoreId = "aether"
        app.boltx.data.CoreSettingsSchema.fields("aether").first { it.key == "protocol" }.let { setCoreValue("aether", it, "masque") }
    }

    // ---- fix 6: Foxx's non-web ports setting

    @Config(sdk = [34], qualifiers = "w411dp-h2300dp-xxhdpi")
    @Test fun foxxNonWebPorts() = shot("foxx-connection", Tab.Protocols, Appearance(), check = { has("پورت‌های غیر از وب از WARP") }) {
        selectCore("mozilla"); foxx.open = true; foxx.page = app.boltx.data.FoxxPage.Main
        foxx.accounts += app.boltx.data.FoxxAccount("a1", "user@example.com", 0, true, true, "ready", "", true, 0, 0, "")
        foxx.config = org.json.JSONObject("{}")
    }
}
