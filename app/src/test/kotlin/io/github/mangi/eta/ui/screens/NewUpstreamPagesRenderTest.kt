package io.github.mangi.eta.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.screens.imagegen.ImageGenGalleryScreen
import io.github.mangi.eta.ui.screens.imagegen.ImageGenSettingsScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTaskEditorScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTasksScreen
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PANG 按自己的样式重写的上游页面（定时任务、AI 生图）能在浅色 / 深色下正常画出来，
 * 编辑页点「触发时间」弹出的 COUI 2.1.0 时间滚轮也能画出来。截图在 build/reports/eta-stage3/。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewUpstreamPagesRenderTest {

    @Test
    fun scheduledAndImageGenPagesRenderInLightAndDark() = renderAll(tag = "", modes = listOf(false, true))

    /** 14.2：这些页面的文案改走三语资源后，简体中文界面要和改之前一致。 */
    @Test
    @Config(qualifiers = "b+zh+Hans-w411dp-h896dp-xhdpi")
    fun scheduledAndImageGenPagesRenderInSimplifiedChinese() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(context.getString(io.github.mangi.eta.R.string.scheduled_editor_section_schedule) == "运行时间")
        renderAll(tag = "zh-", modes = listOf(false))
    }

    private fun renderAll(tag: String, modes: List<Boolean>) {
        val context = RuntimeEnvironment.getApplication()
        AppStrings.init(context)
        SettingsDataStore.init(context)
        Prefs.initLocal(context)
        ProviderRepository.init(context)
        ScheduledTaskRepository.init(context)
        fun text(id: Int) = context.getString(id)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        try {
            for (dark in modes) {
                val suffix = tag + if (dark) "dark" else "light"
                render(activity.get(), dark, "scheduled-list-$suffix", text(io.github.mangi.eta.R.string.scheduled_quick_start)) {
                    ScheduledTasksScreen(onNavigate = {}, onBack = {})
                }
                render(
                    activity.get(), dark, "scheduled-editor-$suffix", text(io.github.mangi.eta.R.string.scheduled_editor_section_schedule),
                    tapAfter = text(io.github.mangi.eta.R.string.scheduled_editor_trigger_time),
                    expectAfterTap = text(io.github.mangi.eta.R.string.scheduled_editor_trigger_time),
                ) {
                    ScheduledTaskEditorScreen(taskId = null, presetId = "evening_briefing", onSaved = {}, onBack = {})
                }
                // C6：连上 Wi-Fi、收到通知两种触发，和「完成后接着做」。
                render(
                    activity.get(), dark, "scheduled-editor-wifi-$suffix", text(io.github.mangi.eta.R.string.scheduled_chain_then),
                    openChoices = true, tapAfter = text(io.github.mangi.eta.R.string.scheduled_trigger_wifi),
                    expectAfterTap = text(io.github.mangi.eta.R.string.scheduled_wifi_use_current),
                ) {
                    ScheduledTaskEditorScreen(taskId = null, presetId = "evening_briefing", onSaved = {}, onBack = {})
                }
                render(
                    activity.get(), dark, "scheduled-editor-notification-$suffix", text(io.github.mangi.eta.R.string.scheduled_editor_section_schedule),
                    openChoices = true, tapAfter = text(io.github.mangi.eta.R.string.scheduled_trigger_notification),
                    expectAfterTap = text(io.github.mangi.eta.R.string.scheduled_notification_access_missing),
                ) {
                    ScheduledTaskEditorScreen(taskId = null, presetId = "evening_briefing", onSaved = {}, onBack = {})
                }
                render(activity.get(), dark, "imagegen-settings-$suffix", text(io.github.mangi.eta.R.string.imagegen_enable_title)) {
                    ImageGenSettingsScreen(onBack = {}, onOpenGallery = {})
                }
                render(activity.get(), dark, "imagegen-gallery-$suffix", text(io.github.mangi.eta.R.string.imagegen_gallery_empty_title)) {
                    ImageGenGalleryScreen(onBack = {})
                }
            }
        } finally {
            activity.pause().stop().destroy()
        }
    }

    private fun render(
        activity: ComponentActivity,
        dark: Boolean,
        name: String,
        expect: String,
        tapAfter: String? = null,
        expectAfterTap: String? = null,
        openChoices: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        val panel = Stage3TestPanel(activity, dark = dark) {
            Providers { EtaAppOverlayHost { content() } }
        }
        try {
            panel.advance(60)
            // 页面里有在后台线程读数据的（生图设置、画廊），多等几轮真实时间。
            repeat(80) {
                if (panel.texts().any { expect in it }) return@repeat
                Thread.sleep(25)
                panel.advance(4)
            }
            val texts = panel.texts()
            assertTrue("$name 缺少「$expect」：$texts", texts.any { expect in it })
            panel.capture(name)
            if (openChoices) {
                val label = activity.getString(io.github.mangi.eta.R.string.scheduled_editor_section_schedule)
                val row = panel.nodes().last { node -> node.textValues().any { it == label } && node.boundsInRoot.width > 0f }
                panel.tapAt(row)
                panel.advance(60)
            }
            if (tapAfter != null) {
                // The overlay follows the page in the semantics tree. "Notification" also labels a delivery row.
                val matches = panel.nodes().filter { node -> node.textValues().any { it == tapAfter } && node.boundsInRoot.width > 0f }
                val node = (if (openChoices) matches.lastOrNull() else matches.firstOrNull())
                    ?: error("$name 找不到「$tapAfter」")
                if (openChoices) panel.click(node) else panel.tapAt(node)
                panel.advance(60)
                if (expectAfterTap != null) {
                    assertTrue("$name 点开后缺少「$expectAfterTap」：${panel.texts()}", panel.texts().count { expectAfterTap in it } >= 1)
                }
                panel.capture("$name-picker")
            }
        } finally {
            panel.close()
        }
    }

    @Composable
    private fun Providers(content: @Composable () -> Unit) {
        val appearance by AppearanceSettingsRepository.settingsFlow()
            .collectAsState(initial = io.github.mangi.eta.data.model.AppearanceSettings())
        CompositionLocalProvider(LocalAppearanceSettings provides appearance) { content() }
    }
}

private fun SemanticsNode.textValues(): List<String> =
    config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { it.textValues() }

private fun Stage3TestPanel.tapAt(node: SemanticsNode) {
    val center = node.boundsInRoot.center
    val down = android.os.SystemClock.uptimeMillis()
    touch(android.view.MotionEvent.ACTION_DOWN, center.x, center.y, down)
    advance(2)
    touch(android.view.MotionEvent.ACTION_UP, center.x, center.y, down)
}
