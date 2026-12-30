package app.boltx.vpn

/**
 * «پیدا کردن نقطه اتصال»: how the WARP WireGuard scan collects endpoints. Every probe is a real data test (a request
 * through a WireGuard outbound with that endpoint), so an endpoint that answers the handshake but passes no data
 * never counts. [parallel] probes run at once; the scan stops when [enough] endpoints passed.
 */
enum class WarpScanMode(val id: String, val candidates: Int, val parallel: Int, val enough: Int, val passes: Int) {
    /** First healthy endpoint wins (default). */
    TURBO("turbo", 12, 4, 1, 1),
    /** Find 6, pick the lowest delay. */
    BALANCED("balanced", 16, 4, 6, 1),
    /** Test everything, pick the lowest delay (slower). */
    FULL("full", 32, 6, Int.MAX_VALUE, 1),
    /** Quiet: few probes, one at a time. */
    STEALTH("stealth", 4, 1, 1, 1),
    /** Each endpoint must pass data twice; best of those (slowest). */
    GUARANTEED("guaranteed", 12, 2, Int.MAX_VALUE, 2);

    /** True when the scan can stop: enough passed, or every candidate finished. */
    fun done(passed: Int, finished: Int, total: Int): Boolean = passed >= enough || finished >= total

    /** Endpoints to connect, best first. */
    fun <T> rank(hits: List<Pair<T, Long>>): List<T> =
        (if (this == TURBO || this == STEALTH) hits else hits.sortedBy { it.second }).map { it.first }

    companion object {
        fun of(id: String): WarpScanMode = when (id) {
            "fast" -> TURBO
            "deep" -> FULL
            else -> values().firstOrNull { it.id == id } ?: TURBO
        }
    }
}
