package io.github.mangi.eta.ui.screens.desktop

import androidx.core.net.toUri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import io.github.mangi.eta.agent.remote.DesktopCommand
import io.github.mangi.eta.ui.app.ConversationMarkdownExporter
import io.github.mangi.eta.ui.app.LocalBlurEnabled
import io.github.mangi.eta.ui.components.ChatImagePreviewHost
import io.github.mangi.eta.ui.components.ChatScrollEdgeTail
import io.github.mangi.eta.ui.components.ChildSessionLinks
import io.github.mangi.eta.ui.components.DesktopChatActions
import io.github.mangi.eta.ui.components.EtaContextMenu
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.EtaMenuItem
import io.github.mangi.eta.ui.components.EtaSkeletonChat
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.LocalBranchableMessageIds
import io.github.mangi.eta.ui.components.LocalChatHomeShortcuts
import io.github.mangi.eta.ui.components.LocalChildSessionLinks
import io.github.mangi.eta.ui.components.LocalDesktopChatActions
import io.github.mangi.eta.ui.components.LocalMessageDeleteSupported
import io.github.mangi.eta.ui.components.LocalMessageSelection
import io.github.mangi.eta.ui.components.LocalTurnBoundaryIds
import io.github.mangi.eta.ui.components.MessageSelectionState
import io.github.mangi.eta.ui.model.MessageEditUiState
import kotlinx.serialization.json.JsonObject
import io.github.mangi.eta.ui.components.visibleClock
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.CappedFontScale
import io.github.mangi.eta.ui.components.ChatScrollEdge
import io.github.mangi.eta.ui.components.GlassPageTopBar
import io.github.mangi.eta.ui.components.HomeDoneNotice
import io.github.mangi.eta.ui.components.HomeTaskCapsule
import io.github.mangi.eta.ui.components.coui.LocalEtaCouiBackdrop

import io.github.mangi.eta.ui.components.coui.rememberEtaBackdrop
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.style.TextOverflow
import io.github.mangi.eta.agent.remote.DesktopApproval
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.agent.remote.DesktopSubagent
import io.github.mangi.eta.agent.remote.DesktopItem
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.ListEmptyState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.ui.components.LocalRemoteComposer
import io.github.mangi.eta.ui.components.RemoteComposer
import io.github.mangi.eta.agent.remote.DesktopLinkSettings
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopImage
import io.github.mangi.eta.ui.components.AdaptiveTopAppBar
import io.github.mangi.eta.ui.components.AgentChatBody
import io.github.mangi.eta.ui.components.MiuixBackButton
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.remote.DesktopFile
import io.github.mangi.eta.ui.components.LocalRemoteImageLoader
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.UUID

/**
 * 电脑端会话：消息流、输入栏、队列条与模型选择全部复用 PANG 原有聊天组件，
 * 只是动作改为发给桌面 DSH 执行。
 */
@Composable
internal fun DesktopChatScreen(
    sessionId: String,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    parentId: String? = null,
    mode: String? = null,
    onOpenSubagent: (DesktopSubagent) -> Unit = {},
    /** 顶部任务胶囊 / 完成提示条里点手机对话、别的电脑会话、「查看全部」时打开。 */
    onOpenConversation: (String) -> Unit = {},
    onOpenDesktopSession: (String) -> Unit = {},
    onOpenTasks: () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val isChild = parentId != null
    val readOnly = isChild && mode != "continuable"
    DisposableEffect(sessionId) {
        DesktopBridge.acquire(context)
        DesktopBridge.follow(sessionId, parentId, mode)
        onDispose {
            DesktopBridge.unfollow(sessionId)
            DesktopBridge.release()
        }
    }
    val state by DesktopBridge.sessionState(sessionId).collectAsState()
    val catalog by DesktopBridge.catalog.collectAsState()
    val connection by DesktopBridge.client.state.collectAsState()
    val approvals by DesktopBridge.approvals.collectAsState()
    val liveQuestions by DesktopBridge.questions.collectAsState()
    val linkPrefs by DesktopLinkSettings.state.collectAsState()
    val config by DesktopBridge.config.collectAsState()
    val scope = rememberCoroutineScope()
    // 正在等待的提问优先；前台等待已结束的限时提问也能在这里补答。
    val asks = remember(liveQuestions, state.pendingQuestions, sessionId) {
        val live = liveQuestions.filter { it.sessionId == sessionId }
            .map { DesktopAsk("q:${it.id}", sessionId, it.items, questionId = it.id, callId = it.callId) }
        val liveCalls = live.mapNotNullTo(HashSet()) { it.callId }
        val later = state.pendingQuestions.filter { it.continued && it.callId !in liveCalls }
            .map { DesktopAsk("c:${it.callId}", sessionId, it.items, callId = it.callId) }
        live + later
    }
    var openAsk by remember(sessionId) { mutableStateOf<String?>(null) }
    // 提问不再自动弹出：输入框上方出现卡片，点「回答」才打开作答面板。
    LaunchedEffect(asks) {
        if (openAsk != null && asks.none { it.key == openAsk }) openAsk = null
    }
    val sessionApprovals = remember(approvals, sessionId) { approvals.filter { it.sessionId == sessionId } }
    val sessionsList by DesktopBridge.sessions.collectAsState()
    val workspaceTitle = remember(sessionsList, sessionId) {
        val row = sessionsList.rows.firstOrNull { it.id == sessionId }
        row?.workspaceId?.let { id -> sessionsList.workspaces.firstOrNull { it.id == id }?.title }
    }

    val labels = rememberDesktopLabels()
    // 已写进记录的部分只在记录变化时重算；流式输出每来一小段字，只重算末尾正在生成的部分。
    val committed = remember(state.items, labels) { DesktopChatProjector.committed(state.items, labels) }
    val messages = remember(committed, state.echoes, state.live, state.queue, state.handoff, state.cards) {
        DesktopChatProjector.withCards(DesktopChatProjector.merge(committed, state, labels), state.cards)
    }
    val queued = remember(state.queue, state.echoes) { DesktopChatProjector.queued(state) }
    // 快照到达前先用列表里的标题，不显示成「新对话」。
    val listTitle = remember(sessionId) { DesktopBridge.sessions.value.rows.firstOrNull { it.id == sessionId }?.title }
    val picker = remember(catalog, state.model) { DesktopChatProjector.modelPicker(catalog, state) }
    val efforts = remember(catalog, state.model) { DesktopChatProjector.reasoningEfforts(catalog, state) }
    var input by remember(sessionId) { mutableStateOf(DesktopBridge.draft(sessionId)) }
    var inputSync by remember(sessionId) { mutableIntStateOf(0) }
    var pendingImages by remember(sessionId) { mutableStateOf(emptyList<PendingImageUi>()) }
    var pendingFiles by remember(sessionId) { mutableStateOf(emptyList<PendingFileReferenceUi>()) }
    val server by DesktopBridge.server.collectAsState()
    var showDesktopFiles by remember(sessionId) { mutableStateOf(false) }
    val browseSupported = !isChild && connection is DesktopBridgeClient.State.Connected && server?.supports("file-references") == true
    val filesSupported = server?.supports("files") == true
    // 分支、重新回答、编辑重发都按 DSH 事件序号切分支（插件 0.6.0 起）；子代理会话不能分支。
    val canFork = !isChild && server?.supports("fork") == true
    val points = remember(state.items) { DesktopChatProjector.branchPoints(state.items) }
    var branching by remember(sessionId) { mutableStateOf(false) }
    var retrying by remember(sessionId) { mutableStateOf(false) }
    var editing by remember(sessionId) { mutableStateOf<MessageEditUiState?>(null) }
    var draftText by remember(sessionId) { mutableStateOf(input) }
    var commands by remember(sessionId) { mutableStateOf(emptyList<DesktopCommand>()) }
    val commandsSupported = !isChild && server?.supports("commands") == true
    LaunchedEffect(sessionId, commandsSupported, connection is DesktopBridgeClient.State.Connected) {
        if (commandsSupported && connection is DesktopBridgeClient.State.Connected) {
            commands = try { DesktopBridge.commands(sessionId) } catch (_: DesktopBridgeException) { emptyList() }
        }
    }
    val pluginUpdate = stringResource(R.string.desktop_plugin_update_needed)
    val branchedText = stringResource(R.string.desktop_branched)
    val filesNotResent = stringResource(R.string.desktop_branch_files_not_resent)
    val reaskUnavailable = stringResource(R.string.desktop_reask_unavailable)
    val retryResent = stringResource(R.string.desktop_retry_resent)
    val commandFailed = stringResource(R.string.desktop_command_failed)
    val unsupported = stringResource(R.string.desktop_action_unsupported)
    val readOnlyText = stringResource(R.string.desktop_subagent_readonly)
    var showSettings by remember(sessionId) { mutableStateOf(false) }
    // DSH 也可能在开始一轮之前拒绝发送，这时不会有 turn_end 可供重试卡读取。
    var modelFailure by remember(sessionId, state.model) { mutableStateOf<DesktopBridgeException?>(null) }
    val connected = connection is DesktopBridgeClient.State.Connected
    LaunchedEffect(sessionId, showSettings, connected, isChild) {
        if (showSettings && connected && !isChild) DesktopBridge.refreshCatalog()
    }
    var showPermission by remember(sessionId) { mutableStateOf(false) }
    var showGoal by remember(sessionId) { mutableStateOf(false) }
    var showJobs by remember(sessionId) { mutableStateOf(false) }
    var deskPart by androidx.compose.runtime.saveable.rememberSaveable(sessionId) { mutableStateOf<DesktopDeskPart?>(null) }
    var showFiles by remember(sessionId) { mutableStateOf(false) }
    var subagentDirectory by remember(sessionId) { mutableStateOf<List<DesktopSubagent>?>(null) }
    var showSubagents by remember(sessionId) { mutableStateOf(false) }
    // 运行中的本轮已用时长，每秒刷新（对应桌面「深度求索中，用时 …」）。
    val turnStartedAt = remember(state.items, state.running) {
        if (!state.running) null else {
            val lastStart = state.items.lastOrNull { it is DesktopItem.TurnStart }
            val lastEnd = state.items.lastOrNull { it is DesktopItem.TurnEnd }
            lastStart?.takeIf { lastEnd == null || it.seq > lastEnd.seq }?.time
        }
    }
    val attachmentsUnsupported = stringResource(R.string.desktop_attachments_unsupported)

    // 导出：先把电脑上更早的记录都取回来（最多 30 页），再按手机对话的格式写成 Markdown。
    val latestTitle = rememberUpdatedState(state.title?.takeIf { it.isNotBlank() } ?: listTitle?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.desktop_untitled))
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching {
                repeat(30) {
                    if (!DesktopBridge.sessionState(sessionId).value.hasMore) return@repeat
                    DesktopBridge.loadOlder(sessionId)
                }
                val all = DesktopChatProjector.messages(DesktopBridge.sessionState(sessionId).value, labels)
                val markdown = ConversationMarkdownExporter.export(latestTitle.value, all,
                    ConversationMarkdownExporter.labels(context))
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(markdown.toByteArray(Charsets.UTF_8)) } ?: error("no output")
                }
            }.isSuccess
            context.toast(resources.getString(if (ok) R.string.conversation_exported else R.string.conversation_export_failed))
        }
    }
    val exportDefaultName = stringResource(R.string.conversation_export_default_name)
    fun exportConversation() {
        exportLauncher.launch(ConversationMarkdownExporter.defaultFileName(latestTitle.value, exportDefaultName))
    }

    fun showFailure(error: DesktopBridgeException) {
        if (!isChild && desktopFailureHint(error.code, error.message)?.chooseModel == true) modelFailure = error
        else context.toast(error.display(resources))
    }

    fun run(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (error: DesktopBridgeException) {
                showFailure(error)
            }
        }
    }

    fun setInput(text: String) {
        input = text
        draftText = text
        inputSync++
    }

    /** 电脑上存好的图片附件：取回原图，重发时原样带上。 */
    suspend fun imagesOf(refs: List<JsonObject>): List<DesktopImage> =
        refs.mapNotNull { ref -> DesktopBridge.image(DesktopBridge.imageAddress(ref))?.let(::desktopImageOf) }

    /**
     * 切出分支并打开它：[atSeq] 是切点（为空时切在最近一轮结束处），[fresh] 时不切而是在同一工作区新建会话
     * （前面没有可保留的内容）。[text] 不为空时在新分支里把这段内容（连同原来的图片）发出去。
     */
    fun branchFrom(
        atSeq: Long?,
        fresh: Boolean = false,
        text: String? = null,
        imageRefs: List<JsonObject> = emptyList(),
        files: List<String> = emptyList(),
    ) {
        if (branching) return
        if (!canFork) { context.toast(pluginUpdate); return }
        branching = true
        scope.launch {
            try {
                val row = DesktopBridge.sessions.value.rows.firstOrNull { it.id == sessionId }
                val created = if (fresh) DesktopBridge.createSession(row?.workspaceId, row?.cwd) else DesktopBridge.fork(sessionId, atSeq)
                val newId = created.sessionId
                if (created.workspaceMoved) {
                    EtaToastCenter.show(context,
                        resources.getString(if (text != null) R.string.desktop_connection_workspace_moved_unsent else R.string.desktop_connection_workspace_moved), Toast.LENGTH_LONG)
                    onOpenDesktopSession(newId)
                    return@launch
                }
                if (text != null) {
                    val images = imagesOf(imageRefs)
                    if (text.isNotBlank() || images.isNotEmpty()) {
                        DesktopBridge.prompt(newId, text, images = images, previews = imageRefs.map(DesktopBridge::imageAddress))
                    } else {
                        DesktopBridge.setDraft(newId, text)
                    }
                    if (files.isNotEmpty()) context.toast(filesNotResent)
                } else {
                    context.toast(branchedText)
                }
                onOpenDesktopSession(newId)
            } catch (error: DesktopBridgeException) {
                showFailure(error)
            } finally {
                branching = false
            }
        }
    }

    fun reask(rewind: DesktopRewind?) {
        if (rewind == null) { context.toast(reaskUnavailable); return }
        branchFrom(rewind.atSeq, fresh = rewind.atSeq == null, text = rewind.prompt.text, imageRefs = rewind.prompt.imageRefs, files = rewind.prompt.files)
    }

    /** 上一轮出错：先请电脑原地重试；它的 DSH 不支持时重发开启这一轮的消息。 */
    fun retryFailed(prompt: DesktopPrompt) {
        if (retrying) return
        retrying = true
        scope.launch {
            try {
                try {
                    DesktopBridge.retryTurn(sessionId)
                } catch (error: DesktopBridgeException) {
                    if (error.code != "unsupported" && error.code != "unknown-op") throw error
                    DesktopBridge.prompt(sessionId, prompt.text, images = imagesOf(prompt.imageRefs), previews = prompt.imageRefs.map(DesktopBridge::imageAddress))
                    context.toast(retryResent)
                }
            } catch (error: DesktopBridgeException) {
                showFailure(error)
            } finally {
                retrying = false
            }
        }
    }

    /**
     * 在电脑上执行斜杠命令；命令不存在时（[fallback] 不为空）把原文当普通消息发出。
     * 没执行成（断线等）时把 [restore] 放回输入框，不让用户重打一遍。
     */
    fun runSlash(line: String, restore: String? = null, fallback: (() -> Unit)? = null) {
        scope.launch {
            try {
                val result = DesktopBridge.runCommand(sessionId, line)
                if (!result.success) context.toast(commandFailed.format(result.text.orEmpty().take(160)))
            } catch (error: DesktopBridgeException) {
                if (error.code == "unknown-command" && fallback != null) fallback()
                else {
                    showFailure(error)
                    if (restore != null && DesktopBridge.draft(sessionId).isEmpty()) setInput(restore)
                }
            }
        }
    }

    /** 把消息（连同待发送的图片、文件）发给电脑。 */
    fun sendPrompt(text: String, interrupt: Boolean, steer: Boolean) {
        modelFailure = null
        val images = pendingImages
        val files = pendingFiles
        pendingImages = emptyList()
        pendingFiles = emptyList()
        input = ""
        DesktopBridge.setDraft(sessionId, "")
        scope.launch {
            try {
                val encoded = withContext(Dispatchers.IO) { images.mapNotNull { encodeImage(context, it) } }
                val payload = withContext(Dispatchers.IO) { files.mapNotNull { readFile(context, it.reference) } }
                if (payload.sumOf { it.base64.length } > MAX_FILE_BASE64) throw DesktopBridgeException("too-large", resources.getString(R.string.desktop_files_too_large))
                DesktopBridge.prompt(sessionId, text, images = encoded, interrupt = interrupt, steer = steer, files = payload,
                    previews = images.map { it.dataUrl.ifBlank { it.uri } })
            } catch (error: DesktopBridgeException) {
                // 没发出去（多半是断线）：文字、图片和文件放回输入框，不让用户重选一遍。
                showFailure(error)
                if (DesktopBridge.draft(sessionId).isEmpty()) setInput(text)
                if (pendingImages.isEmpty()) pendingImages = images
                if (pendingFiles.isEmpty()) pendingFiles = files
            }
        }
    }

    /** 发送。[steer] 为插队：不停下当前工作，这一步结束就送达；[interrupt] 为先停止再发送。 */
    fun submit(text: String, interrupt: Boolean = false, steer: Boolean = false) {
        if (readOnly) {
            context.toast(readOnlyText)
            setInput(text)
            return
        }
        // 编辑历史消息：电脑的记录不能改写，改为从这条消息之前切出分支，在分支里发改好的内容。
        editing?.let { edit ->
            editing = null
            setInput(edit.previousInput)
            DesktopBridge.setDraft(sessionId, edit.previousInput)
            val rewind = points.edit[edit.targetMessageId] ?: return
            branchFrom(rewind.atSeq, fresh = rewind.atSeq == null, text = text, imageRefs = rewind.prompt.imageRefs, files = rewind.prompt.files)
            return
        }
        // 「/命令」在电脑上执行（和桌面输入框一样不发给模型）；电脑没有这个命令时按普通消息发。
        val line = text.trim()
        val commandName = line.removePrefix("/").substringBefore(' ').substringBefore('\n').lowercase()
        if (commandsSupported && line.startsWith("/") && commandName.isNotEmpty() && pendingImages.isEmpty() && pendingFiles.isEmpty() &&
            (commands.isEmpty() || commands.any { it.name == commandName })) {
            input = ""
            draftText = ""
            DesktopBridge.setDraft(sessionId, "")
            runSlash(line, restore = text) { sendPrompt(text, interrupt, steer) }
            return
        }
        sendPrompt(text, interrupt, steer)
    }

    if (showDesktopFiles && browseSupported) {
        DesktopFileReferenceDialog(sessionId, onDismiss = { showDesktopFiles = false }) { selected ->
            val current = draftText
            val prefix = if (current.isEmpty() || current.last().isWhitespace()) current else "$current "
            val updated = prefix + selected.mention() + " "
            setInput(updated)
            DesktopBridge.setDraft(sessionId, updated)
            showDesktopFiles = false
        }
    }
    LaunchedEffect(browseSupported) { if (!browseSupported) showDesktopFiles = false }

    fun openSubagents() {
        showSubagents = true
        subagentDirectory = null
    }

    LaunchedEffect(sessionId, showSubagents) {
        if (!showSubagents) return@LaunchedEffect
        subagentDirectory = try {
            DesktopBridge.subagentDirectory(sessionId)
        } catch (error: DesktopBridgeException) {
            showFailure(error)
            emptyList()
        }
    }

    fun answerApproval(approval: DesktopApproval, allow: Boolean) = run { DesktopBridge.answerApproval(approval.id, allow) }

    // 输入框上方：运行状态条、审批卡、提问卡。用最新状态绘制（RemoteComposer 本身只创建一次）。
    val aboveInput = rememberUpdatedState<@Composable () -> Unit> {
        Column {
            // 输入「/」：列出电脑上这个会话能用的命令。
            val slash = draftText.takeIf { it.startsWith("/") && ' ' !in it && '\n' !in it }?.drop(1)?.lowercase()
            val matches = if (slash != null) commands.filter { it.name.startsWith(slash) }.take(6) else emptyList()
            AnimatedVisibility(
                visible = matches.isNotEmpty(),
                enter = fadeIn(tween(EtaTheme.motion.short)) + expandVertically(EtaTheme.motion.contentIn()),
                exit = fadeOut(tween(EtaTheme.motion.exitDuration(EtaTheme.motion.short))) + shrinkVertically(tween(EtaTheme.motion.exitDuration(EtaTheme.motion.medium))),
            ) {
                DesktopCommandSuggestions(matches) { command -> setInput("/${command.name} ") }
            }
            AnimatedVisibility(
                visible = (state.running || state.subagentsRunning > 0) && !readOnly,
                enter = fadeIn(tween(EtaTheme.motion.short)) + expandVertically(EtaTheme.motion.contentIn()),
                exit = fadeOut(tween(EtaTheme.motion.exitDuration(EtaTheme.motion.short))) + shrinkVertically(tween(EtaTheme.motion.exitDuration(EtaTheme.motion.medium))),
            ) {
                val runningForMs = turnStartedAt?.let { (visibleClock.now().wallMs - it).coerceAtLeast(0) }
                DesktopRunStrip(runningForMs, onStop = { run { DesktopBridge.cancel(sessionId) } }, onDetails = { showSettings = true },
                    subagentsOnly = if (state.running) 0 else state.subagentsRunning, onSubagents = { openSubagents() })
            }
            if (!isChild) DesktopModeStrip(
                plan = DesktopSessionControls.planTarget(state.plan),
                goal = state.goal,
                onPlan = { showSettings = true },
                onGoal = { showGoal = true },
                liveJobs = if (server?.supports("jobs") == true) state.jobs.count { it.live } else 0,
                onJobs = { showJobs = true },
            )
            sessionApprovals.firstOrNull()?.let { approval ->
                DesktopApprovalCard(approval) { allow -> answerApproval(approval, allow) }
            }
            if (asks.isNotEmpty()) {
                DesktopAskCard(asks.size, plan = asks.first().isPlanReview) { openAsk = asks.first().key }
            }
            val failed = points.failedPrompt
            val rejected = modelFailure
            if (rejected != null && !state.running) {
                DesktopRejectedModelCard(rejected, onModel = { showSettings = true }, onDismiss = { modelFailure = null })
            } else if (!isChild && failed != null && !state.running && state.echoes.isEmpty() && state.queue.isEmpty() && editing == null) {
                val lastError = (state.items.lastOrNull { it is DesktopItem.TurnEnd } as? DesktopItem.TurnEnd)?.message
                DesktopRetryCard(lastError, busy = retrying, onModel = { showSettings = true }) { retryFailed(failed) }
            }
        }
    }

    // 和手机对话首页一样：消息延伸到顶部控件下面，控件和输入框共用消息区的 COUI 采样源（液态玻璃透出背后的消息），
    // 顶部是同一条渐隐 + 轻微渐进模糊（ChatScrollEdge），不再是一条实底的顶栏。见 DesktopChatFrame。
    // 与手机对话同一套顶部：左边玻璃返回钮，中间玻璃胶囊（上行会话标题、下行「电脑 · 工作区」，
    // 点一下打开会话设置，模型也在那里选），右边玻璃铃铛和子代理。
    val title = state.title?.takeIf { it.isNotBlank() } ?: listTitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.desktop_untitled)
    // 计划模式和完全访问要一眼看得到：跟在副标题后面。
    val permissionValue = state.permission
    val modelLabel = (state.model ?: catalog?.default)?.let { selected ->
        catalog?.groups?.firstOrNull { it.id == selected.provider }?.models
            ?.firstOrNull { it.id == selected.model }?.name ?: selected.model
    }
    val subtitle = listOfNotNull(modelLabel ?: workspaceTitle ?: stringResource(R.string.desktop_title),
        stringResource(R.string.desktop_plan_mode).takeIf { DesktopSessionControls.planTarget(state.plan) },
        permissionValue?.takeIf { DesktopSessionControls.isDangerous(it) }?.let { DesktopSessionControls.permissionName(resources, it) }
    ).joinToString(" · ")
    DesktopChatFrame(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        onTitle = if (!isChild) ({ showSettings = true }) else null,
        // 连着电脑、会话已加载时消息延伸到顶部控件下面；断线横幅、加载中仍从顶栏下方开始。
        underTopBar = connection is DesktopBridgeClient.State.Connected && state.loaded,
        sessionId = sessionId,
        onOpenConversation = onOpenConversation,
        onOpenDesktopSession = onOpenDesktopSession,
        onOpenTasks = onOpenTasks,
        trailing = {
                if (!isChild) {
                    val menuAnchor = io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor()
                    var menu by remember(sessionId) { mutableStateOf(false) }
                    EtaIconButton(
                        modifier = Modifier.etaMenuAnchor(menuAnchor),
                        onClick = { menuAnchor.open { menu = true } }) {
                        Icon(EtaSymbols.MoreHoriz, stringResource(R.string.eta_more))
                    }
                    EtaContextMenu(show = menu, couiAnchor = menuAnchor, onDismiss = { menu = false }) {
                        EtaMenuItem(stringResource(R.string.desktop_session_remind),
                            icon = EtaSymbols.NotificationsActive, selected = linkPrefs.reminds(sessionId), onClick = {
                                menu = false
                                DesktopLinkSettings.setSessionReminders(sessionId, !linkPrefs.reminds(sessionId))
                            })
                        if (state.subagents.isNotEmpty()) EtaMenuItem(
                            stringResource(R.string.desktop_subagents) + " (" + state.subagents.size + ")",
                            icon = EtaSymbols.Hub, onClick = { menu = false; openSubagents() })
                    }
                }
                if (isChild) Box(Modifier.padding(horizontal = 12.dp)) { DesktopRunningDot(state.running || state.subagentsRunning > 0) }
        },
    ) {
            if (connection !is DesktopBridgeClient.State.Connected) {
                val configured = config?.isComplete == true
                // An unpaired or disabled bridge cannot retry. Keep cached messages readable.
                if (!state.loaded && (!configured || !linkPrefs.enabled)) {
                    Column(
                        Modifier.weight(1f)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                            .verticalScroll(rememberScrollState()),
                    ) {
                        ListEmptyState(
                            title = stringResource(if (configured) R.string.desktop_link_disabled else R.string.desktop_not_configured),
                            summary = stringResource(if (configured) R.string.desktop_link_disabled_summary else R.string.desktop_settings_entry_summary),
                            icon = EtaSymbols.Computer,
                            action = {
                                EtaButton(stringResource(R.string.desktop_configure), onClick = onOpenSettings)
                            },
                        )
                    }
                    return@DesktopChatFrame
                }
                if (configured && !linkPrefs.enabled) {
                    EtaButton(stringResource(R.string.desktop_link_disabled), onClick = onOpenSettings)
                } else {
                    DesktopConnectionBanner(connection, configured = configured, onRetry = DesktopBridge::retry)
                }
                if (state.loaded) {
                    Text(
                        text = stringResource(R.string.desktop_offline_hint),
                        style = MiuixTheme.textStyles.footnote2,
                        color = EtaTheme.colors.textTertiary,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }
            if (!state.loaded && state.error == null) {
                // 打开会话时用占位条代替转圈，内容到了直接替换。
                EtaSkeletonChat(Modifier.weight(1f))
                return@DesktopChatFrame
            }
            if (!state.loaded) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    val error = DesktopBridgeException("error", state.error.orEmpty())
                    DesktopErrorLink(error, Modifier.padding(horizontal = 16.dp), showSummary = true)
                }
                return@DesktopChatFrame
            }
            val remoteComposer = remember(sessionId, isChild, browseSupported) {
                RemoteComposer(
                    workingHint = resources.getString(R.string.desktop_working_hint),
                    idleHint = resources.getString(R.string.desktop_idle_hint),
                    onDraftChange = { text -> draftText = text; DesktopBridge.setDraft(sessionId, text) },
                    onBrowseDesktopFiles = if (browseSupported) ({ showDesktopFiles = true }) else null,
                    aboveInput = { aboveInput.value() },
                )
            }
            val subagents = state.subagents
            val childLinks = remember(subagents, onOpenSubagent) {
                ChildSessionLinks(
                    canOpen = { id -> subagents.any { it.id == id && it.openable } },
                    open = { id -> subagents.firstOrNull { it.id == id }?.let(onOpenSubagent) },
                )
            }
            // 看全文、本轮改动、推荐卡：都按这个会话去电脑上取。
            val desktopActions = remember(sessionId) {
                DesktopChatActions(
                    fullToolResult = { seq -> DesktopBridge.toolResultText(sessionId, seq) },
                    changesSummary = { seq -> DesktopBridge.changesSummary(sessionId, seq) },
                    changesDiff = { seq, index -> DesktopBridge.changesDiff(sessionId, seq, index) },
                    actOnCard = { cardId, verb -> DesktopBridge.actOnCard(sessionId, cardId, verb) },
                )
            }
            // 电脑会话的多选是自己的一份，不和首页对话共用（09 第五期 5.1）。
            val desktopSelection = androidx.compose.runtime.remember(sessionId) { MessageSelectionState() }
            CompositionLocalProvider(LocalRemoteComposer provides remoteComposer, LocalRemoteImageLoader provides DesktopBridge::image,
                LocalMessageSelection provides desktopSelection,
                // 分支按钮只出现在桌面也能分支的回复上；历史不能删；「导出」导出这个电脑会话。
                LocalBranchableMessageIds provides (if (canFork) points.branchAt.keys else emptySet()),
                // 子代理结束、定时任务开启的轮次也算一轮：它前面那轮的回答不会被折进过程里，照样能分支。
                LocalTurnBoundaryIds provides points.turnOpeners,
                // 工作流成员：子代理目录里有、能打开的，点一下进它的子会话。
                LocalChildSessionLinks provides childLinks,
                LocalDesktopChatActions provides desktopActions,
                LocalMessageDeleteSupported provides false,
                LocalChatHomeShortcuts provides
                    LocalChatHomeShortcuts.current.copy(onExportConversation = { exportConversation() })) {
            ChatImagePreviewHost {
            AgentChatBody(
                isBranching = branching,
                onBranchMessage = { id -> points.branchAt[id]?.let { seq -> branchFrom(seq) } },
                messages = messages,
                modelPickerState = picker,
                isCompacting = false,
                input = input,
                isStreaming = state.running,
                reasoningEffort = efforts.second,
                availableReasoningEfforts = efforts.first,
                pendingImages = pendingImages,
                pendingFileReferences = pendingFiles,
                queuedMessages = queued,
                inputSyncVersion = inputSync,
                messageEdit = editing,
                onReasoningEffortChange = { effort ->
                    (state.model ?: catalog?.default)?.let { selection ->
                        run { DesktopBridge.selectModel(sessionId, selection.provider, selection.model, effort.wireValue) }
                    }
                },
                onCompactContext = { runSlash("/compact") },
                canCompactContext = !state.running && commands.any { it.name == "compact" },
                onModelSelected = { id ->
                    DesktopChatProjector.parseOptionId(id)?.let { (provider, model) ->
                        run { DesktopBridge.selectModel(sessionId, provider, model, null) }
                    }
                },
                onSubmit = { text -> submit(text) },
                onInterruptAndSubmit = { text -> submit(text, interrupt = true) },
                // 排队条上的操作对刚发出、电脑还没回执的消息同样有效，并且立即在界面上体现。
                onSteerQueuedMessage = { id -> run { DesktopBridge.steer(sessionId, id) } },
                onRecallQueuedMessage = { id, draft ->
                    val recalled = queued.firstOrNull { it.id == id }?.content.orEmpty()
                    scope.launch {
                        try {
                            DesktopBridge.removeQueued(sessionId, id)
                            setInput(listOf(recalled, draft).filter { it.isNotBlank() }.joinToString("\n"))
                        } catch (error: DesktopBridgeException) {
                            showFailure(error)
                        }
                    }
                },
                onRemoveQueuedMessage = { id -> run { DesktopBridge.removeQueued(sessionId, id) } },
                onStop = { run { DesktopBridge.cancel(sessionId) } },
                onAttachImage = { uri ->
                    scope.launch {
                        val pending = withContext(Dispatchers.IO) { loadPendingImage(context, uri) }
                        if (pending != null) pendingImages = pendingImages + pending
                    }
                },
                onRemoveImage = { id -> pendingImages = pendingImages.filterNot { it.id == id } },
                onAttachFiles = { uris ->
                    if (!filesSupported) context.toast(attachmentsUnsupported)
                    else pendingFiles = (pendingFiles + uris.map { uri ->
                        PendingFileReferenceUi("file-${UUID.randomUUID()}", AgentFileReference(displayNameOf(context, uri), uri, AgentFileReferenceKind.File))
                    }).take(8)
                },
                onAttachFolder = { context.toast(attachmentsUnsupported) },
                onAttachFilePath = { context.toast(attachmentsUnsupported) },
                onRemoveFileReference = { id -> pendingFiles = pendingFiles.filterNot { it.id == id } },
                onEditMessage = { id ->
                    val rewind = points.edit[id]
                    if (canFork && rewind != null) {
                        // 和手机对话一样就地编辑；点「编辑重发」时从这条消息之前切出分支，在分支里发改好的内容。
                        editing = MessageEditUiState(
                            targetMessageId = id, previousInput = input, previousImages = emptyList(),
                            previousFileReferences = emptyList(), hasLaterTurns = true,
                        )
                        setInput(rewind.prompt.text)
                    } else {
                        // 插件太旧不能分支：把原文放回输入框，改完作为新消息发送。
                        (messages.firstOrNull { it.id == id } as? UserMessageUi)?.let { setInput(it.content) }
                            ?: (messages.firstOrNull { it.id == id } as? AgentMessageUi)?.let { setInput(it.content) }
                    }
                },
                onCancelMessageEdit = {
                    editing?.let { setInput(it.previousInput) }
                    editing = null
                },
                onDeleteMessage = { context.toast(unsupported) },
                onRegenerateMessage = { id -> if (canFork) reask(points.reask[id]) else context.toast(pluginUpdate) },
                onSelectReplyCandidate = { _, _ -> },
                onSuggestionClick = {},
                onRunTraceClick = {},
                onOpenBrowser = {},
                hasEarlierMessages = state.hasMore,
                historyLoadState = when {
                    state.loadingOlder -> ConversationHistoryLoadState.Loading
                    state.olderFailed -> ConversationHistoryLoadState.Failed
                    else -> ConversationHistoryLoadState.Idle
                },
                // 电脑上的任务一跑就很久：运行中也要能往上翻出更早的记录。
                historyWhileStreaming = true,
                onLoadEarlierMessages = { scope.launch { DesktopBridge.loadOlder(sessionId) } },
                modifier = Modifier.weight(1f),
            )
            }
            }
    }
    DesktopQuestionSheet(
        ask = asks.firstOrNull { it.key == openAsk },
        onDismiss = { openAsk = null },
    )
    // 电脑工作台的两行（插件 1.0.0）：上下文占用和每轮耗时，摘要直接写在行上。
    val deskContext = if (server?.supports("context-breakdown") == true) {
        DesktopDeskText.contextSummary(resources, state.pressure?.pressureTokens ?: state.breakdown?.total, state.pressure?.contextWindow)
            ?: stringResource(R.string.desktop_context_none)
    } else null
    val legacyPlugin = desktopNeedsDeskUpgrade(server?.version) && connection is DesktopBridgeClient.State.Connected
    val upgradeHint = if (legacyPlugin) stringResource(R.string.desktop_failure_plugin) else null
    val deskLedger = if (server?.supports("ledger") == true) {
        state.stats?.let { stats -> (stats.llmMs + stats.toolMs).takeIf { it > 0 } }?.let { resources.getString(R.string.desktop_ledger_total_time, formatDuration(resources, it)) }
            ?: stringResource(R.string.desktop_ledger_summary)
    } else null
    DesktopSessionSheet(
        show = showSettings,
        state = state,
        picker = picker,
        efforts = efforts.first,
        effort = efforts.second,
        allowModelChange = !isChild,
        busy = state.running,
        remindOn = if (isChild) null else linkPrefs.reminds(sessionId),
        onRemind = { on -> DesktopLinkSettings.setSessionReminders(sessionId, on) },
        onDismiss = { showSettings = false },
        onModel = { id ->
            showSettings = false
            DesktopChatProjector.parseOptionId(id)?.let { (provider, model) ->
                run { DesktopBridge.selectModel(sessionId, provider, model, null) }
            }
        },
        onEffort = { effort ->
            (state.model ?: catalog?.default)?.let { selection ->
                run { DesktopBridge.selectModel(sessionId, selection.provider, selection.model, effort.wireValue) }
            }
        },
        onBranch = if (canFork) ({ showSettings = false; branchFrom(null) }) else null,
        onCompact = if (commands.any { it.name == "compact" }) ({ showSettings = false; runSlash("/compact") }) else null,
        onExport = if (!isChild) ({ showSettings = false; exportConversation() }) else null,
        controls = if (isChild) DesktopControlRows(
            context = deskContext,
            onContext = { showSettings = false; deskPart = DesktopDeskPart.Context },
            ledger = deskLedger,
            onLedger = { showSettings = false; deskPart = DesktopDeskPart.Timing },
        ) else DesktopControlRows(
            permission = permissionValue?.takeIf { server?.supports("permissions") == true }
                ?.let { DesktopSessionControls.permissionName(resources, it) },
            permissionDangerous = permissionValue?.let(DesktopSessionControls::isDangerous) == true,
            onPermission = { showSettings = false; showPermission = true },
            planOn = state.plan?.takeIf { server?.supports("plan") == true }?.let { DesktopSessionControls.planTarget(it) },
            planPending = state.plan?.pending == true,
            onPlan = { on -> run { DesktopBridge.setPlan(sessionId, on) } },
            goal = if (server?.supports("goal") == true) {
                state.goal?.takeIf { !it.complete }?.objective ?: stringResource(R.string.desktop_goal_none)
            } else null,
            onGoal = { showSettings = false; showGoal = true },
            jobs = state.jobs.takeIf { it.isNotEmpty() && server?.supports("jobs") == true }
                ?.let { DesktopSessionControls.jobsSummary(resources, it) },
            onJobs = { showSettings = false; showJobs = true },
            team = state.team?.takeIf { server?.supports("team") == true }?.let { DesktopDeskText.teamSummary(resources, it) },
            onTeam = { showSettings = false; deskPart = DesktopDeskPart.Team },
            context = deskContext,
            onContext = { showSettings = false; deskPart = DesktopDeskPart.Context },
            ledger = deskLedger ?: upgradeHint,
            onLedger = { showSettings = false; deskPart = DesktopDeskPart.Timing },
            files = if (server?.supports("browse") == true) stringResource(R.string.desktop_files_summary) else upgradeHint,
            upgradeFiles = legacyPlugin && server?.supports("browse") != true,
            upgradeLedger = legacyPlugin && server?.supports("ledger") != true,
            onFiles = { showSettings = false; showFiles = true },
        ),
    )
    val deskParts = buildList {
        if (!isChild && state.team != null && server?.supports("team") == true) add(DesktopDeskPart.Team)
        if (deskContext != null) add(DesktopDeskPart.Context)
        if (deskLedger != null) add(DesktopDeskPart.Timing)
    }
    DesktopDeskSheet(deskPart, deskParts, state, canToggle = !isChild,
        onSelect = { deskPart = it }, onDismiss = { deskPart = null })
    DesktopFilesSheet(show = showFiles, sessionId = sessionId, onDismiss = { showFiles = false })
    DesktopPermissionDialog(
        show = showPermission,
        current = permissionValue,
        onDismiss = { showPermission = false },
        onPick = { preset ->
            showPermission = false
            run { DesktopBridge.setPermission(sessionId, preset) }
        },
    )
    DesktopGoalDialog(show = showGoal, sessionId = sessionId, goal = state.goal, onDismiss = { showGoal = false })
    DesktopJobsSheet(show = showJobs, sessionId = sessionId, jobs = state.jobs, onDismiss = { showJobs = false })
    DesktopSubagentSheet(
        show = showSubagents,
        children = subagentDirectory,
        onDismiss = { showSubagents = false },
        onOpen = { child ->
            showSubagents = false
            onOpenSubagent(child)
        },
    )
}

/** 一次最多发约 10 MB（base64 后），插件单条消息上限 16 MB。 */
private const val MAX_FILE_BASE64 = 14_000_000

private fun displayNameOf(context: Context, uri: String): String = runCatching {
    context.contentResolver.query(uri.toUri(), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull() ?: uri.substringAfterLast('/').ifBlank { "file" }

private fun readFile(context: Context, reference: AgentFileReference): DesktopFile? = runCatching {
    val bytes = context.contentResolver.openInputStream(reference.absolutePath.toUri())?.use { it.readBytes() } ?: return null
    DesktopFile(reference.displayName, Base64.encodeToString(bytes, Base64.NO_WRAP))
}.getOrNull()

private fun Context.toast(text: String) {
    EtaToastCenter.show(this, text, Toast.LENGTH_SHORT)
}

private fun loadPendingImage(context: Context, uri: String): PendingImageUi? {
    val image = AgentImageCodec.fromReference(context, uri, source = "desktop_attach") ?: return null
    val preview = AgentImageCodec.previewFromReference(context, image) ?: image
    return PendingImageUi(
        id = "img-${UUID.randomUUID()}",
        uri = image.reference,
        dataUrl = preview.reference,
        mimeType = image.mimeType,
    )
}

/** 待发送图片的稳定引用是 data URL；取出 base64 直接交给桌面。 */
private fun encodeImage(context: Context, pending: PendingImageUi): DesktopImage? {
    val reference = pending.uri.takeIf { it.startsWith("data:") }
        ?: AgentImageCodec.fromReference(context, pending.uri, source = "desktop_attach")?.reference
        ?: return null
    val header = reference.substringBefore(",")
    val base64 = reference.substringAfter("base64,", "")
    if (base64.isEmpty()) return null
    val mediaType = header.removePrefix("data:").substringBefore(";").ifBlank { pending.mimeType }
    return DesktopImage(mediaType, base64)
}

/**
 * 电脑会话页的外框，与手机对话首页同一套做法：顶部是浮在消息上的玻璃控件（[GlassPageTopBar]），
 * 下方一条从页面底色到透明的渐隐叠轻微渐进模糊（[ChatScrollEdge]）；消息延伸到控件下面（[underTopBar]），
 * 列表自己留出顶栏高度（LocalTopBarInset）；顶部控件和输入框共用消息区的 COUI 采样源（LocalChatCouiSource）。
 */
@Composable
internal fun DesktopChatFrame(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onTitle: (() -> Unit)?,
    underTopBar: Boolean,
    trailing: @Composable RowScope.() -> Unit,
    sessionId: String? = null,
    onOpenConversation: (String) -> Unit = {},
    onOpenDesktopSession: (String) -> Unit = {},
    onOpenTasks: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val edgeBackdrop = io.github.mangi.eta.ui.components.trackRenderSource("电脑会话顶部渐隐(Miuix)",
        io.github.mangi.eta.ui.components.rememberTopBarBackdrop())
    val pageSource = io.github.mangi.eta.ui.components.trackRenderSource("电脑会话页(COUI)",
        if (LocalBlurEnabled.current && EtaCouiSupport.shaders)
            rememberEtaBackdrop(diagnosticName = "desktop-page") else null)
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = EtaTheme.colors.canvas,
        topBar = {
            ChatScrollEdge(edgeBackdrop) {
                CompositionLocalProvider(LocalEtaCouiBackdrop provides pageSource) {
                    // ChatScrollEdge 把直接子项叠放。整列一起避开挖孔，标题栏只补未消耗的状态栏高度。
                    Column(Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ))) {
                        GlassPageTopBar(
                            title = title, subtitle = subtitle, onBack = onBack, onTitle = onTitle,
                            opaque = true, trailing = trailing,
                        )
                        CappedFontScale {
                            HomeDoneNotice(null, onOpenConversation, onOpenDesktopSession, currentDesktopSessionId = sessionId)
                            HomeTaskCapsule(null, onOpenTasks, onOpenConversation, onOpenDesktopSession, currentDesktopSessionId = sessionId)
                        }
                    }
                }
            }
        },
    ) { padding ->
        val topPadding = padding.calculateTopPadding()
        Column(Modifier.fillMaxSize().then(io.github.mangi.eta.ui.components.captureForTopBarModifier(edgeBackdrop))
            .padding(top = if (underTopBar) 0.dp else topPadding)) {
            CompositionLocalProvider(
                io.github.mangi.eta.ui.components.coui.LocalChatCouiSource provides pageSource,
                io.github.mangi.eta.ui.components.LocalTopBarInset provides
                    if (underTopBar) (topPadding - ChatScrollEdgeTail).coerceAtLeast(0.dp) else 0.dp,
            ) { content() }
        }
    }
}

/** data URL → 发给电脑的图片（重发电脑上已有的图片时用）。 */
private fun desktopImageOf(dataUrl: String): DesktopImage? {
    val header = dataUrl.substringBefore(",")
    val base64 = dataUrl.substringAfter("base64,", "")
    if (!dataUrl.startsWith("data:") || base64.isEmpty()) return null
    return DesktopImage(header.removePrefix("data:").substringBefore(";").ifBlank { "image/png" }, base64)
}
