package io.github.mangi.eta.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.PhoneSystemPicker
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.overlay.CameraHoles
import io.github.mangi.eta.agent.overlay.CapsulePlacement
import io.github.mangi.eta.agent.overlay.CapsulePlacement.Reason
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
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaCheckmarkRow
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.rememberPhoneSystem
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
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
    if (rememberPhoneSystem().harmony) {
        // 手机流光只在实际操作屏幕时出现，卓易通没有这项能力。
        TaskProgressSurfacePreference(LocalContext.current, Prefs.localAgentPreferences())
        return
    }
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
    val harmony = rememberPhoneSystem().harmony
    val surfaces = DesktopProgressSurface.entries.filterNot { harmony && it == DesktopProgressSurface.SYSTEM }
    // 和 DesktopLinkService 一样，旧的实况设置在卓易通用胶囊兜底，不覆盖切回安卓后的选择。
    val surface = prefs.progressSurface.takeIf { it in surfaces } ?: DesktopProgressSurface.CAPSULE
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
        items = surfaces.map {
            stringResource(when (it) {
                DesktopProgressSurface.CAPSULE -> R.string.task_progress_surface_capsule
                DesktopProgressSurface.SYSTEM -> R.string.task_progress_surface_system
                DesktopProgressSurface.NOTIFICATION -> R.string.run_indicators_desktop_notification
            })
        },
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
    val phone = rememberPhoneSystem()
    val draw = rememberCapsuleDrawable(context)
    val screen = LocalConfiguration.current
    val accessible = rememberOnResume { AgentAccessibilityService.current() != null }
    val corrected = rememberOnResume(screen) { CameraHoles.corrected(CameraHoles.screen(context)) }
    val place = remember(screen, around, phone.harmony, accessible, corrected) {
        CapsulePlacement.resolve(context, context.getSystemService(WindowManager::class.java),
            if (accessible) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
    }
    val normal = HarmonyContainer.detection(context) == HarmonyContainer.Detection.NO
    val found = rememberOnResume(screen) { CameraHoles.current(context) != null }
    PhoneSystemPicker(phone)
    EtaPreferenceDivider(hasLeading = false)
    CapsulePlacePicker(around) { next ->
        if (Prefs.setCapsuleAroundCamera(next)) {
            around = next
            if (around && !found) onCalibrate()
        } else EtaToastCenter.show(context.applicationContext, R.string.settings_write_failed, Toast.LENGTH_SHORT)
    }
    val misplaced = around && place.island == null
    val reason = stringResource(when (place.reason) {
        Reason.ACCESSIBILITY -> R.string.task_island_access
        Reason.HARMONY -> R.string.task_island_host
        Reason.UNRECOGNIZED -> if (normal) R.string.task_island_no_access else R.string.task_island_unknown
        Reason.ANDROID_CHOSEN -> R.string.task_island_android
        Reason.BELOW -> R.string.task_island_manual
        Reason.NO_CAMERA -> R.string.task_island_no_camera
        Reason.TOO_NARROW -> R.string.task_island_narrow
    })
    val position = stringResource(if (place.island == null) R.string.task_island_below else R.string.task_island_camera, reason)
    val copyLabel = stringResource(R.string.task_island_copy)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
        Text(position,
            style = EtaTheme.type.footnote, color = if (misplaced) EtaTheme.colors.attentionText else EtaTheme.colors.textSecondary)
        if (!draw) Text(stringResource(R.string.task_island_allow),
            style = EtaTheme.type.footnote, color = EtaTheme.colors.attentionText)
        EtaButton(copyLabel, {
            runCatching {
                val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                clipboard.setPrimaryClip(ClipData.newPlainText(copyLabel, position))
            }.onSuccess {
                if (Build.VERSION.SDK_INT < 33) EtaToastCenter.show(context, R.string.copy_copied)
            }.onFailure {
                EtaToastCenter.show(context, R.string.task_island_copy_failed)
            }
        }, Modifier.padding(top = 8.dp))
        if (misplaced && place.reason in setOf(Reason.UNRECOGNIZED, Reason.ANDROID_CHOSEN)) {
            val button = Modifier.fillMaxWidth().padding(top = 8.dp)
            if (normal) {
                EtaButton(stringResource(R.string.task_island_enable), {
                    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        .onFailure { EtaToastCenter.show(context.applicationContext, R.string.task_island_unavailable, Toast.LENGTH_SHORT) }
                }, button)
            }
            if (!normal || place.reason == Reason.ANDROID_CHOSEN) {
                EtaButton(stringResource(R.string.task_island_fix), { phone.choose(true) }, button)
            }
        }
    }
    if (around) {
        EtaPreferenceDivider(hasLeading = false)
        EtaArrowPreference(
            title = stringResource(R.string.island_calibrate_title),
            summary = stringResource(when {
                corrected != null -> R.string.island_calibrate_done
                found -> R.string.island_calibrate_auto
                else -> R.string.island_calibrate_missing
            }),
            onClick = onCalibrate,
        )
    }
}

@Composable
private fun CapsulePlacePicker(around: Boolean, onSelect: (Boolean) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.island_place_title)
    val camera = stringResource(R.string.island_place_camera)
    val below = stringResource(R.string.island_place_below)
    EtaArrowPreference(title = title, summary = if (around) camera else below,
        startAction = { CapsulePlacePreview(around) }, onClick = { open = true })
    EtaSheet(show = open, title = title, onDismissRequest = { open = false }, scrollContent = true) {
        Column(Modifier.selectableGroup()) {
            for (next in listOf(true, false)) {
                EtaCheckmarkRow(title = if (next) camera else below, selected = next == around,
                    startAction = { CapsulePlacePreview(next) },
                    onClick = {
                        open = false
                        onSelect(next)
                    })
            }
        }
    }
}

/** 手机上沿的缩略图。镜头位置不动，胶囊在状态栏内或下方。 */
@Composable
private fun CapsulePlacePreview(around: Boolean) {
    val colors = EtaTheme.colors
    val pill = EtaTheme.shapes.radiusFull
    Box(Modifier.size(44.dp, 32.dp).border(1.dp, colors.textSecondary, EtaTheme.shapes.radiusXs)
        .testTag(if (around) "capsule_around" else "capsule_below"),
        contentAlignment = Alignment.TopCenter) {
        Spacer(Modifier.padding(top = if (around) 4.dp else 16.dp).size(24.dp, 8.dp)
            .background(colors.textPrimary, pill))
        Spacer(Modifier.padding(top = 6.dp).size(4.dp)
            .background(if (around) colors.surfaceRaised else colors.textPrimary, pill))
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
internal fun <T> rememberOnResume(key: Any? = Unit, read: () -> T): T {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var value by remember(lifecycle, key) { mutableStateOf(read()) }
    DisposableEffect(lifecycle, key) {
        // 刚加入已打开的页面也会同步收到 ON_RESUME，不要为滚进来的每一行查两遍系统。
        var waiting = !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) waiting = true
            if (event == Lifecycle.Event.ON_RESUME && waiting) {
                waiting = false
                value = read()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return value
}

/** 31.1：手机任务的进度显示在 自动 / 悬浮胶囊 / 系统实况通知。写入失败时提示，不改显示。 */
@Composable
internal fun TaskProgressSurfacePreference(context: Context, prefs: SharedPreferences?) {
    val harmony = rememberPhoneSystem().harmony
    val modes = TaskProgressSurface.entries.filterNot { harmony && it == TaskProgressSurface.AUTO }
    var saved by remember(prefs) { mutableStateOf(Prefs.taskProgressSurface(prefs)) }
    val mode = saved.takeIf { it in modes } ?: TaskProgressSurface.CAPSULE
    val drawable = rememberCapsuleDrawable(context)
    val summary = stringResource(when (mode) {
        TaskProgressSurface.AUTO -> R.string.task_progress_surface_auto_summary
        TaskProgressSurface.CAPSULE -> R.string.task_progress_surface_capsule_summary
        TaskProgressSurface.SYSTEM -> if (harmony) R.string.run_indicators_desktop_notification_summary
            else R.string.task_progress_surface_system_summary
    })
    val needsPermission = mode != TaskProgressSurface.SYSTEM && !drawable
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.task_progress_surface_title),
        summary = if (needsPermission) summary + "\n" + stringResource(needsOverlayText(context)) else summary,
        items = modes.map {
            stringResource(when (it) {
                TaskProgressSurface.AUTO -> R.string.task_progress_surface_auto
                TaskProgressSurface.CAPSULE -> R.string.task_progress_surface_capsule
                TaskProgressSurface.SYSTEM -> if (harmony) R.string.run_indicators_desktop_notification
                    else R.string.task_progress_surface_system
            })
        },
        selectedIndex = modes.indexOf(mode),
        enabled = prefs != null,
        onSelectedIndexChange = { index ->
            val selected = modes.getOrNull(index) ?: return@EtaOverlayDropdownPreference
            if (Prefs.setTaskProgressSurface(selected, prefs)) {
                saved = selected
            } else {
                EtaToastCenter.show(context.applicationContext, R.string.settings_write_failed, Toast.LENGTH_SHORT)
            }
        },
    )
}
