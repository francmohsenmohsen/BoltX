package app.boltx.data

import app.boltx.vpn.AetherOptions
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Bilingual label. */
data class L(val fa: String, val en: String) {
    fun get(persian: Boolean) = if (persian) fa else en
}

data class Opt(val value: String, val label: L)

/**
 * Action = a button row (e.g. «forget learned routes»); its handler lives in MainActivity. Info = a read-only status row.
 * Note = a short explanatory card (its label is the title, its hint the text); it stores nothing.
 */
enum class FieldKind { Toggle, Choice, Text, Number, List, Order, Action, Info, Note }

/**
 * One editable setting of a core. Values are stored as strings: "true"/"false" for toggles,
 * newline-joined for lists and orders.
 *
 * RULE: only settings that the engine really reads are declared here. vpn/Plan.kt + the engines read every key.
 */
data class Field(
    val key: String,
    val kind: FieldKind,
    val label: L,
    val hint: L? = null,
    val default: String = "",
    val options: List<Opt> = emptyList(),
    /** null = always visible at the top of the sheet; otherwise the key of a collapsible [Section]. */
    val section: String? = null,
    val placeholder: String = "",
    val unit: String? = null,
    /** Visible only when every listed field has one of the given values. */
    val showIf: List<Pair<String, Set<String>>> = emptyList(),
    /** Choice shown as a vertical list with a check on the selected row (long lists, e.g. exit countries). */
    val vertical: Boolean = false,
)

data class Section(val key: String, val label: L, val hint: L? = null)

private fun on(key: String, vararg values: String) = key to values.toSet()
private fun o(v: String, fa: String, en: String = fa) = Opt(v, L(fa, en))

/** Per-core settings schema with Iran-tuned defaults. Only cores with a real engine have settings. */
object CoreSettingsSchema {

    // ------------------------------------------------------------------ Xray (also the router of every core)

    private val xraySections = listOf(
        Section("tls", L("TLS و SNI", "TLS & SNI")),
        Section("frag", L("فرگمنت", "Fragment"), L("فقط برای کانفیگ‌های TLS", "TLS configs only")),
        Section("mux", L("Mux", "Mux")),
        Section("dns", L("DNS", "DNS"), L("برای همه هسته‌ها؛ ایکسری مسیریاب همه اتصال‌هاست", "For every core; Xray routes every connection")),
        Section("route", L("مسیریابی", "Routing"), L("برای همه هسته‌ها", "For every core")),
        Section("inbound", L("ورودی محلی و تونل", "Local inbound & tunnel"), L("برای همه هسته‌ها", "For every core")),
    )

    private val xray = listOf(
        Field("fragment", FieldKind.Toggle, L("فرگمنت", "Fragment"),
            L("سلام TLS را تکه‌تکه می‌فرستد تا فیلتر SNI را دور بزند", "Splits the TLS hello to slip past SNI filtering"), "true"),
        Field("fp", FieldKind.Choice, L("اثر انگشت TLS", "TLS fingerprint"),
            L("وقتی لینک خودش fp ندارد", "When the link sets no fp"), "chrome",
            listOf(o("chrome", "chrome"), o("firefox", "firefox"), o("safari", "safari"), o("ios", "ios"), o("android", "android"),
                o("edge", "edge"), o("360", "360"), o("qq", "qq"), o("random", "تصادفی", "random"), o("randomized", "randomized"))),
        // TLS & SNI
        Field("fpForce", FieldKind.Toggle, L("اثر انگشت همیشه از اینجا", "Always use this fingerprint"),
            L("fp خود لینک نادیده گرفته می‌شود", "Overrides the link's own fp"), "false", section = "tls"),
        Field("sni", FieldKind.Text, L("جایگزینی SNI", "SNI override"),
            L("خالی = SNI خود لینک", "Empty = the link's own SNI"), "", section = "tls", placeholder = "www.speedtest.net"),
        Field("alpn", FieldKind.Choice, L("ALPN", "ALPN"), L("«لینک» = همان که در لینک است", "\"Link\" = whatever the link says"), "link",
            listOf(o("link", "لینک", "Link"), o("h2,http/1.1", "h2,http/1.1"), o("h2", "h2"), o("http/1.1", "http/1.1"), o("h3", "h3")), section = "tls"),
        Field("insecure", FieldKind.Toggle, L("پذیرش گواهی ناامن", "Allow insecure"),
            L("فقط برای سرور با گواهی خودامضا", "Only for servers with a self-signed certificate"), "false", section = "tls"),
        // Fragment
        Field("fragPackets", FieldKind.Choice, L("کدام بسته‌ها", "Packets"), null, "tlshello",
            listOf(o("tlshello", "tlshello"), o("1-1", "1-1"), o("1-3", "1-3"), o("1-5", "1-5")), section = "frag", showIf = listOf(on("fragment", "true"))),
        Field("fragLen", FieldKind.Text, L("طول تکه‌ها", "Length"), L("بایت، به‌صورت بازه", "Bytes, as a range"), "10-20",
            section = "frag", placeholder = "10-20", unit = "B", showIf = listOf(on("fragment", "true"))),
        Field("fragInt", FieldKind.Text, L("فاصله تکه‌ها", "Interval"), L("میلی‌ثانیه، به‌صورت بازه", "Milliseconds, as a range"), "10-20",
            section = "frag", placeholder = "10-20", unit = "ms", showIf = listOf(on("fragment", "true"))),
        // Mux
        Field("mux", FieldKind.Toggle, L("Mux", "Mux"), L("با Reality، Vision و XHTTP خودکار خاموش می‌ماند", "Skipped automatically for Reality, Vision and XHTTP"), "false", section = "mux"),
        Field("muxConc", FieldKind.Number, L("هم‌زمانی TCP", "TCP concurrency"), null, "8", section = "mux", placeholder = "8", showIf = listOf(on("mux", "true"))),
        Field("xudpConc", FieldKind.Number, L("هم‌زمانی XUDP", "XUDP concurrency"), null, "16", section = "mux", placeholder = "16", showIf = listOf(on("mux", "true"))),
        // DNS
        Field("dnsRemote", FieldKind.Text, L("DNS از راه تونل", "Remote DNS (through the tunnel)"),
            L("IP (از راه تونل) یا DoH؛ پیش‌فرض 1.1.1.1", "IP (asked through the tunnel) or DoH; default 1.1.1.1"), "1.1.1.1", section = "dns", placeholder = "1.1.1.1"),
        Field("dnsDirect", FieldKind.Text, L("DNS سایت‌های مستقیم", "Direct DNS"),
            L("برای سایت‌های ایرانی؛ localhost = DNS اپراتور", "For Iranian sites; localhost = your ISP's DNS"), "localhost", section = "dns", placeholder = "localhost"),
        // Routing
        Field("blockAds", FieldKind.Toggle, L("مسدود کردن تبلیغات", "Block ads"), L("فهرست category-ads-all", "category-ads-all list"), "false", section = "route"),
        Field("domainStrategy", FieldKind.Choice, L("روش تطبیق دامنه", "Domain strategy"), L("IPIfNonMatch برای قوانین IP دقیق‌تر ولی کمی کندتر است", "IPIfNonMatch matches IP rules better but is a bit slower"), "AsIs",
            listOf(o("AsIs", "AsIs"), o("IPIfNonMatch", "IPIfNonMatch"), o("IPOnDemand", "IPOnDemand")), section = "route"),
        Field("directList", FieldKind.List, L("همیشه مستقیم", "Always direct"), L("دامنه یا IP/CIDR", "Domain or IP/CIDR"), "", section = "route", placeholder = "example.com"),
        Field("blockList", FieldKind.List, L("همیشه مسدود", "Always blocked"), L("دامنه یا IP/CIDR", "Domain or IP/CIDR"), "", section = "route", placeholder = "example.com"),
        // Inbound & tunnel
        Field("sniffing", FieldKind.Toggle, L("شناسایی دامنه (Sniffing)", "Sniffing"), L("برای مسیریابی درست سایت‌ها", "Needed for domain routing"), "true", section = "inbound"),
        Field("routeOnly", FieldKind.Toggle, L("فقط برای مسیریابی", "Route only"), L("آدرس مقصد عوض نمی‌شود", "Does not rewrite the destination"), "true", section = "inbound", showIf = listOf(on("sniffing", "true"))),
        Field("ipv6", FieldKind.Toggle, L("IPv6", "IPv6"), L("بیشتر شبکه‌های ایران IPv6 ندارند", "Most Iranian networks have no IPv6"), "false", section = "inbound"),
        Field("socksPort", FieldKind.Number, L("پورت SOCKS محلی", "Local SOCKS port"), null, "10808", section = "inbound", placeholder = "10808"),
        Field("httpPort", FieldKind.Number, L("پورت HTTP محلی", "Local HTTP port"), L("۰ = خاموش", "0 = off"), "0", section = "inbound", placeholder = "0"),
        Field("allowLan", FieldKind.Toggle, L("اجازه به دستگاه‌های شبکه", "Allow LAN devices"), L("پراکسی روی Wi-Fi برای بقیه دستگاه‌ها", "Share the proxy with devices on your Wi-Fi"), "false", section = "inbound"),
        Field("tunMtu", FieldKind.Number, L("MTU تونل", "Tunnel MTU"), null, "1500", section = "inbound", placeholder = "1500"),
        Field("logLevel", FieldKind.Choice, L("سطح لاگ", "Log level"), L("در «لاگ‌ها»ی تنظیمات دیده می‌شود", "Shown under Settings → Logs"), "warning",
            listOf(o("none", "none"), o("error", "error"), o("warning", "warning"), o("info", "info"), o("debug", "debug")), section = "inbound"),
    )

    // ------------------------------------------------------------------ WARP

    private val warpSections = listOf(
        Section("conn", L("اتصال", "Connection")),
        Section("obfs", L("پنهان‌سازی", "Obfuscation")),
    )

    private val MASQUE = arrayOf("masque_h2", "masque_h3")

    private val warp = listOf(
        Field("method", FieldKind.Choice, L("روش اتصال", "Connection method"),
            L("WireGuard + نویز روشی است که الان در ایران جواب می‌دهد", "WireGuard + noise is what currently works in Iran"), "wireguard",
            listOf(o("wireguard", "WireGuard + نویز", "WireGuard + noise"), o("masque_h2", "MASQUE · HTTP/2"), o("masque_h3", "MASQUE · HTTP/3"))),
        Field("endpointMode", FieldKind.Choice, L("اندپوینت", "Endpoint"),
            L("خودکار: IPهای سالم کلادفلر اسکن می‌شوند", "Auto scans Cloudflare for a clean IP"), "auto",
            listOf(o("auto", "اسکن خودکار", "Auto scan"), o("manual", "دستی", "Manual"))),
        Field("scan", FieldKind.Choice, L("پیدا کردن نقطه اتصال", "Finding an endpoint"),
            L("فقط در رنج‌های رسمی WARP کلادفلر؛ هر نقطه با عبور واقعی داده آزموده می‌شود", "Only Cloudflare's published WARP ranges; every endpoint is tested with real data"), "turbo",
            listOf(o("turbo", "توربو", "Turbo"), o("balanced", "متعادل", "Balanced"), o("full", "کامل", "Full"), o("stealth", "مخفی", "Stealth"), o("guaranteed", "تضمینی", "Guaranteed")),
            showIf = listOf(on("endpointMode", "auto"))),
        Field("endpoint", FieldKind.Text, L("IP:پورت", "IP:port"), L("مثلاً 162.159.199.2:443", "e.g. 162.159.199.2:443"), "",
            placeholder = "162.159.199.2:443", showIf = listOf(on("endpointMode", "manual"))),
        Field("sni", FieldKind.List, L("SNI", "SNI"), L("به ترتیب امتحان می‌شوند تا یکی جواب دهد", "Tried in order until one answers"),
            "chatgpt.com\nwww.chess.com\nauth.vercel.com\nhcaptcha.com", placeholder = "example.com", showIf = listOf(on("method", *MASQUE))),
        Field("license", FieldKind.Text, L("کلید WARP+ (اختیاری)", "WARP+ key (optional)"),
            L("خالی = حساب رایگان خودکار ساخته می‌شود", "Empty = a free account is created automatically"), "", placeholder = "xxxxxxxx-xxxxxxxx-xxxxxxxx"),
        Field("learn", FieldKind.Toggle, L("به‌خاطر سپردن مسیر هر شبکه", "Remember the route per network"),
            L("مسیر موفق هر Wi-Fi یا اپراتور اول امتحان می‌شود", "The route that worked on each Wi-Fi / operator is tried first"), "true"),
        Field("forgetRoutes", FieldKind.Action, L("پاک کردن مسیرهای یادگرفته", "Forget learned routes"), showIf = listOf(on("learn", "true"))),
        Field("resetAccount", FieldKind.Action, L("ساخت دوباره حساب وارپ", "Create a new WARP account"),
            L("اگر حساب فعلی کار نکرد؛ اتصال بعدی حساب تازه می‌سازد", "If the current account misbehaves; the next connect registers a new one"), section = "conn"),
        // Connection
        Field("ipVersion", FieldKind.Choice, L("نوع آدرس نقطه اتصال", "Endpoint address type"),
            L("اگر IPv6 جواب ندهد، خودکار با IPv4 ادامه می‌دهد", "If IPv6 does not answer, it continues on IPv4 automatically"), "v4",
            listOf(o("v4", "IPv4"), o("v6", "IPv6"), o("both", "هر دو", "Both")), section = "conn"),
        Field("tunnelV6", FieldKind.Toggle, L("IPv6 داخل تونل", "IPv6 inside the tunnel"), null, "false", section = "conn"),
        Field("mtu", FieldKind.Number, L("MTU", "MTU"), L("اگر سایت‌ها نیمه باز شدند کمترش کنید", "Lower it if pages half-load"), "1420", section = "conn", placeholder = "1420",
            showIf = listOf(on("method", "wireguard"))),
        Field("mtuMasque", FieldKind.Number, L("MTU", "MTU"), L("اگر سایت‌ها نیمه باز شدند کمترش کنید", "Lower it if pages half-load"), "1280", section = "conn", placeholder = "1280",
            showIf = listOf(on("method", *MASQUE))),
        Field("keepalive", FieldKind.Number, L("Keepalive", "Keepalive"), null, "25", section = "conn", placeholder = "25", unit = "s"),
        Field("dns", FieldKind.Text, L("DNS داخل تونل", "DNS inside the tunnel"), L("با کاما جدا کنید", "Comma separated"), "1.1.1.1,1.0.0.1",
            section = "conn", placeholder = "1.1.1.1", showIf = listOf(on("method", *MASQUE))),
        Field("chain", FieldKind.Choice, L("زنجیره", "Chain"), L("وارپ از داخل کانفیگ انتخاب‌شده ایکسری", "WARP dialed through your selected Xray config"), "off",
            listOf(o("off", "فقط وارپ", "WARP only"), o("xray", "از داخل ایکسری", "Inside Xray config")), section = "conn", showIf = listOf(on("method", "wireguard"))),
        // Obfuscation
        Field("fragment", FieldKind.Toggle, L("تکه‌تکه کردن ClientHello", "TLS record fragmentation"),
            L("گزارش‌ها از ایران: معمولاً بدون آن بهتر است", "Reports from Iran: usually better off"), "false", section = "obfs", showIf = listOf(on("method", "masque_h2"))),
        Field("fragLen", FieldKind.Text, L("طول تکه‌ها", "Length"), null, "8-64", section = "obfs", placeholder = "8-64", unit = "B",
            showIf = listOf(on("method", "masque_h2"), on("fragment", "true"))),
        Field("fragInt", FieldKind.Text, L("فاصله تکه‌ها", "Interval"), null, "5-20", section = "obfs", placeholder = "5-20", unit = "ms",
            showIf = listOf(on("method", "masque_h2"), on("fragment", "true"))),
        Field("quicNoise", FieldKind.Number, L("بسته‌های STUN قبل از QUIC", "STUN packets before QUIC"),
            L("جریان مثل تماس WebRTC شروع می‌شود؛ ۰ = خاموش", "The flow starts like a WebRTC call; 0 = off"), "2", section = "obfs", placeholder = "2",
            showIf = listOf(on("method", "masque_h3"))),
        Field("obfs", FieldKind.Choice, L("مبهم‌سازی", "Obfuscation"),
            L("بسته‌های بی‌معنی قبل از دست‌دادن WireGuard؛ وایرگارد ساده در ایران معمولاً داده رد نمی‌کند", "Junk packets before the WireGuard handshake; plain WireGuard usually passes no data in Iran"), "engine",
            listOf(o("engine", "پیش‌فرض موتور (پیشنهادی)", "Engine default (recommended)"), o("light", "سبک", "Light"), o("balanced", "متعادل", "Balanced"),
                o("heavy", "شدید", "Heavy"), o("off", "خاموش — وایرگارد ساده", "Off — plain WireGuard")),
            showIf = listOf(on("method", "wireguard"))),
    )

    // ------------------------------------------------------------------ Lantern

    private val lantern = listOf(
        Field("country", FieldKind.Choice, L("کشور", "Country"),
            L("کشورهایی که لنترن واقعاً سرور دارد؛ فهرست بعد از اولین اتصال از لنترن گرفته می‌شود", "Countries Lantern really has servers in; the list comes from Lantern after the first connection"), "",
            listOf(o("", "خودکار", "Auto")), vertical = true),
        Field("onFail", FieldKind.Choice, L("اگر کشور انتخابی وصل نشد", "If the chosen country does not connect"), null, "ask",
            listOf(o("ask", "از من بپرس", "Ask me"), o("auto", "کشور دیگر خودکار", "Another country automatically"))),
        Field("quota", FieldKind.Info, L("حجم رایگان", "Free data")),
        Field("howItWorks", FieldKind.Note, L("این چطور کار می‌کند", "How this works"),
            L("لنترن با حساب رایگان خودش وصل می‌شود و سرورش را خودش انتخاب می‌کند، مگر کشوری انتخاب کنید. اگر سرورهای آن کشور وصل نشوند، با «از من بپرس» پیامی می‌بینید و کشور و هسته هیچ‌وقت خودبه‌خود عوض نمی‌شوند؛ با «کشور دیگر خودکار» لنترن خودش کشور دیگری را امتحان می‌کند. «حجم رایگان» همان چیزی است که سرور لنترن برای این دستگاه گزارش می‌دهد.",
              "Lantern connects with its own free account and picks its server itself unless you choose a country. If that country's servers do not connect, «Ask me» shows a prompt and never switches the country or the core by itself; «Another country automatically» lets Lantern try another country. «Free data» is what Lantern's server reports for this device.")),
        Field("smartRouting", FieldKind.Toggle, L("مسیریابی هوشمند لنترن", "Lantern smart routing"),
            L("فقط سایت‌های فیلترشده از پراکسی می‌روند", "Only blocked sites go through the proxy"), "false"),
        Field("adBlock", FieldKind.Toggle, L("مسدودسازی تبلیغات لنترن", "Lantern ad blocking"), null, "false"),
        Field("telemetry", FieldKind.Toggle, L("ارسال آمار به لنترن", "Send telemetry to Lantern"), null, "false"),
        Field("resetLantern", FieldKind.Action, L("ساخت دوباره حساب رایگان", "Create a new free account")),
    )

    // ------------------------------------------------------------------ Geph

    private val geph = listOf(
        Field("account", FieldKind.Info, L("حساب گپ", "Geph account")),
        Field("guestLogin", FieldKind.Action, L("ورود مهمان گپ", "Geph guest sign-in"),
            L("حساب رایگان با ثبت‌نام خود گپ (حل معمای کاری، بدون ایمیل)", "Free account with Geph's own sign-up (proof-of-work, no email)")),
        Field("logout", FieldKind.Action, L("خروج / تعویض حساب گپ", "Sign out / switch Geph account"),
            L("حساب ذخیره‌شده پاک می‌شود؛ ورود مهمان بعدی حساب تازه می‌سازد", "Clears the saved account; the next guest sign-in creates a new one")),
        Field("exit", FieldKind.Choice, L("لوکیشن خروجی", "Exit location"),
            L("کشورهای خروجی رایگان گپ؛ عدد پینگ مستقیم تا بهترین سرور آن کشور است", "Geph's free exit countries; the number is the direct ping to that country's best server"), "",
            listOf(o("", "خودکار (بهترین خروجی)", "Auto (best exit)")), vertical = true),
        Field("refreshServers", FieldKind.Action, L("به‌روزرسانی فهرست کشورها و پینگ", "Refresh countries and ping")),
    )

    // ------------------------------------------------------------------ Foxx (Arman VPN core: Mozilla's VPN network)

    private val foxx = listOf(
        Field("signIn", FieldKind.Action, L("ورود به حساب Firefox", "Sign in to Firefox account"),
            L("صفحه خود موزیلا؛ کد یا کپچا را خودتان وارد می‌کنید", "Mozilla's own page; you enter any code or CAPTCHA yourself")),
        Field("account", FieldKind.Info, L("حساب‌ها", "Accounts")),
        Field("manage", FieldKind.Action, L("حساب‌ها، سرور، WARP و تنظیمات Foxx", "Accounts, server, WARP and Foxx settings"),
            L("اولویت و روشن/خاموش حساب‌ها، سرور با پینگ، روش ورود، انتقال، فرگمنت، رله، DNS، WARP خود Foxx", "Account priority and on/off, servers with ping, sign-in route, transport, fragment, relay, DNS, Foxx's own WARP")),
    )

    // ------------------------------------------------------------------ Aether «اتر» (Cloudflare WARP through the Aether engine)

    private val aether = listOf(
        Field("protocol", FieldKind.Choice, L("حالت", "Mode"),
            L("خودکار: اول برنده قبلی، بعد H3 با گیت‌وی ثابت، همان با کمک‌دست‌دادن DE، HTTP/2 با فرگمنت، گول با NAT64",
              "Auto: last winner first, then H3 with a fixed gateway, the same through the DE handshake helper, HTTP/2 with fragment, gool with NAT64"), "auto",
            listOf(o("auto", "خودکار", "Auto"), o("masque", "MASQUE"), o("gool", "گول (وایرگارد در MASQUE)", "Gool (WireGuard in MASQUE)"),
                o("mim", "MASQUE در MASQUE", "MASQUE in MASQUE"), o("wg", "وایرگارد", "WireGuard"))),
        Field("transport", FieldKind.Choice, L("انتقال", "Transport"), null, "h3",
            listOf(o("h3", "HTTP/3 (QUIC)"), o("h2", "HTTP/2 (TCP)")), showIf = listOf(on("protocol", "masque", "gool", "mim"))),
        Field("handshakeVia", FieldKind.Text, L("کمک‌دست‌دادن (Handshake Helper)", "Handshake Helper"),
            L("دست‌دادن HTTP/3 از کشوری دیگر (مثل DE) یا از طریق socks5:// خودتان؛ با HTTP/2 و IPv6 خاموش است. کشور به Psiphon نیاز دارد که در این نسخه نیست",
              "Make the HTTP/3 handshake from another country (e.g. DE) or through your own socks5:// proxy; off with HTTP/2 and IPv6. A country needs Psiphon, which this build lacks"),
            "", placeholder = "DE", showIf = listOf(on("protocol", "masque", "gool", "mim"), on("transport", "h3"), on("ip", "v4", "both"))),
        Field("sni", FieldKind.Text, L("SNI دست‌دادن", "Handshake SNI"),
            L("یک نام از فهرست زیر، یا auto تا موتور خودش انتخاب کند", "One name from the list below, or auto to let the engine pick"),
            "android.chat.openai.com", placeholder = "auto", showIf = listOf(on("protocol", "auto", "masque", "gool", "mim"))),
        Field("sniList", FieldKind.List, L("فهرست SNI", "SNI list"), L("یکی در هر خط؛ اضافه یا حذف کنید", "One per line; add or remove"),
            AetherOptions.DEFAULT_SNIS.joinToString("\n"), showIf = listOf(on("protocol", "auto", "masque", "gool", "mim"))),
        Field("sniRotate", FieldKind.Toggle, L("چرخش SNI بعد از شکست", "Rotate SNI on failure"),
            L("هر تلاش ناموفق با نام بعدی فهرست دوباره امتحان می‌شود", "Each failed attempt is retried with the next name of the list"), "true",
            showIf = listOf(on("protocol", "auto", "masque", "gool", "mim"))),
        Field("resetSni", FieldKind.Action, L("بازگردانی فهرست SNI", "Reset SNI list"), showIf = listOf(on("protocol", "auto", "masque", "gool", "mim"))),
        Field("scan", FieldKind.Choice, L("اسکن گیت‌وی", "Gateway scan"), null, "turbo",
            listOf(o("turbo", "سریع", "Turbo"), o("balanced", "متعادل", "Balanced"), o("thorough", "کامل", "Thorough"),
                o("verified", "فقط تأییدشده", "Verified"), o("ironclad", "با درخواست واقعی", "Ironclad (real request)")),
            showIf = listOf(on("protocol", "masque", "gool", "mim", "wg"))),
        Field("ip", FieldKind.Choice, L("نسخه IP", "IP version"), null, "v4",
            listOf(o("v4", "IPv4"), o("v6", "IPv6"), o("both", "هر دو", "Both")), showIf = listOf(on("protocol", "masque", "gool", "mim", "wg"))),
        Field("noize", FieldKind.Choice, L("مبهم‌سازی", "Obfuscation"), null, "firewall",
            listOf(o("", "پیش‌فرض موتور", "Engine default"), o("off", "خاموش", "Off"), o("light", "سبک", "Light"),
                o("firewall", "فایروال", "Firewall"), o("balanced", "متعادل", "Balanced"), o("gfw", "سخت (GFW)", "Strict (GFW)"),
                o("aggressive", "شدید", "Aggressive")), showIf = listOf(on("protocol", "masque", "gool", "mim", "wg"))),
        Field("opener", FieldKind.Choice, L("بازکننده HTTP/3", "HTTP/3 opener"), L("بسته‌ای که پیش از هر دست‌دادن QUIC می‌رود", "What goes ahead of each QUIC handshake"), "",
            listOf(o("", "پیش‌فرض موتور", "Engine default"), o("auto", "خودکار", "Auto"), o("stun", "STUN"), o("quic-v2", "QUIC v2"), o("off", "خاموش", "Off")),
            showIf = listOf(on("protocol", "auto", "masque", "gool", "mim"), on("transport", "h3"))),
        Field("fragment", FieldKind.Toggle, L("فرگمنت سلام TLS", "Fragment the TLS hello"), L("فقط HTTP/2", "HTTP/2 only"), "false",
            showIf = listOf(on("protocol", "masque", "gool", "mim"), on("transport", "h2"))),
        Field("ech", FieldKind.Choice, L("ECH", "ECH"), L("سلام رمزشده؛ بدون کلید وصل نمی‌شود", "Encrypted Client Hello; without a key it does not connect"), "",
            listOf(o("", "خاموش", "Off"), o("auto", "خودکار", "Auto")), showIf = listOf(on("protocol", "auto", "masque", "gool", "mim"))),
        Field("nat64", FieldKind.Choice, L("خروجی NAT64 گول", "Gool NAT64 exit"), null, "auto",
            listOf(o("auto", "خودکار", "Auto"), o("US", "US"), o("FI", "FI"), o("GB", "GB"), o("NL", "NL")), showIf = listOf(on("protocol", "auto", "gool"))),
        Field("peer", FieldKind.Text, L("گیت‌وی دستی", "Manual gateway"), L("ip:port — خالی = اسکن", "ip:port — empty = scan"), "", placeholder = "162.159.199.2:4443",
            showIf = listOf(on("protocol", "masque", "gool", "mim", "wg"))),
        Field("startupSecs", FieldKind.Number, L("سقف زمان راه‌اندازی", "Startup cap"), L("برای هر تلاش", "Per attempt"), "20", placeholder = "20", unit = "s"),
        Field("quickReconnect", FieldKind.Toggle, L("اتصال سریع با گیت‌وی قبلی", "Quick reconnect to last gateway"), null, "true"),
        Field("dns", FieldKind.Text, L("DNS داخل تونل", "DNS inside the tunnel"), null, "1.1.1.1,1.0.0.1", placeholder = "1.1.1.1,1.0.0.1"),
        Field("about", FieldKind.Note, L("اتر", "Aether"),
            L("موتور Aether (مجوز AGPL-3.0، نسخه arman-org v2.5.0) وارپ کلودفلر را روی پورت محلی خودش (۱۰۸۹۰) می‌دهد؛ پینگ، خروجی و حجم در خانه نشان داده می‌شود. فقط وقتی خودش یا «هوشمند» انتخاب شود اجرا می‌شود.",
              "The Aether engine (AGPL-3.0, arman-org build v2.5.0) serves Cloudflare WARP on its own local port (10890); ping, exit and data show on Home. It runs only when it or «Auto» is chosen.")),
        Field("resetAether", FieldKind.Action, L("ساخت دوباره هویت وارپ اتر", "Create a new Aether WARP identity")),
    )

    // ------------------------------------------------------------------ Auto

    private val autoOrder = listOf(
        Field("order", FieldKind.Order, L("ترتیب امتحان هسته‌ها", "Order of cores to try"),
            L("نگه دارید و بکشید تا جابه‌جا شود", "Long-press and drag to reorder"), "xray\nwarp\nlantern\ngeph\naether"),
        Field("timeout", FieldKind.Number, L("مهلت هر تلاش", "Timeout per attempt"),
            L("بعد از این مدت هسته بعدی امتحان می‌شود", "After this the next core is tried"), "12", placeholder = "12", unit = "s"),
    )

    /** Per-core «fallback via WARP»: on a direct-connect timeout, retry with this core dialed through WARP. */
    private val warpFallback = Field(
        "warpFallback", FieldKind.Toggle, L("پشتیبان از راه وارپ", "Fallback via WARP"),
        L("اگر اتصال مستقیم در مهلت وصل نشد، خودکار از داخل وارپ دوباره امتحان می‌شود", "If the direct connection times out, retry automatically chained through WARP"),
        "false",
    )

    fun fields(coreId: String): List<Field> = when (coreId) {
        "auto" -> autoOrder
        "xray" -> xray.take(2) + warpFallback + xray.drop(2)
        "warp" -> warp
        "lantern" -> lantern
        "geph" -> geph
        "mozilla" -> foxx
        "aether" -> aether
        else -> emptyList()
    }

    fun sections(coreId: String): List<Section> = when (coreId) {
        "xray" -> xraySections
        "warp" -> warpSections
        else -> emptyList()
    }

    fun visible(fields: List<Field>, value: (Field) -> String): List<Field> = fields.filter { f ->
        f.showIf.all { (k, allowed) ->
            val other = fields.firstOrNull { it.key == k } ?: return@all true
            value(other) in allowed
        }
    }

    /** All values of a core with defaults filled in. */
    fun values(coreId: String, saved: Map<String, String>?): Map<String, String> =
        fields(coreId).filter { it.kind != FieldKind.Action && it.kind != FieldKind.Info && it.kind != FieldKind.Note }.associate { it.key to (saved?.get(it.key) ?: it.default) }

    /**
     * build.8 saved every default along with any edit of a sheet. Two of those defaults were proven not to work
     * on the user's network (remote DoH, WARP over MASQUE HTTP/2); once, they are dropped so the new defaults apply.
     */
    fun migrateBuild9(all: Map<String, Map<String, String>>): Map<String, Map<String, String>> = all.mapValues { (id, m) ->
        when (id) {
            "xray" -> if (m["dnsRemote"] == "https://1.1.1.1/dns-query") m - "dnsRemote" else m
            "warp" -> if (m["method"] == "masque_h2") m - "method" else m
            else -> m
        }
    }
}

/**
 * build.12: WARP scan modes renamed (fast → turbo, deep → full), the old noise toggle became «مبهم‌سازی»
 * (off stays off), and the WireGuard MTU default moved to 1420 (a saved 1280 was the old default).
 */
fun CoreSettingsSchema.migrateBuild12(all: Map<String, Map<String, String>>): Map<String, Map<String, String>> = all.mapValues { (id, m) ->
    if (id != "warp") return@mapValues m
    val out = m.toMutableMap()
    when (out["scan"]) { "fast" -> out["scan"] = "turbo"; "deep" -> out["scan"] = "full" }
    if (out.remove("noise") == "false") out["obfs"] = "off"
    if (out["mtu"] == "1280") out.remove("mtu")
    out
}

val Context.coreSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "core_settings")

/** Saves each core's edited values as one JSON string in DataStore (key core_<id>). */
class CoreSettingsStore(private val ds: DataStore<Preferences>, private val scope: CoroutineScope) {
    private fun keyOf(id: String) = stringPreferencesKey("core_$id")

    fun load(onLoaded: (Map<String, Map<String, String>>) -> Unit) {
        scope.launch {
            val prefs = ds.data.first()
            val out = mutableMapOf<String, Map<String, String>>()
            prefs.asMap().forEach { (k, v) ->
                if (k.name.startsWith("core_") && v is String) {
                    runCatching {
                        val o = JSONObject(v)
                        out[k.name.removePrefix("core_")] = o.keys().asSequence().associateWith { o.getString(it) }
                    }
                }
            }
            val migKey = stringPreferencesKey("migrated_build9")
            if (prefs[migKey] == null) {
                val migrated = CoreSettingsSchema.migrateBuild9(out)
                ds.edit { p ->
                    for ((id, m) in migrated) if (m != out[id]) p[keyOf(id)] = JSONObject(m as Map<*, *>).toString()
                    p[migKey] = "1"
                }
                out.putAll(migrated)
            }
            val mig12 = stringPreferencesKey("migrated_build12")
            if (prefs[mig12] == null) {
                val migrated = CoreSettingsSchema.migrateBuild12(out)
                ds.edit { p ->
                    for ((id, m) in migrated) if (m != out[id]) {
                        if (m.isEmpty()) p.remove(keyOf(id)) else p[keyOf(id)] = JSONObject(m as Map<*, *>).toString()
                    }
                    p[mig12] = "1"
                }
                out.putAll(migrated)
            }
            onLoaded(out)
        }
    }

    fun save(id: String, values: Map<String, String>?) {
        scope.launch {
            ds.edit { p ->
                if (values.isNullOrEmpty()) p.remove(keyOf(id)) else p[keyOf(id)] = JSONObject(values).toString()
            }
        }
    }
}
