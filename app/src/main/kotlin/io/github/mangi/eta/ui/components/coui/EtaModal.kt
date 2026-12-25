package io.github.mangi.eta.ui.components.coui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.DialogLayout

/** Nested scaffolds (e.g. independent previews) may own their own overlay stack. */
internal val LocalEtaModalInRoot = staticCompositionLocalOf { true }

internal fun modalFraction(open: Float, pulled: Float, back: Float) =
    (open * (1f - pulled.coerceIn(0f, 1f)) * (1f - back.coerceIn(0f, 1f))).coerceIn(0f, 1f)

internal fun Color.modalScrim(progress: Float) = copy(alpha = alpha * progress.coerceIn(0f, 1f))

/**
 * Keep Miuix's overlay stack but turn off its independent fade. One value drives the
 * scrim and the surface, also while the user is dragging or reversing navigation.
 */
@Composable
internal fun EtaModal(
    show: Boolean,
    dismissible: Boolean,
    onDismiss: () -> Unit,
    onDismissFinished: (() -> Unit)?,
    centered: Boolean,
    renderInRoot: Boolean = LocalEtaModalInRoot.current,
    pull: () -> Float = { 0f },
    content: @Composable (progress: () -> Float, opening: () -> Float) -> Unit,
) {
    val visible = remember { mutableStateOf(show) }
    val motion = EtaTheme.motion
    val locals = currentCompositionLocalContext
    val scrim = EtaTheme.colors.scrim
    val reveal = remember { Animatable(0f) }
    val finished by rememberUpdatedState(onDismissFinished)
    val dismiss by rememberUpdatedState { if (show && dismissible) onDismiss() }
    LaunchedEffect(show, motion) {
        if (!show && !visible.value) return@LaunchedEffect
        visible.value = true
        val goal = if (show) 1f else 0f
        if (motion.reduceMotion) reveal.snapTo(goal)
        else if (show) reveal.animateTo(goal, motion.calm())
        else reveal.animateTo(goal, tween(motion.exitDuration(motion.medium), easing = motion.accelerate))
        if (!show) {
            visible.value = false
            finished?.invoke()
        }
    }
    if (!visible.value) return
    val label = stringResource(R.string.eta38_dismiss)
    DialogLayout(
        visible = visible, enableWindowDim = false, enableAutoLargeScreen = false,
        enterTransition = EnterTransition.None, exitTransition = ExitTransition.None,
        renderInRootScaffold = renderInRoot,
    ) {
        CompositionLocalProvider(locals) {
            val navigation = rememberNavigationEventState(NavigationEventInfo.None)
            NavigationBackHandler(navigation, isBackEnabled = show, onBackCompleted = { dismiss() })
            val fraction = {
                val transition = navigation.transitionState as? NavigationEventTransitionState.InProgress
                val back = if (dismissible && !motion.reduceMotion) transition?.latestEvent?.progress ?: 0f else 0f
                modalFraction(reveal.value, pull(), back)
            }
            Box(Modifier.fillMaxSize().drawBehind { drawRect(scrim.modalScrim(fraction())) }) {
                Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } }
                    .semantics { if (show && dismissible) onClick(label) { dismiss(); true } })
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
                    contentAlignment = if (centered) Alignment.Center else Alignment.BottomCenter) {
                    CompositionLocalProvider(LocalDismissState provides dismiss) {
                        content(fraction) { reveal.value }
                    }
                }
            }
        }
    }
}
