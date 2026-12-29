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

/**
 * 字体所属区域。正文字体可以是系统预设或字体文件；标题 / 页眉 / 页脚只能
 * 跟随正文（[ReaderFontSelection.FollowBody]）或指定字体文件。字体设置页
 * 按区域分流写入，排版弹框的字体行只负责跳转。
 */
enum class ReaderFontArea(val label: String) {
    BODY("正文"),
    TITLE("标题"),
    HEADER("页眉"),
    FOOTER("页脚"),
    ;

    /** 该区域当前的字体选择。 */
    fun selectionOf(style: ReaderTextStyle): ReaderFontSelection? = when (this) {
        BODY -> style.bodyFont
        TITLE -> style.titleFont
        HEADER -> style.headerFont
        FOOTER -> style.footerFont
    }

    /**
     * 把本区域的字体写成 [selection]。
     *
     * 标题 / 页眉 / 页脚只改本区域字段。正文走统一写径：标题 / 页眉处于跟
     * 随态时保持「跟随正文」（选字体时由桥展开为同一路径；正文选系统预设时
     * 跟随者回落空串，宿主语义），已指定字体文件的不动——换正文字体不应静
     * 默重置用户为标题 / 页眉单独选的字体；页脚另由「跟随页眉」开关决定，
     * 不在这里改。阅读器（setBodyFont）与字体设置页（含从排版弹框按区域跳
     * 入）共用这一处，保证两侧写径不漂移。
     */
    fun withSelection(style: ReaderTextStyle, selection: ReaderFontSelection): ReaderTextStyle =
        when (this) {
            BODY -> style.copy(
                bodyFont = selection,
                titleFont = if (style.titleFont is ReaderFontSelection.File) {
                    style.titleFont
                } else {
                    ReaderFontSelection.FollowBody
                },
                headerFont = if (style.headerFont is ReaderFontSelection.File) {
                    style.headerFont
                } else {
                    ReaderFontSelection.FollowBody
                },
            )
            TITLE -> style.copy(titleFont = selection)
            HEADER -> style.copy(headerFont = selection)
            FOOTER -> style.copy(footerFont = selection)
        }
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
