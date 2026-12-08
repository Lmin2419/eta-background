package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon

@Composable
internal fun ThemeAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = EtaTheme.colors.textPrimary) {
    Box(modifier.size(48.dp).clip(RoundedCornerShape(24.dp))
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(22.dp), tint = tint)
    }
}

/**
 * 三套主题首页共用的顶行（19 号方案）：左边标题，右边按钮**顺序固定**——搜索、语音（首页没有输入框时才有）、新对话。
 * [ink] 用于深色刊头（看板）上的字和图标。
 */
@Composable
internal fun ThemeHomeHeader(
    title: String?,
    onSearch: () -> Unit,
    onVoice: (() -> Unit)?,
    onNew: () -> Unit,
    modifier: Modifier = Modifier,
    ink: androidx.compose.ui.graphics.Color = EtaTheme.colors.textPrimary,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (title != null) {
            top.yukonga.miuix.kmp.basic.Text(title, Modifier.weight(1f).semantics { heading() }.padding(end = 8.dp),
                style = EtaTheme.type.largeTitle, color = ink, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        } else Spacer(Modifier.weight(1f))
        ThemeAction(androidx.compose.material.icons.Icons.Outlined.Search,
            androidx.compose.ui.res.stringResource(io.github.mangi.eta.R.string.conversation_search_hint), onSearch, tint = ink)
        if (onVoice != null) ThemeAction(androidx.compose.material.icons.Icons.Outlined.Mic,
            androidx.compose.ui.res.stringResource(io.github.mangi.eta.R.string.hub_compose_voice), onVoice, tint = ink)
        ThemeAction(androidx.compose.material.icons.Icons.Outlined.Add,
            androidx.compose.ui.res.stringResource(io.github.mangi.eta.R.string.eta_new_session), onNew, tint = ink)
    }
}

/** 首页列表区的小节标题，右侧可带「全部」入口。 */
@Composable
internal fun ThemeSectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        top.yukonga.miuix.kmp.basic.Text(title, Modifier.weight(1f).semantics { heading() }, style = EtaTheme.type.footnote,
            color = EtaTheme.colors.textSecondary)
        if (action != null && onAction != null) {
            top.yukonga.miuix.kmp.basic.Text(action, Modifier.clip(EtaTheme.shapes.radiusSm)
                .clickable(role = Role.Button, onClick = onAction).heightIn(min = 44.dp)
                .wrapContentHeight().padding(horizontal = 8.dp),
                style = EtaTheme.type.caption, color = EtaTheme.colors.accent)
        }
    }
}

/** 首页里的一行对话：标题、一行预览、时间；运行中的带状态环。长按弹和「全部对话」同一个菜单。 */
@Composable
internal fun ThemeConversationRow(item: io.github.mangi.eta.ui.model.ConversationSummaryUi, onOpen: (String) -> Unit) {
    val longPress = LocalThemeConversationLongPress.current
    val moreLabel = androidx.compose.ui.res.stringResource(io.github.mangi.eta.R.string.action_more)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(EtaTheme.shapes.radiusSm)
        .themeConversationClick(item, onOpen, longPress, moreLabel).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (item.isActiveRun) {
            io.github.mangi.eta.ui.components.StatusRing(io.github.mangi.eta.ui.model.TaskVisualStatus.Running, size = 16.dp)
            Spacer(Modifier.width(10.dp))
        }
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            top.yukonga.miuix.kmp.basic.Text(item.title, style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (item.preview.isNotBlank()) top.yukonga.miuix.kmp.basic.Text(item.preview, style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (item.timeLabel.isNotBlank()) top.yukonga.miuix.kmp.basic.Text(item.timeLabel, Modifier.padding(start = 8.dp),
            style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
    }
}
