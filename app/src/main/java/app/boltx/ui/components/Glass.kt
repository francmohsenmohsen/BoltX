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
import app.boltx.ui.theme.Look
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize

/** Card corners: BoltX 20dp; Noir uses «گردی گوشه‌ها». */
val CardShape: RoundedCornerShape get() = RoundedCornerShape(when (Look.a.design) {
    app.boltx.data.Design.Noir -> Look.n.radius.dp
    app.boltx.data.Design.Pixel, app.boltx.data.Design.Ascii -> 0.dp
    app.boltx.data.Design.Xp -> 6.dp
    app.boltx.data.Design.BoltX -> 20.dp
})
val RowShape: RoundedCornerShape get() = RoundedCornerShape(when (Look.a.design) {
    app.boltx.data.Design.Noir -> (Look.n.radius * 0.7f).dp
    app.boltx.data.Design.Pixel, app.boltx.data.Design.Ascii -> 0.dp
    app.boltx.data.Design.Xp -> 4.dp
    app.boltx.data.Design.BoltX -> 16.dp
})

/** Haptic tick when Noir's «لرزش» is on. */
@Composable
fun rememberTick(): () -> Unit {
    val h = LocalHapticFeedback.current
    return { if (Look.isNoir && Look.n.haptics) h.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
}

/**
 * Press feedback shared by tappable elements. BoltX: gentle spring. Noir: «فشردن فنری» (squish),
 * «کج شدن» (tilt toward the finger) and «لرزش» (haptic tick), each switchable. «کاهش حرکت» turns motion off.
 */
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val noir = Look.isNoir
    val still = Look.reduceMotion
    val squish = when { still -> 1f; !noir -> 0.96f; Look.n.springPress -> 0.92f; else -> 1f }
    val sc by animateFloatAsState(
        if (pressed) squish else 1f,
        spring(if (noir) Spring.DampingRatioHighBouncy else Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium * Look.a.animSpeed * Look.a.animSpeed),
        label = "press",
    )
    val tiltOn = noir && Look.n.tilt && !still
    var touch by remember { mutableStateOf<Offset?>(null) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val t = touch
    val tx = if (tiltOn && t != null && box.width > 0) ((t.x / box.width) - 0.5f) * 2f else 0f
    val ty = if (tiltOn && t != null && box.height > 0) ((t.y / box.height) - 0.5f) * 2f else 0f
    val rx by animateFloatAsState(-ty * 7f, spring(Spring.DampingRatioMediumBouncy), label = "tiltX")
    val ry by animateFloatAsState(tx * 7f, spring(Spring.DampingRatioMediumBouncy), label = "tiltY")
    val tick = rememberTick()
    return this
        .onSizeChanged { box = it }
        .graphicsLayer {
            scaleX = sc; scaleY = sc
            rotationX = rx; rotationY = ry
            cameraDistance = 14f * density
        }
        .then(
            if (tiltOn) Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touch = down.position
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        touch = c.position
                    }
                    touch = null
                }
            } else Modifier,
        )
        .clickable(interactionSource = src, indication = null) { tick(); onClick() }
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
                if (Look.isNoirFamily || !Look.dark) {
                    Brush.verticalGradient(listOf(BX.GlassTop, BX.GlassBottom))
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (glow) 0.13f else 0.085f),
                            Color.White.copy(alpha = if (glow) 0.06f else 0.035f),
                        ),
                    )
                },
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
    val track by animateColorAsState(if (checked) BX.Turquoise else BX.GlassStrong, label = "swc")
    val tick = rememberTick()
    Box(
        Modifier
            .size(44.dp, 26.dp)
            .clip(CircleShape)
            .background(track)
            .clickable { tick(); onChange(!checked) }
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked) BX.OnAccent else BX.Muted),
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
            .border(1.dp, if (Look.dark) Color.White.copy(alpha = 0.25f) else BX.Stroke, CircleShape),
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

