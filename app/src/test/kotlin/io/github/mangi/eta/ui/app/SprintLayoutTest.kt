package io.github.mangi.eta.ui.app

import android.app.Application
import android.graphics.BitmapFactory
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.data.repository.CharacterRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.navigation.AppRoute
import java.io.File
import io.github.mangi.eta.ui.screens.characters.CharacterDetailScreen
import io.github.mangi.eta.ui.screens.characters.CharacterLibraryScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tenth surface has its own host and is captured by BrowserBarLayoutTest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
class SprintLayoutTest {
    @get:Rule val database = TestDatabaseRule()

    @Test fun light() = render("light")
    @Test fun dark() = render("dark", dark = true)
    @Test fun doubled() = render("font200", scale = 2f)

    @Test @Config(qualifiers = "zh-rCN-w300dp-h770dp-mdpi")
    fun cover() = render("cover")

    @Test @Config(qualifiers = "zh-rCN-w780dp-h900dp-mdpi")
    fun unfolded() = render("unfolded")

    private fun render(mode: String, dark: Boolean = false, scale: Float = 1f) {
        PageCrawler.initEnvironment()
        val app = RuntimeEnvironment.getApplication()
        val output = File("build/reports/device-mode")
        ProviderRepository.init(app)
        val previous = runBlocking { AppearanceSettingsRepository.settings() }
        try {
            DeviceModeScreens.seedWorkbenchTasks(app)
            val home = DeviceModeScreens.capture("k10-Home-$mode", dark, scale, deviceMode = false) {
                DeviceModeScreens.HomeWorkbench()
            }
            assertEquals(PixelCopy.SUCCESS, home.result)
            home.bitmap.recycle()
            DeviceModeScreens.clearWorkbenchTasks(app)

            val role = runBlocking { CharacterRepository.create(CharacterCardCodec.create("观测员")) }
            captureCharacters(role.id, mode, dark, scale)
            val routes = runBlocking {
                AppearanceSettingsRepository.update {
                    it.copy(themeMode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT)
                }
                val task = ScheduledTask("k10", "整理每周笔记", "汇总本周的记录", enabled = false)
                ScheduledTaskRepository.saveTask(task)
                ProviderRepository.ensureBuiltInsMerged()
                val provider = ProviderRepository.allProviders().first()
                listOf(AppRoute.Tasks(), AppRoute.ScheduledTaskDetail(task.id),
                    AppRoute.ModelProviders,
                    AppRoute.ModelProviderDetail(provider.id), AppRoute.Tools, AppRoute.Terminal)
            }
            for (route in routes) {
                val page = PageCrawler(route, testFontScale = scale)
                try {
                    page.open()
                    assertTrue(page.name, page.allKeys().isNotEmpty())
                    val file = File(output, "k10-${page.name}-$mode.png")
                    page.shot(file)
                    val image = checkNotNull(BitmapFactory.decodeFile(file.path)) { page.name }
                    val colors = mutableSetOf<Int>()
                    for (y in 0 until image.height step 5) {
                        for (x in 0 until image.width step 5) colors += image.getPixel(x, y)
                    }
                    assertTrue("blank ${page.name} $mode", colors.size > 8)
                    image.recycle()
                } finally {
                    page.close()
                }
            }
        } finally {
            DeviceModeScreens.clearWorkbenchTasks(app)
            runBlocking { AppearanceSettingsRepository.update(previous) }
        }
    }

    // 直接挂生产页面和真实仓库，等待本例角色出现。空库或读失败也有工具栏和颜色，不能算通过。
    private fun captureCharacters(id: String, mode: String, dark: Boolean, scale: Float) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val store = CharacterLibraryStore(RuntimeEnvironment.getApplication(), scope)
        try {
            for (name in listOf("Characters", "CharacterDetail")) {
                val library = name == "Characters"
                if (library) store.loadLibrary() else store.loadDetail(id)
                val shot = DeviceModeScreens.capture("k10-$name-$mode", dark, scale, deviceMode = false, act = { panel ->
                    fun showsRole() = panel.nodes().any { node ->
                        node.boundsInRoot.width > 0f && node.config.getOrNull(SemanticsProperties.Text)
                            .orEmpty().any { "观测员" in it.text }
                    }
                    val deadline = System.nanoTime() + 10_000_000_000L
                    while (!showsRole() && System.nanoTime() < deadline && store.notice == null) {
                        Thread.sleep(25)
                        panel.advance(4)
                    }
                    assertTrue("$name $mode " + store.notice, showsRole())
                }) {
                    DeviceModeScreens.SettingsProviders {
                        if (library) CharacterLibraryScreen(store, {}, {})
                        else CharacterDetailScreen(id, store, {}, {}) { _, _ -> }
                    }
                }
                assertEquals(PixelCopy.SUCCESS, shot.result)
                shot.bitmap.recycle()
            }
        } finally {
            scope.cancel()
        }
    }
}
