package io.github.mangi.eta.ui.app.hub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.CircleIconButton
import io.github.mangi.eta.ui.components.EtaPawArrival
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.etaPageScroll
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.etaElevation
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import java.time.LocalTime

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
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> R.string.eta_good_morning
        in 12..17 -> R.string.eta_good_afternoon
        in 18..23 -> R.string.eta_good_evening
        else -> R.string.eta_good_late
    }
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
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            HomeComposer(modelLabel, actions, Modifier.widthIn(max = 720.dp))
        }
    }
}

/** 首页输入卡：圆角 24dp、白底细边加一层很淡的投影；打字发出去就开一个新对话。 */
@Composable
private fun HomeComposer(modelLabel: String?, actions: ChatHubActions, modifier: Modifier = Modifier) {
    var draft by rememberSaveable { mutableStateOf("") }
    val shape = RoundedCornerShape(24.dp)
    val submit: () -> Unit = {
        val typed = draft.trim()
        if (typed.isNotEmpty()) { actions.onSendPrompt(typed); draft = "" }
    }
    Column(modifier.fillMaxWidth().etaElevation(EtaElevation.E2, shape).clip(shape).background(EtaTheme.colors.surfaceRaised)
        .border(0.5.dp, EtaTheme.colors.outline, shape).testTag("home-composer")
        .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)) {
        BasicTextField(
            value = draft, onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).heightIn(min = 48.dp).testTag("home-composer-field"),
            textStyle = EtaTheme.type.body.copy(color = EtaTheme.colors.textPrimary),
            cursorBrush = SolidColor(EtaTheme.colors.textPrimary),
            minLines = 1, maxLines = 6,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text(stringResource(R.string.hub_compose_hint), style = EtaTheme.type.body,
                        color = EtaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton(EtaSymbols.Add, stringResource(R.string.eta_new_session), actions.onCompose, glass = false, iconSize = 20.dp)
            if (modelLabel != null) Text(modelLabel, Modifier.weight(1f, fill = false).padding(start = 4.dp).clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClick = actions.onCompose).padding(horizontal = 10.dp, vertical = 8.dp),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            if (draft.isBlank()) {
                CircleIconButton(EtaSymbols.Mic, stringResource(R.string.hub_compose_voice), actions.onVoice, iconSize = 20.dp)
            } else {
                val sendLabel = stringResource(R.string.focus_send)
                Box(Modifier.requiredSize(48.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = submit)
                    .semantics { contentDescription = sendLabel; role = Role.Button }.testTag("home-composer-send"),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(50)).background(EtaTheme.colors.primaryButton), contentAlignment = Alignment.Center) {
                        Icon(EtaSymbols.ArrowUpward, null, Modifier.size(20.dp), tint = EtaTheme.colors.onPrimaryButton)
                    }
                }
            }
        }
    }
}
