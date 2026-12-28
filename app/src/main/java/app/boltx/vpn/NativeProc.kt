package app.boltx.vpn

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * A core that ships as an executable in the APK's native library dir (lib*.so, extracted at install because
 * the app uses legacy JNI packaging). Android 10+ only allows exec from there. Output lines go to the log.
 */
class NativeProc(
    private val tag: String,
    private val cmd: List<String>,
    private val dir: File,
    private val env: Map<String, String> = emptyMap(),
    private val unsetEnv: List<String> = emptyList(),
    private val onLine: (String) -> Unit = {},
) {
    @Volatile private var proc: Process? = null
    @Volatile var lastLine: String = ""
        private set

    fun start(): NativeProc {
        dir.mkdirs()
        val pb = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true)
        pb.environment().putAll(env)
        unsetEnv.forEach { pb.environment().remove(it) }
        val p = try {
            pb.start()
        } catch (e: Exception) {
            VpnBus.log(tag, "could not start ${cmd.first()}: ${e.message}")
            throw IllegalStateException("$tag: could not start its engine (${e.message})", e)
        }
        VpnBus.log(tag, "process started: ${File(cmd.first()).name} (exists=${File(cmd.first()).exists()}, exec=${File(cmd.first()).canExecute()})")
        proc = p
        Thread({
            runCatching {
                p.inputStream.bufferedReader().forEachLine { raw ->
                    val line = raw.substringAfter(" UTC ", raw).trim()
                    if (line.isNotEmpty()) {
                        lastLine = line
                        VpnBus.log(tag, line)
                        onLine(line)
                    }
                }
            }
        }, "boltx-$tag-out").apply { isDaemon = true }.start()
        return this
    }

    val alive: Boolean get() = proc?.isAlive == true

    fun exitCode(): Int? = proc?.let { if (it.isAlive) null else it.exitValue() }

    /** Runs to completion (for one-shot commands like register); returns the exit code or null on timeout. */
    fun waitFor(timeoutMs: Long): Int? {
        val p = proc ?: return null
        return if (p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) p.exitValue() else { stop(); null }
    }

    fun stop() {
        val p = proc ?: return
        proc = null
        runCatching { p.destroy() }
        runCatching { if (!p.waitFor(1500, TimeUnit.MILLISECONDS)) p.destroyForcibly() }
    }
}
