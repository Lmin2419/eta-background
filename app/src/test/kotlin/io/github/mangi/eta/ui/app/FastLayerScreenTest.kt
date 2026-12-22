package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.agent.fastlane.FastReplay
import io.github.mangi.eta.agent.fastlane.FastReplayRunner
import io.github.mangi.eta.agent.fastlane.FastRoute
import io.github.mangi.eta.agent.fastlane.FastRouteStats
import io.github.mangi.eta.agent.fastlane.FastStepStore
import io.github.mangi.eta.agent.fastlane.LearnedRoutes
import io.github.mangi.eta.agent.fastlane.RouteTrail
import io.github.mangi.eta.agent.fastlane.LocalModels
import io.github.mangi.eta.agent.runtime.RuntimeDiagnostics
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.screens.fastlane.FastLayerScreen
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.MutableStateFlow

/** 回放页的固定样例：0.8B 已就绪、2B 下载中、一份回放结果。 */
internal object FastLayerFixtures {
    val models = MutableStateFlow<Map<String, LocalModels.State>>(mapOf(
        "qwen35-0.8b-q4_0" to LocalModels.State.Ready(507_154_688L),
        "qwen35-2b-q4_0" to LocalModels.State.Downloading(500_000_000L, 1_214_873_856L),
        LocalModels.IMPORTED_ID to LocalModels.State.Missing,
    ))
    val idle = MutableStateFlow<FastReplayRunner.State>(FastReplayRunner.State.Idle)
    val report = MutableStateFlow<FastReplay.Report?>(FastReplay.Report(
        model = "Qwen3.5 0.8B", steps = 80, covered = 62, notCovered = 14, notInTable = 4,
        medianMs = 420, p90Ms = 710, medianPromptTokens = 380, agreedTaskOnly = 36, agreedWithIntent = 46,
        thresholds = listOf(FastReplay.Threshold(0.9f, 25, 23), FastReplay.Threshold(0.7f, 34, 29), FastReplay.Threshold(0.5f, 43, 35)),
        finishedAt = 0L, withIntentText = 58, withPositions = 60, top3WithIntent = 55, matchPicked = 40, matchAgreed = 33,
    ))
}

/** 22 号方案「快手层（实验）」页面：最近运行的统计、记录开关、已记录条数。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "b+zh+Hans-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FastLayerScreenTest {
    private lateinit var dir: File

    @Before fun setUp() {
        DeviceModeScreens.initEnvironment()
        dir = Files.createTempDirectory("fastlane").toFile()
        FastStepStore.useFileForTest(File(dir, "steps.jsonl"))
        LearnedRoutes.useFileForTest(File(dir, "learned.json"))
        FastRouteStats.useFileForTest(File(dir, "routes.json"))
        io.github.mangi.eta.core.AppStrings.init(org.robolectric.RuntimeEnvironment.getApplication())
    }

    @After fun tearDown() {
        FastStepStore.useFileForTest(null)
        LearnedRoutes.useFileForTest(null)
        FastRouteStats.useFileForTest(null)
        dir.deleteRecursively()
    }

    private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    @Test fun screenshots() {
        repeat(3) { FastStepStore.append(JSONObject().put("n", it)) }
        val totals = RuntimeDiagnostics.FastTotals(runs = 4, modelMs = 218_000, fastRounds = 31, fastModelMs = 141_000)
        LearnedRoutes.save("用网易云放周杰伦的晴天", RouteTrail.Route(listOf(FastRoute.Step.Open("com.netease.cloudmusic"),
            FastRoute.Step.Tap("搜索框"), FastRoute.Step.Type(RouteTrail.TYPED), FastRoute.Step.Tap("搜索")), whole = false))
        LearnedRoutes.save("把蓝牙关了", RouteTrail.Route(listOf(FastRoute.Step.Open("com.android.settings"),
            FastRoute.Step.Tap("连接"), FastRoute.Step.Toggle("蓝牙", false)), whole = true))
        FastRouteStats.record(JSONObject("""{"completed":true,"steps_total":3,"done":[{"did":"open"},{"did":"tap"},{"did":"tap"}]}"""))
        FastRouteStats.record(JSONObject("""{"completed":false,"steps_total":3,"reason":"NOT_FOUND","done":[{"did":"open"}]}"""))
        listOf(
            Triple("light", false, totals),
            Triple("dark", true, totals),
            Triple("empty", false, null),
        ).forEach { (suffix, dark, stats) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("fast-layer-$suffix", dark = dark, deviceMode = false,
                act = { it.advance(30); seen = it.texts() }) {
                DeviceModeScreens.SettingsProviders {
                    FastLayerScreen(onBack = {}, totals = { stats }, nativeAvailable = true, modelStates = FastLayerFixtures.models,
                        replayState = FastLayerFixtures.idle, replayReport = FastLayerFixtures.report)
                }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            val expected = if (stats == null) listOf("还没有数据") else listOf("最近 4 次运行", "218 秒", "31 轮", "141 秒（64%）")
            (expected + listOf("快手层（实验）", "按路线操作", "用了 2 次", "屏幕上找不到那个名字", "把蓝牙关了", "连接 › 蓝牙（关）", "只记了前半段")).forEach { e ->
                assertTrue("fast-layer-$suffix 缺少「$e」：$seen", seen.any { e in it })
            }
        }
    }
}

/** 页面下半部分：本地模型、离线回放和上次回放结果（高屏一次截全）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "b+zh+Hans-w411dp-h2000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FastLayerReplayScreenTest {
    private lateinit var dir: File

    @Before fun setUp() {
        DeviceModeScreens.initEnvironment()
        dir = Files.createTempDirectory("fastlane").toFile()
        FastStepStore.useFileForTest(File(dir, "steps.jsonl"))
    }

    @After fun tearDown() {
        FastStepStore.useFileForTest(null)
        dir.deleteRecursively()
    }

    @Test fun screenshots() {
        repeat(80) { FastStepStore.append(JSONObject().put("n", it)) }
        listOf("light" to false, "dark" to true).forEach { (suffix, dark) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("fast-layer-replay-$suffix", dark = dark, deviceMode = false,
                act = { it.advance(30); seen = it.nodes().flatMap { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text }
                } }) {
                DeviceModeScreens.SettingsProviders {
                    FastLayerScreen(onBack = {}, totals = { null }, nativeAvailable = true, modelStates = FastLayerFixtures.models,
                        replayState = FastLayerFixtures.idle, replayReport = FastLayerFixtures.report)
                }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            listOf(
                "本地模型", "Qwen3.5 0.8B", "已就绪", "回放用这个", "Qwen3.5 2B", "正在下载 41%", "从文件导入",
                "开始回放", "最多 100 步", "上次回放结果", "回放 80 步，其中 62 步能交给小模型", "中位 0.4 秒", "前三名里：89%", "其中 83% 一样", "带元素位置的步 60 / 62",
                "只给任务：58%", "一样", "把握不低于 90% 时接手：能接 40% 的步，其中 92% 一样", "复制结果",
            ).forEach { e -> assertTrue("fast-layer-replay-$suffix 缺少「$e」：$seen", seen.any { e in it }) }
        }
    }
}
