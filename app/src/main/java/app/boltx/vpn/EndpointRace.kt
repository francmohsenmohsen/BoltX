package app.boltx.vpn

/**
 * Tries endpoints one after another, each with at most [perTryMs] and all together within [totalMs]:
 * the first one that carries real traffic wins; an endpoint that does not answer in time is dropped and the next
 * one is tried; when the total budget is spent the race ends with a failure instead of waiting forever.
 */
class EndpointRace<T>(
    private val perTryMs: Int,
    private val totalMs: Int,
    private val now: () -> Long = System::currentTimeMillis,
    /** Shortest try worth starting; a smaller remainder ends the race. */
    private val minTryMs: Int = 3000,
) {
    data class Outcome<T>(val winner: T?, val tried: List<T>, val timedOut: Boolean)

    /** [attempt] gets the endpoint and its budget in ms and returns true when traffic got through. [keepGoing] = still wanted. */
    fun run(candidates: Sequence<T>, keepGoing: () -> Boolean = { true }, attempt: (T, Int) -> Boolean): Outcome<T> {
        val start = now()
        val tried = mutableListOf<T>()
        for (c in candidates) {
            if (!keepGoing()) return Outcome(null, tried, false)
            val left = totalMs - (now() - start)
            if (left < minTryMs) return Outcome(null, tried, true)
            tried += c
            val budget = minOf(perTryMs.toLong(), left).toInt()
            if (runCatching { attempt(c, budget) }.getOrDefault(false)) return Outcome(c, tried, false)
        }
        return Outcome(null, tried, totalMs - (now() - start) < minTryMs)
    }
}
