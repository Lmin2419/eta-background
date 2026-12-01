package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlaylistAddCheck
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun HubComposeDock(actions: ChatHubActions) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
        .clip(RoundedCornerShape(24.dp)).background(EtaTheme.colors.surfaceRaised),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 52.dp).clickable(role = Role.Button, onClick = actions.onCompose)
            .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Add, null, tint = EtaTheme.colors.accent)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.hub_compose_hint), style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary)
        }
        VoiceShortcut(actions.onVoice)
    }
}

@Composable
internal fun WorkspaceShortcuts(actions: ChatHubActions) {
    val items = listOf(
        Triple(Icons.Outlined.Add, R.string.eta_new_session, actions.onCompose),
        Triple(Icons.Outlined.Mic, R.string.hub_compose_voice, actions.onVoice),
        Triple(Icons.Outlined.PlaylistAddCheck, R.string.hub_tab_tasks, actions.onOpenTasks),
    )
    if (LocalDensity.current.fontScale > 1.5f) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items.forEach { (icon, label, action) -> WorkAction(icon, label, action, Modifier.fillMaxWidth(), true) }
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { (icon, label, action) -> WorkAction(icon, label, action, Modifier.weight(1f), false) }
        }
    }
}

@Composable
private fun WorkAction(icon: ImageVector, label: Int, action: () -> Unit, modifier: Modifier, horizontal: Boolean) {
    val m = modifier.clip(RoundedCornerShape(12.dp)).background(EtaTheme.colors.surfaceRaised)
        .clickable(role = Role.Button, onClick = action).heightIn(min = 52.dp).padding(9.dp)
    val glyph: @Composable () -> Unit = { Icon(icon, null, Modifier.size(20.dp), tint = EtaTheme.colors.accent) }
    val title: @Composable () -> Unit = { Text(stringResource(label), style = EtaTheme.type.footnote, color = EtaTheme.colors.textPrimary) }
    if (horizontal) Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { glyph(); title() }
    else Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) { glyph(); title() }
}

@Composable
internal fun JournalComposeRow(actions: ChatHubActions) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = actions.onCompose)
            .heightIn(min = 56.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(java.util.Date()),
                color = EtaTheme.colors.textSecondary, style = EtaTheme.type.footnote)
            Text(stringResource(R.string.eta_new_session), color = EtaTheme.colors.accent, style = EtaTheme.type.headline)
        }
        VoiceShortcut(actions.onVoice)
    }
}

@Composable
private fun VoiceShortcut(action: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Mic, stringResource(R.string.hub_compose_voice), tint = EtaTheme.colors.accent)
    }
}
