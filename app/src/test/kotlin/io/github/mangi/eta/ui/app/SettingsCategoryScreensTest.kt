package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.ui.SettingsCategory
import io.github.mangi.eta.ui.SettingsCategoryScreen
import io.github.mangi.eta.ui.navigation.AppRoute
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 设置首页和每个二级页的截图（32 号方案）：浅色全出，深色和 200% 字号出首页和行最多的两页。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsCategoryScreensTest {
    @Before fun setUp() {
        DeviceModeScreens.initEnvironment()
        org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).declareActionUnbindable(io.github.mangi.eta.agent.runtime.AgentRuntimeWire.ACTION_BIND)
    }

    private fun shot(category: SettingsCategory, name: String, dark: Boolean = false, fontScale: Float = 1f) {
        val app = RuntimeEnvironment.getApplication()
        DeviceModeScreens.capture("settings-cat-${category.name}-$name", dark, fontScale, deviceMode = false, act = { panel ->
            panel.advance(20)
            val texts = panel.nodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
            assertTrue("$category title: $texts", app.getString(category.title) in texts)
            assertTrue("$category has rows: $texts", category.sections.flatMap { it.rows.toList() }.count { app.getString(it) in texts } >= 2)
        }) { DeviceModeScreens.SettingsProviders { SettingsCategoryScreen(app, category, {}, {}) } }.bitmap.recycle()
    }

    @Test fun everyCategoryLight() = SettingsCategory.entries.filter { it.direct == null }.forEach { shot(it, "light") }

    @Test fun darkAndLargeType() = listOf(SettingsCategory.Tools, SettingsCategory.PhoneTasks).forEach {
        shot(it, "dark", dark = true)
        shot(it, "font200", fontScale = 2f)
    }

    private fun home(name: String, dark: Boolean = false, fontScale: Float = 1f) =
        DeviceModeScreens.capture("settings-home-$name", dark, fontScale, deviceMode = false, act = { panel ->
            val label = RuntimeEnvironment.getApplication().getString(io.github.mangi.eta.R.string.hub_me_default_model)
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
            fun ready() = panel.nodes().any { node ->
                node.boundsInRoot.width > 0f && node.boundsInRoot.height > 0f &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
            }
            while (!ready() && System.nanoTime() < deadline) {
                panel.advance(3)
                Thread.sleep(5)
            }
            assertTrue("settings-home-$name: default model row not visible", ready())
        }) {
            AgentAppRoot(initialRoute = AppRoute.Settings)
        }.bitmap.recycle()

    @Test fun homeDarkAndLarge() { home("dark", dark = true); home("font200", fontScale = 2f) }

    @Test @Config(qualifiers = "zh-rCN-w800dp-h900dp-xhdpi") fun homeUnfolded() = home("unfolded")
}
