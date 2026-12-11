package io.github.mangi.eta.agent.runtime

import android.app.Application
import android.app.Notification
import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.tool.PlanTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 2026121102：流体云收起时的状态栏短字，有计划的任务在干活时显示「第几步 / 共几步」。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TaskLiveUpdateProgressTest {
    private val plan = PlanTool.Progress(3, 7, "打开设置")
    private fun task(status: AgentOverlayStatus, plan: PlanTool.Progress? = this.plan, paused: Boolean = false) =
        TaskNotificationState("live", "chat", "Task", status, paused = paused, plan = plan)

    @Test fun workingTaskWithPlanShowsStepOfTotal() {
        for (status in listOf(AgentOverlayStatus.Reasoning, AgentOverlayStatus.WaitingForModel, AgentOverlayStatus.RunningTool("click"),
            AgentOverlayStatus.HostedToolRunning("search"), AgentOverlayStatus.Continuing, AgentOverlayStatus.Preparing)) {
            assertEquals("$status", "3/7", AgentExecutionService.planShortText(task(status), completed = false))
        }
    }

    @Test fun statesThatNeedWordsKeepTheirWords() {
        for (status in listOf(AgentOverlayStatus.Queued, AgentOverlayStatus.Paused, AgentOverlayStatus.PreviewPaused,
            AgentOverlayStatus.ContinuationUnavailable, AgentOverlayStatus.GeneratingAnswer, AgentOverlayStatus.Finishing)) {
            assertNull("$status", AgentExecutionService.planShortText(task(status), completed = false))
        }
        assertNull(AgentExecutionService.planShortText(task(AgentOverlayStatus.Reasoning), completed = true))
        assertNull(AgentExecutionService.planShortText(task(AgentOverlayStatus.Reasoning, paused = true), completed = false))
        assertNull(AgentExecutionService.planShortText(task(AgentOverlayStatus.Reasoning, plan = null), completed = false))
        assertNull("一步的计划没有进度可说", AgentExecutionService.planShortText(
            task(AgentOverlayStatus.Reasoning, plan = PlanTool.Progress(1, 1, "x")), completed = false))
    }

    @Test fun notificationChipUsesProgressAndFallsBackToStatusWord() {
        val context = RuntimeEnvironment.getApplication()
        val builder = AgentExecutionService.Companion::class.java.getDeclaredMethod("notification", Context::class.java,
            TaskNotificationState::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        fun chip(task: TaskNotificationState): String? =
            (builder.invoke(AgentExecutionService.Companion, context, task, 321, false) as Notification).extras.getString("android.shortCriticalText")
        assertEquals("3/7", chip(task(AgentOverlayStatus.RunningTool("click"))))
        assertEquals(context.getString(R.string.task_short_thinking), chip(task(AgentOverlayStatus.Reasoning, plan = null)))
        assertEquals(context.getString(R.string.task_short_paused), chip(task(AgentOverlayStatus.Paused)))
    }
}
