package io.legado.app.feature.reader.core.model

enum class ReaderTipValueType {
    NONE,
    CHAPTER_TITLE,
    TIME,
    BATTERY,
    PAGE,
    TOTAL_PROGRESS,
    PAGE_AND_TOTAL,
    BOOK_NAME,
    TIME_BATTERY,
    CHAPTER_INDEX_AND_TOTAL,
    CHAPTER_TITLE_ARROW,
    CUSTOM,
    WHOLE_BOOK_PAGE,
    WHOLE_BOOK_PAGE_AND_PROGRESS,
}

data class ReaderTipValueContext(
    val bookName: String,
    val chapterTitle: String,
    val time: String,
    val batteryPercent: Int,
    val chapterIndex: Int,
    val chapterCount: Int,
    val pageIndex: Int,
    val pageCount: Int,
    val readProgress: String,
    /** 页数文案：章还没排出任何页时是 `-`（对照旧 `PageView.setProgress` 的 `pageSizeInt <= 0` 分支）。 */
    val pageCountText: String = pageCount.toString(),
    /** 整书页数文案，已按旧 `whole_book_page_*` 字符串本地化并带 `- / -` 兜底。 */
    val wholeBookPageText: String = "",
    val wholeBookPageIndex: Int? = null,
    val wholeBookPageCount: Int? = null,
)

/**
 * 自定义模板的解析产物：[text] 是代入占位符后的文案；[graphics] 是其中图形
 * 电池的落点，来自模板里的 `{Battery}`（电量：图标 + 外侧数字）、`{BatteryInside}`
 * （电量内显）、`{BatteryIcon}`（仅电量图标），按落点升序。
 */
data class ReaderTipCustomValue(
    val text: String,
    val graphics: List<ReaderTipInlineGraphic> = emptyList(),
)

object ReaderTipValueFormatter {
    fun format(
        type: ReaderTipValueType,
        context: ReaderTipValueContext,
        customTemplate: String = "",
    ): String = with(context) {
        when (type) {
            ReaderTipValueType.NONE -> ""
            ReaderTipValueType.CHAPTER_TITLE -> chapterTitle
            ReaderTipValueType.TIME -> time
            ReaderTipValueType.BATTERY -> "$batteryPercent%"
            ReaderTipValueType.PAGE -> "${pageIndex + 1}/$pageCountText"
            ReaderTipValueType.TOTAL_PROGRESS -> readProgress
            ReaderTipValueType.PAGE_AND_TOTAL -> "${pageIndex + 1}/$pageCountText  $readProgress"
            ReaderTipValueType.BOOK_NAME -> bookName
            ReaderTipValueType.TIME_BATTERY -> "$time $batteryPercent%"
            ReaderTipValueType.CHAPTER_INDEX_AND_TOTAL -> "${chapterIndex + 1}/$chapterCount"
            ReaderTipValueType.CHAPTER_TITLE_ARROW -> chapterTitle
            // 只取文案；内嵌图形电池的位置见 [formatCustom]
            ReaderTipValueType.CUSTOM -> formatCustom(customTemplate, context).text
            ReaderTipValueType.WHOLE_BOOK_PAGE -> wholeBookPage()
            ReaderTipValueType.WHOLE_BOOK_PAGE_AND_PROGRESS -> "${wholeBookPage()}  $readProgress"
        }
    }

    /**
     * 整书页数文案。生产路径由宿主用 `whole_book_page_*` 字符串本地化后传入（含 `全文 - / -`
     * 兜底）；未提供时退回旧行为，只给页码，绝不让该槽位变成空字符串。
     */
    private fun ReaderTipValueContext.wholeBookPage(): String =
        wholeBookPageText.ifBlank {
            "${wholeBookPageIndex ?: pageIndex + 1}/${wholeBookPageCount ?: pageCount}"
        }

    /**
     * 自定义模板解析：自左向右单遍扫描，`{Key}` 命中内置占位符即代入取值，
     * 未命中（未知记号、未闭合的花括号）原样保留；三个图形占位符不产生文字，
     * 记为结果文案里的落点与样式（由槽位绘制为对应样式的电池）。占位符键名与
     * `CustomTipPlaceholder` 同一份约定（本文件不依赖该枚举的资源引用）。
     */
    fun formatCustom(template: String, context: ReaderTipValueContext): ReaderTipCustomValue {
        if (template.isEmpty()) return ReaderTipCustomValue("")
        val text = StringBuilder()
        val graphics = mutableListOf<ReaderTipInlineGraphic>()
        var index = 0
        while (index < template.length) {
            val open = template.indexOf('{', index)
            val close = if (open < 0) -1 else template.indexOf('}', open + 1)
            if (close < 0) {
                text.append(template, index, template.length)
                break
            }
            text.append(template, index, open)
            when (val piece = customPiece(template.substring(open + 1, close), context)) {
                null -> text.append(template, open, close + 1)
                is CustomPiece.Battery -> graphics += ReaderTipInlineGraphic(text.length, piece.style)
                is CustomPiece.Text -> text.append(piece.value)
            }
            index = close + 1
        }
        return ReaderTipCustomValue(text.toString(), graphics)
    }

    /** 模板占位符的代入结果：文字，或一枚图形电池。 */
    private sealed interface CustomPiece {
        data class Text(val value: String) : CustomPiece
        data class Battery(val style: ReaderTipVisual) : CustomPiece
    }

    private fun customPiece(key: String, context: ReaderTipValueContext): CustomPiece? = with(context) {
        val wholeIndex = wholeBookPageIndex ?: pageIndex + 1
        val wholeCount = wholeBookPageCount ?: pageCount
        when (key) {
            "BookName" -> CustomPiece.Text(bookName)
            "ChapterTitle" -> CustomPiece.Text(chapterTitle)
            "Time" -> CustomPiece.Text(time)
            "BatteryPercent" -> CustomPiece.Text("$batteryPercent%")
            // 三种图形电池，与同名的槽位类型（tipBattery / tipBatteryInside / tipBatteryIcon）同款
            "Battery" -> CustomPiece.Battery(ReaderTipVisual.BATTERY_OUTER)
            "BatteryInside" -> CustomPiece.Battery(ReaderTipVisual.BATTERY_INNER)
            "BatteryIcon" -> CustomPiece.Battery(ReaderTipVisual.BATTERY_ICON)
            "ChapterIndex" -> CustomPiece.Text((chapterIndex + 1).toString())
            "ChapterSize" -> CustomPiece.Text(chapterCount.toString())
            "PageIndex" -> CustomPiece.Text((pageIndex + 1).toString())
            "PageSize" -> CustomPiece.Text(pageCountText)
            "PageRemaining" -> CustomPiece.Text(pageRemainingText())
            "ReadProgress" -> CustomPiece.Text(readProgress)
            "FullPageIndex" -> CustomPiece.Text(wholeIndex.toString())
            "FullPageSize" -> CustomPiece.Text(wholeCount.toString())
            else -> null
        }
    }

    /**
     * 对照旧 `formatCustomTipPageRemaining`：只有"章还没排出页、余量无从算起"时给 `-`，
     * 其余（含排版中但已有页）都给数字。
     */
    private fun ReaderTipValueContext.pageRemainingText(): String =
        if (pageCountText == UNKNOWN_PAGE_COUNT) UNKNOWN_PAGE_COUNT
        else (pageCount - pageIndex - 1).coerceAtLeast(0).toString()

    const val UNKNOWN_PAGE_COUNT = "-"
}
