package io.github.mangi.eta.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
class PageHeadings38Test {
    @After fun finishComposeDisposal() = flushMainLooperAfterTest()

    @Test fun phone() = compareHeadings()
    @Test @Config(qualifiers = "zh-rCN-w250dp-h770dp-mdpi") fun cover() = compareHeadings()
    @Test @Config(qualifiers = "zh-rCN-w840dp-h900dp-mdpi") fun wide() = compareHeadings()
    @Test fun largePrint() = compareHeadings(2f)

    private fun compareHeadings(scale: Float = 1f) {
        val old = EtaCouiSupport.shaders
        EtaCouiSupport.shaders = false
        val owner = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var page by mutableIntStateOf(0)
        val titles = listOf("设置", "任务", "记忆", "用量", "技能")
        val panel = Stage3TestPanel(owner.get(), blur = false, fontScale = scale) {
            if (page in 1..2) FixedContentPage(titles[page], {}, actions = { Spacer(Modifier.size(44.dp)) }) {}
            else MiuixScaffoldPage(titles[page], {}) {}
        }
        try {
            val origins = titles.mapIndexed { index, text ->
                page = index
                panel.advance(32)
                val node = panel.nodes().filter { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
                }.maxBy { it.boundsInRoot.height }
                node.boundsInRoot.topLeft
            }
            origins.drop(1).forEach {
                assertEquals(origins.toString(), origins.first().x, it.x, 1f)
                assertEquals(origins.toString(), origins.first().y, it.y, 1f)
            }
        } finally {
            EtaCouiSupport.shaders = old
            panel.close()
            owner.pause().stop().destroy()
        }
    }
}
