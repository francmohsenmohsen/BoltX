package app.boltx.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.data.Cores
import app.boltx.ui.components.CoreLogo
import app.boltx.data.Countries
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.components.Glass
import app.boltx.ui.components.LivingOrb
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.components.SignalBars
import app.boltx.ui.components.pressable
import app.boltx.ui.s
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.LocalFrozenTime
import app.boltx.ui.theme.T
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun HomeScreen(state: AppState, onOpenProtocols: () -> Unit, onOpenXray: () -> Unit) {
    val fa = LocalLang.current == Lang.FA
    val frozen = LocalFrozenTime.current != null

    // Demo connect flow + stats, only when no real engine is attached (screenshot tests).
    LaunchedEffect(state.conn) {
        if (state.engine != null) return@LaunchedEffect
        if (state.conn == ConnState.Connecting && !frozen) {
            delay(1400); state.conn = ConnState.Connected
        }
        if (state.conn == ConnState.Connected && !frozen) {
            if (state.livePing == 0) state.livePing = 90
            while (true) {
                state.livePing = (state.livePing + Random.nextInt(-9, 10)).coerceIn(55, 180)
                state.speedHistory.add(Random.nextFloat())
                if (state.speedHistory.size > 40) state.speedHistory.removeAt(0)
                delay(1000)
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            T("BoltX", size = 22.sp, weight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            AnimatedContent(state.conn, label = "status", transitionSpec = { fadeIn() togetherWith fadeOut() }) { c ->
                val (txt, col) = when (c) {
                    ConnState.Connected -> s("connected") to BX.Turquoise
                    ConnState.Connecting -> s("connecting") to BX.TurquoiseSoft
                    ConnState.Idle -> s("disconnected") to BX.Muted
                }
                T(txt, color = col, size = 16.sp, weight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.weight(0.6f))

        LivingOrb(
            state = state.conn,
            orbSize = 210.dp,
            onClick = { state.toggleConnection() },
        )

        val notice = state.notice
        AnimatedVisibility(state.conn == ConnState.Idle && notice == null, enter = fadeIn(), exit = fadeOut()) {
            T(s("tap_connect"), color = BX.Muted, size = 13.sp)
        }
        AnimatedVisibility(state.conn == ConnState.Connecting && state.connectDetail != null, enter = fadeIn(), exit = fadeOut()) {
            T("\u200E" + state.connectDetail.orEmpty(), color = BX.Muted, size = 12.sp, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
        }
        AnimatedVisibility(notice != null && state.conn != ConnState.Connected, enter = fadeIn(), exit = fadeOut()) {
            T(notice.orEmpty(), color = BX.TurquoiseSoft, size = 13.sp, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 3)
        }

        Spacer(Modifier.weight(0.4f))

        AnimatedVisibility(
            visible = state.conn == ConnState.Connected,
            enter = fadeIn() + slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow)) { it / 2 } + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + slideOutVertically { it / 3 },
        ) {
            ConnectedCard(state, fa)
        }
        FoxxSignInPrompt(state, fa)

        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val core = Cores.byId(state.coreId)
            Pill(Modifier.weight(1f), onClick = onOpenProtocols) {
                CoreLogo(core, 26.dp)
                Spacer(Modifier.width(8.dp))
                T(if (fa) core.nameFa else core.nameEn, size = 14.sp, weight = FontWeight.Medium)
            }
            LocationPill(Modifier.weight(1f), state, fa, onOpenXray)
        }
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Where traffic exits: the real country while connected; otherwise what decides it for the chosen core
 * (the selected Xray config, Lantern's location, or «automatic» for cores whose exit is not selectable).
 */
@Composable
internal fun LocationPill(modifier: Modifier, state: AppState, fa: Boolean, onOpenXray: () -> Unit) {
    val live = state.shownCountry
    val core = state.coreId
    val server = state.selectedServer
    val onClick: () -> Unit = when {
        core == "xray" || (core == "auto" && server != null) -> onOpenXray
        Cores.byId(core).attached && core != "auto" -> ({ state.settingsCoreId = core })
        else -> onOpenXray
    }
    Pill(modifier, onClick = onClick) {
        when {
            live != null -> {
                RoundFlag(live, 26.dp)
                Spacer(Modifier.width(8.dp))
                T(Countries.name(live, fa), size = 14.sp, weight = FontWeight.Medium)
            }
            (core == "xray" || core == "auto") && server != null -> {
                RoundFlag(server.countryCode, 26.dp)
                Spacer(Modifier.width(8.dp))
                T(server.remark, size = 14.sp, weight = FontWeight.Medium)
            }
            core == "lantern" || core == "geph" -> {
                val key = if (core == "geph") "exit" else "country"
                val loc = state.coreSettings[core]?.get(key).orEmpty()
                val label = state.dynamicOptions["$core/$key"]?.firstOrNull { it.value == loc && loc.isNotEmpty() }?.label?.get(fa)
                RoundFlag(null, 26.dp)
                Spacer(Modifier.width(8.dp))
                T(label ?: s("auto_location"), size = 14.sp, weight = FontWeight.Medium)
            }
            else -> {
                RoundFlag(null, 26.dp)
                Spacer(Modifier.width(8.dp))
                T(if (core == "warp") s("nearest_pop") else s("auto_location"), size = 14.sp, weight = FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun Pill(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Glass(modifier.height(42.dp).pressable(onClick), CircleShape) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/**
 * Foxx chosen without a Firefox account: a clear «ورود به حساب Firefox» button on Home (both designs), opening
 * BoltX's own Foxx sign-in. Hidden once an account exists or while connecting / connected.
 */
@Composable
internal fun FoxxSignInPrompt(state: AppState, fa: Boolean) {
    if (state.coreId != "mozilla" || state.foxxHasAccount || state.conn != ConnState.Idle) return
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(BX.Turquoise)
                .clickable { state.onCoreAction?.invoke("mozilla", "signIn") },
            contentAlignment = Alignment.Center,
        ) { T(if (fa) "ورود به حساب Firefox" else "Sign in to Firefox account", color = BX.OnAccent, size = 15.sp, weight = FontWeight.Bold) }
        Spacer(Modifier.height(6.dp))
        T(if (fa) "Foxx بدون حساب Firefox وصل نمی‌شود" else "Foxx needs your Firefox account to connect", color = BX.Muted, size = 12.sp)
    }
}

/** Name of the core carrying traffic; in Smart mode «هوشمند → core» so it is clear which core won. */
internal fun connectedTitle(state: AppState, fa: Boolean): String {
    val core = Cores.byId(state.connectedCore ?: state.coreId)
    val name = if (fa) core.nameFa else core.nameEn
    val smart = (state.launchedCore ?: state.coreId) == "auto" && core.id != "auto"
    return if (smart) (if (fa) "هوشمند ← $name" else "Auto → $name") else name
}

/** Server / exit of the connected core when known: the route it took, the Xray config, or the chosen exit. */
internal fun connectedServer(state: AppState, fa: Boolean): String? {
    val core = state.connectedCore ?: state.coreId
    state.connectedRoute?.let { return it }
    return when (core) {
        "xray" -> state.selectedServer?.remark?.ifBlank { null } ?: state.selectedServer?.host
        "geph", "lantern" -> {
            val key = if (core == "geph") "exit" else "country"
            val v = state.coreSettings[core]?.get(key).orEmpty()
            if (v.isEmpty()) null else state.dynamicOptions["$core/$key"]?.firstOrNull { it.value == v }?.label?.get(fa) ?: v
        }
        else -> null
    }
}

internal fun bytes(n: Long): String = when {
    n >= 1L shl 30 -> String.format(java.util.Locale.US, "%.2f GB", n / 1073741824.0)
    n >= 1L shl 20 -> String.format(java.util.Locale.US, "%.1f MB", n / 1048576.0)
    n >= 1L shl 10 -> String.format(java.util.Locale.US, "%.0f KB", n / 1024.0)
    else -> "$n B"
}

internal fun duration(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return String.format(java.util.Locale.US, "%02d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
}

@Composable
private fun ConnectedCard(state: AppState, fa: Boolean) {
    val frozen = LocalFrozenTime.current
    var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.connectedAt) {
        if (frozen != null) return@LaunchedEffect
        while (true) { now = System.currentTimeMillis(); delay(1000) }
    }
    Glass(Modifier.fillMaxWidth(), glow = true) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundFlag(state.shownCountry, 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    T(connectedTitle(state, fa), size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1)
                    val via = when (state.connectedVia) {
                        "warp" -> if (fa) " · از راه وارپ" else " · via WARP"
                        "xray" -> if (fa) " · از داخل ایکسری" else " · inside Xray"
                        else -> ""
                    }
                    val country = state.shownCountry?.let { Countries.name(it, fa) }
                    val exit = listOfNotNull(country, state.exitIp?.let { "\u200E$it" }).joinToString(" · ")
                        .ifBlank { if (fa) "در حال گرفتن آی‌پی خروجی…" else "Checking exit IP…" }
                    T(exit + via, color = BX.Muted, size = 12.sp, maxLines = 1)
                    connectedServer(state, fa)?.let { T("\u200E" + it, color = BX.Faint, size = 11.sp, maxLines = 1) }
                }
                if (state.livePing > 0) {
                    SignalBars(state.livePing)
                    Spacer(Modifier.width(6.dp))
                    T("\u200E${state.livePing} ms", color = BX.Turquoise, size = 14.sp, weight = FontWeight.SemiBold)
                } else {
                    T(if (fa) "پینگ…" else "ping…", color = BX.Faint, size = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            SpeedLine(state.speedHistory)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val since = state.connectedAt
                T("\u200E" + (if (since > 0) duration((if (frozen != null) since + 754_000 else now) - since) else "00:00:00"), color = BX.TurquoiseSoft, size = 12.sp, weight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                T("\u200E↓ ${bytes(state.rxTotal)}   ↑ ${bytes(state.txTotal)}", color = BX.Muted, size = 12.sp)
            }
        }
    }
}

@Composable
private fun SpeedLine(points: List<Float>) {
    Canvas(Modifier.fillMaxWidth().height(34.dp)) {
        val pts = if (points.size >= 2) points else List(24) { i -> 0.45f + 0.25f * kotlin.math.sin(i * 0.7f) }
        val step = size.width / (pts.size - 1)
        val path = Path()
        pts.forEachIndexed { i, v ->
            val x = i * step
            val y = size.height * (1f - (0.15f + 0.7f * v))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path,
            Brush.horizontalGradient(listOf(BX.Turquoise.copy(alpha = 0.15f), BX.Turquoise, BX.TurquoiseSoft)),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )
        val last = Offset((pts.size - 1) * step, size.height * (1f - (0.15f + 0.7f * pts.last())))
        drawCircle(BX.TurquoiseSoft, 2.5.dp.toPx(), last)
    }
}
