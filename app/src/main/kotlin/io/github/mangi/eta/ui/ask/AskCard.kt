package io.github.mangi.eta.ui.ask

import io.github.mangi.eta.ui.model.TaskVisualStatus
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import io.github.mangi.eta.ui.markdown.StreamingMarkdown
import io.github.mangi.eta.ui.markdown.StreamingMarkdownState
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal enum class AskExit { Cancel, Replace, Chat }

/** ACTION_PROCESS_TEXT 不保证附带来源矩形；没有可用坐标时从卡片中心打开。 */
internal fun askOrigin(bounds: Rect?, window: Offset, size: Size): Offset {
    if (bounds == null || bounds.isEmpty) return size.center
    val point = Offset(bounds.exactCenterX(), bounds.exactCenterY()) - window
    return if (point.x in 0f..size.width && point.y in 0f..size.height) point else size.center
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AskCard(
    selection: String, files: Int, unreadable: Boolean, bounds: Rect?, reply: AskReply?,
    opening: Boolean, ready: Boolean, openError: Int?,
    ask: (String, Boolean) -> Unit, prepare: () -> Unit, finishCard: (AskExit, String) -> Unit,
) {
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    val keyboard = LocalSoftwareKeyboardController.current
    var question by rememberSaveable { mutableStateOf("") }
    var exit by remember { mutableStateOf<AskExit?>(null) }
    val destination = if (ready) AskExit.Chat else exit
    val progress = remember { Animatable(0f) }
    val finish by rememberUpdatedState(finishCard)
    val active = destination == null && !opening
    val enabled = active && reply?.busy != true
    val close by rememberUpdatedState({ if (active) exit = AskExit.Cancel })
    BackHandler { close() }
    LaunchedEffect(destination) {
        val target = when (destination) { null -> 1f; AskExit.Chat -> 2f; else -> 0f }
        if (destination != null) keyboard?.hide()
        progress.animateTo(target, motion.navigate(destination == null || destination == AskExit.Chat))
        if (destination != null) finish(destination, question)
    }
    var window by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(Size.Zero) }
    var position by remember { mutableStateOf(Offset.Zero) }
    var card by remember { mutableStateOf(Size.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        window = it.positionOnScreen()
        area = Size(it.size.width.toFloat(), it.size.height.toFloat())
    }.pointerInput(Unit) {
        detectTapGestures { point ->
            val local = point - position
            if (local.x !in 0f..card.width || local.y !in 0f..card.height) close()
        }
    }.drawBehind {
        val expand = (progress.value - 1f).coerceIn(0f, 1f)
        if (expand > 0f) drawRoundRect(colors.surfaceRaised, topLeft = position * (1f - expand),
            size = Size(card.width + (size.width - card.width) * expand, card.height + (size.height - card.height) * expand),
            cornerRadius = CornerRadius(24.dp.toPx() * (1f - expand)))
    }.safeDrawingPadding().imePadding().padding(12.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().onGloballyPositioned {
            position = it.positionOnScreen() - window
            card = Size(it.size.width.toFloat(), it.size.height.toFloat())
        }.graphicsLayer {
            val p = progress.value.coerceIn(0f, 1f)
            val travel = if (motion.reduceMotion) 0f else 1f - p
            val origin = askOrigin(bounds, window, area)
            translationX = (origin.x - position.x - size.width / 2) * travel
            translationY = (origin.y - position.y - size.height / 2) * travel
            scaleX = 1f - .82f * travel
            scaleY = scaleX
            alpha = motion.panelAlpha(p) * (2f - progress.value).coerceIn(0f, 1f)
        }.background(colors.surfaceRaised, EtaTheme.shapes.radiusLg)
            // 四个快捷问法收走、答案一行行写出来时，卡片跟着长，不一跳一跳。
            .then(if (motion.reduceMotion) Modifier else Modifier.animateContentSize(motion.calm()))
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ask_pang), Modifier.weight(1f), style = EtaTheme.type.rowTitle, color = colors.textPrimary)
                EtaIconButton({ close() }, enabled = active) {
                    Icon(EtaSymbols.Close, stringResource(R.string.action_close))
                }
            }
            if (unreadable) Text(stringResource(R.string.ask_unreadable), color = colors.dangerText)
            if (files > 0) Text(pluralStringResource(R.plurals.ask_files, files, files), color = colors.textSecondary)
            if (selection.isNotBlank()) Text(selection, maxLines = 4, overflow = TextOverflow.Ellipsis,
                style = EtaTheme.type.footnote, color = colors.textSecondary)
            if (files == 0 && selection.isBlank()) return@Column
            fun send() {
                if (!enabled) return
                keyboard?.hide()
                if (files > 0) prepare()
                else if (question.isNotBlank()) ask(question.trim(), false)
            }
            EtaTextField(question, { value ->
                val cleaned = quotedText(value).take(1000)
                question = if (value.endsWith(' ') && cleaned.length < 1000) "$cleaned " else cleaned
            }, modifier = Modifier.fillMaxWidth(), enabled = enabled,
                label = stringResource(R.string.ask_task), useLabelAsPlaceholder = true, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }))
            if (files == 0 && reply == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(R.string.ask_explain, R.string.ask_translate, R.string.ask_summarize, R.string.ask_rewrite).forEach { id ->
                        val label = stringResource(id)
                        EtaButton(label, {
                            keyboard?.hide()
                            question = label
                            ask(label, id == R.string.ask_rewrite)
                        }, enabled = enabled, kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                    }
                }
            }
            if (reply != null) key(reply.id) {
                if (reply.body.isNotEmpty()) {
                    if (reply.busy) StreamingMarkdown(remember { StreamingMarkdownState() }, reply.body, true, MarkdownTone.Answer)
                    else StaticMarkdown(reply.body, MarkdownTone.Answer)
                } else if (reply.busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusRing(TaskVisualStatus.Running, size = 16.dp, contentDescription = null)
                    Text(stringResource(R.string.ask_busy), color = colors.textSecondary)
                }
                if (reply.failed) Text(stringResource(R.string.ask_error), color = colors.dangerText)
            }
            if (openError != null) Text(stringResource(openError), color = colors.dangerText)
            val changed = question.isNotBlank() && question.trim() != reply?.command
            val replace = reply?.replace == true && !changed
            val sendQuestion = files == 0 && (changed || reply?.complete != true)
            val openLabel = stringResource(if (reply?.complete == true) R.string.ask_chat else R.string.ask_continue)
            val mainLabel = when {
                replace -> stringResource(R.string.ask_replace)
                sendQuestion -> stringResource(R.string.ask_pang)
                else -> openLabel
            }
            if (reply?.busy != true) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (replace || sendQuestion) EtaButton(openLabel, prepare, enabled = enabled, kind = EtaButtonKind.Ghost)
                EtaButton(mainLabel, {
                    when {
                        replace -> exit = AskExit.Replace
                        sendQuestion -> send()
                        else -> prepare()
                    }
                }, enabled = enabled && (!sendQuestion || question.isNotBlank()), kind = EtaButtonKind.Primary, loading = opening)
            }
        }
    }
}
