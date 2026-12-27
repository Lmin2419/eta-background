package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.ask.ScreenQuestion
import android.app.Application
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.mangi.eta.agent.terminal.DetachedTaskSupervisor
import io.github.mangi.eta.agent.terminal.LinuxEnvironmentPaths
import io.github.mangi.eta.agent.terminal.LinuxPackageProfiles
import io.github.mangi.eta.agent.terminal.SharedFolderMounts
import io.github.mangi.eta.agent.terminal.linuxPackageProfileReady
import io.github.mangi.eta.agent.terminal.terminalEnvironment
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.model.StartupConversationMode
import io.github.mangi.eta.data.repository.LinuxEnvironmentSettingsRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Activity 级状态所有者；配置变更只重建 UI，不替换正在运行的 Agent 会话。
 *
 * 先打开哪个对话（28.3，跟上游 c2c3a306）：
 * - 真冷启动（SavedStateHandle 里没有快照）：按设置「启动时进入」；
 * - 系统在后台杀掉进程后恢复（带回快照）：回到被杀前那个对话或空对话，不丢现场。
 */
internal class AgentAppViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle?,
    private val loadConversations: suspend () -> AgentConversationStore.Snapshot,
) : AndroidViewModel(application) {
    constructor(
        application: Application,
        loadConversations: suspend () -> AgentConversationStore.Snapshot,
    ) : this(application, null, loadConversations)

    constructor(application: Application, savedStateHandle: SavedStateHandle) : this(
        application,
        savedStateHandle,
        {
            val selection = resolveStartupConversationSelection(
                savedSession = savedStateHandle.get<Bundle>(KEY_SESSION_STATE),
                startupMode = RuntimeConfigRepository.cachedStartupConversationMode()
                    ?: runCatching { RuntimeConfigRepository.startupConversationMode() }
                        .getOrDefault(StartupConversationMode.DEFAULT),
            )
            AgentConversationStore.loadAsync(application, selection)
        },
    )

    var state by mutableStateOf<AgentAppState?>(null)
        private set
    var conversationStartupFailed by mutableStateOf(false)
        private set
    private var conversationStartupJob: Job? = null

    val skills = AgentSkillsStore(application, viewModelScope)
    val memory = AgentMemoryStore(application, viewModelScope)
    val commonTasks = CommonTasksStore(application, viewModelScope)
    val permissionHealth = PermissionHealthStore(application, viewModelScope)
    private val terminalHost = TerminalSessionHost.get(application)
    val terminalStore = terminalHost.terminal
    val consoleStore = terminalHost.console
    init {
        ScreenQuestion(application, viewModelScope) {
            state?.hasRunningTaskForCapture != false
        }.start()
        savedStateHandle?.setSavedStateProvider(KEY_SESSION_STATE) {
            val current = state
            if (current == null) {
                // 还没加载完就被要求保存：沿用上一份快照；没有就标成「未决」，恢复时按设置走。
                savedStateHandle.get<Bundle>(KEY_SESSION_STATE)
                    ?: Bundle().apply { putBoolean(KEY_UNRESOLVED, true) }
            } else {
                Bundle().apply {
                    putString(KEY_SELECTED_CONVERSATION_ID, current.conversationPaneState.selectedConversationId)
                }
            }
        }
        loadInitialConversations()
    }

    fun loadInitialConversations() {
        if (state != null || conversationStartupJob?.isActive == true) return
        conversationStartupFailed = false
        conversationStartupJob = viewModelScope.launch {
            try {
                val snapshot = loadConversations()
                state = AgentAppState(getApplication(), viewModelScope, snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Agent initial conversation load failed: type=${failure.safeLogType()}")
                conversationStartupFailed = true
            }
        }
    }

    companion object {
        internal const val KEY_SESSION_STATE = "eta_conversation_session_state"
        internal const val KEY_SELECTED_CONVERSATION_ID = "selected_conversation_id"
        internal const val KEY_UNRESOLVED = "unresolved"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                AgentAppViewModel(checkNotNull(this[APPLICATION_KEY]), createSavedStateHandle())
            }
        }
    }
}

internal fun resolveStartupConversationSelection(
    savedSession: Bundle?,
    startupMode: StartupConversationMode,
): AgentConversationStore.InitialSelection {
    if (savedSession != null && !savedSession.getBoolean(AgentAppViewModel.KEY_UNRESOLVED, false)) {
        val restoredId = savedSession.getString(AgentAppViewModel.KEY_SELECTED_CONVERSATION_ID)
            ?.takeIf(String::isNotBlank)
        return if (restoredId != null) {
            AgentConversationStore.InitialSelection.Specific(restoredId)
        } else {
            AgentConversationStore.InitialSelection.Blank
        }
    }
    return when (startupMode) {
        StartupConversationMode.NEW_CONVERSATION -> AgentConversationStore.InitialSelection.Blank
        StartupConversationMode.RESUME_LAST -> AgentConversationStore.InitialSelection.Persisted
    }
}
