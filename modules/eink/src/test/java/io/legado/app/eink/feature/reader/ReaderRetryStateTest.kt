package io.legado.app.eink.feature.reader

import android.app.Application
import io.legado.app.eink.contract.BookHandle
import io.legado.app.eink.contract.ReaderBookSnapshot
import io.legado.app.eink.contract.ReaderEngine
import io.legado.app.eink.contract.ReaderEngineCallback
import io.legado.app.eink.contract.ReaderPrepareResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 重试装载的状态回归（2026-12 真机「加载失败 章节不存在」反馈）：
 *
 * 1. 文字叠加缺陷——重试自错误页发起，attach 进入加载态时不清 error，
 *    「加载数据中…」提示与错误浮层同为整屏居中，两段文字相互叠加
 *    （墨水屏残影下尤其明显）。修复：进加载态同步清 error（与
 *    refreshChapter 的「清页、清错误、进加载态」同一纪律）。
 * 2. 死路重试——「章节不存在」多为保存进度章序超出当前目录（书源
 *    删章/换源目录变短/目录规则变化），常规装载对它无效（目录存在性
 *    判定已通过，不会重拉目录）。修复：手动重试强制重拉目录，经宿主
 *    onChapterListUpdated 钳制越界进度后自愈。
 *
 * 引擎替身在 RecordingEngine 之上覆写会话装载面：loadContent 模拟
 * 「章节不存在」（置引擎消息并回调 onContentUpdated，同宿主 bridge
 * 链路）；attach 的协程跑真实 IO 池，以「attach 体末尾引擎调用计数 +
 * uiState 终态」轮询收敛，不用虚拟时间推进。
 */
class ReaderRetryStateTest {

    private val engine = RetryAttachEngine()
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        injectReaderEngines(engine, FakeGlobalSettings())
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        // 注册表是进程级单例：恢复未注册态，不泄漏给其他测试类
        injectReaderEngines(null, null)
    }

    @Test
    fun `首次装载缺章进错误态且不强制重拉目录`() {
        val vm = ReaderViewModel(Application())
        vm.attach(BOOK_URL)
        // refreshToc 是 attach 体末尾调用：计数到位即装载协程收敛
        awaitCondition { engine.refreshTocCalls == 1 }

        assertEquals("章节不存在", vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
        // 常规装载不重拉目录（目录存在性判定通过即信），强制重拉仅手动重试
        assertEquals(false, engine.lastForceReloadToc)
    }

    @Test
    fun `手动重试进加载态清错误并强制重拉目录`() {
        val vm = ReaderViewModel(Application())
        vm.attach(BOOK_URL)
        awaitCondition { engine.refreshTocCalls == 1 }
        assertEquals("章节不存在", vm.uiState.value.error)

        // 重试仍拿不到内容：loadContent 不再回调（下载未完成形态），
        // 停在加载态——旧实现此处 error 残留「章节不存在」，加载提示
        // 与错误页两段文字同屏叠加
        engine.fireContentUpdatedOnLoad = false
        vm.attach(BOOK_URL, isManualRetry = true)
        awaitCondition { engine.refreshTocCalls == 2 }

        assertTrue(vm.uiState.value.isLoading)
        assertNull("进加载态必须清错误态，否则加载提示与错误页文字叠加", vm.uiState.value.error)
        // 手动重试强制重拉目录（越界进度经宿主钳制自愈的通道）
        assertEquals(true, engine.lastForceReloadToc)
    }

    private fun awaitCondition(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        runBlocking {
            withTimeout(timeoutMs) {
                while (!condition()) delay(10)
            }
        }
    }

    /** 会话装载替身：同一本书、无已排版页，loadContent 可模拟缺章与静默。
     *  RecordingEngine 是 final，经接口委托复用其默认面，只覆写装载路径。 */
    private class RetryAttachEngine(
        private val base: RecordingEngine = RecordingEngine(),
    ) : ReaderEngine by base {

        var engineMessageOverride: String? = null
        var fireContentUpdatedOnLoad = true
        var lastForceReloadToc: Boolean? = null
        var refreshTocCalls = 0

        private var callback: ReaderEngineCallback? = null

        private val bookSnapshot = object : ReaderBookSnapshot {
            override val handle: BookHandle = object : BookHandle {}
            override val bookUrl: String = BOOK_URL
            override val name: String = "测试书"
            override val author: String = "作者"
            override val isLocal: Boolean = false
            override val isInBookshelf: Boolean = true
        }

        override fun register(callback: ReaderEngineCallback) {
            this.callback = callback
        }

        override val isViewportReady: Boolean get() = true
        override val sessionBook: ReaderBookSnapshot get() = bookSnapshot
        override val sessionBookUrl: String get() = BOOK_URL
        override val engineMessage: String? get() = engineMessageOverride
        override val hasLaidOutPages: Boolean get() = false

        override suspend fun resolveBook(bookUrl: String): ReaderBookSnapshot = bookSnapshot

        override suspend fun prepareBookData(
            book: BookHandle,
            forceReloadToc: Boolean,
        ): ReaderPrepareResult {
            lastForceReloadToc = forceReloadToc
            return ReaderPrepareResult.Success
        }

        override fun clearEngineMessage() {
            engineMessageOverride = null
        }

        override fun loadContent(resetPageOffset: Boolean) {
            if (!fireContentUpdatedOnLoad) return
            // 同宿主 bridge 缺章链路：置引擎消息后回调内容更新（VM 据此进错误态）
            engineMessageOverride = "章节不存在"
            callback?.onContentUpdated(0, false, null)
        }

        override fun refreshToc() {
            refreshTocCalls++
        }
    }

    private companion object {
        const val BOOK_URL = "test://retry-book"
    }
}
