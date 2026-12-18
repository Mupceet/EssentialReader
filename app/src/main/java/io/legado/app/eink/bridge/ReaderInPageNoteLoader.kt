package io.legado.app.eink.bridge

import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.repository.BookRepository
import io.legado.app.eink.contract.ReaderEngine.ReaderInPageNoteResult
import io.legado.app.feature.reader.core.source.ReaderChapterSource
import io.legado.app.feature.reader.core.source.ReaderChapterSourceParser
import io.legado.app.feature.reader.core.source.ReaderInPageNoteText
import io.legado.app.feature.reader.platform.AndroidReaderHtmlSemanticTextResolver
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.ContentProcessor
import io.legado.app.help.book.isLocal
import io.legado.app.model.localBook.LocalBookSemanticHtml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 墨水屏页内注释加载器：书内链接 → 注释正文（[io.legado.app.eink.contract.ReaderEngine.loadInPageNote]
 * 的宿主侧编排）。只对本地书成立——书内链接本身只对 EPUB/MOBI/Markdown 解析。
 *
 * 定位复用完整模式内链跳转的同一把尺 [LocalBookSemanticHtml.resolveInternalLinkTarget]
 * （章节 URL + 片段锚点），同一本书两种模式落到同一位置。目标章的排版输入
 * 按需解析一次并复用（定位探锚与取文通常命中同一章）。
 *
 * 判定顺序：非本地书 / 非书内链接 / 无目录 / 定位失败 → NotFound；取到正文 → Shown；
 * 否则 → JumpOnly（目标章正文读不到、指向标题或整章、超过长度上限）。
 */
internal class ReaderInPageNoteLoader(private val bookRepository: BookRepository) {

    suspend fun load(
        book: Book,
        link: String,
        currentChapterIndex: Int,
    ): ReaderInPageNoteResult = withContext(Dispatchers.IO) {
        // 只对本地书成立：快照映射器只为本地书下发链接，这里再守一道（契约入口不假设调用方已过滤）
        if (!book.isLocal ||
            LocalBookSemanticHtml.classifyLink(link) != LocalBookSemanticHtml.LinkKind.INTERNAL
        ) {
            return@withContext ReaderInPageNoteResult.NotFound
        }
        val chapters = bookRepository.getChapters(book.bookUrl)
        if (chapters.isEmpty()) return@withContext ReaderInPageNoteResult.NotFound
        // 目标章排版输入按需解析一次并复用
        val sources = HashMap<Int, ReaderChapterSource?>()
        suspend fun sourceOf(chapter: BookChapter): ReaderChapterSource? =
            sources.getOrPut(chapter.index) { parseSource(book, chapter) }
        val target = LocalBookSemanticHtml.resolveInternalLinkTarget(
            link, chapters, currentChapterIndex,
        ) { chapter ->
            sourceOf(chapter)?.anchorPositions.orEmpty()
        } ?: return@withContext ReaderInPageNoteResult.NotFound
        // 片段对得上锚点时以锚点为准：定位器对「链接指向整章」只给章首 0
        val fragment = LocalBookSemanticHtml.decodeFragment(link.trim()).substringAfter('#', "")
        val anchorPosition = sourceOf(chapters.first { it.index == target.first })
            ?.anchorPositions?.get(fragment) ?: target.second
        val text = sources[target.first]?.let { ReaderInPageNoteText.extract(it, fragment, anchorPosition) }
        if (text == null) {
            ReaderInPageNoteResult.JumpOnly(target.first, anchorPosition)
        } else {
            ReaderInPageNoteResult.Shown(text, target.first, anchorPosition)
        }
    }

    /**
     * 目标章的排版输入（含呈现）。与完整模式 ReadBookmarkNavigateDelegate 的
     * parseChapterSource 同构；那份私有实现属完整模式范围，本特性不改动它。
     * 朗读角色胶囊不参与注释取文，castLabels 传空表。
     */
    private suspend fun parseSource(book: Book, chapter: BookChapter): ReaderChapterSource? {
        val rawContent = BookHelp.getContent(book, chapter) ?: return null
        val processor = ContentProcessor.get(book)
        val settings = processor.captureSettings()
        val processed = processor.getContent(
            book, chapter, rawContent, includeTitle = false,
            paragraphIndent = null, settings = settings, includePresentation = true,
        )
        return ReaderChapterSourceParser.parse(
            chapterIndex = chapter.index,
            title = "",
            paragraphs = processed.textList,
            localPresentation = processed.presentation,
            includeTitle = false,
            adaptSpecialStyle = settings.adaptSpecialStyle,
            htmlSemanticTextResolver = AndroidReaderHtmlSemanticTextResolver,
            castLabels = emptyMap(),
        )
    }
}
