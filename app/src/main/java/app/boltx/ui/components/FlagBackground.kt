package app.boltx.ui.components

import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.LocalUseShaders

private const val FLAG_AGSL = """
uniform shader flag;
uniform float2 res;
uniform float2 img;
uniform float t;
half4 main(float2 fc) {
    float2 uv = fc / res;
    float w = sin(uv.x * 5.0 - t * 1.5 + uv.y * 2.2) * 0.6 + sin(uv.x * 9.0 - t * 2.1 + uv.y * 0.8) * 0.3;
    float2 suv = uv + float2(w * 0.006, w * 0.018);
    float sc = max(res.x / img.x, res.y / img.y);
    float2 off = (res - img * sc) * 0.5;
    float2 p = (suv * res - off) / sc;
    p = clamp(p, float2(0.5), img - float2(0.5));
    half4 c = flag.eval(p);
    float shade = 1.0 + w * 0.20;
    return half4(c.rgb * half(shade), 1.0);
}
"""

@RequiresApi(33)
private class FlagShader(bmp: ImageBitmap) {
    val shader = RuntimeShader(FLAG_AGSL).apply {
        val ab = bmp.asAndroidBitmap()
        setInputShader("flag", BitmapShader(ab, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        setFloatUniform("img", ab.width.toFloat(), ab.height.toFloat())
    }
}

/**
 * Full-screen background: the exit country's flag, gently waving (AGSL on 33+, static below),
 * under a midnight gradient. Shown only for the real exit country while connected (null = no flag). Dim when disconnected, brighter when connected; crossfades on country change.
 */
@Composable
fun FlagBackground(code: String?, connected: Boolean, enabled: Boolean, time: Float, modifier: Modifier = Modifier) {
    val bright by animateFloatAsState(if (!enabled) 0f else if (connected) 0.62f else 0.26f, tween(900), label = "flagA")
    Box(modifier.fillMaxSize()) {
        if (enabled) {
            Crossfade(targetState = code, animationSpec = tween(700), label = "flagX") { c ->
                val bmp = c?.let { rememberFlag(it) }
                if (bmp != null) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = bright }) {
                        if (LocalUseShaders.current && Build.VERSION.SDK_INT >= 33) {
                            WavingFlag(bmp, time)
                        } else {
                            Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        // Midnight overlay: keeps text legible and the orb dominant.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(
                    0f to BX.Midnight.copy(alpha = 0.72f),
                    0.35f to BX.Midnight.copy(alpha = 0.30f),
                    0.7f to BX.Midnight.copy(alpha = 0.55f),
                    1f to BX.Midnight.copy(alpha = 0.97f),
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color.Transparent, BX.Midnight.copy(alpha = 0.55f)),
                    center = center, radius = size.maxDimension * 0.75f,
                ),
            )
        }
    }
}

@Composable
private fun WavingFlag(bmp: ImageBitmap, time: Float) {
    if (Build.VERSION.SDK_INT < 33) return
    val holder = remember(bmp) { FlagShader(bmp) }
    val brush = remember(holder) { ShaderBrush(holder.shader) }
    Canvas(Modifier.fillMaxSize()) {
        holder.shader.setFloatUniform("res", size.width, size.height)
        holder.shader.setFloatUniform("t", time)
        drawRect(brush)
    }
}
