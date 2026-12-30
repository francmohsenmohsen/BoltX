package app.boltx.ui.noir

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import app.boltx.data.FlagColors
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.Look
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Flag colours for the hero plus how far to blend them in (0 = monochrome ink). */
class HeroTint(val colors: List<Color>, val amount: Float, /** Stripes run top to bottom (Belgium, France, Italy…). */ val vertical: Boolean = false) {
    /** The most saturated colour: the hero's centre dot and glow core. */
    val accent: Color get() = colors.maxBy(::saturation)
    /** Colours ordered most saturated first, for radial gradients. */
    val byVividness: List<Color> get() = colors.sortedByDescending(::saturation)
    fun mix(ink: Color, c: Color) = lerp(ink, c, amount)
}

private fun saturation(c: Color): Float {
    val mx = max(c.red, max(c.green, c.blue)); val mn = min(c.red, min(c.green, c.blue))
    return if (mx <= 0f) 0f else (mx - mn) / mx
}

/** Flag colours readable on [bg]: a colour too close to the background (white on light, black on dark) becomes [ink]. */
fun flagPalette(code: String?, ink: Color, bg: Color): List<Color>? =
    FlagColors.of(code)?.map { Color(it) }?.map { if (nearlySame(it, bg)) ink else it }

/** Only a colour that is practically the background (black on black, white on white) is swapped; dark blue or red on black stays. */
private fun nearlySame(a: Color, b: Color): Boolean =
    abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < 0.3f && abs(a.luminance() - b.luminance()) < 0.12f

/** Smoothly blends the hero to [code]'s flag while [active]; back to monochrome otherwise. «کاهش حرکت» snaps. */
@Composable
fun rememberHeroTint(code: String?, active: Boolean): HeroTint? {
    val target = if (active) flagPalette(code, BX.Text, BX.Midnight) else null
    val last = remember { mutableStateOf<List<Color>?>(null) }
    val amount by animateFloatAsState(if (target != null) 1f else 0f, if (Look.reduceMotion) snap() else tween(Look.ms(900)), label = "flagTint")
    SideEffect { if (target != null) last.value = target }
    val cs = target ?: last.value
    val lastCode = remember { mutableStateOf<String?>(null) }
    SideEffect { if (target != null) lastCode.value = code }
    return if (cs == null || amount <= 0f) null else HeroTint(cs, amount, FlagColors.vertical(if (target != null) code else lastCode.value))
}
