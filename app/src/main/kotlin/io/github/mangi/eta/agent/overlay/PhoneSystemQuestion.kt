package io.github.mangi.eta.agent.overlay

import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.annotation.MainThread
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** 两个服务共用同一份「问过没」。只在原本有权限显示进度时问，不能盖锁屏或抢输入焦点。 */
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
        val view = create {
            Question { harmony ->
                dismiss()
                // 用户可能已在设置里做了选择。
                if (HarmonyContainer.chosen == null) HarmonyContainer.choose(harmony)
            }
        }
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) dismiss()
            false
        }
        runCatching { manager.addView(view, layout) }.onSuccess {
            close = { runCatching { manager.removeView(view) } }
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
            Column {
                Text(stringResource(R.string.island42_question), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.island42_note), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                Spacer(Modifier.height(16.dp))
                MiuixDialogActions(
                    confirmText = stringResource(R.string.island42_yes), onConfirm = { answer(true) },
                    cancelText = stringResource(R.string.island42_no), onCancel = { answer(false) },
                )
            }
        }
    }
}
