package app.boltx.ui.xray

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.XrayLinkParser
import app.boltx.data.XrayServer
import app.boltx.ui.components.GlassRow
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.components.RoundIconButton
import app.boltx.ui.components.SignalBars
import app.boltx.ui.components.pressable
import app.boltx.ui.s
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.T
import kotlinx.coroutines.delay

private const val ALL = "__all"
private const val MANUAL = "__manual"

@Composable
fun XrayScreen(state: AppState) {
    val clipboard = LocalClipboardManager.current
    var filter by remember { mutableStateOf(ALL) }
    var toast by remember { mutableStateOf<String?>(null) }
    val addedLabel = s("imported")
    val noneLabel = s("nothing_imported")

    LaunchedEffect(toast) { if (toast != null) { delay(1800); toast = null } }

    val subs = state.xrayServers.mapNotNull { it.subscription }.distinct()
    val shown = when (filter) {
        ALL -> state.xrayServers.toList()
        MANUAL -> state.xrayServers.filter { it.subscription == null }
        else -> state.xrayServers.filter { it.subscription == filter }
    }

    Column(Modifier.fillMaxSize()) {
        T(s("xray_title"), size = 22.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 22.dp, top = 14.dp, bottom = 10.dp))

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("${s("all")} (${state.xrayServers.size})", filter == ALL) { filter = ALL }
            subs.forEach { sub -> Chip("$sub (${state.xrayServers.count { it.subscription == sub }})", filter == sub) { filter = sub } }
            Chip("${s("manual")} (${state.xrayServers.count { it.subscription == null }})", filter == MANUAL) { filter = MANUAL }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(toast != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.weight(1f)) {
                T(toast.orEmpty(), color = BX.TurquoiseSoft, size = 12.sp)
            }
            RoundIconButton(Icons.Rounded.Sort, s("sort")) { state.sortByPing() }
            RoundIconButton(Icons.Rounded.NetworkCheck, s("ping_all")) { state.mockPingAll() }
            RoundIconButton(Icons.Rounded.Add, s("import_clip")) {
                val text = clipboard.getText()?.text.orEmpty()
                val n = state.addServers(XrayLinkParser.parseAny(text))
                toast = if (n > 0) "$n $addedLabel" else noneLabel
            }
        }

        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(36.dp), contentAlignment = Alignment.Center) {
                T(s("empty_xray"), color = BX.Muted, size = 13.sp, align = TextAlign.Center, maxLines = 3)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shown, key = { it.id }) { srv ->
                    ServerRow(srv, srv.id == state.selectedServerId) { state.selectedServerId = srv.id }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) BX.Turquoise else BX.Glass, label = "chip")
    Box(
        Modifier
            .pressable(onClick)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (active) BX.Turquoise else BX.Stroke, CircleShape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        T(label, color = if (active) BX.Midnight else BX.Text, size = 13.sp, weight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun ServerRow(srv: XrayServer, selected: Boolean, onClick: () -> Unit) {
    GlassRow(glow = selected, onClick = onClick) {
        RoundFlag(srv.countryCode, 34.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(srv.remark, size = 14.sp, weight = FontWeight.Medium)
            Spacer(Modifier.height(1.dp))
            T(
                listOf(srv.protocol, srv.network, srv.security).filter { it.isNotBlank() && it != "none" }.joinToString(" · "),
                color = BX.Muted, size = 11.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        val p = srv.pingMs
        when {
            p == null -> T("—", color = BX.Faint, size = 13.sp)
            p < 0 -> T(s("timeout"), color = BX.Faint, size = 12.sp)
            else -> {
                SignalBars(p)
                Spacer(Modifier.width(6.dp))
                T("${p}ms", color = BX.Turquoise, size = 13.sp, weight = FontWeight.Medium)
            }
        }
    }
}
