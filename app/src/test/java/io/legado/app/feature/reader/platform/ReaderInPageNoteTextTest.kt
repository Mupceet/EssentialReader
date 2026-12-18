package io.legado.app.feature.reader.platform

import io.legado.app.feature.reader.core.cast.CastMarkers
import io.legado.app.feature.reader.core.source.ReaderChapterSource
import io.legado.app.feature.reader.core.source.ReaderChapterSourceParser
import io.legado.app.feature.reader.core.source.ReaderInPageNoteText
import io.legado.app.help.book.MixedContentSegments
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 注释正文提取（纯函数）：四种来源 + 长度上限。 */
class ReaderInPageNoteTextTest {

    private fun source(html: String, castLabels: Map<Int, String>? = null): ReaderChapterSource {
        val appearance = ReaderLocalPresentationResolver.resolve(Jsoup.parse(html).body().outerHtml())!!
        return ReaderChapterSourceParser.parse(
            0, "", MixedContentSegments.paragraphs(appearance.content, "", false),
            false, true, localPresentation = appearance,
            castLabels = castLabels,
        )
    }

    @Test
    fun `注释块锚点取整块文本`() {
        val current = source("<ol><li id='fn1'>注释甲</li><li id='fn2'>注释乙</li></ol>")
        val text = ReaderInPageNoteText.extract(current, "fn1", current.anchorPositions.getValue("fn1"))
        // 列表项可能带解析器生成的序号/项目符号：只断言取到的文本是该行的主体，且不串到下一项
        val line = current.semanticContent.lineSequence().first { "注释甲" in it }.trim()
        assertNotNull(text)
        assertTrue(line.endsWith(text!!))
        assertTrue(text.contains("注释甲"))
        assertFalse(text.contains("注释乙"))
    }

    @Test
    fun `隐式闭合的列表项同样取到注释`() {
        val current = source("<ol><li id='fn1'>注释甲<li id='fn2'>注释乙</ol>")
        val text = ReaderInPageNoteText.extract(current, "fn1", current.anchorPositions.getValue("fn1"))
        val line = current.semanticContent.lineSequence().first { "注释甲" in it }.trim()
        assertNotNull(text)
        assertTrue(line.endsWith(text!!))
        assertFalse(text.contains("注释乙"))
    }

    @Test
    fun `多段注释整体展示`() {
        val current = source("<aside id='n1'><p>段一</p><p>段二</p></aside>")
        val text = ReaderInPageNoteText.extract(current, "n1", current.anchorPositions.getValue("n1"))
        assertNotNull(text)
        assertTrue(text!!.startsWith("段一"))
        assertTrue(text.endsWith("段二"))
    }

    @Test
    fun `行内锚点取锚点起到段末`() {
        val current = source(
            "<p>正文<a href='#fn1'>[1]</a></p><p><a id='fn1'></a>注释内容</p>",
        )
        assertEquals(
            "注释内容",
            ReaderInPageNoteText.extract(current, "fn1", current.anchorPositions.getValue("fn1")),
        )
    }

    @Test
    fun `结构块锚点与未知锚点不展示`() {
        val heading = source("<h2 id='s1'>标题</h2><p>正文</p>")
        assertNull(ReaderInPageNoteText.extract(heading, "s1", heading.anchorPositions.getValue("s1")))
        val unknown = source("<p id='fn1'>注释</p>")
        assertNull(ReaderInPageNoteText.extract(unknown, "missing", 0))
    }

    @Test
    fun `超过长度上限不展示`() {
        val exact = source("<p id='n1'>" + "字".repeat(500) + "</p>")
        assertNotNull(ReaderInPageNoteText.extract(exact, "n1", exact.anchorPositions.getValue("n1")))
        val over = source("<p id='n1'>" + "字".repeat(501) + "</p>")
        assertNull(ReaderInPageNoteText.extract(over, "n1", over.anchorPositions.getValue("n1")))
    }

    @Test
    fun `注释内图片占位符不展示`() {
        val current = source("<p id='n1'>见图<img src='a.png'/>所示</p>")
        assertEquals(
            "见图所示",
            ReaderInPageNoteText.extract(current, "n1", current.anchorPositions.getValue("n1")),
        )
    }

    @Test
    fun `纯图片注释按无正文处理`() {
        val current = source("<p id='n1'><img src='a.png'/></p>")
        assertNull(ReaderInPageNoteText.extract(current, "n1", current.anchorPositions.getValue("n1")))
    }

    @Test
    fun `段中行内锚点从锚点起取文`() {
        val current = source("<p>甲<a id='fn1'></a>释文</p>")
        assertEquals(
            "释文",
            ReaderInPageNoteText.extract(current, "fn1", current.anchorPositions.getValue("fn1")),
        )
    }

    @Test
    fun `多角色标记不进入注释正文`() {
        // 定位按含标记的正文算（与完整模式同一把尺），但弹框文本里不许再见到标记
        val marker = CastMarkers.markerText("张三", "默认")!!
        val current = source("<p id='n1'>“你好。”他答。</p>", mapOf(0 to marker))
        val text = ReaderInPageNoteText.extract(current, "n1", current.anchorPositions.getValue("n1"))
        assertEquals("“你好。”他答。", text)
        assertFalse(text!!.contains("<<"))
    }

    @Test
    fun `多角色标记之后的注释块仍取到自身文本`() {
        // 标记只占前段的坐标，不得把后段注释块的取文起点带偏
        val marker = CastMarkers.markerText("张三", "默认")!!
        val current = source("<p id='n1'>“你好。”他答。</p><p id='n2'>注释乙</p>", mapOf(0 to marker))
        assertEquals(
            "注释乙",
            ReaderInPageNoteText.extract(current, "n2", current.anchorPositions.getValue("n2")),
        )
    }

    @Test
    fun `带标记解析时锚点位置落在锚点文本起点`() {
        // 跳转坐标按含标记的正文计（与实时正文同一坐标系）：锚点位置必须仍指到自身文本起点
        val marker = CastMarkers.markerText("张三", "默认")!!
        val current = source("<p id='n1'>“你好。”他答。</p><p id='n2'>注释乙</p>", mapOf(0 to marker))
        assertTrue(
            current.semanticContent.substring(current.anchorPositions.getValue("n2")).startsWith("注释乙"),
        )
    }
}
