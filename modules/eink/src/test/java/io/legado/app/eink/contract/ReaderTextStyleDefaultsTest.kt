package io.legado.app.eink.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderTextStyleDefaultsTest {

    @Test
    fun `协商扩展字段默认全部为null即不跨桥写`() {
        val style = ReaderTextStyle()
        assertNull(style.bodyFont)
        assertNull(style.bodyWeight)
        assertNull(style.titleFont)
        assertNull(style.titleWeight)
        assertNull(style.titleMode)
        assertNull(style.titleSize)
        assertNull(style.titleTopSpacing)
        assertNull(style.titleBottomSpacing)
        assertNull(style.titleLineSpacing)
        assertNull(style.headerFont)
        assertNull(style.headerMode)
        assertNull(style.headerSize)
        assertNull(style.footerSize)
        assertNull(style.headerDivider)
        assertNull(style.footerVisible)
        assertNull(style.footerDivider)
        // 0.8.1 参数总账补全：整页下划线族 + 标题分段族
        assertNull(style.bodyUnderline)
        assertNull(style.bodyUnderlineWidth)
        assertNull(style.bodyUnderlineOffset)
        assertNull(style.bodyUnderlineExtend)
        assertNull(style.bodyUnderlineDashed)
        assertNull(style.bodyUnderlineDashOn)
        assertNull(style.bodyUnderlineDashOff)
        assertNull(style.titleSegmentMode)
        assertNull(style.titleSegmentDistance)
        assertNull(style.titleSegmentDelimiter)
        assertNull(style.titleSegmentScale)
        // 0.8.3 勘误入账：副标题间距
        assertNull(style.titleSegmentSpacing)
        assertNull(style.bodyItalic)
        assertNull(style.footerFont)
        // 0.8.7 入账：两端/底部对齐、页脚跟随开关、六个槽位内容类型
        assertNull(style.bodyFullJustify)
        assertNull(style.bodyBottomJustify)
        assertNull(style.footerFollowHeader)
        assertNull(style.headerLeftContent)
        assertNull(style.headerMiddleContent)
        assertNull(style.headerRightContent)
        assertNull(style.footerLeftContent)
        assertNull(style.footerMiddleContent)
        assertNull(style.footerRightContent)
    }

    @Test
    fun `存量字段默认值不变`() {
        val style = ReaderTextStyle()
        assertEquals(20, style.textSize)
        assertEquals(2, style.indentChars)
        assertEquals(12, style.lineSpacing)
        assertEquals(16, style.paddingLeft)
    }
}
