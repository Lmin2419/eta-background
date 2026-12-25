package io.github.mangi.eta.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.mangi.eta.ui.components.EtaPreferenceTheme
import io.github.mangi.eta.ui.components.coui.EtaCouiScaffold
import io.github.mangi.eta.ui.layout.horizontalCutoutPadding
import io.github.mangi.eta.ui.theme.EtaTheme

/**
 * 内容各自滚动的页面（分段列表、文档编辑区）。沿用列表页的标题、返回钮和宽屏边距，
 * 分段固定在标题下方，滚动交给选中的那一栏。键盘起来时给正文让出大标题的高度。
 */
@Composable
internal fun FixedContentPage(
    title: String,
    onBack: () -> Unit,
    compact: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    EtaPreferenceTheme {
        EtaCouiScaffold(
            title = title,
            onBack = onBack,
            modifier = Modifier,
            containerColor = EtaTheme.colors.groupedPageBackground,
            compact = compact,
            canScroll = { false },
            actions = actions,
        ) { padding, _, side ->
            Box(Modifier.fillMaxSize().horizontalCutoutPadding().navigationBarsPadding()
                .padding(horizontal = side).padding(top = padding.calculateTopPadding())) {
                content()
            }
        }
    }
}
