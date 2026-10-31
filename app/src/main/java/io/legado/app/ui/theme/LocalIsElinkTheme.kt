package io.legado.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 完整模式 Elink（电子书模式）主题标记，由 [AppTheme] 按主题设置提供一次。
 *
 * 共享 wrapper（AppSlider、AppModalBottomSheet、进度指示器等）据此降级模糊、动画与
 * 交互反馈；强制规则本体见 [io.legado.app.help.config.ElinkThemePolicy]。缺省 false，
 * 即非 Elink 下所有组件行为与现状完全一致。
 */
val LocalIsElinkTheme = staticCompositionLocalOf { false }
