package io.github.mangi.eta.ui.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.TaskEvidenceStore
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.TaskEvidenceContent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskEvidenceInteractionTest {
    @Before fun prepare() = DeviceModeScreens.initEnvironment()

    @Test fun tappingDocumentShowsItsPersistedText() {
        val store = TaskEvidenceStore.get(RuntimeEnvironment.getApplication())
        val body = "meeting document"
        val result = JSONObject().put("tool", "write_file").put("environment", "android").put("ok", true).put("mode", "overwrite")
            .put("path", "/sdcard/Documents/agenda.txt").put("size_bytes", body.length).put("bytes_written", body.length)
        store.recordFile("file-click", store.generation(), AgentModelClient.ToolCall("example", "write_file",
            JSONObject().put("content", body).toString()), AgentModelClient.ToolResult(result.toString()))
        val shot = DeviceModeScreens.capture("evidence-file-open", deviceMode = false, act = { panel ->
            panel.click(panel.awaitNode("agenda.txt"))
            panel.awaitNode(body)
        }) { TaskEvidenceContent("file-click", false) }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    @Test fun tappingScreenshotDisplaysItsBitmap() {
        val context = RuntimeEnvironment.getApplication()
        val store = TaskEvidenceStore.get(context)
        val image = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        try { image.eraseColor(Color.rgb(31, 95, 83)); store.saveScreenshot("photo-click", store.generation(), image) }
        finally { image.recycle() }
        val title = context.getString(R.string.task_evidence_screenshot)
        val shot = DeviceModeScreens.capture("evidence-screenshot-open", deviceMode = false, act = { panel ->
            panel.click(panel.awaitNode(title))
            panel.awaitNode(title, image = true)
        }) { TaskEvidenceContent("photo-click", false) }
        assertEquals(PixelCopy.SUCCESS, shot.result)
    }

    private fun Stage3TestPanel.awaitNode(label: String, image: Boolean = false): androidx.compose.ui.semantics.SemanticsNode {
        val end = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < end) {
            nodes().firstOrNull { node ->
                if (image) node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
                else node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
            }?.let { return it }
            advance(2)
        }
        error("Expected attachment was not displayed")
    }
}
