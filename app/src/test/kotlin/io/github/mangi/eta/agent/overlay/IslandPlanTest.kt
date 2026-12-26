package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 摄像头位置怎么认、岛的尺寸怎么算（2026122206）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class IslandPlanTest {
    private val fold = IntSize(1080, 2520)
    private val density = 2.625f

    @Test fun usesTheExactOutlineWhenThePhoneReportsOne() {
        val hole = CameraHole.detect(Rect(490, 0, 590, 120), RectF(505f, 30f, 575f, 100f), fold, density)
        assertEquals(CameraHole(540, 65, 70, 70), hole)
    }

    @Test fun aStripFromTheTopEdgeHasTheHoleAtItsBottom() {
        assertEquals(CameraHole(540, 85, 70, 70), CameraHole.detect(Rect(505, 0, 575, 120), null, fold, density))
    }

    @Test fun wideNotchesTinyMarksAndMissingCutoutsAreNotUsed() {
        assertNull(CameraHole.detect(null, null, fold, density))
        assertNull("占了大半边的刘海", CameraHole.detect(Rect(200, 0, 880, 90), null, fold, density))
        assertNull(CameraHole.detect(Rect(535, 0, 545, 10), null, fold, density))
        assertNull("不在顶部", CameraHole.detect(Rect(505, 900, 575, 970), null, fold, density))
    }

    @Test fun savedPositionsSurviveARoundTripAndRejectDamage() {
        val hole = CameraHole(540, 65, 70, 66)
        assertEquals(hole, CameraHole.decode(hole.encode()))
        for (bad in listOf(null, "", "1,2,3", "1,2,3,x", "0,5,5,5", "-1,5,5,5")) assertNull("$bad", CameraHole.decode(bad))
    }

    private fun plan(hole: CameraHole, width: Int = fold.width) = IslandPlan.of(hole, width, density, statusBar = 126)

    @Test fun theIslandIsSymmetricAroundACenteredCamera() {
        val plan = plan(CameraHole(540, 65, 70, 70))!!
        assertEquals(540, plan.windowCenterX)
        assertEquals("摄像头在岛的正中间", plan.band / 2f, plan.holeY.toFloat(), 1f)
        assertTrue("空出来的比孔宽", plan.gap > 70)
        for (tail in listOf(0, 40, 95, 400)) {
            val small = plan.small(plan.wing(tail))
            assertEquals("两翼一样宽 $tail", -small.left, small.right)
        }
    }

    /** 2026-12-22 用户反馈：展开会挡住时间和状态栏。 */
    @Test fun nothingButTheSmallIslandIsEverInsideTheStatusBar() {
        for (hole in listOf(CameraHole(540, 65, 70, 70), CameraHole(540, 40, 60, 60))) {
            val plan = plan(hole)!!
            assertTrue("停在状态栏下面", plan.top + plan.dropTop >= 126)
            val wing = plan.wing(60)
            val small = plan.small(wing)
            for (step in 0..105) {
                val t = step / 100f
                val shapes = listOf(
                    plan.shape(wing, 1f, IntSize.Zero, 0f, IntSize(plan.cardWidth, 700), t, 70f),
                    plan.shape(wing, 1f, IntSize(600, 90), t, IntSize.Zero, 0f, 70f),
                    plan.shape(wing, 1f, IntSize(600, 90), 1f, IntSize(plan.cardWidth, 700), t, 70f))
                for (shape in shapes) {
                    val drop = shape.drop ?: continue
                    if (drop.top + plan.top < 126 - 6) assertTrue("还在状态栏里时不比岛宽 $t $drop",
                        drop.left >= small.left && drop.right <= small.right)
                    assertTrue("和岛连着 $t", drop.top <= maxOf(shape.island.bottom, plan.dropTop.toFloat()) && drop.left <= shape.island.left && drop.right >= shape.island.right)
                }
            }
            val card = plan.shape(wing, 1f, IntSize.Zero, 0f, IntSize(plan.cardWidth, 700), 1f, 70f)
            assertEquals(androidx.compose.ui.geometry.Rect(plan.card.left.toFloat(), plan.dropTop.toFloat(), plan.card.right.toFloat(), plan.dropTop + 700f), card.drop)
        }
    }

    @Test fun anOffCenterCameraStillLeavesRoomForTheCard() {
        val inner = 1968
        for (x in listOf(210, 400, 1476, 1750)) {
            val plan = plan(CameraHole(x, 60, 70, 70), inner)!!
            assertEquals("岛还是围着摄像头", x, plan.windowCenterX + plan.holeX)
            assertTrue("卡片不出左边 $x", plan.windowCenterX + plan.card.left >= 0)
            assertTrue("卡片不出右边 $x", plan.windowCenterX + plan.card.right <= inner)
            val line = plan.under(500)
            assertTrue("那句话在卡片的范围里 $x", line.left >= plan.card.left && line.right <= plan.card.right && line.width == 500)
        }
    }

    @Test fun aCameraInTheCornerFallsBackToThePill() {
        assertNull("左上角", plan(CameraHole(60, 60, 70, 70)))
        assertNull("右上角", plan(CameraHole(1010, 60, 70, 70)))
    }

    /** 岛和卡片之间那段黑色连接段：真手机上只有几个 dp。模拟器里看着很长，是因为它把屏幕密度设成了 1、状态栏高到 157dp。 */
    @Test fun theNeckBetweenIslandAndCardStaysShortOnRealPhones() {
        for (bar in listOf(36, 42, 48, 54)) for (hole in listOf(18, 21, 24, 27)) {
            fun px(dp: Int) = (dp * density).toInt()
            if (hole > bar / 2 + 3 || hole < bar / 2 - 5) continue
            val plan = IslandPlan.of(CameraHole(540, px(hole), px(26), px(26)), fold.width, density, px(bar))!!
            assertTrue("状态栏 $bar 孔 $hole：${(plan.dropTop - plan.band) / density}dp", plan.dropTop - plan.band <= px(17))
        }
    }

    @Test fun aHoleTouchingTheTopEdgeIsStillCovered() {
        val plan = plan(CameraHole(540, 30, 70, 60))!!
        assertTrue(plan.top in 0..30)
        assertTrue("下边也包住", plan.top + plan.band >= 60)
        assertEquals(30, plan.top + plan.holeY)
    }

    /** 2026-12-26 用户真机照片：华为纯血鸿蒙，状态栏 47dp，摄像头圆心 35dp、直径 29dp。 */
    @Test fun onHarmonyTheGuessedCameraIsCoveredAndTheIslandCanBeTappedBelowTheStatusBar() {
        val screen = IntSize(1256, 2760)
        val d = 2.3f
        val bar = (47 * d).toInt()
        val hole = CameraHole.behindHarmonyBar(screen, bar)
        assertEquals(35f, hole.centerY / d, 1f)
        assertEquals(29f, hole.width / d, 1f)
        val plan = IslandPlan.of(hole, screen.width, d, bar, covered = true)!!
        assertTrue("上边不出屏幕", plan.top >= 0)
        assertTrue("包住摄像头", plan.top <= hole.centerY - hole.height / 2 && plan.top + plan.band >= hole.centerY + hole.height / 2)
        assertTrue("那句话整个在状态栏下面", plan.top + plan.dropTop >= bar)
        assertTrue("岛和那句话之间不空一条缝", plan.dropTop == plan.band || plan.top + plan.dropTop <= bar + 3 * d)
        assertTrue("一直挂着的话要短", plan.lineRoom < IslandPlan.of(hole, screen.width, d, bar)!!.lineRoom)
    }
}
