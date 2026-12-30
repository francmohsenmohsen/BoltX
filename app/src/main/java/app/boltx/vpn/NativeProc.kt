package app.boltx.vpn

import java.io.File
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * A core that ships as an executable in the APK's native library dir (lib*.so, extracted at install because
 * the app uses legacy JNI packaging). Android 10+ only allows exec from there. Output lines go to the log.
 * Every running one is in [running], so a connect, disconnect or core switch can stop all of them ([stopAll]).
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
    /** The core's own words when it could not bind its port (e.g. «Address already in use (os error 98)»). */
    @Volatile var bindError: String? = null
        private set
    val name: String get() = File(cmd.first()).name
    /** The process id while it runs (for [Reaper], which must not touch processes BoltX still owns). */
    @Volatile var pid: Int? = null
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
        VpnBus.log(tag, "process started: $name (exists=${File(cmd.first()).exists()}, exec=${File(cmd.first()).canExecute()})")
        proc = p
        pid = pidOf(p)
        running += this
        Thread({
            runCatching {
                p.inputStream.bufferedReader().forEachLine { raw ->
                    val line = raw.substringAfter(" UTC ", raw).trim()
                    if (line.isNotEmpty()) {
                        lastLine = line
                        if (bindError == null && isBindError(line)) bindError = line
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
        return if (p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) { running -= this; p.exitValue() } else { stop(); null }
    }

    /** Asks the process to exit (SIGTERM), waits up to [capMs], then kills it (SIGKILL). */
    fun stop(capMs: Long = STOP_CAP_MS) {
        val p = proc ?: run { running -= this; return }
        proc = null
        running -= this
        runCatching { p.destroy() }
        val exited = runCatching { p.waitFor(capMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        if (!exited) {
            VpnBus.log(tag, "$name did not exit within ${capMs / 1000.0} s; killed")
            runCatching { p.destroyForcibly(); p.waitFor(1000, TimeUnit.MILLISECONDS) }
        }
    }

    companion object {
        const val STOP_CAP_MS = 3000L
        /** Every core process this app started that has not been stopped. */
        val running: MutableSet<NativeProc> = Collections.synchronizedSet(LinkedHashSet())

        fun isBindError(line: String): Boolean {
            val l = line.lowercase()
            return "address already in use" in l || "os error 98" in l || "eaddrinuse" in l ||
                ("bind" in l && "permission denied" in l)
        }

        /** Stops every running core process at once: SIGTERM, up to [capMs] in all, then SIGKILL. Returns how many. */
        fun stopAll(capMs: Long = STOP_CAP_MS): Int {
            val list = synchronized(running) { running.toList() }
            if (list.isEmpty()) return 0
            val threads = list.map { p -> Thread({ p.stop(capMs) }, "boltx-stop").apply { isDaemon = true; start() } }
            threads.forEach { it.join(capMs + 1500) }
            return list.size
        }
    }
}

/**
 * Finds core processes of this app that no [NativeProc] owns any more (an engine a core started itself, such as the
 * Foxx core's WARP engine libaether.so, left behind when its parent was killed; or a core of an app process that
 * died) and ends them, so the next core never finds its port taken.
 */
object Reaper {
    /** Executables of BoltX's cores and their engines. */
    val coreNames = setOf("libfoxx.so", "libgeph5.so", "libaether.so", "libboltxlantern.so", "libusque.so", "libpsiphon.so")

    /** True when [cmdline] (argv) is one of BoltX's core executables from [libDir]. */
    fun matches(cmdline: List<String>, libDir: String, names: Set<String> = coreNames): Boolean {
        val exe = cmdline.firstOrNull()?.trim().orEmpty()
        if (exe.isEmpty()) return false
        val f = File(exe)
        return f.name in names && (f.parent == libDir || exe.startsWith(libDir.trimEnd('/') + "/"))
    }

    /** argv of [pid] from /proc, or null when unreadable. */
    private fun cmdline(pid: Int): List<String>? = runCatching {
        File("/proc/$pid/cmdline").readBytes().toString(Charsets.UTF_8).split('\u0000').filter { it.isNotEmpty() }
    }.getOrNull()

    /** The pids of this app's core processes not in [owned]. */
    fun orphans(libDir: String, owned: Set<Int>, self: Int = android.os.Process.myPid()): List<Int> =
        (File("/proc").list() ?: emptyArray()).mapNotNull { it.toIntOrNull() }
            .filter { it != self && it !in owned }
            .filter { pid -> cmdline(pid)?.let { matches(it, libDir) } == true }

    /** Ends orphaned core processes: SIGTERM, then SIGKILL after [capMs]. Returns their pids. */
    fun killOrphans(libDir: String, capMs: Long = NativeProc.STOP_CAP_MS): List<Int> {
        val owned = synchronized(NativeProc.running) { NativeProc.running.mapNotNull { it.pid } }.toSet()
        val pids = runCatching { orphans(libDir, owned) }.getOrDefault(emptyList())
        if (pids.isEmpty()) return pids
        pids.forEach { pid ->
            VpnBus.log("vpn", "leftover core process ${cmdline(pid)?.firstOrNull()?.let { File(it).name } ?: "?"} (pid $pid): stopping it")
            runCatching { android.os.Process.sendSignal(pid, 15) }
        }
        val deadline = System.currentTimeMillis() + capMs
        while (System.currentTimeMillis() < deadline && pids.any { File("/proc/$it").exists() }) Thread.sleep(100)
        pids.filter { File("/proc/$it").exists() }.forEach { pid ->
            VpnBus.log("vpn", "leftover core process pid $pid did not exit within ${capMs / 1000} s; killed")
            runCatching { android.os.Process.killProcess(pid) }
        }
        return pids
    }
}

/** The Linux pid of [p] (Process.pid() where the runtime has it, else the implementation's private field). */
internal fun pidOf(p: Process): Int? =
    runCatching { (Process::class.java.getMethod("pid").invoke(p) as Long).toInt() }.getOrNull()
        ?: runCatching { p.javaClass.getDeclaredField("pid").apply { isAccessible = true }.getInt(p) }.getOrNull()
