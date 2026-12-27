package io.github.mangi.eta.ui.pages.providers

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import io.github.mangi.eta.R
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.ui.app.CommunityCatalogStore
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.components.Stage3TestPanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w600dp-h1100dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CommunityCatalogLayoutTest {
    @Test fun growingTextKeepsProvidersBelowTheHeadingAndApartOnEveryFrame() {
        val app = RuntimeEnvironment.getApplication()
        AppStrings.init(app)
        Prefs.initLocal(app)
        // Load the real bundled snapshot, then keep this rendering test offline.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val store = CommunityCatalogStore(app, scope)
        try {
            store.ensureLoaded()
            check(awaitFor(15_000, { store.catalog != null }) { shadowOf(Looper.getMainLooper()).idle() })
        } finally {
            scope.cancel()
        }
        val providers = checkNotNull(store.catalog).providers
        val heading = app.getString(R.string.catalog_i18n_importable_providers, providers.size)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val scale = mutableFloatStateOf(1f)
        val panel = Stage3TestPanel(controller.get(), reduceMotion = false, blur = false) {
            CompositionLocalProvider(LocalDensity provides Density(1f, scale.floatValue)) {
                EtaAppOverlayHost { CommunityCatalogScreen(store, {}, {}) }
            }
        }
        try {
            panel.advance(40)
            for (size in listOf(1.3f, 2f)) {
                scale.floatValue = size
                repeat(12) { frame ->
                    panel.advance()
                    val nodes = panel.nodes()
                    fun text(label: String) = nodes.first { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                    }
                    fun card(index: Int) = generateSequence<SemanticsNode>(text(providers[index].name)) { it.parent }
                        .first { it.config.contains(SemanticsActions.OnClick) }.boundsInRoot
                    val title = text(heading).boundsInRoot
                    val first = card(0)
                    val second = card(1)
                    val message = "scale=$size frame=$frame heading=$title first=$first second=$second"
                    assertTrue(message, !title.isEmpty && !first.isEmpty && !second.isEmpty)
                    assertTrue(message, title.bottom <= first.top)
                    assertTrue(message, first.bottom <= second.top)
                }
            }
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }
}
