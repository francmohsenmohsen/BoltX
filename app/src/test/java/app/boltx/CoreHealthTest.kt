package app.boltx

import app.boltx.vpn.ConnectGate
import app.boltx.vpn.NativeProc
import app.boltx.vpn.Ports
import app.boltx.vpn.ProbeGate
import app.boltx.vpn.Reaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** build.14: separate ports per core, leftovers stopped, no false «traffic OK», one start per connect. */
class CoreHealthTest {

    // ---- 1. ports

    @Test fun noTwoCoresOrEnginesShareAPort() {
        val seen = mutableMapOf<Int, String>()
        for (r in Ports.all) for (p in r.first..r.last) {
            seen[p]?.let { fail("port $p is in both ${it} and ${r.id}") }
            seen[p] = r.id
        }
        val defaults = Ports.all.map { it.default }
        assertEquals("default ports must be distinct", defaults.size, defaults.toSet().size)
        // The ports that collided in build.13: 10830 (Geph vs the Foxx core's WARP engine) belongs to nobody now.
        assertTrue(Ports.all.none { 10830 in it })
        // Geph needs SOCKS + control inside its own range.
        assertTrue(Ports.GEPH.size >= 2)
        assertEquals(10808, Ports.XRAY.default)
    }

    @Test fun pickSkipsTakenAndAvoidedPorts() {
        val taken = setOf(10850)
        assertEquals(10851, Ports.pick(Ports.FOXX_SOCKS, free = { it !in taken }))
        assertEquals(10852, Ports.pick(Ports.FOXX_SOCKS, avoid = setOf(10851), free = { it !in taken }))
        // pairs (Geph): both ports free and inside the range
        assertEquals(10882, Ports.pick(Ports.GEPH, count = 2, free = { it != 10881 }))
        try { Ports.pick(Ports.FOXX_SOCKS, free = { false }); fail("expected every port taken") } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("10850"))
        }
    }

    @Test fun isFreeSeesARealListener() {
        ServerSocket().use { s ->
            s.bind(InetSocketAddress("127.0.0.1", 0))
            assertFalse(Ports.isFree(s.localPort))
        }
    }

    // ---- 2. leftovers

    @Test fun stopAllEndsEveryCoreWithinTheCap() {
        val dir = File(System.getProperty("java.io.tmpdir"), "boltx-reaper").apply { mkdirs() }
        // one that exits on SIGTERM, one that ignores it (must be killed after the cap)
        val polite = NativeProc("t1", listOf("sh", "-c", "sleep 30"), dir).start()
        val stubborn = NativeProc("t2", listOf("sh", "-c", "trap '' TERM; while true; do sleep 1; done"), dir).start()
        Thread.sleep(300)
        assertTrue(polite.alive && stubborn.alive)
        val t0 = System.currentTimeMillis()
        val n = NativeProc.stopAll(capMs = 1500)
        val took = System.currentTimeMillis() - t0
        assertTrue("stopped $n", n >= 2)
        assertFalse(polite.alive); assertFalse(stubborn.alive)
        assertTrue("took $took ms", took < 4000)
        assertTrue(NativeProc.running.none { it === polite || it === stubborn })
    }

    @Test fun reaperOnlyMatchesBoltXCores() {
        val lib = "/data/app/~~x/app.boltx-1/lib/arm64"
        assertTrue(Reaper.matches(listOf("$lib/libaether.so", "--masque", "--bind", "127.0.0.1:10830"), lib))
        assertTrue(Reaper.matches(listOf("$lib/libfoxx.so", "-data", "/x"), lib))
        assertTrue(Reaper.matches(listOf("$lib/libgeph5.so"), lib))
        assertFalse(Reaper.matches(listOf("/system/bin/sh"), lib))
        assertFalse(Reaper.matches(listOf("/other/app/lib/libaether.so"), lib))
        assertFalse(Reaper.matches(emptyList(), lib))
    }

    @Test fun bindErrorsAreRecognised() {
        assertTrue(NativeProc.isBindError("socks5 loop stopped err=Address already in use (os error 98)"))
        assertTrue(NativeProc.isBindError("listen tcp 127.0.0.1:10850: bind: address already in use"))
        assertFalse(NativeProc.isBindError("traffic OK"))
    }

    // ---- 3. no false «traffic OK»

    /** A fake core that exits at once because its port is taken; the port is answered by another program. */
    @Test fun coreThatExitsOnBindErrorIsNeverConnected() {
        ServerSocket().use { other ->
            other.bind(InetSocketAddress("127.0.0.1", 0))
            val port = other.localPort
            val dir = File(System.getProperty("java.io.tmpdir"), "boltx-bind").apply { mkdirs() }
            val core = NativeProc("geph", listOf("sh", "-c", "echo 'socks5 loop stopped err=Address already in use (os error 98)'; exit 2"), dir).start()
            Thread.sleep(500)
            var probes = 0
            val r = ProbeGate("geph", port, alive = { core.alive }, bindError = { core.bindError },
                probe = { _, _ -> probes++; Result.success(120) }, log = {}).run(5000)
            assertTrue("got $r", r is ProbeGate.Outcome.Failed)
            assertEquals("must not even probe a port its core does not own", 0, probes)
        }
    }

    @Test fun coreThatDiesDuringTheProbeIsNotConnected() {
        val alive = AtomicBoolean(true)
        val r = ProbeGate("foxx", 1, alive = { alive.get() }, connectable = { true },
            probe = { _, _ -> alive.set(false); Result.success(80) }, sleep = {}, log = {}).run(5000)
        assertTrue("got $r", r is ProbeGate.Outcome.Failed)
    }

    @Test fun noProbeBeforeTheListenerAndRealElapsedTime() {
        var t = 0L
        var up = false
        val lines = mutableListOf<String>()
        var probes = 0
        val r = ProbeGate("foxx", 10850, alive = { true }, connectable = { up }, now = { t },
            sleep = { ms -> t += ms; if (t >= 3000) up = true },
            probe = { _, _ -> probes++; t += 200; Result.success(200) }, log = { lines += it }).run(120_000)
        assertTrue(r is ProbeGate.Outcome.Ok)
        assertEquals(1, probes)
        assertTrue(lines.first(), lines.first().startsWith("listener up on 127.0.0.1:10850 after 3.0 s"))
        // a give-up says how long it really waited, not the budget
        var t2 = 0L
        val lines2 = mutableListOf<String>()
        ProbeGate("foxx", 10850, alive = { true }, connectable = { false }, now = { t2 }, sleep = { t2 += it }, log = { lines2 += it })
            .run(120_000, stepDeadline = { 1_000 })
        assertTrue(lines2.last(), lines2.last().contains("after 1.0 s"))
        assertFalse(lines2.any { it.contains("120") })
    }

    // ---- 4. single start per connect

    @Test fun duplicateConnectRequestsRunOnce() {
        var now = 0L
        val g = ConnectGate(debounceMs = 3000, now = { now })
        assertTrue(g.begin("foxx-plan"))
        now += 2000; assertFalse("double tap", g.begin("foxx-plan"))
        now += 20_000; assertFalse("still connected", g.begin("foxx-plan"))
        assertTrue("core switch goes through", g.begin("geph-plan"))
        g.end()
        assertTrue("after disconnect", g.begin("geph-plan"))
    }

    @Test fun concurrentRequestsStartOneCore() {
        val g = ConnectGate()
        val starts = AtomicInteger()
        val threads = List(8) { Thread { if (g.begin("same")) starts.incrementAndGet() } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        assertEquals(1, starts.get())
    }
}
