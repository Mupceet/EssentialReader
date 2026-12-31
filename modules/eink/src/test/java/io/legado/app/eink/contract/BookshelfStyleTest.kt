package io.legado.app.eink.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 快照默认值必须与宿主 BookshelfSettings 的字段默认值语义一致
 * （showUnread=true、showUnreadNew=true、bookshelfShowLatestChapter=true、
 * bookshelfLayoutModePortrait=1 网格、bookshelfLayoutGridPortrait=3、
 * bookshelfLayoutGridLandscape=7、bookshelfTitleMaxLines=2）。
 *
 * 每行列数是当前方向的字面档位（不随屏宽推导），与旧「封面宽 120dp 按
 * 可用宽推导列数」的观感不同：列数即用户所见档位；方向间对齐由面板提交
 * 时的格宽锚定同步完成。
 */
class BookshelfStyleTest {

    @Test
    fun `默认值与宿主书架设置默认值对齐`() {
        val style = BookshelfStyle()
        assertTrue(style.showUnreadBadge)
        assertTrue(style.highlightNewChapter)
        assertTrue(style.showLatestChapter)
        assertTrue(style.isGridLayout)
        assertEquals(3, style.gridColumns)
        assertEquals(7, style.landscapeGridColumns)
        assertEquals(2, style.titleMaxLines)
    }
}
