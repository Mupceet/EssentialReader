package io.legado.app.eink.bridge

import io.legado.app.domain.model.settings.BookshelfSettings
import io.legado.app.eink.contract.BookshelfStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BookshelfSettings → BookshelfStyle 策划投影逐字段验证（设计 §4/§5）：
 * 投影键的对应关系、布局模式 0/非 0 语义、横竖屏列数钳制 3..8、
 * titleMaxLines 非法值回落、样式快照反向写投影七键。
 */
class BookshelfStyleMapperTest {

    @Test
    fun `各字段按宿主键投影`() {
        val style = BookshelfSettings(
            showUnread = true,
            showUnreadNew = false,
            bookshelfShowLatestChapter = false,
            bookshelfLayoutModePortrait = 0,
            bookshelfLayoutGridPortrait = 5,
            bookshelfLayoutGridLandscape = 6,
            bookshelfTitleMaxLines = 4,
        ).toBookshelfStyle(groupsEnabled = false, showReadProgress = true)

        assertTrue(style.showUnreadBadge)
        assertTrue(style.showReadProgress)
        assertFalse(style.highlightNewChapter)
        assertFalse(style.showLatestChapter)
        assertFalse(style.isGridLayout)
        assertEquals(5, style.gridColumns)
        assertEquals(6, style.landscapeGridColumns)
        assertEquals(4, style.titleMaxLines)
    }

    @Test
    fun `布局模式非 0 为网格`() {
        val style = BookshelfSettings(bookshelfLayoutModePortrait = 1).toBookshelfStyle(groupsEnabled = false, showReadProgress = true)
        assertTrue(style.isGridLayout)
    }

    @Test
    fun `每行列数钳制 3 到 8`() {
        assertEquals(3, BookshelfSettings(bookshelfLayoutGridPortrait = 0).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).gridColumns)
        assertEquals(3, BookshelfSettings(bookshelfLayoutGridPortrait = 2).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).gridColumns)
        assertEquals(8, BookshelfSettings(bookshelfLayoutGridPortrait = 12).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).gridColumns)
        assertEquals(8, BookshelfSettings(bookshelfLayoutGridPortrait = 16).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).gridColumns)
        assertEquals(3, BookshelfSettings(bookshelfLayoutGridLandscape = 0).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).landscapeGridColumns)
        assertEquals(8, BookshelfSettings(bookshelfLayoutGridLandscape = 16).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).landscapeGridColumns)
    }

    @Test
    fun `标题行数越界回落 2`() {
        assertEquals(2, BookshelfSettings(bookshelfTitleMaxLines = 0).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).titleMaxLines)
        assertEquals(2, BookshelfSettings(bookshelfTitleMaxLines = 6).toBookshelfStyle(groupsEnabled = false, showReadProgress = true).titleMaxLines)
    }

    @Test
    fun `样式快照反向写投影七键`() {
        val style = BookshelfStyle(
            showUnreadBadge = false,
            highlightNewChapter = false,
            showLatestChapter = false,
            isGridLayout = false,
            gridColumns = 8,
            landscapeGridColumns = 6,
            titleMaxLines = 3,
        )
        val settings = BookshelfSettings(
            bookshelfSort = 2,
            bookshelfLayoutModeLandscape = 1,
            bookshelfLayoutGridLandscape = 7,
        ).withStyleProjection(style)

        assertFalse(settings.showUnread)
        assertFalse(settings.showUnreadNew)
        assertFalse(settings.bookshelfShowLatestChapter)
        assertEquals(0, settings.bookshelfLayoutModePortrait)
        assertEquals(8, settings.bookshelfLayoutGridPortrait)
        assertEquals(6, settings.bookshelfLayoutGridLandscape)
        assertEquals(3, settings.bookshelfTitleMaxLines)
        // 非本通道键不受影响：排序键与横屏布局模式键保持原值
        assertEquals(2, settings.bookshelfSort)
        assertEquals(1, settings.bookshelfLayoutModeLandscape)
    }

    @Test
    fun `样式快照反向写网格分支`() {
        val settings = BookshelfSettings(bookshelfLayoutModePortrait = 0)
            .withStyleProjection(BookshelfStyle(isGridLayout = true))
        assertEquals(1, settings.bookshelfLayoutModePortrait)
    }

    @Test
    fun `标题小字体与对齐配置主动忽略`() {
        val base = BookshelfSettings(
            bookshelfTitleSmallFont = false,
            bookshelfTitleCenter = true,
        )
        val changed = base.copy(
            bookshelfTitleSmallFont = true,
            bookshelfTitleCenter = false,
        )
        assertEquals(base.toBookshelfStyle(groupsEnabled = true, showReadProgress = true), changed.toBookshelfStyle(groupsEnabled = true, showReadProgress = true))
    }

    @Test
    fun `默认设置投影等于契约默认快照`() {
        // 入参镜像引擎存储默认（EInkBridge.showReadProgress 默认 false），与契约默认成对
        val style = BookshelfSettings().toBookshelfStyle(groupsEnabled = false, showReadProgress = false)
        assertEquals(BookshelfStyle(), style)
    }
}
