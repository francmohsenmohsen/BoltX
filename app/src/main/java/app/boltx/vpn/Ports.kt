package app.boltx.vpn

import java.net.InetSocketAddress
import java.net.ServerSocket

/**
 * Every local port BoltX's cores and engines use, as fixed ranges that never overlap (build.14: Geph's SOCKS on
 * 10830 had collided with the Foxx core's WARP engine, which then answered Geph's traffic check).
 * A core takes the first free port of its own range ([pick]); a port held by anything else is skipped, never shared.
 */
object Ports {
    data class Range(val id: String, val first: Int, val last: Int) {
        init { require(first in 1025..65535 && last in first..65535) }
        val default: Int get() = first
        operator fun contains(p: Int) = p in first..last
        val size: Int get() = last - first + 1
    }

    /** BoltX's own SOCKS inbound that hev-socks5-tunnel feeds (Xray, the router in front of every core); user-set, default 10808. */
    val XRAY = Range("xray", 10808, 10809)
    /** The Foxx core's SOCKS5 listener (proxy.listen). */
    val FOXX_SOCKS = Range("foxx", 10850, 10852)
    /** The Foxx core's WARP engines (its own for Mozilla, and BoltX's side WARP for the ports Mozilla refuses). */
    val FOXX_WARP = Range("foxx-warp", 10853, 10855)
    /** The Foxx core's private dashboard / local API. */
    val FOXX_DASHBOARD = Range("foxx-dashboard", 10856, 10858)
    /** BoltX's WARP core over MASQUE (usque); WARP over WireGuard runs inside Xray and takes no port. */
    val WARP_MASQUE = Range("warp", 10860, 10864)
    /** Lantern's SOCKS5. */
    val LANTERN = Range("lantern", 10870, 10874)
    /** Geph's SOCKS5 and its control port (SOCKS + 1). */
    val GEPH = Range("geph", 10880, 10885)
    /** Geph's control port while only the settings sheet runs it (sign-up, exit list). */
    val GEPH_SETTINGS = Range("geph-settings", 10886, 10889)
    /** The Aether core «اتر». */
    val AETHER = Range("aether", 10890, 10894)
    /** Delay tests of full JSON Xray configs (each its own temporary Xray instance). */
    val XRAY_TEST = Range("xray-test", 10900, 10949)

    val all = listOf(XRAY, FOXX_SOCKS, FOXX_WARP, FOXX_DASHBOARD, WARP_MASQUE, LANTERN, GEPH, GEPH_SETTINGS, AETHER, XRAY_TEST)

    /** True when nothing listens on 127.0.0.1:[port] (we can bind it ourselves). */
    fun isFree(port: Int): Boolean = runCatching {
        ServerSocket().use { s -> s.reuseAddress = false; s.bind(InetSocketAddress("127.0.0.1", port)); true }
    }.getOrDefault(false)

    /**
     * The first port p of [r] such that p..p+count-1 are all inside [r], none is in [avoid] (BoltX's own SOCKS and
     * HTTP ports, chosen by the user), and all are free. Throws when the whole range is taken.
     */
    fun pick(r: Range, avoid: Set<Int> = emptySet(), count: Int = 1, free: (Int) -> Boolean = ::isFree): Int {
        for (p in r.first..(r.last - count + 1)) {
            val ports = p until p + count
            if (ports.none { it in avoid } && ports.all(free)) return p
        }
        throw IllegalStateException("${r.id}: every local port ${r.first}–${r.last} is in use by another program")
    }

    /** Logs and returns [pick]'s port; says so when the default was taken. */
    fun pickLogged(tag: String, r: Range, avoid: Set<Int> = emptySet(), count: Int = 1): Int {
        val p = pick(r, avoid, count)
        if (p != r.default) VpnBus.log(tag, "port ${r.default} is in use; using 127.0.0.1:$p (its own range ${r.first}–${r.last})")
        return p
    }
}
