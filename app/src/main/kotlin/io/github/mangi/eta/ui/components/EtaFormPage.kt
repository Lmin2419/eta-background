package io.github.mangi.eta.ui.components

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
    modifier: Modifier = Modifier, summary: String? = null, content: @Composable () -> Unit) {
    val motion = EtaTheme.motion
    val visibility = remember { androidx.compose.animation.core.MutableTransitionState(false) }
    visibility.targetState = show
    val active = visibility.currentState || visibility.targetState
    val body: @Composable () -> Unit = {
        AnimatedVisibility(visibleState = visibility,
            enter = if (motion.reduceMotion) fadeIn(tween(motion.alertExit)) else slideInHorizontally(tween(motion.page)) { it },
            exit = if (motion.reduceMotion) fadeOut(tween(motion.alertExit)) else slideOutHorizontally(tween(motion.page)) { it }) {
            Column(modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .systemBarsPadding().imePadding().semantics { title?.let { paneTitle = it } }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    io.github.mangi.eta.ui.components.coui.EtaCouiPageBackButton(onDismissRequest)
                    Text(title.orEmpty(), Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                        style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
                }
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    summary?.let { Text(it, style = EtaTheme.type.subhead) }
                    // 整页表单自己画按钮行：从底部面板里打开时，不要把「保存」交给下面那个面板的头部。
                    androidx.compose.runtime.CompositionLocalProvider(
                        io.github.mangi.eta.ui.components.coui.LocalEtaDialogActionSink provides null) { content() }
                }
            }
        }
    }
    if (active) {
        EtaOverlayBackHandler(show, onDismissRequest)
        if (!EtaOverlayEntry(true, body)) androidx.compose.ui.window.Dialog(onDismissRequest,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { body() }
    }
}
