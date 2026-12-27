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
import org.junit.Rule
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

    private fun shot(name: String, tab: Tab, lang: Lang = Lang.FA, advanced: Boolean = false, setup: AppState.() -> Unit = {}) {
        val st = AppState(null).apply {
            if (lang == Lang.EN) setLanguage(Lang.EN)
            seedDemoServers()
            setup()
        }
        rule.setContent {
            CompositionLocalProvider(LocalUseShaders provides false, LocalFrozenTime provides 3.2f) {
                BoltXTheme { BoltXApp(st, startTab = tab, settingsAdvancedOpen = advanced) }
            }
        }
        rule.mainClock.advanceTimeBy(2500)
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/boltx-$name.png")
    }

    @Test fun homeIdle() = shot("home", Tab.Home)
    @Test fun homeConnected() = shot("home-connected", Tab.Home) {
        conn = ConnState.Connected; livePing = 96
        speedHistory.addAll(List(32) { i -> 0.4f + 0.3f * kotlin.math.sin(i * 0.6f) + if (i > 22) 0.2f else 0f })
    }
    @Test fun protocols() = shot("protocols", Tab.Protocols)
    @Test fun xray() = shot("xray", Tab.Xray)
    @Test fun settings() = shot("settings", Tab.Settings, advanced = true)
    @Test fun homeEnglish() = shot("home-en", Tab.Home, Lang.EN) { conn = ConnState.Connected; livePing = 84 }
}
