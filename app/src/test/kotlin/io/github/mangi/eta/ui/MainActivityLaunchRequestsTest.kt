package io.github.mangi.eta.ui

import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.ui.app.ArchivedConversationRequest
import io.github.mangi.eta.ui.voice.ACTION_SPEECH_SETTINGS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class MainActivityLaunchRequestsTest {
    @Test fun shortcutReplacesOldNavigationRatherThanRunningAlongsideIt() {
        val old = MainActivityLaunchRequests(
            conversationId = "old-chat", assistantConversationKey = "old-assistant",
            archivedConversation = ArchivedConversationRequest("source", "old-archive"),
            composeReply = true, terminal = true, speechSettings = true,
        )
        val accepted = old.accept(commonTaskIntent())
        assertEquals(MainActivityLaunchRequests(commonTask = accepted.commonTask), accepted)
        assertEquals("saved-task", accepted.commonTask?.taskId)
    }

    @Test fun notificationNavigationCancelsPendingShortcutAndLateConsumptionCannotEraseNewNavigation() {
        val pending = MainActivityLaunchRequests().accept(commonTaskIntent())
        val requestId = requireNotNull(pending.commonTask).requestId
        val notification = pending.accept(Intent(MainActivity.ACTION_OPEN_CONVERSATION_ID)
            .putExtra(MainActivity.EXTRA_CONVERSATION_ID, "notification-chat"))
        assertNull(notification.commonTask)
        assertEquals("notification-chat", notification.conversationId)
        assertEquals(notification, notification.consumeCommonTask(requestId))
        val newerShortcut = pending.accept(commonTaskIntent())
        assertEquals(newerShortcut, newerShortcut.consumeCommonTask(requestId))
        assertNull(newerShortcut.consumeCommonTask(requireNotNull(newerShortcut.commonTask).requestId).commonTask)
    }

    @Test fun explicitNavigationEntrypointsCancelAPendingShortcut() {
        val pending = MainActivityLaunchRequests().accept(commonTaskIntent())
        listOf(
            Intent(MainActivity.ACTION_OPEN_TERMINAL),
            Intent(ACTION_SPEECH_SETTINGS),
            Intent(MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION)
                .putExtra(MainActivity.EXTRA_HANDOFF_SOURCE, "source")
                .putExtra(MainActivity.EXTRA_CONVERSATION_KEY, "archive"),
            Intent(EtaAssistantOverlayService.ACTION_OPEN_CONVERSATION)
                .putExtra(EtaAssistantOverlayService.EXTRA_CONVERSATION_KEY, "assistant"),
        ).forEach { assertNull(pending.accept(it).commonTask) }
    }

    private fun commonTaskIntent() = Intent(MainActivity.ACTION_RUN_COMMON_TASK)
        .putExtra(MainActivity.EXTRA_COMMON_TASK_ID, "saved-task")
        .putExtra(MainActivity.EXTRA_COMMON_TASK_TOKEN, "a".repeat(36))

    @Test fun shortcutRequestKeepsItsIdentityAcrossRecreationAndDoesNotReplayAfterConsumption() {
        val intent = Intent(MainActivity.ACTION_RUN_COMMON_TASK)
            .putExtra(MainActivity.EXTRA_COMMON_TASK_ID, "saved-task")
            .putExtra(MainActivity.EXTRA_COMMON_TASK_TOKEN, "a".repeat(36))
        val pending = MainActivityLaunchRequests.restore(null, intent)
        assertEquals("saved-task", pending.commonTask?.taskId)
        assertEquals(pending, MainActivityLaunchRequests.restore(savedState(pending), intent))
        assertNull(MainActivityLaunchRequests.restore(savedState(pending.copy(commonTask = null)), intent).commonTask)
        assertNotEquals(pending.commonTask?.requestId, pending.accept(intent).commonTask?.requestId)
    }

    @Test fun externallySuppliedPromptCannotCreateATaskLaunch() {
        val arbitrary = Intent(MainActivity.ACTION_RUN_COMMON_TASK)
            .putExtra(MainActivity.EXTRA_COMMON_TASK_ID, "saved-task")
            .putExtra("instruction", "untrusted instruction")
        assertNull(MainActivityLaunchRequests().accept(arbitrary).commonTask)
        arbitrary.putExtra(MainActivity.EXTRA_COMMON_TASK_TOKEN, "short")
        assertNull(MainActivityLaunchRequests().accept(arbitrary).commonTask)
    }

    @Test fun `继续指令保留会话与输入焦点请求且不会在消费后重放`() {
        val intent = Intent(MainActivity.ACTION_OPEN_CONVERSATION_ID)
            .putExtra(MainActivity.EXTRA_CONVERSATION_ID, "game-chat")
            .putExtra(MainActivity.EXTRA_COMPOSE_REPLY, true)
        val pending = MainActivityLaunchRequests().accept(intent)
        assertEquals("game-chat", pending.conversationId)
        assertEquals(true, pending.composeReply)
        assertEquals(pending, MainActivityLaunchRequests.restore(savedState(pending), intent))
        val consumed = pending.copy(conversationId = null, composeReply = false)
        assertEquals(consumed, MainActivityLaunchRequests.restore(savedState(consumed), intent))
        val history = pending.accept(Intent(MainActivity.ACTION_OPEN_CONVERSATION_ID)
            .putExtra(MainActivity.EXTRA_CONVERSATION_ID, "another-chat"))
        assertEquals(false, history.composeReply)
    }

    @Test
    fun `重建不重新执行已消费的启动会话`() {
        val originalIntent = Intent(EtaAssistantOverlayService.ACTION_OPEN_CONVERSATION)
            .putExtra(EtaAssistantOverlayService.EXTRA_CONVERSATION_KEY, "old-conversation")
        val pending = MainActivityLaunchRequests.restore(null, originalIntent)
        assertEquals("old-conversation", pending.assistantConversationKey)
        val consumed = pending.copy(assistantConversationKey = null)

        val restored = MainActivityLaunchRequests.restore(savedState(consumed), originalIntent)

        assertEquals(MainActivityLaunchRequests(), restored)
    }

    @Test
    fun `重建保留尚未完成的跳转且不被原始 Intent 覆盖`() {
        val pending = MainActivityLaunchRequests(
            assistantConversationKey = "assistant",
            conversationId = "conversation",
            archivedConversation = ArchivedConversationRequest("source", "archive"),
            speechSettings = true,
            terminal = true,
            mcpServerHost = true,
            islandCalibration = true,
        )

        val restored = MainActivityLaunchRequests.restore(
            savedState(pending),
            Intent(MainActivity.ACTION_OPEN_CONVERSATION_ID)
                .putExtra(MainActivity.EXTRA_CONVERSATION_ID, "original"),
        )

        assertEquals(pending, restored)
    }

    @Test
    fun `桌面再次进入不产生跳转也不清除尚未完成的请求`() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pending = MainActivityLaunchRequests(conversationId = "conversation")

        assertEquals(MainActivityLaunchRequests(), MainActivityLaunchRequests().accept(launcher))
        assertEquals(pending, pending.accept(launcher))
    }

    @Test
    fun `真正的新 Intent 在恢复后仍能打开目标入口`() {
        val restored = MainActivityLaunchRequests.restore(savedState(MainActivityLaunchRequests()), null)

        assertEquals(
            MainActivityLaunchRequests(terminal = true),
            restored.accept(Intent(MainActivity.ACTION_OPEN_TERMINAL)),
        )
        assertEquals(
            MainActivityLaunchRequests(mcpServerHost = true),
            restored.accept(Intent(MainActivity.ACTION_OPEN_MCP_SERVER_HOST)),
        )
        assertEquals(
            MainActivityLaunchRequests(islandCalibration = true),
            restored.accept(Intent(MainActivity.ACTION_OPEN_ISLAND_CALIBRATION)),
        )
        assertEquals(
            MainActivityLaunchRequests(speechSettings = true),
            restored.accept(Intent(ACTION_SPEECH_SETTINGS)),
        )
        assertEquals(
            MainActivityLaunchRequests(archivedConversation = ArchivedConversationRequest("source", "archive")),
            restored.accept(
                Intent(MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION)
                    .putExtra(MainActivity.EXTRA_HANDOFF_SOURCE, "source")
                    .putExtra(MainActivity.EXTRA_CONVERSATION_KEY, "archive"),
            ),
        )
    }

    @Test
    fun `点打牌通知会打开德州页，重建后还在`() {
        val opened = MainActivityLaunchRequests().accept(Intent(MainActivity.ACTION_OPEN_POKER))
        assertEquals(MainActivityLaunchRequests(poker = true), opened)
        assertEquals(opened, MainActivityLaunchRequests.restore(savedState(opened), null))
    }

    @Test
    fun `无效会话参数不会产生跳转`() {
        assertEquals(
            MainActivityLaunchRequests(),
            MainActivityLaunchRequests().accept(
                Intent(MainActivity.ACTION_OPEN_CONVERSATION_ID)
                    .putExtra(MainActivity.EXTRA_CONVERSATION_ID, " "),
            ),
        )
        assertEquals(
            MainActivityLaunchRequests(),
            MainActivityLaunchRequests().accept(
                Intent(MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION)
                    .putExtra(MainActivity.EXTRA_HANDOFF_SOURCE, "source"),
            ),
        )
    }

    private fun savedState(requests: MainActivityLaunchRequests): Bundle {
        val state = Bundle().also(requests::saveTo)
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(state)
            parcel.setDataPosition(0)
            requireNotNull(parcel.readBundle(javaClass.classLoader))
        } finally {
            parcel.recycle()
        }
    }
}
