package io.github.mangi.eta.agent.accessibility

import android.app.Application
import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import io.github.mangi.eta.agent.device.ScrollDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ScrollTargetPolicyTest {
    @Test fun verticalListInsideHorizontalPagerReceivesTheScroll() {
        val pager = node("ViewPager", AccessibilityAction.ACTION_SCROLL_RIGHT)
        val list = node("RecyclerView", AccessibilityAction.ACTION_SCROLL_DOWN)
        shadowOf(pager).addChild(list)
        val target = ScrollTargetPolicy.findBestScrollableNode(pager, ScrollDirection.DOWN, maxDepth = 24) {
            Rect(0, 0, 600, 800)
        }
        assertEquals("RecyclerView", target.className.toString())
        assertNull(ScrollTargetPolicy.chooseScrollMethod(pager, ScrollDirection.DOWN))
    }

    @Test fun directionSpecificActionTakesPriorityOverPageAndGenericActions() {
        val target = node("RecyclerView", AccessibilityAction.ACTION_SCROLL_IN_DIRECTION)
        target.addAction(AccessibilityAction.ACTION_PAGE_DOWN)
        target.addAction(AccessibilityAction.ACTION_SCROLL_DOWN)
        val down = ScrollTargetPolicy.chooseScrollMethod(target, ScrollDirection.DOWN)
        assertEquals(AccessibilityAction.ACTION_SCROLL_DOWN.id, down?.actionId)
        val up = ScrollTargetPolicy.chooseScrollMethod(target, ScrollDirection.UP)
        assertEquals(AccessibilityAction.ACTION_SCROLL_IN_DIRECTION.id, up?.actionId)
        assertEquals(View.FOCUS_UP, up?.args?.getInt(AccessibilityNodeInfo.ACTION_ARGUMENT_DIRECTION_INT))
    }

    private fun node(name: String, action: AccessibilityAction) = AccessibilityNodeInfo.obtain().apply {
        className = name
        isVisibleToUser = true
        isEnabled = true
        addAction(action)
    }
}
