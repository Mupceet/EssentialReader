package io.legado.app.eink.app

import androidx.lifecycle.ViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导航控制器的栈语义与条目 ViewModelStore 生命周期：
 * push 新建存储（再进 == 首进）、pop 复用下层存储、出栈/替换/清空时
 * 释放存储（触发 ViewModel.onCleared 的前置条件）。
 */
class EInkNavControllerTest {

    private fun newController(vararg screens: EInkScreen): EInkNavController =
        EInkNavController(screens.toList())

    @Test
    fun `初始栈为空时拒绝构造`() {
        var error: IllegalArgumentException? = null
        try {
            EInkNavController(emptyList())
        } catch (e: IllegalArgumentException) {
            error = e
        }
        assertEquals("initialStack must not be empty", error?.message)
    }

    @Test
    fun `单条目栈不可返回`() {
        val controller = newController(EInkScreen.Home)
        assertFalse(controller.canPop)
        assertFalse(controller.pop())
        assertSame(EInkScreen.Home, controller.screen)
    }

    @Test
    fun `navigate 入栈并切换当前屏`() {
        val controller = newController(EInkScreen.Home)
        controller.navigate(EInkScreen.Search)
        assertSame(EInkScreen.Search, controller.screen)
        assertTrue(controller.canPop)
        assertTrue(controller.pop())
        assertSame(EInkScreen.Home, controller.screen)
        assertFalse(controller.canPop)
    }

    @Test
    fun `条目 id 单调递增且跨操作唯一`() {
        val controller = newController(EInkScreen.Home, EInkScreen.Search)
        val id0 = controller.currentEntryId
        controller.navigate(EInkScreen.ThemeDebug)
        val id1 = controller.currentEntryId
        controller.pop()
        controller.navigate(EInkScreen.ComponentGallery)
        val id2 = controller.currentEntryId
        assertTrue(0 <= id0 && id0 < id1 && id1 < id2)
    }

    @Test
    fun `pop 返回时复用原条目存储`() {
        val controller = newController(EInkScreen.Home)
        controller.navigate(EInkScreen.Toc("book-a"))
        val tocStore = controller.currentViewModelStore
        val viewModel = TestViewModel()
        tocStore.put("vm", viewModel)
        controller.navigate(EInkScreen.Reader("book-a"))

        controller.pop()

        assertSame("返回时复用原存储（保留界面状态）", tocStore, controller.currentViewModelStore)
        assertSame("存储内容未释放", viewModel, tocStore.get("vm"))
        assertEquals(EInkScreen.Toc("book-a"), controller.screen)
    }

    @Test
    fun `再次进入同一屏是新建存储`() {
        val controller = newController(EInkScreen.Home)
        controller.navigate(EInkScreen.Search)
        val firstVisitStore = controller.currentViewModelStore
        firstVisitStore.put("vm", TestViewModel())

        controller.pop()
        controller.navigate(EInkScreen.Search)

        assertTrue("再进 == 首进：不复用旧条目存储", controller.currentViewModelStore !== firstVisitStore)
    }

    @Test
    fun `pop 清理出栈条目的 ViewModelStore`() {
        val controller = newController(EInkScreen.Home)
        controller.navigate(EInkScreen.Search)
        val searchStore = controller.currentViewModelStore
        searchStore.put("vm", TestViewModel())

        controller.pop()

        assertNull(searchStore.get("vm"))
    }

    @Test
    fun `navigateAndClear 清空整栈并重建单条目`() {
        val controller = newController(EInkScreen.Home, EInkScreen.Search)
        val searchStore = controller.currentViewModelStore
        searchStore.put("vm", TestViewModel())
        controller.navigate(EInkScreen.ThemeDebug)
        val themeStore = controller.currentViewModelStore
        themeStore.put("vm", TestViewModel())

        controller.navigateAndClear(EInkScreen.Home)

        assertFalse(controller.canPop)
        assertSame(EInkScreen.Home, controller.screen)
        assertNull("旧条目存储全部释放", searchStore.get("vm"))
        assertNull(themeStore.get("vm"))
        assertTrue(controller.currentViewModelStore !== searchStore)
    }

    @Test
    fun `replaceTop 替换栈顶并清理旧条目存储`() {
        val controller = newController(EInkScreen.Home, EInkScreen.Toc("book-a"))
        val tocStore = controller.currentViewModelStore
        tocStore.put("vm", TestViewModel())

        controller.replaceTop(EInkScreen.Reader("book-a"))

        assertTrue(controller.canPop)
        controller.pop()
        assertFalse("栈深恰为 2（替换而非入栈）", controller.canPop)
        assertSame(EInkScreen.Home, controller.screen)
        assertNull("被替换条目的存储已清理", tocStore.get("vm"))
    }

    @Test
    fun `replaceTop 在根栈时等效入栈且不清理根存储`() {
        val controller = newController(EInkScreen.Home)
        val homeStore = controller.currentViewModelStore
        val viewModel = TestViewModel()
        homeStore.put("vm", viewModel)

        controller.replaceTop(EInkScreen.Reader("book-a"))

        assertTrue("根栈 replaceTop 是入栈而非替换", controller.canPop)
        controller.pop()
        assertSame("返回回到根条目", homeStore, controller.currentViewModelStore)
        assertSame("根存储未被清理", viewModel, homeStore.get("vm"))
    }


    @Test
    fun `目录跳转 replaceTop 替换中间页并保留更下层`() {
        // EInkApp 目录 fromReader=false 跳转：replaceTop 用阅读页替换目录页，
        // 返回栈回到详情页（书签 / 划线 / 想法同一条链路）
        val controller = newController(EInkScreen.Home)
        controller.navigate(EInkScreen.BookDetail("名", "作者", "book-a"))
        val detailStore = controller.currentViewModelStore
        detailStore.put("vm", TestViewModel())
        controller.navigate(EInkScreen.Toc("book-a", fromReader = false))
        val tocStore = controller.currentViewModelStore
        tocStore.put("vm", TestViewModel())

        controller.replaceTop(EInkScreen.Reader("book-a"))

        assertEquals(EInkScreen.Reader("book-a"), controller.screen)
        assertTrue("详情页保留在栈中", controller.canPop)
        assertNull("目录条目存储已释放", tocStore.get("vm"))
        controller.pop()
        assertEquals(EInkScreen.BookDetail("名", "作者", "book-a"), controller.screen)
        assertSame("详情页存储未被清理", detailStore, controller.currentViewModelStore)
    }

    @Test
    fun `clearAll 清空全部条目存储`() {
        val controller = newController(EInkScreen.Home, EInkScreen.Search)
        val searchStore = controller.currentViewModelStore
        controller.navigate(EInkScreen.ThemeDebug)
        val themeStore = controller.currentViewModelStore
        searchStore.put("a", TestViewModel())
        themeStore.put("b", TestViewModel())

        controller.clearAll()

        assertEquals(0, searchStore.keys().size)
        assertEquals(0, themeStore.keys().size)
        assertFalse(controller.canPop)
    }

    @Test
    fun `EInkNavViewModel 复用控制器`() {
        val holder = EInkNavViewModel()
        assertNull("创建前无控制器", holder.controller)
        val first = holder.getOrCreate(listOf(EInkScreen.Home))

        assertSame("重复 getOrCreate 返回同一控制器", first, holder.getOrCreate(listOf(EInkScreen.Search)))
        assertSame("初栈仅首次生效", first, holder.controller)
        assertSame(EInkScreen.Home, first.screen)
    }

    @Test
    fun `homeEntry 跨覆盖层 push pop 保持句柄稳定`() {
        // 驻留书架层的前提：Home 条目被覆盖期间 entryId 与 ViewModelStore
        // 不变——SaveableStateProvider 作用域与 VM 作用域才得以常驻
        val controller = newController(EInkScreen.Home)
        val homeAtRoot = requireNotNull(controller.homeEntry)

        controller.navigate(EInkScreen.Reader("book-a"))
        val homeUnderReader = requireNotNull(controller.homeEntry)
        assertEquals("驻留期间 entryId 稳定", homeAtRoot.entryId, homeUnderReader.entryId)
        assertSame("驻留期间 VM store 稳定", homeAtRoot.viewModelStore, homeUnderReader.viewModelStore)

        controller.navigate(EInkScreen.Toc("book-a", fromReader = true))
        val homeUnderTwoOverlays = requireNotNull(controller.homeEntry)
        assertEquals(homeAtRoot.entryId, homeUnderTwoOverlays.entryId)
        assertSame(homeAtRoot.viewModelStore, homeUnderTwoOverlays.viewModelStore)

        assertTrue(controller.pop())
        assertTrue(controller.pop())
        val homeAfterPop = requireNotNull(controller.homeEntry)
        assertSame("回到顶层仍同一 store", homeAtRoot.viewModelStore, homeAfterPop.viewModelStore)
    }

    @Test
    fun `栈中无 Home 条目时 homeEntry 为 null`() {
        // navigateAndClear 语义下栈可能没有 Home：驻留层条件自然不成立
        val controller = newController(EInkScreen.Home, EInkScreen.Search)
        controller.navigateAndClear(EInkScreen.Search)
        assertNull(controller.homeEntry)
    }

    @Test
    fun `初始栈 Home 之上叠阅读页时 homeEntry 在栈且指向根条目`() {
        // 冷启动直达阅读：句柄存在（homeShownOnce 门控渲染与否由 UI 层决定）
        val controller = newController(EInkScreen.Home, EInkScreen.Reader("book-a"))
        val home = requireNotNull(controller.homeEntry)

        assertTrue(controller.pop())
        assertSame("弹出阅读页后回到 Home 条目 store", home.viewModelStore, controller.currentViewModelStore)
    }
}

/** ViewModel 基类为 abstract（lifecycle 2.9+ KMP），测试用具体子类作存储载荷。 */
private class TestViewModel : ViewModel()
