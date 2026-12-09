package io.github.mangi.eta.ui.screens.skills

import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaContextMenu
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaMenuItem
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSwitch
import io.github.mangi.eta.ui.components.ItemDescriptionDialog
import io.github.mangi.eta.ui.model.SkillItemUi
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SkillSwitchRow(
    skill: SkillItemUi,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var showDescription by remember(skill.id) { mutableStateOf(false) }
    val description = skill.description.ifBlank { stringResource(R.string.skills_no_description) }
    EtaPreference(
        startAction = { EtaPreferenceIcon(iconForSkill(skill.id), enabled = enabled, tint = EtaPreferenceColors.Violet) },
        endActions = {
            // 操作菜单用项目统一的 EtaContextMenu（Miuix 的下拉是选择列表，读屏会把每项念成「单选按钮」）。
            var menu by remember(skill.id) { mutableStateOf(false) }
            val anchor = rememberEtaMenuAnchor()
            EtaIconButton(
                onClick = { anchor.open { menu = true } },
                modifier = Modifier.align(Alignment.CenterVertically).etaMenuAnchor(anchor),
            ) {
                Icon(
                    imageVector = EtaSymbols.MoreHoriz,
                    contentDescription = stringResource(R.string.skills_more_named, skill.name),
                    modifier = Modifier.size(20.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            EtaContextMenu(show = menu, onDismiss = { menu = false }, couiAnchor = anchor) {
                EtaMenuItem(stringResource(R.string.ui_view_description), onClick = { menu = false; showDescription = true })
                EtaMenuItem(stringResource(R.string.skill_transfer_share), enabled = enabled, onClick = { menu = false; onShare() })
                onDelete?.let { delete ->
                    EtaMenuItem(stringResource(R.string.ui_delete_3755f5), enabled = enabled, destructive = true,
                        onClick = { menu = false; if (enabled) delete() })
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            EtaSwitch(
                checked = skill.enabled,
                onCheckedChange = onToggle,
                enabled = enabled,
                modifier = Modifier.align(Alignment.CenterVertically),
                label = skill.name,
            )
        },
    ) {
        Text(
            text = skill.name,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Medium,
            color = if (enabled) MiuixTheme.colorScheme.onBackground else MiuixTheme.colorScheme.disabledOnSurface,
        )
        Text(
            text = description,
            style = MiuixTheme.textStyles.body2,
            color = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.disabledOnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
    if (showDescription) {
        ItemDescriptionDialog(
            title = skill.name,
            description = description,
            onDismiss = { showDescription = false },
        )
    }
}

internal fun iconForSkill(skillId: String): ImageVector = when (skillId) {
    "self-improving-agent" -> EtaSymbols.Refresh
    "skill-creator" -> EtaSymbols.DesignServices
    else -> EtaSymbols.Extension
}
