package app.boltx.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.R
import app.boltx.data.Core
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.T

/**
 * How a core's official logo is drawn inside the round badge.
 * res = null -> clean monogram (project publishes no logo). zoom > 1 crops an adaptive-icon foreground
 * (108-unit canvas) to its round-launcher safe zone; inset pads a bare mark inside the circle.
 * Sources and trademark notes: THIRD_PARTY_NOTICES.md.
 */
data class LogoSpec(
    @DrawableRes val res: Int?,
    val bg: List<Color>,
    val zoom: Float = 1f,
    val inset: Float = 0f,
    val monoColor: Color = Color.White,
    /** Brand accent sampled from the logo itself; tints the carousel card glow. */
    val accent: Color = BX.Turquoise,
)

private fun c(hex: Long) = Color(hex)

object CoreLogos {
    private val specs: Map<String, LogoSpec> = mapOf(
        "auto" to LogoSpec(R.drawable.ic_boltx_logo, listOf(BX.Midnight2, BX.Midnight), zoom = 1.45f, accent = BX.Turquoise),
        "xray" to LogoSpec(R.drawable.logo_xray, listOf(Color.White, Color.White), inset = 0.2f, accent = c(0xFFC9D3E0)),
        "psiphon" to LogoSpec(R.drawable.logo_psiphon, listOf(Color.Transparent, Color.Transparent), accent = c(0xFFF3591A)),
        "khorshid" to LogoSpec(R.drawable.logo_khorshid, listOf(Color.Transparent, Color.Transparent), accent = c(0xFFE0A23A)),
        "warp" to LogoSpec(R.drawable.logo_warp, listOf(c(0xFFFBAD41), c(0xFFF38020)), inset = 0.2f, accent = c(0xFFF38020)),
        "lantern" to LogoSpec(R.drawable.logo_lantern, listOf(c(0xFF00BCD4), c(0xFF00BCD4)), accent = c(0xFF00BCD4)),
        "aether" to LogoSpec(R.drawable.logo_aether, listOf(c(0xFF16203A), c(0xFF0A0E1A)), zoom = 1.5f, accent = c(0xFF32E0C4)),
        "masque" to LogoSpec(R.drawable.logo_masque, listOf(c(0xFF1C2338), c(0xFF10141F)), inset = 0.2f, accent = c(0xFFF6821F)),
        "tor" to LogoSpec(R.drawable.logo_tor, listOf(Color.White, Color.White), inset = 0.16f, accent = c(0xFFA06CD5)),
        "amneziawg" to LogoSpec(R.drawable.logo_amneziawg, listOf(Color.Transparent, Color.Transparent), accent = c(0xFFF09338)),
        "wireguard" to LogoSpec(R.drawable.logo_wireguard, listOf(c(0xFF871719), c(0xFF871719)), zoom = 1.5f, accent = c(0xFFD6363B)),
        "proton" to LogoSpec(R.drawable.logo_proton, listOf(Color.White, Color.White), zoom = 1.5f, accent = c(0xFF8A6CFF)),
        "windscribe" to LogoSpec(R.drawable.logo_windscribe, listOf(Color.Transparent, Color.Transparent), accent = c(0xFFB8C2CC)),
        "mozilla" to LogoSpec(R.drawable.logo_mozilla, listOf(Color.Black, Color.Black), zoom = 1.5f, accent = c(0xFFA77BFF)),
        "geph" to LogoSpec(R.drawable.logo_geph, listOf(Color.Transparent, Color.Transparent), accent = c(0xFF6AC6C7)),
        "openrung" to LogoSpec(R.drawable.logo_openrung, listOf(Color.Transparent, Color.Transparent), accent = c(0xFF66F68D)),
        "urnetwork" to LogoSpec(R.drawable.logo_urnetwork, listOf(c(0xFF101010), c(0xFF101010)), zoom = 1.5f, accent = c(0xFFED8FFF)),
        "belnet" to LogoSpec(R.drawable.logo_belnet, listOf(Color.Transparent, Color.Transparent), accent = c(0xFF02D302)),
        "telegram" to LogoSpec(R.drawable.logo_telegram, listOf(c(0xFF2AABEE), c(0xFF229ED9)), accent = c(0xFF2AABEE)),
        "opera" to LogoSpec(R.drawable.logo_opera, listOf(Color.Transparent, Color.Transparent), accent = c(0xFFFF1B2D)),
        "vpngate" to LogoSpec(null, listOf(c(0xFF2E9B5F), c(0xFF1B6B40)), accent = c(0xFF3DBE76)),
        "singbox" to LogoSpec(R.drawable.logo_singbox, listOf(c(0xFFECEFF1), c(0xFFECEFF1)), zoom = 1.5f, accent = c(0xFFA9B8C2)),
        "dnstt" to LogoSpec(null, listOf(c(0xFF3B4D6B), c(0xFF222E44)), accent = c(0xFF7D96C4)),
        "naive" to LogoSpec(R.drawable.logo_naive, listOf(c(0xFFE91E63), c(0xFFE91E63)), zoom = 1.5f, accent = c(0xFFE91E63)),
    )

    fun spec(id: String): LogoSpec = specs[id] ?: LogoSpec(null, listOf(BX.Midnight2, BX.Midnight))
}

/** A core's official logo, round-masked; turquoise ring when selected. */
@Composable
fun CoreLogo(core: Core, size: Dp, selected: Boolean = false, modifier: Modifier = Modifier, ring: Color = BX.Turquoise) {
    val spec = CoreLogos.spec(core.id)
    Box(
        modifier
            .size(size)
            .border(if (selected) 2.dp else 1.dp, if (selected) ring else Color.White.copy(alpha = 0.14f), CircleShape)
            .padding(if (selected) 3.dp else 0.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(spec.bg)),
        contentAlignment = Alignment.Center,
    ) {
        if (spec.res != null) {
            Image(
                painterResource(spec.res),
                contentDescription = core.nameEn,
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(size * spec.inset)
                    .graphicsLayer { scaleX = spec.zoom; scaleY = spec.zoom },
            )
        } else {
            T(core.mark, color = spec.monoColor, size = (size.value * if (core.mark.length > 2) 0.26f else 0.34f).sp, weight = FontWeight.Bold)
        }
    }
}
