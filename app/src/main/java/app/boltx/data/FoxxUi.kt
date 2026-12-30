package app.boltx.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** A Firefox account of the Foxx core (GET /api/accounts). */
data class FoxxAccount(
    val id: String, val email: String, val position: Int, val enabled: Boolean, val active: Boolean,
    val status: String, val reason: String, val unlimited: Boolean, val limitBytes: Long, val remainingBytes: Long,
    val resetAt: String,
) {
    companion object {
        fun list(j: JSONObject): List<FoxxAccount> {
            val a = j.optJSONArray("accounts") ?: JSONArray()
            return List(a.length()) { i ->
                val o = a.getJSONObject(i); val u = o.optJSONObject("usage")
                FoxxAccount(
                    o.optString("id"), o.optString("email").ifBlank { o.optString("name") }, o.optInt("position", i), o.optBoolean("enabled"),
                    o.optBoolean("active"), o.optString("status"), o.optString("reason"),
                    u?.optBoolean("unlimited") == true, u?.optLong("limit_bytes") ?: 0, u?.optLong("remaining_bytes") ?: 0, u?.optString("reset_at").orEmpty(),
                )
            }.sortedBy { it.position }
        }
    }
}

/** A Mozilla VPN location of the Foxx core (GET /api/locations). */
data class FoxxLocation(val code: String, val name: String, val city: String, val recommended: Boolean, val pingMs: Long, val pingError: String) {
    companion object {
        fun list(j: JSONObject): List<FoxxLocation> {
            val a = j.optJSONArray("locations") ?: JSONArray()
            return List(a.length()) { i ->
                val o = a.getJSONObject(i)
                FoxxLocation(o.optString("code"), o.optString("name"), o.optString("city"), o.optBoolean("recommended"), o.optLong("ping_ms"), o.optString("ping_error"))
            }
        }
    }
}

/** The core's WARP test (POST /api/warp/test) and its engine log lines (GET /api/warp). */
data class FoxxWarpTest(val ok: Boolean, val ms: Long, val ip: String, val colo: String, val country: String, val error: String)

/**
 * The Foxx core's settings BoltX shows natively, read from and written back into the core's own config
 * (GET / PUT /api/settings). Every field maps to one real key of the Arman core's config; nothing else is shown.
 */
data class FoxxSettings(
    // Sign-in & control-plane route
    val relayOn: Boolean = false,          // network.api_relay_enabled
    val relayUrl: String = "",             // network.api_relay
    val ech: String = "on",                // network.api_relay_ech: on | require | off
    // Connection to Mozilla
    val transport: String = "h2",          // proxy.transport: h2 | h3 | h1
    val fragment: String = "off",          // network.hello_split: auto | off | sni | first-byte | record
    val ipVersion: String = "auto",        // proxy.ip_version: auto | ipv4 | ipv6 | dual | ipv6_first
    val dns: String = "",                  // dns.servers (one per line)
    val iranRouting: Boolean = true,       // routing.enabled (+ routing.region ir)
    /** routing.warp_other_ports: TCP/UDP to ports Mozilla's proxy refuses (853 DoT, 5222, 8883, …) go through WARP. */
    val warpOtherPorts: Boolean = true,
    // The core's own WARP (Cloudflare MASQUE through the Aether engine), for reaching Mozilla
    val warpMode: String = "auto",         // network.warp_enabled / warp_always / warp_only: auto | always | only | off
    val warpSni: String = "",              // network.warp_sni ("" = automatic)
    val warpEndpoint: String = "",         // network.warp_endpoint ("" = scan)
    val warpTransport: String = "",        // network.warp_transport: "" (HTTP/2) | h3
    val warpNoize: String = "",            // network.warp_noize (HTTP/3 only): "" (engine's, firewall) | off | light | firewall | balanced | gfw | aggressive
    val warpScan: String = "",             // network.warp_scan: "" (turbo) | turbo | balanced | thorough | verified | ironclad
    val warpFingerprint: String = "",      // network.warp_fingerprint: "" (engine's) | chrome | firefox
    val warpWay: String = "",              // network.warp_way: "" (auto) | sni | plain | fragment | fragment-fine
    val warpIp: String = "",               // network.warp_ip: "" (auto) | v4 | v6 | both
    val warpMtu: String = "",              // network.warp_mtu ("" = 1280)
) {
    /** Writes these values into a copy of the core's [config] (unknown keys stay as they were). */
    fun applyTo(config: JSONObject): JSONObject {
        val c = JSONObject(config.toString())
        val net = c.optJSONObject("network") ?: JSONObject().also { c.put("network", it) }
        val proxy = c.optJSONObject("proxy") ?: JSONObject().also { c.put("proxy", it) }
        val dnsJ = c.optJSONObject("dns") ?: JSONObject().also { c.put("dns", it) }
        val routing = c.optJSONObject("routing") ?: JSONObject().also { c.put("routing", it) }
        net.put("api_relay_enabled", relayOn && relayUrl.isNotBlank()).put("api_relay", relayUrl.trim()).put("api_relay_ech", ech)
        proxy.put("transport", transport).put("ip_version", ipVersion)
        net.put("hello_split", fragment)
        val servers = dns.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (servers.isNotEmpty()) dnsJ.put("servers", JSONArray(servers))
        routing.put("enabled", iranRouting)
        routing.put("warp_other_ports", warpOtherPorts)
        if (iranRouting && routing.optString("region").isBlank()) routing.put("region", "ir")
        when (warpMode) {
            "always" -> net.put("warp_enabled", true).put("warp_always", true).put("warp_only", false)
            "only" -> net.put("warp_enabled", true).put("warp_always", false).put("warp_only", true)
            "off" -> net.put("warp_enabled", false).put("warp_always", false).put("warp_only", false)
            else -> net.put("warp_enabled", true).put("warp_always", false).put("warp_only", false)
        }
        net.put("warp_sni", warpSni.trim()).put("warp_endpoint", warpEndpoint.trim()).put("warp_transport", warpTransport)
            .put("warp_noize", if (warpTransport == "h3") warpNoize else "").put("warp_scan", warpScan)
            .put("warp_fingerprint", warpFingerprint).put("warp_way", warpWay).put("warp_ip", warpIp)
            .put("warp_mtu", warpMtu.toIntOrNull()?.coerceIn(576, 1500) ?: 0)
        return c
    }

    companion object {
        fun from(config: JSONObject): FoxxSettings {
            val net = config.optJSONObject("network") ?: JSONObject()
            val proxy = config.optJSONObject("proxy") ?: JSONObject()
            val dnsA = config.optJSONObject("dns")?.optJSONArray("servers") ?: JSONArray()
            val routing = config.optJSONObject("routing") ?: JSONObject()
            val mode = when {
                net.optBoolean("warp_only") -> "only"
                !net.optBoolean("warp_enabled", true) -> "off"
                net.optBoolean("warp_always") -> "always"
                else -> "auto"
            }
            return FoxxSettings(
                relayOn = net.optBoolean("api_relay_enabled"), relayUrl = net.optString("api_relay"),
                ech = net.optString("api_relay_ech").ifBlank { "on" },
                transport = proxy.optString("transport").ifBlank { "h2" },
                fragment = net.optString("hello_split").ifBlank { "off" },
                ipVersion = proxy.optString("ip_version").ifBlank { "auto" },
                dns = List(dnsA.length()) { dnsA.optString(it) }.joinToString("\n"),
                iranRouting = routing.optBoolean("enabled"),
                warpOtherPorts = routing.optBoolean("warp_other_ports", true),
                warpMode = mode, warpSni = net.optString("warp_sni"), warpEndpoint = net.optString("warp_endpoint"),
                warpTransport = net.optString("warp_transport"), warpNoize = net.optString("warp_noize"),
                warpScan = net.optString("warp_scan"), warpFingerprint = net.optString("warp_fingerprint"),
                warpWay = net.optString("warp_way"), warpIp = net.optString("warp_ip"),
                warpMtu = net.optInt("warp_mtu").takeIf { it > 0 }?.toString().orEmpty(),
            )
        }
    }
}

enum class FoxxPage { Main, Warp }

/** What BoltX's native Foxx screens do; implemented in MainActivity against the core's local API (null in tests). */
interface FoxxBackend {
    fun refresh()
    fun signIn()
    fun setEnabled(id: String, on: Boolean)
    fun move(id: String, up: Boolean)
    fun remove(id: String)
    fun activate(id: String)
    fun setLocation(code: String)
    fun ping()
    fun save(s: FoxxSettings)
    fun warpTest()
    /** The screens closed: the core started only for them stops again. */
    fun closed()
}

/** State of the native Foxx screens (Settings › Foxx), filled from the core's API. */
class FoxxUi {
    var open by mutableStateOf(false)
    var page by mutableStateOf(FoxxPage.Main)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var notice by mutableStateOf<String?>(null)
    val accounts = mutableStateListOf<FoxxAccount>()
    val locations = mutableStateListOf<FoxxLocation>()
    /** proxy.country: "" recommended (automatic), "fastest", or a country code. */
    var selection by mutableStateOf("")
    var pinging by mutableStateOf(false)
    var config by mutableStateOf<JSONObject?>(null)
    var settings by mutableStateOf(FoxxSettings())
    var warpAvailable by mutableStateOf(true)
    /** The engine's current server name (GET /api/warp sni), shown as the SNI field's placeholder. */
    var warpSniNow by mutableStateOf("")
    var warpTesting by mutableStateOf(false)
    var warpTest by mutableStateOf<FoxxWarpTest?>(null)
    val warpLines = mutableStateListOf<String>()
    var backend: FoxxBackend? = null
}
