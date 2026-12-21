package io.github.mangi.eta

import androidx.compose.ui.graphics.Color
import io.github.mangi.eta.agent.voice.SpeechOssUpload
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import io.github.mangi.eta.agent.skill.SkillRuntime
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.terminal.TerminalRuntime
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.data.repository.LinuxEnvironmentSettingsRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.app.PredictiveBackController
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * 模块 UI 进程的 Application。
 *
 * 在进程启动时注册 [XposedServiceHelper] 监听器，框架会通过 XposedProvider 推送 binder，
 * 随后 UI 即可拿到 [XposedService] 写入 RemotePreferences，跨进程同步到各 hook 进程。
 *
 * UI 侧通过 [XposedService] 写入 RemotePreferences。
 */
class EtaApp : Application(), XposedServiceHelper.OnServiceListener {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val wallpaperAccent = MutableStateFlow<Color?>(null)

    interface ServiceStateListener {
        fun onServiceStateChanged(service: XposedService?)
    }

    override fun onCreate() {
        super.onCreate()
        val crashLog = io.github.mangi.eta.agent.runtime.LocalCrashLog(this)
        Thread.getDefaultUncaughtExceptionHandler()?.let { previous ->
            Thread.setDefaultUncaughtExceptionHandler(crashLog.fatalHandler(Application.getProcessName(), previous))
        }
        io.github.mangi.eta.agent.safety.ActionSafetySettings.init(this)
        io.github.mangi.eta.agent.safety.ActionTimeline.init(this)
        io.github.mangi.eta.agent.fastlane.FastStepStore.init(this)
        AppStrings.init(this)
        Prefs.initLocal(this)
        if (!AppProcessPolicy.shouldInitializeFullRuntime(Application.getProcessName(), packageName)) {
            return
        }
        applicationScope.launch { runCatching { crashLog.collectExits(this@EtaApp) } }
        TerminalRuntime.initialize(this)
        RootAccess.initialize(this)
        // 31.1 免 Root 通道（内置无线调试配对过，或开着 Shizuku）：无障碍被系统关掉了就用 WRITE_SECURE_SETTINGS 写回去。
        val shizukuOn = io.github.mangi.eta.agent.device.ShizukuAccess.enabled()
        if (shizukuOn || io.github.mangi.eta.config.Prefs.builtinAdbPaired()) applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                io.github.mangi.eta.agent.device.ShizukuAccess.healAccessibility(this@EtaApp)
                if (shizukuOn) io.github.mangi.eta.agent.device.ShizukuAccess.refresh(this@EtaApp)
            }
        }
        applicationScope.launch {
            // 上游 0e8657e6：先等 Root 探测结果。和探测抢跑会把查不到状态的 root 命令当成还在跑。
            RootAccess.awaitOrRetryIfPreviouslyGranted(this@EtaApp)
            TerminalRuntime.backgroundJobs(this@EtaApp).resume()
        }
        SettingsDataStore.init(this)
        // 「预测返回」开关已删（23 号第 12.2 节，跟系统）：以前关过的也恢复成系统默认，不然没有入口再打开。
        PredictiveBackController.apply(applicationInfo, true)
        wallpaperAccent.value = EtaGlow.systemAccent(this)
        applicationScope.launch {
            EtaGlow.observe(AppearanceSettingsRepository.settingsFlow(), wallpaperAccent)
        }
        applicationScope.launch { io.github.mangi.eta.ui.LauncherChatShortcuts.observe(this@EtaApp) }
        applicationScope.launch { io.github.mangi.eta.ui.widget.ChatWidgetUpdates.observe(this@EtaApp) }
        AgentMemoryRepository.init(this)
        ProviderRepository.init(this)
        McpServerRepository.init(this)
        // 本地 MCP 服务的设置在启动时读一次（上游 7195bf2a），设置页不再在组合里初始化。
        io.github.mangi.eta.agent.mcp.server.McpServerHostSettingsRepository.init(this)
        ScheduledTaskRepository.init(this)
        applicationScope.launch {
            runCatching {
                ScheduledTaskRepository.reconcileAfterRestartOrClockChange(
                    recomputeAllSchedules = false,
                    rescheduleAlarm = true,
                    context = this@EtaApp,
                )
                // C6：登记「连上 Wi-Fi 时」，补跑进程被杀时没接上的任务链下一步。
                io.github.mangi.eta.agent.scheduler.ScheduledTaskEvents.syncWifiWatch(this@EtaApp)
                io.github.mangi.eta.agent.scheduler.ScheduledTaskChains.resumePending(this@EtaApp)
            }.onFailure { throwable ->
                AndroidAgentLogger.warn(
                    "Scheduled task reconcile failed: type=${throwable.safeLogType()}"
                )
            }
        }
        XposedServiceHelper.registerListener(this)
        // 电脑同步打开且已配对时恢复常驻连接（独立于 PANG 本机任务）。
        applicationScope.launch { io.github.mangi.eta.agent.remote.DesktopLinkController.sync(this@EtaApp) }
        applicationScope.launch {
            try {
                SpeechOssUpload(this@EtaApp).retryPending(this@EtaApp)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                AndroidAgentLogger.warn("Eta speech cleanup unavailable: type=${error.javaClass.simpleName}")
            }
        }
        applicationScope.launch {
            LinuxEnvironmentSettingsRepository.initialize(this@EtaApp)
            runCatching {
                SkillRuntime.createIndexService(this@EtaApp).listInstalledSkills()
            }.onFailure { throwable ->
                AndroidAgentLogger.warn(
                    "Agent skill index prewarm failed: type=${throwable.safeLogType()}"
                )
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (AppProcessPolicy.shouldInitializeFullRuntime(Application.getProcessName(), packageName)) {
            wallpaperAccent.value = EtaGlow.systemAccent(this)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            BrowserSessionRegistry.releaseIdlePages()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        BrowserSessionRegistry.releaseIdlePages()
    }

    override fun onServiceBind(service: XposedService) {
        serviceInstance = service
        Prefs.reconcileAgentPreferences(service)
        dispatch(service)
    }

    override fun onServiceDied(service: XposedService) {
        // 只有当前持有的 service 死亡时才清空并派发 null；
        // 多 framework 场景下死掉的可能是已被替换的旧实例，无需影响 UI。
        if (serviceInstance === service) {
            serviceInstance = null
            dispatch(null)
        }
    }

    companion object {
        @Volatile
        var serviceInstance: XposedService? = null
            private set

        private val listeners = CopyOnWriteArraySet<ServiceStateListener>()
        private val mainHandler = Handler(Looper.getMainLooper())

        fun addServiceStateListener(listener: ServiceStateListener, notifyImmediately: Boolean) {
            listeners.add(listener)
            if (notifyImmediately) {
                dispatchTo(listener, serviceInstance)
            }
        }

        fun removeServiceStateListener(listener: ServiceStateListener) {
            listeners.remove(listener)
        }

        private fun dispatch(service: XposedService?) {
            listeners.forEach { dispatchTo(it, service) }
        }

        private fun dispatchTo(listener: ServiceStateListener, service: XposedService?) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                listener.onServiceStateChanged(service)
            } else {
                mainHandler.post {
                    if (listeners.contains(listener)) {
                        listener.onServiceStateChanged(service)
                    }
                }
            }
        }
    }
}
