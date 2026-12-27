package app.boltx.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.data.Countries
import app.boltx.ui.components.Glass
import app.boltx.ui.components.FlagBackground
import app.boltx.ui.components.LivingBackdrop
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.components.pressable
import app.boltx.ui.components.rememberClock
import app.boltx.ui.home.HomeScreen
import app.boltx.ui.protocols.CoreSettingsSheet
import app.boltx.ui.protocols.ProtocolsScreen
import androidx.activity.compose.BackHandler
import app.boltx.ui.settings.SettingsScreen
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.T
import app.boltx.ui.theme.Vazirmatn
import app.boltx.ui.xray.XrayScreen
import kotlin.math.sin

enum class Tab(val key: String, val icon: ImageVector) {
    Home("tab_home", Icons.Rounded.Home),
    Protocols("tab_protocols", Icons.Rounded.Hub),
    Xray("tab_xray", Icons.Rounded.Dns),
    Settings("tab_settings", Icons.Rounded.Settings),
}

@Composable
fun BoltXApp(state: AppState, startTab: Tab = Tab.Home, settingsAdvancedOpen: Boolean = false, coreSheetMoreOpen: Boolean = false) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var picker by remember { mutableStateOf(false) }
    val dir = if (state.lang == Lang.FA) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLang provides state.lang, LocalLayoutDirection provides dir) {
        val time by rememberClock()
        Box(Modifier.fillMaxSize().background(BX.Midnight)) {
            Aurora(time, strong = tab != Tab.Home)
            AnimatedVisibility(tab == Tab.Xray || tab == Tab.Settings, enter = fadeIn(tween(600)), exit = fadeOut(tween(400))) {
                LivingBackdrop()
            }
            AnimatedVisibility(tab == Tab.Home, enter = fadeIn(tween(500)), exit = fadeOut(tween(400))) {
                FlagBackground(
                    code = state.exitCountry,
                    connected = state.conn == ConnState.Connected,
                    enabled = state.flagBackground,
                    time = time,
                )
            }

            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                AnimatedContent(
                    targetState = tab,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        val dirSign = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (fadeIn(tween(260)) + slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { dirSign * it / 14 })
                            .togetherWith(fadeOut(tween(160)))
                    },
                    label = "tabs",
                ) { t ->
                    when (t) {
                        Tab.Home -> HomeScreen(state, onOpenProtocols = { tab = Tab.Protocols }, onPickCountry = { picker = true })
                        Tab.Protocols -> ProtocolsScreen(state) { id ->
                            state.selectCore(id)
                            tab = Tab.Home
                            if (state.conn == ConnState.Idle) state.conn = ConnState.Connecting
                        }
                        Tab.Xray -> XrayScreen(state)
                        Tab.Settings -> SettingsScreen(state, onPickCountry = { picker = true }, initiallyAdvanced = settingsAdvancedOpen)
                    }
                }
                BottomBar(tab) { tab = it }
            }

            AnimatedVisibility(picker, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                        .clickable(remember { MutableInteractionSource() }, null) { picker = false },
                )
            }
            AnimatedVisibility(
                picker,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { it },
                exit = slideOutVertically { it },
            ) {
                CountryPicker(state) { state.selectCountry(it); picker = false }
            }

            // Per-core settings sheet (opened from the gear on Protocols cards and rows).
            val sheetCore = state.settingsCoreId
            var lastSheetCore by remember { mutableStateOf(sheetCore) }
            if (sheetCore != null) lastSheetCore = sheetCore
            BackHandler(enabled = sheetCore != null) { state.settingsCoreId = null }
            AnimatedVisibility(sheetCore != null, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                        .clickable(remember { MutableInteractionSource() }, null) { state.settingsCoreId = null },
                )
            }
            AnimatedVisibility(
                sheetCore != null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { it },
                exit = slideOutVertically { it },
            ) {
                lastSheetCore?.let { id ->
                    CoreSettingsSheet(state, id, onClose = { state.settingsCoreId = null }, initiallyMore = coreSheetMoreOpen)
                }
            }
        }
    }
}

/** Soft turquoise aurora behind every tab (stronger on non-home tabs where there is no flag). */
@Composable
private fun Aurora(time: Float, strong: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val a = if (strong) 1f else 0.6f
        val x1 = size.width * (0.3f + 0.08f * sin(time * 0.15f))
        drawCircle(
            Brush.radialGradient(listOf(BX.Turquoise.copy(alpha = 0.16f * a), Color.Transparent), Offset(x1, size.height * 0.12f), size.width * 0.9f),
            size.width * 0.9f, Offset(x1, size.height * 0.12f),
        )
        val x2 = size.width * (0.8f + 0.06f * sin(time * 0.11f + 1f))
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFF2B6CB0).copy(alpha = 0.12f * a), Color.Transparent), Offset(x2, size.height * 0.45f), size.width * 0.8f),
            size.width * 0.8f, Offset(x2, size.height * 0.45f),
        )
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    Glass(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(64.dp), RoundedCornerShape(24.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                val sel = t == current
                val tint by animateColorAsState(if (sel) BX.Turquoise else BX.Muted, label = "tab")
                val bg by animateColorAsState(if (sel) BX.Turquoise.copy(alpha = 0.14f) else Color.Transparent, label = "tabbg")
                Box(Modifier.weight(1f).fillMaxHeight().pressable { onSelect(t) }, contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(bg).padding(horizontal = 12.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(t.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                        T(s(t.key), color = tint, size = 10.sp, weight = if (sel) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryPicker(state: AppState, onPick: (String) -> Unit) {
    val fa = state.lang == Lang.FA
    var q by remember { mutableStateOf("") }
    val all = remember(fa) {
        val pop = Countries.popular
        pop + Countries.en.keys.filter { it !in pop && !it.contains('_') }.sortedBy { Countries.name(it, fa) }
    }
    val list = if (q.isBlank()) all else all.filter {
        Countries.name(it, fa).contains(q, true) || Countries.name(it, false).contains(q, true) || it.equals(q, true)
    }
    Glass(
        Modifier.fillMaxWidth().fillMaxHeight(0.72f).navigationBarsPadding(),
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxSize().background(BX.Midnight2.copy(alpha = 0.92f)).padding(top = 10.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(BX.Faint))
            T(s("choose_country"), size = 17.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 22.dp, top = 12.dp, bottom = 10.dp))
            Row(
                Modifier.padding(horizontal = 22.dp).fillMaxWidth().height(44.dp).clip(CircleShape)
                    .background(BX.Glass).border(1.dp, BX.Stroke, CircleShape).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = BX.Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) T(s("search"), color = BX.Faint, size = 14.sp)
                    BasicTextField(
                        q, { q = it }, singleLine = true,
                        textStyle = TextStyle(color = BX.Text, fontSize = 14.sp, fontFamily = Vazirmatn),
                        cursorBrush = SolidColor(BX.Turquoise), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(list, key = { it }) { code ->
                    val sel = code == state.exitCountry
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (sel) BX.Turquoise.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onPick(code) }.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundFlag(code, 28.dp)
                        Spacer(Modifier.width(12.dp))
                        T(Countries.name(code, fa), size = 14.sp, color = if (sel) BX.Turquoise else BX.Text, modifier = Modifier.weight(1f))
                        T(code.uppercase(), color = BX.Faint, size = 11.sp)
                    }
                }
            }
        }
    }
}
