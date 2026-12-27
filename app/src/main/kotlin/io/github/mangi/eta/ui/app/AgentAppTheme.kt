package io.github.mangi.eta.ui.app

import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import io.github.mangi.eta.data.model.AppearanceTopBarBlurStyle
import io.github.mangi.eta.ui.app.hub.HomeTouchTargets
import io.github.mangi.eta.ui.components.ProvideEtaHapticFeedback
import io.github.mangi.eta.ui.components.coui.EtaCouiOverlayRoot
import io.github.mangi.eta.ui.theme.EtaThemeShift
import io.github.mangi.eta.ui.theme.LocalEtaThemeShift
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.layout.fillMaxSize
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearancePaletteStyle
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.resolveEtaColors
import io.github.mangi.eta.ui.theme.accentSeedColor
import io.github.mangi.eta.ui.theme.toMiuixColors
import io.github.mangi.eta.ui.theme.usesGeneratedAccent
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.platformDynamicColors

@Composable
fun AgentAppTheme(
    appearance: AppearanceSettings,
    applyInterfaceScale: Boolean,
    onResolvedDarkModeChange: (Boolean) -> Unit = {},
    /**
     * 是否放 COUI 2.1.0 的弹层宿主（菜单、对话框、半窗画在它上面，14.4b）。整页的 Activity 要放；
     * 悬浮窗、任务预览这类自己定尺寸、不弹菜单和对话框的小窗口不放（宿主会撑满窗口）。
     */
    couiOverlayHost: Boolean = true,
    /**
     * 弹层取样要不要录整页。浏览器窗口传 false（上游 d40f1eb3）：里面是硬件加速的 WebView，
     * 打开菜单时挂上 / 卸下整页离屏录制会让网页闪一下；菜单和对话框改用实色面板。
     */
    captureSceneBackdrop: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (appearance.themeMode) {
        AppearanceThemeMode.SYSTEM -> systemDark
        AppearanceThemeMode.LIGHT -> false
        AppearanceThemeMode.DARK -> true
    }
    val colorSchemeMode = when {
        !appearance.usesGeneratedAccent && appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.Light
        !appearance.usesGeneratedAccent && appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.Dark
        !appearance.usesGeneratedAccent -> ColorSchemeMode.System
        appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.MonetLight
        appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.MonetDark
        else -> ColorSchemeMode.MonetSystem
    }
    val systemSeedColor = if (
        appearance.monetEnabled && appearance.accentColor == AppearanceAccentColor.SYSTEM
    ) {
        platformDynamicColors(isDark).primary
    } else {
        null
    }
    val keyColor = when {
        !appearance.usesGeneratedAccent -> null
        appearance.accentColor == AppearanceAccentColor.SYSTEM -> systemSeedColor
        else -> appearance.accentSeedColor()
    }
    val controller = remember(appearance, colorSchemeMode, keyColor, isDark) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            colorSpec = ThemeColorSpec.Spec2025,
            paletteStyle = AppearancePaletteStyle.TONAL_SPOT.toMiuixPaletteStyle(),
            isDark = isDark,
        )
    }
    val colors = controller.currentColors()
    val highContrast = rememberHighContrast()
    val palette = resolveEtaColors(appearance, isDark, colors)
    val motion = io.github.mangi.eta.ui.theme.rememberEtaMotion()
    val shift = remember { EtaThemeShift() }
    val etaColors = shift.palette(if (highContrast) palette.highContrast() else palette, appearance.themeMode, motion)
    val themedColors = remember(colors, etaColors) { etaColors.toMiuixColors(colors) }

    // 28.3（跟上游 49200eec）：同一帧里通知系统栏换色，不等下一帧的 LaunchedEffect。
    var lastNotifiedDarkMode by remember { mutableStateOf<Boolean?>(null) }
    SideEffect {
        if (lastNotifiedDarkMode != isDark) {
            lastNotifiedDarkMode = isDark
            onResolvedDarkModeChange(isDark)
        }
    }

    val type = EtaTheme.type
    MiuixTheme(colors = themedColors, textStyles = MiuixTheme.textStyles.copy(
        title1 = type.largeTitle, title2 = type.title1, title3 = type.title2, title4 = type.title3,
        headline1 = type.headline, headline2 = type.rowTitle, body1 = type.rowTitle, body2 = type.subhead,
        footnote1 = type.footnote, footnote2 = type.micro, button = type.callout,
    )) {
        val platformDensity = LocalDensity.current
        val windowWidthPx = LocalWindowInfo.current.containerSize.width
        val appDensity = remember(platformDensity, windowWidthPx) { compactWindowDensity(platformDensity, windowWidthPx) }
        CompositionLocalProvider(
            LocalAppearanceSettings provides appearance,
            LocalEtaThemeShift provides shift,
            // 系统省电模式下真模糊自动降为磨砂底色。
            LocalBlurEnabled provides (io.github.mangi.eta.ui.components.EtaCouiSupport.liquidControls && !highContrast && !rememberPowerSaveMode()),
            LocalTopBarBlurStyle provides AppearanceTopBarBlurStyle.PROGRESSIVE,
            LocalPlatformDensity provides platformDensity,
            LocalDensity provides appDensity,
        ) {
            // 15 号方案：COUI 主题与 thirdparty/coui 的轮廓光已退役，界面只用 Miuix 主题和 PANG 自己的配色。
            CompositionLocalProvider(
                // Miuix 0.9.5 的圆角遮罩要着色器；本机测试里关掉（见 EtaCouiSupport.liquidControls）。
                top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled provides io.github.mangi.eta.ui.components.EtaCouiSupport.liquidControls,
            ) {
                // 外屏为了排下正文会缩放布局密度。开关、搜索和颜色选项仍保留系统坐标里的 44dp 热区。
                HomeTouchTargets {
                    EtaTheme(colors = etaColors, motion = motion) { ProvideEtaHapticFeedback {
                        if (couiOverlayHost) {
                            // 整窗内容按需记录，供玻璃对话框、菜单取样（不含这些弹层自己；没有弹层时不录）。
                            EtaCouiOverlayRoot(LocalBlurEnabled.current && captureSceneBackdrop) { pageRecording ->
                                Box(
                                    Modifier.fillMaxSize().then(pageRecording),
                                ) { content() }
                            }
                        } else {
                            content()
                        }
                    } }
                }
            }
        }
    }
}

private fun AppearancePaletteStyle.toMiuixPaletteStyle(): ThemePaletteStyle = when (this) {
    AppearancePaletteStyle.TONAL_SPOT -> ThemePaletteStyle.TonalSpot
    AppearancePaletteStyle.NEUTRAL -> ThemePaletteStyle.Neutral
    AppearancePaletteStyle.VIBRANT -> ThemePaletteStyle.Vibrant
    AppearancePaletteStyle.EXPRESSIVE -> ThemePaletteStyle.Expressive
    AppearancePaletteStyle.RAINBOW -> ThemePaletteStyle.Rainbow
    AppearancePaletteStyle.FRUIT_SALAD -> ThemePaletteStyle.FruitSalad
    AppearancePaletteStyle.MONOCHROME -> ThemePaletteStyle.Monochrome
    AppearancePaletteStyle.FIDELITY -> ThemePaletteStyle.Fidelity
    AppearancePaletteStyle.CONTENT -> ThemePaletteStyle.Content
}

/** 系统省电模式；变化时重组。 */
@Composable
private fun rememberPowerSaveMode(): Boolean {
    val context = LocalContext.current
    val power = androidx.compose.runtime.remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    val state = androidx.compose.runtime.remember(power) { androidx.compose.runtime.mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                state.value = power?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(context, receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return state.value
}

/** Observe changes while the activity stays open. Contrast listeners were added in Android 14. */
@Composable
private fun rememberHighContrast(): Boolean {
    if (Build.VERSION.SDK_INT < 34) return false
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(UiModeManager::class.java) }
    val state = remember(manager) { androidx.compose.runtime.mutableStateOf(manager.contrast > 0f) }
    DisposableEffect(manager) {
        val listener = UiModeManager.ContrastChangeListener { state.value = it > 0f }
        manager.addContrastChangeListener(context.mainExecutor, listener)
        state.value = manager.contrast > 0f
        onDispose { manager.removeContrastChangeListener(listener) }
    }
    return state.value
}

/** 窗口窄于这个宽度时整套界面等比缩小，按这个宽度排版（界面是按 320dp 以上的手机设计的）。 */
internal const val COMPACT_LAYOUT_MIN_WIDTH_DP = 320f
private const val COMPACT_LAYOUT_MIN_SCALE = 0.7f

/**
 * 小折叠外屏（小米 MIX Flip 系列默认只给 App 右侧约 250dp 宽的一条）、分屏的窄窗口：不到 320dp 宽时，
 * 把密度等比调小，让界面按 320dp 排，和系统「显示大小」调小一档是一回事，只对这个窗口生效；回到正常宽度自动还原。
 * 字号跟系统字号的倍数不变。最多缩到 0.7 倍，再窄就按比例排不下了，交给各页自己滚动。
 */
internal fun compactWindowDensity(platform: Density, windowWidthPx: Int): Density {
    if (windowWidthPx <= 0) return platform
    val widthDp = windowWidthPx / platform.density
    if (widthDp >= COMPACT_LAYOUT_MIN_WIDTH_DP) return platform
    val scale = (widthDp / COMPACT_LAYOUT_MIN_WIDTH_DP).coerceAtLeast(COMPACT_LAYOUT_MIN_SCALE)
    return Density(platform.density * scale, platform.fontScale)
}
