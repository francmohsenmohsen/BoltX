package app.boltx.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.security.KeyStore
import java.security.cert.X509Certificate

/** Settings of the Lantern sheet that the engine reads. */
data class LanternOptions(
    /** ISO country code of Lantern's servers to use ("" = Lantern's automatic choice). */
    val country: String = "",
    /** When that country's servers do not connect: "ask" (fail and ask the user) or "auto" (Lantern picks another country). */
    val onFail: String = "ask",
    val smartRouting: Boolean = false,
    val adBlock: Boolean = false,
    val telemetry: Boolean = false,
)

/**
 * Lantern's own client core (getlantern/radiance as pinned by getlantern/lantern v11.0.1, GPL-3.0), built
 * headless with the `novpn` tag as native/lantern (boltx-lantern). It signs up a free Lantern user the way the
 * Lantern app does, then serves a local SOCKS5/HTTP port. Prints one JSON event per line.
 */
class Lantern(private val ctx: Context) {
    private val bin = File(ctx.applicationInfo.nativeLibraryDir, "libboltxlantern.so")
    private val dir = File(ctx.filesDir, "lantern")
    private val prefs = ctx.getSharedPreferences("lantern", Context.MODE_PRIVATE)

    val available: Boolean get() = bin.exists()

    fun start(port: Int, o: LanternOptions, onEvent: (String, JSONObject) -> Unit): NativeProc {
        dir.mkdirs()
        val resolvers = resolvers()
        val args = mutableListOf(bin.absolutePath, "-data", dir.absolutePath, "-socks", "127.0.0.1:$port", "-locale", "fa-IR")
        if (resolvers.isNotEmpty()) args += listOf("-dns", resolvers.joinToString(","))
        if (o.country.isNotBlank()) args += listOf("-country", o.country, "-on-fail", if (o.onFail == "auto") "auto" else "ask")
        if (o.smartRouting) args += "-smart-routing"
        if (o.adBlock) args += "-ad-block"
        if (o.telemetry) args += "-telemetry"
        // A static linux Go binary on Android has no /etc/ssl and no /etc/resolv.conf: hand it the system CAs
        // and the network's resolvers (as Zhian does).
        val env = mutableMapOf("HOME" to dir.absolutePath, "TMPDIR" to ctx.cacheDir.absolutePath)
        runCatching { writeCaBundle(caBundle) }.onFailure { VpnBus.log("lantern", "could not export system CAs: ${it.message}") }
        if (caBundle.length() > 0) env["SSL_CERT_FILE"] = caBundle.absolutePath
        SYSTEM_CA_DIRS.filter { File(it).isDirectory }.takeIf { it.isNotEmpty() }?.let { env["SSL_CERT_DIR"] = it.joinToString(":") }
        VpnBus.log("lantern", "start: ${bin.name} socks 127.0.0.1:$port, resolvers ${resolvers.joinToString(" ")}, CAs ${if (caBundle.length() > 0) "exported" else "system dirs only"}")
        return NativeProc("lantern", args, dir, env, unsetEnv = PROXY_VARS) { line ->
            if (line.startsWith("{")) runCatching {
                val j = JSONObject(line)
                val ev = j.optString("event")
                if (ev == "servers") saveServers(j.optJSONArray("list") ?: JSONArray())
                if (ev == "datacap") prefs.edit().putString("datacap", j.toString()).putLong("datacapAt", System.currentTimeMillis()).apply()
                onEvent(ev, j)
            }
        }.start()
    }

    private val caBundle = File(dir, "ca-bundle.pem")

    /** IPv4 resolvers of the active non-VPN network first, then public ones. */
    private fun resolvers(): List<String> {
        val device = runCatching {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            val n = cm.activeNetwork
            if (n == null || cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) emptyList()
            else cm.getLinkProperties(n)?.dnsServers?.filterIsInstance<Inet4Address>()?.mapNotNull { it.hostAddress }
                ?.filter { !it.startsWith("127.") }.orEmpty()
        }.getOrDefault(emptyList())
        return (device + listOf("1.1.1.1", "8.8.8.8", "9.9.9.9")).distinct().take(5)
    }

    /** System CAs only (a user-installed CA is what an interception proxy installs). */
    private fun writeCaBundle(target: File) {
        val sb = StringBuilder()
        val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        for (alias in store.aliases()) {
            if (!alias.startsWith("system:")) continue
            val cert = store.getCertificate(alias) as? X509Certificate ?: continue
            sb.append("-----BEGIN CERTIFICATE-----\n")
            sb.append(Base64.encodeToString(cert.encoded, Base64.NO_WRAP).chunked(64).joinToString("\n"))
            sb.append("\n-----END CERTIFICATE-----\n")
        }
        if (sb.isNotEmpty()) target.writeText(sb.toString())
    }

    private fun saveServers(list: JSONArray) {
        if (list.length() > 0) prefs.edit().putString("servers", list.toString()).apply()
    }

    /** (tag, label) pairs for the location picker, from the last list Lantern sent. */
    fun servers(): List<Pair<String, String>> = runCatching {
        val a = JSONArray(prefs.getString("servers", "[]"))
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val label = listOf(o.optString("country"), o.optString("city")).filter { it.isNotBlank() }.joinToString(" · ")
            o.getString("tag") to label.ifBlank { o.getString("tag") }
        }
    }.getOrDefault(emptyList())

    /** (country code, English name) of the countries in the last server list Lantern sent, for the «کشور» picker. */
    fun countries(): List<Pair<String, String>> = runCatching {
        val a = JSONArray(prefs.getString("servers", "[]"))
        List(a.length()) { i -> a.getJSONObject(i) }.mapNotNull { o ->
            val cc = o.optString("code").lowercase()
            if (cc.length == 2) cc to o.optString("country").ifBlank { cc.uppercase() } else null
        }.distinctBy { it.first }.sortedBy { it.second }
    }.getOrDefault(emptyList())

    /**
     * «حجم رایگان»: what Lantern's server last reported for this device (radiance DataCapInfo), or null before any report.
     * enabled=false → no cap now; otherwise used / allotted and when the allotment renews; exhausted → the cap is spent.
     */
    fun quotaText(fa: Boolean): String? = runCatching {
        val j = JSONObject(prefs.getString("datacap", null) ?: return null)
        if (!j.optBoolean("enabled")) return if (fa) "لنترن الان برای شما سقف حجم ندارد" else "Lantern has no data cap for you right now"
        val allotted = j.optString("allotted").toLongOrNull() ?: 0L
        val used = j.optString("used").toLongOrNull() ?: 0L
        val end = j.optString("end").take(16).replace('T', ' ')
        fun mb(b: Long) = if (b >= 1_000_000_000) String.format(java.util.Locale.US, "%.2f GB", b / 1e9) else String.format(java.util.Locale.US, "%.0f MB", b / 1e6)
        when {
            j.optBoolean("exhausted") -> if (fa) "حجم رایگان این دوره تمام شده${if (end.isNotBlank()) "؛ تمدید: \u200E$end UTC" else ""}" else "This period's free data is used up${if (end.isNotBlank()) "; renews $end UTC" else ""}"
            allotted > 0 -> if (fa) "\u200E${mb(used)} / ${mb(allotted)}\u200F مصرف شده${if (end.isNotBlank()) "؛ تمدید: \u200E$end UTC" else ""}" else "${mb(used)} of ${mb(allotted)} used${if (end.isNotBlank()) "; renews $end UTC" else ""}"
            else -> if (fa) "لنترن سقف حجم دارد ولی مقدارش را نفرستاده" else "Lantern reports a cap but no amount"
        }
    }.getOrNull()

    fun resetAccount() { dir.deleteRecursively(); prefs.edit().clear().apply() }

    private companion object {
        val SYSTEM_CA_DIRS = listOf("/apex/com.android.conscrypt/cacerts", "/system/etc/security/cacerts")
        val PROXY_VARS = listOf("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "NO_PROXY", "http_proxy", "https_proxy", "all_proxy", "no_proxy")
    }
}
