package app.boltx.vpn

import org.json.JSONArray
import org.json.JSONObject

/**
 * Config of Geph5's own client (geph5-client, geph-official/geph5, MPL-2.0). The broker sources and keys are
 * the public defaults the official Geph app ships (binaries/geph5-app/default-config.yaml at the pinned commit).
 * JSON is valid YAML, which is what geph5-client reads.
 */
object GephConfig {
    /** One free exit from the broker's net status. */
    data class Exit(val host: String, val country: String, val city: String, val load: Double, val addr: String)

    fun build(
        secret: String,
        socksPort: Int?,
        controlPort: Int,
        exitHost: String = "",
        dryRun: Boolean = false,
        cache: String? = null,
    ): JSONObject {
        val broker = JSONObject().put("priority_race", JSONObject()
            .put("1500", JSONObject().put("aws_lambda", JSONObject()
                .put("function_name", "geph-lambda-bouncer").put("region", "us-east-1")
                .put("obfs_key", "855MJGAMB58MCPJBB97NADJ36D64WM2T:C4TN2M1H68VNMRVCCH57GDV2C5VN6V3RB8QMWP235D0P4RT2ACV7GVTRCHX3EC37")))
            .put("1000", fronted("https://gcore.com/", "broker-gcore.geph.io"))
            .put("0", fronted("https://fonts.bunny.net/", "geph-broker-d5ff98b7.b-cdn.net"))
            .put("500", fronted("https://www.cdn77.com/", "1826209743.rsc.cdn77.org")))
        return JSONObject()
            .put("socks5_listen", socksPort?.let { "127.0.0.1:$it" } ?: JSONObject.NULL)
            .put("http_proxy_listen", JSONObject.NULL)
            .put("pac_listen", JSONObject.NULL)
            .put("control_listen", "127.0.0.1:$controlPort")
            .put("exit_constraint", exitConstraint(exitHost))
            .put("allow_direct", false)
            .put("cache", cache ?: JSONObject.NULL)
            .put("broker", broker)
            .put("tunneled_broker", JSONObject().put("direct", "https://broker.geph.io"))
            .put("broker_keys", JSONObject()
                .put("master", "88c1d2d4197bed815b01a22cadfc6c35aa246dddb553682037a118aebfaa3954")
                .put("mizaru_free", "0558216cbab7a9c46f298f4c26e171add9af87d0694988b8a8fe52ee932aa754")
                .put("mizaru_plus", "cf6f58868c6d9459b3a63bc2bd86165631b3e916bad7f62b578cd9614e0bcb3b")
                .put("mizaru_bw", MIZARU_BW))
            .put("port_forward", JSONArray())
            .put("spoof_dns", false)
            .put("passthrough_china", false)
            .put("allow_lan", false)
            .put("dry_run", dryRun)
            .put("credentials", JSONObject().put("secret", secret))
            .put("sess_metadata", JSONObject())
            .put("task_limit", JSONObject.NULL)
    }

    /**
     * geph5-client's ExitConstraint (serde snake_case): "" = auto, a two-letter country code = {"country": "DE"}
     * (Geph picks the best exit in that country), anything else = an exit hostname (lists saved by build.11).
     */
    fun exitConstraint(exit: String): Any {
        val e = exit.trim()
        return when {
            e.isEmpty() -> "auto"
            e.length == 2 && e.all { it.isLetter() } -> JSONObject().put("country", e.uppercase())
            else -> JSONObject().put("hostname", e)
        }
    }

    /** One row of the exit picker: a country with its free exits' best direct ping (-1 = none answered). */
    data class Country(val code: String, val exits: Int, val bestPing: Int)

    /** Free exits grouped by country, best ping first among those that answered, then by code. */
    fun byCountry(exits: List<Pair<String, Int>>): List<Country> = exits
        .filter { it.first.length == 2 }
        .groupBy { it.first.uppercase() }
        .map { (cc, l) -> Country(cc, l.size, l.map { it.second }.filter { it > 0 }.minOrNull() ?: -1) }
        .sortedWith(compareBy({ if (it.bestPing > 0) it.bestPing else Int.MAX_VALUE }, { it.code }))

    /** Regional-indicator flag for a two-letter code. */
    fun flag(cc: String): String = if (cc.length != 2) "" else
        String(Character.toChars(0x1F1E6 + (cc[0].uppercaseChar() - 'A'))) + String(Character.toChars(0x1F1E6 + (cc[1].uppercaseChar() - 'A')))

    private fun fronted(front: String, host: String) = JSONObject().put("fronted", JSONObject().put("front", front).put("host", host))

    /** One newline-terminated JSON-RPC request for geph5-client's control port (nanorpc over TCP). */
    fun rpcRequest(method: String, params: JSONArray = JSONArray(), id: Int = 1): String =
        JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params).put("id", id).toString() + "\n"

    /** The answer's result with Rust's Result<T, String> unwrapped ({"Ok": x} / {"Err": e}). */
    fun rpcResult(line: String): Any? {
        val o = JSONObject(line)
        o.optJSONObject("error")?.let { throw IllegalStateException(it.optString("message", it.toString())) }
        val r = o.opt("result")
        if (r is JSONObject && r.length() == 1) {
            if (r.has("Err")) throw IllegalStateException(r.get("Err").toString())
            if (r.has("Ok")) return r.get("Ok")
        }
        return r
    }

    /** Exits a free account may use, from a net_status result ({"exits": {host: [pubkey, descriptor, metadata]}}). */
    fun freeExits(netStatus: JSONObject): List<Exit> {
        val exits = netStatus.optJSONObject("exits") ?: return emptyList()
        val out = mutableListOf<Exit>()
        for (host in exits.keys()) {
            val t = exits.optJSONArray(host) ?: continue
            val d = t.optJSONObject(1) ?: continue
            val levels = t.optJSONObject(2)?.optJSONArray("allowed_levels")
            val free = levels == null || (0 until levels.length()).any { levels.optString(it).equals("free", true) }
            if (!free) continue
            out += Exit(host, d.optString("country"), d.optString("city"), d.optDouble("load", 0.0), d.optString("c2e_listen"))
        }
        return out.sortedWith(compareBy({ it.country }, { it.city }, { it.host }))
    }

    private const val MIZARU_BW = "3082010a0282010100d0ae53a794ea37bf2e100cb3a872177ec6c11e8375fdcbf92960ce0293465674eb1426a1841b7622a58979a5ff3f8aa2301a621545e9b90bb39d1a6bfda19d6ca1aae74a3192ddfd2b9558eb652c3c2c22f42bdde272852fb67d93cae5846213512c474bf799844aee019bf718f6fa64223be06364459fc8dec66796b141d450d730c4fffe1cac7df8f05591560afa44bcf274f6c0e2303b39c21ab09d19b459ee594512b8341f3d407c026e2509f42c6d89f82f6a3a36fd5c05ad423cd99ad39089403eb9122ea60ef6648afff65438e8e26ce41fa55b9b18741965c77a627bae947bd38fc345e9adab42d6c458f6e194e4232cfd3f04924d5a5e932fe769610203010001"
}
