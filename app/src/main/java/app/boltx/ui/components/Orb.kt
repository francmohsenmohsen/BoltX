package app.boltx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.boltx.data.ConnState
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.LocalFrozenTime
import app.boltx.ui.theme.LocalUseShaders
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Seconds since first composition, advancing every frame (or frozen for screenshots). */
@Composable
fun rememberClock(): State<Float> {
    // «کاهش حرکت» stills ambient animation; «سرعت انیمیشن» scales how fast time runs.
    val frozen = LocalFrozenTime.current ?: if (app.boltx.ui.theme.Look.reduceMotion) 3.2f else null
    val t = remember { mutableFloatStateOf(frozen ?: 0f) }
    if (frozen == null) {
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }
            while (true) withFrameNanos {
                t.floatValue += (it - last) / 1_000_000_000f * app.boltx.ui.theme.Look.a.animSpeed
                last = it
            }
        }
    }
    return t
}

private const val ORB_AGSL = """
uniform float2 res;
uniform float t;
uniform float e;
half4 main(float2 fc) {
    float2 uv = (fc - 0.5 * res) / (0.5 * min(res.x, res.y));
    float r = length(uv);
    if (r > 1.0) return half4(0.0);
    float z = sqrt(max(0.0, 1.0 - r * r));
    float2 q = uv * (1.6 + 0.6 * (1.0 - z));
    float tt = t * (0.32 + 0.25 * e);
    for (int i = 1; i < 6; i++) {
        float fi = float(i);
        q += float2(0.7 / fi * sin(fi * q.y + tt + 0.3 * fi), 0.7 / fi * cos(fi * q.x + tt * 1.27 + 0.5 * fi));
    }
    float v = 0.5 + 0.5 * sin(q.x + q.y + tt * 0.5);
    float w = 0.5 + 0.5 * cos(q.x * 1.3 - q.y * 0.7);
    float3 deep = float3(0.015, 0.11, 0.15);
    float3 mid  = float3(0.05, 0.50, 0.53);
    float3 hi   = float3(0.62, 1.0, 0.96);
    float3 col = mix(deep, mid, v * (0.55 + 0.45 * w));
    col = mix(col, hi, pow(v * w, 3.0) * (0.25 + 0.75 * e));
    col *= mix(0.62, 1.12, e);
    float3 n = normalize(float3(uv, z));
    float light = clamp(dot(n, normalize(float3(-0.45, -0.55, 0.75))), 0.0, 1.0);
    col *= 0.45 + 0.7 * light;
    col += float3(0.85, 1.0, 1.0) * pow(light, 28.0) * 0.45;
    col += float3(0.12, 0.84, 0.78) * pow(r, 5.0) * (0.35 + 0.75 * e);
    float a = 1.0 - smoothstep(0.985, 1.0, r);
    return half4(half3(col * a), half(a));
}
"""

@RequiresApi(33)
private class OrbShader {
    val shader = RuntimeShader(ORB_AGSL)
}

/**
 * The living connect orb. AGSL fluid on API 33+, layered Canvas gradients below.
 * Idle: slow swirl + breathing. Connecting: faster. Connected: brighter + ripple rings.
 */
@Composable
fun LivingOrb(state: ConnState, orbSize: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val time by rememberClock()
    val energy by animateFloatAsState(
        when (state) { ConnState.Idle -> 0f; ConnState.Connecting -> 0.55f; ConnState.Connected -> 1f },
        tween(900), label = "energy",
    )
    val breathe = 1f + 0.025f * sin(time * 1.6f) * (1f - energy * 0.6f)
    val useShader = LocalUseShaders.current && Build.VERSION.SDK_INT >= 33

    Box(modifier.size(orbSize * 1.45f), contentAlignment = Alignment.Center) {
        // Halo + ripple rings
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val baseR = orbSize.toPx() / 2f
            drawCircle(
                Brush.radialGradient(
                    listOf(BX.Turquoise.copy(alpha = 0.10f + 0.28f * energy), Color.Transparent),
                    center = c, radius = baseR * 1.45f,
                ),
                radius = baseR * 1.45f, center = c,
            )
            if (energy > 0.05f) {
                for (i in 0 until 3) {
                    val p = ((time * 0.45f + i / 3f) % 1f)
                    val rr = baseR * (1.02f + 0.42f * p)
                    drawCircle(
                        BX.Turquoise.copy(alpha = (1f - p) * 0.55f * energy),
                        radius = rr, center = c, style = Stroke(width = (2.2f - 1.4f * p).dp.toPx()),
                    )
                }
            }
        }
        Box(
            Modifier
                .size(orbSize)
                .graphicsLayer { scaleX = breathe; scaleY = breathe }
                .clip(CircleShape)
                .pressable(onClick),
        ) {
            if (useShader) ShaderOrb(time, energy) else CanvasOrb(time, energy)
            // Center glass power button
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(orbSize * 0.34f)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f + 0.06f * energy))
                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew, null,
                    tint = if (energy > 0.5f) Color.White else BX.TurquoiseSoft,
                    modifier = Modifier.align(Alignment.Center).size(orbSize * 0.16f),
                )
            }
        }
    }
}

@Composable
private fun ShaderOrb(time: Float, energy: Float) {
    if (Build.VERSION.SDK_INT < 33) return
    val holder = remember { OrbShader() }
    val brush = remember(holder) { ShaderBrush(holder.shader) }
    Canvas(Modifier.fillMaxSize()) {
        holder.shader.setFloatUniform("res", size.width, size.height)
        holder.shader.setFloatUniform("t", time)
        holder.shader.setFloatUniform("e", energy)
        drawRect(brush)
    }
}

/** API < 33: rotating offset radial blobs over a shaded sphere — a convincing approximation of the fluid. */
@Composable
private fun CanvasOrb(time: Float, energy: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2f
        val c = center
        val bright = 0.62f + 0.5f * energy
        fun tint(col: Color, k: Float = 1f) = Color(
            (col.red * bright * k).coerceAtMost(1f), (col.green * bright * k).coerceAtMost(1f), (col.blue * bright * k).coerceAtMost(1f), col.alpha,
        )
        drawCircle(Brush.radialGradient(listOf(tint(Color(0xFF0D8C8A)), tint(Color(0xFF042128))), c, r), r, c)
        val speed = 0.35f + 0.3f * energy
        val blobs = listOf(
            Triple(0.42f, 0.0f, Color(0xFF34E6D8)),
            Triple(0.50f, 2.1f, Color(0xFF0A4F66)),
            Triple(0.38f, 4.2f, Color(0xFF7FF3EA)),
            Triple(0.55f, 1.0f, Color(0xFF06333D)),
        )
        blobs.forEachIndexed { i, (dist, phase, col) ->
            val a = time * speed * (if (i % 2 == 0) 1f else -0.8f) + phase
            val o = Offset(c.x + cos(a) * r * dist * 0.6f, c.y + sin(a * 1.13f) * r * dist * 0.6f)
            drawCircle(Brush.radialGradient(listOf(tint(col).copy(alpha = 0.75f), Color.Transparent), o, r * 0.75f), r, c)
        }
        rotate(time * 18f * (1f + energy)) {
            drawCircle(
                Brush.sweepGradient(listOf(Color.Transparent, BX.TurquoiseSoft.copy(alpha = 0.18f + 0.2f * energy), Color.Transparent, Color.Transparent), c),
                r, c,
            )
        }
        // Sphere shading, specular and rim
        drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), Offset(c.x - r * 0.25f, c.y - r * 0.3f), r * 1.35f), r, c)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), Offset(c.x - r * 0.35f, c.y - r * 0.42f), r * 0.38f), r, c)
        drawCircle(BX.Turquoise.copy(alpha = 0.35f + 0.4f * energy), r - 1.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
    }
}

@Suppress("unused")
private val TAU = (2 * PI).toFloat()
