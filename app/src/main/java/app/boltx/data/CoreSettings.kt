package app.boltx.data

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

enum class FieldKind { Toggle, Choice, Country, Text, Number, List, Order }

/**
 * One editable setting of a core. Values are stored as strings: "true"/"false" for toggles,
 * newline-joined for lists and orders.
 */
data class Field(
    val key: String,
    val kind: FieldKind,
    val label: L,
    val hint: L? = null,
    val default: String = "",
    val options: List<Opt> = emptyList(),
    val more: Boolean = false,          // shown under «بیشتر»
    val placeholder: String = "",
    val unit: String? = null,
    val showIf: Pair<String, Set<String>>? = null, // visible only when another field has one of these values
)

/** Per-core settings schema with Iran-tuned defaults. Read by vpn/Plan.kt for attached cores (Xray, WARP); UI + persistence only for the rest. */
object CoreSettingsSchema {
    val countries = listOf("auto", "de", "nl", "fi", "se", "gb", "fr", "us", "ca", "tr", "jp", "sg")

    private fun exitCountry(default: String = "auto") = Field(
        "exit", FieldKind.Country, L("کشور خروجی", "Exit country"),
        L("خودکار = سریع‌ترین سرور", "Auto = fastest server"), default,
    )

    private val tls = listOf(
        Field(
            "sni", FieldKind.List, L("SNI", "SNI"),
            L("به ترتیب امتحان می‌شوند؛ اولی پیش‌فرض است", "Tried in order; the first is the default"),
            "chatgpt.com\nwww.speedtest.net\nwww.cloudflare.com", placeholder = "example.com",
        ),
        Field(
            "fp", FieldKind.Choice, L("اثر انگشت TLS", "TLS fingerprint"),
            L("chrome بیشتر از همه در ترافیک عادی گم می‌شود", "chrome blends in with normal traffic best"), "chrome",
            listOf(Opt("chrome", L("chrome", "chrome")), Opt("firefox", L("firefox", "firefox")), Opt("safari", L("safari", "safari")), Opt("random", L("تصادفی", "random"))),
        ),
        Field(
            "fragment", FieldKind.Toggle, L("فرگمنت", "Fragment"),
            L("سلام TLS را تکه‌تکه می‌فرستد تا فیلتر SNI را دور بزند", "Splits the TLS hello to slip past SNI filtering"), "true",
        ),
        Field(
            "dns", FieldKind.Text, L("DNS (DoH)", "DNS (DoH)"),
            L("اگر کند بود https://8.8.8.8/dns-query را امتحان کنید", "If slow, try https://8.8.8.8/dns-query"),
            "https://1.1.1.1/dns-query", placeholder = "https://…/dns-query",
        ),
        Field(
            "fragLen", FieldKind.Text, L("طول تکه‌ها", "Fragment length"),
            L("بایت، به‌صورت بازه", "Bytes, as a range"), "10-20", more = true, placeholder = "10-20", unit = "B",
            showIf = "fragment" to setOf("true"),
        ),
        Field(
            "fragInt", FieldKind.Text, L("فاصله تکه‌ها", "Fragment interval"),
            L("میلی‌ثانیه، به‌صورت بازه", "Milliseconds, as a range"), "10-20", more = true, placeholder = "10-20", unit = "ms",
            showIf = "fragment" to setOf("true"),
        ),
        Field(
            "mux", FieldKind.Toggle, L("Mux", "Mux"),
            L("با Reality و XHTTP خاموش بماند", "Keep off with Reality and XHTTP"), "false", more = true,
        ),
        Field(
            "insecure", FieldKind.Toggle, L("پذیرش گواهی ناامن", "Allow insecure"),
            L("فقط برای سرور با گواهی خودامضا", "Only for servers with a self-signed certificate"), "false", more = true,
        ),
    )

    private fun wg(coreId: String): List<Field> {
        val sample = when (coreId) {
            "warp" -> "162.159.192.1:2408"
            "masque" -> "162.159.198.1:443"
            else -> "1.2.3.4:51820"
        }
        val noise = when (coreId) {
            "warp" -> listOf(
                Field("noise", FieldKind.Toggle, L("نویز", "Noise"), L("بسته‌های بی‌معنی قبل از دست‌دادن؛ در ایران روشن بماند", "Junk packets before the handshake; keep on in Iran"), "true"),
            )
            "amneziawg" -> listOf(
                Field("jc", FieldKind.Number, L("تعداد نویز (Jc)", "Junk count (Jc)"), L("تعداد بسته‌های نویز قبل از دست‌دادن", "Junk packets sent before the handshake"), "4", placeholder = "4"),
                Field("jmin", FieldKind.Number, L("کمترین اندازه (Jmin)", "Min size (Jmin)"), L("بایت", "Bytes"), "40", more = true, placeholder = "40", unit = "B"),
                Field("jmax", FieldKind.Number, L("بیشترین اندازه (Jmax)", "Max size (Jmax)"), L("بایت؛ بزرگ‌تر از Jmin", "Bytes; larger than Jmin"), "70", more = true, placeholder = "70", unit = "B"),
            )
            else -> emptyList()
        }
        return listOf(
            Field(
                "endpointMode", FieldKind.Choice, L("اندپوینت", "Endpoint"),
                L("خودکار: سالم‌ترین IP اسکن و انتخاب می‌شود", "Auto scans for and picks a clean IP"), "auto",
                listOf(Opt("auto", L("خودکار", "Auto")), Opt("manual", L("دستی", "Manual"))),
            ),
            Field(
                "endpoint", FieldKind.Text, L("IP:پورت", "IP:port"), L("مثلاً $sample", "e.g. $sample"), "",
                placeholder = sample, showIf = "endpointMode" to setOf("manual"),
            ),
        ) + noise + listOf(
            Field("mtu", FieldKind.Number, L("MTU", "MTU"), L("اگر سایت‌ها نیمه باز شدند کمترش کنید", "Lower it if pages half-load"), "1280", more = true, placeholder = "1280"),
            Field("dns", FieldKind.Text, L("DNS", "DNS"), L("DNS داخل تونل", "DNS inside the tunnel"), "1.1.1.1", more = true, placeholder = "1.1.1.1"),
            Field("ipv6", FieldKind.Toggle, L("IPv6", "IPv6"), L("بیشتر شبکه‌های ایران IPv6 ندارند", "Most Iranian networks have no IPv6"), "false", more = true),
        )
    }

    private fun psiphonLike(coreId: String): List<Field> {
        val mode = if (coreId == "khorshid") listOf(
            Field(
                "mode", FieldKind.Choice, L("حالت پروتکل", "Protocol mode"),
                L("کاندوییت از راه کاربران داوطلب وصل می‌شود", "Conduit connects through volunteer peers"), "auto",
                listOf(Opt("auto", L("خودکار", "Auto")), Opt("conduit", L("کاندوییت", "Conduit")), Opt("direct", L("مستقیم", "Direct"))),
            ),
        ) else emptyList()
        return listOf(exitCountry()) + mode + listOf(
            Field("cdn", FieldKind.Toggle, L("فرانتینگ CDN", "CDN fronting"), L("ترافیک پشت CDN پنهان می‌شود", "Hides traffic behind a CDN"), "true"),
            Field(
                "fronts", FieldKind.List, L("IPهای فرانت دلخواه", "Custom front IPs"), L("خالی = خودکار", "Empty = automatic"), "",
                more = true, placeholder = "104.16.0.1", showIf = "cdn" to setOf("true"),
            ),
            Field(
                "upstream", FieldKind.Text, L("پراکسی بالادستی (SOCKS)", "Upstream proxy (SOCKS)"),
                L("برای زنجیره کردن با یک هسته دیگر", "For chaining through another core"), "", more = true, placeholder = "127.0.0.1:1080",
            ),
        )
    }

    private val tor = listOf(
        Field(
            "bridge", FieldKind.Choice, L("پل", "Bridges"),
            L("در ایران snowflake و webtunnel بهتر جواب می‌دهند", "snowflake and webtunnel work best in Iran"), "snowflake",
            listOf(
                Opt("none", L("بدون پل", "None")), Opt("obfs4", L("obfs4", "obfs4")), Opt("snowflake", L("snowflake", "snowflake")),
                Opt("webtunnel", L("webtunnel", "webtunnel")), Opt("meek", L("meek", "meek")),
            ),
        ),
        exitCountry(),
        Field(
            "bridges", FieldKind.List, L("خطوط پل دلخواه", "Custom bridge lines"), L("از bridges.torproject.org یا ربات تلگرام تور", "From bridges.torproject.org or Tor's Telegram bot"), "",
            more = true, placeholder = "obfs4 1.2.3.4:443 …", showIf = "bridge" to setOf("obfs4", "webtunnel", "meek", "snowflake"),
        ),
    )

    private val autoOrder = listOf(
        Field(
            "order", FieldKind.Order, L("ترتیب امتحان هسته‌ها", "Order of cores to try"),
            L("نگه دارید و بکشید تا جابه‌جا شود", "Long-press and drag to reorder"),
            listOf("xray", "warp", "khorshid", "psiphon", "singbox", "amneziawg", "masque", "lantern", "tor").joinToString("\n"),
        ),
        Field(
            "timeout", FieldKind.Number, L("مهلت هر تلاش", "Timeout per attempt"),
            L("بعد از این مدت هسته بعدی امتحان می‌شود", "After this the next core is tried"), "8", placeholder = "8", unit = "s",
        ),
    )

    /** Per-core «fallback via WARP»: on a direct-connect timeout, retry with this core dialed through WARP. */
    private val warpFallback = Field(
        "warpFallback", FieldKind.Toggle, L("پشتیبان از راه وارپ", "Fallback via WARP"),
        L("اگر اتصال مستقیم در مهلت وصل نشد، خودکار از داخل وارپ دوباره امتحان می‌شود", "If the direct connection times out, retry automatically chained through WARP"),
        "false",
    )

    fun fields(coreId: String): List<Field> =
        baseFields(coreId) + if (coreId == "auto" || coreId == "warp") emptyList() else listOf(warpFallback)

    private fun baseFields(coreId: String): List<Field> = when (coreId) {
        "auto" -> autoOrder
        "xray", "singbox" -> tls
        "warp", "masque", "amneziawg", "wireguard", "proton", "mozilla" -> wg(coreId)
        "psiphon", "khorshid" -> psiphonLike(coreId)
        "tor" -> tor
        "lantern", "urnetwork", "openrung" -> listOf(exitCountry())
        "opera" -> listOf(
            Field(
                "region", FieldKind.Choice, L("منطقه", "Region"), L("اروپا معمولاً سریع‌تر است", "Europe is usually fastest"), "EU",
                listOf(Opt("EU", L("اروپا", "Europe")), Opt("AS", L("آسیا", "Asia")), Opt("AM", L("آمریکا", "Americas"))),
            ),
            Field("bootstrap", FieldKind.Text, L("DNS راه‌انداز", "Bootstrap DNS"), L("برای پیدا کردن سرورهای اپرا", "Used to find Opera's servers"), "https://1.1.1.1/dns-query", more = true, placeholder = "https://…/dns-query"),
        )
        "windscribe" -> listOf(
            exitCountry(),
            Field(
                "proto", FieldKind.Choice, L("پروتکل", "Protocol"), L("در ایران WStunnel و Stealth بهترند", "WStunnel and Stealth do best in Iran"), "auto",
                listOf(Opt("auto", L("خودکار", "Auto")), Opt("wstunnel", L("WStunnel", "WStunnel")), Opt("stealth", L("Stealth", "Stealth")), Opt("wireguard", L("WireGuard", "WireGuard"))),
            ),
        )
        "vpngate" -> listOf(
            exitCountry(),
            Field(
                "proto", FieldKind.Choice, L("پروتکل", "Protocol"), L("TCP در ایران پایدارتر است", "TCP is steadier in Iran"), "tcp",
                listOf(Opt("tcp", L("OpenVPN TCP", "OpenVPN TCP")), Opt("udp", L("OpenVPN UDP", "OpenVPN UDP"))),
            ),
        )
        "geph" -> listOf(
            exitCountry(),
            Field("bridges", FieldKind.Toggle, L("استفاده از پل", "Use bridges"), L("در ایران روشن بماند", "Keep on in Iran"), "true"),
        )
        "belnet" -> listOf(
            Field("exitNode", FieldKind.Text, L("نود خروجی", "Exit node"), L("خالی = خودکار", "Empty = automatic"), "", placeholder = "exit.bdx"),
            Field("dns", FieldKind.Text, L("DNS", "DNS"), L("DNS داخل شبکه", "DNS inside the network"), "1.1.1.1", more = true, placeholder = "1.1.1.1"),
        )
        "telegram" -> listOf(
            Field("proxies", FieldKind.List, L("پراکسی‌ها", "Proxies"), L("لینک tg://proxy یا t.me/proxy", "tg://proxy or t.me/proxy links"), "", placeholder = "tg://proxy?server=…"),
            Field("fastest", FieldKind.Toggle, L("انتخاب سریع‌ترین", "Pick the fastest"), L("پینگ همه و وصل به بهترین", "Ping all and use the best"), "true"),
        )
        "dnstt" -> listOf(
            Field(
                "resolverType", FieldKind.Choice, L("نوع ریزالور", "Resolver type"), L("DoH از همه پنهان‌تر است", "DoH is the stealthiest"), "doh",
                listOf(Opt("doh", L("DoH", "DoH")), Opt("dot", L("DoT", "DoT")), Opt("udp", L("UDP", "UDP"))),
            ),
            Field("resolver", FieldKind.Text, L("ریزالور", "Resolver"), L("برای UDP مثلاً 8.8.8.8:53", "For UDP e.g. 8.8.8.8:53"), "https://dns.google/dns-query", placeholder = "https://…/dns-query"),
            Field("domain", FieldKind.Text, L("دامنه تونل", "Tunnel domain"), L("زیردامنه NS سرور dnstt", "The dnstt server's NS subdomain"), "", placeholder = "t.example.com"),
            Field("pubkey", FieldKind.Text, L("کلید عمومی سرور", "Server public key"), null, "", more = true, placeholder = "hex"),
        )
        "aether" -> listOf(
            Field("scan", FieldKind.Toggle, L("اسکن اندپوینت", "Endpoint scan"), L("IP سالم کلادفلر را پیدا می‌کند", "Finds a clean Cloudflare IP"), "true"),
            Field("noise", FieldKind.Toggle, L("نویز", "Noise"), L("در ایران روشن بماند", "Keep on in Iran"), "true"),
        )
        else -> listOf(exitCountry())
    }

    fun visible(fields: List<Field>, value: (Field) -> String): List<Field> = fields.filter { f ->
        val cond = f.showIf ?: return@filter true
        val other = fields.firstOrNull { it.key == cond.first } ?: return@filter true
        value(other) in cond.second
    }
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
