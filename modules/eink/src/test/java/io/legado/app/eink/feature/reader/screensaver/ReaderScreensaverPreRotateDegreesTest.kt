package io.legado.app.eink.feature.reader.screensaver

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 发布预旋角按固件展示口径解析：0/90/270 下固件锁屏按 0 度原样展示
 * .rmb，发布图必须自带同角度顺时针预旋；180 场景固件自旋 180 度补偿
 * （设备正常支持翻转），发布图保持窗口朝向原样——预旋会被固件二次
 * 旋转成整体倒置页。
 */
class ReaderScreensaverPreRotateDegreesTest {

    @Test
    fun mapsDisplayRotationToPublishPreRotation() {
        assertEquals(0, resolveReaderScreensaverPreRotateDegrees(0))
        assertEquals(90, resolveReaderScreensaverPreRotateDegrees(90))
        // 180 固件自旋补偿：发布图不得再预旋
        assertEquals(0, resolveReaderScreensaverPreRotateDegrees(180))
        assertEquals(270, resolveReaderScreensaverPreRotateDegrees(270))
    }

    @Test
    fun rejectsNonQuarterTurnRotations() {
        for (invalid in listOf(-90, 45, 360, 1)) {
            try {
                resolveReaderScreensaverPreRotateDegrees(invalid)
                throw AssertionError("rotation $invalid should be rejected")
            } catch (expected: IllegalArgumentException) {
                // 非法旋转直接抛出：宁可发布失败不猜口径
            }
        }
    }
}
