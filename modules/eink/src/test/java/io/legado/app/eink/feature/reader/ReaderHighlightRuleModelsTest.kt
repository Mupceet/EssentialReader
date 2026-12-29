package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus
import io.legado.app.eink.contract.ReaderHighlightRuleLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 高亮规则管理页的纯逻辑层：档位换算、文案、校验（见 [ReaderHighlightRuleModels.kt]）。
 */
class ReaderHighlightRuleModelsTest {

    @Test
    fun `线宽线距按 0_1dp 一档往返，命中字距行距按 0_5dp 一档往返`() {
        val dial = HighlightRuleDial

        assertEquals(10, dial.widthIndex(1.0f))
        assertEquals(1.0f, dial.widthValue(10))
        assertEquals(100, dial.widthIndex(12f))   // 越界钳到上限 10dp
        assertEquals(1, dial.widthIndex(0f))      // 下限 0.1dp
        assertEquals("1.0", dial.tenthLabel(10))

        assertEquals(20, dial.offsetIndex(2.0f))
        assertEquals(2.0f, dial.offsetValue(20))
        assertEquals(0, dial.offsetIndex(-1f))

        assertEquals(5, dial.spacingIndex(2.5f))
        assertEquals(2.5f, dial.spacingValue(5))
        assertEquals(80, dial.spacingIndex(99f))
        assertEquals("2.5", dial.spacingLabel(5))
    }

    @Test
    fun `档位范围与契约的取值范围一致`() {
        // 0.1dp 一档：0.1..10dp → 1..100；0..20dp → 0..200；0.5dp 一档：0..40dp → 0..80
        assertEquals(
            (ReaderHighlightRuleLimits.UNDERLINE_WIDTH_MAX * 10).toInt(),
            HighlightRuleDial.underlineWidth.last,
        )
        assertEquals(
            (ReaderHighlightRuleLimits.MATCH_SPACING_MAX * 2).toInt(),
            HighlightRuleDial.matchSpacing.last,
        )
        assertEquals(
            ReaderHighlightRuleLimits.FONT_SIZE_OFFSET_MIN..ReaderHighlightRuleLimits.FONT_SIZE_OFFSET_MAX,
            HighlightRuleDial.fontSizeOffset,
        )
    }

    @Test
    fun `字号偏移文案：0 显示 0，正数带加号`() {
        assertEquals("0", HighlightRuleDial.fontSizeLabel(0))
        assertEquals("+3", HighlightRuleDial.fontSizeLabel(3))
        assertEquals("-2", HighlightRuleDial.fontSizeLabel(-2))
    }

    @Test
    fun `下划线样式与作用范围文案`() {
        val r = ReaderHighlightRule
        assertEquals("无", underlineModeLabel(r.UNDERLINE_NONE))
        assertEquals("实线", underlineModeLabel(r.UNDERLINE_SOLID))
        assertEquals("虚线", underlineModeLabel(r.UNDERLINE_DASHED))
        assertEquals("波浪", underlineModeLabel(r.UNDERLINE_WAVE))
        assertEquals("双线", underlineModeLabel(r.UNDERLINE_DOUBLE))
        assertEquals("自定义SVG", underlineModeLabel(r.UNDERLINE_SVG))
        assertEquals("删除线", underlineModeLabel(r.UNDERLINE_STRIKE))
        assertEquals("荧光", underlineModeLabel(r.UNDERLINE_MARK))
        // 界面提供的选项不含 SVG（墨水屏不渲染），其余六种加「无」
        assertEquals(7, HIGHLIGHT_UNDERLINE_MODES.size)
        assertTrue(r.UNDERLINE_SVG !in HIGHLIGHT_UNDERLINE_MODES)

        assertEquals(listOf(0, 1, 2), HIGHLIGHT_SCOPE_VALUES)
        assertEquals(1, scopeIndex(r.TARGET_TITLE))
        assertEquals(0, scopeIndex(99))
        assertEquals(r.TARGET_BODY, scopeValue(2))
    }

    @Test
    fun `字重只取三档，档外取值落到最接近的一档`() {
        assertEquals(0, weightIndex(300))
        assertEquals(1, weightIndex(400))
        assertEquals(2, weightIndex(700))
        assertEquals(1, weightIndex(500))
        assertEquals(2, weightIndex(650))
        assertEquals(listOf(300, 400, 700), ReaderHighlightRuleLimits.FONT_WEIGHTS)
    }

    @Test
    fun `颜色文案：未设是默认，灰阶报档名，其它颜色报十六进制`() {
        assertEquals("默认", grayLabel(null))
        assertEquals("黑", grayLabel(0xFF000000.toInt()))
        assertEquals("浅灰", grayLabel(0xFFC8C8C8.toInt()))
        // 与完整模式同形：八位 #AARRGGBB（半透明背景色靠透明度区分）
        assertEquals("#FFFF8C00", grayLabel(0xFFFF8C00.toInt()))
    }

    @Test
    fun `规则名逐级回落：名称 → 正则 → 未命名`() {
        assertEquals("对话高亮", ReaderHighlightRule(id = "a", name = "对话高亮", pattern = "x").displayName())
        assertEquals("《.+》", ReaderHighlightRule(id = "a", pattern = "《.+》").displayName())
        assertEquals("未命名规则", ReaderHighlightRule(id = "a").displayName())
    }

    @Test
    fun `样式摘要只列看得见的项，作用范围打头、绑定收尾`() {
        val plain = ReaderHighlightRule(id = "a")
        assertEquals("作用于全部 · 无样式 · 全局", plain.summary())

        val full = ReaderHighlightRule(
            id = "a",
            targetScope = ReaderHighlightRule.TARGET_TITLE,
            textColor = 0xFF555555.toInt(),
            bgColor = 0x20FFEB3B,
            underlineMode = ReaderHighlightRule.UNDERLINE_WAVE,
            underlineWidth = 0.5f,
            fontSizeOffset = 2,
            isItalic = true,
            fontWeight = 700,
            fontPath = "/fonts/a.ttf",
            letterSpacingBefore = 1.5f,
            letterSpacingAfter = 0f,
            lineSpacingTop = 0f,
            lineSpacingBottom = 2f,
            profiles = listOf("夜间"),
        )
        assertEquals(
            "作用于标题 · 字色 深灰 · 背景色 #20FFEB3B · 波浪 · 字号+2 · 斜体 · 粗体 · 自定义字体 · " +
                "命中字距 1.5 / 0.0 · 命中行距 0.0 / 2.0 · 排版 夜间",
            full.summary(),
        )
        // 常规字重不算样式
        assertEquals(
            "作用于全部 · 无样式 · 全局",
            ReaderHighlightRule(id = "a", fontWeight = 400, underlineWidth = 3f).summary(),
        )
    }

    @Test
    fun `应用排版与字体文案`() {
        assertEquals("全局", profilesLabel(emptyList()))
        assertEquals("日间、夜间", profilesLabel(listOf("日间", "夜间")))
        assertEquals("默认", ruleFontLabel(null, emptyList()))
        // 枚举里没有的路径退回路径末段
        assertEquals("a.ttf", ruleFontLabel("/fonts/a.ttf", emptyList()))
    }

    @Test
    fun `正则校验：空着合法，能编译才合法`() {
        assertNull(validateHighlightPattern(""))
        assertNull(validateHighlightPattern("   "))
        assertNull(validateHighlightPattern("“[^”]{1,120}”"))
        assertTrue(validateHighlightPattern("([ unclosed")!!.startsWith("正则无效"))
    }

    @Test
    fun `导入项状态文案`() {
        assertEquals("新增", importStatusLabel(ReaderHighlightRuleImportStatus.NEW))
        assertEquals("更新", importStatusLabel(ReaderHighlightRuleImportStatus.UPDATE))
        assertEquals("已有", importStatusLabel(ReaderHighlightRuleImportStatus.EXISTING))
    }

    @Test
    fun `示例文本：空回落默认句，默认句钉死命中段，改文本后退回正则`() {
        val blank = ReaderHighlightRule(id = "a", pattern = "好")
        val sample = blank.previewSampleText()
        assertEquals(HIGHLIGHT_PREVIEW_DEFAULT_SAMPLE, sample)
        val hit = blank.previewHitRange(sample)
        assertEquals(HIGHLIGHT_PREVIEW_SAMPLE_HIT, sample.substring(hit!!.first, hit.last + 1))

        val custom = ReaderHighlightRule(id = "b", sampleText = "她说：我是李四。走了")
        assertEquals("她说：我是李四。走了", custom.previewSampleText())
        assertEquals(3..7, custom.previewHitRange())

        // 用户把示例句改得含命中段时钉字面；不含时才退回按正则命中
        val noLiteral = ReaderHighlightRule(id = "c", pattern = "出发", sampleText = "她轻声说：今晚就出发。")
        assertEquals("出发", noLiteral.previewSampleText().substring(
            noLiteral.previewHitRange()!!.first,
            noLiteral.previewHitRange()!!.last + 1,
        ))
        // 正则也匹配不到：没有上样区间
        assertNull(
            ReaderHighlightRule(id = "d", pattern = "出发", sampleText = "她轻声说：今晚就走。")
                .previewHitRange(),
        )
        // 没有正则：没有上样区间
        assertNull(ReaderHighlightRule(id = "e", sampleText = "她轻声说：今晚就走。").previewHitRange())
    }

    @Test
    fun `样式页翻页：整页放得下不翻页，放不下按行高贪心`() {
        // 一页放得下：单页
        assertEquals(listOf(0..3), paginateHighlightStyleRows(listOf(48, 48, 72, 72), 250))
        // 放不下：每页 220dp，前三行 48+48+72=168 装得下，第四行 72 另起
        assertEquals(
            listOf(0..2, 3..3),
            paginateHighlightStyleRows(listOf(48, 48, 72, 72), 220),
        )
        // 单行超过每页容量：也至少放一行，不丢行
        assertEquals(
            listOf(0..0, 1..1),
            paginateHighlightStyleRows(listOf(100, 48), 80),
        )
        assertEquals(emptyList<IntRange>(), paginateHighlightStyleRows(emptyList(), 100))
    }
}
