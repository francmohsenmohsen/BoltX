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
        if (aetherShipped) add("aether")
    }

    /** Set at startup from the native library dir (the Lantern core is optional in the build). */
    @Volatile var lanternShipped: Boolean = false
    @Volatile var gephShipped: Boolean = false
    @Volatile var foxxShipped: Boolean = false
    @Volatile var aetherShipped: Boolean = false

    sealed interface Result {
        data class Ok(val json: String) : Result
        data class Problem(val fa: String, val en: String) : Result
    }

    private fun values(state: AppState, core: String) = CoreSettingsSchema.values(core, state.coreSettings[core])

    /**
     * Strict core selection: a chosen core runs alone (no other core before or after it). Only «هوشمند» (auto)
     * walks the user's auto order. [hasLink] = an Xray config exists (Xray is skipped from the auto order without one).
     */
    fun stepsFor(coreId: String, autoOrder: List<String>, hasLink: Boolean, attached: Set<String>): List<String> = when (coreId) {
        "auto" -> autoOrder.map { it.trim() }.filter { it.isNotEmpty() && it != "auto" && it in attached && (it != "xray" || hasLink) }.distinct()
        else -> if (coreId in attached && (coreId != "xray" || hasLink)) listOf(coreId) else emptyList()
    }

    /**
     * Which cores' settings go into the plan: the steps' own cores, plus WARP only where the user switched on a
     * WARP option of the chosen core itself (Xray's «fallback via WARP», Foxx's «WARP mode»).
     */
    fun settingsFor(steps: List<String>, xrayWarpFallback: Boolean, foxxWarpMode: Boolean = false): Set<String> = buildSet {
        addAll(steps)
        if ("xray" in steps && xrayWarpFallback) add("warp")
        if ("mozilla" in steps && foxxWarpMode) add("warp")
    }

    fun build(state: AppState, coreId: String): Result {
        if (coreId !in attached) return Result.Problem("این هسته به‌زودی اضافه می‌شود", "This core is coming soon")
        val link = state.xrayServers.firstOrNull { it.id == state.selectedServerId }?.raw
            ?: state.xrayServers.firstOrNull()?.raw
        val xv = values(state, "xray")
        val ids = stepsFor(coreId, values(state, "auto")["order"].orEmpty().lines(), link != null, attached)
        if (ids.isEmpty()) return if (coreId == "xray") Result.Problem("اول یک کانفیگ در تب ایکسری اضافه کنید", "Add a config in the Xray tab first")
            else Result.Problem("هیچ هسته فعالی در ترتیب هوشمند نیست", "No working core in the Auto order")
        val fallback = xv["warpFallback"] == "true"
        val steps = JSONArray()
        ids.forEach { id ->
            val s = JSONObject().put("core", id)
            if (id == "xray") s.put("link", link).put("fallback", fallback)
            steps.put(s)
        }
        val timeout = (values(state, "auto")["timeout"]?.toIntOrNull() ?: 12).coerceIn(4, 120)
        // Foxx's WARP is the Foxx core's own (Foxx › WARP), not BoltX's WARP core.
        val use = settingsFor(ids, fallback, false)
        val plan = JSONObject()
            .put("steps", steps)
            .put("launched", coreId)
            .put("smart", coreId == "auto" && state.smartAuto)
            .put("timeout", if (coreId == "auto") timeout else maxOf(timeout, 12))
            .put("bypassIran", state.bypassIran)
            // Xray is the router in front of every core (TUN → Xray SOCKS): its DNS / routing / inbound apply to all.
            .put("xray", JSONObject(xv))
        if ("warp" in use) {
            val wv = values(state, "warp")
            val warp = JSONObject(wv)
            // WARP «chain through Xray» only when the user turned it on in WARP's own sheet.
            if (wv["chain"] == "xray" && link != null) warp.put("chainLink", link)
            plan.put("warp", warp)
        }
        if ("lantern" in use) { plan.put("lantern", JSONObject(values(state, "lantern") + state.lanternOnce)); state.lanternOnce = emptyMap() }
        if ("geph" in use) plan.put("geph", JSONObject(values(state, "geph")))
        if ("mozilla" in use) plan.put("foxx", JSONObject(values(state, "mozilla")))
        if ("aether" in use) plan.put("aether", JSONObject(values(state, "aether")))
        return Result.Ok(plan.toString())
    }
}
