package io.github.mangi.eta.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.ui.app.ArchivedConversationRequest
import io.github.mangi.eta.ui.voice.ACTION_SPEECH_SETTINGS
import java.util.UUID

data class IncomingShareRequest(
    val uris: List<String> = emptyList(),
    val mimeType: String? = null,
    val text: String? = null,
)

internal data class MainActivityLaunchRequests(
    val assistantConversationKey: String? = null,
    val conversationId: String? = null,
    val composeReply: Boolean = false,
    val newChat: Boolean = false,
    val archivedConversation: ArchivedConversationRequest? = null,
    val scheduledTaskId: String? = null,
    val sharedContent: IncomingShareRequest? = null,
    val speechSettings: Boolean = false,
    val terminal: Boolean = false,
    val commonTask: CommonTaskLaunchRequest? = null,
    val mcpServerHost: Boolean = false,
    val islandCalibration: Boolean = false,
    val poker: Boolean = false,
) {
    fun accept(intent: Intent?): MainActivityLaunchRequests = when (intent?.action) {
        MainActivity.ACTION_NEW_CHAT -> MainActivityLaunchRequests(
            newChat = true, composeReply = intent.getBooleanExtra(MainActivity.EXTRA_COMPOSE_REPLY, false),
        )
        MainActivity.ACTION_OPEN_TERMINAL -> copy(newChat = false, terminal = true, commonTask = null)
        MainActivity.ACTION_OPEN_MCP_SERVER_HOST -> copy(newChat = false, mcpServerHost = true, commonTask = null)
        MainActivity.ACTION_OPEN_ISLAND_CALIBRATION -> copy(newChat = false, islandCalibration = true, commonTask = null)
        MainActivity.ACTION_OPEN_POKER -> copy(newChat = false, poker = true, commonTask = null)
        MainActivity.ACTION_RUN_COMMON_TASK -> {
            val id = intent.nonBlankExtra(MainActivity.EXTRA_COMMON_TASK_ID)?.takeIf { it.length <= 64 }
            val token = intent.nonBlankExtra(MainActivity.EXTRA_COMMON_TASK_TOKEN)?.takeIf { it.length in 32..64 }
            MainActivityLaunchRequests(commonTask = if (id != null && token != null) {
                CommonTaskLaunchRequest(id, token, UUID.randomUUID().toString())
            } else null)
        }
        ACTION_SPEECH_SETTINGS -> copy(newChat = false, speechSettings = true, commonTask = null)
        MainActivity.ACTION_OPEN_CONVERSATION_ID -> copy(
            newChat = false,
            commonTask = null,
            conversationId = intent.nonBlankExtra(MainActivity.EXTRA_CONVERSATION_ID),
            composeReply = intent.nonBlankExtra(MainActivity.EXTRA_CONVERSATION_ID) != null &&
                intent.getBooleanExtra(MainActivity.EXTRA_COMPOSE_REPLY, false),
        )
        MainActivity.ACTION_OPEN_SCHEDULED_TASK_DETAIL -> copy(
            newChat = false,
            scheduledTaskId = intent.nonBlankExtra(MainActivity.EXTRA_SCHEDULED_TASK_ID),
        )
        MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION -> {
            val source = intent.nonBlankExtra(MainActivity.EXTRA_HANDOFF_SOURCE)
            val key = intent.nonBlankExtra(MainActivity.EXTRA_CONVERSATION_KEY)
            copy(
                commonTask = null,
                newChat = false,
                archivedConversation = if (source != null && key != null) {
                    ArchivedConversationRequest(source, key)
                } else null,
            )
        }
        EtaAssistantOverlayService.ACTION_OPEN_CONVERSATION -> copy(
            commonTask = null,
            newChat = false,
            assistantConversationKey = intent.nonBlankExtra(EtaAssistantOverlayService.EXTRA_CONVERSATION_KEY),
        )
        Intent.ACTION_SEND,
        Intent.ACTION_SEND_MULTIPLE,
        -> intent.toIncomingShareRequest()?.let { request ->
            copy(newChat = false, sharedContent = request)
        } ?: this
        else -> this
    }

    fun consumeCommonTask(requestId: String): MainActivityLaunchRequests =
        if (commonTask?.requestId == requestId) copy(commonTask = null) else this

    fun saveTo(outState: Bundle) {
        outState.putBundle(STATE_KEY, Bundle().apply {
            putString("assistant_conversation_key", assistantConversationKey)
            putString("conversation_id", conversationId)
            putBoolean("compose_reply", composeReply)
            putBoolean("new_chat", newChat)
            putString("archive_source", archivedConversation?.source)
            putString("archive_conversation_key", archivedConversation?.conversationKey)
            putString("scheduled_task_id", scheduledTaskId)
            sharedContent?.let { share ->
                putStringArrayList("share_uris", ArrayList(share.uris))
                putString("share_mime_type", share.mimeType)
                putString("share_text", share.text)
            }
            putBoolean("speech_settings", speechSettings)
            putBoolean("terminal", terminal)
            putString("common_task_id", commonTask?.taskId)
            putString("common_task_token", commonTask?.token)
            putString("common_task_request_id", commonTask?.requestId)
            putBoolean("mcp_server_host", mcpServerHost)
            putBoolean("island_calibration", islandCalibration)
            putBoolean("poker", poker)
        })
    }

    companion object {
        private const val STATE_KEY = "eta_pending_launch_requests"

        fun restore(savedInstanceState: Bundle?, intent: Intent?): MainActivityLaunchRequests {
            // 系统可能保留最初的启动 Intent；空的待办状态也必须保存，防止重建后重放已消费的跳转。
            val saved = savedInstanceState?.getBundle(STATE_KEY)
                ?: return MainActivityLaunchRequests().accept(intent)
            val source = saved.getString("archive_source")
            val key = saved.getString("archive_conversation_key")
            val taskId = saved.getString("common_task_id")
            val taskToken = saved.getString("common_task_token")
            val taskRequestId = saved.getString("common_task_request_id")
            val shareUris = saved.getStringArrayList("share_uris")
                ?.mapNotNull { it?.takeIf(String::isNotBlank) }
                ?.distinct()
                .orEmpty()
            val shareText = saved.getString("share_text")?.takeIf(String::isNotBlank)
            val shareMimeType = saved.getString("share_mime_type")?.takeIf(String::isNotBlank)
            return MainActivityLaunchRequests(
                assistantConversationKey = saved.getString("assistant_conversation_key"),
                conversationId = saved.getString("conversation_id"),
                composeReply = saved.getBoolean("compose_reply"),
                newChat = saved.getBoolean("new_chat"),
                archivedConversation = if (source != null && key != null) {
                    ArchivedConversationRequest(source, key)
                } else null,
                scheduledTaskId = saved.getString("scheduled_task_id"),
                sharedContent = if (shareUris.isNotEmpty() || shareText != null) {
                    IncomingShareRequest(
                        uris = shareUris,
                        mimeType = shareMimeType,
                        text = shareText,
                    )
                } else null,
                speechSettings = saved.getBoolean("speech_settings"),
                terminal = saved.getBoolean("terminal"),
                commonTask = if (taskId != null && taskToken != null && taskRequestId != null) {
                    CommonTaskLaunchRequest(taskId, taskToken, taskRequestId)
                } else null,
                mcpServerHost = saved.getBoolean("mcp_server_host"),
                islandCalibration = saved.getBoolean("island_calibration"),
                poker = saved.getBoolean("poker"),
            )
        }
    }
}

private fun Intent.toIncomingShareRequest(): IncomingShareRequest? {
    val streamUris = when (action) {
        Intent.ACTION_SEND -> listOfNotNull(
            IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java),
        )
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(
            this,
            Intent.EXTRA_STREAM,
            Uri::class.java,
        ).orEmpty()
        else -> emptyList()
    }
    val clipUris = buildList {
        val data = clipData ?: return@buildList
        for (index in 0 until data.itemCount) {
            data.getItemAt(index)?.uri?.let(::add)
        }
    }
    val uris = (streamUris + clipUris)
        .mapNotNull { uri -> uri.toString().takeIf(String::isNotBlank) }
        .distinct()
    val rawText = getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
        ?.takeIf(String::isNotBlank)
        ?: if (uris.isEmpty()) {
            clipData?.let { data ->
                buildList {
                    for (index in 0 until data.itemCount) {
                        data.getItemAt(index)?.text?.toString()?.trim()
                            ?.takeIf(String::isNotBlank)
                            ?.let(::add)
                    }
                }.joinToString("\n").takeIf(String::isNotBlank)
            }
        } else {
            null
        }
    val text = rawText?.takeUnless { it in uris }
    if (uris.isEmpty() && text == null) return null
    return IncomingShareRequest(
        uris = uris,
        mimeType = type?.takeIf(String::isNotBlank),
        text = text,
    )
}

private fun Intent.nonBlankExtra(key: String): String? = getStringExtra(key)?.takeIf(String::isNotBlank)
