package app.boltx

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import app.boltx.data.AppState
import app.boltx.data.appearanceDataStore
import app.boltx.data.AppearanceStore
import app.boltx.ui.theme.Look
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import app.boltx.data.ConnState
import app.boltx.data.CoreSettingsSchema
import app.boltx.data.CoreSettingsStore
import app.boltx.data.Engine
import app.boltx.data.L
import app.boltx.data.Opt
import app.boltx.data.XrayServer
import app.boltx.data.XrayTools
import app.boltx.data.coreSettingsDataStore
import app.boltx.ui.BoltXApp
import app.boltx.ui.Lang
import app.boltx.ui.S
import app.boltx.ui.theme.BoltXTheme
import app.boltx.vpn.BoltVpnService
import app.boltx.vpn.Geph
import app.boltx.vpn.Lantern
import app.boltx.vpn.LearnedRoutes
import app.boltx.vpn.Masque
import app.boltx.vpn.Plan
import app.boltx.vpn.VpnBus
import app.boltx.vpn.XrayCert
import app.boltx.vpn.XrayConfig
import app.boltx.vpn.XrayTuning
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import kotlin.math.log10

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val state = AppState(
        app.getSharedPreferences("boltx", Context.MODE_PRIVATE),
        CoreSettingsStore(app.coreSettingsDataStore, viewModelScope),
    )

    init {
        // «رابط کاربری»: read once before the first frame (tiny file) so a saved design never flashes the default.
        val store = AppearanceStore(app.appearanceDataStore, viewModelScope)
        runBlocking { withTimeoutOrNull(700) { runCatching { store.read() }.getOrNull() } }?.let { Look.a = it }
        Look.store = store
    }
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var pendingPlan: String? = null

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val plan = pendingPlan
        pendingPlan = null
        if (res.resultCode == RESULT_OK && plan != null) {
            BoltVpnService.start(this, plan)
        } else {
            vm.state.notice = S.get("need_vpn_perm", vm.state.lang)
            vm.state.conn = ConnState.Idle
        }
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Foxx sign-in (Mozilla's page in BoltX's own view) came back: show the new account. */
    private val fxaSignIn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshCoreInfo()
        if (vm.state.foxx.open) vm.state.foxx.backend?.refresh() else vm.state.foxx.backend?.closed()
    }

    /** Result text of a QR scan / QR image goes to the Xray tab's importer. */
    var onQrText: ((String) -> Unit)? = null

    private val qrScan = registerForActivityResult(ScanContract()) { res -> res.contents?.let { onQrText?.invoke(it) } }

    private val qrImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val text = withContext(Dispatchers.Default) { runCatching { decodeQr(uri) }.getOrNull() }
            if (text != null) onQrText?.invoke(text) else onQrText?.invoke("")
        }
    }

    /** A text/JSON config file picked from storage goes to the same importer. */
    private val textFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            }
            onQrText?.invoke(text.orEmpty())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        Look.systemDark =
            (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        Plan.lanternShipped = File(applicationInfo.nativeLibraryDir, "libboltxlantern.so").exists()
        Plan.gephShipped = File(applicationInfo.nativeLibraryDir, "libgeph5.so").exists()
        Plan.foxxShipped = File(applicationInfo.nativeLibraryDir, "libfoxx.so").exists()
        Plan.aetherShipped = File(applicationInfo.nativeLibraryDir, "libaether.so").exists()
        val state = vm.state
        state.engine = object : Engine {
            override fun connect(coreId: String) = startVpn(coreId)
            override fun disconnect() = BoltVpnService.stop(this@MainActivity)
        }
        state.tools = tools
        state.onCoreAction = { core, key -> coreAction(core, key) }
        state.foxx.backend = app.boltx.vpn.FoxxController(this, state.foxx, { state.lang == Lang.FA }) {
            fxaSignIn.launch(Intent(this, FxaSignInActivity::class.java))
        }
        refreshCoreInfo()
        observeVpn()
        setContent {
            BoltXTheme {
                BoltXApp(
                    state,
                    platform = object : app.boltx.ui.Platform {
                        override fun scanQr(onText: (String) -> Unit) {
                            onQrText = onText
                            qrScan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false).setOrientationLocked(false)
                                .setPrompt(if (state.lang == Lang.FA) "QR کانفیگ را جلوی دوربین بگیرید" else "Point the camera at a config QR code"))
                        }
                        override fun qrFromImage(onText: (String) -> Unit) {
                            onQrText = onText
                            qrImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        override fun pickFile(onText: (String) -> Unit) {
                            onQrText = onText
                            textFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
                        }
                        override fun share(text: String) {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                            startActivity(Intent.createChooser(send, null))
                        }
                        override fun openVpnSystemSettings() {
                            runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) }
                        }
                        override fun clearXrayLog() { runCatching { BoltVpnService.xrayLogFile(this@MainActivity).writeText("") } }
                        override fun xrayLog(): String = runCatching { BoltVpnService.xrayLogFile(this@MainActivity).readText().takeLast(20000) }.getOrDefault("")
                    },
                )
            }
        }
    }

    private fun decodeQr(uri: Uri): String? {
        val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val src = RGBLuminanceSource(bmp.width, bmp.height, px)
        return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(src))).text
    }

    private fun refreshCoreInfo() {
        val state = vm.state
        state.coreInfo["warp/forgetRoutes"] = LearnedRoutes(this).count("warp").toString()
        if (Plan.foxxShipped) {
            val n = File(app.boltx.vpn.Foxx.dir(this), "accounts").listFiles()?.count { it.isDirectory } ?: 0
            state.foxxHasAccount = n > 0
            state.coreInfo["mozilla/account"] = if (state.lang == Lang.FA) (if (n > 0) "$n حساب" else "حسابی ندارد") else (if (n > 0) "$n account${if (n > 1) "s" else ""}" else "none")
        }
        if (Plan.lanternShipped) {
            val auto = Opt("", L("خودکار", "Auto"))
            val ln = Lantern(this)
            state.dynamicOptions["lantern/country"] = listOf(auto) + ln.countries().map { (cc, en) -> Opt(cc, L(app.boltx.data.Countries.name(cc, true).let { if (it == cc.uppercase()) en else it }, en)) }
            state.coreInfo["lantern/quota"] = ln.quotaText(state.lang == Lang.FA)
                ?: if (state.lang == Lang.FA) "هنوز گزارشی نیامده؛ بعد از اتصال لنترن از سرورش خوانده می‌شود" else "No report yet; read from Lantern's server once connected"
        }
        if (Plan.gephShipped) {
            val g = Geph(this)
            val faRows = g.exitCountries(true).toMap(); val en = g.exitCountries(false)
            state.dynamicOptions["geph/exit"] = listOf(Opt("", L("خودکار (بهترین خروجی)", "Auto (best exit)"))) + en.map { (cc, label) -> Opt(cc, L(faRows[cc] ?: label, label)) }
            if (gephBusy == null) {
                state.coreInfo["geph/refreshServers"] = if (en.isEmpty()) "—" else en.size.toString()
                val fa = state.lang == Lang.FA
                state.coreInfo["geph/account"] = if (g.hasAccount) (if (fa) "حساب گپ ذخیره شده ✅" else "Geph account saved ✅") else (if (fa) "حساب ندارد" else "No account")
                state.coreInfo.remove("geph/guestLogin")
            }
        }
    }

    @Volatile private var gephBusy: Thread? = null

    /**
     * Geph in the background (not while Geph is connected): [signUpOnly] = «ورود مهمان گپ» (Geph's own free sign-up,
     * then the exit list); otherwise the free exit list with pings (signing up first if there is no account yet).
     */
    private fun gephRefresh(signUpOnly: Boolean = false) {
        if (!Plan.gephShipped || gephBusy != null) return
        val state = vm.state
        if (VpnBus.status.value.coreId == "geph" && VpnBus.status.value.state != app.boltx.data.ConnState.Idle) {
            state.coreInfo["geph/guestLogin"] = if (state.lang == Lang.FA) "اول قطع کنید" else "Disconnect first"
            return
        }
        val infoKey = if (signUpOnly) "geph/guestLogin" else "geph/refreshServers"
        gephBusy = Thread {
            val g = Geph(this)
            // Geph's control port for the settings sheet: its own range, never a port another core uses.
            val gephCtl = runCatching { app.boltx.vpn.Ports.pick(app.boltx.vpn.Ports.GEPH_SETTINGS) }.getOrDefault(app.boltx.vpn.Ports.GEPH_SETTINGS.default)
            val show: (String) -> Unit = { msg -> runOnUiThread { state.coreInfo[infoKey] = msg.removePrefix("Geph · ") } }
            val r = runCatching {
                if (signUpOnly) {
                    val had = g.hasAccount
                    g.ensureAccount(gephCtl, show)
                    VpnBus.log("geph", if (had) "guest sign-in: saved account kept" else "guest sign-in: free account created")
                    runCatching { g.refreshExits(gephCtl, show) }.onFailure { VpnBus.log("geph", "exit list: ${it.message}") }
                } else g.refreshExits(gephCtl, show)
            }
            r.onFailure { VpnBus.log("geph", (if (signUpOnly) "guest sign-in: " else "exit list: ") + it.message) }
            gephBusy = null
            runOnUiThread {
                refreshCoreInfo()
                val fa = state.lang == Lang.FA
                state.coreInfo[infoKey] = r.fold(
                    { if (signUpOnly) (if (fa) "انجام شد ✅" else "Done ✅") else Geph(this).exitCountries(false).size.toString() },
                    { (if (fa) "ناموفق: " else "Failed: ") + (it.message ?: "error").take(60) },
                )
            }
        }.apply { isDaemon = true }
        gephBusy?.start()
    }

    private fun coreAction(core: String, key: String) {
        when ("$core/$key") {
            "warp/forgetRoutes" -> LearnedRoutes(this).clear("warp")
            "lantern/resetLantern" -> Lantern(this).resetAccount()
            "aether/resetAether" -> if (VpnBus.status.value.coreId == "aether" && VpnBus.status.value.state != app.boltx.data.ConnState.Idle) {
                vm.state.notice = if (vm.state.lang == Lang.FA) "اول قطع کنید" else "Disconnect first"
            } else { app.boltx.vpn.Aether(this).reset(); VpnBus.log("aether", "identity cleared; a new one is registered on the next connect") }
            "aether/resetSni" -> {
                val fs = app.boltx.data.CoreSettingsSchema.fields("aether")
                for (k in listOf("sni", "sniList")) fs.firstOrNull { it.key == k }?.let { vm.state.setCoreValue("aether", it, it.default) }
                getSharedPreferences("aether", MODE_PRIVATE).edit().remove("winner").apply()
                VpnBus.log("aether", "SNI list reset to the defaults; saved winner cleared")
            }
            "geph/_open" -> if (Plan.gephShipped && Geph(this).hasAccount && !Geph(this).hasExits) gephRefresh()
            "geph/refreshServers" -> gephRefresh()
            "geph/guestLogin" -> gephRefresh(signUpOnly = true)
            "geph/logout" -> if (gephBusy == null) { Geph(this).signOut(); VpnBus.log("geph", "signed out: saved account cleared") }
            "mozilla/signIn" -> fxaSignIn.launch(Intent(this, FxaSignInActivity::class.java))
            "mozilla/manage" -> { vm.state.foxx.page = app.boltx.data.FoxxPage.Main; vm.state.foxx.open = true }
            "warp/resetAccount" -> { Masque(this).resetAccount(); getSharedPreferences("warp", MODE_PRIVATE).edit().clear().apply() }
        }
        refreshCoreInfo()
    }

    private var lastConnect = "" to 0L

    private fun startVpn(coreId: String) {
        val state = vm.state
        // Debounce: a second tap on the same core while it is starting does nothing (the service is single-flight too).
        val now = System.currentTimeMillis()
        if (state.conn == ConnState.Connecting && lastConnect.first == coreId && now - lastConnect.second < 3000) return
        lastConnect = coreId to now
        when (val r = Plan.build(state, coreId)) {
            is Plan.Result.Problem -> {
                state.notice = if (state.lang == Lang.FA) r.fa else r.en
            }
            is Plan.Result.Ok -> {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                state.conn = ConnState.Connecting
                val ask = VpnService.prepare(this)
                if (ask != null) {
                    pendingPlan = r.json
                    vpnPermission.launch(ask)
                } else {
                    BoltVpnService.start(this, r.json)
                }
            }
        }
    }

    /** Mirrors the service's live status into the Compose state. */
    private fun observeVpn() {
        val state = vm.state
        var lastSample = -1L
        var lastState = ConnState.Idle
        lifecycleScope.launch {
            VpnBus.status.collect { st ->
                state.conn = st.state
                state.connectedCore = if (st.state == ConnState.Connected) st.coreId else null
                state.connectedVia = st.via
                state.connectDetail = if (st.state == ConnState.Connecting) st.detail else null
                state.connectedRoute = if (st.state == ConnState.Connected) st.route else null
                state.connectMs = if (st.state == ConnState.Connected) st.connectMs else null
                state.connectedAt = if (st.state == ConnState.Connected) st.connectedAt else 0L
                state.rxTotal = if (st.state == ConnState.Connected) st.rxBytes else 0L
                state.txTotal = if (st.state == ConnState.Connected) st.txBytes else 0L
                if (st.state != lastState) { lastState = st.state; refreshCoreInfo() }
                if (st.state == ConnState.Idle) {
                    state.livePing = 0; state.exitIp = null; state.liveCountry = null; state.speedHistory.clear(); state.liveRx = 0
                    st.error?.let { err ->
                        val marker = BoltVpnService.LANTERN_COUNTRY_FAILED
                        if (err.contains(marker)) {
                            // «از من بپرس»: show the prompt; the country and the core stay as the user chose.
                            state.lanternPrompt = err.substringAfter(marker).take(2)
                            state.notice = null
                        } else
                        state.notice = (if (state.lang == Lang.FA) "اتصال برقرار نشد: " else "Could not connect: ") + err
                        VpnBus.set { it.copy(error = null) }
                    }
                } else {
                    state.livePing = st.ping ?: 0
                    state.exitIp = st.ip
                    state.liveCountry = st.country
                    if (st.sample != lastSample && st.state == ConnState.Connected) {
                        lastSample = st.sample
                        state.liveRx = st.rxRate
                        // Log scale: 1 KB/s ~ 0.4, 1 MB/s ~ 0.85, 10 MB/s ~ 1.
                        state.speedHistory.add((log10(1.0 + st.rxRate) / 7.0).toFloat().coerceIn(0.02f, 1f))
                        if (state.speedHistory.size > 40) state.speedHistory.removeAt(0)
                    }
                }
            }
        }
    }

    private fun xrayTuning(): XrayTuning {
        val v = CoreSettingsSchema.values("xray", vm.state.coreSettings["xray"])
        return XrayTuning.from({ v[it].orEmpty() }, bypassIran = false, logFile = null).copy(mux = false, pinCert = XrayCert::sha256)
    }

    private val jsonGate = Semaphore(2)
    private val jsonPort = java.util.concurrent.atomic.AtomicInteger(0)

    /** Full JSON config (balancers, loopback hops) run on its own SOCKS port; the time of a generate_204 through it. */
    private fun jsonDelay(raw: String, tuning: app.boltx.vpn.XrayTuning, budgetMs: Long): Long {
        val port = app.boltx.vpn.Ports.XRAY_TEST.first + (jsonPort.getAndIncrement() % app.boltx.vpn.Ports.XRAY_TEST.size)
        val ctl = libv2ray.Libv2ray.newCoreController(object : libv2ray.CoreCallbackHandler {
            override fun startup(): Long = 0
            override fun shutdown(): Long = 0
            override fun onEmitStatus(p0: Long, p1: String?): Long = 0
        })
        try {
            ctl.startLoop(XrayConfig.forJsonTest(raw, tuning, port), 0)
            val deadline = System.currentTimeMillis() + budgetMs
            var last: Throwable? = null
            while (System.currentTimeMillis() < deadline) { // a balancer settles once its observatory has probed
                val r = app.boltx.vpn.Probe.check(port, minOf(8000L, budgetMs).toInt())
                r.getOrNull()?.let { return it.toLong().coerceAtLeast(1) }
                last = r.exceptionOrNull(); Thread.sleep(500)
            }
            throw IllegalStateException(last?.message ?: "timeout")
        } finally {
            runCatching { ctl.stopLoop() }
        }
    }

    private val tools = object : XrayTools {
        /** Real latency of each config through the Xray core (Libv2ray.measureOutboundDelay), 6 at a time. */
        override fun delayTest(servers: List<XrayServer>, onResult: (String, Int) -> Unit, onDone: () -> Unit) {
            val tuning = xrayTuning()
            lifecycleScope.launch {
                val gate = Semaphore(6)
                withContext(Dispatchers.IO) {
                    runCatching { libv2ray.Libv2ray.initCoreEnv(File(filesDir, "xray").absolutePath, "") }
                    servers.map { srv ->
                        async {
                            gate.withPermit {
                                // Runs without the VPN: the core dials from BoltX's own process, directly.
                                val json = app.boltx.data.XrayLinkParser.isJson(srv.raw)
                                // Info-only entries (e.g. remaining quota) point at loopback: one short try, then «—».
                                val infoOnly = json && !XrayConfig.hasUsableProxy(srv.raw)
                                val ms = runCatching {
                                    if (json) jsonGate.withPermit { jsonDelay(srv.raw, tuning, if (infoOnly) 3000 else 12000) } else {
                                        val cfg = XrayConfig.forPing(srv.raw, tuning) ?: throw IllegalArgumentException("unsupported link")
                                        libv2ray.Libv2ray.measureOutboundDelay(cfg, XrayConfig.TEST_URL)
                                    }
                                }.onFailure { e ->
                                    VpnBus.log("delay", "${srv.remark.ifBlank { srv.host }}: ${e.message ?: e.javaClass.simpleName}")
                                }.getOrDefault(-1L)
                                if (ms > 0) VpnBus.log("delay", "${srv.remark.ifBlank { srv.host }}: $ms ms")
                                val shown = if (ms > 0) ms.toInt() else if (infoOnly) NO_SERVER else -1
                                withContext(Dispatchers.Main) { onResult(srv.id, shown) }
                            }
                        }
                    }.awaitAll()
                }
                onDone()
            }
        }

        override fun tcping(servers: List<XrayServer>, onResult: (String, Int) -> Unit, onDone: () -> Unit) {
            lifecycleScope.launch {
                val gate = Semaphore(16)
                withContext(Dispatchers.IO) {
                    servers.map { srv ->
                        async {
                            gate.withPermit {
                                val ms = runCatching {
                                    val t0 = System.nanoTime()
                                    Socket().use { it.connect(InetSocketAddress(srv.host, srv.port), 3000) }
                                    ((System.nanoTime() - t0) / 1_000_000).toInt().coerceAtLeast(1)
                                }.getOrDefault(-1)
                                withContext(Dispatchers.Main) { onResult(srv.id, ms) }
                            }
                        }
                    }.awaitAll()
                }
                onDone()
            }
        }

        override fun fetch(url: String, onDone: (Result<app.boltx.data.Fetched>) -> Unit) {
            lifecycleScope.launch {
                val r = withContext(Dispatchers.IO) {
                    val direct = runCatching { get(url, null) }
                    if (direct.isSuccess || vm.state.conn != ConnState.Connected) direct
                    else runCatching { get(url, Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", VpnBus.status.value.socksPort))) }
                }
                onDone(r)
            }
        }

        private fun get(url: String, proxy: Proxy?): app.boltx.data.Fetched {
            val c = (if (proxy != null) URL(url).openConnection(proxy) else URL(url).openConnection()) as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "v2rayNG/1.10.5")
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val headers = c.headerFields.filterKeys { it != null }.mapValues { it.value.firstOrNull().orEmpty() }
            return app.boltx.data.Fetched(c.inputStream.bufferedReader().use { it.readText() }, headers).also { c.disconnect() }
        }
    }
}

/** Delay result of an entry with no real server (shown as «—»). */
const val NO_SERVER = -2
