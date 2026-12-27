package app.boltx.ui.protocols

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.Core
import app.boltx.data.Cores
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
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
fun CoreBadge(core: Core, size: Dp, glow: Boolean = false) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(
                        if (glow) BX.Turquoise.copy(alpha = 0.55f) else BX.Turquoise.copy(alpha = 0.22f),
                        BX.Midnight2.copy(alpha = 0.9f),
                    ),
                ),
            )
            .border(1.dp, BX.Turquoise.copy(alpha = if (glow) 0.9f else 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        T(core.mark, color = if (glow) Color.White else BX.TurquoiseSoft, size = (size.value * 0.34f).sp, weight = FontWeight.Bold)
    }
}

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
            modifier = Modifier.fillMaxWidth().height(268.dp),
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
                Glass(Modifier.fillMaxWidth().height(250.dp), RoundedCornerShape(26.dp), glow = selected) {
                    Column(
                        Modifier.fillMaxSize().padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CoreBadge(core, 78.dp, glow = selected)
                        Spacer(Modifier.height(14.dp))
                        T(if (fa) core.nameFa else core.nameEn, size = 18.sp, weight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        T(core.mockPing?.let { "\u200E$it ms" } ?: "—", color = BX.Muted, size = 13.sp)
                        Spacer(Modifier.height(14.dp))
                        val btnColor by animateColorAsState(if (selected) BX.Turquoise else BX.Turquoise.copy(alpha = 0.25f), label = "btn")
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(btnColor)
                                .pressable { onConnectWith(core.id) }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                        ) {
                            T(s("connect_with"), color = BX.Midnight, size = 13.sp, weight = FontWeight.Bold)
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
                    CoreBadge(core, 32.dp, glow = sel)
                    Spacer(Modifier.width(12.dp))
                    T(if (fa) core.nameFa else core.nameEn, size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    if (sel) {
                        T(s("selected"), color = BX.Turquoise, size = 11.sp)
                        Spacer(Modifier.width(10.dp))
                    }
                    SignalBars(core.mockPing)
                    Spacer(Modifier.width(6.dp))
                    T(core.mockPing?.toString() ?: "—", color = if (core.mockPing != null) BX.Turquoise else BX.Faint, size = 13.sp, modifier = Modifier.width(30.dp))
                }
            }
        }
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
