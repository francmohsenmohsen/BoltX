package app.boltx.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.TelephonyManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Identifies the network the phone is on without location permission: mobile data by operator code
 * (MCC+MNC, e.g. 43211 = MCI, 43235 = Irancell), Wi-Fi by its gateway + DNS servers.
 */
object NetKey {
    fun current(ctx: Context): String = runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val net = cm.activeNetwork ?: return "none"
        val caps = cm.getNetworkCapabilities(net)
        val lp = cm.getLinkProperties(net)
        when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> {
                val tm = ctx.getSystemService(TelephonyManager::class.java)
                "cell:" + (tm?.networkOperator?.ifBlank { null } ?: tm?.simOperator ?: "?")
            }
            else -> {
                val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress.orEmpty()
                val dns = lp?.dnsServers?.joinToString(",") { it.hostAddress.orEmpty() }.orEmpty()
                val kind = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) "wifi" else "net"
                "$kind:$gw|$dns"
            }
        }
    }.getOrDefault("unknown")

    /** Short human label for the logs. */
    fun label(key: String): String = when {
        key.startsWith("cell:43211") -> "MCI"
        key.startsWith("cell:43235") -> "Irancell"
        key.startsWith("cell:43220") -> "RighTel"
        key.startsWith("cell:") -> "mobile " + key.removePrefix("cell:")
        key.startsWith("wifi:") -> "Wi-Fi " + key.removePrefix("wifi:").substringBefore('|')
        else -> key
    }
}

/** Routes that worked, per network and per core ("learned routes"): tried first next time. */
class LearnedRoutes(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("learned_routes", Context.MODE_PRIVATE)

    private fun all(): JSONObject = runCatching { JSONObject(prefs.getString("v1", "{}")!!) }.getOrDefault(JSONObject())

    fun get(core: String, net: String): List<String> {
        val arr = all().optJSONObject(core)?.optJSONArray(net) ?: return emptyList()
        return List(arr.length()) { arr.getString(it) }
    }

    fun remember(core: String, net: String, route: String) {
        val root = all()
        val byNet = root.optJSONObject(core) ?: JSONObject().also { root.put(core, it) }
        val list = (listOf(route) + get(core, net).filter { it != route }).take(8)
        byNet.put(net, JSONArray(list))
        prefs.edit().putString("v1", root.toString()).apply()
    }

    fun forget(core: String, net: String, route: String) {
        val root = all()
        val byNet = root.optJSONObject(core) ?: return
        byNet.put(net, JSONArray(get(core, net).filter { it != route }))
        prefs.edit().putString("v1", root.toString()).apply()
    }

    fun count(core: String): Int = all().optJSONObject(core)?.let { o -> o.keys().asSequence().sumOf { o.optJSONArray(it)?.length() ?: 0 } } ?: 0

    fun clear(core: String) {
        val root = all(); root.remove(core)
        prefs.edit().putString("v1", root.toString()).apply()
    }
}
