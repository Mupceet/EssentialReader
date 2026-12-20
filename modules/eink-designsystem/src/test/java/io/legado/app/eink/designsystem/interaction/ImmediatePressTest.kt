package io.legado.app.eink.designsystem.interaction

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.unit.IntSize
import io.legado.app.eink.designsystem.interaction.PressTracking.CANCELLED
import io.legado.app.eink.designsystem.interaction.PressTracking.HELD
import io.legado.app.eink.designsystem.interaction.PressTracking.RELEASED
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 即时按压手势的去向判定（[pressTrackingAfter]）。
 *
 * 背景：真机反馈——手指滑出控件后反色仍在，但此时抬手已无响应，反馈与
 * 结果脱节。按压态须与 clickable 的点按手势同生同灭：手势不再可能触发
 * 点击即收尾。判定只在 Main 阶段可见的状态上做，这里逐条钉住与 clickable
 * 一致的口径：抬指先于一切、越界即取消、被消费即取消。
 */
class ImmediatePressTest {

    private val pointerId = PointerId(1L)

    /** 200×48 的控件：已达最小触控目标，不外扩，越界即以节点边界为准。 */
    private val buttonSize = IntSize(200, 48)

    @Test
    fun `指针留在界内继续按压`() {
        assertEquals(HELD, after(move(100f, 24f)))
        assertEquals(HELD, after(move(180f, 40f)))
    }

    @Test
    fun `边界上的点仍算在界内`() {
        assertEquals(HELD, after(move(200f, 48f)))
        assertEquals(HELD, after(move(0f, 0f)))
    }

    @Test
    fun `指针移出控件即取消——此后抬手不再触发点击`() {
        assertEquals(CANCELLED, after(move(201f, 24f)))
        assertEquals(CANCELLED, after(move(-1f, 24f)))
        assertEquals(CANCELLED, after(move(100f, -1f)))
        assertEquals(CANCELLED, after(move(100f, 49f)))
    }

    @Test
    fun `小于最小触控目标的控件按外扩范围判定`() {
        // 节点 20×20，每侧外扩 14 凑足 48：可点范围到 x = 34，与 clickable 一致
        val size = IntSize(20, 20)
        val padding = Size(14f, 14f)

        assertEquals(HELD, after(move(34f, 10f), size = size, padding = padding))
        assertEquals(CANCELLED, after(move(35f, 10f), size = size, padding = padding))
        assertEquals(HELD, after(move(10f, 10f)))
        assertEquals(CANCELLED, after(move(21f, 10f), size = size))
    }

    @Test
    fun `事件被消费即取消`() {
        // 后代或父级在 Initial 阶段消费：clickable 同时取消，反色随之撤下
        assertEquals(CANCELLED, after(move(100f, 24f, consumed = true)))
    }

    @Test
    fun `全部抬起按抬起收尾，抬起事件已被消费也一样`() {
        // 自家 clickable 消费抬起事件属正常点按，不能因「已消费」判成取消
        assertEquals(RELEASED, after(up()))
        assertEquals(RELEASED, after(up(consumed = true)))
    }

    @Test
    fun `多指时仍有一指按住就不算抬起`() {
        assertEquals(HELD, after(up(id = PointerId(1L)), move(60f, 24f, id = PointerId(2L))))
    }

    // ---- 测试夹具 ----

    private fun after(
        vararg changes: PointerInputChange,
        size: IntSize = buttonSize,
        padding: Size = Size.Zero,
    ): PressTracking = pressTrackingAfter(changes.toList(), size, padding)

    private fun move(x: Float, y: Float, consumed: Boolean = false, id: PointerId = pointerId) =
        change(id, x, y, pressed = true, consumed = consumed)

    private fun up(consumed: Boolean = false, id: PointerId = pointerId) =
        change(id, 100f, 24f, pressed = false, consumed = consumed)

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
