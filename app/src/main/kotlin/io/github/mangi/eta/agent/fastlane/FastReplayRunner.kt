package io.github.mangi.eta.agent.fastlane

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/** 离线回放在应用范围里跑：离开页面不停，结果存在 `files/fastlane/replay.json`（只有数字）。 */
internal object FastReplayRunner {
    /** 一次最多回放最近这么多步（每步两种条件各算一次）。 */
    const val MAX_STEPS = 100

    sealed interface State {
        data object Idle : State
        data object Loading : State
        data class Running(val done: Int, val total: Int) : State
        /** code：UNSUPPORTED_DEVICE、LOAD_FAILED、NO_MODEL、NO_STEPS 或原生层错误码 */
        data class Failed(val code: String) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var reportFile: File? = null
    private val mutableState = MutableStateFlow<State>(State.Idle)
    private val mutableReport = MutableStateFlow<FastReplay.Report?>(null)
    val state: StateFlow<State> get() = mutableState
    val report: StateFlow<FastReplay.Report?> get() = mutableReport

    fun init(context: Context) {
        if (reportFile != null) return
        val file = File(File(context.applicationContext.filesDir, "fastlane"), "replay.json")
        reportFile = file
        scope.launch {
            mutableReport.value = runCatching { FastReplay.Report.fromJson(JSONObject(file.readText())) }.getOrNull()
        }
    }

    @Synchronized
    fun start(model: File, modelTitle: String) {
        if (job?.isActive == true) return
        mutableState.value = State.Loading
        job = scope.launch {
            val steps = FastStepStore.steps().takeLast(MAX_STEPS)
            if (steps.isEmpty()) { mutableState.value = State.Failed("NO_STEPS"); return@launch }
            val scorer = try {
                LocalScorer.open(model)
            } catch (error: IllegalStateException) {
                mutableState.value = State.Failed(error.message ?: "LOAD_FAILED"); return@launch
            }
            try {
                val report = FastReplay(scorer).run(steps, modelTitle) { done, total -> mutableState.value = State.Running(done, total) }
                mutableReport.value = report
                reportFile?.let { file -> runCatching { file.parentFile?.mkdirs(); file.writeText(report.toJson().toString()) } }
                mutableState.value = State.Idle
            } catch (error: CancellationException) {
                mutableState.value = State.Idle
                throw error
            } catch (error: IllegalStateException) {
                mutableState.value = State.Failed(error.message ?: "SCORE_FAILED")
            } finally {
                scorer.close()
            }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        mutableState.value = State.Idle
    }

    fun clearReport() {
        mutableReport.value = null
        reportFile?.delete()
    }
}
