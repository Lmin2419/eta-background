package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w360dp-h720dp-xhdpi")
class RemoteRetry38Test {
    @Test fun retryOnlyOnRequestAndIgnoreSecondTap() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val app = host.get()
        val requests = mutableListOf<String>()
        lateinit var viewer: ChatImagePreviewer
        val panel = Stage3TestPanel(app) {
            CompositionLocalProvider(LocalRemoteImageLoader provides { source ->
                requests.add(source)
                if (requests.size == 1) null else
                    "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
            }) {
                ChatImagePreviewHost { viewer = checkNotNull(LocalChatImagePreviewer.current) }
            }
        }
        fun label(id: Int) = panel.nodes().firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == app.getString(id) }
        }
        try {
            panel.advance(4)
            val source = "dsh-image:one"
            viewer.open(listOf(source))
            panel.advance(60)
            assertNotNull(label(R.string.chat_image_remote_failed))
            panel.capture("retry38-first")
            assertEquals(listOf(source), requests)
            val button = generateSequence(checkNotNull(label(R.string.action_retry))) { it.parent }
                .first { it.config.getOrNull(SemanticsActions.OnClick) != null }
            assertTrue(button.boundsInRoot.height >= app.resources.displayMetrics.density * 44)
            val click = checkNotNull(button.config[SemanticsActions.OnClick].action)
            click()
            click()
            panel.advance(45)
            assertEquals(listOf(source, source), requests)
            assertNull(label(R.string.chat_image_remote_failed))
            assertNull(label(R.string.action_retry))
            assertNotNull(label(R.string.action_save))
            panel.capture("retry38-after")
        } finally {
            panel.close()
            host.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
