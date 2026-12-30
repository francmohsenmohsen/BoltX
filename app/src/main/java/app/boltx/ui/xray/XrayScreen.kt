package app.boltx.ui.xray

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.CopyAll
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.data.Countries
import app.boltx.data.XrayLinkParser
import app.boltx.data.XrayServer
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.Platform
import app.boltx.ui.components.Glass
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.components.RowShape
import app.boltx.ui.components.SignalBars
import app.boltx.ui.components.pressable
import app.boltx.ui.s
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.Inter
import app.boltx.ui.theme.T
import app.boltx.ui.theme.Vazirmatn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Group filter: null = all, "" = manual, else a subscription name. */
private sealed interface Dialog {
    data object AddSub : Dialog
    data class Edit(val srv: XrayServer) : Dialog
    data class Actions(val srv: XrayServer) : Dialog
    data class ConfirmDeleteGroup(val group: String?) : Dialog
}

@Composable
fun XrayScreen(state: AppState, platform: Platform) {
    val fa = LocalLang.current == Lang.FA
    val clipboard = LocalClipboardManager.current
    var group by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(toast) { if (toast != null) { delay(2200); toast = null } }

    val msgImported = s("imported"); val msgNone = s("nothing_imported"); val msgSubFail = s("sub_failed")
    val msgRemoved = s("removed"); val msgCopied = s("copied"); val msgNoSelected = s("no_selected")
    fun import(text: String) {
        val t = text.trim()
        val n = state.addServers(XrayLinkParser.parseAny(t))
        when {
            n > 0 -> { toast = "$n $msgImported"; group = null }
            t.startsWith("http://", true) || t.startsWith("https://", true) ->
                state.addSubscription("", t) { r -> toast = if (r.startsWith("!")) "$msgSubFail ${r.drop(1)}" else "$r $msgImported" }
            else -> toast = msgNone
        }
    }

    val subs = state.subscriptions.map { it.name }
    val manualCount = state.xrayServers.count { it.subscription == null }
    group.let { g -> if (g != null && g != "" && g !in subs) group = null }
    val shown = state.xrayServers.filter { state.inGroup(it, group) }.let { list ->
        if (query.isBlank()) list else list.filter {
            it.remark.contains(query, true) || it.host.contains(query, true) || it.protocol.contains(query, true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Header: title + search + add + overflow
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            T(s("xray_title"), size = 22.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
            HeaderButton(if (searching) Icons.Rounded.Close else Icons.Rounded.Search, s("search")) { searching = !searching; if (!searching) query = "" }
            Box {
                HeaderButton(Icons.Rounded.Add, s("add"), accent = true) { addMenu = true }
                BxMenu(addMenu, { addMenu = false }) {
                    MenuItem(Icons.Rounded.ContentPaste, s("import_clip")) { addMenu = false; import(clipboard.getText()?.text.orEmpty()) }
                    MenuItem(Icons.Rounded.Link, s("add_sub")) { addMenu = false; dialog = Dialog.AddSub }
                    MenuItem(Icons.Rounded.QrCodeScanner, s("scan_qr")) { addMenu = false; platform.scanQr { import(it) } }
                    MenuItem(Icons.Rounded.Image, s("qr_image")) { addMenu = false; platform.qrFromImage { if (it.isBlank()) toast = msgNone else import(it) } }
                    MenuItem(Icons.Rounded.Description, s("import_file")) { addMenu = false; platform.pickFile { if (it.isBlank()) toast = msgNone else import(it) } }
                }
            }
            Box {
                HeaderButton(Icons.Rounded.MoreVert, s("more")) { moreMenu = true }
                BxMenu(moreMenu, { moreMenu = false }) {
                    MenuItem(Icons.Rounded.Speed, s("delay_test")) { moreMenu = false; state.delayTest(group) }
                    MenuItem(Icons.Rounded.SettingsEthernet, s("tcping")) { moreMenu = false; state.tcping(group) }
                    MenuItem(Icons.Rounded.Sort, s("sort_result")) { moreMenu = false; state.sortByResult(group) }
                    val updatable = if (group == null) subs else listOfNotNull(group?.takeIf { it in subs })
                    if (updatable.isNotEmpty()) {
                        MenuItem(Icons.Rounded.Refresh, if (group == null) s("update_all_subs") else s("update_sub")) {
                            moreMenu = false
                            updatable.forEach { name ->
                                state.updateSubscription(name) { r -> toast = if (r.startsWith("!")) "$name: $msgSubFail ${r.drop(1)}" else "$name: $r $msgImported" }
                            }
                        }
                    }
                    HorizontalDivider(color = BX.Stroke)
                    MenuItem(Icons.Rounded.CopyAll, s("remove_dupes")) { moreMenu = false; toast = "${state.removeDuplicates(group)} $msgRemoved" }
                    MenuItem(Icons.Rounded.FilterAlt, s("remove_invalid")) { moreMenu = false; toast = "${state.removeInvalid(group)} $msgRemoved" }
                    MenuItem(Icons.Rounded.ContentCopy, s("export_clip")) {
                        moreMenu = false; clipboard.setText(AnnotatedString(state.exportGroup(group))); toast = msgCopied
                    }
                    MenuItem(Icons.Rounded.GpsFixed, s("find_selected")) {
                        moreMenu = false
                        val sel = state.selectedServer
                        if (sel == null) toast = msgNoSelected else {
                            if (!state.inGroup(sel, group)) group = null
                            query = ""
                            scope.launch {
                                delay(50)
                                val idx = state.xrayServers.filter { state.inGroup(it, group) }.indexOfFirst { it.id == sel.id }
                                if (idx >= 0) listState.animateScrollToItem(idx)
                            }
                        }
                    }
                    HorizontalDivider(color = BX.Stroke)
                    MenuItem(Icons.Rounded.LayersClear, s("delete_group"), danger = true) { moreMenu = false; dialog = Dialog.ConfirmDeleteGroup(group) }
                }
            }
        }

        AnimatedVisibility(searching, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            SearchField(query) { query = it }
        }

        // Groups as tabs with counts
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("${s("all")} ${state.xrayServers.size}", group == null) { group = null }
            subs.forEach { sub -> Chip("$sub ${state.xrayServers.count { it.subscription == sub }}", group == sub) { group = sub } }
            if (manualCount > 0 || subs.isEmpty()) Chip("${s("manual")} $manualCount", group == "") { group = "" }
        }

        // What the selected subscription's provider reports (profile-title, subscription-userinfo), when it does.
        state.subscriptions.firstOrNull { it.name == group }?.let { sub -> subInfoLine(sub, s("sub_quota"), s("sub_expires")) }?.let { line ->
            T(line, color = BX.Muted, size = 11.sp, maxLines = 2, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
        }

        AnimatedVisibility(toast != null || state.testing || state.updatingSubs, enter = fadeIn(), exit = fadeOut()) {
            T(
                toast ?: if (state.updatingSubs) s("updating") else s("testing"),
                color = BX.TurquoiseSoft, size = 12.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
            )
        }

        Box(Modifier.weight(1f)) {
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(36.dp), contentAlignment = Alignment.Center) {
                    T(if (query.isBlank()) s("empty_xray") else s("no_match"), color = BX.Muted, size = 13.sp, align = TextAlign.Center, maxLines = 4)
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.id }) { srv ->
                        ServerRow(srv, srv.id == state.selectedServerId,
                            onClick = { state.selectServer(srv.id) },
                            onLongClick = { dialog = Dialog.Actions(srv) })
                    }
                }
            }
        }

        StatusBar(state, fa)
    }

    when (val d = dialog) {
        Dialog.AddSub -> AddSubDialog(onDismiss = { dialog = null }) { name, url ->
            dialog = null
            state.addSubscription(name, url) { r -> toast = if (r.startsWith("!")) "$msgSubFail ${r.drop(1)}" else "$r $msgImported" }
            group = name.trim().ifBlank { null }
        }
        is Dialog.Edit -> EditDialog(d.srv, onDismiss = { dialog = null }) { raw, remark ->
            if (state.editServer(d.srv.id, raw, remark)) dialog = null else toast = msgNone
        }
        is Dialog.Actions -> ActionsDialog(d.srv, onDismiss = { dialog = null }, onAction = { a ->
            dialog = null
            when (a) {
                "test" -> state.testOne(d.srv.id)
                "edit" -> dialog = Dialog.Edit(d.srv)
                "share" -> platform.share(d.srv.raw)
                "copy" -> { clipboard.setText(AnnotatedString(d.srv.raw)); toast = msgCopied }
                "delete" -> state.removeServer(d.srv.id)
            }
        })
        is Dialog.ConfirmDeleteGroup -> ConfirmDialog(
            text = if (d.group == null) s("confirm_delete_all") else "${s("confirm_delete_group")} «${d.group.ifBlank { s("manual") }}»",
            onDismiss = { dialog = null },
        ) { state.deleteGroup(d.group); group = null; dialog = null }
        null -> Unit
    }
}

// ---------------------------------------------------------------- pieces

@Composable
private fun HeaderButton(icon: ImageVector, desc: String, accent: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 3.dp).size(40.dp).clip(CircleShape)
            .background(if (accent) BX.Turquoise.copy(alpha = 0.22f) else BX.Glass)
            .border(1.dp, if (accent) BX.Turquoise.copy(alpha = 0.7f) else BX.Stroke, CircleShape)
            .pressable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = BX.TurquoiseSoft, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BxMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismiss,
        containerColor = BX.Midnight2, shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, BX.Stroke),
    ) { content() }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { T(label, size = 14.sp, color = if (danger) BX.Danger else BX.Text) },
        leadingIcon = { Icon(icon, null, tint = if (danger) BX.Danger else BX.TurquoiseSoft, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

@Composable
private fun SearchField(q: String, onChange: (String) -> Unit) {
    Row(
        Modifier.padding(horizontal = 22.dp, vertical = 4.dp).fillMaxWidth().height(44.dp).clip(CircleShape)
            .background(BX.Glass).border(1.dp, BX.Stroke, CircleShape).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = BX.Muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (q.isEmpty()) T(s("search_configs"), color = BX.Faint, size = 14.sp)
            BasicTextField(
                q, onChange, singleLine = true,
                textStyle = TextStyle(color = BX.Text, fontSize = 14.sp, fontFamily = Vazirmatn),
                cursorBrush = SolidColor(BX.Turquoise), modifier = Modifier.fillMaxWidth(),
            )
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
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        T(label, color = if (active) BX.Midnight else BX.Text, size = 13.sp, weight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerRow(srv: XrayServer, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    // Noir «ردیف سرورها»: which parts show and how dense the row is. BoltX always shows everything.
    val noir = app.boltx.ui.theme.Look.isNoir
    val n = app.boltx.ui.theme.Look.n
    val showFlag = !noir || n.rowFlag
    val showSignal = !noir || n.rowSignal
    val showPing = !noir || n.rowPing
    val showProto = !noir || n.rowProtocol
    val vPad = if (!noir) 10.dp else when (n.density) {
        app.boltx.data.RowDensity.Compact -> 5.dp
        app.boltx.data.RowDensity.Normal -> 10.dp
        app.boltx.data.RowDensity.Open -> 16.dp
    }
    Glass(Modifier.fillMaxWidth().clip(RowShape).combinedClickable(onClick = onClick, onLongClick = onLongClick), RowShape, glow = selected) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = vPad), verticalAlignment = Alignment.CenterVertically) {
            if (showFlag) {
                RoundFlag(srv.countryCode, if (noir && n.density == app.boltx.data.RowDensity.Compact) 26.dp else 34.dp)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                T(srv.remark, size = 14.sp, weight = FontWeight.Medium)
                if (showProto) {
                    Spacer(Modifier.height(1.dp))
                    T(
                        listOf(srv.protocol, srv.network, srv.security).filter { it.isNotBlank() && it != "none" }.joinToString(" · "),
                        color = BX.Muted, size = 11.sp,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            val delay = srv.pingMs
            val tcp = srv.tcpMs
            when {
                delay != null && delay >= 0 -> {
                    if (showSignal) SignalBars(delay)
                    if (showSignal && showPing) Spacer(Modifier.width(6.dp))
                    if (showPing) T("${delay}ms", color = BX.Turquoise, size = 13.sp, weight = FontWeight.Medium)
                }
                !showPing -> {}
                delay == -2 -> T("—", color = BX.Faint, size = 13.sp)
                tcp != null && tcp >= 0 -> T("tcp ${tcp}ms", color = BX.TurquoiseSoft, size = 12.sp)
                delay != null || tcp != null -> T(s("timeout"), color = BX.Danger.copy(alpha = 0.8f), size = 12.sp)
                else -> T("—", color = BX.Faint, size = 13.sp)
            }
        }
    }
}

/** Bottom status: connected time, exit IP and country (like v2rayNG's status bar, BoltX style). */
@Composable
private fun StatusBar(state: AppState, fa: Boolean) {
    val connected = state.conn == ConnState.Connected
    Glass(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).heightIn(min = 44.dp), RoundedCornerShape(16.dp), glow = connected) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(when (state.conn) {
                ConnState.Connected -> BX.Turquoise; ConnState.Connecting -> BX.TurquoiseSoft.copy(alpha = 0.6f); else -> BX.Faint
            }))
            Spacer(Modifier.width(10.dp))
            when (state.conn) {
                ConnState.Connected -> {
                    val ms = state.connectMs
                    T(
                        s("connected") + (ms?.let { " · ${s("in_ms").replace("%d", it.toString())}" } ?: ""),
                        size = 12.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f),
                    )
                    state.liveCountry?.let { RoundFlag(it, 18.dp); Spacer(Modifier.width(6.dp)) }
                    T("\u200E" + (state.exitIp ?: "…") + (state.liveCountry?.let { " · " + Countries.name(it, fa) } ?: ""), color = BX.Muted, size = 12.sp)
                }
                ConnState.Connecting -> T(s("connecting") + (state.connectDetail?.let { " · \u200E$it" } ?: ""), color = BX.Muted, size = 12.sp, modifier = Modifier.weight(1f))
                ConnState.Idle -> T(s("disconnected"), color = BX.Muted, size = 12.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

// ---------------------------------------------------------------- dialogs

@Composable
private fun BxDialog(title: String, onDismiss: () -> Unit, confirm: String, onConfirm: () -> Unit, danger: Boolean = false, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BX.Midnight2,
        shape = RoundedCornerShape(24.dp),
        title = { T(title, size = 17.sp, weight = FontWeight.Bold) },
        text = { content() },
        confirmButton = { TextButton(onClick = onConfirm) { T(confirm, color = if (danger) BX.Danger else BX.Turquoise, size = 14.sp, weight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { T(s("cancel"), color = BX.Muted, size = 14.sp) } },
    )
}

@Composable
private fun Field(label: String, v: String, placeholder: String, ltr: Boolean, minLines: Int = 1, onChange: (String) -> Unit) {
    Column {
        T(label, color = BX.Muted, size = 12.sp)
        Spacer(Modifier.height(6.dp))
        val dir = if (ltr) LayoutDirection.Ltr else LocalLayoutDirection.current
        CompositionLocalProvider(LocalLayoutDirection provides dir) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.2f)).border(1.dp, BX.Stroke, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
            ) {
                if (v.isEmpty()) T(placeholder, color = BX.Faint, size = 13.sp)
                BasicTextField(
                    v, onChange, singleLine = minLines == 1, minLines = minLines, maxLines = if (minLines == 1) 1 else 6,
                    textStyle = TextStyle(color = BX.Text, fontSize = 13.sp, fontFamily = if (ltr) Inter else Vazirmatn),
                    cursorBrush = SolidColor(BX.Turquoise), modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun AddSubDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    BxDialog(s("add_sub"), onDismiss, s("add"), onConfirm = { if (url.isNotBlank()) onAdd(name, url) }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(s("sub_name"), name, s("sub_name_hint"), ltr = false) { name = it }
            Field(s("sub_url"), url, "https://…", ltr = true) { url = it.trim() }
        }
    }
}

@Composable
private fun EditDialog(srv: XrayServer, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var remark by remember { mutableStateOf(srv.remark) }
    var raw by remember { mutableStateOf(srv.raw) }
    BxDialog(s("edit_config"), onDismiss, s("save"), onConfirm = { onSave(raw, remark) }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(s("remark"), remark, "", ltr = false) { remark = it }
            Field(s("link"), raw, "vless://…", ltr = true, minLines = 4) { raw = it }
        }
    }
}

@Composable
private fun ActionsDialog(srv: XrayServer, onDismiss: () -> Unit, onAction: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BX.Midnight2,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundFlag(srv.countryCode, 28.dp); Spacer(Modifier.width(10.dp))
                T(srv.remark, size = 16.sp, weight = FontWeight.Bold)
            }
        },
        text = {
            Column {
                ActionRow(Icons.Rounded.NetworkCheck, s("delay_test")) { onAction("test") }
                ActionRow(Icons.Rounded.Edit, s("edit")) { onAction("edit") }
                ActionRow(Icons.Rounded.IosShare, s("share")) { onAction("share") }
                ActionRow(Icons.Rounded.ContentCopy, s("copy_link")) { onAction("copy") }
                ActionRow(Icons.Rounded.Delete, s("delete"), danger = true) { onAction("delete") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { T(s("close"), color = BX.Muted, size = 14.sp) } },
    )
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger) BX.Danger else BX.TurquoiseSoft, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        T(label, size = 14.sp, color = if (danger) BX.Danger else BX.Text)
    }
}

@Composable
private fun ConfirmDialog(text: String, onDismiss: () -> Unit, onYes: () -> Unit) {
    BxDialog(s("delete"), onDismiss, s("delete"), onConfirm = onYes, danger = true) {
        T(text, color = BX.Muted, size = 13.sp, maxLines = 4)
    }
}

private fun gb(b: Long) = String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0)

/** "title · 6.40 / 27.99 GB · expires 2027-03-01", or null when the provider sent none of it. */
internal fun subInfoLine(sub: app.boltx.data.Subscription, quota: String, expires: String): String? {
    val parts = mutableListOf<String>()
    if (sub.title.isNotBlank()) parts += sub.title
    when {
        sub.used >= 0 && sub.total > 0 -> parts += "$quota ${gb(sub.used)} / ${gb(sub.total)}"
        sub.used >= 0 -> parts += "$quota ${gb(sub.used)}"
    }
    // Expiry in seconds; values past 2100 mean "no expiry" in practice.
    if (sub.expire in 1..4_102_444_800L) parts += "$expires " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(sub.expire * 1000))
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
