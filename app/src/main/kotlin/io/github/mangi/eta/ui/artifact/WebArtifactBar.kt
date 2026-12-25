package io.github.mangi.eta.ui.artifact

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun WebArtifactBar(item: Artifact, version: Int, close: () -> Unit) {
    val colors = EtaTheme.colors
    ExportActions(item, toolbar = { save, enabled ->
        BoxWithConstraints(Modifier.fillMaxWidth().background(colors.canvas)
            .padding(horizontal = 12.dp, vertical = 6.dp)) {
            val stack = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
            val title: @Composable (Modifier) -> Unit = { slot ->
                Column(slot) {
                    Text(item.title.ifBlank { stringResource(item.type.label) }, style = EtaTheme.type.headline,
                        color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.artifact_version, version), style = EtaTheme.type.footnote,
                        color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (stack) title(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!stack) title(Modifier.weight(1f))
                    val action = if (stack) Modifier.weight(1f) else Modifier
                    EtaButton(stringResource(R.string.artifact_save), save, action, enabled = enabled,
                        minWidth = 48.dp, minHeight = 44.dp, insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
                    EtaButton(stringResource(R.string.artifact_close), close, action,
                        minWidth = 48.dp, minHeight = 44.dp, insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
    })
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
}
