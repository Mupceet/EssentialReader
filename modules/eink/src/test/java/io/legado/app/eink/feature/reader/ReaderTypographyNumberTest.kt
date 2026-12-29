package io.legado.app.eink.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderTypographyNumberTest {

    private fun parse(text: String, range: IntRange = 1..9, label: (Int) -> String = { "$it" }) =
        parseReaderNumberInput(text, range, label)

    @Test
    fun `数值输入初值取标签中的数字并去掉正号`() {
        assertEquals("25", readerNumberText("25"))
        assertEquals("5", readerNumberText("+5"))
        assertEquals("-4", readerNumberText("-4"))
        assertEquals("1.1", readerNumberText("1.1倍"))
        assertEquals("3", readerNumberText("第3字"))
        assertNull(readerNumberText("未设置"))
    }

    @Test
    fun `范围提示沿用档位两端文案`() {
        assertEquals("1 ~ 9", readerNumberRangeText(1..9) { "$it" })
        assertEquals("1字 ~ 9字", readerNumberRangeText(1..9) { "${it}字" })
        assertEquals("0.0倍 ~ 3.0倍", readerNumberRangeText(0..30) { "%.1f倍".format(it / 10f) })
    }

    @Test
    fun `合法输入接受小数并落到最近档位，越界和非法输入拒绝`() {
        assertEquals(ReaderNumberInputResult.Accepted(3), parse("3"))
        assertEquals(ReaderNumberInputResult.Accepted(3), parse("3.0"))
        assertEquals(ReaderNumberInputResult.Accepted(3), parse("3,0"))
        assertEquals(ReaderNumberInputResult.Accepted(3), parse(" 3 "))
        // 1..9 每 1 一档：3.6 收到 4
        assertEquals(ReaderNumberInputResult.Accepted(4), parse("3.6"))
        assertEquals(ReaderNumberInputResult.Rejected("请输入数字"), parse("abc"))
        assertEquals(ReaderNumberInputResult.Rejected("请输入数字"), parse(""))
        assertEquals(ReaderNumberInputResult.Rejected("超出范围"), parse("10"))
        assertEquals(ReaderNumberInputResult.Rejected("超出范围"), parse("0"))
    }

    @Test
    fun `带符号的取值范围也可直接输入负数与正数`() {
        val label = { value: Int -> if (value > 0) "+$value" else "$value" }
        assertEquals(ReaderNumberInputResult.Accepted(-4), parse("-4", -4..8, label))
        assertEquals(ReaderNumberInputResult.Accepted(8), parse("+8", -4..8, label))
        assertEquals(ReaderNumberInputResult.Accepted(8), parse("8", -4..8, label))
        assertEquals(ReaderNumberInputResult.Rejected("超出范围"), parse("-5", -4..8, label))
    }
}
