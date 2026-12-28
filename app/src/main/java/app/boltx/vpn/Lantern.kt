package app.boltx.vpn

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Settings of the Lantern sheet that the engine reads. */
data class LanternOptions(
    val location: String = "",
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
        val args = mutableListOf(bin.absolutePath, "-data", dir.absolutePath, "-socks", "127.0.0.1:$port", "-timeout", "120s")
        if (o.location.isNotBlank()) args += listOf("-location", o.location)
        if (o.smartRouting) args += "-smart-routing"
        if (o.adBlock) args += "-ad-block"
        if (o.telemetry) args += "-telemetry"
        val env = mapOf("HOME" to dir.absolutePath, "TMPDIR" to ctx.cacheDir.absolutePath)
        return NativeProc("lantern", args, dir, env) { line ->
            if (line.startsWith("{")) runCatching {
                val j = JSONObject(line)
                val ev = j.optString("event")
                if (ev == "servers") saveServers(j.optJSONArray("list") ?: JSONArray())
                onEvent(ev, j)
            }
        }.start()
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

    fun resetAccount() { dir.deleteRecursively(); prefs.edit().clear().apply() }
}
