package io.legado.app.eink.app

import io.legado.app.eink.contract.AppDownloadProgress
import io.legado.app.eink.contract.AppUpdateEngine
import io.legado.app.eink.contract.AppUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 更新后首次启动日志状态机：取回置状态、无日志/异常静默、单次消费。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EInkAppUpdateViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `首次启动日志取回后置状态并可收起`() = runBlocking {
        val viewModel = EInkAppUpdateViewModel()

        viewModel.loadStartupUpdateLog(FakeAppUpdateEngine(log = "# 更新日志"))

        assertEquals("# 更新日志", viewModel.startupUpdateLog)
        viewModel.dismissStartupUpdateLog()
        assertNull(viewModel.startupUpdateLog)
    }

    @Test
    fun `无更新日志静默`() = runBlocking {
        val viewModel = EInkAppUpdateViewModel()

        viewModel.loadStartupUpdateLog(FakeAppUpdateEngine(log = null))

        assertNull(viewModel.startupUpdateLog)
    }

    @Test
    fun `日志异常静默`() = runBlocking {
        val viewModel = EInkAppUpdateViewModel()

        viewModel.loadStartupUpdateLog(
            FakeAppUpdateEngine(error = IllegalStateException("日志资源缺失"))
        )

        assertNull(viewModel.startupUpdateLog)
    }

    @Test
    fun `启动日志请求只消费一次`() = runBlocking {
        val engine = FakeAppUpdateEngine(log = "日志")
        val viewModel = EInkAppUpdateViewModel()

        viewModel.loadStartupUpdateLog(engine)
        viewModel.loadStartupUpdateLog(engine)

        assertEquals(1, engine.consumeCalls)
        assertEquals("日志", viewModel.startupUpdateLog)
    }

    private class FakeAppUpdateEngine(
        private val log: String? = null,
        private val error: Exception? = null,
    ) : AppUpdateEngine {
        var consumeCalls = 0

        override fun shouldAutoCheckOnStart(): Boolean = false

        override suspend fun checkUpdate(): AppUpdateInfo? = null

        override suspend fun consumeVersionUpdateLog(): String? {
            consumeCalls++
            error?.let { throw it }
            return log
        }

        override fun startDownload(update: AppUpdateInfo) = Unit

        override val downloadProgress: StateFlow<AppDownloadProgress?> =
            MutableStateFlow(null)
    }
}
