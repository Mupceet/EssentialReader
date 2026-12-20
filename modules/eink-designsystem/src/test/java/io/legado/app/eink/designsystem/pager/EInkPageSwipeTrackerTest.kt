package io.legado.app.eink.designsystem.pager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分页手势跟踪器：分页容器何时从子控件手里接管手势（消费指针事件）。
 *
 * 背景（真机反馈「在控件区域内移动就不响应了」）：标准拖动检测器一过
 * 触摸容差就消费移动事件，分页列表里的按钮/行只要手指略有移动，点击就
 * 被取消——而此时离翻页阈值还远，容器自己也不会有任何动作。改为手势
 * 构成翻页（累计行程达到阈值）才接管；此前的移动不消费，留给子控件
 * 点按。松手时的翻页判定与标准检测器逐条等价。
 */
class EInkPageSwipeTrackerTest {

    private val touchSlop = 8f
    private val threshold = 48f

    @Test
    fun `纯竖直_阈值内的移动不接管`() {
        val tracker = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = false)
        assertFalse(tracker.onMove(0f, 4f)) // 未过触摸容差
        assertFalse(tracker.onMove(1f, 20f)) // 过容差，行程 24 − 8 = 16
        assertFalse(tracker.onMove(-1f, 30f)) // 行程 16 + 30 = 46
        assertEquals(EInkSwipeDirection.NONE, tracker.finish())
    }

    @Test
    fun `纯竖直_行程达到阈值才接管`() {
        // 行程自越过触摸容差处起算（与标准检测器同口径）：
        // 手指下行 55.9 不够，56 才接管
        val short = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = false)
        assertFalse(short.onMove(0f, 55.9f))
        assertEquals(EInkSwipeDirection.NONE, short.finish())

        val reached = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = false)
        assertTrue(reached.onMove(0f, 56f))
        assertEquals(EInkSwipeDirection.UP, reached.finish())
    }

    @Test
    fun `纯竖直_上滑翻下一页`() {
        val tracker = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = false)
        assertTrue(tracker.onMove(0f, -56f))
        assertEquals(EInkSwipeDirection.DOWN, tracker.finish())
    }

    @Test
    fun `纯竖直_横向移动不构成翻页手势`() {
        val tracker = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = false)
        assertFalse(tracker.onMove(120f, 3f))
        assertFalse(tracker.onMove(120f, -3f))
        assertEquals(EInkSwipeDirection.NONE, tracker.finish())
    }

    @Test
    fun `接管后回拖仍归容器_松手不足阈值不翻页`() {
        val tracker = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = false)
        assertTrue(tracker.onMove(0f, 70f))
        // 子控件的点击在接管时已取消，回拖后不把事件还回去
        assertTrue(tracker.onMove(0f, -40f))
        assertEquals(EInkSwipeDirection.NONE, tracker.finish())
    }

    @Test
    fun `统一仲裁_行程沿滑动方向扣除触摸容差`() {
        // 累计 (6, 8)、容差 5：行程 = (6, 8) × (1 − 5 / 10) = (3, 4)
        val short = PageSwipeTracker(5f, 4.1f, horizontalSwipe = true)
        assertFalse(short.onMove(6f, 8f))
        assertEquals(EInkSwipeDirection.NONE, short.finish())

        val atThreshold = PageSwipeTracker(5f, 4f, horizontalSwipe = true)
        assertTrue(atThreshold.onMove(6f, 8f))
        assertEquals(EInkSwipeDirection.UP, atThreshold.finish())
    }

    @Test
    fun `统一仲裁_越过容差的判定用直线距离`() {
        // 斜向起手 (4, 3)：直线距离 5 已过容差、行程清零；纯竖直路径只看
        // |Σy| = 3 未过，容差留到竖直行程里再扣
        val unified = PageSwipeTracker(5f, 9f, horizontalSwipe = true)
        unified.onMove(4f, 3f)
        assertTrue(unified.onMove(0f, 10f)) // 行程 (0, 10)

        val vertical = PageSwipeTracker(5f, 9f, horizontalSwipe = false)
        vertical.onMove(4f, 3f)
        assertFalse(vertical.onMove(0f, 10f)) // 行程 13 − 5 = 8
    }

    @Test
    fun `统一仲裁_横向主导切走`() {
        val left = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = true)
        assertTrue(left.onMove(-70f, 20f))
        assertEquals(EInkSwipeDirection.LEFT, left.finish())

        val right = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = true)
        assertTrue(right.onMove(70f, 20f))
        assertEquals(EInkSwipeDirection.RIGHT, right.finish())
    }

    @Test
    fun `统一仲裁_接管判定与松手仲裁同一口径`() {
        // 单次移动的手势：途中是否接管 == 松手时是否产生整页动作
        var x = -80f
        while (x <= 80f) {
            var y = -80f
            while (y <= 80f) {
                val tracker = PageSwipeTracker(touchSlop, threshold, horizontalSwipe = true)
                val claimed = tracker.onMove(x, y)
                assertEquals("累计位移 ($x, $y)", tracker.finish() != EInkSwipeDirection.NONE, claimed)
                y += 4f
            }
            x += 4f
        }
    }
}
