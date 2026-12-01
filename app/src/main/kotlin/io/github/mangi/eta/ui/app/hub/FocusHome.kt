package io.github.mangi.eta.ui.app.hub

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
import androidx.compose.material.icons.outlined.History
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
            ThemeAction(
                icon = Icons.Outlined.History,
                label = stringResource(R.string.theme_history),
                onClick = openHistory,
            )
            if (modelLabel != null) {
                Text(
                    text = modelLabel,
                    style = EtaTheme.type.footnote,
                    color = EtaTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(EtaTheme.colors.surfaceRaised)
                        .border(1.dp, EtaTheme.colors.outline, RoundedCornerShape(28.dp))
                        .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                        textStyle = EtaTheme.type.body.copy(color = EtaTheme.colors.textPrimary),
                        cursorBrush = SolidColor(EtaTheme.colors.accent),
                        minLines = 2,
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        decorationBox = { innerTextField ->
                            Box {
                                if (draft.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.focus_input_hint),
                                        style = EtaTheme.type.body,
                                        color = EtaTheme.colors.textSecondary,
                                        modifier = Modifier.align(Alignment.TopStart),
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ThemeAction(
                            icon = Icons.Outlined.Mic,
                            label = stringResource(R.string.hub_compose_voice),
                            onClick = actions.onVoice,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (canSend) EtaTheme.colors.accent else EtaTheme.colors.surfaceSunken
                                )
                                .clickable(
                                    enabled = canSend,
                                    onClickLabel = sendLabel,
                                    role = Role.Button,
                                    onClick = submit,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowUpward,
                                contentDescription = sendLabel,
                                tint = if (canSend) EtaTheme.colors.onAccent else EtaTheme.colors.textSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }
}
