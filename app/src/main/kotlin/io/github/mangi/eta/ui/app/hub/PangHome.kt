package io.github.mangi.eta.ui.app.hub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.layout.tabletopInputArea
import io.github.mangi.eta.ui.components.CircleIconButton
import io.github.mangi.eta.ui.components.EtaPawArrival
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
 * 后台有任务时问候下面一行「正在进行」；最下面是真的输入卡（圆角 24dp、细阴影）：打字直接发，
 * ＋ 进新对话（加图片、文件）、模型胶囊、没字时麦克风、有字时黑色发送键。对话列表在侧栏里。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PangHome(modelLabel: String?, actions: ChatHubActions) {
    val bottom = LocalHubTabPage.current?.bottomInset ?: 0.dp
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val ime = WindowInsets.isImeVisible
    val motion = EtaTheme.motion
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(motion.reduceMotion) { arrival.animateTo(1f, tween(motion.long, easing = motion.emphasizedDecelerate)) }
    val greeting = io.github.mangi.eta.ui.components.EtaGreeting.now()
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).statusBarsPadding()
        .padding(bottom = if (ime) 0.dp else bottom + nav).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(EtaSymbols.Menu, stringResource(R.string.sidebar_open), actions.onOpenDrawer)
            Spacer(Modifier.weight(1f))
            CircleIconButton(EtaSymbols.Search, stringResource(R.string.hub_settings_search), actions.onSearch)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val pageHeight = maxHeight
            Column(Modifier.fillMaxSize().etaPageScroll().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.heightIn(min = pageHeight * 0.22f))
                EtaPawArrival(size = 60.dp)
                Text(stringResource(greeting), Modifier.padding(top = 12.dp).semantics { heading() }.graphicsLayer {
                    alpha = arrival.value; translationY = (1f - arrival.value) * 8.dp.toPx()
                }, style = EtaTheme.type.greeting, color = EtaTheme.colors.textPrimary, textAlign = TextAlign.Center)
                Text(stringResource(R.string.eta_home_subtitle), Modifier.padding(top = 8.dp).graphicsLayer {
                    val t = ((arrival.value - 0.25f) / 0.75f).coerceIn(0f, 1f)
                    alpha = t; translationY = (1f - t) * 8.dp.toPx()
                }, style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary, textAlign = TextAlign.Center)
                Spacer(Modifier.heightIn(min = 24.dp))
                Box(Modifier.widthIn(max = 560.dp)) { RunningStrip(actions.onOpenTasks) }
            }
        }
        Box(Modifier.fillMaxWidth().tabletopInputArea().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            HomeComposer(modelLabel, actions, Modifier.widthIn(max = 720.dp))
        }
    }
}

/** 首页输入卡：和对话页的输入条同一块材质，多一行放模型；打字发出去就开一个新对话。 */
@Composable
private fun HomeComposer(modelLabel: String?, actions: ChatHubActions, modifier: Modifier = Modifier) {
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val colors = EtaTheme.colors
    val submit: () -> Unit = {
        val typed = draft.text.trim()
        if (typed.isNotEmpty()) { actions.onSendPrompt(typed); draft = TextFieldValue() }
    }
    Column(modifier.fillMaxWidth().composerCard().testTag("home-composer")) {
        BasicTextField(
            value = draft, onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).heightIn(min = 48.dp).testTag("home-composer-field")
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent
                    if (!submitOnEnter(key.keyCode, key.hasNoModifiers(), key.flags, draft.composition != null)) false
                    else {
                        if (event.type == KeyEventType.KeyDown && key.repeatCount == 0) submit()
                        true
                    }
                },
            textStyle = EtaTheme.type.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            minLines = 1, maxLines = 6,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.text.isEmpty()) Text(stringResource(R.string.hub_compose_hint), style = EtaTheme.type.body,
                        color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            EtaIconButton(actions.onCompose) {
                Icon(EtaSymbols.Add, stringResource(R.string.eta_new_session), Modifier.size(24.dp), tint = colors.textSecondary)
            }
            // 名字占住中间这一段。名字和空白各分一半的话，名字短时多出来的宽度会留在圆钮右边。
            Box(Modifier.weight(1f)) {
                if (modelLabel != null) Text(modelLabel, Modifier.clip(EtaTheme.shapes.radiusFull)
                    .clickable(role = Role.Button, onClick = actions.onCompose).padding(horizontal = 10.dp, vertical = 8.dp),
                    style = EtaTheme.type.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // 同一颗圆钮：没字是麦克风，打了字原地变成黑底箭头。
            val typed = draft.text.isNotBlank()
            val label = stringResource(if (typed) R.string.focus_send else R.string.hub_compose_voice)
            val press = remember { MutableInteractionSource() }
            val pressed by press.collectIsPressedAsState()
            Box(Modifier.requiredSize(48.dp).clickable(press, indication = null, role = Role.Button, onClick = if (typed) submit else actions.onVoice)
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
