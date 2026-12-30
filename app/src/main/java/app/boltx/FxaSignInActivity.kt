package app.boltx

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.BoltXTheme
import app.boltx.ui.theme.T
import app.boltx.vpn.FoxxApi
import app.boltx.vpn.VpnBus
import org.json.JSONObject

/**
 * «ورود به حساب Firefox» for Foxx, inside BoltX's own chrome: only Mozilla's real sign-in page
 * (accounts.firefox.com, as Firefox desktop opens it for Sync) is shown. The person types their email and password
 * and answers any code or CAPTCHA there themselves; BoltX solves nothing. The page reports the signed-in session over
 * its WebChannel (fxaccounts:login) and BoltX hands it to the Foxx core (POST /api/signin/browser), then follows
 * the core's sign-in until the account is added. The page goes through the core's sign-in proxy when the WebView
 * supports a proxy, so it takes the same route (direct, relay or WARP) as the core's own Mozilla calls.
 */
class FxaSignInActivity : ComponentActivity() {
    private var web: WebView? = null
    private var status by mutableStateOf("")
    private var error by mutableStateOf(false)
    private var token = ""
    private var proxyOpen = false
    private var proxySet = false
    @Volatile private var following: String? = null
    private val api by lazy { FoxxApi(this) }
    private val fa by lazy { getSharedPreferences("boltx", MODE_PRIVATE).getString("lang", "fa") != "en" }

    private fun say(fa: String, en: String, err: Boolean = false) = runOnUiThread { status = if (this.fa) fa else en; error = err }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = FIREFOX_UA
            setBackgroundColor(0xFF070B14.toInt())
            addJavascriptInterface(Bridge(), "BoltXFxa")
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { view.evaluateJavascript(HOOK, null) }
                override fun onPageFinished(view: WebView, url: String?) { view.evaluateJavascript(HOOK, null) }
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    if (!req.isForMainFrame) return false
                    val host = req.url.host.orEmpty()
                    if (ALLOWED.any { host == it || host.endsWith(".$it") }) return false
                    // Anything else (help or privacy links) opens in the browser; the sign-in view stays on Mozilla's page.
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, req.url)) }
                    return true
                }
            }
        }
        web = view
        say("در حال آماده‌کردن هسته Foxx…", "Preparing the Foxx core…")
        setContent {
            BoltXTheme {
                CompositionLocalProvider(LocalLayoutDirection provides if (fa) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Column(Modifier.fillMaxSize().background(BX.Midnight).statusBarsPadding().navigationBarsPadding()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                T(if (fa) "ورود به حساب Firefox" else "Sign in to Firefox account", size = 17.sp, weight = FontWeight.Bold)
                                T(status, color = if (error) BX.Danger else BX.Muted, size = 12.sp, maxLines = 3)
                            }
                            Spacer(Modifier.width(10.dp))
                            T(if (fa) "بستن" else "Close", color = BX.TurquoiseSoft, size = 14.sp, weight = FontWeight.Medium,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { finish() }.padding(10.dp))
                        }
                        AndroidView({ view }, Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)))
                    }
                }
            }
        }
        Thread {
            val r = runCatching {
                api.ensureCore()
                // The core's sign-in proxy: the page then reaches Mozilla the way the core does (relay / WARP when needed).
                if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                    runCatching { api.obj("POST", "/api/signin/browser/proxy", JSONObject().put("port", 0)).optString("address") }
                        .onFailure { VpnBus.log("foxx", "sign-in proxy: ${it.message}; the page connects directly") }
                        .getOrNull()?.takeIf { it.isNotBlank() }?.also { proxyOpen = true }
                } else null
            }
            runOnUiThread {
                r.onFailure {
                    VpnBus.log("foxx", "sign-in: the Foxx core did not start: ${it.message}")
                    say("هسته Foxx بالا نیامد: ${it.message}", "The Foxx core did not start: ${it.message}", true)
                }.onSuccess { proxy ->
                    val load = { say("صفحه ورود موزیلا…", "Mozilla's sign-in page…"); view.loadUrl(LOGIN_URL) }
                    if (proxy != null) {
                        ProxyController.getInstance().setProxyOverride(ProxyConfig.Builder().addProxyRule(proxy).build(), { it.run() }) {
                            proxySet = true; VpnBus.log("foxx", "sign-in page goes through the core's sign-in proxy $proxy"); load()
                        }
                    } else load()
                }
            }
        }.start()
    }

    /** Messages from the page's WebChannel hook. */
    inner class Bridge {
        @JavascriptInterface fun postMessage(raw: String) { runOnUiThread { handle(raw) } }
    }

    private fun handle(raw: String) {
        val m = runCatching { JSONObject(raw) }.getOrNull() ?: return
        if (m.optString("kind") != "webchannel") return
        val detail = m.optJSONObject("detail") ?: return
        val id = detail.optString("id"); val message = detail.optJSONObject("message") ?: return
        val command = message.optString("command"); val messageId = message.opt("messageId")
        when (command) {
            "fxaccounts:fxa_status" -> reply(id, messageId, command, JSONObject().put("capabilities", JSONObject()).put("signedInUser", JSONObject.NULL))
            "fxaccounts:can_link_account" -> reply(id, messageId, command, JSONObject().put("ok", true))
            "fxaccounts:login", "fxaccounts:oauth_login" -> message.optJSONObject("data")?.let { login(it) }
        }
    }

    private fun reply(id: String, messageId: Any?, command: String, data: JSONObject) {
        val mid = when (messageId) { null, JSONObject.NULL -> "null"; is String -> JSONObject.quote(messageId); else -> messageId.toString() }
        val js = "window.__boltxReply(${JSONObject.quote(id)}, $mid, ${JSONObject.quote(command)}, $data)"
        web?.evaluateJavascript(js, null)
    }

    private fun login(data: JSONObject) {
        val t = data.optString("sessionToken").ifBlank { data.optString("token") }
        if (!Regex("^[0-9a-f]{64}$").matches(t) || t == token) return
        token = t
        val email = data.optString("email")
        if (email.isBlank()) { say("موزیلا ایمیل حساب را نفرستاد؛ دوباره وارد شوید", "Mozilla sent no email for the account; sign in again", true); return }
        say("رمز پذیرفته شد؛ Foxx حساب را اضافه می‌کند… (اگر موزیلا کد خواست، همین‌جا وارد کنید)", "Password accepted; Foxx is adding the account… (enter any code Mozilla asks for here)")
        VpnBus.log("foxx", "sign-in: Mozilla's page signed in; handing the session to the core")
        Thread {
            runCatching {
                val started = api.obj("POST", "/api/signin/browser", JSONObject().put("email", email).put("session_token", t))
                val sid = started.optString("id"); following = sid
                val deadline = System.currentTimeMillis() + 10 * 60_000
                while (following == sid && System.currentTimeMillis() < deadline) {
                    Thread.sleep(1000)
                    val s = api.obj("GET", "/api/signin/$sid")
                    when (s.optString("step")) {
                        "done" -> {
                            VpnBus.log("foxx", "sign-in: account added")
                            say("حساب Firefox اضافه شد ✅", "Firefox account added ✅")
                            runOnUiThread { setResult(RESULT_OK); web?.postDelayed({ finish() }, 1200) }
                            return@Thread
                        }
                        "failed", "cancelled" -> {
                            val e = s.optString("error").ifBlank { s.optString("message") }
                            VpnBus.log("foxx", "sign-in failed: $e")
                            say("ورود ناموفق: $e", "Sign-in failed: $e", true); return@Thread
                        }
                        else -> s.optString("message").takeIf { it.isNotBlank() }?.let { say(it, it) }
                    }
                }
            }.onFailure {
                VpnBus.log("foxx", "sign-in: ${it.message}")
                say("خطا: ${it.message}", "Error: ${it.message}", true)
            }
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        following?.let { sid -> Thread { runCatching { api.call("DELETE", "/api/signin/$sid") } }.start() }
        following = null
        if (proxySet) runCatching { ProxyController.getInstance().clearProxyOverride({ it.run() }) {} }
        if (proxyOpen) Thread { runCatching { api.call("DELETE", "/api/signin/browser/proxy") } }.start()
        web?.destroy(); web = null
    }

    private companion object {
        const val LOGIN_URL = "https://accounts.firefox.com/?context=fx_desktop_v3&service=sync&action=email"
        const val FIREFOX_UA = "Mozilla/5.0 (Android 14; Mobile; rv:145.0) Gecko/145.0 Firefox/145.0"
        val ALLOWED = listOf("accounts.firefox.com", "firefox.com", "mozilla.org", "mozilla.com")
        val HOOK = """
(function () {
  if (window.__boltxHooked) return;
  window.__boltxHooked = true;
  var send = function (o) { try { BoltXFxa.postMessage(JSON.stringify(o)); } catch (e) {} };
  var onChannel = function (e) {
    var d = e.detail;
    if (typeof d === 'string') { try { d = JSON.parse(d); } catch (x) { return; } }
    if (d && d.message) send({ kind: 'webchannel', detail: d });
  };
  window.addEventListener('WebChannelMessageToChrome', onChannel);
  document.addEventListener('WebChannelMessageToChrome', onChannel);
  window.__boltxReply = function (id, messageId, command, data) {
    var detail = { id: id, message: { messageId: messageId, command: command, data: data } };
    window.dispatchEvent(new CustomEvent('WebChannelMessageToContent', { detail: detail }));
    document.dispatchEvent(new CustomEvent('WebChannelMessageToContent', { detail: detail }));
  };
})();
""".trimIndent()
    }
}
