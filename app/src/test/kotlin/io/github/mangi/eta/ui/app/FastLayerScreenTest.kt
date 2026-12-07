package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.agent.fastlane.FastStepStore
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
    }

    @After fun tearDown() {
        FastStepStore.useFileForTest(null)
        dir.deleteRecursively()
    }

    private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    @Test fun screenshots() {
        repeat(3) { FastStepStore.append(JSONObject().put("n", it)) }
        val totals = RuntimeDiagnostics.FastTotals(runs = 4, modelMs = 218_000, fastRounds = 31, fastModelMs = 141_000)
        listOf(
            Triple("light", false, totals),
            Triple("dark", true, totals),
            Triple("empty", false, null),
        ).forEach { (suffix, dark, stats) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("fast-layer-$suffix", dark = dark, deviceMode = false,
                act = { it.advance(30); seen = it.texts() }) {
                DeviceModeScreens.SettingsProviders { FastLayerScreen(onBack = {}, totals = { stats }) }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            val expected = if (stats == null) listOf("还没有数据") else listOf("最近 4 次运行", "218 秒", "31 轮", "141 秒（64%）")
            (expected + listOf("快手层（实验）", "记录操作步骤", "已记录 3 步")).forEach { e ->
                assertTrue("fast-layer-$suffix 缺少「$e」：$seen", seen.any { e in it })
            }
        }
    }
}
