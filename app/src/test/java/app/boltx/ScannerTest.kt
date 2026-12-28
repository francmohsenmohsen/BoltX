package app.boltx

import app.boltx.vpn.Scanner
import app.boltx.vpn.WarpRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ScannerTest {
    @Test fun h2CandidatesKnownFirstAndSized() {
        val c = Scanner.h2Candidates("fast", "v4", Random(1))
        assertEquals(24, c.size)
        assertEquals("162.159.199.2" to 443, c[0])
        assertTrue(c.all { it.first.startsWith("162.159.198.") || it.first.startsWith("162.159.199.") })
        assertEquals(c.size, c.toSet().size)
        assertTrue(Scanner.h2Candidates("deep", "both", Random(2)).any { it.first.contains(':') })
    }

    @Test fun h3OnlyGatewayAddresses() {
        val c = Scanner.h3Candidates("deep", "v4")
        assertEquals(28, c.size)
        assertTrue(c.all { it.first in setOf("162.159.198.1", "162.159.198.2", "162.159.199.1", "162.159.199.2") })
    }

    @Test fun routeRoundTrip() {
        val r = WarpRoute("masque_h2", "2606:4700:103::2", 443, "chatgpt.com")
        assertEquals("[2606:4700:103::2]:443", r.hostPort)
        assertEquals(r, WarpRoute.decode(r.encode()))
        assertEquals("162.159.199.2" to 8443, WarpRoute.splitHostPort("162.159.199.2:8443"))
    }
}
