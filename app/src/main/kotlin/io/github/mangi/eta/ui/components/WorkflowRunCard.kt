package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ChevronRight
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import org.json.JSONObject

/** 打开对话里提到的子会话（电脑会话的工作流成员）；[canOpen] 为 false 的成员不可点。 */
internal class ChildSessionLinks(val canOpen: (String) -> Boolean, val open: (String) -> Unit)

internal val LocalChildSessionLinks = compositionLocalOf<ChildSessionLinks?> { null }

/** 一次「运行工作流」的界面数据：状态是 running / completed / failed / cancelled / interrupted。 */
@Immutable
internal data class WorkflowRunView(val name: String, val status: String, val phases: List<WorkflowPhaseView>) {
    val memberCount: Int get() = phases.sumOf { it.members.size }
}

/** 一个阶段；[phase] 为 null 是未分阶段，"" 是名字为空的阶段（与桌面版一样区分）。 */
@Immutable
internal data class WorkflowPhaseView(val phase: String?, val members: List<WorkflowMemberView>)

@Immutable
internal data class WorkflowMemberView(val label: String, val status: String, val child: String?)

/** 解析电脑会话投影写进标记详情里的 `workflow` 对象；格式不对返回 null，界面退回普通小胶囊。 */
internal fun parseWorkflowRun(json: JSONObject?): WorkflowRunView? {
    json ?: return null
    val phases = json.optJSONArray("phases") ?: return null
    return WorkflowRunView(
        name = json.optString("name"),
        status = json.optString("status", "running"),
        phases = (0 until phases.length()).mapNotNull { index ->
            val phase = phases.optJSONObject(index) ?: return@mapNotNull null
            val members = phase.optJSONArray("members")
            WorkflowPhaseView(
                phase = if (phase.isNull("phase")) null else phase.optString("phase"),
                members = (0 until (members?.length() ?: 0)).mapNotNull { m ->
                    val member = members?.optJSONObject(m) ?: return@mapNotNull null
                    WorkflowMemberView(
                        label = member.optString("label"),
                        status = member.optString("status", "running"),
                        child = member.optString("child").takeIf { it.isNotEmpty() },
                    )
                },
            )
        },
    )
}

private fun abnormal(status: String) = status == "failed" || status == "cancelled" || status == "interrupted"

/** 桌面版的展开规则：有异常或在跑的层级默认展开，全部顺利完成的层级默认收起。 */
private fun phaseMode(phase: WorkflowPhaseView): String = when {
    phase.members.any { abnormal(it.status) } -> "abnormal"
    phase.members.any { it.status == "running" } -> "running"
    else -> "clean"
}

private fun runMode(run: WorkflowRunView): String {
    val phases = run.phases.map(::phaseMode)
    return when {
        abnormal(run.status) || "abnormal" in phases -> "abnormal"
        run.status == "running" || "running" in phases -> "running"
        else -> "clean"
    }
}

/**
 * 「运行工作流」节点：收起时一行「名称 · N 个成员 · 状态」；展开后按阶段列出成员，阶段行带各状态计数，
 * 能打开的成员点一下进它的子会话。展开状态跟着运行情况变：开始跑或出了问题自动展开，顺利跑完自动收起；
 * 用户手动开合后，直到状态再变之前都听用户的。
 */
@Composable
internal fun WorkflowRunCard(id: String, run: WorkflowRunView, modifier: Modifier = Modifier) {
    val mode = runMode(run)
    var override by rememberSaveable(id, mode) { mutableStateOf<Boolean?>(null) }
    val expanded = override ?: (mode != "clean")
    val colors = EtaTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(EtaTheme.shapes.radiusMd).background(colors.surfaceSunken),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { override = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.AccountTree, null, Modifier.size(16.dp), tint = colors.textSecondary)
            Spacer(Modifier.width(8.dp))
            // 名字和成员数占满中间，名字太长时只截名字；状态贴右。
            Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    run.name.ifBlank { stringResource(R.string.tool_workflow) },
                    style = EtaTheme.type.subhead.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    " · " + memberCountText(run.memberCount),
                    style = EtaTheme.type.footnote,
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
            StatusTail(run.status)
            Icon(
                Icons.Outlined.ChevronRight, null,
                Modifier.padding(start = 4.dp).size(16.dp).graphicsLayer(rotationZ = if (expanded) 90f else 0f),
                tint = colors.textTertiary,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                if (run.memberCount == 0) {
                    Text(
                        stringResource(R.string.desktop_workflow_no_members),
                        style = EtaTheme.type.footnote,
                        color = colors.textTertiary,
                        modifier = Modifier.padding(start = 24.dp, bottom = 4.dp),
                    )
                }
                run.phases.forEachIndexed { index, phase -> PhaseBlock("$id-phase-$index", phase) }
            }
        }
    }
}

@Composable
private fun PhaseBlock(key: String, phase: WorkflowPhaseView) {
    val mode = phaseMode(phase)
    var override by rememberSaveable(key, mode) { mutableStateOf<Boolean?>(null) }
    val expanded = override ?: (mode != "clean")
    val colors = EtaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusSm).clickable { override = !expanded }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.ChevronRight, null,
            Modifier.size(16.dp).graphicsLayer(rotationZ = if (expanded) 90f else 0f),
            tint = colors.textTertiary,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            when {
                phase.phase == null -> stringResource(R.string.desktop_workflow_unphased)
                phase.phase.isEmpty() -> stringResource(R.string.desktop_workflow_empty_phase)
                else -> phase.phase
            },
            style = EtaTheme.type.footnote.copy(fontWeight = FontWeight.Medium),
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(phaseSummary(phase), style = EtaTheme.type.micro, color = colors.textTertiary, maxLines = 1)
    }
    AnimatedVisibility(visible = expanded) {
        Column(Modifier.fillMaxWidth()) { phase.members.forEach { MemberRow(it) } }
    }
}

@Composable
private fun MemberRow(member: WorkflowMemberView) {
    val links = LocalChildSessionLinks.current
    val child = member.child?.takeIf { links?.canOpen?.invoke(it) == true }
    val colors = EtaTheme.colors
    val label = member.label.ifBlank { stringResource(R.string.desktop_workflow_empty_member) }
    val openLabel = stringResource(R.string.desktop_workflow_open_member, label)
    Row(
        modifier = Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusSm)
            .then(if (child != null) Modifier.clickable { links?.open?.invoke(child) }.semantics { contentDescription = openLabel } else Modifier)
            .padding(start = 24.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusDot(member.status)
        Text(
            label,
            style = EtaTheme.type.footnote,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(statusText(member.status), style = EtaTheme.type.micro, color = statusTextColor(member.status), maxLines = 1)
        if (child != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(14.dp), tint = colors.textTertiary)
    }
}

@Composable
private fun StatusTail(status: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        StatusDot(status)
        Text(statusText(status), style = EtaTheme.type.footnote, color = statusTextColor(status), maxLines = 1)
    }
}

/** 运行中的点轻轻呼吸，其余静止。 */
@Composable
private fun StatusDot(status: String) {
    val color = statusColor(status)
    val alpha = if (status == "running" && !EtaTheme.motion.reduceMotion) {
        val transition = rememberInfiniteTransition(label = "workflow-dot")
        transition.animateFloat(
            initialValue = 1f, targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(EtaTheme.motion.breathing, easing = LinearEasing), RepeatMode.Reverse),
            label = "workflow-dot-alpha",
        ).value
    } else 1f
    Box(Modifier.size(7.dp).graphicsLayer { this.alpha = alpha }.background(color, CircleShape))
}

@Composable
private fun statusColor(status: String): Color = when (status) {
    "running" -> EtaTheme.colors.running
    "completed" -> EtaTheme.colors.success
    "failed" -> EtaTheme.colors.danger
    "interrupted" -> EtaTheme.colors.attention
    else -> EtaTheme.colors.textTertiary
}

@Composable
private fun statusTextColor(status: String): Color = when (status) {
    "failed" -> EtaTheme.colors.dangerText
    "interrupted" -> EtaTheme.colors.attentionText
    else -> EtaTheme.colors.textTertiary
}

@Composable
private fun statusText(status: String): String = stringResource(
    when (status) {
        "completed" -> R.string.desktop_workflow_completed
        "failed" -> R.string.desktop_workflow_failed
        "cancelled" -> R.string.desktop_workflow_cancelled
        "interrupted" -> R.string.desktop_workflow_interrupted
        else -> R.string.desktop_workflow_running
    },
)

@Composable
private fun memberCountText(count: Int): String =
    if (count == 1) stringResource(R.string.desktop_workflow_members_one) else stringResource(R.string.desktop_workflow_members, count)

/** 阶段行右侧的计数，与桌面版相同：全部完成只写「已完成 N」；否则列出各个未完成状态，有中断时把已完成也带上。 */
@Composable
private fun phaseSummary(phase: WorkflowPhaseView): String {
    val counts = phase.members.groupingBy { it.status }.eachCount()
    val active = listOf("running", "failed", "cancelled", "interrupted").filter { (counts[it] ?: 0) > 0 }
    val visible = when {
        active.isEmpty() -> listOf("completed")
        "interrupted" in active && (counts["completed"] ?: 0) > 0 -> listOf("completed") + active
        else -> active
    }
    return visible.map { status ->
        stringResource(
            when (status) {
                "running" -> R.string.desktop_workflow_count_running
                "failed" -> R.string.desktop_workflow_count_failed
                "cancelled" -> R.string.desktop_workflow_count_cancelled
                "interrupted" -> R.string.desktop_workflow_count_interrupted
                else -> R.string.desktop_workflow_count_completed
            },
            counts[status] ?: 0,
        )
    }.joinToString(" · ")
}
