package io.github.mangi.eta

import android.content.Context
import android.os.StrictMode
import android.util.Log
import io.github.mangi.eta.agent.device.ShizukuAccess
import io.github.mangi.eta.agent.mcp.server.McpServerHostSettingsRepository
import io.github.mangi.eta.agent.remote.DesktopLinkController
import io.github.mangi.eta.agent.runtime.LocalCrashLog
import io.github.mangi.eta.agent.safety.ActionSafetySettings
import io.github.mangi.eta.agent.safety.ActionTimeline
import io.github.mangi.eta.agent.scheduler.ScheduledTaskChains
import io.github.mangi.eta.agent.scheduler.ScheduledTaskEvents
import io.github.mangi.eta.core.compat.AppLanguage
import io.github.mangi.eta.data.db.ChunkMaintenance
import io.github.mangi.eta.ui.LauncherChatShortcuts
import io.github.mangi.eta.ui.widget.ChatWidgetUpdates
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.components.ChatImageCache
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
import io.github.mangi.eta.agent.runtime.StartupGuard
import io.github.mangi.eta.agent.runtime.StartupTrace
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
class EtaApp : Application(), XposedServiceHelper.OnServiceListener, androidx.work.Configuration.Provider {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    // The native orphan sweep uses job 36001. Leave it outside WorkManager's allocation.
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().setJobSchedulerJobIdRange(0, 35_999).build()

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val wallpaperAccent = MutableStateFlow<Color?>(null)

    interface ServiceStateListener {
        fun onServiceStateChanged(service: XposedService?)
    }

    override fun onCreate() {
        super.onCreate()
        val processName = Application.getProcessName()
        val mainProcess = AppProcessPolicy.shouldInitializeFullRuntime(processName, packageName)
        if (mainProcess) runCatching { AppLanguage.migrate(this) }
        val crashLog = LocalCrashLog(this)
        Thread.getDefaultUncaughtExceptionHandler()?.let { previous ->
            val record = crashLog.fatalHandler(processName, previous)
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                // 31.2：主进程刚启动就崩的次数（同步写盘），连着两次下回先进安全页。
                if (mainProcess) runCatching { StartupGuard.recordFatal() }
                record.uncaughtException(thread, error)
            }
        }
        // 31.2：读这一次要不要进安全模式（主进程才看）。要赶在其它初始化之前，安全模式下后台恢复整段不跑。
        val safeMode = mainProcess && StartupTrace.step("guard") { StartupGuard.begin(this) }
        if (BuildConfig.DEBUG && mainProcess) {
            val previous = StrictMode.getThreadPolicy()
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder(previous)
                .detectDiskReads().detectDiskWrites().detectNetwork().detectCustomSlowCalls()
                .penaltyListener(mainExecutor) { violation ->
                    Log.d("EtaStrict", violation.javaClass.simpleName)
                }.build())
        }
        StartupTrace.step("safety") {
            ActionSafetySettings.init(this)
            ActionTimeline.init(this)
            AppStrings.init(this)
        }
        StartupTrace.step("prefs") { Prefs.initLocal(this) }
        if (!mainProcess) {
            return
        }
        // 2026122204 删掉了快手层和本地小模型：把旧版留下的模型文件（可能有几百 MB 到 1GB 多）、步骤录制和路线记录清掉。
        applicationScope.launch {
            StartupTrace.awaitFirstFrameOrTimeout()
            runCatching { File(filesDir, "fastlane").deleteRecursively() }
        }
        applicationScope.launch {
            runCatching { crashLog.collectExits(this@EtaApp) }
            StartupGuard.markExitsCollected()
        }
        StartupTrace.step("terminal") { TerminalRuntime.initialize(this) }
        StartupTrace.step("root") { RootAccess.initialize(this) }
        StartupTrace.step("settings") { SettingsDataStore.init(this) }
        // 31.2：主界面第一帧要等外观设置读出来；这里先在后台读一遍，主界面创建时多半已经在内存里了。
        applicationScope.launch { runCatching { SettingsDataStore.settings() } }
        // 「预测返回」开关已删（23 号第 12.2 节，跟系统）：以前关过的也恢复成系统默认，不然没有入口再打开。
        PredictiveBackController.apply(applicationInfo, true)
        wallpaperAccent.value = EtaGlow.systemAccent(this)
        applicationScope.launch {
            EtaGlow.observe(AppearanceSettingsRepository.settingsFlow(), wallpaperAccent)
        }
        applicationScope.launch { LauncherChatShortcuts.observe(this@EtaApp) }
        applicationScope.launch { ChatWidgetUpdates.observe(this@EtaApp) }
        StartupTrace.step("repositories") {
            AgentMemoryRepository.init(this)
            ProviderRepository.init(this)
            McpServerRepository.init(this)
            // 本地 MCP 服务的设置在启动时读一次（上游 7195bf2a），设置页不再在组合里初始化。
            McpServerHostSettingsRepository.init(this)
            ScheduledTaskRepository.init(this)
        }
        StartupTrace.step("xposed") { XposedServiceHelper.registerListener(this) }
        if (!safeMode) startBackgroundRecovery()
        StartupTrace.applicationCreated()
    }

    private val backgroundRecoveryStarted = AtomicBoolean(false)

    /**
     * 进程起来后自动接上的后台工作：无障碍自愈、终端后台任务、定时任务对账和任务链补跑、电脑同步、
     * 语音上传重试、Linux 环境和技能索引预热。31.2：安全模式下先不跑，用户在安全页点「照常打开」后再跑。
     */
    internal fun startBackgroundRecovery() {
        if (!backgroundRecoveryStarted.compareAndSet(false, true)) return
        applicationScope.launch(Dispatchers.IO) {
            Prefs.retireLegacyDebugData(this@EtaApp)
        }
        applicationScope.launch {
            try { ChunkMaintenance.schedule(this@EtaApp) }
            catch (_: IllegalStateException) { AndroidAgentLogger.warn("Maintenance unavailable") }
        }
        // 31.1：一键全部开启过的手机，无障碍被系统关掉了就用 WRITE_SECURE_SETTINGS 写回去。
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                if (HarmonyContainer.active(this@EtaApp)) return@launch
                val shizukuOn = ShizukuAccess.enabled()
                ShizukuAccess.healAccessibility(this@EtaApp)
                if (shizukuOn) ShizukuAccess.refresh(this@EtaApp)
            }
        }
        applicationScope.launch {
            // 上游 0e8657e6：先等 Root 探测结果。和探测抢跑会把查不到状态的 root 命令当成还在跑。
            RootAccess.awaitOrRetryIfPreviouslyGranted(this@EtaApp)
            TerminalRuntime.backgroundJobs(this@EtaApp).resume()
        }
        applicationScope.launch {
            runCatching {
                ScheduledTaskRepository.reconcileAfterRestartOrClockChange(
                    recomputeAllSchedules = false,
                    rescheduleAlarm = true,
                    context = this@EtaApp,
                )
                // C6：登记「连上 Wi-Fi 时」，补跑进程被杀时没接上的任务链下一步。
                ScheduledTaskEvents.syncWifiWatch(this@EtaApp)
                ScheduledTaskChains.resumePending(this@EtaApp)
            }.onFailure { throwable ->
                AndroidAgentLogger.warn(
                    "Scheduled task reconcile failed: type=${throwable.safeLogType()}"
                )
            }
        }
        // 电脑同步打开且已配对时恢复常驻连接（独立于 PANG 本机任务）。
        applicationScope.launch { DesktopLinkController.sync(this@EtaApp) }
        applicationScope.launch {
            try {
                SpeechOssUpload(this@EtaApp).retryPending(this@EtaApp)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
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
        if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) ChatImageCache.clear()
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            ChatImageCache.clear()
            BrowserSessionRegistry.releaseIdlePages()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ChatImageCache.clear()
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
