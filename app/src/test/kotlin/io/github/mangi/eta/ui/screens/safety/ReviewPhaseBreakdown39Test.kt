package io.github.mangi.eta.ui.screens.safety

import android.app.Application
import androidx.activity.ComponentActivity
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReviewPhaseBreakdown39Test {
    private fun fixture() = JSONObject().put("observe", 150).put("model", 650).put("action", 760)
        .put("wait", 320).put("recheck", 70)

    @Test fun validatesOnlyBoundedIntegerDurations() {
        assertEquals(listOf(150L,650L,760L,320L,70L), ReviewPhases39.parse(fixture().put("unknown", "ignored")))
        for (bad in listOf(-1, "1", 1.5, 86_400_001)) {
            assertNull(ReviewPhases39.parse(fixture().put("observe", bad)))
        }
        assertNull(ReviewPhases39.parse(fixture().apply { remove("model") }))
        assertNull(ReviewPhases39.parse(fixture().put("observe", 86_400_000)))
    }

    @Test fun actualLightAndDark() {
        render(false, 1f, "light")
        render(true, 1f, "dark")
    }

    @Test @Config(qualifiers = "zh-rCN-w250dp-h680dp-mdpi")
    fun narrowLargeText() = render(false, 2f, "cover-font200")

    private fun render(dark: Boolean, scale: Float, name: String) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        try {
            val panel = Stage3TestPanel(host.get(), dark, scale) { ReviewPhaseBreakdown39(fixture(), 2500) }
            try {
                panel.advance(6)
                assertTrue(panel.nodes().isNotEmpty())
                panel.capture("review-phase39/$name")
            } finally { panel.close() }
        } finally { host.pause().stop().destroy() }
    }
}
