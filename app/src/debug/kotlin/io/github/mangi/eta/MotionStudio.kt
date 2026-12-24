package io.github.mangi.eta

import androidx.compose.ui.graphics.graphicsLayer
import android.os.Bundle
import android.widget.SeekBar
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.hub.HubTab
import io.github.mangi.eta.ui.app.hub.TabInk
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.theme.*
import top.yukonga.miuix.kmp.basic.Text

internal class MotionStudio : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AgentAppTheme(AppearanceSettings(), false) {
                LazyColumn(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas)
                    .systemBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Text(stringResource(R.string.k_studio), style = EtaTheme.type.callout) }
                    items(scenes, key = { it.name }) { StudioCell(it) }
                }
            }
        }
    }
}

internal class Scene(
    val name: String,
    val damping: Float = EtaMotion.MorphDamping,
    val stiffness: Float = EtaMotion.MorphStiffness,
    val sample: @Composable (() -> Float) -> Unit,
) {
    fun curve(d: Float = damping, k: Float = stiffness) =
        TargetBasedAnimation(spring<Float>(d, k, 0.001f), Float.VectorConverter, 0f, 1f)
}

internal val scenes = listOf(
    Scene("voice") { p -> val ink = EtaTheme.colors.accent
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            repeat(32) { i -> drawCircle(ink, 2.dp.toPx(), io.github.mangi.eta.agent.voice.wavePosition(
                size.width*i/32f, size.width, size.height, p(), 0f)) }
        } },
    Scene("empty") { p -> ReplyMark(Modifier.size(64.dp).graphicsLayer { scaleX = p(); scaleY = scaleX }, p, { 0f }) },
    Scene("tab", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TabInk(HubTab.Chat, Modifier.size(36.dp)) { 1f - p() }
            TabInk(HubTab.Tasks, Modifier.size(36.dp), p)
        }
    },
    Scene("favorite", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p ->
        ActionStroke(StrokeKind.Favorite, EtaTheme.colors.textPrimary, Modifier.size(48.dp), null, p)
    },
    Scene("play", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p -> ActionStroke(StrokeKind.Play, EtaTheme.colors.textPrimary, Modifier.size(48.dp), null, p) },
    Scene("send", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p -> ActionStroke(StrokeKind.Send, EtaTheme.colors.textPrimary, Modifier.size(48.dp), null, p) },
    Scene("copy", EtaMotion.CalmDamping, EtaMotion.CalmStiffness) { p -> ActionStroke(StrokeKind.Copy, EtaTheme.colors.textPrimary, Modifier.size(48.dp), null, p) },
    Scene("failed") { p -> StepTrack(Modifier.size(44.dp), EtaTheme.colors.textPrimary, true, p, p) },
    Scene("done") { p -> StepTrack(Modifier.size(44.dp), EtaTheme.colors.textPrimary, false, p, p) },
    Scene("reply") { p -> ReplyMark(Modifier.size(42.dp), p, p) },
    Scene("press", 1f, EtaMotion.PressDownStiffness) { p ->
        Box(Modifier.size(96.dp, 48.dp).pressSurface { 1f + (EtaMotion.PressScale - 1f) * p() }
            .background(EtaTheme.colors.primaryButton, RoundedCornerShape(24.dp)))
    },
) + motionScenes1 + motionScenes2 + motionScenes3 + motionScenes37_2

@Composable
internal fun SampleFrame(scene: Scene, position: () -> Float) {
    Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas), contentAlignment = Alignment.Center) {
        scene.sample(position)
    }
}

@Composable
private fun StudioCell(scene: Scene) {
    val clock = remember { mutableFloatStateOf(0f) }
    var damping by remember { mutableFloatStateOf(scene.damping) }
    var stiffness by remember { mutableFloatStateOf(scene.stiffness) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loop by remember { mutableStateOf(false) }
    var replay by remember { mutableIntStateOf(0) }
    val curve = remember(scene, damping, stiffness) { scene.curve(damping, stiffness) }
    val reduce = EtaTheme.motion.reduceMotion
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { replay = 0 }
    LaunchedEffect(replay, reduce, loop, speed, curve) {
        if (replay == 0) return@LaunchedEffect
        if (reduce) { clock.floatValue = 1f; return@LaunchedEffect }
        var direction = 1
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val next = clock.floatValue + direction * speed * (now - previous) / curve.durationNanos
            previous = now
            clock.floatValue = next.coerceIn(0f, 1f)
            if (next >= 1f || next <= 0f) {
                if (!loop) break
                direction *= -1
            }
        }
    }
    Column(Modifier.background(EtaTheme.colors.surface, RoundedCornerShape(16.dp)).padding(12.dp)) {
        Text(scene.name, color = EtaTheme.colors.textPrimary)
        Box(Modifier.height(128.dp)) {
            SampleFrame(scene) { curve.getValueFromNanos((clock.floatValue * curve.durationNanos).toLong()) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EtaButton(stringResource(R.string.k_replay), { clock.floatValue = 0f; replay++ })
            EtaButton(stringResource(R.string.k_loop), { loop = !loop; replay++ },
                kind = if (loop) EtaButtonKind.Primary else EtaButtonKind.Tonal)
        }
        Row {
            for (s in listOf(1f, .5f, .2f)) EtaButton("${s}×", { speed = s; replay++ },
                Modifier.weight(1f), kind = if (s == speed) EtaButtonKind.Tonal else EtaButtonKind.Ghost)
        }
        Scrub(R.string.k_position, { clock.floatValue }) { replay = 0; clock.floatValue = it }
        Scrub(R.string.k_damping, { (damping - .2f) / 1.3f }) { damping = .2f + 1.3f * it }
        Scrub(R.string.k_stiffness, { (stiffness - 50f) / 1950f }) { stiffness = 50f + 1950f * it }
        Text("ζ %.2f   k %.0f".format(damping, stiffness), color = EtaTheme.colors.textSecondary)
    }
}

@Composable
private fun Scrub(label: Int, read: () -> Float, change: (Float) -> Unit) {
    val latest by rememberUpdatedState(change)
    Row(verticalAlignment = Alignment.CenterVertically) {
        val name = stringResource(label)
        Text(name, style = EtaTheme.type.footnote)
        AndroidView(factory = { context ->
            SeekBar(context).apply {
                max = 1000
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, user: Boolean) {
                        if (user) latest(progress / 1000f)
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            }
        }, update = { it.contentDescription = name; it.progress = (1000 * read()).toInt() },
            modifier = Modifier.weight(1f).height(44.dp))
    }
}
