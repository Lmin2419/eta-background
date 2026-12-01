package io.github.mangi.eta.ui.app.hub

import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.PermissionStatusUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun MeLayoutHeader(
    preset: AppearanceThemePreset,
    state: MeHubState,
    actions: MeHubActions,
    jump: (String) -> Unit,
) {
    when (preset) {
        AppearanceThemePreset.CELADON -> FocusHeader(state, actions)
        AppearanceThemePreset.TIDE -> BoardHeader(state, actions, jump)
        AppearanceThemePreset.MULBERRY -> JournalHeader(actions, jump)
        AppearanceThemePreset.CLASSIC -> Unit
    }
}

@Composable
private fun FocusHeader(state: MeHubState, actions: MeHubActions) {
    Column(
        Modifier.fillMaxWidth().background(EtaTheme.colors.canvas)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.hub_tab_me),
            style = EtaTheme.type.title1.copy(fontWeight = FontWeight.SemiBold),
            color = EtaTheme.colors.textPrimary,
        )
        Box(
            Modifier.fillMaxWidth()
                .clip(EtaTheme.shapes.radiusLg).background(EtaTheme.colors.surfaceSunken)
                .clickable(onClick = actions.onSettingsSearch)
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                top.yukonga.miuix.kmp.basic.Icon(androidx.compose.material.icons.Icons.Outlined.Search, null, tint = EtaTheme.colors.textSecondary)
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.hub_settings_search),
                    style = EtaTheme.type.body,
                    color = EtaTheme.colors.textSecondary,
                )
            }
        }
        Row(
            Modifier.clip(EtaTheme.shapes.radiusSm).clickable(onClick = actions.onModels).heightIn(min = 48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.modelLabel ?: stringResource(R.string.hub_me_no_model),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Text("›", style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
    }
}

@Composable
private fun BoardHeader(state: MeHubState, actions: MeHubActions, jump: (String) -> Unit) {
    val navy = Color(0xFF0B1E33)
    val accent = Color(0xFF8CE6B0)
    val available = state.permissions.items.count { it.status == PermissionStatusUi.Available }
    val total = state.permissions.items.size

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(EtaTheme.shapes.radiusMd).background(navy).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.hub_tab_me), style = EtaTheme.type.headline, color = Color.White)
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.hub_settings_search),
                modifier = Modifier.clip(EtaTheme.shapes.radiusSm).clickable(onClick = actions.onSettingsSearch).padding(horizontal = 8.dp, vertical = 14.dp),
                style = EtaTheme.type.footnote,
                color = accent,
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("${state.tasksRunning}", style = EtaTheme.type.title1, color = Color.White)
                Text(
                    stringResource(R.string.hub_me_tasks_running),
                    style = EtaTheme.type.footnote,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.clip(EtaTheme.shapes.radiusXs).clickable { jump("section_permissions") }.padding(4.dp),
            ) {
                Text(
                    stringResource(R.string.board_access_count, available, total),
                    style = EtaTheme.type.title1,
                    color = accent,
                )
                Text(
                    stringResource(R.string.ui_permission_health_3048bb),
                    style = EtaTheme.type.footnote,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(accent.copy(alpha = 0.4f)))

    }
}

@Composable
private fun JournalHeader(actions: MeHubActions, jump: (String) -> Unit) {
    val largeFonts = LocalDensity.current.fontScale >= 1.3f
    val sections = listOf(
        R.string.eta_settings_models to "section_models",
        R.string.settings_conversation_memory to "section_conversation_memory",
        R.string.settings_extensions to "section_extensions",
        R.string.eta_settings_capabilities to "section_capabilities",
        R.string.eta_settings_background to "section_background",
        R.string.eta_settings_personalization to "section_personalization",
        R.string.eta_settings_assistant to "section_assistant",
        R.string.eta_settings_permissions to "section_permissions",
        R.string.ui_about_bed172 to "section_about",
    )

    Column(
        Modifier.fillMaxWidth().background(EtaTheme.colors.canvas)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.me_index_title),
                style = EtaTheme.type.title1.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal),
                color = EtaTheme.colors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.hub_settings_search),
                modifier = Modifier.clip(EtaTheme.shapes.radiusSm).clickable(onClick = actions.onSettingsSearch).padding(horizontal = 8.dp, vertical = 14.dp),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary,
            )
        }
        if (largeFonts) {
            JournalItems(sections, jump)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f)) { JournalItems(sections.take(5), jump) }
                Column(Modifier.weight(1f)) { JournalItems(sections.drop(5), jump) }
            }
        }
    }
}

@Composable
private fun JournalItems(sections: List<Pair<Int, String>>, jump: (String) -> Unit) {
    sections.forEach { (id, key) ->
        JournalEntry(stringResource(id)) { jump(key) }
    }
}

@Composable
private fun JournalEntry(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusXs).clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = EtaTheme.type.body.copy(fontFamily = FontFamily.Serif),
            color = EtaTheme.colors.textPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.width(16.dp).height(1.dp).background(EtaTheme.colors.outline))
    }
}
