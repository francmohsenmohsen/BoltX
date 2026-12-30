package app.boltx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.LocalFrozenTime
import app.boltx.ui.theme.LocalUseShaders
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Battery-light clock for ambient backdrops: ticks at [fps] (not every vsync) and only while the
 * app is at least STARTED; it stops entirely when the composable leaves (tab not visible).
 */
@Composable
fun rememberAmbientClock(fps: Int = 20): State<Float> {
    val frozen = LocalFrozenTime.current ?: if (app.boltx.ui.theme.Look.reduceMotion) 3.2f else null
    val t = remember { mutableFloatStateOf(frozen ?: 0f) }
    if (frozen == null) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var last = withFrameNanos { it }
                while (true) {
                    withFrameNanos { now ->
                        t.floatValue += (now - last) / 1_000_000_000f * app.boltx.ui.theme.Look.a.animSpeed
                        last = now
                    }
                    delay(1000L / fps)
                }
            }
        }
    }
    return t
}

private const val AURORA_AGSL = """
uniform float2 res;
uniform float t;
float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }
float blob(float2 uv, float2 c, float k) { float2 d = uv - c; return exp(-dot(d, d) * k); }
half4 main(float2 fc) {
    float asp = res.x / res.y;
    float2 uv = float2(fc.x / res.y, fc.y / res.y);
    float x = fc.x / res.x;
    float y = fc.y / res.y;
    float3 base = mix(float3(0.035, 0.055, 0.100), float3(0.027, 0.043, 0.078), smoothstep(0.0, 1.0, y));
    float3 tq = float3(0.118, 0.839, 0.784);
    float3 deep = float3(0.10, 0.27, 0.62);
    float3 violet = float3(0.22, 0.18, 0.55);
    float b1 = blob(uv, float2(asp * (0.22 + 0.10 * sin(t * 0.070)), 0.16 + 0.05 * cos(t * 0.050)), 7.0);
    float b2 = blob(uv, float2(asp * (0.86 + 0.08 * cos(t * 0.060 + 1.3)), 0.40 + 0.07 * sin(t * 0.045)), 5.5);
    float b3 = blob(uv, float2(asp * (0.35 + 0.14 * sin(t * 0.050 + 2.0)), 0.80 + 0.05 * cos(t * 0.060)), 7.5);
    float b4 = blob(uv, float2(asp * (0.70 + 0.10 * sin(t * 0.040 + 4.0)), 0.62 + 0.06 * cos(t * 0.055 + 1.0)), 9.0);
    // Aurora ribbon across the upper third.
    float wave = 0.20 + 0.045 * sin(x * 3.1 + t * 0.12) + 0.025 * sin(x * 7.3 - t * 0.09);
    float rd = (y - wave) * 10.0;
    float rib = exp(-rd * rd) * (0.55 + 0.45 * sin(x * 2.2 + t * 0.10));
    float3 col = base;
    col += tq * (b1 * 0.15 + rib * 0.09 + b4 * 0.05);
    col += deep * (b2 * 0.22 + b3 * 0.16);
    col += violet * b4 * 0.06;
    // Soft glow behind the header.
    float gy = y * 3.4; float gx = (x - 0.5) * 1.6;
    float g = exp(-gy * gy) * exp(-gx * gx);
    col += tq * g * 0.07 + float3(0.06, 0.09, 0.14) * g * 0.5;
    // Vignette keeps the edges deep.
    float2 v = (fc / res - 0.5) * float2(1.0, 1.25);
    col *= 1.0 - 0.28 * smoothstep(0.45, 1.1, length(v));
    // Static film grain (no flicker).
    col += (hash(floor(fc)) - 0.5) * 0.028;
    return half4(half3(col), 1.0);
}
"""

@RequiresApi(33)
private class AuroraShader { val shader = RuntimeShader(AURORA_AGSL) }

/**
 * Living backdrop for the Settings and Xray tabs: slow turquoise / deep-blue aurora blobs,
 * a soft header glow and faint grain. AGSL on API 33+, layered Canvas gradients below.
 * Kept dark (peaks stay well under the glass rows) so text contrast is unchanged.
 */
@Composable
fun LivingBackdrop(modifier: Modifier = Modifier) {
    val time by rememberAmbientClock()
    if (LocalUseShaders.current && Build.VERSION.SDK_INT >= 33) {
        ShaderBackdrop(time, modifier)
    } else {
        CanvasBackdrop(time, modifier)
    }
}

@Composable
private fun ShaderBackdrop(time: Float, modifier: Modifier) {
    if (Build.VERSION.SDK_INT < 33) return
    val holder = remember { AuroraShader() }
    val brush = remember(holder) { ShaderBrush(holder.shader) }
    Canvas(modifier.fillMaxSize()) {
        holder.shader.setFloatUniform("res", size.width, size.height)
        holder.shader.setFloatUniform("t", time)
        drawRect(brush)
    }
}

private fun grainTile(): ImageBitmap {
    val n = 96
    val rnd = Random(7)
    val px = IntArray(n * n) {
        val v = rnd.nextInt(256)
        val a = 10 + rnd.nextInt(10)
        (a shl 24) or (v shl 16) or (v shl 8) or v
    }
    return android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

private fun DrawScope.blob(c: Color, at: Offset, r: Float, sx: Float = 1f) {
    scale(sx, 1f, pivot = at) {
        drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = c.alpha * 0.35f), Color.Transparent), at, r), r, at)
    }
}

@Composable
private fun CanvasBackdrop(time: Float, modifier: Modifier) {
    val grain = remember { ShaderBrush(ImageShader(grainTile(), TileMode.Repeated, TileMode.Repeated)) }
    Canvas(modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF09101C), BX.Midnight)))
        val tq = BX.Turquoise
        val deep = Color(0xFF1A45A0)
        // Aurora ribbon (stretched ellipses) + drifting blobs.
        blob(tq.copy(alpha = 0.10f), Offset(w * (0.45f + 0.08f * sin(time * 0.12f)), h * (0.20f + 0.02f * sin(time * 0.09f))), h * 0.10f, sx = 4.2f)
        blob(tq.copy(alpha = 0.15f), Offset(w * (0.22f + 0.10f * sin(time * 0.07f)), h * (0.16f + 0.05f * cos(time * 0.05f))), h * 0.30f)
        blob(deep.copy(alpha = 0.26f), Offset(w * (0.86f + 0.08f * cos(time * 0.06f + 1.3f)), h * (0.40f + 0.07f * sin(time * 0.045f))), h * 0.36f)
        blob(deep.copy(alpha = 0.18f), Offset(w * (0.35f + 0.14f * sin(time * 0.05f + 2f)), h * (0.80f + 0.05f * cos(time * 0.06f))), h * 0.30f)
        blob(Color(0xFF3A2E8C).copy(alpha = 0.10f), Offset(w * (0.70f + 0.10f * sin(time * 0.04f + 4f)), h * (0.62f + 0.06f * cos(time * 0.055f + 1f))), h * 0.24f)
        // Header glow.
        blob(tq.copy(alpha = 0.08f), Offset(w * 0.5f, 0f), h * 0.22f, sx = 2.2f)
        // Vignette.
        drawRect(Brush.radialGradient(listOf(Color.Transparent, BX.Midnight.copy(alpha = 0.45f)), Offset(w / 2, h / 2), size.maxDimension * 0.75f))
        drawRect(grain)
    }
}
