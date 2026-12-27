package io.github.mangi.eta.ui.app

import android.hardware.display.DisplayManager
import java.io.File
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.rememberPhoneSystem
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.assistant.PowerKeyAdapter
import io.github.mangi.eta.assistant.PowerKeyAdapterSettings
import java.util.concurrent.atomic.AtomicIntegerArray
import org.json.JSONArray
import org.json.JSONObject

/**
 * 界面刷新率。小米 HyperOS 的动态刷新率默认把第三方应用压在低档，点开组件时才临时提到高档，
 * 切档的那一下过渡会顿（OPPO 上没有这个限制）。打开后 PANG 的窗口固定请求屏幕最高刷新率
 * （同分辨率下最高的显示模式），离开 PANG 就交还系统。
 *
 * 纯血鸿蒙的卓易通里默认只有 60 帧（2026-12-26 用户反馈），也主动要。容器可能只报一种显示模式，
 * 所以再用另外两种说法各要一次；给不给由鸿蒙决定，实际多少帧见 [snapshot]。
 */
internal object EtaRefreshRate {
    private val hyperOs by lazy { PowerKeyAdapterSettings.detected() == PowerKeyAdapter.HYPEROS }

    /** 只在这两种系统上主动要，其他手机交给系统。23 号方案第 12.2 节删了「高刷新率」开关，以前存下的开 / 关不再生效。 */
    fun enabled(context: Context): Boolean = hyperOs || HarmonyContainer.active(context)

    internal data class Mode(val id: Int, val width: Int, val height: Int, val hz: Float)

    /** 同一分辨率下刷新率最高的显示模式；只有一种刷新率时为 null（不必指定）。 */
    internal fun preferredModeId(current: Mode, modes: List<Mode>): Int? {
        val sameSize = modes.filter { it.width == current.width && it.height == current.height }
        val best = sameSize.maxByOrNull { it.hz } ?: return null
        return best.id.takeIf { sameSize.any { mode -> mode.hz < best.hz - 1f } }
    }

    /** 容器只报 60 时照样按 120 要：报的不一定是屏幕真正能跑的。 */
    internal fun containerRate(modes: List<Mode>): Float = maxOf(120f, modes.maxOfOrNull { it.hz } ?: 0f)

    private fun Display.Mode.info() = Mode(modeId, physicalWidth, physicalHeight, refreshRate)

    @Composable
    fun Apply() {
        val view = LocalView.current
        // 折叠、换屏以后显示模式的编号会变，重新要一次。
        val configuration = LocalConfiguration.current
        val container = rememberPhoneSystem().harmony
        DisposableEffect(view, configuration, container) {
            val activity = view.context.findActivity()
            val window = activity?.window
            if (window == null || !enabled(view.context)) return@DisposableEffect onDispose { }
            val display = view.display ?: activity.display
            val modes = runCatching { display?.supportedModes?.map { it.info() } }.getOrNull().orEmpty()
            val target = runCatching { display?.mode?.info()?.let { preferredModeId(it, modes) } }.getOrNull() ?: 0
            val rate = if (container) containerRate(modes) else 0f
            val attributes = window.attributes
            val originalMode = attributes.preferredDisplayModeId
            val originalRate = attributes.preferredRefreshRate
            if (attributes.preferredDisplayModeId != target || attributes.preferredRefreshRate != rate) {
                attributes.preferredDisplayModeId = target
                // 指定了显示模式时系统不看这一项。
                attributes.preferredRefreshRate = rate
                window.attributes = attributes
            }
            val previous = if (container && Build.VERSION.SDK_INT >= 35) runCatching {
                val saved = window.isFrameRatePowerSavingsBalanced to view.requestedFrameRate
                window.setFrameRatePowerSavingsBalanced(false)
                view.requestedFrameRate = rate
                saved
            }.getOrNull() else null
            val watching = if (container) paceListener() else null
            if (watching != null) runCatching { window.addOnFrameMetricsAvailableListener(watching, Handler(Looper.getMainLooper())) }
            onDispose {
                if (watching != null) runCatching { window.removeOnFrameMetricsAvailableListener(watching) }
                if (previous != null && Build.VERSION.SDK_INT >= 35) runCatching {
                    window.setFrameRatePowerSavingsBalanced(previous.first)
                    view.requestedFrameRate = previous.second
                }
                if (target != originalMode || rate != originalRate) {
                    window.attributes = window.attributes.apply {
                        preferredDisplayModeId = originalMode
                        preferredRefreshRate = originalRate
                    }
                }
            }
        }
    }

    /** 连着画的两帧隔多久，归到 120 / 90 / 60 / 更慢四档。只数数，诊断报告里用来看容器到底给了多少帧。 */
    private val paces = AtomicIntegerArray(4)

    internal fun pace(gapNs: Long): Int? = when {
        gapNs <= 0 || gapNs > 100_000_000L -> null // 中间停过，不是连着画的。
        gapNs < 9_700_000L -> 0
        gapNs < 13_800_000L -> 1
        gapNs < 20_000_000L -> 2
        else -> 3
    }

    private val PHASES = listOf(
        "wait" to FrameMetrics.UNKNOWN_DELAY_DURATION, "input" to FrameMetrics.INPUT_HANDLING_DURATION,
        "animation" to FrameMetrics.ANIMATION_DURATION, "layout" to FrameMetrics.LAYOUT_MEASURE_DURATION,
        "draw" to FrameMetrics.DRAW_DURATION, "sync" to FrameMetrics.SYNC_DURATION,
        "commands" to FrameMetrics.COMMAND_ISSUE_DURATION, "swap" to FrameMetrics.SWAP_BUFFERS_DURATION,
    ) + if (Build.VERSION.SDK_INT >= 31) listOf("gpu" to FrameMetrics.GPU_DURATION) else emptyList()

    /** 赶不上 120 帧的那些帧，时间花在了哪一步：平均各多少毫秒。只留在诊断报告里。 */
    internal class SlowFrames(private val names: List<String>) {
        private val sums = LongArray(names.size)
        private var count = 0

        // 旧报告继续保留每个阶段的平均值。另按 60 Hz 预算逐帧归类，一帧只算一次。
        private val groups = names.map { name ->
            when (name) {
                "layout" -> 0
                "draw", "commands" -> 1
                "sync", "swap", "gpu" -> 2
                else -> 3
            }
        }.toIntArray()
        private val elapsed = LongArray(4)
        private val reasons = IntArray(5)
        private var samples = 0

        @Synchronized fun add(phases: LongArray, totalNs: Long) {
            if (totalNs <= 0) return
            samples++
            if (totalNs > 16_666_667L) {
                elapsed.fill(0)
                for (i in phases.indices) {
                    val group = groups[i]
                    val value = phases[i].coerceAtLeast(0)
                    // GPU 可以和提交、缓冲区交换并行，取较大值，避免把同一段时间算两次。
                    if (group == 2) elapsed[group] = maxOf(elapsed[group], value)
                    else elapsed[group] += value
                }
                var largest = 0L
                var reason = 4
                for (index in elapsed.indices) {
                    if (elapsed[index] > largest) {
                        reason = index
                        largest = elapsed[index]
                    }
                }
                reasons[reason]++
            }
            if (totalNs < 9_700_000L || totalNs > 1_000_000_000L) return
            count++
            phases.forEachIndexed { index, value -> sums[index] += value.coerceAtLeast(0) }
        }

        @Synchronized fun budget(): JSONObject = JSONObject()
            .put("samples", samples).put("overBudget", reasons.sum())
            .put("layout", reasons[0]).put("draw", reasons[1]).put("graphicsWait", reasons[2])
            .put("mainThread", reasons[3]).put("unattributed", reasons[4])

        @Synchronized fun json(): JSONObject = JSONObject().put("count", count).apply {
            if (count > 0) names.forEachIndexed { index, name -> put(name, sums[index] / count / 100_000 / 10.0) }
        }
    }

    private val slow = SlowFrames(PHASES.map { it.first })

    /** 系统有没有把代码提前编译好：没编译的话，每个页面第一次滑动都会慢一截。 */
    private fun compiledBytes(context: Context): Long = runCatching {
        File(File(context.applicationInfo.sourceDir).parentFile, "oat").walkTopDown().maxDepth(2)
            .filter { it.extension == "odex" }.sumOf { it.length() }
    }.getOrDefault(-1L)

    private fun paceListener(): Window.OnFrameMetricsAvailableListener {
        var last = 0L
        // 回调串行，复用缓冲区。赶得上的帧不逐项读取时间。
        val phases = LongArray(PHASES.size)
        return Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            val at = metrics.getMetric(FrameMetrics.VSYNC_TIMESTAMP)
            if (last != 0L) pace(at - last)?.let(paces::incrementAndGet)
            last = at
            val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            if (total >= 9_700_000L) {
                for (i in PHASES.indices) phases[i] = metrics.getMetric(PHASES[i].second)
            }
            slow.add(phases, total)
        }
    }

    /** 诊断报告用：容器报了哪些刷新率、现在是多少、实际按多少帧在画。 */
    fun snapshot(context: Context): JSONObject {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        return JSONObject()
            .put("requested", enabled(context))
            .put("current", display?.refreshRate?.toDouble() ?: 0.0)
            .put("modes", JSONArray(runCatching { display?.supportedModes?.map { "${it.physicalWidth}x${it.physicalHeight}@${it.refreshRate.toInt()}" } }
                .getOrNull().orEmpty()))
            .put("drawn", JSONObject().put("120", paces[0]).put("90", paces[1]).put("60", paces[2]).put("slower", paces[3]))
            .put("frameBudget60Hz", slow.budget().apply {
                put("summary", if (getInt("samples") == 0) context.getString(R.string.frame_budget_empty)
                    else context.getString(R.string.frame_budget_summary, getInt("samples"), getInt("overBudget"),
                        getInt("layout"), getInt("draw"), getInt("graphicsWait"), getInt("mainThread"), getInt("unattributed")))
            })
            .put("slowFrames", slow.json())
            .put("compiledBytes", compiledBytes(context))
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
