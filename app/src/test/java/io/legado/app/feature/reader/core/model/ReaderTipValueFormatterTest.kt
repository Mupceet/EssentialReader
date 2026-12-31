package io.legado.app.feature.reader.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTipValueFormatterTest {
    private val context = ReaderTipValueContext(
        bookName = "书名",
        chapterTitle = "第三章",
        time = "12:34",
        batteryPercent = 76,
        chapterIndex = 2,
        chapterCount = 10,
        pageIndex = 1,
        pageCount = 5,
        readProgress = "24.0%",
        wholeBookPageIndex = 42,
        wholeBookPageCount = 100,
    )

    @Test
    fun formatsBuiltInPageTips() {
        assertEquals("2/5", ReaderTipValueFormatter.format(ReaderTipValueType.PAGE, context))
        assertEquals("2/5  24.0%", ReaderTipValueFormatter.format(ReaderTipValueType.PAGE_AND_TOTAL, context))
        assertEquals("12:34 76%", ReaderTipValueFormatter.format(ReaderTipValueType.TIME_BATTERY, context))
        assertEquals("42/100  24.0%", ReaderTipValueFormatter.format(ReaderTipValueType.WHOLE_BOOK_PAGE_AND_PROGRESS, context))
    }

    @Test
    fun resolvesEveryCustomPlaceholder() {
        val template = "{BookName}|{ChapterTitle}|{Time}|{BatteryPercent}|{ChapterIndex}/{ChapterSize}|" +
            "{PageIndex}/{PageSize}|{PageRemaining}|{ReadProgress}|{FullPageIndex}/{FullPageSize}"
        assertEquals(
            "书名|第三章|12:34|76%|3/10|2/5|3|24.0%|42/100",
            ReaderTipValueFormatter.format(ReaderTipValueType.CUSTOM, context, template),
        )
    }

    /** 宿主（`LegacyReaderPageDecorationFactory`）传入的是带本地化前缀的整书页数文案。 */
    @Test
    fun usesLocalizedWholeBookTextWhenProvided() {
        val localized = context.copy(wholeBookPageText = "全文 42 / 100")
        assertEquals(
            "全文 42 / 100",
            ReaderTipValueFormatter.format(ReaderTipValueType.WHOLE_BOOK_PAGE, localized),
        )
        assertEquals(
            "全文 42 / 100  24.0%",
            ReaderTipValueFormatter.format(
                ReaderTipValueType.WHOLE_BOOK_PAGE_AND_PROGRESS,
                localized
            ),
        )
    }

    /** 三个图形占位符不产生文字：解析产物记下落点与样式。 */
    @Test
    fun graphicPlaceholdersYieldGraphics() {
        val value = ReaderTipValueFormatter.formatCustom(
            "{Time} {BatteryIcon} 第{PageIndex}页 {BatteryInside}{Battery}",
            context,
        )
        // 图标两侧的空格都留在文案里：12:34␠␠第2页␠（图标在两个空格之间、末尾空格之后）
        assertEquals("12:34  第2页 ", value.text)
        assertEquals(
            listOf(
                ReaderTipInlineGraphic(6, ReaderTipVisual.BATTERY_ICON),
                ReaderTipInlineGraphic(11, ReaderTipVisual.BATTERY_INNER),
                ReaderTipInlineGraphic(11, ReaderTipVisual.BATTERY_OUTER),
            ),
            value.graphics,
        )

        // 只有图形：文案为空
        val graphicOnly = ReaderTipValueFormatter.formatCustom("{Battery}", context)
        assertEquals("", graphicOnly.text)
        assertEquals(listOf(ReaderTipInlineGraphic(0, ReaderTipVisual.BATTERY_OUTER)), graphicOnly.graphics)

        // 未知记号与未闭合花括号原样保留
        assertEquals(
            ReaderTipCustomValue("{Unknown} {BookName"),
            ReaderTipValueFormatter.formatCustom("{Unknown} {BookName", context),
        )
        assertEquals(ReaderTipCustomValue(""), ReaderTipValueFormatter.formatCustom("", context))
    }

    /** 代入的取值不再被后序占位符替换（书名里恰好写着 `{Time}` 也不例外）。 */
    @Test
    fun substitutedValuesAreNotRescanned() {
        val tricky = context.copy(bookName = "{Time}")
        assertEquals(
            ReaderTipCustomValue("{Time} 12:34"),
            ReaderTipValueFormatter.formatCustom("{BookName} {Time}", tricky),
        )
    }

    /** 章还没排出任何页时页数未知：页码槽与 `{PageSize}`/`{PageRemaining}` 都给 `-`。 */
    @Test
    fun unknownChapterPageCountRendersDash() {
        val unknown = context.copy(
            pageCountText = ReaderTipValueFormatter.UNKNOWN_PAGE_COUNT,
            pageCount = 1,
        )
        assertEquals("2/-", ReaderTipValueFormatter.format(ReaderTipValueType.PAGE, unknown))
        assertEquals(
            "2/-  24.0%",
            ReaderTipValueFormatter.format(ReaderTipValueType.PAGE_AND_TOTAL, unknown),
        )
        assertEquals(
            "2/-|-",
            ReaderTipValueFormatter.format(
                ReaderTipValueType.CUSTOM,
                unknown,
                "{PageIndex}/{PageSize}|{PageRemaining}",
            ),
        )
    }
}
