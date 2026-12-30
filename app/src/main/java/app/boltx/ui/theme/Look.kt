package app.boltx.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import app.boltx.data.Appearance
import app.boltx.data.AppearanceStore
import app.boltx.data.Design
import app.boltx.data.NoirPrefs
import app.boltx.data.PageAnim
import app.boltx.data.ThemeMode

/** Colours of one design in one brightness. [BX] reads the active one, so every screen re-themes live. */
data class Palette(
    val bg: Color, val bg2: Color,
    val accent: Color, val accentSoft: Color, val accentDeep: Color, val onAccent: Color,
    val text: Color, val muted: Color, val faint: Color,
    val glass: Color, val glassStrong: Color, val stroke: Color,
    val glassTop: Color, val glassBottom: Color,
    val danger: Color,
    val dark: Boolean,
)

object Palettes {
    val BoltXDark = Palette(
        bg = Color(0xFF070B14), bg2 = Color(0xFF0C1322),
        accent = Color(0xFF1ED6C8), accentSoft = Color(0xFF7FF3EA), accentDeep = Color(0xFF0B8F8E), onAccent = Color(0xFF070B14),
        text = Color(0xFFEAF6F7), muted = Color(0xFF8A9BAE), faint = Color(0xFF55657A),
        glass = Color(0x14FFFFFF), glassStrong = Color(0x22FFFFFF), stroke = Color(0x26FFFFFF),
        glassTop = Color(0x16FFFFFF), glassBottom = Color(0x09FFFFFF),
        danger = Color(0xFFFF6B7A), dark = true,
    )
    val BoltXLight = Palette(
        bg = Color(0xFFE9F0F3), bg2 = Color(0xFFF7FAFB),
        accent = Color(0xFF0A9F96), accentSoft = Color(0xFF0B7C77), accentDeep = Color(0xFF07716C), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF0B1A24), muted = Color(0xFF55667A), faint = Color(0xFF94A3B2),
        glass = Color(0x0D0B1A24), glassStrong = Color(0x170B1A24), stroke = Color(0x1F0B1A24),
        glassTop = Color(0xC8FFFFFF), glassBottom = Color(0x99FFFFFF),
        danger = Color(0xFFD23A4C), dark = false,
    )
    val NoirLight = Palette(
        bg = Color(0xFFFFFFFF), bg2 = Color(0xFFF4F4F4),
        accent = Color(0xFF0A0A0A), accentSoft = Color(0xFF2B2B2B), accentDeep = Color(0xFF000000), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF0A0A0A), muted = Color(0xFF6E6E6E), faint = Color(0xFFABABAB),
        glass = Color(0x0A000000), glassStrong = Color(0x14000000), stroke = Color(0x0F000000),
        glassTop = Color(0xFFF4F4F4), glassBottom = Color(0xFFF4F4F4),
        danger = Color(0xFFD32F2F), dark = false,
    )
    val NoirDark = Palette(
        bg = Color(0xFF000000), bg2 = Color(0xFF121212),
        accent = Color(0xFFFFFFFF), accentSoft = Color(0xFFDDDDDD), accentDeep = Color(0xFFFFFFFF), onAccent = Color(0xFF000000),
        text = Color(0xFFF5F5F5), muted = Color(0xFF8E8E8E), faint = Color(0xFF545454),
        glass = Color(0x12FFFFFF), glassStrong = Color(0x1FFFFFFF), stroke = Color(0x14FFFFFF),
        glassTop = Color(0xFF151515), glassBottom = Color(0xFF151515),
        danger = Color(0xFFFF6B6B), dark = true,
    )
}

/** The live appearance. Changes persist through [store] and apply app-wide immediately. */
object Look {
    var a by mutableStateOf(Appearance())
    /** Set from the device's night mode (MainActivity / BoltXTheme). */
    var systemDark by mutableStateOf(true)
    var store: AppearanceStore? = null

    fun update(f: (Appearance) -> Appearance) {
        val next = f(a)
        if (next == a) return
        a = next
        store?.save(next)
    }

    fun noir(f: (NoirPrefs) -> NoirPrefs) = update { it.copy(noir = f(it.noir)) }

    val isNoir: Boolean get() = a.design == Design.Noir
    val n: NoirPrefs get() = a.noir
    val dark: Boolean get() = when (a.theme) { ThemeMode.Dark -> true; ThemeMode.Light -> false; ThemeMode.System -> systemDark }
    val reduceMotion: Boolean get() = a.reduceMotion

    val palette: Palette
        get() = when {
            isNoir && dark -> Palettes.NoirDark
            isNoir -> Palettes.NoirLight
            dark -> Palettes.BoltXDark
            else -> Palettes.BoltXLight
        }

    /** Milliseconds adjusted by «سرعت انیمیشن». */
    fun ms(base: Int): Int = (base / a.animSpeed).toInt().coerceAtLeast(1)
}

/** Screen-to-screen transition chosen in «انیمیشن صفحه‌ها». [forward] = moving to a later tab/page. */
fun pageTransition(anim: PageAnim, forward: Boolean, rtl: Boolean): ContentTransform {
    val sp = Look.a.animSpeed
    if (Look.reduceMotion) return fadeIn(tween(Look.ms(120))) togetherWith fadeOut(tween(Look.ms(90)))
    val sign = (if (forward) 1 else -1) * (if (rtl) -1 else 1)
    return when (anim) {
        PageAnim.Rise -> (fadeIn(tween(Look.ms(260))) + slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow * sp * sp)) { (if (forward) 1 else -1) * it / 14 })
            .togetherWith(fadeOut(tween(Look.ms(160))))
        PageAnim.Fade -> fadeIn(tween(Look.ms(320))) togetherWith fadeOut(tween(Look.ms(220)))
        PageAnim.Slide -> (slideInHorizontally(tween(Look.ms(320))) { sign * it } + fadeIn(tween(Look.ms(200))))
            .togetherWith(slideOutHorizontally(tween(Look.ms(320))) { -sign * it / 3 } + fadeOut(tween(Look.ms(220))))
        PageAnim.Zoom -> (scaleIn(tween(Look.ms(300)), initialScale = 0.88f) + fadeIn(tween(Look.ms(260))))
            .togetherWith(scaleOut(tween(Look.ms(220)), targetScale = 1.06f) + fadeOut(tween(Look.ms(180))))
        PageAnim.None -> EnterTransition.None togetherWith ExitTransition.None
    }
}
