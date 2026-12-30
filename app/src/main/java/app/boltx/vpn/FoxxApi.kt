package app.boltx.vpn

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.boltx.data.ConnState
import app.boltx.data.FoxxAccount
import app.boltx.data.FoxxBackend
import app.boltx.data.FoxxLocation
import app.boltx.data.FoxxSettings
import app.boltx.data.FoxxUi
import app.boltx.data.FoxxWarpTest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Foxx core's local API (the Arman core's dashboard API on loopback, authenticated with the local token from its
 * data folder). BoltX draws its own screens from it; the core's web panel is never shown.
 */
class FoxxApi(private val ctx: Context) {
    /** Starts the core for settings when it is not running (proxy off unless the VPN is using Foxx). */
    fun ensureCore() {
        val st = VpnBus.status.value
        // While the VPN connects or runs with Foxx, the VPN owns the core: the screens never start a second one
        // (build.13 started it twice within seconds: once here with the proxy off, once for the VPN).
        if (st.coreId == "mozilla" && st.state != ConnState.Idle) return
        if (!Foxx.alive) {
            VpnBus.log("foxx", "starting the Foxx core for sign-in / settings (proxy off)")
            Foxx.ensure(ctx, false, "")
        }
    }

    private fun base(timeoutMs: Long = 20000): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (Foxx.dashboard.isBlank() && System.currentTimeMillis() < deadline) {
            if (!Foxx.alive) throw IllegalStateException("Foxx core is not running: ${Foxx.error.ifBlank { "exited" }}")
            Thread.sleep(200)
        }
        return Foxx.dashboard.ifBlank { throw IllegalStateException("Foxx core did not open its local API: ${Foxx.error.ifBlank { "timeout" }}") }
    }

    private fun token(timeoutMs: Long = 10000): String {
        val f = File(Foxx.dir(ctx), "local-api.token")
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!f.exists() && System.currentTimeMillis() < deadline) Thread.sleep(200)
        return f.readText().trim()
    }

    fun call(method: String, path: String, body: Any? = null, readTimeoutMs: Int = 20000): String {
        val c = URL("http://${base()}$path").openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 5000; c.readTimeout = readTimeoutMs
        c.setRequestProperty("X-Local-Token", token())
        c.setRequestProperty("Accept", "application/json")
        // The core takes state changes only as JSON (its CSRF guard checks the header, also on DELETE).
        if (method != "GET") c.setRequestProperty("Content-Type", "application/json")
        if (method == "POST" || method == "PUT" || body != null) {
            c.doOutput = true
            c.outputStream.use { it.write((body ?: JSONObject()).toString().toByteArray()) }
        }
        val code = c.responseCode
        val text = runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()?.ifBlank { null } ?: text.take(200)
            throw IllegalStateException("HTTP $code: $msg")
        }
        return text
    }

    fun obj(method: String, path: String, body: Any? = null, readTimeoutMs: Int = 20000): JSONObject =
        call(method, path, body, readTimeoutMs).trim().let { if (it.startsWith("{")) JSONObject(it) else JSONObject() }
}

/** [FoxxBackend] against the core's API, on a worker thread; results land in [ui] on the main thread. */
class FoxxController(private val ctx: Context, private val ui: FoxxUi, private val fa: () -> Boolean, private val openSignIn: () -> Unit) : FoxxBackend {
    private val api = FoxxApi(ctx)
    private val main = Handler(Looper.getMainLooper())

    private fun work(what: String, block: () -> Unit) {
        main.post { ui.loading = true; ui.error = null }
        Thread {
            val r = runCatching { api.ensureCore(); block() }
            r.exceptionOrNull()?.let { e ->
                VpnBus.log("foxx", "$what: ${e.message}")
                main.post { ui.error = (if (fa()) "خطا: " else "Error: ") + (e.message ?: e.javaClass.simpleName).take(200) }
            }
            main.post { ui.loading = false }
        }.apply { isDaemon = true }.start()
    }

    private fun loadAll() {
        val acc = FoxxAccount.list(api.obj("GET", "/api/accounts"))
        val loc = runCatching { api.obj("GET", "/api/locations", readTimeoutMs = 30000) }
            .onFailure { VpnBus.log("foxx", "locations: ${it.message}") }.getOrNull()
        val st = runCatching { api.obj("GET", "/api/status") }.getOrNull()
        val cfg = api.obj("GET", "/api/settings").optJSONObject("config") ?: JSONObject()
        val warp = runCatching { api.obj("GET", "/api/warp") }.getOrNull()
        main.post {
            ui.accounts.clear(); ui.accounts.addAll(acc)
            if (loc != null) { ui.locations.clear(); ui.locations.addAll(FoxxLocation.list(loc)) }
            ui.selection = st?.optString("selection") ?: cfg.optJSONObject("proxy")?.optString("country").orEmpty()
            ui.config = cfg
            ui.settings = FoxxSettings.from(cfg)
            if (warp != null) {
                ui.warpAvailable = warp.optBoolean("available", true)
                ui.warpSniNow = warp.optString("sni")
                ui.warpLines.clear(); warp.optJSONArray("lines")?.let { a -> for (i in 0 until a.length()) ui.warpLines += a.optString(i) }
            }
        }
    }

    override fun refresh() = work("load") { loadAll() }

    override fun signIn() { openSignIn() }

    override fun setEnabled(id: String, on: Boolean) = work("account on/off") { api.call("POST", "/api/accounts/$id/enabled", JSONObject().put("enabled", on)); loadAll() }

    override fun activate(id: String) = work("activate") { api.call("POST", "/api/accounts/$id/activate"); loadAll() }

    override fun remove(id: String) = work("remove account") { api.call("DELETE", "/api/accounts/$id"); loadAll() }

    override fun move(id: String, up: Boolean) = work("account order") {
        val ids = ui.accounts.map { it.id }.toMutableList()
        val i = ids.indexOf(id); val j = if (up) i - 1 else i + 1
        if (i >= 0 && j in ids.indices) {
            ids[i] = ids[j].also { ids[j] = ids[i] }
            api.call("POST", "/api/accounts/order", JSONObject().put("ids", JSONArray(ids)))
        }
        loadAll()
    }

    override fun setLocation(code: String) = work("location") {
        api.call("POST", "/api/location", JSONObject().put("country", code))
        VpnBus.log("foxx", "location set: ${code.ifBlank { "recommended (automatic)" }}")
        loadAll()
    }

    override fun ping() {
        main.post { ui.pinging = true }
        work("ping") {
            try {
                api.call("POST", "/api/locations/ping", JSONObject().put("fresh", true), readTimeoutMs = 120000)
                loadAll()
            } finally { main.post { ui.pinging = false } }
        }
    }

    override fun save(s: FoxxSettings) = work("save settings") {
        val cfg = ui.config ?: api.obj("GET", "/api/settings").optJSONObject("config") ?: JSONObject()
        val r = api.obj("PUT", "/api/settings", JSONObject().put("config", s.applyTo(cfg)))
        VpnBus.log("foxx", "settings saved${if (r.optBoolean("proxy_restarted")) "; core restarted its proxy" else ""}")
        main.post { ui.notice = if (fa()) "ذخیره شد ✅" else "Saved ✅" }
        loadAll()
    }

    override fun closed() {
        val st = VpnBus.status.value
        if (st.coreId == "mozilla" && st.state != ConnState.Idle) return
        Thread { runCatching { Foxx.stop() } }.apply { isDaemon = true }.start()
    }

    override fun warpTest() {
        main.post { ui.warpTesting = true; ui.warpTest = null }
        work("WARP test") {
            try {
                VpnBus.log("foxx", "WARP test: starting the core's WARP engine (up to 130 s)")
                val j = api.obj("POST", "/api/warp/test", readTimeoutMs = 150000)
                val t = FoxxWarpTest(j.optBoolean("ok"), j.optLong("ms"), j.optString("ip"), j.optString("colo_city").ifBlank { j.optString("colo") }, j.optString("country"), j.optString("error"))
                VpnBus.log("foxx", "WARP test: " + if (t.ok) "OK ${t.ms} ms, exit ${t.ip} ${t.country} ${t.colo}" else "failed: ${t.error}")
                val warp = runCatching { api.obj("GET", "/api/warp") }.getOrNull()
                main.post {
                    ui.warpTest = t
                    warp?.optJSONArray("lines")?.let { a -> ui.warpLines.clear(); for (i in 0 until a.length()) ui.warpLines += a.optString(i) }
                }
            } finally { main.post { ui.warpTesting = false } }
        }
    }
}
