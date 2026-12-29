package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderFontArea
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderFontSelection.File
import io.legado.app.eink.contract.ReaderTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 按区域写字体的统一写径（[ReaderFontArea.withSelection]）。正文直选；标题 /
 * 页眉处于跟随态时保持跟随正文，已自定义的字体文件保持不变——阅读器
 * （setBodyFont）与独立字体设置页（FontSettingsScreen，含从排版弹框按区域
 * 跳入）共用，保证两侧写径不漂移。
 */
class ReaderUnifiedFontTest {

    @Test
    fun `文件字体正文直选且标题页眉跟随正文`() {
        val style = ReaderTextStyle(
            bodyFont = ReaderFontSelection.Sans,
            titleFont = ReaderFontSelection.Sans,
            headerFont = ReaderFontSelection.Sans,
        )
        val unified = ReaderFontArea.BODY.withSelection(style, File("path-1"))
        assertEquals(File("path-1"), unified.bodyFont)
        assertEquals(ReaderFontSelection.FollowBody, unified.titleFont)
        assertEquals(ReaderFontSelection.FollowBody, unified.headerFont)
    }

    @Test
    fun `系统预设选择同样统一三处`() {
        val unified = ReaderFontArea.BODY.withSelection(
            ReaderTextStyle(bodyFont = File("path-1")),
            ReaderFontSelection.Mono,
        )
        assertEquals(ReaderFontSelection.Mono, unified.bodyFont)
        assertEquals(ReaderFontSelection.FollowBody, unified.titleFont)
        assertEquals(ReaderFontSelection.FollowBody, unified.headerFont)
    }

    @Test
    fun `其余排版字段保持不变`() {
        val style = ReaderTextStyle(textSize = 24, lineSpacing = 18, titleSize = 24)
        val unified = ReaderFontArea.BODY.withSelection(style, ReaderFontSelection.Serif)
        assertEquals(24, unified.textSize)
        assertEquals(18, unified.lineSpacing)
        assertEquals(24, unified.titleSize)
    }

    @Test
    fun `已自定义的标题与页眉字体不被正文字体变更重置`() {
        val style = ReaderTextStyle(
            bodyFont = File("body.ttf"),
            titleFont = File("title.ttf"),
            headerFont = File("header.ttf"),
        )
        val unified = ReaderFontArea.BODY.withSelection(style, ReaderFontSelection.Mono)
        assertEquals(ReaderFontSelection.Mono, unified.bodyFont)
        assertEquals(File("title.ttf"), unified.titleFont)
        assertEquals(File("header.ttf"), unified.headerFont)
    }

    @Test
    fun `标题页眉页脚只改本区域，其余字体字段不动`() {
        val style = ReaderTextStyle(
            bodyFont = File("body.ttf"),
            titleFont = ReaderFontSelection.FollowBody,
            headerFont = ReaderFontSelection.FollowBody,
            footerFont = ReaderFontSelection.FollowBody,
        )

        val titled = ReaderFontArea.TITLE.withSelection(style, File("title.ttf"))
        assertEquals(File("title.ttf"), titled.titleFont)
        assertEquals(File("body.ttf"), titled.bodyFont)
        assertEquals(ReaderFontSelection.FollowBody, titled.headerFont)
        assertEquals(ReaderFontSelection.FollowBody, titled.footerFont)

        assertEquals(
            File("header.ttf"),
            ReaderFontArea.HEADER.withSelection(style, File("header.ttf")).headerFont,
        )
        assertEquals(
            File("footer.ttf"),
            ReaderFontArea.FOOTER.withSelection(style, File("footer.ttf")).footerFont,
        )
        // 回到跟随正文：标题 / 页眉 / 页脚都能写回跟随态
        assertEquals(
            ReaderFontSelection.FollowBody,
            ReaderFontArea.TITLE.withSelection(titled, ReaderFontSelection.FollowBody).titleFont,
        )
    }

    @Test
    fun `改正文字体不动页脚`() {
        val style = ReaderTextStyle(footerFont = File("footer.ttf"), footerFollowHeader = false)

        val unified = ReaderFontArea.BODY.withSelection(style, ReaderFontSelection.Mono)

        assertEquals(File("footer.ttf"), unified.footerFont)
        assertEquals(false, unified.footerFollowHeader)
    }

    @Test
    fun `selectionOf 读出本区域的当前选择`() {
        val style = ReaderTextStyle(
            bodyFont = ReaderFontSelection.Serif,
            titleFont = File("title.ttf"),
            headerFont = ReaderFontSelection.FollowBody,
        )

        assertEquals(ReaderFontSelection.Serif, ReaderFontArea.BODY.selectionOf(style))
        assertEquals(File("title.ttf"), ReaderFontArea.TITLE.selectionOf(style))
        assertEquals(ReaderFontSelection.FollowBody, ReaderFontArea.HEADER.selectionOf(style))
        assertNull(ReaderFontArea.FOOTER.selectionOf(style))
    }
}
