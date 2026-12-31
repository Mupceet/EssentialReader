package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookmarkFoldGeometryTest {

    private fun layout(density: Float = 1f) = ReaderBookmarkFoldLayout(
        topInsetPx = 0f,
        topGapPx = 38f * density,
        rightGapPx = 16f * density,
        textSizePx = 20f * density,
    )

    @Test
    fun liftedTipAndOffsetShadowStayWithinTheOriginalFold() {
        for (density in listOf(1f, 2f, 3.5f)) {
            val fold = layout(density).copy(topInsetPx = 68f).geometry(1264, 1680)
            assertTrue(fold.tipX > fold.flapApexX)
            assertTrue(fold.shadowX > fold.tipX)
            assertTrue(fold.shadowX < fold.leftPx + fold.widthPx)
            assertTrue(fold.tipDepthPx > fold.heightPx)
            assertTrue(fold.tipDepthPx < fold.shadowDepthPx)
            assertEquals(fold.widthPx * 15f / 17f, fold.shadowDepthPx, 0.0001f)
        }
    }

    @Test
    fun sameTypographyTouchesOnlyTopQuarterOfFirstLine() {
        for ((width, density) in listOf(1264 to 3.5f, 1272 to 1.7f)) {
            val fold = layout(density).geometry(width, 1696)
            val depth = (fold.flapApexY / density - 38f) / 20f
            assertTrue("width=$width depth=$depth", depth in 0.149f..0.251f)
            assertTrue(fold.flapApexX < width - 16f * density)
        }
    }

    @Test
    fun noHeaderUsesRightMarginWithoutCoveringFirstLineDeeply() {
        val fold = layout().copy(topGapPx = 6f).geometry(640, 960)
        // 纸尖在右边距内，左折边在首行四分之一字高处已经退出正文。
        assertTrue(fold.flapApexX > 640f - 16f)
        val edgeAtQuarter = fold.leftPx + (fold.flapApexX - fold.leftPx) * 11f / fold.flapApexY
        assertTrue(edgeAtQuarter >= 624f - 0.001f)
    }

    @Test
    fun excessiveMarginsCannotStretchFoldAndZeroMarginsKeepItVisible() {
        val huge = layout().copy(topGapPx = 200f).geometry(800, 400)
        assertEquals(56f, huge.widthPx, 0.0001f)
        val small = layout().copy(topGapPx = 0f, rightGapPx = 0f).geometry(400, 800)
        assertEquals(10f, small.widthPx, 0.0001f)
    }

    @Test
    fun foldScalesWithLayoutAndKeepsItsSizeOnRotation() {
        val portrait = layout().geometry(600, 900)
        val landscape = layout().geometry(900, 600)
        val large = layout(2f).geometry(1200, 1800)
        assertEquals(48f, portrait.widthPx, 0.0001f)
        assertEquals(28.8f, portrait.heightPx, 0.0001f)
        assertEquals(portrait.widthPx, landscape.widthPx, 0.0001f)
        assertEquals(portrait.flapApexY, landscape.flapApexY, 0.0001f)
        assertEquals(900f, landscape.leftPx + landscape.widthPx, 0.0001f)
        assertEquals(2f * portrait.widthPx, large.widthPx, 0.0001f)
        assertEquals(2f * portrait.flapApexY, large.flapApexY, 0.0001f)
    }

    @Test
    fun autoHeaderDisappearingDoesNotResizeBookmark() {
        for (mode in listOf(null, 0)) {
            val style = ReaderTextStyle(headerMode = mode, headerPaddingTop = 8, headerPaddingBottom = 8)
            fun fold(inset: Float, headerExtent: Float): ReaderBookmarkFoldGeometry {
                val header = ReaderTipRowGeometry.bookmarkHeaderExtentPx(style, 2f, headerExtent) { 32f }
                return layout(2f).copy(
                    topInsetPx = inset,
                    topGapPx = style.paddingTop * 2f + header,
                ).geometry(1264, 1680)
            }
            val hidden = fold(0f, 64f)
            val visible = fold(68f, 0f)
            assertEquals(layout(2f).geometry(1264, 1680), hidden)
            assertEquals(hidden.widthPx, visible.widthPx, 0.0001f)
            assertEquals(hidden.flapApexY + 68f, visible.flapApexY, 0.0001f)
        }
    }

    @Test
    fun explicitHeaderModeKeepsItsOwnExtent() {
        val style = ReaderTextStyle(headerMode = 1)
        assertEquals(60f, ReaderTipRowGeometry.bookmarkHeaderExtentPx(style, 2f, 60f) { 32f }, 0f)
        val hidden = style.copy(headerMode = 2)
        assertEquals(0f, ReaderTipRowGeometry.bookmarkHeaderExtentPx(hidden, 2f, 0f) { 32f }, 0f)
    }

    @Test
    fun statusBarOffsetsFoldAndHitAreaExactlyOnce() {
        val hidden = layout(2f)
        val visible = hidden.copy(topInsetPx = 68f)
        val base = hidden.geometry(1264, 1680)
        val shifted = visible.geometry(1264, 1680)
        assertEquals(68f, shifted.topPx, 0.0001f)
        assertEquals(base.widthPx, shifted.widthPx, 0.0001f)
        assertEquals(base.heightPx, shifted.heightPx, 0.0001f)
        assertEquals(base.flapApexX, shifted.flapApexX, 0.0001f)
        assertEquals(base.flapApexY + 68f, shifted.flapApexY, 0.0001f)
        assertTrue(hidden.hit(1260f, 5f, 1264, 1680, 2f))
        assertFalse(visible.hit(1260f, 67f, 1264, 1680, 2f))
        assertTrue(visible.hit(1260f, 68f, 1264, 1680, 2f))
        // 80dp 最小热区从状态栏下方起算。
        assertTrue(visible.hit(1104f, 228f, 1264, 1680, 2f))
        assertFalse(visible.hit(1103f, 228f, 1264, 1680, 2f))
        assertFalse(visible.hit(1260f, 229f, 1264, 1680, 2f))
    }

    @Test
    fun largeFoldExpandsHitAreaToIncludeWholeFold() {
        val page = layout().copy(topGapPx = 100f)
        val fold = page.geometry(2400, 1500)
        assertTrue(fold.widthPx > 80f)
        assertTrue(page.hit(fold.leftPx, 0f, 2400, 1500, 1f))
        assertFalse(page.hit(fold.leftPx - 1f, 0f, 2400, 1500, 1f))
        assertTrue(page.hit(fold.flapApexX, fold.flapApexY, 2400, 1500, 1f))
    }
}
