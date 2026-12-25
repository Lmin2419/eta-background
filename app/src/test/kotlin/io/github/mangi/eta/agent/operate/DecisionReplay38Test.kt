package io.github.mangi.eta.agent.operate

import android.app.Application
import io.github.mangi.eta.agent.model.AgentModelClient
import java.io.File
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Offline exam phone: no real tool, network, terminal, or live model is ever installed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DecisionReplay38Test {
    private class Reached(val call: AgentModelClient.ToolCall) : RuntimeException()

    private fun rerun(task: JSONObject, stepIndex: Int): String {
        val step = task.getJSONArray("steps").getJSONObject(stepIndex)
        val projection = step.getJSONArray("nodes")
        val nodes = JSONArray()
        for (index in 0 until projection.length()) {
            val node = projection.getJSONObject(index)
            val rect = node.getJSONArray("box")
            val bounds = if (rect.length() == 4) "[${rect[0]},${rect[1]}][${rect[2]},${rect[3]}]" else ""
            val kind = node.getString("kind")
            val text = if (node.optBoolean("confirmation")) "提交" else node.getString("text")
            nodes.put(JSONObject().put("index", node.getInt("i")).put("bounds", bounds)
                .put("text", text).put("clickable", node.optBoolean("click"))
                .put("long_clickable", node.optBoolean("long_click"))
                .put("editable", kind == "edit").put("scrollable", kind == "list")
                .put("class", if (node.has("checked")) "Switch" else "View").apply {
                    if (node.has("checked")) put("checked", node.getBoolean("checked"))
                })
        }
        val frame = task.optJSONObject("detail")?.optJSONObject("frames")?.optJSONObject(stepIndex.toString())
        val jpeg = frame?.optString("jpeg").orEmpty()
        if (jpeg.isNotEmpty()) {
            require(jpeg.length <= 32_000)
            val bytes = android.util.Base64.decode(jpeg, android.util.Base64.NO_WRAP)
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outWidth in 1..360 && bounds.outHeight in 1..360 && bounds.outMimeType == "image/jpeg")
        }
        val images = if (jpeg.isEmpty()) emptyList() else listOf(
            AgentModelClient.ModelImage("data:image/jpeg;base64,$jpeg", "image/jpeg", jpeg.length * 3 / 4, source = "exam"))
        val x = step.optInt("x", -1)
        val y = step.optInt("y", -1)
        val target = step.optInt("target", -1)
        val decision = step.getString("decision")
        val response = JSONObject()
        if (x >= 0) {
            if (images.isEmpty()) return "NO_IMAGE"
            // ScreenLoop pads its model input to a square. Convert the stored screen
            // point back to that coordinate space before passing it to the parser.
            val sent = ScreenPicture.light(images.first())
            val xy = JSONArray().put((x / sent.across).roundToInt()).put((y / sent.down).roundToInt())
            response.put("xy", xy).put("name", if (step.optBoolean("confirmation")) "提交" else "T")
            if (decision == "hold") response.put("long", true)
            if (decision == "type") response.put("type", "X")
        } else when (decision) {
            "tap" -> response.put("tap", target)
            "hold" -> response.put("long", target)
            "switch" -> response.put(if (step.optBoolean("on")) "on" else "off", target)
            "type" -> { response.put("type", "X"); if (target >= 0) response.put("into", target) }
            "scroll" -> { response.put("scroll", step.optString("direction", "down")); if (target >= 0) response.put("in", target) }
            "back" -> response.put("back", true)
            "open" -> response.put("open", "demo.app")
            "wait" -> response.put("wait", true)
            else -> return "OBSERVATION_ONLY"
        }
        var asked = false
        val page = JSONObject().put("package", "demo.app").put("ui_nodes", nodes)
            .put("observation_id", "exam").put("ok", true)
        if (frame != null && frame.has("width") && frame.has("height")) {
            page.put("screen", JSONObject().put("width", frame.getInt("width")).put("height", frame.getInt("height")))
        }
        val phone = AgentModelClient.ToolExecutor { call ->
            if (call.name != "observe_screen") throw Reached(call)
            val show = JSONObject(call.argumentsJson).optBoolean("include_screenshot")
            AgentModelClient.ToolResult(page.toString(), if (show || x >= 0) images else emptyList())
        }
        val loop = ScreenLoop(phone, ask = { _, _, _ ->
            if (asked) """{"stop":"end of sample"}""" else response.toString().also { asked = true }
        }, sees = images.isNotEmpty(), sleep = {}, now = { 1L })
        return try {
            val call = AgentModelClient.ToolCall("replay", ScreenOperator.NAME,
                """{"goal":"replay one decision","execution_location":"background"}""")
            val output = JSONObject(loop.execute(call).content)
            output.optString("stopped", "NO_DISPATCH")
        } catch (attempt: Reached) {
            val index = JSONObject(attempt.call.argumentsJson).optInt("index", -1)
            if (index < 0) attempt.call.name else "${attempt.call.name}#$index"
        }
    }

    @Test fun replayChecksTheCurrentResolverAndSafetyGateInsteadOfCopyingAnOutcome() {
        val nodes = JSONArray()
        for (index in 0..4) nodes.put(JSONObject().put("index", index).put("text", "sample$index")
            .put("clickable", true).put("bounds", "[10,${index*90}][210,${index*90 + 60}]"))
        val review = ScreenReview()
        review.decide(ScreenAct.Tap(Spot(2)), 2, nodes)
        review.result("NO_CHANGE", 5)
        val task = JSONObject(ReviewArchive.export(review.finish("NO_CHANGE", nodes, 5), false))
        assertEquals("tap_element#2", rerun(task, 0))
        val target = task.getJSONArray("steps").getJSONObject(0).getJSONArray("nodes").getJSONObject(2)
        target.put("confirmation", true)
        assertEquals(ScreenLoop.SENSITIVE, rerun(task, 0))
        target.put("confirmation", false).put("click", false)
        assertNotEquals("tap_element#2", rerun(task, 0))
    }

    @Test fun redactedCanvasReplaysWithAndWithoutAccessibleText() {
        val bitmap = androidx.core.graphics.createBitmap(180, 360)
        val data = java.io.ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, data)
        bitmap.recycle()
        val frame = JSONObject().put("width", 360).put("height", 720)
            .put("jpeg", android.util.Base64.encodeToString(data.toByteArray(), android.util.Base64.NO_WRAP))
        val nodes = JSONArray()
        val step = JSONObject().put("nodes", nodes).put("decision", "tap").put("x", 500).put("y", 500)
        val task = JSONObject().put("steps", JSONArray().put(step))
            .put("detail", JSONObject().put("frames", JSONObject().put("0", frame)))
        assertEquals("tap", rerun(task, 0))
        for (i in 0..4) nodes.put(JSONObject().put("i", i).put("kind", "button").put("click", true)
            .put("text", "T$i").put("box", JSONArray(listOf(0, i * 110, 300, i * 110 + 90))))
        assertEquals("tap", rerun(task, 0))
        nodes.getJSONObject(3).put("confirmation", true)
        assertEquals(ScreenLoop.SENSITIVE, rerun(task, 0))
    }

    @Test fun suppliedReviewOrLocalSample() {
        val path = System.getenv("ETA_REVIEW_SAMPLE")
        if (path == null) {
            val scene = JSONObject().put("steps", JSONArray().put(JSONObject().put("nodes", JSONArray())
                .put("decision", "tap").put("x", 100).put("y", 203)))
            assertEquals("NO_IMAGE", rerun(scene, 0))
            return
        }
        val file = File(path)
        require(file.isFile && file.length() in 1..4_000_000)
        val task = JSONObject(file.readText())
        val steps = task.getJSONArray("steps")
        val lines = (0 until steps.length()).map { i ->
            val sent = rerun(task, i)
            val before = steps.getJSONObject(i).optJSONArray("calls")?.optString(0).orEmpty()
                .takeIf { it.matches(Regex("[a-z_]{1,32}")) }.orEmpty()
            "step=${i+1} original=${before.ifEmpty { "-" }} now=$sent"
        }
        File("build/reports/decision-replay38.txt").apply {
            parentFile?.mkdirs()
            writeText(lines.joinToString("\n"))
        }
    }
}
