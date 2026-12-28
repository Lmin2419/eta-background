package io.github.mangi.eta.ui

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.drawable.toDrawable
import android.os.Build
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopLinkNav
import io.github.mangi.eta.core.compat.AppLanguage
import io.github.mangi.eta.ui.app.EtaRefreshRate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import android.app.UiModeManager
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import io.github.mangi.eta.agent.mcp.server.EtaMcpServerHost
import io.github.mangi.eta.agent.overlay.PhoneSystemQuestion
import io.github.mangi.eta.agent.runtime.AgentRuntimeService
import io.github.mangi.eta.agent.runtime.StartupGuard
import io.github.mangi.eta.agent.runtime.StartupTrace
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.AgentAppRoot
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.PredictiveBackController
import io.github.mangi.eta.ui.app.installStartupSplash
import io.github.mangi.eta.ui.screens.mcp.McpHostTouchGuard
import java.util.Collections
import java.util.IdentityHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.configuration(base)?.let(::applyOverrideConfiguration)
    }

    internal var chatKeyboardActions: Map<Int, Pair<String, () -> Unit>> = emptyMap()
    // Let the focused view (notably the terminal) process Escape first.
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && event.hasNoModifiers() && !event.isCanceled &&
            onBackPressedDispatcher.hasEnabledCallbacks()) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        val action = chatKeyboardActions[keyCode]?.second
        if (action != null && event.hasModifiers(KeyEvent.META_CTRL_ON)) {
            if (event.repeatCount == 0) action()
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }
    override fun onProvideKeyboardShortcuts(groups: MutableList<KeyboardShortcutGroup>,
        menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(groups, menu, deviceId)
        if (chatKeyboardActions.isNotEmpty()) groups += KeyboardShortcutGroup(getString(io.github.mangi.eta.R.string.hub_tab_chat),
            chatKeyboardActions.map { (key, entry) -> KeyboardShortcutInfo(entry.first, key, KeyEvent.META_CTRL_ON) })
    }

    private var launchRequests by mutableStateOf(MainActivityLaunchRequests())
    private var safeMode by mutableStateOf(StartupGuard.safeMode)
    private var appliedPredictiveBackEnabled = true
    private var latestResolvedDarkMode: Boolean? = null

    /** 31.2 安全页上点「照常打开」：接上后台恢复和本地 MCP 服务，进主界面。 */
    private fun leaveSafeMode() {
        StartupGuard.leaveSafeMode()
        StartupGuard.markAllSeen()
        (application as? EtaApp)?.startBackgroundRecovery()
        lifecycleScope.launch(Dispatchers.IO) { EtaMcpServerHost.applySettings(applicationContext) }
        safeMode = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StartupTrace.activityCreated()
        com.eta.shadow.ShadowNotice.handleHandoverIntent(intent) // etax: 通知点击 → 移回主屏
        AndroidAgentLogger.info("Agent UI created: task=$taskId restored=${savedInstanceState != null}")
        var contentReady = false
        installStartupSplash(isContentReady = { contentReady }, onFirstFrame = { StartupTrace.firstFrame(this) })
        enableEdgeToEdge()
        if (savedInstanceState == null) DesktopLinkNav.accept(intent)
        launchRequests = MainActivityLaunchRequests.restore(savedInstanceState, intent)
        lifecycleScope.launch {
            val initialAppearance = AppearanceSettingsRepository.settings()
            appliedPredictiveBackEnabled = true
            setContent {
                val appearance by remember { AppearanceSettingsRepository.settingsFlow() }
                    .collectAsState(initial = initialAppearance)

                LaunchedEffect(appearance.themeMode) {
                    updateApplicationNightMode(appearance.themeMode)
                }


                AgentAppTheme(
                    appearance = appearance,
                    applyInterfaceScale = true,
                    onResolvedDarkModeChange = ::updateSystemBars,
                ) {
                    EtaRefreshRate.Apply()
                    // 31.2：刚打开就连着崩了几次，先停在安全页，用户点「照常打开」再进主界面。
                    if (safeMode) {
                        SafeModeScreen(crashes = StartupGuard.earlyCrashes, onContinue = ::leaveSafeMode,
                            onLeave = { moveTaskToBack(true) })
                        return@AgentAppTheme
                    }
                    AgentAppRoot(
                        requestedCommonTask = launchRequests.commonTask,
                        onCommonTaskConsumed = { requestId ->
                            if (launchRequests.commonTask?.requestId != requestId) {
                                false
                            } else {
                                launchRequests = launchRequests.consumeCommonTask(requestId)
                                if (intent?.action == ACTION_RUN_COMMON_TASK) intent?.action = null
                                true
                            }
                        },
                        assistantConversationKey = launchRequests.assistantConversationKey,
                        requestedConversationId = launchRequests.conversationId,
                        composeReply = launchRequests.composeReply,
                        newChat = launchRequests.newChat,
                        onNewChatOpened = {
                            launchRequests = launchRequests.copy(newChat = false, composeReply = false)
                            intent?.action = null
                        },
                        onRequestedConversationOpened = {
                            launchRequests = launchRequests.copy(conversationId = null, composeReply = false)
                            intent?.action = null
                        },
                        requestedArchivedConversation = launchRequests.archivedConversation,
                        onArchivedConversationOpened = {
                            launchRequests = launchRequests.copy(archivedConversation = null)
                            intent?.action = null
                        },
                        requestedScheduledTaskId = launchRequests.scheduledTaskId,
                        onScheduledTaskOpened = {
                            launchRequests = launchRequests.copy(scheduledTaskId = null)
                            intent?.action = null
                        },
                        sharedContent = launchRequests.sharedContent,
                        onSharedContentAccepted = {
                            launchRequests = launchRequests.copy(sharedContent = null)
                            intent?.action = null
                        },
                        openSpeechSettings = launchRequests.speechSettings,
                        openTerminal = launchRequests.terminal,
                        openMcpServerHost = launchRequests.mcpServerHost,
                        onTerminalOpened = {
                            launchRequests = launchRequests.copy(terminal = false)
                            intent?.action = null
                        },
                        onSpeechSettingsOpened = {
                            launchRequests = launchRequests.copy(speechSettings = false)
                            intent?.action = null
                        },
                        openIslandCalibration = launchRequests.islandCalibration,
                        onIslandCalibrationOpened = {
                            launchRequests = launchRequests.copy(islandCalibration = false)
                            intent?.action = null
                        },
                        openPoker = launchRequests.poker,
                        onPokerOpened = {
                            launchRequests = launchRequests.copy(poker = false)
                            intent?.action = null
                        },
                        onMcpServerHostOpened = {
                            launchRequests = launchRequests.copy(mcpServerHost = false)
                            intent?.action = null
                        },
                        onAssistantConversationOpened = { opened ->
                            launchRequests = launchRequests.copy(assistantConversationKey = null)
                            intent?.action = null
                            if (opened) {
                                EtaAssistantOverlayService.notifyHandoffReady(this@MainActivity)
                            }
                        },
                    )
                    PhoneSystemQuestion.AtLaunch()
                }
            }
            contentReady = true
        }
    }

    override fun onStart() {
        super.onStart()
        LauncherChatShortcuts.onForeground()
        startedInstances.add(this)
        isInForeground = true
        AgentRuntimeService.onEtaUiVisibilityChanged()
        DesktopBridge.setBackground(false)
        // 已启用的 Eta MCP 服务在进程重建后于前台恢复；前台服务不能从后台启动。安全模式下等「照常打开」再恢复。
        if (!StartupGuard.safeMode) lifecycleScope.launch(Dispatchers.IO) {
            EtaMcpServerHost.applySettings(applicationContext)
        }
    }

    override fun onStop() {
        startedInstances.remove(this)
        isInForeground = startedInstances.isNotEmpty() || isChangingConfigurations
        AgentRuntimeService.onEtaUiVisibilityChanged()
        if (!isInForeground) DesktopBridge.setBackground(true)
        super.onStop()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean =
        McpHostTouchGuard.blocks(ev) || super.dispatchTouchEvent(ev)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        com.eta.shadow.ShadowNotice.handleHandoverIntent(intent) // etax
        val fromLauncher = intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)
        AndroidAgentLogger.info("Agent UI new intent: task=$taskId launcher=$fromLauncher")
        setIntent(intent)
        DesktopLinkNav.accept(intent)
        launchRequests = launchRequests.accept(intent)
    }

    override fun onDestroy() {
        startedInstances.remove(this)
        isInForeground = startedInstances.isNotEmpty() || isChangingConfigurations
        AndroidAgentLogger.info(
            "Agent UI destroyed: task=$taskId changing_configuration=$isChangingConfigurations finishing=$isFinishing",
        )
        super.onDestroy()
    }

    // 28.3（跟上游 49200eec）：深浅色变化由本页自己接住（清单里 configChanges="uiMode"），不再整页重建；
    // 回到前台或拿到焦点时把系统栏颜色补一次，免得某些 ROM 切换期间还原成旧样式。
    override fun onResume() {
        super.onResume()
        latestResolvedDarkMode?.let(::updateSystemBars)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) latestResolvedDarkMode?.let(::updateSystemBars)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        launchRequests.saveTo(outState)
        super.onSaveInstanceState(outState)
    }

    // 和上游不同，这里保留应用级夜间模式：冷启动的启动画面、浏览器、后台服务读到的深浅色都跟设置一致。
    // 本页已接住 uiMode 变化，所以切换时只回调 onConfigurationChanged，不再整页重建。
    private fun updateApplicationNightMode(themeMode: AppearanceThemeMode) {
        val mode = when (themeMode) {
            AppearanceThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            AppearanceThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
            // 应用级 AUTO 清除夜间模式覆盖，恢复跟随系统。
            AppearanceThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        }
        if (Build.VERSION.SDK_INT >= 31) getSystemService(UiModeManager::class.java).setApplicationNightMode(mode)
    }

    private fun updateSystemBars(isDark: Boolean) {
        latestResolvedDarkMode = isDark
        // 不重建就不会重新套主题，窗口底色要自己跟着换（转场、键盘动画时露出来的那一圈）。
        window.setBackgroundDrawable((if (isDark) 0xFF1F1E1D.toInt() else Color.WHITE).toDrawable())
        val style = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                scrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
            )
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
        window.decorView.post {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    companion object {
        private val startedInstances = Collections.newSetFromMap(IdentityHashMap<MainActivity, Boolean>())

        private val foregroundState = MutableStateFlow(false)

        /** PANG 正显示在屏幕上。电脑任务的悬浮胶囊跟着它收起：App 里已经有同一条任务，不再叠一个（2026122206）。 */
        internal val foreground: StateFlow<Boolean> get() = foregroundState

        internal var isInForeground: Boolean
            get() = foregroundState.value
            private set(value) { foregroundState.value = value }

        /** 从灵动岛的卡片打开「校正摄像头位置」。 */
        internal fun islandCalibrationIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_ISLAND_CALIBRATION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        const val ACTION_OPEN_TERMINAL = "io.github.mangi.eta.action.OPEN_TERMINAL"
        const val ACTION_RUN_COMMON_TASK = "io.github.mangi.eta.action.RUN_COMMON_TASK"
        const val EXTRA_COMMON_TASK_ID = "io.github.mangi.eta.extra.COMMON_TASK_ID"
        const val EXTRA_COMMON_TASK_TOKEN = "io.github.mangi.eta.extra.COMMON_TASK_TOKEN"
        const val ACTION_OPEN_ISLAND_CALIBRATION = "io.github.mangi.eta.action.OPEN_ISLAND_CALIBRATION"
        const val ACTION_OPEN_POKER = "io.github.mangi.eta.action.OPEN_POKER"
        const val ACTION_OPEN_MCP_SERVER_HOST = "io.github.mangi.eta.action.OPEN_MCP_SERVER_HOST"
        /** 运行浮层的结果卡片回到本体：App 发起的 run 带会话 ID，直接打开该会话。 */
        const val ACTION_NEW_CHAT = "io.github.mangi.eta.action.NEW_CHAT"
        const val ACTION_OPEN_CONVERSATION_ID = "io.github.mangi.eta.action.OPEN_CONVERSATION_ID"
        const val EXTRA_CONVERSATION_ID = "io.github.mangi.eta.extra.CONVERSATION_ID"
        const val EXTRA_COMPOSE_REPLY = "io.github.mangi.eta.extra.COMPOSE_REPLY"
        /** 系统助手等外部入口发起的 run 按来源与会话键归档，回到本体时打开对应的归档会话。 */
        const val ACTION_OPEN_ARCHIVED_CONVERSATION = "io.github.mangi.eta.action.OPEN_ARCHIVED_CONVERSATION"
        const val EXTRA_HANDOFF_SOURCE = "io.github.mangi.eta.extra.HANDOFF_SOURCE"
        const val EXTRA_CONVERSATION_KEY = "io.github.mangi.eta.extra.CONVERSATION_KEY"
        const val ACTION_OPEN_SCHEDULED_TASK_DETAIL = "io.github.mangi.eta.action.OPEN_SCHEDULED_TASK_DETAIL"
        const val EXTRA_SCHEDULED_TASK_ID = "io.github.mangi.eta.extra.SCHEDULED_TASK_ID"
    }
}
