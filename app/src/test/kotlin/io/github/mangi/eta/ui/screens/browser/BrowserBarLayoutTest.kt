package io.github.mangi.eta.ui.screens.browser

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.input.TextFieldValue
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.BrowserSessionSnapshot
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A route screenshot can still be showing MainActivity while the browser starts in a separate window. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w390dp-h128dp-mdpi")
class BrowserBarLayoutTest {
    @Test fun light() = render("light")
    @Test fun dark() = render("dark", dark = true)
    @Test fun doubled() = render("font200", scale = 2f)

    @Test @Config(qualifiers = "zh-rCN-w300dp-h128dp-mdpi")
    fun cover() = render("cover")

    @Test @Config(qualifiers = "zh-rCN-w780dp-h128dp-mdpi")
    fun unfolded() = render("unfolded")

    private fun render(mode: String, dark: Boolean = false, scale: Float = 1f) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val app = host.get()
        var exited = false
        val url = "https://example.invalid/notes"
        val panel = Stage3TestPanel(app, dark, fontScale = scale) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas), contentAlignment = Alignment.Center) {
                BrowserAddressBar(
                    snapshot = BrowserSessionSnapshot(available = true, url = url),
                    address = TextFieldValue(url),
                    onAddressChange = {}, focused = false, onFocusChange = {}, actionPending = false,
                    onExit = { exited = true }, onGo = {}, onBack = {}, onForward = {},
                    onRefreshOrStop = {}, onToggleViewportMode = {}, onOpenExternal = {},
                    onClosePage = {}, onClearData = {},
                )
            }
        }
        try {
            panel.advance(5)
            panel.capture("browser/address-$mode")
            val nodes = panel.nodes()
            fun icon(id: Int) = nodes.single {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(app.getString(id)) == true
            }
            val back = icon(R.string.action_back)
            val more = icon(R.string.action_more)
            val field = nodes.single { it.config.getOrNull(SemanticsProperties.EditableText)?.text == url }
            val rect = field.boundsInRoot
            assertTrue("$mode $rect", rect.width > 0 && rect.height > 0)
            assertTrue("$mode $rect", back.boundsInRoot.right <= rect.left && rect.right <= more.boundsInRoot.left)
            panel.click(back)
            panel.advance()
            assertTrue("Back must exit the empty session", exited)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
