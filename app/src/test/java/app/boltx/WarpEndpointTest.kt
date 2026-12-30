package app.boltx

import app.boltx.vpn.EndpointRace
import app.boltx.vpn.Scanner
import app.boltx.vpn.WarpScanMode
import app.boltx.vpn.XrayConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** WARP: per-endpoint timeout, next endpoint on no data, hard total budget, scan modes and endpoint pools. */
class WarpEndpointTest {
    private class Clock { var t = 0L }

    @Test fun nextEndpointAfterTimeoutThenWinner() {
        val clk = Clock()
        val budgets = mutableListOf<Int>()
        // Each failing endpoint uses its whole budget (no handshake / no data), the third passes.
        val out = EndpointRace<String>(12_000, 60_000, now = { clk.t }).run(sequenceOf("a", "b", "c", "d")) { e, budget ->
            budgets += budget; clk.t += budget; e == "c"
        }
        assertEquals("c", out.winner)
        assertEquals(listOf("a", "b", "c"), out.tried)
        assertEquals(listOf(12_000, 12_000, 12_000), budgets)
    }

    @Test fun totalBudgetEndsTheRaceInsteadOfHanging() {
        val clk = Clock()
        val out = EndpointRace<Int>(12_000, 60_000, now = { clk.t }).run(generateSequence(0) { it + 1 }) { _, budget -> clk.t += budget; false }
        assertNull(out.winner)
        assertTrue(out.timedOut)
        assertEquals(5, out.tried.size)        // 5 × 12 s = 60 s, then it stops (endless candidates)
        assertTrue(clk.t <= 60_000)
    }

    @Test fun lastTryGetsOnlyWhatIsLeftAndCrashesCountAsFailures() {
        val clk = Clock()
        val budgets = mutableListOf<Int>()
        val out = EndpointRace<Int>(15_000, 40_000, now = { clk.t }).run(sequenceOf(1, 2, 3, 4)) { e, b ->
            budgets += b; clk.t += b; if (e == 1) throw IllegalStateException("boom"); false
        }
        assertEquals(listOf(15_000, 15_000, 10_000), budgets)
        assertNull(out.winner); assertTrue(out.timedOut)
    }

    @Test fun cancelStopsAtOnce() {
        val out = EndpointRace<Int>(12_000, 60_000).run(sequenceOf(1, 2), keepGoing = { false }) { _, _ -> true }
        assertNull(out.winner); assertEquals(0, out.tried.size)
    }

    @Test fun scanModes() {
        assertEquals(WarpScanMode.TURBO, WarpScanMode.of("turbo"))
        assertEquals(WarpScanMode.TURBO, WarpScanMode.of("fast"))
        assertEquals(WarpScanMode.FULL, WarpScanMode.of("deep"))
        assertTrue(WarpScanMode.TURBO.done(1, 1, 12))
        assertTrue(!WarpScanMode.BALANCED.done(5, 9, 16) && WarpScanMode.BALANCED.done(6, 9, 16))
        assertEquals(2, WarpScanMode.GUARANTEED.passes)
        assertEquals(listOf("b", "a"), WarpScanMode.BALANCED.rank(listOf("a" to 300L, "b" to 90L)))
        assertEquals(listOf("a", "b"), WarpScanMode.TURBO.rank(listOf("a" to 300L, "b" to 90L)))
    }

    @Test fun wgPoolsOnlyWarpRanges() {
        val pools = listOf("162.159.192.", "162.159.193.", "162.159.195.", "188.114.96.", "188.114.97.", "188.114.98.", "188.114.99.")
        val v4 = Scanner.wgCandidates("full", "v4", Random(3))
        assertEquals("engage.cloudflareclient.com" to 2408, v4[0])
        assertTrue(v4.drop(1).all { (h, p) -> pools.any { h.startsWith(it) } && p in Scanner.WG_PORTS })
        val v6 = Scanner.wgCandidates("turbo", "v6", Random(4))
        assertTrue(v6.first().first.startsWith("2606:4700:d"))
        assertTrue(v6.last().first.contains('.'))     // IPv4 follows when IPv6 does not answer
        assertTrue(4198 in Scanner.WG_PORTS && 1701 in Scanner.WG_PORTS)
    }

    @Test fun obfuscationLevels() {
        assertNull(XrayConfig.obfsNoises("off"))
        assertEquals(2, XrayConfig.obfsNoises("engine")!!.length())
        assertEquals(5, XrayConfig.obfsNoises("heavy")!!.length())
    }
}
