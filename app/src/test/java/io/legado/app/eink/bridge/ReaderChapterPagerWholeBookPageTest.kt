package io.legado.app.eink.bridge

import android.app.Application
import io.legado.app.constant.ReadTipType
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookChapter
import io.legado.app.data.repository.HighlightRuleRepository
import io.legado.app.data.repository.ReadStyleConfigStore
import io.legado.app.data.repository.ReadStyleRepository
import io.legado.app.domain.gateway.AppUiConfigurationGateway
import io.legado.app.domain.gateway.AppShellSettingsGateway
import io.legado.app.domain.gateway.OtherSettingsGateway
import io.legado.app.domain.gateway.ReadSettingsGateway
import io.legado.app.domain.model.settings.AppUiConfiguration
import io.legado.app.domain.model.settings.AppShellSettings
import io.legado.app.domain.model.settings.OtherSettings
import io.legado.app.domain.model.settings.ReadSettings
import io.legado.app.eink.contract.ReaderEngine
import io.legado.app.help.config.AppConfigStore
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.model.ReadBook
import io.legado.app.support.InMemoryAppDatabaseFixture
import io.legado.app.utils.GSON
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import splitties.init.injectAsAppCtx

/**
 * 墨水屏整书页数估算的**发起时机**锚定（页眉页脚「全书页数」槽位的数据源）。
 *
 * 估算由 `ReadBook.requestWholeBookPageEstimate()` 发起，而它在分页环境
 * （`ReadBook.paginationEnvironment`）未发布时静默返回。完整模式由
 * ReadBookController 在视口变化与排版配置变更两处发布分页环境并请求估算；
 * E-Ink 不宿主那套渲染层，同位职责落在 [ReaderChapterPager]。缺了这一步
 * 的缺陷现象：墨水屏冷启动进书，「全书页数」恒为 `- / -`；进过一次完整模式
 * （其分页环境进程级、不清除）后回到墨水屏才"自愈"。
 *
 * 触发与书的类型无关（本地书的逐章精排 `FullBookPaginator` 同样消费这份
 * 分页环境），这里用不带本地文件的在线书隔离文件系统。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ReaderChapterPagerWholeBookPageTest {

    private class ReadGateway : ReadSettingsGateway {
        override val settings = MutableStateFlow(ReadSettings())
        override val currentSettings get() = settings.value
        override suspend fun update(transform: (ReadSettings) -> ReadSettings) {
            settings.value = transform(settings.value)
        }
    }

    private class OtherGateway : OtherSettingsGateway {
        override val settings = MutableStateFlow(OtherSettings())
        override val currentSettings get() = settings.value
        override suspend fun update(transform: (OtherSettings) -> OtherSettings) {
            settings.value = transform(settings.value)
        }
    }

    /** 排版样式工厂（LegacyReaderPaginationStyleFactory）经 Koin 读界面配置。 */
    private class UiConfigGateway : AppUiConfigurationGateway {
        override val configuration = MutableStateFlow(AppUiConfiguration())
        override val currentConfiguration get() = configuration.value
        override fun synchronizeSystemDarkTheme(isDarkTheme: Boolean) = Unit
    }

    /** 样式工厂取正文颜色时经 ReadStyleResolver 读昼夜模式。 */
    private class ShellGateway : AppShellSettingsGateway {
        override val currentSettings = AppShellSettings()
        override val settings = MutableStateFlow(currentSettings)
        override suspend fun update(transform: (AppShellSettings) -> AppShellSettings) = Unit
    }

    private val read = ReadGateway()
    private lateinit var fixture: InMemoryAppDatabaseFixture
    private lateinit var book: Book

    /** 分页环境是 ReadBook 的进程级私有状态、没有清除入口，测试间经反射复位。 */
    private val environmentField = ReadBook::class.java
        .getDeclaredField("readerPaginationEnvironment")
        .apply { isAccessible = true }

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication().also { it.injectAsAppCtx() }
        AppConfigStore.init(context)
        stopKoin()
        startKoin {
            modules(module {
                single<ReadSettingsGateway> { read }
                single<OtherSettingsGateway> { OtherGateway() }
                single<AppUiConfigurationGateway> { UiConfigGateway() }
                single<AppShellSettingsGateway> { ShellGateway() }
            })
        }
        fixture = InMemoryAppDatabaseFixture(context)
        val db = fixture.database
        val styleRepository = ReadStyleRepository(HighlightRuleRepository(db.highlightRuleDao, context))
        // 页脚右槽配「全书页数」：估算只在页眉页脚确有整书页数需求时才发起
        val config = ReadBookConfig.Config(
            paragraphIndent = "",
            tipFooterRight = ReadTipType.tipWholeBookPage,
        )
        File(styleRepository.configFilePath).writeText(GSON.toJson(List(6) { config }))
        File(styleRepository.shareConfigFilePath).writeText(GSON.toJson(config))
        ReadBookConfig.initialize(ReadStyleConfigStore(styleRepository), read)

        book = Book(
            name = "whole-book-${UUID.randomUUID()}",
            author = "fixture",
            origin = "source",
            bookUrl = "https://fixture/${UUID.randomUUID()}",
        )
        val chapters = (0 until 3).map { index ->
            BookChapter(
                bookUrl = book.bookUrl,
                index = index,
                title = "第${index + 1}章",
                url = "chapter-$index",
                wordCount = "2000",
            )
        }
        db.bookDao.insert(book)
        db.bookChapterDao.insert(*chapters.toTypedArray())
    }

    @After
    fun tearDown() {
        ReadBook.clearCurrentBook()
        environmentField.set(ReadBook, null)
        fixture.close()
        stopKoin()
    }

    /**
     * 回到墨水屏冷启动初态：分页环境未发布，再走一遍换书进书
     * （模块 reloadBook → [ReadBook.resetData]，内部清空整书估算协调器）。
     * 进书自身的估算请求因分页环境未发布而静默返回——修复前墨水屏永远停在这里。
     */
    private fun coldStart() {
        environmentField.set(ReadBook, null)
        ReadBook.resetData(book)
        assertNull(ReadBook.paginationEnvironment)
        assertNull(ReadBook.getWholeBookPageState(0, 0))
    }

    /** 估算在 ReadBook 的 Default/IO 协程里异步落地：轮询等待，不占主线程 looper。 */
    private fun awaitWholeBookPageState() {
        val deadline = System.currentTimeMillis() + AWAIT_TIMEOUT_MILLIS
        while (ReadBook.getWholeBookPageState(0, 0) == null) {
            if (System.currentTimeMillis() > deadline) {
                fail("整书页数估算未落地")
            }
            Thread.sleep(20L)
        }
    }

    @Test
    fun `进书早于视口时视口就绪补发整书页数估算`() {
        coldStart()
        val pager = ReaderChapterPager(onPagesReady = {}, onPagesError = {})

        pager.updateViewport(
            width = 1080,
            height = 1920,
            contentPadding = ReaderEngine.ReaderContentPadding(top = 60, bottom = 48),
        )

        // 发布的是协调器生效的分页输入：与正文分页同视口、同内容边距
        val environment = requireNotNull(ReadBook.paginationEnvironment) {
            "墨水屏视口就绪后未发布分页环境"
        }
        assertEquals(1080, environment.widthPx)
        assertEquals(1920, environment.heightPx)
        assertEquals(60, environment.contentPaddingTopPx)
        assertEquals(48, environment.contentPaddingBottomPx)
        awaitWholeBookPageState()
    }

    @Test
    fun `视口早于进书时进书沿已发布的分页环境发起估算`() {
        coldStart()
        ReadBook.clearCurrentBook()
        val pager = ReaderChapterPager(onPagesReady = {}, onPagesError = {})
        // 冷启动实际时序：画布先出尺寸，模块等视口就绪后才 reloadBook
        pager.updateViewport(width = 1080, height = 1920)
        assertNotNull(ReadBook.paginationEnvironment)
        // 尚未进书：只发布环境，不发起估算
        assertNull(ReadBook.getWholeBookPageState(0, 0))

        ReadBook.resetData(book)

        awaitWholeBookPageState()
    }

    @Test
    fun `样式变更重新发布分页环境并重算整书页数`() {
        coldStart()
        val pager = ReaderChapterPager(onPagesReady = {}, onPagesError = {})
        pager.updateViewport(width = 1080, height = 1920)
        awaitWholeBookPageState()
        val published = ReadBook.paginationEnvironment
        val generation = ReadBook.readerPaginationGeneration

        pager.onStyleChanged()

        assertNotSame(published, ReadBook.paginationEnvironment)
        assertTrue(ReadBook.readerPaginationGeneration > generation)
    }

    @Test
    fun `视口微小漂移不重发整书页数估算`() {
        coldStart()
        val pager = ReaderChapterPager(onPagesReady = {}, onPagesError = {})
        pager.updateViewport(width = 1080, height = 1920)
        awaitWholeBookPageState()
        val published = ReadBook.paginationEnvironment
        val generation = ReadBook.readerPaginationGeneration

        // 页眉页脚后填导致的首帧漂移（小于一行正文）：分页沿用旧视口，估算同理不动
        pager.updateViewport(width = 1080, height = 1930)
        pager.updateViewport(width = 1080, height = 1920)

        assertSame(published, ReadBook.paginationEnvironment)
        assertEquals(generation, ReadBook.readerPaginationGeneration)
    }

    private companion object {
        const val AWAIT_TIMEOUT_MILLIS = 10_000L
    }
}
