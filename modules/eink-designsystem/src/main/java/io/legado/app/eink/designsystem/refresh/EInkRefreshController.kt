package io.legado.app.eink.designsystem.refresh

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 刷新调度入口（规范 §67 Refresh-aware Rendering）。
 *
 * 组件只上报 [EInkRefreshIntent]；是否刷新、何时刷新、用什么波形由
 * Controller 实现决定。平台实现（BOOX/岩芯等）属宿主侧，本模块只定义
 * 端口——当前没有平台实现，[LocalEInkRefreshController] 取默认
 * [NoOpRefreshController]，各屏的调用是空操作：
 *
 * ```text
 * Component -> EInkRefreshIntent -> EInkRefreshController（平台侧实现）-> E-Ink HW
 * ```
 *
 * 实现必须主线程安全；重活内部派发。
 */
interface EInkRefreshController {

    /** 请求整屏范围的语义刷新。 */
    fun requestRefresh(intent: EInkRefreshIntent)
}

/**
 * A no-op [EInkRefreshController].
 *
 * Use this on non-E-Ink devices (phones, tablets, LCD readers) or while the
 * platform EPD bridge is not yet wired up. It satisfies the interface without
 * issuing any hardware calls, so UI code can call [requestRefresh]
 * unconditionally.
 */
object NoOpRefreshController : EInkRefreshController {
    override fun requestRefresh(intent: EInkRefreshIntent) {
        // No-op on non-E-Ink devices.
    }
}

/**
 * CompositionLocal providing the current [EInkRefreshController].
 *
 * Defaults to [NoOpRefreshController] so that any composable can read and call
 * it without first installing a provider — useful in previews and tests, and
 * safe on non-E-Ink hardware. A real device integration should override this
 * near the top of the composition (for example in the application Activity)
 * with a controller bound to the platform EPD API.
 */
val LocalEInkRefreshController = staticCompositionLocalOf<EInkRefreshController> {
    NoOpRefreshController
}
