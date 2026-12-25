package io.github.mangi.eta.ui.artifact

import android.app.ActivityOptions
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.Rect
import io.github.mangi.eta.ui.navigation.PageGrowth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun ArtifactViewer(
    item: Artifact,
    version: Int = 1,
    cardBounds: () -> Rect? = { null },
    tableContent: (@Composable () -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var failed by remember(item) { mutableStateOf(false) }
    var visible by remember(item) { mutableStateOf(false) }
    val source = remember { arrayOfNulls<Rect>(1) }
    if (item.type == ArtifactType.HTML || item.type == ArtifactType.SVG) {
        val view = LocalView.current
        val dark = EtaTheme.colors.isDark
        val reduce = EtaTheme.motion.reduceMotion
        var launching by remember(item) { mutableStateOf(false) }
        EtaButton(stringResource(if (failed) R.string.artifact_retry else R.string.artifact_open), {
            if (!launching) scope.launch {
                launching = true
                failed = runCatching {
                    val intent = withContext(Dispatchers.IO) { ArtifactWebActivity.prepare(context, item.body, version, dark) }
                    val origin = cardBounds()
                    val viewport = Rect(0f, 0f, view.width.toFloat(), view.height.toFloat())
                    val animation = when {
                        reduce -> ActivityOptions.makeCustomAnimation(context, 0, 0)
                        origin != null && PageGrowth.usable(origin, viewport) -> ActivityOptions.makeClipRevealAnimation(
                            view, origin.left.roundToInt(), origin.top.roundToInt(), origin.width.roundToInt(), origin.height.roundToInt())
                        else -> null
                    }
                    context.startActivity(intent, animation?.toBundle())
                }.isFailure
                launching = false
            }
        }, enabled = !launching)
        ExportActions(item)
        return
    }
    EtaButton(stringResource(R.string.artifact_open), { visible = true },
        modifier = Modifier.onGloballyPositioned { source[0] = it.boundsInWindow() })
    if (!visible) return
    var closing by remember { mutableStateOf(false) }
    val motion = EtaTheme.motion
    val colors = EtaTheme.colors
    val travel = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    LaunchedEffect(closing, motion.reduceMotion) {
        travel.animateTo(if (closing) 0f else 1f, motion.sharedPage(!closing))
        if (closing) visible = false
    }
    Dialog(onDismissRequest = { closing = true }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler { closing = true }
        Column(Modifier.fillMaxSize().graphicsLayer {
            val p = travel.value.coerceIn(0f, 1f)
            val start = source[0]
            val destination = Rect(0f, 0f, size.width, size.height)
            if (start != null && PageGrowth.usable(start, destination)) {
                val box = PageGrowth.bounds(start, destination, p, media = true)
                translationX = box.center.x - destination.center.x
                translationY = box.center.y - destination.center.y
                scaleX = box.width / size.width
                scaleY = box.height / size.height
            }
            alpha = p
        }.background(colors.canvas).safeDrawingPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val layer = if (item.type == ArtifactType.CHART) rememberGraphicsLayer() else null
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (item.type != ArtifactType.CHART || item.title.isBlank()) {
                        Text(item.title.ifBlank { stringResource(item.type.label) }, style = EtaTheme.type.headline,
                            color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(stringResource(R.string.artifact_version, version), style = EtaTheme.type.footnote,
                        color = colors.textSecondary)
                }
                EtaButton(stringResource(R.string.artifact_close), { closing = true }, minWidth = 48.dp,
                    minHeight = 44.dp, insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExportActions(item, layer)
                if (tableContent != null) {
                    tableContent()
                } else if (item.type == ArtifactType.CHART) {
                    val other = stringResource(R.string.artifact_others)
                    remember(item, other) { Chart.parse(item.body, other) }?.let { ChartPreview(it, layer) }
                } else {
                    Text(item.body, Modifier.horizontalScroll(rememberScrollState()),
                        color = colors.textPrimary, style = EtaTheme.type.mono)
                }
            }
        }
    }
}
