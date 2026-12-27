package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.coui.EtaPageRecordingDemand
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.coui.recordBackdropWhen
import top.yukonga.miuix.kmp.basic.Scaffold

/**
 * 全窗口宿主：页面内容 → 浮层（小窗、玻璃窗口）→ 提示条，三层都在同一棵 Compose 树里，
 * 浮层和提示条因此能对背后的整页内容做真实模糊。玻璃窗口打开时，背后的页面缩到 0.94、
 * 圆角 28、盖一层 18% 的黑（由窗口的展开进度驱动）。
 */
@Composable
internal fun EtaAppOverlayHost(content: @Composable () -> Unit) {
    Scaffold(Modifier.fillMaxSize(), contentWindowInsets = WindowInsets(0.dp)) {
        val appBackdrop = trackRenderSource("应用浮层(Miuix)", rememberEtaGlassBackdrop())
        val overlay = remember { EtaOverlayController() }
        // 15 号方案第 0 期：整窗内容只在浮层（小窗、玻璃窗口）或玻璃提示条在用时才录，平时不多录一遍整屏。
        val appDemand = remember { EtaPageRecordingDemand() }
        val glassDemand = remember(appBackdrop) { appBackdrop?.let { EtaGlassDemand(it, appDemand) } }
        val reduceMotion = EtaTheme.motion.reduceMotion
        CompositionLocalProvider(
            LocalEtaOverlay provides overlay,
            LocalEtaAppBackdrop provides appBackdrop,
            LocalEtaGlassDemand provides glassDemand,
        ) {
            Box(Modifier.fillMaxSize()
                .onGloballyPositioned { overlay.origin = it.positionInWindow() }) {
                Box(Modifier.fillMaxSize()
                    .graphicsLayer {
                        val p = overlay.windowProgress.coerceIn(0f, 1f)
                        if (p > 0f && !reduceMotion) {
                            val s = 1f - 0.06f * p
                            scaleX = s; scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            shape = RoundedCornerShape((28 * p).dp)
                            clip = true
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        val p = overlay.windowProgress.coerceIn(0f, 1f)
                        if (p > 0f) drawRect(Color.Black.copy(alpha = 0.18f * p))
                    }
                    .then(if (appBackdrop != null) {
                        Modifier.recordBackdropWhen(appBackdrop) { overlay.entries.isNotEmpty() || appDemand.users > 0 }
                    } else Modifier)) {
                    // 聊天图片点开后原位放大到全屏（上游 3.4.2 的查看器），覆盖在所有页面之上。
                    ChatImagePreviewHost { content() }
                }
                EtaOverlayLayer(overlay, appBackdrop)
                // 全局提示条：顶部玻璃小胶囊，避开状态栏（23 号第 5.3 节）。
                CompositionLocalProvider(LocalEtaGlassBackdrop provides appBackdrop) {
                    EtaToastHost(Modifier.align(Alignment.TopCenter)
                        .statusBarsPadding().padding(horizontal = 16.dp).padding(top = 8.dp))
                }
                val appearance = LocalAppearanceSettings.current
                if (appearance.renderDiagnosticsEnabled) RenderDiagnosticsOverlay(appearance.blurEnabled,
                    Modifier.align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars).padding(top = 62.dp))
            }
        }
    }
}
