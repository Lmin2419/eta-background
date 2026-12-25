package io.github.mangi.eta.ui.widget

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.runtime.TaskNotificationState
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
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
class LauncherScenes38Test {
    private val app get() = RuntimeEnvironment.getApplication()
    private val task = TaskNotificationState("one", "chat/1", "查明天去上海的高铁", AgentOverlayStatus.Reasoning,
        plan = PlanTool.Progress(2, 4, "比较发车时间"))

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-night-xhdpi")
    fun night() = launcher("dark")

    @Test fun day() = launcher("light")
    @Test fun pattern() = launcher("pattern")

    private fun launcher(name: String) {
        assertTrue(android.graphics.Paint().measureText("Eta") > 0f)
        val recent = List(3) { io.github.mangi.eta.data.db.LauncherConversation("recent-$it", "旅行笔记 · 第 ${it + 1} 天") }
        render(name, 268, 276, widgetTasks(listOf(task)).copy(recent = recent), name == "dark")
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
        val owner = io.github.mangi.eta.agent.runtime.AgentExecutionService.Companion
        val build = owner::class.java.getDeclaredMethod("notification", Context::class.java,
            TaskNotificationState::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }
        val notification = build.invoke(owner, context, task, 321, false) as android.app.Notification
        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertFalse(notification.publicVersion.extras.getString(android.app.Notification.EXTRA_TITLE).orEmpty().contains(task.title))
        val builder = android.app.Notification.Builder.recoverBuilder(context, notification)
        val card = builder.createBigContentView() ?: builder.createContentView()
        val tray = FrameLayout(context)
        tray.addView(card.apply(context, tray))
        fun dp(v: Int) = (v * density).roundToInt()
        tray.measure(View.MeasureSpec.makeMeasureSpec(dp(368), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        assertTrue(tray.measuredHeight > 0)
        tray.layout(0, 0, dp(368), tray.measuredHeight)
        val bitmap = Bitmap.createBitmap(dp(410), dp(80) + h + tray.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(if (dark) 0xff151516.toInt() else 0xffe9e7e4.toInt())
        if (name == "pattern") repeat(12) { y ->
            repeat(9) { x ->
                paint.color = intArrayOf(0xff789197.toInt(), 0xffe09b77.toInt(), 0xffdfcc98.toInt())[(x + y) % 3]
                canvas.drawCircle(dp(50 * x).toFloat(), dp(50 * y).toFloat(), dp(32).toFloat(), paint)
            }
        }
        canvas.save()
        canvas.translate((bitmap.width - w) / 2f, dp(24).toFloat())
        host.draw(canvas)
        canvas.restore()
        canvas.translate((bitmap.width - tray.width) / 2f, (dp(56) + h).toFloat())
        paint.color = if (dark) 0xff302f2f.toInt() else android.graphics.Color.WHITE
        val radius = dp(24).toFloat()
        canvas.drawRoundRect(0f, 0f, tray.width.toFloat(), tray.height.toFloat(), radius, radius, paint)
        tray.draw(canvas)
        val output = File("build/reports/launcher38/$name.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return view
    }
}
