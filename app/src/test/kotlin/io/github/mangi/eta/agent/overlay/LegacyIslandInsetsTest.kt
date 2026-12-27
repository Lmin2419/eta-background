package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.graphics.Region
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 调用安卓 11 框架的内边距分发，验证回调登记、更新和全屏让路。系统通知栏下拉另由模拟器验。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LegacyIslandInsetsTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun clockIsOutsideTheTouchableRegionEvenWithTheCardOpen() {
        assertTrue(LegacyIslandInsets.available(context))
        val host = View(context).apply {
            layoutParams = WindowManager.LayoutParams().apply { type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY }
        }
        val tree = host.viewTreeObserver
        val dispatch = tree.javaClass.declaredMethods.single { it.name == "dispatchOnComputeInternalInsets" }
            .apply { isAccessible = true }
        val type = dispatch.parameterTypes.single()
        fun region(): Region {
            val info = type.getConstructor().newInstance()
            dispatch.invoke(tree, info)
            assertEquals(type.getField("TOUCHABLE_INSETS_REGION").getInt(null),
                type.getDeclaredField("mTouchableInsets").apply { isAccessible = true }.getInt(info))
            return type.getField("touchableRegion").get(info) as Region
        }
        val island = IntRect(260, 0, 440, 72)
        val card = IntRect(6, 88, 694, 600)
        host.limitTouches(listOf(island))
        assertTrue(region().contains(350, 20))
        assertFalse(region().contains(42, 20))
        assertFalse(region().contains(42, 160))
        host.limitTouches(listOf(island.copy(bottom = 88), card))
        assertTrue(region().contains(350, 20))
        assertFalse(region().contains(42, 20))
        assertTrue(region().contains(42, 160))
        host.limitTouches(emptyList())
        assertTrue(region().isEmpty)
    }

    @Test fun whenInternalInsetsAreUnavailableOnlyTheRestWindowMovesToTheCamera() {
        val hole = CameraHole(236, 48, 52, 52)
        val plan = checkNotNull(IslandPlan.of(hole, 822, 2f, 96)).copy(compactWindow = true)
        val place = CapsulePlacement(plan, plan.windowCenterX - 411, plan.top)
        val narrow = place.forWindow(onCard = false)
        val width = plan.windowSize(context, CapsuleLevel.Small, 800).width
        assertTrue(width < plan.cardWidth / 2)
        assertFalse(checkNotNull(narrow.island).covered)
        assertEquals(0, checkNotNull(narrow.island).holeX)
        assertEquals(hole.centerX, 411 + narrow.x)
        assertEquals(place, place.forWindow(onCard = true))
        assertEquals(hole.centerX, 411 + place.x + plan.holeX)
        assertTrue(plan.windowSize(context, CapsuleLevel.Card, 800).width >= plan.cardWidth)
    }
}
