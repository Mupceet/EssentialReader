package io.legado.app.eink.feature.bookshelf

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 书架样式面板行数口径：与面板行构成一一对应（分页页数由底部 ▲▼ 与
 * 面板切片同用此值，行构成变化时两处必须同步改——本测试钉住四种组合）。
 */
class BookshelfStylePanelPagingTest {

    @Test
    fun `行数与面板行构成一致`() {
        // 恒显 4 行（布局/阅读进度/未读角标/新章高亮）+ 分组开关（条件）
        // + 网格 2 行（每行列数/书名行数）或列表 1 行（最新章节）
        assertEquals(7, stylePanelRowCount(showGroupsToggle = true, isGridLayout = true))
        assertEquals(6, stylePanelRowCount(showGroupsToggle = true, isGridLayout = false))
        assertEquals(6, stylePanelRowCount(showGroupsToggle = false, isGridLayout = true))
        assertEquals(5, stylePanelRowCount(showGroupsToggle = false, isGridLayout = false))
    }

    @Test
    fun `行数配翻页判据不越界`() {
        // 横屏窄高：实测每页 4 行 × 7 行 = 2 页，末页前进停在末页
        assertEquals(1, adjustPanelTargetPage(0, +1, stylePanelRowCount(true, true), 4))
        assertEquals(1, adjustPanelTargetPage(1, +1, stylePanelRowCount(true, true), 4))
        // 竖屏一屏放下：单页面板翻页无效果
        assertEquals(0, adjustPanelTargetPage(0, +1, stylePanelRowCount(true, true), 8))
    }
}
