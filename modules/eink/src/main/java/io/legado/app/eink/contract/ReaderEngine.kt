package io.legado.app.eink.contract

import android.graphics.Typeface
import androidx.compose.runtime.Stable


/**
 * 阅读会话书籍的展示快照。
 *
 * 宿主实现义务：字段从宿主阅读引擎当前持有的书籍实体即时读取；
 * [isInBookshelf] 为 false 表示书籍以「未加书架的隐藏行」存在（引擎仍可
 * 为其写入进度与目录缓存）。快照每次访问重新构造，不要求缓存。
 */
interface ReaderBookSnapshot {
    /** 书籍在引擎侧的不透明身份，回传给端口方法使用。 */
    val handle: BookHandle

    /** 书籍唯一键（进度写回、书架操作、界面刷新的匹配键）。 */
    val bookUrl: String

    /** 书名（阅读菜单/页眉展示）。 */
    val name: String

    /** 原始作者（未经书源规则清洗）。 */
    val author: String

    /** true = 本地导入书（无书源，不联网拉取目录/正文）。 */
    val isLocal: Boolean

    /** true = 已加入书架；false = 未加书架的隐藏行。 */
    val isInBookshelf: Boolean
}

/**
 * 页眉/页脚的可见性判定结果。
 *
 * 宿主实现义务：按自己的阅读界面规则计算（如状态栏隐藏联动、页眉页脚
 * 显示模式）。模块只消费结果，不开放设置。
 */
data class ReaderHeaderFooterVisibility(
    /** true = 显示页眉（左侧时钟 + 右侧电量）。 */
    val headerVisible: Boolean,

    /** true = 显示页脚（章节标题 + 页数进度）。 */
    val footerVisible: Boolean,
)

/**
 * 页眉/页脚槽位的视觉形态（完整模式 ReaderTipVisual 的契约镜像，两端同构）。
 */
enum class ReaderTipVisual {
    TEXT,
    BATTERY_OUTER,
    BATTERY_INNER,
    BATTERY_ICON,
    ARROW,
}

/**
 * 模板图形占位符在槽位文案里的落点：[at] 是字符下标（图形画在该下标之前），
 * [visual] 是电池样式——[ReaderTipVisual.BATTERY_OUTER]（电量：图标 + 外侧
 * 数字）、[ReaderTipVisual.BATTERY_INNER]（电量内显）、[ReaderTipVisual.
 * BATTERY_ICON]（仅电量图标）。解析产物按 [at] 升序。
 */
@Stable
data class ReaderTipInlineGraphic(
    val at: Int,
    val visual: ReaderTipVisual,
)

/**
 * 页眉/页脚单个槽位的最终渲染模型（完整模式槽位配置解析产物）。
 *
 * [text] 是槽位文本：文本型槽位为格式化结果；电量图形槽位为空串；时间+
 * 图形电量为时间文本；箭头为章节标题。空串仅对 [ReaderTipVisual.TEXT]
 * 表示不绘制，图形型槽位仍会绘制自身（如空章节标题时的箭头）。模块按
 * [visual] 与 [batteryPercent] 使用本地绘制代码复现完整模式图形。
 *
 * [inlineGraphics] 是 [text] 内嵌图形电池的落点与样式（只伴随
 * [ReaderTipVisual.TEXT] 出现）：自定义模板里 `{Battery}` / `{BatteryInside}` /
 * `{BatteryIcon}` 的解析产物，图标画法与同名槽位类型同款；只有图形的模板
 * 文案为空，照样绘制。
 */
@Stable
data class ReaderTipSlot(
    val text: String,
    val visual: ReaderTipVisual = ReaderTipVisual.TEXT,
    val batteryPercent: Int = 0,
    val inlineGraphics: List<ReaderTipInlineGraphic> = emptyList(),
)

/**
 * 页眉/页脚六槽的解析结果；null = 该槽不绘制（未配置、重复项或解析为空文本）。
 */
@Stable
data class ReaderTipSlots(
    val headerLeft: ReaderTipSlot?,
    val headerMiddle: ReaderTipSlot?,
    val headerRight: ReaderTipSlot?,
    val footerLeft: ReaderTipSlot?,
    val footerMiddle: ReaderTipSlot?,
    val footerRight: ReaderTipSlot?,
)

/**
 * [ReaderEngine.prepareBookData] 的结果。
 *
 * 宿主实现义务：方法本身不得抛异常，一切失败经本类型返回；
 * [cause] 用于模块侧错误文案。
 */
sealed interface ReaderPrepareResult {
    /** 前置数据齐备（书籍详情与目录均就绪或已入库）。 */
    data object Success : ReaderPrepareResult

    /** 书籍没有可用书源（本地书损坏、书源已删除等）。 */
    data object NoSource : ReaderPrepareResult

    /** 拉取书籍详情（书名/作者/目录地址）失败。 */
    data class BookInfoFailure(
        /** 失败原因（模块错误文案用）。 */
        val cause: Throwable,
    ) : ReaderPrepareResult

    /** 拉取或入库目录失败。 */
    data class TocFailure(
        /** 失败原因（模块错误文案用）。 */
        val cause: Throwable,
    ) : ReaderPrepareResult
}

/**
 * 章节缓存启动的结果（0.8.0 起取代三态 Boolean?）。
 *
 * 阅读页（[ReaderEngine.startCache]，会话定位）与目录页
 * （[TocEngine.startCache]，0.8.6 起按 bookUrl 定位）共用本类型：
 * 三分支语义对齐，模块侧文案也共用。
 */
sealed interface StartCacheResult {

    /** 已启动缓存下载（模块提示「开始缓存章节」）。 */
    data object Started : StartCacheResult

    /** 无会话书、章节表为空或起点越界——无操作（模块静默）。 */
    data object NothingToCache : StartCacheResult

    /** 本地书无需缓存（模块提示本地书不缓存）。 */
    data object LocalBook : StartCacheResult
}

/**
 * [ReaderEngine.addSessionBookToShelf] / [ReaderEngine.removeSessionBookFromShelf]
 * 的结果（0.8.0 起取代三态 Boolean?）。
 */
sealed interface SessionShelfOpResult {

    /** 落库成功。 */
    data object Success : SessionShelfOpResult

    /** 不适用（无会话书，或书架状态已是目标态）——等效完成，不提示失败。 */
    data object NotApplicable : SessionShelfOpResult

    /** 保存失败（[cause] 供宿主日志与模块文案，可空）。 */
    data class Failure(val cause: Throwable? = null) : SessionShelfOpResult
}

/**
 * 云端进度同步触发时机。同一同步核心按触发点套不同门槛，矩阵复刻宿主
 * 「同步阅读进度 / 同步增强」两设置的行为（`ReadBookViewModel` /
 * `ReadBookLoadDelegate` 文字阅读器路径为基准）：
 *
 * | 触发点            | 主开关关   | 主开关开·Plus 关                | 主开关开·Plus 开                       |
 * |------------------|-----------|--------------------------------|---------------------------------------|
 * | BookEntered      | 无操作     | 静默拉取：云端超前且章节有效→应用  | 云端超前→确认回调；缺失/本地超前→上传；相等→无 |
 * | ReaderPaused     | 仅自动备份 | 上传 + 自动备份                 | 双向（云端超前则放弃）+ 自动备份          |
 * | ReaderResumed    | 应用 Web 服务暂存进度（无开关 gate）           | 同左                                   |
 * | NetworkAvailable | 无操作     | 无操作                          | 双向（云端超前→确认回调；否则上传）        |
 * | BackupTimer      | 仅自动备份（上传被主开关拦下）                  | 上传 + 自动备份                         |
 *
 * 模块按生命周期节点触发；宿主在引擎侧执行全部判定与网络 IO。
 *
 * 注：矩阵描述的是宿主设置的通用语义。本仓 eink 实现为「一键全开」
 * （2026-09-12 定案）——宿主「同步增强」子键恒视为开、仅主开关生效
 * （见 bridge/ReaderProgressSyncer）；其它宿主可自选档位。
 */
enum class ReaderSyncTrigger {
    /** 进书装载完成（宿主 loadDataCompleted 尾部同步位）。 */
    BookEntered,

    /** 阅读页 Activity 级暂停：息屏 / 退后台 / 离开任务。 */
    ReaderPaused,

    /** 阅读页 Activity 级恢复：先应用 Web 服务暂存的热进度。 */
    ReaderResumed,

    /** 网络恢复（宿主 onNetworkChanged 位；模块侧已滤初始装载窗口）。 */
    NetworkAvailable,

    /** 周期进度备份计时到期（宿主 5 分钟自动任务；由阅读活动重置）。 */
    BackupTimer,
}

/**
 * 云端进度恢复所需的最小快照。宿主判定「云端比本地新」后经
 * [ReaderEngineCallback.onCloudProgressNewer] 通知模块；用户确认后模块经
 * [ReaderEngine.applyCloudProgress] 回传同值应用。
 */
data class ReaderCloudProgress(
    /** 目标章节下标（0-based）。 */
    val chapterIndex: Int,
    /** 章内字符位置。 */
    val chapterPos: Int,
)

/**
 * 当前会话书源的能力信息（书源信息行/登录与购买入口门控）。
 *
 * 宿主实现义务：从会话书源实体即时读取；无会话或本地书返回 null。
 */
data class ReaderSourceInfo(
    /** 书源地址（登录入口 [BookSourceEngine.openSourceLogin] 的回传键）。 */
    val url: String,
    /** 书源显示名。 */
    val name: String,
    /** 是否配置了登录地址。 */
    val hasLogin: Boolean,
    /** 是否配置了章节付费动作（正文规则 payAction）。 */
    val hasPayAction: Boolean,
)

/**
 * 阅读引擎 → 模块的事件回调。
 *
 * 宿主实现义务：把宿主阅读引擎的状态推送转发到当前注册的回调
 * （[ReaderEngine.register]/[ReaderEngine.unregister] 管理）。无注册者时
 * 事件直接丢弃，不得缓存重放。回调线程不限定，模块侧自行切主线程。
 *
 * 典型事件时序（打开书籍）：
 * ```text
 * loadBook → 引擎装载
 *   onLoadChapterList(book)          目录就绪
 *   onContentUpdated(0, true, …)     首章正文排版完成
 *   onContentLoadFinish()            加载流程结束
 * 翻页/跳章 → onPageChanged()        页内位置变化
 * 调参 relayout → onContentUpdated(0, false, …)
 * 引擎异常 → onLayoutException(e)
 * 记录被替换 → onNotifyBookChanged()
 * ```
 */
interface ReaderEngineCallback {

    /** 宿主请求展示阅读菜单（如引擎内部的呼出菜单时机）。 */
    fun onRequestShowMenu()

    /** 目录列表加载/更新完成（进入阅读、追更换目录后）。 */
    fun onLoadChapterList(book: ReaderBookSnapshot)

    /**
     * 当前章节正文就绪（首载、翻章、重排后均触发）。
     *
     * @param relativePosition 内容相对视口的滚动位置（0 = 顶部），
     *   宿主无对应概念时传 0。
     * @param resetPageOffset true = 本次内容是全新章节，页内位置应重置。
     * @param success 宿主完成自身收尾后调用的通知（无则传 null）。
     */
    fun onContentUpdated(relativePosition: Int, resetPageOffset: Boolean, success: (() -> Unit)?)

    /** 页内位置变化（翻页、跳页——进度条与页码刷新）。 */
    fun onPageChanged()

    /** 内容加载流程结束（成功与否都触发，加载态收起用）。 */
    fun onContentLoadFinish()

    /** 排版引擎抛出异常（模块展示错误文案并中止当前章渲染）。 */
    fun onLayoutException(e: Throwable)

    /** 书籍记录被引擎侧变更（换源、重定向替换），模块应刷新书籍展示。 */
    fun onNotifyBookChanged()

    /**
     * 云端进度比本地新（章节下标或章内位置超前），等待用户确认恢复。
     * 确认动作经 [ReaderEngine.applyCloudProgress] 回传；用户放弃则不调，
     * 本地进度保持。默认实现 = 丢弃（宿主不支持同步确认时云端进度不应用，
     * 属诚实降级：不弹框、不覆盖本地）。
     */
    fun onCloudProgressNewer(progress: ReaderCloudProgress) {}
}

/**
 * 阅读器端口：宿主阅读引擎（会话状态机 + 排版引擎）面向模块的转发面。
 *
 * 阅读主流程：
 * ```text
 * 打开书籍
 *  └─ resolveBook(bookUrl) ─► prepareBookData(handle)
 *        ├─ Success ──► loadBook(handle)      常规装载（复用进度缓存）
 *        └─ NoSource / BookInfoFailure / TocFailure ──► 错误态
 * 首帧布局 ─► updateViewSize(w, h) ─► 引擎排版
 *        └─ onContentUpdated ─► currentPage() ─► 模块画布绘制
 *
 * 翻页 nextPage/prevPage/skipToPage/nextChapter/prevChapter
 *        └─ onPageChanged ─► 页码/进度刷新
 * 调参 applyStyle(style) ─► 持久化 + 刷新画笔 ─► relayout()
 *        └─ onContentUpdated ─► 新页快照
 * 换源/重定向替换后 ─► reloadBook(handle)     全量重建会话
 * 离开阅读 ─► saveReadingProgress() + unregister(callback)
 * 云端进度同步 ─► syncCloudProgress(trigger) ─► 云端超前 ─► onCloudProgressNewer
 *                                          ├─► 用户确认 ─► applyCloudProgress
 *                                          └─► 用户以本设备为准 ─► coverCloudProgress
 * ```
 *
 * 职责边界：模块阅读页 VM 保留全部界面编排（菜单状态、翻页交互、调参
 * 防抖、自动翻页定时、电量/时钟刷新）；宿主实现负责书籍会话的装载与
 * 进度落库、正文/目录的网络管线、排版与分页、章节缓存。
 *
 * 实现纪律：
 *  - 排版参数经 [applyStyle]/[currentStyle] 以 [ReaderTextStyle] 快照
 *    读写（可空扩展字段为 null 时宿主不写对应键），宿主把它映射为
 *    自己的排版配置并持久化；
 *  - 排版产物（页内容）经宿主映射为 [ReaderPageSnapshot] 供
 *    [currentPage] 返回——坐标是宿主排版引擎的测量结果，模块画布按
 *    同值绘制；
 *  - suspend 方法在调用方提供的协程上下文执行，宿主内部自行调度 IO；
 *  - 非 suspend 的会话/翻页/排版方法在主线程调用，宿主实现应保持
 *    同步快速返回（重活内部转异步，完成后经回调推送）。
 */
interface ReaderEngine {

    // ---- 回调注册与进度持久化 ----

    /** 注册事件回调（阅读页 VM 构造期调用；重复注册以后注册者为准）。 */
    fun register(callback: ReaderEngineCallback)

    /** 注销回调（阅读页 VM onCleared 调用）。 */
    fun unregister(callback: ReaderEngineCallback)

    /** 当前注册的回调是否仍是 [callback]（VM onCleared 前的竞态判断）。 */
    fun isRegistered(callback: ReaderEngineCallback): Boolean

    /**
     * 将当前会话阅读进度落库（章节下标、页内位置、章节标题、阅读时间）。
     * 模块在章节切换、VM 销毁等时机调用；宿主应同步更新书籍记录的
     * 「最近阅读时间」，它是书架排序依据。
     */
    fun saveReadingProgress()

    // ---- 云端进度同步（可选能力，默认实现 = 不支持）----

    /**
     * 云端进度同步入口。模块在阅读页生命周期节点按 [ReaderSyncTrigger]
     * 触发；宿主按自身「同步阅读进度 / 同步增强」设置与
     * [ReaderSyncTrigger] KDoc 的门槛矩阵执行：拉取后引擎侧应用时界面经
     * 既有的内容更新回调刷新；云端超前需确认时经
     * [ReaderEngineCallback.onCloudProgressNewer] 通知模块。
     *
     * 非 suspend、主线程调用，宿主内部自行转异步；同步行为对调用方静默
     * （失败仅入宿主日志，无 toast——与宿主自动路径一致）。
     * 默认实现 = 宿主不支持（无同步行为；本地进度落库不受影响）。
     */
    fun syncCloudProgress(trigger: ReaderSyncTrigger) {}

    /**
     * 用户确认恢复云端进度（[ReaderEngineCallback.onCloudProgressNewer]
     * 的确认动作）：宿主把会话进度应用到目标章节位置并触发内容重载。
     * 默认无实现。
     */
    fun applyCloudProgress(progress: ReaderCloudProgress) {}

    /**
     * 用户选择以本设备进度覆盖云端（[ReaderEngineCallback.
     * onCloudProgressNewer] 弹框的「以本设备为准」动作）：宿主无条件
     * 上传当前会话进度、不与云端比较（宿主「覆盖云端进度」菜单同义），
     * 成功后云端与本设备一致、冲突态自然消除。
     *
     * 非 suspend、主线程调用，宿主内部自行转异步；与 [syncCloudProgress]
     * 一致对调用方静默（失败仅入宿主日志——失败时云端仍超前，下次进书
     * 会再次提示，无静默丢失）。默认无实现。
     */
    fun coverCloudProgress() {}

    // ---- 会话只读状态 ----

    /** 当前会话书籍快照（无会话返回 null）。 */
    val sessionBook: ReaderBookSnapshot?

    /**
     * 引擎当前持有书籍的 bookUrl。换源/重定向替换记录后它与导航参数
     * 可能不同——模块以本值为准刷新界面。
     */
    val sessionBookUrl: String?

    /** 当前书籍的章节总数（未装载目录时 0）。 */
    val chapterSize: Int

    /** 当前阅读章节下标（0-based）。 */
    val currentChapterIndex: Int

    /** 当前章节内页序（0-based；未排版时 0）。 */
    val currentPageIndex: Int

    /** 引擎错误消息（null = 无；模块经 [clearEngineMessage] 清除）。 */
    val engineMessage: String?

    /** 当前章节是否已完成排版且产出页面（false 时模块显示加载/错误态）。 */
    val hasLaidOutPages: Boolean

    /**
     * 当前章最近一次正文下载尝试失败且尚未成功（宿主 downloadFailChapters
     * 信号）。「获取正文失败」类下载失败文案会被当正文排版成页（非
     * error 态），模块侧凭本信号识别失败页。默认 false：旧宿主无此
     * 信号，诚实降级为网络恢复不自愈。
     */
    val currentChapterDownloadFailed: Boolean get() = false

    /** 当前章节总页数（未排版时 0）。 */
    val currentChapterPageSize: Int

    /** 当前页快照（排版未就绪返回 null）。 */
    fun currentPage(): ReaderPageSnapshot?

    // ---- 会话控制 ----

    /**
     * 装载书籍到阅读会话：读取进度与目录缓存，触发首章排版。
     * 用于常规打开（模块已在装载前调 [prepareBookData] 补齐数据）。
     */
    fun loadBook(book: BookHandle)

    /**
     * 全量重载书籍（引擎内会话数据作废重建）：书籍记录被替换或内容
     * 变更后使用（换源、目录重定向）。与 [loadBook] 的区别在于不复用
     * 引擎内旧状态。
     */
    fun reloadBook(book: BookHandle)

    /** 同步会话书籍的书架标记（加架/移出后调用）。 */
    fun setInBookshelf(value: Boolean)

    /** 清除 [engineMessage]。 */
    fun clearEngineMessage()

    /**
     * 装载当前章节内容（进度/目录缓存就绪后的首次正文加载）。
     * 宿主实现应优先装载当前章、完成后再装载相邻章——阅读页首屏只等
     * 当前章，弱设备上三章并发装载会互相抢占拖慢首屏。
     */
    fun loadContent(resetPageOffset: Boolean)

    /** 跳转并装载指定章节。 */
    fun loadContent(chapterIndex: Int, resetPageOffset: Boolean)

    /**
     * 联网检查目录更新（追更场景）。宿主实现应含门槛与限频（如同一
     * 短时间窗口内只真正检查一次）；更新结果经
     * [ReaderEngineCallback.onLoadChapterList]/[onNotifyBookChanged] 推送。
     *
     * 静默规格（本仓参照实现口径，宿主门槛可自选、语义须一致）：
     *  - fire-and-forget：无返回值、无进度/结果回调。检查中、被限频跳过、
     *    无更新、检查失败四种结局都不产生任何界面反馈；
     *  - 限频窗口内重复调用直接跳过（本仓 10 分钟，锚定书籍记录的
     *    lastCheckTime）——阅读页每次进入都自动触发本方法，短时间内重进
     *      的第二次起是**被跳过**而不是「检查过没更新」；
     *  - 仅真正拉到新增章节才入库并推送（章数不变时不推）；
     *  - 检查挂在宿主进程级作用域，不随阅读页退出取消；完成时阅读回调
     *    已注销则结果丢弃（对齐 [ReaderEngineCallback] 无注册者语义），
     *    数据已入库，此后进入目录页自然取到新目录。
     *
     * 「检查中 / 已是最新」的用户可见反馈需要宿主另行提供状态通道，契约
     * 暂无——模块不得在触发处自造「正在检查更新」提示（限频跳过时即
     * 成为误导）。
     */
    fun refreshToc()

    /**
     * 按 bookUrl 解析阅读书籍：书架已有记录直接返回；未加书架的搜索书
     * 转为隐藏行入库（使进度与目录缓存可写）后返回。找不到返回 null。
     */
    suspend fun resolveBook(bookUrl: String): ReaderBookSnapshot?

    /**
     * 补齐阅读前置数据：网络书缺目录地址先拉详情；目录缺失或本地书
     * 变更时重新拉取目录并入库（含重定向替换书架记录）。不抛异常，
     * 失败经 [ReaderPrepareResult] 返回。
     *
     * [forceReloadToc] 为 true 时无视目录缺失判定，无条件重拉目录并
     * 入库（含目录缩短场景——入库经宿主 onChapterListUpdated，阅读
     * 进度章序越界随之被钳回新目录末章）。用于用户手动重试：保存的
     * 进度章序超出当前目录（书源删章/换源目录变短/目录规则变化）时，
     * 常规装载对「章节不存在」是死路，重拉目录是唯一的自愈通道。
     */
    suspend fun prepareBookData(
        book: BookHandle,
        forceReloadToc: Boolean = false,
    ): ReaderPrepareResult

    /**
     * 进书预取（书架点击 → 阅读页导航切换期间提前装载）：宿主在无活跃
     * 阅读回调时后台装载书籍会话与当前章内容，与导航并行；条件不满足
     * 时静默无操作，由阅读页常规装载兜底。默认无实现（宿主不支持时
     * 仅失去并行收益，行为不变）。
     */
    fun prefetchOpen(bookUrl: String) {}

    // ---- 翻页 ----

    /** 下一页（章尾自动进入下一章），无更多页返回 false。 */
    fun nextPage(): Boolean

    /** 上一页（章首自动回到上一章末页），无更多页返回 false。 */
    fun prevPage(): Boolean

    /** 跳转到当前章节指定页（0-based，越界由引擎钳制）。 */
    fun skipToPage(pageIndex: Int)

    /** 跳转到下一章，无下一章返回 false。 */
    fun nextChapter(): Boolean

    /** 跳转到上一章，无上一章返回 false。 */
    fun prevChapter(): Boolean

    /**
     * 会话内跳转到指定章节的章内字符位置（书签/笔记跳转用；区别于
     * [loadContent]——本方法保留页内落点，且先记录回跳锚点）。
     * 跳转即移动阅读位置（进度随后续保存时机落库）。
     * @return false = 无会话（调用方走无会话落进度路径）。
     */
    fun jumpToPosition(chapterIndex: Int, chapterPos: Int): Boolean

    /**
     * 自动翻页间隔（秒）。与宿主阅读引擎的自动阅读速度共用同一配置
     * （默认 10，有效范围 1..120），两模式调参互相同步。
     */
    val autoReadIntervalSec: Int

    /** 写入自动翻页间隔（秒）并持久化。 */
    suspend fun setAutoReadIntervalSec(value: Int)

    // ---- 章节操作 ----

    /**
     * 清除当前章内容缓存并重新加载（正文损坏/编码错乱时用户触发）。
     * 只作用于当前章正文，与追更检查（[refreshToc]）无关——阅读页菜单
     * 的「刷新」动作绑定本方法；目录更新由进书自动触发（[refreshToc]）。
     *
     * 宿主实现义务（对齐宿主菜单刷新 MenuRefreshDur 的 clearTextChapter
     * 语义）：触发即清内存章并使当前章既有分页产物失效——调用返回后
     * [hasLaidOutPages] 应为 false，直到新内容重排完成经
     * [ReaderEngineCallback.onContentUpdated] 推送。模块侧在触发时同步
     * 切入加载态（清页显示「加载数据中…」），若旧分页仍可命中会出现
     * 「加载提示一闪后旧正文回闪」的中间帧。
     */
    suspend fun refreshCurrentChapter()

    /**
     * 启动章节缓存下载（当前章起向后 [count] 章；[cacheAll] 为全本）。
     * 结果经 [StartCacheResult] 返回（0.8.0 起以显式分支取代三态 Boolean?）。
     */
    fun startCache(count: Int, cacheAll: Boolean): StartCacheResult

    /**
     * 将当前会话书籍加入书架（仅对未加书架的隐藏行有效）。
     * 结果经 [SessionShelfOpResult] 返回（0.8.0 起以显式分支取代三态 Boolean?）。
     */
    suspend fun addSessionBookToShelf(): SessionShelfOpResult

    /**
     * 将当前会话书籍移出书架（退回隐藏行，不物理删除）。
     * 结果经 [SessionShelfOpResult] 返回。
     */
    suspend fun removeSessionBookFromShelf(): SessionShelfOpResult

    // ---- 排版 ----

    /**
     * 系统栏/刘海的「忽略可见性」采样（px）。显隐动画期间恒定，
     * 是宿主避让策略的原始输入（与宿主完整模式同口径）。
     */
    data class ReaderSystemBarInsets(
        val statusBarTopPx: Int = 0,
        val navigationBarBottomPx: Int = 0,
        val cutoutLeftPx: Int = 0,
        val cutoutTopPx: Int = 0,
        val cutoutRightPx: Int = 0,
        val cutoutBottomPx: Int = 0,
    )

    /**
     * 排版内容边距（px）：系统栏/刘海避让值。画布保持全屏（系统栏
     * overlay 其上），该值并入分页器 contentPadding——与宿主完整模式
     * 「全屏画布 + 内容边距避让」同构，两套阅读界面的排版输入一致。
     */
    data class ReaderContentPadding(
        val left: Int = 0,
        val top: Int = 0,
        val right: Int = 0,
        val bottom: Int = 0,
    )

    /**
     * 解析排版内容边距：宿主用同一策略同一配置（hideStatusBar /
     * hideNavigationBar / paddingDisplayCutouts / 多窗）计算，模块只交
     * [ReaderSystemBarInsets] 采样与状态栏开关。策略单一事实源在宿主，
     * 配置演进模块零改动。默认实现返回全零（旧宿主语义：画布已在
     * 布局层避让，无需内容边距）。
     */
    fun resolveContentPadding(
        insets: ReaderSystemBarInsets,
        hideStatusBar: Boolean,
    ): ReaderContentPadding = ReaderContentPadding()

    /**
     * 上报阅读画布尺寸（px，全屏画布＝窗口尺寸，系统栏 overlay 其上、
     * 不缩画布）与其排版内容边距。首帧布局、旋转、边距变化时调用；
     * 宿主引擎在拿到真实尺寸前无法排版。
     */
    fun updateViewSize(
        width: Int,
        height: Int,
        contentPadding: ReaderContentPadding = ReaderContentPadding(),
    )

    /**
     * 排版视口是否已就绪。宿主引擎为进程级单例时视口跨会话保留，
     * 阅读页重进可跳过首帧尺寸等待直接排版；默认 false（视口只随
     * 界面生命周期存在），由阅读页常规等待兜底。
     */
    val isViewportReady: Boolean get() = false

    /**
     * 写入排版参数快照：映射到宿主排版配置各字段、持久化并刷新排版
     * 画笔。可空扩展字段为 null 时宿主不写对应键（部分写入语义）；
     * FollowBody 字体选择由宿主展开为正文当前有效字体。
     */
    fun applyStyle(style: ReaderTextStyle)

    /**
     * 排版参数协商目录：宿主逐参数声明可用性/值域/默认值/是否影响分页。
     * 返回 null = 宿主不支持协商（旧宿主），模块回落内置基线目录。
     */
    fun styleCatalog(): ReaderStyleCatalog? = null

    /**
     * 可枚举的字体文件列表（来自宿主配置的字体文件夹；无文件夹时宿主
     * 可回落其默认字体目录）。阻塞式文件夹枚举，宿主不保证内部切换
     * IO 调度器，调用方应在 IO 上下文调用。
     */
    suspend fun availableFonts(): List<ReaderFontOption> = emptyList()

    /** 设置字体文件夹（SAF tree uri 字符串）并持久化。 */
    suspend fun setFontFolder(uri: String) {}

    /**
     * 字体文件路径（[availableFonts] 项的 path，content:// uri 或文件路径）
     * → Typeface，字体选择列表逐项名称/示例预览用。加载失败或路径无效
     * 返回 null（调用方回落平台默认字体）。宿主负责加载与进程级缓存；
     * 阻塞式文件读取，调用方应在 IO 上下文调用。
     */
    suspend fun loadFontTypeface(path: String): Typeface? = null

    /** 从宿主排版配置读回当前参数快照。 */
    fun currentStyle(): ReaderTextStyle

    /**
     * 按当前参数重新排版（清空章节排版缓存，从当前进度重排）。
     * 模块在调参防抖合并后调用；宿主完成后经
     * [ReaderEngineCallback.onContentUpdated] 推送新页。
     */
    fun relayout()

    // ---- 高亮规则（可选能力，默认不支持）----

    /**
     * 高亮规则的数据端口（宿主可选能力）。null = 宿主不支持：模块不出现
     * 「高亮规则」入口——诚实降级，不以空实现冒充支持。
     *
     * 规则本体是宿主排版引擎的输入，分页时由宿主直接消费，不经排版参数面；
     * 模块经本端口做管理界面（列表、启停、排序、增删改、预设与导入导出），
     * 保存后宿主重排正文。
     */
    val highlightRules: ReaderHighlightRuleEngine? get() = null

    // ---- 图片动作 ----

    /**
     * 分派图片点击动作：[action] 为宿主图片选项 `click` 键的书源 JS、
     * [source] 为该图来源原样字符串（[ReaderImageSlot.action]/[ReaderImageSlot.source]
     * 透传）。模块在点按命中带动作脚本的图片槽位时调用（段评气泡 →
     * 书源 JS 调 `java.showBrowser` → 宿主弹 WebView 评论页是典型用法，
     * 弹窗高度遵循宿主段评弹窗设置）。
     *
     * 脚本求值、宿主「点击图片方式」设置语义与弹层展示全部在宿主侧
     * 完成（Rhino 与书源上下文不跨桥）；主线程调用，宿主内部转异步。
     *
     * 默认实现 = 无操作——旧宿主上点按图片无任何响应（属诚实降级：
     * 槽位已带 action 但宿主不执行）。默认宿主可见的现象与完整模式
     * 「点击图片方式 = 禁用」一致。
     */
    fun dispatchImageAction(action: String, source: String) {}

    // ---- 页内注释（书内链接就地展示，可选能力，默认不支持）----

    /** [ReaderEngine.loadInPageNote] 的结果（三态，禁用 nullable）。 */
    sealed interface ReaderInPageNoteResult {

        /**
         * 目标可定位且有可展示的注释正文（宿主已按自身长度上限判定，超限
         * 的不归此分支）。[chapterIndex]/[chapterPos] 供「跳转到注释位置」
         * 经 [jumpToPosition] 使用。
         */
        data class Shown(
            val text: String,
            val chapterIndex: Int,
            val chapterPos: Int,
        ) : ReaderInPageNoteResult

        /**
         * 目标可定位但无可展示正文（指向标题/整章、正文为图或超过宿主长度
         * 上限）——调用方按跳转处理。
         */
        data class JumpOnly(val chapterIndex: Int, val chapterPos: Int) : ReaderInPageNoteResult

        /** 目标无法定位（非书内链接、锚点缺失、无会话）——调用方不响应，与无此能力一致。 */
        data object NotFound : ReaderInPageNoteResult
    }

    /**
     * 解析书内链接并取注释正文：[link] 为 [ReaderPageLine.links] /
     * [ReaderImageSlot.link] 透传的链接串原样回传。
     *
     * suspend：在调用方协程上下文执行，宿主内部自行调度 IO（目标章节正文
     * 可能需现读现处理），不抛异常。
     *
     * 默认实现 = [ReaderInPageNoteResult.NotFound]——旧宿主上点按书内链接
     * 无响应（诚实降级：快照已带链接但宿主不解析）。
     */
    suspend fun loadInPageNote(link: String): ReaderInPageNoteResult =
        ReaderInPageNoteResult.NotFound

    // ---- 会话书源信息（可选能力，默认无）----

    /**
     * 当前会话书源的能力信息（名称/登录/付费）：书源信息行与登录入口
     * 的数据源。无会话、本地书或宿主不支持返回 null（信息行随之不
     * 渲染书源段，属诚实降级）。组合期读取：菜单展开/书籍变更的重组
     * 都会重读。
     */
    fun sessionSourceInfo(): ReaderSourceInfo? = null

    // ---- 章节付费（可选能力，默认不支持）----

    /**
     * 章节付费动作执行结果（[ReaderEngine.requestChapterPay] 的返回值）。
     */
    sealed interface ReaderPayResult {

        /** payAction 求值返回付费页 URL，宿主已打开付费页面（墨水屏宿主
         *  以全屏浏览器弹框呈现）；用户完成购买返回后自行触发
         *  [refreshCurrentChapter] 或重进章节见新内容。 */
        data object PayPageOpened : ReaderPayResult

        /** payAction 求值返回成功，宿主已清当前章缓存并刷新目录与当前章
         *  正文（内容更新经既有内容回调推送，模块无需再触发刷新）。 */
        data object ChapterRefreshed : ReaderPayResult

        /** 执行失败（无会话/无书源/无付费动作/求值异常），[cause] 供模块
         *  错误文案。 */
        data class Failed(val cause: Throwable) : ReaderPayResult
    }

    /**
     * 当前会话书源是否定义了章节付费动作（正文规则 `payAction` 非空且
     * 会话书非本地书）。阅读菜单的「购买本章」入口按本值渲染。
     *
     * 默认 false——旧宿主上无付费入口（诚实降级）。组合期读取：菜单
     * 展开/书籍变更（onNotifyBookChanged）都会触发重组重读。
     */
    fun hasPayAction(): Boolean = false

    /**
     * 执行当前章的付费动作：求值书源 payAction 脚本（绑定 book/chapter
     * 上下文）——返回 URL 时宿主打开付费页（结果 [ReaderPayResult.
     * PayPageOpened]）；返回 true 时宿主清当前章缓存、重拉目录并重载
     * 当前章（结果 [ReaderPayResult.ChapterRefreshed]）。语义对齐宿主
     * 完整模式阅读器的 confirmPayAction。
     *
     * 默认实现 = 不支持（[ReaderPayResult.Failed]）——调用面已被
     * [hasPayAction] 门控，默认实现仅兜底异常宿主。
     */
    suspend fun requestChapterPay(): ReaderPayResult =
        ReaderPayResult.Failed(UnsupportedOperationException("章节付费不受支持"))

    // ---- 触控与页眉页脚 ----

    /** 水平滑动手势判定为翻页的最小距离（px，0 = 使用系统 touch slop）。 */
    val pageTouchSlop: Int

    /** 页眉/页脚可见性判定（规则为宿主阅读界面语义，模块不开放设置）。 */
    fun headerFooterVisibility(): ReaderHeaderFooterVisibility

    /**
     * 页眉/页脚信息槽位（完整模式 6 槽配置 + 当前页上下文的解析产物，
     * 详见 [ReaderTipSlots]）。
     *
     * 默认 null = 旧宿主未实现，模块回落自有硬装配（时间左/电量右、章节
     * 标题左/页数进度右）。宿主实现应为纯查询、不抛异常（电量/时间读不到
     * 时给默认值）。
     */
    fun headerFooterTipSlots(): ReaderTipSlots? = null

    /**
     * 宿主排版在页顶/页底为页眉/页脚装饰预留的高度（px，排版坐标系）。
     * 模块页眉/页脚叠加绘制在排版画布之上时，应以同高度定高对齐宿主
     * 预留区——正文的排版基线从预留区之下开始，页眉页脚落在预留区内，
     * 与宿主完整模式的装饰几何一致。不可用时为 0（页眉页脚自由高度）。
     */
    val headerDecorationExtentPx: Float get() = 0f

    /** 同 [headerDecorationExtentPx]，页脚侧。 */
    val footerDecorationExtentPx: Float get() = 0f

    /**
     * 页眉/页脚文字的有效字体与字号（模块本地渲染用）。字体规则：页眉/
     * 页脚设置了字体文件用之，未设置跟随正文字体，正文也未设置（系统
     * 预设）用对应系统字体（默认返回 null = 模块平台默认）。字号为宿主
     * 按完整模式同款 sp→px 口径解析的有效像素值，null = 旧宿主回落
     * sp × density。宿主负责 Typeface 加载与缓存；即时反映当前配置，
     * 调用方组合期读取。
     */
    fun headerFooterTypefaces(): ReaderTipTypefaces = ReaderTipTypefaces()

    /** 当前时间文本（按宿主的用户可见时间格式格式化，页眉时钟用）。 */
    fun formatTimeNow(): String
}
