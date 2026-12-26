package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReferencePanel42Test {
    @Test @Config(qualifiers = "zh-rCN-w360dp-h800dp-xhdpi") fun small() = render(360)
    @Test @Config(qualifiers = "zh-rCN-w411dp-h890dp-xhdpi") fun phone() = render(411)
    @Test @Config(qualifiers = "zh-rCN-w840dp-h1024dp-xhdpi") fun tablet() = render(840)

    private fun render(width: Int) {
        val examples = listOf(
            ChatCommand(ChatCommandKind.File, "f1", "春季露营清单.xlsx"),
            ChatCommand(ChatCommandKind.Conversation, "c1", "周末计划与出发时间"),
            ChatCommand(ChatCommandKind.Memory, "m1", "习惯坐靠窗的位置"),
            ChatCommand(ChatCommandKind.Mcp, "s1", "天气预报"),
        )
        for (dark in listOf(false, true)) for (scale in listOf(1f, 2f)) {
            var chosen: ChatCommand? = null
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(controller.get(), dark = dark, fontScale = scale, blur = false) {
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    ChatCommandPanel(ChatCommandMenu(examples, 0, {}, { chosen = it }, {}, references = true))
                }
            }
            try {
                panel.advance(35)
                val row = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "chat-reference-file" }
                val spoken = row.config[SemanticsProperties.ContentDescription].joinToString()
                assertTrue(spoken.contains(examples[0].name))
                assertTrue(spoken.contains(controller.get().getString(ChatCommandKind.File.label)))
                assertTrue(row.boundsInRoot.height > 0f)
                panel.capture("42-ref-$width-${if (dark) "dark" else "light"}-${scale.toInt()}")
                panel.click(row)
                panel.advance(2)
                assertEquals(examples[0], chosen)
            } finally {
                panel.close()
                controller.pause().stop().destroy()
            }
        }
    }
}
