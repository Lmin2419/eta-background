package io.github.mangi.eta.ui.widget

import io.github.mangi.eta.data.db.LauncherConversation
import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.model.TaskVisualStatus
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.accentSeedColor
import io.github.mangi.eta.ui.theme.colors
import io.github.mangi.eta.ui.theme.usesGeneratedAccent
import kotlinx.coroutines.flow.first

internal data class WidgetPalette(val canvas: Color, val input: Color, val text: Color, val secondary: Color, val accent: Color)
internal data class WidgetStyle(val day: WidgetPalette, val night: WidgetPalette) {
    fun color(select: (WidgetPalette) -> Color) = ColorProvider(select(day), select(night))
}

internal fun widgetStyle(context: Context, appearance: AppearanceSettings): WidgetStyle {
    fun palette(dark: Boolean): WidgetPalette {
        val colors = appearance.themePreset.colors(dark)
        val accent = when {
            !appearance.usesGeneratedAccent -> colors.accent
            appearance.accentColor == AppearanceAccentColor.SYSTEM -> EtaGlow.systemAccent(context) ?: colors.accent
            else -> appearance.accentSeedColor()
        }
        return WidgetPalette(colors.surfaceRaised,
            colors.controlFill, colors.textPrimary, colors.textSecondary, accent)
    }
    return WidgetStyle(palette(appearance.themeMode == AppearanceThemeMode.DARK),
        palette(appearance.themeMode != AppearanceThemeMode.LIGHT))
}

internal class ChatWidget : GlanceAppWidget() {
    // Preserve the old short strip on launchers that kept the previous minimum size.
    override val sizeMode = SizeMode.Responsive(setOf(
        DpSize(104.dp, 64.dp), DpSize(150.dp, 64.dp), DpSize(104.dp, 104.dp),
        DpSize(205.dp, 112.dp), DpSize(205.dp, 130.dp), DpSize(250.dp, 180.dp), DpSize(230.dp, 248.dp),
    ))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val latest = ChatWidgetUpdates.snapshot
        val initial = latest.value ?: ChatWidgetUpdates.states(context).first()
        provideContent {
            val snapshot by latest.collectAsState()
            val (tasks, style) = snapshot ?: initial
            ChatWidgetContent(tasks, style)
        }
    }
}

class ChatWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ChatWidget()
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, manager, appWidgetIds)
        ChatWidgetUpdates.installationChanged()
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        ChatWidgetUpdates.installationChanged()
    }
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        ChatWidgetUpdates.installationChanged()
    }
}

@Composable
internal fun ChatWidgetContent(tasks: WidgetTasks, style: WidgetStyle) {
    val context = LocalContext.current
    val size = LocalSize.current
    val expanded = size.height >= 112.dp && size.width >= 205.dp
    val large = expanded && size.height >= 248.dp
    val scale = context.resources.configuration.fontScale
    val voice = GlanceModifier.clickable(actionStartActivity(widgetVoiceLaunch(context)))
        .semantics { contentDescription = context.getString(R.string.voice_tap_to_speak) }
    val background = GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp)
        .background(ImageProvider(R.drawable.chat_widget_background), colorFilter = ColorFilter.tint(style.color { it.canvas })).padding(if (expanded) 12.dp else 8.dp)
    val compose = GlanceModifier.cornerRadius(18.dp).background(ImageProvider(R.drawable.chat_widget_input), colorFilter = ColorFilter.tint(style.color { it.input }))
        .clickable(actionStartActivity(widgetLaunch(context)))
        .semantics { contentDescription = context.getString(R.string.widget_compose) }
    if (expanded) {
        Column(background, verticalAlignment = Alignment.CenterVertically) {
            Row(GlanceModifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(compose.defaultWeight().fillMaxHeight().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ComposerLabel(style, iconOnly = scale >= 1.5f)
                }
                Spacer(GlanceModifier.width(8.dp))
                Box(GlanceModifier.size(44.dp).cornerRadius(22.dp)
                    .background(ImageProvider(R.drawable.chat_widget_input), colorFilter = ColorFilter.tint(style.color { it.input }))
                    .then(voice), contentAlignment = Alignment.Center) { WidgetMic(style) }
            }
            Spacer(GlanceModifier.height(4.dp))
            TaskRow(tasks, style, compact = false, modifier = GlanceModifier.fillMaxWidth().defaultWeight())
            if (large) {
                tasks.recent.take(3).forEach { chat ->
                    RecentWidgetRow(chat, style, GlanceModifier.fillMaxWidth().height(44.dp))
                }
            } else if (size.height >= 180.dp && tasks.recent.isNotEmpty() && scale < 1.5f) {
                // Legacy 250 × 180 installation. Keep two accessible, independent touch targets.
                Row(GlanceModifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    tasks.recent.take(2).forEach { chat ->
                        RecentWidgetRow(chat, style, GlanceModifier.defaultWeight().fillMaxHeight())
                    }
                }
            }
        }
    } else if (size.height >= 104.dp || size.width < 150.dp) {
        val stateLabel = widgetStatus(context, tasks)
        val taskId = tasks.conversationId?.takeIf { it.isNotBlank() }
        val compactLabel = when {
            tasks.needsSetup -> stateLabel
            tasks.count > 0 || tasks.finished != null -> stateLabel
            else -> context.getString(R.string.voice_tap_to_speak)
        }
        val action = when {
            taskId != null -> actionStartActivity(widgetLaunch(context, taskId))
            tasks.needsSetup -> actionStartActivity(widgetLaunch(context))
            else -> actionStartActivity(widgetVoiceLaunch(context))
        }
        Box(background.clickable(action).semantics { contentDescription = compactLabel }, contentAlignment = Alignment.Center) {
            if (tasks.count > 0 || tasks.finished != null) {
                TaskGlyph(tasks, style, large = size.height >= 104.dp)
            } else if (tasks.needsSetup) {
                Text(stateLabel, style = TextStyle(color = style.color { it.text }, fontWeight = FontWeight.Medium,
                    fontSize = EtaTypography.caption.fontSize), maxLines = if (size.height >= 104.dp) 2 else 1)
            } else {
                WidgetMic(style)
            }
        }
    } else {
        Row(background, verticalAlignment = Alignment.CenterVertically) {
            val iconOnly = tasks.count > 0 || scale >= 1.5f
            Row(compose.defaultWeight().fillMaxHeight().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = if (iconOnly) Alignment.CenterHorizontally else Alignment.Start) {
                ComposerLabel(style, iconOnly)
            }
            if (tasks.count > 0) TaskRow(tasks, style, compact = true, modifier = GlanceModifier.width(48.dp).fillMaxHeight())
        }
    }
}

@Composable
private fun WidgetMic(style: WidgetStyle) {
    val microphone = remember {
        createBitmap(64, 64).also { image ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                strokeWidth = 4.5f
                strokeCap = Paint.Cap.ROUND
                this.style = Paint.Style.STROKE
            }
            with(Canvas(image)) {
                drawRoundRect(23f, 6f, 41f, 38f, 9f, 9f, paint)
                drawArc(14f, 11f, 50f, 47f, 0f, 180f, false, paint)
                drawLine(32f, 47f, 32f, 57f, paint)
                drawLine(24f, 57f, 40f, 57f, paint)
            }
        }
    }
    Image(ImageProvider(microphone), null, GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(style.color { it.text }))
}

@Composable
private fun RecentWidgetRow(chat: LauncherConversation, style: WidgetStyle, modifier: GlanceModifier) {
    val context = LocalContext.current
    val label = chat.title.ifBlank { context.getString(R.string.hig_widget_untitled) }
    Row(modifier.clickable(actionStartActivity(widgetLaunch(context, chat.id)))
        .semantics { contentDescription = label }.padding(start = if (LocalSize.current.height >= 248.dp) 40.dp else 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = TextStyle(color = style.color { it.text }, fontSize = EtaTypography.footnote.fontSize), maxLines = 1)
    }
}

@Composable
private fun ComposerLabel(style: WidgetStyle, iconOnly: Boolean = false) {
    Image(ImageProvider(R.drawable.ic_widget_compose), null, GlanceModifier.size(20.dp),
        colorFilter = ColorFilter.tint(style.color { it.text }))
    if (iconOnly) return
    Spacer(GlanceModifier.width(8.dp))
    Text(LocalContext.current.getString(R.string.widget_compose),
        style = TextStyle(color = style.color { it.text }, fontWeight = FontWeight.Medium, fontSize = EtaTypography.callout.fontSize), maxLines = 1)
}

internal fun widgetStatus(context: Context, tasks: WidgetTasks): String = when {
    tasks.needsSetup -> context.getString(R.string.onboarding_step_model_title)
    tasks.finished == TaskVisualStatus.Success -> context.getString(R.string.eta_tasks_completed)
    tasks.finished == TaskVisualStatus.Failed -> context.getString(R.string.task_visual_failed)
    tasks.finished != null -> context.getString(R.string.task_public_needs_you)
    tasks.count == 0 -> context.getString(R.string.widget_idle)
    tasks.paused -> context.getString(R.string.widget_paused)
    tasks.currentStep != null && tasks.totalSteps != null -> context.getString(R.string.widget_step, tasks.currentStep, tasks.totalSteps)
    else -> context.getString(R.string.widget_running, tasks.count)
}

@Composable
private fun TaskGlyph(tasks: WidgetTasks, style: WidgetStyle, large: Boolean) {
    val compact = GlanceModifier.size(if (large) 38.dp else 20.dp)
    when {
        tasks.finished != null -> {
            val done = tasks.finished == TaskVisualStatus.Success
            val glyph = remember(done) {
                createBitmap(64, 64).also { image ->
                    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        strokeWidth = 5f
                        strokeCap = Paint.Cap.ROUND
                        this.style = Paint.Style.STROKE
                    }
                    with(Canvas(image)) {
                        drawCircle(32f, 32f, 27f, stroke)
                        if (done) {
                            drawLine(19f, 33f, 28f, 42f, stroke)
                            drawLine(28f, 42f, 46f, 22f, stroke)
                        } else {
                            drawLine(32f, 18f, 32f, 35f, stroke)
                            drawPoint(32f, 45f, stroke)
                        }
                    }
                }
            }
            Image(ImageProvider(glyph), null, compact, colorFilter = ColorFilter.tint(style.color { if (done) it.accent else it.text }))
        }
        tasks.paused -> Image(ImageProvider(R.drawable.ic_widget_pause), null, compact,
            colorFilter = ColorFilter.tint(style.color { it.secondary }))
        else -> {
            val ring = remember(tasks.currentStep, tasks.totalSteps) { progressRing(tasks.currentStep, tasks.totalSteps) }
            Image(ImageProvider(ring), null, GlanceModifier.size(if (large) 68.dp else 20.dp),
                colorFilter = ColorFilter.tint(style.color { it.accent }))
        }
    }
}

@Composable
private fun TaskRow(tasks: WidgetTasks, style: WidgetStyle, compact: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    val status = widgetStatus(context, tasks)
    val hasTask = tasks.count > 0 || tasks.finished != null
    val recentSpace = if (LocalSize.current.height >= 248.dp) tasks.recent.size.coerceAtMost(3) * 44
        else if (LocalSize.current.height >= 180.dp && tasks.recent.isNotEmpty()) 44 else 0
    val roomForDetail = LocalSize.current.height.value - 72 - recentSpace >= 36 * context.resources.configuration.fontScale
    val title = tasks.title.ifBlank { status }
    val action = when {
        !tasks.conversationId.isNullOrBlank() -> GlanceModifier.clickable(actionStartActivity(widgetLaunch(context, tasks.conversationId)))
        tasks.needsSetup -> GlanceModifier.clickable(actionStartActivity(widgetLaunch(context)))
        else -> GlanceModifier
    }
    Row(modifier.then(action).semantics { contentDescription = if (!hasTask) status else "$title, $status" }
        .padding(horizontal = if (compact) 2.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start) {
        if (hasTask) TaskGlyph(tasks, style, large = false)
        if (!compact) {
            if (hasTask) Spacer(GlanceModifier.width(8.dp))
            Column {
                val showTitle = hasTask && (roomForDetail || tasks.finished == null)
                if (showTitle) Text(title, style = TextStyle(color = style.color { it.text }, fontWeight = FontWeight.Medium,
                    fontSize = if (roomForDetail) EtaTypography.subhead.fontSize else EtaTypography.footnote.fontSize), maxLines = 1)
                if (!showTitle || (roomForDetail && status != title)) Text(status, style = TextStyle(color = style.color { it.secondary },
                    fontSize = EtaTypography.footnote.fontSize), maxLines = 1)
            }
        } else if (tasks.count > 1) {
            Spacer(GlanceModifier.width(3.dp))
            Text(tasks.count.toString(), style = TextStyle(color = style.color { it.text }, fontSize = EtaTypography.caption.fontSize), maxLines = 1)
        }
    }
}

// RemoteViews must have a visible first frame, even on launchers that suspend animations.
private fun progressRing(step: Int?, total: Int?): Bitmap {
    val ring = createBitmap(64, 64)
    val canvas = Canvas(ring)
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        alpha = 62
    }
    canvas.drawCircle(32f, 32f, 26f, stroke)
    stroke.alpha = 255
    val sweep = if (step != null && total != null && total > 0) 360f * step.coerceIn(0, total) / total else 96f
    canvas.drawArc(6f, 6f, 58f, 58f, -90f, sweep, false, stroke)
    return ring
}
