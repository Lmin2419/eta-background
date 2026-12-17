package io.github.mangi.eta.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows

/** 浮动玻璃控件的投影外扩量：给 graphicsLayer 留出阴影的绘制空间，避免阴影被裁掉。 */
@Composable
internal fun rememberGlassShadowOutsets(shadow: GlassShadow = GlassShadows.Regular): LayerOutsets =
    remember(shadow) {
        val reach = (shadow.radius / GlassDefaults.SourceDensity).dp
        val offsetX = (shadow.offsetX / GlassDefaults.SourceDensity).dp
        val offsetY = (shadow.offsetY / GlassDefaults.SourceDensity).dp
        LayerOutsets(
            left = (reach - offsetX).coerceAtLeast(0.dp),
            top = (reach - offsetY).coerceAtLeast(0.dp),
            right = (reach + offsetX).coerceAtLeast(0.dp),
            bottom = (reach + offsetY).coerceAtLeast(0.dp),
        )
    }
