package io.github.mangi.eta.ui.artifact

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w380dp-h360dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WebBar38Test {
    @Test fun pageTitleAndVersionAreOutsideTheDocument() {
        DeviceModeScreens.initEnvironment()
        val item = requireNotNull(Artifact.read("html", "<html><title>周末旅行计划</title></html>", false))
        for ((name, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("cover", false, 2f))) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var closes = 0
            val panel = Stage3TestPanel(host.get(), dark, scale, blur = false) {
                Column(Modifier.width(if (name == "cover") 250.dp else 380.dp).background(EtaTheme.colors.canvas)) {
                    WebArtifactBar(item, 2) { closes++ }
                }
            }
            try {
                fun label(text: String) = panel.nodes().single { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
                }
                panel.advance(10)
                label(item.title)
                label(host.get().getString(R.string.artifact_version, 2))
                val save = label(host.get().getString(R.string.artifact_save))
                val close = label(host.get().getString(R.string.artifact_close))
                assertTrue(save.boundsInRoot.right < close.boundsInRoot.left)
                panel.capture("web-bar38-$name")
                panel.click(close)
                assertEquals(1, closes)
            } finally {
                panel.close()
                host.pause().stop().destroy()
            }
        }
    }
}
