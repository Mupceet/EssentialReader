package io.legado.app.eink.bridge

import io.legado.app.data.entities.Book
import io.legado.app.eink.contract.BookshelfItemUiModel
import io.legado.app.help.book.simulatedTotalChapterNum

/**
 * [Book] → [BookshelfItemUiModel]：书架条目渲染字段的唯一抽取点
 * （书架全量流与分组流共用，避免两份映射漂移）。语义见
 * [BookshelfItemUiModel] 的映射纪律 KDoc。
 */
internal fun Book.toBookshelfItemUiModel() = BookshelfItemUiModel(
    bookUrl = bookUrl,
    name = name,
    author = author,
    displayAuthor = getRealAuthor(),
    coverUrl = getDisplayCover(),
    origin = origin,
    currentChapterTitle = durChapterTitle,
    latestChapterTitle = latestChapterTitle,
    unreadCount = getUnreadChapterNum(),
    progressPercent = readProgressPercent(),
    hasNewChapter = lastCheckCount > 0,
)

/**
 * 阅读进度百分比（0..100，书架封面左下角进度角标）：按章节序换算
 * （当前章计为已读，口径同 SearchContentRepository 的正文搜索进度），
 * 章内位置不参与（durChapterPos 是章内首行字符索引，粒度无进度意义）。
 * 总数用 [Book.simulatedTotalChapterNum]（与未读数同源，模拟阅读书按
 * 已解锁章节封顶）；目录为空（总数 <= 0）无进度基准，返回 null 隐藏
 * 角标。进度章序越界（书源删章等）钳回 100。
 */
private fun Book.readProgressPercent(): Int? {
    val total = simulatedTotalChapterNum()
    if (total <= 0) return null
    return ((durChapterIndex + 1) * 100 / total).coerceIn(0, 100)
}

/** 排序键投影：设置流任意键变化不触发书架重排，仅排序键变化才重发。 */
internal data class BookshelfSortKey(val sort: Int, val sortOrder: Int)
