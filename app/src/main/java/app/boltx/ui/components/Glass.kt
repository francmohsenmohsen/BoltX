package app.boltx.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.boltx.ui.theme.BX

val CardShape = RoundedCornerShape(20.dp)
val RowShape = RoundedCornerShape(16.dp)

/** Spring-press feedback shared by tappable glass elements. */
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    return this.scale(sc).clickable(interactionSource = src, indication = null, onClick = onClick)
}

/** Frosted glass surface: translucent fill, hairline light border, optional turquoise glow. */
@Composable
fun Glass(
    modifier: Modifier = Modifier,
    shape: Shape = CardShape,
    glow: Boolean = false,
    tint: Color = BX.Turquoise,
    content: @Composable BoxScope.() -> Unit,
) {
    val border by animateColorAsState(if (glow) tint.copy(alpha = 0.85f) else BX.Stroke, label = "gb")
    val glowA by animateFloatAsState(if (glow) 1f else 0f, spring(stiffness = Spring.StiffnessLow), label = "ga")
    Box(
        modifier
            .drawBehind {
                if (glowA > 0f) {
                    val r = 22.dp.toPx()
                    for (i in 1..4) {
                        val g = i * 3.dp.toPx()
                        drawRoundRect(
                            color = tint.copy(alpha = 0.07f * glowA * (5 - i) / 4f),
                            topLeft = Offset(-g, -g),
                            size = androidx.compose.ui.geometry.Size(size.width + 2 * g, size.height + 2 * g),
                            cornerRadius = CornerRadius(r + g),
                        )
                    }
                }
            }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (glow) 0.13f else 0.085f),
                        Color.White.copy(alpha = if (glow) 0.06f else 0.035f),
                    ),
                ),
            )
            .border(if (glow) 1.4.dp else 1.dp, border, shape),
        content = content,
    )
}

@Composable
fun GlassRow(
    modifier: Modifier = Modifier,
    glow: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Glass(modifier.let { if (onClick != null) it.pressable(onClick) else it }, RowShape, glow) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
fun RoundIconButton(icon: ImageVector, desc: String, size: Dp = 42.dp, onClick: () -> Unit) {
    Glass(Modifier.size(size).pressable(onClick), CircleShape) {
        Icon(icon, desc, tint = BX.TurquoiseSoft, modifier = Modifier.align(Alignment.Center).size(size * 0.48f))
    }
}

/** Four rising bars; colour from latency. ping: null = unknown, <0 = timeout. */
@Composable
fun SignalBars(ping: Int?, modifier: Modifier = Modifier) {
    val level = when {
        ping == null -> 0
        ping < 0 -> 0
        ping < 100 -> 4
        ping < 180 -> 3
        ping < 300 -> 2
        else -> 1
    }
    val on = if (ping != null && ping < 0) BX.Danger else BX.Turquoise
    Canvas(modifier.size(16.dp, 12.dp)) {
        val w = size.width / 7f
        for (i in 0 until 4) {
            val h = size.height * (0.35f + 0.65f * (i + 1) / 4f)
            drawRoundRect(
                color = if (i < level) on else BX.Faint.copy(alpha = 0.6f),
                topLeft = Offset(i * w * 2f, size.height - h),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = CornerRadius(w / 2),
            )
        }
    }
}

/** Compact pill switch with spring thumb. */
@Composable
fun BxSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (checked) 18.dp else 0.dp, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), label = "sw")
    val track by animateColorAsState(if (checked) BX.Turquoise else Color.White.copy(alpha = 0.12f), label = "swc")
    Box(
        Modifier
            .size(44.dp, 26.dp)
            .clip(CircleShape)
            .background(track)
            .clickable { onChange(!checked) }
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked) BX.Midnight else BX.Muted),
        )
    }
}

private val flagCache = LruCache<String, ImageBitmap>(48)

@Composable
fun rememberFlag(code: String): ImageBitmap? {
    val ctx = LocalContext.current
    return remember(code) {
        flagCache.get(code) ?: try {
            ctx.assets.open("flags/$code.webp").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()?.also { flagCache.put(code, it) }
        } catch (_: Exception) {
            null
        }
    }
}

/** Round flag badge with a thin light ring. */
@Composable
fun RoundFlag(code: String?, size: Dp = 32.dp, modifier: Modifier = Modifier) {
    val bmp = code?.let { rememberFlag(it) }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(BX.GlassStrong)
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
    ) {
        if (bmp != null) {
            Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(BX.Turquoise.copy(alpha = 0.6f), radius = this.size.minDimension * 0.28f, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

