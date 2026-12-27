package io.github.mangi.eta.agent.runtime

import android.os.Process
import android.os.SystemClock
import io.github.mangi.eta.core.StorageUsage
import org.json.JSONException
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

internal data class CrashRecord(
    val time: Long,
    val process: String,
    val kind: String,
    val error: String = "",
    val frames: List<String> = emptyList(),
    /** 31.2：进程起来多久崩的（毫秒）；系统导入的记录没有，是 -1。 */
    val uptimeMs: Long = -1,
    /** 31.2：崩在哪个版本；老记录和系统导入的记录没有，是 0。 */
    val versionCode: Long = 0,
    /** 2026122301：崩的时候堆用了多少、最多能用多少（MB）；老记录和系统导入的记录没有，是 -1。 */
    val heapUsedMb: Int = -1,
    val heapMaxMb: Int = -1,
) {
    fun json(): JSONObject = JSONObject().put("time", time).put("process", process).put("kind", kind)
        .put("error", error).put("frames", JSONArray(frames)).put("uptimeMs", uptimeMs).put("versionCode", versionCode)
        .put("heapUsedMb", heapUsedMb).put("heapMaxMb", heapMaxMb)
}

internal class LocalCrashLog(context: Context) {
    private val directory = File(context.filesDir, "crash")
    private val file = File(directory, "records.json")
    private val packageName = context.packageName

    private data class State(val clearedAt: Long = 0, val records: List<CrashRecord> = emptyList())

    private fun processLabel(name: String?) = when (name) {
        packageName -> "main"
        "$packageName:voice" -> ":voice"
        "$packageName:recognition" -> ":recognition"
        else -> "other"
    }

    fun fatalHandler(process: String?, previous: Thread.UncaughtExceptionHandler) =
        Thread.UncaughtExceptionHandler { thread, error ->
            try {
                val frames = error.stackTrace.take(20).map { frame ->
                    // Fixed module labels and source line numbers only. Applications can supply
                    // their own StackTraceElements, including arbitrary text in method/file names.
                    val module = when {
                        frame.className.startsWith("io.github.mangi.eta.agent.runtime.") -> "runtime"
                        frame.className.startsWith("io.github.mangi.eta.agent.voice.") -> "voice"
                        frame.className.startsWith("io.github.mangi.eta.ui.") -> "ui"
                        frame.className.startsWith("io.github.mangi.eta.data.") -> "data"
                        frame.className.startsWith("io.github.mangi.eta.") -> "app"
                        frame.className.startsWith("android.") -> "android"
                        else -> "other"
                    }
                    "$module:${frame.lineNumber.coerceIn(0, 999999)}"
                }
                val type = when (error) {
                    is OutOfMemoryError -> "OutOfMemoryError"
                    is StackOverflowError -> "StackOverflowError"
                    is NullPointerException -> "NullPointerException"
                    is IllegalArgumentException -> "IllegalArgumentException"
                    is IllegalStateException -> "IllegalStateException"
                    is IndexOutOfBoundsException -> "IndexOutOfBoundsException"
                    is SecurityException -> "SecurityException"
                    is IOException -> "IOException"
                    else -> "Throwable"
                }
                val uptime = (SystemClock.uptimeMillis() - Process.getStartUptimeMillis())
                    .coerceAtLeast(0)
                val runtime = Runtime.getRuntime()
                append(listOf(CrashRecord(System.currentTimeMillis(), processLabel(process), "java", type, frames,
                    uptime, io.github.mangi.eta.BuildConfig.VERSION_CODE.toLong(),
                    ((runtime.totalMemory() - runtime.freeMemory()) shr 20).toInt(), (runtime.maxMemory() shr 20).toInt())), fatal = true)
            } catch (_: Throwable) {
                // Recording is best effort on a dying process.
            } finally {
                previous.uncaughtException(thread, error)
            }
        }

    fun collectExits(context: Context) {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return
        val exits = manager.getHistoricalProcessExitReasons(packageName, 0, 0).mapNotNull { exit ->
            val kind = when (exit.reason) {
                ApplicationExitInfo.REASON_ANR -> "anr"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "native"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "low_memory"
                else -> return@mapNotNull null
            }
            CrashRecord(exit.timestamp, processLabel(exit.processName), kind)
        }
        append(exits)
    }

    private fun append(entries: List<CrashRecord>, fatal: Boolean = false) {
        if (entries.isEmpty()) return
        withLock(if (fatal) 100 else 2000) {
            val state = read()
            val new = entries.distinct().filter { it.kind == "java" || (it.time > state.clearedAt && it !in state.records) }
            if (new.isNotEmpty()) {
                val kept = (new + state.records).sortedByDescending { it.time }.take(30)
                if (kept != state.records) write(state.copy(records = kept))
            }
        }
    }

    fun records(): List<CrashRecord> = withLock { read().records }
    fun storageUsage() = withLock {
        val count = try { read().records.size } catch (_: JSONException) { 1 }
        // Clearing leaves a timestamp so Android cannot reimport old exits.
        StorageUsage(count, if (count == 0) 0L else file.length())
    }

    fun clear() = withLock {
        val state = try { read() } catch (_: JSONException) { State() }
        write(State(clearedAt = maxOf(state.clearedAt, System.currentTimeMillis(), state.records.firstOrNull()?.time ?: 0)))
    }

    private fun read(): State {
        if (!file.exists()) return State()
        val json = JSONObject(file.readText(Charsets.UTF_8))
        val rows = json.getJSONArray("records")
        return State(json.getLong("clearedAt"), List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            val frames = row.getJSONArray("frames")
            CrashRecord(row.getLong("time"), row.getString("process"), row.getString("kind"),
                row.getString("error"), List(frames.length()) { frames.getString(it) },
                row.optLong("uptimeMs", -1), row.optLong("versionCode", 0),
                row.optInt("heapUsedMb", -1), row.optInt("heapMaxMb", -1))
        })
    }

    private fun write(state: State) {
        val bytes = JSONObject().put("clearedAt", state.clearedAt)
            .put("records", JSONArray(state.records.map(CrashRecord::json))).toString().toByteArray(Charsets.UTF_8)
        val pending = File(directory, "records.pending")
        try {
            FileOutputStream(pending).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }

    private fun <T> withLock(timeoutMs: Long = 2000, action: () -> T): T {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        if (!processLock.tryLock(timeoutMs, TimeUnit.MILLISECONDS)) throw IOException("Crash log is busy")
        try {
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory)
                throw IOException("Crash log directory unavailable")
            RandomAccessFile(File(directory, "records.lock"), "rw").use { lockFile ->
                do {
                    val lock = try { lockFile.channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                    if (lock != null) return lock.use { action() }
                    Thread.sleep(5)
                } while (System.nanoTime() < deadline)
                throw IOException("Crash log is busy")
            }
        } finally {
            processLock.unlock()
        }
    }

    private companion object {
        val processLock = ReentrantLock()
    }
}
