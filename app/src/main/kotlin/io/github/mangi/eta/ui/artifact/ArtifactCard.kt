package io.github.mangi.eta.ui.artifact

import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaShapes
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun ArtifactCard(language: String?, text: String, streaming: Boolean, source: @Composable (String) -> Unit) {
    val original = remember(language, text, streaming) { Artifact.read(language, text, streaming) }
    if (original == null) { source(text); return }
    val group = LocalRevisions.current?.takeIf { it.items.lastOrNull() == original }
    val versions = group?.items ?: listOf(original)
    var selected by remember(versions) { mutableIntStateOf(versions.lastIndex) }
    val item = versions[selected]
    if (group?.superseded == true) {
        var reveal by remember(original) { mutableStateOf(false) }
        EtaButton(stringResource(if (reveal) R.string.artifact_hide else R.string.artifact_previous), { reveal = !reveal })
        if (reveal) source(text)
        return
    }
    val colors = EtaTheme.colors
    var expanded by remember(item.type) { mutableStateOf(false) }
    val bounds = remember { arrayOfNulls<Rect>(1) }
    Column(Modifier.fillMaxWidth().onGloballyPositioned { bounds[0] = it.boundsInRoot() }
        .background(colors.surfaceRaised, EtaShapes.radiusMd).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (versions.size > 1) {
            Row(Modifier.fillMaxWidth().pointerInput(versions) {
                var distance = 0f
                detectHorizontalDragGestures(onDragStart = { distance = 0f }, onDragEnd = {
                    if (kotlin.math.abs(distance) >= 32.dp.toPx())
                        selected = (selected + if (distance < 0) 1 else -1).coerceIn(versions.indices)
                }) { change, dx -> change.consume(); distance += dx }
            }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                EtaButton("‹", { if (selected > 0) selected-- }, enabled = selected > 0)
                Text(stringResource(R.string.artifact_version, selected + 1), color = colors.textSecondary)
                EtaButton("›", { if (selected < versions.lastIndex) selected++ }, enabled = selected < versions.lastIndex)
            }
        }
        val kind = stringResource(item.type.label)
        Text(item.title.ifBlank { kind }, color = colors.textPrimary, style = EtaTheme.type.rowTitle,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (item.complete) pluralStringResource(R.plurals.artifact_title, item.body.length, kind, item.body.length)
            else pluralStringResource(R.plurals.artifact_writing, text.length, text.length),
            style = EtaTheme.type.caption, color = colors.textSecondary)
        if (item.complete && item.type == ArtifactType.CHART) {
            val other = stringResource(R.string.artifact_others)
            remember(item, other) { Chart.parse(item.body, other) }?.let { ChartPreview(it) }
        }
        if (item.complete && item.type == ArtifactType.CSV) {
            Text(item.body.lineSequence().drop(1).take(3).joinToString("\n") { it.take(64) },
                color = colors.textPrimary, style = EtaTheme.type.mono, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (item.complete) ArtifactViewer(item, selected + 1, cardBounds = { bounds[0] })
        EtaButton(stringResource(if (expanded) R.string.artifact_hide else R.string.artifact_source),
            { expanded = !expanded })
        if (expanded) source(if (item == original) text else item.body)
    }
}
