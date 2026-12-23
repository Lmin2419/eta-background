package io.github.mangi.eta.agent.runtime

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalCrashLogTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun voiceCrashIsBoundedRedactedAndExported() {
        val log = LocalCrashLog(context)
        var delegated = 0
        val handler = log.fatalHandler(context.packageName + ":voice") { _, _ -> delegated++ }
        val error = IllegalStateException("private prompt, token and URL").apply {
            stackTrace = arrayOf(StackTraceElement("io.github.mangi.eta.ui.private", "private", "/private", 12))
        }
        repeat(31) { handler.uncaughtException(Thread.currentThread(), error) }
        assertEquals(31, delegated)
        val report = JSONObject(RuntimeDiagnostics.snapshot(context) { JSONObject() })
        val records = report.getJSONArray("crashes")
        assertEquals(30, records.length())
        val record = records.getJSONObject(0)
        assertEquals(":voice", record.getString("process"))
        assertEquals("IllegalStateException", record.getString("error"))
        assertEquals("ui:12", record.getJSONArray("frames").getString(0))
        // 2026122301：带上当时堆用了多少、上限多少，内存用完时能看出是慢慢涨满还是一下撑爆。
        assertTrue(record.getInt("heapUsedMb") in 0..record.getInt("heapMaxMb"))
        assertFalse(records.toString().contains("private"))
    }

    @Test fun recordingFailureStillCallsPreviousHandlerOnce() {
        val directory = File(context.filesDir, "crash")
        assertTrue(directory.createNewFile())
        var delegated = 0
        LocalCrashLog(context).fatalHandler("untrusted") { _, _ -> delegated++ }
            .uncaughtException(Thread.currentThread(), RuntimeException())
        assertEquals(1, delegated)
    }

    @Test fun clearRecoversUnreadableRecords() {
        val log = LocalCrashLog(context)
        log.clear()
        File(context.filesDir, "crash/records.json").writeText("{")
        log.clear()
        assertTrue(log.records().isEmpty())
    }

    @Test fun historyIsDeduplicatedAndStaysClearedAcrossInstances() {
        val log = LocalCrashLog(context)
        val now = System.currentTimeMillis() - 10_000
        val manager = shadowOf(context.getSystemService(ActivityManager::class.java))
        listOf(ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXIT_SELF).forEachIndexed { i, reason ->
            manager.addApplicationExitInfo(ApplicationExitInfoBuilder.newBuilder().setTimestamp(now + i)
                .setProcessName(context.packageName).setReason(reason).setPid(100 + i)
                .setDescription("private historical description").build())
        }
        repeat(2) { log.collectExits(context) }
        assertEquals(listOf("low_memory", "native", "anr"), log.records().map { it.kind })
        log.clear()
        val restarted = LocalCrashLog(context)
        restarted.collectExits(context)
        assertTrue(restarted.records().isEmpty())
    }
}

