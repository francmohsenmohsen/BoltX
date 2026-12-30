package app.boltx.vpn

import app.boltx.data.AppState
import app.boltx.data.CoreSettingsSchema
import org.json.JSONArray
import org.json.JSONObject

/** Turns the UI's choice + per-core settings into the JSON plan BoltVpnService executes. */
object Plan {
    /** Cores with a real engine in this build. Everything else is shown as «به‌زودی». Lantern only when its binary shipped. */
    val attached: Set<String> get() = buildSet {
        addAll(listOf("auto", "xray", "warp"))
        if (lanternShipped) add("lantern")
        if (gephShipped) add("geph")
        if (foxxShipped) add("mozilla")
    }

    /** Set at startup from the native library dir (the Lantern core is optional in the build). */
    @Volatile var lanternShipped: Boolean = false
    @Volatile var gephShipped: Boolean = false
    @Volatile var foxxShipped: Boolean = false

    sealed interface Result {
        data class Ok(val json: String) : Result
        data class Problem(val fa: String, val en: String) : Result
    }

    private fun values(state: AppState, core: String) = CoreSettingsSchema.values(core, state.coreSettings[core])

    fun build(state: AppState, coreId: String): Result {
        if (coreId !in attached) return Result.Problem("این هسته به‌زودی اضافه می‌شود", "This core is coming soon")
        val link = state.xrayServers.firstOrNull { it.id == state.selectedServerId }?.raw
            ?: state.xrayServers.firstOrNull()?.raw
        val xv = values(state, "xray")
        val steps = JSONArray()
        fun xrayStep() = JSONObject().put("core", "xray").put("link", link).put("fallback", xv["warpFallback"] == "true")
        when (coreId) {
            "xray" -> {
                link ?: return Result.Problem("اول یک کانفیگ در تب ایکسری اضافه کنید", "Add a config in the Xray tab first")
                steps.put(xrayStep())
            }
            "warp" -> steps.put(JSONObject().put("core", "warp"))
            "lantern" -> steps.put(JSONObject().put("core", "lantern"))
            "geph" -> steps.put(JSONObject().put("core", "geph"))
            "mozilla" -> steps.put(JSONObject().put("core", "mozilla"))
            "auto" -> values(state, "auto")["order"].orEmpty().lines().forEach { id ->
                when (id) {
                    "xray" -> if (link != null) steps.put(xrayStep())
                    "warp" -> steps.put(JSONObject().put("core", "warp"))
                    "lantern" -> if ("lantern" in attached) steps.put(JSONObject().put("core", "lantern"))
                    "geph" -> if ("geph" in attached) steps.put(JSONObject().put("core", "geph"))
                    "mozilla" -> if ("mozilla" in attached) steps.put(JSONObject().put("core", "mozilla"))
                }
            }
        }
        if (steps.length() == 0) return Result.Problem("هیچ هسته فعالی در ترتیب هوشمند نیست", "No working core in the Auto order")
        val timeout = (values(state, "auto")["timeout"]?.toIntOrNull() ?: 12).coerceIn(4, 120)
        val warp = JSONObject(values(state, "warp"))
        if (link != null) warp.put("chainLink", link)
        val plan = JSONObject()
            .put("steps", steps)
            .put("launched", coreId)
            .put("smart", state.smartAuto)
            .put("timeout", if (coreId == "auto") timeout else maxOf(timeout, 12))
            .put("bypassIran", state.bypassIran)
            .put("xray", JSONObject(xv))
            .put("warp", warp)
            .put("lantern", JSONObject(values(state, "lantern")))
            .put("geph", JSONObject(values(state, "geph")))
            .put("foxx", JSONObject(values(state, "mozilla")))
        return Result.Ok(plan.toString())
    }
}
