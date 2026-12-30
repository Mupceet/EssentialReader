package io.legado.app.eink.feature.reader

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.feature.reader.ReaderTypographyItem.HEADER_FONT
import io.legado.app.eink.feature.reader.ReaderTypographyItem.TITLE_LINE_SPACING
import io.legado.app.eink.feature.reader.ReaderTypographyItem.TITLE_SEGMENT_SCALE
import io.legado.app.eink.feature.reader.ReaderTypographyItem.TITLE_SEGMENT_SPACING
import io.legado.app.eink.feature.reader.ReaderTypographyPages.page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「更多排版设置」弹框的自适应行布局：用可预期的假测量模拟手机窄屏
 * （真实内容宽约 278dp），锚定标签在上 / 控件在下、自定义展开位置、
 * 双列数值行单行与分页行高。
 */
class ReaderTypographyLayoutTest {

    private val catalog = fullReaderStyleCatalog()
    private val fontPath = "content://fonts/xw.ttf"
    private val fontOptions = listOf(ReaderFontOption("霞鹜文楷.ttf", fontPath))
    private val bodyStyle = TextStyle(fontSize = 16.sp)
    private val valueStyle = TextStyle(fontSize = 14.sp)

    /** 中文字按 16dp、数值按 8dp 估宽；足以复现手机窄屏下的常见折行。 */
    private val measure: (String, TextStyle) -> androidx.compose.ui.unit.Dp = { text, style ->
        (if (style == bodyStyle) 16 else 8).dp * text.length
    }

    private fun view(
        style: ReaderTextStyle = ReaderTextStyle(),
        titleSizeFollowBody: Boolean = true,
        catalog: ReaderStyleCatalog = this.catalog,
        highlightRulesSupported: Boolean = false,
    ) = ReaderTypographyView(style, titleSizeFollowBody, catalog, highlightRulesSupported)

    private fun layouts(
        rows: List<ReaderTypographyRow>,
        view: ReaderTypographyView,
        width: androidx.compose.ui.unit.Dp = 278.dp,
    ) = resolveReaderTypographyRowLayouts(
        rows = rows,
        view = view,
        fontOptions = fontOptions,
        contentWidth = width,
        measure = measure,
        bodyStyle = bodyStyle,
        valueStyle = valueStyle,
    )

    @Test
    fun `手机窄宽度下字体行标签在上，字重与成对数值行保持单行`() {
        val view = view()
        val rows = page("body.appearance").visibleRows(view, false)
        val result = layouts(rows, view)

        assertEquals(listOf(64, 48, 48, 48, 48, 48), result.map { it.heightDp })
        assertTrue(result[0].cells.single().stacked) // 字体四段
        assertFalse(result[1].cells.single().stacked) // 字重四段
        result.drop(3).forEach { row ->
            row.cells.forEach { cell -> assertFalse(cell.stacked) }
        }
    }

    @Test
    fun `内容变宽字体行回单行，自定义字体名单行在下方，双行在标签行右侧`() {
        val plain = view()
        val bodyRows = page("body.appearance").visibleRows(plain, false)
        assertFalse(layouts(bodyRows, plain, width = 320.dp)[0].cells.single().stacked)

        val custom = view(
            ReaderTextStyle(
                bodyFont = ReaderFontSelection.File(fontPath),
                headerFont = ReaderFontSelection.File(fontPath),
            ),
        )
        // 正文字体在 278dp 下仍是双行：字体名并入标签行右侧，高度仍 64
        val narrowFont = layouts(page("body.appearance").visibleRows(custom, false), custom)[0]
        assertTrue(narrowFont.cells.single().stacked)
        assertEquals(64, narrowFont.heightDp)

        // 页眉字体在 278dp 下单行，字体名另起一行：48 + 24
        val headerRows = page("header.appearance").visibleRows(custom, false)
        val headerFont = layouts(headerRows, custom).first { HEADER_FONT in it.row.items }
        assertFalse(headerFont.cells.single().stacked)
        assertEquals(72, headerFont.heightDp)

        // 更窄时选择行也折成双行，字体名并入标签行，高度回到 64
        val veryNarrow = layouts(headerRows, custom, width = 140.dp)
        val stacked = veryNarrow.first { HEADER_FONT in it.row.items }
        assertTrue(stacked.cells.single().stacked)
        assertEquals(64, stacked.heightDp)
    }

    @Test
    fun `弹框控件按内容宽度分档放大`() {
        val compact = readerTypographyMetrics(278.dp)
        val medium = readerTypographyMetrics(400.dp)
        val large = readerTypographyMetrics(512.dp)

        assertEquals(26.dp, compact.numberSideButtonWidth)
        assertEquals(32.dp, medium.numberSideButtonWidth)
        assertEquals(40.dp, large.numberSideButtonWidth)
        assertEquals(40.dp, compact.choiceMinOptionWidth)
        assertEquals(56.dp, medium.choiceMinOptionWidth)
        assertEquals(80.dp, large.choiceMinOptionWidth)
        assertEquals(36.dp, compact.controlHeight)
        assertEquals(40.dp, medium.controlHeight)
        assertEquals(44.dp, large.controlHeight)
        assertEquals(64, compact.stackedRowHeightDp)
        assertEquals(68, medium.stackedRowHeightDp)
        assertEquals(72, large.stackedRowHeightDp)
    }

    @Test
    fun `宽屏下控件档位放大且正文外观保持单行`() {
        val view = view()
        val rows = page("body.appearance").visibleRows(view, false)
        val result = layouts(rows, view, width = 512.dp)

        result.forEach { row ->
            assertEquals(48, row.heightDp)
            assertTrue(row.cells.none { it.stacked })
        }
        val numberWidths = result.flatMap { it.cells }.mapNotNull { it.numberValueWidth }
        assertTrue(numberWidths.isNotEmpty())
        assertTrue(numberWidths.all { it >= 40.dp })
    }

    @Test
    fun `标题高级三条数值行各自单行，并排长标签才回退标签在上`() {
        val view = view()
        val rows = page("title.advanced").visibleRows(view, false)
        val lastThree = layouts(rows, view).takeLast(3)
        assertEquals(
            listOf(
                listOf(TITLE_SEGMENT_SPACING),
                listOf(TITLE_LINE_SPACING),
                listOf(TITLE_SEGMENT_SCALE),
            ),
            lastThree.map { it.row.items },
        )
        lastThree.forEach { layout ->
            assertFalse(layout.cells.single().stacked)
            assertEquals(48, layout.heightDp)
        }

        // 人为把四字标签与「行距」并排，验证窄屏下仍会回退为标签在上
        val longLabel = ReaderTypographyRow(listOf(TITLE_LINE_SPACING, TITLE_SEGMENT_SPACING))
        val fallback = layouts(listOf(longLabel), view).single()
        assertFalse(fallback.cells[0].stacked)
        assertTrue(fallback.cells[1].stacked)
        assertEquals(64, fallback.heightDp)
    }

    @Test
    fun `相同当前文案的数值按钮等宽，不受取值范围影响`() {
        val label = { value: Int -> "%.1f倍".format(value / 10f) }
        val segmentSpacing = ReaderNumberSpec(12, -30..30, label)
        val lineSpacing = ReaderNumberSpec(12, 0..200, label)

        assertEquals("1.2倍", segmentSpacing.valueLabel(segmentSpacing.value))
        assertEquals("1.2倍", lineSpacing.valueLabel(lineSpacing.value))
        assertEquals(
            readerNumberValueWidth(segmentSpacing, measure, valueStyle),
            readerNumberValueWidth(lineSpacing, measure, valueStyle),
        )
    }

    @Test
    fun `条件全开时窄屏和阅读器宽屏在收紧后的行区仍为单页`() {
        val fullest = view(
            ReaderTextStyle(
                bodyFont = ReaderFontSelection.File(fontPath),
                titleFont = ReaderFontSelection.File(fontPath),
                headerFont = ReaderFontSelection.File(fontPath),
                footerFont = ReaderFontSelection.File(fontPath),
                bodyWeight = 700,
                titleWeight = 700,
                bodyUnderline = true,
                bodyUnderlineDashed = true,
                titleSegmentMode = 1,
                footerFollowHeader = false,
            ),
            titleSizeFollowBody = false,
            highlightRulesSupported = true,
        )
        val pages = ReaderTypographyPages.pages + ReaderTypographyPages.underlineSubPage
        for (width in listOf(278.dp, 446.dp, 512.dp)) {
            for (page in pages) {
                val rows = page.visibleRows(fullest, true)
                val result = layouts(rows, fullest, width)
                val physical = paginateReaderTypographyPage(
                    page,
                    result,
                    capacityDp = READER_TYPOGRAPHY_MAX_ROW_AREA_DP,
                    pagerHeightDp = READER_PAGER_HEIGHT_DP,
                )
                assertEquals("${page.id} 在 $width 下不应拆页", 1, physical.size)
            }
        }
    }
}
