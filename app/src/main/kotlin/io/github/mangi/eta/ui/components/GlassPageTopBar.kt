package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** 顶部控件（圆钮、标题胶囊）里的字最多放大到 1.3 倍：200% 字体时三个控件不挤、模型名不被截断。 */
internal const val ChromeMaxFontScale = 1.3f

/** 把字号放大倍数限制在 [max] 以内，给顶部这类空间固定的控件用；正文不受影响。 */
@Composable
internal fun CappedFontScale(max: Float = ChromeMaxFontScale, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= max) content()
    else CompositionLocalProvider(LocalDensity provides Density(density.density, max)) { content() }
}

/**
 * 二级整屏页（电脑会话、终端）的顶部，和手机对话同一个样子：左边返回圆钮，中间标题（可带一行小字，
 * [onTitle] 不为空时可点），右边 [trailing]。没有右侧按钮的页面传 [balanceTrailing]，右边留一个圆钮宽的空位让标题居中。
 * [opaque] 为真（终端）时自带一条实底；为假（电脑会话）时浮在消息上，由页面的 [ChatScrollEdge] 负责淡掉滑过来的正文。
 */
@Composable
internal fun GlassPageTopBar(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    onTitle: (() -> Unit)?,
    balanceTrailing: Boolean = false,
    opaque: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    CappedFontScale {
        Row(
            Modifier.fillMaxWidth()
                .then(if (opaque) Modifier.background(EtaTheme.colors.canvas) else Modifier)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .heightIn(min = 60.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircleIconButton(EtaSymbols.ChevronLeft, stringResource(R.string.action_back), onClick = rememberSinglePress(onBack))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.heightIn(min = 44.dp).widthIn(max = 300.dp).clip(EtaTheme.shapes.radiusMd)
                        .then(if (onTitle != null) Modifier.clickable(role = Role.Button, onClick = onTitle) else Modifier)
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(title, Modifier.semantics { heading() }, style = EtaTheme.type.topBarTitle,
                        color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!subtitle.isNullOrBlank()) Text(subtitle, style = EtaTheme.type.caption,
                        color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            trailing()
            if (balanceTrailing) Spacer(Modifier.size(io.github.mangi.eta.ui.app.hub.homeTouchHeight()))
        }
    }
}
