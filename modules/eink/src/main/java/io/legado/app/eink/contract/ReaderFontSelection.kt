package io.legado.app.eink.contract

import android.graphics.Typeface

/**
 * 字体取值：系统预设 / 字体文件 / 跟随正文。
 *
 * FollowBody 仅对标题/页眉合法：宿主实现把它展开为正文当前有效字体
 * （正文为系统预设时无路径可写，宿主回落系统默认字体）。用于**正文**
 * 是无意义输入（正文自身即基准）——宿主按 [Sans] 处理；模块 UI 不产生
 * 该组合（统一字体写径恒给正文一个真实取值）。
 */
sealed interface ReaderFontSelection {
    data object Sans : ReaderFontSelection
    data object Serif : ReaderFontSelection
    data object Mono : ReaderFontSelection
    data class File(val path: String) : ReaderFontSelection
    data object FollowBody : ReaderFontSelection
}

/** 可选字体文件（宿主字体文件夹枚举项；path 为文件 uri/路径字符串）。 */
data class ReaderFontOption(val name: String, val path: String)

/**
 * 页眉/页脚有效字体与字号（模块本地渲染用）。
 *
 * 字体 null = 系统/模块默认。字号为宿主按完整模式同款换算解析出的像素值
 * （与正文/宿主导航分页同口径，含字体缩放），模块直接使用、不再从 sp
 * 重算；null = 旧宿主未传递，模块回落既有 sp × density 逻辑。
 */
class ReaderTipTypefaces(
    val header: Typeface? = null,
    val footer: Typeface? = null,
    val headerSizePx: Float? = null,
    val footerSizePx: Float? = null,
)
