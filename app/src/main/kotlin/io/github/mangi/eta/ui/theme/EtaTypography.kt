package io.github.mangi.eta.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.components.EtaMonospace

/** Typography tokens are opt-in; stage 1 must not change existing page measurements. */
object EtaTypography {
    private fun style(size: Int, height: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = FontFamily.Default, fontSize = size.sp, lineHeight = height.sp, fontWeight = weight)

    // 15 号方案（用户要求，参考上游 4.0）：全 App 只用系统无衬线体（小米上是 MiSans，ColorOS 上是 OPlus Sans），
    // 不再用衬线体（宋体）做问候语、页面标题和 Markdown 标题；标题字重用 SemiBold。等宽字体只用于代码。
    // 字号与 Miuix 的 textStyles 对齐：标题 32/24/20（title1/2/3）、标题行 17（headline1）、正文与行标题 16（body1/headline2）、
    // 说明 14（body2）、脚注 13/11（footnote1/2）。只有标签小字 caption（12）和 Markdown 标题是胖小胖自己的字号。
    private fun title(size: Int, height: Int) =
        TextStyle(fontFamily = FontFamily.Default, fontSize = size.sp, lineHeight = height.sp, fontWeight = FontWeight.SemiBold)

    val display = title(32, 40)
    val title1 = title(24, 32)
    val title2 = title(20, 28)
    val dialogTitle = title(18, 24)
    val topBarTitle = style(17, 24, FontWeight.SemiBold)
    val headline = style(17, 24, FontWeight.SemiBold)
    val body = style(16, 26)
    val rowTitle = style(16, 22, FontWeight.Medium)
    /** 长按菜单、下拉菜单的条目（2026120401：16 显得大，菜单比页面行小一号）。 */
    val menuItem = style(15, 20)
    /** 菜单条目下面的一行说明。 */
    val menuSummary = style(12, 16)
    val subhead = style(14, 20)
    val footnote = style(13, 18)
    val caption = style(12, 16, FontWeight.Medium).copy(letterSpacing = 0.2.sp)
    /** 统计小字、时间。 */
    val micro = style(11, 14)
    val mono = style(13, 20).copy(fontFamily = EtaMonospace)
    val inlineCode = mono.copy(fontSize = 14.sp)
    val markdownH1 = title(22, 30)
    val markdownH2 = title(19, 28)
    val markdownH3 = style(17, 26, FontWeight.SemiBold)
    fun tabular(style: TextStyle) = style.copy(fontFeatureSettings = "tnum")
}

/**
 * 不随请求字重变化的字体族：第三方组件把字重写死（例如 Miuix 顶栏大标题固定 Normal）时，
 * 用它让文字仍按胖小胖的字重显示。系统字体按 600 字重取一次，中文跟着系统回退到同一档字重。
 */
internal object EtaFixedWeight {
    val SemiBold: androidx.compose.ui.text.font.FontFamily by lazy {
        androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Typeface(
            android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false)))
    }
}
