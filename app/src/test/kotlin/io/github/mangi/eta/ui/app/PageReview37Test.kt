package io.github.mangi.eta.ui.app

import android.app.Application
import android.graphics.BitmapFactory
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.navigation.AppRoute
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 走实际路由与真实数据仓库，无网络样例、无合成图。与 SprintLayoutTest 使用相同的五种模式。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
class PageReview37Test {
    @get:Rule val database = TestDatabaseRule()

    @Test fun light() = capture("light")
    @Test fun dark() = capture("dark", dark = true)
    @Test fun doubled() = capture("font200", scale = 2f)
    @Test @Config(qualifiers = "zh-rCN-w300dp-h770dp-mdpi") fun cover() = capture("cover")
    @Test @Config(qualifiers = "zh-rCN-w780dp-h900dp-mdpi") fun unfolded() = capture("unfolded")

    private fun capture(mode: String, dark: Boolean = false, scale: Float = 1f) {
        PageCrawler.initEnvironment()
        val previous = runBlocking { AppearanceSettingsRepository.settings() }
        try {
            runBlocking {
                AppearanceSettingsRepository.update {
                    it.copy(themeMode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT)
                }
            }
            val pages = listOf(
                AppRoute.CommonTasks, AppRoute.SharedFolders, AppRoute.Memory,
                AppRoute.ActionTimeline, AppRoute.Usage, AppRoute.ScheduledTasks,
            )
            for (route in pages) {
                val page = PageCrawler(route, testFontScale = scale)
                try {
                    page.open()
                    val name = "review37-${page.name}-$mode"
                    if (route == AppRoute.Memory) {
                        // 空库异步加载完成后自动进入编辑模式。等到「预览」真正可点，再比较同一个空态。
                        val app = org.robolectric.RuntimeEnvironment.getApplication()
                        val preview = app.getString(io.github.mangi.eta.R.string.memory_mode_preview)
                        val empty = app.getString(io.github.mangi.eta.R.string.memory_empty_title)
                        fun previewKey() = page.keys().firstOrNull { it.substringBefore('[') == preview }
                        assertTrue("editor not ready $name", page.waitUntil(15) { previewKey() != null })
                        page.tapControl(requireNotNull(previewKey()))
                        assertTrue("empty preview missing $name", page.waitUntil(15) { page.hasText(empty) })
                    }
                    assertTrue(name, page.allKeys().isNotEmpty())
                    val file = File("build/reports/device-mode/$name.png")
                    file.parentFile?.mkdirs()
                    page.shot(file)
                    if (route == AppRoute.ScheduledTasks) {
                        val app = org.robolectric.RuntimeEnvironment.getApplication()
                        val hint = app.getString(io.github.mangi.eta.R.string.hig_schedule_tip)
                        val add = app.getString(io.github.mangi.eta.R.string.route_scheduled_task_new)
                        val title = app.getString(io.github.mangi.eta.R.string.route_scheduled_tasks)
                        assertTrue("guide is missing $name", page.hasText(hint))
                        assertTrue("title is missing $name", page.hasText(title))
                        assertTrue("plus is missing $name " + page.keys(), page.keys().any { it.startsWith(add) })
                    }
                    val image = checkNotNull(BitmapFactory.decodeFile(file.path)) { name }
                    try {
                        val colors = mutableSetOf<Int>()
                        for (y in 0 until image.height step 5) {
                            for (x in 0 until image.width step 5) colors += image.getPixel(x, y)
                        }
                        assertTrue("blank $name", colors.size > 8)
                    } finally {
                        image.recycle()
                    }
                } finally {
                    page.close()
                }
            }
        } finally {
            runBlocking { AppearanceSettingsRepository.update(previous) }
        }
    }
}
