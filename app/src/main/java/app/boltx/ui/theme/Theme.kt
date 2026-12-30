package app.boltx.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.boltx.R

/** Active palette colours (see [Look]); reading them in composition/draw re-themes live. */
object BX {
    val Midnight: Color get() = Look.palette.bg
    val Midnight2: Color get() = Look.palette.bg2
    val Turquoise: Color get() = Look.palette.accent
    val TurquoiseSoft: Color get() = Look.palette.accentSoft
    val TurquoiseDeep: Color get() = Look.palette.accentDeep
    val OnAccent: Color get() = Look.palette.onAccent
    val Text: Color get() = Look.palette.text
    val Muted: Color get() = Look.palette.muted
    val Faint: Color get() = Look.palette.faint
    val Glass: Color get() = Look.palette.glass
    val GlassStrong: Color get() = Look.palette.glassStrong
    val Stroke: Color get() = Look.palette.stroke
    val GlassTop: Color get() = Look.palette.glassTop
    val GlassBottom: Color get() = Look.palette.glassBottom
    val Danger: Color get() = Look.palette.danger
}

val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val Archivo = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_medium, FontWeight.Medium),
    Font(R.font.archivo_medium, FontWeight.SemiBold),
    Font(R.font.archivo_bold, FontWeight.Bold),
)

val ArchivoWide = FontFamily(
    Font(R.font.archivo_wide_medium, FontWeight.Normal),
    Font(R.font.archivo_wide_medium, FontWeight.Medium),
    Font(R.font.archivo_wide_bold, FontWeight.SemiBold),
    Font(R.font.archivo_wide_bold, FontWeight.Bold),
)

/** Global switch so screenshot tests (Robolectric) can disable AGSL shaders and run the Canvas fallback. */
val LocalUseShaders = staticCompositionLocalOf { true }

/** Frozen-time mode for deterministic screenshots. */
val LocalFrozenTime = staticCompositionLocalOf<Float?> { null }

private fun hasPersian(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' }

/** Latin face of the active design: Inter for BoltX; Noir's «فونت» choice otherwise. */
val latinFont: FontFamily
    get() = when (Look.a.design) {
        app.boltx.data.Design.BoltX, app.boltx.data.Design.Xp -> Inter
        app.boltx.data.Design.Pixel, app.boltx.data.Design.Ascii -> FontFamily.Monospace
        app.boltx.data.Design.Noir -> when (Look.n.font) {
            app.boltx.data.NoirFont.Archivo -> Archivo
            app.boltx.data.NoirFont.Wide -> ArchivoWide
            app.boltx.data.NoirFont.System -> FontFamily.Default
        }
    }

/** Vazirmatn for Persian text, the design's Latin face for Latin text and numbers. */
fun fontFor(s: String): FontFamily = if (hasPersian(s)) Vazirmatn else latinFont

/** Noir «اعداد»: tabular (same-width) digits, or proportional like text. */
val digitFeatures: String?
    get() = if (Look.isNoir && Look.n.digits == app.boltx.data.Digits.Tabular) "tnum" else null

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = BX.Text,
    size: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign? = null,
    maxLines: Int = 1,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size,
        fontWeight = weight,
        fontFamily = fontFor(text),
        style = TextStyle(fontFeatureSettings = digitFeatures),
        textAlign = align,
        maxLines = maxLines,
        softWrap = maxLines > 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun BoltXTheme(content: @Composable () -> Unit) {
    val sysDark = isSystemInDarkTheme()
    SideEffect { if (Look.systemDark != sysDark) Look.systemDark = sysDark }
    val p = Look.palette
    val view = LocalView.current
    SideEffect {
        val w = (view.context as? Activity)?.window
        if (w != null && !view.isInEditMode) {
            WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !p.dark
                isAppearanceLightNavigationBars = !p.dark
            }
        }
    }
    val scheme = if (p.dark) {
        darkColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, surface = p.bg2, onSurface = p.text, onBackground = p.text)
    } else {
        lightColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, surface = p.bg2, onSurface = p.text, onBackground = p.text)
    }
    // «مقیاس همه‌چیز»: one density factor scales dp and sp alike (cards, buttons, icons, text).
    val base = LocalDensity.current
    val k = Look.a.scale / 100f
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalDensity provides Density(base.density * k, base.fontScale),
            LocalTextStyle provides TextStyle(fontFamily = Vazirmatn, color = p.text),
        ) {
            content()
        }
    }
}
