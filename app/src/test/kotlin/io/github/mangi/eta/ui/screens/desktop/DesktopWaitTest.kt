package io.github.mangi.eta.ui.screens.desktop

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopTextPage
import kotlinx.coroutines.awaitCancellation
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DesktopWaitTest {
    @Test fun damagedDocumentLeavesNoCacheFile() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        fun files() = app.cacheDir.listFiles().orEmpty().filter { it.name.startsWith("desktop-preview") }.toSet()
        val before = files()
        lateinit var descriptor: java.io.FileDescriptor
        val malformed = java.io.IOException("damaged document")
        val failure = org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            PdfDocument.open(app, "invalid PDF".toByteArray()) {
                descriptor = it.fileDescriptor
                org.junit.Assert.assertTrue(descriptor.valid())
                throw malformed
            }
        }
        org.junit.Assert.assertSame(malformed, failure)
        org.junit.Assert.assertFalse(descriptor.valid())
        assertEquals(before, files())
    }

    @Test fun textPaginationCanCancelRetryAndAppendWithoutLosingTheFirstPage() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val requests = mutableListOf<Int>()
        var cancelled = false
        val panel = Stage3TestPanel(host.get()) {
            TextPreview("s", "example.txt", { error("Cancelling the next page must not close the file") }, false) { _, path, offset ->
                requests.add(offset)
                when (requests.size) {
                    1 -> DesktopTextPage(path, "first", offset, 1, false, null, false)
                    2 -> try { awaitCancellation() } finally { cancelled = true }
                    3 -> throw DesktopBridgeException("offline", "internal detail")
                    else -> DesktopTextPage(path, "second", offset, 1, true, null, false)
                }
            }
        }
        fun node(text: String) = panel.nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { label -> label.text == text }
        }
        fun label(id: Int) = requireNotNull(node(host.get().getString(id)))
        try {
            panel.advance(5)
            panel.click(label(R.string.desktop_files_more_lines))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10_100))
            panel.advance(3)
            label(R.string.desktop_loading)
            panel.click(label(R.string.action_cancel))
            panel.advance(3)
            org.junit.Assert.assertTrue(cancelled)
            assertNotNull(node("first"))
            panel.click(label(R.string.desktop_files_more_lines))
            panel.advance(3)
            label(R.string.desktop_error_offline)
            label(R.string.desktop_failure_details)
            assertNull(node("internal detail"))
            assertNotNull(node("first"))
            panel.click(label(R.string.desktop_retry))
            panel.advance(3)
            assertNotNull(node("first"))
            assertNotNull(node("second"))
            assertNull(node(host.get().getString(R.string.desktop_retry)))
            assertEquals(listOf(1, 2, 2, 2), requests)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }

    @Test fun cancellationBelongsToTheCurrentReadNotThePreviousQuery() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val request = mutableStateOf("a")
        val cancelled = mutableListOf<String>()
        val panel = Stage3TestPanel(host.get()) {
            val active = request.value
            DesktopWait(active) { cancelled.add(active) }
        }
        fun node(id: Int) = panel.nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { label -> label.text == host.get().getString(id) }
        }
        fun elapse(ms: Long) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
            panel.advance(3)
        }
        try {
            panel.advance(3)
            elapse(8_000)
            assertNull(node(R.string.action_cancel))
            request.value = "b"
            panel.advance(3)
            elapse(3_000)
            assertNull(node(R.string.action_cancel))
            elapse(7_100)
            assertNotNull(node(R.string.desktop_loading))
            panel.click(requireNotNull(node(R.string.action_cancel)))
            assertEquals(listOf("b"), cancelled)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
