package app.boltx.ui.designs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.data.Countries
import app.boltx.ui.LocalLang
import app.boltx.ui.Lang
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.components.pressable
import app.boltx.ui.home.bytes
import app.boltx.ui.home.connectedServer
import app.boltx.ui.home.connectedTitle
import app.boltx.ui.home.duration
import app.boltx.ui.noir.HeroTint
import app.boltx.ui.noir.rememberHeroTint
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.LocalFrozenTime
import app.boltx.ui.theme.Look
import app.boltx.ui.theme.T
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * BoltX's own retro designs (original artwork drawn in code): «۸ بیتی» (a pixel night city), «اسکی» (a phosphor
 * terminal with an ASCII globe) and «ایکس‌پی» (a classic desktop window). Each shows the same real session as every
 * other Home (core incl. the Smart winner, ping, exit country/IP, duration, bytes) and the connect button, and takes
 * the exit flag's colours while connected when its «رنگ پرچم» setting is on.
 */

/** One line of the live session, shared by the three designs. */
private data class SessionLine(val label: String, val value: String)

@Composable
private fun rememberNow(state: AppState): Long {
    val frozen = LocalFrozenTime.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.connectedAt) {
        if (frozen != null) return@LaunchedEffect
        while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) }
    }
    return if (frozen != null && state.connectedAt > 0) state.connectedAt + 754_000 else now
}

@Composable
private fun sessionLines(state: AppState, fa: Boolean): List<SessionLine> {
    val now = rememberNow(state)
    val connected = state.conn == ConnState.Connected
    val core = app.boltx.data.Cores.byId(if (connected) state.connectedCore ?: state.coreId else state.coreId)
    val cc = state.shownCountry
    val exit = listOfNotNull(cc?.let { Countries.name(it, fa) }, state.exitIp?.let { "\u200E$it" }).joinToString(" · ")
    return listOf(
        SessionLine(if (fa) "هسته" else "Core", if (connected) connectedTitle(state, fa) else if (fa) core.nameFa else core.nameEn),
        SessionLine(if (fa) "پینگ" else "Ping", if (connected && state.livePing > 0) "\u200E${state.livePing} ms" else "—"),
        SessionLine(if (fa) "خروجی" else "Exit", if (connected) exit.ifBlank { if (fa) "در حال گرفتن…" else "checking…" } else "—"),
        SessionLine(if (fa) "زمان" else "Time", "\u200E" + if (connected && state.connectedAt > 0) duration(now - state.connectedAt) else "00:00:00"),
        SessionLine(if (fa) "حجم" else "Data", if (connected) "\u200E↓ ${bytes(state.rxTotal)}  ↑ ${bytes(state.txTotal)}" else "—"),
    )
}

private fun statusText(conn: ConnState, fa: Boolean) = when (conn) {
    ConnState.Connected -> if (fa) "متصل" else "Connected"
    ConnState.Connecting -> if (fa) "در حال اتصال…" else "Connecting…"
    ConnState.Idle -> if (fa) "قطع" else "Disconnected"
}

private fun buttonText(conn: ConnState, fa: Boolean) = when (conn) {
    ConnState.Idle -> if (fa) "اتصال" else "Connect"
    ConnState.Connecting -> if (fa) "لغو" else "Cancel"
    ConnState.Connected -> if (fa) "قطع اتصال" else "Disconnect"
}

/** Status notes under the scene: what the engine does while connecting, or why the last try failed. */
@Composable
private fun Notes(state: AppState, color: Color) {
    val notice = state.notice
    when {
        state.conn == ConnState.Connecting && state.connectDetail != null -> T("\u200E" + state.connectDetail.orEmpty(), color = color, size = 12.sp, maxLines = 2)
        notice != null && state.conn != ConnState.Connected -> T(notice, color = color, size = 12.sp, maxLines = 3)
    }
    app.boltx.ui.home.FoxxSignInPrompt(state, LocalLang.current == Lang.FA)
}

/** Flag stripes (most saturated first is not wanted here: the flag's own order). */
private fun stripes(tint: HeroTint?, ink: Color): List<Color>? = tint?.colors?.map { tint.mix(ink, it) }

// =================================================================== «۸ بیتی»

@Composable
fun PixelHome(state: AppState, time: Float, onOpenProtocols: () -> Unit) {
    val fa = LocalLang.current == Lang.FA
    val p = Look.a.pixel
    val connected = state.conn == ConnState.Connected
    val tint = rememberHeroTint(state.shownCountry, p.flagColors && connected)
    val flagTint = rememberHeroTint(state.shownCountry, p.towerFlag && connected)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            T("BOLTX", size = 22.sp, weight = FontWeight.Bold, color = BX.Turquoise)
            Spacer(Modifier.weight(1f))
            T(statusText(state.conn, fa), size = 14.sp, weight = FontWeight.Bold, color = if (connected) BX.Turquoise else BX.Muted)
        }
        Box(Modifier.fillMaxWidth().height(280.dp).border(3.dp, BX.Text)) {
            val flagCols = app.boltx.data.FlagColors.of(state.shownCountry)?.map { Color(it) }
            Canvas(Modifier.fillMaxSize().clipToBounds()) { pixelCity(time, connected, state.conn == ConnState.Connecting, p.twinkle, tint, flagTint, flagCols) }
        }
        Notes(state, BX.Muted)
        PixelButton(buttonText(state.conn, fa), primary = true) { state.toggleConnection() }
        Box(Modifier.fillMaxWidth().background(BX.Midnight2).border(3.dp, BX.Faint).padding(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val cc = state.shownCountry
                if (cc != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundFlag(cc, 20.dp); Spacer(Modifier.width(8.dp))
                    T(Countries.name(cc, fa), size = 14.sp, weight = FontWeight.Bold)
                }
                sessionLines(state, fa).forEach { l ->
                    Row {
                        T("▸ " + l.label, color = BX.Muted, size = 13.sp, modifier = Modifier.width(92.dp))
                        T(l.value, size = 13.sp, weight = FontWeight.Bold, maxLines = 1)
                    }
                }
                connectedServer(state, fa)?.takeIf { connected }?.let { T("\u200E$it", color = BX.Faint, size = 11.sp, maxLines = 1) }
            }
        }
        PixelButton(if (fa) "هسته‌ها" else "Cores", primary = false, onClick = onOpenProtocols)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PixelButton(text: String, primary: Boolean, onClick: () -> Unit) {
    val face = if (primary) BX.Turquoise else BX.Midnight2
    val edge = if (primary) BX.TurquoiseDeep else BX.Faint
    Box(
        Modifier.fillMaxWidth().height(56.dp).pressable(onClick).background(edge).padding(bottom = 5.dp).background(face).border(3.dp, edge),
        contentAlignment = Alignment.Center,
    ) { T(text.uppercase(), size = 17.sp, weight = FontWeight.Bold, color = if (primary) BX.OnAccent else BX.Text) }
}

private fun DrawScope.pixelCity(time: Float, connected: Boolean, connecting: Boolean, twinkle: Boolean, tint: HeroTint?, flagTint: HeroTint?, flagCols: List<Color>?) {
    val px = size.width / 96f
    fun cell(x: Int, y: Int, c: Color, w: Int = 1, h: Int = 1) =
        drawRect(c, Offset(x * px, y * px), Size(w * px + 0.5f, h * px + 0.5f))
    val rows = (size.height / px).toInt()
    // sky: night bands, warmed by the exit flag when connected
    val sky = listOf(Color(0xFF0B0B2A), Color(0xFF12123A), Color(0xFF1B1B52), Color(0xFF26266A))
    val glow = tint?.byVividness?.firstOrNull()?.let { tint.mix(Color(0xFF26266A), it) }
    for (b in sky.indices) {
        val c = if (glow != null && b >= 2) lerp(sky[b], glow, 0.35f * (b - 1) / 2f) else sky[b]
        cell(0, b * rows / 4, c, 96, rows / 4 + 1)
    }
    val rnd = Random(11)
    // stars
    repeat(40) { i ->
        val x = rnd.nextInt(96); val y = rnd.nextInt(rows / 2)
        val on = !twinkle || sin(time * (1.5f + i % 5) + i) > -0.3f
        if (on) cell(x, y, Color(0xFFF4F1E1).copy(alpha = 0.5f + 0.5f * ((i * 37) % 10) / 10f))
    }
    // moon
    for (dy in -4..4) for (dx in -4..4) if (dx * dx + dy * dy <= 16) cell(80 + dx, 10 + dy, Color(0xFFFFF4C2))
    for (dy in -4..4) for (dx in -4..4) if ((dx - 2) * (dx - 2) + (dy + 1) * (dy + 1) <= 9) cell(80 + dx, 10 + dy, Color(0xFF12123A))
    // skyline
    val ground = rows - 10
    var x = 30
    val buildings = mutableListOf<Triple<Int, Int, Int>>()
    while (x < 96) { val w = 6 + rnd.nextInt(7); val h = 18 + rnd.nextInt(26); buildings += Triple(x, w, h); x += w + 1 }
    buildings.forEachIndexed { bi, (bx, bw, bh) ->
        cell(bx, ground - bh, Color(0xFF0E0E30), bw, bh)
        for (wy in (ground - bh + 2) until ground - 2 step 3) for (wx in (bx + 1) until (bx + bw - 1) step 2) {
            val seed = (wx * 31 + wy * 17 + bi) % 7
            val lit = seed < 3 && (!twinkle || sin(time * 0.7f + seed * 2.3f + wx) > -0.85f)
            cell(wx, wy, if (lit) Color(0xFFFFE14D) else Color(0xFF23235A))
        }
    }
    // brick tower with a flag pole
    val tx = 8; val tw = 14; val th = (ground * 0.5f).toInt().coerceAtMost(34)
    for (ty in (ground - th) until ground) for (txx in tx until tx + tw) {
        val brick = ((ty / 2) + (if ((ty / 2) % 2 == 0) txx else txx + 1) / 3) % 2 == 0
        cell(txx, ty, if (brick) Color(0xFFB24A2E) else Color(0xFF8E3820))
    }
    for (i in 0 until tw step 2) cell(tx + i, ground - th - 2, Color(0xFFB24A2E), 1, 2)
    cell(tx + 4, ground - th + 8, Color(0xFF2B1B10), 6, 6)   // door-ish window
    cell(tx + 5, ground - th + 9, if (connected) Color(0xFFFFE14D) else Color(0xFF5A4030), 4, 4)
    val poleX = tx + tw / 2
    val poleH = (ground - th - 3).coerceAtMost(18)
    cell(poleX, ground - th - 2 - poleH, Color(0xFFD9D9D9), 1, poleH)
    cell(poleX, ground - th - 3 - poleH, Color(0xFFFFE14D))
    // the exit country's flag in its own colours, waving, fading in while connected
    val cs = if (flagTint != null && flagCols != null) flagCols.map { flagTint.mix(Color(0xFFF4F1E1), it) } else null
    if (cs != null) {
        val fw = 18; val fh = 11
        for (fx in 0 until fw) {
            val wave = (sin(time * 5f - fx * 0.55f) * (1.4f * fx / fw)).toInt()
            for (fy in 0 until fh) {
                val idx = if (flagTint?.vertical == true) fx * cs.size / fw else fy * cs.size / fh
                cell(poleX + 1 + fx, ground - th - 2 - poleH + fy + wave, cs[idx.coerceIn(0, cs.size - 1)])
            }
        }
    } else if (connecting) {
        // a white flag climbing the pole while connecting
        val up = ((time * 0.8f) % 1f * 10).toInt()
        cell(poleX + 1, ground - th - 6 - (up * poleH / 12), Color(0xFFF4F1E1), 6, 4)
    }
    // ground: grass and soil
    cell(0, ground, Color(0xFF3FA34D), 96, 2)
    for (gx in 0 until 96 step 3) cell(gx, ground - 1, Color(0xFF57C063))
    cell(0, ground + 2, Color(0xFF5A3A22), 96, rows - ground)
    for (i in 0 until 30) cell(rnd.nextInt(96), ground + 3 + rnd.nextInt(6), Color(0xFF6E4A2C))
}

// =================================================================== «اسکی»

@Composable
fun AsciiHome(state: AppState, time: Float, onOpenProtocols: () -> Unit) {
    val fa = LocalLang.current == Lang.FA
    val a = Look.a.ascii
    val connected = state.conn == ConnState.Connected
    val tint = rememberHeroTint(state.shownCountry, a.flagColors && connected)
    val ink = BX.Text
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                T("\u200Eboltx@phone:~$", size = 15.sp, weight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                val blink = (time * 2).toInt() % 2 == 0
                T("\u200E[" + statusText(state.conn, fa) + "]" + if (blink) "█" else " ", size = 13.sp, color = if (connected) BX.Turquoise else BX.Muted)
            }
            // Left-aligned inside a centred box: centring each line would trim its trailing spaces and break the sphere.
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Text(
                    asciiGlobe(if (a.spin) time * (0.25f + 0.5f * if (connected) 1f else 0f) else 1.3f, ink, stripes(tint, ink), tint?.vertical == true),
                    fontFamily = FontFamily.Monospace, fontSize = 9.sp, lineHeight = 9.sp, color = ink, softWrap = false,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                    style = androidx.compose.ui.text.TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
            }
            Notes(state, BX.Muted)
            Box(
                Modifier.fillMaxWidth().height(52.dp).pressable { state.toggleConnection() }
                    .background(if (state.conn == ConnState.Idle) BX.Turquoise else BX.Midnight).border(1.dp, BX.Turquoise),
                contentAlignment = Alignment.Center,
            ) {
                T("\u200E[ " + buttonText(state.conn, fa).uppercase() + " ]", size = 17.sp, weight = FontWeight.Bold,
                    color = if (state.conn == ConnState.Idle) BX.OnAccent else BX.Turquoise)
            }
            Column(Modifier.fillMaxWidth().border(1.dp, BX.Stroke).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sessionLines(state, fa).forEach { l -> T("\u200E> " + l.label.padEnd(6, '.') + " " + l.value, size = 13.sp, maxLines = 1) }
                // green bars: ping (lower is fuller) and the session's download
                val pingFill = if (connected && state.livePing > 0) (1f - (state.livePing.coerceIn(30, 1000) - 30) / 970f) else 0f
                AsciiBar(if (fa) "کیفیت" else "QUAL", pingFill)
                val rxFill = if (connected) (kotlin.math.log10(1.0 + state.rxTotal) / 10.0).toFloat().coerceIn(0f, 1f) else 0f
                AsciiBar(if (fa) "دانلود" else "DOWN", rxFill)
            }
            Box(Modifier.fillMaxWidth().height(44.dp).pressable(onOpenProtocols).border(1.dp, BX.Stroke), contentAlignment = Alignment.Center) {
                T("\u200E" + (if (fa) "> هسته‌ها" else "> cores"), size = 14.sp)
            }
            Spacer(Modifier.height(8.dp))
        }
        if (a.scanlines) Canvas(Modifier.fillMaxSize()) {
            var y = 0f
            val step = 3.dp.toPx()
            while (y < size.height) { drawRect(Color.Black.copy(alpha = 0.22f), Offset(0f, y), Size(size.width, step / 3)); y += step }
        }
    }
}

@Composable
private fun AsciiBar(label: String, fill: Float) {
    val n = 22
    val k = (fill * n).toInt().coerceIn(0, n)
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("\u200E" + label.padEnd(6) + " ", size = 13.sp, color = BX.Muted)
        Box(Modifier.weight(1f).height(12.dp).border(1.dp, BX.Faint)) {
            Box(Modifier.fillMaxWidth(k / n.toFloat()).height(12.dp).background(BX.Turquoise))
        }
        T("\u200E ${(fill * 100).toInt()}%", size = 12.sp, color = BX.Muted)
    }
}

/** A shaded ASCII sphere with blocky continents; land takes [cs] (the exit flag) when given. */
private fun asciiGlobe(rot: Float, ink: Color, cs: List<Color>?, vertical: Boolean): AnnotatedString {
    val rows = 26; val cols = 52
    val shade = "\u00A0.:-=+*#%@"
    return buildAnnotatedString {
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val y = (r + 0.5f) / rows * 2f - 1f
                val x = ((c + 0.5f) / cols * 2f - 1f)
                val d = x * x + y * y
                if (d > 1f) { append('\u00A0'); continue }
                val z = sqrt(1f - d)
                val lon = kotlin.math.atan2(x, z) + rot
                val lat = kotlin.math.asin(y)
                val land = sin(lon * 3f) * cos(lat * 4f) + 0.6f * sin(lon * 5f + lat * 3f) > 0.35f
                val light = (0.4f * x * -1f + 0.5f * -y + 0.8f * z).coerceIn(0f, 1f)
                if (land) {
                    val ch = shade[(4 + light * 5).toInt().coerceIn(4, shade.length - 1)]
                    val col = if (cs != null) {
                        val f = if (vertical) c / cols.toFloat() else r / rows.toFloat()
                        cs[(f * cs.size).toInt().coerceIn(0, cs.size - 1)]
                    } else ink
                    withStyle(SpanStyle(color = col)) { append(ch) }
                } else {
                    val ch = shade[(light * 3).toInt().coerceIn(0, 3)]
                    withStyle(SpanStyle(color = ink.copy(alpha = 0.45f))) { append(ch) }
                }
            }
            if (r < rows - 1) append('\n')
        }
    }
}

// =================================================================== «ایکس‌پی»

@Composable
fun XpHome(state: AppState, time: Float, onOpenProtocols: () -> Unit) {
    val fa = LocalLang.current == Lang.FA
    val x = Look.a.xp
    val connected = state.conn == ConnState.Connected
    val tint = rememberHeroTint(state.shownCountry, x.flagColors && connected)
    val titleColors = stripes(tint, Color(0xFF245EDB))?.let { if (it.size == 1) it + it else it } ?: listOf(Color(0xFF0A246A), Color(0xFF3A80F3), Color(0xFF245EDB))
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            if (x.wallpaper) {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF2E6FD8), Color(0xFF8DBDF2), Color(0xFFD7EBFF))))
                for (i in 0 until 4) {
                    val cx = size.width * (0.15f + i * 0.28f + 0.02f * sin(time * 0.1f + i)); val cy = size.height * (0.12f + 0.05f * (i % 2))
                    drawOval(Color.White.copy(alpha = 0.75f), Offset(cx - 60.dp.toPx(), cy - 14.dp.toPx()), Size(120.dp.toPx(), 28.dp.toPx()))
                }
                val hill = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, size.height * 0.62f)
                    cubicTo(size.width * 0.3f, size.height * 0.48f, size.width * 0.7f, size.height * 0.56f, size.width, size.height * 0.6f)
                    lineTo(size.width, size.height); lineTo(0f, size.height); close()
                }
                drawPath(hill, Brush.verticalGradient(listOf(Color(0xFF6CC24A), Color(0xFF2E8B2E)), startY = size.height * 0.5f, endY = size.height))
            } else drawRect(Color(0xFF3A6EA5))
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // the window
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).border(1.dp, Color(0xFF0A246A), RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))) {
                Row(
                    Modifier.fillMaxWidth().height(34.dp).background(Brush.verticalGradient(titleColors)).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T(if (fa) "بولت‌ایکس — اتصال" else "BoltX — Connection", color = Color.White, size = 14.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    listOf("_", "□").forEach { s -> XpTitleButton(s, Color(0xFF3A80F3)) }
                    XpTitleButton("×", Color(0xFFD9542B))
                }
                Column(Modifier.fillMaxWidth().background(BX.Midnight).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val cc = state.shownCountry
                        if (cc != null) RoundFlag(cc, 40.dp) else Box(Modifier.size(40.dp).background(Color(0xFFD4D0C8)).border(1.dp, Color(0xFF808080)), contentAlignment = Alignment.Center) {
                            T("?", size = 18.sp, weight = FontWeight.Bold, color = Color(0xFF555555))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            T(statusText(state.conn, fa), size = 16.sp, weight = FontWeight.Bold)
                            T(sessionLines(state, fa)[0].value, size = 12.sp, color = BX.Muted, maxLines = 1)
                        }
                    }
                    XpProgress(state.conn, time, x.marquee, stripes(tint, Color(0xFF2FB52F)))
                    Notes(state, BX.Muted)
                    // group box with the session
                    Column(Modifier.fillMaxWidth().border(1.dp, Color(0xFFD0D0BF), RoundedCornerShape(4.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(if (fa) "جزئیات اتصال" else "Connection details", size = 12.sp, color = Color(0xFF245EDB), weight = FontWeight.Bold)
                        sessionLines(state, fa).drop(1).forEach { l ->
                            Row { T(l.label + ":", size = 13.sp, color = BX.Muted, modifier = Modifier.width(70.dp)); T(l.value, size = 13.sp, maxLines = 1) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        XpButton(buttonText(state.conn, fa), Modifier.weight(1f), default = true) { state.toggleConnection() }
                        XpButton(if (fa) "هسته‌ها…" else "Cores…", Modifier.weight(1f), default = false, onClick = onOpenProtocols)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun XpTitleButton(s: String, c: Color) {
    Box(Modifier.padding(start = 3.dp).size(22.dp).clip(RoundedCornerShape(3.dp)).background(c).border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(3.dp)),
        contentAlignment = Alignment.Center) { T(s, color = Color.White, size = 13.sp, weight = FontWeight.Bold) }
}

@Composable
private fun XpButton(text: String, modifier: Modifier, default: Boolean, onClick: () -> Unit) {
    Box(
        modifier.height(40.dp).clip(RoundedCornerShape(4.dp)).pressable(onClick)
            .background(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE3E0D3))))
            .border(if (default) 2.dp else 1.dp, if (default) Color(0xFF6E9BF0) else Color(0xFF003C74), RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) { T(text, size = 14.sp, color = Color(0xFF111111)) }
}

/** The classic block progress bar: empty when idle, running blocks while connecting, full (in the flag's colours) when connected. */
@Composable
private fun XpProgress(conn: ConnState, time: Float, marquee: Boolean, cs: List<Color>?) {
    Canvas(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(3.dp)).background(Color.White).border(1.dp, Color(0xFF808080), RoundedCornerShape(3.dp))) {
        val bw = 9.dp.toPx(); val gap = 2.dp.toPx(); val pad = 3.dp.toPx()
        val n = ((size.width - pad * 2) / (bw + gap)).toInt()
        val green = Color(0xFF2FB52F)
        fun block(i: Int, c: Color) = drawRect(Brush.verticalGradient(listOf(lerp(c, Color.White, 0.45f), c, lerp(c, Color.Black, 0.15f))),
            Offset(pad + i * (bw + gap), pad), Size(bw, size.height - pad * 2))
        when (conn) {
            ConnState.Idle -> {}
            ConnState.Connecting -> {
                val head = if (marquee) ((time * 9f) % (n + 6)).toInt() else n / 2
                for (k in 0 until 4) { val i = head - k; if (i in 0 until n) block(i, green) }
            }
            ConnState.Connected -> for (i in 0 until n) block(i, cs?.get(i * cs.size / n) ?: green)
        }
    }
}

