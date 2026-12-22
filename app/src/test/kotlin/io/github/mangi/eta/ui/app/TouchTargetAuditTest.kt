package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.ui.screens.tasks.TasksScreen
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TouchTargetAuditTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private fun audit(name: String, groupTitles: Set<String> = emptySet(), content: @Composable () -> Unit) {
        DeviceModeScreens.capture("touch-" + name, deviceMode = false, act = { panel ->
            panel.advance(12)
            val nodes = panel.nodes()
            val clicks = nodes.filter { it.config.contains(SemanticsActions.OnClick) && !it.boundsInRoot.isEmpty }
            assertTrue("$name has no visible controls", clicks.isNotEmpty())
            val errors = clicks.mapNotNull { node ->
                // Check the effective touch rectangle (Compose expands small glyphs).
                val box = node.touchBoundsInRoot
                val density = node.layoutInfo.density.density
                if (box.width + 1 >= 44 * density && box.height + 1 >= 44 * density) null
                else "${node.config}: ${box.width / density} x ${box.height / density} dp"
            }
            assertTrue("$name: ${errors.joinToString()}", errors.isEmpty())
            for (title in groupTitles) {
                assertTrue("$name missing heading $title", nodes.any { node ->
                    node.config.contains(SemanticsProperties.Heading) &&
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title }
                })
            }
        }, content = content)
    }

    @Test fun home() = audit("home") { DeviceModeScreens.HomeWorkbench() }
    @Test fun conversation() = audit("chat") { DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "对话") }
    @Test fun desktop() = audit("desktop") { DeviceModeScreens.DesktopChat() }
    @Test fun settings() = audit("settings") { DeviceModeScreens.Settings() }
    /** 32 号：行都在二级页，逐页量；有组名的页面查组名仍是标题。 */
    @Test fun settingsCategories() = io.github.mangi.eta.ui.SettingsCategory.entries.filter { it.direct == null }.forEach { category ->
        val titles = when (category) {
            io.github.mangi.eta.ui.SettingsCategory.PhoneTasks -> setOf("提速", "运行时")
            io.github.mangi.eta.ui.SettingsCategory.Tools -> setOf("上网与图片", "扩展")
            else -> emptySet()
        }
        audit("settings-${category.name}", titles) {
            DeviceModeScreens.SettingsProviders {
                io.github.mangi.eta.ui.SettingsCategoryScreen(androidx.compose.ui.platform.LocalContext.current, category, {}, {})
            }
        }
    }
    @Test fun appearance() = audit("appearance", setOf("颜色与主题")) { DeviceModeScreens.Appearance() }
    @Test fun onboarding() = audit("onboarding") {
        val steps = listOf(
            io.github.mangi.eta.ui.app.hub.OnboardingStep("done", io.github.mangi.eta.R.string.onboarding_title,
                io.github.mangi.eta.R.string.onboarding_intro, io.github.mangi.eta.R.string.onboarding_finish, done = true),
            io.github.mangi.eta.ui.app.hub.OnboardingStep("todo", io.github.mangi.eta.R.string.onboarding_title,
                io.github.mangi.eta.R.string.onboarding_intro, io.github.mangi.eta.R.string.onboarding_finish, done = false),
        )
        DeviceModeScreens.SettingsProviders {
            io.github.mangi.eta.ui.app.hub.OnboardingScreen(steps, onStep = {}, onFinish = {}, onBack = {})
        }
    }
    @Test fun tasks() = audit("tasks") {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        TasksScreen(remember(context, scope) { CommonTasksStore(context, scope) }, {}, {}, {})
    }
}
