package io.github.mangi.eta.ui.components

import androidx.compose.ui.semantics.Role
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.theme.EtaTypography
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.MessageSourceUi
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 回答末尾只保留一个可展开的数量。编号和列表用同一顺序。
 */
@Composable
internal fun MessageSourcesPill(
    messageId: String,
    sources: List<MessageSourceUi>,
    modifier: Modifier = Modifier,
) {
    if (sources.isEmpty()) return
    var showSheet by rememberSaveable(messageId) { mutableStateOf(false) }
    Text(
        text = pluralStringResource(R.plurals.answer_source_count, sources.size, sources.size),
        style = EtaTheme.type.footnote,
        color = EtaTheme.colors.textSecondary,
        modifier = modifier.clip(EtaShapes.radiusSm)
            .clickable(role = Role.Button) { showSheet = true }
            .padding(vertical = 12.dp),
    )

    EtaSheet(
        show = showSheet,
        title = stringResource(R.string.chat_sources_sheet_title, sources.size),
        onDismissRequest = { showSheet = false },
    ) {
        MessageSourcesSheetContent(sources = sources, contentPadding = PaddingValues(0.dp))
    }
}

@Composable
private fun MessageSourcesSheetContent(
    sources: List<MessageSourceUi>,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(top = 4.dp, bottom = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(EtaShapes.radiusMd)
                .background(MiuixTheme.colorScheme.surfaceContainer),
        ) {
            sources.forEachIndexed { index, source ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                        thickness = 0.5.dp,
                        color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f),
                    )
                }
                MessageSourceRow(
                    index = index + 1,
                    source = source,
                    onClick = { openSourceUrl(context, source.url) },
                )
            }
        }
    }
}

@Composable
private fun MessageSourceRow(
    index: Int,
    source: MessageSourceUi,
    onClick: () -> Unit,
) {
    val host = sourceDisplayHost(source.url)
    val title = source.title.ifBlank { host }
    val subtitle = host.takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = index.toString(),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontSize = EtaTypography.micro.fontSize,
                    lineHeight = EtaTypography.micro.lineHeight,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body2.copy(
                    fontSize = EtaTypography.subhead.fontSize,
                    lineHeight = EtaTypography.subhead.lineHeight,
                    fontWeight = FontWeight.Medium,
                ),
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontSize = EtaTypography.caption.fontSize,
                        lineHeight = EtaTypography.caption.lineHeight,
                    ),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Icon(
            imageVector = EtaSymbols.OpenInNew,
            contentDescription = stringResource(R.string.chat_sources_open_desc),
            modifier = Modifier
                .padding(top = 3.dp)
                .size(15.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f),
        )
    }
}

internal fun sourceDisplayHost(url: String): String {
    val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
    if (host.isNotBlank()) return host.removePrefix("www.")
    return url
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
        .substringBefore('/')
}

internal fun openSourceUrl(context: Context, url: String) {
    val uri = runCatching { Uri.parse(url) }.getOrNull()
    val scheme = uri?.scheme.orEmpty()
    if (uri == null || uri.host.isNullOrBlank() || uri.userInfo != null || (!scheme.equals("https", ignoreCase = true) && !scheme.equals("http", ignoreCase = true))) {
        return
    }
    if (context is EtaAssistantOverlayService) {
        context.overlayUriHandler.openUri(url)
        return
    }
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    } catch (_: ActivityNotFoundException) {
        EtaToastCenter.show(context, context.getString(R.string.chat_sources_open_failed), Toast.LENGTH_SHORT)
    } catch (_: SecurityException) {
        EtaToastCenter.show(context, context.getString(R.string.chat_sources_open_failed), Toast.LENGTH_SHORT)
    }
}

@Composable
internal fun CompletionSources(sources: List<MessageSourceUi>) {
    val context = LocalContext.current
    sources.forEachIndexed { index, item ->
        MessageSourceRow(index + 1, item) { openSourceUrl(context, item.url) }
    }
}
