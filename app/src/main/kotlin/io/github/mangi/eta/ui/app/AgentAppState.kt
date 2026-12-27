package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.app.composer.ReferenceCatalog
import io.github.mangi.eta.ui.app.composer.ReferenceSources
import io.github.mangi.eta.ui.app.composer.ReferenceTokens
import io.github.mangi.eta.ui.app.composer.ReferenceTurn
import io.github.mangi.eta.ui.app.composer.ComposerInlineTokenTracker
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.model.ComposerInlineToken
import io.github.mangi.eta.ui.model.ComposerItemPayload
import io.github.mangi.eta.agent.model.AgentContextSnapshot

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.net.toUri
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.AgentFileReferenceGateway
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.document.DocumentIntake
import io.github.mangi.eta.agent.document.prepareDocumentInput
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.model.AgentFileReferencePolicy
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.ConversationTitleGenerator
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import io.github.mangi.eta.agent.roleplay.CharacterMacros
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.agent.roleplay.RoleplayMessageLink
import io.github.mangi.eta.agent.roleplay.RoleplayMessageState
import io.github.mangi.eta.data.repository.ConversationBranchUnavailable
import io.github.mangi.eta.data.repository.CharacterRepository
import io.github.mangi.eta.data.repository.CommonTaskRepository
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.GuiControlStatus
import io.github.mangi.eta.agent.runtime.AgentConversationIdentity
import io.github.mangi.eta.agent.runtime.AgentConversationIdentity.archiveConversationId
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.AssistantRunRecovery
import io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload
import io.github.mangi.eta.agent.runtime.AgentRunArchiveStore
import io.github.mangi.eta.agent.runtime.AgentRunCheckpointStore
import io.github.mangi.eta.agent.runtime.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.agent.runtime.AgentUiHandoffPayload
import io.github.mangi.eta.agent.scheduler.ScheduledTaskRunContext
import io.github.mangi.eta.data.model.ScheduledTaskSessionMode
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.model.ProjectWorkingDirKind
import io.github.mangi.eta.data.model.toProject
import io.github.mangi.eta.data.model.withProject
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.agent.runtime.SavingsTurn
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ProjectRepository
import io.github.mangi.eta.data.repository.EtaBackupRepository
import io.github.mangi.eta.data.repository.EtaBackupSummary
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.IncomingShareRequest
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.ConversationArchiveChange
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.MessageEditUiState
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import io.github.mangi.eta.data.repository.ConversationSearchRepository
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.contentMatches
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import io.github.mangi.eta.agent.runtime.AgentRuntimeService
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.overlay.localizedText
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class AgentAppState(
    context: Context,
    private val scope: CoroutineScope,
    initialConversations: AgentConversationStore.Snapshot = AgentConversationStore.load(context),
    private val titleGenerator: ConversationTitleGenerator = ConversationTitleGenerator(),
) {
    private val appContext = context.applicationContext
    private val runMessageProjector = AgentRunMessageProjector(reviewLabels = { failures ->
        appContext.getString(io.github.mangi.eta.R.string.completion_review_marker) to
            appContext.resources.getQuantityString(io.github.mangi.eta.R.plurals.completion_review_details, failures, failures)
    })
    internal val hasRunningTaskForCapture: Boolean
        get() = runStore.hasActiveRuns || homeState.isStreaming

    private val runStore = AgentRunStore(scope) { runId, event -> applyRunEvent(runId, event) }
    private val pendingConversationDeletes = mutableSetOf<String>()
    private class DeleteBatch(val ids: MutableSet<String>, val waiting: MutableSet<String>, val onComplete: (Int) -> Unit)
    private val conversationDeleteBatches = mutableListOf<DeleteBatch>()
    private var lastArchiveTimestamp = 0L
    private val persistenceLock = Any()
    private var persistenceJob: Job? = null
    // 导入期间暂停保存：旧状态的增量保存会删除刚导入的会话；导入成功后整体重载，失败时数据库已回滚。
    private var persistencePaused = false
    @Volatile private var selectedDeleteSave: CompletableDeferred<Unit>? = null
    private var selectedDeleteConversation: String? = null
    private val runtimeRecoveryInProgress = AtomicBoolean(false)
    private val runtimeReconcileMutex = Mutex()
    @Volatile
    private var conversationPersistence = AgentConversationPersistence(initialConversations)
    private var currentReasoningCapabilities: ModelReasoningCapabilities? = null
    private var currentDraftReasoningCustomized = false
    private var localPrefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var providers: List<ProviderSetting> = emptyList()
    private var defaultModelId: String? = null
    private var defaultProviderId: String? = null
    private var fileAttachmentOwnerVersion = 0L
    private val conversationLoadMutex = Mutex()
    private val conversationContentPins = mutableMapOf<String, Int>()
    private var conversationSelectionJob: Job? = null
    private var conversationSelectionVersion = 0L
    private var historyPageJob: Job? = null
    private var historyPageVersion = 0L
    private var historyPageReleasesEarlier = false
    private var conversationSearchJob: Job? = null
    private var persistedSearchMatches: Set<String> = emptySet()
    private val pendingAutoTitleFallbacks = mutableMapOf<String, String>()
    private val autoTitleAttemptedIds = mutableSetOf<String>()
    private val autoGeneratedTitleIds = mutableSetOf<String>()
    private val manuallyRenamedConversationIds = mutableSetOf<String>()
    private val titleGenerationJobs = mutableMapOf<String, Job>()

    private var branchingConversationId by mutableStateOf<String?>(null)
    val isBranchingCurrentConversation: Boolean
        get() = branchingConversationId != null && branchingConversationId == selectedConversationId

    var isLoadingConversation by mutableStateOf(false)
        private set
    var conversationLoadFailed by mutableStateOf(false)
        private set
    var historyLoadState by mutableStateOf(ConversationHistoryLoadState.Idle)
        private set
    val isLoadingEarlierMessages: Boolean get() = historyLoadState == ConversationHistoryLoadState.Loading

    private var selectedConversationId: String? = initialConversations.selectedConversationId
    private var conversationsById: Map<String, AgentChatHomeUiState> = initialConversations.conversationsById
    private var conversationTitles: Map<String, String> = initialConversations.titles
    private var conversationUpdatedAt: Map<String, Long> = initialConversations.updatedAt
    private var conversationGroups = initialConversations.groups
    private var lastPinTimestamp = initialConversations.conversationsById.values.mapNotNull { it.pinnedAt }.maxOrNull() ?: 0L

    /** 还没发出第一条消息的新对话要放进的项目（在项目里点「新建对话」时）。 */
    private var draftGroupId by mutableStateOf<String?>(null)

    var homeState by mutableStateOf(
        selectedConversationId?.let(conversationsById::get) ?: emptyChatState(defaultReasoningEffort(null))
    )
        private set

    fun referenceSources(home: Boolean): ReferenceSources = ReferenceSources(
        conversationId = if (home) null else selectedConversationId,
        project = if (home) null else currentConversationProject,
        conversations = conversationPaneState.conversations,
        messages = if (home) emptyList() else homeState.messages.filterIsInstance<UserMessageUi>(),
        attachments = if (home) emptyList() else homeState.pendingFileReferences.map { it.reference },
    )

    // 只在输入框同步提交/撤回时传递，独立任务或粘贴相同文字不会继承上一次选择。
    private var submittedReferences: List<ComposerInlineToken> = emptyList()
    fun withReferences(tokens: List<ComposerInlineToken>, send: () -> Unit) {
        val previous = submittedReferences
        submittedReferences = tokens
        try { send() } finally { submittedReferences = previous }
    }

    var modelPickerState by mutableStateOf(AgentModelPickerUiState())
        private set
    /** 默认模型（新对话、系统助手、定时任务用的那个），和当前对话绑定的模型分开；「我」页显示和切换它。 */
    var defaultModelPickerState by mutableStateOf(AgentModelPickerUiState())
        private set

    var conversationPaneState by mutableStateOf(
        ConversationPaneUiState(
            conversations = emptyList(),
            selectedConversationId = selectedConversationId,
            searchQuery = "",
        )
    )
        private set

    /** 与上游一致：有内容的对话才显示标题（顶栏上行标题、下行模型）。 */
    val currentConversationTitle: String?
        get() {
            val state = homeState
            if (state.roleplay == null && state.messages.isEmpty() && !state.hasEarlierMessages) return null
            val id = conversationPaneState.selectedConversationId ?: return null
            return conversationPaneState.conversations.firstOrNull { it.id == id }?.title?.takeIf(String::isNotBlank)
                ?: conversationTitles[id]?.takeIf(String::isNotBlank)
        }

    private var runtimeTaskStatuses: Map<String, AgentOverlayStatus> = emptyMap()
    private val commonTaskLaunches = CommonTaskLaunchGuard()

    init {
        scope.launch {
            AgentRuntimeService.tasks.map { tasks -> tasks.mapNotNull { task -> task.conversationId?.let { it to task.status } }.toMap() }
                .distinctUntilChanged().collect { statuses ->
                    runtimeTaskStatuses = statuses
                    refreshConversationSummaries()
                }
        }
        refreshConversationSummaries()
        observeRuntimeSelection()
        observeDefaultReasoningPreferences()
        runtimeRecoveryInProgress.set(true)
        scope.launch {
            AssistantRunRecovery.changes.collect {
                while (runtimeRecoveryInProgress.get()) kotlinx.coroutines.delay(50)
                refreshRuntimeResults()
            }
        }
        scope.launch(Dispatchers.IO) {
            try {
                recoverRuntimeRuns()
                importArchivedExternalRuns()
            } finally {
                runtimeRecoveryInProgress.set(false)
            }
        }
    }

    private fun observeRuntimeSelection() {
        scope.launch(Dispatchers.IO) {
            combine(
                RuntimeConfigRepository.selectedProviderIdFlow(),
                RuntimeConfigRepository.selectedModelIdFlow(),
                ProviderRepository.providersFlow(),
            ) { providerId, modelId, providers ->
                Triple(providerId, modelId, providers)
            }
                .distinctUntilChanged()
                .collectLatest { (providerId, modelId, providers) ->
                    withContext(Dispatchers.Main) {
                        this@AgentAppState.providers = providers
                        defaultProviderId = providerId
                        defaultModelId = modelId
                        defaultModelPickerState = AgentModelPickerProjector.project(providers, providerId, modelId)
                        refreshConversationModel()
                    }
                }
        }
    }

    /**
     * 选择器、思考强度与上下文窗口统一投影自当前会话的有效模型：
     * 会话绑定的模型仍可用时用它，否则用默认模型。回落只影响显示与发送，不改写会话绑定，
     * 模型重新启用后会话自动回到原模型；真正发送后才把实际模型写入绑定。
     */
    private fun refreshConversationModel() {
        val bound = providers.enabledModel(homeState.modelId)
        val pickerState = if (bound != null) {
            AgentModelPickerProjector.project(providers, bound.provider.id, bound.model.id)
        } else {
            AgentModelPickerProjector.project(providers, defaultProviderId, defaultModelId)
        }
        val queuedId = selectedConversationId?.let(queuedModels::get)
        modelPickerState = pickerState.copy(
            isChanging = modelPickerState.isChanging,
            queuedModel = queuedId?.let { id -> pickerState.providerGroups.firstNotNullOfOrNull { group -> group.models.firstOrNull { it.id == id } } },
        )
        val effective = bound ?: providers.enabledModel(pickerState.selectedModel?.id)
        currentReasoningCapabilities = effective?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
        if (!homeState.isConversationLoaded) return
        val resolved = if (isUnboundBlankDraft() && !currentDraftReasoningCustomized) {
            val effort = defaultReasoningEffort(currentReasoningCapabilities)
            homeState.copy(
                thinkingEnabled = effort.enablesReasoning,
                reasoningEffort = effort,
                availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
            )
        } else {
            homeState.withCurrentReasoningCapabilities()
        }
        val conversationId = selectedConversationId
        if (conversationId == null) homeState = resolved
        else updateConversation(conversationId, resolved, updateTimestamp = false)
    }

    private fun isUnboundBlankDraft(): Boolean =
        selectedConversationId == null &&
            homeState.messages.isEmpty() &&
            !homeState.hasEarlierMessages

    private fun defaultReasoningEffort(
        capabilities: ModelReasoningCapabilities? = currentReasoningCapabilities,
    ): ReasoningEffort {
        val requested = Prefs.defaultReasoningEffort(Prefs.localAgentPreferences())
        return capabilities?.normalize(requested) ?: requested
    }

    private fun observeDefaultReasoningPreferences() {
        val prefs = Prefs.localAgentPreferences() ?: return
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT) {
                return@OnSharedPreferenceChangeListener
            }
            scope.launch(Dispatchers.Main.immediate) {
                syncUnboundDraftDefaultReasoning()
            }
        }
        localPrefsListener = listener
        prefs.registerOnSharedPreferenceChangeListener(listener)
        scope.coroutineContext[Job]?.invokeOnCompletion {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    private fun syncUnboundDraftDefaultReasoning() {
        if (!homeState.isConversationLoaded || !isUnboundBlankDraft() || currentDraftReasoningCustomized) return
        val effort = defaultReasoningEffort(currentReasoningCapabilities)
        homeState = homeState.copy(
            thinkingEnabled = effort.enablesReasoning,
            reasoningEffort = effort,
            availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
        )
    }

    private fun AgentChatHomeUiState.withCurrentReasoningCapabilities(): AgentChatHomeUiState {
        val normalized = currentReasoningCapabilities?.normalize(reasoningEffort) ?: ReasoningEffort.OFF
        return copy(
            thinkingEnabled = normalized.enablesReasoning,
            reasoningEffort = normalized,
            availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
        )
    }

    private val AgentChatHomeUiState.effectiveModelId: String?
        get() = providers.enabledModel(modelId)?.model?.id
            ?: AgentModelPickerProjector.project(providers, defaultProviderId, defaultModelId).selectedModel?.id

    fun refreshRuntimeResults() {
        if (!runtimeRecoveryInProgress.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                recoverRuntimeRuns()
                importArchivedExternalRuns()
            } finally {
                runtimeRecoveryInProgress.set(false)
            }
        }
    }

    suspend fun exportBackup(output: OutputStream, password: CharArray?): EtaBackupSummary =
        EtaBackupRepository.export(appContext, output, password)

    suspend fun importBackup(input: InputStream, password: CharArray?): EtaBackupSummary =
        withStoredConversations(saveFirst = false) { committed ->
            EtaBackupRepository.import(appContext, input, onCommitted = committed, password = password)
        }

    /** 从 ChatGPT / Claude 的导出文件搬对话进来：只新增，已有的对话不动。[onProgress] 在后台线程调用。 */
    suspend fun importChats(
        preview: io.github.mangi.eta.data.importer.ExternalChatPreview,
        selected: Set<io.github.mangi.eta.data.importer.ExternalChatPreview.Key>,
        onProgress: (Int) -> Unit,
    ): io.github.mangi.eta.data.importer.ExternalChatPreview.Receipt = withStoredConversations(saveFirst = true) { committed ->
        io.github.mangi.eta.data.importer.ExternalChatImporter.importAll(
            io.github.mangi.eta.data.db.EtaDatabase.get(appContext), preview, selected, committed, onProgress,
        )
    }

    /**
     * 暂停保存、直接改库里的对话，改完重新载入列表。整库替换（恢复备份）不用先存内存里的对话；
     * 只新增时先存一遍，免得重新载入丢掉还没落库的内容。
     */
    private suspend fun <T> withStoredConversations(saveFirst: Boolean, work: suspend (committed: () -> Unit) -> T): T {
        val locallyBusy = withContext(Dispatchers.Main.immediate) {
            branchingConversationId != null || runStore.hasActiveRuns || conversationsById.values.any { it.isStreaming }
        }
        if (locallyBusy) {
            throw IllegalStateException(appContext.getString(R.string.ui_misc_backup_stop_active_runs))
        }

        val activeRunQuery = withContext(Dispatchers.IO) {
            AgentRuntimeClient(appContext, AndroidAgentLogger).queryActiveRuns()
        }
        when (val active = activeRunQuery) {
            is AgentRuntimeClient.ActiveRunsQuery.Known -> {
                if (active.runIds.isNotEmpty()) {
                    throw IllegalStateException(appContext.getString(R.string.ui_misc_backup_stop_active_runs))
                }
            }
            AgentRuntimeClient.ActiveRunsQuery.Unavailable -> {
                throw IllegalStateException(appContext.getString(R.string.ui_misc_backup_runtime_unavailable))
            }
        }

        if (saveFirst) check(withContext(Dispatchers.Main.immediate) { persistConversations() }.await()) {
            appContext.getString(R.string.ui_misc_backup_wait_persistence)
        }
        val pendingPersistence = synchronized(persistenceLock) {
            check(!persistencePaused && branchingConversationId == null && selectedDeleteSave == null) {
                appContext.getString(R.string.ui_misc_backup_wait_persistence)
            }
            persistencePaused = true
            persistenceJob
        }
        var imported = false
        var reloaded = false
        try {
            pendingPersistence?.join()
            return conversationLoadMutex.withLock {
                try {
                    val result = work { imported = true }
                    if (imported) reloadConversationsAfterBackup()
                    reloaded = true
                    result
                } catch (failure: Throwable) {
                    if (imported && !reloaded) {
                        try {
                            withContext(NonCancellable) { reloadConversationsAfterBackup() }
                            reloaded = true
                        } catch (reloadFailure: Throwable) {
                            failure.addSuppressed(reloadFailure)
                        }
                    }
                    throw failure
                }
            }
        } finally {
            // 导入已提交但重载失败时内存仍是旧状态，继续暂停，避免覆盖导入结果；重启后按库内数据加载。
            if (!imported || reloaded) {
                synchronized(persistenceLock) { persistencePaused = false }
            }
            // 仅提交前失败才回写旧内存；提交后的清理失败或取消仍以导入数据为准。
            if (!imported) withContext(Dispatchers.Main.immediate + NonCancellable) { persistConversations() }
        }
    }

    private suspend fun reloadConversationsAfterBackup() {
        val snapshot = AgentConversationStore.loadAsync(appContext)
        withContext(Dispatchers.Main.immediate) {
            conversationSelectionVersion += 1
            cancelHistoryPageLoad()
            conversationSelectionJob?.cancel()
            isLoadingConversation = false
            conversationLoadFailed = false
            contentMatchCache.clear()
            conversationSearchJob?.cancel()
            persistedSearchMatches = emptySet()
            titleGenerationJobs.values.forEach(Job::cancel)
            titleGenerationJobs.clear()
            pendingAutoTitleFallbacks.clear()
            autoTitleAttemptedIds.clear()
            autoGeneratedTitleIds.clear()
            manuallyRenamedConversationIds.clear()
            selectedConversationId = snapshot.selectedConversationId
            conversationsById = snapshot.conversationsById
            conversationTitles = snapshot.titles
            conversationUpdatedAt = snapshot.updatedAt
            conversationGroups = snapshot.groups
            draftGroupId = null
            conversationPersistence = AgentConversationPersistence(snapshot)
            fileAttachmentOwnerVersion += 1
            currentDraftReasoningCustomized = false
            homeState = selectedConversationId
                ?.let(conversationsById::get)
                ?: emptyChatState(defaultReasoningEffort(null))
            refreshConversationModel()
            conversationPaneState = conversationPaneState.copy(
                selectedConversationId = selectedConversationId,
                searchQuery = "",
            )
            refreshConversationSummaries()
        }
    }

    /** 用 checkpoint、终态 outbox 与 active session 一次性对账，避免用进程存活推断 run 状态。 */
    private suspend fun recoverRuntimeRuns() = withContext(Dispatchers.IO) {
        runtimeReconcileMutex.withLock { recoverRuntimeRunsLocked() }
    }

    private suspend fun recoverRuntimeRunsLocked() {
        val client = AgentRuntimeClient(appContext, AndroidAgentLogger)
        val rawCheckpoints = AgentRunCheckpointStore.list(appContext)
        val checkpoints = rawCheckpoints.map { it.copy(handoff = AssistantRunRecovery.project(it.handoff)) }
        // These synchronous Binder waits must stop with the UI scope, not outlive it through
        // several binding timeouts. Interrupting a query does not cancel an executing task.
        val initialCompletedQuery = runInterruptible { client.queryCompletedRuns() }
        if (initialCompletedQuery is AgentRuntimeClient.CompletedRunsQuery.Unavailable) {
            AndroidAgentLogger.warnThrottled("agent_ui_drain_results_failed") {
                "Agent UI pending result recovery failed"
            }
        }
        val initialCompletedRuns =
            (initialCompletedQuery as? AgentRuntimeClient.CompletedRunsQuery.Known)
                ?.runs
                .orEmpty()
        val activeRunQuery = runInterruptible { client.queryActiveRuns() }
        val terminalRaceQuery = if (
            activeRunQuery is AgentRuntimeClient.ActiveRunsQuery.Known
        ) {
            runInterruptible { client.queryCompletedRuns() }
        } else {
            initialCompletedQuery
        }
        val terminalRaceCompletedRuns =
            (terminalRaceQuery as? AgentRuntimeClient.CompletedRunsQuery.Known)
                ?.runs
                .orEmpty()
        val rawCompletedRuns = (initialCompletedRuns + terminalRaceCompletedRuns)
            .associateBy { completed ->
                completed.result.runId.ifBlank { completed.handoff.id }
            }
            .values
            .toList()
        val completedRuns = rawCompletedRuns.map { it.copy(handoff = AssistantRunRecovery.project(it.handoff)) }
        val activeStateKnown = activeRunQuery is AgentRuntimeClient.ActiveRunsQuery.Known
        val terminalStateKnown = terminalRaceQuery is AgentRuntimeClient.CompletedRunsQuery.Known
        val activeRunIds = (activeRunQuery as? AgentRuntimeClient.ActiveRunsQuery.Known)?.runIds.orEmpty()
        val locallyObservedRunIds = withContext(Dispatchers.Main) { runStore.observedRunIds }
        val plan = AgentRunRecoveryCoordinator.plan(
            checkpoints = checkpoints,
            completedRuns = completedRuns,
            activeStateKnown = activeStateKnown,
            terminalStateKnown = terminalStateKnown,
            activeRunIds = activeRunIds,
            locallyObservedRunIds = locallyObservedRunIds,
        )
        val knownRunIds = checkpoints.mapTo(mutableSetOf()) { it.runId }.apply {
            addAll(completedRuns.map { it.result.runId.ifBlank { it.handoff.id } })
            addAll(locallyObservedRunIds)
        }
        val preparingRuns = (activeRunQuery as? AgentRuntimeClient.ActiveRunsQuery.Known)?.runs.orEmpty()
            .filter { it.handoffSource == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE && it.runId !in knownRunIds }
        val recoveringConversationIds = buildSet {
            plan.completed.forEach { add(AgentUiHandoffPayload.from(it.result.handoff.payload).conversationId) }
            plan.interrupted.forEach { add(AgentUiHandoffPayload.from(it.handoff.payload).conversationId) }
            plan.reattach.forEach { add(AgentUiHandoffPayload.from(it.handoff.payload).conversationId) }
            preparingRuns.forEach { add(it.conversationId) }
        }
        withLoadedConversations(recoveringConversationIds) {
            // Assistant entries do not have an App conversation yet. Seed the prompt exactly once,
            // then use the same replay/live boundary and durable result ACK as App-originated runs.
            withContext(Dispatchers.Main) {
                val entries = rawCheckpoints.map { it.runId to it.handoff } +
                    rawCompletedRuns.map { it.result.runId.ifBlank { it.handoff.id } to it.handoff }
                entries.distinctBy { it.first }.forEach { (runId, handoff) ->
                    if (handoff.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) {
                        val payload = AgentUiHandoffPayload.from(handoff.payload)
                        val supplement = payload.promptSupplement
                        val existing = conversationsById[payload.conversationId]
                        if (supplement != null && existing != null &&
                            !AgentRuntimeHistoryReducer.wasApplied(existing, runId)) {
                            val id = payload.promptMessageId(runId)
                            if (existing.messages.none { it.id == id }) {
                                updateConversation(payload.conversationId, existing.copy(archivedAt = null, messages = existing.messages +
                                    UserMessageUi(id = id, content = supplement.text)))
                            }
                        }
                    }
                    val external = AssistantRunRecovery.payload(handoff) ?: return@forEach
                    val id = archiveConversationId(handoff.source, external.conversationKey)
                    val existing = conversationsById[id] ?: emptyChatState(defaultReasoningEffort())
                    if (!AgentRuntimeHistoryReducer.wasApplied(existing, runId) &&
                        existing.messages.none { it.id == "user-$runId" }) {
                        updateConversation(id, AssistantConversationSeed.apply(existing, runId, external.userText).copy(archivedAt = null))
                        if (conversationTitles[id].isNullOrBlank()) {
                            conversationTitles = conversationTitles + (id to external.title)
                        }
                    }
                }
                refreshConversationSummaries()
            }

            val orphanRewrites = if (activeStateKnown && terminalStateKnown) withContext(Dispatchers.Main) {
                val observed = checkpoints.mapTo(mutableSetOf()) { it.runId }.apply {
                    addAll(completedRuns.map { it.result.runId })
                    addAll(activeRunIds)
                    addAll(runStore.observedRunIds)
                }
                conversationsById.flatMap { (id, state) ->
                    state.roleplayMessages.pendingRewrites.keys.filterNot { it in observed }.map { id to it }
                }
            } else emptyList()
            if (
                plan.completed.isEmpty() &&
                plan.interrupted.isEmpty() &&
                plan.reattach.isEmpty() && preparingRuns.isEmpty() && orphanRewrites.isEmpty()
            ) {
                return@withLoadedConversations
            }

            val acknowledgeAfterSave = mutableListOf<String>()
            val removeAfterSave = mutableListOf<String>()
            // 31.2：被中断的任务查一下系统记的退出原因（内存不足、后台被关、手动划掉…），写进中断提示。
            val exitReasons = plan.interrupted.associate { checkpoint ->
                checkpoint.runId to runCatching {
                    io.github.mangi.eta.agent.runtime.ProcessExitReasons.forInterruptedRun(appContext, checkpoint.updatedAt)
                }.getOrNull()
            }
            val changed = withContext(Dispatchers.Main) {
                var stateChanged = false
                plan.completed.forEach { recoveryPlan ->
                    val completedRun = recoveryPlan.result
                    val runId = completedRun.result.runId.ifBlank { completedRun.handoff.id }
                    val payload = AgentUiHandoffPayload.from(completedRun.handoff.payload)
                    val conversationId = payload.conversationId
                    val state = conversationsById[conversationId]
                    if (state == null) {
                        // App 请求先保存会话才启动；缺失会话的结果已被用户删除或备份替换，不能重新建会话。
                        acknowledgeAfterSave += runId
                        return@forEach
                    }
                    recoveryPlan.checkpoint?.let { checkpoint ->
                        stateChanged = restoreCheckpointTrace(
                            checkpoint = checkpoint,
                            interrupted = false,
                        ) || stateChanged
                    }
                    val result = completedRun.result
                    val recovery = AgentPendingResultRecovery.apply(
                        state = conversationsById[conversationId] ?: state,
                        runId = runId,
                        result = result,
                        promptSupplement = payload.promptSupplement,
                        supplements = payload.supplements,
                    )
                    if (recovery.alreadyApplied) {
                        acknowledgeAfterSave += runId
                        return@forEach
                    }
                    updateConversation(conversationId, unarchiveOnNewUserMessage(state, recovery.state))
                    acknowledgeAfterSave += runId
                    stateChanged = true
                }

                plan.interrupted.forEach { checkpoint ->
                    removeAfterSave += checkpoint.runId
                    stateChanged = restoreCheckpointTrace(
                        checkpoint = checkpoint,
                        interrupted = true,
                        exitReason = exitReasons[checkpoint.runId],
                    ) || stateChanged
                }
                orphanRewrites.forEach { (conversationId, runId) ->
                    conversationsById[conversationId]?.let { state ->
                        updateConversation(conversationId, RoleplayConversationReducer.applyRewrite(state, runId,
                            AgentRuntimeWire.RunResult(runId, false, "", appContext.getString(R.string.ui_misc_rewrite_interrupted),
                                operation = AgentRuntimeWire.OP_REWRITE_REPLY)))
                        stateChanged = true
                    }
                }
                if (stateChanged) refreshConversationSummaries()
                stateChanged || acknowledgeAfterSave.isNotEmpty() || removeAfterSave.isNotEmpty()
            }

            if (changed) {
                val saved = withContext(Dispatchers.Main) { persistConversations() }.await()
                if (saved) {
                    val acknowledged = acknowledgeAfterSave.filterTo(mutableSetOf(), client::ackResult)
                    removeAfterSave.forEach { runId ->
                        AgentRunCheckpointStore.remove(appContext, runId)
                    }
                    withContext(Dispatchers.Main) {
                        plan.completed.forEach { completed ->
                            val runId = completed.result.result.runId.ifBlank { completed.result.handoff.id }
                            val id = AgentUiHandoffPayload.from(completed.result.handoff.payload).conversationId
                            if (id in pendingConversationDeletes && runStore.activeRunId(id) == null) {
                                if (runId in acknowledged) deleteSettledConversation(id)
                                else abortPendingConversationDelete(id)
                            }
                        }
                        plan.interrupted.forEach { checkpoint ->
                            val id = AgentUiHandoffPayload.from(checkpoint.handoff.payload).conversationId
                            if (id in pendingConversationDeletes && runStore.activeRunId(id) == null) {
                                deleteSettledConversation(id)
                            }
                        }
                    }
                }
            }

            plan.reattach.forEach { checkpoint ->
                withContext(Dispatchers.Main) {
                    startReattachedRun(checkpoint.runId,
                        AgentUiHandoffPayload.from(checkpoint.handoff.payload).conversationId,
                        checkpoint.operation, checkpoint.rewriteTargetMessageId)
                }
            }
            preparingRuns.forEach { run ->
                withContext(Dispatchers.Main) { startReattachedRun(run.runId, run.conversationId, run.operation) }
            }
        }
    }

    /** 把安全事件恢复为 UI 轨迹；半截回复不进入模型 history，设备工具也不会重放。 */
    private fun restoreCheckpointTrace(
        checkpoint: AgentRunCheckpointStore.Checkpoint,
        interrupted: Boolean,
        exitReason: String? = null,
    ): Boolean {
        val runId = checkpoint.runId
        if (runId.isBlank()) return false
        val conversationId = AgentUiHandoffPayload
            .from(checkpoint.handoff.payload)
            .conversationId
        val existing = conversationsById[conversationId] ?: return false
        if (AgentRuntimeHistoryReducer.wasApplied(existing, runId)) return false
        if (checkpoint.operation == AgentRuntimeWire.OP_REWRITE_REPLY) {
            val restored = RoleplayConversationReducer.restorePendingRewrite(existing, runId, checkpoint.rewriteTargetMessageId)
            if (interrupted) updateConversation(conversationId, RoleplayConversationReducer.applyRewrite(
                restored, runId, AgentRuntimeWire.RunResult(runId, false, "", appContext.getString(R.string.ui_misc_rewrite_interrupted),
                    operation = AgentRuntimeWire.OP_REWRITE_REPLY, rewriteTargetMessageId = checkpoint.rewriteTargetMessageId),
            )) else updateConversation(conversationId, restored)
            return interrupted || restored != existing
        }

        if (!runStore.register(runId, conversationId, observed = false)) return false
        updateConversation(conversationId, existing.copy(isStreaming = true, isCompacting = checkpoint.operation == AgentRuntimeWire.OP_COMPACT))
        restoreRunEvents(runId, checkpoint.events, replayEpochMs = checkpoint.updatedAt)
        flushPendingRunDelta(runId)
        val pendingInterruptedUsage = conversationsById[conversationId]?.liveTurnUsage?.usage
        updateRunTrace(runId) { messages ->
            val finalizedThinking = runMessageProjector.finalizeThinking(runId, messages)
            val finalizedText = runMessageProjector.finalizeText(runId, finalizedThinking)
            if (interrupted) {
                val interruptedTools = runMessageProjector.interruptRunningTools(
                    reason = appContext.getString(R.string.system_notice_interrupted),
                    messages = runMessageProjector.finishContextCompaction(
                        runId,
                        finalizedText,
                        appContext.getString(R.string.ui_misc_compaction_interrupted),
                    ),
                )
                AgentRunMessageProjector.appendInterruptedNotice(
                    runId = runId,
                    messages = interruptedTools,
                    pendingUsage = pendingInterruptedUsage,
                    reason = io.github.mangi.eta.agent.runtime.InterruptedStage37.describe(appContext, runId, checkpoint.events, exitReason),
                )
            } else {
                runMessageProjector.finalizeRun(runId, finalizedText)
            }
        }
        if (interrupted && (checkpoint.contextSnapshot != null || checkpoint.transcript.isNotEmpty())) {
            applyConversationHistoryResult(runId, checkpoint.transcript, checkpoint.contextSnapshot, true)
        }
        conversationsById[conversationId]?.let { state ->
            updateConversation(conversationId, RoleplayConversationReducer.linkRun(state, runId))
        }
        setConversationStreaming(runId, false)
        runMessageProjector.clearRun(runId)
        runStore.remove(runId)
        conversationUpdatedAt = conversationUpdatedAt +
            (conversationId to checkpoint.updatedAt)
        return true
    }

    private fun startReattachedRun(
        runId: String,
        conversationId: String,
        operation: String,
        rewriteTargetMessageId: String? = null,
    ) {
        val existing = conversationsById[conversationId] ?: return
        if (AgentRuntimeHistoryReducer.wasApplied(existing, runId) ||
            !runStore.register(runId, conversationId)) return
        val restored = if (operation == AgentRuntimeWire.OP_REWRITE_REPLY) {
            RoleplayConversationReducer.restorePendingRewrite(existing, runId, rewriteTargetMessageId)
        } else existing
        updateConversation(conversationId, restored.copy(isStreaming = true, isCompacting = operation == AgentRuntimeWire.OP_COMPACT))
        refreshConversationSummaries()
        val observationJob = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val client = AgentRuntimeClient(appContext, AndroidAgentLogger)
            val outcome = client.attachRun(
                runId = runId,
                onReplay = { events -> restoreRunEvents(runId, events, replayEpochMs = System.currentTimeMillis()) },
                onEvent = { event -> enqueueRunEvent(runId, event) },
            )
            when (outcome) {
                is AgentRuntimeClient.AttachOutcome.Completed -> {
                    withContext(Dispatchers.Main) {
                        applyRunResult(
                            runId = runId,
                            result = outcome.result,
                            acknowledgeRuntimeResult = true,
                        )
                    }
                    AgentRunArchiveStore.remove(appContext, runId)
                }
                AgentRuntimeClient.AttachOutcome.NotActive -> {
                    withContext(Dispatchers.Main) {
                        setConversationStreaming(runId, false)
                        runStore.remove(runId)
                    }
                    recoverRuntimeRuns()
                    withContext(Dispatchers.Main) {
                        if (runStore.activeRunId(conversationId) == null) abortPendingConversationDelete(conversationId)
                    }
                }
                AgentRuntimeClient.AttachOutcome.Unavailable -> withContext(Dispatchers.Main) {
                    setConversationStreaming(runId, false)
                    runStore.remove(runId)
                    abortPendingConversationDelete(conversationId)
                    refreshConversationSummaries()
                }
            }
        }
        runStore.observe(runId, observationJob)
        observationJob.start()
    }

    private suspend fun importArchivedExternalRuns(
        includeIsolatedScheduledKey: String? = null,
    ) {
        // 先只看头部：独立会话的定时任务不导入，会一直留着，几十条完整记录一起读能把内存用完。
        val pending = withContext(Dispatchers.IO) {
            AgentRunArchiveStore.headers(appContext).mapNotNull { header ->
                val payload = AgentExternalArchivePayload.from(header.handoffPayload) ?: return@mapNotNull null
                val wanted = header.handoffSource != AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE ||
                    ScheduledTaskRunContext.fromAdapterPayload(payload.adapterPayload)?.sessionMode == ScheduledTaskSessionMode.DEDICATED ||
                    (includeIsolatedScheduledKey != null && payload.conversationKey == includeIsolatedScheduledKey)
                if (wanted) header.archiveRunId to archiveConversationId(header.handoffSource, payload.conversationKey) else null
            }
        }
        for ((archiveRunId, conversationId) in pending) {
            // 每条单独读、单独存，上一条的内容这时已经可以回收。
            val saved = withLoadedConversations(setOf(conversationId)) {
                val archivedRun = withContext(Dispatchers.IO) { AgentRunArchiveStore.read(appContext, archiveRunId) }
                    ?: return@withLoadedConversations true
                val importedRunId = withContext(Dispatchers.Main) {
                    importExternalRun(archivedRun).also { refreshConversationSummaries() }
                } ?: return@withLoadedConversations true
                if (!withContext(Dispatchers.Main) { persistConversations() }.await()) return@withLoadedConversations false
                AgentRunArchiveStore.remove(appContext, importedRunId)
                true
            }
            if (!saved) break
        }
    }

    suspend fun openAssistantConversation(conversationKey: String): Boolean =
        openArchivedConversation(AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE, conversationKey)

    /** Notification replies must wait for assistant archives before selecting or focusing a chat. */
    suspend fun openConversationById(conversationId: String): Boolean {
        recoverRuntimeRuns()
        importArchivedExternalRuns()
        return withContext(Dispatchers.Main.immediate) {
            if (conversationsById[conversationId] == null) false
            else { selectConversation(conversationId); true }
        }
    }

    /** 打开外部入口按 [source] 与 [conversationKey] 归档的会话；先导入尚未入库的归档结果。 */
    suspend fun openArchivedConversation(source: String, conversationKey: String): Boolean {
        if (source.isBlank() || conversationKey.isBlank()) return false
        val targetScheduledKey = if (source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE) {
            conversationKey
        } else {
            null
        }
        recoverRuntimeRuns()
        importArchivedExternalRuns(includeIsolatedScheduledKey = targetScheduledKey)
        return withContext(Dispatchers.Main.immediate) {
            val conversationId = archiveConversationId(
                source = source,
                conversationKey = conversationKey,
            )
            if (conversationsById[conversationId] == null) {
                false
            } else {
                selectConversation(conversationId)
                true
            }
        }
    }

    /**
     * 打开定时任务的某次运行：
     * - 若该次 run 正在后台运行，立即在主聊天中挂载实时事件流（回放已有轨迹 + 实时流式更新）；
     * - 若该次 run 已完成，按需导入归档并切到对应会话以供阅读和继续追问。
     */
    suspend fun openScheduledTaskRun(
        runId: String,
        archiveConversationKey: String,
        taskTitle: String,
        taskPrompt: String,
        isRunning: Boolean,
    ): Boolean {
        if (archiveConversationKey.isBlank()) return false
        importArchivedExternalRuns(includeIsolatedScheduledKey = archiveConversationKey)
        val conversationId = archiveConversationId(
            source = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
            conversationKey = archiveConversationKey,
        )
        val shouldAttachLive = isRunning && runId.isNotBlank() && run {
            val active = withContext(Dispatchers.IO) {
                AgentRuntimeClient(appContext, AndroidAgentLogger).queryActiveRuns()
            }
            active is AgentRuntimeClient.ActiveRunsQuery.Known && runId in active.runIds
        }

        if (shouldAttachLive) {
            if (withContext(Dispatchers.Main.immediate) { conversationsById[conversationId] != null }) {
                ensureConversationLoaded(conversationId)
            }
            withContext(Dispatchers.Main.immediate) {
                val now = System.currentTimeMillis()
                val effort = defaultReasoningEffort(null)
                val existing = conversationsById[conversationId] ?: emptyChatState(effort)
                if (conversationTitles[conversationId].isNullOrBlank()) {
                    conversationTitles = conversationTitles + (conversationId to taskTitle.ifBlank {
                        appContext.getString(R.string.ui_misc_scheduled_task_default_title)
                    })
                }
                val alreadyHasRun = AgentRuntimeHistoryReducer.wasApplied(existing, runId) ||
                    runStore.activeRunId(conversationId) == runId ||
                    existing.messages.any { it.id == "assistant-$runId" || it.id.startsWith("assistant-$runId-") }
                if (!alreadyHasRun) {
                    updateConversation(
                        conversationId,
                        existing.copy(
                            input = "",
                            isStreaming = true,
                            messages = existing.messages +
                                UserMessageUi(
                                    id = "user-$runId",
                                    content = taskPrompt,
                                ) +
                                AgentMessageUi(
                                    id = "assistant-$runId",
                                    content = "",
                                    isStreaming = true,
                                    renderMarkdown = false,
                                ),
                        ),
                    )
                    conversationUpdatedAt = conversationUpdatedAt + (conversationId to now)
                    startReattachedRun(
                        runId = runId,
                        conversationId = conversationId,
                        operation = AgentRuntimeWire.OP_CHAT,
                    )
                } else {
                    if (conversationsById[conversationId] == null) {
                        updateConversation(conversationId, existing)
                    }
                    if (runStore.activeRunId(conversationId) != runId &&
                        !AgentRuntimeHistoryReducer.wasApplied(existing, runId)
                    ) {
                        startReattachedRun(
                            runId = runId,
                            conversationId = conversationId,
                            operation = AgentRuntimeWire.OP_CHAT,
                        )
                    }
                }
                refreshConversationSummaries()
                selectConversation(conversationId)
            }
            return true
        }

        // 若刚刚在查询活跃态瞬间结束，再补扫一次归档避免漏掉最后几十毫秒落盘的结果。
        importArchivedExternalRuns(includeIsolatedScheduledKey = archiveConversationKey)
        val exists = withContext(Dispatchers.Main.immediate) { conversationsById[conversationId] != null }
        if (!exists) return false
        ensureConversationLoaded(conversationId)
        withContext(Dispatchers.Main.immediate) {
            selectConversation(conversationId)
        }
        return true
    }

    private fun importExternalRun(archivedRun: AgentRunArchiveStore.ArchivedRun): String? {
        val runId = archivedRun.result.runId.ifBlank { archivedRun.handoff.id }
        if (runId.isBlank()) return null
        val payload = AgentExternalArchivePayload.from(archivedRun.handoff.payload) ?: return null
        val conversationId = archiveConversationId(
            source = archivedRun.handoff.source,
            conversationKey = payload.conversationKey,
        )
        val archivedEffort = payload.reasoningEffort
            ?: payload.thinkingEnabled?.let(ReasoningEffort::fromLegacy)
            ?: defaultReasoningEffort(null)
        val existingState = AssistantConversationSeed.apply(
            conversationsById[conversationId] ?: emptyChatState(archivedEffort.enablesReasoning).copy(reasoningEffort = archivedEffort),
            runId, payload.userText,
        )
        val alreadyImported = AgentRuntimeHistoryReducer.wasApplied(existingState, runId) ||
            existingState.messages.any {
                it is AgentMessageUi &&
                    (it.id == "assistant-$runId" || it.id.startsWith("assistant-$runId-")) &&
                    !it.isStreaming
            }
        if (alreadyImported) return runId

        if (conversationTitles[conversationId].isNullOrBlank()) {
            conversationTitles = conversationTitles + (conversationId to payload.title)
        }
        if (runStore.activeRunId(conversationId) != null ||
            !runStore.register(runId, conversationId, observed = false)) return null
        updateConversation(
            conversationId,
            existingState.copy(
                archivedAt = null,
                input = "",
                isStreaming = true,
                thinkingEnabled = archivedEffort.enablesReasoning,
                reasoningEffort = archivedEffort,
                pendingImages = emptyList(),
                messages = existingState.messages.filterNot { it.id == "user-$runId" || it.id == "assistant-$runId" } +
                    UserMessageUi(
                        id = "user-$runId",
                        content = payload.userText,
                        images = archivedRun.userImagePreviews,
                    ) +
                    AgentMessageUi(
                        id = "assistant-$runId",
                        content = "",
                        isStreaming = true,
                        renderMarkdown = false,
                    ),
            )
        )
        archivedRun.events.forEach { event -> applyRunEvent(runId, event) }
        applyRunResult(runId, archivedRun.result)
        conversationUpdatedAt = conversationUpdatedAt + (conversationId to archivedRun.createdAt)
        return runId
    }

    fun updateThinkingEnabled(enabled: Boolean) {
        updateReasoningEffort(ReasoningEffort.fromLegacy(enabled))
    }

    fun updateReasoningEffort(effort: ReasoningEffort) {
        if (!homeState.isConversationLoaded) return
        val normalized = currentReasoningCapabilities?.normalize(effort) ?: ReasoningEffort.OFF
        if (isUnboundBlankDraft()) {
            currentDraftReasoningCustomized = true
        }
        updateCurrentConversation(
            homeState.copy(
                thinkingEnabled = normalized.enablesReasoning,
                reasoningEffort = normalized,
            )
        )
        if (selectedConversationId != null) persistConversations()
    }

    /** 回复进行中选的模型，按会话记着，这一轮结束后再换（不打断正在跑的这一轮）。 */
    private var queuedModels: Map<String, String> = emptyMap()

    /** 回复进行中选的模型预设带的思考强度，和 [queuedModels] 一起在这一轮结束后生效（09 第三期 3.1）。 */
    private var queuedEfforts: Map<String, ReasoningEffort> = emptyMap()

    /**
     * 应用模型预设：先换模型再设思考强度——强度要按新模型的能力规整，顺序不能反。
     * 回复进行中且模型要变时，两样都排到这一轮结束后。
     */
    fun applyPreset(preset: io.github.mangi.eta.data.model.ModelPreset) {
        val conversationId = selectedConversationId
        val modelChanges = modelPickerState.selectedModel?.id != preset.modelId
        if (homeState.isConversationLoaded && homeState.isStreaming && conversationId != null && modelChanges) {
            selectModel(preset.modelId)
            if (conversationId in queuedModels) queuedEfforts = queuedEfforts + (conversationId to preset.effort)
            return
        }
        selectModel(preset.modelId)
        updateReasoningEffort(preset.effort)
    }

    /**
     * 聊天内切换同时改当前会话绑定与默认模型；默认模型供新会话和系统助手入口使用。
     * 回复进行中选的模型先记下来，这一轮回复完再换。
     */
    /** 只换默认模型，不改当前对话绑定的模型（「我」页的默认模型卡片）。 */
    fun selectDefaultModel(modelId: String) {
        if (defaultModelPickerState.selectedModel?.id == modelId) return
        scope.launch(Dispatchers.IO) {
            try {
                RuntimeConfigRepository.setSelectedModelId(modelId)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext,
                        appContext.getString(R.string.state_ui_model_switching_failed_please_try_again_later_4af439), Toast.LENGTH_SHORT)
                }
            }
        }
    }

    fun selectModel(modelId: String) {
        val conversationId = selectedConversationId
        if (homeState.isConversationLoaded && homeState.isStreaming && conversationId != null && !modelPickerState.isChanging) {
            // 手动选模型会替换掉排着的预设，预设带的思考强度一起作废（applyPreset 在这之后再记）。
            queuedEfforts = queuedEfforts - conversationId
            if (modelPickerState.selectedModel?.id == modelId) {
                queuedModels = queuedModels - conversationId
            } else {
                queuedModels = queuedModels + (conversationId to modelId)
                val name = modelPickerState.providerGroups.firstNotNullOfOrNull { group -> group.models.firstOrNull { it.id == modelId } }?.displayName ?: modelId
                io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext,
                    appContext.getString(R.string.eta_model_queued_next_turn, name), Toast.LENGTH_SHORT)
            }
            refreshConversationModel()
            return
        }
        if (
            !homeState.isConversationLoaded ||
            homeState.isStreaming ||
            modelPickerState.isChanging ||
            modelPickerState.selectedModel?.id == modelId
        ) {
            return
        }
        updateCurrentConversation(homeState.copy(modelId = modelId))
        refreshConversationModel()
        if (selectedConversationId != null) persistConversations()
        modelPickerState = modelPickerState.copy(isChanging = true)
        scope.launch(Dispatchers.IO) {
            try {
                RuntimeConfigRepository.setSelectedModelId(modelId)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, appContext.getString(R.string.state_ui_model_switching_failed_please_try_again_later_4af439), Toast.LENGTH_SHORT)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    modelPickerState = modelPickerState.copy(isChanging = false)
                }
            }
        }
    }

    private fun matchingNoticeCodes(query: String) = SystemNoticeCode.entries.filter { noticeText(it).contains(query, ignoreCase = true) }

    suspend fun searchConversationTitles(query: String) =
        ConversationSearchRepository.titles(appContext, query, matchingNoticeCodes(query).map { it.wireValue })

    fun updateSearchQuery(query: String) {
        conversationPaneState = conversationPaneState.copy(searchQuery = query)
        conversationSearchJob?.cancel()
        persistedSearchMatches = emptySet()
        contentMatchCache.clear()
        refreshConversationSummaries()
        if (query.isBlank()) return
        conversationSearchJob = scope.launch {
            delay(200)
            try {
                persistedSearchMatches = AgentConversationStore.searchConversationIds(
                    appContext, query.trim(),
                    matchingNoticeCodes(query.trim()),
                )
                refreshConversationSummaries()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Agent conversation search failed: type=${failure.safeLogType()}")
            }
        }
    }

    fun selectConversation(conversationId: String) = selectConversationInternal(conversationId, persistSelection = true)

    private fun selectConversationInternal(conversationId: String, persistSelection: Boolean) {
        if (homeState.messageEdit != null) cancelMessageEdit()
        val state = conversationsById[conversationId] ?: return
        draftGroupId = null
        val selectionVersion = ++conversationSelectionVersion
        cancelHistoryPageLoad()
        conversationSelectionJob?.cancel()
        fileAttachmentOwnerVersion += 1
        currentDraftReasoningCustomized = false
        selectedConversationId = conversationId
        homeState = state
        conversationLoadFailed = false
        isLoadingConversation = !state.isConversationLoaded
        conversationPaneState = conversationPaneState.copy(selectedConversationId = conversationId)
        conversationSelectionJob = scope.launch {
            try {
                if (!ensureConversationLoaded(conversationId)) {
                    if (conversationSelectionVersion == selectionVersion) conversationLoadFailed = true
                    return@launch
                }
                if (conversationSelectionVersion != selectionVersion) return@launch
                refreshConversationModel()
                if (homeState.roleplayMessages.pendingRewrites.isNotEmpty()) refreshRuntimeResults()
                if (homeState.modelId != null && providers.enabledModel(homeState.modelId) == null) {
                    modelPickerState.selectedModel?.let { fallback ->
                        io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, appContext.getString(
                            R.string.conversation_model_unavailable, fallback.displayName,
                        ), Toast.LENGTH_SHORT)
                    }
                }
                if (persistSelection) persistConversations()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Agent conversation load failed: type=${failure.safeLogType()}")
                if (conversationSelectionVersion == selectionVersion) conversationLoadFailed = true
            } finally {
                if (conversationSelectionVersion == selectionVersion) isLoadingConversation = false
            }
        }
    }

    fun retryConversationLoad() {
        selectedConversationId?.let(::selectConversation)
    }

    private suspend fun ensureConversationLoaded(conversationId: String): Boolean =
        withContext(Dispatchers.Main.immediate) {
            conversationLoadMutex.withLock {
                val state = conversationsById[conversationId] ?: return@withLock false
                if (state.isConversationLoaded) return@withLock true
                synchronized(persistenceLock) { persistenceJob }?.join()
                val loaded = AgentConversationStore.loadConversation(appContext, conversationId)
                    ?: return@withLock false
                val current = conversationsById[conversationId] ?: return@withLock false
                val restored = loaded.copy(
                    archivedAt = current.archivedAt, pinnedAt = current.pinnedAt, groupId = current.groupId,
                    input = current.input,
                    pendingImages = current.pendingImages,
                    pendingFileReferences = current.pendingFileReferences,
                )
                conversationPersistence.adoptConversation(
                    conversationId, restored, conversationTitles[conversationId].orEmpty(),
                    conversationUpdatedAt[conversationId] ?: 0L,
                )
                val latest = conversationsById[conversationId] ?: return@withLock false
                updateConversation(conversationId, restored.copy(
                    archivedAt = latest.archivedAt, pinnedAt = latest.pinnedAt, groupId = latest.groupId,
                    input = latest.input,
                    pendingImages = latest.pendingImages,
                    pendingFileReferences = latest.pendingFileReferences,
                ), updateTimestamp = false)
                refreshConversationSummaries()
                true
            }
        }

    private suspend fun <T> withLoadedConversations(ids: Set<String>, block: suspend () -> T): T {
        withContext(Dispatchers.Main.immediate) {
            ids.forEach { conversationContentPins[it] = (conversationContentPins[it] ?: 0) + 1 }
        }
        try {
            ids.forEach { id ->
                // Keep the missing-conversation check in the same main-thread turn.
                // Another archive importer may otherwise create a fully loaded chat
                // between the failed lookup and the check, making it look unavailable.
                val available = withContext(Dispatchers.Main.immediate) {
                    ensureConversationLoaded(id) || id !in conversationsById
                }
                check(available) {
                    "Conversation content unavailable"
                }
            }
            return block()
        } finally {
            withContext(Dispatchers.Main.immediate + NonCancellable) {
                ids.forEach { id ->
                    val count = (conversationContentPins[id] ?: 1) - 1
                    if (count == 0) conversationContentPins.remove(id) else conversationContentPins[id] = count
                }
                if (ids.isNotEmpty()) persistConversations()
            }
        }
    }

    fun loadEarlierMessages() {
        val conversationId = selectedConversationId ?: return
        if (conversationId == selectedDeleteConversation || historyPageJob?.isActive == true || !homeState.isConversationLoaded ||
            !homeState.hasEarlierMessages || homeState.messageEdit != null) return
        val snapshotStartIndex = homeState.messageStartIndex
        val hasRoleplay = homeState.roleplay != null
        val pageVersion = ++historyPageVersion
        historyPageReleasesEarlier = false
        historyLoadState = ConversationHistoryLoadState.Loading
        historyPageJob = scope.launch {
            try {
                conversationLoadMutex.withLock {
                    if (historyPageVersion != pageVersion || selectedConversationId != conversationId) return@withLock
                    // 角色扮演会话可能存在窗口外修订待写入，先等待已入队保存落盘后再读前缀。
                    if (hasRoleplay) awaitPendingPersistence()
                    if (historyPageVersion != pageVersion || selectedConversationId != conversationId) return@withLock
                    val page = AgentConversationStore.loadEarlierMessages(appContext, conversationId, snapshotStartIndex)
                    if (historyPageVersion != pageVersion || selectedConversationId != conversationId) return@withLock
                    val current = conversationsById[conversationId] ?: return@withLock
                    if (!current.canPrependMessageWindowAt(snapshotStartIndex)) return@withLock
                    val originalContents = if (current.roleplay != null) {
                        val preview = RoleplayConversationReducer.decorate(current.copy(
                            messages = page.messages + current.messages,
                            messageStartIndex = page.startIndex,
                            hasEarlierMessages = page.hasEarlierMessages,
                            earlierStatsPrefix = page.earlierStatsPrefix,
                        ))
                        AgentConversationStore.loadRoleplayMessageContents(
                            appContext, conversationId, RoleplayConversationReducer.requiredOriginalContentIds(preview),
                        )
                    } else {
                        emptyMap()
                    }
                    // 取消发生在最后一个挂起点之后时，不再提交已作废的旧窗口，避免回滚刚发起的下一次翻页。
                    if (historyPageVersion != pageVersion || selectedConversationId != conversationId) return@withLock
                    val latest = conversationsById[conversationId] ?: return@withLock
                    if (!latest.canPrependMessageWindowAt(snapshotStartIndex)) return@withLock
                    // 读取不可变前缀期间尾部可能继续收到流式事件，必须以 latest 为基座前插，绝不覆盖流式尾部。
                    val prepended = latest.copy(
                        messages = page.messages + latest.messages,
                        messageStartIndex = page.startIndex,
                        hasEarlierMessages = page.hasEarlierMessages,
                        earlierStatsPrefix = page.earlierStatsPrefix,
                    )
                    val merged = if (prepended.roleplay != null) {
                        RoleplayConversationReducer.decorate(prepended).copy(roleplayOriginalContents = originalContents)
                    } else {
                        prepended
                    }
                    updateConversation(conversationId, merged, updateTimestamp = false)
                    enqueuePersistenceBaselinePrepend(
                        conversationId = conversationId,
                        earlierMessages = page.messages,
                        expectedPreviousStartIndex = snapshotStartIndex,
                        newStartIndex = page.startIndex,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Agent message page load failed: type=${failure.safeLogType()}")
                if (historyPageVersion == pageVersion) {
                    historyLoadState = ConversationHistoryLoadState.Failed
                }
            } finally {
                if (historyPageVersion == pageVersion) {
                    historyPageReleasesEarlier = false
                    if (historyLoadState == ConversationHistoryLoadState.Loading) {
                        historyLoadState = ConversationHistoryLoadState.Idle
                    }
                }
            }
        }
    }

    fun updateHistoryViewport(atLatest: Boolean) {
        if (!atLatest) {
            if (historyPageReleasesEarlier) cancelHistoryPageLoad()
        } else if (AgentConversationStore.shouldReleaseEarlierMessages(homeState.messages.size)) {
            releaseEarlierMessages()
        }
    }

    private fun releaseEarlierMessages() {
        val conversationId = selectedConversationId ?: return
        if (conversationId == selectedDeleteConversation || historyPageJob?.isActive == true || !homeState.isConversationLoaded ||
            homeState.isStreaming || homeState.messageEdit != null) return
        val pageVersion = ++historyPageVersion
        historyPageReleasesEarlier = true
        historyLoadState = ConversationHistoryLoadState.Loading
        historyPageJob = scope.launch {
            try {
                conversationLoadMutex.withLock {
                    if (historyPageVersion != pageVersion) return@withLock
                    // 释放旧页前先提交当前窗口，避免覆盖编辑结果或丢弃未保存的记录。
                    val state = conversationsById[conversationId] ?: return@withLock
                    val title = conversationTitles[conversationId].orEmpty()
                    val updatedAt = conversationUpdatedAt[conversationId] ?: 0L
                    check(persistConversations().await()) { "Conversation persistence failed" }
                    if (historyPageVersion != pageVersion) return@withLock
                    val page = AgentConversationStore.loadRecentMessages(appContext, conversationId)
                    if (historyPageVersion != pageVersion) return@withLock
                    val current = conversationsById[conversationId] ?: return@withLock
                    if (!current.canReplaceMessageWindowOf(state)) return@withLock
                    var window = RoleplayConversationReducer.decorate(state.copy(
                        messages = page.messages,
                        messageStartIndex = page.startIndex,
                        hasEarlierMessages = page.hasEarlierMessages,
                        earlierStatsPrefix = page.earlierStatsPrefix,
                    ))
                    window = window.copy(roleplayOriginalContents = AgentConversationStore.loadRoleplayMessageContents(
                        appContext, conversationId, RoleplayConversationReducer.requiredOriginalContentIds(window),
                    ))
                    // 取消发生在最后一个挂起点之后时，不再提交已作废的旧窗口，避免回滚刚发起的下一次翻页。
                    if (historyPageVersion != pageVersion) return@withLock
                    conversationPersistence.adoptConversation(
                        conversationId, window, title, updatedAt,
                    )
                    val latest = conversationsById[conversationId] ?: return@withLock
                    if (historyPageVersion != pageVersion || !latest.canReplaceMessageWindowOf(state)) return@withLock
                    updateConversation(conversationId, latest.copy(
                        messages = window.messages,
                        messageStartIndex = window.messageStartIndex,
                        hasEarlierMessages = window.hasEarlierMessages,
                        earlierStatsPrefix = window.earlierStatsPrefix,
                        roleplayOriginalContents = window.roleplayOriginalContents,
                    ), updateTimestamp = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Agent message page release failed: type=${failure.safeLogType()}")
            } finally {
                if (historyPageVersion == pageVersion) {
                    historyPageReleasesEarlier = false
                    if (historyLoadState == ConversationHistoryLoadState.Loading) {
                        historyLoadState = ConversationHistoryLoadState.Idle
                    }
                }
            }
        }
    }

    private fun cancelHistoryPageLoad() {
        historyPageVersion += 1
        historyPageReleasesEarlier = false
        historyPageJob?.cancel()
        historyPageJob = null
        historyLoadState = ConversationHistoryLoadState.Idle
    }

    private suspend fun releaseInactiveConversations(saved: Map<String, AgentChatHomeUiState>) {
        conversationLoadMutex.withLock {
            for ((id, state) in saved) {
                // 较旧的排队保存可能在卸载后重新持有该会话基线，必须再次释放。
                if (conversationsById[id]?.isConversationLoaded != true) {
                    conversationPersistence.forgetConversation(id)
                    continue
                }
                if (!state.isConversationLoaded || id == selectedConversationId || id == selectedDeleteConversation || id in conversationContentPins ||
                    state.isStreaming || runStore.activeRunId(id) != null ||
                    state.messageEdit != null || conversationsById[id] !== state) continue
                conversationPersistence.forgetConversation(id)
                if (id == selectedConversationId || id == selectedDeleteConversation || id in conversationContentPins ||
                    runStore.activeRunId(id) != null || conversationsById[id] !== state) continue
                conversationsById = conversationsById + (id to AgentConversationStore.unloadConversation(state))
                contentMatchCache.remove(id)
            }
        }
    }

    fun createConversation(initialInput: String = "", projectId: String? = null) {
        conversationSelectionVersion += 1
        cancelHistoryPageLoad()
        conversationSelectionJob?.cancel()
        isLoadingConversation = false
        conversationLoadFailed = false
        if (homeState.messageEdit != null) cancelMessageEdit()
        fileAttachmentOwnerVersion += 1
        currentDraftReasoningCustomized = false
        selectedConversationId = null
        homeState = emptyChatState(defaultReasoningEffort()).copy(input = initialInput)
        draftGroupId = projectId?.takeIf { id -> conversationGroups.any { it.id == id } }
        refreshConversationModel()
        conversationPaneState = conversationPaneState.copy(
            selectedConversationId = null,
            searchQuery = "",
        )
        refreshConversationSummaries()
        persistConversations()
    }

    /** A saved task is submitted exactly like a new ordinary chat, without the previous draft/history. */
    fun startCommonTask(taskId: String, instruction: String, requestId: String,
        elapsedMs: Long = SystemClock.elapsedRealtime()): Boolean {
        val prompt = instruction.trim()
        if (taskId.isBlank() || requestId.isBlank() || prompt.isEmpty() ||
            prompt.length > CommonTaskRepository.MAX_INSTRUCTION_LENGTH) return false
        if (!commonTaskLaunches.claim(requestId, taskId, elapsedMs)) return false
        val selectedModel = modelPickerState.selectedModel?.id
        createConversation()
        if (selectedModel != null) {
            homeState = homeState.copy(modelId = selectedModel)
            refreshConversationModel()
        }
        sendCurrentMessage(prompt)
        return true
    }

    /**
     * 新建或修改项目（28.13，分组即项目）。名称规则和分组一样；工作目录不合法时返回提示文案，成功返回 null。
     * 只改内存里的分组列表，和分组的其他改动一起保存，不另外写库。
     */
    fun saveProject(
        project: Project,
        isNew: Boolean,
        createDir: Boolean = false,
        moveConversationIds: Set<String> = emptySet(),
        openAfterCreate: Boolean = false,
    ): String? {
        groupNameError(project.name, project.id.takeUnless { isNew })?.let { return it }
        if (!isNew && conversationGroups.none { it.id == project.id }) return null
        val normalized = try {
            ProjectRepository.normalized(project)
        } catch (invalid: IllegalArgumentException) {
            return appContext.getString(
                when (invalid.message) {
                    "invalid_android_path" -> R.string.project_error_android_path
                    "invalid_linux_path" -> R.string.project_error_linux_path
                    else -> R.string.project_error_workspace_path
                },
            )
        }
        val now = System.currentTimeMillis()
        val id = if (isNew) java.util.UUID.randomUUID().toString() else normalized.id
        conversationGroups = if (isNew) {
            val row = io.github.mangi.eta.data.db.ConversationGroupEntity(
                id, normalized.name, (conversationGroups.maxOfOrNull { it.sortOrder } ?: -1) + 1, createdAt = now,
            )
            conversationGroups + row.withProject(normalized, now)
        } else {
            conversationGroups.map { if (it.id == id) it.withProject(normalized, now) else it }
        }
        if (createDir && normalized.workingDirKind != ProjectWorkingDirKind.ANDROID && normalized.hasWorkingDirectory) {
            scope.launch {
                try {
                    ProjectRepository.prepareWorkingDirectory(appContext, normalized)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    AndroidAgentLogger.warn("Create project folder failed: type=${failure.safeLogType()}")
                }
            }
        }
        if (moveConversationIds.isNotEmpty()) moveConversationsToGroup(moveConversationIds, id) else persistConversationOrganization()
        if (isNew && openAfterCreate) createConversation(projectId = id)
        return null
    }

    /**
     * 当前对话（或在项目里新开、还没发消息的草稿）所在的项目。给空白页和输入框提示用；
     * 不在任何分组里时为 null。
     */
    val currentConversationProject: Project?
        get() = (homeState.groupId ?: draftGroupId)?.let(::project)

    /** 项目（分组）读成 [Project]，给编辑面板用。 */
    fun project(id: String): Project? = conversationGroups.firstOrNull { it.id == id }?.toProject()

    fun branchConversation(conversationId: String, messageId: String, draftText: String = homeState.input) {
        if (selectedConversationId != conversationId || branchingConversationId != null || selectedDeleteSave != null || persistencePaused ||
            !homeState.isConversationLoaded || homeState.isStreaming || homeState.isCompacting ||
            homeState.messageEdit != null || homeState.roleplayMessages.pendingRewrites.isNotEmpty() ||
            runStore.activeRunId(conversationId) != null || conversationId in pendingConversationDeletes) return
        val selectionVersion = conversationSelectionVersion
        val branchId = newConversationId()
        val baseTitle = appContext.getString(R.string.conversation_branch_title,
            conversationTitles[conversationId].orEmpty().ifBlank { appContext.getString(R.string.conversation_unnamed) })
        val taken = conversationTitles.values.toSet()
        var title = baseTitle
        var number = 2
        while (title in taken) title = "$baseTitle ${number++}"
        branchingConversationId = conversationId
        updateCurrentConversation(homeState.copy(input = draftText), updateTimestamp = false)
        val sourceSaved = persistConversations()
        scope.launch {
            try {
                check(sourceSaved.await()) { "conversation_branch_source_save_failed" }
                // 事务提交后必须完成保存基线和 Main 状态的登记；页面销毁不能留下会被旧快照删除的分支。
                withContext(NonCancellable) {
                    val now = System.currentTimeMillis()
                    val created = synchronized(persistenceLock) {
                        check(!persistencePaused) { "conversation_branch_persistence_paused" }
                        val previous = persistenceJob
                        val persistence = conversationPersistence
                        async(Dispatchers.IO) {
                            previous?.join()
                            persistence.branch(
                                appContext,
                                conversationId,
                                messageId,
                                branchId,
                                title,
                                now,
                            )
                        }.also { persistenceJob = it }
                    }.await()
                    withContext(Dispatchers.Main.immediate) {
                        conversationTitles = conversationTitles + (branchId to title)
                        conversationUpdatedAt = conversationUpdatedAt + (branchId to now)
                        updateConversation(branchId, created, updateTimestamp = false)
                        refreshConversationSummaries()
                        if (selectedConversationId == conversationId && conversationSelectionVersion == selectionVersion && !homeState.isStreaming) {
                            selectConversation(branchId)
                        }
                        persistConversations()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ConversationBranchUnavailable) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.conversation_branch_unavailable, Toast.LENGTH_LONG)
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Conversation branch failed: type=${failure.safeLogType()}")
                io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.conversation_branch_failed, Toast.LENGTH_LONG)
            } finally {
                branchingConversationId = null
            }
        }
    }

    fun startCharacterConversation(binding: RoleplayBinding, greeting: String) {
        createConversation()
        val id = newConversationId()
        val greetingId = "greeting-$id"
        val text = CharacterMacros.expand(
            text = greeting, card = CharacterCardCodec.decodeJson(binding.cardSnapshotJson),
            userName = binding.userName, userDescription = binding.userDescription,
        )
        val transcript = if (text.isBlank()) emptyList() else listOf(
            AgentModelClient.ConversationMessage(role = "assistant", content = text, messageId = greetingId),
        )
        currentDraftReasoningCustomized = false
        selectedConversationId = id
        homeState = emptyChatState(defaultReasoningEffort()).withCurrentReasoningCapabilities().copy(
            roleplay = binding,
            history = transcript,
            journal = transcript,
            messages = if (text.isBlank()) emptyList() else listOf(AgentMessageUi(greetingId, text, characterEditable = true)),
            roleplayMessages = RoleplayMessageState(links = if (text.isBlank()) emptyMap() else mapOf(
                greetingId to RoleplayMessageLink(greetingId),
            )),
        )
        conversationTitles = conversationTitles + (id to binding.characterName)
        updateConversation(id, homeState)
        conversationPaneState = conversationPaneState.copy(selectedConversationId = id, searchQuery = "")
        refreshConversationSummaries()
        persistConversations()
    }

    fun selectReplyCandidate(messageId: String, index: Int) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val updated = RoleplayConversationReducer.select(homeState, messageId, index) ?: return
        updateCurrentConversation(updated)
        refreshConversationSummaries()
        persistConversations()
    }

    val recentlyDeleted by lazy { io.github.mangi.eta.data.db.EtaDatabase.get(appContext).conversationDao().recentlyDeleted() }

    fun restoreConversations(ids: Set<String>) {
        scope.launch(Dispatchers.Main.immediate) {
            if (persistencePaused) return@launch
            persistenceJob?.join()
            val trash = AgentConversationStore.trashed(appContext)
            if (persistencePaused) return@launch
            val targets = ids.intersect(trash.conversationsById.keys) - conversationsById.keys
            if (targets.isEmpty()) return@launch
            conversationsById = conversationsById + trash.conversationsById.filterKeys { it in targets }
            conversationTitles = conversationTitles + trash.titles.filterKeys { it in targets }
            conversationUpdatedAt = conversationUpdatedAt + trash.updatedAt.filterKeys { it in targets }
            refreshConversationSummaries()
            if (!persistConversations().await())
                io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.conversation_delete_save_failed)
        }
    }

    /** 「最近删除」里彻底删除；已经恢复回列表的不删。 */
    fun deleteConversationsForever(ids: Set<String>) {
        scope.launch(Dispatchers.Main.immediate) {
            val targets = ids - conversationsById.keys
            if (targets.isEmpty()) return@launch
            try {
                AgentConversationStore.deleteForever(appContext, targets)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.conversation_delete_save_failed)
            }
        }
    }

    fun deleteConversation(conversationId: String) = deleteConversations(setOf(conversationId))

    /** Register the whole batch before stopping any run: settlement can call back immediately. */
    fun deleteConversations(ids: Set<String>, onComplete: (Int) -> Unit = {}) {
        val targets = ids.filterTo(linkedSetOf()) { it in conversationsById && it !in pendingConversationDeletes }
        if (targets.isEmpty()) { onComplete(0); return }
        val runs = targets.mapNotNull { id -> runStore.activeRunId(id)?.let { id to it } }.toMap()
        conversationDeleteBatches += DeleteBatch(targets, runs.keys.toMutableSet(), onComplete)
        pendingConversationDeletes += targets
        runs.values.forEach(::stopRun)
        drainConversationDeletes()
    }

    private fun deleteSettledConversation(conversationId: String) {
        conversationDeleteBatches.forEach { it.waiting.remove(conversationId) }
        drainConversationDeletes()
    }

    private fun drainConversationDeletes() {
        val ready = conversationDeleteBatches.filter { it.waiting.isEmpty() }
        conversationDeleteBatches.removeAll(ready.toSet())
        ready.forEach { batch ->
            val ids = batch.ids.intersect(conversationsById.keys)
            pendingConversationDeletes.removeAll(batch.ids)
            if (ids.isEmpty()) { batch.onComplete(0); return@forEach }
            ids.forEach(BrowserSessionRegistry::requestRemove)
            ids.forEach(io.github.mangi.eta.agent.subagent.SubagentSessionStore::clearConversation)
            ids.forEach { id ->
                titleGenerationJobs.remove(id)?.cancel()
                pendingAutoTitleFallbacks.remove(id)
                autoTitleAttemptedIds.remove(id)
                autoGeneratedTitleIds.remove(id)
                manuallyRenamedConversationIds.remove(id)
            }
            conversationsById = conversationsById - ids
            conversationTitles = conversationTitles - ids
            conversationUpdatedAt = conversationUpdatedAt - ids
            if (selectedConversationId in ids) selectNextManagedConversation()
            refreshConversationSummaries()
            val saved = persistConversations()
            scope.launch {
                if (saved.await()) {
                    batch.onComplete(ids.size)
                    io.github.mangi.eta.ui.components.EtaToastCenter.showAction(
                        appContext.getString(R.string.eta_deleted_count, ids.size), appContext.getString(R.string.eta_undo),
                    ) { restoreConversations(ids) }
                }
                else io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.conversation_delete_save_failed, Toast.LENGTH_LONG)
            }
        }
    }

    private fun selectNextManagedConversation() {
        conversationSelectionVersion += 1
        cancelHistoryPageLoad()
        conversationSelectionJob?.cancel()
        isLoadingConversation = false
        conversationLoadFailed = false
        fileAttachmentOwnerVersion += 1
        val nextId = conversationsById.keys.firstOrNull {
            conversationsById[it]?.archivedAt == null && it !in pendingConversationDeletes
        }
        selectedConversationId = nextId
        homeState = nextId?.let(conversationsById::getValue) ?: emptyChatState(defaultReasoningEffort())
        if (nextId != null) selectConversationInternal(nextId, persistSelection = false) else refreshConversationModel()
    }

    private fun abortPendingConversationDelete(conversationId: String) {
        if (pendingConversationDeletes.remove(conversationId)) {
            conversationDeleteBatches.forEach { it.ids.remove(conversationId); it.waiting.remove(conversationId) }
            io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.conversation_delete_save_failed, Toast.LENGTH_LONG)
            drainConversationDeletes()
        }
    }

    fun setConversationsPinned(ids: Set<String>, pinned: Boolean) {
        val timestamp = maxOf(System.currentTimeMillis(), lastPinTimestamp + 1).also { lastPinTimestamp = it }
        conversationsById = conversationsById.mapValues { (id, state) ->
            if (id in ids && id !in pendingConversationDeletes && state.archivedAt == null)
                state.copy(pinnedAt = if (pinned) state.pinnedAt ?: timestamp else null) else state
        }
        persistConversationOrganization()
    }

    fun moveConversationsToGroup(ids: Set<String>, groupId: String?) {
        if (groupId != null && conversationGroups.none { it.id == groupId }) return
        conversationsById = conversationsById.mapValues { (id, state) ->
            if (id in ids && id !in pendingConversationDeletes) state.copy(groupId = groupId) else state
        }
        persistConversationOrganization()
    }

    private fun groupNameError(name: String, excluding: String? = null): String? {
        val clean = name.trim()
        return when {
            clean.isEmpty() -> appContext.getString(R.string.eta_group_name_empty)
            clean.codePointCount(0, clean.length) > 20 -> appContext.getString(R.string.eta_group_name_long)
            conversationGroups.any { it.id != excluding && it.name.equals(clean, ignoreCase = true) } -> appContext.getString(R.string.eta_group_name_duplicate)
            else -> null
        }
    }

    fun createConversationGroup(name: String, ids: Set<String> = emptySet()): String? {
        groupNameError(name)?.let { return it }
        val group = io.github.mangi.eta.data.db.ConversationGroupEntity(
            java.util.UUID.randomUUID().toString(), name.trim(), (conversationGroups.maxOfOrNull { it.sortOrder } ?: -1) + 1,
            createdAt = System.currentTimeMillis())
        conversationGroups = conversationGroups + group
        moveConversationsToGroup(ids, group.id) // one state save includes the new group and all selected conversations
        return null
    }

    fun renameConversationGroup(id: String, name: String): String? {
        groupNameError(name, id)?.let { return it }
        conversationGroups = conversationGroups.map { if (it.id == id) it.copy(name = name.trim()) else it }
        persistConversationOrganization()
        return null
    }

    fun toggleConversationGroup(id: String) {
        conversationGroups = conversationGroups.map { if (it.id == id) it.copy(collapsed = !it.collapsed) else it }
        persistConversationOrganization()
    }

    fun moveConversationGroup(id: String, direction: Int) {
        val ordered = conversationGroups.sortedWith(compareBy({ it.sortOrder }, { it.id })).toMutableList()
        val index = ordered.indexOfFirst { it.id == id }
        if (index < 0 || direction == 0) return
        val next = index + direction.coerceIn(-index, ordered.lastIndex - index)
        if (index == next) return
        ordered.add(next, ordered.removeAt(index))
        conversationGroups = ordered.mapIndexed { order, group -> group.copy(sortOrder = order) }
        persistConversationOrganization()
    }

    fun deleteConversationGroup(id: String) {
        conversationGroups = conversationGroups.filterNot { it.id == id }
        conversationsById = conversationsById.mapValues { (_, state) -> if (state.groupId == id) state.copy(groupId = null) else state }
        persistConversationOrganization()
    }

    private fun persistConversationOrganization() {
        selectedConversationId?.let { conversationsById[it]?.let { state -> homeState = state } }
        refreshConversationSummaries()
        persistConversations()
    }

    fun archiveConversations(ids: Set<String>): ConversationArchiveChange {
        val targets = ids.intersect(conversationsById.keys).filterTo(linkedSetOf()) { conversationsById[it]?.archivedAt == null }
        val eligible = targets.filterTo(linkedSetOf()) { id ->
            id !in pendingConversationDeletes && runStore.activeRunId(id) == null &&
                conversationsById[id]?.isStreaming != true && id !in runtimeTaskStatuses
        }
        val timestamp = maxOf(System.currentTimeMillis(), lastArchiveTimestamp + 1).also { lastArchiveTimestamp = it }
        if (eligible.isNotEmpty()) {
            conversationsById = conversationsById.mapValues { (id, state) ->
                if (id in eligible) state.copy(archivedAt = timestamp, pinnedAt = null) else state
            }
            if (selectedConversationId in eligible) selectNextManagedConversation()
            refreshConversationSummaries()
            persistConversations()
        }
        return ConversationArchiveChange(eligible, targets.size - eligible.size, timestamp)
    }

    fun unarchiveConversations(ids: Set<String>, expectedArchivedAt: Long? = null): Int {
        val targets = ids.filterTo(linkedSetOf()) { id ->
            id !in pendingConversationDeletes && conversationsById[id]?.archivedAt?.let {
                expectedArchivedAt == null || it == expectedArchivedAt
            } == true
        }
        if (targets.isEmpty()) return 0
        conversationsById = conversationsById.mapValues { (id, state) -> if (id in targets) state.copy(archivedAt = null) else state }
        selectedConversationId?.let { conversationsById[it]?.let { state -> homeState = state } }
        refreshConversationSummaries()
        persistConversations()
        return targets.size
    }

    fun renameConversation(conversationId: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        // 手动改名后不再自动生成标题。
        titleGenerationJobs.remove(conversationId)?.cancel()
        pendingAutoTitleFallbacks.remove(conversationId)
        autoTitleAttemptedIds.remove(conversationId)
        autoGeneratedTitleIds.remove(conversationId)
        manuallyRenamedConversationIds.add(conversationId)
        conversationTitles = conversationTitles + (conversationId to trimmed)
        refreshConversationSummaries()
        persistConversations()
    }

    suspend fun exportConversationMarkdown(conversationId: String): String? {
        if (conversationId !in conversationsById) return null
        if (!persistConversations().await()) error(appContext.getString(R.string.conversation_persistence_failed))
        val title = conversationTitles[conversationId]?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.conversation_unnamed)
        return withContext(Dispatchers.IO) { ConversationMarkdownExporter.export(
            title = title,
            messages = AgentConversationStore.loadAllMessages(appContext, conversationId),
            labels = ConversationMarkdownExporter.labels(appContext),
        ) }
    }

    private fun noticeText(code: SystemNoticeCode): String = appContext.getString(
        when (code) {
            SystemNoticeCode.Stopped -> R.string.system_notice_stopped
            SystemNoticeCode.EmptyResult -> R.string.system_notice_empty_result
            SystemNoticeCode.ContextCompaction -> R.string.context_compaction
            SystemNoticeCode.ModelRetry -> R.string.system_notice_model_retry
            SystemNoticeCode.RuntimeFailed -> R.string.system_notice_runtime_failed
            SystemNoticeCode.Interrupted -> R.string.system_notice_interrupted
            SystemNoticeCode.RunPerformance, SystemNoticeCode.Marker -> R.string.system_notice_run_performance
        },
    )

    fun sendCurrentMessage(submittedText: String? = null) {
        submitOrQueueCurrentMessage(submittedText = submittedText, immediateInterrupt = false)
    }

    fun interruptAndSendCurrentMessage(submittedText: String? = null) {
        submitOrQueueCurrentMessage(submittedText = submittedText, immediateInterrupt = true)
    }

    fun steerQueuedMessage(id: String) {
        if (!homeState.isConversationLoaded) return
        val target = homeState.queuedMessages.firstOrNull { it.id == id } ?: return
        if (homeState.isStreaming && !homeState.isCompacting) {
            if (target.pendingImages.isNotEmpty() || target.references.isNotEmpty()) {
                val headState = AgentMessageQueueReducer.promoteToQueueHead(homeState, id)
                if (headState !== homeState) {
                    updateCurrentConversation(headState, updateTimestamp = false)
                }
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    appContext,
                    appContext.getString(if (target.references.isEmpty()) R.string.chat_queue_steer_images_deferred else R.string.ref42_deferred),
                    Toast.LENGTH_SHORT,
                )
                return
            }
            val fileReferences = target.pendingFileReferences.map { it.reference }
            if (
                !AgentFileReferencePolicy.canSend(
                    references = fileReferences,
                    terminalToolsEnabled = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
                        (Prefs.isToolEnabled("read_file") || Prefs.isToolEnabled("terminal")),
                )
            ) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    appContext,
                    appContext.getString(R.string.state_ui_file_path_reference_requires_opening_the_termina_deca4c),
                    Toast.LENGTH_SHORT,
                )
                return
            }
            val (nextState, promoted) = AgentMessageQueueReducer.promoteToInterrupt(homeState, id)
            if (promoted == null) return
            updateCurrentConversation(nextState, updateTimestamp = false)
            steerToActiveRun(selectedConversationId, promoted)
        } else if (!homeState.isStreaming) {
            val (nextState, promoted) = AgentMessageQueueReducer.promoteToInterrupt(homeState, id)
            if (promoted == null) return
            dispatchQueuedMessage(selectedConversationId, promoted, nextState.queuedMessages)
        }
    }

    fun recallQueuedMessage(id: String, currentDraftText: String) {
        if (!homeState.isConversationLoaded) return
        val nextState = AgentMessageQueueReducer.recallToDraft(
            state = homeState.copy(draftReferences = submittedReferences),
            currentInputText = currentDraftText,
            id = id,
        ) ?: return
        updateCurrentConversation(nextState, updateTimestamp = false)
    }

    fun removeQueuedMessage(id: String) {
        if (!homeState.isConversationLoaded) return
        val nextState = AgentMessageQueueReducer.remove(homeState, id)
        if (nextState !== homeState) {
            updateCurrentConversation(nextState, updateTimestamp = false)
        }
    }

    private fun submitOrQueueCurrentMessage(
        submittedText: String?,
        immediateInterrupt: Boolean,
    ) {
        if (!homeState.isConversationLoaded || homeState.isCompacting ||
            selectedConversationId in pendingConversationDeletes) return
        val prompt = (submittedText ?: homeState.input).trim()
        val references = ComposerInlineTokenTracker.reconcile(submittedReferences, prompt)
        val pendingImages = homeState.pendingImages
        val pendingFileReferences = homeState.pendingFileReferences
        if (prompt.isBlank() && pendingImages.isEmpty() && pendingFileReferences.isEmpty()) {
            return
        }
        if (!homeState.isStreaming) {
            homeState.messageEdit?.takeIf { it.preserveFollowingMessages }?.let { edit ->
                val updated = RoleplayConversationReducer.edit(homeState, edit.targetMessageId, prompt) ?: return
                updateCurrentConversation(updated.copy(
                    input = edit.previousInput,
                    draftReferences = edit.previousReferences,
                    pendingImages = edit.previousImages,
                    pendingFileReferences = edit.previousFileReferences,
                    messageEdit = null,
                ))
                refreshConversationSummaries()
                persistConversations()
                return
            }
        }
        val fileReferences = pendingFileReferences.map { it.reference }
        DocumentIntake.blockReason(fileReferences)?.let { reason ->
            updateCurrentConversation(homeState.copy(input = prompt, draftReferences = references, inputSyncVersion = homeState.inputSyncVersion + 1), updateTimestamp = false)
            io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, appContext.getString(reason), Toast.LENGTH_SHORT)
            return
        }
        if (
            !AgentFileReferencePolicy.canSend(
                references = fileReferences + ReferenceTokens.files(references),
                terminalToolsEnabled = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
                    (Prefs.isToolEnabled("read_file") || Prefs.isToolEnabled("terminal")),
            )
        ) {
            updateCurrentConversation(homeState.copy(input = prompt, draftReferences = references,
                inputSyncVersion = homeState.inputSyncVersion + 1), updateTimestamp = false)
            io.github.mangi.eta.ui.components.EtaToastCenter.show(
                appContext,
                appContext.getString(R.string.state_ui_file_path_reference_requires_opening_the_termina_deca4c),
                Toast.LENGTH_SHORT,
            )
            return
        }

        if (homeState.isStreaming) {
            // 任务暂停着的时候发一句，就是让它带着这句话接着做；排在后面等它做完是等不到的。
            val paused = runStore.activeRunId(selectedConversationId)
                ?.let(AgentExecutionService::task)?.takeIf { it.paused && !it.completed }
            val queued = QueuedMessageUi(
                id = "queue-${UUID.randomUUID()}",
                content = prompt,
                pendingImages = pendingImages,
                pendingFileReferences = pendingFileReferences,
                references = references,
                immediateInterrupt = (immediateInterrupt || paused != null) && pendingImages.isEmpty() && references.isEmpty(),
            )
            if ((immediateInterrupt || paused != null) && (pendingImages.isNotEmpty() || references.isNotEmpty())) {
                updateCurrentConversation(
                    state = AgentMessageQueueReducer.enqueueAtHead(homeState, queued),
                    updateTimestamp = false,
                )
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    appContext,
                    appContext.getString(if (references.isEmpty()) R.string.chat_queue_steer_images_deferred else R.string.ref42_deferred),
                    Toast.LENGTH_SHORT,
                )
                paused?.let { AgentRuntimeService.dispatchNotificationAction(AgentExecutionService.ACTION_RESUME_RUN, it.runId) }
                return
            }
            updateCurrentConversation(
                state = AgentMessageQueueReducer.enqueue(homeState, queued),
                updateTimestamp = false,
            )
            if (immediateInterrupt || paused != null) {
                steerToActiveRun(selectedConversationId, queued)
            }
            return
        }

        val edit = homeState.messageEdit
        if (edit == null && selectedConversationId?.isReadOnlyExternalArchiveConversation() == true) {
            moveCurrentDraftToNewConversation()
        }

        val editBoundary = edit?.let {
            AgentConversationRevisionReducer.boundary(homeState, it.targetMessageId)
        }
        if (edit != null && editBoundary == null) {
            cancelMessageEdit()
            return
        }

        val conversationId = selectedConversationId ?: newConversationId().also { newId ->
            selectedConversationId = newId
            // 从项目里新建的对话，第一条消息发出时落进那个项目（分组）。
            draftGroupId?.takeIf { id -> conversationGroups.any { it.id == id } }?.let { groupId ->
                homeState = homeState.copy(groupId = groupId)
            }
            draftGroupId = null
        }
        dispatchMessageToConversation(
            conversationId = conversationId,
            state = homeState,
            prompt = prompt,
            pendingImages = pendingImages,
            pendingFileReferences = pendingFileReferences,
            references = references,
            editBoundary = editBoundary,
        )
    }

    private fun steerToActiveRun(
        conversationId: String?,
        item: QueuedMessageUi,
    ) {
        val targetConversationId = conversationId ?: return
        fun demoteToQueueHead() {
            val current = conversationsById[targetConversationId] ?: return
            val demoted = AgentMessageQueueReducer.clearInterruptFlag(current, item.id)
            if (demoted !== current) {
                updateConversation(targetConversationId, demoted, updateTimestamp = false)
            }
        }
        val activeRunId = runStore.activeRunId(targetConversationId)
        val steerPrompt = AgentFileReferencePromptCodec.format(
            item.content,
            item.pendingFileReferences.map { it.reference },
        ).trim()
        if (activeRunId == null || steerPrompt.isBlank()) {
            demoteToQueueHead()
            return
        }
        scope.launch(Dispatchers.IO) {
            val extra = prepareDocumentInput(appContext, targetConversationId, steerPrompt,
                item.pendingFileReferences.map { it.reference }, vision = false, precedingImages = 0,
                terminalEnabled = attachmentTerminalEnabled())
            val outcome = AgentRuntimeClient(appContext, AndroidAgentLogger).steerRun(activeRunId, extra.prompt)
            withContext(Dispatchers.Main) {
                val current = conversationsById[targetConversationId] ?: return@withContext
                if (current.queuedMessages.none { it.id == item.id }) return@withContext
                when (outcome) {
                    is AgentRuntimeClient.SteerOutcome.Accepted -> {
                        val updated = AgentMessageQueueReducer.remove(current, item.id)
                        if (updated !== current) {
                            updateConversation(targetConversationId, updated, updateTimestamp = false)
                        }
                        if (outcome.supplementIndex > 0) {
                            insertSupplementMessage(
                                runId = activeRunId,
                                index = outcome.supplementIndex,
                                text = steerPrompt,
                                persist = true,
                            )
                        }
                    }
                    AgentRuntimeClient.SteerOutcome.Rejected,
                    AgentRuntimeClient.SteerOutcome.Unavailable,
                    -> demoteToQueueHead()
                }
            }
        }
    }

    /** 保留待发项直到复查完成。检查其所属会话，不能借用当前打开的另一个会话的附件或项目。 */
    private fun withVerifiedStoredReferences(
        conversationId: String,
        state: AgentChatHomeUiState,
        references: List<ComposerInlineToken>,
        files: List<AgentFileReference>,
        submit: (AgentChatHomeUiState) -> Unit,
    ) {
        fun submitIfAllowed(current: AgentChatHomeUiState) {
            if (!AgentFileReferencePolicy.canSend(
                    references = files + ReferenceTokens.files(references),
                    terminalToolsEnabled = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
                        (Prefs.isToolEnabled("read_file") || Prefs.isToolEnabled("terminal")),
                )) {
                EtaToastCenter.show(appContext, R.string.state_ui_file_path_reference_requires_opening_the_termina_deca4c)
                return
            }
            submit(current)
        }

        if (references.isEmpty()) return submitIfAllowed(state)
        if (!ReferenceTokens.withinLimit(references)) {
            EtaToastCenter.show(appContext, R.string.ref42_limit)
            return
        }
        val sources = ReferenceSources(
            conversationId = conversationId,
            project = state.groupId?.let(::project),
            conversations = conversationPaneState.conversations,
            messages = state.messages.filterIsInstance<UserMessageUi>(),
            attachments = files,
        )
        scope.launch {
            val missing = references.any { !ReferenceCatalog.available(appContext, sources, it.payload) }
            val current = conversationsById[conversationId] ?: return@launch
            if (conversationId in pendingConversationDeletes || runStore.activeRunId(conversationId) != null ||
                current.isStreaming || current.isCompacting || current.messageEdit != null ||
                !current.isConversationLoaded || current.groupId?.let(::project) != sources.project) return@launch
            // 删除已在界面生效、尚未写入数据库时，也必须停止。
            if (missing || references.any { token ->
                    val id = (token.payload as? ComposerItemPayload.ConversationRef)?.conversationId
                    id != null && (id in pendingConversationDeletes || id !in conversationsById)
                }) {
                EtaToastCenter.show(appContext, R.string.ref42_missing, Toast.LENGTH_LONG)
                return@launch
            }
            submitIfAllowed(current)
        }
    }

    private fun dispatchQueuedMessage(
        conversationId: String?,
        item: QueuedMessageUi,
        remaining: List<QueuedMessageUi>,
    ) {
        val targetConversationId = conversationId ?: return
        if (targetConversationId in pendingConversationDeletes) return
        val state = conversationsById[targetConversationId] ?: return
        if (state.isStreaming || state.isCompacting) return
        val files = item.pendingFileReferences.map { it.reference }
        withVerifiedStoredReferences(targetConversationId, state, item.references, files) { current ->
            // 等待时可能撤回、删除或改了顺序。只消费这次检查的原队列。
            if (current.queuedMessages != state.queuedMessages) return@withVerifiedStoredReferences
            dispatchMessageToConversation(
                conversationId = targetConversationId,
                state = current.copy(queuedMessages = remaining),
                prompt = item.content,
                pendingImages = item.pendingImages,
                pendingFileReferences = item.pendingFileReferences,
                references = item.references,
                editBoundary = null,
                preserveCurrentDraft = true,
            )
        }
    }

    private fun dispatchMessageToConversation(
        conversationId: String,
        state: AgentChatHomeUiState,
        prompt: String,
        pendingImages: List<PendingImageUi>,
        pendingFileReferences: List<PendingFileReferenceUi>,
        editBoundary: AgentConversationRevisionReducer.Boundary?,
        preserveCurrentDraft: Boolean = false,
        references: List<ComposerInlineToken> = emptyList(),
    ) {
        val fileReferences = pendingFileReferences.map { it.reference }
        val runtimePrompt = AgentFileReferencePromptCodec.format(prompt, fileReferences)
        val runId = "run-${UUID.randomUUID()}"
        val userMessage = UserMessageUi(
            id = editBoundary?.userMessage?.id ?: "user-$runId",
            content = runtimePrompt,
            images = pendingImages.map { it.dataUrl },
            isEdited = editBoundary != null,
            references = references,
        )
        val history = editBoundary?.historyPrefix ?: state.history
        val messages = if (editBoundary == null) {
            state.messages + userMessage
        } else {
            state.messages.take(editBoundary.userMessageIndex) + userMessage
        }
        val userHistoryMessage = AgentModelClient.buildUserHistoryMessage(
            text = runtimePrompt,
            images = pendingImages.toHistoryImages(),
        ).copy(messageId = userMessage.id)

        val currentTitle = conversationTitles[conversationId]
        val roleplay = state.roleplay
        val oldAutoTitle = editBoundary
            ?.takeIf { it.userMessageIndex == 0 }
            ?.userMessage
            ?.content
            ?.defaultConversationTitleFromMessage()
        val nextAutoTitle = defaultConversationTitle(prompt, fileReferences)
        val hasPriorUserMessages = state.hasEarlierMessages || state.messages.any { it is UserMessageUi }
        val isInitialTurn = editBoundary == null &&
            !conversationId.isReadOnlyExternalArchiveConversation() &&
            if (roleplay == null) {
                state.messages.isEmpty() && !state.hasEarlierMessages
            } else {
                // 角色会话在用户首次发言前可能已包含开场白，按是否存在用户消息判定首轮。
                !hasPriorUserMessages
            }
        val canAutoTitleInitialTurn = isInitialTurn &&
            conversationId !in manuallyRenamedConversationIds &&
            conversationId !in autoGeneratedTitleIds &&
            (currentTitle.isNullOrBlank() || (roleplay != null && currentTitle == roleplay.characterName))
        val isEditingFirstTurnWithAutoTitle = editBoundary?.userMessageIndex == 0 &&
            roleplay == null &&
            conversationId !in manuallyRenamedConversationIds &&
            (currentTitle == oldAutoTitle || currentTitle.isNullOrBlank() || conversationId in autoGeneratedTitleIds)
        val title = when {
            isEditingFirstTurnWithAutoTitle -> nextAutoTitle
            canAutoTitleInitialTurn -> nextAutoTitle.ifBlank { roleplay?.characterName.orEmpty() }
            else -> currentTitle?.takeIf(String::isNotBlank) ?: nextAutoTitle
        }
        if (canAutoTitleInitialTurn || isEditingFirstTurnWithAutoTitle) {
            titleGenerationJobs.remove(conversationId)?.cancel()
            autoTitleAttemptedIds.remove(conversationId)
            autoGeneratedTitleIds.remove(conversationId)
            pendingAutoTitleFallbacks[conversationId] = title
        } else {
            pendingAutoTitleFallbacks.remove(conversationId)
        }

        conversationTitles = conversationTitles + (conversationId to title)
        if (selectedConversationId == conversationId) {
            conversationPaneState = conversationPaneState.copy(selectedConversationId = conversationId)
        }
        val endpoint = providers.enabledModel(state.effectiveModelId)?.provider?.baseUrl
        val editingWaiting = editBoundary != null &&
            state.messages.getOrNull(editBoundary.userMessageIndex + 1)?.id == OfflineTurn37.PREFIX + userMessage.id
        if ((editBoundary == null || editingWaiting) && !preserveCurrentDraft && state.roleplay == null &&
            OfflineTurn37.requiresNetwork(endpoint) && OfflineTurn37.disconnected(appContext)) {
            val waiting = OfflineTurn37.marker(userMessage, appContext.getString(R.string.refine37_wait_net))
            updateConversation(conversationId, state.copy(
                input = "", draftReferences = emptyList(), inputSyncVersion = state.inputSyncVersion + 1,
                pendingImages = emptyList(), pendingFileReferences = emptyList(),
                history = history, journal = editBoundary?.journalPrefix ?: state.journal, messageEdit = null,
                archivedAt = null, messages = messages + waiting,
            ))
            refreshConversationSummaries()
            persistConversations()
            return
        }
        launchConversationRun(
            conversationId = conversationId,
            runId = runId,
            prompt = runtimePrompt,
            selectedFiles = fileReferences,
            images = pendingImages,
            history = history,
            userHistoryMessage = userHistoryMessage,
            messages = messages,
            state = if (preserveCurrentDraft) {
                state.copy(
                    history = history,
                    journal = editBoundary?.journalPrefix ?: state.journal,
                    messageEdit = null,
                )
            } else {
                state.copy(
                    history = history,
                    journal = editBoundary?.journalPrefix ?: state.journal,
                    input = "",
                    draftReferences = emptyList(),
                    pendingImages = emptyList(),
                    pendingFileReferences = emptyList(),
                    messageEdit = null,
                )
            },
            reasoningEffort = state.reasoningEffort,
        )
    }

    fun beginMessageEdit(messageId: String) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        if (homeState.roleplay != null) {
            if (messageId !in homeState.roleplayMessages.links) return
            val content = when (val message = homeState.messages.firstOrNull { it.id == messageId }) {
                is UserMessageUi -> message.content
                is AgentMessageUi -> message.content
                else -> return
            }
            updateCurrentConversation(homeState.copy(
                input = content, pendingImages = emptyList(), pendingFileReferences = emptyList(),
                messageEdit = MessageEditUiState(messageId, homeState.input, homeState.pendingImages,
                    homeState.pendingFileReferences, hasLaterTurns = false, preserveFollowingMessages = true),
            ))
            return
        }
        val boundary = revisionBoundary(messageId) ?: return
        val images = boundary.userMessage.images.mapIndexed { index, dataUrl ->
            PendingImageUi(
                id = "edit-${boundary.userMessage.id}-$index",
                uri = dataUrl,
                dataUrl = dataUrl,
                mimeType = dataUrl.imageMimeType(),
            )
        }
        val parsedPrompt = AgentFileReferencePromptCodec.parse(boundary.userMessage.content)
        val fileReferences = parsedPrompt.references.mapIndexed { index, reference ->
            PendingFileReferenceUi(
                id = "edit-${boundary.userMessage.id}-file-$index",
                reference = reference,
            )
        }
        updateCurrentConversation(
            homeState.copy(
                input = parsedPrompt.request,
                draftReferences = boundary.userMessage.references,
                pendingImages = images,
                pendingFileReferences = fileReferences,
                messageEdit = MessageEditUiState(
                    targetMessageId = boundary.userMessage.id,
                    previousInput = homeState.input,
                    previousReferences = homeState.draftReferences,
                    previousImages = homeState.pendingImages,
                    previousFileReferences = homeState.pendingFileReferences,
                    hasLaterTurns = boundary.laterTurnCount > 0,
                ),
            )
        )
        if (boundary.contextWasCompacted) showCompactedRevisionNotice()
    }

    fun cancelMessageEdit() {
        val edit = homeState.messageEdit ?: return
        updateCurrentConversation(
            homeState.copy(
                input = edit.previousInput,
                draftReferences = edit.previousReferences,
                pendingImages = edit.previousImages,
                pendingFileReferences = edit.previousFileReferences,
                messageEdit = null,
            )
        )
    }

    fun messageRevisionImpact(messageId: String): MessageRevisionImpact? =
        if (homeState.roleplay != null && messageId.startsWith("greeting-")) MessageRevisionImpact(0)
        else revisionBoundary(messageId)?.let { boundary ->
            MessageRevisionImpact(laterTurnCount = boundary.laterTurnCount)
        }

    private fun revisionBoundary(messageId: String): AgentConversationRevisionReducer.Boundary? =
        AgentConversationRevisionReducer.boundary(homeState, messageId).also { boundary ->
            if (boundary == null && homeState.hasEarlierMessages) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.conversation_load_turn_start, Toast.LENGTH_SHORT)
            }
        }

    val canDeleteSelectedMessages: Boolean
        get() = selectedConversationId?.let { id ->
            !id.isReadOnlyExternalArchiveConversation() && !persistencePaused && selectedDeleteSave == null &&
                branchingConversationId == null && id !in pendingConversationDeletes && runStore.activeRunId(id) == null &&
                homeState.roleplay == null && homeState.isConversationLoaded && !homeState.isStreaming &&
                !homeState.isCompacting && !homeState.backgroundCompacting && homeState.messageEdit == null
        } == true

    fun deleteSelectedMessages(
        conversationId: String, expected: AgentChatHomeUiState, ids: Set<String>,
    ): Deferred<SelectedMessageDeletion.Result> {
        val before = homeState
        if (!canDeleteSelectedMessages || selectedConversationId != conversationId ||
            !before.canReplaceMessageWindowOf(expected)) return CompletableDeferred(SelectedMessageDeletion.Result.Changed)
        val revised = SelectedMessageDeletion.apply(before, ids) ?: return CompletableDeferred(SelectedMessageDeletion.Result.Unmapped)
        cancelHistoryPageLoad()
        val gate = CompletableDeferred<Unit>()
        selectedDeleteSave = gate
        selectedDeleteConversation = conversationId
        // Save the proposed rows and both transcripts in one transaction before publishing them to the UI.
        val saved = enqueueConversationSave(conversationsById + (conversationId to revised), null)
        return scope.async {
            try {
                if (!saved.await()) return@async SelectedMessageDeletion.Result.WriteFailed
                val current = conversationsById[conversationId]
                if (current == null || !current.canReplaceMessageWindowOf(before)) {
                    // A concurrent runtime update wins. Reconcile its full snapshot before allowing another edit.
                    val restored = enqueueConversationSave(conversationsById, null).await()
                    return@async if (restored) SelectedMessageDeletion.Result.Changed else SelectedMessageDeletion.Result.WriteFailed
                }
                updateConversation(conversationId, current.copy(messages = revised.messages,
                    history = revised.history, journal = revised.journal), updateTimestamp = false)
                refreshConversationSummaries()
                SelectedMessageDeletion.Result.Saved
            } finally {
                selectedDeleteConversation = null
                selectedDeleteSave = null
                gate.complete(Unit)
            }
        }
    }

    fun deleteMessageTurn(messageId: String) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val conversationId = selectedConversationId ?: return
        if (homeState.roleplay != null && messageId.startsWith("greeting-")) {
            val originalId = homeState.roleplayMessages.links[messageId]?.transcriptMessageId ?: return
            val updated = homeState.copy(
                messages = homeState.messages.filterNot { it.id == messageId },
                journal = homeState.journal.filterNot { it.messageId == originalId },
                history = homeState.history.filterNot { it.messageId == originalId || it.contextSummary },
                roleplayMessages = homeState.roleplayMessages.copy(
                    links = homeState.roleplayMessages.links - messageId,
                    revisions = homeState.roleplayMessages.revisions - messageId,
                ),
            )
            val history = RoleplayConversationReducer.projectJournal(updated) ?: return
            updateConversation(conversationId, updated.copy(history = history))
            refreshConversationSummaries()
            persistConversations()
            return
        }
        if (revisionBoundary(messageId) == null) return
        val removed = AgentConversationRevisionReducer.deleteFromTurn(homeState, messageId) ?: return
        val removedIds = homeState.messages.mapTo(mutableSetOf()) { it.id }.apply {
            removeAll(removed.messages.map { it.id }.toSet())
        }
        val revised = if (removed.roleplay == null) removed else removed.copy(roleplayMessages = removed.roleplayMessages.copy(
            links = removed.roleplayMessages.links.filterKeys { it !in removedIds },
            revisions = removed.roleplayMessages.revisions.filterKeys { it !in removedIds },
        ))
        if (revised.messages.isEmpty() && !revised.hasEarlierMessages) {
            titleGenerationJobs.remove(conversationId)?.cancel()
            pendingAutoTitleFallbacks.remove(conversationId)
            autoTitleAttemptedIds.remove(conversationId)
            autoGeneratedTitleIds.remove(conversationId)
            manuallyRenamedConversationIds.remove(conversationId)
            conversationsById = conversationsById - conversationId
            conversationTitles = conversationTitles - conversationId
            conversationUpdatedAt = conversationUpdatedAt - conversationId
            fileAttachmentOwnerVersion += 1
            currentDraftReasoningCustomized = false
            selectedConversationId = null
            homeState = emptyChatState(defaultReasoningEffort())
            refreshConversationModel()
            conversationPaneState = conversationPaneState.copy(selectedConversationId = null)
            refreshConversationSummaries()
            persistConversations()
            return
        }
        updateConversation(conversationId, revised)
        refreshConversationSummaries()
        persistConversations()
    }

    /**
     * 换一个模型重答这一条（09 第三期 3.2）：先把这个对话绑定的模型改掉，再走普通的重新生成，新回答作为又一个候选，
     * 回答下面可以左右切换。之后这个对话接着用新模型；不调 [selectModel]，全局默认模型不变。
     */
    fun regenerateWithModel(messageId: String, modelId: String) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        if (selectedConversationId == null || modelPickerState.isChanging) return
        if (providers.enabledModel(modelId) == null) return
        if (homeState.modelId != modelId) {
            updateCurrentConversation(homeState.copy(modelId = modelId))
            refreshConversationModel()
            persistConversations()
        }
        regenerateMessage(messageId)
    }

    /** 角色扮演里点的是角色回复（只改写这一条，不影响后面的轮次）；点的是停止 / 报错提示则按普通整轮重发处理。 */
    fun isRoleplayReplyRewrite(messageId: String): Boolean =
        homeState.roleplay != null && homeState.messages.any { it.id == messageId && it is AgentMessageUi }

    fun continueInterrupted37(id: String) {
        if (!homeState.isConversationLoaded || homeState.isStreaming || homeState.messageEdit != null ||
            homeState.pendingImages.isNotEmpty() || homeState.pendingFileReferences.isNotEmpty()) return
        val latest = homeState.messages.lastOrNull { it is UserMessageUi || it is SystemNoticeMessageUi &&
            (it.code == SystemNoticeCode.Interrupted || it.code == SystemNoticeCode.RuntimeFailed) }
        if (latest !is SystemNoticeMessageUi || latest.id != id) return
        if (latest.code != SystemNoticeCode.Interrupted &&
            !AgentConversationRevisionReducer.reviewBeforeRetry(homeState.messages, id)) return
        val conversationId = selectedConversationId ?: return
        val state = homeState
        if (isBranchingCurrentConversation || state.roleplay != null || conversationId.isReadOnlyExternalArchiveConversation()) return
        val endpoint = providers.enabledModel(state.effectiveModelId)?.provider?.baseUrl
        if (OfflineTurn37.requiresNetwork(endpoint) && OfflineTurn37.disconnected(appContext)) return
        dispatchMessageToConversation(conversationId, state, appContext.getString(R.string.refine37_resume_prompt),
            emptyList(), emptyList(), editBoundary = null, preserveCurrentDraft = true)
    }

    fun confirmWaitingMessage37(id: String) {
        val conversationId = selectedConversationId ?: return
        val state = homeState
        if (!state.isConversationLoaded || state.isStreaming || state.messageEdit != null ||
            state.roleplay != null || isBranchingCurrentConversation || OfflineTurn37.disconnected(appContext)) return
        val message = OfflineTurn37.pending(state.messages, id) ?: return
        val images = message.images.mapIndexed { index, url ->
            PendingImageUi("waiting-${message.id}-$index", url, url, url.imageMimeType())
        }
        val parsed = AgentFileReferencePromptCodec.parse(message.content)
        val files = parsed.references.mapIndexed { index, reference ->
            PendingFileReferenceUi(id = "waiting-${message.id}-file-$index", reference = reference)
        }
        withVerifiedStoredReferences(conversationId, state, message.references, parsed.references) { current ->
            if (conversationId != selectedConversationId || isBranchingCurrentConversation ||
                OfflineTurn37.pending(current.messages, id) != message || OfflineTurn37.disconnected(appContext)) {
                return@withVerifiedStoredReferences
            }
            val remaining = current.messages.filterNot { it.id == message.id || it.id == id }
            dispatchMessageToConversation(conversationId, current.copy(messages = remaining),
                parsed.request, images, files, editBoundary = null, preserveCurrentDraft = true, references = message.references)
        }
    }

    fun regenerateMessage(messageId: String) {
        if (homeState.roleplay == null &&
            AgentConversationRevisionReducer.reviewBeforeRetry(homeState.messages, messageId)) {
            continueInterrupted37(messageId)
            return
        }
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val conversationId = selectedConversationId ?: return
        // 角色扮演里点的是角色回复：只改写这一条。点的是停止 / 报错提示（不是回复）：和普通对话一样整轮重发。
        val roleplayTarget = if (homeState.roleplay != null) {
            homeState.messages.filterIsInstance<AgentMessageUi>().firstOrNull { it.id == messageId }
        } else null
        if (roleplayTarget != null) {
            val prefix = RoleplayConversationReducer.rewriteHistory(homeState, messageId) ?: return
            val runId = "run-${UUID.randomUUID()}"
            launchConversationRun(
                conversationId, runId, roleplayTarget.content, emptyList(), prefix, null, homeState.messages,
                homeState.copy(roleplayMessages = homeState.roleplayMessages.copy(
                    pendingRewrites = homeState.roleplayMessages.pendingRewrites + (runId to messageId),
                )), homeState.reasoningEffort, operation = AgentRuntimeWire.OP_REWRITE_REPLY,
                rewriteTargetMessageId = messageId,
            )
            return
        }
        val boundary = revisionBoundary(messageId) ?: return
        val files = AgentFileReferencePromptCodec.parse(boundary.userMessage.content).references
        if (boundary.userMessage.references.isEmpty()) return regenerateTurn(conversationId, boundary, files)
        val state = homeState
        withVerifiedStoredReferences(conversationId, state, boundary.userMessage.references, files) { current ->
            if (conversationId == selectedConversationId && current === state && !isBranchingCurrentConversation) {
                regenerateTurn(conversationId, boundary, files)
            }
        }
    }

    private fun regenerateTurn(
        conversationId: String,
        boundary: AgentConversationRevisionReducer.Boundary,
        files: List<AgentFileReference>,
    ) {
        val images = boundary.userMessage.images.mapIndexed { index, dataUrl ->
            PendingImageUi(
                id = "regenerate-${boundary.userMessage.id}-$index",
                uri = dataUrl,
                dataUrl = dataUrl,
                mimeType = dataUrl.imageMimeType(),
            )
        }
        val runId = "run-${UUID.randomUUID()}"
        // 和正常发送一样带上界面消息 id，重发后的这一轮仍能对回界面上的那条用户消息（上游 54378acd）。
        val userHistoryMessage = AgentModelClient.buildUserHistoryMessage(
            text = boundary.userMessage.content,
            images = images.toHistoryImages(),
        ).copy(messageId = boundary.userMessage.id)
        if (boundary.contextWasCompacted) showCompactedRevisionNotice()
        val keptMessages = homeState.messages.take(boundary.userMessageIndex + 1)
        // 角色扮演整轮重发时，被丢掉的那些消息的对应关系和改写记录一起清掉。
        val trimmedRoleplay = if (homeState.roleplay == null) {
            homeState.roleplayMessages
        } else {
            val keptIds = keptMessages.mapTo(HashSet()) { it.id }
            homeState.roleplayMessages.copy(
                links = homeState.roleplayMessages.links.filterKeys { it in keptIds },
                revisions = homeState.roleplayMessages.revisions.filterKeys { it in keptIds },
            )
        }
        launchConversationRun(
            conversationId = conversationId,
            runId = runId,
            prompt = boundary.userMessage.content,
            selectedFiles = files,
            images = images,
            history = boundary.historyPrefix,
            userHistoryMessage = userHistoryMessage,
            messages = keptMessages,
            state = homeState.copy(
                history = boundary.historyPrefix,
                journal = boundary.journalPrefix,
                roleplayMessages = trimmedRoleplay,
            ),
            reasoningEffort = homeState.reasoningEffort,
        )
    }

    fun compactCurrentContext() {
        val conversationId = selectedConversationId ?: return
        if (isBranchingCurrentConversation || runStore.activeRunId(conversationId) != null || !homeState.canCompactContext || modelPickerState.isChanging) return
        launchConversationRun(
            conversationId = conversationId,
            runId = java.util.UUID.randomUUID().toString(),
            prompt = "", images = emptyList(), history = homeState.history,
            userHistoryMessage = null, messages = homeState.messages, state = homeState,
            reasoningEffort = homeState.reasoningEffort, operation = AgentRuntimeWire.OP_COMPACT,
        )
    }

    private fun launchConversationRun(
        conversationId: String,
        runId: String,
        prompt: String,
        images: List<PendingImageUi>,
        history: List<AgentModelClient.ConversationMessage>,
        userHistoryMessage: AgentModelClient.ConversationMessage?,
        messages: List<AgentChatMessageUi>,
        state: AgentChatHomeUiState,
        reasoningEffort: ReasoningEffort,
        operation: String = AgentRuntimeWire.OP_CHAT,
        rewriteTargetMessageId: String? = null,
        selectedFiles: List<AgentFileReference> = emptyList(),
    ) {
        if (conversationId in pendingConversationDeletes || !runStore.register(runId, conversationId)) return
        // 发送即绑定：会话记住本轮实际使用的模型，回落到默认模型时也随之更新。
        val runModelId = state.effectiveModelId
        val runReasoningEffort = providers.enabledModel(runModelId)?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)?.normalize(reasoningEffort)
        } ?: ReasoningEffort.OFF

        updateConversation(
            conversationId,
            state.copy(
                modelId = runModelId,
                archivedAt = if (userHistoryMessage != null) null else state.archivedAt,
                isStreaming = true,
                history = if (operation == AgentRuntimeWire.OP_REWRITE_REPLY) state.history else history + listOfNotNull(userHistoryMessage),
                journal = state.journal.ifEmpty { state.history } + listOfNotNull(userHistoryMessage),
                isCompacting = operation == AgentRuntimeWire.OP_COMPACT,
                messages = messages,
                liveTurnUsage = null,
                messageEdit = null,
            )
        )
        refreshConversationSummaries()
        val initialPersistence = persistConversations()

        val preparationJob = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            // write-ahead：用户消息未提交前不把可能产生副作用的 run 交给 Runtime。
            if (!initialPersistence.await()) {
                withContext(Dispatchers.Main) {
                    applyRunResult(
                        runId,
                        AgentRuntimeWire.RunResult(
                            runId = runId,
                            ok = false,
                            content = "",
                            error = appContext.getString(R.string.conversation_persistence_failed),
                        )
                    )
                }
                return@launch
            }
            state.roleplay?.let { binding ->
                try {
                    CharacterRepository.initialize(appContext)
                    CharacterRepository.get(binding.characterId)?.let { profile ->
                        val updatedBinding = binding.copy(
                            cardSnapshotJson = CharacterCardCodec.encodeJson(profile.card),
                            characterName = profile.card.name, avatarPath = profile.avatarPath,
                        )
                        val saved = withContext(Dispatchers.Main) {
                            conversationsById[conversationId]?.let { current ->
                                updateConversation(conversationId, current.copy(roleplay = updatedBinding))
                            }
                            persistConversations()
                        }.await()
                        check(saved) { appContext.getString(R.string.ui_misc_character_save_failed) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    AndroidAgentLogger.warnThrottled("character_run_prepare_failed") {
                        "Character preparation failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        applyRunResult(runId, AgentRuntimeWire.RunResult(runId, false, "", appContext.getString(R.string.ui_misc_character_prepare_failed),
                            operation = operation, rewriteTargetMessageId = rewriteTargetMessageId))
                    }
                    return@launch
                }
            }
            // 2026120301：省钱模式下线。运行请求里的字段保留，旧的省钱回复照常显示。
            val savings: SavingsTurn? = null
            val config = RuntimeConfigRepository.runtimeConfigFor(runModelId)?.copy(
                terminalTools = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS),
                browserTools = agentBooleanForUi(Prefs.Keys.AGENT_BROWSER_TOOLS),
                deviceDirectTools = agentBooleanForUi(Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS),
                deviceSensitiveReadTools =
                    agentBooleanForUi(Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS),
                deviceSensitiveActionTools =
                    agentBooleanForUi(Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS),
                subagentTools = agentBooleanForUi(Prefs.Keys.AGENT_SUBAGENT_ENABLED),
                thinkingEnabled = runReasoningEffort.enablesReasoning,
                reasoningEffort = runReasoningEffort,
            )
            if (config == null) {
                withContext(Dispatchers.Main) {
                    applyRunResult(
                        runId,
                        AgentRuntimeWire.RunResult(
                            runId = runId,
                            ok = false,
                            content = "",
                            error = appContext.getString(R.string.state_ui_please_configure_the_model_provider_and_model_fi_a36e15),
                        )
                    )
                }
                return@launch
            }
            val referenceTokens = if (operation == AgentRuntimeWire.OP_CHAT) {
                (messages.lastOrNull() as? UserMessageUi)?.references.orEmpty()
            } else emptyList()
            val turn = ReferenceTurn.prepare(prompt, referenceTokens, conversationId)
            val documents = prepareDocumentInput(appContext, conversationId, turn.prompt, selectedFiles,
                config.supportsImageInput, precedingImages = images.size, terminalEnabled = attachmentTerminalEnabled())
            val modelImages = images.map { p ->
                AgentModelClient.ModelImage(
                    reference = p.uri,
                    mimeType = p.mimeType,
                    bytes = 0,
                    source = "user_attach",
                )
            }
            if (withContext(Dispatchers.Main) { runStore.isStopRequested(runId) }) {
                withContext(Dispatchers.Main) {
                    applyRunResult(runId, AgentRuntimeWire.RunResult(runId, false, "", "已停止", operation = operation))
                }
                return@launch
            }
            val result = runInterruptible {
                AgentRuntimeClient(appContext, AndroidAgentLogger).run(
                    request = AgentRuntimeWire.RunRequest(
                        operation = operation,
                        rewriteTargetMessageId = rewriteTargetMessageId,
                        runId = runId,
                        prompt = documents.prompt,
                        contextReferences = turn.references,
                        config = config,
                        images = modelImages + documents.images,
                        savingsTurn = savings,
                        modelSessionId = if (savings != null) "savings-$runId" else "",
                        history = history,
                        handoff = AgentRuntimeWire.EntryHandoff(
                            id = runId,
                            source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                            payload = if (turn.references.isEmpty()) conversationId
                                else AgentUiHandoffPayload(conversationId, contextReferences = turn.references).toJson(),
                        ),
                    ),
                    onEvent = { event -> enqueueRunEvent(runId, event) },
                )
            }
            withContext(Dispatchers.Main) {
                applyRunResult(runId, result, acknowledgeRuntimeResult = true)
            }
        }
        runStore.observe(runId, preparationJob)
        if (!RootAccess.isGranted) {
            val leaseId = "prepare:$runId"
            val acquired = AgentExecutionService.acquire(appContext, leaseId) {
                scope.launch(Dispatchers.Main.immediate) {
                    if (runId in runStore.observedRunIds) stopRun(runId)
                }
            }
            if (!acquired) {
                preparationJob.cancel()
                applyRunResult(runId, AgentRuntimeWire.RunResult(
                    runId = runId,
                    ok = false,
                    content = "",
                    error = appContext.getString(R.string.capability_background_failed),
                ))
                return
            }
            preparationJob.invokeOnCompletion { AgentExecutionService.release(leaseId) }
        }
        preparationJob.start()
    }

    private fun List<PendingImageUi>.toHistoryImages(): List<AgentModelClient.ModelImage> =
        map { image ->
            AgentModelClient.ModelImage(
                reference = image.dataUrl,
                mimeType = image.mimeType,
                bytes = image.dataUrl.length,
                source = image.uri,
            )
        }

    private fun String.imageMimeType(): String =
        takeIf { startsWith("data:") }
            ?.substringAfter("data:")
            ?.substringBefore(';')
            ?.takeIf { it.startsWith("image/") }
            ?: "image/jpeg"

    private fun String.defaultConversationTitle(): String =
        lineSequence().firstOrNull().orEmpty().trim().take(MAX_TITLE_CHARS)

    private fun defaultConversationTitle(
        request: String,
        references: List<AgentFileReference>,
    ): String = AgentFileReferencePolicy
        .titleSource(request, references)
        .defaultConversationTitle()

    private fun String.defaultConversationTitleFromMessage(): String {
        val parsed = AgentFileReferencePromptCodec.parse(this)
        return defaultConversationTitle(parsed.request, parsed.references)
    }

    private fun showCompactedRevisionNotice() {
        io.github.mangi.eta.ui.components.EtaToastCenter.show(
            appContext,
            appContext.getString(R.string.state_ui_the_earlier_context_has_been_compressed_and_will_cf6c86),
            Toast.LENGTH_LONG,
        )
    }

    fun attachImage(uri: String) {
        scope.launch(Dispatchers.IO) {
            try {
                val staged = AgentImageCodec.stageAttachment(
                    context = appContext,
                    value = uri,
                    source = "user_attach",
                )
                val image = when (staged) {
                    is AgentImageCodec.StageResult.Success -> staged.image
                    AgentImageCodec.StageResult.InsufficientStorage -> {
                        withContext(Dispatchers.Main) {
                            io.github.mangi.eta.ui.components.EtaToastCenter.show(
                                appContext,
                                appContext.getString(R.string.capability_import_insufficient_storage),
                                Toast.LENGTH_SHORT,
                            )
                        }
                        return@launch
                    }
                    AgentImageCodec.StageResult.InvalidImage -> {
                        withContext(Dispatchers.Main) {
                            io.github.mangi.eta.ui.components.EtaToastCenter.show(
                                appContext,
                                appContext.getString(R.string.state_ui_unable_to_read_this_image_please_try_again_or_us_d94978),
                                Toast.LENGTH_SHORT,
                            )
                        }
                        return@launch
                    }
                }
                val preview = AgentImageCodec.previewFromReference(appContext, image)
                if (preview == null) {
                    deleteStagedAttachmentIfLocal(image.reference)
                    withContext(Dispatchers.Main) {
                        io.github.mangi.eta.ui.components.EtaToastCenter.show(
                            appContext,
                            appContext.getString(R.string.state_ui_unable_to_read_this_image_please_try_again_or_us_d94978),
                            Toast.LENGTH_SHORT,
                        )
                    }
                    return@launch
                }
                val pending = PendingImageUi(
                    id = "img-${UUID.randomUUID()}",
                    // 后续发送直接对私有暂存文件开只读 fd 零拷贝传输，既脱离 Photo Picker URI 生命周期，
                    // 也不在 UI 堆内存中囤积整张原图的 Base64。
                    uri = image.reference,
                    dataUrl = preview.reference,
                    mimeType = image.mimeType,
                )
                withContext(Dispatchers.Main) {
                    updateCurrentConversation(homeState.copy(pendingImages = homeState.pendingImages + pending))
                }
            } finally {
                val selectedUri = Uri.parse(uri)
                if (selectedUri.scheme == ContentResolver.SCHEME_CONTENT) {
                    runCatching {
                        appContext.contentResolver.releasePersistableUriPermission(
                            selectedUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            }
        }
    }

    private fun deleteStagedAttachmentIfLocal(reference: String) {
        if (reference.startsWith("/")) {
            runCatching { File(reference).delete() }
        }
    }

    fun removePendingImage(id: String) {
        updateCurrentConversation(homeState.copy(pendingImages = homeState.pendingImages.filterNot { it.id == id }))
    }

    private fun attachmentTerminalEnabled() = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
        Prefs.isToolEnabled("terminal")

    fun attachFiles(uris: List<String>) {
        if (uris.isEmpty()) return
        val ownerVersion = fileAttachmentOwnerVersion
        scope.launch(Dispatchers.IO) {
            val gateway = AgentFileReferenceGateway(appContext, AndroidAgentLogger)
            for (raw in uris.distinct()) {
                val uri = raw.toUri()
                val original = if (attachmentTerminalEnabled()) gateway.sharedOriginal(uri) else null
                val failure = DocumentIntake.select(appContext, uri, original) { reference ->
                    withContext(Dispatchers.Main) {
                        if (ownerVersion != fileAttachmentOwnerVersion) return@withContext false
                        val pending = PendingFileReferenceUi(id = "file-${UUID.randomUUID()}", reference = reference)
                        updateCurrentConversation(homeState.copy(pendingFileReferences = homeState.pendingFileReferences + pending))
                        true
                    }
                }
                if (failure != null) withContext(Dispatchers.Main) {
                    if (ownerVersion == fileAttachmentOwnerVersion)
                        io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, appContext.getString(failure), Toast.LENGTH_SHORT)
                }
            }
        }
    }

    fun attachFolder(uri: String) {
        resolveAndAttachFileReferences {
            val gateway = AgentFileReferenceGateway(appContext, AndroidAgentLogger)
            listOf(
                gateway.resolveDocumentUri(
                    uri = Uri.parse(uri),
                    expectedKind = AgentFileReferenceKind.Directory,
                )
            )
        }
    }

    fun attachFilePath(path: String) {
        resolveAndAttachFileReferences {
            listOf(AgentFileReferenceGateway(AndroidAgentLogger).resolveAbsolutePath(path))
        }
    }

    fun removePendingFileReference(id: String) {
        homeState.pendingFileReferences.firstOrNull { it.id == id }?.let { pending ->
            scope.launch(Dispatchers.IO) { DocumentIntake.remove(appContext, pending.reference) }
        }
        updateCurrentConversation(
            homeState.copy(
                pendingFileReferences = homeState.pendingFileReferences.filterNot { it.id == id }
            )
        )
    }

    fun acceptSharedContent(request: IncomingShareRequest) {
        val canReuseCurrentDraft = homeState.isConversationLoaded &&
            homeState.roleplay == null &&
            selectedConversationId?.isReadOnlyExternalArchiveConversation() != true &&
            homeState.messages.isEmpty() &&
            !homeState.hasEarlierMessages &&
            !homeState.isStreaming &&
            !homeState.isCompacting &&
            homeState.messageEdit == null &&
            homeState.input.isBlank() &&
            homeState.pendingImages.isEmpty() &&
            homeState.pendingFileReferences.isEmpty() &&
            homeState.queuedMessages.isEmpty()
        if (!canReuseCurrentDraft) {
            createConversation()
        }
        request.text?.takeIf(String::isNotBlank)?.let { sharedText ->
            val mergedInput = when {
                homeState.input.isBlank() -> sharedText
                else -> homeState.input.trimEnd() + "\n" + sharedText
            }
            updateCurrentConversation(
                homeState.copy(
                    input = mergedInput,
                    inputSyncVersion = homeState.inputSyncVersion + 1,
                    focusInputOnSync = false,
                ),
                updateTimestamp = false,
            )
        }
        if (request.uris.isEmpty()) return
        val ownerVersion = fileAttachmentOwnerVersion
        scope.launch(Dispatchers.IO) {
            val gateway = AgentFileReferenceGateway(appContext, AndroidAgentLogger)
            val resolvedImages = mutableListOf<PendingImageUi>()
            val resolvedFileReferences = mutableListOf<AgentFileReference>()
            val sharedDocuments = mutableListOf<String>()
            val failures = mutableListOf<AgentFileReferenceGateway.Error>()
            request.uris.forEach { rawUri ->
                val uri = Uri.parse(rawUri)
                if (isSharedImageCandidate(uri, request.mimeType, isSingleUri = request.uris.size == 1)) {
                    when (
                        val staged = AgentImageCodec.stageAttachment(
                            context = appContext,
                            value = rawUri,
                            source = "user_attach",
                        )
                    ) {
                        is AgentImageCodec.StageResult.Success -> {
                            val preview = AgentImageCodec.previewFromReference(appContext, staged.image)
                            if (preview != null) {
                                resolvedImages += PendingImageUi(
                                    id = "img-${UUID.randomUUID()}",
                                    uri = staged.image.reference,
                                    dataUrl = preview.reference,
                                    mimeType = staged.image.mimeType,
                                )
                                return@forEach
                            }
                            deleteStagedAttachmentIfLocal(staged.image.reference)
                        }
                        AgentImageCodec.StageResult.InsufficientStorage -> {
                            failures += AgentFileReferenceGateway.Error.InsufficientStorage
                            return@forEach
                        }
                        AgentImageCodec.StageResult.InvalidImage -> Unit
                    }
                }
                if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
                    sharedDocuments += rawUri
                    return@forEach
                }
                when (val resolution = resolveSharedFileUri(gateway, uri)) {
                    is AgentFileReferenceGateway.Resolution.Success -> resolvedFileReferences += resolution.reference
                    is AgentFileReferenceGateway.Resolution.Failure -> failures += resolution.error
                }
            }
            withContext(Dispatchers.Main) {
                if (ownerVersion != fileAttachmentOwnerVersion) {
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(
                        appContext,
                        appContext.getString(R.string.state_ui_conversation_switched_selected_path_not_added_5bf91e),
                        Toast.LENGTH_SHORT,
                    )
                    return@withContext
                }
                val existingPaths = homeState.pendingFileReferences
                    .mapTo(mutableSetOf()) { it.reference.absolutePath }
                val fileAdditions = resolvedFileReferences
                    .distinctBy { it.absolutePath }
                    .filter { existingPaths.add(it.absolutePath) }
                    .map { reference ->
                        PendingFileReferenceUi(
                            id = "file-${UUID.randomUUID()}",
                            reference = reference,
                        )
                    }
                if (resolvedImages.isNotEmpty() || fileAdditions.isNotEmpty()) {
                    updateCurrentConversation(
                        homeState.copy(
                            pendingImages = homeState.pendingImages + resolvedImages,
                            pendingFileReferences = homeState.pendingFileReferences + fileAdditions,
                        ),
                        updateTimestamp = false,
                    )
                }
                attachFiles(sharedDocuments)
                val addedCount = resolvedImages.size + fileAdditions.size
                val message = when {
                    failures.size == 1 && addedCount == 0 -> failures.single().userMessage
                    failures.isNotEmpty() -> appContext.resources.getQuantityString(
                        R.plurals.file_references_added_with_failures,
                        failures.size,
                        addedCount,
                        failures.size,
                    )
                    addedCount == 0 && resolvedFileReferences.isNotEmpty() ->
                        appContext.getString(R.string.state_ui_the_selected_path_has_been_added_42b432)
                    else -> null
                }
                if (message != null) {
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, message, Toast.LENGTH_SHORT)
                }
            }
        }
    }

    private fun isSharedImageCandidate(
        uri: Uri,
        intentMimeType: String?,
        isSingleUri: Boolean,
    ): Boolean {
        val resolverType = if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
        } else {
            null
        }
        if (resolverType != null && resolverType != "*/*" && resolverType != "application/octet-stream") {
            return resolverType.startsWith("image/", ignoreCase = true)
        }
        val path = uri.lastPathSegment ?: uri.path.orEmpty()
        val extension = path.substringAfterLast('.', "").lowercase()
        if (extension in SHARED_IMAGE_EXTENSIONS) return true
        return isSingleUri && intentMimeType?.startsWith("image/", ignoreCase = true) == true
    }

    private fun resolveSharedFileUri(
        gateway: AgentFileReferenceGateway,
        uri: Uri,
    ): AgentFileReferenceGateway.Resolution = when (uri.scheme) {
        ContentResolver.SCHEME_FILE -> gateway.resolveAbsolutePath(
            rawPath = uri.path.orEmpty(),
            expectedKind = AgentFileReferenceKind.File,
        )
        else -> gateway.resolveDocumentUri(
            uri = uri,
            expectedKind = AgentFileReferenceKind.File,
        )
    }

    private fun resolveAndAttachFileReferences(
        resolver: () -> List<AgentFileReferenceGateway.Resolution>,
    ) {
        val ownerVersion = fileAttachmentOwnerVersion
        scope.launch(Dispatchers.IO) {
            val resolutions = resolver()
            val references = resolutions.mapNotNull { resolution ->
                (resolution as? AgentFileReferenceGateway.Resolution.Success)?.reference
            }
            val failures = resolutions.mapNotNull { resolution ->
                (resolution as? AgentFileReferenceGateway.Resolution.Failure)?.error
            }
            withContext(Dispatchers.Main) {
                if (ownerVersion != fileAttachmentOwnerVersion) {
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, appContext.getString(R.string.state_ui_conversation_switched_selected_path_not_added_5bf91e), Toast.LENGTH_SHORT)
                    return@withContext
                }
                val existingPaths = homeState.pendingFileReferences
                    .mapTo(mutableSetOf()) { it.reference.absolutePath }
                val additions = references
                    .distinctBy { it.absolutePath }
                    .filter { existingPaths.add(it.absolutePath) }
                    .map { reference ->
                        PendingFileReferenceUi(
                            id = "file-${UUID.randomUUID()}",
                            reference = reference,
                        )
                    }
                if (additions.isNotEmpty()) {
                    updateCurrentConversation(
                        homeState.copy(
                            pendingFileReferences = homeState.pendingFileReferences + additions
                        )
                    )
                }
                val message = when {
                    failures.size == 1 && references.isEmpty() -> failures.single().userMessage
                    failures.isNotEmpty() -> appContext.resources.getQuantityString(
                        R.plurals.file_references_added_with_failures,
                        failures.size,
                        additions.size,
                        failures.size,
                    )
                    additions.isEmpty() -> appContext.getString(R.string.state_ui_the_selected_path_has_been_added_42b432)
                    else -> null
                }
                if (message != null) {
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, message, Toast.LENGTH_SHORT)
                }
            }
        }
    }

    private val AgentFileReferenceGateway.Error.userMessage: String
        get() = when (this) {
            AgentFileReferenceGateway.Error.UnsupportedDocumentProvider ->
                appContext.getString(R.string.capability_import_denied)
            AgentFileReferenceGateway.Error.InvalidPath -> appContext.getString(R.string.state_ui_please_enter_a_valid_absolute_path_6afeb4)
            AgentFileReferenceGateway.Error.PathNotFound -> appContext.getString(R.string.state_ui_the_path_does_not_exist_or_is_no_longer_accessib_a9776e)
            AgentFileReferenceGateway.Error.UnsupportedFileType -> appContext.getString(R.string.state_ui_only_supports_normal_files_and_folders_4adea0)
            AgentFileReferenceGateway.Error.TypeMismatch -> appContext.getString(R.string.state_ui_the_selected_project_type_does_not_match_3a5c49)
            AgentFileReferenceGateway.Error.RootUnavailable -> appContext.getString(R.string.state_ui_root_is_not_available_and_the_path_cannot_be_ver_fc4c81)
            AgentFileReferenceGateway.Error.AccessDenied -> appContext.getString(R.string.capability_import_denied)
            AgentFileReferenceGateway.Error.ImportFailed -> appContext.getString(R.string.capability_import_failed)
            AgentFileReferenceGateway.Error.InsufficientStorage -> appContext.getString(R.string.capability_import_insufficient_storage)
            AgentFileReferenceGateway.Error.ValidationTimedOut -> appContext.getString(R.string.state_ui_path_verification_timed_out_please_try_again_703687)
        }

    fun stopCurrentRun() {
        val runId = runStore.activeRunId(selectedConversationId) ?: return
        stopRun(runId)
    }

    private fun stopRun(runId: String) {
        conversationIdForRun(runId)?.let { id ->
            conversationsById[id]?.let { state ->
                val cleared = AgentMessageQueueReducer.clearInterruptFlags(state)
                if (cleared !== state) {
                    updateConversation(id, cleared, updateTimestamp = false)
                }
            }
        }
        requestCancelRun(runId, byUser = true)
    }

    private fun requestCancelRun(runId: String, byUser: Boolean = false) {
        if (!runStore.requestStop(runId, byUser)) return
        scope.launch(Dispatchers.IO) {
            AgentRuntimeClient(appContext, AndroidAgentLogger).cancelRun(runId)
        }
    }

    private fun isReplyRewrite(runId: String): Boolean =
        conversationsById[conversationIdForRun(runId)]?.roleplayMessages?.pendingRewrites?.containsKey(runId) == true

    private fun restoreRunEvents(
        runId: String,
        events: List<AgentEvent>,
        replayEpochMs: Long? = null,
    ) {
        if (isReplyRewrite(runId)) return
        // 恢复是完整快照：先清除同一 run 的旧投影，再一次发布，避免历史增量重复追加
        // 或中途的 Running 状态使已结束的思考重新展开、播放动画。
        Snapshot.withMutableSnapshot {
            flushPendingRunDelta(runId)
            conversationIdForRun(runId)?.let { conversationId ->
                conversationsById[conversationId]?.let { state ->
                    updateConversation(
                        conversationId = conversationId,
                        state = state.copy(
                            messages = runMessageProjector.resetForReplay(
                                runId = runId,
                                messages = state.messages,
                                replaySupplementIndexes = events.filterIsInstance<AgentEvent.UserSupplementReceived>()
                                    .mapTo(mutableSetOf()) { it.index },
                            ),
                            liveTurnUsage = null,
                        ),
                        updateTimestamp = false,
                    )
                }
            }
            events.forEach { event ->
                applyRunEvent(runId, event, persistSupplement = false, replayEpochMs = replayEpochMs)
            }
        }
    }

    private fun enqueueRunEvent(runId: String, event: AgentEvent) {
        runStore.enqueue(runId, event)
    }

    private fun flushPendingRunDelta(runId: String) {
        runStore.flush(runId)
    }

    private fun applyRunEvent(
        runId: String,
        event: AgentEvent,
        persistSupplement: Boolean = true,
        replayEpochMs: Long? = null,
    ) {
        if (isReplyRewrite(runId)) {
            if (event is AgentEvent.RunStarted && runStore.isStopRequested(runId)) scope.launch(Dispatchers.IO) {
                AgentRuntimeClient(appContext, AndroidAgentLogger).cancelRun(runId)
            }
            return
        }
        when (event) {
            is AgentEvent.GuiControlChanged -> {
                runStore.updateGuiStatus(runId, event.status)
                refreshConversationSummaries()
            }
            is AgentEvent.UserSupplementReceived ->
                insertSupplementMessage(runId, event.index, event.text, persist = persistSupplement)
            is AgentEvent.RunStarted -> if (runStore.isStopRequested(runId)) scope.launch(Dispatchers.IO) {
                AgentRuntimeClient(appContext, AndroidAgentLogger).cancelRun(runId)
            }
            // 流式增量、Subagent 过程快照与在途用量只刷新当前会话投影，不推进会话时间戳，也不重算侧栏摘要。
            is AgentEvent.AssistantBlockDelta,
            is AgentEvent.SubagentProgress,
            is AgentEvent.ToolProgress,
            is AgentEvent.UsageReceived,
            -> projectRunEvent(runId, event, updateTimestamp = false, replayEpochMs = replayEpochMs)
            // 后台压缩开始/作废只改输入胶囊旁的小点，不锁输入、不进消息流。
            is AgentEvent.ContextCompaction -> {
                when (event.phase) {
                    AgentEvent.ContextCompaction.PHASE_BACKGROUND_STARTED -> setBackgroundCompacting(runId, true)
                    AgentEvent.ContextCompaction.PHASE_STARTED -> Unit
                    else -> setBackgroundCompacting(runId, false)
                }
                if (!AgentEvent.ContextCompaction.isBackgroundPhase(event.phase)) {
                    projectRunEvent(runId, event, updateTimestamp = true, replayEpochMs = replayEpochMs)
                }
            }
            else -> projectRunEvent(runId, event, updateTimestamp = true, replayEpochMs = replayEpochMs)
        }
    }

    private fun projectRunEvent(
        runId: String,
        event: AgentEvent,
        updateTimestamp: Boolean,
        replayEpochMs: Long? = null,
    ) {
        val conversationId = conversationIdForRun(runId) ?: return
        val state = conversationsById[conversationId] ?: return
        val projected = runMessageProjector.projectEvent(
            runId = runId,
            event = event,
            messages = state.messages,
            liveTurnUsage = state.liveTurnUsage,
            replayEpochMs = replayEpochMs,
        )
        val messagesChanged = projected.messages !== state.messages
        val usageChanged = projected.liveTurnUsage != state.liveTurnUsage
        if (!messagesChanged && !usageChanged) return
        val effectiveTimestamp = updateTimestamp && messagesChanged
        updateConversation(
            conversationId = conversationId,
            state = state.copy(
                messages = projected.messages,
                liveTurnUsage = projected.liveTurnUsage,
            ),
            updateTimestamp = effectiveTimestamp,
        )
        if (effectiveTimestamp) refreshConversationSummaries()
    }

    private fun applyRunResult(
        runId: String,
        result: AgentRuntimeWire.RunResult,
        acknowledgeRuntimeResult: Boolean = false,
    ) {
        flushPendingRunDelta(runId)
        val completedConversationId = conversationIdForRun(runId) ?: return
        if (!runStore.beginSettlement(runId)) return
        val explicitlyStoppedByUser = runStore.wasStoppedByUser(runId)
        val rewriting = result.operation == AgentRuntimeWire.OP_REWRITE_REPLY || isReplyRewrite(runId)
        if (rewriting) {
            val conversationId = conversationIdForRun(runId)
            val existing = conversationsById[conversationId]
            if (conversationId != null && existing != null && result.contextSnapshotRef.isBlank()) {
                updateConversation(conversationId, RoleplayConversationReducer.applyRewrite(existing, runId, result).copy(isStreaming = true))
            }
            runMessageProjector.clearRun(runId)
            refreshConversationSummaries()
            persistRunResult(runId, completedConversationId, result, acknowledgeRuntimeResult,
                explicitlyStoppedByUser, resumeQueue = false)
            return
        }
        val compactionErrorDetail = if (isStoppedResultError(result.error)) {
            appContext.getString(R.string.ui_misc_compaction_stopped)
        } else {
            result.error
        }
        updateRunTrace(runId) { messages ->
            runMessageProjector.finishContextCompaction(
                runId = runId,
                messages = runMessageProjector.finalizeRun(runId, messages),
                detail = if (result.ok) {
                    appContext.getString(R.string.ui_misc_compaction_completed)
                } else {
                    compactionErrorDetail ?: appContext.getString(R.string.ui_misc_compaction_stopped)
                },
                failed = !result.ok,
            )
        }
        if (result.contextSnapshotRef.isBlank()) {
            applyConversationHistoryResult(runId, result.transcript, result.contextSnapshot, !result.ok || result.contextSnapshot != null)
        }
        val pendingTurnUsage = conversationsById[completedConversationId]?.liveTurnUsage?.usage
        when {
            result.operation == AgentRuntimeWire.OP_COMPACT ||
                conversationsById[conversationIdForRun(runId)]?.isCompacting == true -> {
                conversationIdForRun(runId)?.let { id ->
                    conversationsById[id]?.let { state ->
                        val nextMessages = AgentRunMessageProjector.mergeCompactionResultNotice(
                            runId = runId,
                            messages = state.messages,
                            ok = result.ok,
                            detail = if (result.ok) {
                                appContext.getString(R.string.ui_misc_compaction_completed)
                            } else {
                                compactionErrorDetail ?: appContext.getString(R.string.ui_misc_compaction_failed)
                            },
                        )
                        updateConversation(id, state.copy(messages = nextMessages, liveTurnUsage = null))
                    }
                }
            }
            else -> {
                val notice = when {
                    result.ok && result.content.isNotBlank() -> null
                    result.ok -> SystemNoticeCode.EmptyResult
                    isStoppedResultError(result.error) ->
                        SystemNoticeCode.Stopped
                    else -> SystemNoticeCode.RuntimeFailed
                }
                conversationIdForRun(runId)?.let { id ->
                    conversationsById[id]?.let { state ->
                        val nextMessages = AgentRunMessageProjector.applyResult(
                            runId = runId,
                            messages = state.messages,
                            content = result.content,
                            notice = notice,
                            detail = result.error.takeIf { notice == SystemNoticeCode.RuntimeFailed },
                            pendingUsage = pendingTurnUsage,
                            savingsModelName = result.savingsModelName,
                            savingsDefaultModelId = result.savingsDefaultModelId,
                        )
                        updateConversation(id, state.copy(messages = nextMessages, liveTurnUsage = null))
                    }
                }
            }
        }
        conversationIdForRun(runId)?.let { id -> conversationsById[id]?.let {
            updateConversation(id, RoleplayConversationReducer.linkRun(it, runId))
        } }
        runMessageProjector.clearRun(runId)
        refreshConversationSummaries()
        persistRunResult(runId, completedConversationId, result, acknowledgeRuntimeResult,
            explicitlyStoppedByUser, resumeQueue = true)
    }

    private fun isStoppedResultError(error: String?): Boolean {
        if (error.isNullOrBlank()) return false
        return error == LEGACY_STOPPED_ERROR ||
            error == SYNTHETIC_STATUS_STOPPED ||
            error == "Stopped" ||
            error == appContext.getString(R.string.runtime_err_stopped)
    }

    private fun persistRunResult(
        runId: String,
        conversationId: String,
        result: AgentRuntimeWire.RunResult,
        acknowledgeRuntimeResult: Boolean,
        explicitlyStoppedByUser: Boolean,
        resumeQueue: Boolean,
    ) {
        var acknowledged = !acknowledgeRuntimeResult
        val saved = persistConversations(
            onSaved = if (acknowledgeRuntimeResult && result.contextSnapshotRef.isBlank()) {
                {
                    acknowledged = AgentRuntimeClient(appContext, AndroidAgentLogger).ackResult(runId)
                }
            } else {
                null
            }
        )
        scope.launch {
            val resultSaved = saved.await() && result.contextSnapshotRef.isBlank()
            val stoppedDuringSettlement = runStore.wasStoppedByUser(runId)
            setConversationStreaming(runId, false)
            runStore.remove(runId)
            refreshConversationSummaries()
            if (conversationId in pendingConversationDeletes) {
                if (resultSaved && acknowledged) {
                    deleteSettledConversation(conversationId)
                } else {
                    abortPendingConversationDelete(conversationId)
                }
                return@launch
            }
            if (!resultSaved || !resumeQueue || runStore.activeRunId(conversationId) != null) return@launch
            if (acknowledgeRuntimeResult && result.operation == AgentRuntimeWire.OP_CHAT &&
                result.ok && result.content.isNotBlank()
            ) {
                maybeGenerateConversationTitle(conversationId, result.content)
            }
            val finishedState = conversationsById[conversationId]
            if (finishedState != null && finishedState.queuedMessages.isNotEmpty()) {
                val stoppedByUser = explicitlyStoppedByUser || stoppedDuringSettlement ||
                    (!result.ok && isStoppedResultError(result.error))
                val (afterPopState, nextQueued) = AgentMessageQueueReducer.pollNextToSendAfterRun(
                    state = finishedState,
                    stoppedByUser = stoppedByUser,
                )
                if (nextQueued == null) {
                    updateConversation(conversationId, afterPopState, updateTimestamp = false)
                } else {
                    dispatchQueuedMessage(conversationId, nextQueued, afterPopState.queuedMessages)
                }
            }
        }
    }

    internal fun maybeGenerateConversationTitle(
        conversationId: String,
        assistantReply: String,
    ) {
        if (conversationId in pendingConversationDeletes ||
            conversationId in manuallyRenamedConversationIds ||
            conversationId.isReadOnlyExternalArchiveConversation()
        ) {
            pendingAutoTitleFallbacks.remove(conversationId)
            return
        }
        val state = conversationsById[conversationId] ?: return
        // 消费首轮待生成标记，避免生成失败或关闭开关时在后续轮次反复触发改写。
        val pendingFallback = pendingAutoTitleFallbacks.remove(conversationId)
        val users = state.messages.filterIsInstance<UserMessageUi>()
        val expectedFallback = pendingFallback ?: run {
            if (state.hasEarlierMessages ||
                users.size != 1 ||
                conversationId in autoTitleAttemptedIds ||
                conversationId in autoGeneratedTitleIds
            ) {
                return@run null
            }
            users.first().content.defaultConversationTitleFromMessage()
                .ifBlank { state.roleplay?.characterName.orEmpty() }
        } ?: return
        val currentTitle = conversationTitles[conversationId].orEmpty()
        if (currentTitle != expectedFallback && currentTitle.isNotBlank()) return
        autoTitleAttemptedIds.add(conversationId)
        val firstUserPrompt = users.firstOrNull()?.content.orEmpty()
        val conversationModelId = state.modelId
        titleGenerationJobs.remove(conversationId)?.cancel()
        val job = scope.launch {
            val generatedTitle = try {
                titleGenerator.generate(
                    userPrompt = firstUserPrompt,
                    assistantReply = assistantReply,
                    conversationModelId = conversationModelId,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                AndroidAgentLogger.warnThrottled("auto_conversation_title_failed") {
                    "Auto conversation title generation failed: type=${failure.safeLogType()}"
                }
                null
            }
            if (generatedTitle.isNullOrBlank()) return@launch
            if (conversationId !in conversationsById ||
                conversationId in pendingConversationDeletes ||
                conversationId in manuallyRenamedConversationIds
            ) {
                return@launch
            }
            val latestTitle = conversationTitles[conversationId].orEmpty()
            if (latestTitle != expectedFallback && latestTitle.isNotBlank()) return@launch
            pendingAutoTitleFallbacks.remove(conversationId)
            autoGeneratedTitleIds.add(conversationId)
            conversationTitles = conversationTitles + (conversationId to generatedTitle)
            refreshConversationSummaries()
            persistConversations()
        }
        titleGenerationJobs[conversationId] = job
        job.invokeOnCompletion {
            if (titleGenerationJobs[conversationId] === job) {
                titleGenerationJobs.remove(conversationId)
            }
        }
    }

    private fun updateRunTrace(
        runId: String,
        transform: (List<AgentChatMessageUi>) -> List<AgentChatMessageUi>,
    ) {
        if (updateMessages(runId, transform = transform)) refreshConversationSummaries()
    }

    private fun insertSupplementMessage(
        runId: String,
        index: Int,
        text: String,
        persist: Boolean = true,
    ) {
        val conversationId = conversationIdForRun(runId) ?: return
        val before = conversationsById[conversationId] ?: return
        val id = AgentPendingResultRecovery.supplementMessageId(runId, index)
        if (before.messages.none { it.id == id }) {
            val settled = runMessageProjector.settleBeforeSupplement(runId, before.messages, before.liveTurnUsage)
            updateConversation(
                conversationId = conversationId,
                state = before.copy(
                    messages = settled.messages + UserMessageUi(id = id, content = text),
                    liveTurnUsage = settled.liveTurnUsage,
                ),
            )
        }
        conversationsById[conversationId]?.let { after ->
            val updated = unarchiveOnNewUserMessage(before, after)
            if (updated !== after) updateConversation(conversationId, updated, updateTimestamp = false)
        }
        refreshConversationSummaries()
        if (persist) persistConversations()
    }

    private fun unarchiveOnNewUserMessage(before: AgentChatHomeUiState, after: AgentChatHomeUiState): AgentChatHomeUiState {
        if (before.archivedAt == null) return after
        val known = before.messages.filterIsInstance<UserMessageUi>().mapTo(hashSetOf()) { it.id }
        return if (after.messages.any { it is UserMessageUi && it.id !in known }) after.copy(archivedAt = null) else after
    }

    private fun updateMessages(
        runId: String,
        updateTimestamp: Boolean = true,
        transform: (List<AgentChatMessageUi>) -> List<AgentChatMessageUi>,
    ): Boolean {
        val conversationId = conversationIdForRun(runId) ?: return false
        val state = conversationsById[conversationId] ?: return false
        val messages = transform(state.messages)
        // 投影对无可见变化的事件返回原列表；此时不推进会话时间戳，避免请求开始、轮次开始等事件改变排序。
        if (messages === state.messages) return false
        updateConversation(
            conversationId = conversationId,
            state = state.copy(messages = messages),
            updateTimestamp = updateTimestamp,
        )
        return true
    }

    private fun applyConversationHistoryResult(
        runId: String,
        additions: List<AgentModelClient.ConversationMessage>,
        snapshot: AgentContextSnapshot? = null,
        retainPendingSupplements: Boolean = snapshot != null,
    ) {
        val conversationId = conversationIdForRun(runId) ?: return
        val state = conversationsById[conversationId] ?: return
        val outcome = AgentRuntimeHistoryReducer.apply(state, runId, additions, snapshot, retainPendingSupplements)
        if (!outcome.alreadyApplied) updateConversation(conversationId, outcome.state)
    }

    private fun updateCurrentConversation(
        state: AgentChatHomeUiState,
        updateTimestamp: Boolean = true,
    ) {
        val conversationId = selectedConversationId
        if (conversationId == null) {
            homeState = state
        } else {
            updateConversation(conversationId, state, updateTimestamp = updateTimestamp)
        }
    }

    private fun moveCurrentDraftToNewConversation() {
        val draft = homeState
        selectedConversationId = null
        currentDraftReasoningCustomized = draft.reasoningEffort != defaultReasoningEffort()
        homeState = emptyChatState(defaultReasoningEffort()).copy(
            input = draft.input,
            thinkingEnabled = draft.reasoningEffort.enablesReasoning,
            reasoningEffort = draft.reasoningEffort,
            availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
            pendingImages = draft.pendingImages,
            pendingFileReferences = draft.pendingFileReferences,
            modelId = draft.modelId,
        )
        conversationPaneState = conversationPaneState.copy(selectedConversationId = null)
    }

    private fun updateConversation(
        conversationId: String,
        state: AgentChatHomeUiState,
        updateTimestamp: Boolean = true,
    ) {
        conversationsById = conversationsById + (conversationId to state)
        if (updateTimestamp) {
            conversationUpdatedAt = conversationUpdatedAt + (conversationId to System.currentTimeMillis())
        }
        if (conversationId == selectedConversationId) {
            homeState = state
        }
        if (!state.isStreaming && conversationId in queuedModels) scope.launch { applyQueuedModel(conversationId) }
    }

    /** 这一轮回复结束：换成回复中选的模型。不在看的会话只改它绑定的模型，不动默认模型。 */
    private fun applyQueuedModel(conversationId: String) {
        val modelId = queuedModels[conversationId] ?: return
        val state = conversationsById[conversationId] ?: return
        if (state.isStreaming) return
        queuedModels = queuedModels - conversationId
        val effort = queuedEfforts[conversationId]
        queuedEfforts = queuedEfforts - conversationId
        if (conversationId == selectedConversationId) {
            selectModel(modelId)
            refreshConversationModel()
            effort?.let(::updateReasoningEffort)
        } else {
            // 不在看的会话：强度先原样记下，打开时 refreshConversationModel 按模型能力规整。
            val next = state.copy(modelId = modelId).let { s ->
                if (effort == null) s else s.copy(reasoningEffort = effort, thinkingEnabled = effort.enablesReasoning)
            }
            conversationsById = conversationsById + (conversationId to next)
            persistConversations()
        }
    }

    private fun setConversationStreaming(runId: String, isStreaming: Boolean) {
        val conversationId = conversationIdForRun(runId) ?: return
        val state = conversationsById[conversationId] ?: return
        updateConversation(
            conversationId,
            state.copy(
                isStreaming = isStreaming,
                isCompacting = state.isCompacting && isStreaming,
                liveTurnUsage = if (isStreaming) state.liveTurnUsage else null,
            ),
        )
    }

    private fun conversationIdForRun(runId: String): String? = runStore.conversationId(runId)

    private fun setBackgroundCompacting(runId: String, value: Boolean) {
        val conversationId = conversationIdForRun(runId) ?: return
        val state = conversationsById[conversationId] ?: return
        if (state.backgroundCompacting != value) updateConversation(conversationId, state.copy(backgroundCompacting = value))
    }

    private fun conversationStateForRun(runId: String): AgentChatHomeUiState {
        val conversationId = conversationIdForRun(runId) ?: return emptyChatState(defaultReasoningEffort())
        return conversationsById[conversationId] ?: emptyChatState(defaultReasoningEffort())
    }

    private fun refreshConversationSummaries() {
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
                    runStatus = runtimeTaskStatuses[id]?.localizedText(appContext.resources) ?: when (runStore.guiStatus(id)) {
                        GuiControlStatus.Waiting -> appContext.getString(R.string.run_waiting_for_gui)
                        GuiControlStatus.UserPaused -> appContext.getString(R.string.run_gui_user_paused)
                        else -> null
                    },
                )
            }
        val query = conversationPaneState.searchQuery.trim()
        val groupCounts = conversationsById.values.groupingBy { it.groupId }.eachCount()
        conversationPaneState = conversationPaneState.copy(
            selectedConversationId = selectedConversationId,
            groups = conversationGroups.sortedWith(compareBy({ it.sortOrder }, { it.id })).map {
                val project = it.toProject()
                io.github.mangi.eta.ui.model.ConversationGroupUi(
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
                        summary.id in persistedSearchMatches || conversationContentMatches(summary.id, query)
                }
            },
        )
    }

    // 内容匹配按（查询词, 会话状态引用）缓存：刷新摘要时未变化的会话不重复全文扫描。
    private val contentMatchCache = mutableMapOf<String, ContentMatchCacheEntry>()

    private fun conversationContentMatches(conversationId: String, query: String): Boolean {
        val state = conversationsById[conversationId] ?: return false
        val cached = contentMatchCache[conversationId]
        if (cached != null && cached.query == query && cached.state === state) {
            return cached.matches
        }
        val matches = state.contentMatches(query) { code -> noticeText(code) }
        contentMatchCache[conversationId] = ContentMatchCacheEntry(query, state, matches)
        return matches
    }

    private suspend fun awaitPendingPersistence() {
        val current = synchronized(persistenceLock) { persistenceJob }
        current?.join()
    }

    private fun enqueuePersistenceBaselinePrepend(
        conversationId: String,
        earlierMessages: List<AgentChatMessageUi>,
        expectedPreviousStartIndex: Int,
        newStartIndex: Int,
    ) {
        synchronized(persistenceLock) {
            if (persistencePaused) return
            val previous = persistenceJob
            val persistence = conversationPersistence
            persistenceJob = scope.launch(Dispatchers.IO) {
                previous?.join()
                persistence.prependEarlierMessages(
                    id = conversationId,
                    earlierMessages = earlierMessages,
                    expectedPreviousStartIndex = expectedPreviousStartIndex,
                    newStartIndex = newStartIndex,
                )
            }
        }
    }

    private fun persistConversations(onSaved: (() -> Unit)? = null): Deferred<Boolean> {
        // Saves requested during confirmation take their snapshots after the staged transaction has settled.
        selectedDeleteSave?.let { gate ->
            return scope.async(Dispatchers.Main.immediate) { gate.await(); persistConversations(onSaved).await() }
        }
        return enqueueConversationSave(conversationsById, onSaved)
    }

    private fun enqueueConversationSave(
        conversations: Map<String, AgentChatHomeUiState>, onSaved: (() -> Unit)?,
    ): Deferred<Boolean> {
        val selected = selectedConversationId
        val titles = conversationTitles
        val timestamps = conversationUpdatedAt
        val groups = conversationGroups
        return synchronized(persistenceLock) {
            // 未保存会阻止结果回执和 write-ahead 运行，由导入后的重载或失败后的补写收尾。
            if (persistencePaused) return CompletableDeferred(false)
            val previous = persistenceJob
            val persistence = conversationPersistence
            scope.async(Dispatchers.IO) {
                try {
                    previous?.join()
                    persistence.save(appContext,
                        AgentConversationStore.Snapshot(selected, conversations, titles, timestamps, groups = groups))
                    onSaved?.invoke()
                    scope.launch(Dispatchers.Main.immediate) { releaseInactiveConversations(conversations) }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    AndroidAgentLogger.error(
                        "Agent conversation persistence failed: type=${throwable.safeLogType()}"
                    )
                    false
                }
            }.also { persistenceJob = it }
        }
    }

    private companion object {
        const val MAX_TITLE_CHARS = 24
        const val MAX_PREVIEW_CHARS = 48
        const val LEGACY_STOPPED_ERROR = "已停止"
        const val SYNTHETIC_STATUS_STOPPED = "eta_status:stopped"
        private val SHARED_IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif",
        )

        fun emptyChatState(thinkingEnabled: Boolean): AgentChatHomeUiState =
            emptyChatState(ReasoningEffort.fromLegacy(thinkingEnabled))

        fun emptyChatState(reasoningEffort: ReasoningEffort): AgentChatHomeUiState =
            AgentChatHomeUiState(
                messages = emptyList(),
                history = emptyList(),
                journal = emptyList(),
                input = "",
                isStreaming = false,
                thinkingEnabled = reasoningEffort.enablesReasoning,
                reasoningEffort = reasoningEffort,
            )

        fun newConversationId(): String = "conv-${UUID.randomUUID()}"
    }
}

internal data class MessageRevisionImpact(
    val laterTurnCount: Int,
)

private data class ContentMatchCacheEntry(
    val query: String,
    val state: AgentChatHomeUiState,
    val matches: Boolean,
)

private fun AgentChatHomeUiState.canPrependMessageWindowAt(expectedStartIndex: Int): Boolean =
    isConversationLoaded && messageEdit == null && messageStartIndex == expectedStartIndex

private fun AgentChatHomeUiState.canReplaceMessageWindowOf(saved: AgentChatHomeUiState): Boolean =
    isConversationLoaded && !isStreaming && messageEdit == null &&
        messages === saved.messages && messageStartIndex == saved.messageStartIndex &&
        history === saved.history && journal === saved.journal && roleplayMessages == saved.roleplayMessages

private fun String.isReadOnlyExternalArchiveConversation(): Boolean =
    startsWith(AgentConversationIdentity.EXTERNAL_ARCHIVE_PREFIX)

private fun agentBooleanForUi(key: String): Boolean {
    return Prefs.isEnabled(key)
}
