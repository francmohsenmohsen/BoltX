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
    /** «۸ بیتی»: a night city in a few flat colours. */
    val Pixel = Palette(
        bg = Color(0xFF12123A), bg2 = Color(0xFF1C1C4E),
        accent = Color(0xFFFFE14D), accentSoft = Color(0xFFFFF0A0), accentDeep = Color(0xFFE0B400), onAccent = Color(0xFF12123A),
        text = Color(0xFFF4F1E1), muted = Color(0xFF9C9CCB), faint = Color(0xFF5B5B93),
        glass = Color(0x1FFFFFFF), glassStrong = Color(0x2EFFFFFF), stroke = Color(0x40FFFFFF),
        glassTop = Color(0xFF22225A), glassBottom = Color(0xFF22225A),
        danger = Color(0xFFFF5A6E), dark = true,
    )
    /** «اسکی»: phosphor on black. */
    val AsciiGreen = Palette(
        bg = Color(0xFF000000), bg2 = Color(0xFF041004),
        accent = Color(0xFF39FF6A), accentSoft = Color(0xFF9DFFB4), accentDeep = Color(0xFF1FA845), onAccent = Color(0xFF000000),
        text = Color(0xFF7CFF9A), muted = Color(0xFF3FAF5C), faint = Color(0xFF1F6A33),
        glass = Color(0x1239FF6A), glassStrong = Color(0x2239FF6A), stroke = Color(0x5539FF6A),
        glassTop = Color(0xFF031203), glassBottom = Color(0xFF031203),
        danger = Color(0xFFFF5050), dark = true,
    )
    val AsciiAmber = AsciiGreen.copy(
        accent = Color(0xFFFFB000), accentSoft = Color(0xFFFFD480), accentDeep = Color(0xFFB37B00),
        text = Color(0xFFFFC23D), muted = Color(0xFFB38627), faint = Color(0xFF6B5017), bg2 = Color(0xFF100B02),
        glass = Color(0x12FFB000), glassStrong = Color(0x22FFB000), stroke = Color(0x55FFB000),
        glassTop = Color(0xFF120D03), glassBottom = Color(0xFF120D03),
    )
    /** «ایکس‌پی»: a beige window on a blue desktop. */
    val Xp = Palette(
        bg = Color(0xFFECE9D8), bg2 = Color(0xFFF7F5EC),
        accent = Color(0xFF245EDB), accentSoft = Color(0xFF6E9BF0), accentDeep = Color(0xFF0A3CA8), onAccent = Color(0xFFFFFFFF),
        text = Color(0xFF111111), muted = Color(0xFF555555), faint = Color(0xFF9A9A90),
        glass = Color(0x10000000), glassStrong = Color(0x1C000000), stroke = Color(0x40000000),
        glassTop = Color(0xFFFFFFFF), glassBottom = Color(0xFFF1EFE2),
        danger = Color(0xFFCC2A2A), dark = false,
    )

    /** Noir with its «رنگ اصلی» and «پس‌زمینه»; the defaults give [NoirLight] / [NoirDark] unchanged. */
    fun noir(dark: Boolean, accent: app.boltx.data.NoirAccent, bg: app.boltx.data.NoirBg, dynamic: Color?): Palette {
        var p = if (dark) NoirDark else NoirLight
        p = when (bg) {
            app.boltx.data.NoirBg.White -> p
            app.boltx.data.NoirBg.Paper -> if (dark) p.copy(bg = Color(0xFF14110C), bg2 = Color(0xFF221D15), glassTop = Color(0xFF221D15), glassBottom = Color(0xFF221D15))
                else p.copy(bg = Color(0xFFF7F2E7), bg2 = Color(0xFFEDE6D6), glassTop = Color(0xFFEDE6D6), glassBottom = Color(0xFFEDE6D6))
            app.boltx.data.NoirBg.Mist -> if (dark) p.copy(bg = Color(0xFF0C1014), bg2 = Color(0xFF181E25), glassTop = Color(0xFF181E25), glassBottom = Color(0xFF181E25))
                else p.copy(bg = Color(0xFFEEF1F5), bg2 = Color(0xFFE1E6EC), glassTop = Color(0xFFE1E6EC), glassBottom = Color(0xFFE1E6EC))
        }
        val a = when (accent) {
            app.boltx.data.NoirAccent.Ink -> return p
            app.boltx.data.NoirAccent.Rainbow -> dynamic ?: return p
            else -> Color(accent.argb)
        }
        return p.copy(accent = a, accentSoft = a.copy(alpha = 0.8f), accentDeep = a, onAccent = Color.White)
    }
}

/** The live appearance. Changes persist through [store] and apply app-wide immediately. */
object Look {
    var a by mutableStateOf(Appearance())
    /** Set from the device's night mode (MainActivity / BoltXTheme). */
    var systemDark by mutableStateOf(true)
    var store: AppearanceStore? = null
    /** Noir «رنگین‌کمان/پویا»: the exit flag's colour while connected, else a slowly turning hue (set by BoltXApp). */
    var dynamicAccent by mutableStateOf<Color?>(null)

    fun update(f: (Appearance) -> Appearance) {
        val next = f(a)
        if (next == a) return
        a = next
        store?.save(next)
    }

    fun noir(f: (NoirPrefs) -> NoirPrefs) = update { it.copy(noir = f(it.noir)) }

    val isNoir: Boolean get() = a.design == Design.Noir
    /** Noir and the designs that share its layout (pill dock, their own Home): 8-bit, ASCII, XP. */
    val isNoirFamily: Boolean get() = a.design != Design.BoltX
    val n: NoirPrefs get() = a.noir
    val dark: Boolean get() = when (a.design) {
        Design.Pixel, Design.Ascii -> true
        Design.Xp -> false
        else -> when (a.theme) { ThemeMode.Dark -> true; ThemeMode.Light -> false; ThemeMode.System -> systemDark }
    }
    val reduceMotion: Boolean get() = a.reduceMotion

    val palette: Palette
        get() = when (a.design) {
            Design.Noir -> Palettes.noir(dark, a.noir.accent, a.noir.background, dynamicAccent)
            Design.Pixel -> Palettes.Pixel
            Design.Ascii -> if (a.ascii.phosphor == app.boltx.data.Phosphor.Amber) Palettes.AsciiAmber else Palettes.AsciiGreen
            Design.Xp -> Palettes.Xp
            Design.BoltX -> if (dark) Palettes.BoltXDark else Palettes.BoltXLight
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
