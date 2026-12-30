package app.boltx.vpn

import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Tries endpoints one after another, each with at most [perTryMs] and all together within [totalMs]:
 * the first one that carries real traffic wins; an endpoint that does not answer in time is dropped and the next
 * one is tried; when the total budget is spent the race ends with a failure instead of waiting forever.
 *
 * Every try runs on its own worker thread and is abandoned when it has not returned [graceMs] after its budget,
 * so a try that blocks (a blackholed endpoint, a core that never answers, a stop that hangs) can never hold the
 * race: the next endpoint starts and the race still ends within [totalMs] + [graceMs].
 */
class EndpointRace<T>(
    private val perTryMs: Int,
    private val totalMs: Int,
    private val now: () -> Long = System::currentTimeMillis,
    /** Shortest try worth starting; a smaller remainder ends the race. */
    private val minTryMs: Int = 3000,
    private val graceMs: Long = 1500,
    /** Told about each try that had to be abandoned because it did not return in time. */
    private val onHung: (T, Int) -> Unit = { _, _ -> },
) {
    data class Outcome<T>(val winner: T?, val tried: List<T>, val timedOut: Boolean)

    /** [attempt] gets the endpoint and its budget in ms and returns true when traffic got through. [keepGoing] = still wanted. */
    fun run(candidates: Sequence<T>, keepGoing: () -> Boolean = { true }, attempt: (T, Int) -> Boolean): Outcome<T> {
        val start = now()
        val tried = mutableListOf<T>()
        val pool: ExecutorService = Executors.newCachedThreadPool { r -> Thread(r, "endpoint-try").apply { isDaemon = true } }
        try {
            for (c in candidates) {
                if (!keepGoing()) return Outcome(null, tried, false)
                val left = totalMs - (now() - start)
                if (left < minTryMs) return Outcome(null, tried, true)
                tried += c
                val budget = minOf(perTryMs.toLong(), left).toInt()
                val f = pool.submit(Callable { attempt(c, budget) })
                val ok = try {
                    f.get(budget + graceMs, TimeUnit.MILLISECONDS)
                } catch (_: TimeoutException) {
                    f.cancel(true); onHung(c, budget); false
                } catch (_: Exception) {
                    false
                }
                if (ok) return Outcome(c, tried, false)
            }
            return Outcome(null, tried, totalMs - (now() - start) < minTryMs)
        } finally {
            pool.shutdownNow()
        }
    }
}
