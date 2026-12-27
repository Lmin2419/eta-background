package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.model.ConversationGroupUi
import android.content.Context
import android.text.format.DateFormat
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentFileReferencePolicy
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.agent.runtime.GuiControlStatus
import io.github.mangi.eta.data.model.toProject
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.contentMatches
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.overlay.localizedText
import io.github.mangi.eta.data.db.ConversationGroupEntity

/** 从当前会话快照生成侧栏列表。只按查询词与状态引用缓存正文匹配。 */
internal class ConversationSummaries(
    private val appContext: Context,
    private val noticeText: (SystemNoticeCode) -> String,
    private val guiStatus: (String) -> GuiControlStatus?,
) {
    fun clear() = contentMatchCache.clear()

    fun remove(id: String) { contentMatchCache.remove(id) }

    fun project(
        conversationPaneState: ConversationPaneUiState,
        selectedConversationId: String?,
        conversationsById: Map<String, AgentChatHomeUiState>,
        conversationUpdatedAt: Map<String, Long>,
        conversationTitles: Map<String, String>,
        conversationGroups: List<ConversationGroupEntity>,
        persistedSearchMatches: Set<String>,
        runtimeTaskStatuses: Map<String, AgentOverlayStatus>,
    ): ConversationPaneUiState {
        val summaries = conversationsById.entries
            .sortedByDescending { (id, _) ->
                conversationUpdatedAt[id] ?: 0L
            }
            .map { (id, state) ->
                val lastMessage = state.messages.lastOrNull {
                    (it !is SystemNoticeMessageUi || it.code != SystemNoticeCode.RunPerformance) &&
                        (it !is ThinkingMessageUi || it.isVisible)
                }
                ConversationSummaryUi(
                    id = id,
                    title = conversationTitles[id].orEmpty().ifBlank {
                        appContext.getString(R.string.conversation_unnamed)
                    },
                    preview = when (lastMessage) {
                        is UserMessageUi -> AgentFileReferencePromptCodec
                            .parse(lastMessage.content)
                            .let { parsed ->
                                AgentFileReferencePolicy.titleSource(
                                    request = parsed.request,
                                    references = parsed.references,
                                )
                            }
                        is AgentMessageUi -> lastMessage.content.ifBlank {
                            appContext.getString(R.string.conversation_preview_reasoning)
                        }
                        is SystemNoticeMessageUi -> noticeText(lastMessage.code)
                        is ThinkingMessageUi -> appContext.getString(R.string.conversation_preview_reasoning)
                        is ToolActivityMessageUi -> appContext.getString(
                            R.string.conversation_preview_tool_call,
                            lastMessage.toolName,
                        )
                        else -> appContext.getString(R.string.conversation_preview_empty)
                    }.take(MAX_PREVIEW_CHARS),
                    timeLabel = if (state.isStreaming) {
                        appContext.getString(R.string.time_now)
                    } else {
                        conversationUpdatedAt[id]?.let { timestamp ->
                            ConversationTimeLabels.label(
                                timestampMillis = timestamp,
                                locale = appContext.resources.configuration.locales[0],
                                use24HourClock = DateFormat.is24HourFormat(appContext),
                                yesterdayLabel = appContext.getString(R.string.time_yesterday),
                                recentLabel = appContext.getString(R.string.time_recent),
                            )
                        } ?: appContext.getString(R.string.time_recent)
                    },
                    updatedAtMillis = conversationUpdatedAt[id] ?: 0L,
                    archivedAt = state.archivedAt,
                    isPinned = state.pinnedAt != null && state.archivedAt == null,
                    pinnedAt = state.pinnedAt, groupId = state.groupId,
                    mode = ConversationModeUi.Chat,
                    characterName = state.roleplay?.characterName ?: state.conversationCharacterName,
                    characterAvatarPath = state.roleplay?.avatarPath ?: state.conversationCharacterAvatarPath,
                    isActiveRun = state.isStreaming || id in runtimeTaskStatuses,
                    runStatus = runtimeTaskStatuses[id]?.localizedText(appContext.resources) ?: when (guiStatus(id)) {
                        GuiControlStatus.Waiting -> appContext.getString(R.string.run_waiting_for_gui)
                        GuiControlStatus.UserPaused -> appContext.getString(R.string.run_gui_user_paused)
                        else -> null
                    },
                )
            }
        val query = conversationPaneState.searchQuery.trim()
        val groupCounts = conversationsById.values.groupingBy { it.groupId }.eachCount()
        return conversationPaneState.copy(
            selectedConversationId = selectedConversationId,
            groups = conversationGroups.sortedWith(compareBy({ it.sortOrder }, { it.id })).map {
                val project = it.toProject()
                ConversationGroupUi(
                    it.id, it.name, it.sortOrder, it.collapsed, groupCounts[it.id] ?: 0,
                    workingDirLabel = project.displayWorkingDirLabel(),
                    hasInstructions = project.instructions.isNotBlank(),
                )
            },
            conversations = if (query.isBlank()) {
                summaries
            } else {
                contentMatchCache.keys.retainAll(conversationsById.keys)
                summaries.filter { summary ->
                    summary.title.contains(query, ignoreCase = true) ||
                        summary.preview.contains(query, ignoreCase = true) ||
                        summary.id in persistedSearchMatches || conversationContentMatches(summary.id, conversationsById[summary.id], query)
                }
            },
        )
    }

    // 内容匹配按（查询词, 会话状态引用）缓存：刷新摘要时未变化的会话不重复全文扫描。
    private val contentMatchCache = mutableMapOf<String, ContentMatchCacheEntry>()

    private fun conversationContentMatches(conversationId: String, state: AgentChatHomeUiState?, query: String): Boolean {
        if (state == null) return false
        val cached = contentMatchCache[conversationId]
        if (cached != null && cached.query == query && cached.state === state) {
            return cached.matches
        }
        val matches = state.contentMatches(query) { code -> noticeText(code) }
        contentMatchCache[conversationId] = ContentMatchCacheEntry(query, state, matches)
        return matches
    }

    private companion object { const val MAX_PREVIEW_CHARS = 48 }
}

private data class ContentMatchCacheEntry(
    val query: String,
    val state: AgentChatHomeUiState,
    val matches: Boolean,
)
