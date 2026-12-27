package io.github.mangi.eta.ui.components.coui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.foundation.layout.sizeIn
import io.github.mangi.eta.ui.components.etaTouchScale
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.layerBackdrop

/*
 * 14 号方案 14.4a：COUI 组件库迁移的适配层。
 *
 * PANG 的界面外壳建在旧库 io.github.itoseo:coui 上。迁移到 io.github.suqi8.coui.kmp 2.1.0 时，
 * 先让 coui 包以外的页面只通过这里的名字使用「菜单锚点」「采样源」等能力，之后逐段把这里的实现换成新库，
 * 页面代码不用再动。
 */

/* 菜单锚点、菜单、对话框在 EtaCouiOverlays.kt（15 号方案起用 Miuix 玻璃）。 */

/**
 * 浮动控件（液态玻璃）的采样源：被它包住的内容会被上层的玻璃控件折射、模糊。
 * 14.4c 试用过的 COUI 17 磨砂已经去掉（2026111642），只留液态玻璃。
 */
@androidx.compose.runtime.Stable
internal class EtaBackdrop internal constructor(
    internal val layer: top.yukonga.miuix.kmp.blur.LayerBackdrop?,
)

/** 15 号方案：采样源换成 Miuix LayerBackdrop（关闭模糊、设备不支持或本机测试时为 null，控件退回实色玻璃）。 */
@Composable
internal fun rememberEtaBackdrop(diagnosticName: String): EtaBackdrop {
    val canvas = io.github.mangi.eta.ui.theme.EtaTheme.colors.canvas
    val enabled = io.github.mangi.eta.ui.app.LocalBlurEnabled.current &&
        io.github.mangi.eta.ui.components.EtaCouiSupport.liquidControls &&
        top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()
    val layer = if (enabled) top.yukonga.miuix.kmp.blur.rememberLayerBackdrop(backgroundColor = canvas) else null
    io.github.mangi.eta.ui.components.trackRenderSource(diagnosticName, layer)
    return androidx.compose.runtime.remember(layer) { EtaBackdrop(layer) }
}

internal fun Modifier.etaBackdrop(backdrop: EtaBackdrop): Modifier =
    if (backdrop.layer != null) layerBackdrop(backdrop.layer) else this

/** 当前设备能不能画浮动液态玻璃（着色器可用）。 */
internal fun etaFloatingGlassAvailable(): Boolean =
    io.github.mangi.eta.ui.components.EtaCouiSupport.liquidControls && top.yukonga.miuix.kmp.material.isRuntimeShaderSupported()

/**
 * COUI 开关（14.4b 起用 COUI 2.1.0 的原生开关：拖动、回弹、触感和滑块阴影由组件处理）。
 * 配色沿用旧库的数值，尺寸两边一样（44×24，滑块 18，边距 3），所以换库前后看起来一致。
 * 新库的主题只包住开关本身，不改全局的按压效果和滚动回弹。
 */
@Composable
internal fun EtaCouiSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    dark: Boolean,
    trackOn: androidx.compose.ui.graphics.Color,
    thumb: androidx.compose.ui.graphics.Color,
    label: String? = null,
) {
    // 15 号方案：换成 Miuix 开关；配色、尺寸与换库前一致（打开时轨道是正文色，圆点是页面底色）。
    // 和以前一样：开关自己处理点击时留出 48×48 的触控区域（整行可点时不留），行高因此不变。
    val touchTarget = if (onCheckedChange != null) {
        Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    } else {
        Modifier
    }
    // 开关单独放在行尾、不和标题合成一行时：读屏只认这一个节点，并念出它管的是什么（不然只念「开关」）。
    // 工具行本身可能负责打开权限设置。让独立开关拥有单独的合并节点，
    // 避免父行吞掉开关动作、把同一个工具名连念两遍。
    val named = if (label != null && onCheckedChange != null) Modifier.semantics(mergeDescendants = true) {}.clearAndSetSemantics {
        contentDescription = label
        role = androidx.compose.ui.semantics.Role.Switch
        toggleableState = androidx.compose.ui.state.ToggleableState(checked)
        if (enabled) onClick { onCheckedChange(!checked); true } else disabled()
    } else Modifier
    androidx.compose.foundation.layout.Box(modifier.then(touchTarget).then(named).then(if (enabled && onCheckedChange != null) Modifier.etaTouchScale() else Modifier), contentAlignment = androidx.compose.ui.Alignment.Center) {
        top.yukonga.miuix.kmp.basic.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = top.yukonga.miuix.kmp.basic.SwitchDefaults.switchColors(
                checkedThumbColor = thumb,
                uncheckedThumbColor = thumb,
                disabledCheckedThumbColor = androidx.compose.ui.graphics.Color(if (dark) 0x29FFFFFF else 0x8AFFFFFF),
                disabledUncheckedThumbColor = androidx.compose.ui.graphics.Color(if (dark) 0x29FFFFFF else 0x8AFFFFFF),
                checkedTrackColor = trackOn,
                uncheckedTrackColor = androidx.compose.ui.graphics.Color(if (dark) 0x40FFFFFF else 0x29000000),
                disabledCheckedTrackColor = trackOn.copy(alpha = 0x4D / 255f),
                disabledUncheckedTrackColor = androidx.compose.ui.graphics.Color(if (dark) 0x26FFFFFF else 0x14000000),
            ),
            enabled = enabled,
        )
    }
}

/** COUI 页面配色里的强调色、标题色、说明色（上游生图卡片的 COUI 分支用）。 */
internal data class EtaCouiPageColors(
    val accent: androidx.compose.ui.graphics.Color,
    val title: androidx.compose.ui.graphics.Color,
    val summary: androidx.compose.ui.graphics.Color,
)

@Composable
internal fun etaCouiPageColors(dark: Boolean): EtaCouiPageColors {
    // 15 号方案：直接用 PANG 自己的配色（COUI 配色已退役）。
    @Suppress("UNUSED_VARIABLE") val unused = dark
    val colors = io.github.mangi.eta.ui.theme.EtaTheme.colors
    return EtaCouiPageColors(accent = colors.accent, title = colors.textPrimary, summary = colors.textSecondary)
}
