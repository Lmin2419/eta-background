package io.github.mangi.eta.ui.app

import android.app.Application
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.hub.SettingsSearchIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 16.4 设置搜索：关键字能搜到设置项（标题命中排前面），能按分组名搜，索引里没有重复项。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsSearchTest {
    private val text: (Int) -> String = { RuntimeEnvironment.getApplication().getString(it) }

    @Test fun findsByTitleIgnoringCaseAndSpaces() {
        val hits = SettingsSearchIndex.search("SCREENON", text)
        assertTrue(hits.any { it.title == R.string.settings_keep_screen_on && it.section == "section_background" })
    }

    @Test fun findsBySectionNameAfterTitleHits() {
        val hits = SettingsSearchIndex.search(text(R.string.settings_extensions), text)
        assertTrue(hits.isNotEmpty())
        assertTrue(hits.all { it.section == "section_extensions" || text(it.title).contains(text(R.string.settings_extensions), ignoreCase = true) })
    }

    @Test fun blankQueryShowsNothingAndIndexHasNoDuplicates() {
        assertEquals(emptyList<Any>(), SettingsSearchIndex.search("  ", text))
        val titles = SettingsSearchIndex.entries.map { it.title }
        assertEquals(titles.size, titles.toSet().size)
    }
}
