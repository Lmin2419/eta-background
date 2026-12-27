package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.testing.awaitUntil
import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import android.graphics.Bitmap
import android.graphics.Color
import android.widget.Button
import android.widget.ImageView
import io.github.mangi.eta.agent.model.AgentModelClient
import kotlinx.coroutines.channels.ReceiveChannel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import org.json.JSONObject
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TaskPreviewActivityTest {
    @Test fun openingAndExpandingPreviewDoesNotTakeControlOrRequestImeFocus() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        shadowOf(app.getSystemService(DisplayManager::class.java).getDisplay(0)).setState(Display.STATE_ON)
        val controller = AgentRunController()
        val screen = TaskScreenSession("view", controller,
            object : ScreenToolBackend { override fun execute(name: String, arguments: String): String? = error("Readonly UI must not execute a model tool") },
            { AgentModelClient.ToolResult("{}") })
        TaskPreviewRegistry.register("view", controller, screen)
        val activity = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", "view").putExtra("package", "app.target")).create()
        try {
            val view = activity.get()
            assertTrue(view.window.attributes.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            assertTrue(view.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            assertFalse(view.isFinishing)
            val picture = TaskPreviewActivity::class.java.getDeclaredField("picture").apply { isAccessible = true }.get(view) as ImageView
            assertTrue(picture.performClick())
            view.onConfigurationChanged(android.content.res.Configuration(view.resources.configuration).apply {
                orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
            })
            assertFalse(view.isFinishing)
            assertFalse(controller.isPaused)
            assertEquals(0L, controller.resumeGeneration)
            val image = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            view.displayFrame(image, JSONObject().put("displayId", 7).put("width", 1080).put("height", 2400).put("rotation", 0), "read-only")
            val hint = view.previewUi.hint
            assertTrue(hint.type == PreviewHintType.ReadOnlyRunning)
            controller.pause()
            TaskPreviewActivity::class.java.getDeclaredMethod("updateControls").apply { isAccessible = true }.invoke(view)
            assertTrue(hint.type == PreviewHintType.ReadOnlyPaused)
            controller.resume()
            TaskPreviewActivity::class.java.getDeclaredMethod("updateControls").apply { isAccessible = true }.invoke(view)
            assertTrue(hint.type == PreviewHintType.ReadOnlyRunning)
            view.displayFrame(null, null, "clear")
        } finally { TaskPreviewRegistry.unregister("view"); activity.destroy() }
    }

    @Test fun s10_9_localizedHintTextCannotPreventStatusRefresh() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        shadowOf(app.getSystemService(DisplayManager::class.java).getDisplay(0)).setState(Display.STATE_ON)
        val controller = AgentRunController()
        val screen = TaskScreenSession("view", controller,
            object : ScreenToolBackend { override fun execute(name: String, arguments: String): String? = error("Readonly UI must not execute a model tool") },
            { AgentModelClient.ToolResult("{}") })
        TaskPreviewRegistry.register("view", controller, screen)
        val activity = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", "view").putExtra("package", "app.target")).create()
        try {
            val view = activity.get()
            assertTrue(view.window.attributes.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
            assertTrue(view.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            assertFalse(view.isFinishing)
            val picture = TaskPreviewActivity::class.java.getDeclaredField("picture").apply { isAccessible = true }.get(view) as ImageView
            assertTrue(picture.performClick())
            view.onConfigurationChanged(android.content.res.Configuration(view.resources.configuration).apply {
                orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
            })
            assertFalse(view.isFinishing)
            assertFalse(controller.isPaused)
            assertEquals(0L, controller.resumeGeneration)
            val image = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            view.displayFrame(image, JSONObject().put("displayId", 7).put("width", 1080).put("height", 2400).put("rotation", 0), "read-only")
            val hint = view.previewUi.hint
            assertTrue(hint.type == PreviewHintType.ReadOnlyRunning)
            hint.text = "A translated read-only hint with no Chinese prefix"
            controller.pause()
            TaskPreviewActivity::class.java.getDeclaredMethod("updateControls").apply { isAccessible = true }.invoke(view)
            assertTrue("hint type must survive translated copy: ${hint.text}", hint.type == PreviewHintType.ReadOnlyPaused && hint.text == view.getString(PreviewHintType.ReadOnlyPaused.resourceId))
            controller.resume()
            TaskPreviewActivity::class.java.getDeclaredMethod("updateControls").apply { isAccessible = true }.invoke(view)
            assertTrue(hint.type == PreviewHintType.ReadOnlyRunning)
            view.displayFrame(null, null, "clear")
        } finally { TaskPreviewRegistry.unregister("view"); activity.destroy() }
    }

    @Test fun lockedPhoneRejectsPreviewBeforeCreatingOrReadingAnImage() {
        val app = RuntimeEnvironment.getApplication()
        val keyguard = app.getSystemService(KeyguardManager::class.java)
        shadowOf(keyguard).setKeyguardLocked(true)
        val activity = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", "private").putExtra("package", "app.target")).create()
        try { assertTrue(activity.get().isFinishing) }
        finally { activity.destroy(); shadowOf(keyguard).setKeyguardLocked(false) }
    }

    @Test fun manualControlHasAnIndependentExpandButtonAndBlankFramesCannotReceiveInput() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        shadowOf(app.getSystemService(DisplayManager::class.java).getDisplay(0)).setState(Display.STATE_ON)
        val activity = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", "manual-ui").putExtra("package", "app.calculator")).create()
        val view = activity.get()
        fun field(name: String) = TaskPreviewActivity::class.java.getDeclaredField(name).apply { isAccessible = true }
        try {
            val geometry = JSONObject().put("displayId", 7).put("width", 1080).put("height", 2400).put("rotation", 0)
            val blank = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            view.displayFrame(blank, geometry, "blank")
            assertNull((field("picture").get(view) as ImageView).drawable)
            assertFalse(view.previewUi.controls.primaryEnabled && view.previewUi.controls.primary == PreviewAction.TakeOver)
            assertTrue(blank.isRecycled)
            val real = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            view.displayFrame(real, geometry, "real")
            assertTrue(view.previewUi.controls.primaryEnabled && view.previewUi.controls.primary == PreviewAction.TakeOver)
            field("manual").setBoolean(view, true)
            assertTrue(view.previewUi.controls.zoomEnabled)
            TaskPreviewActivity::class.java.getDeclaredMethod("toggleSize").apply { isAccessible = true }.invoke(view)
            assertTrue(field("expanded").getBoolean(view))
            assertTrue(view.previewUi.expanded)
            assertTrue(field("manual").getBoolean(view))
            view.displayFrame(null, null, "clear")
            assertTrue(real.isRecycled)
        } finally { activity.destroy() }
    }

    @Test fun foregroundActionRequiresVisibleUnlockedManualPreviewAndDrainsDoubleTap() {
        val app = RuntimeEnvironment.getApplication()
        val guard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        guard.setKeyguardLocked(false)
        shadowOf(app.getSystemService(DisplayManager::class.java).getDisplay(0)).setState(Display.STATE_ON)
        val activity = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", "manual-ui").putExtra("package", "app.preview")).create()
        val view = activity.get()
        fun set(name: String, value: Boolean) = TaskPreviewActivity::class.java.getDeclaredField(name)
            .apply { isAccessible = true }.setBoolean(view, value)
        val sent = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()
        val invoked = java.util.concurrent.CountDownLatch(1)
        val releaseReply = java.util.concurrent.CountDownLatch(1)
        view.engine = { command, args ->
            if (command == "preview_foreground") {
                sent += JSONObject(args)
                invoked.countDown()
                // The second tap must arrive while the first call is outstanding.
                check(releaseReply.await(5, java.util.concurrent.TimeUnit.SECONDS))
            }
            """{"ok":false,"code":"HANDOVER_FAILED"}"""
        }
        try {
            val frame = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            val geometry = JSONObject().put("displayId", 7).put("width", 1080).put("height", 2400).put("rotation", 0)
            view.displayFrame(frame, geometry, "frame", taskId = 72)
            val action = PreviewAction.BringToFront
            set("expanded", true)
            set("visible", true)
            view.performPreviewAction(action)
            assertFalse(view.previewUi.handoffPending)
            set("manual", true)
            set("visible", false)
            view.performPreviewAction(action)
            assertFalse(view.previewUi.handoffPending)
            set("visible", true)
            guard.setKeyguardLocked(true)
            view.performPreviewAction(action)
            assertFalse(view.previewUi.handoffPending)
            assertTrue(sent.isEmpty())
            guard.setKeyguardLocked(false)
            assertTrue(TaskPreviewRegistry.mainDisplayAvailable(view))
            assertTrue(view.previewUi.frameReady)
            set("expanded", false)
            view.performPreviewAction(action)
            assertFalse(view.previewUi.handoffPending)
            set("expanded", true)
            view.previewUi.typing = true
            view.performPreviewAction(action)
            assertFalse(view.previewUi.handoffPending)
            assertTrue(sent.isEmpty())
            view.previewUi.typing = false
            view.performPreviewAction(action)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("first foreground request", invoked.await(5, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue("pending while engine is busy", view.previewUi.handoffPending)
            view.performPreviewAction(action)
            assertTrue("double tap cannot clear pending", view.previewUi.handoffPending)
            assertEquals(72, sent.single().getInt("taskId"))
            assertEquals(7, sent.single().getJSONObject("expectedGeometry").getInt("displayId"))
            releaseReply.countDown()
            val deadline = System.nanoTime() + 5_000_000_000L
            while (view.previewUi.handoffPending && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            }
            assertFalse(view.previewUi.handoffPending)
            assertTrue(view.previewUi.inputFailed)
            assertFalse(view.previewUi.frameReady)
            view.performPreviewAction(action)
            assertEquals("stale frame must not retry", 1, sent.size)
        } finally {
            releaseReply.countDown()
            guard.setKeyguardLocked(false)
            view.displayFrame(null, null, "clear")
            activity.destroy()
        }
    }

    @Test fun typingGoesToTheBackgroundAppOneFrameAtATimeAndUnsentWordsComeBack() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        shadowOf(app.getSystemService(DisplayManager::class.java).getDisplay(0)).setState(Display.STATE_ON)
        val activity = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", "typing").putExtra("package", "com.tencent.mm")).create()
        val view = activity.get()
        val sent = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()
        var reply = """{"ok":true}"""
        view.engine = { command, args -> if (command == "preview_input") { sent += JSONObject(args); reply } else """{"ok":false,"code":"NO_FRAME"}""" }
        fun field(name: String) = TaskPreviewActivity::class.java.getDeclaredField(name).apply { isAccessible = true }
        fun focusable() = view.window.attributes.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0
        var frames = 0
        fun nextFrame() = view.displayFrame(Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) },
            JSONObject().put("displayId", 7).put("width", 1080).put("height", 2400).put("rotation", 0), "7:${++frames}:$frames:960")
        fun until(what: String, done: () -> Boolean) {
            val end = System.nanoTime() + 5_000_000_000L
            awaitUntil(end, { done() }) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)) }
            assertTrue(what, done())
        }
        try {
            // 没接管时按了也不抢输入焦点。
            view.startTyping()
            assertFalse(view.previewUi.typing); assertFalse(focusable())
            field("visible").setBoolean(view, true)
            field("manual").setBoolean(view, true)
            nextFrame()
            assertTrue(PreviewAction.Type in view.previewUi.controls.secondary)
            view.performPreviewAction(PreviewAction.Type)
            assertTrue(view.previewUi.typing); assertTrue("键盘要能打到这个窗口", focusable())

            view.previewUi.draft = "晚上七点见"
            view.typingActions.onSend()
            repeat(3) { view.typingActions.onBackspace() }
            until("先写字") { sent.size == 1 && field("busy").getBoolean(view).not() }
            assertEquals("paste", sent[0].getString("action")); assertEquals("晚上七点见", sent[0].getString("text"))
            assertEquals("", view.previewUi.draft)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
            assertEquals("没有新画面之前不送下一次", 1, sent.size)
            nextFrame()
            until("连按三下退格并成一次") { sent.size == 2 && !field("busy").getBoolean(view) }
            assertEquals(67, sent[1].getInt("code")); assertEquals(3, sent[1].getInt("count"))

            reply = """{"ok":false,"code":"NO_FOCUSED_EDITABLE"}"""
            nextFrame()
            view.previewUi.draft = "没写进去的"
            view.typingActions.onSend()
            until("写不进去时把字还回来") { view.previewUi.draft == "没写进去的" }
            assertTrue(view.previewUi.inputFailed || view.previewUi.hint.type == PreviewHintType.NoEditor)
            assertEquals(PreviewHintType.NoEditor, view.previewUi.hint.type)

            view.stopTyping()
            assertFalse(view.previewUi.typing); assertFalse("收起后不再占着输入焦点", focusable())
            assertTrue(field("autoTyping").getBoolean(view))
            view.startTyping(); view.previewUi.draft = "写到一半"; view.stopTyping()
            assertTrue("写了没发就收起，不算「不想用」", field("autoTyping").getBoolean(view))
            view.previewUi.draft = ""
            view.startTyping(); view.stopTyping()
            assertFalse("什么都没写就收起：之后点输入框不再自动弹出", field("autoTyping").getBoolean(view))
            view.displayFrame(null, null, "clear")
        } finally { activity.destroy() }
    }

    @Test fun aFreshFrameDoesNotEraseThePreviousInputFailure() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        shadowOf(app.getSystemService(DisplayManager::class.java).getDisplay(0)).setState(Display.STATE_ON)
        val activity = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", "input-feedback").putExtra("package", "app.target")).create()
        val view = activity.get()
        fun field(name: String) = TaskPreviewActivity::class.java.getDeclaredField(name).apply { isAccessible = true }
        try {
            field("manual").setBoolean(view, true)
            val g = JSONObject().put("displayId", 7).put("width", 1080).put("height", 2400).put("rotation", 0)
            fun nextFrame(key: String) = view.displayFrame(
                Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }, g, key)
            nextFrame("7:1000:1:640")
            val oldGeneration = field("frameGeneration").getLong(view)
            val refreshRequests = field("frameRequests").get(view) as ReceiveChannel<*>
            assertTrue(refreshRequests.tryReceive().isFailure)
            view.acceptInputResult(JSONObject().put("ok", false).put("code", "INPUT_NOT_READY"))
            assertTrue(refreshRequests.tryReceive().isSuccess)
            val hint = view.previewUi.hint
            val failure = hint.text.toString()
            assertTrue(hint.type == PreviewHintType.InputNotReady)
            assertNull(field("geometry").get(view))
            val stale = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            view.displayFrame(stale, g, "pre-input", oldGeneration)
            assertTrue(stale.isRecycled)
            view.onConfigurationChanged(android.content.res.Configuration(view.resources.configuration).apply {
                orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
            })
            val sameBuffer = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            view.displayFrame(sameBuffer, g, "7:1000:1:960")
            assertTrue(sameBuffer.isRecycled)
            assertNull(field("geometry").get(view))
            assertFalse(view.previewUi.controls.secondaryEnabled && PreviewAction.Back in view.previewUi.controls.secondary)
            nextFrame("7:1001:2:640")
            assertEquals(failure, hint.text.toString())
            assertTrue(view.previewUi.controls.secondaryEnabled && PreviewAction.Back in view.previewUi.controls.secondary)
            view.acceptInputResult(JSONObject().put("ok", true))
            assertTrue(refreshRequests.tryReceive().isSuccess)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(801))
            nextFrame("7:1001:2:640") // A no-op input can leave the same buffer after the bounded wait.
            assertTrue(hint.type == PreviewHintType.ManualReady)
            view.displayFrame(null, null, "clear")
        } finally { activity.destroy() }
    }
}
