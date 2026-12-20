package io.legado.app.eink.designsystem.interaction

import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay

/**
 * 快速点按时按压反色的最短保持时长（毫秒），规范 §35。
 *
 * E-Ink 局刷可见需要时间，快于该时长的点按也要保证反馈可被感知
 * （快速连点时反色不闪烁消失）。该数值由共享设施统一实现，
 * 组件与屏幕不得自行计时或更改。
 */
const val ImmediatePressMinHoldMillis: Long = 120L

/** 一次指针事件之后按压手势的去向。 */
internal enum class PressTracking {
    /** 仍在按压，且此刻抬手会触发点击。 */
    HELD,

    /** 所有指针抬起：正常点按。 */
    RELEASED,

    /** 手势已无法再触发点击。 */
    CANCELLED,
}

/**
 * 判定一次指针事件之后按压手势的去向，取消条件与 clickable 的
 * `waitForUpOrCancellation` 逐条一致。
 *
 * 抬指先于一切判定：抬起事件已被自家 clickable 消费属正常点按，不能因
 * 「已消费」误判为取消。此后只要某指针的事件已被消费、或移出本节点范围
 * （[extendedTouchPadding] 把小于最小触控目标的控件外扩，与可点范围
 * 一致），这次手势就不再可能触发点击。
 *
 * 父级在 Main 阶段晚于本节点的消费在这里看不到，由 [trackImmediatePress]
 * 另查同一事件的 Final 阶段。
 *
 * @param changes 事件里的各指针变化
 * @param size 本节点尺寸
 * @param extendedTouchPadding 最小触控目标外扩量
 */
internal fun pressTrackingAfter(
    changes: List<PointerInputChange>,
    size: IntSize,
    extendedTouchPadding: Size,
): PressTracking {
    if (changes.all { !it.pressed }) return PressTracking.RELEASED
    val cancelled = changes.any {
        it.isConsumed || it.isOutOfBounds(size, extendedTouchPadding)
    }
    return if (cancelled) PressTracking.CANCELLED else PressTracking.HELD
}

/**
 * 即时按压状态。
 *
 * 为 E-Ink 按压反色反馈提供"按下立即置位、结束复位"的状态源，
 * 直接在指针手势层驱动，不经过 [androidx.compose.foundation.clickable]
 * 的交互派发通道 —— 后者在滚动容器内派发 Press/Release 会有延迟，
 * 手势被滚动消费时还可能滞留在按压态。
 *
 * 反色只在「抬手会触发点击」期间保持，置位与收尾的判定和 clickable 的
 * 点按手势逐条对齐（见 [trackImmediatePress]）：
 *  - 置位：按下事件未被消费。已被后代（嵌套的内层按钮）或父级消费的
 *    按下，clickable 不会响应，按压态也不置位；
 *  - 所有指针抬起：复位；若按住时长不足 [ImmediatePressMinHoldMillis]，
 *    补足最短时长再复位（快速点按的反色至少可见 120ms）；
 *  - 手势不再可能触发点击：立即复位，不做最短保持——指针移出本节点范围
 *    （含最小触控目标外扩），或事件被滚动/父级/后代消费。真机反馈：手指
 *    滑出控件后反色仍在，但此时抬手已无响应，与预期不符；
 *  - 手势取消。
 *
 * 用法（[modifier] 排在 clickable 之后，见 [trackImmediatePress]）：
 * ```
 * val press = rememberImmediatePressState()
 * Box(
 *     modifier = Modifier
 *         .background(if (press.isPressed) inverted else normal)
 *         .einkClickable(onClick = onClick)
 *         .then(press.modifier)
 * )
 * ```
 */
@Stable
class ImmediatePressState internal constructor(
    private val minHoldMillis: Long,
) {

    var isPressed by mutableStateOf(false)
        private set

    /** 挂到需要即时按压反馈的节点上（pointerInput 手势跟踪）。 */
    val modifier: Modifier = Modifier.pointerInput(minHoldMillis) {
        // 不用 awaitEachGesture：其块是受限挂起作用域（AwaitPointerEventScope），
        // 不能调用 delay() 做最短保持，故在 pointerInput 作用域内手动驱动手势循环
        while (true) {
            try {
                val heldMillis = awaitPointerEventScope {
                    trackImmediatePress { isPressed = it }
                }
                // 非受限作用域：正常抬指且不足最短保持时补足，保证反色可被感知
                if (heldMillis != null && heldMillis < minHoldMillis) {
                    delay(minHoldMillis - heldMillis)
                }
            } finally {
                isPressed = false
            }
            // 与 awaitEachGesture 语义对齐：所有指针抬起后才识别下一个手势
            // （消费退出路径手指可能仍按着，避免其被识别为新按压）
            awaitPointerEventScope {
                while (currentEvent.changes.any { it.pressed }) {
                    awaitPointerEvent()
                }
            }
        }
    }
}

/**
 * 跟踪一次按压手势并回报置位，收尾判定与 clickable 的点按手势逐条对齐
 * （`awaitFirstDown()` / `waitForUpOrCancellation()`）——反色只在「抬手会
 * 触发点击」期间保持。
 *
 * 真机反馈：手指滑出控件后反色仍在，但此时抬手已无响应，反馈与结果
 * 脱节。手势一旦不再可能触发点击就立即收尾，而不是等到抬指。
 *
 * 置位条件：按下事件未被消费。按下已被后代（嵌套的内层按钮）或父级消费
 * 时，clickable 不会响应，按压态也不置位。
 *
 * **[modifier] 必须排在 clickable 之后**（修饰链更靠内）。同一节点内侧的
 * 修饰符先收到事件，clickable 在 Main 阶段消费按下事件：排在 clickable
 * 外侧时只能看到已被消费的按下，按压态永不置位；排在内侧先于 clickable
 * 看到按下，此刻的「已消费」只可能来自子控件，判定才与 clickable 一致。
 * 这段手势循环在受限作用域里跑，节点内的顺序无法单测，靠调用方遵守。
 *
 * 取消条件：Main 阶段按 [pressTrackingAfter] 判定；随后再查同一事件的
 * Final 阶段，父级（滚动/翻页）在 Main 阶段排在本节点之后、其消费要到
 * Final 阶段才被本节点看到，同样算取消。
 *
 * 本函数不负责复位：返回后由调用方统一复位并按需补足最短保持（最短保持
 * 的 delay 只能在受限作用域之外调）。
 *
 * @param onPressed 置位回调（仅回调 true）
 * @return 所有指针抬起时为按住时长（毫秒）；手势已无法再触发点击时为 null
 */
internal suspend fun AwaitPointerEventScope.trackImmediatePress(
    onPressed: (Boolean) -> Unit,
): Long? {
    val down = awaitFirstDown()
    onPressed(true)
    while (true) {
        val event = awaitPointerEvent()
        when (pressTrackingAfter(event.changes, size, extendedTouchPadding)) {
            PressTracking.RELEASED -> {
                return (event.changes.lastOrNull()?.uptimeMillis ?: down.uptimeMillis) -
                    down.uptimeMillis
            }

            PressTracking.CANCELLED -> return null
            PressTracking.HELD -> Unit
        }
        if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) return null
    }
}

/** 创建并记住 [ImmediatePressState]，默认最短反色保持 [ImmediatePressMinHoldMillis]。 */
@Composable
fun rememberImmediatePressState(
    minHoldMillis: Long = ImmediatePressMinHoldMillis,
): ImmediatePressState = remember { ImmediatePressState(minHoldMillis) }
