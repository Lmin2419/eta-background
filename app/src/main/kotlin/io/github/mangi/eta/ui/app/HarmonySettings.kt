package io.github.mangi.eta.ui.app

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.model.PermissionHealthUiState

/** 兼容容器可能接收了跳转却没有显示设置，按钮所在页也保留手动路径。 */
internal object HarmonySettings {
    private val unavailable = setOf("root", "engine", "accessibility", "notification_policy")

    fun permissions(state: PermissionHealthUiState, harmony: Boolean): PermissionHealthUiState =
        if (harmony) state.copy(items = state.items.filterNot { it.id in unavailable }) else state

    @StringRes
    fun path(id: String): Int = when (id) {
        "overlay" -> R.string.overlay_settings_harmony
        "notifications", "notification" -> R.string.harmony_notifications
        "background" -> R.string.harmony_background
        "all_files" -> R.string.harmony_files
        "exact_alarm" -> R.string.harmony_exact_alarm
        "usage_access", "notification_history", "app_list" -> R.string.harmony_app_access
        else -> R.string.harmony_permissions
    }

    fun explain(context: Context, id: String) {
        if (HarmonyContainer.active(context)) EtaToastCenter.show(context, path(id), Toast.LENGTH_LONG)
    }
}
