package io.github.mangi.eta.ui.widget

import io.github.mangi.eta.ui.theme.EtaTypography
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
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
        return WidgetPalette(colors.canvas,
            colors.surfaceSunken, colors.textPrimary, colors.textSecondary, accent)
    }
    return WidgetStyle(palette(appearance.themeMode == AppearanceThemeMode.DARK),
        palette(appearance.themeMode != AppearanceThemeMode.LIGHT))
}

internal class ChatWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(150.dp, 64.dp), DpSize(205.dp, 130.dp), DpSize(250.dp, 180.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val states = ChatWidgetUpdates.states(context)
        val initial = states.first()
        provideContent {
            val snapshot by states.collectAsState(initial)
            ChatWidgetContent(snapshot.first, snapshot.second)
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
    val expanded = LocalSize.current.height >= 130.dp && LocalSize.current.width >= 205.dp
    val background = GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(24.dp)
        .background(ImageProvider(R.drawable.chat_widget_background), colorFilter = ColorFilter.tint(style.color { it.canvas })).padding(if (expanded) 12.dp else 8.dp)
    val compose = GlanceModifier.cornerRadius(18.dp).background(ImageProvider(R.drawable.chat_widget_input), colorFilter = ColorFilter.tint(style.color { it.input }))
        .clickable(actionStartActivity(widgetLaunch(context)))
        .semantics { contentDescription = context.getString(R.string.widget_compose) }
    if (expanded) {
        Column(background, verticalAlignment = Alignment.CenterVertically) {
            Row(compose.fillMaxWidth().height(if (tasks.recent.isEmpty()) 48.dp else 44.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                ComposerLabel(style)
            }
            Spacer(GlanceModifier.height(6.dp))
            TaskRow(tasks, style, compact = false, modifier = GlanceModifier.fillMaxWidth().defaultWeight())
            if (tasks.recent.isNotEmpty()) {
                Row(GlanceModifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    tasks.recent.forEach { chat ->
                        val label = chat.title.ifBlank { context.getString(R.string.hig_widget_untitled) }
                        Row(GlanceModifier.defaultWeight().fillMaxHeight().clickable(actionStartActivity(widgetLaunch(context, chat.id)))
                            .semantics { contentDescription = label }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(label, style = TextStyle(color = style.color { it.text }, fontSize = EtaTypography.footnote.fontSize), maxLines = 1)
                        }
                    }
                }
            }
        }
    } else {
        Row(background, verticalAlignment = Alignment.CenterVertically) {
            val iconOnly = tasks.count > 0 || context.resources.configuration.fontScale >= 1.5f
            Row(compose.defaultWeight().fillMaxHeight().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = if (iconOnly) Alignment.CenterHorizontally else Alignment.Start) {
                ComposerLabel(style, iconOnly)
            }
            if (tasks.count > 0) TaskRow(tasks, style, compact = true, modifier = GlanceModifier.width(48.dp).fillMaxHeight())
        }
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

@Composable
private fun TaskRow(tasks: WidgetTasks, style: WidgetStyle, compact: Boolean, modifier: GlanceModifier) {
    val context = LocalContext.current
    val status = when {
        tasks.count == 0 -> context.getString(R.string.widget_idle)
        tasks.paused -> context.getString(R.string.widget_paused)
        tasks.currentStep != null && tasks.totalSteps != null -> context.getString(R.string.widget_step, tasks.currentStep, tasks.totalSteps)
        else -> context.getString(R.string.widget_running, tasks.count)
    }
    val roomForDetail = LocalSize.current.height.value - 78 >= 36 * context.resources.configuration.fontScale
    val title = tasks.title.ifBlank { context.getString(R.string.widget_running, tasks.count) }
    val action = tasks.conversationId?.takeIf { it.isNotBlank() }?.let {
        GlanceModifier.clickable(actionStartActivity(widgetLaunch(context, it)))
    } ?: GlanceModifier
    Row(modifier.then(action).semantics { contentDescription = if (tasks.count == 0) status else "$title, $status" }
        .padding(horizontal = if (compact) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start) {
        if (tasks.count > 0) {
            if (tasks.paused) {
                Image(ImageProvider(R.drawable.ic_widget_pause), null, GlanceModifier.size(18.dp),
                    colorFilter = ColorFilter.tint(style.color { it.secondary }))
            } else {
                val ring = remember(tasks.currentStep, tasks.totalSteps) { progressRing(tasks.currentStep, tasks.totalSteps) }
                Image(ImageProvider(ring), null, GlanceModifier.size(20.dp),
                    colorFilter = ColorFilter.tint(style.color { it.accent }))
            }
        }
        if (!compact) {
            if (tasks.count > 0) Spacer(GlanceModifier.width(9.dp))
            Column {
                if (tasks.count > 0) Text(title, style = TextStyle(color = style.color { it.text }, fontWeight = FontWeight.Medium), maxLines = 1)
                if (tasks.count == 0 || roomForDetail) Text(status, style = TextStyle(color = style.color { it.secondary }, fontSize = EtaTypography.footnote.fontSize), maxLines = 1)
            }
        } else if (tasks.count > 1) {
            Spacer(GlanceModifier.width(3.dp))
            Text(tasks.count.toString(), style = TextStyle(color = style.color { it.text }, fontSize = EtaTypography.caption.fontSize), maxLines = 1)
        }
    }
}

// RemoteViews must have a visible first frame, even on launchers that suspend animations.
private fun progressRing(step: Int?, total: Int?): Bitmap {
    val ring = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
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
