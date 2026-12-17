package io.legado.app.feature.reader.platform

import io.legado.app.feature.reader.core.source.ReaderChapterSource
import io.legado.app.feature.reader.core.source.ReaderChapterSourceParser
import io.legado.app.help.book.MixedContentSegments
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锚点分类（页内注释弹框取文的解析侧）：带 id/name 的注释块标签元素记录
 * 自身源码范围；行内元素上的锚点只登记 id（正文取「锚点起到所在段末」）；
 * 标题等结构块上的锚点两者都不记（章内目录/分节锚点，按跳转处理）。
 */
class JsoupReaderPresentationAnchorBlockTest {

    private fun source(html: String): ReaderChapterSource {
        val appearance = ReaderLocalPresentationResolver.resolve(Jsoup.parse(html).body().outerHtml())!!
        return ReaderChapterSourceParser.parse(
            0, "", MixedContentSegments.paragraphs(appearance.content, "", false),
            false, true, localPresentation = appearance,
        )
    }

    @Test
    fun `列表项锚点记录元素自身范围`() {
        val current = source("<ol><li id='fn1'>注释甲</li><li id='fn2'>注释乙</li></ol>")
        assertEquals(setOf("fn1", "fn2"), current.anchorBlocks.keys)
        assertTrue(current.inlineAnchors.isEmpty())
        val text = current.semanticContent
        val block = current.anchorBlocks.getValue("fn1")
        assertTrue(text.substring(block.first, block.last + 1).contains("注释甲"))
        assertFalse(text.substring(block.first, block.last + 1).contains("注释乙"))
    }

    @Test
    fun `多段注释块覆盖全部段落`() {
        val current = source("<aside id='n1'><p>段一</p><p>段二</p></aside>")
        val text = current.semanticContent
        val block = current.anchorBlocks.getValue("n1")
        val covered = text.substring(block.first, block.last + 1)
        assertTrue(covered.contains("段一"))
        assertTrue(covered.contains("段二"))
    }

    @Test
    fun `行内锚点只登记 id`() {
        val current = source(
            "<p>正文<a href='#fn1'>[1]</a></p><p><a id='fn1'></a>注释内容</p>",
        )
        assertTrue(current.inlineAnchors.contains("fn1"))
        assertFalse(current.anchorBlocks.containsKey("fn1"))
    }

    @Test
    fun `隐式闭合的注释块锚点不会两头落空`() {
        // 没有 </li>：jsoup 对隐式闭合元素给不给结束位置取决于闭合方式，两种情况下
        // 注释块锚点都必须落在可取文的分类里（元素范围或行内锚点），不能两头落空
        val current = source("<ol><li id='fn1'>注释甲<li id='fn2'>注释乙</ol>")
        for (id in listOf("fn1", "fn2")) {
            val block = current.anchorBlocks[id]
            val inline = id in current.inlineAnchors
            assertTrue("$id 既无元素范围也未登记为行内锚点", block != null || inline)
            if (block != null) {
                val covered = current.semanticContent.substring(block.first, block.last + 1)
                assertTrue("$id 的元素范围未覆盖自身文本：$covered", covered.contains(if (id == "fn1") "注释甲" else "注释乙"))
            }
            // 跳转位置照旧存在（完整模式跳转依赖，行为不变）
            assertTrue(current.anchorPositions.containsKey(id))
        }
    }

    @Test
    fun `标题锚点不当作注释`() {
        val current = source("<h2 id='s1'>标题</h2><p>正文</p>")
        assertFalse(current.anchorBlocks.containsKey("s1"))
        assertFalse(current.inlineAnchors.contains("s1"))
        // 锚点位置本身照旧存在（完整模式跳转依赖，行为不变）
        assertTrue(current.anchorPositions.containsKey("s1"))
    }
}
