package io.legado.app.eink.feature.toc

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.eink.contract.BookmarkUiModel
import io.legado.app.eink.contract.ChapterUiModel
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.contract.JumpResolution
import io.legado.app.eink.contract.MarkingUiModel
import io.legado.app.eink.contract.StartCacheResult
import io.legado.app.eink.contract.TocBookUiModel
import io.legado.app.eink.contract.TocFetchResult
import io.legado.app.eink.session.ReaderSessionCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 目录 UiState。
 */
data class TocUiState(
    val book: TocBookUiModel? = null,
    /** 章节列表（首帧 loadChapters/预热快照；后续由 observeChapters 流跟进更新）。 */
    val chapters: List<ChapterUiModel> = emptyList(),
    val isLoading: Boolean = true,
    val isReversed: Boolean = false,
    val searchKey: String = "",
    val error: String? = null,
    /** 已缓存章节的文件名集合（未缓存章节显示图标，参考 View 版） */
    val cachedFileNames: Set<String> = emptySet(),
    val isLocalBook: Boolean = false,
    /** 当前 Tab（标题下三段切换：目录 / 书签 / 笔记）。 */
    val selectedTab: TocTab = TocTab.Chapters,
    /** 书签 Tab 列表（marksEngine 可用时由 observeBookmarks 维护）。 */
    val bookmarks: List<BookmarkUiModel> = emptyList(),
    /** 笔记 Tab 列表（划线 + 想法；marksEngine 可用时由 observeMarkings 维护）。 */
    val markings: List<MarkingUiModel> = emptyList(),
    /** 书签 Tab 可用（marksEngine 注册且声明书签能力）。 */
    val bookmarksAvailable: Boolean = false,
    /** 笔记 Tab 可用（marksEngine 注册且声明笔记能力）。 */
    val markingsAvailable: Boolean = false,
    /** 笔记导出进行中（导出入口置灰）。 */
    val exporting: Boolean = false,
    /** 跳转确认弹层（null = 无）。 */
    val pendingJump: PendingJumpConfirm? = null,
) {

    /** 当前阅读章节索引 */
    val currentChapterIndex: Int
        get() = book?.currentChapterIndex ?: 0

    /** 过滤后的章节（搜索时按标题过滤） */
    val displayChapters: List<ChapterUiModel>
        get() = if (searchKey.isBlank()) chapters else {
            chapters.filter { it.title.contains(searchKey, ignoreCase = true) }
        }

    val isEmpty: Boolean
        get() = !isLoading && displayChapters.isEmpty()

    /** 笔记 Tab 可导出：有笔记且不在导出中（导出入口置灰依据）。 */
    val canExport: Boolean
        get() = markings.isNotEmpty() && !exporting

    /**
     * 目录 Tab「缓存」入口可用（置灰依据）：非本地书且章节表就绪。
     * 本地书与阅读页缓存入口同口径置灰；加载中/空目录（书籍未解析、
     * 目录未拉到）同样置灰，避免对不存在的章节表发起缓存。
     */
    val canCache: Boolean
        get() = !isLoading && !isLocalBook && displayChapters.isNotEmpty()
}

/**
 * 「仍跳转」确认弹层瞬态（目录页/笔记页共用）：[JumpResolution.NeedConfirm]
 * 的 UiState 投影，对齐宿主 PendingBookmarkTarget 语义。模块内部类型，
 * 宿主不构造。
 */
data class PendingJumpConfirm(
    /** 展示给用户的确认文案（宿主拼装，含章节名等上下文）。 */
    val message: String,
    /** 确认后的跳转坐标（null = 确认后仅关闭弹层不跳转）。 */
    val fallback: JumpResolution.Located?,
)

/**
 * 标题下三段切换（marksEngine 缺失时只剩目录，Tab 行整体不渲染）。
 * 书签 / 笔记按章节聚合展示（见 [TocMarkRow]）。
 */
enum class TocTab { Chapters, Bookmarks, Notes }

/**
 * 目录 ViewModel。
 *
 * 数据加载经 TocEngine 端口（宿主 DAO/联网拉取管线），VM 保留加载
 * 状态机与错误文案。
 */
class TocViewModel(application: Application) : AndroidViewModel(application) {

    private val engine get() = EInkEngineRegistry.tocEngine

    private val marksEngine get() = EInkEngineRegistry.marksEngine

    private val _uiState = MutableStateFlow(TocUiState())
    val uiState: StateFlow<TocUiState> = _uiState.asStateFlow()

    private val _jumpTarget = MutableSharedFlow<JumpResolution.Located>(extraBufferCapacity = 16)
    /** 已解析成功的跳转目标（Route 层执行引擎跳转 + 导航）。 */
    val jumpTarget: SharedFlow<JumpResolution.Located> = _jumpTarget.asSharedFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** 用户可见提示（Failed 文案等，Route 层 toast）。 */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var loadedBookUrl: String? = null

    fun loadBook(bookUrl: String) {
        if (loadedBookUrl == bookUrl) {
            // 同书重进（阅读返回后再进目录）：刷新缓存标记集合
            refreshCacheFiles()
            return
        }
        loadedBookUrl = bookUrl
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            // 书架记录优先；未加书架的搜索书由宿主转 notShelf 隐藏行入库
            //（不显示于书架，与 View 版"未加书架直接阅读"行为一致），
            // 使进度与目录缓存可写
            val book = engine.resolveBook(bookUrl)
            if (book == null) {
                _uiState.update { it.copy(isLoading = false, error = "书籍不存在") }
                return@launch
            }
            // 章节表跟流（契约 observeChapters）：进书自动追更（refreshToc）
            // 拉到新章节入库、换源重拉等章节表变化自动推进目录页，不再依赖
            // 用户重进。首帧仍由 warm 快照/loadChapters 即时给出；空列表不
            // 覆盖（降级宿主默认单发流首值空、fetch 在途窗口——不清已有目录，
            // 也不把预热未就绪误渲染成空态）
            viewModelScope.launch {
                engine.observeChapters(book.bookUrl).collect { list ->
                    if (list.isNotEmpty()) {
                        _uiState.update { it.copy(chapters = list) }
                    }
                }
            }
            // 章节缓存落盘跟进（契约 chapterCacheSaved）：持续缓存（CacheBook
            // 每章成功一发）期间目录页开着也能刷新缓存标记——同书过滤 +
            // 防抖重枚举（连发时只在实际间隔超过窗口后拉一次，对齐宿主目录
            // _cachedChapterIndices 的跟进语义）
            viewModelScope.launch {
                engine.chapterCacheSaved
                    .filter { it == book.bookUrl }
                    .collectLatest {
                        delay(CHAPTER_CACHE_REFRESH_DEBOUNCE_MS)
                        refreshCacheFiles()
                    }
            }
            // 阅读会话预热命中（进阅读页首章出页后已预热）：直读快照——目录/书签/
            // 笔记首帧即完整，不再等 Room 流往返与章节查询；随后跟会话流跟进更新。
            // 未命中（从详情页直接进目录、换源后旧会话已停、降级宿主）走原有自加载。
            val warm = ReaderSessionCache.snapshot()?.takeIf { it.bookUrl == bookUrl }
            if (warm != null) {
                _uiState.update {
                    it.copy(
                        bookmarksAvailable = warm.bookmarksAvailable,
                        markingsAvailable = warm.markingsAvailable,
                        bookmarks = warm.bookmarks,
                        markings = warm.markings,
                    )
                }
                observeSession(bookUrl)
            } else {
                // 书解析成功：登记 marks 能力并按能力订阅书签/笔记流（独立 launch，不阻塞目录加载）
                _uiState.update {
                    it.copy(
                        bookmarksAvailable = marksEngine?.supportsBookmarks == true,
                        markingsAvailable = marksEngine?.supportsMarkings == true,
                    )
                }
                marksEngine?.let { marks ->
                    if (marks.supportsBookmarks) {
                        viewModelScope.launch {
                            marks.observeBookmarks(book.bookUrl).collect { list ->
                                _uiState.update { it.copy(bookmarks = list) }
                            }
                        }
                    }
                    if (marks.supportsMarkings) {
                        viewModelScope.launch {
                            marks.observeMarkings(book.bookUrl).collect { list ->
                                _uiState.update { it.copy(markings = list) }
                            }
                        }
                    }
                }
            }
            // 章节：预热命中直接用快照（未就绪为 null → 按原路径查库）
            var chapters = warm?.chapters ?: engine.loadChapters(bookUrl)
            if (chapters.isEmpty() && !book.isLocal) {
                // 目录缺失（未阅读过的新书）：从书源拉取入库
                when (val result = engine.fetchChaptersFromSource(bookUrl)) {
                    is TocFetchResult.NoSource -> {
                        _uiState.update { it.copy(isLoading = false, error = "没有书源") }
                        return@launch
                    }

                    is TocFetchResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                error = "目录加载失败：${result.cause.localizedMessage}"
                            )
                        }
                        return@launch
                    }

                    is TocFetchResult.Success -> chapters = result.chapters
                }
            }
            _uiState.update {
                it.copy(
                    book = book,
                    chapters = chapters,
                    isLoading = false
                )
            }
            refreshCacheFiles()
        }
    }

    /**
     * 跟进会话缓存：阅读会话的订阅持续推送（书签/笔记增删、目录就绪），
     * 这里只应用**同一本书**的快照；会话结束（退出阅读/换书）后流变 null，
     * 保留既有状态不再更新。
     */
    private fun observeSession(bookUrl: String) {
        viewModelScope.launch {
            ReaderSessionCache.session.collect { snapshot ->
                if (snapshot == null || snapshot.bookUrl != bookUrl) return@collect
                _uiState.update {
                    it.copy(
                        bookmarksAvailable = snapshot.bookmarksAvailable,
                        markingsAvailable = snapshot.markingsAvailable,
                        bookmarks = snapshot.bookmarks,
                        markings = snapshot.markings,
                        chapters = snapshot.chapters ?: it.chapters,
                    )
                }
            }
        }
    }

    /** 收集已缓存章节文件名集合（本地书为空集合，经 isLocalBook 视为全部已缓存）。 */
    private fun refreshCacheFiles() {
        val book = _uiState.value.book ?: return
        val bookUrl = book.bookUrl
        viewModelScope.launch(Dispatchers.IO) {
            val cached = engine.cachedChapterFileNames(bookUrl)
            _uiState.update {
                it.copy(cachedFileNames = cached, isLocalBook = book.isLocal)
            }
        }
    }

    /** 倒序/正序切换 */
    fun toggleReverse() {
        _uiState.update { it.copy(isReversed = !it.isReversed) }
    }

    /** 章节标题过滤 */
    fun search(key: String) {
        _uiState.update { it.copy(searchKey = key) }
    }

    /**
     * 缓存章节（当前阅读章起向后，效果与阅读页缓存面板一致）。
     *
     * 起点 = 当前阅读章节（[TocUiState.currentChapterIndex]，「在读」标记
     * 章）——不经阅读会话定位（目录页可能从书籍详情进入，无活动会话），
     * 由 [TocEngine.startCache] 按 bookUrl 独立解析。Started 提示「开始
     * 缓存章节」后，缓存标记经 chapterCacheSaved 流实时跟进；
     * NothingToCache 静默（书不存在/起点越界，入口已按章节表就绪置灰，
     * 本分支为兜底）；LocalBook 提示本地书无需缓存（入口已置灰，兜底）。
     *
     * @param count 向后缓存的章节数；[CACHE_ALL] 表示缓存全本
     */
    fun cacheChapters(count: Int) {
        val book = _uiState.value.book ?: return
        viewModelScope.launch {
            when (
                engine.startCache(
                    book.bookUrl,
                    fromChapterIndex = book.currentChapterIndex,
                    count = count,
                    cacheAll = count == CACHE_ALL,
                )
            ) {
                StartCacheResult.NothingToCache -> Unit
                // 文案与阅读页共用语义（阅读页经 res：eink_reader_cache_started /
                // eink_reader_local_no_cache）；本 VM 消息流为字面量形态
                // （既有先例），两侧修改须同步
                StartCacheResult.LocalBook -> _messages.tryEmit("本地书籍无需缓存")
                StartCacheResult.Started -> _messages.tryEmit("开始缓存章节")
            }
        }
    }

    /**
     * 章节点按：经 [jumpTarget] 与书签/笔记同一条链路分发，Route 层统一
     * 执行「先落库 →（有活动会话）直跳 → 导航」。
     *
     * 原实现落库后回调导航，落库与阅读页重挂载重读进度之间无序：迟到的
     * 暂停同步回写（旧实体整行落库）或重挂载重读旧进度，都会把跳章覆盖
     * 回原章节，表现为「点目录跳不过去」。
     *
     * 校验失败给用户可见提示（原静默返回无任何反馈）。
     */
    fun onChapterClick(index: Int) {
        val state = _uiState.value
        if (state.book == null) {
            _messages.tryEmit("目录尚未加载完成")
            return
        }
        if (state.chapters.getOrNull(index) == null) {
            _messages.tryEmit("章节不可用")
            return
        }
        // 乐观跟进当前章高亮（与书签点按后的即时反馈一致）
        _uiState.update { it.copy(book = it.book?.copy(currentChapterIndex = index)) }
        // pos = 0：章节跳转重置到章首（原 openChapter 落库语义）
        _jumpTarget.tryEmit(JumpResolution.Located(chapterIndex = index, chapterPos = 0))
    }

    /** 底部操作栏 Tab 切换。 */
    fun selectTab(tab: TocTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    /** 书签点击：解析跳转三分支分派（直接跳/弹确认/提示失败）。 */
    fun onBookmarkClick(id: Long) {
        val marks = marksEngine ?: return
        viewModelScope.launch {
            when (val r = marks.resolveBookmarkJump(id)) {
                is JumpResolution.Located -> _jumpTarget.tryEmit(r)
                is JumpResolution.NeedConfirm -> _uiState.update {
                    it.copy(pendingJump = PendingJumpConfirm(r.message, r.fallback))
                }
                is JumpResolution.Failed -> _messages.tryEmit(r.message)
            }
        }
    }

    /** 笔记点击：解析跳转（校验不 Match 时先本地重定位）三分支分派。 */
    fun onMarkingClick(id: String) {
        val marks = marksEngine ?: return
        viewModelScope.launch {
            when (val r = marks.resolveMarkingJump(id)) {
                is JumpResolution.Located -> _jumpTarget.tryEmit(r)
                is JumpResolution.NeedConfirm -> _uiState.update {
                    it.copy(pendingJump = PendingJumpConfirm(r.message, r.fallback))
                }
                is JumpResolution.Failed -> _messages.tryEmit(r.message)
            }
        }
    }

    /**
     * 书签快速删除（卡片时间行「删除」钮）：成功静默——行经书签流自动
     * 回删即是反馈，分页收敛由 Route 的 realignToPageStart 跟进；
     * 失败才提示。
     */
    fun onDeleteBookmark(id: Long) {
        val marks = marksEngine ?: return
        viewModelScope.launch {
            if (!marks.deleteBookmark(id)) _messages.tryEmit("删除失败")
        }
    }

    /**
     * 划线/想法快速删除（同书签路径；有会话时宿主触发当前章重排，
     * 阅读页装饰随新快照消失）。
     */
    fun onDeleteMarking(id: String) {
        val marks = marksEngine ?: return
        viewModelScope.launch {
            if (!marks.deleteMarking(id)) _messages.tryEmit("删除失败")
        }
    }

    /** 笔记 Tab 导出 Markdown 到 SAF uri（结果经 messages 反馈）。 */
    fun exportMarkdown(bookUrl: String, uri: String) {
        val marks = marksEngine ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(exporting = true) }
            val ok = marks.exportMarkingsMarkdown(bookUrl, uri)
            _uiState.update { it.copy(exporting = false) }
            _messages.tryEmit(if (ok) "已导出" else "导出失败")
        }
    }

    /** 「仍跳转」确认：清除弹层并按 fallback 坐标发出跳转。 */
    fun confirmPendingJump() {
        val pending = _uiState.value.pendingJump ?: return
        _uiState.update { it.copy(pendingJump = null) }
        pending.fallback?.let { _jumpTarget.tryEmit(it) }
    }

    /** 取消跳转确认弹层。 */
    fun dismissPendingJump() {
        _uiState.update { it.copy(pendingJump = null) }
    }
}

/** 缓存标记跟进的防抖窗口（毫秒）：持续缓存连发事件合并为一次重枚举。 */
internal const val CHAPTER_CACHE_REFRESH_DEBOUNCE_MS = 500L

/**
 * 「缓存全本」哨兵值（与阅读页 ReaderViewModel.CACHE_ALL 同位）：经
 * [TocViewModel.cacheChapters] 转为 cacheAll 标记跨桥，数值本身不出模块。
 */
internal const val CACHE_ALL = -1
