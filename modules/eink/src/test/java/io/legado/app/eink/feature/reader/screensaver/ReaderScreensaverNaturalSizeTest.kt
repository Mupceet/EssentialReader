package io.legado.app.eink.feature.reader.screensaver

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 预旋后落盘尺寸解析：0/90/270 下固件锁屏按 0 度原样展示 .rmb，发布图
 * 必须自带预旋并落在面板原生尺寸（90/270 换向）；180 固件自旋补偿，
 * 发布图保持窗口朝向、不走预旋（口径见 ReaderScreensaverPreRotateDegreesTest）。
 */
class ReaderScreensaverNaturalSizeTest {

    @Test
    fun keepsWindowSizeWithoutRotation() {
        assertEquals(
            ReaderScreensaverNaturalSize(1860, 2480),
            resolveReaderScreensaverNaturalSize(1860, 2480, rotationDegrees = 0),
        )
        // 180 朝向尺寸保持（内容旋转、画布不换向）
        assertEquals(
            ReaderScreensaverNaturalSize(1860, 2480),
            resolveReaderScreensaverNaturalSize(1860, 2480, rotationDegrees = 180),
        )
    }

    @Test
    fun swapsWindowSizeForQuarterTurns() {
        // 竖屏面板（1860×2480）在横屏窗口（2480×1860）下发布：
        // 预旋后落回面板原生尺寸
        assertEquals(
            ReaderScreensaverNaturalSize(1860, 2480),
            resolveReaderScreensaverNaturalSize(2480, 1860, rotationDegrees = 90),
        )
        assertEquals(
            ReaderScreensaverNaturalSize(1860, 2480),
            resolveReaderScreensaverNaturalSize(2480, 1860, rotationDegrees = 270),
        )
        // 反向（原生横板设备）：同理交换
        assertEquals(
            ReaderScreensaverNaturalSize(2480, 1860),
            resolveReaderScreensaverNaturalSize(1860, 2480, rotationDegrees = 270),
        )
    }

    @Test
    fun rejectsNonQuarterTurnRotations() {
        for (invalid in listOf(-90, 45, 360, 1)) {
            try {
                resolveReaderScreensaverNaturalSize(1860, 2480, invalid)
                throw AssertionError("rotation $invalid should be rejected")
            } catch (expected: IllegalArgumentException) {
                // 非法旋转直接抛出：宁可发布失败不猜口径
            }
        }
    }
}
