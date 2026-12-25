package io.github.mangi.eta.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.style.LineBreak
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaMonospace

/**
 * 品牌衬线体 PangSerif：思源宋体（Noto Serif SC 2.003）的子集改名版，SIL OFL 1.1，
 * 许可见 assets/licenses/pang-serif-OFL.txt。常规体约 3900 个常用字，中粗体只有英文字母。
 * 只用于品牌字和首页问候（30 号方案），正文、标题仍用系统无衬线体。缺的字由系统字体补上。
 */
val EtaSerif: FontFamily = FontFamily(
    Font(R.font.pang_serif_regular, FontWeight.Normal),
    Font(R.font.pang_serif_medium, FontWeight.Medium),
)

/** System typography shared by Compose, Markdown and the home screen widget (design §19.1). */
object EtaTypography {
    private fun style(size: Int, height: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(
            fontFamily = FontFamily.Default, fontSize = size.sp, lineHeight = height.sp, fontWeight = weight,
            letterSpacing = when {
                size >= 30 -> (-.025).em
                size >= 22 -> (-.015).em
                else -> TextUnit.Unspecified
            },
            lineBreak = if (size >= 20) LineBreak.Heading else LineBreak.Unspecified,
        )

    // 34 号第 5 节：大标题从 34 粗体改成 30 半粗，中文粗体在屏幕上太重。
    val largeTitle = style(30, 38, FontWeight.SemiBold)
    val title1 = style(28, 34, FontWeight.Bold)
    val title2 = style(22, 28, FontWeight.Bold)
    val title3 = style(20, 25, FontWeight.SemiBold)
    val display = style(44, 50, FontWeight.Bold)
    val headline = style(17, 22, FontWeight.SemiBold).copy(lineBreak = LineBreak.Heading)
    val topBarTitle = headline
    val dialogTitle = headline
    val body = style(17, 26)
    val rowTitle = style(17, 22)
    val menuItem = rowTitle
    val callout = style(16, 21)
    val subhead = style(15, 20)
    val footnote = style(13, 18)
    val menuSummary = footnote
    val caption = style(12, 16)
    val micro = style(11, 13)
    val mono = style(13, 20).copy(fontFamily = EtaMonospace)
    /** 首页问候（「下午好」）：衬线 26 常规。 */
    val greeting = TextStyle(fontFamily = EtaSerif, fontSize = 26.sp, lineHeight = 34.sp, letterSpacing = (-.015).em, lineBreak = LineBreak.Heading, fontWeight = FontWeight.Normal)
    /** 侧栏顶部的品牌字「PANG」：衬线 28 中粗。 */
    val brandTitle = TextStyle(fontFamily = EtaSerif, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-.015).em, fontWeight = FontWeight.Medium)
    val markdownH1 = title2
    val markdownH2 = title3
    val markdownH3 = headline
    val noGap = 0.sp
    val compactAnswerGap = 4.sp
    val compactThinkingGap = 3.sp
    fun tabular(style: TextStyle) = style.copy(fontFeatureSettings = "tnum")
}

/**
 * 不随请求字重变化的字体族：第三方组件把字重写死（例如 Miuix 顶栏大标题固定 Normal）时，
 * 用它让文字仍按 PANG 的字重显示。系统字体按 600 字重取一次，中文跟着系统回退到同一档字重。
 */
internal object EtaFixedWeight {
    val SemiBold: androidx.compose.ui.text.font.FontFamily by lazy {
        androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Typeface(
            android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false)))
    }
}
