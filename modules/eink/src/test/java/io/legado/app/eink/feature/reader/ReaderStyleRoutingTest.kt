package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.FallbackReaderStyleCatalog
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds
import io.legado.app.eink.contract.ReaderTextStyle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderStyleRoutingTest {

    private val catalog = FallbackReaderStyleCatalog.create()

    @Test
    fun `无变更不重排`() {
        val style = ReaderTextStyle()
        assertFalse(styleChangeNeedsRelayout(catalog, style, style))
    }

    @Test
    fun `页眉左右边距变更不重排`() {
        val old = ReaderTextStyle()
        val new = old.copy(headerPaddingLeft = 20)
        assertFalse(styleChangeNeedsRelayout(catalog, old, new))
    }

    @Test
    fun `页眉上下边距变更需重排`() {
        val old = ReaderTextStyle()
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(headerPaddingTop = 4)))
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(footerPaddingBottom = 8)))
    }

    @Test
    fun `正文字号与边距变更需重排`() {
        val old = ReaderTextStyle()
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(textSize = 22)))
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(paddingLeft = 20)))
    }

    @Test
    fun `目录缺失的参数默认需要重排`() {
        val old = ReaderTextStyle()
        // 标题字号不在回落目录——保守按需重排处理
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(titleSize = 30)))
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(bodyFont = ReaderFontSelection.Serif)))
    }

    @Test
    fun `0_8_5入账参数按目录标记路由`() {
        // 与宿主目录同形：两端/底部对齐与页脚跟随开关影响分页，槽位内容只换文本
        val hostLike = ReaderStyleCatalog(
            listOf(
                ReaderStyleParam.Toggle(ReaderStyleParamIds.BODY_FULL_JUSTIFY, true, true, true),
                ReaderStyleParam.Toggle(ReaderStyleParamIds.BODY_BOTTOM_JUSTIFY, true, true, true),
                ReaderStyleParam.Toggle(ReaderStyleParamIds.FOOTER_FOLLOW_HEADER, true, true, true),
                ReaderStyleParam.Choice(
                    ReaderStyleParamIds.HEADER_LEFT_CONTENT, true, false,
                    listOf(ReaderStyleParam.Choice.Option(0, "无")), 0,
                ),
            )
        )
        val old = ReaderTextStyle()
        assertTrue(styleChangeNeedsRelayout(hostLike, old, old.copy(bodyFullJustify = false)))
        assertTrue(styleChangeNeedsRelayout(hostLike, old, old.copy(bodyBottomJustify = false)))
        assertTrue(styleChangeNeedsRelayout(hostLike, old, old.copy(footerFollowHeader = false)))
        assertFalse(styleChangeNeedsRelayout(hostLike, old, old.copy(headerLeftContent = 1)))
        // 目录缺失仍保守重排
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(headerLeftContent = 1)))
    }

    @Test
    fun `槽位自定义模板按目录标记路由`() {
        // 与宿主同形：模板只换槽位文本，不影响分页
        val hostLike = ReaderStyleCatalog(
            listOf(
                ReaderStyleParam.Text(
                    ReaderStyleParamIds.HEADER_LEFT_TEMPLATE, true, false,
                    placeholders = listOf(ReaderStyleParam.Text.Placeholder("{Time}", "时间")),
                ),
            ),
        )
        val old = ReaderTextStyle()
        assertFalse(styleChangeNeedsRelayout(hostLike, old, old.copy(headerLeftTemplate = "{Time}")))
        // 目录缺失仍保守重排
        assertTrue(styleChangeNeedsRelayout(catalog, old, old.copy(headerLeftTemplate = "{Time}")))
    }
}
