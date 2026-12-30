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
import app.boltx.ui.settings.LogsSheet
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.Look
import app.boltx.ui.theme.pageTransition
import app.boltx.ui.noir.NoirHomeScreen
import app.boltx.ui.noir.NoirStars
import androidx.compose.ui.draw.shadow
import app.boltx.ui.theme.T
import app.boltx.ui.theme.Vazirmatn
import app.boltx.ui.xray.XrayScreen
import kotlin.math.sin
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.LaunchedEffect

enum class Tab(val key: String, val icon: ImageVector) {
    Home("tab_home", Icons.Rounded.Home),
    Protocols("tab_protocols", Icons.Rounded.Hub),
    Xray("tab_xray", Icons.Rounded.Dns),
    Settings("tab_settings", Icons.Rounded.Settings),
}

/** Things only the Activity can do (camera, pickers, share sheet). A no-op version is used in screenshot tests. */
interface Platform {
    fun scanQr(onText: (String) -> Unit) {}
    fun qrFromImage(onText: (String) -> Unit) {}
    fun pickFile(onText: (String) -> Unit) {}
    fun share(text: String) {}
    fun openVpnSystemSettings() {}
    fun xrayLog(): String = ""
    fun clearXrayLog() {}
}

object NoPlatform : Platform

@Composable
fun BoltXApp(
    state: AppState,
    platform: Platform = NoPlatform,
    startTab: Tab = Tab.Home,
    settingsAdvancedOpen: Boolean = false,
    coreSheetMoreOpen: Boolean = false,
    logsOpen: Boolean = false,
    appearanceOpen: Boolean = false,
) {
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var logs by remember { mutableStateOf(logsOpen) }
    val dir = if (state.lang == Lang.FA) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLang provides state.lang, LocalLayoutDirection provides dir) {
        val time by rememberClock()
        val noir = Look.isNoirFamily
        val design = Look.a.design
        // Noir «رنگین‌کمان/پویا»: the exit flag's colour while connected, otherwise a hue that turns every few seconds.
        if (design == app.boltx.data.Design.Noir && Look.n.accent == app.boltx.data.NoirAccent.Rainbow) {
            val flag = app.boltx.ui.noir.flagPalette(if (state.conn == ConnState.Connected) state.shownCountry else null, BX.Text, BX.Midnight)
            val hueStep = (time / 3f).toInt()
            LaunchedEffect(flag, hueStep) {
                Look.dynamicAccent = flag?.maxByOrNull { c -> val mx = maxOf(c.red, c.green, c.blue); val mn = minOf(c.red, c.green, c.blue); if (mx <= 0f) 0f else (mx - mn) / mx }
                    ?: Color.hsv((hueStep * 47f) % 360f, 0.75f, 0.95f)
            }
        }
        var dockShown by remember { mutableStateOf(true) }
        val hideOnScroll = design == app.boltx.data.Design.Noir && Look.n.hideDockOnScroll
        LaunchedEffect(hideOnScroll, tab) { dockShown = true }
        val scrollWatch = remember {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                    if (available.y < -6f) dockShown = false else if (available.y > 6f) dockShown = true
                    return androidx.compose.ui.geometry.Offset.Zero
                }
            }
        }
        Box(Modifier.fillMaxSize().background(BX.Midnight)) {
            if (noir) {
                // «ستاره‌ها» belong to the tunnel and globe views only.
                if (design == app.boltx.data.Design.Noir && Look.n.stars && Look.n.hero in setOf(app.boltx.data.NoirHero.Tunnel, app.boltx.data.NoirHero.Globe)) NoirStars(time)
            } else {
                Aurora(time, strong = tab != Tab.Home)
            }
            AnimatedVisibility(!noir && Look.dark && (tab == Tab.Xray || tab == Tab.Settings), enter = fadeIn(tween(600)), exit = fadeOut(tween(400))) {
                LivingBackdrop()
            }
            AnimatedVisibility(!noir && tab == Tab.Home, enter = fadeIn(tween(500)), exit = fadeOut(tween(400))) {
                FlagBackground(
                    code = state.shownCountry,
                    connected = state.conn == ConnState.Connected,
                    enabled = state.flagBackground,
                    time = time,
                )
            }

            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                AnimatedContent(
                    targetState = tab,
                    modifier = Modifier.weight(1f).then(if (hideOnScroll) Modifier.nestedScroll(scrollWatch) else Modifier),
                    transitionSpec = { pageTransition(Look.a.pageAnim, targetState.ordinal > initialState.ordinal, dir == LayoutDirection.Rtl) },
                    label = "tabs",
                ) { t ->
                    when (t) {
                        Tab.Home -> when (design) {
                            app.boltx.data.Design.Noir -> NoirHomeScreen(state, time, onOpenProtocols = { tab = Tab.Protocols }, onOpenXray = { tab = Tab.Xray })
                            app.boltx.data.Design.Pixel -> app.boltx.ui.designs.PixelHome(state, time) { tab = Tab.Protocols }
                            app.boltx.data.Design.Ascii -> app.boltx.ui.designs.AsciiHome(state, time) { tab = Tab.Protocols }
                            app.boltx.data.Design.Xp -> app.boltx.ui.designs.XpHome(state, time) { tab = Tab.Protocols }
                            app.boltx.data.Design.BoltX -> HomeScreen(state, onOpenProtocols = { tab = Tab.Protocols }, onOpenXray = { tab = Tab.Xray })
                        }
                        Tab.Protocols -> ProtocolsScreen(state) { id ->
                            state.selectCore(id)
                            tab = Tab.Home
                            if (state.conn == ConnState.Idle) state.toggleConnection()
                        }
                        Tab.Xray -> XrayScreen(state, platform)
                        Tab.Settings -> SettingsScreen(state, platform, onOpenLogs = { logs = true }, initiallyAdvanced = settingsAdvancedOpen, initiallyAppearance = appearanceOpen)
                    }
                }
                if (design == app.boltx.data.Design.Noir && Look.n.statusIndicator) StatusIndicator(state)
                if (noir) {
                    AnimatedVisibility(!hideOnScroll || dockShown, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                        NoirDock(tab) { tab = it }
                    }
                } else BottomBar(tab) { tab = it }
            }

            BackHandler(enabled = logs) { logs = false }
            AnimatedVisibility(logs, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                        .clickable(remember { MutableInteractionSource() }, null) { logs = false },
                )
            }
            AnimatedVisibility(
                logs,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { it },
                exit = slideOutVertically { it },
            ) {
                LogsSheet(platform) { logs = false }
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

            // BoltX's own Foxx screens (sign-in, accounts, server, WARP, settings), over everything.
            val closeFoxx = { state.foxx.open = false; state.foxx.backend?.closed(); Unit }
            BackHandler(enabled = state.foxx.open) { closeFoxx() }
            AnimatedVisibility(state.foxx.open, enter = fadeIn(), exit = fadeOut()) {
                app.boltx.ui.foxx.FoxxScreen(state.foxx, onClose = closeFoxx)
            }

            // Lantern: the chosen country did not connect and «از من بپرس» is set — ask, never switch by itself.
            state.lanternPrompt?.let { cc ->
                LanternCountryPrompt(state, cc)
            }
        }
    }
}

@Composable
private fun LanternCountryPrompt(state: AppState, cc: String) {
    val fa = state.lang == Lang.FA
    val name = app.boltx.data.Countries.name(cc, fa)
    val bold = androidx.compose.ui.text.font.FontWeight.Bold
    // Drawn in the app's own tree (not a separate dialog window) so it also shows in screenshot tests.
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .clickable(remember { MutableInteractionSource() }, null) { state.lanternPrompt = null },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(24.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(BX.Midnight2)
                .clickable(remember { MutableInteractionSource() }, null) {}.padding(20.dp),
        ) {
            T(if (fa) "کشور انتخابی وصل نشد" else "The chosen country did not connect", size = 17.sp, weight = bold)
            Spacer(Modifier.height(8.dp))
            T(if (fa) "لنترن نتوانست با سرورهای $name وصل شود. کشور و هسته خودبه‌خود عوض نمی‌شوند؛ انتخاب با شماست."
              else "Lantern could not connect through $name. BoltX does not switch the country or the core by itself; it's your choice.",
              color = BX.Muted, size = 13.sp, maxLines = 5)
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(BX.Turquoise).clickable {
                    state.lanternPrompt = null
                    state.lanternOnce = mapOf("country" to "")
                    if (state.conn == ConnState.Idle) state.toggleConnection()
                },
                contentAlignment = Alignment.Center,
            ) { T(if (fa) "این بار کشور خودکار" else "Auto country this time", color = BX.OnAccent, size = 14.sp, weight = bold) }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(21.dp)).background(BX.GlassStrong).clickable {
                    state.lanternPrompt = null
                    if (state.conn == ConnState.Idle) state.toggleConnection()
                }, contentAlignment = Alignment.Center) { T(if (fa) "دوباره $name" else "Retry $name", size = 13.sp) }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(21.dp)).background(BX.GlassStrong).clickable { state.lanternPrompt = null },
                    contentAlignment = Alignment.Center) { T(if (fa) "بستن" else "Close", color = BX.Muted, size = 13.sp) }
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

/** Noir «نشانگر وضعیت»: the connection's state (and core) in a small pill above the dock. */
@Composable
private fun StatusIndicator(state: AppState) {
    val fa = state.lang == Lang.FA
    val (txt, col) = when (state.conn) {
        ConnState.Connected -> (if (fa) "متصل" else "Connected") to BX.Turquoise
        ConnState.Connecting -> (if (fa) "در حال اتصال" else "Connecting") to BX.Muted
        ConnState.Idle -> (if (fa) "قطع" else "Disconnected") to BX.Faint
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(CircleShape).background(BX.Midnight2).border(1.dp, BX.Stroke, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(col))
            Spacer(Modifier.width(8.dp))
            val core = if (state.conn == ConnState.Connected) app.boltx.ui.home.connectedTitle(state, fa) else null
            T(listOfNotNull(txt, core).joinToString(" · "), size = 12.sp, weight = FontWeight.Medium, maxLines = 1)
        }
    }
}

/** Noir pill dock: icons only, the current tab in a solid pill. «داک»: frosted (translucent) fill and its strength. */
@Composable
private fun NoirDock(current: Tab, onSelect: (Tab) -> Unit) {
    val n = Look.n
    val noirOnly = Look.isNoir
    val fillAlpha = if (noirOnly && n.dockGlass) 1f - 0.8f * (n.dockBlur / 100f) else 1f
    // 8-bit and ASCII: square dock; XP: a taskbar-like rounded bar; Noir: its pill.
    val dockShape = when (Look.a.design) {
        app.boltx.data.Design.Pixel, app.boltx.data.Design.Ascii -> RoundedCornerShape(0.dp)
        app.boltx.data.Design.Xp -> RoundedCornerShape(8.dp)
        else -> CircleShape
    }
    val glow = noirOnly && n.glow
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(66.dp)
            .shadow(if (glow) 18.dp else if (noirOnly && n.dockGlass) 0.dp else 10.dp, dockShape, clip = false,
                ambientColor = if (glow) BX.Turquoise else Color.Black, spotColor = if (glow) BX.Turquoise else Color.Black)
            .clip(dockShape)
            .background(BX.Midnight2.copy(alpha = fillAlpha))
            .border(1.dp, if (noirOnly && n.dockGlass) BX.Text.copy(alpha = 0.10f + 0.12f * n.dockBlur / 100f) else BX.Stroke, dockShape)
            .padding(6.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                val sel = t == current
                val bg by animateColorAsState(if (sel) BX.Turquoise else Color.Transparent, tween(Look.ms(220)), label = "dockbg")
                val tint by animateColorAsState(if (sel) BX.OnAccent else BX.Muted, tween(Look.ms(220)), label = "docktint")
                Box(
                    Modifier.weight(if (sel) 1.4f else 1f).fillMaxHeight().clip(dockShape).background(bg).pressable { onSelect(t) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(t.icon, s(t.key), tint = tint, modifier = Modifier.size(24.dp))
                }
            }
        }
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

