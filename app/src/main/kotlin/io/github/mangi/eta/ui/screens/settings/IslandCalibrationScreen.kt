package io.github.mangi.eta.ui.screens.settings

import androidx.compose.foundation.layout.BoxScope
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.overlay.CameraHole
import io.github.mangi.eta.agent.overlay.CameraHoles
import io.github.mangi.eta.agent.overlay.CapsulePlacement
import io.github.mangi.eta.agent.overlay.CapsuleRing
import io.github.mangi.eta.agent.overlay.IslandCopy
import io.github.mangi.eta.agent.overlay.IslandPlan
import io.github.mangi.eta.agent.overlay.TaskIsland
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupFooter
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.EtaStepper
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal const val ISLAND_AIM_TAG = "island_aim"
internal const val ISLAND_PAD_TAG = "island_pad"
internal const val ISLAND_PREVIEW_TAG = "island_preview"

/**
 * 校正摄像头位置（2026122206，用户要求）：把圆圈对准摄像头，灵动岛就会正好空出它，字不会被挡住。
 *
 * 圆圈就画在屏幕上摄像头那里。手指按在摄像头上会挡住自己，所以在下面的区域里拖，圆圈按四分之一的速度跟着走；
 * 最后差一点点用箭头，一次一个像素。「看效果」换成真的岛，用的就是悬浮窗那份界面。
 * 每动一下就存，没有单独的保存按钮；折叠屏的两块屏、横竖屏各记各的。
 */
@Composable
internal fun IslandCalibrationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    // 折叠、旋转后换成那块屏幕自己的位置。
    val configuration = LocalConfiguration.current
    val screen = remember(configuration) { CameraHoles.screen(context) } ?: return
    val automatic = remember(screen) { CameraHoles.detected(context, screen) }
    var corrected by remember(screen) { mutableStateOf(CameraHoles.corrected(screen)) }
    val hole = corrected ?: automatic ?: remember(screen) { CameraHoles.automatic(context, screen) } ?: CameraHole.guess(screen.size, density)
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val statusBar = remember(configuration) { CapsulePlacement.statusBarHeight(context.getSystemService(WindowManager::class.java), density) }
    val covered = AgentAccessibilityService.current() == null && HarmonyContainer.active(context)
    val plan = remember(hole, screen, statusBar, covered) {
        IslandPlan.of(hole, screen.size.width, density, statusBar, covered)
    }
    // 看过这一页就不在卡片里再提醒校正了；觉得自动识别的就挺准的人不必非动一下。
    LaunchedEffect(screen) { Prefs.setCameraHoleChecked(screen.key) }

    fun save(next: CameraHole) {
        val diameter = next.width.coerceIn((10 * density).roundToInt(), (60 * density).roundToInt())
        val kept = next.copy(width = diameter, height = if (next.width == next.height) diameter else next.height,
            centerX = next.centerX.coerceIn(diameter / 2, screen.size.width - diameter / 2),
            centerY = next.centerY.coerceIn(diameter / 2, (80 * density).roundToInt()))
        corrected = kept
        CameraHoles.save(screen, kept)
    }

    // 圆圈和预览按整块屏幕的坐标画；页面不在屏幕左上角时（分屏）减掉它的位置。
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionOnScreen().round() }) {
        MiuixScaffoldPage(title = stringResource(R.string.island_calibrate_title), onBack = onBack) {
            item(key = "island_mode") {
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EtaSegmented(listOf(stringResource(R.string.island_calibrate_aim), stringResource(R.string.island_calibrate_preview)), mode, { mode = it })
                    Text(stringResource(when {
                        mode == 0 -> R.string.island_calibrate_aim_text
                        plan == null -> R.string.island_place_no_room
                        else -> R.string.island_calibrate_preview_text
                    }),
                        color = EtaTheme.colors.textSecondary, style = EtaTheme.type.subhead)
                }
            }
            item(key = "island_pad") {
                EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                    AimPad(hole) { x, y -> save(hole.copy(centerX = hole.centerX + x, centerY = hole.centerY + y)) }
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        EtaStepper(stringResource(R.string.island_calibrate_size), hole.width,
                            (10 * density).roundToInt()..(60 * density).roundToInt()) { next ->
                            // 圆心不动，两边各变一个像素，所以一次变两个。
                            val diameter = next + (next - hole.width)
                            save(hole.copy(width = diameter, height = diameter))
                        }
                    }
                }
            }
            item(key = "island_reset") {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    EtaButton(stringResource(R.string.island_calibrate_reset), { CameraHoles.save(screen, null); corrected = null },
                        Modifier.fillMaxWidth(), enabled = corrected != null)
                }
            }
            item(key = "island_note") {
                EtaPreferenceGroupFooter(stringResource(if (automatic == null) R.string.island_calibrate_note_manual else R.string.island_calibrate_note))
            }
        }
        // 卓易通里连校正时也按真实坐标画岛。瞄准环盖在它上面，校正中不展开卡片。
        if (plan != null && (mode != 0 || covered)) IslandPreview(plan, origin, interactive = mode != 0)
        if (mode == 0 || plan == null) AimRing(hole, origin)
    }
}

/** 拖动区：中间四个箭头一次挪一个像素，其余地方拖动时圆圈按四分之一的速度跟着走。 */
@Composable
private fun AimPad(hole: CameraHole, onMove: (Int, Int) -> Unit) {
    val move by rememberUpdatedState(onMove)
    val position = stringResource(R.string.island_calibrate_position, hole.centerX, hole.centerY)
    Box(
        Modifier.fillMaxWidth().padding(12.dp).height(208.dp).clip(EtaTheme.shapes.radiusMd).background(EtaTheme.colors.controlFill)
            .testTag(ISLAND_PAD_TAG).semantics { stateDescription = position }
            .pointerInput(Unit) {
                var rest = Offset.Zero
                detectDragGestures(onDragStart = { rest = Offset.Zero }) { change, amount ->
                    change.consume()
                    rest += amount / 4f
                    val x = rest.x.toInt()
                    val y = rest.y.toInt()
                    if (x != 0 || y != 0) { rest -= Offset(x.toFloat(), y.toFloat()); move(x, y) }
                }
            },
    ) {
        Arrow(EtaSymbols.KeyboardArrowUp, R.string.island_calibrate_up, Alignment.TopCenter) { move(0, -1) }
        Arrow(EtaSymbols.KeyboardArrowDown, R.string.island_calibrate_down, Alignment.BottomCenter) { move(0, 1) }
        Arrow(EtaSymbols.ChevronLeft, R.string.island_calibrate_left, Alignment.CenterStart) { move(-1, 0) }
        Arrow(EtaSymbols.ChevronRight, R.string.island_calibrate_right, Alignment.CenterEnd) { move(1, 0) }
        Text(stringResource(R.string.island_calibrate_drag), color = EtaTheme.colors.textSecondary, style = EtaTheme.type.footnote,
            textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(horizontal = 64.dp))
    }
}

@Composable
private fun BoxScope.Arrow(icon: ImageVector, label: Int, where: Alignment, onClick: () -> Unit) {
    EtaIconButton(onClick = onClick, modifier = Modifier.align(where).padding(4.dp)) {
        Icon(icon, stringResource(label), Modifier.size(22.dp), tint = EtaTheme.colors.textPrimary)
    }
}

/** 摄像头那里的圆圈和十字：深色模式下先垫一块浅色，不然黑孔和黑底分不清。 */
@Composable
private fun AimRing(hole: CameraHole, origin: IntOffset) {
    val colors = EtaTheme.colors
    Canvas(Modifier.fillMaxSize().testTag(ISLAND_AIM_TAG)) {
        val center = Offset(hole.centerX - origin.x.toFloat(), hole.centerY - origin.y.toFloat())
        val radius = maxOf(hole.width, hole.height) / 2f
        val thin = 1.5.dp.toPx()
        if (colors.isDark) drawCircle(colors.primaryButton, radius + 10.dp.toPx(), center)
        drawCircle(colors.brand, radius + thin / 2, center, style = Stroke(thin))
        val from = radius + 3.dp.toPx()
        val to = radius + 9.dp.toPx()
        for (step in listOf(Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f)))
            drawLine(colors.brand, center + step * from, center + step * to, thin, StrokeCap.Round)
    }
}

/** 真的岛：点一下能展开，看看卡片里的字和按钮是不是都躲开了摄像头。 */
@Composable
private fun IslandPreview(plan: IslandPlan, origin: IntOffset, interactive: Boolean) {
    var expanded by remember(interactive) { mutableStateOf(false) }
    val paw: Painter = painterResource(R.drawable.ic_notification)
    val title = stringResource(R.string.island_preview_title)
    val step = stringResource(R.string.island_preview_step)
    Box(Modifier.layout { measurable, constraints ->
        val placed = measurable.measure(Constraints(minWidth = plan.cardWidth, maxWidth = plan.cardWidth, maxHeight = constraints.maxHeight))
        layout(constraints.maxWidth, placed.height) { placed.place(plan.windowCenterX - plan.cardWidth / 2 - origin.x, plan.top - origin.y) }
    }) {
        TaskIsland(plan, remember(title, step) { IslandCopy("2/5", step, title, step) }, expanded, attention = false,
            description = title, tag = ISLAND_PREVIEW_TAG, ring = { CapsuleRing(TaskVisualStatus.Running, 0.4f, paw) },
            onToggleExpanded = { if (interactive) expanded = !expanded }, onLineShown = {}, onCollapsedSettled = {}, onExpandedHeight = {}) {
            Text(stringResource(R.string.island_preview_body), color = EtaTheme.colors.textSecondary, style = EtaTheme.type.footnote,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        }
    }
}
