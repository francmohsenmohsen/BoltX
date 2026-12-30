package app.boltx

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.boltx.data.Appearance
import app.boltx.data.AppearanceStore
import app.boltx.data.ConnectStyle
import app.boltx.data.Design
import app.boltx.data.Digits
import app.boltx.data.ExitBoard
import app.boltx.data.HomeBlock
import app.boltx.data.NoirFont
import app.boltx.data.NoirHero
import app.boltx.data.NoirPrefs
import app.boltx.data.PageAnim
import app.boltx.data.RowDensity
import app.boltx.data.ThemeMode
import app.boltx.data.moved
import app.boltx.ui.theme.Look
import app.boltx.ui.theme.Palettes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

/** «رابط کاربری» settings: serialisation, clamping and real DataStore persistence. */
@RunWith(RobolectricTestRunner::class)
class AppearanceTest {
    private val custom = Appearance(
        theme = ThemeMode.Light, scale = 137, reduceMotion = true, pageAnim = PageAnim.Zoom, animSpeed = 1.5f, design = Design.Noir,
        noir = NoirPrefs(
            radius = 8, hero = NoirHero.Tunnel, stars = true, connectGlow = false, flagColors = false, exitBoard = ExitBoard.Plain, connect = ConnectStyle.Slide,
            blocks = listOf(HomeBlock.Plan, HomeBlock.Quick, HomeBlock.Exit, HomeBlock.Speed), hidden = setOf(HomeBlock.Speed),
            dockGlass = false, dockBlur = 80, rowFlag = false, rowSignal = false, rowPing = false, rowProtocol = false,
            density = RowDensity.Compact, font = NoirFont.Wide, digits = Digits.Proportional,
            springPress = false, tilt = true, rollingDigits = false, haptics = false,
        ),
    )

    @Test fun defaultsRoundTrip() = assertEquals(Appearance(), Appearance.fromMap(Appearance().toMap()))

    @Test fun everySettingRoundTrips() = assertEquals(custom, Appearance.fromMap(custom.toMap()))

    @Test fun emptyMapGivesDefaults() = assertEquals(Appearance(), Appearance.fromMap(emptyMap()))

    @Test fun scaleIsClamped() {
        assertEquals(50, Appearance.clampScale(10))
        assertEquals(200, Appearance.clampScale(500))
        assertEquals(137, Appearance.clampScale(137))
        assertEquals(200, Appearance.fromMap(mapOf("scale" to "999")).scale)
        assertEquals(50, Appearance.fromMap(mapOf("scale" to "-3")).scale)
        assertEquals(100, Appearance.fromMap(mapOf("scale" to "big")).scale)
    }

    @Test fun customFieldParsing() {
        assertNull(Appearance.parseScale("abc"))
        assertNull(Appearance.parseScale(""))
        assertEquals(200, Appearance.parseScale("300"))
        assertEquals(50, Appearance.parseScale("12"))
        assertEquals(85, Appearance.parseScale(" 85% "))
        assertEquals(115, Appearance.parseScale("۱۱۵"))
    }

    @Test fun corruptValuesFallBack() {
        val a = Appearance.fromMap(
            mapOf(
                "theme" to "Purple", "animSpeed" to "9", "noir.radius" to "-4", "noir.dockBlur" to "250",
                "noir.blocks" to "Plan,Exit,Bogus,Exit", "noir.stars" to "yes", "design" to "Noir",
            ),
        )
        assertEquals(ThemeMode.Dark, a.theme)
        assertEquals(2f, a.animSpeed)
        assertEquals(0, a.noir.radius)
        assertEquals(100, a.noir.dockBlur)
        assertEquals(listOf(HomeBlock.Plan, HomeBlock.Exit, HomeBlock.Speed, HomeBlock.Quick), a.noir.blocks)
        assertEquals(false, a.noir.stars)
        assertEquals(Design.Noir, a.design)
    }

    @Test fun flagColourTable() {
        listOf("DE", "NL", "US", "GB", "FR", "TR", "FI", "JP", "SE", "CH", "LT", "SG", "CA", "IT", "AL", "AT", "PL", "ES").forEach {
            assertTrue("missing $it", (app.boltx.data.FlagColors.of(it)?.size ?: 0) >= 2)
        }
        assertEquals(listOf(0xFF000000, 0xFFDD0000, 0xFFFFCE00), app.boltx.data.FlagColors.of("de"))
        assertEquals(app.boltx.data.FlagColors.of("GB"), app.boltx.data.FlagColors.of("uk"))
        assertNull(app.boltx.data.FlagColors.of("zz"))
        assertNull(app.boltx.data.FlagColors.of(null))
        assertEquals(true, NoirPrefs().flagColors)
        assertEquals(true, custom.resetNoir().noir.flagColors)
    }

    /** build.14: Noir colour / hero / dock settings and the 8-bit, ASCII and XP designs persist. */
    @Test fun build14SettingsRoundTrip() {
        val b14 = custom.copy(
            design = Design.Ascii,
            noir = custom.noir.copy(accent = app.boltx.data.NoirAccent.Gold, background = app.boltx.data.NoirBg.Mist, glow = true,
                hero = NoirHero.Globe, hideDockOnScroll = true, statusIndicator = true),
            pixel = app.boltx.data.PixelPrefs(towerFlag = false, twinkle = false, flagColors = false),
            ascii = app.boltx.data.AsciiPrefs(phosphor = app.boltx.data.Phosphor.Amber, scanlines = false, spin = false, flagColors = false),
            xp = app.boltx.data.XpPrefs(wallpaper = false, marquee = false, flagColors = false),
        )
        assertEquals(b14, Appearance.fromMap(b14.toMap()))
        assertEquals(NoirHero.Flag, NoirPrefs().hero)
        assertEquals(app.boltx.data.NoirAccent.Ink, NoirPrefs().accent)
        // the defaults leave Noir's palettes exactly as before
        val saved = Look.a
        try {
            Look.store = null
            Look.a = Appearance(design = Design.Noir, theme = ThemeMode.Light)
            assertEquals(Palettes.NoirLight, Look.palette)
            Look.noir { it.copy(accent = app.boltx.data.NoirAccent.Blue) }
            assertEquals(androidx.compose.ui.graphics.Color(0xFF2F6BFF), Look.palette.accent)
            Look.update { it.copy(design = Design.Ascii, ascii = it.ascii.copy(phosphor = app.boltx.data.Phosphor.Amber)) }
            assertEquals(Palettes.AsciiAmber, Look.palette)
            Look.update { it.copy(design = Design.Xp) }
            assertEquals(Palettes.Xp, Look.palette)
        } finally { Look.a = saved }
    }

    @Test fun resetNoirKeepsGlobalSettings() {
        val r = custom.resetNoir()
        assertEquals(NoirPrefs(), r.noir)
        assertEquals(custom.copy(noir = NoirPrefs()), r)
    }

    @Test fun reorderBlocks() {
        val l = HomeBlock.entries.toList()
        assertEquals(listOf(HomeBlock.Speed, HomeBlock.Exit, HomeBlock.Quick, HomeBlock.Plan), l.moved(HomeBlock.Speed, -1))
        assertEquals(l, l.moved(HomeBlock.Exit, -1))
        assertEquals(l, l.moved(HomeBlock.Plan, 1))
    }

    @Test fun paletteFollowsDesignAndTheme() {
        val saved = Look.a
        try {
            Look.store = null
            Look.a = Appearance(design = Design.Noir, theme = ThemeMode.Light)
            assertEquals(Palettes.NoirLight, Look.palette)
            Look.update { it.copy(theme = ThemeMode.Dark) }
            assertEquals(Palettes.NoirDark, Look.palette)
            Look.update { it.copy(design = Design.BoltX) }
            assertEquals(Palettes.BoltXDark, Look.palette)
            Look.systemDark = false
            Look.update { it.copy(theme = ThemeMode.System) }
            assertEquals(Palettes.BoltXLight, Look.palette)
        } finally {
            Look.a = saved; Look.systemDark = true
        }
    }

    @Test fun dataStorePersistsAcrossInstances() {
        val dir = Files.createTempDirectory("appearance").toFile()
        val file = File(dir, "appearance.preferences_pb")
        val scope1 = CoroutineScope(Dispatchers.IO + Job())
        runBlocking {
            AppearanceStore(PreferenceDataStoreFactory.create(scope = scope1) { file }, scope1).write(custom)
            scope1.coroutineContext[Job]!!.cancelAndJoin()
        }
        assertTrue(file.length() > 0)
        val scope2 = CoroutineScope(Dispatchers.IO + Job())
        val back = runBlocking { AppearanceStore(PreferenceDataStoreFactory.create(scope = scope2) { file }, scope2).read() }
        assertEquals(custom, back)
        runBlocking { scope2.coroutineContext[Job]!!.cancelAndJoin() }
        dir.deleteRecursively()
    }
}
