package io.github.mangi.eta.ui.components

import androidx.compose.ui.geometry.Size
import io.github.mangi.eta.ui.navigation.LocalEtaLevelCoveredOrLeaving
import io.github.mangi.eta.ui.components.composer.ReferenceEditor
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/** Keep the editor above both page layouts. Moving a focus node between subcompositions would
 * detach the input connection, even if the same TextFieldState were restored on the next page. */
internal class HomeDraftRelay {
    var home by mutableStateOf<DraftPlace?>(null)
    var chat by mutableStateOf<DraftPlace?>(null)
    var trip by mutableStateOf<DraftTrip?>(null)
    /** The card currently filled by the real editor. Every other card paints its own copy of the draft. */
    var shown by mutableStateOf<DraftPlace?>(null)
    var departing = false
        private set

    fun take(place: DraftPlace, sending: Boolean, open: () -> Unit) {
        if (departing || trip != null || home !== place) return
        departing = true
        trip = DraftTrip(place, place.bounds, place.card, sending)
        try { open() } finally { departing = false }
    }
}

internal class DraftTrip(
    val source: DraftPlace, val from: Rect, val surface: Rect, val sending: Boolean,
    val returning: Boolean = false,
    val sourceExposed: Boolean = true,
) {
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

    /** On the return, the outgoing card is real until the moving card departs its outline. */
    fun sourceAlpha(destination: DraftPlace?, tolerance: Float): Float {
        if (!returning || landed || !sourceExposed) return 0f
        if (destination == null || destination.state === source.state || destination.card.isEmpty || surface.isEmpty) return 1f
        val travel = maxOf(
            (surface.topLeft - destination.card.topLeft).getDistance(),
            (surface.bottomRight - destination.card.bottomRight).getDistance(),
        )
        return (1f - travel * move.value / tolerance).coerceIn(0f, 1f)
    }

    fun movingAlpha(destination: DraftPlace, tolerance: Float): Float =
        1f - maxOf(destinationAlpha(destination, tolerance), sourceAlpha(destination, tolerance))
}

internal class DraftPlace(val state: TextFieldState) {
    var references by mutableStateOf<ReferenceEditor?>(null)
    var bounds by mutableStateOf(Rect.Zero)
    var card by mutableStateOf(Rect.Zero)
    /** What the scrolling page leaves visible of [bounds]. */
    var visible by mutableStateOf(Rect.Zero)
    /** False while an outgoing page still covers this card. The editor would show through that page. */
    var uncovered by mutableStateOf(true)
    var pageSettled by mutableStateOf(false)
    var hint by mutableStateOf<String?>(null)
    var height by mutableIntStateOf(0)
    var keys by mutableStateOf<Modifier>(Modifier)
    var lines by mutableIntStateOf(6)
    var submit: () -> Unit = {}
}

internal val LocalHomeDraft = staticCompositionLocalOf<HomeDraftRelay?> { null }
internal val LocalArrivingDraft = staticCompositionLocalOf<HomeDraftRelay?> { null }
/** Only an actual committed return from a shared-editor chat can create this reverse trip. */
internal val LocalReturningDraft = compositionLocalOf<DraftTrip?> { null }

/** Whose card the editor belongs to: true for home, false for chat, null while a side panel is open. */
private val LocalDraftOwner = compositionLocalOf<Boolean?> { null }

@Composable
internal fun DraftPlace.Anchor(
    relay: HomeDraftRelay, home: Boolean, modifier: Modifier, maxLines: Int,
    placeholder: String? = null, send: () -> Unit,
) {
    DisposableEffect(relay, this) {
        if (home) relay.home = this@Anchor else relay.chat = this@Anchor
        onDispose {
            if (relay.home === this@Anchor) relay.home = null
            if (relay.chat === this@Anchor) relay.chat = null
        }
    }
    val settled = !home || !LocalEtaLevelCoveredOrLeaving.current
    SideEffect {
        this.keys = modifier
        lines = maxLines
        submit = send
        hint = placeholder
        pageSettled = settled
        // An empty field has nothing to show through, so it can take a tap before the page has gone.
        uncovered = settled || state.text.isEmpty()
    }
    // The owner changes in the same pass as the page, so the words never leave the card for a frame.
    val copied = LocalDraftOwner.current != home || relay.shown !== this
    val touch = io.github.mangi.eta.ui.app.hub.homeTouchHeight()
    Box(Modifier.fillMaxWidth().layout { measurable, constraints ->
        // An empty box reports zero intrinsic height unless the height is fixed. The coordinates
        // must describe the actual field even when its first size callback has not arrived yet.
        val h = maxOf(touch.roundToPx(), height).coerceIn(constraints.minHeight, constraints.maxHeight)
        val child = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
        layout(child.width, child.height) { child.place(0, 0) }
    }.onGloballyPositioned {
        bounds = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
        visible = it.boundsInRoot()
    }, contentAlignment = Alignment.CenterStart) {
        if (copied && state.text.isNotEmpty()) BasicText(state.text.toString(), Modifier.padding(vertical = 8.dp),
            style = EtaTheme.type.body.copy(color = EtaTheme.colors.textPrimary), maxLines = maxLines)
    }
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
    // The old chat stays composed during the committed return. Keep its original
    // incoming draft relay so it never falls back to a second independent editor.
    // A cancelled predictive back never changes home, so it never starts this trip.
    val returnCandidate = remember(home, available, trip) {
        if (home && available && trip != null) {
            val chat = relay.chat?.takeIf { it.state === trip.source.state && !it.bounds.isEmpty && !it.card.isEmpty }
            val from = chat?.let { lerp(trip.from, it.bounds, trip.move.value) } ?: trip.from
            val surface = chat?.let { lerp(trip.surface, it.card, trip.move.value) } ?: trip.surface
            // If Back interrupts the departure before it lands, keep the shared shell
            // at its actual current rect; do not resurrect the chat's endpoint card.
            if (from.isEmpty || surface.isEmpty) null else DraftTrip(
                chat ?: trip.source, from, surface, sending = false,
                returning = true, sourceExposed = trip.landed && chat != null,
            )
        } else null
    }
    val returning = returnCandidate?.takeUnless { it.landed && relay.home?.pageSettled == true }
    SideEffect {
        if (arriving == null) {
            if (returning == null && relay.trip === trip) relay.trip = null
        } else {
            arriving.generation = generation
            arriving.conversation = conversation
        }
    }
    val root = remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { root.value = it.positionInRoot() }) {
        CompositionLocalProvider(
            LocalHomeDraft provides relay,
            LocalArrivingDraft provides if (arriving != null || returning != null) relay else null,
            LocalReturningDraft provides returning,
            LocalDraftOwner provides if (available) home else null,
        ) { content(arriving != null || returning != null) }
        DraftLayer(relay, root, home, available, returning ?: arriving)
    }
}

@Composable
private fun DraftLayer(relay: HomeDraftRelay, root: State<Offset>, home: Boolean, available: Boolean, trip: DraftTrip?) {
    val chat = relay.chat?.takeIf { it.state === trip?.source?.state }
    // The home draft was reset on departure. Never bind its card to the returning
    // conversation's still-live state; that state belongs to the chat/saveable page.
    val homeTarget = relay.home?.takeIf { it.state !== trip?.source?.state }
    val destination = if (trip?.returning == true) homeTarget else chat
    val place = when {
        !available -> null
        trip?.returning == true -> homeTarget ?: trip.source
        home -> relay.home?.takeIf { it.uncovered }
        trip == null -> null
        chat != null -> chat
        !trip.landed -> trip.source
        else -> null
    } ?: return
    DisposableEffect(relay, place) {
        relay.shown = place
        onDispose { if (relay.shown === place) relay.shown = null }
    }
    val motion = EtaTheme.motion
    LaunchedEffect(trip, motion) {
        if (trip == null || trip.landed || trip.returning) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            launch { trip.greeting.animateTo(0f, motion.homeGreetingExit()) }
            launch { trip.bar.animateTo(1f, motion.beat()) }
            launch {
                if (!motion.reduceMotion) kotlinx.coroutines.delay(motion.micro.toLong())
                trip.bubble.animateTo(1f, motion.beat())
            }
        }
    }
    LaunchedEffect(trip, destination, motion) {
        if (trip != null && destination != null) {
            if (trip.returning) snapshotFlow { !destination.card.isEmpty && !destination.bounds.isEmpty }.first { it }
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
                alpha = trip.movingAlpha(place, 2.dp.toPx())
            }.composerCard())
        }
        val touch = io.github.mangi.eta.ui.app.hub.homeTouchHeight()
        // A lambda, not ::position. References to one local function compare equal whatever they captured,
        // so the state would keep the previous page's card.
        val line by rememberUpdatedState<() -> Rect>({ position() })
        val measured by remember { derivedStateOf { line().width.roundToInt() } }
        val cut by remember(place, trip) {
            derivedStateOf {
                if (trip != null && !trip.landed) 0f to 0f
                else (place.visible.top - place.bounds.top).coerceAtLeast(0f) to
                    (place.bounds.bottom - place.visible.bottom).coerceAtLeast(0f)
            }
        }
        BasicTextField(
            state = place.state,
            inputTransformation = place.references?.input,
            outputTransformation = place.references?.output,
            modifier = (place.references?.semantics ?: Modifier).layout { measurable, constraints ->
                val width = measured.coerceIn(1, constraints.maxWidth)
                val field = measurable.measure(constraints.copy(minWidth = width, maxWidth = width, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) { if (measured > 0) field.place(0, 0) }
            }.graphicsLayer {
                // The card reports its place after layout. Reading it during layout would only move the words
                // on the next frame, behind the keyboard and the sidebar. A layer still catches this frame.
                val rect = line()
                translationX = (rect.left - root.value.x).roundToInt().toFloat()
                translationY = (rect.center.y - root.value.y - size.height / 2f).roundToInt().toFloat()
            }.drawWithContent {
                // A short window scrolls the card under the top bar. The editor lives outside that scroller.
                val (top, bottom) = cut
                if (top + bottom < 1f) drawContent()
                else clipRect(top = top, bottom = maxOf(top, size.height - bottom)) { this@drawWithContent.drawContent() }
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
                    contentAlignment = Alignment.CenterStart) {
                    if (trip != null && !trip.landed && !motion.reduceMotion && place.state.text.isEmpty()) {
                        // This is the live editor's actual destination hint, not another
                        // text field or a picture. It leaves with the moving surface.
                        place.hint?.let { label ->
                            BasicText(label, Modifier.fillMaxWidth().graphicsLayer {
                                alpha = trip.movingAlpha(place, 2.dp.toPx())
                            }, style = EtaTheme.type.body.copy(color = EtaTheme.colors.textTertiary),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    inner()
                }
            },
        )
    }
}
