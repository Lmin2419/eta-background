package io.github.mangi.eta.agent.accessibility

import io.github.mangi.eta.testing.awaitUntil
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAccessibilityNodeInfo

/** 2026-12-22 真机反馈：AI 在读界面时，悬浮胶囊的动画停住不动。读节点不能占着主线程。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, shadows = [NodeReadingThreadTest.SlowNode::class])
class NodeReadingThreadTest {
    /** 读子节点时等待主线程完成至少 21 次回调。若错误地在主线程读，半秒超时会触发下方卡顿断言。 */
    @Implements(AccessibilityNodeInfo::class)
    class SlowNode : ShadowAccessibilityNodeInfo() {
        @Implementation override fun getChildCount(): Int {
            if (slow) {
                readOn = Thread.currentThread().name
                mainBeats.await(SLOW_MS, TimeUnit.MILLISECONDS)
            }
            return super.getChildCount()
        }
    }

    private companion object {
        const val SLOW_MS = 500L
        lateinit var mainBeats: CountDownLatch
        @Volatile var slow = false
        @Volatile var readOn: String? = null
    }

    @Test fun theMainThreadKeepsDrawingWhileASlowAppIsBeingRead() {
        val controller = Robolectric.buildService(AgentAccessibilityService::class.java).create()
        val main = Handler(Looper.getMainLooper())
        try {
            val service = controller.get()
            shadowOf(service).setRootInActiveWindow(AccessibilityNodeInfo.obtain().apply { packageName = "slow.app"; isVisibleToUser = true })
            var snapshot: AgentAccessibilityService.NodeSnapshot? = null
            mainBeats = CountDownLatch(21)
            readOn = null
            slow = true
            val caller = thread { snapshot = service.captureNodeSnapshot(30) }
            var beats = 0
            var longest = 0L
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            awaitUntil(deadline, { !caller.isAlive }) {
                main.post {
                    if (readOn != null) {
                        beats++
                        mainBeats.countDown()
                    }
                }
                val before = System.nanoTime()
                shadowOf(Looper.getMainLooper()).idle()
                longest = maxOf(longest, System.nanoTime() - before)
            }
            caller.join(1_000)
            assertNotNull("读到了", snapshot)
            assertNotEquals("不在主线程上读", Looper.getMainLooper().thread.name, readOn)
            assertTrue("读的时候主线程照常干活：$beats 次，最长停 ${longest / 1_000_000}ms", beats > 20 && longest < TimeUnit.MILLISECONDS.toNanos(SLOW_MS / 2))
        } finally { slow = false; controller.destroy() }
    }

    /** 读之前就排着队的界面变化先记账，不把刚读到的内容误判成旧的。 */
    @Test fun changesAlreadyQueuedDoNotMakeAFreshReadLookStale() {
        val controller = Robolectric.buildService(AgentAccessibilityService::class.java).create()
        val main = Handler(Looper.getMainLooper())
        try {
            val service = controller.get()
            val root = AccessibilityNodeInfo.obtain().apply { packageName = "app"; isVisibleToUser = true }
            shadowOf(service).setRootInActiveWindow(root)
            val before = service.captureNodeSnapshot(30)!!.contentGeneration
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
            shadowOf(event).setWindowId(root.windowId)
            main.post { service.onAccessibilityEvent(event) }
            var snapshot: AgentAccessibilityService.NodeSnapshot? = null
            val caller = thread { snapshot = service.captureNodeSnapshot(30) }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            awaitUntil(deadline, { !caller.isAlive }) { shadowOf(Looper.getMainLooper()).idle() }
            val counted = if (event.windowId >= 0) before + 1 else before
            assertEquals(counted, snapshot!!.contentGeneration)
            assertEquals("之后没有新的变化", counted, service.captureNodeSnapshot(30)!!.contentGeneration)
        } finally { controller.destroy() }
    }
}
