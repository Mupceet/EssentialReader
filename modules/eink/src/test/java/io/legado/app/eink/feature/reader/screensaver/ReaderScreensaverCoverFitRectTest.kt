package io.legado.app.eink.feature.reader.screensaver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 插图/封面等比 cover 几何：资源按面板原生（竖向）比例发布，横屏窗口
 * 全矩形拉伸会非均匀变形（真机表现：贴图横向拉伸），必须等比放大居中裁。
 */
class ReaderScreensaverCoverFitRectTest {

    @Test
    fun degeneratesToFullRectWhenAspectsMatch() {
        // 面板原生资源（1264x1680）铺竖屏窗口：与旧全矩形行为逐像素一致
        val rect = resolveReaderScreensaverCoverFitRect(1264, 1680, 1264, 1680)
        assertEquals(0f, rect.leftPx)
        assertEquals(0f, rect.topPx)
        assertEquals(1264f, rect.widthPx)
        assertEquals(1680f, rect.heightPx)
    }

    @Test
    fun scalesUniformlyAndCentersOnLandscapeWindow() {
        val rect = resolveReaderScreensaverCoverFitRect(1264, 1680, 1680, 1264)

        // 盖住目标画布（放大边两侧不露底缝：ceil 保障）
        assertTrue(rect.leftPx <= 0f)
        assertTrue(rect.leftPx + rect.widthPx >= 1680f)
        assertTrue(rect.topPx <= 0f)
        assertTrue(rect.topPx + rect.heightPx >= 1264f)
        // 等比：宽高比与源一致（ceil 引入的偏差小于 1px 量级）
        val ratioDelta = Math.abs(
            rect.widthPx / rect.heightPx - 1264f / 1680f,
        ) * 1680f
        assertTrue("aspect drift $ratioDelta px", ratioDelta < 1f)
        // 中心保持：贴图中心仍落在窗口中心
        assertEquals(
            840f,
            rect.leftPx + rect.widthPx / 2f,
            1f,
        )
        assertEquals(
            632f,
            rect.topPx + rect.heightPx / 2f,
            1f,
        )
    }

    @Test
    fun ceilGuardsHairlineGapsOnNonIntegerScale() {
        // 3x7 资源铺 7x3 窗口：scale=7/3 非整，放大边 ceil 后仍盖满
        val rect = resolveReaderScreensaverCoverFitRect(3, 7, 7, 3)
        assertTrue(rect.leftPx <= 0f)
        assertTrue(rect.leftPx + rect.widthPx >= 7f)
        assertTrue(rect.topPx <= 0f)
        assertTrue(rect.topPx + rect.heightPx >= 3f)
    }

    @Test
    fun rejectsNonPositiveSizes() {
        for (invalid in listOf(
            intArrayOf(0, 100, 50, 50),
            intArrayOf(100, 0, 50, 50),
            intArrayOf(100, 100, 0, 50),
            intArrayOf(100, 100, 50, 0),
        )) {
            try {
                resolveReaderScreensaverCoverFitRect(invalid[0], invalid[1], invalid[2], invalid[3])
                throw AssertionError("size ${invalid.toList()} should be rejected")
            } catch (expected: IllegalArgumentException) {
                // 非法尺寸直接抛出，不猜口径
            }
        }
    }
}
