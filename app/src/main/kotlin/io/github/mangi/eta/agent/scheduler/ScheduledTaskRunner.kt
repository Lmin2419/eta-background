package io.github.mangi.eta.agent.scheduler

import android.os.BatteryManager
import io.github.mangi.eta.core.catchUnlessCancelled
import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload
import io.github.mangi.eta.agent.runtime.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.model.ScheduledTaskDeliveryMode
import io.github.mangi.eta.data.model.ScheduledTaskRun
import io.github.mangi.eta.data.model.ScheduledTaskRunStatus
import io.github.mangi.eta.data.model.ScheduledTaskSessionMode
import io.github.mangi.eta.data.model.ScheduledTaskTriggerSource
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.MainActivity
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 定时任务执行协调器。
 *
 * - 统一承接精确闹钟到期触发与 UI/工具触发的「立即试跑」；
 * - 严格复用 [AgentRuntimeClient] / [AgentRuntimeService]，共享工具、权限、MCP、虚拟屏、归档与取消链路；
 * - 负责单任务防重入、Android Doze 10 秒窗口内的 FGS 与有界 WakeLock 接管、锁屏 GUI 守门、
 *   单次硬超时守护、连续失败熔断与结果通知。
 */
internal object ScheduledTaskRunner {
    private val alarmDispatch = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private data class ActiveExecution(
        val taskId: String,
        val runId: String,
        val job: Job,
        val timedOut: AtomicBoolean = AtomicBoolean(false),
        val userCancelled: AtomicBoolean = AtomicBoolean(false),
    )

    private val activeByTaskId = ConcurrentHashMap<String, ActiveExecution>()
    private val _activeTaskIds = MutableStateFlow<Set<String>>(emptySet())
    val activeTaskIds: StateFlow<Set<String>> = _activeTaskIds.asStateFlow()

    fun isTaskRunning(taskId: String): Boolean = activeByTaskId.containsKey(taskId)

    internal fun isRunActive(taskId: String, runId: String): Boolean = activeByTaskId[taskId]?.runId == runId

    /** 取消某个正在运行的定时任务，并同步通知 AgentRuntimeService 停止模型流与工具资源。 */
    fun cancelRunningTask(context: Context, taskId: String): Boolean {
        val active = activeByTaskId[taskId] ?: return false
        active.userCancelled.set(true)
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                AgentRuntimeClient(appContext, AndroidAgentLogger).cancelRun(active.runId)
            }
            active.job.cancel()
        }
        return true
    }

    /** 系统闹钟触发入口：扫描全部到期任务并按漏跑/安静时段策略调度，再立刻同步下一次闹钟。 */
    suspend fun onAlarmFired(context: Context) = alarmDispatch.withLock {
        val appContext = context.applicationContext
        val nowMs = System.currentTimeMillis()
        val dueTasks = ScheduledTaskRepository.dueTasks(nowMs, appContext)
        for (task in dueTasks) {
            val scheduledFor = task.nextRunAt ?: nowMs
            val decision = ScheduledTaskScheduleCalculator.evaluateMisfire(
                task = task,
                scheduledForAt = scheduledFor,
                nowMs = nowMs,
                alreadyRunning = isTaskRunning(task.id),
                charging = task.schedule.requiresCharging &&
                    appContext.getSystemService(BatteryManager::class.java)?.isCharging == true,
            )
            when (decision) {
                is ScheduledTaskScheduleCalculator.MisfireDecision.Skip -> {
                    recordSkipped(
                        context = appContext,
                        task = task,
                        triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
                        scheduledForAt = scheduledFor,
                        reason = decision.reason,
                    )
                }
                ScheduledTaskScheduleCalculator.MisfireDecision.RunNow -> {
                    launchExecution(
                        context = appContext,
                        task = task,
                        triggerSource = ScheduledTaskTriggerSource.SCHEDULE,
                        scheduledForAt = scheduledFor,
                        advanceSchedule = true,
                    )
                }
                ScheduledTaskScheduleCalculator.MisfireDecision.RunCatchUp -> {
                    launchExecution(
                        context = appContext,
                        task = task,
                        triggerSource = ScheduledTaskTriggerSource.MISFIRE_CATCHUP,
                        scheduledForAt = scheduledFor,
                        advanceSchedule = true,
                    )
                }
            }
        }
        ScheduledTaskAlarmScheduler.syncNextAlarm(appContext)
    }

    /** 立即试跑（不修改原计划排期，也不受安静时段限制）。 */
    suspend fun triggerManualRun(context: Context, taskId: String): ManualTriggerResult {
        val appContext = context.applicationContext
        val task = ScheduledTaskRepository.getTask(taskId, appContext)
            ?: return ManualTriggerResult.NotFound
        if (isTaskRunning(taskId)) {
            return ManualTriggerResult.AlreadyRunning
        }
        val launched = launchExecution(
            context = appContext,
            task = task,
            triggerSource = ScheduledTaskTriggerSource.MANUAL,
            scheduledForAt = null,
            advanceSchedule = false,
        )
        return if (launched) ManualTriggerResult.Started else ManualTriggerResult.AlreadyRunning
    }

    /**
     * C6 事件触发（Wi-Fi、通知）：[runId] 由事件决定（同一事件同一个 ID，重复回调只会开始一次）；
     * 冷却时间内、免打扰时段、要求充电但没在充电时静默不跑（事件可能很频繁，不往历史里堆「已跳过」）。
     */
    suspend fun triggerEvent(context: Context, task: ScheduledTask, runId: String, eventNote: String,
        nowMs: Long = System.currentTimeMillis()): Boolean {
        val appContext = context.applicationContext
        if (!task.enabled || !task.schedule.kind.isEvent) return false
        val cooldownMs = task.schedule.eventCooldownMinutes.coerceIn(0, 24 * 60) * 60_000L
        val last = task.lastRunAt
        if (last != null && cooldownMs > 0 && nowMs - last < cooldownMs) return false
        val zone = ScheduledTaskScheduleCalculator.resolveZone(task.schedule)
        if (ScheduledTaskScheduleCalculator.isInQuietHours(nowMs, task.quietHours, zone)) return false
        if (task.schedule.requiresCharging &&
            appContext.getSystemService(BatteryManager::class.java)?.isCharging != true) return false
        if (ScheduledTaskRepository.getRun(runId, appContext) != null) return false
        return launchExecution(appContext, task, ScheduledTaskTriggerSource.EVENT, scheduledForAt = null,
            advanceSchedule = false, runIdOverride = runId, promptNote = eventNote)
    }

    /** C6 任务链的下一步（[runId] = `chain-<上一步>`，见 [ScheduledTaskChains]）。 */
    suspend fun triggerChained(context: Context, task: ScheduledTask, runId: String, handoff: String): Boolean {
        val appContext = context.applicationContext
        if (!task.enabled) return false
        if (ScheduledTaskRepository.getRun(runId, appContext) != null) return false
        return launchExecution(appContext, task, ScheduledTaskTriggerSource.CHAIN, scheduledForAt = null,
            advanceSchedule = false, runIdOverride = runId, promptNote = handoff)
    }

    sealed interface ManualTriggerResult {
        data object Started : ManualTriggerResult
        data object AlreadyRunning : ManualTriggerResult
        data object NotFound : ManualTriggerResult
    }

    private suspend fun launchExecution(
        context: Context,
        task: ScheduledTask,
        triggerSource: ScheduledTaskTriggerSource,
        scheduledForAt: Long?,
        advanceSchedule: Boolean,
        runIdOverride: String? = null,
        promptNote: String? = null,
    ): Boolean {
        val startedAt = System.currentTimeMillis()
        val runId = runIdOverride ?: "sched-${UUID.randomUUID()}"

        // 若上次运行仍在进行，记为跳过并推进下次排期，防止重叠并发。
        if (activeByTaskId.containsKey(task.id)) {
            if (advanceSchedule) {
                recordSkipped(
                    context = context,
                    task = task,
                    triggerSource = triggerSource,
                    scheduledForAt = scheduledForAt,
                    reason = context.getString(R.string.scheduled_skip_overlap_running),
                )
            }
            return false
        }

        // 锁屏状态下保护物理主屏 GUI 任务：非手动触发、开启 GUI、无后台虚拟屏且锁屏时不硬闯。
        if (triggerSource != ScheduledTaskTriggerSource.MANUAL &&
            task.capabilities.guiTools &&
            shouldDeferLockedGuiTask(context, task)
        ) {
            val reason = context.getString(R.string.scheduled_skip_locked_gui_deferred)
            recordSkipped(
                context = context,
                task = task,
                triggerSource = triggerSource,
                scheduledForAt = scheduledForAt,
                reason = reason,
                advanceSchedule = advanceSchedule,
            )
            ScheduledTaskNotificationManager.notifyGuiReadyForUser(context, task, reason)
            return false
        }

        // 未开启「运行时显示进度通知」且设备具备免 FGS 后台网络豁免（电池无限制 / Root / 前台）时，
        // 跳过 AgentExecutionService，仅持有有界 WakeLock 与绑定服务，实现运行时 0 通知静默执行。
        val leaseId = "scheduled:$runId"
        lateinit var active: ActiveExecution
        val allowBoundFallback = RootAccess.isGranted
        val needForegroundLease = task.showRunningNotification || !canRunSilentlyWithoutForegroundService(context)
        if (needForegroundLease) {
            val fgsAcquired = AgentExecutionService.acquire(
                context = context,
                id = leaseId,
                allowBoundFallback = allowBoundFallback,
            ) {
                if (activeByTaskId[task.id]?.runId == runId) cancelRunningTask(context, task.id)
            }
            if (!fgsAcquired && !allowBoundFallback) {
                recordSkipped(
                    context = context,
                    task = task,
                    triggerSource = triggerSource,
                    scheduledForAt = scheduledForAt,
                    reason = context.getString(R.string.scheduled_skip_fgs_denied),
                    advanceSchedule = advanceSchedule,
                )
                return false
            }
        }

        val timeoutMs = task.timeoutSeconds.coerceIn(
            ScheduledTask.MIN_TIMEOUT_SECONDS,
            ScheduledTask.MAX_TIMEOUT_SECONDS,
        ) * 1000L
        val wakeLock = acquireBoundedWakeLock(context, timeoutMs + 30_000L)

        val startedRun = ScheduledTaskRun(
            id = runId,
            taskId = task.id,
            triggerSource = triggerSource,
            scheduledForAt = scheduledForAt,
            startedAt = startedAt,
            status = ScheduledTaskRunStatus.RUNNING,
            archiveConversationKey = when (task.sessionMode) {
                ScheduledTaskSessionMode.DEDICATED ->
                    task.dedicatedConversationKey?.takeIf { it.isNotBlank() } ?: "task-${task.id}"
                ScheduledTaskSessionMode.ISOLATED -> runId
            },
        )
        // 派发只等到认领事务提交，不等模型、工具或网络。事务完成前取消也要把已认领的一次记完。
        val claim = CompletableDeferred<Boolean>()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var claimed = false
            try {
                withContext(NonCancellable) {
                    claimed = ScheduledTaskRepository.recordRunStarted(startedRun, context)
                    claim.complete(claimed)
                }
                if (!claimed) return@launch
                ensureActive()
                executeInternal(context, task, startedRun, timeoutMs, active, promptNote)
            } catch (cancelled: CancellationException) {
                if (claimed) withContext(NonCancellable) {
                    ScheduledTaskRepository.recordRunFinished(
                        startedRun.copy(
                            finishedAt = System.currentTimeMillis(),
                            status = ScheduledTaskRunStatus.CANCELLED,
                            summary = context.getString(R.string.scheduled_run_cancelled_summary),
                        ),
                        advanceSchedule = false,
                        context = context,
                    )
                }
                throw cancelled
            } catch (failure: Throwable) {
                if (!claimed) {
                    AndroidAgentLogger.warn("Scheduled task claim failed: type=${failure.safeLogType()}")
                    return@launch
                }
                AndroidAgentLogger.warn("Scheduled task execution crashed: type=${failure.safeLogType()}")
                val finishedAt = System.currentTimeMillis()
                val reason = failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName
                val failedRun = ScheduledTaskRun(
                    id = runId,
                    taskId = task.id,
                    triggerSource = triggerSource,
                    scheduledForAt = scheduledForAt,
                    startedAt = startedAt,
                    finishedAt = finishedAt,
                    status = ScheduledTaskRunStatus.FAILED,
                    summary = reason.take(300),
                    notified = false,
                )
                val commit = ScheduledTaskRepository.recordRunFinished(
                    run = failedRun,
                    advanceSchedule = false,
                    nowMs = finishedAt,
                    context = context,
                )
                if (commit != null) {
                    ScheduledTaskNotificationManager.notifyFailureOrAutoDisabled(
                        context = context,
                        task = commit.task,
                        reason = commit.task.autoDisabledReason ?: reason,
                        autoDisabled = commit.autoDisabledNow,
                    )
                }
            }
        }
        active = ActiveExecution(taskId = task.id, runId = runId, job = job)
        job.invokeOnCompletion {
            claim.complete(false)
            if (activeByTaskId.remove(task.id, active)) {
                ScheduledTaskRunReportRegistry.clear(runId)
                publishActiveTasks()
            }
            if (needForegroundLease) AgentExecutionService.release(leaseId)
            releaseWakeLockSafely(wakeLock)
        }
        if (activeByTaskId.putIfAbsent(task.id, active) != null) {
            job.cancel()
            return false
        }
        publishActiveTasks()
        job.start()
        return claim.await()
    }

    private suspend fun executeInternal(
        context: Context,
        task: ScheduledTask,
        startedRun: ScheduledTaskRun,
        timeoutMs: Long,
        execution: ActiveExecution,
        promptNote: String?,
    ) {
        val runId = startedRun.id
        val triggerSource = startedRun.triggerSource
        val scheduledForAt = startedRun.scheduledForAt
        val startedAt = startedRun.startedAt
        val archiveKey = requireNotNull(startedRun.archiveConversationKey)
        // 事件、任务链把「为什么现在跑 / 上一步的结果」接在提示后面。
        val prompt = if (promptNote.isNullOrBlank()) task.prompt else task.prompt + "\n\n" + promptNote
        val baseModelConfig = resolveTaskModelConfig(task)
        if (baseModelConfig == null) {
            val finishedAt = System.currentTimeMillis()
            val message = context.getString(R.string.scheduled_error_no_model_configured)
            val failedRun = ScheduledTaskRun(
                id = runId,
                taskId = task.id,
                triggerSource = triggerSource,
                scheduledForAt = scheduledForAt,
                startedAt = startedAt,
                finishedAt = finishedAt,
                status = ScheduledTaskRunStatus.FAILED,
                summary = message,
                notified = false,
            )
            val commit = ScheduledTaskRepository.recordRunFinished(
                run = failedRun,
                advanceSchedule = false,
                nowMs = finishedAt,
                context = context,
            )
            if (commit != null) {
                ScheduledTaskNotificationManager.notifyFailureOrAutoDisabled(
                    context = context,
                    task = commit.task,
                    reason = commit.task.autoDisabledReason ?: message,
                    autoDisabled = commit.autoDisabledNow,
                )
            }
            return
        }

        val modelLabel = listOf(baseModelConfig.providerName, baseModelConfig.modelDisplayName.ifBlank { baseModelConfig.model })
            .filter { it.isNotBlank() }
            .joinToString(" / ")

        val runContext = ScheduledTaskRunContext(
            taskId = task.id,
            taskName = task.name,
            runId = runId,
            triggerSource = triggerSource,
            deliveryMode = task.deliveryMode,
            showRunningNotification = task.showRunningNotification,
            sessionMode = task.sessionMode,
            capabilities = task.capabilities,
            memo = task.memo,
            scheduledForAt = scheduledForAt,
            startedAt = startedAt,
        )
        val archivePayload = AgentExternalArchivePayload(
            userText = prompt,
            conversationKey = archiveKey,
            title = task.name.ifBlank { context.getString(R.string.route_scheduled_tasks) },
            thinkingEnabled = baseModelConfig.thinkingEnabled,
            reasoningEffort = baseModelConfig.effectiveReasoningEffort,
            adapterPayload = runContext.toAdapterPayload(),
        )
        val request = AgentRuntimeWire.RunRequest(
            runId = runId,
            prompt = prompt,
            images = emptyList(),
            config = baseModelConfig,
            handoff = AgentRuntimeWire.EntryHandoff(
                id = runId,
                source = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
                payload = archivePayload.toJson(),
                dismissEntrySurfaceOnForegroundOperation = false,
            ),
            modelSessionId = archiveKey,
        )

        // 硬超时看门狗：超出单次任务墙钟预算时主动取消 Runtime run，防止无限耗电或死循环。
        val watchdog = scope.launch {
            delay(timeoutMs)
            execution.timedOut.set(true)
            runCatching {
                AgentRuntimeClient(context, AndroidAgentLogger).cancelRun(runId)
            }
        }
        val runResult = try {
            AgentRuntimeClient(context, AndroidAgentLogger).run(request) { _ -> }
        } finally {
            watchdog.cancel()
        }

        val finishedAt = System.currentTimeMillis()
        val reported = ScheduledTaskRunReportRegistry.consume(runId)
        val timedOut = execution.timedOut.get()
        val userCancelled = execution.userCancelled.get()

        val (status, summary, shouldNotifySuccess) = when {
            timedOut -> Triple(
                ScheduledTaskRunStatus.TIMEOUT,
                context.getString(R.string.scheduled_run_timeout_summary, task.timeoutSeconds),
                false,
            )
            userCancelled -> Triple(
                ScheduledTaskRunStatus.CANCELLED,
                context.getString(R.string.scheduled_run_cancelled_summary),
                false,
            )
            !runResult.ok -> Triple(
                ScheduledTaskRunStatus.FAILED,
                runResult.error?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.scheduled_status_failed),
                false,
            )
            task.deliveryMode == ScheduledTaskDeliveryMode.ON_CHANGE &&
                reported?.outcome == ScheduledTaskReportedOutcome.Outcome.NO_CHANGE -> Triple(
                ScheduledTaskRunStatus.NO_CHANGE,
                reported.summary.ifBlank { context.getString(R.string.scheduled_run_no_change_summary) },
                false,
            )
            task.deliveryMode == ScheduledTaskDeliveryMode.SILENT -> Triple(
                ScheduledTaskRunStatus.NO_CHANGE,
                reported?.summary?.takeIf { it.isNotBlank() } ?: summarizeOutput(runResult.content),
                false,
            )
            else -> Triple(
                ScheduledTaskRunStatus.DELIVERED,
                reported?.summary?.takeIf { it.isNotBlank() } ?: summarizeOutput(runResult.content),
                true,
            )
        }

        val finalRun = ScheduledTaskRun(
            id = runId,
            taskId = task.id,
            triggerSource = triggerSource,
            scheduledForAt = scheduledForAt,
            startedAt = startedAt,
            finishedAt = finishedAt,
            status = status,
            summary = summary.take(300),
            notified = false,
            archiveConversationKey = archiveKey,
            modelLabel = modelLabel,
        )
        val notified = when {
            shouldNotifySuccess -> ScheduledTaskNotificationManager.notifyResult(
                context = context,
                task = task,
                run = finalRun,
                summaryText = summary,
            )
            status.countsAsFailure -> false // 失败通知在提交熔断判定后统一发送，避免连发两条。
            else -> false
        }

        val committedRun = finalRun.copy(notified = notified)
        val commit = ScheduledTaskRepository.recordRunFinished(
            run = committedRun,
            advanceSchedule = false,
            nowMs = finishedAt,
            context = context,
        )
        if (commit != null && status.countsAsFailure) {
            ScheduledTaskNotificationManager.notifyFailureOrAutoDisabled(
                context = context,
                task = commit.task,
                reason = commit.task.autoDisabledReason ?: summary,
                autoDisabled = commit.autoDisabledNow,
            )
        }
        // C6 任务链：成功落库后才接着拉起下一步（下一步的运行 ID 由这一步决定，重复调用只会开始一次）。
        if (commit != null && status.isSuccess) {
            catchUnlessCancelled { ScheduledTaskChains.onRunFinished(context, commit.task, committedRun) }
                .onFailure { AndroidAgentLogger.warn("Scheduled chain hand-off failed: ${it.javaClass.simpleName}") }
        }
    }

    private suspend fun recordSkipped(
        context: Context,
        task: ScheduledTask,
        triggerSource: ScheduledTaskTriggerSource,
        scheduledForAt: Long?,
        reason: String,
        advanceSchedule: Boolean = true,
    ) {
        val nowMs = System.currentTimeMillis()
        val skippedRun = ScheduledTaskRun(
            id = "sched-skip-${UUID.randomUUID()}",
            taskId = task.id,
            triggerSource = triggerSource,
            scheduledForAt = scheduledForAt,
            startedAt = nowMs,
            finishedAt = nowMs,
            status = ScheduledTaskRunStatus.SKIPPED,
            summary = reason,
            notified = false,
        )
        ScheduledTaskRepository.recordRunFinished(
            run = skippedRun,
            advanceSchedule = advanceSchedule,
            nowMs = nowMs,
            context = context,
        )
    }

    private suspend fun resolveTaskModelConfig(task: ScheduledTask): AgentModelClient.ModelConfig? {
        val base = RuntimeConfigRepository.runtimeConfigFor(task.modelId) ?: return null
        return applyTaskPolicyToModelConfig(
            base = base,
            task = task,
            defaultReasoningEffort = Prefs.defaultReasoningEffort(),
            globalBrowserTools = Prefs.isEnabled(Prefs.Keys.AGENT_BROWSER_TOOLS),
            globalTerminalTools = Prefs.isEnabled(Prefs.Keys.AGENT_TERMINAL_TOOLS),
            globalDeviceDirectTools = Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS),
            globalDeviceSensitiveReadTools = Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS),
            globalDeviceSensitiveActionTools = Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS),
            globalSubagentTools = Prefs.isEnabled(Prefs.Keys.AGENT_SUBAGENT_ENABLED),
        )
    }

    /**
     * 将单任务配置与全局用户开关取交集。
     *
     * `RuntimeConfigRepository.buildRuntimeConfig()` 不填充本地工具开关（使用 ModelConfig 构造默认值），
     * 因此这里必须显式以全局开关为基线再按任务能力裁剪，不能直接读取 `base` 的默认布尔值。
     */
    internal fun applyTaskPolicyToModelConfig(
        base: AgentModelClient.ModelConfig,
        task: ScheduledTask,
        defaultReasoningEffort: ReasoningEffort = Prefs.defaultReasoningEffort(),
        globalBrowserTools: Boolean,
        globalTerminalTools: Boolean,
        globalDeviceDirectTools: Boolean,
        globalDeviceSensitiveReadTools: Boolean,
        globalDeviceSensitiveActionTools: Boolean,
        globalSubagentTools: Boolean,
    ): AgentModelClient.ModelConfig {
        val requestedEffort = task.resolvedReasoningEffort ?: defaultReasoningEffort
        val capabilities = base.reasoningCapabilities
        val effort = when {
            capabilities != null -> capabilities.normalize(requestedEffort)
            requestedEffort == ReasoningEffort.OFF -> ReasoningEffort.OFF
            else -> base.effectiveReasoningEffort
        }
        return base.copy(
            thinkingEnabled = effort.enablesReasoning,
            reasoningEffort = effort,
            browserTools = globalBrowserTools && task.capabilities.browserTools,
            terminalTools = globalTerminalTools && task.capabilities.terminalTools,
            deviceDirectTools = globalDeviceDirectTools &&
                (task.capabilities.deviceReadTools || task.capabilities.deviceActionTools),
            deviceSensitiveReadTools = globalDeviceSensitiveReadTools && task.capabilities.deviceReadTools,
            deviceSensitiveActionTools = globalDeviceSensitiveActionTools && task.capabilities.deviceActionTools,
            subagentTools = globalSubagentTools,
        )
    }

    /**
     * 仅当设备处于锁屏状态，且这个任务不能走后台虚拟屏时，避免后台强闯物理主屏。
     * PANG 的后台虚拟屏靠 Root 引擎，主屏锁着也能操作，所以任务开着「后台虚拟屏」且有 Root 时照常执行。
     */
    private fun shouldDeferLockedGuiTask(context: Context, task: ScheduledTask): Boolean {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val isLocked = keyguard?.isKeyguardLocked == true
        if (!isLocked) return false
        return !canUseBackgroundScreen(task.capabilities.backgroundScreen, RootAccess.isGranted)
    }

    internal fun canUseBackgroundScreen(taskWantsBackground: Boolean, rootGranted: Boolean): Boolean =
        taskWantsBackground && rootGranted

    private fun summarizeOutput(raw: String): String {
        val normalized = raw
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("[#>*`]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return normalized.take(220).ifBlank {
            AppStrings.get(R.string.scheduled_run_completed_summary, "已完成执行")
        }
    }

    /**
     * 判断当前设备是否允许静默定时任务跳过前台执行服务：
     * 处于前台、已授权 Root，或已加入电池优化白名单（Doze 不在 10 秒后切断后台网络）时安全放行。
     */
    internal fun canRunSilentlyWithoutForegroundService(context: Context): Boolean =
        MainActivity.isInForeground ||
            RootAccess.isGranted ||
            ScheduledTaskHealthChecker.inspect(context).ignoringBatteryOptimizations

    private fun acquireBoundedWakeLock(context: Context, timeoutMs: Long): PowerManager.WakeLock? =
        runCatching {
            val pm = context.getSystemService(PowerManager::class.java) ?: return null
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Eta:ScheduledTaskRun").apply {
                setReferenceCounted(false)
                acquire(timeoutMs)
            }
        }.getOrNull()

    private fun releaseWakeLockSafely(wakeLock: PowerManager.WakeLock?) {
        if (wakeLock == null) return
        runCatching {
            if (wakeLock.isHeld) wakeLock.release()
        }
    }

    @Synchronized
    private fun publishActiveTasks() {
        _activeTaskIds.value = activeByTaskId.keys.toSet()
    }
}
