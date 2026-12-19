package io.legado.app.eink.designsystem.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页内模态在场计数的语义守护：初始不在场、嵌套按次数叠加、成对注销后归零。
 * 计数是 Compose 快照状态，纯 JVM 下可直接读写。
 */
class EInkModalPresenceTest {

    @Test
    fun `初始不在场`() {
        val presence = EInkModalPresence()
        assertFalse(presence.isPresent)
        assertEquals(0, presence.count)
    }

    @Test
    fun `嵌套在场按次数叠加`() {
        val presence = EInkModalPresence()
        presence.acquire()
        presence.acquire()
        assertTrue(presence.isPresent)
        assertEquals(2, presence.count)
    }

    @Test
    fun `成对注销后回到不在场`() {
        val presence = EInkModalPresence()
        presence.acquire()
        presence.release()
        assertFalse(presence.isPresent)
        assertEquals(0, presence.count)
    }
}
