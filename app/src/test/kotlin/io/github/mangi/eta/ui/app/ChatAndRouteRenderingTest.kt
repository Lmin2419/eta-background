package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.navigation.AppRoute
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 用真实入口核对各组路由、跨页返回和含已完成工作过程的聊天画面。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatAndRouteRenderingTest {
    @get:Rule val database = TestDatabaseRule()

    @Test fun eachRouteGroupOpensItsOwnPage() {
        PageCrawler.initEnvironment()
        for ((route, title) in listOf(
            AppRoute.Characters to R.string.character_library_title,
            AppRoute.Permissions to R.string.ui_permission_health_3048bb,
            AppRoute.SpeechSettings to R.string.speech_settings_title,
            AppRoute.LinuxEnvironment to R.string.ui_linux_tool_environment_314d22,
            AppRoute.ModelProviders to R.string.ui_model_provider_e8c7f5,
        )) {
            render({ AgentAppRoot(initialRoute = route) }) {
                awaitLabel(view.context.getString(title))
                // 角色库先显示标题，读库后才会把角色和新增卡片淡入列表。
                if (route == AppRoute.Characters) {
                    awaitLabel(view.context.getString(R.string.character_action_new))
                    advance(18)
                }
                capture("route-" + route.javaClass.simpleName)
            }
        }
    }

    @Test fun backFromBridgeSettingsReturnsToDesktopSchedules() {
        PageCrawler.initEnvironment()
        render({ AgentAppRoot(initialRoute = AppRoute.DesktopSchedules) }) {
            val offline = view.context.getString(R.string.desktop_schedule_offline)
            awaitLabel(offline)
            capture("route-schedules")
            click(awaitLabel(view.context.getString(R.string.desktop_configure)))
            awaitLabel(view.context.getString(R.string.desktop_settings_title))
            capture("route-bridge")
            click(awaitLabel(view.context.getString(R.string.action_back)))
            awaitLabel(offline)
            capture("route-schedules-return")
        }
    }

    @Test fun completedTurnShowsQuestionAndAnswerWithIntermediateWorkCollapsed() {
        PageCrawler.initEnvironment()
        val messages = DeviceModeScreens.processMessages
        val question = (messages.first() as UserMessageUi).content
        val answer = (messages.last() as AgentMessageUi).content
        val thinking = messages.filterIsInstance<ThinkingMessageUi>().first().content
        render({ DeviceModeScreens.SettingsProviders { DeviceModeScreens.Home(messages, "项目进度") } }) {
            awaitLabel(question)
            awaitLabel(answer)
            check(nodes().none { it.hasLabel(thinking) })
            capture("chat-finished-turn")
        }
    }

    private fun SemanticsNode.hasLabel(text: String) =
        config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } ||
            text in config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun Stage3TestPanel.awaitLabel(text: String): SemanticsNode {
        val deadline = System.nanoTime() + 15_000_000_000L
        do {
            advance(5)
            if (nodes().any { it.hasLabel(text) }) {
                advance(12)
                nodes().firstOrNull { it.hasLabel(text) }?.let { return it }
            }
        } while (System.nanoTime() < deadline)
        error("Missing label $text")
    }

    private fun render(content: @Composable () -> Unit, verify: Stage3TestPanel.() -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), blur = false, content = content)
        try {
            panel.verify()
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
