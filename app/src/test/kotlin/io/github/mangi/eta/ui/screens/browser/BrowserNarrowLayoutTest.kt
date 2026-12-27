package io.github.mangi.eta.ui.screens.browser

import android.app.Application
import android.graphics.Insets
import android.view.DisplayCutout
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.ui.app.PageCrawler
import io.github.mangi.eta.ui.app.auditScreen
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w360dp-h420dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrowserNarrowLayoutTest {
    @get:Rule val database = TestDatabaseRule()

    @Test fun shortWindowKeepsTheIntroAndAnEditableAddressBesideTheCutout() {
        PageCrawler.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(host.get(), fontScale = 2f, blur = false) {
            Box(Modifier.requiredSize(250.dp, 220.dp)) {
                AgentBrowserScreen(remember { AgentBrowserSession() }, {})
            }
        }
        try {
            // 先等页面排好：系统第一次派发会把提前塞进去的挖孔重置成 0。
            panel.advance(12)
            val notch = android.graphics.Rect(0, 98, 32, 122)
            panel.root().view.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 20))
                .setVisible(WindowInsets.Type.systemBars(), true)
                .setDisplayCutout(DisplayCutout(Insets.of(32, 0, 0, 0), notch, null, null, null))
                .build())
            panel.advance(12)
            panel.capture("browser/short-landscape")
            val areas = listOf(Rect(0f, 0f, 250f, 24f), Rect(0f, 200f, 250f, 220f), Rect(0f, 98f, 32f, 122f))
            val audit = auditScreen(panel.root(), false, areas, 250, 220)
            assertTrue(audit.issues.toString(), audit.issues.isEmpty())
            val label = host.get().getString(R.string.browser_search_or_address)
            // Both the page instruction and the field remain visible. Speak the field label only once.
            assertEquals(audit.readingOrder.toString(), 2, audit.readingOrder.count { it == label })
            fun field() = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
            val rect = field().boundsInRoot
            assertTrue(rect.toString(), rect.width >= 72f && rect.height >= 44f)
            fun labels() = panel.nodes().filter { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
            }
            val hints = labels().map { it.boundsInRoot }.sortedBy { it.top }
            assertEquals(hints.toString(), 2, hints.size)
            assertTrue(hints.toString(), hints.first().height > 0 && hints.first().bottom <= rect.top)
            assertTrue(hints.toString(), hints.last().width > 0 && hints.last().intersect(rect) == hints.last())
            panel.click(field())
            panel.advance(12)
            assertTrue(field().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("test")))
            panel.advance(3)
            assertEquals("test", field().config[SemanticsProperties.EditableText].text)
            assertTrue("The placeholder must leave when typing", labels().isEmpty())
        } finally {
            panel.close()
            host.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
