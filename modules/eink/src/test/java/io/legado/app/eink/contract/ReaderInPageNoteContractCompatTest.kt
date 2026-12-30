package io.legado.app.eink.contract

import io.legado.app.eink.contract.ReaderEngine.ReaderInPageNoteResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 契约源兼容性守护（0.8.5 页内注释）：新增字段与成员全部带默认——只实现
 * 既有成员面的宿主引擎无需改动即可编译，且默认语义 = 行为缺席（点按书内
 * 链接无响应，与点按图片无动作同口径）。LegacyHostEngine 刻意不实现
 * loadInPageNote，编译通过即守护成立。
 */
class ReaderInPageNoteContractCompatTest {

    private class LegacyHostEngine : ReaderEngine {
        override fun register(callback: ReaderEngineCallback) = Unit
        override fun unregister(callback: ReaderEngineCallback) = Unit
        override fun isRegistered(callback: ReaderEngineCallback): Boolean = false
        override fun saveReadingProgress() = Unit
        override val sessionBook: ReaderBookSnapshot? get() = null
        override val sessionBookUrl: String? get() = null
        override val chapterSize: Int get() = 0
        override val currentChapterIndex: Int get() = 0
        override val currentPageIndex: Int get() = 0
        override val engineMessage: String? get() = null
        override val hasLaidOutPages: Boolean get() = false
        override val currentChapterPageSize: Int get() = 0
        override fun currentPage(): ReaderPageSnapshot? = null
        override fun loadBook(book: BookHandle) = Unit
        override fun reloadBook(book: BookHandle) = Unit
        override fun setInBookshelf(value: Boolean) = Unit
        override fun clearEngineMessage() = Unit
        override fun loadContent(resetPageOffset: Boolean) = Unit
        override fun loadContent(chapterIndex: Int, resetPageOffset: Boolean) = Unit
        override fun refreshToc() = Unit
        override suspend fun resolveBook(bookUrl: String): ReaderBookSnapshot? = null
        override suspend fun prepareBookData(
            book: BookHandle,
            forceReloadToc: Boolean,
        ): ReaderPrepareResult =
            ReaderPrepareResult.Success
        override fun nextPage(): Boolean = false
        override fun prevPage(): Boolean = false
        override fun skipToPage(pageIndex: Int) = Unit
        override fun nextChapter(): Boolean = false
        override fun prevChapter(): Boolean = false
        override fun jumpToPosition(chapterIndex: Int, chapterPos: Int): Boolean = false
        override val autoReadIntervalSec: Int get() = 10
        override suspend fun setAutoReadIntervalSec(value: Int) = Unit
        override suspend fun refreshCurrentChapter() = Unit
        override fun startCache(count: Int, cacheAll: Boolean): StartCacheResult =
            StartCacheResult.NothingToCache
        override suspend fun addSessionBookToShelf(): SessionShelfOpResult =
            SessionShelfOpResult.NotApplicable
        override suspend fun removeSessionBookFromShelf(): SessionShelfOpResult =
            SessionShelfOpResult.NotApplicable
        override fun updateViewSize(
            width: Int,
            height: Int,
            contentPadding: ReaderEngine.ReaderContentPadding,
        ) = Unit
        override fun applyStyle(style: ReaderTextStyle) = Unit
        override fun currentStyle(): ReaderTextStyle = ReaderTextStyle()
        override fun relayout() = Unit
        override val pageTouchSlop: Int get() = 0
        override fun headerFooterVisibility(): ReaderHeaderFooterVisibility =
            ReaderHeaderFooterVisibility(headerVisible = false, footerVisible = true)
        override fun formatTimeNow(): String = ""
    }

    @Test
    fun `旧宿主引擎点按书内链接无响应`() = runTest {
        assertEquals(
            ReaderInPageNoteResult.NotFound,
            LegacyHostEngine().loadInPageNote("chapter1.xhtml#fn1"),
        )
    }

    @Test
    fun `旧宿主页快照不带链接`() {
        val line = ReaderPageLine(
            baseY = 50f, isTitle = false, chunks = listOf("甲"),
            x = floatArrayOf(0f), chapterPositions = intArrayOf(0), top = 30f, bottom = 70f,
        )
        assertTrue(line.links.isEmpty())
        val slot = ReaderImageSlot(
            x0 = 0f, x1 = 20f, lineTop = 30f, lineBottom = 70f, lineHeight = 40f, fullLine = true,
            loader = { _, _ -> null },
        )
        assertNull(slot.link)
    }

    @Test
    fun `旧宿主页快照不带段落标记`() {
        // 0.8.6 页级段落标记（markers）：带默认值的展示字段——只构造既有
        // 字段面的旧宿主快照编译通过，且默认语义 = 标记缺席（列表无序号，
        // 与引入前行为一致）
        val snapshot = ReaderPageSnapshot(
            title = "章",
            readProgress = "0.0%",
            titleSpec = ReaderPaintSpec(
                textSizePx = 40f, letterSpacing = 0f, typeface = null, fontVariationSettings = null,
            ),
            contentSpec = ReaderPaintSpec(
                textSizePx = 40f, letterSpacing = 0f, typeface = null, fontVariationSettings = null,
            ),
            lines = emptyList(),
            images = emptyList(),
        )
        assertTrue(snapshot.markers.isEmpty())
    }
}
