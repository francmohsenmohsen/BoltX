package app.boltx.vpn

import libv2ray.Libv2ray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * "Allow insecure" for Xray 26: the core removed `allowInsecure`, so BoltX reads the certificate the server
 * shows (Libv2ray.fetchTlsCertSha256) and pins its SHA-256 (`pinnedPeerCertSha256`).
 */
object XrayCert {
    private val cache = ConcurrentHashMap<String, String>()

    fun sha256(host: String, port: Int, sni: String): String? {
        val key = "$host:$port/$sni"
        cache[key]?.let { return it }
        val res = runCatching {
            JSONObject(Libv2ray.fetchTlsCertSha256(JSONObject().put("address", host).put("port", port)
                .put("serverName", sni).put("timeoutMs", 8000).toString()))
        }.getOrNull()
        val hash = res?.optString("sha256")?.takeIf { it.isNotBlank() }
        if (hash == null) VpnBus.log("xray", "allow insecure: could not read the certificate of $host:$port (${res?.optString("error")})")
        else { VpnBus.log("xray", "allow insecure: pinned the certificate of $host:$port"); cache[key] = hash }
        return hash
    }
}
