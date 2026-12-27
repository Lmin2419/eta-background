package io.github.mangi.eta.ui.components

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.ui.theme.EtaElevation
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.animation.*
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.etaElevation
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text

/** Caller places this above the input area; this does not own application notifications. */
@Composable
internal fun EtaToast(
    message: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier,
    actionLabel: String? = null, onAction: (() -> Unit)? = null,
    durationMillis: Long = if (actionLabel != null) 4000 else 2000,
) {
    val latestDismiss by rememberUpdatedState(onDismiss)
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(message, actionLabel, accessibility) {
        if (message != null) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(durationMillis, containsIcons = true, containsText = true,
                containsControls = actionLabel != null && onAction != null) ?: durationMillis)
            latestDismiss()
        }
    }
    val colors = EtaTheme.colors
    // 跟随页面（2026111606 用户反馈）：浅色页是白色玻璃胶囊配深色字，深色页是深灰胶囊配浅色字，
    // 不再是浅色页上突兀的黑胶囊。靠阴影和描边与页面分开；爪印用强调色。
    val foreground = colors.textPrimary
    var displayed by remember { mutableStateOf(message.orEmpty()) }
    SideEffect { if (message != null) displayed = message }
    // 胶囊提示条：左边一枚小爪印，从下方带一点弹性浮上来，淡出时往下沉。
    val motion = EtaTheme.motion
    val enter = fadeIn(tween(motion.toastEnter))
    val exit = fadeOut(tween(motion.toastExit))
    AnimatedVisibility(message != null, modifier,
        enter = if (motion.reduceMotion) enter else enter + slideInVertically(tween(motion.toastEnter)) { -it },
        exit = if (motion.reduceMotion) exit else exit + slideOutVertically(tween(motion.toastExit)) { -it }) {
        Row(Modifier.heightIn(min = 44.dp)
            .etaGlass(EtaTheme.shapes.radiusFull, tint = colors.surfaceRaised, elevation = EtaElevation.E2, blurAlpha = 0.8f)
            .padding(start = 14.dp, end = 16.dp, top = if (actionLabel != null && onAction != null) 6.dp else 10.dp,
                bottom = if (actionLabel != null && onAction != null) 6.dp else 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(androidx.compose.ui.res.painterResource(io.github.mangi.eta.R.drawable.ic_notification), null,
                Modifier.size(16.dp), colorFilter = ColorFilter.tint(colors.accent))
            Text(displayed, Modifier.weight(1f, fill = false), color = foreground, style = EtaTheme.type.subhead)
            if (actionLabel != null && onAction != null) EtaButton(actionLabel, onAction,
                kind = EtaButtonKind.Ghost, size = EtaButtonSize.Small)
        }
    }
}

/**
 * App 内的全局提示：界面在前台时，以跟随页面颜色的胶囊提示条从顶部滑下；App 不在前台时退回系统 Toast。
 * 调用方式与 Toast.makeText(...).show() 相同（文字或字符串资源 + 时长）。
 */
internal object EtaToastCenter {
    data class Item(val id: Long, val text: String, val long: Boolean, val actionLabel: String? = null, val onAction: (() -> Unit)? = null)
    private val state = MutableStateFlow<Item?>(null)
    val current: StateFlow<Item?> get() = state
    private val visibleHosts = AtomicInteger(0)
    private val ids = AtomicLong(0)

    // 刚打开系统设置时宿主还没收到 onStop，提示需要跟到新页面。
    fun show(
        context: Context, text: CharSequence,
        duration: Int = android.widget.Toast.LENGTH_SHORT, leavingApp: Boolean = false,
    ) {
        if (!leavingApp && visibleHosts.get() > 0) state.value = Item(ids.incrementAndGet(), text.toString(), duration == android.widget.Toast.LENGTH_LONG)
        else android.widget.Toast.makeText(context, text, duration).show()
    }

    fun show(context: Context, @StringRes res: Int, duration: Int = android.widget.Toast.LENGTH_SHORT) =
        show(context, context.getString(res), duration)

    /** 只对某一页有用的提示：返回编号，离开那一页时用 [dismiss] 一起收走；界面不在前台时返回 0。 */
    internal fun showTip(context: Context, @StringRes res: Int): Long {
        show(context, res, android.widget.Toast.LENGTH_LONG)
        return if (visibleHosts.get() > 0) state.value?.id ?: 0L else 0L
    }

    fun showAction(text: String, label: String, action: () -> Unit) {
        state.value = Item(ids.incrementAndGet(), text, false, label, action)
    }
    internal fun dismiss(id: Long) { state.compareAndSet(state.value?.takeIf { it.id == id }, null) }
    internal fun hostVisible(visible: Boolean) { if (visible) visibleHosts.incrementAndGet() else visibleHosts.decrementAndGet() }
}

/** 放在 App 最外层：界面可见（started）期间接管全局提示。 */
@Composable
internal fun EtaToastHost(modifier: Modifier = Modifier) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var counted = false
        val observer = LifecycleEventObserver { _, _ ->
            val started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (started != counted) { counted = started; EtaToastCenter.hostVisible(started) }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); if (counted) EtaToastCenter.hostVisible(false) }
    }
    val item by EtaToastCenter.current.collectAsState()
    val shown = item
    key(shown?.id) {
        EtaToast(shown?.text, { shown?.let { EtaToastCenter.dismiss(it.id) } }, modifier,
            actionLabel = shown?.actionLabel, onAction = shown?.onAction?.let { action ->
                { EtaToastCenter.dismiss(shown.id); action() }
            })
    }
}
