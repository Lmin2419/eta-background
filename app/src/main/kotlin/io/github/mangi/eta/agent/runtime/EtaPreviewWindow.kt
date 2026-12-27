package io.github.mangi.eta.agent.runtime

import android.animation.TimeInterpolator
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.EtaSymbols

import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** Damped spring curve over the design's long duration; only the resize interpolator changes. */
internal val PreviewResizeInterpolator = TimeInterpolator { fraction ->
    val motion = EtaMotion()
    val damping = motion.dampingRatio.toDouble()
    val omega = kotlin.math.sqrt(motion.stiffness.toDouble())
    val remainder = kotlin.math.sqrt(1.0 - damping * damping)
    fun response(t: Double): Double = 1.0 - kotlin.math.exp(-damping * omega * t) *
        (kotlin.math.cos(omega * remainder * t) + damping / remainder * kotlin.math.sin(omega * remainder * t))
    val duration = motion.long / 1000.0
    (response(fraction * duration) / response(duration)).toFloat()
}

internal class PreviewHint {
    var type = PreviewHintType.Connecting
    var text by mutableStateOf("")
}

internal class PreviewPresentation {
    val hint = PreviewHint()
    var controls by mutableStateOf(PreviewWindowMapper.map(PreviewSnapshot(
        TaskVisualStatus.Running, false, false, false, false, false, false, false, false)))
    var appName by mutableStateOf("")
    var appIcon by mutableStateOf<Drawable?>(null)
    var expanded by mutableStateOf(false)
    var manual by mutableStateOf(false)
    var inputFailed by mutableStateOf(false)
    var handoffPending by mutableStateOf(false)
    var frameUnavailable by mutableStateOf(false)
    var frameReady by mutableStateOf(false)
    var taskStopped by mutableStateOf(false)
    var step by mutableStateOf("")
    var result by mutableStateOf("")
    var failureReason by mutableStateOf("")
    /** 打字条开着；[draft] 是还没写进后台应用的字。 */
    var typing by mutableStateOf(false)
    var draft by mutableStateOf("")
}

@Composable
internal fun EtaPreviewWindow(ui: PreviewPresentation, picture: TaskPreviewImageView,
    onAction: (PreviewAction) -> Unit, onZoom: () -> Unit, onClose: () -> Unit,
    typing: PreviewTypingActions = PreviewTypingActions()) {
    val colors = EtaTheme.colors
    val controls = ui.controls
    val terminal = controls.mode == PreviewMode.Completed || controls.mode == PreviewMode.Incomplete
    val pageReleased = terminal && ui.frameUnavailable && !ui.frameReady
    val status = when (controls.mode) {
        PreviewMode.Running, PreviewMode.Handoff -> TaskVisualStatus.Running
        PreviewMode.Manual, PreviewMode.Paused -> TaskVisualStatus.Paused
        PreviewMode.NeedsAttention -> TaskVisualStatus.Attention
        PreviewMode.Completed -> TaskVisualStatus.Success
        PreviewMode.Incomplete -> TaskVisualStatus.Failed
    }
    Column(Modifier.fillMaxSize().etaElevation(EtaElevation.E3, EtaTheme.shapes.radiusXl)
        .clip(EtaTheme.shapes.radiusXl).background(colors.surface)
        .border(1.dp, colors.outline, EtaTheme.shapes.radiusXl).imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            AndroidView(factory = { context -> ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                update = { it.setImageDrawable(ui.appIcon) }, modifier = Modifier.size(24.dp))
            val statusLabel = when {
                controls.mode == PreviewMode.Manual -> stringResource(R.string.preview_manual_status)
                terminal && ui.taskStopped -> stringResource(R.string.task_short_stopped)
                else -> status.label()
            }
            Column(Modifier.weight(1f).padding(start = 6.dp)
                .clearAndSetSemantics { contentDescription = listOf(ui.appName, statusLabel, ui.step).filter { it.isNotBlank() }.joinToString(", ") }) {
                Text(ui.appName, color = colors.textPrimary, style = EtaTheme.type.footnote,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusRing(status, size = 10.dp, contentDescription = null)
                    Text(statusLabel, Modifier.weight(1f, fill = false).testTag("preview_status"),
                        color = status.textColor(), style = EtaTheme.type.caption,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
            EtaIconButton(onClick = onZoom, enabled = controls.zoomEnabled, modifier = Modifier.testTag("preview_zoom")) {
                Icon(if (ui.expanded) EtaSymbols.CloseFullscreen else EtaSymbols.OpenInFull,
                    stringResource(if (ui.expanded) R.string.preview_collapse else R.string.preview_expand),
                    tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            }
            EtaIconButton(onClick = onClose, modifier = Modifier.testTag("preview_close")) {
                Icon(EtaSymbols.Close, stringResource(R.string.action_close), tint = colors.textPrimary, modifier = Modifier.size(20.dp))
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).clip(EtaShapes.radiusMd)
            .border(if (ui.manual) 2.dp else 1.dp, if (ui.manual) colors.accent else colors.outline, EtaShapes.radiusMd)) {
            // This is the very same view, listener and FIT_CENTER geometry as before Compose.
            AndroidView(factory = { picture }, modifier = Modifier.fillMaxSize().testTag("preview_frame"))
            if (pageReleased) {
                Text(stringResource(R.string.preview_page_released),
                    Modifier.align(Alignment.BottomCenter).padding(16.dp).testTag("preview_page_released"),
                    color = colors.textTertiary, style = EtaTheme.type.footnote, maxLines = 1)
            }
        }
        // 打字时只留画面和打字条：键盘占了半屏，其余的先让位。
        if (ui.typing && controls.mode == PreviewMode.Manual) {
            PreviewTypingBar(ui, typing)
            return@Column
        }
        val hint = when {
            ui.inputFailed -> ui.hint.text
            controls.mode == PreviewMode.Manual && ui.frameReady -> stringResource(R.string.preview_manual_hint)
            controls.mode == PreviewMode.Handoff -> stringResource(R.string.preview_wait)
            controls.mode == PreviewMode.Paused -> stringResource(R.string.preview_paused_hint)
            controls.mode == PreviewMode.Completed -> ui.result.ifBlank { if (pageReleased) status.label() else ui.hint.text }
            controls.mode == PreviewMode.NeedsAttention -> ui.result.ifBlank { ui.step.ifBlank { ui.hint.text } }
            controls.mode == PreviewMode.Incomplete -> ui.failureReason.ifBlank {
                if (ui.taskStopped) stringResource(R.string.task_short_stopped) else if (pageReleased) status.label() else ui.hint.text
            }
            controls.mode == PreviewMode.Running && !ui.frameReady -> stringResource(PreviewHintType.WaitingFrame.resourceId)
            controls.mode == PreviewMode.Running && !ui.frameUnavailable -> ui.step.ifBlank { ui.hint.text }
            else -> ui.hint.text
        }
        // Measure two localized lines once per font configuration. Fallback CJK font metrics
        // differ from the Latin metrics used by minLines, so minLines alone can still jump.
        val lineSample = stringResource(PreviewHintType.ManualReady.resourceId)
        val hintHeight = with(LocalDensity.current) {
            rememberTextMeasurer().measure("$lineSample\n$lineSample", style = EtaTheme.type.footnote).size.height.toDp()
        }
        Box(Modifier.fillMaxWidth().height(hintHeight + 20.dp).testTag("preview_hint_area")) {
            Text(hint, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("preview_hint"),
                color = if (ui.inputFailed || controls.mode == PreviewMode.Incomplete) colors.danger else colors.textSecondary,
                style = EtaTheme.type.footnote, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (controls.mode == PreviewMode.Manual && ui.expanded) {
            EtaButton(
                previewActionLabel(PreviewAction.BringToFront, controls.mode),
                { onAction(PreviewAction.BringToFront) },
                enabled = controls.secondaryEnabled, kind = EtaButtonKind.Tonal,
                minHeight = 48.dp, modifier = Modifier.fillMaxWidth().testTag("preview_foreground"),
            )
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth().testTag("preview_actions"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (terminal) {
                (listOf(controls.primary) + controls.secondary).forEach { action ->
                    val enabled = if (action == controls.primary) controls.primaryEnabled else controls.secondaryEnabled
                    if (action == PreviewAction.TakeOver) {
                        PreviewSecondaryAction(action, controls.mode, enabled, size = 40.dp,
                            label = stringResource(R.string.preview_operate_page)) { onAction(action) }
                    } else {
                        EtaButton(previewActionLabel(action, controls.mode), { onAction(action) },
                            enabled = enabled, kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small,
                            minHeight = 40.dp, minWidth = 0.dp, insideMargin = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(1f).height(40.dp).testTag("preview_terminal_${action.name}"))
                    }
                }
            } else {
                EtaButton(previewActionLabel(controls.primary, controls.mode), { onAction(controls.primary) },
                    enabled = controls.primaryEnabled, kind = EtaButtonKind.Primary, size = EtaButtonSize.Regular,
                    loading = controls.mode == PreviewMode.Handoff, minHeight = 48.dp, minWidth = 0.dp,
                    modifier = Modifier.weight(1f).testTag("preview_primary"))
                // 小窗放不下三个按钮，打字在放大以后才有（接管时会自动放大）。
                controls.secondary.filter { it != PreviewAction.Type || ui.expanded }.forEach { action ->
                    PreviewSecondaryAction(action, controls.mode, controls.secondaryEnabled) { onAction(action) }
                }
            }
        }
    }
}

@Composable
internal fun previewActionLabel(action: PreviewAction, mode: PreviewMode): String = stringResource(when (action) {
    PreviewAction.TakeOver -> if (mode == PreviewMode.NeedsAttention) R.string.preview_handle else R.string.preview_takeover
    PreviewAction.BringToFront -> R.string.preview_bring_to_front
    PreviewAction.Pause -> R.string.overlay_pause
    PreviewAction.Resume -> R.string.overlay_resume
    PreviewAction.ReturnToAi -> R.string.preview_return_ai
    PreviewAction.Type -> R.string.preview_type
    PreviewAction.Back -> R.string.preview_back
    PreviewAction.OpenApp -> R.string.background_open_app
    PreviewAction.Close -> R.string.action_close
    PreviewAction.OpenConversation -> R.string.overlay_open_conversation
    PreviewAction.Wait -> R.string.preview_wait
})

@Composable
private fun PreviewSecondaryAction(action: PreviewAction, mode: PreviewMode, enabled: Boolean,
    label: String = previewActionLabel(action, mode), size: Dp = 48.dp, onClick: () -> Unit) {
    val icon = when (action) {
        PreviewAction.TakeOver -> EtaSymbols.TouchApp
        PreviewAction.Pause -> EtaSymbols.Pause
        PreviewAction.Resume -> EtaSymbols.PlayArrow
        PreviewAction.ReturnToAi -> EtaSymbols.SmartToy
        PreviewAction.Type -> EtaSymbols.Keyboard
        PreviewAction.Back -> EtaSymbols.ChevronLeft
        PreviewAction.OpenApp, PreviewAction.BringToFront -> EtaSymbols.OpenInNew
        PreviewAction.Close -> EtaSymbols.Close
        PreviewAction.OpenConversation -> EtaSymbols.ChatBubble
        PreviewAction.Wait -> EtaSymbols.HourglassEmpty
    }
    EtaIconButton(onClick, enabled = enabled,
        modifier = Modifier.size(size).border(1.dp, EtaTheme.colors.outlineStrong, CircleShape).testTag("preview_secondary")) {
        Icon(icon, label, tint = EtaTheme.colors.textPrimary, modifier = Modifier.size(24.dp))
    }
}
