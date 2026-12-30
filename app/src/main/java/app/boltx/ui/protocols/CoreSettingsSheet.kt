package app.boltx.ui.protocols

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.boltx.data.AppState
import app.boltx.data.Cores
import app.boltx.data.CoreSettingsSchema
import app.boltx.data.Field
import app.boltx.data.FieldKind
import app.boltx.data.Opt
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.components.BxSwitch
import app.boltx.ui.components.CoreLogo
import app.boltx.ui.components.CoreLogos
import app.boltx.ui.components.Glass
import app.boltx.ui.components.pressable
import app.boltx.ui.s
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.Inter
import app.boltx.ui.theme.T
import kotlin.math.roundToInt

/** Small round gear used on carousel cards and list rows. */
@Composable
fun GearButton(size: Dp = 30.dp, tint: Color = BX.TurquoiseSoft, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.22f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .pressable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Settings, s("core_settings"), tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
fun CoreSettingsSheet(state: AppState, coreId: String, onClose: () -> Unit, initiallyMore: Boolean = false) {
    val fa = LocalLang.current == Lang.FA
    val core = Cores.byId(coreId)
    val accent = CoreLogos.spec(core.id).accent
    val all = remember(coreId) { CoreSettingsSchema.fields(coreId) }
    val sections = remember(coreId) { CoreSettingsSchema.sections(coreId) }
    val value: (Field) -> String = { state.coreValue(coreId, it) }
    val visible = CoreSettingsSchema.visible(all, value)
    val basic = visible.filter { it.section == null }
    val onAction: (Field) -> Unit = { f -> state.onCoreAction?.invoke(coreId, f.key) }
    val optionsOf: (Field) -> List<Opt> = { f -> state.dynamicOptions["$coreId/${f.key}"] ?: f.options }
    val infoOf: (Field) -> String? = { f -> state.coreInfo["$coreId/${f.key}"] }
    // Lets a core load what its sheet lists on first open (Geph: free sign-up + exit list).
    androidx.compose.runtime.LaunchedEffect(coreId) { state.onCoreAction?.invoke(coreId, "_open") }

    Glass(
        Modifier.fillMaxWidth().heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.86f).navigationBarsPadding(),
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxWidth().background(BX.Midnight2).padding(top = 10.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(BX.Faint))

            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoreLogo(core, 40.dp, selected = true, ring = accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T(if (fa) core.nameFa else core.nameEn, size = 18.sp, weight = FontWeight.Bold)
                    T(s("core_settings"), color = BX.Muted, size = 12.sp)
                }
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(BX.Glass).border(1.dp, BX.Stroke, CircleShape).pressable(onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, s("close"), tint = BX.Muted, modifier = Modifier.size(18.dp))
                }
            }

            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (all.isEmpty()) {
                    T(s("no_settings"), color = BX.Muted, size = 13.sp, modifier = Modifier.padding(8.dp), maxLines = 3)
                }
                if (basic.isNotEmpty()) {
                    Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(vertical = 2.dp)) {
                            basic.forEachIndexed { i, f ->
                                if (i > 0) Divider()
                                FieldView(f, value(f), fa, optionsOf(f), infoOf(f), { onAction(f) }) { state.setCoreValue(coreId, f, it) }
                            }
                        }
                    }
                }
                sections.forEach { sec ->
                    val inSec = visible.filter { it.section == sec.key }
                    if (inSec.isNotEmpty()) {
                        var open by remember(coreId, sec.key) { mutableStateOf(initiallyMore) }
                        Glass(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
                            Column {
                                val rot by animateFloatAsState(if (open) 180f else 0f, label = "sec")
                                Row(
                                    Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        T(sec.label.get(fa), size = 14.sp, weight = FontWeight.Medium)
                                        sec.hint?.let { T(it.get(fa), color = BX.Faint, size = 11.sp) }
                                    }
                                    T("${inSec.size}", color = BX.Faint, size = 12.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Rounded.ExpandMore, null, tint = BX.Muted, modifier = Modifier.rotate(rot))
                                }
                                AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                                    Column {
                                        inSec.forEach { f ->
                                            Divider()
                                            FieldView(f, value(f), fa, optionsOf(f), infoOf(f), { onAction(f) }) { state.setCoreValue(coreId, f, it) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            // Reset to defaults
            val custom = state.isCoreCustomized(coreId)
            Row(
                Modifier
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(BX.Glass)
                    .border(1.dp, if (custom) BX.Turquoise.copy(alpha = 0.6f) else BX.Stroke, CircleShape)
                    .pressable { state.resetCore(coreId) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Restore, null, tint = if (custom) BX.TurquoiseSoft else BX.Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                T(s("reset_defaults"), color = if (custom) BX.Text else BX.Muted, size = 14.sp, weight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
}

@Composable
private fun FieldView(
    f: Field, v: String, fa: Boolean, options: List<Opt>, info: String?, onAction: () -> Unit, onChange: (String) -> Unit,
) {
    if (f.kind == FieldKind.Info) {
        val text = info ?: "…"
        if (text.length > 22) {
            // A sentence (e.g. Lantern's «حجم رایگان»): under the label, wrapped.
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
                T(f.label.get(fa), size = 14.sp, weight = FontWeight.Medium)
                T(text, color = BX.TurquoiseSoft, size = 13.sp, maxLines = 4)
            }
        } else Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            T(f.label.get(fa), size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            T(text, color = BX.TurquoiseSoft, size = 13.sp)
        }
        return
    }
    if (f.kind == FieldKind.Note) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp))
                .background(BX.Turquoise.copy(alpha = 0.08f)).padding(12.dp),
        ) {
            T(f.label.get(fa), size = 13.sp, weight = FontWeight.Bold)
            f.hint?.let { T(it.get(fa), color = BX.Muted, size = 12.sp, maxLines = 12) }
        }
        return
    }
    if (f.kind == FieldKind.Action) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onAction).padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            T(f.label.get(fa), color = BX.TurquoiseSoft, size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (info != null) T(info, color = BX.Faint, size = 12.sp)
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (f.kind == FieldKind.Toggle) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(f.label.get(fa), size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 2)
                BxSwitch(v == "true") { onChange(it.toString()) }
            }
        } else {
            T(f.label.get(fa), size = 14.sp, weight = FontWeight.Medium, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            when (f.kind) {
                FieldKind.Choice -> if (f.vertical) CheckList(options.map { it.value to it.label.get(fa) }, v, onChange)
                    else Chips(options.map { it.value to it.label.get(fa) }, v, onChange)
                FieldKind.Text -> TextPill(v, f.placeholder, f.unit, numeric = false, onChange = onChange)
                FieldKind.Number -> TextPill(v, f.placeholder, f.unit, numeric = true) { onChange(it.filter(Char::isDigit).take(5)) }
                FieldKind.List -> EditableList(v.split('\n').filter { it.isNotBlank() }, f.placeholder) { onChange(it.joinToString("\n")) }
                FieldKind.Order -> OrderList(orderOf(v), fa) { onChange(it.joinToString("\n")) }
                FieldKind.Toggle, FieldKind.Action, FieldKind.Info, FieldKind.Note -> Unit
            }
        }
        f.hint?.let {
            Spacer(Modifier.height(5.dp))
            T(it.get(fa), color = BX.Muted, size = 11.sp, maxLines = 3)
        }
    }
}

/** Auto's order shows only cores with a real engine (missing ones appended). */
private fun orderOf(v: String): List<String> {
    val real = Cores.all.filter { it.attached && it.id != "auto" }.map { it.id }
    val saved = v.split('\n').filter { it.isNotBlank() && it in real }
    return saved + real.filter { it !in saved }
}

@Composable
private fun Chip(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (selected) BX.Turquoise.copy(alpha = 0.18f) else BX.Glass)
            .border(1.dp, if (selected) BX.Turquoise.copy(alpha = 0.9f) else BX.Stroke, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** One row per option, the selected one checked (a saved value no longer listed still shows, checked). */
@Composable
private fun CheckList(options: List<Pair<String, String>>, v: String, onChange: (String) -> Unit) {
    val rows = if (options.any { it.first == v }) options else options + (v to v)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.12f))) {
        rows.forEach { (value, label) ->
            val sel = value == v
            Row(
                Modifier.fillMaxWidth().clickable { onChange(value) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T(label, color = if (sel) BX.TurquoiseSoft else BX.Text, size = 13.sp, weight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.weight(1f), maxLines = 1)
                T(if (sel) "✓" else "", color = BX.Turquoise, size = 15.sp, weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Chips(options: List<Pair<String, String>>, v: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, label) ->
            val sel = value == v
            Chip(sel, { onChange(value) }) {
                T(label, color = if (sel) BX.TurquoiseSoft else BX.Text, size = 12.sp, weight = if (sel) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** Single-line field. Always left-to-right: hosts, IPs, URLs and numbers read LTR even in Persian. */
@Composable
private fun TextPill(
    v: String,
    placeholder: String,
    unit: String?,
    numeric: Boolean,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.18f))
                .border(1.dp, BX.Stroke, RoundedCornerShape(14.dp))
                .padding(start = 12.dp, end = if (trailing != null) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (v.isEmpty()) T(placeholder, color = BX.Faint, size = 13.sp)
                BasicTextField(
                    v, onChange, singleLine = true,
                    textStyle = TextStyle(color = BX.Text, fontSize = 13.sp, fontFamily = Inter, textAlign = TextAlign.Left),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Uri,
                        imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
                    cursorBrush = SolidColor(BX.Turquoise),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (unit != null) {
                Spacer(Modifier.width(6.dp))
                T(unit, color = BX.Faint, size = 12.sp)
            }
            trailing?.invoke()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditableList(items: List<String>, placeholder: String, onChange: (List<String>) -> Unit) {
    var draft by remember { mutableStateOf("") }
    val add = {
        val t = draft.trim()
        if (t.isNotEmpty() && t !in items) onChange(items + t)
        draft = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.isNotEmpty()) {
            run {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items.forEachIndexed { i, item ->
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(if (i == 0) BX.Turquoise.copy(alpha = 0.16f) else BX.Glass)
                                .border(1.dp, if (i == 0) BX.Turquoise.copy(alpha = 0.8f) else BX.Stroke, CircleShape)
                                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            T(item, color = if (i == 0) BX.TurquoiseSoft else BX.Text, size = 12.sp, modifier = Modifier.padding(end = 4.dp))
                            Box(
                                Modifier.size(20.dp).clip(CircleShape).clickable { onChange(items - item) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, null, tint = BX.Muted, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }
        }
        TextPill(
            draft, placeholder, null, numeric = false,
            onDone = add,
            trailing = {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(BX.Turquoise.copy(alpha = if (draft.isBlank()) 0.10f else 0.25f)).clickable { add() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Add, s("add"), tint = BX.TurquoiseSoft, modifier = Modifier.size(18.dp))
                }
            },
        ) { draft = it }
    }
}

/** Core order for Auto mode: long-press a row and drag it to a new place. */
@Composable
private fun OrderList(items: List<String>, fa: Boolean, onChange: (List<String>) -> Unit) {
    val rowH = 44.dp
    val gap = 6.dp
    val stepPx = with(LocalDensity.current) { (rowH + gap).toPx() }
    var list by remember(items) { mutableStateOf(items) }
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragOff by remember { mutableFloatStateOf(0f) }

    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        list.forEachIndexed { i, id ->
            key(id) {
                val core = Cores.byId(id)
                val dragging = id == dragId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(rowH)
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (dragging) dragOff else 0f
                            val sc = if (dragging) 1.03f else 1f
                            scaleX = sc; scaleY = sc
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (dragging) BX.Turquoise.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.16f))
                        .border(1.dp, if (dragging) BX.Turquoise else BX.Stroke, RoundedCornerShape(14.dp))
                        .pointerInput(id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragId = id; dragOff = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOff += amount.y
                                    val cur = list.indexOf(id)
                                    val target = (cur + (dragOff / stepPx).roundToInt()).coerceIn(0, list.lastIndex)
                                    if (target != cur) {
                                        val m = list.toMutableList()
                                        m.add(target, m.removeAt(cur))
                                        list = m
                                        dragOff -= (target - cur) * stepPx
                                    }
                                },
                                onDragEnd = { dragId = null; dragOff = 0f; onChange(list) },
                                onDragCancel = { dragId = null; dragOff = 0f; onChange(list) },
                            )
                        }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T("${i + 1}", color = BX.Turquoise, size = 13.sp, weight = FontWeight.Bold, modifier = Modifier.width(22.dp), align = TextAlign.Center)
                    CoreLogo(core, 26.dp)
                    Spacer(Modifier.width(10.dp))
                    T(if (fa) core.nameFa else core.nameEn, size = 13.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.DragIndicator, null, tint = BX.Muted, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
