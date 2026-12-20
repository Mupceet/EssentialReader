package io.legado.app.eink.designsystem.pager

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/**
 * E-Ink 分页手势。
 *
 * 列表禁用自由滚动（LazyColumn `userScrollEnabled = false`）后，
 * 用本 Modifier 把拖动识别为整页动作意图：
 *
 *  - 手指上滑超过 [PageSwipeThreshold] → [onPageDown]（下一页，等效 ▼）
 *  - 手指下滑超过阈值 → [onPageUp]（上一页，等效 ▲）
 *  - 传入 [onSwipeLeft]/[onSwipeRight] 时，横向主导的滑动切走：
 *    左滑 → [onSwipeLeft]，右滑 → [onSwipeRight]（如目录页切 Tab）
 *  - 未超过阈值视为误触，不动作（零动画、零中间态，避免 E-Ink 多次重绘）
 *
 * 位移不做实时跟随：E-Ink 上"手指拖到哪内容跟到哪"会产生大量局部刷新，
 * 且松手后的回弹/吸附在电泳屏上必然残影，因此采用阈值触发 + 整页跳转。
 *
 * **接管时机**（真机反馈「在控件区域内移动就不响应了」）：标准拖动
 * 检测器一过触摸容差（几个 dp）就消费移动事件，分页区里的按钮/行只要
 * 手指略有移动，点击就被取消——而此时离翻页阈值还远，容器自己也不会
 * 有任何动作。本手势在累计行程构成翻页（达到 [PageSwipeThreshold]）
 * 之前**不消费**移动事件，只是旁观：手指在控件内移动后抬手仍触发控件
 * 点击（按压反色随之保持）。行程达到阈值的那一刻才接管——其后的移动
 * 事件被消费，子控件的点击与按压反色随即取消——松手按阈值定夺翻页。
 * 滑出控件的情形不受影响：点击与反色在越界时就已取消，够阈值照常翻页。
 *
 * 代价是本容器不再在触摸容差处消费事件，子控件的长按失去了这层兜底：
 * 标准 combinedClickable 的长按只认越界与被消费、不看移动距离，慢滑动时
 * 手指仍在条目内就会先触发并吃掉整次手势（真机反馈「翻页困难」）。
 * 分页区里带长按的条目必须用 [io.legado.app.eink.designsystem.interaction.einkLongClickable]
 * （移动超过触摸容差即取消长按）。
 *
 * 回调经 [rememberUpdatedState] 持有：手势协程只在 [enabled] 变化或横滑
 * 有无变化时重启，期间调用方传入的新回调实例（如翻页 lambda 依赖最新总数）
 * 仍会被调用，不存在只捕获首次回调的过期闭包问题。
 */
@Composable
fun Modifier.EInkPageSwipe(
    enabled: Boolean = true,
    onPageUp: () -> Unit = {},
    onPageDown: () -> Unit = {},
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
): Modifier {
    val currentPageUp by rememberUpdatedState(onPageUp)
    val currentPageDown by rememberUpdatedState(onPageDown)
    val currentSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val currentSwipeRight by rememberUpdatedState(onSwipeRight)
    val hasHorizontalSwipe = onSwipeLeft != null || onSwipeRight != null
    return this.pointerInput(enabled, hasHorizontalSwipe) {
        if (!enabled) return@pointerInput
        val threshold = PageSwipeThreshold.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var pointerId = down.id
            val tracker = PageSwipeTracker(
                touchSlop = viewConfiguration.touchSlop,
                threshold = threshold,
                horizontalSwipe = hasHorizontalSwipe,
            )
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                // 被消费：后代（滑块/滚动条手柄）已接管，或抬手被控件点击
                // 吃掉——本次手势整体让位，不翻页
                if (change.isConsumed) break
                if (change.changedToUpIgnoreConsumed()) {
                    val otherDown = event.changes.firstOrNull { it.pressed }
                    if (otherDown == null) {
                        when (tracker.finish()) {
                            EInkSwipeDirection.LEFT -> currentSwipeLeft?.invoke()
                            EInkSwipeDirection.RIGHT -> currentSwipeRight?.invoke()
                            EInkSwipeDirection.UP -> currentPageUp()
                            EInkSwipeDirection.DOWN -> currentPageDown()
                            EInkSwipeDirection.NONE -> Unit
                        }
                        break
                    }
                    // 主指针抬起但仍有手指按着：换指继续（与标准检测器一致）
                    pointerId = otherDown.id
                } else {
                    val delta = change.positionChangeIgnoreConsumed()
                    if (tracker.onMove(delta.x, delta.y)) {
                        // 已构成翻页手势：从子控件手里接管
                        change.consume()
                    } else {
                        // 尚未构成翻页手势：不消费，留给子控件点按；同一事件若被
                        // 外层（祖先或同节点更外侧的修饰符）消费，同样让位
                        awaitPointerEvent(PointerEventPass.Final)
                        if (change.isConsumed) break
                    }
                }
            }
        }
    }
}

/** 统一仲裁后的整页动作方向（NONE = 未过阈值，不动作）。 */
internal enum class EInkSwipeDirection { NONE, UP, DOWN, LEFT, RIGHT }

/**
 * 拖动结束的轴向仲裁（横滑切走 × 竖直翻页共存时的纯函数判据）。
 *
 * 为什么不用两个独立轴向检测器（detectHorizontalDragGestures ×
 * detectVerticalDragGestures）：二者按各自轴向先过触摸 slop 者得手，
 * 起手带下坠的横滑会被竖直检测器整笔抢走、翻页误触发（同阅读页
 * ReaderDragArbitration 修复前的症状）。改为单检测器累计两轴位移、
 * 松手时定夺：
 *  - 横向须**严格主导**（|Σx| ≥ threshold 且 |Σx| > |Σy|）才切走——
 *    翻页是分页列表的主操作，模糊的斜向滑动不应把它让给横滑；
 *  - 竖直保持纯竖直路径的宽判（只要 |Σy| ≥ threshold 即翻页，不比
 *    横向位移），斜向但竖直过阈值的滑动仍翻页，与既有行为一致。
 */
internal object EInkSwipeArbitration {

    /** [松手累计位移 x, y] 与触发阈值 → 唯一整页动作。 */
    fun resolve(totalX: Float, totalY: Float, threshold: Float): EInkSwipeDirection {
        if (abs(totalX) >= threshold && abs(totalX) > abs(totalY)) {
            return if (totalX < 0f) EInkSwipeDirection.LEFT else EInkSwipeDirection.RIGHT
        }
        return when {
            totalY <= -threshold -> EInkSwipeDirection.DOWN
            totalY >= threshold -> EInkSwipeDirection.UP
            else -> EInkSwipeDirection.NONE
        }
    }
}

/**
 * 分页手势跟踪器：累计指针行程，判定本次手势是否已归分页容器所有。
 *
 * 行程口径与标准拖动检测器逐条一致，松手时的翻页判定因此不变：
 *  - 越过触摸容差才开始计行程，容差以内的位移不计；
 *  - [horizontalSwipe] 为 false（纯竖直路径）只看竖直位移，越过容差的
 *    判据是 |Σy| ≥ [touchSlop]，行程 = Σy − sign(Σy) × [touchSlop]；
 *  - [horizontalSwipe] 为 true（横竖统一仲裁路径）越过容差的判据是直线
 *    距离，行程 = Σ − 单位向量 × [touchSlop]，两轴都保留。
 *
 * 与标准检测器唯一的差别在消费时机（见 [EInkPageSwipe]）：标准检测器
 * 一过容差就消费，本跟踪器在行程首次构成整页动作时才回报「归容器
 * 所有」（[onMove] 返回 true）；一经回报，回拖到阈值以下也不交还——
 * 子控件的点击在那一刻已经取消。
 *
 * 手势循环在受限挂起作用域里跑、无法单测，接管判定全部收在这里。
 */
internal class PageSwipeTracker(
    private val touchSlop: Float,
    private val threshold: Float,
    private val horizontalSwipe: Boolean,
) {
    private var totalX = 0f
    private var totalY = 0f
    private var crossedSlop = false
    private var claimed = false

    /**
     * 喂入一次指针位移。
     *
     * @return 本次事件是否已归分页容器所有（调用方应消费该事件）
     */
    fun onMove(dx: Float, dy: Float): Boolean {
        totalX += dx
        totalY += dy
        if (!crossedSlop) {
            val travel = if (horizontalSwipe) hypot(totalX, totalY) else abs(totalY)
            if (travel <= 0f || travel < touchSlop) return false
            crossedSlop = true
            if (horizontalSwipe) {
                totalX -= totalX / travel * touchSlop
                totalY -= totalY / travel * touchSlop
            } else {
                totalY -= sign(totalY) * touchSlop
            }
        }
        if (!claimed) claimed = resolve() != EInkSwipeDirection.NONE
        return claimed
    }

    /** 所有指针抬起：按累计行程定夺整页动作。 */
    fun finish(): EInkSwipeDirection = resolve()

    private fun resolve(): EInkSwipeDirection =
        if (horizontalSwipe) {
            EInkSwipeArbitration.resolve(totalX, totalY, threshold)
        } else {
            when {
                totalY <= -threshold -> EInkSwipeDirection.DOWN
                totalY >= threshold -> EInkSwipeDirection.UP
                else -> EInkSwipeDirection.NONE
            }
        }
}

/** 触发整页动作的最小滑动距离（低于此距离视为误触）。 */
private val PageSwipeThreshold = 48.dp
