package io.legado.app.help.config

import io.legado.app.constant.ReadMenuBlurMode

/**
 * Elink（电子书模式，appTheme=="4"）主题的墨水屏强制联动规则。
 *
 * 完整模式在黑白墨水屏上不可用的效果（模糊、动画、半透明灰阶等）不引入独立偏好键：
 * 选中 Elink 主题即代表用户接受墨水屏形态，相关效果在运行时强制关闭。用户存储值
 * 不改写，切回其他主题自动恢复。全部为纯函数；Compose 层经 [io.legado.app.ui.theme.LocalIsElinkTheme]
 * 取判定，View 层经 [AppConfig.isEInkMode] 取判定。
 */
object ElinkThemePolicy {

    /** appTheme 取值：Elink 电子书模式（与 ThemeResolver.appThemeModes、arrays.xml 同源）。 */
    const val APP_THEME_ELINK = "4"

    /** [io.legado.app.domain.model.settings.ThemeSettings.topBarButtonStyle] 的液态玻璃样式取值。 */
    const val TOP_BAR_BUTTON_STYLE_LIQUID = "liquid"

    fun isElinkTheme(appTheme: String?): Boolean = appTheme == APP_THEME_ELINK

    /** Elink 恒亮色：墨水屏黑底白字整屏刷新负担重且无意义。 */
    fun effectiveDarkTheme(darkTheme: Boolean, isElinkTheme: Boolean): Boolean =
        darkTheme && !isElinkTheme

    /** haze 毛玻璃与 miuix textureBlur 背景链（LocalAppState）共用的模糊总开关口径。 */
    fun effectiveEnableBlur(enableBlur: Boolean, isElinkTheme: Boolean): Boolean =
        enableBlur && !isElinkTheme

    fun effectivePredictiveBack(predictiveBackEnabled: Boolean, isElinkTheme: Boolean): Boolean =
        predictiveBackEnabled && !isElinkTheme

    /** 悬浮底栏液态玻璃（kyant backdrop 采样管线）。 */
    fun effectiveLiquidGlass(useLiquidGlass: Boolean, isElinkTheme: Boolean): Boolean =
        useLiquidGlass && !isElinkTheme

    fun isLiquidTopBarButtonStyle(style: String?, isElinkTheme: Boolean): Boolean =
        !isElinkTheme && style == TOP_BAR_BUTTON_STYLE_LIQUID

    /** 阅读菜单的实时模糊采样（LiquidGlass/Haze 在墨水屏持续重采样正文画布）。 */
    fun effectiveReadMenuBlurMode(mode: Int, isElinkTheme: Boolean): Int =
        if (isElinkTheme) ReadMenuBlurMode.None else mode

    /** 主题背景图模糊（窗口 drawable stackBlur 与 AppBackground/AppScaffold 两路）。 */
    fun effectiveBackgroundImageBlurRadius(radius: Int, isElinkTheme: Boolean): Int =
        if (isElinkTheme) 0 else radius

    fun effectiveCoverShadow(showShadow: Boolean, isElinkTheme: Boolean): Boolean =
        showShadow && !isElinkTheme

    /** 听书胶囊阴影强度（随展开动画连续变化的灰晕）。 */
    fun effectiveCapsuleShadowStrength(strength: Int, isElinkTheme: Boolean): Int =
        if (isElinkTheme) 0 else strength

    /** 图片加载交叉溶解（Coil crossfade，墨水屏上表现为双影）。 */
    fun effectiveImageCrossfade(crossfade: Boolean, isElinkTheme: Boolean): Boolean =
        crossfade && !isElinkTheme
}
