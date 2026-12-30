package app.boltx.vpn

import app.boltx.data.ConnState
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/** Live status published by BoltVpnService and observed by the UI (same process), plus a small log ring. */
object VpnBus {
    data class Status(
        val state: ConnState = ConnState.Idle,
        val coreId: String? = null,
        /** Non-null when the connection went through a chain, e.g. "warp" for the WARP fallback. */
        val via: String? = null,
        val error: String? = null,
        val ip: String? = null,
        val country: String? = null,
        val ping: Int? = null,
        /** Download rate sample in bytes/s (one per second while connected). */
        val rxRate: Long = 0,
        val sample: Long = 0,
        /** What the engine is doing right now while connecting (e.g. "MASQUE 162.159.199.2:443 · chatgpt.com"). */
        val detail: String? = null,
        /** How the winning route was reached, e.g. "MASQUE · HTTP/2 · 162.159.199.2:443". */
        val route: String? = null,
        /** Milliseconds from tapping connect to the first request getting through. */
        val connectMs: Long? = null,
        /** When the connection came up (for the duration on Home), and bytes through the tunnel since then. */
        val connectedAt: Long = 0,
        val rxBytes: Long = 0,
        val txBytes: Long = 0,
        /** Local SOCKS port of the running router (Xray), for the UI's own checks. */
        val socksPort: Int = XrayConfig.SOCKS_PORT,
    )

    val status = MutableStateFlow(Status())

    /** Updated from the service's threads at once (connect worker, monitor, probes): one change at a time. */
    @Synchronized fun set(transform: (Status) -> Status) { status.value = transform(status.value) }

    // ---- logs (Settings → Logs): one log per core ----

    /** The separate logs shown as tabs in Settings → Logs. */
    enum class Channel { XRAY, WARP, LANTERN, GEPH, FOXX, APP }

    /** Which log a line's tag belongs to. */
    fun channelOf(tag: String): Channel = when (tag.lowercase()) {
        "xray", "xray-log", "delay" -> Channel.XRAY
        "warp", "usque", "masque", "aether" -> Channel.WARP
        "lantern" -> Channel.LANTERN
        "geph" -> Channel.GEPH
        "foxx" -> Channel.FOXX
        else -> Channel.APP
    }

    private const val MAX = 600
    private val lines = Channel.values().associateWith { ArrayDeque<String>() }
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    val logVersion = MutableStateFlow(0L)

    fun log(tag: String, msg: String) {
        val line = "${fmt.format(Date())} [$tag] ${msg.take(400)}"
        val q = lines.getValue(channelOf(tag))
        synchronized(lines) {
            q.addLast(line)
            while (q.size > MAX) q.removeFirst()
        }
        logVersion.value = logVersion.value + 1
        runCatching { android.util.Log.i("BoltX", line) }
    }

    fun logText(channel: Channel): String = synchronized(lines) { lines.getValue(channel).joinToString("\n") }

    fun clearLog(channel: Channel) {
        synchronized(lines) { lines.getValue(channel).clear() }
        logVersion.value = logVersion.value + 1
    }
}
