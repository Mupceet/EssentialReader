package io.legado.app.eink.bridge

import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.os.BatteryManager
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.script.rhino.runScriptWithContext
import io.legado.app.R
import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.constant.AppConst.timeFormat
import io.legado.app.constant.BookType
import io.legado.app.constant.TIP_TYPE_PICKER_VALUES
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.repository.BookRepository
import io.legado.app.data.repository.ReadSettingsRepository
import io.legado.app.domain.gateway.BackupSettingsGateway
import io.legado.app.domain.gateway.ReadAloudSettingsGateway
import io.legado.app.domain.gateway.ReadStyleGateway
import io.legado.app.domain.usecase.GetReadingProgressUseCase
import io.legado.app.domain.usecase.UploadReadingProgressUseCase
import io.legado.app.eink.contract.BookHandle
import io.legado.app.eink.contract.ReaderBookSnapshot
import io.legado.app.eink.contract.ReaderCloudProgress
import io.legado.app.eink.contract.ReaderEngine
import io.legado.app.eink.contract.ReaderEngine.ReaderInPageNoteResult
import io.legado.app.eink.contract.ReaderEngineCallback
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderHeaderFooterVisibility
import io.legado.app.eink.contract.ReaderHighlightRuleEngine
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPrepareResult
import io.legado.app.eink.contract.ReaderSourceInfo
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import io.legado.app.eink.contract.ReaderSyncTrigger
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.contract.ReaderTipInlineGraphic
import io.legado.app.eink.contract.ReaderTipSlot
import io.legado.app.eink.contract.ReaderTipSlots
import io.legado.app.eink.contract.ReaderTipTypefaces
import io.legado.app.eink.contract.ReaderTipVisual as ContractReaderTipVisual
import io.legado.app.eink.contract.SessionShelfOpResult
import io.legado.app.eink.contract.StartCacheResult
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.book.BookHelp
import io.legado.app.help.book.addType
import io.legado.app.help.book.isLocal
import io.legado.app.help.book.isLocalModified
import io.legado.app.help.book.isOnLineTxt
import io.legado.app.help.book.isType
import io.legado.app.help.book.removeType
import io.legado.app.help.config.CustomTipPlaceholder
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.help.readaloud.cast.CastAssignmentStore
import io.legado.app.help.scanFontFiles
import io.legado.app.model.CacheBook
import io.legado.app.model.ParagraphBubbleSource
import io.legado.app.model.ReadBook
import io.legado.app.model.cache.CacheDownloadRequest
import io.legado.app.model.cache.ChapterSelection
import io.legado.app.model.localBook.LocalBook
import io.legado.app.model.webBook.WebBook
import io.legado.app.feature.reader.legacy.LegacyReaderPageDecorationFactory
import io.legado.app.feature.reader.legacy.ReaderTipSlotResolver
import io.legado.app.feature.reader.core.model.ReaderTipVisual as HostReaderTipVisual
import io.legado.app.model.analyzeRule.AnalyzeRule
import io.legado.app.model.analyzeRule.AnalyzeRule.Companion.setChapter
import io.legado.app.model.analyzeRule.AnalyzeRule.Companion.setCoroutineContext
import io.legado.app.ui.book.read.ReaderContentAvoidancePolicy
import io.legado.app.ui.config.readConfig.ReadConfig
import io.legado.app.ui.login.SourceLoginJsExtensions
import io.legado.app.ui.login.forcedFullscreenBrowserConfig
import io.legado.app.ui.widget.dialog.BottomWebViewDialog
import io.legado.app.utils.isAbsUrl
import io.legado.app.utils.isTrue
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.spToPx
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import splitties.init.appCtx
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext

/** Book 快照实现。 */
internal class ReaderBookSnapshotImpl(override val handle: BookHandle) : ReaderBookSnapshot {
    val book: Book get() = (handle as BookHandleImpl).book
    override val bookUrl: String get() = book.bookUrl
    override val name: String get() = book.name
    override val author: String get() = book.author
    override val isLocal: Boolean get() = book.isLocal
    override val isInBookshelf: Boolean get() = !book.isType(BookType.notShelf)
}

/**
 * 阅读器端口实现：ReadBook 全局状态机 + 排版引擎的
 * 纯转发（含宿主双轨回调 → 模块回调的适配与样式快照映射）。
 * 排版产物由 [ReaderChapterPager] 消费章节输入排出，经
 * [ReaderPageSnapshotMapper] 映射为模块快照。
 *
 * 本上游差异：
 *  - ReadBook.CallBack 只剩 4 个业务方法，渲染回调拆在
 *    ReadBook.ReaderRenderCallback——适配器同时实现两个接口，
 *    注册/注销两轨都走；排版异常不再走 LayoutProgressListener，
 *    改由分页方经 onPagesError 上报；
 *  - durPageIndex 由分页快照派生（pager 分页后回填快照，本端口只读）；
 *  - 排版产物（ReaderPage）随上游重写移入渲染层，E-Ink 不宿主
 *    Compose 渲染层，分页由 ReaderChapterPager 承担；
 *  - 翻页走 moveToNextPage/moveToPrevPage；
 *  - ReadBookConfig 全面只读化，本仓架构护栏（:verifyConfigArchitecture）
 *    禁止直写 —— 写路径统一为 ReadStyleGateway.updateCurrentStyle
 *    （mutation 逐键提交，updateCurrentStyle 只改内存 + publishState，
 *    最后显式 save() 落盘）。
 */
internal object ReaderEngineImpl : ReaderEngine, KoinComponent {

    private val readStyleGateway: ReadStyleGateway by inject()
    private val readSettingsRepository: ReadSettingsRepository by inject()
    private val getReadingProgressUseCase: GetReadingProgressUseCase by inject()
    private val uploadReadingProgressUseCase: UploadReadingProgressUseCase by inject()
    private val backupSettingsGateway: BackupSettingsGateway by inject()
    private val bookRepository: BookRepository by inject()
    private val readAloudSettingsGateway: ReadAloudSettingsGateway by inject()

    /** 页内注释加载器（墨水屏书内链接取文；见 [ReaderInPageNoteLoader]）。 */
    private val inPageNoteLoader by lazy {
        ReaderInPageNoteLoader(bookRepository) { book, chapter ->
            // 与完整模式 ReadBookmarkNavigateDelegate 同一规则：定位坐标必须含实时正文里的多角色标记
            if (readAloudSettingsGateway.currentSettings.multiRoleCast) {
                CastAssignmentStore.labelsForChapter(book.bookUrl, chapter.index)
            } else {
                emptyMap()
            }
        }
    }

    private val progressSyncer by lazy {
        ReaderProgressSyncer(
            getReadingProgress = getReadingProgressUseCase,
            uploadReadingProgress = uploadReadingProgressUseCase,
            backupSettingsGateway = backupSettingsGateway,
        )
    }

    /** 目录页无会话跳章落进度（TocEngineImpl 转发）：抑制下一次进书同步。 */
    internal fun markProgressJumpedForTocJump() {
        progressSyncer.markChapterJumped()
    }

    private val chapterPager = ReaderChapterPager(
        onPagesReady = ::notifyPagesReady,
        onPagesError = ::notifyPagesError,
    )

    private fun notifyPagesReady() {
        // 与 ReadBook 的 upContent 同型：页面对象可能未换（同页重排），靠
        // pageVersion 强制模块画布重绘
        cachedAdapter?.callback?.onContentUpdated(
            relativePosition = 0,
            resetPageOffset = false,
            success = null,
        )
    }

    private fun notifyPagesError(error: Throwable) {
        cachedAdapter?.callback?.onLayoutException(error)
    }

    /** 主题感知图片异步补齐后重映射当前页（切书/离开阅读页后丢弃迟到回调）。 */
    internal fun notifyThemeImageLoaded(bookUrl: String) {
        if (ReadBook.callBack !is EngineCallBackAdapter) return
        if (ReadBook.book?.bookUrl != bookUrl) return
        notifyPagesReady()
    }

    /**
     * 宿主深浅色配置变化：主题感知书源需按新配色重新取正文缓存。
     * 只处理当前已注册的 E-Ink 阅读会话；无主题感知书源时 invalidate 返回 false，零开销。
     */
    internal fun onHostThemeChanged() {
        if (ReadBook.callBack !is EngineCallBackAdapter) return
        if (!ReadBook.invalidateChapterThemeIfChanged()) return
        chapterPager.clear()
        ReadBook.loadContent(resetPageOffset = false)
    }

    private fun Book.snapshot() = ReaderBookSnapshotImpl(BookHandleImpl(this))

    private fun snapshotOf(book: Book?): ReaderBookSnapshot? = book?.snapshot()

    // ---- 注册与生命周期 ----

    /** 按回调实例缓存适配器（ReadBook 注销两轨均用恒等比较，必须同一实例）。 */
    private var cachedAdapter: EngineCallBackAdapter? = null

    private fun adapterFor(callback: ReaderEngineCallback): EngineCallBackAdapter =
        cachedAdapter?.takeIf { it.callback === callback }
            ?: EngineCallBackAdapter(callback).also { cachedAdapter = it }

    override fun register(callback: ReaderEngineCallback) {
        val adapter = adapterFor(callback)
        ReadBook.register(adapter)
        ReadBook.registerRender(adapter)
    }

    override fun unregister(callback: ReaderEngineCallback) {
        // 离开阅读页：把防抖窗口内尚未落盘的排版改动立即落盘（ViewModel 销毁即注销）
        styleSaveDebouncer.flush()
        val adapter = adapterFor(callback)
        ReadBook.unregisterRender(adapter)
        ReadBook.unregister(adapter)
        // 不清分页缓存：目录等界面离开阅读页会销毁 ViewModel 触发 unregister，
        // 返回时要靠热缓存即时恢复渲染（清了就会出现「加载中」再重排）；
        // 只取消在途分页，防止迟到的 commit 通知已销毁的回调
        chapterPager.cancelPending()
        // 跳章抑制标记随会话注销清零（防跨会话残留误抑制下一次进书同步）
        progressSyncer.resetChapterJumped()
    }

    override fun isRegistered(callback: ReaderEngineCallback): Boolean {
        val current = ReadBook.callBack
        return current is EngineCallBackAdapter && current.callback === callback
    }

    override fun saveReadingProgress() {
        ReadBook.saveRead()
    }

    override fun syncCloudProgress(trigger: ReaderSyncTrigger) {
        // 阅读页暂停走这里同步进度：顺带把防抖窗口内的排版改动立即落盘
        styleSaveDebouncer.flush()
        // 提示回调绑定到当前注册的模块回调（迟绑定：注册可能晚于触发）
        progressSyncer.onCloudProgressNewer = { progress ->
            cachedAdapter?.callback?.onCloudProgressNewer(progress)
        }
        progressSyncer.sync(trigger)
    }

    override fun applyCloudProgress(progress: ReaderCloudProgress) {
        progressSyncer.applyCloudProgress(progress)
    }

    override fun coverCloudProgress() {
        progressSyncer.coverCloudProgress()
    }

    // ---- 会话只读状态 ----

    override val sessionBook: ReaderBookSnapshot?
        get() = snapshotOf(ReadBook.book)

    override val sessionBookUrl: String?
        get() = ReadBook.book?.bookUrl

    override val chapterSize: Int
        get() = ReadBook.chapterSize

    override val currentChapterIndex: Int
        get() = ReadBook.durChapterIndex

    override val currentPageIndex: Int
        get() = ReadBook.durPageIndex

    override val engineMessage: String?
        get() = ReadBook.msg

    override val hasLaidOutPages: Boolean
        get() = chapterPager.hasPages

    override val currentChapterDownloadFailed: Boolean
        get() = ReadBook.downloadFailChapters.containsKey(ReadBook.durChapterIndex)

    override val currentChapterPageSize: Int
        get() = chapterPager.currentChapterPageSize

    override fun currentPage(): ReaderPageSnapshot? {
        return chapterPager.currentPageSnapshot()
    }

    /** 当前阅读位置所在页元数据（页面级书签 toggle 落库来源）；未分页返回 null。 */
    internal fun currentPageMeta(): ReaderPageMeta? = chapterPager.currentPageMeta()

    // ---- 会话控制 ----

    override fun loadBook(book: BookHandle) {
        val b = (book as BookHandleImpl).book
        // 书签位置缓存对齐会话书（E-Ink 自有缓存，宿主 ReaderBookmarkState
        // 在 eink 模式不初始化）：换书/重载都刷新收集源，同书幂等不重订
        EInkBookmarkState.attach(b)
        // 模块从目录/换源返回时对同一本书也会重走 loadBook：同书不清分页
        // 缓存，返回阅读页直接用热缓存渲染；换书必须清，防止旧书页残留
        if (ReadBook.book?.bookUrl != b.bookUrl) {
            chapterPager.clear()
        }
        ReadBook.upData(b)
        // upData 跳章分支会 clearTextChapter 连带清空 ReadBook 分页快照：
        // 章节输入窗口为空时对账一次，预排过的热缓存补发布，页内导航不断链
        chapterPager.syncWithWindow()
    }

    override fun reloadBook(book: BookHandle) {
        val b = (book as BookHandleImpl).book
        EInkBookmarkState.attach(b)
        if (ReadBook.book?.bookUrl != b.bookUrl) {
            chapterPager.clear()
        }
        ReadBook.resetData(b)
    }

    override fun setInBookshelf(value: Boolean) {
        ReadBook.inBookshelf = value
    }

    override fun clearEngineMessage() {
        ReadBook.upMsg(null)
    }

    override fun loadContent(resetPageOffset: Boolean) {
        // 当前章优先装载（完整模式 loadInitialContent 同款）：相邻章等当前章
        // 装载完成后才开始，避免弱 SoC 上三章内容处理并发抢占、拖慢用户
        // 正在等待的当前章分页。同键在途去重由 ReaderChapterPager 承担
        ReadBook.loadInitialContent(resetPageOffset = resetPageOffset)
    }

    override fun loadContent(chapterIndex: Int, resetPageOffset: Boolean) {
        ReadBook.loadContent(chapterIndex, resetPageOffset = resetPageOffset)
    }

    override fun prefetchOpen(bookUrl: String) {
        // 完整模式 MainNavigator 的进书预取同款：点击即装载（会话 + 当前章
        // 内容）与导航切换并行；内部自带 callBack 占用/朗读中/数据不全等
        // 前置守卫，不满足时静默交还阅读页常规装载
        ReadBook.prefetchForOpen(bookUrl)
    }

    override fun refreshToc() {
        ReadBook.upToc()
    }

    override suspend fun resolveBook(bookUrl: String): ReaderBookSnapshot? {
        val book = appDb.bookDao.getBook(bookUrl)
            ?: appDb.searchBookDao.getSearchBook(bookUrl)?.toBook()?.apply {
                addType(BookType.notShelf)
                save()
            }
        return snapshotOf(book)
    }

    override suspend fun prepareBookData(
        bookHandle: BookHandle,
        forceReloadToc: Boolean,
    ): ReaderPrepareResult {
        val book = (bookHandle as BookHandleImpl).book
        if (!book.isLocal && book.tocUrl.isEmpty()) {
            val source = ReadBook.bookSource
                ?: return ReaderPrepareResult.NoSource
            try {
                WebBook.getBookInfoAwait(source, book, canReName = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                return ReaderPrepareResult.BookInfoFailure(e)
            }
        }
        // 手动重试无视目录判定强制重拉：进度章序越界（书源删章/换源目录
        // 变短/目录规则变化）时「章节不存在」重试走常规装载是死路；重拉
        // 入库经 onChapterListUpdated 把越界进度钳回新目录，重试才有自愈能力
        if (forceReloadToc || ReadBook.chapterSize == 0 || book.isLocalModified()) {
            return loadChapterListIntoDb(book)
        }
        return ReaderPrepareResult.Success
    }

    /** 目录入库（本地书走 LocalBook；网络书重定向时替换记录并迁移缓存）。 */
    private suspend fun loadChapterListIntoDb(book: Book): ReaderPrepareResult {
        if (book.isLocal) {
            return try {
                LocalBook.getChapterList(book).let { chapters ->
                    appDb.bookChapterDao.delByBook(book.bookUrl)
                    appDb.bookChapterDao.insert(*chapters.toTypedArray())
                    appDb.bookDao.update(book)
                    ReadBook.onChapterListUpdated(book)
                }
                ReaderPrepareResult.Success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                ReaderPrepareResult.TocFailure(e)
            }
        }
        val source = ReadBook.bookSource
            ?: return ReaderPrepareResult.NoSource
        val oldBook = book.copy()
        val chapters = try {
            WebBook.getChapterListAwait(source, book, true).getOrThrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return ReaderPrepareResult.TocFailure(e)
        }
        if (oldBook.bookUrl == book.bookUrl) {
            appDb.bookDao.update(book)
        } else {
            // 目录地址重定向，替换书架记录并迁移缓存目录
            appDb.bookDao.replace(oldBook, book)
            BookHelp.updateCacheFolder(oldBook, book)
        }
        appDb.bookChapterDao.delByBook(oldBook.bookUrl)
        appDb.bookChapterDao.insert(*chapters.toTypedArray())
        ReadBook.onChapterListUpdated(book)
        return ReaderPrepareResult.Success
    }

    // ---- 翻页 ----

    // 页内翻页只落进度（moveToNextPage/moveToPrevPage 内部的 saveRead），
    // curPageChanged 携带的阅读时长与预下载由 onComposeManualPageCommitted 补齐
    // （与宿主 Compose 画布修复的缺口同源）；章末翻章的 moveToNextChapter/
    // moveToPrevChapter 内部已调 curPageChanged，无需重复补
    override fun nextPage(): Boolean {
        if (ReadBook.moveToNextPage()) {
            ReadBook.onComposeManualPageCommitted()
            return true
        }
        return ReadBook.moveToNextChapter(upContent = true)
    }

    override fun prevPage(): Boolean {
        if (ReadBook.moveToPrevPage()) {
            ReadBook.onComposeManualPageCommitted()
            return true
        }
        return ReadBook.moveToPrevChapter(upContent = true, toLast = true)
    }

    override fun skipToPage(pageIndex: Int) {
        ReadBook.skipToPage(pageIndex)
    }

    override fun nextChapter(): Boolean =
        ReadBook.moveToNextChapter(upContent = true)

    override fun prevChapter(): Boolean =
        ReadBook.moveToPrevChapter(upContent = true, toLast = false)

    override fun jumpToPosition(chapterIndex: Int, chapterPos: Int): Boolean {
        if (ReadBook.book == null) return false
        // 跳章是用户显式选点：抑制下一次进书同步（宿主 chapterChanged 同位）
        progressSyncer.markChapterJumped()
        ReadBook.saveReadingAnchorBeforeChapterJump(chapterIndex, chapterPos)
        ReadBook.openChapter(chapterIndex, chapterPos)
        return true
    }

    override val autoReadIntervalSec: Int
        get() = ReadBookConfig.autoReadSpeed

    override suspend fun setAutoReadIntervalSec(value: Int) {
        readSettingsRepository.setAutoReadSpeed(value)
    }

    // ---- 章节操作 ----

    override suspend fun refreshCurrentChapter() {
        val book = ReadBook.book ?: return
        // 对齐宿主菜单刷新（ReadBookViewModel MenuRefreshDur 先 clearTextChapter
        // 再删缓存重拉）：清内存章（输入窗口 + 分页快照）让正文区立即让位
        // 加载提示，旧正文不得回闪；eink 分页缓存同步失效当前章（见
        // ReaderChapterPager.invalidateCurrentChapter）
        ReadBook.clearTextChapter()
        chapterPager.invalidateCurrentChapter()
        appDb.bookChapterDao.getChapter(book.bookUrl, ReadBook.durChapterIndex)?.let { chapter ->
            BookHelp.delContent(book, chapter)
        }
        ReadBook.loadContent(ReadBook.durChapterIndex, resetPageOffset = false)
    }

    override fun startCache(count: Int, cacheAll: Boolean): StartCacheResult {
        val book = ReadBook.book ?: return StartCacheResult.NothingToCache
        if (book.isLocal) return StartCacheResult.LocalBook
        val end = if (cacheAll) {
            book.totalChapterNum - 1
        } else {
            min(ReadBook.durChapterIndex + count, book.totalChapterNum - 1)
        }
        // 本上游 CacheBook.start(book, start, end) 为 suspend，等价改为
        // 直接构造请求走非 suspend 重载（与宿主实现一致）
        CacheBook.start(
            appCtx,
            CacheDownloadRequest(
                bookUrl = book.bookUrl,
                selection = ChapterSelection.Range(ReadBook.durChapterIndex, end),
            ),
            isLocal = book.isLocal,
        )
        return StartCacheResult.Started
    }

    override suspend fun addSessionBookToShelf(): SessionShelfOpResult {
        val book = ReadBook.book ?: return SessionShelfOpResult.NotApplicable
        return try {
            if (book.isType(BookType.notShelf)) {
                book.removeType(BookType.notShelf)
                if (book.order == 0) {
                    book.order = appDb.bookDao.minOrder - 1
                }
                ReadBook.inBookshelf = true
                book.save()
                SessionShelfOpResult.Success
            } else {
                SessionShelfOpResult.NotApplicable
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            SessionShelfOpResult.Failure(e)
        }
    }

    override suspend fun removeSessionBookFromShelf(): SessionShelfOpResult {
        val book = ReadBook.book ?: return SessionShelfOpResult.NotApplicable
        return try {
            if (!book.isType(BookType.notShelf)) {
                book.addType(BookType.notShelf)
                ReadBook.inBookshelf = false
                book.save()
                SessionShelfOpResult.Success
            } else {
                SessionShelfOpResult.NotApplicable
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            SessionShelfOpResult.Failure(e)
        }
    }

    // ---- 排版 ----

    /**
     * 排版内容边距解析：与完整模式 ReadBookRouteScreen 同一策略同一配置
     * （[ReaderContentAvoidancePolicy]：hideStatusBar / hideNavigationBar /
     * paddingDisplayCutouts / 多窗），模块只交忽略可见性 insets 采样。
     * 策略单一事实源在宿主侧，配置键演进模块零改动。
     */
    override fun resolveContentPadding(
        insets: ReaderEngine.ReaderSystemBarInsets,
        hideStatusBar: Boolean,
    ): ReaderEngine.ReaderContentPadding {
        val padding = ReaderContentAvoidancePolicy.padding(
            insets = ReaderContentAvoidancePolicy.SystemBarInsets(
                statusBarTopPx = insets.statusBarTopPx,
                navigationBarBottomPx = insets.navigationBarBottomPx,
                cutoutLeftPx = insets.cutoutLeftPx,
                cutoutTopPx = insets.cutoutTopPx,
                cutoutRightPx = insets.cutoutRightPx,
                cutoutBottomPx = insets.cutoutBottomPx,
            ),
            hideStatusBar = hideStatusBar,
            hideNavigationBar = readSettingsRepository.currentSettings.hideNavigationBar,
            paddingDisplayCutouts = readSettingsRepository.currentSettings.paddingDisplayCutouts,
            inMultiWindow = EInkBridge.hostActivity()?.isInMultiWindowMode ?: false,
        )
        return ReaderEngine.ReaderContentPadding(
            left = padding.left,
            top = padding.top,
            right = padding.right,
            bottom = padding.bottom,
        )
    }

    override fun updateViewSize(
        width: Int,
        height: Int,
        contentPadding: ReaderEngine.ReaderContentPadding,
    ) {
        chapterPager.updateViewport(width, height, contentPadding)
    }

    override val isViewportReady: Boolean
        get() = chapterPager.hasViewport

    override fun applyStyle(style: ReaderTextStyle) {
        buildStyleMutations(style).forEach(readStyleGateway::updateCurrentStyle)
        // 正文系统预设写入全局 systemTypefaces（ReadSettings，非样式键）；
        // 同值重复写无害，DataStore 异步落盘。必须 UNDISPATCHED（与
        // ReadStyleDelegate.selectSystemTypeface 同款）：onStyleChanged 的
        // 分页工厂同步读 systemTypefaces，内存值须在其前就位
        // （setSystemTypefaces 的 putInt 内存层同步生效，磁盘异步不受影响）
        when (style.bodyFont) {
            ReaderFontSelection.Sans -> styleScope.launch(start = CoroutineStart.UNDISPATCHED) { readSettingsRepository.setSystemTypefaces(0) }
            ReaderFontSelection.Serif -> styleScope.launch(start = CoroutineStart.UNDISPATCHED) { readSettingsRepository.setSystemTypefaces(1) }
            ReaderFontSelection.Mono -> styleScope.launch(start = CoroutineStart.UNDISPATCHED) { readSettingsRepository.setSystemTypefaces(2) }
            else -> Unit
        }
        // 两端对齐 / 底部对齐是全局阅读设置（ReadSettings，不随书），没有样式键：
        // 与 systemTypefaces 同款单独写入，内存值须在 onStyleChanged 之前就位
        style.bodyFullJustify?.let { value ->
            styleScope.launch(start = CoroutineStart.UNDISPATCHED) {
                readSettingsRepository.setTextFullJustify(value)
            }
        }
        style.bodyBottomJustify?.let { value ->
            styleScope.launch(start = CoroutineStart.UNDISPATCHED) {
                readSettingsRepository.setTextBottomJustify(value)
            }
        }
        // 落盘防抖：内存配置已同步更新（预览不依赖落盘），连续调参只在停止
        // 变化后落盘一次；离开阅读页与进度同步时经 flush 立即落盘
        styleSaveDebouncer.submit()
        chapterPager.onStyleChanged()
    }

    override fun currentStyle(): ReaderTextStyle = ReadBookConfig.snapshotStyle()

    /** 从阅读配置读取排版参数快照。页眉模式读宿主 0 档（随状态栏）时
     *  保持 null（不管理）；footer 仅显/隐两态，0 档读回 true。 */
    private fun ReadBookConfig.snapshotStyle(): ReaderTextStyle = ReaderTextStyle(
        textSize = textSize,
        letterSpacing = letterSpacing,
        indentChars = paragraphIndent.count { it == INDENT_CHAR[0] },
        lineSpacing = lineSpacingExtra,
        paragraphSpacing = paragraphSpacing,
        paddingLeft = paddingLeft,
        paddingTop = paddingTop,
        paddingRight = paddingRight,
        paddingBottom = paddingBottom,
        headerPaddingLeft = durConfig.headerPaddingLeft,
        headerPaddingTop = durConfig.headerPaddingTop,
        headerPaddingRight = durConfig.headerPaddingRight,
        headerPaddingBottom = durConfig.headerPaddingBottom,
        footerPaddingLeft = durConfig.footerPaddingLeft,
        footerPaddingTop = durConfig.footerPaddingTop,
        footerPaddingRight = durConfig.footerPaddingRight,
        footerPaddingBottom = durConfig.footerPaddingBottom,
        bodyWeight = durConfig.textBold,
        titleWeight = durConfig.titleBold,
        titleMode = titleMode,
        // 墨水屏侧标题字号按绝对 sp 解释；宿主开启「标题字号相对正文」时，
        // 快照必须给实际渲染字号，不能把相对偏移当绝对字号展示。
        titleSize = durConfig.resolvedTitleSizeSp(),
        titleTopSpacing = durConfig.titleTopSpacing,
        titleBottomSpacing = durConfig.titleBottomSpacing,
        titleLineSpacing = durConfig.titleLineSpacingExtra,
        bodyFont = bodyFontSelection(durConfig.textFont),
        titleFont = followBodyIfSame(durConfig.titleFont, durConfig.textFont),
        headerFont = followBodyIfSame(durConfig.headerFont, durConfig.textFont),
        headerSize = durConfig.headerFontSize,
        // 页脚字号与完整模式装饰工厂同源解析：applyHeaderStyle 开启时跟随
        // 页眉字号（字体侧经 headerFooterTypefaces 的 resolveFooterTipFont
        // 同样处理，两侧口径一致）
        footerSize = if (durConfig.applyHeaderStyle) {
            durConfig.headerFontSize
        } else {
            durConfig.footerFontSize
        },
        // 分隔线读宿主配置真值（0.8.2 起恢复绘制）：模块两渲染面（阅读页
        // tip 行与屏保）按 headerDivider/footerDivider == true 画线，几何
        // （厚度计入 extent、分隔线位留在带内）此前已按宿主配置预留——
        // 恢复仅放开样式值，分页几何两模式始终一致
        headerDivider = durConfig.showHeaderLine,
        footerDivider = durConfig.showFooterLine,
        headerMode = when (durConfig.headerMode) {
            1 -> 1
            2 -> 2
            else -> null
        },
        footerVisible = when (durConfig.footerMode) {
            1 -> false
            else -> true
        },
        // 0.8.1 参数总账补全（整页下划线族 + 标题分段）：读回宿主配置原值
        bodyUnderline = durConfig.underline,
        bodyUnderlineWidth = durConfig.underlineHeight,
        bodyUnderlineOffset = durConfig.underlinePadding,
        bodyUnderlineExtend = durConfig.underlineExtend,
        bodyUnderlineDashed = durConfig.dottedLine,
        bodyUnderlineDashOn = durConfig.dottedBase,
        bodyUnderlineDashOff = durConfig.dottedRatio,
        titleSegmentMode = durConfig.titleSegType,
        titleSegmentDistance = durConfig.titleSegDistance,
        titleSegmentDelimiter = durConfig.titleSegFlag,
        titleSegmentScale = durConfig.titleSegScaling,
        // 副标题间距（0.8.3 勘误入账）：宿主原值，引擎内部按 /10 × 标题字高展开
        titleSegmentSpacing = durConfig.titleLineSpacingSub,
        bodyItalic = durConfig.textItalic,
        footerFont = followBodyIfSame(durConfig.footerFont, durConfig.textFont),
        // 0.8.7 入账：页脚跟随开关读宿主真值。footerSize 仍是有效值（跟随时
        // 即页眉字号）——页脚字号行只在跟随关闭时呈现，届时有效值即独立值
        footerFollowHeader = durConfig.applyHeaderStyle,
        // 槽位内容类型与 headerFooterTipSlots 的解析读同一份配置（config 感知取值）；
        // 自定义模板同理，只在槽位内容为「自定义」时参与渲染
        headerLeftContent = tipHeaderLeft,
        headerMiddleContent = tipHeaderMiddle,
        headerRightContent = tipHeaderRight,
        footerLeftContent = tipFooterLeft,
        footerMiddleContent = tipFooterMiddle,
        footerRightContent = tipFooterRight,
        headerLeftTemplate = customTipHeaderLeft,
        headerMiddleTemplate = customTipHeaderMiddle,
        headerRightTemplate = customTipHeaderRight,
        footerLeftTemplate = customTipFooterLeft,
        footerMiddleTemplate = customTipFooterMiddle,
        footerRightTemplate = customTipFooterRight,
        // 两端对齐 / 底部对齐：全局阅读设置，不随书
        bodyFullJustify = textFullJustify,
        bodyBottomJustify = textBottomJustify,
    )

    /** 正文正文字体取值：有文件用文件，否则按全局 systemTypefaces 映射系统预设。 */
    private fun bodyFontSelection(path: String): ReaderFontSelection = if (path.isNotBlank()) {
        ReaderFontSelection.File(path)
    } else {
        when (readSettingsRepository.currentSettings.systemTypefaces) {
            1 -> ReaderFontSelection.Serif
            2 -> ReaderFontSelection.Mono
            else -> ReaderFontSelection.Sans
        }
    }

    /** 与正文路径相同（含同为空）读回 FollowBody：跟随语义不被首次往返
     * 展开成的显式路径打散；完整模式单独设的相同字体文件同样收拢为
     * 跟随（字体一致，无行为差异）。 */
    private fun followBodyIfSame(path: String, bodyPath: String): ReaderFontSelection =
        if (path.isBlank() || path == bodyPath) {
            ReaderFontSelection.FollowBody
        } else {
            ReaderFontSelection.File(path)
        }

    override fun relayout() {
        // 不清分页缓存：重排是否发生由缓存键决定（内容 hash/排版样式/视口任一
        // 变化才会重排）。模块在重入阅读页和尺寸回调处都会调 relayout，清了
        // 缓存就会把无变化的重排变成「清屏→全量重排」的抖动；样式变更已由
        // applyStyle 的 onStyleChanged 走键失效，无需在此强清
        ReadBook.clearTextChapter()
        val index = ReadBook.durChapterIndex
        ReadBook.removeLoading(index - 1)
        ReadBook.removeLoading(index)
        ReadBook.removeLoading(index + 1)
        ReadBook.loadContent(resetPageOffset = false)
    }

    // ---- 高亮规则 ----

    /** 规则管理的数据面（实体↔投影互转、落库后重排都在 HighlightRuleEngineImpl）。 */
    override val highlightRules: ReaderHighlightRuleEngine = HighlightRuleEngineImpl

    // ---- 图片动作 ----

    /** 图片点击分派防抖（毫秒窗口，对齐全模式 ReadBookController 图点连击间隔）。 */
    private var lastImageActionAt = 0L

    /**
     * 图片点击动作分派（[ReaderEngine.dispatchImageAction] 实现）：复刻
     * 完整模式 `ReadBookController.clickImg` 的执行环境——书源 JS 上下文
     * 里求值图片选项的 `click` 脚本，注入 java（[SourceLoginJsExtensions]）/
     * book / chapter / result 绑定；脚本通常调 `java.showBrowser` 弹
     * [io.legado.app.ui.widget.dialog.BottomWebViewDialog]（段评 WebView
     * 评论页，弹窗高度遵循宿主段评弹窗设置）。
     *
     * 「点击图片方式」设置语义：禁用（3）不分派；仅在线书（2）对本地书
     * 不分派；其余按单次点击分派——图片查看器（1）与双击触发（4）在
     * E-Ink 无对应交互（模块无图片查看器、无图点双击手势），降级为单次
     * 点击分派脚本，弹层内容不因此变化。段评气泡弹窗高度沿用完整模式
     * 同键设置（[io.legado.app.domain.model.settings.ReadSettings.paragraphCommentHeightPercent]），
     * 不再强制全屏或覆盖书源弹窗配置。
     */
    override fun dispatchImageAction(action: String, source: String) {
        val now = System.currentTimeMillis()
        if (now - lastImageActionAt < 300L) return
        when (readSettingsRepository.currentSettings.clickImgWay) {
            "3" -> return
            "2" -> if (ReadBook.book?.isOnLineTxt != true) return
            else -> Unit
        }
        val activity = EInkBridge.hostActivity() ?: return
        lastImageActionAt = now
        activity.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bookSource = ReadBook.bookSource ?: return@launch
                val heightPercent =
                    readSettingsRepository.currentSettings.paragraphCommentHeightPercent
                val java = SourceLoginJsExtensions(
                    activity, bookSource, BookType.text,
                    browserHeightPercent =
                        ParagraphBubbleSource.paragraphCommentHeightPercent(heightPercent, source),
                )
                val book = ReadBook.book ?: return@launch
                val chapter = appDb.bookChapterDao.getChapter(
                    book.bookUrl,
                    ReadBook.durChapterIndex
                ) ?: throw NoStackTraceException("no find chapter")
                runScriptWithContext {
                    bookSource.evalJS(action) {
                        put("java", java)
                        put("book", book)
                        put("chapter", chapter)
                        put("result", source)
                    }
                }
            } catch (e: Throwable) {
                AppLog.put("执行图片链接click键值出错\n${e.localizedMessage}", e, true)
            }
        }
    }

    // ---- 页内注释 ----

    /**
     * [ReaderEngine.loadInPageNote]：会话书在位才解析；契约要求不抛，异常
     * 按目标无法定位处理（取消照常重抛）。
     */
    override suspend fun loadInPageNote(link: String): ReaderInPageNoteResult {
        val book = ReadBook.book ?: return ReaderInPageNoteResult.NotFound
        return try {
            inPageNoteLoader.load(book, link, ReadBook.durChapterIndex)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.put("解析书内链接失败\n${e.localizedMessage}", e)
            ReaderInPageNoteResult.NotFound
        }
    }

    // ---- 会话书源信息 ----

    /**
     * 当前会话书源能力信息（[ReaderEngine.sessionSourceInfo] 实现）：
     * 从 ReadBook 会话书源即时读取；本地书/无会话/无源返回 null。
     */
    override fun sessionSourceInfo(): ReaderSourceInfo? {
        val book = ReadBook.book ?: return null
        if (book.isLocal) return null
        val source = ReadBook.bookSource ?: return null
        return ReaderSourceInfo(
            url = source.bookSourceUrl,
            name = source.bookSourceName,
            hasLogin = !source.loginUrl.isNullOrBlank(),
            hasPayAction = !source.getContentRule().payAction.isNullOrBlank(),
        )
    }

    // ---- 章节付费 ----

    /**
     * 当前会话书源是否配置了章节付费动作（正文规则 payAction）。
     * 阅读菜单「购买本章」入口按本值渲染；本地书无书源恒 false。
     */
    override fun hasPayAction(): Boolean {
        val book = ReadBook.book ?: return false
        if (book.isLocal) return false
        val source = ReadBook.bookSource ?: return false
        return !source.getContentRule().payAction.isNullOrBlank()
    }

    /**
     * 执行当前章付费动作（[ReaderEngine.requestChapterPay] 实现）：语义
     * 复刻完整模式 ReadBookViewModel.confirmPayAction 与漫画侧
     * MangaReaderActionRepository.payCurrentChapter——书源 JS 上下文里
     * 求值 payAction（绑定 book/chapter）：
     *  - 返回 URL：经 [BottomWebViewDialog] 打开付费页（墨水屏章节付费页
     *    强制全屏呈现 + 翻页控制条；段评 showBrowser 不走该定制，弹窗高度
     *    沿用宿主段评设置），Cookie 随 sourceKey 绑定书源；
     *  - 返回 true：清当前章缓存 → 重拉目录替换入库 →
     *    [ReadBook.onChapterListUpdated] 刷新会话并自动重载当前章
     *    （内容更新经既有回调推送模块）。
     */
    override suspend fun requestChapterPay(): ReaderEngine.ReaderPayResult {
        val book = ReadBook.book
            ?: return ReaderEngine.ReaderPayResult.Failed(
                NoStackTraceException("无阅读会话")
            )
        if (book.isLocal) {
            return ReaderEngine.ReaderPayResult.Failed(
                NoStackTraceException("本地书籍无付费动作")
            )
        }
        val source = ReadBook.bookSource
            ?: return ReaderEngine.ReaderPayResult.Failed(
                NoStackTraceException("无书源")
            )
        val payAction = source.getContentRule().payAction
        if (payAction.isNullOrBlank()) {
            return ReaderEngine.ReaderPayResult.Failed(
                NoStackTraceException("no pay action")
            )
        }
        val chapter = appDb.bookChapterDao.getChapter(book.bookUrl, ReadBook.durChapterIndex)
            ?: return ReaderEngine.ReaderPayResult.Failed(
                NoStackTraceException("no find chapter")
            )
        return try {
            val callerContext = currentCoroutineContext()
            val result = runScriptWithContext {
                val analyzeRule = AnalyzeRule(book, source)
                analyzeRule.setCoroutineContext(callerContext)
                analyzeRule.setBaseUrl(chapter.url)
                analyzeRule.setChapter(chapter)
                analyzeRule.evalJS(payAction).toString()
            }
            when {
                result.isAbsUrl() -> {
                    // 付费页在宿主 Activity 上弹出（主线程事务）；弹层关闭即
                    // 返回 E-Ink 界面，用户完成购买后自行刷新本章见新内容
                    val activity = EInkBridge.hostActivity()
                        ?: return ReaderEngine.ReaderPayResult.Failed(
                            NoStackTraceException("宿主界面不在前台")
                        )
                    withContext(Dispatchers.Main) {
                        activity.showDialogFragment(
                            BottomWebViewDialog(
                                source.getKey(),
                                BookType.text,
                                result,
                                config = forcedFullscreenBrowserConfig(null),
                                noTransition = true,
                            )
                        )
                    }
                    ReaderEngine.ReaderPayResult.PayPageOpened
                }

                result.isTrue() -> {
                    // 购买成功：清当前章缓存，重拉目录替换入库，会话刷新
                    // （onChapterListUpdated 内部 loadContent(true) 重载当前章）
                    BookHelp.delContent(book, chapter)
                    val chapters = WebBook.getChapterListAwait(source, book, true).getOrThrow()
                    appDb.bookChapterDao.delByBook(book.bookUrl)
                    appDb.bookChapterDao.insert(*chapters.toTypedArray())
                    bookRepository.update(book)
                    ReadBook.onChapterListUpdated(book)
                    ReaderEngine.ReaderPayResult.ChapterRefreshed
                }

                else -> ReaderEngine.ReaderPayResult.Failed(
                    NoStackTraceException("pay action returned $result")
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.put("执行购买操作出错\n${e.localizedMessage}", e, true)
            ReaderEngine.ReaderPayResult.Failed(e)
        }
    }

    // ---- 触控与页眉页脚 ----

    override val pageTouchSlop: Int
        get() = ReadConfig.pageTouchSlop

    override fun headerFooterVisibility(): ReaderHeaderFooterVisibility =
        ReaderHeaderFooterVisibility(
            headerVisible = when (ReadBookConfig.headerMode) {
                1 -> true
                2 -> false
                else -> ReadBookConfig.hideStatusBar
            },
            footerVisible = ReadBookConfig.footerMode != 1,
        )

    override fun headerFooterTipSlots(): ReaderTipSlots {
        // 当前页上下文：快照未就绪（排版窗口）时章标题空、页数 0——槽位
        // 文本按完整模式同一规则取值（页数未知给 `-`、进度按章计）
        val context = ReaderTipSlotResolver.buildContext(
            bookName = ReadBook.book?.name.orEmpty(),
            chapterTitle = chapterPager.currentPageSnapshot()?.title.orEmpty(),
            chapterIndex = ReadBook.durChapterIndex,
            pageIndex = ReadBook.durPageIndex,
            chapterPageCount = chapterPager.currentChapterPageSize,
            chapterCount = ReadBook.chapterSize,
            time = timeFormat.format(Date()),
            batteryPercent = currentBatteryPercent(),
        )
        val header = ReaderTipSlotResolver.resolveBand(
            context,
            slots = listOf(
                ReadBookConfig.tipHeaderLeft to ReadBookConfig.customTipHeaderLeft,
                ReadBookConfig.tipHeaderMiddle to ReadBookConfig.customTipHeaderMiddle,
                ReadBookConfig.tipHeaderRight to ReadBookConfig.customTipHeaderRight,
            ),
        )
        val footer = ReaderTipSlotResolver.resolveBand(
            context,
            slots = listOf(
                ReadBookConfig.tipFooterLeft to ReadBookConfig.customTipFooterLeft,
                ReadBookConfig.tipFooterMiddle to ReadBookConfig.customTipFooterMiddle,
                ReadBookConfig.tipFooterRight to ReadBookConfig.customTipFooterRight,
            ),
        )
        return ReaderTipSlots(
            headerLeft = header.getOrNull(0).toContractSlot(),
            headerMiddle = header.getOrNull(1).toContractSlot(),
            headerRight = header.getOrNull(2).toContractSlot(),
            footerLeft = footer.getOrNull(0).toContractSlot(),
            footerMiddle = footer.getOrNull(1).toContractSlot(),
            footerRight = footer.getOrNull(2).toContractSlot(),
        )
    }

    private fun ReaderTipSlotResolver.ResolvedTipSlot?.toContractSlot(): ReaderTipSlot? =
        this?.let {
            ReaderTipSlot(
                text = it.text,
                visual = tipVisualToContract(it.visual),
                batteryPercent = it.batteryPercent,
                inlineGraphics = it.inlineGraphics.map { graphic ->
                    ReaderTipInlineGraphic(graphic.at, tipVisualToContract(graphic.style))
                },
            )
        }

    /** 电量查询（与模块 updateTipInfo 同一机制：sticky BATTERY_CHANGED 查询注册）。 */
    private fun currentBatteryPercent(): Int {
        val intent = appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) level * 100 / scale else 100
    }

    override val headerDecorationExtentPx: Float
        get() = LegacyReaderPageDecorationFactory.headerExtentPx()

    override val footerDecorationExtentPx: Float
        get() = LegacyReaderPageDecorationFactory.footerExtentPx()

    override fun headerFooterTypefaces(): ReaderTipTypefaces {
        val config = ReadBookConfig.config
        val systemTypefaces = readSettingsRepository.currentSettings.systemTypefaces
        val header = resolveHeaderTipFont(config.headerFont, config.textFont, systemTypefaces)
        val footer = resolveFooterTipFont(
            footerFont = config.footerFont,
            applyHeaderStyle = config.applyHeaderStyle,
            headerResolved = header,
            textFont = config.textFont,
            systemTypefaces = systemTypefaces,
        )
        fun load(font: TipFont?): Typeface? = when (font) {
            is TipFont.File -> loadTipTypeface(font.path)
            is TipFont.Preset -> presetTypeface(font.index)
            null -> null
        }
        // 字号与完整模式装饰工厂同源换算（sp→px，含字体缩放）后整值跨桥，
        // 模块不再自行 sp × density；extent 也由同一像素值度量。
        val headerSizePx = config.headerFontSize.toFloat().spToPx()
        val footerSizePx = (if (config.applyHeaderStyle) {
            config.headerFontSize
        } else {
            config.footerFontSize
        }).toFloat().spToPx()
        return ReaderTipTypefaces(
            header = load(header),
            footer = load(footer),
            headerSizePx = headerSizePx,
            footerSizePx = footerSizePx,
        )
    }

    override fun styleCatalog(): ReaderStyleCatalog = HostStyleCatalog.create(
        // 槽位内容类型的文案与完整模式同出 R.array.read_tip，按 TIP_TYPE_PICKER_VALUES
        // 的下标配对（顺序契约见其 KDoc）
        tipContentLabels = TIP_TYPE_PICKER_VALUES.withIndex().associate { (index, type) ->
            type to appCtx.resources.getStringArray(R.array.read_tip).getOrElse(index) { "" }
        },
        // 占位符短名与完整模式录入弹窗的 chip 同出 R.string.placeholder_*
        tipPlaceholders = CustomTipPlaceholder.values().map {
            ReaderStyleParam.Text.Placeholder(it.token, appCtx.getString(it.labelRes))
        },
    )

    override suspend fun availableFonts(): List<ReaderFontOption> {
        val folder = readSettingsRepository.currentSettings.fontFolder
            .takeIf { it.isNotEmpty() }
            ?.toUri()
        return scanFontFiles(appCtx, folder).fontFiles
            .map { ReaderFontOption(name = it.name, path = it.uri.toString()) }
    }

    override suspend fun setFontFolder(uri: String) {
        readSettingsRepository.setFontFolder(uri)
    }

    /** 字体选择列表逐项预览：复用正文排版同款加载与进程级缓存。 */
    override suspend fun loadFontTypeface(path: String): Typeface? = loadTipTypeface(path)

    override fun formatTimeNow(): String =
        AppConst.timeFormat.format(Date()).toString()

    /**
     * 排版副作用作用域：applyStyle 内的异步全局设置写入（systemTypefaces、
     * 两端/底部对齐）与落盘防抖计时。
     */
    private val styleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 排版落盘防抖：applyStyle 提交，注销与进度同步时立即落盘。 */
    private val styleSaveDebouncer = StyleSaveDebouncer(
        scope = styleScope,
        save = { readStyleGateway.save() },
    )

    /**
     * 宿主双轨回调适配（每回调实例缓存一份，恒等比较安全）：
     * 业务轨 ReadBook.CallBack（4 方法）+ 渲染轨 ReaderRenderCallback
     * （含 LayoutProgressListener 的 onLayoutException）。
     */
    private class EngineCallBackAdapter(val callback: ReaderEngineCallback) :
        ReadBook.CallBack, ReadBook.ReaderRenderCallback {

        // ---- ReadBook.CallBack（业务轨）----

        override fun upMenuView() = callback.onRequestShowMenu()

        override fun loadChapterList(book: Book) {
            callback.onLoadChapterList(
                ReaderBookSnapshotImpl(BookHandleImpl(book))
            )
        }

        override fun notifyBookChanged() = callback.onNotifyBookChanged()

        override fun sureNewProgress(progress: io.legado.app.data.entities.BookProgress) {
            // 宿主 ReadBook.CallBack 通道的云端超前通知：与同步编排同路转发
            callback.onCloudProgressNewer(
                ReaderCloudProgress(progress.durChapterIndex, progress.durChapterPos)
            )
        }

        // ---- ReaderRenderCallback（渲染轨）----

        override fun upContent(
            relativePosition: Int,
            resetPageOffset: Boolean,
            success: (() -> Unit)?,
        ) {
            // 跨章翻页只平移输入窗口不触发回调：每次渲染前先对账，
            // 新章输入已在窗口时立即补分页（键未变时为空操作）
            chapterPager.syncWithWindow()
            callback.onContentUpdated(relativePosition, resetPageOffset, success)
        }

        override suspend fun upContentAwait(
            relativePosition: Int,
            resetPageOffset: Boolean,
            success: (() -> Unit)?,
        ) {
            chapterPager.syncWithWindow()
            callback.onContentUpdated(relativePosition, resetPageOffset, success)
        }

        override fun pageChanged() {
            chapterPager.syncWithWindow()
            callback.onPageChanged()
        }

        override fun contentLoadFinish() {
            chapterPager.syncWithWindow()
            callback.onContentLoadFinish()
        }

        override fun upPageAnim(upRecorder: Boolean) {}

        override fun cancelSelect() {}

        // ---- 章节输入就绪（分页协调器的排版时机） ----

        override fun readerChapterInputChanged() {
            chapterPager.onChapterInputChanged()
        }
    }
}

/** 宿主槽位视觉 → 模块契约视觉：两端的视觉枚举同构，逐项直通。 */
internal fun tipVisualToContract(
    visual: HostReaderTipVisual,
): ContractReaderTipVisual = when (visual) {
    HostReaderTipVisual.TEXT -> ContractReaderTipVisual.TEXT
    HostReaderTipVisual.BATTERY_OUTER -> ContractReaderTipVisual.BATTERY_OUTER
    HostReaderTipVisual.BATTERY_INNER -> ContractReaderTipVisual.BATTERY_INNER
    HostReaderTipVisual.BATTERY_ICON -> ContractReaderTipVisual.BATTERY_ICON
    HostReaderTipVisual.ARROW -> ContractReaderTipVisual.ARROW
}
