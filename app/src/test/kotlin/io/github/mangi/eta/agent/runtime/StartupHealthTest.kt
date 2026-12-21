package io.github.mangi.eta.agent.runtime

import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Looper
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.AgentRunMessageProjector
import io.github.mangi.eta.ui.app.ConversationMarkdownExporter
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** 31.2：启动计时、启动保护（安全模式）、任务中断原因。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StartupHealthTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun reset() {
        StartupGuard.resetForTest()
        StartupTrace.resetForTest()
    }

    @After fun cleanup() {
        StartupGuard.resetForTest()
        StartupTrace.resetForTest()
    }

    // ---- 启动计时 ----

    @Test fun coldStart_splitsIntoProcessActivityAndFrame() {
        val record = StartupTrace.classify(processStart = 1_000, appDone = 1_150, activityStart = 1_300,
            firstActivity = true, frameAt = 1_900, time = 42, versionCode = 7, slowSteps = listOf("prefs" to 30L))!!
        assertEquals(StartupRecord.COLD, record.kind)
        assertEquals(900, record.totalMs)
        assertEquals(150, record.processMs)
        assertEquals(150, record.activityMs)
        assertEquals(600, record.frameMs)
        assertEquals(listOf("prefs" to 30L), record.slowSteps)
    }

    @Test fun processStartedForSomethingElse_countsAsWarm() {
        // 进程被定时任务拉起来，过了很久才打开主界面：不算冷启动，只记界面那一段。
        val late = StartupTrace.classify(1_000, 1_150, 1_150 + StartupTrace.COLD_GAP_MS + 1, true, 9_000, 0, 1)!!
        assertEquals(StartupRecord.WARM, late.kind)
        assertEquals(9_000 - (1_150 + StartupTrace.COLD_GAP_MS + 1), late.totalMs)
        // 第二个主界面（旋转、重建）也只算界面重开。
        val second = StartupTrace.classify(1_000, 1_150, 1_300, false, 1_500, 0, 1)!!
        assertEquals(StartupRecord.WARM, second.kind)
        assertEquals(200, second.totalMs)
    }

    @Test fun implausibleTimings_areDropped() {
        assertNull(StartupTrace.classify(1_000, 1_150, 1_300, true, 1_200, 0, 1))
        assertNull(StartupTrace.classify(1_000, 1_150, 0, true, 1_200, 0, 1))
        assertNull(StartupTrace.classify(1_000, 1_150, 1_300, true, 1_300 + StartupTrace.MAX_PLAUSIBLE_MS, 0, 1))
    }

    @Test fun slowSteps_keepTopThreeAboveFloor() {
        val steps = listOf("a" to 2L, "b" to 40L, "c" to 9L, "d" to 12L, "e" to 70L)
        assertEquals(listOf("e" to 70L, "b" to 40L, "d" to 12L), StartupTrace.slowest(steps))
    }

    @Test fun startupLog_keepsNewestTenAndSurvivesCorruptFile() {
        val log = StartupLog(context)
        repeat(12) { i -> log.append(StartupRecord(i.toLong(), StartupRecord.COLD, 500L + i, 1, 2, 3, 9, listOf("root" to 5L))) }
        val records = log.records()
        assertEquals(StartupLog.LIMIT, records.size)
        assertEquals(11L, records.first().time)
        assertEquals(listOf("root" to 5L), records.first().slowSteps)
        File(File(context.filesDir, "diagnostics"), "startups.json").writeText("{not json")
        assertTrue(log.records().isEmpty())
        log.append(StartupRecord(99, StartupRecord.WARM, 300, 0, 0, 300, 9))
        assertEquals(1, log.records().size)
    }

    @Test fun coldMedian_needsThreeColdStarts() {
        fun cold(ms: Long) = StartupRecord(0, StartupRecord.COLD, ms, 0, 0, ms, 1)
        val warm = StartupRecord(0, StartupRecord.WARM, 50, 0, 0, 50, 1)
        assertNull(StartupLog.coldMedian(listOf(cold(900), cold(800), warm)))
        assertEquals(900L, StartupLog.coldMedian(listOf(cold(1_200), cold(900), cold(800), warm)))
    }

    @Test fun firstFrame_recordsOncePerActivityAndExports() {
        StartupTrace.step("prefs") { org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(6)) }
        StartupTrace.applicationCreated()
        StartupTrace.activityCreated()
        StartupTrace.firstFrame(context)
        StartupTrace.firstFrame(context)
        val deadline = System.currentTimeMillis() + 5_000
        while (StartupLog(context).records().isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        val records = StartupLog(context).records()
        assertEquals(1, records.size)
        // Robolectric 里进程起来的时刻是 0，只能算界面重开；冷启动的分段和慢步骤由 classify 的测试覆盖。
        val record = records.single()
        if (record.kind == StartupRecord.COLD) assertTrue(record.slowSteps.any { it.first == "prefs" })
        else assertEquals(record.frameMs, record.totalMs)
        val report = JSONObject(RuntimeDiagnostics.snapshot(context) { JSONObject() })
        assertEquals(1, report.getJSONArray("startups").length())
    }

    // ---- 启动保护：刚启动就连崩两次进安全模式 ----

    @Test fun twoEarlyCrashes_enterSafeModeUntilStableAfterLeaving() {
        assertFalse(StartupGuard.begin(context))
        StartupGuard.recordFatal()
        assertFalse(StartupGuard.begin(context))
        StartupGuard.recordFatal()
        assertTrue(StartupGuard.begin(context))
        assertEquals(2, StartupGuard.earlyCrashes)
        // 停在安全页时不清零：安全页本身再崩也还算。
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(StartupGuard.STABLE_AFTER_MS + 1))
        StartupGuard.recordFatal()
        assertTrue(StartupGuard.begin(context))
        assertEquals(3, StartupGuard.earlyCrashes)
        // 点了「照常打开」并稳定跑满之后清零，之后的崩溃不算「刚启动」。
        StartupGuard.leaveSafeMode()
        assertFalse(StartupGuard.safeMode)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(StartupGuard.STABLE_AFTER_MS + 1))
        StartupGuard.recordFatal()
        assertFalse(StartupGuard.begin(context))
        assertEquals(0, StartupGuard.earlyCrashes)
    }

    @Test fun crashAfterStable_isNotEarly() {
        assertFalse(StartupGuard.begin(context))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(StartupGuard.STABLE_AFTER_MS + 1))
        StartupGuard.recordFatal()
        StartupGuard.recordFatal()
        assertFalse(StartupGuard.begin(context))
    }

    @Test fun unseenCrash_onlyMainProcessRealCrashesNotSeenAndRecent() {
        val now = 10_000_000_000L
        val records = listOf(
            CrashRecord(now - 1_000, ":voice", "java"),
            CrashRecord(now - 2_000, "main", "low_memory"),
            CrashRecord(now - 3_000, "main", "anr"),
            CrashRecord(now - 4_000, "main", "java"),
            CrashRecord(now - StartupGuard.NOTICE_WINDOW_MS - 1, "main", "native"),
        )
        assertEquals(now - 3_000, StartupGuard.unseenCrash(records, seen = 0, now = now)?.time)
        assertNull(StartupGuard.unseenCrash(records, seen = now - 3_000, now = now))
        assertNull(StartupGuard.unseenCrash(records.take(2), seen = 0, now = now))
        // 有 prefs 时按记下的「已提示」时间过滤。
        StartupGuard.begin(context)
        StartupGuard.markSeen(now - 3_500)
        assertEquals(now - 3_000, StartupGuard.unseenCrash(records, now)?.time)
        StartupGuard.markSeen(now - 3_000)
        assertNull(StartupGuard.unseenCrash(records, now))
    }

    @Test fun javaCrashRecord_keepsUptimeAndVersion() {
        val log = LocalCrashLog(context)
        val handler = log.fatalHandler(context.packageName) { _, _ -> }
        handler.uncaughtException(Thread.currentThread(), IllegalStateException("x"))
        val record = log.records().single()
        assertEquals("main", record.process)
        assertTrue(record.uptimeMs >= 0)
        assertTrue(record.versionCode > 0)
    }

    // ---- 任务中断原因 ----

    @Test fun exitReason_firstMainProcessExitAfterLastCheckpoint() {
        val pkg = "io.github.mangi.etax"
        val exits = listOf(
            ProcessExitReasons.Exit(pkg, 5_000, ApplicationExitInfo.REASON_USER_REQUESTED),
            ProcessExitReasons.Exit("$pkg:voice", 3_500, ApplicationExitInfo.REASON_CRASH),
            ProcessExitReasons.Exit(pkg, 3_000, ApplicationExitInfo.REASON_LOW_MEMORY),
            ProcessExitReasons.Exit(pkg, 1_000, ApplicationExitInfo.REASON_ANR),
        )
        assertEquals("exit:low_memory", ProcessExitReasons.pick(exits, pkg, since = 2_500))
        assertEquals("exit:user", ProcessExitReasons.pick(exits, pkg, since = 4_500))
        assertNull(ProcessExitReasons.pick(exits, pkg, since = 9_000))
        assertNull(ProcessExitReasons.pick(listOf(ProcessExitReasons.Exit(pkg, 3_000, ApplicationExitInfo.REASON_EXIT_SELF)), pkg, 0))
    }

    @Test fun exitReason_codesAllHaveTextInEveryLocale() {
        val reasons = listOf(ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_PACKAGE_UPDATED, ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_OTHER)
        reasons.forEach { reason ->
            val code = ProcessExitReasons.code(reason)
            assertNotNull("reason $reason", code)
            assertNotNull(ProcessExitReasons.text(ProcessExitReasons.PREFIX + code))
        }
        assertNull(ProcessExitReasons.text("某段旧的说明文字"))
        assertEquals(6, ProcessExitReasons.labels(context).size)
        assertEquals(context.getString(R.string.interrupted_reason_low_memory), ProcessExitReasons.labels(context)["exit:low_memory"])
    }

    @Test fun interruptedNotice_carriesReasonCodeAndExportsText() {
        val base = listOf(UserMessageUi("user-1", "整理文件"))
        val withNotice = AgentRunMessageProjector.appendInterruptedNotice("run-1", base, pendingUsage = null, reason = "exit:system")
        val notice = withNotice.last() as SystemNoticeMessageUi
        assertEquals(SystemNoticeCode.Interrupted, notice.code)
        assertEquals("exit:system", notice.detail)
        // 再恢复一次不重复加，也不改掉已有原因。
        val again = AgentRunMessageProjector.appendInterruptedNotice("run-1", withNotice, pendingUsage = null, reason = "exit:user")
        assertEquals(withNotice.size, again.size)
        assertEquals("exit:system", (again.last() as SystemNoticeMessageUi).detail)
        val markdown = ConversationMarkdownExporter.export("t", withNotice, ConversationMarkdownExporter.labels(context))
        assertTrue(markdown.contains(context.getString(R.string.interrupted_reason_system)))
        assertFalse(markdown.contains("exit:system"))
    }
}
