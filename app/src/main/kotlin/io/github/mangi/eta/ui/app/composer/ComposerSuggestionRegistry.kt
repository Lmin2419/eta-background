package io.github.mangi.eta.ui.app.composer

import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.ui.model.ComposerBreadcrumb
import io.github.mangi.eta.ui.model.ComposerItemIcon
import io.github.mangi.eta.ui.model.ComposerItemKind
import io.github.mangi.eta.ui.model.ComposerItemPayload
import io.github.mangi.eta.ui.model.ComposerSuggestionItem
import io.github.mangi.eta.ui.model.ComposerTriggerKind
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import java.io.File

/** 内置斜杠指令稳定标识。 */
internal object ComposerBuiltinCommandIds {
    const val COMPACT = "compact"
    const val STOP = "stop"
    const val TERMINAL = "terminal"
    const val BROWSER = "browser"
    const val EXPORT = "export"
}

/** 目录浏览轻量条目（隔离 Android/IO 细节，便于纯 JVM 单测注入）。 */
internal data class ComposerDirectoryEntry(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
)

/** 工作区/项目根目录解析快照。 */
internal data class ComposerWorkspaceRoot(
    val label: String,
    val rootPath: String,
)

/** 单次补全查询所需的全量轻量上下文快照。 */
internal data class ComposerQueryContext(
    val isStreaming: Boolean = false,
    val isEditingMessage: Boolean = false,
    val isRoleplay: Boolean = false,
    val hasMessages: Boolean = false,
    val canCompactContext: Boolean = false,
    val currentConversationId: String? = null,
    val currentProjectId: String? = null,
    val projectNames: Map<String, String> = emptyMap(),
    val conversations: List<ConversationSummaryUi> = emptyList(),
    val attachedFilePaths: Set<String> = emptySet(),
    val activeInlineTokenKeys: Set<String> = emptySet(),
    val workspaceRoot: ComposerWorkspaceRoot? = null,
    val drillDirectoryPath: String? = null,
)

/** 带统一匹配分数的候选项，供注册表跨源排序。 */
internal data class ScoredComposerSuggestion(
    val item: ComposerSuggestionItem,
    val score: Int,
)

/** 补全源统一契约。 */
internal interface ComposerSuggestionProvider {
    val id: String
    val trigger: ComposerTriggerKind
    val groupTitle: String
    val order: Int
    val isAsyncIo: Boolean get() = false

    suspend fun suggest(
        query: String,
        context: ComposerQueryContext,
    ): List<ScoredComposerSuggestion>
}

/** 补全源注册表：按触发类型与顺序聚合全部 `/` 与 `@` Provider。 */
internal class ComposerSuggestionRegistry(
    providers: List<ComposerSuggestionProvider>,
    private val loadEnabledMcpServers: suspend () -> List<McpServerSetting> = { emptyList() },
) {
    private val byTrigger: Map<ComposerTriggerKind, List<ComposerSuggestionProvider>> =
        providers.groupBy { it.trigger }.mapValues { (_, list) -> list.sortedBy { it.order } }

    fun providersFor(trigger: ComposerTriggerKind): List<ComposerSuggestionProvider> =
        byTrigger[trigger].orEmpty()

    /** 供 MCP 工具原地二级页按服务器 ID 异步读取已启用工具列表。 */
    suspend fun loadMcpServer(serverId: String): McpServerSetting? =
        loadEnabledMcpServers().firstOrNull { it.id == serverId && it.activeTools.isNotEmpty() }

}

internal class McpReferenceProvider(
    private val loadEnabledServers: suspend () -> List<McpServerSetting>,
) : ComposerSuggestionProvider {
    override val id: String = "mcp_references"
    override val trigger: ComposerTriggerKind = ComposerTriggerKind.AT
    override val groupTitle: String = "MCP"
    override val order: Int = 2
    override val isAsyncIo: Boolean = true

    override suspend fun suggest(
        query: String,
        context: ComposerQueryContext,
    ): List<ScoredComposerSuggestion> {
        if (!context.drillDirectoryPath.isNullOrBlank()) return emptyList()
        return suggestMcpServers(
            query = query,
            servers = loadEnabledServers(),
            activeInlineTokenKeys = context.activeInlineTokenKeys,
        )
    }
}

internal object McpSuggestionSupport {
    fun buildToolItems(
        server: McpServerSetting,
        activeInlineTokenKeys: Set<String>,
    ): List<ComposerSuggestionItem> {
        val serverName = server.name.ifBlank { server.id }
        return server.activeTools.map { tool ->
            val tokenKey = "mcp:${server.id}:${tool.name}"
            val desc = tool.description
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank { tool.title.trim() }
                .takeIf { it.isNotEmpty() }
            ComposerSuggestionItem(
                id = "mcp_tool:${server.id}:${tool.name}",
                kind = ComposerItemKind.MCP_TOOL,
                icon = ComposerItemIcon.MCP,
                title = tool.name,
                subtitle = desc,
                useMonospaceTitle = true,
                selected = tokenKey in activeInlineTokenKeys,
                payload = ComposerItemPayload.McpRef(
                    serverId = server.id,
                    serverName = serverName,
                    toolName = tool.name,
                ),
            )
        }
    }

    fun formatInlineMcpDisplayText(
        serverName: String,
        toolName: String? = null,
    ): String {
        val safeServer = serverName.trim().replace(Regex("\\s+"), "-").ifEmpty { "server" }
        val safeTool = toolName?.trim()?.replace(Regex("\\s+"), "-")?.takeIf { it.isNotEmpty() }
        return if (safeTool != null) "@MCP:$safeServer/$safeTool" else "@MCP:$safeServer"
    }
}

private fun suggestMcpServers(
    query: String,
    servers: List<McpServerSetting>,
    activeInlineTokenKeys: Set<String>,
): List<ScoredComposerSuggestion> {
    val trimmed = query.trim().removePrefix("mcp:").removePrefix("MCP:").trim()
    val activeServers = servers.filter { it.enabled && it.activeTools.isNotEmpty() }
    if (activeServers.isEmpty()) return emptyList()

    return activeServers.mapNotNull { server ->
        val activeTools = server.activeTools
        val serverName = server.name.ifBlank { server.id }
        val aliases = buildList {
            add("mcp")
            add("mcp:$serverName")
            add(server.id)
            add("服务")
            activeTools.take(8).forEach { tool ->
                add(tool.name)
                if (tool.title.isNotBlank()) add(tool.title)
            }
        }
        val match = ComposerFuzzyMatcher.match(
            query = trimmed,
            title = serverName,
            aliases = aliases,
        ) ?: return@mapNotNull null

        val previewTools = activeTools.take(3).joinToString("、") { it.name }
        val subtitle = "${activeTools.size} 个工具 · $previewTools"
        val tokenKey = "mcp:${server.id}:"
        ScoredComposerSuggestion(
            item = ComposerSuggestionItem(
                id = "at_mcp:${server.id}",
                kind = ComposerItemKind.MCP_SERVER,
                icon = ComposerItemIcon.MCP,
                title = serverName,
                subtitle = subtitle,
                sourceTag = "MCP",
                useMonospaceTitle = false,
                matchRanges = match.titleRanges,
                selected = tokenKey in activeInlineTokenKeys,
                drillable = true,
                payload = ComposerItemPayload.McpRef(
                    serverId = server.id,
                    serverName = serverName,
                    toolName = null,
                ),
            ),
            score = match.score + 12,
        )
    }.sortedByDescending { it.score }
}

// =====================================================================================
// `@` 工作区 / 项目文件与目录 Provider（支持连续下钻与面包屑）
// =====================================================================================

internal class WorkspaceFileReferenceProvider(
    private val resolveRoot: () -> ComposerWorkspaceRoot,
    private val listDirectory: suspend (String) -> List<ComposerDirectoryEntry>,
) : ComposerSuggestionProvider {
    override val id: String = "workspace_files"
    override val trigger: ComposerTriggerKind = ComposerTriggerKind.AT
    override val groupTitle: String = "工作区文件"
    override val order: Int = 0
    override val isAsyncIo: Boolean = true

    override suspend fun suggest(
        query: String,
        context: ComposerQueryContext,
    ): List<ScoredComposerSuggestion> {
        val root = context.workspaceRoot ?: resolveRoot()
        val drillDir = context.drillDirectoryPath?.takeIf { it.isNotBlank() }

        val (targetDir, nameFilter) = resolveTargetDirAndFilter(
            rootPath = root.rootPath,
            drillDirectoryPath = drillDir,
            rawQuery = query,
        )
        val entries = listDirectory(targetDir)
        if (entries.isEmpty()) return emptyList()

        return entries.mapNotNull { entry ->
            val displayName = if (entry.isDirectory) "${entry.name}/" else entry.name
            val match = ComposerFuzzyMatcher.match(
                query = nameFilter,
                title = displayName,
                aliases = listOf(entry.name),
            ) ?: return@mapNotNull null
            val alreadyAttached = entry.absolutePath in context.attachedFilePaths ||
                "file:${entry.absolutePath}" in context.activeInlineTokenKeys
            val dirBonus = if (entry.isDirectory) 10 else 0
            ScoredComposerSuggestion(
                item = ComposerSuggestionItem(
                    id = "file:${entry.absolutePath}",
                    kind = if (entry.isDirectory) ComposerItemKind.DIRECTORY else ComposerItemKind.FILE,
                    icon = if (entry.isDirectory) ComposerItemIcon.FOLDER else ComposerItemIcon.FILE,
                    title = displayName,
                    subtitle = null,
                    useMonospaceTitle = true,
                    matchRanges = match.titleRanges,
                    selected = alreadyAttached,
                    drillable = entry.isDirectory,
                    drillPath = if (entry.isDirectory) entry.absolutePath else null,
                    payload = ComposerItemPayload.FileRef(
                        displayName = entry.name,
                        absolutePath = entry.absolutePath,
                        isDirectory = entry.isDirectory,
                    ),
                ),
                score = match.score + dirBonus,
            )
        }.sortedWith(
            compareByDescending<ScoredComposerSuggestion> { it.score }
                .thenByDescending { it.item.drillable }
                .thenBy { it.item.title.lowercase() },
        )
    }

    companion object {
        fun buildBreadcrumbs(
            root: ComposerWorkspaceRoot,
            currentPath: String,
        ): List<ComposerBreadcrumb> {
            val normalizedRoot = root.rootPath.trimEnd('/')
            val normalizedCurrent = currentPath.trimEnd('/')
            val result = mutableListOf(ComposerBreadcrumb(label = root.label, path = normalizedRoot.ifEmpty { "/" }))
            if (normalizedCurrent == normalizedRoot || !normalizedCurrent.startsWith("$normalizedRoot/")) {
                return result
            }
            val relative = normalizedCurrent.removePrefix("$normalizedRoot/")
            var acc = normalizedRoot
            for (segment in relative.split('/').filter { it.isNotBlank() }) {
                acc = "$acc/$segment"
                result += ComposerBreadcrumb(label = segment, path = acc)
            }
            return result
        }

        fun relativeDisplayPath(
            rootPath: String,
            targetPath: String,
        ): String {
            val normalizedRoot = rootPath.trimEnd('/')
            val normalizedTarget = targetPath.trimEnd('/')
            return if (normalizedTarget.startsWith("$normalizedRoot/")) {
                normalizedTarget.removePrefix("$normalizedRoot/")
            } else {
                File(normalizedTarget).name.ifBlank { normalizedTarget }
            }
        }

        private fun resolveTargetDirAndFilter(
            rootPath: String,
            drillDirectoryPath: String?,
            rawQuery: String,
        ): Pair<String, String> {
            val trimmed = rawQuery.trim()
            if (!drillDirectoryPath.isNullOrBlank()) {
                val relPrefix = relativeDisplayPath(rootPath, drillDirectoryPath).trimEnd('/')
                val filter = when {
                    trimmed.isEmpty() -> ""
                    relPrefix.isNotEmpty() && trimmed.startsWith("$relPrefix/") ->
                        trimmed.removePrefix("$relPrefix/").substringAfterLast('/')
                    '/' in trimmed -> trimmed.substringAfterLast('/')
                    else -> trimmed
                }
                return drillDirectoryPath to filter
            }
            if ('/' !in trimmed) return rootPath to trimmed
            val parentRel = trimmed.substringBeforeLast('/').trim('/')
            val leafFilter = trimmed.substringAfterLast('/')
            if (parentRel.isEmpty() || ".." in parentRel.split('/')) {
                return rootPath to leafFilter
            }
            val candidate = File(rootPath, parentRel)
            return if (candidate.isDirectory) {
                candidate.path to leafFilter
            } else {
                rootPath to trimmed
            }
        }
    }
}

// =====================================================================================
// `@` 三卷心智书房与探索简报 Provider
// =====================================================================================

internal class ConversationReferenceProvider(
    private val findConversationById: suspend (String) -> ConversationSummaryUi? = { null },
) : ComposerSuggestionProvider {
    override val id: String = "conversations"
    override val trigger: ComposerTriggerKind = ComposerTriggerKind.AT
    override val groupTitle: String = "近期会话"
    override val order: Int = 1
    override val isAsyncIo: Boolean = true

    override suspend fun suggest(
        query: String,
        context: ComposerQueryContext,
    ): List<ScoredComposerSuggestion> {
        if (!context.drillDirectoryPath.isNullOrBlank()) return emptyList()

        val trimmed = query.trim()
        val hasExplicitPrefix = trimmed.startsWith("session:", ignoreCase = true) ||
            trimmed.startsWith("chat:", ignoreCase = true)
        val effectiveQuery = if (hasExplicitPrefix) trimmed.substringAfter(':').trim() else trimmed
        val currentProjectId = context.currentProjectId?.takeIf { it.isNotBlank() }

        val pool = context.conversations
            .asSequence()
            .filter { it.id != context.currentConversationId && (it.title.isNotBlank() || it.id.isNotBlank()) }
            .let { seq -> if (effectiveQuery.isEmpty()) seq.take(40) else seq }

        val results = mutableListOf<ScoredComposerSuggestion>()
        val seenIds = mutableSetOf<String>()
        var hasExactIdHit = false

        pool.forEachIndexed { index, conversation ->
            val displayTitle = conversation.title.ifBlank { conversation.id }
            val aliases = listOfNotNull(
                conversation.id,
                "session:${conversation.id}",
                "chat:${conversation.id}",
                context.projectNames[conversation.groupId],
                conversation.characterName,
            )
            val match = ComposerFuzzyMatcher.match(
                query = effectiveQuery,
                title = displayTitle,
                aliases = aliases,
            ) ?: return@forEachIndexed

            val isExactId = effectiveQuery.isNotEmpty() && conversation.id.equals(effectiveQuery, ignoreCase = true)
            val isIdMatch = effectiveQuery.isNotEmpty() &&
                (isExactId || conversation.id.contains(effectiveQuery, ignoreCase = true))
            if (isExactId) hasExactIdHit = true

            val convProjectId = conversation.groupId?.takeIf { it.isNotBlank() }
            val isSameProject = currentProjectId != null && convProjectId == currentProjectId
            val isCrossProject = convProjectId != null && convProjectId != currentProjectId

            // 同项目亲和度排序：同项目 (+200) > 无项目 (+60) > 其他项目 (+0)；精确 ID 命中始终置顶 (+500)。
            val affinityBonus = when {
                isSameProject -> 200
                convProjectId == null -> 60
                else -> 0
            }
            val recencyBonus = (40 - index).coerceAtLeast(0)
            val idBonus = when {
                isExactId -> 500
                isIdMatch -> 60
                else -> 0
            }

            // 副文克制：命中 ID 展示简短 ID；跨项目展示对方项目名（同项目不重复显示自己项目名）；其余保持简洁。
            val subtitle = when {
                isIdMatch || hasExplicitPrefix -> "ID: ${abbreviateConversationId(conversation.id)}"
                isCrossProject && !context.projectNames[conversation.groupId].isNullOrBlank() -> context.projectNames[conversation.groupId]
                else -> null
            }

            val key = "chat:${conversation.id}"
            seenIds += conversation.id
            results += ScoredComposerSuggestion(
                item = ComposerSuggestionItem(
                    id = key,
                    kind = ComposerItemKind.CONVERSATION,
                    icon = ComposerItemIcon.CHAT,
                    title = displayTitle,
                    subtitle = subtitle,
                    sourceTag = conversation.timeLabel.takeIf { it.isNotBlank() },
                    matchRanges = match.titleRanges,
                    selected = key in context.activeInlineTokenKeys,
                    payload = ComposerItemPayload.ConversationRef(
                        conversationId = conversation.id,
                        title = displayTitle,
                    ),
                ),
                score = match.score + affinityBonus + recencyBonus + idBonus,
            )
        }

        // 未在内存精确命中时，对较长非空白 ID 片段做 Room 精确/前缀回查（覆盖不在近期列表中的老会话）。
        if (!hasExactIdHit && effectiveQuery.length >= 4 && !effectiveQuery.any(Char::isWhitespace)) {
            val dbHit = findConversationById(effectiveQuery)
            if (dbHit != null && dbHit.id != context.currentConversationId && dbHit.id !in seenIds) {
                val displayTitle = dbHit.title.ifBlank { dbHit.id }
                val isExact = dbHit.id.equals(effectiveQuery, ignoreCase = true)
                val key = "chat:${dbHit.id}"
                results += ScoredComposerSuggestion(
                    item = ComposerSuggestionItem(
                        id = key,
                        kind = ComposerItemKind.CONVERSATION,
                        icon = ComposerItemIcon.CHAT,
                        title = displayTitle,
                        subtitle = "ID: ${abbreviateConversationId(dbHit.id)}",
                        sourceTag = dbHit.timeLabel.takeIf { it.isNotBlank() } ?: "历史会话",
                        matchRanges = emptyList(),
                        selected = key in context.activeInlineTokenKeys,
                        payload = ComposerItemPayload.ConversationRef(
                            conversationId = dbHit.id,
                            title = displayTitle,
                        ),
                    ),
                    score = if (isExact) 1_600 else 1_100,
                )
            }
        }

        return results.sortedByDescending { it.score }
    }

    companion object {
        internal fun abbreviateConversationId(id: String): String =
            if (id.length <= 24) id else "${id.take(14)}…${id.takeLast(6)}"
    }
}
