package io.github.mangi.eta.ui.components

import androidx.compose.runtime.Composable
import io.github.mangi.eta.ui.components.composer.referenceLinks
import io.github.mangi.eta.ui.model.ComposerInlineToken
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import top.yukonga.miuix.kmp.basic.Text

/**
 * 发出去的消息里认得出的密钥只画成打码样子（和桌面版一样）：key、token 留前 8 个字符，
 * 私钥块留首尾两行，地址里的密码整段遮住。只改显示，复制、编辑和发给模型的还是原文。
 * 没有固定格式的（`password=…`、验证码、个人信息）不打码。
 */
internal object SecretMask {
    data class Span(val start: Int, val end: Int, val masked: String)

    private const val KEEP = 8
    private const val DOT = '•'

    private val keyBlock = Regex("-----BEGIN [A-Z0-9 ]{0,40}PRIVATE KEY-----[\\s\\S]{1,16384}?-----END [A-Z0-9 ]{0,40}PRIVATE KEY-----")
    private val address = Regex("[a-z][a-z0-9+.-]{0,30}://[^\\s/:@?#]{0,256}:([^\\s/@?#]{1,256})@")
    private val prefixed = listOf(
        // 模型服务的 sk- key 里总有数字，连字符标识符很少有。
        Regex("sk-[A-Za-z0-9_-]{20,}"),
        Regex("AIza[A-Za-z0-9_-]{35}"),
        Regex("gh[pousr]_[A-Za-z0-9]{36,}"),
        Regex("github_pat_\\w{22,}"),
        Regex("glpat-[A-Za-z0-9_-]{20,}"),
        Regex("npm_[A-Za-z0-9]{36,}"),
        Regex("hf_[A-Za-z0-9]{30,}"),
        Regex("A[KS]IA[A-Z0-9]{16}\\b"),
        Regex("LTAI[A-Za-z0-9]{12,20}\\b"),
        Regex("AKID[A-Za-z0-9]{28,36}\\b"),
        Regex("xox[abprs]-[A-Za-z0-9-]{10,}"),
        Regex("[sr]k_(?:live|test)_[A-Za-z0-9]{16,}"),
        Regex("whsec_[A-Za-z0-9]{24,}"),
        Regex("eyJ[A-Za-z0-9_-]{8,2048}\\.eyJ[A-Za-z0-9_-]{8,2048}\\.[A-Za-z0-9_-]{8,2048}"),
    )

    /** 文本里所有要打码的片段，按位置排好、互不重叠。 */
    fun find(text: String): List<Span> {
        if (text.length < 12) return emptyList()
        val found = ArrayList<Span>()
        keyBlock.findAll(text).forEach { m ->
            val lines = m.value.split('\n')
            val inner = lines.mapIndexed { i, line ->
                if (i == 0 || i == lines.lastIndex) line else line.map { if (it.isWhitespace()) it else DOT }.joinToString("")
            }
            found += Span(m.range.first, m.range.last + 1, inner.joinToString("\n"))
        }
        address.findAll(text).forEach { m ->
            val password = m.groups[1] ?: return@forEach
            found += Span(password.range.first, password.range.last + 1, DOT.toString().repeat(password.value.length))
        }
        for (regex in prefixed) regex.findAll(text).forEach { m ->
            if (m.value.startsWith("sk-") && m.value.none(Char::isDigit)) return@forEach
            found += Span(m.range.first, m.range.last + 1, m.value.take(KEEP) + DOT.toString().repeat(m.value.length - KEEP))
        }
        // 同一处重叠时先出现、更长的那个算数（私钥块、地址密码在前）。
        val ordered = found.sortedWith(compareBy<Span> { it.start }.thenByDescending { it.end })
        val out = ArrayList<Span>(ordered.size)
        for (span in ordered) if (out.isEmpty() || span.start >= out.last().end) out += span
        return out
    }

    fun mask(text: String): String {
        val spans = find(text)
        if (spans.isEmpty()) return text
        return buildString {
            var at = 0
            for (span in spans) { append(text, at, span.start); append(span.masked); at = span.end }
            append(text, at, text.length)
        }
    }
}

/**
 * 用户消息正文：密钥打码显示，点一下打码处切换显示原文（每次打开都从打码开始）。
 * 没有密钥时就是普通的 [Text]。
 */
@Composable
internal fun MaskedUserText(
    text: String, style: TextStyle, color: Color, linkColor: Color,
    references: List<ComposerInlineToken> = emptyList(),
) {
    val spans = remember(text) { SecretMask.find(text) }
    if (spans.isEmpty() && references.isEmpty()) {
        Text(text, style = style, color = color)
        return
    }
    var revealed by remember(text) { mutableStateOf(false) }
    val annotated: AnnotatedString = remember(text, spans, revealed, linkColor) {
        buildAnnotatedString {
            var at = 0
            for (span in spans) {
                append(text.substring(at, span.start))
                val link = LinkAnnotation.Clickable("secret", TextLinkStyles(SpanStyle(color = linkColor))) { revealed = !revealed }
                withLink(link) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                        append(if (revealed) text.substring(span.start, span.end) else span.masked)
                    }
                }
                at = span.end
            }
            append(text.substring(at))
        }
    }
    val body = if (references.isEmpty()) annotated else referenceLinks(annotated, spans, references)
    Text(body, style = style, color = color)
}
