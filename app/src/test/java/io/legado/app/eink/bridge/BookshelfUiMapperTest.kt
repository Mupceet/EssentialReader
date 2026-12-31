package io.legado.app.eink.bridge

import io.legado.app.data.entities.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * toBookshelfItemUiModel 的阅读进度百分比规则（书架封面左下角进度角标）：
 * 按章节序换算、当前章计为已读、越界钳回 100、无目录基准为 null 隐藏。
 * 映射纯 Kotlin 无 Android 依赖，普通 JUnit 直测。
 */
class BookshelfUiMapperTest {

    private fun book(total: Int, durIndex: Int) = Book(
        bookUrl = "u",
        totalChapterNum = total,
        durChapterIndex = durIndex,
    )

    @Test
    fun `percent counts current chapter as read`() {
        assertEquals(50, book(total = 200, durIndex = 99).toBookshelfItemUiModel().progressPercent)
    }

    @Test
    fun `unread book at first chapter floors to zero percent`() {
        assertEquals(0, book(total = 200, durIndex = 0).toBookshelfItemUiModel().progressPercent)
    }

    @Test
    fun `last chapter reports full percent`() {
        assertEquals(100, book(total = 200, durIndex = 199).toBookshelfItemUiModel().progressPercent)
    }

    @Test
    fun `out of range progress clamps to full percent`() {
        assertEquals(100, book(total = 200, durIndex = 250).toBookshelfItemUiModel().progressPercent)
    }

    @Test
    fun `negative index clamps to zero`() {
        assertEquals(0, book(total = 200, durIndex = -1).toBookshelfItemUiModel().progressPercent)
    }

    @Test
    fun `no toc baseline hides badge`() {
        assertNull(book(total = 0, durIndex = 0).toBookshelfItemUiModel().progressPercent)
    }
}
