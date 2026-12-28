package app.boltx.data

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.boltx.ui.Lang

/** A VPN core shown in the Protocols tab. [attached] = a real engine ships in this build; others show «به‌زودی». */
data class Core(
    val id: String,
    val nameFa: String,
    val nameEn: String,
    val mark: String,       // monogram, used only when the project publishes no logo
    val mockPing: Int?,     // legacy demo latency (screenshot tests only)
) {
    val attached: Boolean get() = id in app.boltx.vpn.Plan.attached
}

object Cores {
    val all = listOf(
        Core("auto", "هوشمند", "Auto", "A", 92),
        Core("xray", "ایکسری", "Xray", "X", 78),
        Core("psiphon", "سایفون", "Psiphon", "P", 135),
        Core("khorshid", "شیر و خورشید", "Shir-o-Khorshid", "☀", 110),
        Core("warp", "وارپ", "WARP", "W", 64),
        Core("lantern", "لنترن", "Lantern", "L", 180),
        Core("aether", "اتر", "Aether", "Æ", 88),
        Core("masque", "مسک", "MASQUE", "M", 96),
        Core("tor", "تور", "Tor", "T", 420),
        Core("amneziawg", "امنزیا", "AmneziaWG", "Am", 71),
        Core("wireguard", "وایرگارد", "WireGuard", "WG", 69),
        Core("proton", "پروتون", "Proton", "Pr", 150),
        Core("windscribe", "ویندسکرایب", "Windscribe", "Ws", 160),
        Core("mozilla", "فاکس", "FoxVPN", "F", null),
        Core("geph", "جف", "Geph", "G", 240),
        Core("openrung", "اوپن‌رانگ", "OpenRung", "OR", 130),
        Core("urnetwork", "یو‌آر‌نتورک", "URnetwork", "UR", 210),
        Core("belnet", "بل‌نت", "BelNet", "B", null),
        Core("telegram", "پراکسی تلگرام", "Telegram proxy", "TG", 120),
        Core("opera", "پراکسی اپرا", "Opera proxy", "Op", 140),
        Core("vpngate", "وی‌پی‌ان گیت", "VPN Gate", "VG", 260),
        Core("singbox", "سینگ‌باکس", "sing-box", "sb", 84),
        Core("dnstt", "تونل DNS", "DNSTT", "DNS", 310),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.first()
}

enum class ConnState { Idle, Connecting, Connected }

/** Starts / stops the real VPN. Null in screenshot tests, where the UI falls back to a demo flow. */
interface Engine {
    fun connect(coreId: String)
    fun disconnect()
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
    var exitCountry by mutableStateOf(prefs?.getString("exit", "de") ?: "de")
        private set
    var flagBackground by mutableStateOf(prefs?.getBoolean("flagBg", true) ?: true)
        private set
    var instaMode by mutableStateOf(prefs?.getBoolean("insta", false) ?: false)
        private set
    var stickyIp by mutableStateOf(prefs?.getBoolean("sticky", false) ?: false)
        private set
    var killSwitch by mutableStateOf(prefs?.getBoolean("kill", false) ?: false)
        private set
    var bypassIran by mutableStateOf(prefs?.getBoolean("bypassIr", true) ?: true)
        private set
    var smartAuto by mutableStateOf(prefs?.getBoolean("smartAuto", true) ?: true)
        private set

    val xrayServers = mutableStateListOf<XrayServer>()
    var selectedServerId by mutableStateOf<String?>(null)

    // Live stats (from BoltVpnService when connected; demo values in screenshot tests).
    var livePing by mutableStateOf(0)
    val speedHistory = mutableStateListOf<Float>()
    var exitIp by mutableStateOf<String?>(null)
    /** Exit country reported by the real IP check (overrides the picked flag while connected). */
    var liveCountry by mutableStateOf<String?>(null)
    var connectedVia by mutableStateOf<String?>(null)
    /** Core actually carrying traffic (e.g. "warp" when Auto picked WARP) and the core the user launched. */
    var connectedCore by mutableStateOf<String?>(null)
    var launchedCore by mutableStateOf<String?>(null)
    /** Last connect problem or notice to show under the orb (Persian/English already resolved by the caller). */
    var notice by mutableStateOf<String?>(null)
    var engine: Engine? = null
    /** Real per-server latency tester for the Xray tab (null in tests -> demo ping). */
    var pinger: ((servers: List<XrayServer>, onResult: (String, Int) -> Unit, onDone: () -> Unit) -> Unit)? = null
    var pinging by mutableStateOf(false)

    /** Flag shown on Home: the real exit country while connected, otherwise the user's pick. */
    val shownCountry: String get() = if (conn == ConnState.Connected) liveCountry ?: exitCountry else exitCountry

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
    fun selectCountry(code: String) { exitCountry = code; put { putString("exit", code) } }
    fun setFlagBg(v: Boolean) { flagBackground = v; put { putBoolean("flagBg", v) } }
    fun setInsta(v: Boolean) { instaMode = v; put { putBoolean("insta", v) } }
    fun setSticky(v: Boolean) { stickyIp = v; put { putBoolean("sticky", v) } }
    fun setKill(v: Boolean) { killSwitch = v; put { putBoolean("kill", v) } }
    fun setBypass(v: Boolean) { bypassIran = v; put { putBoolean("bypassIr", v) } }
    fun setSmart(v: Boolean) { smartAuto = v; put { putBoolean("smartAuto", v) } }

    init {
        // Imported Xray configs persist as raw links (+ subscription name).
        prefs?.getString("xray_servers", null)?.let { saved ->
            runCatching {
                val arr = org.json.JSONArray(saved)
                val list = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.getJSONObject(i)
                    XrayLinkParser.parseLine(o.getString("raw"), o.optString("sub").ifBlank { null })
                }
                xrayServers.addAll(list.distinctBy { it.raw })
            }
        }
        selectedServerId = prefs?.getString("xray_selected", null)?.takeIf { id -> xrayServers.any { it.id == id } }
            ?: xrayServers.firstOrNull()?.id
    }

    private fun saveServers() {
        val arr = org.json.JSONArray()
        xrayServers.forEach { arr.put(org.json.JSONObject().put("raw", it.raw).put("sub", it.subscription ?: "")) }
        put { putString("xray_servers", arr.toString()) }
    }

    fun selectServer(id: String) { selectedServerId = id; put { putString("xray_selected", id) } }

    fun addServers(list: List<XrayServer>): Int {
        val existing = xrayServers.map { it.raw }.toSet()
        val fresh = list.filter { it.raw !in existing }.distinctBy { it.raw }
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

    /** Real ping through Xray when the engine is present, otherwise the demo values. */
    fun pingAll() {
        val p = pinger ?: return mockPingAll()
        if (pinging || xrayServers.isEmpty()) return
        pinging = true
        p(xrayServers.toList(), { id, ms ->
            val i = xrayServers.indexOfFirst { it.id == id }
            if (i >= 0) xrayServers[i] = xrayServers[i].copy(pingMs = ms)
        }, { pinging = false })
    }

    /** Demo ping: deterministic pseudo latency (screenshot tests). */
    fun mockPingAll() {
        val updated = xrayServers.map { s ->
            val h = (s.host.hashCode() xor s.port).let { if (it < 0) -it else it }
            s.copy(pingMs = if (h % 7 == 0) -1 else 60 + h % 240)
        }
        xrayServers.clear(); xrayServers.addAll(updated)
    }

    fun sortByPing() {
        val sorted = xrayServers.sortedBy { if (it.pingMs == null || it.pingMs < 0) Int.MAX_VALUE else it.pingMs }
        xrayServers.clear(); xrayServers.addAll(sorted)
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
        addServers(demo.mapNotNull { XrayLinkParser.parseLine(it, "iproxi") })
        mockPingAll()
    }
}
