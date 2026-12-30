package app.boltx.data

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.boltx.ui.Lang
import org.json.JSONArray
import org.json.JSONObject

/** A VPN core shown in the Protocols tab. [attached] = a real engine ships in this build; others show «به‌زودی». */
data class Core(
    val id: String,
    val nameFa: String,
    val nameEn: String,
    val mark: String,       // monogram, used only when the project publishes no logo
) {
    val attached: Boolean get() = id in app.boltx.vpn.Plan.attached
}

object Cores {
    val all = listOf(
        Core("auto", "هوشمند", "Auto", "A"),
        Core("xray", "ایکسری", "Xray", "X"),
        Core("warp", "وارپ", "WARP", "W"),
        Core("lantern", "لنترن", "Lantern", "L"),
        Core("psiphon", "سایفون", "Psiphon", "P"),
        Core("khorshid", "شیر و خورشید", "Shir-o-Khorshid", "☀"),
        Core("aether", "اتر", "Aether", "Æ"),
        Core("masque", "مسک", "MASQUE", "M"),
        Core("tor", "تور", "Tor", "T"),
        Core("amneziawg", "امنزیا", "AmneziaWG", "Am"),
        Core("wireguard", "وایرگارد", "WireGuard", "WG"),
        Core("proton", "پروتون", "Proton", "Pr"),
        Core("windscribe", "ویندسکرایب", "Windscribe", "Ws"),
        Core("mozilla", "فاکس", "Foxx", "F"),
        Core("geph", "گپ", "Geph", "G"),
        Core("openrung", "اوپن‌رانگ", "OpenRung", "OR"),
        Core("urnetwork", "یو‌آر‌نتورک", "URnetwork", "UR"),
        Core("belnet", "بل‌نت", "BelNet", "B"),
        Core("telegram", "پراکسی تلگرام", "Telegram proxy", "TG"),
        Core("opera", "پراکسی اپرا", "Opera proxy", "Op"),
        Core("vpngate", "وی‌پی‌ان گیت", "VPN Gate", "VG"),
        Core("singbox", "سینگ‌باکس", "sing-box", "sb"),
        Core("dnstt", "تونل DNS", "DNSTT", "DNS"),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.first()
}

enum class ConnState { Idle, Connecting, Connected }

/** Starts / stops the real VPN. Null in screenshot tests, where the UI falls back to a demo flow. */
interface Engine {
    fun connect(coreId: String)
    fun disconnect()
}

/** An Xray subscription: its name is the group tab in the Xray list. */
data class Subscription(
    val name: String, val url: String, val updatedAt: Long = 0,
    /** From the provider's response headers when it sends them: profile-title and subscription-userinfo. */
    val title: String = "", val used: Long = -1, val total: Long = -1, val expire: Long = 0,
) {
    companion object {
        /** profile-title (plain or "base64:...") and subscription-userinfo ("upload=..; download=..; total=..; expire=.."). */
        fun withHeaders(s: Subscription, h: Map<String, String>): Subscription {
            fun hv(k: String) = h.entries.firstOrNull { it.key.equals(k, true) }?.value?.trim()
            val title = hv("profile-title")?.let { t -> if (t.startsWith("base64:", true)) XrayLinkParser.b64(t.substring(7)) ?: "" else t }.orEmpty()
            val info = hv("subscription-userinfo")?.split(';')?.associate { it.substringBefore('=').trim().lowercase() to it.substringAfter('=').trim() }.orEmpty()
            fun n(k: String) = info[k]?.toBigDecimalOrNull()?.toLong()
            val up = n("upload"); val down = n("download")
            return s.copy(
                title = title.trim(),
                used = if (up != null || down != null) (up ?: 0) + (down ?: 0) else -1,
                total = n("total") ?: -1,
                expire = n("expire") ?: 0,
            )
        }
    }
}

/** A downloaded subscription: its body and the response headers. */
data class Fetched(val body: String, val headers: Map<String, String> = emptyMap())

/** Network work the Xray tab needs (real implementations in MainActivity; null in screenshot tests). */
interface XrayTools {
    /** Real delay through Xray (ms, or -1) for each server, reported as it finishes. */
    fun delayTest(servers: List<XrayServer>, onResult: (String, Int) -> Unit, onDone: () -> Unit)
    /** Plain TCP connect time to host:port. */
    fun tcping(servers: List<XrayServer>, onResult: (String, Int) -> Unit, onDone: () -> Unit)
    /** Downloads a subscription body (directly, or through the tunnel when connected). */
    fun fetch(url: String, onDone: (Result<Fetched>) -> Unit)
}

/** UI state for the shell. Settings persist in SharedPreferences when available (null in screenshot tests). */
class AppState(
    private val prefs: SharedPreferences? = null,
    private val coreStore: CoreSettingsStore? = null,
) {
    /** Core whose settings sheet is open (null = closed). */
    var settingsCoreId by mutableStateOf<String?>(null)

    /** Edited per-core values (only what differs from the schema defaults is kept). */
    val coreSettings = mutableStateMapOf<String, Map<String, String>>()

    /** Read-only info shown next to action rows, e.g. "warp/forgetRoutes" -> "3". */
    val coreInfo = mutableStateMapOf<String, String>()

    /** Options that come from an engine at runtime (Lantern's server list), by "core/key". */
    val dynamicOptions = mutableStateMapOf<String, List<Opt>>()

    /** Handles Action rows of the settings sheets (MainActivity). */
    var onCoreAction: ((core: String, key: String) -> Unit)? = null
    /** BoltX's native Foxx screens, and whether the Foxx core has a Firefox account (Home shows a sign-in button without one). */
    val foxx = FoxxUi()
    var foxxHasAccount by mutableStateOf(true)
    /** Lantern: country code whose servers did not connect while «اگر کشور انتخابی وصل نشد» = «از من بپرس» (shows the prompt). */
    var lanternPrompt by mutableStateOf<String?>(null)
    /** Lantern settings for the next connect only (the prompt's «این بار کشور خودکار»); the saved choice stays. */
    var lanternOnce: Map<String, String> = emptyMap()

    init {
        coreStore?.load { loaded -> loaded.forEach { (k, v) -> if (k !in coreSettings) coreSettings[k] = v } }
    }

    fun coreValue(coreId: String, f: Field): String = coreSettings[coreId]?.get(f.key) ?: f.default

    fun setCoreValue(coreId: String, f: Field, v: String) {
        val cur = coreSettings[coreId].orEmpty().toMutableMap()
        if (v == f.default) cur.remove(f.key) else cur[f.key] = v
        if (cur.isEmpty()) coreSettings.remove(coreId) else coreSettings[coreId] = cur
        coreStore?.save(coreId, cur)
    }

    fun resetCore(coreId: String) {
        coreSettings.remove(coreId)
        coreStore?.save(coreId, null)
    }

    fun isCoreCustomized(coreId: String) = !coreSettings[coreId].isNullOrEmpty()

    var lang by mutableStateOf(if (prefs?.getString("lang", "fa") == "en") Lang.EN else Lang.FA)
        private set
    var conn by mutableStateOf(ConnState.Idle)
    var coreId by mutableStateOf(prefs?.getString("core", "auto") ?: "auto")
        private set
    var flagBackground by mutableStateOf(prefs?.getBoolean("flagBg", true) ?: true)
        private set
    var bypassIran by mutableStateOf(prefs?.getBoolean("bypassIr", true) ?: true)
        private set
    var smartAuto by mutableStateOf(prefs?.getBoolean("smartAuto", true) ?: true)
        private set

    val xrayServers = mutableStateListOf<XrayServer>()
    val subscriptions = mutableStateListOf<Subscription>()
    var selectedServerId by mutableStateOf<String?>(null)

    // Live stats (from BoltVpnService when connected; demo values in screenshot tests).
    var livePing by mutableStateOf(0)
    val speedHistory = mutableStateListOf<Float>()
    /** Latest download rate in bytes/s (display only). */
    var liveRx by mutableStateOf(0L)
    var exitIp by mutableStateOf<String?>(null)
    /** Exit country reported by the real IP check while connected. */
    var liveCountry by mutableStateOf<String?>(null)
    var connectedVia by mutableStateOf<String?>(null)
    /** Core actually carrying traffic (e.g. "warp" when Auto picked WARP) and the core the user launched. */
    var connectedCore by mutableStateOf<String?>(null)
    var launchedCore by mutableStateOf<String?>(null)
    /** What the engine is doing while connecting, and how the winning route was reached. */
    var connectDetail by mutableStateOf<String?>(null)
    var connectedRoute by mutableStateOf<String?>(null)
    var connectMs by mutableStateOf<Long?>(null)
    /** When the connection came up (0 = unknown), and bytes down / up through the tunnel since then. */
    var connectedAt by mutableStateOf(0L)
    var rxTotal by mutableStateOf(0L)
    var txTotal by mutableStateOf(0L)
    /** Last connect problem or notice to show under the orb (Persian/English already resolved by the caller). */
    var notice by mutableStateOf<String?>(null)
    var engine: Engine? = null
    var tools: XrayTools? = null
    var testing by mutableStateOf(false)
    var updatingSubs by mutableStateOf(false)

    /** Flag shown on Home: only the real exit country while connected (no flag otherwise). */
    val shownCountry: String? get() = if (conn == ConnState.Connected) liveCountry else null

    val selectedServer: XrayServer? get() = xrayServers.firstOrNull { it.id == selectedServerId }

    fun toggleConnection() {
        val e = engine
        if (e == null) { // demo flow (screenshot tests)
            conn = if (conn == ConnState.Idle) ConnState.Connecting else ConnState.Idle
            if (conn == ConnState.Idle) { livePing = 0; speedHistory.clear() }
            return
        }
        notice = null
        if (conn == ConnState.Idle) { launchedCore = coreId; e.connect(coreId) } else e.disconnect()
    }

    private fun put(block: SharedPreferences.Editor.() -> Unit) { prefs?.edit()?.apply { block(); apply() } }

    fun setLanguage(l: Lang) { lang = l; put { putString("lang", if (l == Lang.EN) "en" else "fa") } }
    fun selectCore(id: String) { coreId = id; put { putString("core", id) } }
    fun setFlagBg(v: Boolean) { flagBackground = v; put { putBoolean("flagBg", v) } }
    fun setBypass(v: Boolean) { bypassIran = v; put { putBoolean("bypassIr", v) } }
    fun setSmart(v: Boolean) { smartAuto = v; put { putBoolean("smartAuto", v) } }

    // ------------------------------------------------------------------ Xray configs

    private fun idFor(raw: String, sub: String?) = "s" + ((sub ?: "") + "\u0000" + raw.trim()).hashCode().toUInt().toString(16)

    private fun withId(s: XrayServer) = s.copy(id = idFor(s.raw, s.subscription))

    init {
        prefs?.getString("xray_subs", null)?.let { saved ->
            runCatching {
                val arr = JSONArray(saved)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    subscriptions += Subscription(o.getString("name"), o.getString("url"), o.optLong("at"),
                        o.optString("title"), o.optLong("used", -1), o.optLong("total", -1), o.optLong("expire"))
                }
            }
        }
        prefs?.getString("xray_servers", null)?.let { saved ->
            runCatching {
                val arr = JSONArray(saved)
                val list = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.getJSONObject(i)
                    XrayLinkParser.parseLine(o.getString("raw"), o.optString("sub").ifBlank { null })?.let(::withId)
                }
                xrayServers.addAll(list.distinctBy { it.id })
            }
        }
        selectedServerId = prefs?.getString("xray_selected", null)?.takeIf { id -> xrayServers.any { it.id == id } }
            ?: xrayServers.firstOrNull()?.id
    }

    private fun saveServers() {
        val arr = JSONArray()
        xrayServers.forEach { arr.put(JSONObject().put("raw", it.raw).put("sub", it.subscription ?: "")) }
        put { putString("xray_servers", arr.toString()) }
    }

    private fun saveSubs() {
        val arr = JSONArray()
        subscriptions.forEach { arr.put(JSONObject().put("name", it.name).put("url", it.url).put("at", it.updatedAt)
            .put("title", it.title).put("used", it.used).put("total", it.total).put("expire", it.expire)) }
        put { putString("xray_subs", arr.toString()) }
    }

    fun selectServer(id: String) { selectedServerId = id; put { putString("xray_selected", id) } }

    fun addServers(list: List<XrayServer>): Int {
        val existing = xrayServers.map { it.id }.toSet()
        val fresh = list.map(::withId).filter { it.id !in existing }.distinctBy { it.id }
        xrayServers.addAll(fresh)
        if (selectedServerId == null) fresh.firstOrNull()?.let { selectServer(it.id) }
        if (fresh.isNotEmpty()) saveServers()
        return fresh.size
    }

    fun removeServer(id: String) {
        xrayServers.removeAll { it.id == id }
        if (selectedServerId == id) selectedServerId = xrayServers.firstOrNull()?.id
        saveServers()
    }

    /** Replaces a config's link (and remark); false if the new link does not parse. */
    fun editServer(id: String, raw: String, remark: String): Boolean {
        val i = xrayServers.indexOfFirst { it.id == id }
        if (i < 0) return false
        val old = xrayServers[i]
        val withRemark = XrayLinkParser.withRemark(raw.trim(), remark.trim())
        val parsed = XrayLinkParser.parseLine(withRemark, old.subscription)?.let(::withId) ?: return false
        if (xrayServers.any { it.id == parsed.id && it.id != id }) return false
        xrayServers[i] = parsed
        if (selectedServerId == id) selectServer(parsed.id)
        saveServers()
        return true
    }

    /** Removes configs whose link (ignoring the remark) appears earlier in the same group; returns how many. */
    fun removeDuplicates(group: String?): Int {
        val seen = HashSet<String>()
        val drop = xrayServers.filter { inGroup(it, group) && !seen.add(XrayLinkParser.identity(it.raw)) }.map { it.id }.toSet()
        if (drop.isEmpty()) return 0
        xrayServers.removeAll { it.id in drop }
        if (selectedServerId in drop) selectedServerId = xrayServers.firstOrNull()?.id
        saveServers()
        return drop.size
    }

    /** Removes configs that timed out in the last test; returns how many. */
    fun removeInvalid(group: String?): Int {
        val drop = xrayServers.filter { inGroup(it, group) && (it.pingMs ?: it.tcpMs ?: 0) == -1 }.map { it.id }.toSet()
        if (drop.isEmpty()) return 0
        xrayServers.removeAll { it.id in drop }
        if (selectedServerId in drop) selectedServerId = xrayServers.firstOrNull()?.id
        saveServers()
        return drop.size
    }

    /** group: null = all, "" = manual, else a subscription name. */
    fun inGroup(s: XrayServer, group: String?) = when (group) {
        null -> true
        "" -> s.subscription == null
        else -> s.subscription == group
    }

    fun deleteGroup(group: String?) {
        xrayServers.removeAll { inGroup(it, group) }
        if (group != null && group != "") { subscriptions.removeAll { it.name == group }; saveSubs() }
        if (xrayServers.none { it.id == selectedServerId }) selectedServerId = xrayServers.firstOrNull()?.id
        saveServers()
    }

    fun exportGroup(group: String?): String = xrayServers.filter { inGroup(it, group) }.joinToString("\n") { it.raw }

    fun sortByResult(group: String?) {
        fun key(s: XrayServer): Int { val v = s.pingMs ?: s.tcpMs; return if (v == null || v < 0) Int.MAX_VALUE else v }
        val sortedGroup = xrayServers.filter { inGroup(it, group) }.sortedBy(::key)
        val others = xrayServers.filter { !inGroup(it, group) }
        xrayServers.clear(); xrayServers.addAll(sortedGroup + others)
        saveServers()
    }

    private fun updateResult(id: String, f: (XrayServer) -> XrayServer) {
        val i = xrayServers.indexOfFirst { it.id == id }
        if (i >= 0) xrayServers[i] = f(xrayServers[i])
    }

    /** Real delay test through the Xray core (demo values in screenshot tests). */
    fun delayTest(group: String?) {
        val list = xrayServers.filter { inGroup(it, group) }
        val t = tools ?: return mockPingAll()
        if (testing || list.isEmpty()) return
        testing = true
        list.forEach { s -> updateResult(s.id) { it.copy(pingMs = null, tcpMs = null) } }
        t.delayTest(list, { id, ms -> updateResult(id) { it.copy(pingMs = ms) } }, { testing = false })
    }

    fun tcping(group: String?) {
        val list = xrayServers.filter { inGroup(it, group) }
        val t = tools ?: return
        if (testing || list.isEmpty()) return
        testing = true
        list.forEach { s -> updateResult(s.id) { it.copy(pingMs = null, tcpMs = null) } }
        t.tcping(list, { id, ms -> updateResult(id) { it.copy(tcpMs = ms) } }, { testing = false })
    }

    fun testOne(id: String) {
        val s = xrayServers.firstOrNull { it.id == id } ?: return
        val t = tools ?: return
        updateResult(id) { it.copy(pingMs = null, tcpMs = null) }
        t.delayTest(listOf(s), { sid, ms -> updateResult(sid) { it.copy(pingMs = ms) } }, {})
    }

    // ------------------------------------------------------------------ subscriptions

    /** Adds (or renames the URL of) a subscription and downloads it. */
    fun addSubscription(name: String, url: String, onDone: (String) -> Unit) {
        val n = name.trim().ifBlank { url.substringAfter("://").substringBefore('/').take(24) }
        val i = subscriptions.indexOfFirst { it.name == n }
        if (i >= 0) subscriptions[i] = subscriptions[i].copy(url = url.trim()) else subscriptions += Subscription(n, url.trim())
        saveSubs()
        updateSubscription(n, onDone)
    }

    /** Downloads a subscription and replaces its group with what it lists now. */
    fun updateSubscription(name: String, onDone: (String) -> Unit) {
        val sub = subscriptions.firstOrNull { it.name == name } ?: return
        val t = tools ?: return
        updatingSubs = true
        t.fetch(sub.url) { r ->
            updatingSubs = false
            r.onSuccess { res ->
                val list = XrayLinkParser.parseAny(res.body, sub.name).map(::withId).distinctBy { it.id }
                if (list.isEmpty()) { onDone("0"); return@onSuccess }
                val keepSelected = selectedServerId
                xrayServers.removeAll { it.subscription == sub.name }
                xrayServers.addAll(list)
                val i = subscriptions.indexOfFirst { it.name == sub.name }
                if (i >= 0) subscriptions[i] = Subscription.withHeaders(subscriptions[i].copy(updatedAt = System.currentTimeMillis()), res.headers)
                if (xrayServers.none { it.id == keepSelected }) selectedServerId = xrayServers.firstOrNull()?.id
                saveServers(); saveSubs()
                onDone(list.size.toString())
            }.onFailure { onDone("!" + (it.message ?: "error")) }
        }
    }

    /** Demo ping: deterministic pseudo latency (screenshot tests). */
    fun mockPingAll() {
        val updated = xrayServers.map { s ->
            val h = (s.host.hashCode() xor s.port).let { if (it < 0) -it else it }
            s.copy(pingMs = if (h % 7 == 0) -1 else 60 + h % 240)
        }
        xrayServers.clear(); xrayServers.addAll(updated)
    }

    fun seedDemoServers() {
        if (xrayServers.isNotEmpty()) return
        val demo = listOf(
            "vless://00000000-0000-0000-0000-000000000001@de1.example.com:443?type=ws&security=tls&sni=de1.example.com#Germany%20DE-04",
            "vless://00000000-0000-0000-0000-000000000002@nl2.example.com:443?type=grpc&security=reality#Netherlands%20NL-02",
            "trojan://pass@us.example.com:443?type=tcp&security=tls#%F0%9F%87%BA%F0%9F%87%B8%20USA%20fast",
            "vless://00000000-0000-0000-0000-000000000003@tr.example.com:8443?type=xhttp&security=tls#%D8%AA%D8%B1%DA%A9%DB%8C%D9%87%201",
            "ss://YWVzLTI1Ni1nY206cGFzcw@fi.example.com:8388#Finland%20FI-1",
        )
        subscriptions += Subscription("iproxi", "https://example.com/sub")
        addServers(demo.mapNotNull { XrayLinkParser.parseLine(it, "iproxi") })
        addServers(listOf(XrayLinkParser.parseLine("vless://00000000-0000-0000-0000-000000000009@jp.example.com:443?type=tcp&security=reality#Japan%20JP")!!))
        mockPingAll()
    }
}
