package io.legado.app.eink.feature.reader

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.legado.app.eink.R
import io.legado.app.eink.arch.UserMessage
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.contract.FallbackReaderStyleCatalog
import io.legado.app.eink.contract.MarkingNoteUpdate
import io.legado.app.eink.contract.PageBookmarkToggle
import io.legado.app.eink.contract.PageTurnRippleMode
import io.legado.app.eink.contract.ReaderBookSnapshot
import io.legado.app.eink.contract.ReaderCloudProgress
import io.legado.app.eink.contract.ReaderEngine
import io.legado.app.eink.contract.ReaderEngine.ReaderInPageNoteResult
import io.legado.app.eink.contract.ReaderSourceInfo
import io.legado.app.eink.contract.ReaderEngineCallback
import io.legado.app.eink.contract.ReaderFontArea
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderMarkingDetail
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPrepareResult
import io.legado.app.eink.contract.ReaderSelectionCommit
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import io.legado.app.eink.contract.ReaderSyncTrigger
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.contract.ReaderTipSlot
import io.legado.app.eink.contract.ReaderTipSlots
import io.legado.app.eink.contract.ReaderTipVisual
import io.legado.app.eink.contract.SessionShelfOpResult
import io.legado.app.eink.contract.StartCacheResult
import io.legado.app.eink.feature.reader.selection.ReaderSelectionUi
import io.legado.app.eink.feature.reader.selection.toPageBookmarkContent
import io.legado.app.eink.session.ReaderSessionCache
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull


/**
 * 阅读器 UiState。
 *
 * 状态是离散的（规范 §49: page = 100，而不是 pageAnimationProgress = 0.73）。
 * [page] 为引擎排版产物的模块快照（宿主映射 TextPage 而来），
 * 由模块画布 ReaderPageSnapshotCanvas 绘制；
 * [pageVersion] 变化驱动重绘。
 */
data class ReaderUiState(
    val bookName: String = "",
    // 当前书信息（换源后与路由参数不同，以引擎持有的书为准）
    val bookAuthor: String = "",
    val bookUrl: String = "",
    val chapterTitle: String = "",
    val page: ReaderPageSnapshot? = null,
    val pageVersion: Int = 0,
    val pageIndex: Int = 0,
    val pageCount: Int = 0,
    val chapterIndex: Int = 0,
    val chapterSize: Int = 0,
    val readProgress: String = "",
    val isLoading: Boolean = true,
    val error: String? = null,
    val controlsVisible: Boolean = false,
    val autoPlay: Boolean = false,
    val autoPlayIntervalSec: Int = DEFAULT_AUTO_INTERVAL_SEC,
    /** 自动翻页页脚进度条进度（0f..1f），1s 刷新一次。 */
    val autoPlayProgress: Float = 0f,
    val isLocalBook: Boolean = false,
    val inBookshelf: Boolean = false,
    /** 会话书源能力信息（书源信息行/登录购买入口门控；本地书/无源 null）。 */
    val sourceInfo: ReaderSourceInfo? = null,
    /** 书源信息行开关（「其它设置」，E-InK 自有偏好与宿主共享存储）。 */
    val sourceInfoBarEnabled: Boolean = false,
    /** 阅读区竖直下拉添加书签开关（转发完整模式同键阅读设置，默认关；关闭时下拉手势只吞并不动作）。 */
    val pullDownBookmark: Boolean = false,
    /**
     * 水波纹翻页档位（E-InK 自有偏好，默认关）：开启档位下前进/后退
     * 翻页分别以不同方向的硬件波纹刷新。能力门控——宿主未注册
     * PageTurnEffectEngine 或声明不支持时，档位行不渲染、本字段恒为
     * 存储值且翻页不触发效果。
     */
    val pageTurnRippleMode: PageTurnRippleMode = PageTurnRippleMode.OFF,
    /** 隐藏状态栏（转发完整模式同键阅读设置；开启后页眉接管 时间/电量）。 */
    val hideStatusBar: Boolean = false,
    /** 段评气泡参与排版（转发完整模式同键阅读设置；切换触发重排）。 */
    val showReviewBubbles: Boolean = true,
    /** 简繁转换档位（转发完整模式同键阅读设置；0 关闭/1 繁转简/2 简转繁，切换触发重排）。 */
    val chineseConverterType: Int = 0,
    /** 阅读页点击分区（九宫格；点按分发的唯一依据，蒙层退出时更新）。 */
    val tapZones: ReaderTapZoneGrid = ReaderTapZoneGrid(),
    val style: ReaderTextStyle = ReaderTextStyle(),
    /** 标题字号模式：true=随正文一致（titleSize==textSize 由 VM 保持），
     *  false=自定义；会话内显式切换，装载时按相等关系推导。 */
    val titleSizeFollowBody: Boolean = true,
    // 水平滑动翻页触发距离（px，0 = 系统 touch slop）
    val pageTouchSlop: Int = 0,
    // 页眉/页脚信息（内容遵从完整模式槽位配置 tipSlots；旧宿主回落硬装配）
    val headerVisible: Boolean = false,
    val footerVisible: Boolean = true,
    val headerTime: String = "",
    val batteryPercent: Int = 100,
    /** 页眉/页脚槽位（引擎按完整模式槽位配置解析，含视觉类型与电量）；
     *  null = 旧宿主，渲染回落自有硬装配（时间左/电量右、章节标题左/页数进度右）。 */
    val tipSlots: ReaderTipSlots? = null,
    /** 云端进度恢复确认（非 null = 显示确认框；宿主 ConfirmRestoreProgress 同义）。 */
    val cloudProgressPrompt: ReaderCloudProgress? = null,
    /** 页内注释弹框（0.8.5；非 null = 显示）。null = 无弹框。 */
    val inPageNote: ReaderInPageNoteUiState? = null,
) {
    /** 页码显示文本，如 "3/15" */
    val pageIndicator: String
        get() = if (pageCount > 0) "${pageIndex + 1}/$pageCount" else ""

    /**
     * 正文区是否存在可渲染页。false = 刷新/装载窗口（引擎内存章与分页
     * 快照已清）：点按/滑动/自动翻页的翻页动作整体静默——此刻引擎空分页
     * 下翻章会弃当前重载目标章，边界提示也会误导（对齐宿主：加载消息页
     * 吞掉导航手势）。
     */
    val pageTurnAvailable: Boolean
        get() = page != null

    /** 页数及进度（View 版 pageAndTotal 格式），如 "3/15  12.3%" */
    val pageAndTotal: String
        get() = buildString {
            if (pageIndicator.isNotEmpty()) append(pageIndicator)
            if (readProgress.isNotEmpty()) {
                if (isNotEmpty()) append("  ")
                append(readProgress)
            }
        }

    /** 页眉槽位：引擎解析可用时遵从完整模式配置，否则回落硬装配。 */
    val headerLeftSlot: ReaderTipSlot?
        get() = slotOrFallback(tipSlots?.headerLeft, ReaderTipSlot(headerTime))
    val headerMiddleSlot: ReaderTipSlot?
        get() = slotOrFallback(tipSlots?.headerMiddle, null)
    val headerRightSlot: ReaderTipSlot?
        get() = slotOrFallback(
            tipSlots?.headerRight,
            ReaderTipSlot(
                text = "",
                visual = ReaderTipVisual.BATTERY_OUTER,
                batteryPercent = batteryPercent,
            ),
        )

    /** 页脚槽位：同上；中槽无回落来源恒空。 */
    val footerLeftSlot: ReaderTipSlot?
        get() = slotOrFallback(tipSlots?.footerLeft, ReaderTipSlot(chapterTitle))
    val footerMiddleSlot: ReaderTipSlot?
        get() = slotOrFallback(tipSlots?.footerMiddle, null)
    val footerRightSlot: ReaderTipSlot?
        get() = slotOrFallback(tipSlots?.footerRight, ReaderTipSlot(pageAndTotal))

    val headerLeftText: String get() = headerLeftSlot?.text.orEmpty()
    val headerMiddleText: String get() = headerMiddleSlot?.text.orEmpty()
    val headerRightText: String
        get() = if (tipSlots == null) "${batteryPercent}%" else headerRightSlot?.text.orEmpty()
    val footerLeftText: String get() = footerLeftSlot?.text.orEmpty()
    val footerMiddleText: String get() = footerMiddleSlot?.text.orEmpty()
    val footerRightText: String get() = footerRightSlot?.text.orEmpty()

    private fun slotOrFallback(slot: ReaderTipSlot?, fallback: ReaderTipSlot?): ReaderTipSlot? =
        if (tipSlots == null) fallback else slot
}

/**
 * 页内注释浮层状态：[loading] = 已请求宿主、正文未到；[result] 为宿主返回
 * 的结果，只有 [ReaderInPageNoteResult.Shown] 会停留在此（JumpOnly 与
 * NotFound 都由 VM 清态不跳转，二者都不进本状态）。
 */
data class ReaderInPageNoteUiState(
    val loading: Boolean,
    val result: ReaderInPageNoteResult? = null,
)

/** 最近文件字体历史编码：换行符分隔 path 列表（列表形态留扩展余地），空串 = 无历史。 */
internal fun decodeRecentFontPaths(encoding: String): List<String> =
    encoding.split('\n').filter { it.isNotEmpty() }

internal fun encodeRecentFontPaths(paths: List<String>): String = paths.joinToString("\n")

/**
 * 字体选择列表排序：按字体名（去扩展名，与列表显示口径一致）升序，
 * 中文按简体拼音（[Collator]），显示名相同再比原文件名。宿主枚举顺序
 * 不保证（SAF content 按显示名、纯文件路径按原始序），排序口径收口在
 * 模块侧。
 */
internal fun sortFontOptions(options: List<ReaderFontOption>): List<ReaderFontOption> {
    val collator = Collator.getInstance(Locale.SIMPLIFIED_CHINESE)
    return options.sortedWith { a, b ->
        collator.compare(a.name.substringBeforeLast('.'), b.name.substringBeforeLast('.'))
            .takeIf { it != 0 } ?: a.name.compareTo(b.name)
    }
}

/**
 * 阅读器 ViewModel。
 *
 * 桥接引擎全局状态机（经 [io.legado.app.eink.contract.ReaderEngine] 端口）
 * 到 Compose StateFlow：
 * - 复用 View 版渲染引擎（宿主 ChapterProvider 排版产物经映射器转为
 *   ReaderPageSnapshot 快照进入状态，绘制由模块画布完成）；
 * - 排版参数以 ReaderTextStyle 快照经端口写回（可空扩展字段为 null 时
 *   跳过；与 View 版共用一套阅读配置）；
 * - 通过实现 [ReaderEngineCallback] 接收引擎状态推送。
 */
class ReaderViewModel(application: Application) : AndroidViewModel(application),
    ReaderEngineCallback {

    private val engine get() = EInkEngineRegistry.readerEngine

    /** 排版参数目录（宿主协商；旧宿主回落内置基线）。 */
    val styleCatalog: ReaderStyleCatalog by lazy {
        engine.styleCatalog() ?: FallbackReaderStyleCatalog.create()
    }

    /**
     * 划线/想法能力：未注册 marksEngine 或宿主声明不支持笔记（阅读内保存 +
     * 目录页笔记 Tab 两表面一起降级）的合法降级态——长按选择整体不启用
     * （无选词/无触觉/无操作条标记动作），不做假死路径。
     */
    val selectionEnabled: Boolean
        get() = EInkEngineRegistry.marksEngine?.supportsMarkings == true

    /**
     * 书签能力（按特性不分表面）：下拉书签手势、顶栏书签钮、页角标
     * （bookmarkBadge 由页快照供给、模块无条件绘制，声明 false 时宿主
     * 不应下发）、「下拉添加书签」开关与目录页书签 Tab 的显隐依据——
     * 未注册 marksEngine 或 supportsBookmarks = false 时隐藏。
     */
    val pageBookmarkEnabled: Boolean
        get() = EInkEngineRegistry.marksEngine?.supportsBookmarks == true

    private val _uiState = MutableStateFlow(
        run {
            val style = engine.currentStyle()
            ReaderUiState(
                pullDownBookmark = EInkEngineRegistry.globalSettings.pullDownBookmark,
                pageTurnRippleMode = EInkEngineRegistry.globalSettings.pageTurnRippleMode,
                hideStatusBar = EInkEngineRegistry.globalSettings.hideStatusBar,
                showReviewBubbles = EInkEngineRegistry.globalSettings.showReviewBubbles,
                chineseConverterType = EInkEngineRegistry.globalSettings.chineseConverterType,
                tapZones = ReaderTapZoneGrid.decodeOrDefault(
                    EInkEngineRegistry.globalSettings.readerTapZonesEncoding
                ),
                // 与完整模式共用宿主 autoReadSpeed 配置（默认 10）
                autoPlayIntervalSec = engine.autoReadIntervalSec
                    .coerceIn(MIN_AUTO_INTERVAL_SEC, MAX_AUTO_INTERVAL_SEC),
                style = style,
                // 装载推导：标题字号与正文相等即「随正文一致」初始态
                titleSizeFollowBody = style.titleSize == style.textSize,
                pageTouchSlop = engine.pageTouchSlop,
            )
        }
    )
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    // 无缓冲流上同步 tryEmit 遇挂起订阅者会静默丢弃；低频提示留 4 格缓冲即可
    private val _messages = MutableSharedFlow<UserMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<UserMessage> = _messages.asSharedFlow()

    /** 边界提示节流锚点（[notifyPageBoundary]） */
    private var lastBoundaryMessageAt = 0L

    /** 引擎当前会话已加载的书籍（换源后与路由参数不同，用于识别并采用新书） */
    private var loadedBookUrl: String? = null
    private var attachJob: Job? = null
    private var autoPlayJob: Job? = null

    /** 阅读区尺寸就绪信号（首帧 onSizeChanged 完成） */
    private val viewSizeReady = CompletableDeferred<Unit>()
    private var lastViewWidth = 0
    private var lastViewHeight = 0

    /** 最近一次上报的排版内容边距（与尺寸一起去重）。 */
    private var lastContentPadding = ReaderEngine.ReaderContentPadding()
    private var relayoutJob: Job? = null

    /** 云端同步触发门槛（进书武装 + 初始装载窗口，宿主 justInitData 同位）。 */
    private val syncGate = ReaderSyncGate()
    private var progressBackupJob: Job? = null
    private var networkWatcher: ConnectivityManager.NetworkCallback? = null

    /** VALIDATED 边沿状态机（onCapabilitiesChanged 收敛为单次边沿）。 */
    private val networkValidationEdge = NetworkValidationEdge()

    /**
     * 网络自愈防抖：目标键（bookUrl to chapterIndex，Reattach 用 -1）。
     * 事件路径（ConnectivityThread）与补试路径（Main）双线程读写，
     * @Volatile 保证可见性；窗口判定容忍有界竞态——偶发双发放的动作
     * 由 attachJob 入口守卫与动作幂等吸收。
     */
    @Volatile
    private var lastRecoveryKey: Pair<String, Int>? = null

    @Volatile
    private var lastRecoveryAt = 0L

    /** 防抖窗口到期补试任务（最早一次在途即可，后续拒绝不再叠加）。 */
    private var deferredRecoveryJob: Job? = null

    // ==================== 生命周期与加载 ====================

    /**
     * 绑定阅读会话。全屏首次进入、以及从目录/换源界面返回时都会调用，
     * 需保证幂等：同一书籍仅刷新状态，不重复重建引擎会话。
     *
     * [isManualRetry] 为 true（错误页「重试」按钮路径）时强制重拉目录：
     * 「章节不存在」多因保存的进度章序超出当前目录（书源删章/换源目录
     * 变短/目录规则变化），常规装载对它是死路（目录判定已通过，不会
     * 重拉），只有重拉目录经宿主钳制越界进度才能自愈。
     */
    fun attach(bookUrl: String, isManualRetry: Boolean = false) {
        if (attachJob?.isActive == true) return
        // 兜底：本方法在首次进入与从目录/换源界面返回时都会调用（见 KDoc），
        // 正常路径上操作条已在"离开阅读页"的出口收起（ReaderRoute 的
        // onOpenToc/onChangeSource/onOpenDetail），这里再收一次保证任何返回
        // 路径（重试、异常路径）都落到干净阅读状态。首次进入本就是收起态；
        // 自动翻页若开着，hideControls 会照常重新起算倒计时。
        hideControls()
        // 重挂载（返回自目录/换源）补恢复位：宿主路由重组 initData 回调里
        // resumeReader 同形——应用 Web 暂存进度 + 重挂网络监听（组合卸载时
        // 已随补发 pause 注销）。首次进入与 observer 初始恢复位重复触发，
        // 两边均幂等
        engine.syncCloudProgress(ReaderSyncTrigger.ReaderResumed)
        registerNetworkWatcher()
        // 新会话首次装载：武装进书同步并进入初始装载窗口（网络恢复同步在
        // 窗口内静默，避免与进书同步竞态——宿主 justInitData 同位）。重挂载
        // （目录/换源返回）不重新武装：宿主 InitData 仅每 VM 一次
        if (loadedBookUrl == null) syncGate.onFreshEntryStarted()
        attachJob = viewModelScope.launch(Dispatchers.IO) {
            engine.register(this@ReaderViewModel)

            // 首次排版前必须拿到阅读区真实尺寸：引擎宽高为 0 时
            // visibleWidth 为负数，排版会直接抛异常，导致 upContent
            // 永远不会回调（界面停留在加载中）。引擎为进程级单例、视口
            // 跨会话保留：已就绪时无需再等首帧，装载与页面组合并行
            if (!engine.isViewportReady) {
                withTimeoutOrNull(VIEW_SIZE_TIMEOUT_MS) { viewSizeReady.await() }
            }

            // 换源完成后引擎持有新书（bookUrl 与路由参数不同）：旧记录连同
            // 章节已被删除，按路由参数解析要么为 null、要么从 searchBook
            // 缓存复活死源旧书——会话书是它的换源继任（同名同作者、已换
            // URL）时优先。不能以 loadedBookUrl 判断：onNotifyBookChanged
            // 在换源时已把它同步成新值，旧守卫会在重挂时误判"无变化"而
            // 回落失效参数，表现为内容上叠加"加载失败/书籍不存在"。
            // 未加书架的搜索书（详情页直接阅读）由端口转 notShelf 入库，
            // 与 View 版"未加书架直接阅读"行为一致
            val resolved = engine.resolveBook(bookUrl)
            val session = engine.sessionBook
            val book = when {
                session != null && resolved != null &&
                        session.bookUrl != resolved.bookUrl &&
                        session.name == resolved.name &&
                        session.author == resolved.author -> session

                resolved != null -> resolved
                else -> session
            }
            if (book == null) {
                _uiState.update {
                    it.copy(isLoading = false, error = "书籍不存在")
                }
                return@launch
            }

            if (engine.sessionBookUrl == book.bookUrl) {
                engine.loadBook(book.handle)
                // 已有排版页面（含流式排版中）直接刷新展示
                if (engine.hasLaidOutPages) {
                    loadedBookUrl = book.bookUrl
                    syncBookState(book)
                    upContent()
                    // 热缓存路径不经 loadContent：进书同步在此消费（一次性）
                    if (syncGate.consumeEntrySync()) {
                        engine.syncCloudProgress(ReaderSyncTrigger.BookEntered)
                    }
                    engine.refreshToc()
                    return@launch
                }
                // 章节跳转（目录选章等）：清空旧页面显示加载中，
                // 内容未缓存时由下载完成的 upContent 回调刷新。
                // 进加载态必须同步清错误态：加载提示与错误浮层同屏居中，
                // error 残留会让「加载数据中…」叠在错误文案上（重试路径
                // 自错误页发起，旧错误必在场）
                _uiState.update { it.copy(isLoading = true, page = null, error = null) }
            } else {
                engine.reloadBook(book.handle)
                _uiState.update { it.copy(isLoading = true, page = null, error = null) }
            }
            loadedBookUrl = book.bookUrl
            syncBookState(book)

            // 前置数据初始化（详情/目录管线在宿主 bridge）：
            // E-Ink 经详情页加入书架的书没有目录记录，目录缺失时引擎的
            // loadContent 会静默失败
            when (val prep = engine.prepareBookData(book.handle, forceReloadToc = isManualRetry)) {
                ReaderPrepareResult.Success -> Unit
                ReaderPrepareResult.NoSource -> {
                    _uiState.update { it.copy(isLoading = false, error = "没有书源") }
                    return@launch
                }

                is ReaderPrepareResult.BookInfoFailure -> {
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = "详情页出错：${prep.cause.localizedMessage}"
                        )
                    }
                    return@launch
                }

                is ReaderPrepareResult.TocFailure -> {
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = "目录加载失败：${prep.cause.localizedMessage}"
                        )
                    }
                    return@launch
                }
            }
            // 拉目录可能重定向 bookUrl，以引擎最终持有的书为准
            loadedBookUrl = engine.sessionBookUrl ?: book.bookUrl

            engine.clearEngineMessage()
            engine.loadContent(resetPageOffset = true)
            engine.refreshToc()
        }
    }

    /**
     * 阅读画布尺寸回调（首帧布局/旋转/内容边距变化）。画布为全屏窗口
     * 尺寸（系统栏 overlay 其上），系统栏避让经 [contentPadding] 并入
     * 排版——与宿主完整模式同构。唤醒 attach 的尺寸等待；若引擎已加载
     * 内容则清空章节缓存重新排版（覆盖超时后仍以 0 尺寸加载失败的自愈
     * 场景）。
     */
    fun updateViewSize(
        width: Int,
        height: Int,
        contentPadding: ReaderEngine.ReaderContentPadding = ReaderEngine.ReaderContentPadding(),
    ) {
        if (width <= 0 || height <= 0) return
        if (width == lastViewWidth && height == lastViewHeight &&
            contentPadding == lastContentPadding
        ) {
            return
        }
        lastViewWidth = width
        lastViewHeight = height
        lastContentPadding = contentPadding
        viewModelScope.launch(Dispatchers.IO) {
            engine.updateViewSize(width, height, contentPadding)
            viewSizeReady.complete(Unit)
            if (loadedBookUrl != null) {
                scheduleRelayoutNow()
            }
        }
    }

    private fun syncBookState(book: ReaderBookSnapshot) {
        val inBookshelf = book.isInBookshelf
        engine.setInBookshelf(inBookshelf)
        val sourceInfo = engine.sessionSourceInfo()
        val sourceInfoBarEnabled = EInkEngineRegistry.globalSettings.readerSourceInfoBar
        _uiState.update {
            it.copy(
                bookName = book.name,
                bookAuthor = book.author,
                bookUrl = book.bookUrl,
                isLocalBook = book.isLocal,
                inBookshelf = inBookshelf,
                sourceInfo = sourceInfo,
                sourceInfoBarEnabled = sourceInfoBarEnabled,
            )
        }
        updateTipInfo()
    }

    /**
     * 刷新页眉/页脚信息（复刻 View 版 PageView.upTipStyle 的可见性与默认
     * 内容，可见性规则经端口计算）：
     * - 页眉：headerMode 1 强制显示 / 2 强制隐藏 / 默认档跟随「隐藏
     *   状态栏」开关（状态栏可见时隐藏，收起后接管 时间/电量），
     *   内容为 时间（左）+ 电量%（右）
     * - 页脚：默认显示（footerMode 1 隐藏），内容为 章节标题（左）+ 页数及进度（右）
     *
     * 时间/电量除页面事件（翻页/出页/样式变更）外，由分钟对齐的页眉时钟
     * 周期刷新（[startHeaderClock]，Activity RESUMED 期间运行）——不翻页
     * 时页眉时间也会走字；时钟启动（回前台/返回阅读目的地）即对表一次，
     * 离开窗口内走掉的时间/变化的电量回前台立即跟上。
     */
    private fun updateTipInfo() {
        val app = getApplication<Application>()
        val batteryIntent = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val battery = if (level >= 0 && scale > 0) level * 100 / scale else 100
        val tip = engine.headerFooterVisibility()
        val tipSlots = engine.headerFooterTipSlots()
        _uiState.update {
            it.copy(
                headerVisible = tip.headerVisible,
                footerVisible = tip.footerVisible,
                headerTime = engine.formatTimeNow(),
                batteryPercent = battery,
                tipSlots = tipSlots,
            )
        }
    }

    /**
     * 页眉时钟：启动即对表一次，此后分钟边界对齐周期调用 [updateTipInfo]
     * （时间 HH:mm 随分钟走字，电量顺带跟上）。启动即对表是宿主同位语义——
     * 宿主 View 版 ReadBookController.onResume 显式派发 UpTime 效果即时
     * 刷首值（TIME_TICK 广播注册不保证立即首送）；若只等下一分钟边界，
     * 锁屏回前台/从目录换源返回（时钟在 ON_PAUSE 已取消、ON_RESUME 重启）
     * 后页眉停留离开前的旧时间/电量最长一分钟，观感「不翻页不更新」。
     * 这里以 Activity RESUMED 门控的协程替代；StateFlow 值去重保证页眉隐藏
     * 或字段无变化时不触发重组，e-ink 刷新代价为每分钟至多一次页眉小区域。
     */
    private var headerClockJob: Job? = null

    private fun startHeaderClock() {
        if (headerClockJob?.isActive == true) return
        headerClockJob = viewModelScope.launch {
            updateTipInfo()
            while (isActive) {
                delay(millisUntilNextMinute(System.currentTimeMillis()))
                updateTipInfo()
            }
        }
    }

    // ==================== 翻页 ====================

    fun nextPage(): Boolean {
        // 刷新/装载窗口（无可渲染页）：静默不翻（判据见 pageTurnAvailable）
        if (!_uiState.value.pageTurnAvailable) return false
        preparePageTurnEffect(forward = true)
        val moved = engine.nextPage()
        if (moved) restartAutoPlayCountdown() else notifyPageBoundary(forward = true)
        return moved
    }

    fun prevPage(): Boolean {
        if (!_uiState.value.pageTurnAvailable) return false
        preparePageTurnEffect(forward = false)
        val moved = engine.prevPage()
        if (moved) restartAutoPlayCountdown() else notifyPageBoundary(forward = false)
        return moved
    }

    /**
     * 水波纹翻页效果（档位非关且宿主声明支持时）：必须在 engine 翻页的
     * 状态提交**之前**调用——强制波形只作用于下一个提交帧（契约见
     * [io.legado.app.eink.contract.PageTurnEffectEngine]）。已知局限：书
     * 首/书末再翻不落新页时效果被随后的边界提示帧消费；章界翻章先落
     * 装载占位帧时同样会被中间帧消费（qianshang 同款行为，真机复核项）。
     */
    private fun preparePageTurnEffect(forward: Boolean) {
        val mode = _uiState.value.pageTurnRippleMode
        if (mode == PageTurnRippleMode.OFF) return
        EInkEngineRegistry.pageTurnEffectEngine
            ?.takeIf { it.supported }
            ?.preparePageTurn(forward, mode)
    }

    /**
     * 书首/书末再翻的边界提示，对照宿主 `ReadBookController.showComposePageBoundary`
     * （旧 `PageDelegate` 的 Snackbar）：同款 1.5s 节流防连点连弹——墨水屏上 Toast
     * 刷新比 Snackbar 更贵，连按音量键不应逐次弹。引擎翻页失败只剩书首/书末一种
     * 成因（章内无页时会落到翻章，翻章失败即无邻章），无误报窗口。
     */
    private fun notifyPageBoundary(forward: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (now - lastBoundaryMessageAt < BOUNDARY_MESSAGE_INTERVAL_MS) return
        lastBoundaryMessageAt = now
        _messages.tryEmit(
            UserMessage.from(
                if (forward) R.string.eink_reader_no_next_page
                else R.string.eink_reader_no_prev_page
            )
        )
    }

    /** 跳转到当前章指定页（页内进度条）。 */
    fun skipToPage(pageIndex: Int) {
        val pageCount = _uiState.value.pageCount
        if (pageCount <= 0) return
        engine.skipToPage(pageIndex.coerceIn(0, pageCount - 1))
        restartAutoPlayCountdown()
    }

    /** 下一章（无下一章时由引擎返回 false，状态经 onPageChanged 刷新）。 */
    fun nextChapter(): Boolean {
        val moved = engine.nextChapter()
        if (moved) restartAutoPlayCountdown()
        return moved
    }

    /** 上一章（无上一章时由引擎返回 false，状态经 onPageChanged 刷新）。 */
    fun prevChapter(): Boolean {
        val moved = engine.prevChapter()
        if (moved) restartAutoPlayCountdown()
        return moved
    }

    /**
     * 手动翻页后重置自动翻页倒计时并清零进度条（对齐宿主
     * ReadView.onPageChange → autoPager.reset：任何翻页完成都重新
     * 计满一个间隔）。仅倒计时运行中有意义；暂停态（菜单打开）收起
     * 菜单时本就按新间隔重新起算。
     */
    private fun restartAutoPlayCountdown() {
        if (autoPlayJob?.isActive != true) return
        pauseAutoPlay()
        startAutoPlayJob()
    }

    // ==================== 操作条 ====================

    fun toggleControls() {
        if (_uiState.value.controlsVisible) {
            hideControls()
        } else {
            showControls()
        }
    }

    private fun showControls() {
        // 对齐宿主：自动翻页中点按阅读菜单区域会暂停自动翻页；
        // 打开菜单后由 Route 负责自动打开进度与翻页面板。
        if (_uiState.value.autoPlay) {
            pauseAutoPlay()
        }
        _uiState.update { it.copy(controlsVisible = true) }
    }

    fun hideControls() {
        val shouldResume = _uiState.value.autoPlay && autoPlayJob?.isActive != true
        _uiState.update { if (it.controlsVisible) it.copy(controlsVisible = false) else it }
        if (shouldResume) {
            startAutoPlayJob()
        }
    }

    /**
     * 阅读界面不可见时暂停自动翻页倒计时，避免后台继续翻页
     * （退后台 ON_STOP / 应用内离开阅读目的地触发）。
     */
    fun onReaderHidden() {
        if (autoPlayJob?.isActive == true) {
            pauseAutoPlay()
        }
    }

    /**
     * 阅读界面回到前台/返回阅读目的地：自动翻页开启且未在倒计时时
     * 重新起算（菜单展开态保持暂停，收起时再起算）。
     */
    fun onReaderShown() {
        if (_uiState.value.autoPlay &&
            autoPlayJob?.isActive != true &&
            !_uiState.value.controlsVisible
        ) {
            startAutoPlayJob()
        }
    }

    /** 自动翻页：每秒推进页脚进度条，间隔到达后翻下一页，翻到书尾自动停止。 */
    fun toggleAutoPlay() {
        if (_uiState.value.autoPlay) {
            stopAutoPlay()
            return
        }
        _uiState.update { it.copy(autoPlay = true, autoPlayProgress = 0f) }
        // 面板打开时先不启动，收起菜单后再按新时长启动。
        if (!_uiState.value.controlsVisible) {
            startAutoPlayJob()
        }
    }

    private fun startAutoPlayJob() {
        if (autoPlayJob?.isActive == true) return
        _uiState.update { it.copy(autoPlayProgress = 0f) }
        autoPlayJob = viewModelScope.launch {
            while (isActive) {
                // 当前页倒计时：目标时长逐拍重读（配置变更立即生效，对齐旧整秒
                // 循环每拍读 interval 的语义），并按当页内容填充比缩放——满页为
                // 配置时长，章节末页等非满页按比例缩短（契约 contentFillRatio）
                var elapsedMillis = 0L
                while (isActive) {
                    val targetMillis = autoPageDurationMillis(
                        intervalSec = _uiState.value.autoPlayIntervalSec,
                        contentFillRatio = _uiState.value.page?.contentFillRatio ?: 1f,
                    )
                    if (elapsedMillis >= targetMillis) break
                    // 页脚进度条保持每秒至多刷新一次（墨水屏友好）；末拍取剩余
                    // 时长，翻页时刻精确落在缩放后时长（含不足 1 秒的短页）
                    val tickMillis = minOf(1_000L, targetMillis - elapsedMillis)
                    delay(tickMillis)
                    elapsedMillis += tickMillis
                    _uiState.update {
                        it.copy(
                            autoPlayProgress =
                                (elapsedMillis.toFloat() / targetMillis).coerceIn(0f, 1f),
                        )
                    }
                }
                if (!isActive) break
                // 刷新/装载窗口无可渲染页：本拍不翻页、清条重新起算——
                // 直连引擎翻章会弃当前重载目标章（判据见 pageTurnAvailable）
                if (!_uiState.value.pageTurnAvailable) {
                    _uiState.update { it.copy(autoPlayProgress = 0f) }
                    continue
                }
                // 直连引擎而非 nextPage()：自动翻页不触发倒计时重置
                //（水波纹效果仍按页触发，与手动翻页一致）
                preparePageTurnEffect(forward = true)
                if (!engine.nextPage()) {
                    stopAutoPlay()
                    _messages.emit(UserMessage.from(R.string.eink_reader_auto_page_end))
                    break
                }
                // 翻页即清条：满条与清空落在同一帧窗口，渲染层最多闪现一帧
                // 即回零——否则 100% 满条要挂到下一个整秒 tick 才消失，
                // 用户看到整行黑条持续一秒
                _uiState.update { it.copy(autoPlayProgress = 0f) }
            }
        }
    }

    private fun pauseAutoPlay() {
        autoPlayJob?.cancel()
        autoPlayJob = null
    }

    private fun stopAutoPlay() {
        autoPlayJob?.cancel()
        autoPlayJob = null
        _uiState.update { it.copy(autoPlay = false, autoPlayProgress = 0f) }
    }

    /** 设置自动翻页间隔（进度页滑条直接提交绝对值，逐档持久化对齐宿主）。 */
    fun setAutoPlayInterval(value: Int) {
        val clamped = value.coerceIn(MIN_AUTO_INTERVAL_SEC, MAX_AUTO_INTERVAL_SEC)
        _uiState.update { it.copy(autoPlayIntervalSec = clamped) }
        viewModelScope.launch(Dispatchers.IO) {
            engine.setAutoReadIntervalSec(clamped)
        }
    }

    // ==================== 顶部操作条动作 ====================

    /**
     * 刷新当前章节：清除缓存后重新加载（正文损坏/乱码排障用）。
     * 与目录追更检查无关——那是进书自动触发的 refreshToc
     * （10 分钟限频、静默无反馈，规格见 ReaderEngine 契约 KDoc）。
     *
     * 对齐宿主菜单刷新（MenuRefreshDur 先 clearTextChapter）：触发即让
     * 正文区让位「加载数据中…」提示（清页、清错误、进加载态），新内容
     * 就绪后经 [onContentUpdated] 原位换回——引擎侧同步清内存章与旧分页，
     * 刷新全程不再是零反馈的死屏。
     */
    fun refreshChapter() {
        // 无会话书（进书前置失败的错误态）：引擎刷新为空操作，不进加载态
        if (engine.sessionBook == null) return
        _uiState.update { it.copy(isLoading = true, page = null, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            engine.refreshCurrentChapter()
        }
    }

    /** 已自动重试过的失败位置（bookUrl to chapterIndex），同位置只自动重试一次。 */
    private var autoRetriedFailure: Pair<String, Int>? = null

    private var autoRetryJob: Job? = null

    /**
     * 正文加载失败自动重试一次：换源/进书后的首章请求常撞上源端限流窗口
     * （换源前的全源搜索是请求突发），单发重试即可恢复，省掉用户手动刷新。
     * 仅对正文加载类错误生效（判定见 [ContentRetryPolicy]）；同一书同一章
     * 只自动重试一次，再失败停在错误态等用户手动处理。
     */
    private fun scheduleContentAutoRetry(errorMessage: String) {
        if (!ContentRetryPolicy.shouldRetry(errorMessage)) return
        val bookUrl = engine.sessionBookUrl ?: return
        val chapterIndex = engine.currentChapterIndex
        if (autoRetriedFailure == bookUrl to chapterIndex) return
        autoRetriedFailure = bookUrl to chapterIndex
        autoRetryJob?.cancel()
        autoRetryJob = viewModelScope.launch {
            delay(ContentRetryPolicy.RETRY_DELAY_MS)
            // 仍在同一失败位置且仍无内容页才重试：等待期间用户可能已翻走
            // 或手动恢复
            if (engine.sessionBookUrl == bookUrl &&
                engine.currentChapterIndex == chapterIndex &&
                !engine.hasLaidOutPages
            ) {
                refreshChapter()
            }
        }
    }

    /**
     * 缓存章节（当前章起向后）。
     * @param count 向后缓存的章节数；[CACHE_ALL] 表示全本
     */
    fun cacheChapters(count: Int) {
        viewModelScope.launch {
            when (engine.startCache(count, cacheAll = count == CACHE_ALL)) {
                StartCacheResult.NothingToCache -> Unit
                StartCacheResult.LocalBook ->
                    _messages.emit(UserMessage.from(R.string.eink_reader_local_no_cache))
                StartCacheResult.Started ->
                    _messages.emit(UserMessage.from(R.string.eink_reader_cache_started))
            }
        }
    }

    /**
     * 书源信息行开关（「其它设置」面板）：UiState 即时生效 + 宿主共享
     * 存储落盘（冷启动/重建恢复）。
     */
    fun toggleSourceInfoBar() {
        val next = !EInkEngineRegistry.globalSettings.readerSourceInfoBar
        EInkEngineRegistry.globalSettings.readerSourceInfoBar = next
        _uiState.update { it.copy(sourceInfoBarEnabled = next) }
    }

    /**
     * 执行当前章付费动作（阅读顶栏「购买本章」，入口由 engine.hasPayAction
     * 门控）：宿主求值书源 payAction——付费页结果由宿主全屏浏览器弹框打开
     * （用户完成购买返回后刷新本章见新内容）；true 结果宿主已清缓存重载，
     * 内容更新经既有回调推送。执行中防重复触发。
     */
    private var payJob: Job? = null

    fun requestChapterPay() {
        if (payJob?.isActive == true) {
            _messages.tryEmit(UserMessage.from(R.string.eink_reader_pay_busy))
            return
        }
        payJob = viewModelScope.launch(Dispatchers.IO) {
            when (val result = engine.requestChapterPay()) {
                ReaderEngine.ReaderPayResult.PayPageOpened ->
                    _messages.emit(UserMessage.from(R.string.eink_reader_pay_page_opened))

                ReaderEngine.ReaderPayResult.ChapterRefreshed ->
                    _messages.emit(UserMessage.from(R.string.eink_reader_pay_refreshed))

                is ReaderEngine.ReaderPayResult.Failed ->
                    _messages.emit(
                        UserMessage.from(
                            R.string.eink_reader_pay_failed,
                            result.cause.localizedMessage ?: "",
                        )
                    )
            }
        }
    }

    /**
     * 加入书架并等待落库完成（退出阅读提示专用）：Route 卸载即 VM 清理，
     * 发即弃的加架协程会在退出导航瞬间被取消，确认路径必须同步等结果。
     * true = 已加入或无需处理（NotApplicable：已在架/无会话书）；false = 落库失败。
     * 反馈不走 messages 流——退出后已无收集方，Toast 由调用方直发。
     */
    suspend fun addToBookshelfAwait(): Boolean = withContext(Dispatchers.IO) {
        engine.addSessionBookToShelf() !is SessionShelfOpResult.Failure
    }

    // ==================== 选区批注 ====================

    /**
     * 新建笔记（契约 v2：仅新选区入口——操作条「画线」与新选区「想法」确认）：
     * note 空白 = 划线（宿主写 underlineMode=1 实线，固定纯黑），非空白 = 想法
     * （underlineMode=2 虚线）。宿主落 book_marks 后自行触发当前章重排（保持
     * 页内位置）并经 onContentUpdated 推送带装饰的新快照——模块不请求刷新。
     * false = 端口未注册（降级宿主）或落库失败。
     */
    suspend fun createMarking(sel: ReaderSelectionUi, note: String): Boolean {
        val port = EInkEngineRegistry.marksEngine ?: return false
        return port.createMarking(
            ReaderSelectionCommit(
                chapterIndex = engine.currentChapterIndex,
                start = sel.bodyStart,
                end = sel.bodyEnd,
                selectedText = sel.selectedText,
                note = note,
            ),
        )
    }

    /**
     * 状态转换唯一路径（契约 v2）：按 id 改想法，锚点不变——note 空白 → 划线
     * （实线），非空白 → 想法（虚线）。结果三分支见 [MarkingNoteUpdate]
     * （NotFound = 标记不存在/换源清理；Failure = 更新失败）。端口未注册
     * 理论不可达（弹层仅在选择能力在位时打开），防御性按失败处理。
     */
    suspend fun updateMarkingNote(markingId: String, note: String): MarkingNoteUpdate {
        val port = EInkEngineRegistry.marksEngine
            ?: return MarkingNoteUpdate.Failure(IllegalStateException("marksEngine 未注册"))
        return port.updateMarkingNote(markingId, note)
    }

    /**
     * 删除标记（点按标记操作条与「选区已落在标记上」的选区操作条消费；
     * markingId 现成，无落库时序）。false = 端口未注册或删除失败。
     */
    suspend fun deleteMarking(markingId: String): Boolean {
        val port = EInkEngineRegistry.marksEngine ?: return false
        return port.deleteMarking(markingId)
    }

    /**
     * 读取标记详情（Task 6 点按流：划线浮条/想法浮窗展示与写想法预填）。
     * null = 端口未注册或标记不存在（换源清理等）——调用方按标记失效处理，
     * 静默回落点按分区行为，不弹浮条/浮窗。
     */
    suspend fun findMarking(markingId: String): ReaderMarkingDetail? {
        val port = EInkEngineRegistry.marksEngine ?: return null
        return port.findMarking(markingId)
    }

    /**
     * 当前页书签 toggle（v2 Task 9，设计 §4）：显示载荷（章节名 + 页文本摘录）
     * 由模块从当前页快照组装（契约 v2——书签显示语义归模块），宿主只负责同页
     * 判定、存储与重排。结果三分支见 [PageBookmarkToggle]（Unavailable = 端口
     * 未注册（降级宿主）/无会话书/无当前页快照）。仅 Unavailable 由界面提示
     * 「操作失败」，Added/Removed 均静默成功（角标变化即反馈）。
     */
    suspend fun togglePageBookmark(): PageBookmarkToggle {
        val port = EInkEngineRegistry.marksEngine ?: return PageBookmarkToggle.Unavailable
        val page = _uiState.value.page ?: return PageBookmarkToggle.Unavailable
        return port.togglePageBookmark(page.toPageBookmarkContent())
    }

    /**
     * 图片点击动作分派（段评气泡等）：转发引擎端口，脚本求值与弹层全部
     * 在宿主侧完成（见 ReaderEngine.dispatchImageAction KDoc）；旧宿主的
     * 默认实现为无操作（点按图片无响应，诚实降级）。
     */
    fun dispatchImageAction(action: String, source: String) {
        engine.dispatchImageAction(action, source)
    }

    // ==================== 页内注释 ====================

    private var inPageNoteJob: Job? = null

    /**
     * 点按书内链接：经端口取注释正文。Shown → 进浮层态；JumpOnly → 收态
     * 不跳转（跳到注释位置回不来，真机反馈「跳转暂不开放，只在当前界面
     * 展示」——无可展示正文时与 NotFound 同口径：点按无响应）；NotFound →
     * 清态，与点按无响应一致。新请求取消在途请求；取消必须重抛，否则旧
     * 请求的收尾会清掉新请求刚写入的加载态。
     */
    fun openInPageNote(link: String) {
        if (link.isBlank()) return
        inPageNoteJob?.cancel()
        _uiState.update { it.copy(inPageNote = ReaderInPageNoteUiState(loading = true)) }
        inPageNoteJob = viewModelScope.launch {
            val result = try {
                engine.loadInPageNote(link)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 契约要求宿主不抛；异常宿主按目标无法定位处理
                ReaderInPageNoteResult.NotFound
            }
            when (result) {
                is ReaderInPageNoteResult.Shown -> _uiState.update {
                    it.copy(inPageNote = ReaderInPageNoteUiState(loading = false, result = result))
                }

                // JumpOnly（无可展示正文）暂不跳转：跳过去回不来。契约的
                // 「按跳转处理」由调用方裁量，这里按无响应处理，恢复跳转
                // 须同时解决「返回原阅读位」
                else -> _uiState.update { it.copy(inPageNote = null) }
            }
        }
    }

    /** 关闭页内注释浮层（点浮层外、系统返回、页变清场）。 */
    fun dismissInPageNote() {
        inPageNoteJob?.cancel()
        _uiState.update { it.copy(inPageNote = null) }
    }

    // ==================== 排版参数 ====================
    // 均为绝对值 setter：档位滑条（含 ±1 按钮）直接设置目标档位，
    // 按目录钳制后写回快照；是否重排由目录 diff 路由（applyStyleChange）。

    /** 正文字号：随正文态下标题字号同步跟随（按 [ReaderUiState.titleSizeFollowBody]
     *  标志判定而非样式相等——5..7sp 正文被 TITLE_SIZE 下限钳制后两者短暂
     *  不等，标志判据保证下次调字号即恢复跟随；自定义态只动正文、标题保持独立）。 */
    fun setTextSize(value: Int) = applyStyleChange {
        val size = styleCatalog.clampInt(Ids.BODY_SIZE, value)
        if (_uiState.value.titleSizeFollowBody) {
            it.copy(
                textSize = size,
                titleSize = styleCatalog.clampInt(Ids.TITLE_SIZE, size),
            )
        } else {
            it.copy(textSize = size)
        }
    }

    /** 字距按 0.05 步进索引设置（目录值域映射，避免浮点累加漂移）。 */
    fun setLetterSpacing(step: Int) = applyStyleChange {
        val range = styleCatalog.floatStepIndexRange(Ids.BODY_LETTER_SPACING, LETTER_SPACING_STEP)
        val safe = step.coerceIn(range.first, range.last)
        it.copy(letterSpacing = safe * LETTER_SPACING_STEP)
    }

    fun setLineSpacing(value: Int) = applyStyleChange {
        it.copy(lineSpacing = styleCatalog.clampInt(Ids.BODY_LINE_SPACING, value))
    }

    fun setParagraphSpacing(value: Int) = applyStyleChange {
        it.copy(paragraphSpacing = styleCatalog.clampInt(Ids.BODY_PARAGRAPH_SPACING, value))
    }

    fun setIndent(value: Int) = applyStyleChange {
        it.copy(indentChars = styleCatalog.clampInt(Ids.BODY_INDENT, value))
    }

    fun setPaddingLeft(value: Int) = applyStyleChange {
        it.copy(paddingLeft = styleCatalog.clampInt(Ids.BODY_PADDING_LEFT, value))
    }

    fun setPaddingTop(value: Int) = applyStyleChange {
        it.copy(paddingTop = styleCatalog.clampInt(Ids.BODY_PADDING_TOP, value))
    }

    fun setPaddingRight(value: Int) = applyStyleChange {
        it.copy(paddingRight = styleCatalog.clampInt(Ids.BODY_PADDING_RIGHT, value))
    }

    fun setPaddingBottom(value: Int) = applyStyleChange {
        it.copy(paddingBottom = styleCatalog.clampInt(Ids.BODY_PADDING_BOTTOM, value))
    }

    // ---- 页眉/页脚边距：上下边距经 extent 影响分页（diff 路由自动判定
    // 走重排），左右边距仅条带内部即时生效。 ----

    fun setHeaderPaddingLeft(value: Int) = applyStyleChange {
        it.copy(headerPaddingLeft = styleCatalog.clampInt(Ids.HEADER_PADDING_LEFT, value))
    }

    fun setHeaderPaddingTop(value: Int) = applyStyleChange {
        it.copy(headerPaddingTop = styleCatalog.clampInt(Ids.HEADER_PADDING_TOP, value))
    }

    fun setHeaderPaddingRight(value: Int) = applyStyleChange {
        it.copy(headerPaddingRight = styleCatalog.clampInt(Ids.HEADER_PADDING_RIGHT, value))
    }

    fun setHeaderPaddingBottom(value: Int) = applyStyleChange {
        it.copy(headerPaddingBottom = styleCatalog.clampInt(Ids.HEADER_PADDING_BOTTOM, value))
    }

    fun setFooterPaddingLeft(value: Int) = applyStyleChange {
        it.copy(footerPaddingLeft = styleCatalog.clampInt(Ids.FOOTER_PADDING_LEFT, value))
    }

    fun setFooterPaddingTop(value: Int) = applyStyleChange {
        it.copy(footerPaddingTop = styleCatalog.clampInt(Ids.FOOTER_PADDING_TOP, value))
    }

    fun setFooterPaddingRight(value: Int) = applyStyleChange {
        it.copy(footerPaddingRight = styleCatalog.clampInt(Ids.FOOTER_PADDING_RIGHT, value))
    }

    fun setFooterPaddingBottom(value: Int) = applyStyleChange {
        it.copy(footerPaddingBottom = styleCatalog.clampInt(Ids.FOOTER_PADDING_BOTTOM, value))
    }

    // ---- 协商扩展参数（目录可用性由页面定义层判定，VM 只管写） ----

    /**
     * 正文字体：标题/页眉跟随态保持跟随、已自定义的不动（统一写径见
     * [ReaderFontArea.withSelection]）。选中文件字体时同步记录最近选择
     * （独立字体设置页入口写径同款）。
     */
    fun setBodyFont(selection: ReaderFontSelection) {
        if (selection is ReaderFontSelection.File) {
            _recentFontPaths.value = listOf(selection.path)
            EInkEngineRegistry.globalSettings.recentFontPathsEncoding =
                encodeRecentFontPaths(_recentFontPaths.value)
        }
        applyStyleChange { ReaderFontArea.BODY.withSelection(it, selection) }
    }

    /** 标题字体：[ReaderFontSelection.FollowBody] = 跟随正文，[ReaderFontSelection.File] = 自定义。 */
    fun setTitleFont(selection: ReaderFontSelection) = applyStyleChange {
        it.copy(titleFont = selection)
    }

    /** 页眉字体：语义同 [setTitleFont]。 */
    fun setHeaderFont(selection: ReaderFontSelection) = applyStyleChange {
        it.copy(headerFont = selection)
    }

    /** 正文斜体（合成斜体跨桥渲染；变更需重建页快照，走重排路径）。 */
    fun setBodyItalic(value: Boolean) = applyStyleChange { it.copy(bodyItalic = value) }

    // ---- 整页文字下划线族：线型、线宽、离字间距、撑满整行（虚线档第二期开放）----

    fun setBodyUnderline(enabled: Boolean) = applyStyleChange {
        it.copy(bodyUnderline = enabled)
    }

    fun setBodyUnderlineWidth(value: Int) = applyStyleChange {
        it.copy(bodyUnderlineWidth = styleCatalog.clampInt(Ids.BODY_UNDERLINE_WIDTH, value))
    }

    fun setBodyUnderlineOffset(value: Int) = applyStyleChange {
        it.copy(bodyUnderlineOffset = styleCatalog.clampInt(Ids.BODY_UNDERLINE_OFFSET, value))
    }

    fun setBodyUnderlineExtend(value: Boolean) = applyStyleChange {
        it.copy(bodyUnderlineExtend = value)
    }

    // ---- 0.8.7 入账：虚线档、两端/底部对齐（全局）----

    fun setBodyUnderlineDashed(value: Boolean) = applyStyleChange {
        it.copy(bodyUnderlineDashed = value)
    }

    /** 虚线墨长 / 空白长度（px；目录按整数档位）。 */
    fun setBodyUnderlineDashOn(value: Int) = applyStyleChange {
        it.copy(bodyUnderlineDashOn = value.toFloat())
    }

    fun setBodyUnderlineDashOff(value: Int) = applyStyleChange {
        it.copy(bodyUnderlineDashOff = value.toFloat())
    }

    /** 文字两端对齐 / 文字底部对齐：宿主**全局**阅读设置，不随书。 */
    fun setBodyFullJustify(value: Boolean) = applyStyleChange { it.copy(bodyFullJustify = value) }

    fun setBodyBottomJustify(value: Boolean) = applyStyleChange { it.copy(bodyBottomJustify = value) }

    // ---- 标题留白与行距 ----

    fun setTitleTopSpacing(value: Int) = applyStyleChange {
        it.copy(titleTopSpacing = styleCatalog.clampInt(Ids.TITLE_TOP_SPACING, value))
    }

    /** 标题下边距 = 标题与正文之间的距离（引擎里是同一段留白）。 */
    fun setTitleBottomSpacing(value: Int) = applyStyleChange {
        it.copy(titleBottomSpacing = styleCatalog.clampInt(Ids.TITLE_BOTTOM_SPACING, value))
    }

    fun setTitleLineSpacing(value: Int) = applyStyleChange {
        it.copy(titleLineSpacing = styleCatalog.clampInt(Ids.TITLE_LINE_SPACING, value))
    }

    // ---- 标题分段（按符号/按正则的分段符是文本参数，第二期开放）----

    /** 分段模式：0 关闭 / 1 按位置 / 2 按符号 / 3 按正则（宿主同构）。 */
    fun setTitleSegmentMode(value: Int) = applyStyleChange {
        it.copy(titleSegmentMode = value.coerceIn(0, 3))
    }

    fun setTitleSegmentDistance(value: Int) = applyStyleChange {
        it.copy(titleSegmentDistance = styleCatalog.clampInt(Ids.TITLE_SEGMENT_DISTANCE, value))
    }

    /** 标题分段判断符（按符号 / 按正则模式的分段规则）；录入框已校验合法性。 */
    fun setTitleSegmentDelimiter(value: String) = applyStyleChange {
        it.copy(titleSegmentDelimiter = value)
    }

    /** 次行缩放按 0.1 步进索引设置。 */
    fun setTitleSegmentScale(step: Int) = applyStyleChange {
        val range = styleCatalog.floatStepIndexRange(Ids.TITLE_SEGMENT_SCALE, SEGMENT_SCALE_STEP)
        it.copy(titleSegmentScale = step.coerceIn(range.first, range.last) * SEGMENT_SCALE_STEP)
    }

    fun setTitleSegmentSpacing(value: Int) = applyStyleChange {
        it.copy(titleSegmentSpacing = styleCatalog.clampInt(Ids.TITLE_SEGMENT_SPACING, value))
    }

    fun setBodyWeight(value: Int) = applyStyleChange {
        it.copy(bodyWeight = coerceWeight(value))
    }

    fun setTitleWeight(value: Int) = applyStyleChange {
        it.copy(titleWeight = coerceWeight(value))
    }

    fun setTitleMode(value: Int) = applyStyleChange {
        it.copy(titleMode = value.coerceIn(0, 2))
    }

    /** 标题字号模式：随正文一致时立即对齐正文字号；自定义不改动当前值
     *  （初值=当前标题字号，随正文态下即正文字号）。 */
    fun setTitleSizeFollowBody(follow: Boolean) {
        _uiState.update { it.copy(titleSizeFollowBody = follow) }
        if (follow) {
            applyStyleChange {
                it.copy(titleSize = styleCatalog.clampInt(Ids.TITLE_SIZE, it.textSize))
            }
        }
    }

    /** 标题字号（进入自定义语义）：显式调节即脱离随正文态。 */
    fun setTitleSize(value: Int) {
        _uiState.update { it.copy(titleSizeFollowBody = false) }
        applyStyleChange {
            it.copy(titleSize = styleCatalog.clampInt(Ids.TITLE_SIZE, value))
        }
    }

    /** 页眉字号：只写页眉（页脚字号经宿主 applyHeaderStyle 跟随页眉；独立的
     *  页脚字号行第二期开放）。 */
    fun setHeaderSize(value: Int) = applyStyleChange {
        it.copy(headerSize = styleCatalog.clampInt(Ids.HEADER_SIZE, value))
    }

    /** 页眉模式：0 随状态栏 / 1 显示 / 2 隐藏（宿主 HeaderMode 同构）；
     *  选「随状态栏」后由「隐藏状态栏」开关自动驱动页眉显隐。 */
    fun setHeaderMode(value: Int) {
        applyStyleChange { it.copy(headerMode = value.coerceIn(0, 2)) }
        updateTipInfo()
    }

    /** 页脚显隐：写宿主 FooterMode 0/1；随后重算条带可见性即时生效。 */
    fun setFooterVisible(value: Boolean) {
        applyStyleChange { it.copy(footerVisible = value) }
        updateTipInfo()
    }

    /** 页眉/页脚分割线显隐（0.8.2 起模块两渲染面按快照样式画线）。 */
    fun setHeaderDivider(value: Boolean) = applyStyleChange { it.copy(headerDivider = value) }

    fun setFooterDivider(value: Boolean) = applyStyleChange { it.copy(footerDivider = value) }

    // ---- 0.8.7 入账：槽位内容类型、页脚跟随页眉 ----

    /**
     * 页眉/页脚槽位内容类型（宿主 ReadTipType 同构）。只换槽位文本、不改
     * 占位高度——目录标为不影响分页，不触发重排；随后重算槽位文本即时生效。
     */
    internal fun setTipContent(item: ReaderTypographyItem, value: Int) {
        applyStyleChange { item.withContentValue(it, value) }
        updateTipInfo()
    }

    /**
     * 槽位内容选「自定义」并录入模板：内容类型与模板在同一次写回里提交，
     * 不落「已是自定义、模板还是旧的」的中间态。同样只换槽位文本、不触发
     * 重排；录入框已校验模板合法。
     */
    internal fun setTipTemplate(item: ReaderTypographyItem, template: String) {
        applyStyleChange {
            item.withTemplateValue(item.withContentValue(it, TIP_CONTENT_CUSTOM), template)
        }
        updateTipInfo()
    }

    /** 页脚是否应用页眉样式（字体与字号跟随页眉；宿主 applyHeaderStyle）。 */
    fun setFooterFollowHeader(value: Boolean) = applyStyleChange {
        it.copy(footerFollowHeader = value)
    }

    /** 页脚字体：跟随正文 / 自定义字体文件（「跟随页眉」关闭时才独立生效）。 */
    fun setFooterFont(selection: ReaderFontSelection) = applyStyleChange {
        it.copy(footerFont = selection)
    }

    /** 页脚字号：写页脚独立值（「跟随页眉」关闭时才独立生效）。 */
    fun setFooterSize(value: Int) = applyStyleChange {
        it.copy(footerSize = styleCatalog.clampInt(Ids.FOOTER_SIZE, value))
    }

    // ---- 字体列表（字体配置弹层数据源） ----

    private val _fontOptions = MutableStateFlow<List<ReaderFontOption>>(emptyList())

    /** 可选字体文件（宿主字体文件夹枚举）。 */
    val fontOptions = _fontOptions.asStateFlow()

    /** 拉取字体文件列表（打开更多排版设置弹框时调用），按字体名升序。独立
     *  字体设置页（自阅读页进入）经外部写径直接改引擎样式（不经本 VM），
     *  返回重开弹框时在此一并重同步——字体名反显不残留旧值。 */
    fun loadFontOptions() {
        viewModelScope.launch(Dispatchers.IO) {
            _fontOptions.value = sortFontOptions(engine.availableFonts())
            _recentFontPaths.value =
                decodeRecentFontPaths(EInkEngineRegistry.globalSettings.recentFontPathsEncoding)
            _uiState.update { it.copy(style = engine.currentStyle()) }
        }
    }

    /** 最近选中的文件字体（至多一个）。写路径 fire-and-forget
     *  （getter 不保证立即可见新值），展示以本乐观状态背书。 */
    private val _recentFontPaths = MutableStateFlow(
        decodeRecentFontPaths(EInkEngineRegistry.globalSettings.recentFontPathsEncoding)
    )
    val recentFontPaths: StateFlow<List<String>> = _recentFontPaths.asStateFlow()

    /** 下拉添加书签开关（E-InK 自有偏好，默认关）：写入 + 乐观更新，手势侧实时读 UiState。 */
    fun togglePullDownBookmark() {
        _uiState.update {
            EInkEngineRegistry.globalSettings.pullDownBookmark = !it.pullDownBookmark
            it.copy(pullDownBookmark = !it.pullDownBookmark)
        }
    }

    /**
     * 水波纹翻页档位（E-InK 自有偏好，默认关）：写入 + 乐观更新，翻页时
     * 实时读 UiState。段选按钮直接选定目标档（关/慢速/标准/快速）。
     */
    fun setPageTurnRippleMode(mode: PageTurnRippleMode) {
        EInkEngineRegistry.globalSettings.pageTurnRippleMode = mode
        _uiState.update { it.copy(pageTurnRippleMode = mode) }
    }

    /**
     * 隐藏状态栏（转发完整模式同键设置）：写入 + 乐观更新开关态，
     * 再经端口重算页眉可见性——headerMode 默认档下开启后页眉出现
     * （时间/电量接管状态栏职责）。
     */
    fun toggleHideStatusBar() {
        val newValue = !EInkEngineRegistry.globalSettings.hideStatusBar
        EInkEngineRegistry.globalSettings.hideStatusBar = newValue
        _uiState.update { it.copy(hideStatusBar = newValue) }
        updateTipInfo()
        // extent 随页眉显隐翻转，确定性触发重排（视口变化路径为常规触发，
        // 此处兜底状态栏高度小于分页器漂移阈值的设备）
        scheduleRelayout()
    }

    /**
     * 段评气泡参与排版（转发完整模式同键设置）：写入 + 乐观更新开关态，
     * 再触发重排——测量层剔除带 click 动作脚本的图片，不再占断行/行高。
     */
    fun toggleShowReviewBubbles() {
        val newValue = !EInkEngineRegistry.globalSettings.showReviewBubbles
        EInkEngineRegistry.globalSettings.showReviewBubbles = newValue
        _uiState.update { it.copy(showReviewBubbles = newValue) }
        scheduleRelayout()
    }

    /**
     * 简繁转换档位（转发完整模式同键设置）：写入 + 乐观更新当前档，再
     * 触发重排——宿主内容处理层按新档对正文与章标题逐章转换，新
     * contentHash 使分页缓存自然未命中重排。同值以 UiState 快照为准
     * （乐观源）直写跳过，免无谓重排。
     */
    fun setChineseConverterType(type: Int) {
        if (type == _uiState.value.chineseConverterType) return
        EInkEngineRegistry.globalSettings.chineseConverterType = type
        _uiState.update { it.copy(chineseConverterType = type) }
        scheduleRelayout()
    }

    /**
     * 应用点击分区（点击区域蒙层退出时）：写入自有偏好 + 同步更新
     * 分发快照，即时生效——纯手势语义，不触发重排。
     */
    fun applyTapZones(zones: ReaderTapZoneGrid) {
        EInkEngineRegistry.globalSettings.readerTapZonesEncoding = zones.encode()
        _uiState.update { it.copy(tapZones = zones) }
    }

    /**
     * 应用排版参数变更。写回 base 必须取写时引擎真值（[engine.currentStyle]）
     * 而非 UiState 缓存：独立字体设置页（FontSettingsScreen）等外部写径直接
     * 改引擎样式不经本 VM，缓存不回流——以缓存为 base 会把陈旧字段（如外部
     * 刚换掉的正文字体）整套写回宿主，静默回滚外部修改（选字体 B 后调任意
     * 排版参数正文回退 A、字体弹框高亮失配即此路径）。写入后读回引擎快照，
     * 按目录 diff 判定是否需要重新分页（affectsLayout 参数变更 → 200ms
     * 防抖重排；仅纯绘制参数变更即时生效不重排）。
     */
    private fun applyStyleChange(change: (ReaderTextStyle) -> ReaderTextStyle) {
        val old = engine.currentStyle()
        val new = change(old)
        engine.applyStyle(new)
        _uiState.update { it.copy(style = engine.currentStyle()) }
        if (styleChangeNeedsRelayout(styleCatalog, old, new)) {
            scheduleRelayout()
        }
    }

    /**
     * 防抖合并快速连续调参（步进器连点），避免中间态排版浪费。
     */
    private fun scheduleRelayout() {
        relayoutJob?.cancel()
        relayoutJob = viewModelScope.launch(Dispatchers.IO) {
            delay(RELAYOUT_DEBOUNCE_MS)
            relayoutEngine()
        }
    }

    /** 尺寸变化直接重排（无防抖）。 */
    private fun scheduleRelayoutNow() {
        relayoutJob?.cancel()
        relayoutJob = viewModelScope.launch(Dispatchers.IO) {
            relayoutEngine()
        }
    }

    /**
     * 清空章节缓存并重新排版（清缓存/加载标记/重载在端口内完成）。
     */
    private suspend fun relayoutEngine() {
        if (loadedBookUrl == null) return
        engine.relayout()
    }

    // ==================== 引擎回调（ReaderEngineCallback） ====================

    override fun onRequestShowMenu() {
        val book = engine.sessionBook ?: return
        _uiState.update {
            it.copy(
                bookName = book.name,
                bookAuthor = book.author,
                bookUrl = book.bookUrl,
                chapterIndex = engine.currentChapterIndex,
                chapterSize = engine.chapterSize,
            )
        }
    }

    override fun onLoadChapterList(book: ReaderBookSnapshot) {
        _uiState.update {
            it.copy(
                bookName = book.name,
                bookAuthor = book.author,
                bookUrl = book.bookUrl,
                chapterSize = engine.chapterSize,
                // 换源走本回调（目录装载）：书源信息随之刷新，否则信息行
                // 停留在换源前的旧源
                sourceInfo = engine.sessionSourceInfo(),
            )
        }
    }

    fun upContent() {
        onContentUpdated(0, false, null)
    }

    override fun onContentUpdated(
        relativePosition: Int,
        resetPageOffset: Boolean,
        success: (() -> Unit)?
    ) {
        if (relativePosition != 0) {
            // ±1 预载章节回调：View 版只刷新离屏预载页，不更新当前显示
            success?.invoke()
            return
        }
        if (!engine.hasLaidOutPages) {
            // 章节尚未挂载或尚未排出任何页面
            val msg = engine.engineMessage
            if (msg != null) {
                _uiState.update { it.copy(isLoading = false, error = msg) }
                scheduleContentAutoRetry(msg)
            }
            success?.invoke()
            return
        }
        val pageIndex = engine.currentPageIndex
        if (pageIndex < 0) {
            // 流式排版尚未到达阅读位置：保持现状（加载中/旧页），
            // 等待包含 durChapterPos 的页面排出，禁止回退第 0 页（章节首页闪现）
            success?.invoke()
            return
        }
        val page = engine.currentPage()
        if (page != null) {
            _uiState.update {
                it.copy(
                    page = page,
                    pageVersion = it.pageVersion + 1,
                    chapterTitle = page.title,
                    pageIndex = pageIndex,
                    pageCount = engine.currentChapterPageSize,
                    chapterIndex = engine.currentChapterIndex,
                    chapterSize = engine.chapterSize,
                    readProgress = page.readProgress,
                    isLoading = false,
                    error = null,
                )
            }
            updateTipInfo()
            // 会话预热（切片 1）：**首章出页之后**再预热当前会话书的目录/书签/
            // 笔记（目录页读它即可首帧完整）。放在出页之后是为了不与用户正在
            // 等待的首屏分页抢 I/O（宿主"相邻章等当前章装载完成"同一条教训）；
            // 幂等启动，退出阅读（本 VM 销毁）或换书时由 stop 收尾。
            loadedBookUrl?.let { ReaderSessionCache.start(it) }
            // 阅读活动重置周期备份计时（宿主 startBackupJob 同位）
            restartProgressBackupTimer()
        }
        success?.invoke()
    }

    override fun onPageChanged() {
        upContent()
    }

    override fun onContentLoadFinish() {
        upContent()
        // 新会话首次内容就绪：触发进书同步（一次性；宿主 loadDataCompleted 尾部位）
        if (syncGate.consumeEntrySync()) {
            engine.syncCloudProgress(ReaderSyncTrigger.BookEntered)
        }
    }

    /** 排版异常（如内容为空、测量失败）：显示错误而不是停留在加载中。 */
    override fun onLayoutException(e: Throwable) {
        _uiState.update {
            it.copy(
                isLoading = false,
                error = "排版失败：${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    override fun onNotifyBookChanged() {
        engine.sessionBook?.let { book ->
            loadedBookUrl = book.bookUrl
            syncBookState(book)
            upContent()
        }
    }

    override fun onCloudProgressNewer(progress: ReaderCloudProgress) {
        _uiState.update { it.copy(cloudProgressPrompt = progress) }
    }

    override fun onCleared() {
        super.onCleared()
        stopAutoPlay()
        progressBackupJob?.cancel()
        headerClockJob?.cancel()
        unregisterNetworkWatcher()
        // 会话缓存随阅读条目一起退场（本 VM 按导航条目作用域：目录/换源压栈时
        // 条目仍在、缓存仍在；条目被 pop/替换时清理订阅，不常驻）
        loadedBookUrl?.let { ReaderSessionCache.stop(it) }
        if (engine.isRegistered(this)) {
            // 落库阅读进度（更新 durChapterTime，书架按最后阅读排序据此置顶）
            engine.saveReadingProgress()
            engine.unregister(this)
        }
    }

    // ==================== 云端进度同步（宿主同步阅读进度/同步增强迁移位）====================

    /** Activity 是否处于 RESUMED（宿主 readerResumeState 同位：防卸载补发与真实 ON_PAUSE 双触发）。 */
    private var activityResumedMark = false

    /** Activity 级恢复（ON_RESUME）：引擎应用 Web 暂存进度；注册网络监听。 */
    fun onActivityResumed() {
        activityResumedMark = true
        engine.syncCloudProgress(ReaderSyncTrigger.ReaderResumed)
        registerNetworkWatcher()
        startHeaderClock()
    }

    /** Activity 级暂停（ON_PAUSE）：取消周期备份、同步/上传进度、关初始窗口、停网络监听。 */
    fun onActivityPaused() {
        activityResumedMark = false
        progressBackupJob?.cancel()
        headerClockJob?.cancel()
        engine.syncCloudProgress(ReaderSyncTrigger.ReaderPaused)
        syncGate.onPaused()
        unregisterNetworkWatcher()
    }

    /**
     * 阅读组合卸载（应用内退出阅读/去目录/换源均触发；宿主 MainNavGraph
     * onDispose→pauseReader 同形）。Activity 仍在 RESUMED 态时补一次暂停
     * 同步（上传进度）；真实 ON_PAUSE 已处理过则幂等跳过。
     */
    fun onReaderDisposed() {
        if (activityResumedMark) onActivityPaused()
    }

    /** 用户确认恢复云端进度。 */
    fun confirmCloudProgress() {
        _uiState.value.cloudProgressPrompt?.let { prompt ->
            _uiState.update { it.copy(cloudProgressPrompt = null) }
            engine.applyCloudProgress(prompt)
        }
    }

    /**
     * 用户选择以本设备进度覆盖云端（弹框第三动作）：仅提示在场时可调；
     * 上传后云端与本设备一致，后续进书不再提示冲突。
     */
    fun coverCloudProgress() {
        if (_uiState.value.cloudProgressPrompt == null) return
        _uiState.update { it.copy(cloudProgressPrompt = null) }
        engine.coverCloudProgress()
    }

    /** 用户放弃恢复云端进度（保留本地进度）。 */
    fun dismissCloudProgress() {
        _uiState.update { it.copy(cloudProgressPrompt = null) }
    }

    /** 周期进度备份计时（宿主 startBackupJob 同位：阅读活动重置 5 分钟计时）。 */
    private fun restartProgressBackupTimer() {
        progressBackupJob?.cancel()
        progressBackupJob = viewModelScope.launch(Dispatchers.IO) {
            delay(PROGRESS_BACKUP_INTERVAL_MS)
            engine.syncCloudProgress(ReaderSyncTrigger.BackupTimer)
        }
    }

    /** 网络恢复监听（宿主 NetworkChangedListener 同位；minSdk 26 恒走 NetworkCallback）。 */
    private fun registerNetworkWatcher() {
        if (networkWatcher != null) return
        val cm = getApplication<Application>()
            .getSystemService(ConnectivityManager::class.java) ?: return
        val watcher = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onNetworkRecovered()
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                // Wi-Fi 重连窗口内 onAvailable 早于实际可通（capability 已
                // 上报但探测未过）——VALIDATED 边沿是「真正能上网」的补试
                // 时机；单次连接周期至多各触发一次，防重由动作层承担
                if (networkValidationEdge.onCapabilities(
                        networkCapabilities.hasCapability(
                            NetworkCapabilities.NET_CAPABILITY_VALIDATED
                        )
                    )
                ) {
                    onNetworkRecovered()
                }
            }

            override fun onLost(network: Network) {
                networkValidationEdge.onLost()
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(watcher) }
            .onFailure { return }
        networkWatcher = watcher
    }

    private fun unregisterNetworkWatcher() {
        val watcher = networkWatcher ?: return
        networkWatcher = null
        runCatching {
            getApplication<Application>()
                .getSystemService(ConnectivityManager::class.java)
                ?.unregisterNetworkCallback(watcher)
        }
    }

    /**
     * 网络恢复事件（onAvailable / VALIDATED 边沿双路）：进度同步沿用
     * 既有 gate；内容自愈按失败态判定动作（[ReaderRecoveryPolicy]），
     * 双路触发的防重——同步本身幂等（拉取+比较），自愈受
     * [RECOVERY_MIN_INTERVAL_MS] 同目标防抖约束。
     */
    private fun onNetworkRecovered() {
        if (syncGate.allowNetworkSync()) {
            engine.syncCloudProgress(ReaderSyncTrigger.NetworkAvailable)
        }
        attemptNetworkRecovery()
    }

    /**
     * 网络恢复内容自愈：仅失败态动作（判定独立于 [ReaderSyncGate]——
     * gate 只约束进度同步语义，自愈由失败态自身门控）；同一目标
     * 15s 内不重复，失败后等下一次网络恢复事件，不设总次数上限。
     * 防抖拒绝不丢弃：改为窗口到期补试一次（最早在途的补试生效）；
     * 恢复动作统一经 viewModelScope 派发主线程执行，网络回调线程只做判定。
     */
    private fun attemptNetworkRecovery() {
        val state = _uiState.value
        val action = ReaderRecoveryPolicy.evaluate(
            error = state.error,
            currentChapterDownloadFailed = engine.currentChapterDownloadFailed,
            isLocalBook = state.isLocalBook,
        )
        if (action == ReaderRecoveryAction.None) return
        val bookUrl = loadedBookUrl ?: state.bookUrl
        if (bookUrl.isEmpty()) return
        val chapterIndex =
            if (action == ReaderRecoveryAction.Reattach) -1 else engine.currentChapterIndex
        val key = bookUrl to chapterIndex
        val now = SystemClock.elapsedRealtime()
        if (key == lastRecoveryKey) {
            val sinceLast = now - lastRecoveryAt
            if (sinceLast < RECOVERY_MIN_INTERVAL_MS) {
                // 防抖拒绝不丢弃：VALIDATED 边沿常晚于 onAvailable 数秒，先到的
                // 尝试多半在探测未过时失败，这条晚到事件才是「网络真正可用」的
                // 补试时机——改为窗口到期补试一次（15s 最低刷新间隔不变）
                scheduleDeferredRecovery(RECOVERY_MIN_INTERVAL_MS - sinceLast)
                return
            }
        }
        lastRecoveryKey = key
        lastRecoveryAt = now
        Log.i(RECOVERY_LOG_TAG, "网络恢复自愈：$action")
        // 动作统一派发主线程（attach 前置块会改 attachJob/autoPlayJob，
        // 网络回调线程只做判定——CM 回调线程直调存在竞态）
        viewModelScope.launch {
            when (action) {
                ReaderRecoveryAction.RefreshChapter -> refreshChapter()
                ReaderRecoveryAction.Reattach -> attach(bookUrl)
                ReaderRecoveryAction.None -> Unit
            }
        }
    }

    private fun scheduleDeferredRecovery(delayMillis: Long) {
        if (deferredRecoveryJob?.isActive == true) return
        deferredRecoveryJob = viewModelScope.launch {
            delay(delayMillis)
            attemptNetworkRecovery()
        }
    }
}

/** 缓存全部剩余章节的标记值。 */
const val CACHE_ALL = -1

/**
 * 字重域：0 常规 / 1 粗体 / 2 细体 / 100..900 自定义（宿主同构）。
 * 顶层纯函数便于单测（VM 为 AndroidViewModel，JVM 测试不实例化）。
 */
internal fun coerceWeight(value: Int): Int = when (value) {
    in 0..2 -> value
    else -> value.coerceIn(100, 900)
}

/** 等待阅读区尺寸就绪的超时（毫秒）。 */
internal const val VIEW_SIZE_TIMEOUT_MS = 2000L

/** 快速连续调参的重排合并窗口（毫秒）。 */
internal const val RELAYOUT_DEBOUNCE_MS = 200L

/** 周期进度备份间隔（毫秒），宿主 startBackupJob 同值。 */
internal const val PROGRESS_BACKUP_INTERVAL_MS = 5 * 60 * 1000L

/** 网络自愈同目标最小间隔（毫秒）：Wi-Fi 抖动时约束墨水屏刷新成本。 */
internal const val RECOVERY_MIN_INTERVAL_MS = 15_000L

/** 网络自愈链路 logcat tag（release 也可观测，真机联调用）。 */
internal const val RECOVERY_LOG_TAG = "EInkRecovery"

/** 书首/书末边界提示的节流窗口（毫秒），宿主 boundaryMessageIntervalMillis 同值。 */
internal const val BOUNDARY_MESSAGE_INTERVAL_MS = 1_500L

/** 自动翻页间隔可调区间（秒），与宿主 autoReadSpeed（默认 10）一致。 */
internal const val DEFAULT_AUTO_INTERVAL_SEC = 10
internal const val MIN_AUTO_INTERVAL_SEC = 1
internal const val MAX_AUTO_INTERVAL_SEC = 120

/**
 * 自动翻页单页时长（毫秒）：配置时长按当页内容填充比缩放（契约
 * contentFillRatio，满页 = 1 即配置时长），1 秒下限——短页无下限会造成
 * 墨水屏高频整刷；下限即配置区间 [MIN_AUTO_INTERVAL_SEC]。
 */
internal fun autoPageDurationMillis(intervalSec: Int, contentFillRatio: Float): Long {
    val baseMillis = intervalSec.coerceIn(MIN_AUTO_INTERVAL_SEC, MAX_AUTO_INTERVAL_SEC) * 1000L
    val scaled = baseMillis * contentFillRatio.coerceIn(0f, 1f)
    return scaled.toLong().coerceAtLeast(MIN_AUTO_INTERVAL_SEC * 1000L)
}

/** 字距档位滑条的实际步进（实际字距 = 步进索引 × [LETTER_SPACING_STEP]）。 */
internal const val LETTER_SPACING_STEP = 0.05f

/** 次行缩放档位滑条的实际步进（实际缩放 = 步进索引 × [SEGMENT_SCALE_STEP]）。 */
internal const val SEGMENT_SCALE_STEP = 0.1f

/**
 * 当前时刻到下一分钟边界的延迟（页眉时钟对齐用）：整分时刻不零延迟
 * （避免同分钟连刷两次），时钟回拨/异常输入钳制在 (0, 60s]。
 */
internal fun millisUntilNextMinute(nowMillis: Long): Long {
    val nextMinute = (nowMillis / 60_000L + 1L) * 60_000L
    return (nextMinute - nowMillis).coerceIn(1L, 60_000L)
}
