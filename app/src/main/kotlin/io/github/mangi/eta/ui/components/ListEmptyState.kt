package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun ListEmptyState(title: String, modifier: Modifier = Modifier, summary: String? = null,
    icon: ImageVector? = null, action: (@Composable () -> Unit)? = null, tint: Color = EtaTheme.colors.tileSlate) {
    val colors = EtaTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null && (icon == EtaSymbols.Error || icon == EtaSymbols.CloudOff)) {
            EtaHueTile(icon, io.github.mangi.eta.ui.theme.EtaHue.Slate, size = 64.dp)
        } else {
            EmptyFootprints(emptyPose(icon))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = EtaTheme.type.headline, color = colors.textPrimary, textAlign = TextAlign.Center)
        summary?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = EtaTheme.type.subhead, color = colors.textSecondary, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        action?.let { Spacer(Modifier.height(20.dp)); it() }
    }
}

/** 同一对脚印，朝向跟随用户下一步，不额外加插画或持续动画。 */
internal enum class EmptyPose { Search, Work, File, Connect, Quiet }

internal fun emptyPose(icon: ImageVector?): EmptyPose = when (icon) {
    EtaSymbols.Search, EtaSymbols.SearchOff -> EmptyPose.Search
    EtaSymbols.Bookmark, EtaSymbols.Schedule, EtaSymbols.TaskAlt, EtaSymbols.InsightsFilled -> EmptyPose.Work
    EtaSymbols.FolderOpen, EtaSymbols.FolderZip, EtaSymbols.Image -> EmptyPose.File
    EtaSymbols.Hub, EtaSymbols.Terminal, EtaSymbols.Computer -> EmptyPose.Connect
    else -> EmptyPose.Quiet
}

@Composable
private fun EmptyFootprints(pose: EmptyPose) {
    val paw = androidx.compose.runtime.remember { PawPose() }
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        @Composable fun printAt(x: Int, y: Int, angle: Float) {
            EtaPaw(paw, Modifier.offset(x.dp, y.dp).size(26.dp).rotate(angle))
        }
        when (pose) {
            EmptyPose.Search -> {
                printAt(-13, 7, -40f)
                printAt(11, -8, 25f)
            }
            EmptyPose.Work -> {
                printAt(-10, 13, 12f)
                printAt(10, -13, 20f)
            }
            EmptyPose.File -> {
                printAt(-14, 0, -10f)
                printAt(14, 0, 10f)
            }
            EmptyPose.Connect -> {
                printAt(-14, 0, 40f)
                printAt(14, 0, -40f)
            }
            EmptyPose.Quiet -> EtaPaw(paw, Modifier.size(36.dp))
        }
    }
}
