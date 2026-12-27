package io.github.mangi.eta.ui.pages.providers

import android.app.Application
import android.graphics.Insets
import android.view.DisplayCutout
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.ui.app.PageCrawler
import io.github.mangi.eta.ui.app.ScreenFault
import io.github.mangi.eta.ui.app.auditScreen
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import io.github.mangi.eta.ui.navigation.NewProviderType
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [36], application = Application::class, qualifiers = "w600dp-h411dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProviderInsetsTest {
    @get:Rule val database = TestDatabaseRule()

    @Test fun editFormStaysAboveGesturesAndKeyboard() {
        PageCrawler.initEnvironment()
        val id = runBlocking {
            ProviderRepository.ensureBuiltInsMerged()
            ProviderRepository.allProviders().first().id
        }
        checkForm(providerId = id)
    }

    @Test fun createFormStaysAboveGesturesAndKeyboard() {
        PageCrawler.initEnvironment()
        checkForm(newType = NewProviderType.Gemini)
    }

    private fun checkForm(providerId: String? = null, newType: NewProviderType? = null) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), blur = false) {
            EtaAppOverlayHost { ModelProviderDetailScreen(providerId, newType, onBack = {}) }
        }
        try {
            panel.advance(6)
            val title = controller.get().getString(R.string.ui_connection_configuration_7d057b)
            assertTrue("Connection form never opened", awaitFor(15_000, {
                panel.nodes().any { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == title } }
            }) { panel.advance(3) })
            val view = panel.root().view
            val hole = android.graphics.Rect(0, view.height / 2 - 12, 32, view.height / 2 + 12)
            for (ime in listOf(0, 120, 0)) {
                view.dispatchApplyWindowInsets(WindowInsets.Builder()
                    .setDisplayCutout(DisplayCutout(Insets.of(32, 0, 0, 0), hole, null, null, null))
                    .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
                    .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 20))
                    .setVisible(WindowInsets.Type.systemBars(), true)
                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
                    .setVisible(WindowInsets.Type.ime(), ime > 0)
                    .build())
                panel.advance(20)
                val bottom = view.height - maxOf(20, ime).toFloat()
                val viewport = panel.nodes().filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                    .maxBy { it.boundsInRoot.height }.boundsInRoot
                assertTrue("Unexpected form bounds $viewport", !viewport.isEmpty && viewport.left >= 32f)
                // Padding only the final item leaves partially scrolled fields under the gesture bar.
                assertEquals("IME $ime, form $viewport", bottom, viewport.bottom, 0.5f)
                val conflicts = auditScreen(panel.root(), false, listOf(
                    Rect(0f, bottom, view.width.toFloat(), view.height.toFloat()),
                    Rect(0f, hole.top.toFloat(), 32f, hole.bottom.toFloat()),
                )).issues.filter { it.fault == ScreenFault.SystemArea }
                assertTrue("IME $ime, $conflicts", conflicts.isEmpty())
            }
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
