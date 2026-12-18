package io.legado.app.eink.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页内注释浮层摆位规则（0.8.5 改版）：宽度横贯画布（x 恒为左留白）；侧别
 * 取空间更大的一侧；高度 = 可用空间与画布高上限（45%）的较小者。
 * 全 px 纯函数，无 Android 依赖。
 */
class ReaderInPageNotePopupPlacementTest {

    // 画布 1000×1600，留白 32，间距 16
    private val canvasW = 1000f
    private val canvasH = 1600f
    private val margin = 32f
    private val gap = 16f

    @Test
    fun `锚点在页面上部时浮层放下方`() {
        // 上方空间 200 < 下方空间 1352（高度另受 45% 画布高上限封顶为 720）
        val anchor = ReaderLinkAnchor(left = 200f, top = 216f, right = 400f, bottom = 232f)
        val p = inPageNotePlacement(anchor, canvasW, canvasH, margin, gap)!!
        assertFalse(p.useAbove)
        assertEquals(anchor.bottom + gap, p.top)
        assertEquals(canvasH * 0.45f, p.height)
    }

    @Test
    fun `锚点在页面下部时浮层放上方`() {
        // 上方空间 1300 > 下方空间 150
        val anchor = ReaderLinkAnchor(left = 100f, top = 1516f, right = 300f, bottom = 1532f)
        val p = inPageNotePlacement(anchor, canvasW, canvasH, margin, gap)!!
        assertTrue(p.useAbove)
        assertEquals(anchor.top - gap - p.height, p.top)
        assertEquals(anchor.top - gap, p.top + p.height)
    }

    @Test
    fun `两侧都充裕时取上方`() {
        // 上方 700 >= 下方 800? — 反例构造：上方 800、下方 700
        val anchor = ReaderLinkAnchor(left = 0f, top = 800f, right = 100f, bottom = 900f)
        val p = inPageNotePlacement(anchor, canvasW, canvasH, margin, gap)!!
        assertTrue(p.useAbove)
    }

    @Test
    fun `高度封顶为画布高的百分之四十五`() {
        // 锚点在页中，两侧空间都远超 45% 上限
        val anchor = ReaderLinkAnchor(left = 0f, top = 790f, right = 100f, bottom = 810f)
        val p = inPageNotePlacement(anchor, canvasW, canvasH, margin, gap)!!
        assertEquals(canvasH * 0.45f, p.height)
    }

    @Test
    fun `x 恒为左留白且宽度横贯画布`() {
        // 浮层宽 = 画布宽 − 2×留白，x 不随锚点横移（贴锚点靠竖直侧别表达）
        val p = inPageNotePlacement(
            ReaderLinkAnchor(50f, 700f, 150f, 720f), canvasW, canvasH, margin, gap,
        )!!
        assertEquals(margin, p.x)
        assertEquals(canvasW - margin * 2f, p.width)
    }

    @Test
    fun `画布无尺寸时不渲染`() {
        val anchor = ReaderLinkAnchor(0f, 0f, 100f, 20f)
        assertNull(inPageNotePlacement(anchor, 0f, canvasH, margin, gap))
        assertNull(inPageNotePlacement(anchor, canvasW, 0f, margin, gap))
    }

    @Test
    fun `锚点贴页底时仍给出一侧摆位`() {
        // 下空间为 0，上空间充裕 → 上方
        val anchor = ReaderLinkAnchor(0f, 1580f, 100f, 1600f)
        val p = inPageNotePlacement(anchor, canvasW, canvasH, margin, gap)!!
        assertTrue(p.useAbove)
        assertEquals(anchor.top - gap - p.height, p.top)
    }
}
