package io.github.mangi.eta.agent.runtime

import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.util.AtomicFile
import io.github.mangi.eta.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 一次启动的分段耗时（毫秒）。
 *
 * kind = cold：进程新起来就打开主界面，[processMs] 是进程起来到应用初始化完，[activityMs] 是初始化完到主界面创建；
 * kind = warm：进程还在，只是主界面重新创建，只有 [frameMs]。[frameMs] 是主界面创建到第一帧画出来。
 * [slowSteps] 是应用初始化里最慢的几步（固定的步骤名，不含任何用户数据）。
 */
internal data class StartupRecord(
    val time: Long,
    val kind: String,
    val totalMs: Long,
    val processMs: Long,
    val activityMs: Long,
    val frameMs: Long,
    val versionCode: Long,
    val slowSteps: List<Pair<String, Long>> = emptyList(),
) {
    fun json(): JSONObject = JSONObject().put("time", time).put("kind", kind).put("totalMs", totalMs)
        .put("processMs", processMs).put("activityMs", activityMs).put("frameMs", frameMs)
        .put("versionCode", versionCode)
        .put("slowSteps", JSONArray(slowSteps.map { (name, ms) -> JSONObject().put("step", name).put("ms", ms) }))

    companion object {
        const val COLD = "cold"
        const val WARM = "warm"

        fun from(json: JSONObject): StartupRecord {
            val steps = json.optJSONArray("slowSteps") ?: JSONArray()
            return StartupRecord(json.getLong("time"), json.getString("kind"), json.getLong("totalMs"),
                json.optLong("processMs"), json.optLong("activityMs"), json.optLong("frameMs"),
                json.optLong("versionCode"),
                List(steps.length()) { i -> steps.getJSONObject(i).let { it.getString("step") to it.getLong("ms") } })
        }
    }
}

/**
 * 31.2：冷启动分段计时。只记在这台手机上（本地诊断里看、随「导出诊断」带上），不外传。
 *
 * 用法：Application.onCreate 里的主线程初始化包进 [step]，结尾调 [applicationCreated]；
 * 主界面 onCreate 调 [activityCreated]，第一帧画出来后调 [firstFrame]。
 */
internal object StartupTrace {
    /** 应用初始化完到主界面创建之间超过这么久，就不算「点图标冷启动」（进程是被别的事拉起来的）。 */
    const val COLD_GAP_MS = 2_000L

    /** 超过这么久的多半是中途锁屏、切走了，不记。 */
    const val MAX_PLAUSIBLE_MS = 30_000L
    private const val SLOW_STEP_MIN_MS = 5L
    private const val SLOW_STEP_COUNT = 3

    private val steps = ArrayList<Pair<String, Long>>()
    @Volatile private var processStart = 0L
    @Volatile private var appDone = 0L
    @Volatile private var activityStart = 0L
    @Volatile private var activitySeen = false
    @Volatile private var firstActivity = false
    @Volatile private var awaitingFrame = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun <T> step(name: String, block: () -> T): T {
        val start = SystemClock.uptimeMillis()
        try {
            return block()
        } finally {
            val ms = SystemClock.uptimeMillis() - start
            if (io.github.mangi.eta.BuildConfig.DEBUG && name in setOf("guard", "safety", "prefs", "terminal",
                    "root", "settings", "repositories", "xposed")) {
                Log.d("EtaStartup", "$name=$ms ms")
            }
            synchronized(steps) { steps += name to ms }
        }
    }

    fun applicationCreated() {
        val now = SystemClock.uptimeMillis()
        // 「请求启动」的时刻包含了 zygote 分出进程的时间，比进程起来的时刻更接近用户点图标的那一下。
        val requested = if (Build.VERSION.SDK_INT >= 33) Process.getStartRequestedUptimeMillis() else 0L
        processStart = if (requested in 1..now) requested else Process.getStartUptimeMillis()
        appDone = now
    }

    fun activityCreated() {
        activityStart = SystemClock.uptimeMillis()
        firstActivity = !activitySeen
        activitySeen = true
        awaitingFrame = true
    }

    private val firstDraw = CompletableDeferred<Unit>()

    /** Keep non-interactive clean-up out of cold start. A service-only process may never draw. */
    suspend fun awaitFirstFrameOrTimeout() {
        kotlinx.coroutines.withTimeoutOrNull(COLD_GAP_MS) { firstDraw.await() }
    }

    fun firstFrame(context: Context) {
        if (!awaitingFrame) return
        firstDraw.complete(Unit)
        awaitingFrame = false
        val slow = synchronized(steps) { slowest(steps) }
        val record = classify(
            processStart = processStart,
            appDone = appDone,
            activityStart = activityStart,
            firstActivity = firstActivity,
            frameAt = SystemClock.uptimeMillis(),
            time = System.currentTimeMillis(),
            versionCode = BuildConfig.VERSION_CODE.toLong(),
            slowSteps = slow,
        ) ?: return
        val appContext = context.applicationContext
        scope.launch { runCatching { StartupLog(appContext).append(record) } }
    }

    internal fun slowest(steps: List<Pair<String, Long>>): List<Pair<String, Long>> =
        steps.filter { it.second >= SLOW_STEP_MIN_MS }.sortedByDescending { it.second }.take(SLOW_STEP_COUNT)

    /** 把几个时刻（都是 uptime 毫秒）算成一条记录；对不上的（顺序反了、太久）返回 null。 */
    internal fun classify(
        processStart: Long,
        appDone: Long,
        activityStart: Long,
        firstActivity: Boolean,
        frameAt: Long,
        time: Long,
        versionCode: Long,
        slowSteps: List<Pair<String, Long>> = emptyList(),
    ): StartupRecord? {
        if (activityStart <= 0 || frameAt < activityStart) return null
        val frameMs = frameAt - activityStart
        val cold = firstActivity && appDone > 0 && processStart in 1..appDone &&
            activityStart - appDone in 0..COLD_GAP_MS
        val record = if (cold) {
            StartupRecord(time, StartupRecord.COLD, frameAt - processStart, appDone - processStart,
                activityStart - appDone, frameMs, versionCode, slowSteps)
        } else {
            StartupRecord(time, StartupRecord.WARM, frameMs, 0, 0, frameMs, versionCode)
        }
        return record.takeIf { it.totalMs <= MAX_PLAUSIBLE_MS }
    }

    internal fun resetForTest() {
        synchronized(steps) { steps.clear() }
        processStart = 0; appDone = 0; activityStart = 0
        activitySeen = false; firstActivity = false; awaitingFrame = false
    }
}

/** 最近 [LIMIT] 次启动的耗时，存在 files/diagnostics/startups.json。 */
internal class StartupLog(context: Context) {
    private val file = AtomicFile(File(File(context.filesDir, "diagnostics"), "startups.json"))

    fun records(): List<StartupRecord> = synchronized(lock) { read() }

    fun append(record: StartupRecord) = synchronized(lock) {
        write(listOf(record) + read().take(LIMIT - 1))
    }

    fun clear() = synchronized(lock) { file.delete() }

    private fun read(): List<StartupRecord> {
        if (!file.baseFile.exists()) return emptyList()
        return runCatching {
            val rows = JSONArray(String(file.readFully(), Charsets.UTF_8))
            List(rows.length()) { StartupRecord.from(rows.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private fun write(records: List<StartupRecord>) {
        file.baseFile.parentFile?.mkdirs()
        val out = file.startWrite()
        try {
            out.write(JSONArray(records.map(StartupRecord::json)).toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (error: Throwable) {
            file.failWrite(out)
            throw error
        }
    }

    companion object {
        const val LIMIT = 10
        private val lock = Any()

        /** 冷启动的中位数；少于 [min] 条就不算。 */
        fun coldMedian(records: List<StartupRecord>, min: Int = 3): Long? {
            val cold = records.filter { it.kind == StartupRecord.COLD }.map { it.totalMs }.sorted()
            if (cold.size < min) return null
            return cold[cold.size / 2]
        }
    }
}
