package app.boltx

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import app.boltx.data.AppState
import app.boltx.data.ConnState
import app.boltx.data.CoreSettingsSchema
import app.boltx.data.CoreSettingsStore
import app.boltx.data.Engine
import app.boltx.data.XrayServer
import app.boltx.data.coreSettingsDataStore
import app.boltx.ui.BoltXApp
import app.boltx.ui.Lang
import app.boltx.ui.S
import app.boltx.ui.theme.BoltXTheme
import app.boltx.vpn.BoltVpnService
import app.boltx.vpn.Plan
import app.boltx.vpn.VpnBus
import app.boltx.vpn.XrayConfig
import app.boltx.vpn.XrayTuning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.log10

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val state = AppState(
        app.getSharedPreferences("boltx", Context.MODE_PRIVATE),
        CoreSettingsStore(app.coreSettingsDataStore, viewModelScope),
    )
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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val state = vm.state
        state.engine = object : Engine {
            override fun connect(coreId: String) = startVpn(coreId)
            override fun disconnect() = BoltVpnService.stop(this@MainActivity)
        }
        state.pinger = { servers, onResult, onDone -> pingServers(servers, onResult, onDone) }
        observeVpn()
        setContent {
            BoltXTheme { BoltXApp(state) }
        }
    }

    private fun startVpn(coreId: String) {
        val state = vm.state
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
        lifecycleScope.launch {
            VpnBus.status.collect { st ->
                state.conn = st.state
                state.connectedCore = if (st.state == ConnState.Connected) st.coreId else null
                state.connectedVia = st.via
                if (st.state == ConnState.Idle) {
                    state.livePing = 0; state.exitIp = null; state.liveCountry = null; state.speedHistory.clear()
                    st.error?.let { err ->
                        state.notice = (if (state.lang == Lang.FA) "اتصال برقرار نشد: " else "Could not connect: ") + err
                        VpnBus.set { it.copy(error = null) }
                    }
                } else {
                    state.livePing = st.ping ?: 0
                    state.exitIp = st.ip
                    state.liveCountry = st.country
                    if (st.sample != lastSample && st.state == ConnState.Connected) {
                        lastSample = st.sample
                        // Log scale: 1 KB/s ~ 0.4, 1 MB/s ~ 0.85, 10 MB/s ~ 1.
                        state.speedHistory.add((log10(1.0 + st.rxRate) / 7.0).toFloat().coerceIn(0.02f, 1f))
                        if (state.speedHistory.size > 40) state.speedHistory.removeAt(0)
                    }
                }
            }
        }
    }

    /** Real latency of each Xray config through the Xray core (Libv2ray.measureOutboundDelay), 6 at a time. */
    private fun pingServers(servers: List<XrayServer>, onResult: (String, Int) -> Unit, onDone: () -> Unit) {
        val state = vm.state
        fun v(key: String) = CoreSettingsSchema.fields("xray").firstOrNull { it.key == key }?.let { state.coreValue("xray", it) }.orEmpty()
        val tuning = XrayTuning(
            fingerprint = v("fp").ifBlank { "chrome" }, fragment = v("fragment") == "true",
            fragLength = v("fragLen").ifBlank { "10-20" }, fragInterval = v("fragInt").ifBlank { "10-20" },
            mux = false, allowInsecure = v("insecure") == "true", bypassIran = false,
        )
        lifecycleScope.launch {
            val gate = Semaphore(6)
            withContext(Dispatchers.IO) {
                runCatching { libv2ray.Libv2ray.initCoreEnv(java.io.File(filesDir, "xray").absolutePath, "") }
                servers.map { srv ->
                    async {
                        gate.withPermit {
                            val ms = runCatching {
                                val cfg = XrayConfig.forPing(srv.raw, tuning) ?: return@runCatching -1L
                                libv2ray.Libv2ray.measureOutboundDelay(cfg, XrayConfig.TEST_URL)
                            }.getOrDefault(-1L)
                            val shown = if (ms <= 0) -1 else ms.toInt()
                            withContext(Dispatchers.Main) { onResult(srv.id, shown) }
                        }
                    }
                }.awaitAll()
            }
            onDone()
        }
    }
}
