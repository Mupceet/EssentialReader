package io.legado.app.eink.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderBookmarkRibbonGeometryTest {

    @Test
    fun ribbonAnchorsAtWindowTop() {
        val geometry = readerBookmarkRibbonGeometry(
            viewportWidthPx = 1000,
            density = 2f,
        )
        assertEquals(0f, geometry.topPx, 0.0001f)
        assertEquals(1000f - 6f * 2f, geometry.leftPx + geometry.widthPx, 0.0001f)
    }

    @Test
    fun ribbonUsesShorterReferenceProportions() {
        val geometry = readerBookmarkRibbonGeometry(
            viewportWidthPx = 1000,
            density = 2f,
        )
        // 参考样式短宽比约 2.5，V 形缺口约 5dp
        assertEquals(2.5f, geometry.heightPx / geometry.widthPx, 0.0001f)
        assertEquals(10f, geometry.notchPx, 0.0001f)
    }
}
