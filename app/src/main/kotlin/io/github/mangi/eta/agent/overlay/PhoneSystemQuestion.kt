package io.github.mangi.eta.agent.overlay

import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.MainThread
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.PhoneSystemOptions
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** 应用内和两个服务共用同一份选择。服务弹出时不能盖锁屏或抢输入焦点。 */
internal class PhoneSystemQuestion {
    private var close: (() -> Unit)? = null

    @MainThread
    fun showOnce(
        context: Context,
        manager: WindowManager,
        type: Int,
        create: (@Composable () -> Unit) -> View,
    ) {
        if (close != null || !HarmonyContainer.shouldAsk(context)) return
        if (context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        val previous = HarmonyContainer.chosen
        val view = create {
            Question { harmony ->
                dismiss()
                // 弹出后如果用户在设置里改过，保留新的选择。
                if (HarmonyContainer.chosen == previous) HarmonyContainer.choose(harmony)
            }
        }
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        // 窗外触摸只通知窗口收起。窗内的事件和读屏交互仍由原来的按钮处理。
        val window = object : FrameLayout(view.context) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked != MotionEvent.ACTION_OUTSIDE) return super.dispatchTouchEvent(event)
                dismiss()
                return false
            }
        }.apply {
            // Compose 在窗口根查找 Recomposer 的生命周期。
            setViewTreeLifecycleOwner(view.findViewTreeLifecycleOwner())
            setViewTreeSavedStateRegistryOwner(view.findViewTreeSavedStateRegistryOwner())
            addView(view, FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        }
        runCatching { manager.addView(window, layout) }.onSuccess {
            close = { runCatching { manager.removeView(window) } }
            HarmonyContainer.markAsked()
        }
    }

    @MainThread
    fun dismiss() {
        close?.invoke()
        close = null
    }

    @Composable
    private fun Question(answer: (Boolean) -> Unit) {
        EtaCard(Modifier.widthIn(max = 372.dp).padding(12.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.phone_system_question), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
                PhoneSystemOptions(HarmonyContainer.active(LocalContext.current), onSelect = answer)
            }
        }
    }

    companion object {
        /** 在应用里问不需要悬浮窗权限。转屏时继续显示，关掉不覆盖自动识别。 */
        @Composable
        fun AtLaunch() {
            val context = LocalContext.current
            val owner = LocalLifecycleOwner.current
            var shown by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(owner, context) {
                owner.lifecycle.withResumed {
                    if (HarmonyContainer.shouldAsk(context, atLaunch = true)) {
                        shown = true
                        HarmonyContainer.markAsked()
                    }
                }
            }
            if (!shown) return
            EtaSheet(show = true, title = stringResource(R.string.phone_system_question), scrollContent = true,
                onDismissRequest = { shown = false }) {
                PhoneSystemOptions(HarmonyContainer.active(context)) { harmony ->
                    if (HarmonyContainer.chosen == null) HarmonyContainer.choose(harmony)
                    shown = false
                }
            }
        }
    }
}
