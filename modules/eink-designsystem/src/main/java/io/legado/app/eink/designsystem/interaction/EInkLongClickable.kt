package io.legado.app.eink.designsystem.interaction

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize

/** 一次指针事件之后长按判定的去向。 */
internal enum class LongPressTracking {
    /** 仍在按压，且此刻长按计时继续。 */
    HELD,

    /** 所有指针抬起：未成长按，按普通点按收尾。 */
    RELEASED,

    /** 长按作废：此后抬手不再触发长按。 */
    CANCELLED,
}

/**
 * 判定一次指针事件之后长按的去向。
 *
 * 抬指先于一切判定。此后与 clickable 的取消条件一致——任一指针的事件
 * 已被消费、或移出本节点范围（[extendedTouchPadding] 为最小触控目标的
 * 外扩）——长按作废；另加一条：[tracked] 相对按下点移动超过
 * [touchSlop]，即使仍在控件内也作废。
 *
 * 移动作废是经典 View 的长按语义。标准 combinedClickable 没有这一条，
 * 在会消费指针事件的滚动容器里靠「被消费」兜住；E-InK 分页列表在行程
 * 达到翻页阈值之前不消费事件（见 pager 的 EInkPageSwipe），没有了这层
 * 兜底——慢滑动时手指还在封面里，长按就先触发并吃掉整次手势（真机
 * 反馈「翻页困难」）。
 *
 * 父级在 Main 阶段晚于本节点的消费在这里看不到，由
 * [awaitLongPressOrEnd] 另查同一事件的 Final 阶段。
 *
 * @param changes 事件里的各指针变化
 * @param tracked 按下的那根指针在本次事件里的变化
 * @param downPosition 按下点（本节点坐标）
 * @param size 本节点尺寸
 * @param extendedTouchPadding 最小触控目标外扩量
 * @param touchSlop 触摸容差（像素）
 */
internal fun longPressTrackingAfter(
    changes: List<PointerInputChange>,
    tracked: PointerInputChange,
    downPosition: Offset,
    size: IntSize,
    extendedTouchPadding: Size,
    touchSlop: Float,
): LongPressTracking {
    if (changes.all { !it.pressed }) return LongPressTracking.RELEASED
    val cancelled = changes.any {
        it.isConsumed || it.isOutOfBounds(size, extendedTouchPadding)
    } || (tracked.position - downPosition).getDistance() > touchSlop
    return if (cancelled) LongPressTracking.CANCELLED else LongPressTracking.HELD
}

/** 一次手势的长按结果。 */
internal enum class LongPressResult {
    /** 按住未动满长按时长：长按成立。 */
    LONG_PRESSED,

    /** 未成长按就全部抬起。 */
    RELEASED,

    /** 长按作废。 */
    CANCELLED,
}

/**
 * 等待长按成立或本次手势结束，去向判定见 [longPressTrackingAfter]。
 *
 * 长按成立后不消费余下事件、也不回调——调用方先回报长按（此时手指仍
 * 按着），再经 [consumeUntilUp] 吃掉余下事件。
 *
 * @return 长按成立、全部抬起或作废
 */
internal suspend fun AwaitPointerEventScope.awaitLongPressOrEnd(
    touchSlop: Float,
    longPressTimeoutMillis: Long,
): LongPressResult {
    val down = awaitFirstDown()
    var result = LongPressResult.CANCELLED
    try {
        withTimeout(longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent()
                // 按下的指针从事件流里消失：按取消处理
                val tracked = event.changes.firstOrNull { it.id == down.id } ?: break
                when (longPressTrackingAfter(
                    changes = event.changes,
                    tracked = tracked,
                    downPosition = down.position,
                    size = size,
                    extendedTouchPadding = extendedTouchPadding,
                    touchSlop = touchSlop,
                )) {
                    LongPressTracking.RELEASED -> {
                        result = LongPressResult.RELEASED
                        break
                    }

                    LongPressTracking.CANCELLED -> {
                        result = LongPressResult.CANCELLED
                        break
                    }

                    LongPressTracking.HELD -> Unit
                }
                if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) {
                    result = LongPressResult.CANCELLED
                    break
                }
            }
        }
    } catch (_: PointerEventTimeoutCancellationException) {
        return LongPressResult.LONG_PRESSED
    }
    return result
}

/**
 * 吃掉余下事件直到所有指针抬起（含最后的抬起事件）。
 *
 * 长按成立后调用：同节点外侧的 clickable 看到的抬起事件已被消费，不再
 * 触发点击；祖先的分页容器同理让位。本节点须排在 clickable 之后（更靠
 * 内）才能先于它收到事件，见 [einkLongClickable]。
 */
internal suspend fun AwaitPointerEventScope.consumeUntilUp() {
    do {
        val event = awaitPointerEvent()
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}

/**
 * 带长按的点击（无视觉反馈，同 [einkClickable]）。
 *
 * 与标准 combinedClickable 的差别只在长按的作废条件：按住期间移动超过
 * 触摸容差即作废（经典 View 语义），点击仍由抬手落点判定——手指在控件
 * 内移动后抬手照常触发 [onClick]，按住不动满长按时长触发 [onLongClick]。
 * 无障碍语义（点击/长按动作、角色、禁用态）、焦点与按键激活与
 * combinedClickable 一致；不含双击。
 *
 * 用于 E-InK 分页列表里的条目：分页容器在行程达到翻页阈值之前不消费
 * 指针事件，条目的长按不能再靠「被消费」兜底，须自带移动作废。
 *
 * @param onClick 点击回调（[enabled] 为 false 时不响应）
 * @param onLongClick 长按回调
 * @param enabled 禁用态：点击与长按均不响应
 * @param onClickLabel 无障碍点击描述
 * @param onLongClickLabel 无障碍长按描述
 * @param role 无障碍语义角色
 */
fun Modifier.einkLongClickable(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onLongClickLabel: String? = null,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
): Modifier = composed {
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val haptics = LocalHapticFeedback.current
    this
        // 长按跟踪必须排在 clickable 之后（更靠内）：长按成立后要抢在
        // clickable 之前消费抬起事件，点击才不会跟着触发
        .einkClickable(
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = onClick,
        )
        .semantics {
            if (enabled) {
                onLongClick(onLongClickLabel) {
                    currentOnLongClick()
                    true
                }
            }
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            val touchSlop = viewConfiguration.touchSlop
            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                if (awaitLongPressOrEnd(touchSlop, longPressTimeout) ==
                    LongPressResult.LONG_PRESSED
                ) {
                    currentOnLongClick()
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    consumeUntilUp()
                }
            }
        }
}
