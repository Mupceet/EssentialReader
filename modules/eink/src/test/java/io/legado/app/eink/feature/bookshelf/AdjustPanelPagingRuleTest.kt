package io.legado.app.eink.feature.bookshelf

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 底部调整面板（调整分组/调整筛选器共用骨架）翻页判据：目标页按条目总数
 * 与每页行数推页数后夹取，越界翻页静默不动。面板内滑动手势与底部操作栏
 * ▲▼ 共用 [adjustPanelTargetPage]，两路翻页口径必须一致。
 */
class AdjustPanelPagingRuleTest {

    @Test
    fun `正常前进后退`() {
        // 25 项 × 每页 8 行 = 4 页（0..3）
        assertEquals(1, adjustPanelTargetPage(0, +1, 25, 8))
        assertEquals(0, adjustPanelTargetPage(1, -1, 25, 8))
    }

    @Test
    fun `末页再前进停在末页_首页再后退停在第零页`() {
        assertEquals(3, adjustPanelTargetPage(3, +1, 25, 8))
        assertEquals(0, adjustPanelTargetPage(0, -1, 25, 8))
    }

    @Test
    fun `末页不满一行也算一页`() {
        // 17 项 × 每页 8 行 = 3 页（第 3 页只有 1 项）
        assertEquals(2, adjustPanelTargetPage(1, +1, 17, 8))
    }

    @Test
    fun `单页面板滑动不产生任何效果`() {
        assertEquals(0, adjustPanelTargetPage(0, +1, 5, 8))
        assertEquals(0, adjustPanelTargetPage(0, -1, 5, 8))
    }

    @Test
    fun `页索引越界时夹回有效区间`() {
        // 条目缩减后 pageIndex 未回落（面板在场时集合被外部清空/裁剪）
        assertEquals(1, adjustPanelTargetPage(3, 0, 16, 8))
    }

    @Test
    fun `防御非正每页行数不崩溃`() {
        // 每页行数 ≤ 0 按 1 行/页处理：5 项 = 5 页，前进正常到第 1 页
        assertEquals(1, adjustPanelTargetPage(0, +1, 5, 0))
    }
}
