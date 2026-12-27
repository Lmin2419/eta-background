package io.github.mangi.eta.agent.scheduler

import io.github.mangi.eta.core.catchUnlessCancelled
import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.model.ScheduledTaskRun
import io.github.mangi.eta.data.repository.ScheduledTaskRepository

/**
 * C6 任务链：A 成功做完接着做 B（`ScheduledTask.thenTaskId`），一条链最多 [ScheduledTask.MAX_CHAIN_STEPS] 步。
 *
 * 去重靠**确定的运行 ID**：下一步的运行 ID 是 `chain-<上一步运行 ID>`。运行记录的开始写入是原子的、同一个 ID 只能开始一次
 * （[ScheduledTaskRepository.recordRunStarted]），所以重复回调、进程重启后补跑都不会把下一步跑两遍。
 * 只有上一步以成功终态落库（送达 / 无变化）才往下走；失败、超时、取消、跳过都停在那一步。
 */
internal object ScheduledTaskChains {
    private const val PREFIX = "chain-"
    /** 进程在「上一步落库」和「下一步开始」之间被杀时，开机 / 打开 App 后补跑多久以内的。 */
    private const val RESUME_WINDOW_MS = 2 * 60 * 60_000L

    fun nextRunId(runId: String): String = PREFIX + runId

    /** 这次运行在链里是第几步（从 1 开始）。 */
    fun stepOf(runId: String): Int {
        var step = 1
        var rest = runId
        while (rest.startsWith(PREFIX)) {
            step++
            rest = rest.removePrefix(PREFIX)
        }
        return step
    }

    /** 从 [startId] 顺着 thenTaskId 走出的整条链（含起点）；遇到环或缺失就停。 */
    fun chainFrom(startId: String, tasks: Map<String, ScheduledTask>): List<ScheduledTask> {
        val seen = LinkedHashSet<String>()
        var cursor: String? = startId
        while (cursor != null && seen.add(cursor)) {
            cursor = tasks[cursor]?.thenTaskId
        }
        return seen.mapNotNull { tasks[it] }
    }

    sealed interface LinkProblem {
        data object Self : LinkProblem
        data object Missing : LinkProblem
        data object Cycle : LinkProblem
        data object TooLong : LinkProblem
    }

    /**
     * 让 [taskId] 做完接着做 [thenId] 行不行。链的总长按「所有能走到 [taskId] 的前驱」加上后继一起算，
     * 中间插一步也不能让任何一条链超过上限。
     */
    fun checkLink(taskId: String, thenId: String?, tasks: Collection<ScheduledTask>): LinkProblem? {
        if (thenId.isNullOrBlank()) return null
        if (thenId == taskId) return LinkProblem.Self
        val byId = tasks.associateBy { it.id }
        if (thenId !in byId) return LinkProblem.Missing
        val after = chainFrom(thenId, byId.mapValues { (id, t) -> if (id == taskId) t.copy(thenTaskId = thenId) else t })
        if (after.any { it.id == taskId }) return LinkProblem.Cycle
        val before = longestLeadInto(taskId, byId)
        return if (before + 1 + after.size > ScheduledTask.MAX_CHAIN_STEPS) LinkProblem.TooLong else null
    }

    /** 有多少步排在 [taskId] 前面（取最长的一条前驱链）。 */
    private fun longestLeadInto(taskId: String, byId: Map<String, ScheduledTask>): Int {
        var longest = 0
        fun walk(id: String, depth: Int, visiting: Set<String>) {
            if (depth > longest) longest = depth
            byId.values.filter { it.thenTaskId == id && it.id !in visiting }.forEach { walk(it.id, depth + 1, visiting + it.id) }
        }
        walk(taskId, 0, setOf(taskId))
        return longest
    }

    fun problemText(context: Context, problem: LinkProblem): String = context.getString(when (problem) {
        LinkProblem.Self -> R.string.scheduled_chain_error_self
        LinkProblem.Missing -> R.string.scheduled_chain_error_missing
        LinkProblem.Cycle -> R.string.scheduled_chain_error_cycle
        LinkProblem.TooLong -> R.string.scheduled_chain_error_too_long
    }, ScheduledTask.MAX_CHAIN_STEPS)

    /** 下一步要不要跑、跑哪个（纯函数，方便测）。 */
    fun nextStep(task: ScheduledTask, run: ScheduledTaskRun, tasks: Map<String, ScheduledTask>): ScheduledTask? {
        if (!run.status.isSuccess) return null
        val nextId = task.thenTaskId ?: return null
        if (stepOf(run.id) >= ScheduledTask.MAX_CHAIN_STEPS) return null
        return tasks[nextId]?.takeIf { it.enabled && it.id != task.id }
    }

    /** 给下一步的提示：上一步叫什么、结果是什么（截短）。 */
    fun handoffText(context: Context, previous: ScheduledTask, run: ScheduledTaskRun): String =
        context.getString(R.string.scheduled_chain_handoff, previous.name, run.summary.take(300))

    /** 上一步成功落库后调用：接着拉起下一步。 */
    suspend fun onRunFinished(context: Context, task: ScheduledTask, run: ScheduledTaskRun) {
        val tasks = catchUnlessCancelled { ScheduledTaskRepository.allTasks(context) }.getOrElse { return }.associateBy { it.id }
        val next = nextStep(task, run, tasks) ?: return
        val started = ScheduledTaskRunner.triggerChained(context, next, nextRunId(run.id), handoffText(context, task, run))
        if (!started) AndroidAgentLogger.warn("Scheduled chain step not started: step=${stepOf(run.id) + 1}")
    }

    /** 开机、打开 App 时补跑：上一步成功落库、但下一步还没开始的（进程中途被杀）。 */
    suspend fun resumePending(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val all = catchUnlessCancelled { ScheduledTaskRepository.allTasks(context) }.getOrElse { return }
        val byId = all.associateBy { it.id }
        for (task in all.filter { it.thenTaskId != null }) {
            val runs = ScheduledTaskRepository.listRuns(task.id, 5, context)
            for (run in runs) {
                val finished = run.finishedAt ?: continue
                if (nowMs - finished > RESUME_WINDOW_MS) continue
                val next = nextStep(task, run, byId) ?: continue
                if (ScheduledTaskRepository.getRun(nextRunId(run.id), context) != null) continue
                ScheduledTaskRunner.triggerChained(context, next, nextRunId(run.id), handoffText(context, task, run))
            }
        }
    }
}
