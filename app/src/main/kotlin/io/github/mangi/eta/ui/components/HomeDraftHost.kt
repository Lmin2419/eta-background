package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Keep the editor above both page layouts. Moving a focus node between subcompositions would
 * detach the input connection, even if the same TextFieldState were restored on the next page. */
internal class HomeDraftRelay {
    var home by mutableStateOf<DraftPlace?>(null)
    var chat by mutableStateOf<DraftPlace?>(null)
    var trip by mutableStateOf<DraftTrip?>(null)
    var departing = false
        private set

    fun take(place: DraftPlace, sending: Boolean, open: () -> Unit) {
        if (departing || trip != null || home !== place) return
        departing = true
        trip = DraftTrip(place, place.bounds, place.card, sending)
        try { open() } finally { departing = false }
    }
}

internal class DraftTrip(val source: DraftPlace, val from: Rect, val surface: Rect, val sending: Boolean) {
    val move = Animatable(0f)
    val greeting = Animatable(1f)
    val bubble = Animatable(0f)
    val bar = Animatable(0f)
    var bubbleClaimed = false
    var conversation: String? = null
    var generation: Int? = null
    var landed by mutableStateOf(false)

    /** Crossfade only once the two outlines are within a stroke of each other. */
    fun destinationAlpha(place: DraftPlace, tolerance: Float): Float {
        if (landed) return 1f
        if (place === source) return 0f
        val destination = place.card
        if (surface.isEmpty || destination.isEmpty) return move.value
        val travel = maxOf(
            (surface.topLeft - destination.topLeft).getDistance(),
            (surface.bottomRight - destination.bottomRight).getDistance(),
        )
        return (1f - travel * (1f - move.value) / tolerance).coerceIn(0f, 1f)
    }
}

internal class DraftPlace(val state: TextFieldState) {
    var bounds by mutableStateOf(Rect.Zero)
    var card by mutableStateOf(Rect.Zero)
    var height by mutableIntStateOf(0)
    var keys by mutableStateOf<Modifier>(Modifier)
    var lines by mutableIntStateOf(6)
    var submit: () -> Unit = {}
}

internal val LocalHomeDraft = staticCompositionLocalOf<HomeDraftRelay?> { null }
internal val LocalArrivingDraft = staticCompositionLocalOf<HomeDraftRelay?> { null }

@Composable
internal fun DraftPlace.Anchor(relay: HomeDraftRelay, home: Boolean, modifier: Modifier, maxLines: Int, send: () -> Unit) {
    DisposableEffect(relay, this) {
        if (home) relay.home = this@Anchor else relay.chat = this@Anchor
        onDispose {
            if (relay.home === this@Anchor) relay.home = null
            if (relay.chat === this@Anchor) relay.chat = null
        }
    }
    SideEffect {
        this.keys = modifier
        lines = maxLines
        submit = send
    }
    val touch = io.github.mangi.eta.ui.app.hub.homeTouchHeight()
    Spacer(Modifier.fillMaxWidth().layout { measurable, constraints ->
        // Spacer reports zero intrinsic height unless the height is fixed. The coordinates
        // must describe the actual field even when its first size callback has not arrived yet.
        val h = maxOf(touch.roundToPx(), height).coerceIn(constraints.minHeight, constraints.maxHeight)
        val child = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
        layout(child.width, child.height) { child.place(0, 0) }
    }.onGloballyPositioned {
        bounds = Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))
    })
}

@Composable
internal fun HomeDraftHost(
    relay: HomeDraftRelay,
    home: Boolean,
    available: Boolean,
    generation: Int,
    conversation: String?,
    content: @Composable (Boolean) -> Unit,
) {
    val trip = relay.trip
    val arriving = trip?.takeIf {
        !home && (it.generation == null || it.generation == generation) &&
            (it.conversation == null || it.conversation == conversation)
    }
    SideEffect {
        if (arriving == null) {
            if (relay.trip === trip) relay.trip = null
        } else {
            arriving.generation = generation
            arriving.conversation = conversation
        }
    }
    val root = remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { root.value = it.positionInRoot() }) {
        CompositionLocalProvider(
            LocalHomeDraft provides relay,
            LocalArrivingDraft provides if (arriving != null) relay else null,
        ) { content(arriving != null) }
        DraftLayer(relay, root, home, available, arriving)
    }
}

@Composable
private fun DraftLayer(relay: HomeDraftRelay, root: State<Offset>, home: Boolean, available: Boolean, trip: DraftTrip?) {
    val chat = relay.chat?.takeIf { it.state === trip?.source?.state }
    val place = when {
        !available -> null
        home -> relay.home
        trip == null -> null
        chat != null -> chat
        !trip.landed -> trip.source
        else -> null
    } ?: return
    val motion = EtaTheme.motion
    LaunchedEffect(trip, motion) {
        if (trip == null || trip.landed) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            launch { trip.greeting.animateTo(0f, motion.homeGreetingExit()) }
            launch { trip.bar.animateTo(1f, motion.beat()) }
            launch {
                if (!motion.reduceMotion) kotlinx.coroutines.delay(motion.micro.toLong())
                trip.bubble.animateTo(1f, motion.beat())
            }
        }
    }
    LaunchedEffect(trip, chat, motion) {
        if (trip != null && chat != null) {
            trip.move.animateTo(1f, motion.beat(EtaMotion.Beat.Follow))
            trip.landed = true
        }
    }
    fun position(): Rect {
        val destination = place.bounds
        if (trip == null || trip.from.isEmpty || trip.move.value == 1f || motion.reduceMotion) return destination
        return if (destination.isEmpty) trip.from else lerp(trip.from, destination, trip.move.value)
    }
    val color = EtaTheme.colors.textPrimary
    Box(Modifier.fillMaxSize()) {
        // The moving surface is only decorative. All touch and accessibility events reach the real editor.
        if (trip != null && !trip.landed && !motion.reduceMotion) {
            Box(Modifier.layout { measurable, constraints ->
                val target = place.card.takeUnless { it.isEmpty } ?: trip.surface
                val rect = lerp(trip.surface, target, trip.move.value)
                val card = measurable.measure(Constraints.fixed(rect.width.roundToInt().coerceIn(0, constraints.maxWidth),
                    rect.height.roundToInt().coerceIn(0, constraints.maxHeight)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    card.place((rect.left - root.value.x).roundToInt(), (rect.top - root.value.y).roundToInt())
                }
            }.graphicsLayer {
                // Keep suggestion labels covered while the real field crosses their row.
                alpha = 1f - trip.destinationAlpha(place, 2.dp.toPx())
            }.composerCard())
        }
        val touch = io.github.mangi.eta.ui.app.hub.homeTouchHeight()
        BasicTextField(
            state = place.state,
            modifier = Modifier.layout { measurable, constraints ->
                val rect = position()
                val width = rect.width.roundToInt().coerceIn(1, constraints.maxWidth)
                val field = measurable.measure(constraints.copy(minWidth = width, maxWidth = width, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    if (rect.width > 0f) field.place((rect.left - root.value.x).roundToInt(),
                        (rect.center.y - root.value.y - field.height / 2f).roundToInt())
                }
            }.onSizeChanged { place.height = it.height }
                .testTag(if (home) "home-composer-field" else "chat-arrived-field")
                .then(place.keys),
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = place.lines),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            onKeyboardAction = { if (trip == null || place !== trip.source) place.submit() },
            textStyle = EtaTheme.type.body.copy(color = color),
            cursorBrush = SolidColor(EtaTheme.colors.accent),
            decorator = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = touch).padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart) { inner() }
            },
        )
    }
}
