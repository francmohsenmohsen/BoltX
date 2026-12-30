package app.boltx.ui.foxx

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.data.Countries
import app.boltx.data.FoxxAccount
import app.boltx.data.FoxxPage
import app.boltx.data.FoxxSettings
import app.boltx.data.FoxxUi
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.components.Glass
import app.boltx.ui.components.RoundFlag
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.T

private fun gb(b: Long) = String.format(java.util.Locale.US, "%.1f GB", b / 1e9)

/**
 * BoltX's own Foxx screens (no web panel): sign-in, accounts, server, sign-in route, connection, and the core's
 * own WARP for reaching Mozilla. Every control calls a real endpoint of the Foxx core's local API.
 */
@Composable
fun FoxxScreen(ui: FoxxUi, onClose: () -> Unit) {
    val fa = LocalLang.current == Lang.FA
    fun t(f: String, e: String) = if (fa) f else e
    LaunchedEffect(Unit) { ui.backend?.refresh() }
    var draft by remember(ui.settings) { mutableStateOf(ui.settings) }
    Column(Modifier.fillMaxSize().background(BX.Midnight).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T(if (fa) "→" else "←", size = 22.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(8.dp))
            Spacer(Modifier.width(6.dp))
            T("Foxx", size = 20.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (ui.loading) T(t("در حال بارگذاری…", "Loading…"), color = BX.Muted, size = 12.sp)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tab(t("حساب‌ها و سرور", "Accounts & server"), ui.page == FoxxPage.Main, Modifier.weight(1f)) { ui.page = FoxxPage.Main }
            Tab("WARP", ui.page == FoxxPage.Warp, Modifier.weight(1f)) { ui.page = FoxxPage.Warp }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ui.error?.let { T(it, color = BX.Danger, size = 12.sp, maxLines = 4) }
            ui.notice?.let { T(it, color = BX.TurquoiseSoft, size = 12.sp) }
            if (ui.page == FoxxPage.Main) MainPage(ui, draft, fa) { draft = it } else WarpPage(ui, draft, fa) { draft = it }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MainPage(ui: FoxxUi, s: FoxxSettings, fa: Boolean, set: (FoxxSettings) -> Unit) {
    fun t(f: String, e: String) = if (fa) f else e
    Card(t("ورود به حساب Firefox", "Firefox account sign-in")) {
        Button(t("ورود به حساب Firefox", "Sign in to Firefox account"), primary = true) { ui.backend?.signIn() }
        T(t("صفحه خود موزیلا (accounts.firefox.com) باز می‌شود؛ ایمیل، رمز و هر کد یا کپچا را خودتان آنجا وارد می‌کنید.",
            "Mozilla's own page (accounts.firefox.com) opens; you enter your email, password and any code or CAPTCHA there yourself."),
            color = BX.Muted, size = 12.sp, maxLines = 3)
    }

    Card(t("حساب‌ها", "Accounts")) {
        if (ui.accounts.isEmpty()) T(t("هنوز حسابی اضافه نشده", "No account added yet"), color = BX.Muted, size = 13.sp)
        ui.accounts.forEachIndexed { i, a -> AccountRow(ui, a, i, ui.accounts.size, fa) }
    }

    Card(t("سرور", "Server"), action = if (ui.pinging) t("در حال پینگ…", "Pinging…") else t("تست پینگ", "Ping test"), onAction = { if (!ui.pinging) ui.backend?.ping() }) {
        LocRow(null, t("خودکار (پیشنهاد موزیلا)", "Auto (Mozilla's recommendation)"), null, ui.selection.isBlank()) { ui.backend?.setLocation("") }
        LocRow(null, t("سریع‌ترین", "Fastest"), null, ui.selection == "fastest") { ui.backend?.setLocation("fastest") }
        ui.locations.forEach { l ->
            val name = Countries.name(l.code.lowercase(), fa).ifBlank { l.name }
            val ping = when { l.pingMs > 0 -> "${l.pingMs} ms"; l.pingError.isNotBlank() -> "—"; else -> null }
            LocRow(l.code.lowercase(), name + if (l.city.isNotBlank()) " · ${l.city}" else "", ping, ui.selection.equals(l.code, true)) { ui.backend?.setLocation(l.code) }
        }
        if (ui.locations.isEmpty()) T(t("فهرست سرورها بعد از ورود به حساب از موزیلا گرفته می‌شود", "The server list comes from Mozilla after signing in"), color = BX.Muted, size = 12.sp, maxLines = 2)
    }

    Card(t("روش ورود", "Sign-in route"), hint = t("راه درخواست‌های ورود و API موزیلا", "How Mozilla's sign-in and API requests go")) {
        Chips(listOf("direct" to t("ورود مستقیم", "Direct"), "relay" to t("از راه رله", "Via relay")), if (s.relayOn) "relay" else "direct") { set(s.copy(relayOn = it == "relay")) }
        Field(t("آدرس رله (https://…?url=)", "Relay URL (https://…?url=)"), s.relayUrl, "https://relay.example.workers.dev/?secret=…", ltr = true) { set(s.copy(relayUrl = it)) }
        if (s.relayOn) {
            T("ECH", color = BX.Muted, size = 12.sp)
            Chips(listOf("on" to t("روشن", "On"), "require" to t("اجباری", "Required"), "off" to t("خاموش", "Off")), s.ech) { set(s.copy(ech = it)) }
        }
        T(t("از راه WARP: در صفحه WARP، «حالت WARP» را بگذارید.", "Via WARP: set «WARP mode» on the WARP page."), color = BX.Faint, size = 11.sp, maxLines = 2)
    }

    Card(t("اتصال به موزیلا", "Connection to Mozilla")) {
        T(t("انتقال", "Transport"), color = BX.Muted, size = 12.sp)
        Chips(listOf("h2" to "HTTP/2", "h3" to "HTTP/3", "h1" to "HTTP/1.1"), s.transport) { set(s.copy(transport = it)) }
        T(t("فرگمنت (تکه‌کردن سلام TLS)", "Fragment (split the TLS hello)"), color = BX.Muted, size = 12.sp)
        Chips(listOf("auto" to t("خودکار", "Auto"), "off" to t("خاموش", "Off"), "sni" to "SNI", "first-byte" to t("بایت اول", "First byte"), "record" to t("دو رکورد", "Two records")), s.fragment) { set(s.copy(fragment = it)) }
        T(t("نسخه IP", "IP version"), color = BX.Muted, size = 12.sp)
        Chips(listOf("auto" to t("خودکار", "Auto"), "ipv4" to "IPv4", "ipv6" to "IPv6", "dual" to t("هر دو", "Dual"), "ipv6_first" to t("اول IPv6", "IPv6 first")), s.ipVersion) { set(s.copy(ipVersion = it)) }
        Field(t("DNS / DoH (هر خط یکی)", "DNS / DoH (one per line)"), s.dns, "https://1.1.1.1/dns-query", ltr = true, minLines = 2) { set(s.copy(dns = it)) }
        Row(Modifier.fillMaxWidth().clickable { set(s.copy(iranRouting = !s.iranRouting)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(t("مسیریابی ایران", "Iran routing"), size = 14.sp, weight = FontWeight.Medium)
                T(t("سایت‌های ایرانی از داخل هسته مستقیم می‌روند", "Iranian sites go direct inside the core"), color = BX.Muted, size = 11.sp)
            }
            Switch(s.iranRouting)
        }
        Row(Modifier.fillMaxWidth().clickable { set(s.copy(warpOtherPorts = !s.warpOtherPorts)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(t("پورت‌های غیر از وب از WARP", "Non-web ports through WARP"), size = 14.sp, weight = FontWeight.Medium)
                T(t("پراکسی موزیلا فقط پورت‌های ۸۰، ۴۴۳، ۸۰۸۰ و ۸۴۴۳ را وصل می‌کند؛ بقیه (پیام‌رسان‌ها مثل واتساپ و تلگرام روی ۵۲۲۲، اعلان‌ها و MQTT روی ۸۸۸۳، DNS خصوصی روی ۸۵۳) از WARP خود Foxx می‌روند.",
                    "Mozilla's proxy only connects to ports 80, 443, 8080 and 8443; the rest (messengers such as WhatsApp and Telegram on 5222, push/MQTT on 8883, Private DNS on 853) go through Foxx's own WARP."), color = BX.Muted, size = 11.sp, maxLines = 5)
            }
            Switch(s.warpOtherPorts)
        }
        if (!s.warpOtherPorts) T(t("خاموش است: «DNS خصوصی» اندروید (پورت ۸۵۳) و پیام‌رسان‌هایی که پورت دیگری می‌خواهند وصل نمی‌شوند. DNS خصوصی را در تنظیمات اندروید روی «خاموش» یا «خودکار» بگذارید.",
            "Off: Android «Private DNS» (port 853) and messengers that need other ports will not connect. Set Private DNS to «Off» or «Automatic» in Android settings."), color = BX.Danger, size = 11.sp, maxLines = 4)
        T(t("MTU تونل Foxx را بولت‌ایکس خودش ۱۲۸۰ می‌گذارد.", "BoltX sets Foxx's tunnel MTU to 1280 itself."), color = BX.Faint, size = 11.sp)
    }
    Button(t("ذخیره", "Save"), primary = true, enabled = ui.config != null && s != ui.settings) { ui.backend?.save(s) }
}

@Composable
private fun WarpPage(ui: FoxxUi, s: FoxxSettings, fa: Boolean, set: (FoxxSettings) -> Unit) {
    fun t(f: String, e: String) = if (fa) f else e
    if (!ui.warpAvailable) T(t("موتور WARP هسته Foxx در این بیلد نیست.", "The Foxx core's WARP engine is not in this build."), color = BX.Danger, size = 12.sp)
    Card(t("حالت WARP", "WARP mode"), hint = t("وقتی موزیلا در اینترنت شما مسدود باشد، اتصال از طریق WARP کلودفلر (MASQUE) برقرار می‌شود.",
        "When Mozilla is blocked on your network, Foxx connects through Cloudflare's WARP (MASQUE).")) {
        listOf(
            "auto" to (t("خودکار", "Automatic") to t("اول مستقیم به موزیلا وصل می‌شود؛ اگر نشد، از WARP.", "Mozilla directly first; through WARP if that fails.")),
            "always" to (t("همیشه از WARP", "Always through WARP") to t("اتصال به موزیلا همیشه از WARP می‌گذرد.", "The connection to Mozilla always goes through WARP.")),
            "only" to (t("فقط WARP", "WARP only") to t("موزیلا کنار می‌رود و همه چیز از WARP می‌رود.", "Mozilla is skipped; everything goes through WARP.")),
            "off" to (t("خاموش", "Off") to t("از WARP استفاده نمی‌شود.", "WARP is not used.")),
        ).forEach { (v, l) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { set(s.copy(warpMode = v)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (s.warpMode == v) BX.Turquoise else BX.Faint, CircleShape), contentAlignment = Alignment.Center) {
                    if (s.warpMode == v) Box(Modifier.size(10.dp).clip(CircleShape).background(BX.Turquoise))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { T(l.first, size = 14.sp, weight = FontWeight.Medium); T(l.second, color = BX.Muted, size = 12.sp, maxLines = 2) }
            }
        }
    }
    Card(t("تنظیمات WARP", "WARP settings")) {
        Field("SNI", s.warpSni, ui.warpSniNow.ifBlank { "android.chat.openai.com" }, ltr = true) { set(s.copy(warpSni = it)) }
        T(t("نام‌های پیشنهادی", "Suggested names"), color = BX.Muted, size = 12.sp)
        Chips(listOf("android.chat.openai.com", "openai.com", "chatgpt.com", "grok.com", "nodejs.org", "hubspot.com").map { it to it }, s.warpSni) { set(s.copy(warpSni = it)) }
        Field("Endpoint", s.warpEndpoint, "162.159.198.2:443", ltr = true) { set(s.copy(warpEndpoint = it)) }
        T("Transport", color = BX.Muted, size = 12.sp)
        Chips(listOf("" to "HTTP/2", "h3" to "HTTP/3"), s.warpTransport) { set(s.copy(warpTransport = it)) }
        T(t("پروفایل مبهم‌سازی (فقط با HTTP/3)", "Obfuscation profile (HTTP/3 only)"), color = BX.Muted, size = 12.sp)
        Chips(listOf("" to "Firewall", "off" to "Off", "light" to "Light", "balanced" to "Balanced", "gfw" to "GFW", "aggressive" to "Aggressive"),
            s.warpNoize, enabled = s.warpTransport == "h3") { set(s.copy(warpNoize = it)) }
        T("Scan mode", color = BX.Muted, size = 12.sp)
        Chips(listOf("" to "Turbo", "balanced" to "Balanced", "thorough" to "Thorough", "verified" to "Verified", "ironclad" to "Ironclad"), s.warpScan.let { if (it == "turbo") "" else it }) { set(s.copy(warpScan = it)) }
        T("TLS fingerprint", color = BX.Muted, size = 12.sp)
        Chips(listOf("" to "Default", "chrome" to "Chrome", "firefox" to "Firefox"), s.warpFingerprint) { set(s.copy(warpFingerprint = it)) }
        T("Fragment", color = BX.Muted, size = 12.sp)
        Chips(listOf("" to "Auto", "sni" to "SNI", "plain" to t("بدون", "Plain"), "fragment" to "Fragment", "fragment-fine" to "Fragment (fine)"), s.warpWay) { set(s.copy(warpWay = it)) }
        T(t("نسخه IP", "IP version"), color = BX.Muted, size = 12.sp)
        Chips(listOf("" to t("خودکار", "Auto"), "v4" to "IPv4", "v6" to "IPv6", "both" to t("هر دو", "Both")), s.warpIp) { set(s.copy(warpIp = it)) }
        Field("MTU", s.warpMtu, "1280", ltr = true) { v -> set(s.copy(warpMtu = v.filter(Char::isDigit).take(4))) }
        Button(t("ذخیره", "Save"), primary = true, enabled = ui.config != null && s != ui.settings) { ui.backend?.save(s) }
    }
    Button(if (ui.warpTesting) t("در حال تست WARP… (تا ۱۳۰ ثانیه)", "Testing WARP… (up to 130 s)") else t("تست WARP", "Test WARP"),
        primary = false, enabled = !ui.warpTesting && ui.warpAvailable) { ui.backend?.warpTest() }
    ui.warpTest?.let { r ->
        Card(t("نتیجه تست", "Test result")) {
            if (r.ok) T("\u200E✅ ${r.ms} ms · ${r.ip} · ${listOf(r.colo, r.country).filter { it.isNotBlank() }.joinToString(" · ")}", size = 13.sp, maxLines = 2)
            else T("\u200E❌ ${r.error}", color = BX.Danger, size = 13.sp, maxLines = 3)
        }
    }
    if (ui.warpLines.isNotEmpty()) Card(t("لاگ موتور WARP", "WARP engine log")) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column { ui.warpLines.takeLast(14).forEach { T(it, color = BX.Muted, size = 10.sp, maxLines = 2) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountRow(ui: FoxxUi, a: FoxxAccount, i: Int, n: Int, fa: Boolean) {
    fun t(f: String, e: String) = if (fa) f else e
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, if (a.active) BX.Turquoise else BX.Stroke, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("\u200E" + a.email, size = 14.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (a.active) T(t("فعال", "Active"), color = BX.OnAccent, size = 11.sp, weight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(BX.Turquoise).padding(horizontal = 10.dp, vertical = 3.dp))
        }
        T(when {
            a.unlimited -> t("∞ حجم نامحدود", "∞ Unlimited data")
            a.limitBytes > 0 -> t("${gb(a.remainingBytes)} از ${gb(a.limitBytes)} مانده", "${gb(a.remainingBytes)} of ${gb(a.limitBytes)} left")
            else -> t("حجم هنوز گزارش نشده", "Quota not reported yet")
        }, color = BX.Muted, size = 12.sp)
        if (a.limitBytes > 0 && !a.unlimited) {
            val f = (a.remainingBytes.toFloat() / a.limitBytes).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(BX.GlassStrong)) {
                Box(Modifier.fillMaxWidth(f).height(6.dp).clip(CircleShape).background(BX.Turquoise))
            }
        }
        if (a.reason.isNotBlank()) T(a.reason, color = BX.Faint, size = 11.sp, maxLines = 2)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Small(t("اولویت ▲", "Priority ▲"), enabled = i > 0) { ui.backend?.move(a.id, true) }
            Small(t("اولویت ▼", "Priority ▼"), enabled = i < n - 1) { ui.backend?.move(a.id, false) }
            Small(if (a.enabled) t("روشن", "On") else t("خاموش", "Off"), selected = a.enabled) { ui.backend?.setEnabled(a.id, !a.enabled) }
            if (!a.active && a.enabled) Small(t("فعال کن", "Make active")) { ui.backend?.activate(a.id) }
            var confirm by remember { mutableStateOf(false) }
            Small(if (confirm) t("مطمئنید؟ حذف", "Sure? Remove") else t("حذف", "Remove"), danger = true) { if (confirm) ui.backend?.remove(a.id) else confirm = true }
        }
    }
}

@Composable
private fun LocRow(code: String?, name: String, ping: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (code != null) { RoundFlag(code, 22.dp); Spacer(Modifier.width(10.dp)) }
        T(name, size = 14.sp, weight = if (selected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
        ping?.let { T("\u200E$it", color = BX.Muted, size = 12.sp); Spacer(Modifier.width(8.dp)) }
        if (selected) T("✓", color = BX.Turquoise, size = 16.sp, weight = FontWeight.Bold)
    }
}

// ------------------------------------------------------------------ small building blocks

@Composable
private fun Card(title: String, hint: String? = null, action: String? = null, onAction: () -> Unit = {}, content: @Composable () -> Unit) {
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(title, size = 15.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (action != null) T(action, color = BX.TurquoiseSoft, size = 13.sp, weight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onAction).padding(6.dp))
            }
            if (hint != null) T(hint, color = BX.Muted, size = 12.sp, maxLines = 3)
            content()
        }
    }
}

@Composable
private fun Tab(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(40.dp).clip(CircleShape).background(if (on) BX.Turquoise else BX.GlassStrong).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        T(text, color = if (on) BX.OnAccent else BX.Text, size = 13.sp, weight = FontWeight.Medium)
    }
}

@Composable
private fun Button(text: String, primary: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(50.dp).alpha(if (enabled) 1f else 0.45f).clip(RoundedCornerShape(25.dp))
            .background(if (primary) BX.Turquoise else BX.GlassStrong).let { if (enabled) it.clickable(onClick = onClick) else it },
        contentAlignment = Alignment.Center,
    ) { T(text, color = if (primary) BX.OnAccent else BX.Text, size = 15.sp, weight = FontWeight.Bold) }
}

@Composable
private fun Small(text: String, enabled: Boolean = true, selected: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(if (selected) BX.Turquoise.copy(alpha = 0.22f) else BX.GlassStrong)
            .let { if (enabled) it.clickable(onClick = onClick) else it }.padding(horizontal = 12.dp, vertical = 6.dp),
    ) { T(text, color = if (danger) BX.Danger else if (selected) BX.TurquoiseSoft else BX.Text, size = 12.sp) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<Pair<String, String>>, value: String, enabled: Boolean = true, onPick: (String) -> Unit) {
    FlowRow(Modifier.alpha(if (enabled) 1f else 0.4f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (v, label) ->
            val on = v == value
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) BX.Turquoise else BX.GlassStrong)
                    .let { if (enabled) it.clickable { onPick(v) } else it }.padding(horizontal = 12.dp, vertical = 7.dp),
            ) { T(label, color = if (on) BX.OnAccent else BX.Text, size = 12.sp, weight = if (on) FontWeight.Bold else FontWeight.Normal) }
        }
    }
}

@Composable
private fun Switch(on: Boolean) {
    Box(Modifier.width(44.dp).height(26.dp).clip(CircleShape).background(if (on) BX.Turquoise else BX.GlassStrong).padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(if (on) BX.OnAccent else BX.Muted))
    }
}

@Composable
private fun Field(label: String, v: String, placeholder: String, ltr: Boolean, minLines: Int = 1, onChange: (String) -> Unit) {
    Column {
        T(label, color = BX.Muted, size = 12.sp)
        Spacer(Modifier.height(6.dp))
        CompositionLocalProvider(LocalLayoutDirection provides if (ltr) LayoutDirection.Ltr else LocalLayoutDirection.current) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.18f)).border(1.dp, BX.Stroke, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
            ) {
                if (v.isEmpty()) T(placeholder, color = BX.Faint, size = 13.sp)
                BasicTextField(
                    v, onChange, singleLine = minLines == 1, minLines = minLines, maxLines = if (minLines == 1) 1 else 6,
                    textStyle = TextStyle(color = BX.Text, fontSize = 13.sp), cursorBrush = SolidColor(BX.Turquoise),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
