package io.github.mangi.eta.agent.operate

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import androidx.core.graphics.createBitmap
import io.github.mangi.eta.agent.model.AgentModelClient
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReviewFrames38Test {
    @Test fun evenManySuccessesNeverDisplaceFailuresOrKeepImages() {
        val dir = Files.createTempDirectory("review-cap").toFile()
        val old = ReviewArchive.directory
        try {
            ReviewArchive.directory = dir
            ReviewArchive.save(JSONObject().put("stop", "LOOPING"))
            val failure = ReviewArchive.recent().single()
            repeat(25) {
                ReviewArchive.save(JSONObject().put("stop", "DONE").put("detail", "discarded"))
            }
            val runs = ReviewArchive.recent()
            assertEquals(20, runs.size)
            assertTrue(failure in runs)
            assertFalse(runs.any { it.readText().contains("discarded") })
        } finally {
            ReviewArchive.directory = old
            dir.deleteRecursively()
        }
    }

    @Test fun keepRedactedFramesForEachDecisionEvenWithoutNodes() {
        val before = ReviewArchive.directory
        ReviewArchive.init(RuntimeEnvironment.getApplication())
        val old = ReviewArchive.enhanced
        try {
            ReviewArchive.enhanced = true
            val bitmap = createBitmap(180, 300)
            bitmap.eraseColor(Color.WHITE)
            bitmap.setPixel(12, 28, Color.RED)
            val bytes = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
            bitmap.recycle()
            val raw = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
            val shot = AgentModelClient.ModelImage("data:image/png;base64,$raw", "image/png", bytes.size(), source = "test")
            val view = JSONArray().put(JSONObject().put("text", "私聊内容 13711110000").put("editable", true)
                .put("bounds", "[0,0][150,70]").put("password", false))
            val trace = ScreenReview()
            for (scene in listOf(view, JSONArray())) {
                trace.decide(ScreenAct.Wait, null, scene)
                val detail = requireNotNull(ReviewArchive.detail("demo.app", scene, shot, null))
                assertTrue(detail.has("jpeg"))
                assertFalse(detail.toString().contains(raw))
                trace.rememberFrame(detail)
                trace.result("UNCHANGED", 1)
            }
            val task = trace.finish("NO_CHANGE", view, 2)
            assertEquals(2, task.getJSONObject("detail").getJSONObject("frames").length())
            assertFalse(ReviewArchive.export(task, false).contains("jpeg"))
            assertFalse(ReviewArchive.export(task, true).contains("私聊内容"))
            assertFalse(ReviewArchive.export(task, true).contains("13711110000"))
            assertNull(ReviewArchive.detail("com.icbc", JSONArray(), shot, null))
            assertNull(ReviewArchive.detail("com.android.permissioncontroller", view, shot, null))
            view.getJSONObject(0).put("password", true)
            assertNull(ReviewArchive.detail("demo.app", view, shot, null))
            ReviewArchive.enhanced = false
            assertNull(ReviewArchive.detail("demo.app", JSONArray(), shot, null))
        } finally {
            ReviewArchive.enhanced = old
            ReviewArchive.directory = before
        }
    }
}
