package io.legado.app.feature.reader.core.source

import io.legado.app.feature.reader.core.cast.CastMarkers
import io.legado.app.feature.reader.core.semantic.ReaderSemanticContract

/**
 * 页内注释正文提取（书内链接目标 → 可展示的注释文本），纯函数。
 *
 * 两种来源：
 * - 注释块锚点（[ReaderChapterSource.anchorBlocks]）：列表项、aside、段落等
 *   元素的自身范围；
 * - 行内锚点（[ReaderChapterSource.inlineAnchors]，旧版 EPUB 的
 *   `<a id="n"></a>注释` 写法）：锚点起到所在正文块结束。
 *
 * 多角色标记与注释内图片都不进弹框：先删朗读注入的 `<<角色（池）>>` 标记、
 * 再剔除图片占位符，然后判空与限长；纯图片注释视同无可展示正文。
 *
 * 返回 null = 无可展示正文，调用方按「跳转到注释位置」处理：结构块锚点
 * （标题/整章）、未知锚点、范围为空、正文超过 [MAX_LENGTH]。
 */
object ReaderInPageNoteText {

    /** 可弹框展示的注释长度上限（UTF-16 单元）；超过按跳转处理，不截断展示。 */
    const val MAX_LENGTH = 500

    /**
     * @param fragment 链接片段（已解码，不含 `#`）
     * @param anchorPosition 锚点在 [ReaderChapterSource.semanticContent] 中的位置
     */
    fun extract(source: ReaderChapterSource, fragment: String, anchorPosition: Int): String? {
        val content = source.semanticContent
        if (content.isEmpty()) return null
        val block = source.anchorBlocks[fragment]
        val start: Int
        val endExclusive: Int
        if (block != null) {
            start = block.first
            endExclusive = block.last + 1
        } else if (fragment in source.inlineAnchors) {
            start = anchorPosition
            endExclusive = containingBlockEnd(source, anchorPosition, content)
        } else {
            return null
        }
        if (start < 0 || endExclusive <= start || endExclusive > content.length) return null
        val text = CastMarkers.strip(content.substring(start, endExclusive))
            .filter { it != ReaderSemanticContract.IMAGE_CHAR }
            .trim()
        if (text.isEmpty() || text.length > MAX_LENGTH) return null
        return text
    }

    /** 锚点所在正文块的结束位置（不含）；找不到块时退到语义正文里的本段末尾。 */
    private fun containingBlockEnd(source: ReaderChapterSource, position: Int, content: String): Int {
        source.blocks
            .filterIsInstance<ReaderChapterSourceBlock.Paragraph>()
            .filter { it.items.isNotEmpty() }
            .firstOrNull { it.chapterPosition <= position && position < blockEnd(it) }
            ?.let { return blockEnd(it) }
        val newline = content.indexOf('\n', position)
        return if (newline >= 0) newline else content.length
    }

    private fun blockEnd(block: ReaderChapterSourceBlock.Paragraph): Int =
        block.items.maxOf { item ->
            item.chapterPosition + when (item) {
                is ReaderChapterInlineSource.Text -> item.value.length
                is ReaderChapterInlineSource.Image, is ReaderChapterInlineSource.BlankLine -> 1
                is ReaderChapterInlineSource.BgmScene -> 0
            }
        }
}
