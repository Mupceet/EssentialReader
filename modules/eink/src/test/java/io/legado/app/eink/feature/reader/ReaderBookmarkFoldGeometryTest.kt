package io.legado.app.eink.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookmarkFoldGeometryTest {

    @Test
    fun foldSitsInTopRightCorner() {
        val geometry = readerBookmarkFoldGeometry(
            viewportWidthPx = 1000,
            density = 2f,
        )
        assertEquals(1000f, geometry.leftPx + geometry.widthPx, 0.0001f)
        assertEquals(0f, geometry.topPx, 0.0001f)
        assertEquals(60f * 2f, geometry.widthPx, 0.0001f)
        assertEquals(36f * 2f, geometry.heightPx, 0.0001f)
        // 角点镜像到折起纸面后，纸面顶点伸到右侧折点下方
        assertTrue(geometry.flapApexY > geometry.topPx + geometry.heightPx)
        assertTrue(geometry.flapApexX < geometry.leftPx + geometry.widthPx)
    }

    @Test
    fun statusBarInsetMovesFoldDownWithoutChangingSize() {
        val geometry = readerBookmarkFoldGeometry(
            viewportWidthPx = 1000,
            density = 2f,
            topInsetPx = 60f,
        )
        val base = readerBookmarkFoldGeometry(
            viewportWidthPx = 1000,
            density = 2f,
        )
        assertEquals(60f, geometry.topPx, 0.0001f)
        assertEquals(base.widthPx, geometry.widthPx, 0.0001f)
        assertEquals(base.heightPx, geometry.heightPx, 0.0001f)
        assertEquals(base.flapApexX, geometry.flapApexX, 0.0001f)
        assertEquals(base.flapApexY + 60f, geometry.flapApexY, 0.0001f)
    }

    @Test
    fun bookmarkHotspotCoversTopRightFold() {
        assertTrue(readerBookmarkFoldHit(995f, 5f, 1000, 2f))
        // 80dp 热区在 density=2 时为 160px：折角可见区之外仍可命中
        assertTrue(readerBookmarkFoldHit(860f, 5f, 1000, 2f))
        assertFalse(readerBookmarkFoldHit(820f, 5f, 1000, 2f))
        assertFalse(readerBookmarkFoldHit(995f, 165f, 1000, 2f))
        // 状态栏下移后，顶部旧位置不再命中，下移后的位置命中
        assertFalse(readerBookmarkFoldHit(995f, 5f, 1000, 2f, topInsetPx = 60f))
        assertTrue(readerBookmarkFoldHit(995f, 65f, 1000, 2f, topInsetPx = 60f))
    }
}
