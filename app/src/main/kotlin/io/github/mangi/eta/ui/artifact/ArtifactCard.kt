package io.github.mangi.eta.ui.artifact

import androidx.compose.foundation.background
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaShapes
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun ArtifactCard(language: String?, text: String, streaming: Boolean, source: @Composable () -> Unit) {
    val item = remember(language, text, streaming) { Artifact.read(language, text, streaming) }
    if (item == null) { source(); return }
    val colors = EtaTheme.colors
    var expanded by remember(item.type) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(colors.surfaceRaised, EtaShapes.radiusMd).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val kind = stringResource(item.type.label)
        Text(item.title.ifBlank { kind }, color = colors.textPrimary, style = EtaTheme.type.rowTitle,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (item.complete) stringResource(R.string.artifact_title, kind, text.length)
            else stringResource(R.string.artifact_writing, text.length),
            style = EtaTheme.type.caption, color = colors.textSecondary)
        if (item.complete && item.type == ArtifactType.CHART) {
            val other = stringResource(R.string.artifact_others)
            remember(item, other) { Chart.parse(item.body, other) }?.let { ChartPreview(it) }
        }
        if (item.complete && item.type == ArtifactType.CSV) {
            Text(item.body.lineSequence().drop(1).take(3).joinToString("\n") { it.take(64) },
                color = colors.textPrimary, style = EtaTheme.type.mono, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (item.complete && item.type in setOf(ArtifactType.HTML, ArtifactType.SVG)) {
            val scope = rememberCoroutineScope()
            val context = androidx.compose.ui.platform.LocalContext.current
            var failed by remember(item) { mutableStateOf(false) }
            EtaButton(stringResource(if (failed) R.string.artifact_retry else R.string.artifact_open), {
                scope.launch {
                    failed = runCatching {
                        val intent = withContext(Dispatchers.IO) { ArtifactWebActivity.prepare(context, item.body) }
                        context.startActivity(intent)
                    }.isFailure
                }
            })
        }
        EtaButton(stringResource(if (expanded) R.string.artifact_hide else R.string.artifact_source),
            { expanded = !expanded })
        if (expanded) source()
    }
}
