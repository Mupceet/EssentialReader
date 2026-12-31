package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.BookHandle
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.contract.GlobalSettings
import io.legado.app.eink.contract.ReaderBookSnapshot
import io.legado.app.eink.contract.ReaderEngine
import io.legado.app.eink.contract.ReaderEngineCallback
import io.legado.app.eink.contract.ReaderHeaderFooterVisibility
import io.legado.app.eink.contract.ReaderHighlightRuleEngine
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPrepareResult
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.contract.SessionShelfOpResult
import io.legado.app.eink.contract.StartCacheResult
import java.lang.reflect.Modifier

/**
 * 阅读排版测试替身（feature/reader 内共享）。
 *
 * - [RecordingEngine]：有状态假引擎——currentStyle 反映最后一次 applyStyle
 *   （同步可见，同宿主内存写语义）；[catalog] 非空时经 styleCatalog() 提供，
 *   缺省 null = 旧宿主（VM 回落内置目录）。
 * - [FakeGlobalSettings]：最小设置桩（接口抽象成员 + recentFontPathsEncoding）。
 * - [fullReaderStyleCatalog]：全参数可用的目录——类型按 id 分派，数值参数统一
 *   0..200、默认 7，供钳制与恢复默认类用例使用。
 */
internal class RecordingEngine(
    private val catalog: ReaderStyleCatalog? = null,
    highlightRules: ReaderHighlightRuleEngine? = null,
) : ReaderEngine {

    override val highlightRules: ReaderHighlightRuleEngine? = highlightRules

    var snapshot: ReaderTextStyle = ReaderTextStyle()
        private set
    val appliedStyles = mutableListOf<ReaderTextStyle>()

    override fun applyStyle(style: ReaderTextStyle) {
        appliedStyles += style
        snapshot = style
    }

    override fun currentStyle(): ReaderTextStyle = snapshot

    override fun styleCatalog(): ReaderStyleCatalog? = catalog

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
    override fun jumpToPosition(chapterIndex: Int, chapterPos: Int): Boolean = false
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
    override fun relayout() = Unit
    override val pageTouchSlop: Int get() = 0
    override fun headerFooterVisibility(): ReaderHeaderFooterVisibility =
        ReaderHeaderFooterVisibility(headerVisible = false, footerVisible = true)
    override fun formatTimeNow(): String = ""
}

/** 最小设置桩：接口抽象成员 + recentFontPathsEncoding（覆盖默认丢弃体）。 */
internal class FakeGlobalSettings : GlobalSettings {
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

/** 契约参数 id 全集（经反射读取 [ReaderStyleParamIds] 的 const 成员）。 */
internal fun allReaderStyleParamIds(): List<String> =
    ReaderStyleParamIds::class.java.declaredFields
        .filter { it.type == String::class.java && Modifier.isStatic(it.modifiers) }
        .map { it.get(null) as String }

/**
 * 经反射替换注册表的 _readerEngine/_globalSettings 两个字段（install 需 8 个
 * 必填端口，测试只读写这两个）。传 null 即恢复未注册态。
 */
internal fun injectReaderEngines(engine: ReaderEngine?, settings: GlobalSettings?) {
    // Kotlin object 成员是 INSTANCE 的实例字段
    EInkEngineRegistry::class.java.getDeclaredField("_readerEngine").apply {
        isAccessible = true
    }.set(EInkEngineRegistry, engine)
    EInkEngineRegistry::class.java.getDeclaredField("_globalSettings").apply {
        isAccessible = true
    }.set(EInkEngineRegistry, settings)
}

/** 槽位自定义模板参数的占位符表（全目录用；四个足够覆盖校验分支，含一个图形占位符）。 */
internal val FAKE_TIP_PLACEHOLDERS: List<ReaderStyleParam.Text.Placeholder> = listOf(
    ReaderStyleParam.Text.Placeholder("{BookName}", "书名"),
    ReaderStyleParam.Text.Placeholder("{ChapterTitle}", "章节标题"),
    ReaderStyleParam.Text.Placeholder("{Time}", "时间"),
    ReaderStyleParam.Text.Placeholder("{Battery}", "电量"),
)

/** 全参数可用的目录（口径见文件头 KDoc）。 */
internal fun fullReaderStyleCatalog(): ReaderStyleCatalog {
    val toggles = setOf(
        ReaderStyleParamIds.BODY_ITALIC,
        ReaderStyleParamIds.BODY_UNDERLINE,
        ReaderStyleParamIds.BODY_UNDERLINE_EXTEND,
        ReaderStyleParamIds.BODY_UNDERLINE_DASHED,
        ReaderStyleParamIds.BODY_FULL_JUSTIFY,
        ReaderStyleParamIds.BODY_BOTTOM_JUSTIFY,
        ReaderStyleParamIds.HEADER_DIVIDER,
        ReaderStyleParamIds.FOOTER_DIVIDER,
        ReaderStyleParamIds.FOOTER_VISIBILITY,
        ReaderStyleParamIds.FOOTER_FOLLOW_HEADER,
    )
    val choices = mapOf(
        ReaderStyleParamIds.TITLE_MODE to 2,
        ReaderStyleParamIds.TITLE_SEGMENT_MODE to 0,
        ReaderStyleParamIds.HEADER_MODE to 0,
        // 槽位内容：默认值取与宿主出厂值同形的类型值，便于断言
        ReaderStyleParamIds.HEADER_LEFT_CONTENT to 3,
        ReaderStyleParamIds.HEADER_MIDDLE_CONTENT to 0,
        ReaderStyleParamIds.HEADER_RIGHT_CONTENT to 5,
        ReaderStyleParamIds.FOOTER_LEFT_CONTENT to 1,
        ReaderStyleParamIds.FOOTER_MIDDLE_CONTENT to 0,
        ReaderStyleParamIds.FOOTER_RIGHT_CONTENT to 6,
    )
    val fonts = setOf(
        ReaderStyleParamIds.BODY_FONT,
        ReaderStyleParamIds.TITLE_FONT,
        ReaderStyleParamIds.HEADER_FONT,
        ReaderStyleParamIds.FOOTER_FONT,
    )
    // 槽位自定义模板：与宿主同形的文本参数（带占位符表、不影响分页）
    val templates = setOf(
        ReaderStyleParamIds.HEADER_LEFT_TEMPLATE,
        ReaderStyleParamIds.HEADER_MIDDLE_TEMPLATE,
        ReaderStyleParamIds.HEADER_RIGHT_TEMPLATE,
        ReaderStyleParamIds.FOOTER_LEFT_TEMPLATE,
        ReaderStyleParamIds.FOOTER_MIDDLE_TEMPLATE,
        ReaderStyleParamIds.FOOTER_RIGHT_TEMPLATE,
    )
    return ReaderStyleCatalog(
        allReaderStyleParamIds().map { id ->
            when {
                id in toggles -> ReaderStyleParam.Toggle(
                    id, available = true, affectsLayout = true, default = false,
                )
                id in choices -> ReaderStyleParam.Choice(
                    id,
                    available = true,
                    affectsLayout = true,
                    options = (0..7).map { value ->
                        ReaderStyleParam.Choice.Option(value, "选项$value")
                    },
                    default = choices.getValue(id),
                )
                id in fonts -> ReaderStyleParam.Font(id, available = true, affectsLayout = true)
                id == ReaderStyleParamIds.TITLE_SEGMENT_DELIMITER ->
                    ReaderStyleParam.Text(id, available = true, affectsLayout = true)
                id in templates -> ReaderStyleParam.Text(
                    id,
                    available = true,
                    affectsLayout = false,
                    placeholders = FAKE_TIP_PLACEHOLDERS,
                )
                else -> ReaderStyleParam.Stepped(
                    id, available = true, affectsLayout = true, min = 0f, max = 200f, default = 7f,
                )
            }
        },
    )
}
