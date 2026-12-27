package app.boltx.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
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

object BX {
    val Midnight = Color(0xFF070B14)
    val Midnight2 = Color(0xFF0C1322)
    val Turquoise = Color(0xFF1ED6C8)
    val TurquoiseSoft = Color(0xFF7FF3EA)
    val TurquoiseDeep = Color(0xFF0B8F8E)
    val Text = Color(0xFFEAF6F7)
    val Muted = Color(0xFF8A9BAE)
    val Faint = Color(0xFF55657A)
    val Glass = Color(0x14FFFFFF)
    val GlassStrong = Color(0x22FFFFFF)
    val Stroke = Color(0x26FFFFFF)
    val Danger = Color(0xFFFF6B7A)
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

/** Global switch so screenshot tests (Robolectric) can disable AGSL shaders and run the Canvas fallback. */
val LocalUseShaders = staticCompositionLocalOf { true }

/** Frozen-time mode for deterministic screenshots. */
val LocalFrozenTime = staticCompositionLocalOf<Float?> { null }

private fun hasPersian(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' }

/** Vazirmatn for Persian text, Inter for Latin text and numbers. */
fun fontFor(s: String): FontFamily = if (hasPersian(s)) Vazirmatn else Inter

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
        textAlign = align,
        maxLines = maxLines,
        softWrap = maxLines > 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun BoltXTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BX.Turquoise,
            onPrimary = BX.Midnight,
            background = BX.Midnight,
            surface = BX.Midnight2,
            onSurface = BX.Text,
            onBackground = BX.Text,
        ),
    ) {
        CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = Vazirmatn, color = BX.Text)) {
            content()
        }
    }
}
