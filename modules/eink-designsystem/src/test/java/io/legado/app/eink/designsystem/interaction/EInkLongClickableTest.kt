package io.legado.app.eink.designsystem.interaction

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.unit.IntSize
import io.legado.app.eink.designsystem.interaction.LongPressTracking.CANCELLED
import io.legado.app.eink.designsystem.interaction.LongPressTracking.HELD
import io.legado.app.eink.designsystem.interaction.LongPressTracking.RELEASED
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 长按手势的去向判定（[longPressTrackingAfter]）。
 *
 * 背景（真机反馈「翻页困难」）：标准 combinedClickable 的长按只认越界与
 * 事件被消费，不看手指移动了多远。分页容器达到翻页阈值之前不消费指针
 * 事件之后，书架慢滑动时手指仍在封面内，400ms 长按先触发并吃掉整次
 * 手势。长按改为按住期间移动超过触摸容差即作废（经典 View 语义，也与
 * 此前分页容器过容差即消费、顺带替它取消的效果一致），点击仍由抬手
 * 落点判定。
 */
class EInkLongClickableTest {

    private val pointerId = PointerId(1L)

    /** 400×500 的书架封面格：按下点取正中。 */
    private val cell = IntSize(400, 500)
    private val slop = 8f
    private val down = Offset(200f, 250f)

    @Test
    fun `原地按住与容差以内的抖动不取消长按`() {
        assertEquals(HELD, after(move(200f, 250f)))
        assertEquals(HELD, after(move(204f, 250f)))
        assertEquals(HELD, after(move(205f, 253f)))
    }

    @Test
    fun `容差边界上的移动仍不取消`() {
        assertEquals(HELD, after(move(208f, 250f)))
    }

    @Test
    fun `移动超过触摸容差即作废长按——即使仍在控件内`() {
        assertEquals(CANCELLED, after(move(208.5f, 250f)))
        // 上滑 50px：手指还在封面里，但这已是一次滑动而非长按
        assertEquals(CANCELLED, after(move(200f, 200f)))
    }

    @Test
    fun `移出控件或事件被消费同样作废`() {
        assertEquals(CANCELLED, after(move(401f, 250f)))
        assertEquals(CANCELLED, after(move(200f, 250f, consumed = true)))
    }

    @Test
    fun `全部抬起按未成长按收尾`() {
        assertEquals(RELEASED, after(up()))
        // 抬起事件已被自家 clickable 消费属正常点按
        assertEquals(RELEASED, after(up(consumed = true)))
    }

    @Test
    fun `多指时仍有一指按住不算抬起`() {
        assertEquals(
            HELD,
            after(move(200f, 250f), move(300f, 300f, id = PointerId(2L))),
        )
    }

    @Test
    fun `任意一指越界或被消费都作废`() {
        assertEquals(
            CANCELLED,
            after(move(200f, 250f), move(401f, 250f, id = PointerId(2L))),
        )
    }

    // ---- 测试夹具 ----

    private fun after(vararg changes: PointerInputChange): LongPressTracking =
        longPressTrackingAfter(
            changes = changes.toList(),
            tracked = changes[0],
            downPosition = down,
            size = cell,
            extendedTouchPadding = Size.Zero,
            touchSlop = slop,
        )

    private fun move(x: Float, y: Float, consumed: Boolean = false, id: PointerId = pointerId) =
        change(id, x, y, pressed = true, consumed = consumed)

    private fun up(consumed: Boolean = false, id: PointerId = pointerId) =
        change(id, 200f, 250f, pressed = false, consumed = consumed)

    private fun change(id: PointerId, x: Float, y: Float, pressed: Boolean, consumed: Boolean) =
        PointerInputChange(
            id = id,
            uptimeMillis = 50L,
            position = Offset(x, y),
            pressed = pressed,
            pressure = 1f,
            previousUptimeMillis = 50L,
            previousPosition = Offset(x, y),
            previousPressed = true,
            isInitiallyConsumed = consumed,
        )
}
