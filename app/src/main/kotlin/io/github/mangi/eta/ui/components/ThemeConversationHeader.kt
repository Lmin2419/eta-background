package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlaylistAddCheck
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun ThemeConversationHeader(
    preset: AppearanceThemePreset, history: @Composable () -> Unit, title: String?, model: String,
    menuAnchor: Modifier, onModels: () -> Unit, onNew: () -> Unit, onTasks: () -> Unit,
) {
    val journal = preset == AppearanceThemePreset.MULBERRY
    val work = preset == AppearanceThemePreset.TIDE
    val colors = EtaTheme.colors
    val name = if (journal) model else title?.takeIf { it.isNotBlank() } ?: model
    Column(Modifier.fillMaxWidth().background(if (work) colors.surfaceRaised else colors.canvas)) {
        CappedFontScale {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically) {
                history()
                Row(Modifier.weight(1f).then(menuAnchor).testTag("themed-conversation-menu").clickable(role = Role.Button, onClick = onModels)
                    .heightIn(min = 48.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(name, style = if (journal) EtaTheme.type.subhead else EtaTheme.type.rowTitle,
                            color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!journal && title != null) Text(model, style = EtaTheme.type.caption, color = colors.textSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp), tint = colors.textSecondary)
                }
                if (work) CircleIconButton(Icons.Outlined.PlaylistAddCheck, stringResource(R.string.hub_tab_tasks),
                    onTasks, glass = false)
                CircleIconButton(Icons.Outlined.Add, stringResource(R.string.action_new_conversation), onNew, glass = false)
            }
        }
        if (journal) {
            Text(title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.eta_new_session), style = EtaTheme.type.title1,
                color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 20.dp, end = 16.dp, bottom = 10.dp))
        }
        if (work || journal) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
    }
}
