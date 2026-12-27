package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults

/** A section for short lists. Long lists continue to use lazy EtaPreferenceGroupItem rows. */
@Composable
internal fun EtaListGroup(
    modifier: Modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding).padding(bottom = EtaPreferenceDefaults.GroupSpacing),
    title: String? = null,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    colors: CardColors = CardDefaults.defaultColors(),
    animateSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        title?.let { EtaPreferenceGroupTitle(it) }
        EtaCard(if (animateSize) modifier.etaAnimateGroupSize() else modifier, insideMargin, colors, content)
    }
}

/**
 * 20 号方案 20.3：卡片里一条条排的短列表（定时任务、技能）增删一行时，卡片高度跟着平滑变化，
 * 不是瞬间跳。关掉系统动画时直接变。
 */
@Composable
internal fun Modifier.etaAnimateGroupSize(): Modifier {
    val motion = EtaTheme.motion
    return if (motion.reduceMotion) this else this.animateContentSize(motion.follow())
}
