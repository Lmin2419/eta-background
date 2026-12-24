package io.github.mangi.eta.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaHueTile
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.model.PermissionStatusUi
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.theme.EtaHue
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 设置首页的一张卡片：几个分类入口。「权限与安全」缺权限时把缺几项写在说明的位置，不再单独占一张卡。 */
@Composable
internal fun SettingsCategoryCard(categories: List<SettingsCategory>, permissions: PermissionHealthUiState, onNavigate: (AppRoute) -> Unit) {
    EtaListGroup {
        categories.forEachIndexed { index, category ->
            if (index > 0) SettingsEntryDivider()
            val pending = if (category == SettingsCategory.Permissions) permissions.items.count { it.status != PermissionStatusUi.Available } else 0
            SettingsEntryRow(stringResource(category.title),
                if (pending > 0) stringResource(R.string.hub_me_permissions_pending, pending) else stringResource(category.summary),
                category.icon, category.hue, { onNavigate(category.direct ?: AppRoute.SettingsCategory(category.name)) }, attention = pending > 0)
        }
    }
}

/** 设置首页的一行入口：彩色底块图标 + 标题 + 一句说明 + 箭头。 */
@Composable
internal fun SettingsEntryRow(title: String, summary: String?, icon: ImageVector, hue: EtaHue, onClick: () -> Unit, attention: Boolean = false) {
    val colors = EtaTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        EtaHueTile(icon, hue)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = EtaTheme.type.rowTitle, color = colors.textPrimary)
            if (!summary.isNullOrBlank() && summary != title) Text(summary, Modifier.padding(top = 2.dp), style = EtaTheme.type.footnote,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color = if (attention) colors.attentionText else colors.textSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Icon(EtaSymbols.ChevronRight, null, Modifier.size(20.dp).graphicsLayer { scaleX = if (rtl) -1f else 1f }, tint = colors.textTertiary)
    }
}

/** 入口行之间的分隔线：和标题左对齐（14 边距 + 36 图标 + 14 间距）。 */
@Composable
internal fun SettingsEntryDivider() {
    HorizontalDivider(Modifier.padding(start = 64.dp, end = 16.dp), thickness = 0.33.dp, color = EtaTheme.colors.outline)
}
