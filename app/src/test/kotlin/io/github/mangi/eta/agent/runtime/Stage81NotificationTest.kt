package io.github.mangi.eta.agent.runtime

import android.app.Application
import android.app.Notification
import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.ui.MainActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 36, 37], application = Application::class)
class Stage81NotificationTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun task(chat: String? = "chat-1", completed: Boolean = true, target: String? = "app.finished",
        status: AgentOverlayStatus = AgentOverlayStatus.ResultReady) =
        TaskNotificationState("run", chat, "App", status, completed = completed, targetPackage = target)
    private fun notification(task: TaskNotificationState): Notification =
        AgentExecutionService.Companion::class.java.getDeclaredMethod("notification", Context::class.java,
            TaskNotificationState::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(AgentExecutionService.Companion, context, task, 7, false) as Notification

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun systemTemplatesShowProgressAttentionAndCompletionWithoutLeakingPrivateContent() {
        val samples = mapOf(
            "running" to task(completed = false, status = AgentOverlayStatus.Reasoning).copy(
                plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(3, 8, "整理清单")),
            "attention" to task(status = AgentOverlayStatus.ContinuationUnavailable).copy(completed = false),
            "complete" to task().copy(streamPreview = "清单已整理完成。"),
        )
        for ((name, sample) in samples) {
            val n = notification(sample.copy(title = "周末清单"))
            assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
            val publicText = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT).joinToString {
                n.publicVersion.extras.getCharSequence(it)?.toString().orEmpty()
            }
            assertFalse(publicText.contains("周末清单"))
            assertFalse(publicText.contains("整理清单"))
            val remote = Notification.Builder.recoverBuilder(context, n).createContentView()
            val host = android.widget.FrameLayout(context)
            host.addView(remote.apply(context, host))
            val width = (380 * context.resources.displayMetrics.density).toInt()
            host.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
            assertTrue(host.measuredHeight > 0)
            host.layout(0, 0, width, host.measuredHeight)
            val bitmap = android.graphics.Bitmap.createBitmap(width, host.height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.WHITE)
            host.draw(canvas)
            val file = java.io.File("build/reports/device-mode/notification-$name.png")
            file.parentFile.mkdirs()
            file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun allCompletedOutcomesKeepThreeDestinationsWithTwoButtons() {
        for (status in listOf(AgentOverlayStatus.ResultReady, AgentOverlayStatus.RunFailed, AgentOverlayStatus.Stopped)) {
            val n = notification(task(status = status))
            val body = shadowOf(n.contentIntent).savedIntent
            assertEquals(MainActivity::class.java.name, body.component?.className)
            assertEquals(MainActivity.ACTION_OPEN_CONVERSATION_ID, body.action)
            assertEquals("chat-1", body.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
            assertEquals(2, n.actions.size)
            assertFalse(n.contentIntent == n.actions[0].actionIntent)
            val app = shadowOf(n.actions[0].actionIntent).savedIntent
            assertEquals(CompletedAppActivity::class.java.name, app.component?.className)
            assertEquals("run", app.getStringExtra(CompletedAppActivity.EXTRA_RUN_ID))
            assertEquals("app.finished", app.getStringExtra(CompletedAppActivity.EXTRA_PACKAGE))
            assertEquals(AgentExecutionService.ACTION_REPLY, shadowOf(n.actions[1].actionIntent).savedIntent.action)
            assertEquals(AgentExecutionService.REPLY_TEXT, n.actions[1].remoteInputs.single().resultKey)
        }
    }
    @Test fun runningWithConversationPreviewsFromBodyAndKeepsTaskScopedActions() {
        val n = notification(task(completed = false, status = AgentOverlayStatus.Reasoning))
        assertEquals(TaskPreviewActivity::class.java.name, shadowOf(n.contentIntent).savedIntent.component?.className)
        assertEquals(listOf(AgentExecutionService.ACTION_PAUSE_RUN, AgentExecutionService.ACTION_STOP_RUN),
            n.actions.map { shadowOf(it.actionIntent).savedIntent.action })
        assertTrue(n.actions.all { shadowOf(it.actionIntent).savedIntent.getStringExtra("run_id") == "run" })
        val plain = notification(task(completed = false, target = null, status = AgentOverlayStatus.Reasoning))
        val open = shadowOf(plain.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, open.component?.className)
        assertEquals(MainActivity.ACTION_OPEN_CONVERSATION_ID, open.action)
        assertEquals("chat-1", open.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
    }
    @Test fun completionWithoutConversationKeepsItsPreviewFallback() {
        for (chat in listOf(null, "", "   ")) {
            val n = notification(task(chat = chat))
            assertEquals(TaskPreviewActivity::class.java.name, shadowOf(n.contentIntent).savedIntent.component?.className)
        }
    }
    @Test fun completionWithoutTargetKeepsItsConversationFallback() {
        val n = notification(task(target = null))
        val intent = shadowOf(n.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals("chat-1", intent.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
    }

    /** 28.2：息屏或锁定时，通知正文本身也换成锁屏简版——系统默认允许锁屏显示敏感内容，只靠 publicVersion 挡不住。 */
    @Test fun lockedScreenShowsOnlyTheRedactedCopyInTheCardItself() {
        val running = task(completed = false, status = AgentOverlayStatus.Reasoning).copy(title = "给妈妈转账",
            plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(3, 8, "打开银行"))
        val unlocked = notification(running)
        assertEquals("给妈妈转账", unlocked.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        try {
            AgentExecutionService.lockScreenRedacted = true
            for (sample in listOf(running, task().copy(title = "给妈妈转账", streamPreview = "已转账 500 元"),
                task(completed = false, status = AgentOverlayStatus.Reasoning).copy(title = "给妈妈转账"))) {
                val n = notification(sample)
                val shown = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
                    .joinToString("|") { n.extras.getCharSequence(it)?.toString().orEmpty() }
                assertFalse(shown, shown.contains("转账"))
                assertFalse(shown, shown.contains("银行"))
                // 正文不能为空：只有标题的卡片在部分系统的实况模板里图标会压住按钮。
                assertTrue(n.extras.getCharSequence(Notification.EXTRA_TEXT)?.isNotBlank() == true)
            }
            val locked = notification(running)
            assertEquals(context.getString(R.string.task_public_running), locked.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals(context.getString(R.string.hig_unlock_to_view), locked.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        } finally {
            AgentExecutionService.lockScreenRedacted = false
        }
    }
    /**
     * 2026121708：小米外屏锁屏拿公开版的文字配上正文的按钮，按钮文字被抹掉只剩空白小方块。
     * 公开版带上同样的按钮（文字不含任务内容）；锁定时正文已经是简版，直接公开显示。
     */
    @Test fun lockScreenCopyHidesCommandsAndProgressUnlessAllowed() {
        val running = task(completed = false, status = AgentOverlayStatus.Reasoning).copy(title = "给妈妈转账",
            plan = io.github.mangi.eta.agent.tool.PlanTool.Progress(2, 5, "打开银行"))
        val labels = listOf(R.string.overlay_pause, R.string.overlay_stop_task).map(context::getString)
        val unlocked = notification(running)
        assertEquals(Notification.VISIBILITY_PRIVATE, unlocked.visibility)
        assertEquals(labels, unlocked.actions.map { it.title.toString() })
        val face = unlocked.publicVersion
        assertTrue(face.actions.isNullOrEmpty())
        assertEquals(unlocked.contentIntent, face.contentIntent)
        val faceText = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT)
            .joinToString("|") { face.extras.getCharSequence(it)?.toString().orEmpty() }
        assertFalse(faceText, faceText.contains("转账") || faceText.contains("银行"))
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            assertEquals(Notification.ProgressStyle::class.java.name, unlocked.extras.getString(Notification.EXTRA_TEMPLATE))
            assertEquals("2/5", unlocked.extras.getString("android.shortCriticalText"))
        }
        try {
            AgentExecutionService.lockScreenRedacted = true
            val locked = notification(running)
            assertEquals(Notification.VISIBILITY_PUBLIC, locked.visibility)
            assertTrue(locked.actions.isNullOrEmpty())
            assertFalse(locked.extras.containsKey("android.shortCriticalText"))
            val shown = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT)
                .joinToString("|") { locked.extras.getCharSequence(it)?.toString().orEmpty() }
            assertFalse(shown, shown.contains("转账") || shown.contains("银行"))
            io.github.mangi.eta.ui.notifications.setTaskLockDetails(context, true)
            val allowed = notification(running)
            assertEquals("给妈妈转账", allowed.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals(Notification.VISIBILITY_PRIVATE, allowed.visibility)
        } finally {
            AgentExecutionService.lockScreenRedacted = false
            io.github.mangi.eta.ui.notifications.setTaskLockDetails(context, false)
        }
        val done = notification(task().copy(title = "给妈妈转账"))
        assertTrue(done.publicVersion.actions.isNullOrEmpty())
    }
}
