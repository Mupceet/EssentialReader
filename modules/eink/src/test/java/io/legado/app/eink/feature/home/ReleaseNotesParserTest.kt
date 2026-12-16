package io.legado.app.eink.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 更新日志 Markdown 受控子集的解析行为基线：行级块分类与行内粗体/链接。
 */
class ReleaseNotesParserTest {

    @Test
    fun `classifies headings bullets divider and paragraph`() {
        val blocks = parseReleaseNotes(
            """
            # 更新日志

            **此版本为测试版，会存在不稳定问题。**

            ## 3.26.17（测试）

            ### 新增

            * 墨水屏阅读页显示页眉、页脚分隔线
            - 链接见 [发布页](https://github.com/Mupceet/EssentialReader)
            ----
            感谢使用
            """.trimIndent()
        )

        assertEquals(
            listOf(
                ReleaseNoteBlock.Heading(1, listOf(ReleaseNoteSegment("更新日志"))),
                ReleaseNoteBlock.Paragraph(
                    listOf(
                        ReleaseNoteSegment("此版本为测试版，会存在不稳定问题。", bold = true)
                    )
                ),
                ReleaseNoteBlock.Heading(2, listOf(ReleaseNoteSegment("3.26.17（测试）"))),
                ReleaseNoteBlock.Heading(3, listOf(ReleaseNoteSegment("新增"))),
                ReleaseNoteBlock.Bullet(
                    listOf(ReleaseNoteSegment("墨水屏阅读页显示页眉、页脚分隔线"))
                ),
                ReleaseNoteBlock.Bullet(
                    listOf(
                        ReleaseNoteSegment("链接见 "),
                        ReleaseNoteSegment(
                            "发布页",
                            url = "https://github.com/Mupceet/EssentialReader",
                        ),
                    )
                ),
                ReleaseNoteBlock.Divider,
                ReleaseNoteBlock.Paragraph(listOf(ReleaseNoteSegment("感谢使用"))),
            ),
            blocks,
        )
    }

    @Test
    fun `drops blank lines and handles indentation`() {
        val blocks = parseReleaseNotes("\n  * 缩进列表行  \n\n\n普通行\n")

        assertEquals(
            listOf(
                ReleaseNoteBlock.Bullet(listOf(ReleaseNoteSegment("缩进列表行"))),
                ReleaseNoteBlock.Paragraph(listOf(ReleaseNoteSegment("普通行"))),
            ),
            blocks,
        )
    }

    @Test
    fun `bold intro line is paragraph not bullet`() {
        val blocks = parseReleaseNotes("**加粗开头**：没有列表标记")

        assertEquals(
            listOf(
                ReleaseNoteBlock.Paragraph(
                    listOf(
                        ReleaseNoteSegment("加粗开头", bold = true),
                        ReleaseNoteSegment("：没有列表标记"),
                    )
                )
            ),
            blocks,
        )
    }

    @Test
    fun `empty markdown yields no blocks`() {
        assertEquals(emptyList<ReleaseNoteBlock>(), parseReleaseNotes(""))
    }

    @Test
    fun `inline plain text passes through`() {
        assertEquals(listOf(ReleaseNoteSegment("普通文本")), parseNoteInline("普通文本"))
        assertEquals(emptyList<ReleaseNoteSegment>(), parseNoteInline(""))
    }

    @Test
    fun `inline extracts bold and link`() {
        assertEquals(
            listOf(
                ReleaseNoteSegment("前缀 "),
                ReleaseNoteSegment("新功能", bold = true),
                ReleaseNoteSegment("，见 "),
                ReleaseNoteSegment("发布页", url = "https://example.com/release"),
                ReleaseNoteSegment(" 后缀"),
            ),
            parseNoteInline("前缀 **新功能**，见 [发布页](https://example.com/release) 后缀"),
        )
    }

    @Test
    fun `inline link with empty url falls back to plain text`() {
        assertEquals(listOf(ReleaseNoteSegment("文字")), parseNoteInline("[文字]()"))
    }

    @Test
    fun `inline unclosed syntax stays literal`() {
        assertEquals(listOf(ReleaseNoteSegment("**未闭合")), parseNoteInline("**未闭合"))
        assertEquals(
            listOf(ReleaseNoteSegment("a [b](c 残缺")),
            parseNoteInline("a [b](c 残缺"),
        )
    }
}
