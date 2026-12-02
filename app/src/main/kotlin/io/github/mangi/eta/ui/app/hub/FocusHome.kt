package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.remember
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun FocusHome(
    modelLabel: String?,
    actions: ChatHubActions,
    openHistory: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val sendLabel = stringResource(R.string.focus_send)
    val canSend = draft.isNotBlank()
    var focused by remember { mutableStateOf(false) }
    val expanded = focused || draft.isNotEmpty()
    val sendInteraction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val radius = EtaTheme.shapes.composerRadius(io.github.mangi.eta.data.model.AppearanceThemePreset.CELADON)
    val shape = RoundedCornerShape(radius)
    val submit: () -> Unit = {
        val typed = draft.trim()
        if (typed.isNotEmpty()) {
            actions.onSendPrompt(typed)
            draft = ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EtaTheme.colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(EtaTheme.shapes.radiusSm).clickable(role = Role.Button, onClick = openHistory)
                .heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = EtaTheme.colors.textPrimary)
                Text(stringResource(R.string.conversation_search_hint), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
            }
            Spacer(Modifier.weight(1f))
            ThemeAction(
                icon = Icons.Outlined.Add,
                label = stringResource(R.string.eta_new_session),
                onClick = actions.onCompose,
            )
        }

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val available = maxHeight
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = available),
                verticalArrangement = Arrangement.Center) {
                Text(
                    text = stringResource(R.string.focus_invite),
                    style = EtaTheme.type.title1,
                    textAlign = TextAlign.Center,
                    color = EtaTheme.colors.textPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                )

                Spacer(modifier = Modifier.height(22.dp))

                Box(Modifier.fillMaxWidth().testTag("focus-composer").clip(shape)
                    .background(EtaTheme.colors.surfaceRaised)
                    .border(1.dp, if (focused) EtaTheme.colors.textSecondary else EtaTheme.colors.outline, shape)
                    .padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Column(Modifier.fillMaxWidth()) {
                        BasicTextField(
                            value = draft, onValueChange = { draft = it },
                            modifier = Modifier.fillMaxWidth()
                                .padding(start = 12.dp, end = if (expanded) 12.dp else 48.dp)
                                .onFocusChanged { focused = it.isFocused }
                                .heightIn(min = if (expanded) 60.dp else 48.dp),
                            textStyle = EtaTheme.type.body.copy(color = EtaTheme.colors.textPrimary),
                            cursorBrush = SolidColor(EtaTheme.colors.textPrimary),
                            minLines = 1, maxLines = 6,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { submit() }),
                            decorationBox = { field ->
                                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    contentAlignment = Alignment.CenterStart) {
                                    if (draft.isEmpty()) Text(stringResource(R.string.focus_input_hint),
                                        style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary)
                                    field()
                                }
                            },
                        )
                        if (expanded) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                ThemeAction(Icons.Outlined.Mic, stringResource(R.string.hub_compose_voice), actions.onVoice)
                                if (modelLabel != null) Text(modelLabel, Modifier.weight(1f).padding(horizontal = 4.dp),
                                    style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                else Spacer(Modifier.weight(1f))
                                Box(Modifier.size(48.dp).testTag("focus-send-target").clip(CircleShape)
                                    .clickable(enabled = canSend, role = Role.Button, interactionSource = sendInteraction, indication = null, onClick = submit),
                                    contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(36.dp).testTag("focus-send-disc").clip(CircleShape).background(
                                        if (canSend) EtaTheme.colors.textPrimary else EtaTheme.colors.surfaceSunken)
                                        .indication(sendInteraction, LocalIndication.current),
                                        contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.ArrowUpward, sendLabel, Modifier.size(20.dp),
                                            tint = if (canSend) EtaTheme.colors.canvas else EtaTheme.colors.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                    if (!expanded) ThemeAction(Icons.Outlined.Mic, stringResource(R.string.hub_compose_voice),
                        actions.onVoice, Modifier.align(Alignment.CenterEnd))
                }

                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }
}
