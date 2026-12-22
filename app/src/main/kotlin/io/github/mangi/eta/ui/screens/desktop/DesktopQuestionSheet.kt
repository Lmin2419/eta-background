package io.github.mangi.eta.ui.screens.desktop

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import io.github.mangi.eta.ui.components.EtaCheckmarkRow
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import top.yukonga.miuix.kmp.basic.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopQuestionAnswer
import io.github.mangi.eta.agent.remote.DesktopQuestionItem
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField

/**
 * 手机上要回答的一次提问：正在等待的（[questionId]，先答者生效），
 * 或前台等待已结束、仍可稍后回答的（[callId]，答案作为新消息送给 Agent）。
 */
internal data class DesktopAsk(
    val key: String,
    val sessionId: String,
    val items: List<DesktopQuestionItem>,
    val questionId: String? = null,
    val callId: String? = null,
) {
    val isPlanReview: Boolean get() = items.any { it.isPlanReview }
}

/** Agent 的提问与计划审阅：选项、多选、补充说明，计划用 Markdown 显示。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopQuestionSheet(ask: DesktopAsk?, onDismiss: () -> Unit) {
    var last by remember { mutableStateOf(ask) }
    if (ask != null) last = ask
    val target = last ?: return
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val selections = remember(target.key) { mutableStateMapOf<String, List<String>>() }
    val customs = remember(target.key) { mutableStateMapOf<String, String>() }
    var sending by remember(target.key) { mutableStateOf(false) }

    fun submit(override: List<DesktopQuestionAnswer>? = null) {
        if (sending) return
        sending = true
        val answers = override ?: target.items.map { item ->
            DesktopQuestionAnswer(item.id, selections[item.id].orEmpty(), customs[item.id]?.trim()?.takeIf { it.isNotEmpty() })
        }
        scope.launch {
            try {
                val accepted = when {
                    target.questionId != null -> DesktopBridge.answerQuestion(target.questionId, answers)
                    target.callId != null -> DesktopBridge.replyQuestion(target.sessionId, target.callId, answers)
                    else -> false
                }
                if (!accepted) io.github.mangi.eta.ui.components.EtaToastCenter.show(context, resources.getString(R.string.desktop_question_closed), Toast.LENGTH_SHORT)
                onDismiss()
            } catch (error: DesktopBridgeException) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(context, error.display(resources), Toast.LENGTH_SHORT)
            } finally {
                sending = false
            }
        }
    }

    val title = stringResource(if (target.isPlanReview) R.string.desktop_plan_review_title else R.string.desktop_question_title)
    // 关掉不等于拒绝：问题和计划还在，回头再从会话里打开。普通提问的「稍后 / 提交」在内容里，底部不再重复。
    EtaSheet(show = ask != null, title = title, onDismissRequest = onDismiss,
        closeText = if (target.items.any { !it.isPlanReview }) "" else stringResource(R.string.desktop_question_later_button)) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (target.callId != null && target.questionId == null) {
                Text(stringResource(R.string.desktop_question_later), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
            }
            for (item in target.items) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.header?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
                    }
                    Text(item.question, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                    item.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                        if (item.isPlanReview) StaticMarkdown(content = detail, tone = MarkdownTone.Answer)
                        else Text(detail, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                    }
                    if (item.isPlanReview) {
                        // 计划审阅：批准或带修改意见退回（其余选项即为不批准）。
                        val approve = item.intent?.approve
                        val decline = item.options.map { it.label }.firstOrNull { it != approve }
                        EtaTextField(
                            value = customs[item.id].orEmpty(),
                            onValueChange = { customs[item.id] = it },
                            label = stringResource(R.string.desktop_plan_feedback),
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Default)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            EtaButton(
                                text = decline ?: stringResource(R.string.desktop_plan_revise),
                                kind = EtaButtonKind.Ghost,
                                enabled = !sending,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    submit(target.items.map { other ->
                                        if (other.id == item.id) DesktopQuestionAnswer(item.id, listOfNotNull(decline), customs[item.id]?.trim()?.takeIf { it.isNotEmpty() })
                                        else DesktopQuestionAnswer(other.id, selections[other.id].orEmpty(), customs[other.id])
                                    })
                                },
                            )
                            EtaButton(
                                text = approve ?: stringResource(R.string.desktop_plan_approve),
                                kind = EtaButtonKind.Primary,
                                enabled = !sending && approve != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    submit(target.items.map { other ->
                                        if (other.id == item.id) DesktopQuestionAnswer(item.id, listOfNotNull(approve))
                                        else DesktopQuestionAnswer(other.id, selections[other.id].orEmpty(), customs[other.id])
                                    })
                                },
                            )
                        }
                    } else {
                        if (item.options.isNotEmpty()) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (option in item.options) {
                                    val picked = option.label in selections[item.id].orEmpty()
                                    QuestionOption(option.label, option.description?.takeIf { it.isNotBlank() }, picked, item.multiSelect) {
                                        val current = selections[item.id].orEmpty()
                                        selections[item.id] = when {
                                            item.multiSelect && picked -> current - option.label
                                            item.multiSelect -> current + option.label
                                            picked -> emptyList()
                                            else -> listOf(option.label)
                                        }
                                        if (!item.multiSelect) customs.remove(item.id)
                                    }
                                }
                            }
                        }
                        EtaTextField(
                            value = customs[item.id].orEmpty(),
                            onValueChange = { text ->
                                customs[item.id] = text
                                if (!item.multiSelect && text.isNotBlank()) selections.remove(item.id)
                            },
                            label = stringResource(if (item.options.isEmpty()) R.string.desktop_question_answer else R.string.desktop_question_other),
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Default)
                        )
                    }
                }
            }
            if (target.items.any { !it.isPlanReview }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    EtaButton(
                        text = stringResource(R.string.desktop_question_later_button),
                        kind = EtaButtonKind.Ghost,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    )
                    EtaButton(
                        text = stringResource(R.string.desktop_question_submit),
                        kind = EtaButtonKind.Primary,
                        enabled = !sending,
                        modifier = Modifier.weight(1f),
                        onClick = { submit() },
                    )
                }
            }
        }
    }
}

/** 一个可选的回答（34 号第 5 节）：灰底一块，说明跟在选项下面；选中时一圈墨色细边加对勾。 */
@Composable
private fun QuestionOption(label: String, description: String?, picked: Boolean, multiple: Boolean, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    val shape = EtaTheme.shapes.radiusLg
    val role = if (multiple) androidx.compose.ui.semantics.Role.Checkbox else androidx.compose.ui.semantics.Role.RadioButton
    Row(
        Modifier.fillMaxWidth().clip(shape).background(colors.controlFill)
            .then(if (picked) Modifier.border(1.5.dp, colors.textPrimary, shape) else Modifier)
            .selectable(selected = picked, role = role, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = EtaTheme.type.rowTitle, color = colors.textPrimary)
            if (description != null) Text(description, style = EtaTheme.type.footnote, color = colors.textSecondary)
        }
        if (picked) top.yukonga.miuix.kmp.basic.Icon(io.github.mangi.eta.ui.components.EtaSymbols.CheckCircleFilled, null,
            Modifier.size(20.dp), tint = colors.textPrimary)
    }
}
