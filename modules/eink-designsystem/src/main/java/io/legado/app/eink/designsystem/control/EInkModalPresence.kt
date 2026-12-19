package io.legado.app.eink.designsystem.control

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 页内模态在场观察点：页内组装的 [EInkDialog]（无独立弹框窗口，按键仍
 * 到达入口 Activity）在组合期登记在场计数，供上层输入接入（音量键翻页
 * 等）在事件时读取——模态打开期间外围输入放行系统，不在弹框背后触发
 * 动作。计数为 Compose 状态：多弹框嵌套正确叠加，事件回调（组合外）
 * 读取取的是当下值。
 *
 * 本类只是类型，**DS 不持有任何实例**：实例由宿主创建并经
 * [LocalEInkModalPresence] 下发，多个窗口可以各持一份、互不串扰；组件经
 * [EInkModalPresenceEffect] 登记，不依赖任何进程级全局。
 */
@Stable
class EInkModalPresence {
    /** 在场弹框数（嵌套叠加）。 */
    var count: Int by mutableIntStateOf(0)
        private set

    /** 是否有页内模态弹框在场。 */
    val isPresent: Boolean get() = count > 0

    fun acquire() {
        count += 1
    }

    fun release() {
        count -= 1
    }
}

/**
 * 页内模态在场实例的注入点。null = 宿主不观察页内模态：DS 的弹框照常
 * 工作，只是不登记——观察模态是宿主的可选集成，不是使用 DS 的前提。
 */
val LocalEInkModalPresence: ProvidableCompositionLocal<EInkModalPresence?> =
    staticCompositionLocalOf<EInkModalPresence?> { null }

/**
 * 进入组合即登记在场、离开即注销。[EInkDialog] 内部已调用；自组面板
 * （不走 [EInkDialog]）在拦截返回键的同一处调用一次即可。
 *
 * @param presence 登记目标，默认取 [LocalEInkModalPresence]
 */
@Composable
fun EInkModalPresenceEffect(presence: EInkModalPresence? = LocalEInkModalPresence.current) {
    if (presence == null) return
    DisposableEffect(presence) {
        presence.acquire()
        onDispose { presence.release() }
    }
}
