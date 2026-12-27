package io.github.mangi.eta.ui.components

import kotlinx.coroutines.CancellationException
import android.app.ActivityManager
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaThemeShift
import io.github.mangi.eta.ui.theme.LocalEtaThemeShift
import kotlin.math.hypot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.DropdownItem

private val LocalModePage = staticCompositionLocalOf<ModePage?> { null }

/** 只允许外观设置的列表页使用，不包含窗口、菜单、其他页面或对话。 */
private class PageFrame(val center: Offset, val dark: Boolean) {
    val recorded = CompletableDeferred<Unit>()
    var image: ImageBitmap? = null
    var complete by mutableStateOf(false)
}

private class ModePage(private val shift: EtaThemeShift?) {
    var origin = Offset.Zero
    var size = IntSize.Zero
    var draft by mutableStateOf<PageFrame?>(null)
    var previous by mutableStateOf<PageFrame?>(null)
    var selection by mutableStateOf<EtaThemeShift.Selection?>(null)

    fun clear() {
        if (shift?.pending === selection) shift?.pending = null
        draft = null
        previous = null
        selection = null
    }

    fun open(center: Offset, dark: Boolean) {
        clear()
        // 大屏旧图最高约 16 MiB。超过预算时和慢设备一样走调色板渐变。
        if (size.width.toLong() * size.height in 1L..4_194_304L) draft = PageFrame(center - origin, dark)
    }

    fun select(mode: AppearanceThemeMode, dark: Boolean) {
        previous = draft?.takeIf { it.image != null && it.dark == dark }
        draft = null
        selection = EtaThemeShift.Selection(mode, reveal = previous != null)
        shift?.pending = selection
    }
}

/** 在菜单打开时仅记录一帧，避免把会跟着下次重绘更新的子图层当成旧画面。 */
@Composable
private fun Modifier.recordModePage(frame: PageFrame?): Modifier {
    if (frame == null || frame.complete) return this
    val layer = rememberGraphicsLayer()
    trackRenderSource("外观设置切换", layer)
    LaunchedEffect(frame, layer) {
        frame.recorded.await()
        try {
            frame.image = layer.toImageBitmap()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 设备不支持读取图层时，让调色板直接渐变。
        } finally {
            frame.complete = true
        }
    }
    return drawWithContent {
        if (frame.recorded.isCompleted) {
            drawContent()
        } else {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
            frame.recorded.complete(Unit)
        }
    }
}

internal fun Modifier.revealThemePage(image: ImageBitmap, center: Offset, progress: () -> Float): Modifier =
    drawWithCache {
        val radius = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y))
        val mask = Path()
        onDrawWithContent {
            drawContent()
            val p = progress()
            if (p < 1f && image.width == size.width.toInt() && image.height == size.height.toInt()) {
                if (p <= 0f) drawImage(image) else {
                    mask.reset()
                    mask.addOval(Rect(center, radius * p))
                    clipPath(mask, ClipOp.Difference) { drawImage(image) }
                }
            }
        }
    }

@Composable
internal fun EtaThemeModePage(content: @Composable () -> Unit) {
    val shift = LocalEtaThemeShift.current
    val page = remember(shift) { ModePage(shift) }
    val motion = EtaTheme.motion
    val colors = EtaTheme.colors
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycle == Lifecycle.State.RESUMED
    val fast = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == false }
    val allow = foreground && fast && LocalView.current.isHardwareAccelerated && !motion.reduceMotion && !colors.increasedContrast
    DisposableEffect(page, foreground) { onDispose { page.clear() } }
    val selection = page.selection
    val old = page.previous
    val progress = remember(selection) { Animatable(0f) }
    val reveal = old != null && old.dark != colors.isDark && allow
    if (selection != null) LaunchedEffect(page, selection, reveal, motion) {
        if (reveal) {
            progress.animateTo(1f, tween(motion.long, easing = motion.standard))
        } else {
            // 跟随系统有时要等 uiMode 回调。颜色没变也要及时放掉旧帧和选择位置。
            delay((motion.medium + motion.long).toLong())
        }
        if (page.selection === selection) page.clear()
    }
    val snapshot = old?.image
    val cover = if (reveal && old != null && snapshot != null)
        Modifier.revealThemePage(snapshot, old.center) { progress.value } else Modifier
    CompositionLocalProvider(LocalModePage provides page) {
        Box(Modifier.fillMaxSize().onGloballyPositioned {
            if (page.size != it.size) page.clear()
            page.size = it.size
            page.origin = it.positionInWindow()
        }.recordModePage(if (allow) page.draft else null).then(cover)) {
            content()
        }
    }
}

@Composable
internal fun EtaThemeModePreference(selectedIndex: Int, onSelectedIndexChange: (Int) -> Unit) {
    val page = LocalModePage.current
    val dark = EtaTheme.colors.isDark
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    EtaDropdownPreference(
        title = stringResource(R.string.appearance_theme_mode),
        items = listOf(
            R.string.appearance_theme_system,
            R.string.appearance_theme_light,
            R.string.appearance_theme_dark,
        ).map { DropdownItem(text = stringResource(it)) },
        selectedIndex = selectedIndex,
        useWindow = false,
        onMenuAnchor = { bounds ->
            if (bounds != null && power?.isPowerSaveMode != true) page?.open(bounds.center, dark)
            else page?.draft = null
        },
        onSelectedIndexChange = { index ->
            if (index != selectedIndex) page?.select(AppearanceThemeMode.entries[index], dark)
            onSelectedIndexChange(index)
        },
    )
}
