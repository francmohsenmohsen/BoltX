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
        // WARP over WireGuard at each obfuscation level, against the local Xray wireguard server (e2e script).
        File(out, "wg.txt").takeIf { it.exists() }?.readText()?.trim()?.split(' ')?.let { (priv, serverPub) ->
            val wp = app.boltx.vpn.WarpProfile(priv, serverPub, "172.16.0.2", null, listOf(0, 0, 0), endpoint = "127.0.0.1:25182", mtu = 1420)
            for (lvl in listOf("engine", "light", "balanced", "heavy", "off")) w("wg-$lvl", XrayConfig.forWarp(wp.copy(obfs = lvl), base))
            w("wg-ping", XrayConfig.forWarpPing(wp, base))
        }
        // JSON subscription: each element a full config, run as BoltX runs it (flat settings, BoltX's own inbound).
        val json = app.boltx.data.XrayLinkParser.parseAny(File(out, "json-sub.txt").readText(), "sub")
        check(json.size == 4) { "JSON subscription fixture: expected 4 profiles, got ${json.size}" }
        check(!XrayConfig.hasUsableProxy(json[3].raw)) { "info entry must not be delay-tested" }
        listOf("json-auto", "json-single", "json-chain").zip(json.take(3)).forEach { (n, s) ->
            w(n, XrayConfig.forLink(s.raw, base))
            // What the app's delay test runs for a JSON profile: the whole config on a SOCKS port.
            w("$n-test", XrayConfig.forJsonTest(s.raw, base.copy(bypassIran = false), 10808))
        }
    }
}
