package io.github.mangi.eta.ui.components.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.etaGlass
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/*
 * 15 号方案第 1 期：浮在内容上的液态玻璃控件换成 Miuix 玻璃（glassPanel：折射、边缘高光、阴影，
 * 与 GlassIconButton 同一材质）。原来 thirdparty/coui 的流体材质、聚光和轮廓光退役。
 * 没有采样源、设备不支持或本机测试时退回 PANG 自己的玻璃底色（[etaGlass]）。
 */

/** 当前页面供浮动液态玻璃采样的 COUI 背景源（页面正文节点挂 couiBackdrop 后提供）。 */
/**
 * 对话页唯一的 COUI 背景源（与上游 COUI Scaffold 同一结构）：源挂在消息区上并带不透明底色，
 * 顶部控件和输入框作为它的兄弟节点采样；不再在整页外面再套一层源。
 */
internal val LocalChatCouiSource = androidx.compose.runtime.staticCompositionLocalOf<EtaBackdrop?> { null }

internal val LocalEtaCouiBackdrop = staticCompositionLocalOf<EtaBackdrop?> { null }

/**
 * 浮在内容上的液态玻璃控件（圆钮或胶囊）。[capsule] 为真时是胶囊形（宽大于高）。
 */
@Composable
internal fun EtaFloatingSurface(
    modifier: Modifier,
    shape: Shape,
    capsule: Boolean,
    contentDescription: String? = null,
    onClick: (() -> Unit)?,
    focused: Boolean = false,
    backdrop: EtaBackdrop? = LocalEtaCouiBackdrop.current,
    wrapContent: Boolean = false,
    /** 圆角半径；不传时是胶囊（短边的一半）。输入框这类圆角矩形必须传。 */
    cornerRadius: Dp? = null,
    /** 玻璃上再铺一层表面色的不透明度（0 = 纯玻璃）。输入框要压住背后的文字时用。 */
    fillAlpha: Float = 0f,
    content: @Composable () -> Unit,
) {
    val fill = EtaTheme.colors.surfaceRaised.copy(alpha = fillAlpha)
    val filledContent: @Composable () -> Unit = if (fillAlpha > 0f) ({
        Box(Modifier.then(if (wrapContent) Modifier.fillMaxWidth() else Modifier.fillMaxSize()).background(fill, shape),
            contentAlignment = Alignment.Center) { content() }
    }) else content
    val source = remember { MutableInteractionSource() }
    val layer = backdrop?.layer
    val accent = EtaTheme.colors.accent
    val interaction = Modifier
        .then(if (onClick != null) Modifier.glassPress(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick) else Modifier)
        .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
    if (!EtaTheme.colors.increasedContrast && EtaCouiSupport.liquidControls && layer != null && isRuntimeShaderSupported()) {
        val glassShape = remember(cornerRadius) { glassShapeOf(cornerRadius) }
        Box(
            modifier
                .glassPanel(
                    backdrop = layer,
                    shape = glassShape,
                    material = GlassTopAppBarDefaults.buttonMaterial(),
                    stroke = GlassTopAppBarDefaults.buttonStroke(),
                    // 扁平一些：浮动玻璃控件只留一层很浅的投影（2026121001 起由 Regular 降到 Low）。
                    shadow = GlassShadows.Low,
                )
                .then(if (focused) Modifier.border(1.dp, accent.copy(alpha = 0.55f), glassShape) else Modifier)
                .clip(glassShape)
                .then(interaction),
            contentAlignment = Alignment.Center,
        ) { filledContent() }
    } else {
        Box(
            modifier
                .etaGlass(shape, elevation = EtaElevation.E1, interactionSource = source)
                .then(if (focused) Modifier.border(1.dp, accent.copy(alpha = 0.55f), shape) else Modifier)
                .clip(shape)
                .then(interaction),
            contentAlignment = Alignment.Center,
        ) { filledContent() }
    }
}

/** 胶囊（短边一半）或给定圆角的玻璃形状。 */
private fun glassShapeOf(cornerRadius: Dp?): GlassShape =
    if (cornerRadius != null) GlassShape(cornerRadius)
    else GlassShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50))

internal enum class EtaCouiButtonRole { Primary, Secondary, Destructive, DestructiveFilled }

/**
 * 胶囊按钮：主按钮用强调色填充，次按钮浅灰底，危险按钮红字；按下有玻璃的回弹（glassPress）。
 * 15 号方案起不再用 thirdparty/coui 的聚光和轮廓光。
 */
@Composable
internal fun EtaCouiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: EtaCouiButtonRole = EtaCouiButtonRole.Secondary,
    minHeight: Dp = 44.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
) {
    val colors = EtaTheme.colors
    val accent = EtaTheme.colors.accent
    val destructive = colors.danger
    val disabledAction = colors.textQuiet
    val fillColor = when (role) {
        EtaCouiButtonRole.Primary -> if (enabled) accent else accent.copy(alpha = 0.3f)
        EtaCouiButtonRole.DestructiveFilled -> if (enabled) destructive else destructive.copy(alpha = 0.3f)
        EtaCouiButtonRole.Secondary, EtaCouiButtonRole.Destructive -> if (enabled) {
            colors.surfaceSunken
        } else {
            colors.pressed
        }
    }
    val textColor = when (role) {
        EtaCouiButtonRole.Primary -> if (enabled) colors.onAccent else disabledAction
        EtaCouiButtonRole.DestructiveFilled -> if (enabled) colors.statusGlyph else disabledAction
        EtaCouiButtonRole.Destructive -> if (enabled) destructive else disabledAction
        EtaCouiButtonRole.Secondary -> if (enabled) EtaTheme.colors.textPrimary else disabledAction
    }
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(percent = 50)
    // 按下时只缩放里面那一层：外层的位置和大小不变（布局、无障碍边界、测试都按外层算）。
    Box(modifier, propagateMinConstraints = true) {
        Box(
            modifier = Modifier
                .heightIn(min = minHeight)
                .glassPress(source, enabled = enabled)
                .clip(shape)
                .background(fillColor, shape)
                .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            // 与 EtaButton 的其他样式（加载中、自定义颜色）同一字号，切换时宽度不跳。
            Text(text = text, style = EtaTheme.type.rowTitle, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
