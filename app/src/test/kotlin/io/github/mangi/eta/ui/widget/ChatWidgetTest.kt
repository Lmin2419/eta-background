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
class ChatWidgetTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val task = TaskNotificationState("one", "chat/1", "整理购物清单", AgentOverlayStatus.Queued,
        plan = PlanTool.Progress(2, 4, "step"))

    @Test fun projectionSkipsFinishedCardsAndSelectsAnOpenableTask() {
        val cards = listOf(task.copy(completed = true), task.copy(conversationId = null),
            task.copy(title = "Title\nprivate details", paused = true))
        assertEquals(WidgetTasks(2, "chat/1", "Title", true, 2, 4), widgetTasks(cards))
        assertEquals(0, widgetTasks(cards.map { it.copy(completed = true) }).count)
    }

    @Test fun composerAndTaskHaveDistinctReplayableDestinations() {
        val composer = MainActivityLaunchRequests().accept(widgetLaunch(app))
        assertTrue(composer.newChat && composer.composeReply)
        val state = Bundle().also(composer::saveTo)
        assertEquals(composer, MainActivityLaunchRequests.restore(state, null))
        assertFalse(MainActivityLaunchRequests().accept(Intent(MainActivity.ACTION_NEW_CHAT)).composeReply)
        val intent = widgetLaunch(app, "chat/1")
        assertFalse(intent.filterEquals(widgetLaunch(app, "chat/2")))
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals("chat/1", MainActivityLaunchRequests().accept(intent).conversationId)
    }

    @Test fun remoteViewsRenderBothSizesAndOpenTheirDestinations() {
        val expanded = render("widget-active", 250, 150, widgetTasks(listOf(task)))
        clickLabel(expanded, app.getString(R.string.widget_compose))
        assertTrue(MainActivityLaunchRequests().accept(shadowOf(app).nextStartedActivity).composeReply)
        clickLabel(expanded, task.title)
        assertEquals(task.conversationId, MainActivityLaunchRequests().accept(shadowOf(app).nextStartedActivity).conversationId)
        assertTrue(texts(expanded).contains(app.getString(R.string.widget_step, 2, 4)))
        val recents = listOf(io.github.mangi.eta.data.db.LauncherConversation("r1", "购物单"),
            io.github.mangi.eta.data.db.LauncherConversation("r2", "行程安排"))
        val medium = render("widget-medium-recents", 250, 180, widgetTasks(listOf(task)).copy(recent = recents))
        for (recent in recents) {
            clickLabel(medium, recent.title)
            assertEquals(recent.id, MainActivityLaunchRequests().accept(shadowOf(app).nextStartedActivity).conversationId)
        }
        val idle = render("widget-compact", 150, 64, widgetTasks(emptyList()))
        assertTrue(app.getString(R.string.widget_compose) in texts(idle))
        assertFalse(app.getString(R.string.widget_idle) in texts(idle))
        val tight = render("widget-compact-active", 150, 64, widgetTasks(listOf(task)), scale = 2f)
        assertTrue(descendants(tight).any { it.contentDescription == app.getString(R.string.widget_compose) })
        val minimum = render("widget-expanded-large", 205, 130, widgetTasks(listOf(task)), scale = 2f)
        assertTrue(task.title in texts(minimum))
        assertFalse(app.getString(R.string.widget_step, 2, 4) in texts(minimum))
        val paused = render("widget-dark-large", 250, 180, widgetTasks(listOf(task.copy(paused = true))), true, 2f)
        assertTrue(app.getString(R.string.widget_paused) in texts(paused))
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun texts(view: View) = descendants(view).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private fun clickLabel(view: View, label: String) {
        var target = descendants(view).filterIsInstance<TextView>().first { it.text.toString() == label } as View
        while (!target.isClickable) target = target.parent as View
        assertTrue(target.performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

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
