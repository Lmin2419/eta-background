package io.github.mangi.eta.ui.widget

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.runtime.TaskNotificationState
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.MainActivityLaunchRequests
import java.io.File
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatWidget37Test {
    private val app get() = RuntimeEnvironment.getApplication()
    private val task = TaskNotificationState("one", "chat/1", "整理购物清单", AgentOverlayStatus.Queued,
        plan = PlanTool.Progress(2, 4, "step"))

    @Test fun repeatedAndStreamingStatesDoNotRequestLauncherUpdates() = runBlocking {
        val inputs = kotlinx.coroutines.flow.flow {
            repeat(3600) { emit(listOf(task.copy(streamPreview = "frame $it"))) }
            emit(listOf(task.copy(paused = true)))
            emit(listOf(task.copy(paused = true)))
            emit(emptyList())
        }
        val updates = inputs.widgetChanges().toList()
        assertEquals(3, updates.size)
        assertTrue(updates[1].paused)
        assertEquals(0, updates.last().count)
    }

    @Test fun activeCompletedAndNoProviderAreDistinctAndVoiceIsExplicit() {
        val voice = widgetVoiceLaunch(app)
        assertEquals(Intent.ACTION_ASSIST, voice.action)
        assertEquals(io.github.mangi.eta.agent.voice.EtaVoiceAssistActivity::class.java.name, voice.component?.className)
        assertNotEquals(widgetLaunch(app).component, voice.component)
        val done = widgetTasks(listOf(task.copy(completed = true, status = AgentOverlayStatus.ResultReady)))
        assertEquals(0, done.count)
        assertEquals(task.conversationId, done.conversationId)
        assertEquals(app.getString(R.string.eta_tasks_completed), widgetStatus(app, done))
        assertNotEquals(widgetStatus(app, done), widgetStatus(app, widgetTasks(emptyList()).copy(needsSetup = true)))
        assertEquals(task.conversationId, widgetTasks(listOf(task, task.copy(completed = true))).conversationId)
    }

    @Test fun realLauncherRemoteViewsAcrossThirtyCombinations() {
        // Robolectric loads NATIVE fonts synchronously. Warm the UI thread before the first
        // Glance worker so a cold font cache cannot contend with main-loop advancement.
        assertTrue(android.graphics.Paint().measureText("Eta") > 0f)
        val recent = List(3) { io.github.mangi.eta.data.db.LauncherConversation("recent-$it", "旅行笔记 · 第 ${it + 1} 天") }
        val empty = widgetTasks(emptyList())
        val states = mapOf(
            "idle" to empty,
            "running" to widgetTasks(listOf(task.copy(status = AgentOverlayStatus.Reasoning))),
            "attention" to widgetTasks(listOf(task.copy(paused = true))),
            "completed" to widgetTasks(listOf(task.copy(completed = true, status = AgentOverlayStatus.ResultReady))),
            "setup" to empty.copy(needsSetup = true),
        )
        for (dark in listOf(false, true)) {
            for ((width, height) in listOf(128 to 128, 260 to 130, 260 to 268)) {
                for ((phase, tasks) in states) {
                    val view = render("37-widget-$phase-$width-$height-$dark", width, height, tasks.copy(recent = recent), dark)
                    assertTrue(descendants(view).any { it.isClickable })
                    if (height >= 248) assertTrue(texts(view).containsAll(recent.map { it.title }))
                }
                val largeText = render("37-widget-large-type-$width-$height-$dark", width, height,
                    states.getValue("running").copy(recent = recent), dark, 2f)
                assertTrue(descendants(largeText).any { it.isClickable })
            }
        }
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun texts(view: View) = descendants(view).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private fun render(name: String, width: Int, height: Int, tasks: WidgetTasks, dark: Boolean = false, scale: Float = 1f): View {
        val config = Configuration(app.resources.configuration).apply {
            fontScale = scale
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        }
        val context = app.createConfigurationContext(config)
        val style = widgetStyle(context, AppearanceSettings(themeMode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT))
        val widget = object : GlanceAppWidget() {
            override suspend fun provideGlance(context: Context, id: GlanceId) {
                provideContent { ChatWidgetContent(tasks, style) }
            }
        }
        val executor = Executors.newSingleThreadExecutor()
        val remote = try {
            val future = executor.submit<android.widget.RemoteViews> {
                runBlocking { widget.compose(context, size = DpSize(width.dp, height.dp)) }
            }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
            while (!future.isDone && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                Thread.sleep(5)
            }
            future.get(1, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }
        val host = FrameLayout(context)
        val view = remote.apply(context, host)
        host.addView(view)
        val density = context.resources.displayMetrics.density
        val w = (density * width).roundToInt()
        val h = (density * height).roundToInt()
        host.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        host.draw(Canvas(bitmap))
        val output = File("build/reports/device-mode/$name.png")
        output.parentFile.mkdirs()
        output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return view
    }
}
