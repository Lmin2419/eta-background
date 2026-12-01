package io.github.mangi.eta.ui.components.glass

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/**
 * 按需录制整页的采样源（上游 4.0 `DemandSceneBackdrop`）：只有弹窗、菜单真的在取用时，
 * 根容器才挂上 `layerBackdrop` 录整页；平时列表滚动、页面转场不多录一遍整屏。
 * 第一次被取用时先画底色，同时通知宿主开始录，下一帧起就是真实的背后页面。
 */
@Stable
internal class EtaDemandSceneBackdrop(
    private val delegate: LayerBackdrop,
    private val fallbackColor: Color = Color.Transparent,
) : Backdrop {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastSampledNanos: Long = 0L

    @Volatile
    private var delegateAttached: Boolean = false

    var isActive by mutableStateOf(false)
        private set

    override val isCoordinatesDependent: Boolean
        get() = delegate.isCoordinatesDependent

    override val offsetResidualX: Float
        get() = delegate.offsetResidualX

    override val offsetResidualY: Float
        get() = delegate.offsetResidualY

    fun setDelegateAttached(attached: Boolean) {
        delegateAttached = attached
    }

    fun refreshIdleState(nowNanos: Long = System.nanoTime()) {
        if (isActive && nowNanos - lastSampledNanos > EtaGlassTokens.SceneIdleNanos) {
            isActive = false
        }
    }

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        lastSampledNanos = System.nanoTime()
        if (!isActive) {
            mainHandler.post { if (!isActive) isActive = true }
        }
        if (!delegateAttached) {
            if (fallbackColor.alpha > 0f) drawRect(fallbackColor)
            return
        }
        with(delegate) {
            drawBackdrop(density, coordinates, layerBlock, downscaleFactor)
        }
    }
}
