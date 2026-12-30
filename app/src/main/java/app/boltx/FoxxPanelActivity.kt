package app.boltx

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import app.boltx.data.ConnState
import app.boltx.vpn.Foxx
import app.boltx.vpn.VpnBus

/**
 * Foxx's accounts, sign-in, servers and settings: the Arman VPN core's own panel, served by the core on loopback
 * and opened here already signed in (one-time link from the core's local token). Sign-in to the user's own
 * Firefox Account happens inside it (codes and CAPTCHA prompts are shown by the panel; the user answers them).
 */
class FoxxPanelActivity : ComponentActivity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                // Only the core's own panel loads here; anything else (help links) goes to the browser.
                override fun shouldOverrideUrlLoading(view: WebView, req: android.webkit.WebResourceRequest): Boolean {
                    val host = req.url.host ?: return true
                    if (host == "127.0.0.1") return false
                    runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, req.url)) }
                    return true
                }
            }
            webChromeClient = WebChromeClient()
            setBackgroundColor(0xFF070B14.toInt())
        }
        setContentView(web)
        web.loadData("<body style='background:#070B14;color:#9fb;font-family:sans-serif;padding:24px'>Foxx…</body>", "text/html", "utf-8")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })
        Thread {
            val st = VpnBus.status.value
            val r = runCatching {
                // Mozilla blocks some networks (Iran: HTTP 451): while BoltX is connected with another core, the panel's
                // sign-in and API calls go through it.
                if (foxxConnected()) Foxx.ensure(this, true, Foxx.runningUpstream)
                else Foxx.ensure(this, false, if (st.state == ConnState.Connected) "127.0.0.1:${st.socksPort}" else "")
                Foxx.panelUrl(this)
            }
            runOnUiThread {
                r.onSuccess { web.loadUrl(it) }.onFailure {
                    VpnBus.log("foxx", "panel: ${it.message}")
                    web.loadData("<body style='background:#070B14;color:#f88;font-family:sans-serif;padding:24px'>${android.text.Html.escapeHtml(it.message ?: "error")}</body>", "text/html", "utf-8")
                }
            }
        }.start()
    }

    private fun foxxConnected() = VpnBus.status.value.coreId == "mozilla" && VpnBus.status.value.state != ConnState.Idle

    override fun onDestroy() {
        super.onDestroy()
        web.destroy()
        // The panel's own instance ends with the panel unless the VPN is using Foxx.
        if (!foxxConnected()) Foxx.stop()
    }
}
