package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangi.eta.ui.components.coui.EtaCouiPageBackButton
import io.github.mangi.eta.ui.components.coui.LocalEtaDialogActionSink
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** Push a page over the originating form while retaining the caller's editor state. */
@Composable
internal fun EtaFormPage(show: Boolean, title: String?, onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier, summary: String? = null, grouped: Boolean = false, content: @Composable () -> Unit) {
    val motion = EtaTheme.motion
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = show
    val active = visibility.currentState || visibility.targetState
    val body: @Composable () -> Unit = {
        AnimatedVisibility(visibleState = visibility,
            enter = if (motion.reduceMotion) fadeIn(tween(motion.alertExit)) else slideInHorizontally(tween(motion.page)) { it },
            exit = if (motion.reduceMotion) fadeOut(tween(motion.alertExit)) else slideOutHorizontally(tween(motion.page)) { it }) {
            Column(modifier.fillMaxSize().background(if (grouped) EtaTheme.colors.groupedCanvas else EtaTheme.colors.canvas)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .systemBarsPadding().imePadding().semantics { title?.let { paneTitle = it } }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    EtaCouiPageBackButton(onDismissRequest)
                    Text(title.orEmpty(), Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                        style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
                }
                // 内容是一组组卡片时（[grouped]）底是浅灰、卡片自己留边；只有几个输入框时底是白的，和底部面板一样。
                Column(Modifier.fillMaxSize().padding(horizontal = if (grouped) 0.dp else 16.dp).padding(top = 4.dp, bottom = 12.dp)) {
                    summary?.let { Text(it, style = EtaTheme.type.subhead) }
                    // 整页表单自己画按钮行：从底部面板里打开时，不要把「保存」交给下面那个面板的头部。
                    CompositionLocalProvider(
                        LocalEtaDialogActionSink provides null) { content() }
                }
            }
        }
    }
    if (active) {
        EtaOverlayBackHandler(show, onDismissRequest)
        if (!EtaOverlayEntry(true, body)) Dialog(onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = false)) { body() }
    }
}
