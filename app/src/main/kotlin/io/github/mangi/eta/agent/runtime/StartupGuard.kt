package io.github.mangi.eta.agent.runtime

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.edit
import kotlinx.coroutines.CompletableDeferred

/**
 * 31.2 崩溃兜底：主进程「刚启动就崩」连着发生 [SAFE_MODE_AFTER] 次，下次打开先进安全页，
 * 不自动恢复后台的东西（终端任务、电脑同步、定时任务补跑等），由用户选「照常打开」或先看本地诊断。
 *
 * 「刚启动」= 正常启动后还没稳定跑满 [STABLE_AFTER_MS]。安全页里没点「照常打开」之前一直算没稳定，
 * 所以安全页本身再崩、或者点了照常打开后很快又崩，下次仍然进安全页；稳定跑满后计数清零。
 *
 * 另外记一下「已经提示过的最后一次崩溃」，主界面据此只提示一次「上次意外退出」。
 */
internal object StartupGuard {
    const val STABLE_AFTER_MS = 15_000L
    const val SAFE_MODE_AFTER = 2

    /** 多久以前的崩溃不再提示「上次意外退出」。 */
    const val NOTICE_WINDOW_MS = 72 * 60 * 60 * 1000L

    private const val PREFS = "startup_guard"
    private const val KEY_EARLY_CRASHES = "early_crashes"
    private const val KEY_SEEN_CRASH_TIME = "seen_crash_time"

    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var stable = false
    @Volatile private var stableToken = 0

    @Volatile var safeMode: Boolean = false
        private set

    /** 安全模式时连续崩了几次（安全页上告诉用户）。 */
    @Volatile var earlyCrashes: Int = 0
        private set

    /** 系统记录的退出原因（ANR、原生崩溃）导入本地崩溃日志后完成；「上次意外退出」提示等它一会儿。 */
    @Volatile var exitsCollected = CompletableDeferred<Unit>()
        private set

    /** 主进程 Application.onCreate 一开始调用（装好崩溃处理之后、其它初始化之前）。返回是否进安全模式。 */
    fun begin(context: Context): Boolean {
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        earlyCrashes = store.getInt(KEY_EARLY_CRASHES, 0)
        safeMode = earlyCrashes >= SAFE_MODE_AFTER
        stable = false
        if (!safeMode) scheduleStable()
        return safeMode
    }

    /** 安全页上点了「照常打开」：从现在起再稳定跑满 [STABLE_AFTER_MS] 才清零。 */
    fun leaveSafeMode() {
        if (!safeMode) return
        safeMode = false
        scheduleStable()
    }

    /** 主进程未捕获异常时调用（进程马上要死，必须同步写盘，所以用 commit）。 */
    @SuppressLint("ApplySharedPref")
    fun recordFatal() {
        val store = prefs ?: return
        if (stable) return
        store.edit(commit = true) { putInt(KEY_EARLY_CRASHES, store.getInt(KEY_EARLY_CRASHES, 0) + 1) }
    }

    fun markExitsCollected() {
        exitsCollected.complete(Unit)
    }

    /** 该提示的「上次意外退出」：主进程、真的崩了或卡死（不含内存不足被关），没提示过、不太旧。 */
    fun unseenCrash(records: List<CrashRecord>, now: Long = System.currentTimeMillis()): CrashRecord? {
        val seen = prefs?.getLong(KEY_SEEN_CRASH_TIME, 0L) ?: return null
        return unseenCrash(records, seen, now)
    }

    internal fun unseenCrash(records: List<CrashRecord>, seen: Long, now: Long): CrashRecord? =
        records.filter { it.process == "main" && it.kind in NOTICE_KINDS && it.time > seen && now - it.time <= NOTICE_WINDOW_MS }
            .maxByOrNull { it.time }

    fun markSeen(time: Long) {
        val store = prefs ?: return
        if (time > store.getLong(KEY_SEEN_CRASH_TIME, 0L)) store.edit { putLong(KEY_SEEN_CRASH_TIME, time) }
    }

    /** 把现在之前的崩溃都当作已提示（进了安全页的用户已经知道了）。 */
    fun markAllSeen() = markSeen(System.currentTimeMillis())

    private fun scheduleStable() {
        val token = ++stableToken
        Handler(Looper.getMainLooper()).postAtTime({
            if (token != stableToken || safeMode) return@postAtTime
            stable = true
            prefs?.edit { putInt(KEY_EARLY_CRASHES, 0) }
        }, SystemClock.uptimeMillis() + STABLE_AFTER_MS)
    }

    internal fun resetForTest() {
        prefs = null
        stable = false
        safeMode = false
        earlyCrashes = 0
        stableToken++
        exitsCollected = CompletableDeferred()
    }

    private val NOTICE_KINDS = setOf("java", "native", "anr")
}
