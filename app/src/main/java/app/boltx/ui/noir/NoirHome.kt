package app.boltx.ui.noir

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.data.ConnectStyle
import app.boltx.data.Cores
import app.boltx.data.Countries
import app.boltx.data.ExitBoard
import app.boltx.data.HomeBlock
import app.boltx.data.NoirHero
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.components.CoreLogo
import app.boltx.ui.components.Glass
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.components.SignalBars
import app.boltx.ui.components.pressable
import app.boltx.ui.components.rememberTick
import app.boltx.ui.s
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.Look
import app.boltx.ui.theme.T
import app.boltx.ui.tr
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Noir home: monochrome hero, the chosen connect control, then the user's blocks in their order. */
@Composable
fun NoirHomeScreen(state: AppState, time: Float, onOpenProtocols: () -> Unit, onOpenXray: () -> Unit) {
    val fa = LocalLang.current == Lang.FA
    val n = Look.n
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            T("BoltX", size = 24.sp, weight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            val (txt, col) = when (state.conn) {
                ConnState.Connected -> s("connected") to BX.Text
                ConnState.Connecting -> s("connecting") to BX.Muted
                ConnState.Idle -> s("disconnected") to BX.Muted
            }
            T(txt, color = col, size = 15.sp, weight = FontWeight.Bold)
        }

        // Hero + one-shot glow when the tunnel comes up.
        val flash = remember { Animatable(0f) }
        LaunchedEffect(state.conn) {
            if (state.conn == ConnState.Connected && n.connectGlow && !Look.reduceMotion) {
                flash.snapTo(1f); flash.animateTo(0f, tween(Look.ms(1100)))
            }
        }
        val tint = rememberHeroTint(state.shownCountry, n.flagColors && state.conn == ConnState.Connected)
        Hero(state.conn, n.hero, time, flash.value, Modifier.fillMaxWidth().height(200.dp), tint)

        val notice = state.notice
        when {
            state.conn == ConnState.Connecting && state.connectDetail != null ->
                T("\u200E" + state.connectDetail.orEmpty(), color = BX.Muted, size = 12.sp, maxLines = 2)
            notice != null && state.conn != ConnState.Connected -> T(notice, color = BX.Text, size = 13.sp, maxLines = 3)
        }

        ConnectControl(state, time)

        if (state.conn == ConnState.Connected) NoirSessionCard(state, fa)
        app.boltx.ui.home.FoxxSignInPrompt(state, fa)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // While connected: the core really carrying traffic (in Smart mode «هوشمند ← winner»).
            val core = Cores.byId(if (state.conn == ConnState.Connected) state.connectedCore ?: state.coreId else state.coreId)
            app.boltx.ui.home.Pill(Modifier.weight(1f), onClick = onOpenProtocols) {
                CoreLogo(core, 20.dp)
                Spacer(Modifier.width(6.dp))
                T(if (state.conn == ConnState.Connected) app.boltx.ui.home.connectedTitle(state, fa) else if (fa) core.nameFa else core.nameEn,
                    size = 13.sp, weight = FontWeight.Medium, maxLines = 1)
            }
            app.boltx.ui.home.LocationPill(Modifier.weight(1f), state, fa, onOpenXray)
        }

        n.blocks.filter { it !in n.hidden }.forEach { b ->
            key(b) {
                when (b) {
                    HomeBlock.Exit -> ExitBlock(state, fa)
                    HomeBlock.Speed -> SpeedBlock(state)
                    HomeBlock.Quick -> QuickBlock(state)
                    HomeBlock.Plan -> PlanBlock(state)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ------------------------------------------------------------------ backdrop & hero

/** «ستاره‌ها»: slow drifting points behind Noir screens. */
@Composable
fun NoirStars(time: Float, modifier: Modifier = Modifier) {
    val pts = remember { val r = Random(7); List(80) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } }
    Canvas(modifier.fillMaxSize()) {
        pts.forEachIndexed { i, (x, y, k) ->
            val yy = (y + time * 0.004f * (0.4f + k)) % 1f
            val a = 0.18f + 0.32f * (0.5f + 0.5f * sin(time * (0.6f + k) + i))
            drawCircle(BX.Text.copy(alpha = a), (0.6f + k * 1.3f).dp.toPx(), Offset(x * size.width, yy * size.height))
        }
    }
}

/** [tint]: exit-flag colours blended in while connected (null = monochrome). */
@Composable
fun Hero(conn: ConnState, style: NoirHero, time: Float, flash: Float, modifier: Modifier = Modifier, tint: HeroTint? = null) {
    val energy by animateFloatAsState(
        when (conn) { ConnState.Idle -> 0f; ConnState.Connecting -> 0.5f; ConnState.Connected -> 1f }, tween(Look.ms(500)), label = "energy",
    )
    Canvas(modifier) {
        val ink = BX.Text
        val c = center
        val r = size.minDimension / 2f
        val t = tint?.amount ?: 0f
        val cs = tint?.colors?.map { tint.mix(ink, it) }
        val accent = tint?.let { it.mix(ink, it.accent) } ?: ink
        val vivid = tint?.byVividness?.map { tint.mix(ink, it) }
        fun ring(radius: Float, alpha: Float, width: Float) {
            if (cs == null) drawCircle(ink.copy(alpha = alpha), radius, c, style = Stroke(width))
            else drawCircle(Brush.sweepGradient(cs + cs.first(), c), radius, c, alpha = alpha.coerceIn(0f, 1f), style = Stroke(width))
        }
        when (style) {
            NoirHero.Flag -> {
                // Dot-matrix flag: a round grid of dots; monochrome (a soft wave) until connected, then the exit flag's
                // stripes in its own colours.
                val cols = 15
                val step = size.minDimension / cols
                val dot = step * 0.36f
                for (row in 0 until cols) for (col in 0 until cols) {
                    val p = Offset(c.x + (col - cols / 2) * step, c.y + (row - cols / 2) * step)
                    val d = (p - c).getDistance() / r
                    if (d > 0.98f) continue
                    val wave = 0.5f + 0.5f * sin(time * (0.8f + 1.6f * energy) - d * 6f + col * 0.3f)
                    val base = (0.18f + 0.55f * wave * (0.35f + 0.65f * energy)) * (1f - d * 0.45f)
                    val raw = tint?.colors
                    if (raw != null && t > 0f) {
                        // The real flag: stripes in its own colours at full strength across the whole disc (no blend
                        // with ink, no fade towards the edge); only a faint shimmer moves over it.
                        val f = (if (tint.vertical) col else row) / cols.toFloat()
                        val stripe = raw[(f * raw.size).toInt().coerceIn(0, raw.size - 1)]
                        drawCircle(stripe.copy(alpha = (0.88f + 0.12f * wave) * t), dot * (0.95f + 0.1f * wave), p)
                    } else drawCircle(ink.copy(alpha = base.coerceIn(0.08f, 1f)), dot * (0.75f + 0.35f * wave), p)
                }
            }
            NoirHero.Globe -> {
                // A turning wire globe: parallels, meridians that move with time, dots on the front face.
                val rr = r * 0.86f
                val spin = time * (0.15f + 0.45f * energy)
                drawCircle((vivid?.first() ?: ink).copy(alpha = 0.05f + 0.06f * t), rr, c)
                ring(rr, 0.3f + 0.4f * energy + 0.2f * t, 1.4.dp.toPx())
                for (k in 1 until 6) {
                    val lat = -kotlin.math.PI.toFloat() / 2 + k * kotlin.math.PI.toFloat() / 6
                    val y = c.y + rr * sin(lat); val w = rr * kotlin.math.cos(lat)
                    val col = cs?.get(k % cs.size) ?: ink
                    drawOval(col.copy(alpha = 0.22f + 0.25f * energy), Offset(c.x - w, y - w * 0.08f), androidx.compose.ui.geometry.Size(w * 2, w * 0.16f), style = Stroke(1.dp.toPx()))
                }
                for (k in 0 until 8) {
                    val ph = (spin + k * kotlin.math.PI.toFloat() / 8) % kotlin.math.PI.toFloat()
                    val w = rr * kotlin.math.abs(kotlin.math.cos(ph))
                    val col = cs?.get(k % cs.size) ?: ink
                    drawOval(col.copy(alpha = 0.18f + 0.3f * energy), Offset(c.x - w, c.y - rr), androidx.compose.ui.geometry.Size(w * 2, rr * 2), style = Stroke(1.dp.toPx()))
                }
                drawCircle(accent, r * 0.06f, c)
            }
            NoirHero.Simple -> {
                drawCircle((vivid?.first() ?: ink).copy(alpha = 0.06f + 0.04f * t), r * 0.92f, c)
                ring(r * 0.92f, 0.18f + 0.5f * energy + 0.3f * t, (1.2f + 2.4f * t).dp.toPx())
                drawCircle(accent, r * (0.08f + 0.06f * energy), c)
            }
            NoirHero.Glow -> {
                val pulse = 0.5f + 0.5f * sin(time * (1.1f + 2.2f * energy))
                val rr = r * (0.62f + 0.28f * energy + 0.05f * pulse)
                val a = 0.32f + 0.4f * energy
                val stops = vivid?.mapIndexed { i, col -> col.copy(alpha = a * (1f - i * 0.25f)) } ?: listOf(ink.copy(alpha = a))
                drawCircle(Brush.radialGradient(stops + Color.Transparent, c, rr), rr, c)
                if (cs != null) ring(rr * 0.86f, 0.55f * t, 2.dp.toPx())
                drawCircle(accent, r * 0.075f, c)
            }
            NoirHero.Tunnel -> {
                val speed = 0.06f + 0.3f * energy
                for (k in 0 until 7) {
                    val ph = ((k / 7f) + time * speed) % 1f
                    val col = cs?.get(k % cs.size) ?: ink
                    drawCircle(col.copy(alpha = (1f - ph) * (0.25f + 0.45f * energy + 0.2f * t)), r * (0.1f + 0.85f * ph), c, style = Stroke((1f + 0.8f * t).dp.toPx()))
                }
                drawCircle(accent, r * 0.07f, c)
                for (k in 0 until 3) {
                    val ang = time * (0.4f + 0.3f * k) + k * 2.1f
                    val col = cs?.get(k % cs.size) ?: ink
                    drawCircle(col.copy(alpha = 0.6f + 0.3f * t), (2f + t).dp.toPx(), Offset(c.x + r * 0.8f * kotlin.math.cos(ang), c.y + r * 0.8f * sin(ang)))
                }
            }
        }
        if (flash > 0f) {
            val fr = r * (1f + 0.6f * (1f - flash))
            val stops = vivid?.mapIndexed { i, col -> col.copy(alpha = 0.45f * flash * (1f - i * 0.25f)) } ?: listOf(ink.copy(alpha = 0.45f * flash))
            drawCircle(Brush.radialGradient(stops + Color.Transparent, c, fr), fr, c)
        }
    }
}

// ------------------------------------------------------------------ connect control

@Composable
private fun connectLabel(conn: ConnState) = when (conn) {
    ConnState.Idle -> tr("اتصال", "Connect")
    ConnState.Connecting -> tr("در حال اتصال…", "Connecting…")
    ConnState.Connected -> tr("قطع اتصال", "Disconnect")
}

/** «دکمهٔ اتصال»: pill, ring or slide. All three call the same toggle as BoltX's orb. */
@Composable
fun ConnectControl(state: AppState, time: Float) {
    when (Look.n.connect) {
        ConnectStyle.Pill -> PillConnect(state.conn) { state.toggleConnection() }
        ConnectStyle.Ring -> RingConnect(state.conn) { state.toggleConnection() }
        ConnectStyle.Slide -> SlideConnect(state.conn) { state.toggleConnection() }
    }
}

@Composable
fun PillConnect(conn: ConnState, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val on = conn == ConnState.Connected
    val fg = if (on) BX.Text else BX.OnAccent
    Box(
        modifier.fillMaxWidth().height(60.dp).pressable(onToggle)
            .then(if (Look.isNoir && Look.n.glow) Modifier.shadow(16.dp, CircleShape, clip = false, ambientColor = BX.Turquoise, spotColor = BX.Turquoise) else Modifier)
            .clip(CircleShape).background(if (on) BX.GlassStrong else BX.Turquoise),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PowerSettingsNew, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            T(connectLabel(conn), color = fg, size = 16.sp, weight = FontWeight.Bold)
        }
    }
}

@Composable
fun RingConnect(conn: ConnState, size: Dp = 128.dp, onToggle: () -> Unit) {
    val spin = if (conn == ConnState.Connecting && !Look.reduceMotion) {
        rememberInfiniteTransition(label = "ring").animateFloat(0f, 360f, infiniteRepeatable(tween(Look.ms(1100), easing = LinearEasing), RepeatMode.Restart), label = "spin").value
    } else 0f
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size).pressable(onToggle), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 6.dp.toPx()
                drawCircle(BX.GlassStrong, this.size.minDimension / 2 - w, style = Stroke(w))
                when (conn) {
                    ConnState.Connected -> drawCircle(BX.Text, this.size.minDimension / 2 - w, style = Stroke(w))
                    ConnState.Connecting -> drawArc(
                        BX.Text, spin - 90f, 100f, false,
                        topLeft = Offset(w, w), size = androidx.compose.ui.geometry.Size(this.size.width - 2 * w, this.size.height - 2 * w),
                        style = Stroke(w, cap = StrokeCap.Round),
                    )
                    ConnState.Idle -> {}
                }
            }
            Icon(Icons.Rounded.PowerSettingsNew, connectLabel(conn), tint = BX.Text, modifier = Modifier.size(size * 0.32f))
        }
        Spacer(Modifier.height(6.dp))
        T(connectLabel(conn), color = BX.Muted, size = 13.sp)
    }
}

/** Slide-to-connect: drag the knob to the far end (or tap the track) to toggle. */
@Composable
fun SlideConnect(conn: ConnState, onToggle: () -> Unit) {
    val on = conn != ConnState.Idle
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val toggle by rememberUpdatedState(onToggle)
    val isOn by rememberUpdatedState(on)
    val tick = rememberTick()
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(64.dp).clip(CircleShape).background(BX.GlassStrong).clickable { tick(); toggle() },
    ) {
        val thumb = 56.dp
        val travelPx = with(LocalDensity.current) { (maxWidth - thumb - 8.dp).toPx() }
        var drag by remember { mutableStateOf<Float?>(null) }
        val settled by animateFloatAsState(if (on) travelPx else 0f, spring(dampingRatio = 0.7f), label = "slide")
        val x = drag ?: settled
        T(connectLabel(conn), color = BX.Muted, size = 15.sp, weight = FontWeight.Medium, modifier = Modifier.align(Alignment.Center))
        Box(
            Modifier.align(Alignment.CenterStart).padding(horizontal = 4.dp)
                .offset { IntOffset(x.roundToInt(), 0) }
                .size(thumb).clip(CircleShape).background(BX.Turquoise)
                .pointerInput(travelPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = if (isOn) travelPx else 0f },
                        onDragEnd = {
                            val want = (drag ?: 0f) > travelPx * 0.6f
                            drag = null
                            if (want != isOn) { tick(); toggle() }
                        },
                        onDragCancel = { drag = null },
                    ) { ch, dx ->
                        ch.consume()
                        drag = ((drag ?: 0f) + if (rtl) -dx else dx).coerceIn(0f, travelPx)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, null, tint = BX.OnAccent, modifier = Modifier.size(24.dp))
        }
    }
}

// ------------------------------------------------------------------ text effects

/** «ارقام چرخان»: each changed character rolls in; off (or «کاهش حرکت») = plain text. */
@Composable
fun RollingText(text: String, size: TextUnit, color: Color = BX.Text, weight: FontWeight = FontWeight.SemiBold) {
    if (!Look.isNoir || !Look.n.rollingDigits || Look.reduceMotion) {
        T(text, color = color, size = size, weight = weight); return
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row {
            text.forEachIndexed { i, ch ->
                key(i) {
                    AnimatedContent(
                        ch,
                        transitionSpec = {
                            val up = targetState > initialState
                            (slideInVertically(tween(Look.ms(280))) { if (up) it else -it } + fadeIn(tween(Look.ms(200))))
                                .togetherWith(slideOutVertically(tween(Look.ms(280))) { if (up) -it else it } + fadeOut(tween(Look.ms(160))))
                                .using(SizeTransform(clip = true))
                        },
                        label = "digit",
                    ) { c -> T(c.toString(), color = color, size = size, weight = weight) }
                }
            }
        }
    }
}

/** «تابلوی خروج» flip style: split-flap tiles (Latin capitals so letters stay separate). */
@Composable
fun FlipBoard(text: String, modifier: Modifier = Modifier) {
    val chars = text.take(14)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val gap = 3.dp
            val w = ((maxWidth - gap * (chars.length - 1).coerceAtLeast(0)) / chars.length.coerceAtLeast(1)).coerceAtMost(26.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                chars.forEachIndexed { i, c -> key(i) { FlipTile(c, i, w) } }
            }
        }
    }
}

@Composable
private fun FlipTile(c: Char, i: Int, w: Dp) {
    val rot = remember { Animatable(0f) }
    LaunchedEffect(c) {
        if (!Look.reduceMotion) {
            rot.snapTo(-90f)
            kotlinx.coroutines.delay(Look.ms(45 * i).toLong())
            rot.animateTo(0f, tween(Look.ms(320)))
        }
    }
    Box(
        Modifier.width(w).height(w * 1.35f)
            .graphicsLayer { rotationX = rot.value; cameraDistance = 10f * density }
            .clip(RoundedCornerShape(5.dp)).background(BX.GlassStrong),
        contentAlignment = Alignment.Center,
    ) {
        T(c.toString(), size = (w.value * 0.72f).sp, weight = FontWeight.Bold)
        Box(Modifier.fillMaxWidth().height(1.dp).background(BX.Midnight.copy(alpha = 0.55f)))
    }
}

// ------------------------------------------------------------------ blocks

/** Connected session, the same real data as BoltX's Home card: core (Smart winner), exit country/IP, server, ping, duration, bytes. */
@Composable
private fun NoirSessionCard(state: AppState, fa: Boolean) {
    val frozen = app.boltx.ui.theme.LocalFrozenTime.current
    var now by remember { androidx.compose.runtime.mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.connectedAt) {
        if (frozen != null) return@LaunchedEffect
        while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) }
    }
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoreLogo(Cores.byId(state.connectedCore ?: state.coreId), 22.dp)
                Spacer(Modifier.width(8.dp))
                T(app.boltx.ui.home.connectedTitle(state, fa), size = 15.sp, weight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                if (state.livePing > 0) {
                    SignalBars(state.livePing); Spacer(Modifier.width(6.dp))
                    T("\u200E${state.livePing} ms", size = 14.sp, weight = FontWeight.SemiBold)
                } else T(tr("پینگ…", "ping…"), color = BX.Faint, size = 13.sp)
            }
            val cc = state.shownCountry
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (cc != null) { RoundFlag(cc, 18.dp); Spacer(Modifier.width(6.dp)) }
                val exit = listOfNotNull(cc?.let { Countries.name(it, fa) }, state.exitIp?.let { "\u200E$it" }).joinToString(" · ")
                    .ifBlank { tr("در حال گرفتن آی‌پی خروجی…", "Checking exit IP…") }
                T(exit, color = BX.Muted, size = 12.sp, maxLines = 1)
            }
            app.boltx.ui.home.connectedServer(state, fa)?.let { T("\u200E" + it, color = BX.Faint, size = 11.sp, maxLines = 1) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val since = state.connectedAt
                T("\u200E" + (if (since > 0) app.boltx.ui.home.duration((if (frozen != null) since + 754_000 else now) - since) else "00:00:00"),
                    size = 12.sp, weight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                T("\u200E↓ ${app.boltx.ui.home.bytes(state.rxTotal)}   ↑ ${app.boltx.ui.home.bytes(state.txTotal)}", color = BX.Muted, size = 12.sp)
            }
        }
    }
}

@Composable
private fun Block(title: String, sub: String? = null, content: @Composable () -> Unit) {
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(title, size = 15.sp, weight = FontWeight.Bold)
                if (sub != null) { Spacer(Modifier.width(8.dp)); T(sub, color = BX.Muted, size = 11.sp) }
            }
            content()
        }
    }
}

@Composable
private fun ExitBlock(state: AppState, fa: Boolean) {
    val cc = state.shownCountry
    Block(tr("خروجی", "Exit")) {
        val board = cc?.let { Countries.name(it, false).uppercase() } ?: "------"
        if (Look.n.exitBoard == ExitBoard.Flip) FlipBoard(board) else T(cc?.let { Countries.name(it, fa) } ?: "—", size = 26.sp, weight = FontWeight.Bold)
        // Country and exit IP are already in the session card above while connected: the board says it once.
        if (cc == null) T(tr("وقتی وصل شوی کشور خروجی اینجا می‌آید", "Your exit country shows here once connected"), color = BX.Muted, size = 12.sp)
    }
}

private fun rate(bps: Long): Pair<String, String> =
    if (bps >= 1_000_000) String.format(java.util.Locale.US, "%.1f", bps / 1_000_000f) to "MB/s"
    else String.format(java.util.Locale.US, "%.0f", bps / 1_000f) to "KB/s"

@Composable
private fun SpeedBlock(state: AppState) {
    Block(tr("سرعت", "Speed"), tr("دانلود لحظه‌ای", "live download")) {
        val live = state.conn == ConnState.Connected
        Row(verticalAlignment = Alignment.Bottom) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.Bottom) {
                    val (num, unit) = rate(if (live) state.liveRx else 0)
                    RollingText(if (live) num else "—", 32.sp, weight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    T(unit, color = BX.Muted, size = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            if (live && state.livePing > 0) {
                SignalBars(state.livePing)
                Spacer(Modifier.width(6.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RollingText("${state.livePing}", 15.sp)
                        T(" ms", color = BX.Muted, size = 13.sp)
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val pts = state.speedHistory.toList().ifEmpty { List(2) { 0.05f } }.let { if (it.size < 2) it + it else it }
            val step = size.width / (pts.size - 1)
            val path = Path()
            pts.forEachIndexed { i, v ->
                val p = Offset(i * step, size.height * (1f - (0.1f + 0.8f * v)))
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, BX.Text.copy(alpha = if (live) 0.9f else 0.25f), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun QuickBlock(state: AppState) {
    // Strict core selection: quick-connect starts Xray only when Xray is the chosen core; it never switches cores itself.
    val xrayChosen = state.coreId == "xray"
    val idle = state.conn == ConnState.Idle && xrayChosen
    val best = state.xrayServers.filter { (it.pingMs ?: -1) >= 0 }.sortedBy { it.pingMs }.take(3)
    Block(tr("اتصال سریع", "Quick connect"), tr("سریع‌ترین سرورهای تست‌شده", "fastest tested servers")) {
        if (best.isEmpty()) {
            T(tr("هنوز سروری تست نشده؛ در ایکسری «تست تأخیر» را بزن", "No tested servers yet — run a delay test in Xray"), color = BX.Muted, size = 12.sp, maxLines = 2)
        } else {
            best.forEach { srv ->
                Row(
                    Modifier.fillMaxWidth().alpha(if (idle) 1f else 0.45f).clip(RoundedCornerShape(12.dp))
                        .let { m -> if (idle) m.pressable { state.selectServer(srv.id); state.toggleConnection() } else m }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundFlag(srv.countryCode, 24.dp)
                    Spacer(Modifier.width(10.dp))
                    T(srv.remark, size = 13.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    T("\u200E${srv.pingMs} ms", color = BX.Muted, size = 12.sp)
                }
            }
            if (!xrayChosen) T(tr("اتصال سریع فقط با هسته ایکسری؛ هسته انتخابی شما ${Cores.byId(state.coreId).nameFa} است", "Quick connect uses Xray only; your chosen core is ${Cores.byId(state.coreId).nameEn}"), color = BX.Faint, size = 11.sp, maxLines = 2)
            else if (!idle) T(tr("برای اتصال سریع اول قطع کن", "Disconnect first to quick-connect"), color = BX.Faint, size = 11.sp)
        }
    }
}

@Composable
private fun PlanBlock(state: AppState) {
    val sel = state.selectedServer
    val sub = state.subscriptions.firstOrNull { it.name == sel?.subscription && (it.total > 0 || it.expire > 0) }
        ?: state.subscriptions.firstOrNull { it.total > 0 || it.expire > 0 }
    Block(tr("پلن", "Plan"), tr("حجم و روزهای باقی‌مانده", "data and days left")) {
        if (sub == null) {
            T(tr("ساب شما حجم و تاریخ انقضا نفرستاده", "Your subscription sends no quota or expiry"), color = BX.Muted, size = 12.sp, maxLines = 2)
        } else {
            T(sub.title.ifBlank { sub.name }, size = 14.sp, weight = FontWeight.Medium)
            if (sub.total > 0 && sub.used >= 0) {
                val f = (sub.used.toFloat() / sub.total).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(BX.GlassStrong)) {
                    Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(BX.Text))
                }
                T("\u200E" + String.format(java.util.Locale.US, "%.1f / %.1f GB", sub.used / 1e9, sub.total / 1e9), color = BX.Muted, size = 12.sp)
            }
            if (sub.expire > 0) {
                val days = ((sub.expire * 1000 - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0)
                T(tr("$days روز مانده", "$days days left"), color = BX.Muted, size = 12.sp)
            }
        }
    }
}
