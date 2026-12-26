package io.github.mangi.eta.ui.app.composer

import io.github.mangi.eta.ui.model.*

// 只在上游解析兼容测试中注册这些来源。正式版沿用自己的 / 菜单与记忆条目。
internal data class MindBriefSummary(val slug: String, val title: String, val summary: String)

internal class BuiltinSlashCommandProvider : ComposerSuggestionProvider {
    override val id: String = "builtin_commands"
    override val trigger: ComposerTriggerKind = ComposerTriggerKind.SLASH
    override val groupTitle: String = "常用指令"
    override val order: Int = 0
    override val isAsyncIo: Boolean = false

    private data class CommandSpec(
        val id: String,
        val title: String,
        val subtitle: String?,
        val icon: ComposerItemIcon,
        val kind: ComposerItemKind,
        val aliases: List<String>,
        val enabled: Boolean = true,
        val basePriority: Int = 0,
    )

    override suspend fun suggest(
        query: String,
        context: ComposerQueryContext,
    ): List<ScoredComposerSuggestion> {
        // 编辑已有消息时屏蔽非消息类控制指令，避免误跳转页面。
        if (context.isEditingMessage) return emptyList()

        val trimmed = query.trim()
        val specs = buildList {
            if (context.isStreaming) {
                add(
                    CommandSpec(
                        id = ComposerBuiltinCommandIds.STOP,
                        title = "/stop",
                        subtitle = "立即停止当前回复",
                        icon = ComposerItemIcon.STOP,
                        kind = ComposerItemKind.COMMAND_IMMEDIATE,
                        aliases = listOf("停止", "取消", "中断", "stop"),
                        basePriority = 40,
                    ),
                )
            }
            add(
                CommandSpec(
                    id = ComposerBuiltinCommandIds.COMPACT,
                    title = "/compact",
                    subtitle = if (context.canCompactContext) "摘要压缩当前上下文" else "当前暂无可压缩的历史",
                    icon = ComposerItemIcon.COMPACT,
                    kind = ComposerItemKind.COMMAND_IMMEDIATE,
                    aliases = listOf("压缩", "总结", "整理上下文", "compact"),
                    enabled = context.canCompactContext && !context.isStreaming,
                    basePriority = 30,
                ),
            )
            add(
                CommandSpec(
                    id = ComposerBuiltinCommandIds.TERMINAL,
                    title = "/terminal",
                    subtitle = "打开内置终端",
                    icon = ComposerItemIcon.TERMINAL,
                    kind = ComposerItemKind.COMMAND_IMMEDIATE,
                    aliases = listOf("终端", "控制台", "shell", "terminal"),
                    basePriority = 16,
                ),
            )
            add(
                CommandSpec(
                    id = ComposerBuiltinCommandIds.BROWSER,
                    title = "/browser",
                    subtitle = "打开内置浏览器",
                    icon = ComposerItemIcon.BROWSER,
                    kind = ComposerItemKind.COMMAND_IMMEDIATE,
                    aliases = listOf("浏览器", "网页", "browser"),
                    basePriority = 12,
                ),
            )
            if (context.hasMessages && !context.currentConversationId.isNullOrBlank()) {
                add(
                    CommandSpec(
                        id = ComposerBuiltinCommandIds.EXPORT,
                        title = "/export",
                        subtitle = "导出当前对话为 Markdown",
                        icon = ComposerItemIcon.EXPORT,
                        kind = ComposerItemKind.COMMAND_IMMEDIATE,
                        aliases = listOf("导出", "markdown", "export"),
                        basePriority = 8,
                    ),
                )
            }
        }

        return specs.mapNotNull { spec ->
            val match = ComposerFuzzyMatcher.match(
                query = trimmed,
                title = spec.title,
                aliases = spec.aliases,
                penalty = if (spec.enabled) 0 else 80,
            ) ?: return@mapNotNull null
            ScoredComposerSuggestion(
                item = ComposerSuggestionItem(
                    id = "cmd:${spec.id}",
                    kind = spec.kind,
                    icon = spec.icon,
                    title = spec.title,
                    subtitle = spec.subtitle,
                    useMonospaceTitle = true,
                    matchRanges = match.titleRanges,
                    enabled = spec.enabled,
                    payload = ComposerItemPayload.BuiltinCommand(commandId = spec.id),
                ),
                score = match.score + spec.basePriority,
            )
        }.sortedByDescending { it.score }
    }
}

// =====================================================================================
// `/` 已启用 Skills Provider
// =====================================================================================

internal class MindVaultReferenceProvider(
    private val loadBriefs: suspend () -> List<MindBriefSummary>,
) : ComposerSuggestionProvider {
    override val id: String = "mind_vault"
    override val trigger: ComposerTriggerKind = ComposerTriggerKind.AT
    override val groupTitle: String = "记忆与简报"
    override val order: Int = 3
    override val isAsyncIo: Boolean = true

    override suspend fun suggest(
        query: String,
        context: ComposerQueryContext,
    ): List<ScoredComposerSuggestion> {
        if (!context.drillDirectoryPath.isNullOrBlank()) return emptyList()

        val volumes = listOf(
            Triple("memory", "长期记忆", listOf("memory", "mem", "记忆", "长期记忆")),
            Triple("focus", "正在跟进", listOf("focus", "关注", "跟进", "近期动态", "待办")),
            Triple("rapport", "提醒偏好", listOf("rapport", "偏好", "风格", "提醒偏好")),
        )
        val volumeResults = volumes.mapNotNull { (volume, label, aliases) ->
            val match = ComposerFuzzyMatcher.match(query = query, title = label, aliases = aliases)
                ?: return@mapNotNull null
            val key = "mind:$volume:"
            val (icon, kind, subtitle) = when (volume) {
                "memory" -> Triple(ComposerItemIcon.MEMORY, ComposerItemKind.MIND_MEMORY, "引用 MEMORY.md 长期画像")
                "focus" -> Triple(ComposerItemIcon.FOCUS, ComposerItemKind.MIND_FOCUS, "引用 FOCUS.md 正在跟进事项")
                else -> Triple(ComposerItemIcon.RAPPORT, ComposerItemKind.MIND_RAPPORT, "引用 RAPPORT.md 沟通与提醒偏好")
            }
            ScoredComposerSuggestion(
                item = ComposerSuggestionItem(
                    id = key,
                    kind = kind,
                    icon = icon,
                    title = label,
                    subtitle = subtitle,
                    matchRanges = match.titleRanges,
                    selected = key in context.activeInlineTokenKeys,
                    payload = ComposerItemPayload.MindVaultRef(
                        volume = volume,
                        slug = null,
                        displayLabel = label,
                    ),
                ),
                score = match.score + 16,
            )
        }

        val briefs = loadBriefs()
        val briefResults = briefs.mapNotNull { brief ->
            val match = ComposerFuzzyMatcher.match(
                query = query,
                title = brief.title.ifBlank { brief.slug },
                aliases = listOf(brief.slug, "brief:${brief.slug}", "简报"),
            ) ?: return@mapNotNull null
            val key = "mind:brief:${brief.slug}"
            ScoredComposerSuggestion(
                item = ComposerSuggestionItem(
                    id = key,
                    kind = ComposerItemKind.MIND_BRIEF,
                    icon = ComposerItemIcon.BRIEF,
                    title = brief.title.ifBlank { brief.slug },
                    subtitle = brief.summary.takeIf { it.isNotBlank() },
                    sourceTag = "简报",
                    matchRanges = match.titleRanges,
                    selected = key in context.activeInlineTokenKeys,
                    payload = ComposerItemPayload.MindVaultRef(
                        volume = "brief",
                        slug = brief.slug,
                        displayLabel = brief.title.ifBlank { brief.slug },
                    ),
                ),
                score = match.score + 8,
            )
        }

        return (volumeResults + briefResults).sortedByDescending { it.score }
    }
}

// =====================================================================================
// `@` 历史会话 Provider（内存列表 + Room 会话 ID 精确/前缀回查；发送后由 Runtime 从 Room 实读完整多轮历史）
// =====================================================================================
