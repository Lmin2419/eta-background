package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.junit.After

/** 20 号方案 20.5：菜单、提示条、首次加载在各页长得一样。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FeedbackConsistencyTest {
    /** 建了活动的测试最后把主线程消息跑完，见 [flushMainLooperAfterTest]。 */
    @After fun flushMainLooper() = flushMainLooperAfterTest()

    private val ui = File("src/main/kotlin/io/github/mangi/eta/ui")
    private fun sources() = ui.walkTopDown().filter { it.isFile && it.extension == "kt" }

    /** 界面层不再直接弹系统 Toast（T12）：都走应用内提示条，App 在后台时它自己退回系统 Toast。 */
    @Test fun interfaceToastsGoThroughTheInAppToast() {
        val raw = sources().filter { it.name != "EtaToast.kt" && Regex("""(?<![\w.])(?:android\.widget\.)?Toast\.makeText\(""").containsMatchIn(it.readText()) }
            .map { it.relativeTo(ui).path }.toList()
        assertTrue("还在直接弹系统 Toast：$raw", raw.isEmpty())
    }

    @Test fun leavingForSettingsShowsTheHintEvenBeforeTheHostStops() {
        val context = RuntimeEnvironment.getApplication()
        EtaToastCenter.hostVisible(true)
        try {
            EtaToastCenter.show(context, R.string.copy_copied)
            val notice = requireNotNull(EtaToastCenter.current.value)
            assertEquals(context.getString(R.string.copy_copied), notice.text)
            EtaToastCenter.show(context, "settings hint", leavingApp = true)
            assertEquals("settings hint", ShadowToast.getTextOfLatestToast())
            assertEquals(notice, EtaToastCenter.current.value)
        } finally {
            EtaToastCenter.current.value?.let { EtaToastCenter.dismiss(it.id) }
            EtaToastCenter.hostVisible(false)
        }
    }

    /** 弹出菜单都是同一套玻璃小窗（T10）：不再用 Miuix 普通下拉菜单。 */
    @Test fun popupMenusUseTheGlassContextMenu() {
        val old = sources().filter { Regex("""\b(WindowListPopup|OverlayListPopup|DropdownImpl)\(""").containsMatchIn(it.readText()) }
            .map { it.relativeTo(ui).path }.toList()
        assertTrue("还在用旧下拉菜单：$old", old.isEmpty())
    }

    /** 列表页首次加载用骨架行（F6）。 */
    @Test fun listPagesLoadWithSkeletonRows() {
        val pages = listOf("screens/skills/AgentSkillsScreen.kt", "screens/characters/CharacterLibraryScreen.kt",
            "pages/providers/CommunityCatalogScreens.kt", "screens/terminal/WorkspaceScreen.kt",
            "screens/terminal/LinuxFilesScreen.kt", "screens/memory/AgentMemoryScreen.kt")
        val missing = pages.filter { "EtaListSkeleton(" !in File(ui, it).readText() }
        assertTrue("首次加载还在整页转圈：$missing", missing.isEmpty())
    }

    @Test fun skeletonRowsAnnounceLoadingOnce() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(activity.get(), blur = false) { EtaListSkeleton(rows = 5) }
        try {
            panel.advance(3)
            val label = activity.get().getString(R.string.list_loading)
            val announced = panel.nodes().filter { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            assertEquals(1, announced.size)
            assertTrue("骨架有高度", announced.single().boundsInRoot.height > 100f)
        } finally {
            runCatching { panel.close() }
            runCatching { activity.pause().stop().destroy() }
        }
    }
}
