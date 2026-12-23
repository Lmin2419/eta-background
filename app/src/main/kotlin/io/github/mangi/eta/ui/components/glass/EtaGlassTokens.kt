package io.github.mangi.eta.ui.components.glass

import androidx.compose.ui.unit.dp

/**
 * 15 号方案：Miuix 玻璃组件的统一取值。弹窗、菜单、输入框的尺寸和时长只从这里取，页面里不写散落的数字。
 */
internal object EtaGlassTokens {
    /** 弹窗内容的左右、上下留白（标题和内容共用）。 */
    val DialogInsideHorizontal = 24.dp
    val DialogInsideVertical = 22.dp

    /** 弹窗底部按钮之间、按钮与内容之间的距离。 */
    val DialogButtonGap = 12.dp
    val DialogButtonTop = 16.dp

    /** 菜单锚点高于这个值（消息气泡、列表行）时从手指按下处弹出，否则贴着元素弹出。 */
    val MenuLargeAnchor = 64.dp

    /**
     * 长按、下拉菜单的宽度范围，宽度跟着最长的一项走（2026120401：Miuix 默认最窄 200，对短菜单太宽）。
     * 2026121101：Miuix 菜单项只显示一行，最宽 240 时「每次独立归档（主聊天保持干净）」「Google Gemini（Nano Banana）」
     * 这类选项被截断；苹果菜单不截断选项，放宽到 320，短菜单不受影响。
     */
    val MenuMinWidth = 160.dp
    val MenuMaxWidth = 320.dp

    /** 菜单底板的圆角，和四周留给阴影的地方。 */
    val MenuCorner = 20.dp
    val MenuShadowRoom = 32.dp

    /** 菜单收起动画的时长（约 130ms），收起后再移出组合。 */
    const val MenuExitMillis = 200L

    /** 采样源超过这么久没有被弹层取用就停止录制整页。 */
    const val SceneIdleNanos = 350_000_000L
}
