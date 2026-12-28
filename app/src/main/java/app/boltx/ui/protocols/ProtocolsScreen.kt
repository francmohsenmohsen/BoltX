package app.boltx.ui.protocols

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.Core
import app.boltx.data.Cores
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.components.CoreLogo
import app.boltx.ui.components.CoreLogos
import app.boltx.ui.components.Glass
import app.boltx.ui.components.GlassRow
import app.boltx.ui.components.SignalBars
import app.boltx.ui.components.pressable
import app.boltx.ui.s
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.T
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun ProtocolsScreen(state: AppState, onConnectWith: (String) -> Unit) {
    val fa = LocalLang.current == Lang.FA
    val cores = Cores.all
    val startIndex = cores.indexOfFirst { it.id == state.coreId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = startIndex) { cores.size }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { state.selectCore(cores[it].id) }
    }

    Column(Modifier.fillMaxSize()) {
        T(s("tab_protocols"), size = 22.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 22.dp, top = 14.dp, bottom = 8.dp))

        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 88.dp),
            pageSpacing = 0.dp,
            modifier = Modifier.fillMaxWidth().height(282.dp),
        ) { page ->
            val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction)
            val a = off.absoluteValue.coerceIn(0f, 1f)
            val core = cores[page]
            val selected = page == pager.currentPage
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val sc = lerp(1f, 0.78f, a)
                        scaleX = sc; scaleY = sc
                        alpha = lerp(1f, 0.5f, a)
                        rotationY = off.coerceIn(-1f, 1f) * -28f
                        cameraDistance = 14f * density
                    },
                contentAlignment = Alignment.Center,
            ) {
                val accent = CoreLogos.spec(core.id).accent
                Glass(Modifier.fillMaxWidth().height(268.dp), RoundedCornerShape(26.dp), glow = selected, tint = accent) {
                    // Brand-tinted wash at the top of the card.
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(listOf(accent.copy(alpha = if (selected) 0.20f else 0.10f), Color.Transparent), endY = 420f),
                        ),
                    )
                    // The logo area takes whatever height is left, so the name, status and button always get their
                    // full line height (Vazirmatn is tall) and are never squeezed to dots.
                    Column(
                        Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            val logo = minOf(96.dp, maxHeight * 0.80f)
                            Box(
                                Modifier.size(logo * 1.25f).background(
                                    Brush.radialGradient(listOf(accent.copy(alpha = if (selected) 0.38f else 0.18f), Color.Transparent)),
                                    CircleShape,
                                ),
                            )
                            CoreLogo(core, logo, selected = selected, ring = accent)
                        }
                        Spacer(Modifier.height(4.dp))
                        T(if (fa) core.nameFa else core.nameEn, size = 18.sp, weight = FontWeight.Bold)
                        val ping = livePingFor(state, core)
                        T(
                            if (!core.attached) s("soon") else ping?.let { "\u200E$it ms" } ?: s("ready"),
                            color = if (core.attached) BX.Muted else BX.Faint, size = 13.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        val btnColor by animateColorAsState(
                            if (!core.attached) Color.White.copy(alpha = 0.08f) else if (selected) accent else accent.copy(alpha = 0.25f), label = "btn",
                        )
                        val onBtn = if (!core.attached) BX.Faint else if (accent.luminance() > 0.45f) BX.Midnight else Color.White
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 40.dp)
                                .clip(CircleShape)
                                .background(btnColor)
                                .pressable { if (core.attached) onConnectWith(core.id) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            T(if (core.attached) s("connect_with") else s("soon"), color = onBtn, size = 13.sp, weight = FontWeight.Bold)
                        }
                    }
                    // Settings only for cores with a real engine: nothing cosmetic is shown.
                    if (core.attached) {
                        Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) {
                            GearButton(30.dp, tint = if (selected) accent else BX.Muted) { state.settingsCoreId = core.id }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(cores, key = { it.id }) { core ->
                val idx = cores.indexOf(core)
                val sel = core.id == state.coreId
                GlassRow(glow = sel, onClick = { scope.launch { pager.animateScrollToPage(idx) } }) {
                    if (core.attached) {
                        GearButton(28.dp, tint = if (sel) BX.TurquoiseSoft else BX.Muted) { state.settingsCoreId = core.id }
                    } else {
                        Spacer(Modifier.width(28.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    CoreLogo(core, 34.dp, selected = sel)
                    Spacer(Modifier.width(12.dp))
                    T(if (fa) core.nameFa else core.nameEn, size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    if (sel) {
                        T(s("selected"), color = BX.Turquoise, size = 11.sp)
                        Spacer(Modifier.width(10.dp))
                    }
                    val ping = livePingFor(state, core)
                    when {
                        !core.attached -> T(s("soon"), color = BX.Faint, size = 11.sp)
                        ping != null -> {
                            SignalBars(ping)
                            Spacer(Modifier.width(6.dp))
                            T(ping.toString(), color = BX.Turquoise, size = 13.sp, modifier = Modifier.width(30.dp))
                        }
                        else -> T(s("ready"), color = BX.TurquoiseSoft, size = 11.sp)
                    }
                }
            }
        }
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Real latency of the core that is connected right now (null for every other core). */
private fun livePingFor(state: AppState, core: Core): Int? =
    if (state.conn == app.boltx.data.ConnState.Connected && state.livePing > 0 &&
        (core.id == state.connectedCore || core.id == state.launchedCore)) state.livePing else null
