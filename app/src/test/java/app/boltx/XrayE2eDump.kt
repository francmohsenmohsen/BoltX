package app.boltx

import app.boltx.vpn.Dialer
import app.boltx.vpn.XrayConfig
import app.boltx.vpn.XrayTuning
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Writes the configs BoltX generates for the end-to-end check (scripts/xray-e2e.sh), which runs them in the
 * same Patt Xray core the APK ships and sends real traffic through them. Only runs when BOLTX_E2E_DIR is set.
 */
class XrayE2eDump {
    @Test fun dump() {
        val dir = System.getenv("BOLTX_E2E_DIR") ?: return assumeTrue(false)
        val out = File(dir).apply { mkdirs() }
        val vless = File(out, "vless.txt").readText().trim()
        val vmess = File(out, "vmess.txt").readText().trim()
        val base = XrayTuning.from({ "" }, bypassIran = true, logFile = null)
        fun w(n: String, s: String) = File(out, "$n.json").writeText(s)
        w("vless-full", XrayConfig.forLink(vless, base))
        w("vmess-full", XrayConfig.forLink(vmess, base))
        w("vless-ping", XrayConfig.forPing(vless, base.copy(bypassIran = false))!!)
        w("vmess-ping", XrayConfig.forPing(vmess, base.copy(bypassIran = false))!!)
        w("vmess-allopts", XrayConfig.forLink(vmess, base.copy(blockAds = true, directList = listOf("example.org", "8.8.4.4/32"),
            blockList = listOf("bad.example"), httpPort = 10899, mux = true, logLevel = "debug", domainStrategy = "IPIfNonMatch")))
        w("socks-upstream", XrayConfig.forSocksUpstream(10870, base))
        w("vless-via-socks", XrayConfig.forLink(vless, base, Dialer.Socks(10870)))
    }
}
