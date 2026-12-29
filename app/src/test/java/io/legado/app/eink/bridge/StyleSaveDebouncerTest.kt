package io.legado.app.eink.bridge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 排版落盘防抖：连续调参只在停止变化后落盘一次；flush 把待写立即落盘。
 * 内存态不经本类（调用方已同步更新），这里只验证落盘时机。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StyleSaveDebouncerTest {

    @Test
    fun `到点前不落盘_到点落盘一次`() = runTest {
        val saves = mutableListOf<Unit>()
        val debouncer = StyleSaveDebouncer(this, save = { saves += Unit }, delayMillis = 1_000)

        debouncer.submit()
        advanceTimeBy(999)
        runCurrent()
        assertEquals(0, saves.size)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, saves.size)
    }

    @Test
    fun `连续提交重置计时_只在停止后落盘一次`() = runTest {
        val saves = mutableListOf<Unit>()
        val debouncer = StyleSaveDebouncer(this, save = { saves += Unit }, delayMillis = 1_000)

        debouncer.submit()
        advanceTimeBy(600)
        debouncer.submit()
        advanceTimeBy(600)
        debouncer.submit()
        advanceTimeBy(999)
        runCurrent()
        assertEquals(0, saves.size)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, saves.size)
    }

    @Test
    fun `flush立即落盘待写_之后不再重复`() = runTest {
        val saves = mutableListOf<Unit>()
        val debouncer = StyleSaveDebouncer(this, save = { saves += Unit }, delayMillis = 1_000)

        debouncer.submit()
        advanceTimeBy(200)
        assertTrue(debouncer.flush())
        assertEquals(1, saves.size)

        // 被取消的计时不再触发第二次落盘
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(1, saves.size)
    }

    @Test
    fun `无待写时flush不落盘`() = runTest {
        val saves = mutableListOf<Unit>()
        val debouncer = StyleSaveDebouncer(this, save = { saves += Unit }, delayMillis = 1_000)

        assertFalse(debouncer.flush())
        assertEquals(0, saves.size)

        // 已自然落盘后再 flush 同样不重复
        debouncer.submit()
        advanceTimeBy(1_000)
        runCurrent()
        assertFalse(debouncer.flush())
        assertEquals(1, saves.size)
    }
}
