package io.legado.app.eink.app

import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_MULTIPLE
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_PAGE_DOWN
import android.view.KeyEvent.KEYCODE_PAGE_UP
import android.view.KeyEvent.KEYCODE_VOLUME_DOWN
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 按键枢纽「孤儿抬起」判定的锚定用例（纯参量可测核
 * [EInkKeyEventHub.resolveHandlerAction]，规避单测构造 KeyEvent）：只见到抬起、
 * 没见过对应按下的键，按「按下」交给处理器——部分墨水屏设备固件快速点按
 * 只送抬起；成对的按下/抬起保持原动作，返回键永不转换。
 */
class EInkKeyEventHubTest {

    private val hub = EInkKeyEventHub()

    @Test
    fun `按下按按下处理`() {
        assertEquals(ACTION_DOWN, hub.resolveHandlerAction(ACTION_DOWN, KEYCODE_PAGE_DOWN))
    }

    @Test
    fun `成对的抬起保持抬起`() {
        hub.resolveHandlerAction(ACTION_DOWN, KEYCODE_PAGE_DOWN)
        assertEquals(ACTION_UP, hub.resolveHandlerAction(ACTION_UP, KEYCODE_PAGE_DOWN))
    }

    @Test
    fun `没见过按下的抬起按按下处理`() {
        assertEquals(ACTION_DOWN, hub.resolveHandlerAction(ACTION_UP, KEYCODE_PAGE_UP))
    }

    @Test
    fun `连续孤儿抬起每次都按按下处理`() {
        repeat(3) {
            assertEquals(ACTION_DOWN, hub.resolveHandlerAction(ACTION_UP, KEYCODE_PAGE_DOWN))
        }
    }

    @Test
    fun `成对抬起后记录清除再抬起重回孤儿`() {
        hub.resolveHandlerAction(ACTION_DOWN, KEYCODE_VOLUME_DOWN)
        assertEquals(ACTION_UP, hub.resolveHandlerAction(ACTION_UP, KEYCODE_VOLUME_DOWN))
        assertEquals(ACTION_DOWN, hub.resolveHandlerAction(ACTION_UP, KEYCODE_VOLUME_DOWN))
    }

    @Test
    fun `多键各自跟踪`() {
        hub.resolveHandlerAction(ACTION_DOWN, KEYCODE_PAGE_DOWN)
        assertEquals(ACTION_DOWN, hub.resolveHandlerAction(ACTION_UP, KEYCODE_PAGE_UP))
        assertEquals(ACTION_UP, hub.resolveHandlerAction(ACTION_UP, KEYCODE_PAGE_DOWN))
    }

    @Test
    fun `长按重复按下后的抬起仍成对`() {
        hub.resolveHandlerAction(ACTION_DOWN, KEYCODE_PAGE_DOWN)
        hub.resolveHandlerAction(ACTION_DOWN, KEYCODE_PAGE_DOWN)
        assertEquals(ACTION_UP, hub.resolveHandlerAction(ACTION_UP, KEYCODE_PAGE_DOWN))
    }

    @Test
    fun `返回键的孤儿抬起不转换`() {
        // 返回键若被当成按下交给处理器，导航语义会被翻页处理器之外的自定义键
        // 录入等分支抢走；返回永远按原动作处理
        assertEquals(ACTION_UP, hub.resolveHandlerAction(ACTION_UP, KEYCODE_BACK))
    }

    @Test
    fun `其它动作原样`() {
        assertEquals(ACTION_MULTIPLE, hub.resolveHandlerAction(ACTION_MULTIPLE, KEYCODE_PAGE_DOWN))
    }
}
