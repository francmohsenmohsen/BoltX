package app.boltx.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.AppState
import app.boltx.data.Appearance
import app.boltx.data.ConnState
import app.boltx.data.ConnectStyle
import app.boltx.data.Design
import app.boltx.data.Digits
import app.boltx.data.ExitBoard
import app.boltx.data.HomeBlock
import app.boltx.data.NoirFont
import app.boltx.data.NoirHero
import app.boltx.data.PageAnim
import app.boltx.data.RowDensity
import app.boltx.data.ThemeMode
import app.boltx.data.moved
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.components.BxSwitch
import app.boltx.ui.components.Glass
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.components.SignalBars
import app.boltx.ui.components.pressable
import app.boltx.ui.noir.FlipBoard
import app.boltx.ui.noir.Hero
import app.boltx.ui.noir.HeroTint
import app.boltx.ui.noir.flagPalette
import app.boltx.ui.noir.RollingText
import app.boltx.ui.theme.Archivo
import app.boltx.ui.theme.ArchivoWide
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.Look
import app.boltx.ui.theme.Palettes
import app.boltx.ui.theme.T
import app.boltx.ui.theme.Vazirmatn
import app.boltx.ui.theme.pageTransition
import app.boltx.ui.tr
import kotlin.math.roundToInt

/** Settings › «رابط کاربری»: global look + the active design's own settings. Everything persists and applies live. */
@Composable
fun AppearanceScreen(state: AppState, onBack: () -> Unit) {
    val a = Look.a
    Column(
        Modifier.fillMaxSize().testTag("appearanceScroll").verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.padding(top = 12.dp).size(42.dp).clip(CircleShape).background(BX.GlassStrong).pressable(onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("بازگشت", "Back"), tint = BX.Text, modifier = Modifier.size(20.dp)) }
        T(tr("رابط کاربری", "Interface"), size = 30.sp, weight = FontWeight.Bold)
        T(tr("تم، زبان، چیدمان فهرست", "Theme, language, list layout"), color = BX.Muted, size = 14.sp)

        Label(tr("طراحی اپ", "App design"))
        DesignGallery(a.design)

        Card {
            Title(tr("سیاه یا سفید", "Dark or light"))
            Seg(listOf(tr("سیاه", "Dark") to ThemeMode.Dark, tr("سفید", "Light") to ThemeMode.Light, tr("سیستم", "System") to ThemeMode.System), a.theme) { m ->
                Look.update { it.copy(theme = m) }
            }
            Divider()
            Title(tr("زبان", "Language"))
            Seg(listOf("فارسی" to Lang.FA, "English" to Lang.EN), state.lang) { state.setLanguage(it) }
        }

        ScaleCard(a.scale)

        Card {
            ToggleRow(tr("کاهش حرکت", "Reduce motion"), tr("انیمیشن‌های پس‌زمینه و جابه‌جایی صفحه‌ها را آرام می‌کند", "Calms background animation and page changes"), a.reduceMotion) { v ->
                Look.update { it.copy(reduceMotion = v) }
            }
        }

        PageAnimCard(a.pageAnim, a.animSpeed)

        when (a.design) {
            Design.BoltX -> BoltXSettings(state)
            Design.Noir -> NoirSettings()
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun Label(text: String, num: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(text, color = BX.Muted, size = 12.sp)
        Spacer(Modifier.weight(1f))
        if (num != null) T(num, color = BX.Faint, size = 12.sp)
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun Title(text: String, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(text, size = 17.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing?.invoke(this)
    }
}

@Composable
private fun Caption(text: String) = T(text, color = BX.Muted, size = 12.sp, maxLines = 4)

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(BX.Stroke))

@Composable
private fun ToggleRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, size = 16.sp, weight = FontWeight.Bold)
            if (sub != null) T(sub, color = BX.Muted, size = 12.sp, maxLines = 3)
        }
        Spacer(Modifier.width(12.dp))
        BxSwitch(checked, onChange)
    }
}

@Composable
private fun <V> Seg(options: List<Pair<String, V>>, selected: V, onSelect: (V) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(BX.GlassStrong).padding(4.dp)) {
        options.forEach { (label, v) ->
            val sel = v == selected
            Box(
                Modifier.weight(1f).height(40.dp).clip(CircleShape).background(if (sel) BX.Turquoise else Color.Transparent).pressable { onSelect(v) },
                contentAlignment = Alignment.Center,
            ) { T(label, color = if (sel) BX.OnAccent else BX.Text, size = 14.sp, weight = if (sel) FontWeight.Bold else FontWeight.Normal) }
        }
    }
}

/** A row of tappable preview tiles with a caption under each; the selected tile is outlined. */
@Composable
private fun <V> Tiles(options: List<Pair<String, V>>, selected: V, onSelect: (V) -> Unit, preview: @Composable (V, Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { (label, v) ->
            val sel = v == selected
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1.15f).clip(RoundedCornerShape(16.dp)).background(BX.Midnight)
                        .border(if (sel) 2.dp else 1.dp, if (sel) BX.Text else BX.Stroke, RoundedCornerShape(16.dp))
                        .pressable { onSelect(v) },
                    contentAlignment = Alignment.Center,
                ) { preview(v, sel) }
                Spacer(Modifier.height(6.dp))
                T(label, size = 13.sp, weight = if (sel) FontWeight.Bold else FontWeight.Normal, color = if (sel) BX.Text else BX.Muted)
            }
        }
    }
}

@Composable
private fun BxSlider(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit, onDone: () -> Unit = {}) {
    Slider(
        value = value, onValueChange = onChange, valueRange = range, steps = steps, onValueChangeFinished = onDone,
        colors = SliderDefaults.colors(
            thumbColor = if (Look.isNoir) BX.Text else BX.Turquoise, activeTrackColor = if (Look.isNoir) BX.Text else BX.Turquoise, inactiveTrackColor = BX.GlassStrong,
            activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
        ),
    )
}

// ------------------------------------------------------------------ design gallery

@Composable
private fun DesignGallery(current: Design) {
    Card {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DesignCard(tr("بولت‌ایکس", "BoltX"), current == Design.BoltX, { Look.update { it.copy(design = Design.BoltX) } }) { BoltXThumb() }
            DesignCard(tr("نوآر", "Noir"), current == Design.Noir, { Look.update { it.copy(design = Design.Noir) } }) { NoirThumb() }
        }
        Divider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(tr("طراحی اپ", "App design"), size = 16.sp, weight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.Info, null, tint = BX.Faint, modifier = Modifier.size(16.dp))
        }
        Caption(tr("هر طراحی تنظیمات خودش را دارد. فقط تنظیمات طراحِ فعال اینجا نشان داده می‌شود.", "Each design has its own settings. Only the active design's settings are shown here."))
    }
}

@Composable
private fun DesignCard(label: String, selected: Boolean, onClick: () -> Unit, thumb: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(96.dp, 150.dp).clip(RoundedCornerShape(18.dp))
                .border(if (selected) 2.5.dp else 1.dp, if (selected) BX.Text else BX.Stroke, RoundedCornerShape(18.dp))
                .pressable(onClick).padding(4.dp).clip(RoundedCornerShape(14.dp)),
        ) { thumb() }
        Spacer(Modifier.height(6.dp))
        T(label, size = 14.sp, weight = if (selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) BX.Text else BX.Muted)
    }
}

/** Fixed-colour miniatures, so each card looks like its design whatever is active. */
@Composable
private fun BoltXThumb() {
    val p = Palettes.BoltXDark
    Canvas(Modifier.fillMaxSize().background(p.bg)) {
        val w = size.width; val h = size.height
        drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.35f), Color.Transparent), Offset(w * 0.3f, h * 0.1f), w), w, Offset(w * 0.3f, h * 0.1f))
        drawCircle(Brush.radialGradient(listOf(p.accentSoft, p.accentDeep, Color(0xFF052A30))), w * 0.28f, Offset(w / 2, h * 0.42f))
        for (i in 0..1) drawRoundRect(Color(0x22FFFFFF), Offset(w * (0.08f + i * 0.45f), h * 0.74f), Size(w * 0.39f, h * 0.09f), CornerRadius(h))
        drawRoundRect(Color(0x22FFFFFF), Offset(w * 0.08f, h * 0.88f), Size(w * 0.84f, h * 0.08f), CornerRadius(h * 0.03f))
    }
}

@Composable
private fun NoirThumb() {
    val p = Palettes.NoirLight
    Canvas(Modifier.fillMaxSize().background(p.bg2)) {
        val w = size.width; val h = size.height
        drawRoundRect(Color(0xFFDDDDDD), Offset(w * 0.12f, h * 0.06f), Size(w * 0.3f, h * 0.03f), CornerRadius(h))
        for (r in 0 until 4) for (c in 0 until 7) {
            val a = if ((r + c) % 3 == 0) 0.25f else 0.85f
            drawCircle(Color.Black.copy(alpha = a), w * 0.035f, Offset(w * (0.2f + c * 0.1f), h * (0.18f + r * 0.06f)))
        }
        drawRoundRect(Color.Black, Offset(w * 0.12f, h * 0.48f), Size(w * 0.76f, h * 0.07f), CornerRadius(h))
        for (i in 0..1) drawRoundRect(Color(0xFFE4E4E4), Offset(w * (0.12f + i * 0.4f), h * 0.6f), Size(w * 0.36f, h * 0.08f), CornerRadius(h * 0.02f))
        drawRoundRect(Color(0xFFE4E4E4), Offset(w * 0.12f, h * 0.71f), Size(w * 0.76f, h * 0.06f), CornerRadius(h * 0.02f))
        drawCircle(Color.Black, w * 0.03f, Offset(w * 0.3f, h * 0.88f))
        for (i in 1..3) drawCircle(Color(0xFFBBBBBB), w * 0.022f, Offset(w * (0.3f + i * 0.13f), h * 0.88f))
    }
}

// ------------------------------------------------------------------ global cards

@Composable
private fun ScaleCard(scale: Int) {
    var pending by remember(scale) { mutableFloatStateOf(scale.toFloat()) }
    var field by remember(scale) { mutableStateOf(scale.toString()) }
    var error by remember { mutableStateOf(false) }
    Card {
        Title(tr("مقیاس همه‌چیز", "Scale everything")) { T("\u200E${pending.roundToInt()}%", size = 26.sp, weight = FontWeight.Bold) }
        BxSlider(pending, Appearance.SCALE_MIN.toFloat()..Appearance.SCALE_MAX.toFloat(), (Appearance.SCALE_MAX - Appearance.SCALE_MIN) / 5 - 1,
            onChange = { pending = it }, onDone = { Look.update { it.copy(scale = Appearance.clampScale(pending.roundToInt())) } })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(85, 100, 115, 130).forEach { v ->
                val sel = scale == v
                Box(
                    Modifier.weight(1f).height(44.dp).clip(CircleShape).background(if (sel) BX.Turquoise else BX.GlassStrong)
                        .pressable { Look.update { it.copy(scale = v) } },
                    contentAlignment = Alignment.Center,
                ) { T("\u200E$v%", color = if (sel) BX.OnAccent else BX.Text, size = 15.sp, weight = FontWeight.SemiBold) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(tr("اندازهٔ دلخواه", "Custom size"), color = BX.Muted, size = 12.sp)
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                        .border(1.dp, if (error) BX.Danger else BX.Stroke, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = field, onValueChange = { field = it.take(4); error = false }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(color = BX.Text, fontSize = 18.sp, fontFamily = Vazirmatn),
                        cursorBrush = SolidColor(BX.Text),
                        modifier = Modifier.weight(1f).testTag("scaleField"),
                    )
                    T("%", color = BX.Muted, size = 16.sp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.padding(top = 18.dp).height(52.dp).width(80.dp).clip(RoundedCornerShape(14.dp)).background(BX.GlassStrong)
                    .pressable {
                        val v = Appearance.parseScale(field)
                        if (v == null) error = true else { error = false; field = v.toString(); Look.update { it.copy(scale = v) } }
                    },
                contentAlignment = Alignment.Center,
            ) { T(tr("اعمال", "Apply"), size = 15.sp, weight = FontWeight.Bold) }
        }
        Caption(
            if (error) tr("یک عدد بین ۵۰ تا ۲۰۰ بنویس", "Enter a number from 50 to 200")
            else tr("کارت‌ها، دکمه‌ها، آیکون‌ها و متن با هم بزرگ یا کوچک می‌شوند. هر عددی از 50% تا 200%.", "Cards, buttons, icons and text grow or shrink together. Any value from 50% to 200%."),
        )
    }
}

@Composable
private fun PageAnimCard(current: PageAnim, speed: Float) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var pendingSpeed by remember(speed) { mutableFloatStateOf(speed) }
    Card {
        Title(tr("انیمیشن صفحه‌ها", "Page animation"))
        Caption(tr("این‌که هر صفحه چطور به صفحهٔ بعد تبدیل شود. بزن تا ببینی.", "How one screen turns into the next. Tap to see it."))
        val opts = listOf(
            tr("بالا آمدن", "Rise") to PageAnim.Rise, tr("محو", "Fade") to PageAnim.Fade, tr("لغزش", "Slide") to PageAnim.Slide,
            tr("بزرگنمایی", "Zoom") to PageAnim.Zoom, tr("بدون", "None") to PageAnim.None,
        )
        opts.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, anim) ->
                    var flip by remember { mutableStateOf(false) }
                    val sel = anim == current
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(0.9f).clip(RoundedCornerShape(14.dp)).background(BX.Midnight)
                                .border(if (sel) 2.dp else 1.dp, if (sel) BX.Text else BX.Stroke, RoundedCornerShape(14.dp))
                                .pressable { Look.update { it.copy(pageAnim = anim) }; flip = !flip }
                                .padding(8.dp),
                        ) {
                            AnimatedContent(flip, transitionSpec = { pageTransition(anim, targetState, rtl) }, label = "preview") { f -> MiniPage(f) }
                        }
                        Spacer(Modifier.height(6.dp))
                        T(label, size = 13.sp, weight = if (sel) FontWeight.Bold else FontWeight.Normal, color = if (sel) BX.Text else BX.Muted)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Divider()
        Title(tr("سرعت انیمیشن", "Animation speed")) { T("\u200E${"%.2f".format(java.util.Locale.US, pendingSpeed).trimEnd('0').trimEnd('.')}×\u200E", color = BX.Muted, size = 15.sp) }
        BxSlider(pendingSpeed, 0.5f..2f, 5, onChange = { pendingSpeed = it }, onDone = { Look.update { it.copy(animSpeed = Appearance.clampSpeed(pendingSpeed)) } })
    }
}

/** Two tiny fake screens the transition preview swaps between. */
@Composable
private fun MiniPage(second: Boolean) {
    Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(BX.GlassStrong)) {
        val w = size.width; val h = size.height
        if (!second) {
            drawRoundRect(BX.Text, Offset(w * 0.12f, h * 0.12f), Size(w * 0.5f, h * 0.1f), CornerRadius(h))
            for (i in 0..2) drawRoundRect(BX.Text.copy(alpha = 0.25f), Offset(w * 0.12f, h * (0.34f + i * 0.18f)), Size(w * 0.76f, h * 0.11f), CornerRadius(h * 0.04f))
        } else {
            drawCircle(BX.Text, w * 0.18f, Offset(w / 2, h * 0.38f))
            drawRoundRect(BX.Text.copy(alpha = 0.25f), Offset(w * 0.2f, h * 0.7f), Size(w * 0.6f, h * 0.1f), CornerRadius(h))
        }
    }
}

// ------------------------------------------------------------------ BoltX design

@Composable
private fun BoltXSettings(state: AppState) {
    Label(tr("تنظیمات بولت‌ایکس", "BoltX settings"))
    Card {
        ToggleRow(tr("پرچم پس‌زمینه", "Flag background"), tr("پرچم کشور خروجی پشت صفحهٔ اصلی موج می‌زند", "The exit country's flag waves behind Home"), state.flagBackground, state::setFlagBg)
    }
}

// ------------------------------------------------------------------ Noir design

@Composable
private fun NoirSettings() {
    val n = Look.n
    val fa = LocalLang.current == Lang.FA

    Label(tr("شکل", "Shape"), "01")
    Card {
        var pending by remember(n.radius) { mutableFloatStateOf(n.radius.toFloat()) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(tr("گردی گوشه‌ها", "Corner roundness"), size = 17.sp, weight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.Bottom) {
                    T("${pending.roundToInt()}", size = 36.sp, weight = FontWeight.Bold)
                    T(" dp", color = BX.Muted, size = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            Canvas(Modifier.size(64.dp).clipToBounds()) {
                val r = pending.dp.toPx().coerceAtMost(size.width)
                val sw = 3.dp.toPx()
                drawRoundRect(BX.Text, Offset(sw, sw), Size(size.width * 2, size.height * 2), CornerRadius(r), style = Stroke(sw))
            }
        }
        BxSlider(pending, 0f..Appearance.RADIUS_MAX.toFloat(), Appearance.RADIUS_MAX - 1, onChange = { pending = it },
            onDone = { val v = pending.roundToInt(); Look.noir { it.copy(radius = v) } })
    }

    Label(tr("صفحهٔ اصلی", "Home"), "02")
    Card {
        Title(tr("نمای بالا", "Top view"))
        Tiles(listOf(tr("ساده", "Simple") to NoirHero.Simple, tr("درخشش", "Glow") to NoirHero.Glow, tr("تونل", "Tunnel") to NoirHero.Tunnel), n.hero,
            { v -> Look.noir { it.copy(hero = v) } }) { v, _ ->
            val tint = if (n.flagColors) flagPalette("DE", BX.Text, BX.Midnight)?.let { HeroTint(it, 1f) } else null
            Hero(ConnState.Connected, v, 3.2f, 0f, Modifier.fillMaxSize().padding(8.dp), tint)
        }
        Divider()
        ToggleRow(tr("ستاره‌ها", "Stars"), tr("ستاره‌های متحرک پشت صفحه‌ها", "Moving stars behind the screens"), n.stars) { v -> Look.noir { it.copy(stars = v) } }
        Divider()
        ToggleRow(tr("درخشش اتصال", "Connect glow"), tr("یک درخشش کوتاه وقتی تونل وصل می‌شود", "A short glow when the tunnel connects"), n.connectGlow) { v -> Look.noir { it.copy(connectGlow = v) } }
        Divider()
        ToggleRow(tr("رنگ پرچم هنگام اتصال", "Flag colours when connected"), tr("نمای بالا و درخشش با رنگ‌های پرچم کشور خروجی؛ قطع که باشد سیاه‌وسفید", "Top view and glow take the exit country's flag colours; monochrome while disconnected"), n.flagColors) { v -> Look.noir { it.copy(flagColors = v) } }
    }
    Card {
        Title(tr("تابلوی خروج", "Exit board"))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(BX.Midnight).padding(vertical = 18.dp, horizontal = 12.dp), contentAlignment = Alignment.Center) {
            if (n.exitBoard == ExitBoard.Flip) FlipBoard("GERMANY") else T(if (fa) "آلمان" else "Germany", size = 26.sp, weight = FontWeight.Bold)
        }
        Seg(listOf(tr("ورق‌خور", "Flip board") to ExitBoard.Flip, tr("ساده", "Plain") to ExitBoard.Plain), n.exitBoard) { v -> Look.noir { it.copy(exitBoard = v) } }
    }
    Card {
        Title(tr("دکمهٔ اتصال", "Connect button"))
        Tiles(listOf(tr("قرصی", "Pill") to ConnectStyle.Pill, tr("حلقه", "Ring") to ConnectStyle.Ring, tr("کشویی", "Slide") to ConnectStyle.Slide), n.connect,
            { v -> Look.noir { it.copy(connect = v) } }) { v, _ -> ConnectThumb(v) }
    }
    Card {
        Title(tr("بلوک‌های صفحهٔ اصلی", "Home blocks"))
        Caption(tr("کارت‌های زیر نمای بالا را نشان بده، پنهان کن یا جابه‌جا کن", "Show, hide or reorder the cards under the top view"))
        n.blocks.forEachIndexed { i, b ->
            BlockRow(i, b, n.blocks.size, b !in n.hidden)
        }
    }

    Label(tr("داک", "Dock"), "03")
    Card {
        ToggleRow(tr("مات", "Frosted"), tr("شیشهٔ مات و نیمه‌شفاف برای داک", "Frosted, see-through glass for the dock"), n.dockGlass) { v -> Look.noir { it.copy(dockGlass = v) } }
        if (n.dockGlass) {
            var pending by remember(n.dockBlur) { mutableFloatStateOf(n.dockBlur.toFloat()) }
            Title(tr("شدت محوی", "Frost strength")) { T("\u200E${pending.roundToInt()}%", color = BX.Muted, size = 14.sp) }
            BxSlider(pending, 0f..100f, 19, onChange = { pending = it }, onDone = { val v = pending.roundToInt(); Look.noir { it.copy(dockBlur = v) } })
            DockPreview(if (n.dockGlass) 1f - 0.8f * (pending / 100f) else 1f)
        }
    }

    Label(tr("ردیف سرورها", "Server rows"), "04")
    Card {
        SampleServerRow()
        Divider()
        ToggleRow(tr("پرچم", "Flag"), tr("پرچم کشور هر سرور در فهرست ایکسری", "Each server's country flag in the Xray list"), n.rowFlag) { v -> Look.noir { it.copy(rowFlag = v) } }
        ToggleRow(tr("نوار سیگنال", "Signal bars"), null, n.rowSignal) { v -> Look.noir { it.copy(rowSignal = v) } }
        ToggleRow(tr("پینگ", "Ping"), null, n.rowPing) { v -> Look.noir { it.copy(rowPing = v) } }
        ToggleRow(tr("پروتکل", "Protocol"), null, n.rowProtocol) { v -> Look.noir { it.copy(rowProtocol = v) } }
        Title(tr("تراکم", "Density"))
        Seg(listOf(tr("فشرده", "Compact") to RowDensity.Compact, tr("معمولی", "Normal") to RowDensity.Normal, tr("باز", "Roomy") to RowDensity.Open), n.density) { v ->
            Look.noir { it.copy(density = v) }
        }
    }

    Label(tr("حرکت", "Motion"), "05")
    Card {
        ToggleRow(tr("فشردن فنری", "Springy press"), tr("کارت‌ها با فشردن کمی جمع می‌شوند", "Cards squish a little when pressed"), n.springPress) { v -> Look.noir { it.copy(springPress = v) } }
        DemoPad(tr("اینجا را فشار بده", "Press here"), null)
        Divider()
        ToggleRow(tr("کج شدن", "Tilt"), tr("کارت‌ها به سمت انگشت خم می‌شوند", "Cards lean toward your finger"), n.tilt) { v -> Look.noir { it.copy(tilt = v) } }
        DemoPad(tr("انگشتت را رویش بکش", "Drag your finger on it"), Icons.Rounded.PanTool)
        Divider()
        ToggleRow(tr("ارقام چرخان", "Rolling digits"), tr("ارقام هنگام تغییر می‌چرخند", "Digits roll when they change"), n.rollingDigits) { v -> Look.noir { it.copy(rollingDigits = v) } }
        var demo by remember { mutableIntStateOf(1284) }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(BX.Midnight).pressable { demo = (demo * 7 + 311) % 9000 + 300 }.padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.Bottom) {
                    RollingText(String.format(java.util.Locale.US, "%.1f", demo / 10f), 30.sp, weight = FontWeight.Bold)
                    T(" MB/s", color = BX.Muted, size = 14.sp, modifier = Modifier.padding(bottom = 5.dp))
                }
            }
        }
        Caption(tr("بزن تا عدد عوض شود", "Tap to change the number"))
    }

    Label(tr("نوشته", "Type"), "06")
    Card {
        Title(tr("فونت", "Font"))
        Tiles(listOf("Archivo" to NoirFont.Archivo, tr("پهن", "Wide") to NoirFont.Wide, tr("سیستم", "System") to NoirFont.System), n.font,
            { v -> Look.noir { it.copy(font = v) } }) { v, _ ->
            val fam = when (v) { NoirFont.Archivo -> Archivo; NoirFont.Wide -> ArchivoWide; NoirFont.System -> FontFamily.Default }
            androidx.compose.material3.Text("Aa", fontFamily = fam, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = BX.Text)
        }
        Caption(tr("برای متن و اعداد لاتین؛ متن فارسی وزیرمتن می‌ماند", "For Latin text and numbers; Persian stays in Vazirmatn"))
        Divider()
        Title(tr("اعداد", "Numbers"))
        Seg(listOf(tr("هم‌عرض", "Tabular") to Digits.Tabular, tr("مثل متن", "Like text") to Digits.Proportional), n.digits) { v -> Look.noir { it.copy(digits = v) } }
        T("\u200E1111.1 · 8080.8 ms", size = 18.sp, weight = FontWeight.Medium)
    }

    Label(tr("حس لمس", "Touch"), "07")
    Card {
        ToggleRow(tr("لرزش", "Haptics"), tr("لرزش کوتاه هنگام لمس و تغییر کلیدها", "A short buzz on taps and switches"), n.haptics) { v -> Look.noir { it.copy(haptics = v) } }
    }

    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(56.dp).clip(CircleShape).background(BX.GlassStrong).pressable { Look.update { it.resetNoir() } },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(tr("بازنشانی نوآر", "Reset Noir"), size = 16.sp, weight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Refresh, null, tint = BX.Text, modifier = Modifier.size(18.dp))
        }
    }
    Caption(tr("همهٔ گزینه‌های نوآر به حالت پیش‌فرض برمی‌گردند. طراحی‌های دیگر دست نمی‌خورند.", "Every Noir option goes back to its default. Other designs are untouched."))
}

@Composable
private fun BlockRow(index: Int, b: HomeBlock, count: Int, visible: Boolean) {
    val (title, sub) = when (b) {
        HomeBlock.Exit -> tr("تابلوی خروج", "Exit board") to tr("کشور و آی‌پی خروجی", "Exit country and IP")
        HomeBlock.Speed -> tr("سرعت", "Speed") to tr("دانلود لحظه‌ای و پینگ", "Live download and ping")
        HomeBlock.Quick -> tr("اتصال سریع", "Quick connect") to tr("سریع‌ترین سرورهای تست‌شده", "Fastest tested servers")
        HomeBlock.Plan -> tr("پلن", "Plan") to tr("حجم و روزهای باقی‌مانده", "Data and days left")
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T("\u200E0${index + 1}", color = BX.Faint, size = 13.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            T(title, size = 15.sp, weight = FontWeight.Bold)
            T(sub, color = BX.Muted, size = 12.sp)
        }
        ArrowBtn(Icons.Rounded.ArrowUpward, tr("بالا", "Up"), index > 0) { Look.noir { it.copy(blocks = it.blocks.moved(b, -1)) } }
        Spacer(Modifier.width(6.dp))
        ArrowBtn(Icons.Rounded.ArrowDownward, tr("پایین", "Down"), index < count - 1) { Look.noir { it.copy(blocks = it.blocks.moved(b, 1)) } }
        Spacer(Modifier.width(10.dp))
        BxSwitch(visible) { on -> Look.noir { it.copy(hidden = if (on) it.hidden - b else it.hidden + b) } }
    }
}

@Composable
private fun ArrowBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(BX.GlassStrong).alpha(if (enabled) 1f else 0.35f)
            .let { if (enabled) it.pressable(onClick) else it },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = BX.Text, modifier = Modifier.size(16.dp)) }
}

@Composable
private fun ConnectThumb(style: ConnectStyle) {
    when (style) {
        ConnectStyle.Pill -> Box(Modifier.size(52.dp, 26.dp).clip(CircleShape).background(BX.Text), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PowerSettingsNew, null, tint = BX.Midnight, modifier = Modifier.size(14.dp))
        }
        ConnectStyle.Ring -> Box(Modifier.size(40.dp).border(BorderStroke(3.dp, BX.Text), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PowerSettingsNew, null, tint = BX.Text, modifier = Modifier.size(16.dp))
        }
        ConnectStyle.Slide -> Box(Modifier.size(56.dp, 26.dp).clip(CircleShape).background(BX.GlassStrong).padding(3.dp)) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(BX.Text))
        }
    }
}

@Composable
private fun DockPreview(fillAlpha: Float) {
    Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(16.dp)).background(BX.Midnight)) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 14.dp.toPx()
            var x = -size.height
            while (x < size.width) {
                drawLine(BX.Text.copy(alpha = 0.10f), Offset(x, size.height), Offset(x + size.height, 0f), 4.dp.toPx())
                x += step
            }
            drawCircle(BX.Text, size.height * 0.22f, Offset(size.width * 0.62f, size.height * 0.4f))
            drawCircle(BX.Muted, size.height * 0.26f, Offset(size.width * 0.3f, size.height * 0.75f))
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(10.dp).height(44.dp).width(200.dp).clip(CircleShape)
                .background(BX.Midnight2.copy(alpha = fillAlpha)).border(1.dp, BX.Text.copy(alpha = 0.15f), CircleShape).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1.4f).fillMaxHeight().clip(CircleShape).background(BX.Turquoise))
            repeat(3) { Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { Box(Modifier.size(8.dp).clip(CircleShape).background(BX.Muted)) } }
        }
    }
}

/** Mirrors the Xray list row with the current «ردیف سرورها» choices. */
@Composable
private fun SampleServerRow() {
    val n = Look.n
    val v = when (n.density) { RowDensity.Compact -> 5.dp; RowDensity.Normal -> 10.dp; RowDensity.Open -> 16.dp }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(BX.Midnight).padding(horizontal = 14.dp, vertical = v),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (n.rowFlag) { RoundFlag("de", if (n.density == RowDensity.Compact) 26.dp else 34.dp); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            T(tr("سرور نمونه", "Sample server"), size = 14.sp, weight = FontWeight.Medium)
            if (n.rowProtocol) T("VLESS · tcp · reality", color = BX.Muted, size = 11.sp)
        }
        if (n.rowSignal) SignalBars(84)
        if (n.rowSignal && n.rowPing) Spacer(Modifier.width(6.dp))
        if (n.rowPing) T("84ms", color = BX.Turquoise, size = 13.sp, weight = FontWeight.Medium)
    }
}

@Composable
private fun DemoPad(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?) {
    Box(
        Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(18.dp)).background(BX.Midnight).pressable { },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(text, size = 15.sp, weight = FontWeight.Bold)
            if (icon != null) { Spacer(Modifier.width(8.dp)); Icon(icon, null, tint = BX.Text, modifier = Modifier.size(18.dp)) }
        }
    }
}
