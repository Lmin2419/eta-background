package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.em
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.model.MessageSourceUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

internal val LocalAnswerSources = compositionLocalOf<List<MessageSourceUi>> { emptyList() }

internal data class InlineSource(val index: Int, val start: Int, val end: Int) {
    val key get() = "citation-$start"
}

private val marker = Regex("""\[([1-9]\d{0,3})]""")

/** Never infer a source from its paragraph order, or open a URL supplied as plain citation text. */
internal fun AnnotatedString.sourceRanges(sources: List<MessageSourceUi>): List<InlineSource> {
    if (sources.isEmpty()) return emptyList()
    val links = getLinkAnnotations(0, length)
    val result = mutableListOf<InlineSource>()
    for (match in marker.findAll(text)) {
        val index = match.groupValues[1].toInt() - 1
        val start = match.range.first
        val end = match.range.last + 1
        if (index !in sources.indices ||
            spanStyles.any { it.item.fontFamily != null && it.start < end && it.end > start } ||
            links.any { it.start < end && it.end > start }) continue
        result += InlineSource(index, start, end)
    }
    // Turn a bare link to an actual source into a compact number. Keep descriptive link labels.
    for (link in links) {
        val url = (link.item as? LinkAnnotation.Url)?.url ?: continue
        val index = sources.indexOfFirst { it.url == url }
        if (index >= 0 && text.substring(link.start, link.end) == url) {
            result += InlineSource(index, link.start, link.end)
        }
    }
    return result.sortedBy { it.start }
}

internal fun AnnotatedString.markSources(ranges: List<InlineSource>): AnnotatedString {
    if (ranges.isEmpty()) return this
    val builder = AnnotatedString.Builder()
    var cursor = 0
    for (range in ranges) {
        builder.append(subSequence(cursor, range.start))
        builder.appendInlineContent(range.key, text.substring(range.start, range.end))
        cursor = range.end
    }
    builder.append(subSequence(cursor, length))
    return builder.toAnnotatedString()
}

internal fun InlineSource.inlineContent(source: MessageSourceUi): InlineTextContent {
    val number = (index + 1).toString()
    val width = (1.25f + (number.length - 1) * .5f).em
    return InlineTextContent(Placeholder(width, 1.1.em, PlaceholderVerticalAlign.TextCenter)) {
        var show by remember(source) { mutableStateOf(false) }
        val anchor = rememberEtaMenuAnchor()
        val context = LocalContext.current
        val domain = sourceDisplayHost(source.url)
        val title = source.title.ifBlank { domain }
        Box(Modifier.fillMaxSize().etaMenuAnchor(anchor).clip(EtaTheme.shapes.radiusFull)
            .background(EtaTheme.colors.controlFill)
            .clickable(role = Role.Button, onClickLabel = title) { anchor.open { show = true } },
            contentAlignment = Alignment.Center) {
            Text(number, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        }
        EtaContextMenu(show = show, onDismiss = { show = false }, couiAnchor = anchor,
            header = title) {
            EtaMenuItem(text = domain, summary = stringResource(R.string.chat_sources_open_desc), icon = EtaSymbols.OpenInNew,
                onClick = { show = false; openSourceUrl(context, source.url) })
        }
    }
}
