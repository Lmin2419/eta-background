package io.github.mangi.eta.ui.app.composer

import io.github.mangi.eta.core.catchUnlessCancelled
import android.content.Context
import io.github.mangi.eta.agent.document.DocumentShelf
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.agent.model.ComposerMemoryEntries
import io.github.mangi.eta.agent.project.ProjectWorkingDirResolver
import io.github.mangi.eta.agent.terminal.TerminalExecutionContext
import io.github.mangi.eta.data.db.ChunkedTextDao
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.ui.model.ComposerItemPayload
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class ReferenceSources(
    val conversationId: String?,
    val project: Project?,
    val conversations: List<ConversationSummaryUi>,
    val messages: List<UserMessageUi>,
    val attachments: List<AgentFileReference>,
)

internal enum class ReferenceKind { File, Conversation, Mcp, Memory }

internal data class ReferenceChoice(
    val kind: ReferenceKind,
    val title: String,
    val payload: ComposerItemPayload,
    val alias: String = "",
) {
    val key = ComposerInlineTokenTracker.dedupeKey(payload)
    val label: String get() = when (payload) {
        is ComposerItemPayload.McpRef -> McpSuggestionSupport.formatInlineMcpDisplayText(payload.serverName, payload.toolName)
        else -> "@" + title.replace(Regex("\\s+"), " ").take(48).dropLastWhile(Char::isHighSurrogate)
    }
}

/** 每次进入 @ 时异步建立快照。输入后只过滤内存，候选会话始终保持最近优先。 */
internal object ReferenceCatalog {
    fun matches(options: List<ReferenceChoice>, query: String): List<ReferenceChoice> {
        val needle = query.trim()
        if (needle.isEmpty()) return options
        return options.filter { it.title.contains(needle, true) || it.alias.contains(needle, true) }
    }

    /** 仅在打开菜单或校验历史附件时查库。屏幕内尚未落库的编辑优先。 */
    private suspend fun olderAttachments(context: Context, sources: ReferenceSources): List<AgentFileReference> {
        val id = sources.conversationId ?: return emptyList()
        val visible = sources.messages.mapTo(hashSetOf()) { it.id }
        return try {
            val dao = EtaDatabase.get(context).conversationDao()
            val rows = dao.filePromptRows(id, AgentFileReferencePromptCodec.FILES_PREFIX, ChunkedTextDao.REFERENCE_PREFIX)
            rows.filterNot { it.id in visible }.flatMap { row ->
                val text = dao.restoreText("conversation_messages", row.id, "content", row.content)
                AgentFileReferencePromptCodec.parse(text).references
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 历史附件读取失败时，已有的待发附件、项目文件和其他来源仍可用。
            emptyList()
        }
    }

    suspend fun load(context: Context, sources: ReferenceSources): List<ReferenceChoice> = withContext(Dispatchers.IO) {
        val entries = mutableListOf<ReferenceChoice>()
        fun addFile(ref: AgentFileReference, name: String = ref.displayName) {
            if (ref.kind != AgentFileReferenceKind.File) return
            if (ref.absolutePath.any { it == '\n' || it == '\r' || it == '\u0000' }) return
            entries += ReferenceChoice(ReferenceKind.File, name,
                ComposerItemPayload.FileRef(ref.displayName, ref.absolutePath, false), ref.absolutePath)
        }
        sources.attachments.forEach { addFile(it) }
        sources.messages.forEach { message ->
            AgentFileReferencePromptCodec.parse(message.content).references.forEach { addFile(it) }
        }
        olderAttachments(context, sources).forEach { addFile(it) }
        sources.project?.let { project ->
            val root = catchUnlessCancelled {
                ProjectWorkingDirResolver.resolve(project, TerminalExecutionContext.capture(context))?.readableHostDir
            }.getOrNull()
            if (root != null) {
                root.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) && it.name != ".git" }.forEach { file ->
                    ensureActive()
                    if (!Files.isSymbolicLink(file.toPath()) && file.isFile && file.canRead()) {
                        addFile(AgentFileReference(file.name, file.absolutePath, AgentFileReferenceKind.File), file.relativeTo(root).path)
                    }
                }
            }
        }
        sources.conversations.asSequence().filter { it.id != sources.conversationId }
            .sortedByDescending { it.updatedAtMillis }.forEach {
                val title = it.title.ifBlank { it.id }
                entries += ReferenceChoice(ReferenceKind.Conversation, title, ComposerItemPayload.ConversationRef(it.id, title), it.id)
            }
        val servers = catchUnlessCancelled { McpServerRepository.enabledServers() }.getOrDefault(emptyList())
        for (server in servers.filter { it.enabled && it.activeTools.isNotEmpty() }) {
            val name = server.name.ifBlank { server.id }
            entries += ReferenceChoice(ReferenceKind.Mcp, name, ComposerItemPayload.McpRef(server.id, name))
            for (tool in server.activeTools) {
                entries += ReferenceChoice(ReferenceKind.Mcp, "$name/${tool.name}",
                    ComposerItemPayload.McpRef(server.id, name, tool.name), tool.title)
            }
        }
        ensureActive()
        val memories = catchUnlessCancelled { ComposerMemoryEntries.from(AgentMemoryRepository.snapshot().content) }.getOrDefault(emptyMap())
        memories.forEach { (id, content) ->
            val title = content.take(80).dropLastWhile(Char::isHighSurrogate)
            entries += ReferenceChoice(ReferenceKind.Memory, title, ComposerItemPayload.MindVaultRef("brief", id, title), content)
        }
        entries.distinctBy { it.key }
    }

    /** 只预览当前项目内的可读文本。历史消息中拼出来的任意路径不授予本地读取权限。 */
    suspend fun projectPreview(context: Context, sources: ReferenceSources, payload: ComposerItemPayload.FileRef): String? =
        withContext(Dispatchers.IO) {
            catchUnlessCancelled {
                val file = File(payload.absolutePath)
                val root = sources.project?.let {
                    ProjectWorkingDirResolver.resolve(it, TerminalExecutionContext.capture(context))?.readableHostDir
                }
                if (root == null || !file.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())) {
                    return@catchUnlessCancelled payload.absolutePath
                }
                if (!file.isFile || Files.isSymbolicLink(file.toPath())) return@catchUnlessCancelled null
                val text = file.bufferedReader().use { reader ->
                    val buffer = CharArray(32_768)
                    val size = reader.read(buffer)
                    if (size <= 0) "" else String(buffer, 0, size)
                }
                if ('\u0000' in text || text.isBlank()) payload.absolutePath else text
            }.getOrNull()
        }

    suspend fun available(context: Context, sources: ReferenceSources, payload: ComposerItemPayload): Boolean =
        withContext(Dispatchers.IO) {
            catchUnlessCancelled {
                when (payload) {
                    is ComposerItemPayload.ConversationRef -> payload.conversationId != sources.conversationId &&
                        EtaDatabase.get(context).conversationDao().conversation(payload.conversationId) != null
                    is ComposerItemPayload.MindVaultRef -> payload.slug in ComposerMemoryEntries.from(AgentMemoryRepository.snapshot().content)
                    is ComposerItemPayload.McpRef -> McpServerRepository.enabledServers().any { server ->
                        server.enabled && server.id == payload.serverId && server.activeTools.any {
                            payload.toolName == null || payload.toolName == it.name
                        }
                    }
                    is ComposerItemPayload.FileRef -> {
                        val path = payload.absolutePath
                        if (DocumentShelf.alias(path) != null) {
                            val pending = sources.attachments.any { it.absolutePath == path }
                            val owned = sources.conversationId?.let { DocumentShelf.owns(context, path, it) } == true
                            (pending || owned) && DocumentShelf.snapshot(context, path).isFile
                        } else {
                            val file = File(path)
                            val root = sources.project?.let { project ->
                                ProjectWorkingDirResolver.resolve(project, TerminalExecutionContext.capture(context))?.readableHostDir
                            }
                            val fromProject = root != null && file.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())
                            val attached = sources.attachments.any { it.absolutePath == path } ||
                                sources.messages.any { msg -> AgentFileReferencePromptCodec.parse(msg.content).references.any { it.absolutePath == path } }
                            file.isFile && file.canRead() && !Files.isSymbolicLink(file.toPath()) &&
                                (attached || fromProject || olderAttachments(context, sources).any {
                                    it.kind == AgentFileReferenceKind.File && it.absolutePath == path
                                })
                        }
                    }
                    else -> false
                }
            }.getOrDefault(false)
        }
}
