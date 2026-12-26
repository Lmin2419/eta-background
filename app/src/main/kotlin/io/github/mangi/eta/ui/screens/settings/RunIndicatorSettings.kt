package io.github.mangi.eta.ui.screens.settings

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.overlay.CameraHoles
import io.github.mangi.eta.agent.remote.DesktopLinkSettings
import io.github.mangi.eta.agent.remote.DesktopProgressSurface
import io.github.mangi.eta.agent.remote.progressSurface
import io.github.mangi.eta.agent.remote.withProgressSurface
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.config.TaskProgressSurface
import io.github.mangi.eta.data.model.AppearanceGlowShape
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaToastCenter

/*
 * 运行提示（外观页，2026122105，用户要求）：任务在跑时屏幕上用什么提示你，手机任务和电脑任务分开选，放在一起。
 *   - 屏幕流光：整圈边框 / 顶部光条 / 关；
 *   - 进度显示在：手机任务 自动 / 悬浮胶囊 / 系统实况；电脑任务 悬浮胶囊 / 系统实况 / 只在通知栏。
 * 胶囊和系统实况二选一，绝不同时出现；流光和胶囊可以同时开。
 */

/** 流光下拉的三项：整圈边框、顶部光条、关。 */
@Composable
private fun glowItems() = listOf(
    stringResource(R.string.appearance_runtime_glow_shape_edge),
    stringResource(R.string.appearance_runtime_glow_shape_top),
    stringResource(R.string.run_indicators_glow_off),
)

private const val GLOW_OFF = 2

/** 手机任务：流光（外观设置里的开关和样式）+ 进度显示在。 */
@Composable
internal fun PhoneRunIndicators(appearance: AppearanceSettings, update: ((AppearanceSettings) -> AppearanceSettings) -> Unit) {
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.run_indicators_glow),
        summary = stringResource(R.string.run_indicators_phone_glow_summary),
        items = glowItems(),
        selectedIndex = if (appearance.runtimeGlowEnabled) appearance.runtimeGlowShape.ordinal else GLOW_OFF,
        onSelectedIndexChange = { index ->
            update { current ->
                if (index == GLOW_OFF) current.copy(runtimeGlowEnabled = false)
                else current.copy(runtimeGlowEnabled = true, runtimeGlowShape = AppearanceGlowShape.entries[index])
            }
        },
    )
    EtaPreferenceDivider(hasLeading = false)
    TaskProgressSurfacePreference(LocalContext.current, Prefs.localAgentPreferences())
}

/** 电脑任务：流光（单独的开关和样式）+ 进度显示在。电脑同步关着时这几项灰掉。 */
@Composable
internal fun DesktopRunIndicators(appearance: AppearanceSettings) {
    val context = LocalContext.current
    val prefs by remember { DesktopLinkSettings.init(context) }.collectAsState()
    val ownShape = AppearanceGlowShape.entries.firstOrNull { it.persistedValue == prefs.glowShape } ?: appearance.runtimeGlowShape
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.run_indicators_glow),
        summary = stringResource(if (prefs.enabled) R.string.run_indicators_desktop_glow_summary else R.string.run_indicators_desktop_off),
        items = glowItems(),
        selectedIndex = if (prefs.glow) ownShape.ordinal else GLOW_OFF,
        enabled = prefs.enabled,
        onSelectedIndexChange = { index ->
            DesktopLinkSettings.update { current ->
                if (index == GLOW_OFF) current.copy(glow = false)
                else current.copy(glow = true, glowShape = AppearanceGlowShape.entries[index].persistedValue)
            }
        },
    )
    EtaPreferenceDivider(hasLeading = false)
    val surfaces = DesktopProgressSurface.entries
    val surface = prefs.progressSurface
    val drawable = rememberCapsuleDrawable(context)
    val summary = stringResource(when (surface) {
        DesktopProgressSurface.CAPSULE -> R.string.run_indicators_desktop_capsule_summary
        DesktopProgressSurface.SYSTEM -> R.string.run_indicators_desktop_system_summary
        DesktopProgressSurface.NOTIFICATION -> R.string.run_indicators_desktop_notification_summary
    })
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.task_progress_surface_title),
        summary = if (surface == DesktopProgressSurface.CAPSULE && !drawable) {
            summary + "\n" + stringResource(needsOverlayText(context))
        } else summary,
        items = listOf(
            stringResource(R.string.task_progress_surface_capsule),
            stringResource(R.string.task_progress_surface_system),
            stringResource(R.string.run_indicators_desktop_notification),
        ),
        selectedIndex = surfaces.indexOf(surface),
        enabled = prefs.enabled,
        onSelectedIndexChange = { index ->
            val selected = surfaces.getOrNull(index) ?: return@EtaOverlayDropdownPreference
            DesktopLinkSettings.update { it.withProgressSurface(selected) }
        },
    )
}

/** 胶囊放在哪：围着摄像头的灵动岛，或状态栏下面。没找到摄像头时先去校正一次。 */
@Composable
internal fun CapsulePlacePreferences(onCalibrate: () -> Unit) {
    val context = LocalContext.current
    var around by remember { mutableStateOf(Prefs.capsuleAroundCamera()) }
    var found by remember { mutableStateOf(CameraHoles.current(context) != null) }
    var corrected by remember { mutableStateOf(CameraHoles.isCorrected(context)) }
    // 鸿蒙容器里没有无障碍，悬浮窗也能围着摄像头。
    val reachable = rememberOnResume { AgentAccessibilityService.current() != null || HarmonyContainer.active(context) }
    rememberOnResume { found = CameraHoles.current(context) != null; corrected = CameraHoles.isCorrected(context) }
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.island_place_title),
        summary = when {
            !around -> stringResource(R.string.island_place_below_summary)
            !reachable -> stringResource(R.string.island_place_needs_accessibility)
            else -> stringResource(R.string.island_place_camera_summary)
        },
        items = listOf(stringResource(R.string.island_place_camera), stringResource(R.string.island_place_below)),
        selectedIndex = if (around) 0 else 1,
        onSelectedIndexChange = { index ->
            if (Prefs.setCapsuleAroundCamera(index == 0)) {
                around = index == 0
                if (around && !found) onCalibrate()
            } else EtaToastCenter.show(context.applicationContext, R.string.settings_write_failed, Toast.LENGTH_SHORT)
        },
    )
    if (around) {
        EtaPreferenceDivider(hasLeading = false)
        EtaArrowPreference(
            title = stringResource(R.string.island_calibrate_title),
            summary = stringResource(when {
                corrected -> R.string.island_calibrate_done
                found -> R.string.island_calibrate_auto
                else -> R.string.island_calibrate_missing
            }),
            onClick = onCalibrate,
        )
    }
}

/** 胶囊要无障碍浮层或悬浮窗权限才画得出来；回到这页时重新看一次。 */
@Composable
private fun rememberCapsuleDrawable(context: Context): Boolean = rememberOnResume { AgentExecutionService.capsuleDrawable(context) }

/** 鸿蒙容器里没有无障碍，只能开悬浮窗，而且要去鸿蒙的设置里开。 */
private fun needsOverlayText(context: Context): Int =
    if (HarmonyContainer.active(context)) R.string.overlay_settings_harmony
    else R.string.task_progress_surface_needs_overlay

/** 现在读一次，每次回到这页再读一次。 */
@Composable
private fun <T> rememberOnResume(read: () -> T): T {
    var value by remember { mutableStateOf(read()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) value = read()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return value
}

/** 31.1：手机任务的进度显示在 自动 / 悬浮胶囊 / 系统实况通知。写入失败时提示，不改显示。 */
@Composable
internal fun TaskProgressSurfacePreference(context: Context, prefs: SharedPreferences?) {
    val modes = TaskProgressSurface.entries
    var mode by remember(prefs) { mutableStateOf(Prefs.taskProgressSurface(prefs)) }
    val drawable = rememberCapsuleDrawable(context)
    val summary = stringResource(when (mode) {
        TaskProgressSurface.AUTO -> R.string.task_progress_surface_auto_summary
        TaskProgressSurface.CAPSULE -> R.string.task_progress_surface_capsule_summary
        TaskProgressSurface.SYSTEM -> R.string.task_progress_surface_system_summary
    })
    val needsPermission = mode != TaskProgressSurface.SYSTEM && !drawable
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.task_progress_surface_title),
        summary = if (needsPermission) summary + "\n" + stringResource(needsOverlayText(context)) else summary,
        items = listOf(
            stringResource(R.string.task_progress_surface_auto),
            stringResource(R.string.task_progress_surface_capsule),
            stringResource(R.string.task_progress_surface_system),
        ),
        selectedIndex = modes.indexOf(mode),
        enabled = prefs != null,
        onSelectedIndexChange = { index ->
            val selected = modes.getOrNull(index) ?: return@EtaOverlayDropdownPreference
            if (Prefs.setTaskProgressSurface(selected, prefs)) {
                mode = selected
            } else {
                EtaToastCenter.show(context.applicationContext, R.string.settings_write_failed, Toast.LENGTH_SHORT)
            }
        },
    )
}
