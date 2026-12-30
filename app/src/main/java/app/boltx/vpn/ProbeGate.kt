package app.boltx.vpn

import java.net.InetSocketAddress
import java.net.Socket

/**
 * Decides whether a core really carries traffic (build.14: no false «traffic OK»).
 *  1. Wait until the core's own listener is up on its port (connectable), never probing before it.
 *  2. Probe with a real HTTPS request through that port.
 *  3. «Connected» only when the core's process is still alive afterwards and never reported a bind error, so a
 *     probe answered by another program that holds the port (Geph on 10830 answered by Foxx's WARP) is a failure.
 * Times in the log are the real elapsed time, not the budget.
 */
class ProbeGate(
    private val tag: String,
    private val port: Int,
    /** Null for an in-process core (Xray); otherwise the core's process. */
    private val alive: (() -> Boolean)? = null,
    private val bindError: () -> String? = { null },
    private val connectable: (Int) -> Boolean = ::canConnect,
    private val probe: (Int, Int) -> Result<Int> = { p, t -> Probe.check(p, t) },
    private val now: () -> Long = System::currentTimeMillis,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
    private val log: (String) -> Unit = { VpnBus.log(tag, it) },
) {
    sealed interface Outcome {
        data class Ok(val ms: Int, val tries: Int) : Outcome
        /** The core failed (exited, bind error, port answered by someone else): show the error, never «connected». */
        data class Failed(val reason: String) : Outcome
        /** No traffic within the budget, or stopped from outside ([keepGoing] false / [failed] true). */
        data class NoTraffic(val reason: String) : Outcome
    }

    private fun dead(): String? {
        bindError()?.let { return "could not open its port 127.0.0.1:$port: $it" }
        if (alive != null && !alive.invoke()) return "the core process exited"
        return null
    }

    fun run(timeoutMs: Int, keepGoing: () -> Boolean = { true }, stepDeadline: () -> Long = { Long.MAX_VALUE },
            failed: () -> Boolean = { false }): Outcome {
        val t0 = now()
        val deadline = t0 + timeoutMs
        fun elapsed() = "${(now() - t0) / 1000.0} s"
        // 1. the core's listener
        var listening = false
        while (!listening) {
            dead()?.let { log("FAILED after ${elapsed()}: $it"); return Outcome.Failed(it) }
            if (!keepGoing() || failed()) return Outcome.NoTraffic("stopped after ${elapsed()} (no listener yet)")
            if (now() >= minOf(deadline, stepDeadline())) {
                val why = "no listener on 127.0.0.1:$port after ${elapsed()}"
                log("gave up: $why"); return Outcome.NoTraffic(why)
            }
            if (connectable(port)) { listening = true; log("listener up on 127.0.0.1:$port after ${elapsed()}") } else sleep(250)
        }
        // 2. real traffic through it
        var tries = 0; var lastErr = ""
        while (true) {
            dead()?.let { log("FAILED after ${elapsed()}: $it"); return Outcome.Failed(it) }
            if (!keepGoing() || failed()) return Outcome.NoTraffic("stopped after ${elapsed()}: ${lastErr.ifBlank { "no traffic yet" }}")
            val end = minOf(deadline, stepDeadline())
            if (now() >= end) {
                val why = "no traffic through 127.0.0.1:$port after ${elapsed()}: ${lastErr.ifBlank { "no answer" }}"
                log("gave up: $why"); return Outcome.NoTraffic(why)
            }
            val left = (end - now()).toInt().coerceIn(1000, 8000)
            val r = probe(port, left)
            tries++
            if (r.isSuccess) {
                // 3. still the chosen core?
                dead()?.let {
                    val why = "a probe passed but $it — the port is answered by another program, not this core"
                    log("FAILED after ${elapsed()}: $why"); return Outcome.Failed(why)
                }
                val ms = r.getOrDefault(0)
                log("traffic OK through 127.0.0.1:$port ($ms ms, try $tries, ${elapsed()})")
                return Outcome.Ok(ms, tries)
            }
            val err = r.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName } ?: "?"
            if (err != lastErr || tries % 5 == 0) log("no traffic yet through 127.0.0.1:$port after ${elapsed()}: $err")
            lastErr = err
            sleep(400)
        }
    }

    companion object {
        fun canConnect(port: Int): Boolean = runCatching {
            Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 500); true }
        }.getOrDefault(false)
    }
}

/**
 * Single-flight connect (build.14): one connect at a time per plan. The same plan again while it is connecting or
 * connected is ignored (a double tap, or the activity and the quick tile both asking), so a core never starts twice
 * and Xray is never restarted by a duplicate. Another plan (a core switch) always goes through.
 */
class ConnectGate(private val debounceMs: Long = 3000, private val now: () -> Long = System::currentTimeMillis) {
    private var key: String? = null
    private var at = 0L
    private var active = false

    /** True when this request should run; false for a duplicate of the one running. */
    @Synchronized fun begin(planKey: String): Boolean {
        if (planKey == key && (active || now() - at < debounceMs)) return false
        key = planKey; at = now(); active = true
        return true
    }

    /** The connection ended (stopped, failed or revoked): the next request runs whatever it is. */
    @Synchronized fun end() { active = false; key = null }

    @get:Synchronized val running: Boolean get() = active
}
