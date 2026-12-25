package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w250dp-h800dp-mdpi", application = Application::class)
class SkeletonLayout38Test {
    @After fun finishComposeDisposal() = flushMainLooperAfterTest()

    @Test fun compact() = compare(1f)
    @Test fun largeType() = compare(2f)
    private fun compare(scale: Float) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(activity.get(), fontScale = scale, blur = false) {
            Column {
                Box(Modifier.testTag("loading")) { EtaListSkeleton(rows = 2) }
                Column(Modifier.testTag("loaded")) {
                    repeat(2) { i ->
                        EtaPreferenceGroupItem(isFirst = i == 0, isLast = i == 1) {
                            EtaPreference(title = "示例", summary = "记录")
                        }
                    }
                }
            }
        }
        try {
            panel.advance(12)
            fun height(tag: String) = panel.nodes().single {
                it.config.getOrNull(SemanticsProperties.TestTag) == tag
            }.boundsInRoot.height
            assertEquals(height("loaded"), height("loading"), 1f)
        } finally {
            panel.close()
            activity.pause().stop().destroy()
        }
    }
}
