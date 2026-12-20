package io.legado.app.eink.contract

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow


/**
 * [TocEngine.fetchChaptersFromSource] 的结果。
 *
 * 宿主实现义务：方法本身不得抛异常，一切失败经本类型返回；
 * [cause] 用于模块侧错误文案。
 */
sealed interface TocFetchResult {
    /** 拉取成功（目录已入库并更新书籍记录）。 */
    data class Success(
        /** 拉取到的章节列表（与入库结果一致）。 */
        val chapters: List<ChapterUiModel>,
    ) : TocFetchResult

    /** 书籍没有可用书源。 */
    data object NoSource : TocFetchResult

    /** 拉取或入库失败。 */
    data class Failure(
        /** 失败原因（模块错误文案用）。 */
        val cause: Throwable,
    ) : TocFetchResult
}

/**
 * 目录端口：目录页的数据来源。
 *
 * 目录页流程：
 * ```text
 * 进入目录页（bookUrl）
 *  └─ resolveBook(bookUrl)
 *       ├─ null ─► 错误态（书不存在）
 *       └─ model ─┬─ loadChapters(bookUrl)
 *                  ├─ 空 ─► fetchChaptersFromSource(bookUrl)
 *                  │          ├─ Success(chapters) ─► 渲染目录
 *                  │          └─ NoSource / Failure ─► 错误文案
 *                  └─ 非空 ─► 渲染目录
 *       └─ observeChapters(bookUrl) ─► 章节表后续变化跟进
 *                                      （阅读页追更入库后目录自动更新）
 *  cachedChapterFileNames(bookUrl) ─► 章节缓存标记
 *  点击章节 ─► jumpTarget（与书签/笔记同链路）─► 先落库，再直跳/导航
 * ```
 *
 * 职责边界：模块目录页 VM 保留加载状态机与错误文案；宿主实现负责
 * 书籍解析落库、目录联网拉取与进度写回的完整管线。
 */
interface TocEngine {

    /**
     * 按 bookUrl 解析目录页书籍：书架已有记录直接返回；未加书架的
     * 搜索书转为隐藏行入库（使进度与目录缓存可写）后返回。
     * 找不到返回 null。
     */
    suspend fun resolveBook(bookUrl: String): TocBookUiModel?

    /** 已入库的目录章节（可能为空——由模块决定是否发起联网拉取）。 */
    suspend fun loadChapters(bookUrl: String): List<ChapterUiModel>

    /**
     * 订阅书籍的已入库目录章节（按章节下标升序）。
     *
     * 为什么是流：[loadChapters] 是一次性快照，阅读页追更
     * （[ReaderEngine.refreshToc]）拉到新章节入库后存在陈旧窗口——目录页
     * 与阅读会话预热缓存据此跟进章节表变化。
     *
     * 默认实现 = 单发 [loadChapters] 的 flow（旧宿主零改动）：首个值后
     * 不再有更新，目录页表现为进入时快照，与流式宿主的无更新期行为一致。
     *
     * 宿主实现义务：按 bookUrl 解析书籍失败返回空流（对齐
     * [MarksEngine.observeBookmarks] 先例）；下发口径（排序、元素投影）
     * 与 [loadChapters] 同构。
     */
    fun observeChapters(bookUrl: String): Flow<List<ChapterUiModel>> =
        flow { emit(loadChapters(bookUrl)) }

    /**
     * 从书源拉取目录并入库：缺目录地址时先拉书籍详情；成功后更新
     * 书籍记录（章节总数、最新章节标题等）。不抛异常，结果经
     * [TocFetchResult] 返回。
     */
    suspend fun fetchChaptersFromSource(bookUrl: String): TocFetchResult

    /**
     * 已缓存到本地的章节文件名集合（用于目录页缓存标记）。
     * 本地书返回空集合（模块视为全部已缓存）。
     */
    suspend fun cachedChapterFileNames(bookUrl: String): Set<String>

    /**
     * 章节缓存落盘事件流（值 = bookUrl）：缓存管线（CacheBook）每章成功
     * 一发。目录页过滤同书后防抖重拉 [cachedChapterFileNames]，持续缓存
     * 期间缓存标记实时跟进——对齐宿主目录 `_cachedChapterIndices` 的同位
     * 语义（宿主增量维护索引集合，这里防抖整体重枚举）。
     *
     * 默认实现 = 空流（旧宿主零改动：标记保持进页快照语义）。
     */
    val chapterCacheSaved: Flow<String> get() = emptyFlow()

    /**
     * 启动章节缓存下载（[bookUrl] 书籍自 [fromChapterIndex] 章起向后
     * [count] 章；[cacheAll] = 全本——自 [fromChapterIndex] 起到最后一章，
     * 与阅读页口径一致，此前章节不回补）。
     *
     * 与 [ReaderEngine.startCache] 同位语义，差异只在定位方式：目录页
     * 可能没有活动阅读会话（从书籍详情等路径进入），书籍按 bookUrl 独立
     * 解析（落库记录），起点由调用方显式给出（目录页 = 当前阅读章节，
     * 「在读」标记章），不读任何会话状态。
     *
     * 结果经 [StartCacheResult] 返回：书籍不存在、章节表为空或起点越界
     * （[fromChapterIndex] 超出章节表）→ [StartCacheResult.NothingToCache]；
     * 本地书 → [StartCacheResult.LocalBook]（模块侧入口已置灰，本分支为
     * 兜底）；其余 → [StartCacheResult.Started]。启动后下载由宿主缓存
     * 管线异步执行，每章成功经 [chapterCacheSaved] 广播（目录页缓存
     * 标记实时跟进）。
     */
    suspend fun startCache(
        bookUrl: String,
        fromChapterIndex: Int,
        count: Int,
        cacheAll: Boolean,
    ): StartCacheResult

    /**
     * 写回阅读进度到指定章节：更新章节下标与标题、写回章内位置、
     * 刷新阅读时间（书架排序依据）。
     *
     * 失败语义：fire-and-forget——书籍不存在静默跳过，写失败仅入宿主
     * 日志，不抛异常、无失败通道（进度随后续阅读/保存时机自然重写）。
     *
     * [chapterPos] 为跳转落点（0 = 重置到章首）。有活动会话的直跳路径
     * 也先经本方法落库（suspend 完成后才执行跳转与导航）：保证阅读页
     * 重挂载重读进度时必得新值，跳章不被回滚。
     */
    suspend fun saveReadingProgress(
        bookUrl: String,
        chapterIndex: Int,
        chapterTitle: String,
        chapterPos: Int = 0,
    )
}
