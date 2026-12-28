package app.boltx.vpn

import app.boltx.data.AppState
import app.boltx.data.CoreSettingsSchema
import org.json.JSONArray
import org.json.JSONObject

/** Turns the UI's choice + per-core settings into the JSON plan BoltVpnService executes. */
object Plan {
    /** Cores with a real engine in this build. Everything else is shown as «به‌زودی». */
    val attached = setOf("auto", "xray", "warp")

    sealed interface Result {
        data class Ok(val json: String) : Result
        data class Problem(val fa: String, val en: String) : Result
    }

    private fun v(state: AppState, core: String, key: String): String {
        val f = CoreSettingsSchema.fields(core).firstOrNull { it.key == key } ?: return ""
        return state.coreValue(core, f)
    }

    fun build(state: AppState, coreId: String): Result {
        if (coreId !in attached) return Result.Problem("این هسته به‌زودی اضافه می‌شود", "This core is coming soon")
        val link = state.xrayServers.firstOrNull { it.id == state.selectedServerId }?.raw
            ?: state.xrayServers.firstOrNull()?.raw
        val steps = JSONArray()
        fun xrayStep() = JSONObject().put("core", "xray").put("link", link).put("fallback", v(state, "xray", "warpFallback") == "true")
        when (coreId) {
            "xray" -> {
                link ?: return Result.Problem("اول یک کانفیگ در تب ایکسری اضافه کنید", "Add a config in the Xray tab first")
                steps.put(xrayStep())
            }
            "warp" -> steps.put(JSONObject().put("core", "warp"))
            "auto" -> v(state, "auto", "order").lines().forEach { id ->
                when (id) {
                    "xray" -> if (link != null) steps.put(xrayStep())
                    "warp" -> steps.put(JSONObject().put("core", "warp"))
                }
            }
        }
        if (steps.length() == 0) return Result.Problem("هیچ هسته فعالی در ترتیب هوشمند نیست", "No working core in the Auto order")
        val endpoint = if (v(state, "warp", "endpointMode") == "manual") v(state, "warp", "endpoint").trim() else ""
        val plan = JSONObject()
            .put("steps", steps)
            .put("timeout", (v(state, "auto", "timeout").toIntOrNull() ?: 8).coerceIn(4, 60).let { if (coreId == "auto") it else maxOf(it, 12) })
            .put("bypassIran", state.bypassIran)
            .put("tuning", JSONObject()
                .put("fp", v(state, "xray", "fp"))
                .put("fragment", v(state, "xray", "fragment") == "true")
                .put("fragLen", v(state, "xray", "fragLen"))
                .put("fragInt", v(state, "xray", "fragInt"))
                .put("mux", v(state, "xray", "mux") == "true")
                .put("insecure", v(state, "xray", "insecure") == "true"))
            .put("warp", JSONObject()
                .put("endpoint", endpoint)
                .put("mtu", v(state, "warp", "mtu").toIntOrNull() ?: 1280)
                .put("noise", v(state, "warp", "noise") != "false")
                .put("ipv6", v(state, "warp", "ipv6") == "true"))
        return Result.Ok(plan.toString())
    }
}
