package io.github.mangi.eta.ui.app.hub

import io.github.mangi.eta.ui.components.composer.rememberReferenceEditor
import io.github.mangi.eta.ui.components.ChatCommandPanel
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import io.github.mangi.eta.ui.components.Anchor
import io.github.mangi.eta.ui.components.DraftPlace
import io.github.mangi.eta.ui.components.LocalHomeDraft
import io.github.mangi.eta.ui.components.LocalReturningDraft
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.layout.tabletopInputArea
import io.github.mangi.eta.ui.components.CircleIconButton
import io.github.mangi.eta.ui.components.HomeGreeting
import io.github.mangi.eta.ui.components.ComposerButtonFace
import io.github.mangi.eta.ui.components.ComposerButtonTone
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.composerCard
import io.github.mangi.eta.ui.components.etaPageScroll
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 30 号第 3、4 节的首页（「对话」标签）：顶栏左 ≡（打开侧栏）、右搜索；中间两个脚印踩出来 + 宋体问候；
 * 后台有任务时问候下面一行「正在进行」；紧贴问候的是输入卡：打字直接发，
 * ＋ 进新对话（加图片、文件）、模型胶囊、没字时麦克风、有字时黑色发送键。对话列表在侧栏里。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PangHome(modelLabel: String?, actions: ChatHubActions) {
    val density = LocalDensity.current
    val touchSize = homeTouchHeight()
    val bottom = LocalHubTabPage.current?.bottomInset ?: 0.dp
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val ime = WindowInsets.isImeVisible
    val tabletop = io.github.mangi.eta.ui.layout.tabletopHinge() != null
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).displayCutoutPadding().statusBarsPadding()
        .padding(bottom = if (ime) 0.dp else bottom + nav).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(EtaSymbols.Menu, stringResource(R.string.sidebar_open), actions.onOpenDrawer, touchSize)
            Spacer(Modifier.weight(1f))
            CircleIconButton(EtaSymbols.Search, stringResource(R.string.hub_settings_search), actions.onSearch, touchSize)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val available = maxHeight
            val shortHint = maxWidth < 390.dp * density.fontScale
            // 保持同一个编辑器。小窗和键盘把问候收起；折叠支架模式下，输入框仍留在铰链下方。
            val compact = ime || available < 320.dp
            Column(
                Modifier.fillMaxWidth().etaPageScroll().verticalScroll(rememberScrollState())
                    .heightIn(min = available).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (tabletop || compact) Arrangement.Bottom else Arrangement.Center,
            ) {
                val departure = LocalHomeDraft.current?.trip
                val returning = LocalReturningDraft.current
                if (!compact) Box(Modifier.graphicsLayer { alpha = returning?.move?.value ?: departure?.greeting?.value ?: 1f }) { HomeGreeting() }
                Box(Modifier.fillMaxWidth().tabletopInputArea().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    HomeComposer(modelLabel, actions, touchSize, shortHint, Modifier.widthIn(max = 640.dp))
                }
                if (!compact && !tabletop) Box(Modifier.widthIn(max = 640.dp)) { RunningStrip(actions.onOpenTasks) }
            }
        }
    }
}

/** 窄窗口按 320dp 缩放布局时，保留系统坐标里的 44dp 热区。图形仍按布局密度画。 */
internal fun homeTouchSize(platformDensity: Float, layoutDensity: Float): Dp =
    maxOf(48.dp, (44f * platformDensity / layoutDensity).dp)

@Composable
internal fun homeTouchHeight(normal: Dp = 48.dp): Dp {
    val size = homeTouchSize(LocalResources.current.displayMetrics.density, LocalDensity.current.density)
    return if (size > 48.dp) maxOf(size, normal) else normal
}

/** 搜索内框和系统返回键没有外部尺寸参数。仅在缩小的页面内补足触摸范围，保留手势阈值。 */
@Composable
internal fun HomeTouchTargets(content: @Composable () -> Unit) {
    val original = LocalViewConfiguration.current
    val height = homeTouchHeight()
    val config = remember(original, height) {
        val minimum = original.minimumTouchTargetSize
        if (height <= 48.dp || (minimum.width >= height && minimum.height >= height)) original
        else object : ViewConfiguration by original {
            override val minimumTouchTargetSize = DpSize(maxOf(minimum.width, height), maxOf(minimum.height, height))
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides config, content = content)
}

/** 首页输入卡：和对话页的输入条同一块材质，多一行放模型；打字发出去就开一个新对话。 */
@Composable
private fun HomeComposer(modelLabel: String?, actions: ChatHubActions, touchSize: Dp, shortHint: Boolean, modifier: Modifier = Modifier) {
    var draft by rememberSaveable(stateSaver = TextFieldState.Saver) { mutableStateOf(TextFieldState()) }
    val relay = LocalHomeDraft.current
    val place = remember(draft) { DraftPlace(draft) }
    var focused by remember { mutableStateOf(false) }
    val refs = rememberReferenceEditor(draft, focused, home = true)
    SideEffect { place.references = refs }
    val colors = EtaTheme.colors
    val returning = LocalReturningDraft.current
    val reduced = EtaTheme.motion.reduceMotion
    val hint = stringResource(if (shortHint) R.string.layout_home_short_prompt else R.string.hub_compose_hint)
    fun open(action: () -> Unit, sending: Boolean = false) {
        if (relay == null) action() else relay.take(place, sending) {
            draft = TextFieldState()
            action()
        }
    }
    val submit: () -> Unit = {
        val typed = place.state.text.toString()
        val send: (String) -> Unit = { text ->
            open(action = {
                place.state.clearText()
                actions.onSendPrompt(text.trim())
            }, sending = true)
        }
        if (typed.isNotBlank()) {
            if (refs != null) refs.submit(typed, send) else send(typed)
        }
    }
    Column(modifier.fillMaxWidth().onGloballyPositioned { place.card = it.boundsInRoot() }
        .graphicsLayer {
            alpha = if (returning != null) {
                if (reduced) 1f else returning.destinationAlpha(place, 2.dp.toPx())
            } else if (relay?.trip != null) 0f else 1f
        }
        .composerCard().testTag("home-composer")) {
        refs?.menu?.let { ChatCommandPanel(it) }
        val keys = Modifier.onFocusChanged { focused = it.hasFocus }.onPreviewKeyEvent { event ->
            if (refs?.menu?.handle(event, place.state.composition != null) == true) return@onPreviewKeyEvent true
            val key = event.nativeKeyEvent
            if (!submitOnEnter(key.keyCode, key.hasNoModifiers(), key.flags, place.state.composition != null)) false
            else {
                if (event.type == KeyEventType.KeyDown && key.repeatCount == 0) submit()
                true
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = touchSize)
            .padding(vertical = if (relay == null) 12.dp else 0.dp), contentAlignment = Alignment.CenterStart) {
            // 共用输入框跟着卡片移动，空白时透明地盖在这行占位字上。输入后占位字必须消失。
            if (draft.text.isEmpty()) Text(hint, Modifier.testTag("shared-editor-placeholder"),
                style = EtaTheme.type.body, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (relay != null) place.Anchor(relay, true, keys, 6, hint, submit)
            else BasicTextField(
                state = draft,
                inputTransformation = refs?.input,
                outputTransformation = refs?.output,
                modifier = (refs?.semantics ?: Modifier).fillMaxWidth().testTag("home-composer-field").then(keys),
                textStyle = EtaTheme.type.body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(EtaTheme.colors.accent),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                onKeyboardAction = { submit() },
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            EtaIconButton({ open(actions.onCompose) }, minWidth = touchSize, minHeight = touchSize) {
                Icon(EtaSymbols.Add, stringResource(R.string.eta_new_session), Modifier.size(24.dp), tint = colors.textSecondary)
            }
            // 名字占住中间这一段。名字和空白各分一半的话，名字短时多出来的宽度会留在圆钮右边。
            Box(Modifier.weight(1f)) {
                if (modelLabel != null) Box(
                    Modifier.heightIn(min = touchSize).widthIn(min = touchSize).clip(EtaTheme.shapes.radiusFull)
                        .clickable(role = Role.Button, onClick = { open(actions.onCompose) })
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(modelLabel, style = EtaTheme.type.footnote, color = colors.textSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // 同一颗圆钮：没字是麦克风，打了字原地变成黑底箭头。
            val typed = draft.text.isNotBlank()
            val label = stringResource(if (typed) R.string.focus_send else R.string.hub_compose_voice)
            val press = remember { MutableInteractionSource() }
            val pressed by press.collectIsPressedAsState()
            val action: () -> Unit = if (typed) submit else ({ open(actions.onVoice) })
            Box(Modifier.size(touchSize).clickable(press, indication = null, role = Role.Button, onClick = action)
                .semantics { contentDescription = label }.testTag(if (typed) "home-composer-send" else "home-composer-voice"),
                contentAlignment = Alignment.Center) {
                ComposerButtonFace(if (typed) EtaSymbols.ArrowUpward else EtaSymbols.Mic,
                    if (typed) ComposerButtonTone.Primary else ComposerButtonTone.Plain, pressed)
            }
        }
    }
}

internal fun submitOnEnter(key: Int, plain: Boolean, flags: Int, composing: Boolean): Boolean =
    (key == android.view.KeyEvent.KEYCODE_ENTER || key == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) &&
        plain && !composing && flags and android.view.KeyEvent.FLAG_SOFT_KEYBOARD == 0
