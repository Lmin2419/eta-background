package io.github.mangi.eta.ui.model

import androidx.compose.runtime.Immutable

@Immutable
data class ConversationPaneUiState(
    val conversations: List<ConversationSummaryUi>,
    val selectedConversationId: String?,
    val searchQuery: String,
    val groups: List<ConversationGroupUi> = emptyList(),
)

@Immutable
data class ConversationSummaryUi(
    val id: String,
    val title: String,
    val preview: String,
    val timeLabel: String,
    val updatedAtMillis: Long = 0L,
    val mode: ConversationModeUi,
    val isPinned: Boolean = false,
    val archivedAt: Long? = null,
    val isActiveRun: Boolean = false,
    val runStatus: String? = null,
    val characterName: String? = null,
    val characterAvatarPath: String? = null,
    val pinnedAt: Long? = null,
    val groupId: String? = null,
)

@Immutable
enum class ConversationModeUi {
    Chat,
    PhoneAgent,
    Terminal,
    Automation,
}

@Immutable
data class ConversationGroupUi(
    val id: String, val name: String, val sortOrder: Int,
    val collapsed: Boolean = false, val conversationCount: Int = 0,
    /** 分组即项目（28.13）：绑定的工作目录（精简显示），没绑为 null。 */
    val workingDirLabel: String? = null,
    /** 写了项目说明。 */
    val hasInstructions: Boolean = false,
)
