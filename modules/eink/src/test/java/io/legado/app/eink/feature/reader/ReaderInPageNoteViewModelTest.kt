package io.legado.app.eink.feature.reader

import android.app.Application
import io.legado.app.eink.contract.BookHandle
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.contract.GlobalSettings
import io.legado.app.eink.contract.ReaderBookSnapshot
import io.legado.app.eink.contract.ReaderEngine
import io.legado.app.eink.contract.ReaderEngineCallback
import io.legado.app.eink.contract.ReaderHeaderFooterVisibility
import io.legado.app.eink.contract.ReaderEngine.ReaderInPageNoteResult
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPrepareResult
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.contract.SessionShelfOpResult
import io.legado.app.eink.contract.StartCacheResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 页内注释浮层的 VM 状态机（0.8.5）：Shown → 浮层态；JumpOnly → 不跳转
 * （跳转暂不开放）不留态；NotFound → 无响应。引擎注入经反射替换注册表（同
 * ReaderViewModelStyleBaseTest）。Main 用 Unconfined：假引擎的 suspend 立即
 * 返回，状态迁移在 openInPageNote 返回前完成，断言无需推进调度器。取消路径
 * 用例改用挂起引擎（每次调用挂在一把 CompletableDeferred 门上，测试手动放行），
 * 放行与取消同样在测试线程同步完成，断言无需推进调度器。
 */
class ReaderInPageNoteViewModelTest {

    private val engine = NoteEngine()
    private val suspendingEngine = SuspendingNoteEngine()
    private val settings = FakeGlobalSettings()

    @Before
    fun setUp() {
        injectEngines(engine, settings)
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        injectEngines(null, null)
    }

    @Test
    fun `有注释正文时进入弹框态`() {
        engine.noteResult = ReaderInPageNoteResult.Shown("注释正文", 3, 12)
        val vm = ReaderViewModel(Application())
        vm.openInPageNote("chapter1.xhtml#fn1")
        val note = vm.uiState.value.inPageNote
        assertEquals(false, note?.loading)
        assertEquals(ReaderInPageNoteResult.Shown("注释正文", 3, 12), note?.result)
        assertTrue(engine.jumps.isEmpty())
    }

    @Test
    fun `只有定位时不跳转也不留浮层态`() {
        // 跳转暂不开放（真机反馈：跳到注释位置回不来），无可展示正文按无响应处理
        engine.noteResult = ReaderInPageNoteResult.JumpOnly(3, 0)
        val vm = ReaderViewModel(Application())
        vm.openInPageNote("chapter1.xhtml#fn1")
        assertNull(vm.uiState.value.inPageNote)
        assertTrue(engine.jumps.isEmpty())
    }

    @Test
    fun `目标无法定位时无响应`() {
        engine.noteResult = ReaderInPageNoteResult.NotFound
        val vm = ReaderViewModel(Application())
        vm.openInPageNote("chapter1.xhtml#missing")
        assertNull(vm.uiState.value.inPageNote)
        assertTrue(engine.jumps.isEmpty())
    }

    @Test
    fun `关闭弹框清态`() {
        engine.noteResult = ReaderInPageNoteResult.Shown("注释正文", 3, 12)
        val vm = ReaderViewModel(Application())
        vm.openInPageNote("chapter1.xhtml#fn1")
        vm.dismissInPageNote()
        assertNull(vm.uiState.value.inPageNote)
    }

    @Test
    fun `加载中关闭弹框——取消的请求不写回弹框态`() {
        injectEngines(suspendingEngine, settings)
        val vm = ReaderViewModel(Application())
        vm.openInPageNote("chapter1.xhtml#fn1") // 挂起在引擎上
        vm.dismissInPageNote() // 取消在途请求并清态
        // 迟到的正文放行给已被取消的请求：取消必须重抛，不得把弹框态写回来
        suspendingEngine.gates[0].complete(ReaderInPageNoteResult.Shown("迟到正文", 3, 12))
        assertNull(vm.uiState.value.inPageNote)
        assertTrue(suspendingEngine.jumps.isEmpty())
    }

    @Test
    fun `加载中关闭弹框——取消的请求 JumpOnly 不补跳转`() {
        injectEngines(suspendingEngine, settings)
        val vm = ReaderViewModel(Application())
        vm.openInPageNote("chapter1.xhtml#fn1")
        vm.dismissInPageNote()
        // 迟到的 JumpOnly 放行：取消分支必须重抛，不得补跳转
        suspendingEngine.gates[0].complete(ReaderInPageNoteResult.JumpOnly(3, 0))
        assertNull(vm.uiState.value.inPageNote)
        assertTrue(suspendingEngine.jumps.isEmpty())
    }

    @Test
    fun `新请求取消旧请求——旧结果不落状态只有新结果生效`() {
        injectEngines(suspendingEngine, settings)
        val vm = ReaderViewModel(Application())
        vm.openInPageNote("#a") // A 挂起
        vm.openInPageNote("#b") // B 取消 A 后挂起
        assertEquals(listOf("#a", "#b"), suspendingEngine.links)
        // A 的迟到结果放行：不得落状态，加载态仍属于 B
        suspendingEngine.gates[0].complete(ReaderInPageNoteResult.Shown("旧注释", 1, 0))
        assertEquals(true, vm.uiState.value.inPageNote?.loading)
        assertNull(vm.uiState.value.inPageNote?.result)
        assertTrue(suspendingEngine.jumps.isEmpty())
        // B 放行后正常进弹框态
        suspendingEngine.gates[1].complete(ReaderInPageNoteResult.Shown("新注释", 3, 12))
        assertEquals(false, vm.uiState.value.inPageNote?.loading)
        assertEquals(
            ReaderInPageNoteResult.Shown("新注释", 3, 12),
            vm.uiState.value.inPageNote?.result,
        )
        assertTrue(suspendingEngine.jumps.isEmpty())
    }

    private fun injectEngines(engine: ReaderEngine?, settings: GlobalSettings?) {
        // Kotlin object 成员是 INSTANCE 的实例字段
        EInkEngineRegistry::class.java.getDeclaredField("_readerEngine").apply {
            isAccessible = true
        }.set(EInkEngineRegistry, engine)
        EInkEngineRegistry::class.java.getDeclaredField("_globalSettings").apply {
            isAccessible = true
        }.set(EInkEngineRegistry, settings)
    }

    /** 假引擎：抽象成员最小直通；本用例只触碰 loadInPageNote 与 jumpToPosition。 */
    private open class NoteEngine : ReaderEngine {
        var noteResult: ReaderInPageNoteResult = ReaderInPageNoteResult.NotFound
        val jumps = mutableListOf<Pair<Int, Int>>()

        override suspend fun loadInPageNote(link: String): ReaderInPageNoteResult = noteResult
        override fun jumpToPosition(chapterIndex: Int, chapterPos: Int): Boolean {
            jumps += chapterIndex to chapterPos
            return true
        }

        override fun register(callback: ReaderEngineCallback) = Unit
        override fun unregister(callback: ReaderEngineCallback) = Unit
        override fun isRegistered(callback: ReaderEngineCallback): Boolean = false
        override fun saveReadingProgress() = Unit
        override val sessionBook: ReaderBookSnapshot? get() = null
        override val sessionBookUrl: String? get() = null
        override val chapterSize: Int get() = 0
        override val currentChapterIndex: Int get() = 0
        override val currentPageIndex: Int get() = 0
        override val engineMessage: String? get() = null
        override val hasLaidOutPages: Boolean get() = false
        override val currentChapterPageSize: Int get() = 0
        override fun currentPage(): ReaderPageSnapshot? = null
        override fun loadBook(book: BookHandle) = Unit
        override fun reloadBook(book: BookHandle) = Unit
        override fun setInBookshelf(value: Boolean) = Unit
        override fun clearEngineMessage() = Unit
        override fun loadContent(resetPageOffset: Boolean) = Unit
        override fun loadContent(chapterIndex: Int, resetPageOffset: Boolean) = Unit
        override fun refreshToc() = Unit
        override suspend fun resolveBook(bookUrl: String): ReaderBookSnapshot? = null
        override suspend fun prepareBookData(
            book: BookHandle,
            forceReloadToc: Boolean,
        ): ReaderPrepareResult =
            ReaderPrepareResult.Success
        override fun nextPage(): Boolean = false
        override fun prevPage(): Boolean = false
        override fun skipToPage(pageIndex: Int) = Unit
        override fun nextChapter(): Boolean = false
        override fun prevChapter(): Boolean = false
        override val autoReadIntervalSec: Int get() = 10
        override suspend fun setAutoReadIntervalSec(value: Int) = Unit
        override suspend fun refreshCurrentChapter() = Unit
        override fun startCache(count: Int, cacheAll: Boolean): StartCacheResult =
            StartCacheResult.NothingToCache
        override suspend fun addSessionBookToShelf(): SessionShelfOpResult =
            SessionShelfOpResult.NotApplicable
        override suspend fun removeSessionBookFromShelf(): SessionShelfOpResult =
            SessionShelfOpResult.NotApplicable
        override fun updateViewSize(
            width: Int,
            height: Int,
            contentPadding: ReaderEngine.ReaderContentPadding,
        ) = Unit
        override fun applyStyle(style: ReaderTextStyle) = Unit
        override fun currentStyle(): ReaderTextStyle = ReaderTextStyle()
        override fun relayout() = Unit
        override val pageTouchSlop: Int get() = 0
        override fun headerFooterVisibility(): ReaderHeaderFooterVisibility =
            ReaderHeaderFooterVisibility(headerVisible = false, footerVisible = true)
        override fun formatTimeNow(): String = ""
    }

    /**
     * 挂起引擎：loadInPageNote 每次调用挂在自己的一把 CompletableDeferred 门上，
     * 由测试手动 complete 放行——模拟宿主迟到返回，用于钉住新请求/关闭对在途
     * 请求的取消分支（取消必须重抛，不写状态、不跳转）。
     */
    private class SuspendingNoteEngine : NoteEngine() {
        val links = mutableListOf<String>()
        val gates = mutableListOf<CompletableDeferred<ReaderInPageNoteResult>>()

        override suspend fun loadInPageNote(link: String): ReaderInPageNoteResult {
            links += link
            val gate = CompletableDeferred<ReaderInPageNoteResult>()
            gates += gate
            return gate.await()
        }
    }

    /** 最小设置桩：接口抽象成员 + 默认直通（同 ReaderViewModelStyleBaseTest）。 */
    private class FakeGlobalSettings : GlobalSettings {
        override var autoRefreshBook = false
        override var defaultToRead = false
        override var volumeKeyPage = false
        override var useDefaultCover = false
        override var pullDownBookmark = false
        override var readerSourceInfoBar = false
        override var hideStatusBar = false
        override var showReviewBubbles = true
        override val threadCount = 1
        override val useAntiAlias = false
        override val preDownloadChapterCount = 0
        override val changeSourceCheckAuthor = true
        override var fontScaleSetting: Int? = null
        override var recentFontPathsEncoding = ""
    }
}
