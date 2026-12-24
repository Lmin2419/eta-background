package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w360dp-h320dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GroupDragViewportTest {
    @Test fun deletingAndUndoingMidAnimationNeverDrawsTheRestOfAThousandRows() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val ids = (0 until 1000).toList().toMutableStateList()
        val paints = mutableSetOf<Int>()
        lateinit var list: androidx.compose.foundation.lazy.LazyListState
        val panel = Stage3TestPanel(activity.get(), reduceMotion = false) {
            list = rememberLazyListState()
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                items(ids, key = { it }) { id ->
                    Box(etaAnimateItem().fillMaxWidth().height(40.dp).drawWithContent {
                        paints += id
                        drawContent()
                    })
                }
            }
        }
        try {
            panel.advance(8)
            val frame = panel.bitmap()
            try {
                val visible = list.layoutInfo.visibleItemsInfo.map { it.key }
                assertTrue(visible.size in 2..9)
                repeat(10) { index ->
                    val id = ids.removeAt(1)
                    panel.advance(3)
                    panel.draw(frame)
                    if (index == 4) {
                        ids.add(1, id)
                        panel.advance(3)
                        panel.draw(frame)
                    }
                }
                panel.advance(60)
                panel.draw(frame)
                val settled = list.layoutInfo.visibleItemsInfo.map { it.key }
                assertEquals(ids.take(settled.size), settled)
                assertEquals(991, ids.size)
                assertTrue(paints.isNotEmpty())
                assertTrue("unexpected drawn rows $paints", paints.all { it in 0..(visible.size + 10) })
            } finally { frame.recycle() }
        } finally {
            panel.close()
            activity.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
