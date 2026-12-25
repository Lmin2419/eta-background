package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import io.github.mangi.eta.ui.app.DeviceModeScreens
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w250dp-h714dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FileNames38Test {
    @Test fun longFileUsesMiddleEllipsisAndKeepsFullLabelForAccessibility() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val name = "计划书".repeat(20) + ".pdf"
        val title = "行程预览".repeat(15)
        val panel = Stage3TestPanel(controller.get(), blur = false) {
            Column {
                CardAttachmentRow(EtaSymbols.Description, name, fileName = true) {}
                CardAttachmentRow(EtaSymbols.Image, title, fileName = false) {}
            }
        }
        try {
            panel.advance(8)
            panel.capture("filename38")
            val layouts = mutableListOf<TextLayoutResult>()
            panel.nodes().forEach { it.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) }
            val file = layouts.first { it.layoutInput.text.text == name }
            assertEquals(TextOverflow.MiddleEllipsis, file.layoutInput.overflow)
            assertEquals(1, file.lineCount)
            assertTrue(file.isLineEllipsized(0))
            val caption = layouts.first { it.layoutInput.text.text == title }
            assertEquals(TextOverflow.Ellipsis, caption.layoutInput.overflow)
            assertEquals(2, caption.lineCount)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
