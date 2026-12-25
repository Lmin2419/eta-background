package io.github.mangi.eta.ui.components

import android.app.Application
import android.view.PixelCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.coui.*
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w1580dp-h1540dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ControlGallery38Test {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    @Test fun bothAppearances() {
        for (night in listOf(false, true)) {
            val shot = DeviceModeScreens.capture("controls38-$night", dark = night, deviceMode = false) {
                val c = EtaTheme.colors
                Column(Modifier.fillMaxSize().background(c.groupedCanvas).padding(16.dp)) {
                    Text("常用控件", color = c.textPrimary, style = EtaTheme.type.title1)
                    GalleryRow("", 60.dp) { Text(it.title, color = c.textSecondary, style = EtaTheme.type.headline) }
                    GalleryRow("输入框", 104.dp) { state ->
                        Column {
                            EtaTextField(if (state == State.Error) "" else "周五出发", {}, enabled = state.active,
                                label = "时间", modifier = Modifier.fillMaxWidth().press(state))
                            if (state.status != null) Text(if (state == State.Error) "请填写出发时间" else state.status,
                                style = EtaTheme.type.footnote, color = state.ink)
                        }
                    }
                    GalleryRow("按钮", 84.dp) { state ->
                        val source = state.buttonSource()
                        EtaButton(if (state == State.Error) "重试" else "保存", {},
                            enabled = state != State.Disabled, interactionSource = source,
                            kind = if (state == State.Error) EtaButtonKind.Ghost else EtaButtonKind.Primary,
                            loading = state == State.Busy)
                    }
                    GalleryRow("开关", 78.dp) { state ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).press(state),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(state.status ?: "到站提醒", Modifier.weight(1f), color = state.ink)
                            EtaSwitch(state != State.Error, {}, enabled = state.active)
                        }
                    }
                    GalleryRow("分段", 92.dp) { state ->
                        EtaSegmented(listOf("全部", state.status ?: "未读"), 0, {}, Modifier.press(state), state.active)
                    }
                    GalleryRow("滑块", 160.dp) { state ->
                        Column {
                            EtaEffortSlider(listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
                                ReasoningEffort.MEDIUM, {}, Modifier.press(state), state.active)
                            if (state.status != null) Text(state.status, color = state.ink, style = EtaTheme.type.footnote)
                        }
                    }
                    GalleryRow("提示条", 94.dp) { state ->
                        EtaToast(state.status ?: "已保存", {}, Modifier.press(state),
                            actionLabel = if (state.active) "查看" else null, onAction = {})
                    }
                    GalleryRow("菜单", 180.dp) { state ->
                        var anchor by remember { mutableStateOf(Rect.Zero) }
                        Box(Modifier.fillMaxSize().onGloballyPositioned {
                            val b = it.boundsInWindow()
                            anchor = Rect(b.left + 42f, b.top + 8f, b.left + 86f, b.top + 32f)
                        }) {
                            EtaMenuPanel(true, anchor, false, false, {}, replay = { 1f }) {
                                EtaButton(state.status ?: "查看详情", {}, Modifier.fillMaxWidth().press(state),
                                    enabled = state.active, kind = EtaButtonKind.Ghost)
                                EtaButton("关闭", {}, Modifier.fillMaxWidth(), kind = EtaButtonKind.Ghost)
                            }
                        }
                    }
                    GalleryRow("面板", 230.dp) { state ->
                        Scaffold(Modifier.fillMaxSize().clip(EtaTheme.shapes.radiusLg)) {
                            EtaSheet(true, title = "提醒", renderInRootScaffold = false, onDismissRequest = {}) {
                                EtaButton(state.status ?: "提前十分钟", {}, Modifier.fillMaxWidth().press(state),
                                    enabled = state.active)
                            }
                        }
                    }
                    GalleryRow("对话框", 286.dp) { state ->
                        CompositionLocalProvider(LocalEtaModalInRoot provides false) {
                            Scaffold(Modifier.fillMaxSize().clip(EtaTheme.shapes.radiusLg)) {
                                EtaCouiDialog(true, "出行提醒", state.status ?: "要保存到本机吗？", {}, null) {
                                    EtaButton("确定", {}, Modifier.fillMaxWidth(), interactionSource = state.buttonSource(),
                                        enabled = state.active, kind = EtaButtonKind.Primary)
                                }
                            }
                        }
                    }
                }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
            assertTrue(shot.ink > 1000)
            shot.bitmap.recycle()
        }
    }

    @Composable
    private fun GalleryRow(name: String, height: Dp, content: @Composable (State) -> Unit) {
        Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.width(84.dp), color = EtaTheme.colors.textSecondary)
            for (state in State.entries) {
                Box(Modifier.weight(1f).padding(8.dp), contentAlignment = Alignment.Center) { content(state) }
            }
        }
    }

    /** Where a control has no native error/loading state, show the message or lock the action. */
    private enum class State(val title: String, val status: String? = null) {
        Rest("平时"), Down("按下"), Disabled("禁用"), Error("出错", "未保存"), Busy("加载中", "正在保存");
        val active get() = this != Disabled && this != Busy
        val ink @Composable get() = if (this == Error) EtaTheme.colors.dangerText else EtaTheme.colors.textPrimary

        @Composable
        fun buttonSource(): MutableInteractionSource {
            val source = remember { MutableInteractionSource() }
            if (this == Down) LaunchedEffect(source) {
                // Give the clickable a frame to subscribe before pressing.
                withFrameNanos { }
                source.emit(PressInteraction.Press(Offset.Zero))
            }
            return source
        }
    }

    @Composable
    private fun Modifier.press(state: State): Modifier = if (state != State.Down) this
        else background(EtaTheme.colors.pressed, EtaTheme.shapes.radiusLg)
}
