package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

/**
 * 冷启动进入主界面时打开哪个对话（28.3，跟上游 c2c3a306）。
 * 我们默认「上次对话」，保持升级前的行为；选「新对话」时冷启动不解码历史正文，打开更快。
 */
@Serializable
enum class StartupConversationMode(val persistedValue: String) {
    /** 每次冷启动进入空白新对话。 */
    NEW_CONVERSATION("new_conversation"),

    /** 回到上次退出前的对话（包括退出前新建、还没发消息的空对话）。 */
    RESUME_LAST("resume_last"),
    ;

    companion object {
        val DEFAULT = RESUME_LAST

        fun fromPersistedValue(value: String?): StartupConversationMode =
            entries.firstOrNull { it.persistedValue == value } ?: DEFAULT
    }
}

@Serializable
data class Settings(
    val selectedProviderId: String? = null,
    val selectedModelId: String? = null,
    val memoryEnabled: Boolean = true,
    val startupConversationMode: StartupConversationMode = StartupConversationMode.DEFAULT,
    val appearance: AppearanceSettings = AppearanceSettings(),
)
