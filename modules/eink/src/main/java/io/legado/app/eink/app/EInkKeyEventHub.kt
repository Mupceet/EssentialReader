package io.legado.app.eink.app

import android.view.KeyEvent
import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_BACK
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.designsystem.control.EInkModalPresence
import io.legado.app.eink.designsystem.pager.pagingKeyEvent
import io.legado.app.eink.designsystem.pager.parseKeyCodes

/**
 * 系统按键转发枢纽（模块自有，经
 * [io.legado.app.eink.contract.EInkEngineRegistry] 持有与重置）。
 *
 * 单 Activity 架构下，翻页按键（标准翻页键/音量键/自定义键）等系统按键先到达
 * 入口 Activity；基类 [io.legado.app.eink.contract.EInkHostActivity] 的
 * dispatchKeyEvent **先于 Compose 树**经 [dispatch] 转发（系统默认顺序是先给
 * View/Compose 树、不消费才到 Activity.onKeyDown——带滚动容器的分页列表会在
 * Compose 内部消费 PageUp/PageDown/方向键的按下，枢纽排在末端就收不到）。
 * 活跃界面元素（阅读页、分页列表的 EInkPagerInput）在组合期经 [register]
 * 注册处理器（入栈），随组合离开注销（弹栈）。
 *
 * 事件只派发给栈顶处理器：后组合者自然屏蔽先组合者（弹框内的分页区
 * 盖过弹框外的）。栈顶返回 true 表示消费（Activity 不再下传系统），
 * 返回 false 或栈空时按键交还系统默认处理（如音量调节）。
 *
 * 同屏常驻多个分页区（首页双 Tab 不销毁组合只翻放置态）必须以
 * enabled 互斥注册——组合顺序不定，隐藏区若占住栈顶会吃掉按键。
 *
 * 孤儿抬起兜底：部分墨水屏设备固件快速点按只送抬起不送按下，而翻页只在
 * 按下触发。枢纽按键码跟踪「是否见过按下」，没见过按下的抬起改按按下
 * 交给处理器（[resolveHandlerAction]），处理器无需感知；返回键不转换。
 */
class EInkKeyEventHub {

    private val handlers = ArrayDeque<(KeyEvent) -> Boolean>()

    /** 已见到按下、尚未见到成对抬起的键码（孤儿抬起判定用）。 */
    private val pressedKeys = mutableSetOf<Int>()

    /** 注册按键处理器（入栈）；返回注销函数（弹栈），随组合生命周期恰好调用一次。 */
    fun register(handler: (KeyEvent) -> Boolean): () -> Unit {
        handlers.addLast(handler)
        return { handlers.remove(handler) }
    }

    /** 在栈处理器数（测试/诊断观测点）。 */
    val handlerCount: Int get() = handlers.size

    /**
     * 转发按键事件给栈顶处理器；无人处理时返回 false（放行系统默认行为）。
     * 孤儿抬起改按按下交给处理器（见 [resolveHandlerAction]），返回值仍是
     * 处理器对本次物理按键的裁决——消费则原抬起事件一并被消费。
     */
    fun dispatch(event: KeyEvent): Boolean {
        val action = resolveHandlerAction(event.action, event.keyCode)
        val dispatched = if (action == event.action) event else KeyEvent.changeAction(event, action)
        return handlers.lastOrNull()?.invoke(dispatched) == true
    }

    /**
     * 处理器应见到的动作（[dispatch] 的纯参量形态，规避单测构造
     * [KeyEvent]）：按下记录键码并按按下；抬起有对应按下记录则清记录按
     * 抬起，没有（孤儿）改按按下；返回键的孤儿抬起不转换——导航语义不能
     * 当作按下交给处理器。action 为 KeyEvent.ACTION_* 常量。
     */
    internal fun resolveHandlerAction(action: Int, keyCode: Int): Int = when (action) {
        ACTION_DOWN -> {
            pressedKeys += keyCode
            ACTION_DOWN
        }

        ACTION_UP -> when {
            pressedKeys.remove(keyCode) -> ACTION_UP
            keyCode == KEYCODE_BACK -> ACTION_UP
            else -> ACTION_DOWN
        }

        else -> action
    }
}

/**
 * 按键事件 → 翻页判定（阅读页与分页列表共用）：读取音量开关与自定义
 * 键集（宿主快照桥接，实时生效）与页内模态在场状态后委托 designsystem
 * 纯函数语义（pagingKeyEvent，见其 KDoc）。自定义键优先于标准翻页键
 * 与音量键且不受音量开关控制；标准翻页键同样不受音量开关控制。
 */
internal fun hubPagingKeyEvent(
    event: KeyEvent,
    onPageUp: () -> Unit,
    onPageDown: () -> Unit,
): Boolean = pagingKeyEvent(
    action = event.action,
    keyCode = event.keyCode,
    repeatCount = event.repeatCount,
    volumePagingEnabled = EInkEngineRegistry.globalSettings.volumeKeyPage,
    prevKeyCodes = parseKeyCodes(EInkEngineRegistry.globalSettings.prevKeys),
    nextKeyCodes = parseKeyCodes(EInkEngineRegistry.globalSettings.nextKeys),
    modalPresent = EInkModalPresence.isPresent,
    onPageUp = onPageUp,
    onPageDown = onPageDown,
)
