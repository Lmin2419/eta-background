package io.github.mangi.eta.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import io.github.mangi.eta.ui.components.preferenceTrailingGlyph
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.model.PermissionStatusUi
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.theme.EtaHue
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

private val EntrySide = 16.dp
private val EntryIcon = 32.dp
private val EntryIconGap = 12.dp

/** 引擎、可选 Root 与权限页的计数口径一致。 */
internal fun PermissionHealthUiState.missingCount() = items.count {
    it.id != "engine" && it.id != "root" && it.status != PermissionStatusUi.Available
}

@Composable
internal fun SettingsCategoryCard(categories: List<SettingsCategory>, permissions: PermissionHealthUiState,
    onNavigate: (AppRoute) -> Unit) = SettingsCategoryCard(categories, permissions, emptyMap(), onNavigate)

@Composable
internal fun SettingsCategoryCard(categories: List<SettingsCategory>, permissions: PermissionHealthUiState,
    values: Map<SettingsCategory, String>, onNavigate: (AppRoute) -> Unit) {
    EtaListGroup {
        categories.forEach { category ->
            val pending = if (category == SettingsCategory.Permissions) permissions.missingCount() else 0
            val value = values[category] ?: stringResource(category.summary)
            val title = stringResource(category.title)
            val colors = EtaTheme.colors
            val valueColor = if (pending > 0) colors.attentionText else colors.textSecondary
            BoxWithConstraints(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                onNavigate(category.direct ?: AppRoute.SettingsCategory(category.name))
            }.padding(horizontal = EntrySide)) {
                val stack = maxWidth < 288.dp || LocalDensity.current.fontScale > 1.3f
                val limit = maxWidth * .42f
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    EtaHueTile(category.icon, category.hue, size = EntryIcon)
                    Spacer(Modifier.width(EntryIconGap))
                    // 名称和右边的值共用一条基线；两者先成一组，再和图标居中。直接在外层行里对基线，文字会比图标高出一截。
                    if (stack) Column(Modifier.weight(1f)) {
                        Text(title, style = EtaTheme.type.rowTitle, color = colors.textPrimary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(value, style = EtaTheme.type.footnote, color = valueColor,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else Row(Modifier.weight(1f)) {
                        Text(title, Modifier.weight(1f).alignByBaseline(), style = EtaTheme.type.rowTitle, color = colors.textPrimary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(value, Modifier.alignByBaseline().padding(start = 8.dp).widthIn(max = limit),
                            style = EtaTheme.type.footnote, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** 设置首页的一行入口：彩色底块图标 + 标题 + 一句说明 + 箭头。 */
@Composable
internal fun SettingsEntryRow(title: String, summary: String?, icon: ImageVector, hue: EtaHue, onClick: () -> Unit, attention: Boolean = false) {
    val colors = EtaTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = EntrySide, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        EtaHueTile(icon, hue, size = EntryIcon)
        Spacer(Modifier.width(EntryIconGap))
        Column(Modifier.weight(1f)) {
            Text(title, style = EtaTheme.type.rowTitle, color = colors.textPrimary)
            if (!summary.isNullOrBlank() && summary != title) Text(summary, Modifier.padding(top = 2.dp), style = EtaTheme.type.footnote,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (attention) colors.attentionText else colors.textSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Icon(EtaSymbols.ChevronRight, null, Modifier.preferenceTrailingGlyph().graphicsLayer { scaleX = if (rtl) -1f else 1f }, tint = colors.textTertiary)
    }
}

/** 入口行之间的分隔线：和标题左对齐（与分类行共用栏位）。 */
@Composable
internal fun SettingsEntryDivider() {
    HorizontalDivider(Modifier.padding(start = EntrySide + EntryIcon + EntryIconGap, end = EntrySide), thickness = 0.33.dp, color = EtaTheme.colors.outline)
}
