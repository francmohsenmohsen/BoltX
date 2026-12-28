package app.boltx.vpn

import app.boltx.data.ConnState
import kotlinx.coroutines.flow.MutableStateFlow

/** Live status published by BoltVpnService and observed by the UI (same process). */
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
    )

    val status = MutableStateFlow(Status())

    fun set(transform: (Status) -> Status) { status.value = transform(status.value) }
}
