package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaHue
import top.yukonga.miuix.kmp.basic.Icon

/** 入口图标：同色相的浅底圆角方块 + 实心图形（32 号方案第 3 节）。圆角、图形大小都按底块的比例走。 */
@Composable
internal fun EtaHueTile(icon: ImageVector, hue: EtaHue, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(modifier.size(size).background(hue.soft, RoundedCornerShape(size * 0.3f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.58f), tint = hue.ink)
    }
}
