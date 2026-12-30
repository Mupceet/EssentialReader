package io.legado.app.eink.feature.bookshelf

import android.content.Context
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.legado.app.eink.contract.BookshelfGroupIds
import io.legado.app.eink.contract.BookshelfShelfEntryUiModel
import io.legado.app.eink.contract.BookshelfStyle
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTypography
import io.legado.app.eink.feature.common.EInkCoverHeight
import io.legado.app.eink.feature.common.EInkCoverWidth
import io.legado.app.eink.feature.common.coverTargetSizePx
import io.legado.app.eink.feature.common.awaitPrefetchCovers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * 首屏封面预热：进入 E-Ink 模式（入口 Activity onCreate、组合开始前）后台把
 * 书架第一页封面提前解码进模块 ImageLoader 内存缓存。
 *
 * 冷启动时序（真机 Neo 3 Ultra trace 定案）：原先预热 fire-and-forget、
 * 与首帧组合并行赛跑，弱 SoC 上 80 张解码要 500ms+ 必输——首帧画文字占位，
 * 封面到位后**整页二次重组**（260ms 帧 + 一次墨水屏整页刷新）。现在改为
 * 可等待：[EInkHostActivity] 在 setContent 前用 [FIRST_SCREEN_COVER_WAIT_MS]
 * 上限等待首页封面就绪（见 [prewarmFirstScreenCovers]），墨水屏上「一次完整
 * 浮现」优于「先空后补」。上限保证弱机/网络封面不无限拖首帧：超时即进入
 * 组合，未就绪的封面回到现状（异步到位重绘）。
 *
 * 翻页预取仍走 [prefetchCovers]（HomeRoute，当前页落定后预取下一页）。
 * 尺寸预测契约：预热必须与显示路径产出同一 [coverTargetSizePx] 像素值
 * （缓存键含尺寸，见 buildEInkCoverRequest KDoc），三处同源：
 *  - density/fontScale 取入口包装后的 Activity resources（与 LocalDensity
 *    同源，sp→dp 非线性换算一致，见 [bookshelfListRowHeight] KDoc）；
 *  - 列表行高参数与 HomeRoute 逐项相同——[EInkTypography] 行高钉住、
 *    不随宿主字体族联动，组合外引用合法；
 *  - 网格可用宽用 `screenWidthDp` 预测：HomeRoute 的 BoxWithConstraints
 *    宽 = 屏宽 − 水平 safeDrawing 内边距，无水平刘海/系统栏的墨水屏设备
 *    两者相等。带水平刘海的设备预测偏大 → 键失配 → 该项预热不被同步命中
 *    （显示退回异步路径），仅浪费不致错。
 */
/**
 * 书架骨架态上限（毫秒）：首页封面就绪即切条目，本上限只兜底弱机/网络
 * 封面——到点骨架照切，未就绪封面回退异步到位重绘。真机 Neo 3 Ultra
 * 实测：串行软件位图解码单张 1~16ms + 字节抓取，首页 12 张约 330ms；
 * 上限放宽到 800ms 留足余量。**不阻塞首帧**：首帧立即组合骨架（顶栏/
 * 底栏/同几何空格子），用户点击图标即见界面，无白屏。
 */
internal const val FIRST_SCREEN_COVER_WAIT_MS = 800L

/**
 * 首页封面就绪信号（进程级）：冷启动书架骨架态与条目态的切换门控。
 * false = 首页封面尚未就绪，书架区显示骨架（顶栏/底栏照常，内容区是
 * 同几何空格子）；true = 条目一次性组合（封面全在缓存，零异步到位）。
 * 由 [prewarmFirstScreenCovers] 完成或 [EInkHostActivity] 超时置位，一次
 * 性：进程内只从 false→true 一次，之后书架不再走骨架（返回书架是驻留
 * 组合，不重新门控）。
 */
internal val firstScreenCoversReady = MutableStateFlow(false)

/** 首页封面骨架态结束：封面就绪或上限到点，书架区切条目。 */
internal fun markFirstScreenCoversReady() {
    firstScreenCoversReady.value = true
}

/**
 * 首屏封面预热：进入 E-Ink 模式（入口 Activity onCreate、组合开始前）后台把
 * 书架第一页封面提前解码进模块 ImageLoader 内存缓存。
 *
 * 冷启动时序（真机 Neo 3 Ultra trace 定案）：原先预热 fire-and-forget、
 * 与首帧组合并行赛跑，弱 SoC 上 80 张解码要 500ms+ 必输——首帧画文字占位，
 * 封面到位后**整页二次重组**（260ms 帧 + 一次墨水屏整页刷新）。现在改为
 * 两段式：首帧**立即**组合骨架（顶栏/底栏/同几何空格子，无白屏），本预热
 * 串行跑完**首页可见张数**后置 [firstScreenCoversReady]，书架区一次性切到
 * 条目（封面全在缓存，零异步到位）。上限 [FIRST_SCREEN_COVER_WAIT_MS] 由
 * [EInkHostActivity] 兜底：到点无论封面齐否都切条目，未就绪的回退异步路径
 * ——各档设备体验一致，无「等了白等」的悬崖。
 * 余量张数不在骨架期等待：翻页预取（HomeRoute prefetchCovers）与条目显示
 * 路径按需补齐，不与首帧抢 CPU（串行闸保证）。
 *
 * 翻页预取仍走 [prefetchCovers]（HomeRoute，当前页落定后预取下一页）。
 * 尺寸预测契约：预热必须与显示路径产出同一 [coverTargetSizePx] 像素值
 * （缓存键含尺寸，见 buildEInkCoverRequest KDoc），三处同源：
 *  - density/fontScale 取入口包装后的 Activity resources（与 LocalDensity
 *    同源，sp→dp 非线性换算一致，见 [bookshelfListRowHeight] KDoc）；
 *  - 列表行高参数与 HomeRoute 逐项相同——[EInkTypography] 行高钉住、
 *    不随宿主字体族联动，组合外引用合法；
 *  - 网格可用宽用 `screenWidthDp` 预测：HomeRoute 的 BoxWithConstraints
 *    宽 = 屏宽 − 水平 safeDrawing 内边距，无水平刘海/系统栏的墨水屏设备
 *    两者相等。带水平刘海的设备预测偏大 → 键失配 → 该项预热不被同步命中
 *    （显示退回异步路径），仅浪费不致错。
 *
 * @return 首页可见张数内实际就绪的张数（供调用方判断等待是否值得）
 */
internal suspend fun prewarmFirstScreenCovers(context: Context): Int {
    // 「使用默认封面」模式下不显示网络封面，预热纯浪费（同 prefetchCovers 门控）
    if (EInkEngineRegistry.globalSettings.useDefaultCover) return 0

    // 尽力而为语义双保险：策展调整后存量筛选值不在精选集内时，桥层
    // error("非精选筛选器") 不再外溢成 EInkHostActivity 无 try/catch
    // 协程里的冷启动崩溃——异常 = 回到现状不预热
    return runCatching {
        val engine = EInkEngineRegistry.bookshelfEngine
        val groupEngine = EInkEngineRegistry.bookshelfGroupEngine
        val style = engine.style.first()

        val density = Density(
            density = context.resources.displayMetrics.density,
            fontScale = context.resources.configuration.fontScale,
        )
        val screenWidthDp = context.resources.configuration.screenWidthDp
        if (screenWidthDp <= 0) return@runCatching 0

        val (widthPx, heightPx) = prewarmCoverTargetSize(style, density, screenWidthDp)
            ?: return@runCatching 0
        val limit = if (style.isGridLayout) PREWARM_GRID_BOOKS else PREWARM_LIST_BOOKS

        // 书集与 BookshelfViewModel.entriesFlow 同口径（取 Book 形态，双模式）：
        // 组视图走分组端口（全组），筛选（含全部）走平铺视图，无筛选走文件夹
        // 视图（仅未归组书），未注册分组端口的旧宿主诚实退化为全部书架
        val scopeId = groupEngine?.selectedGroup?.first() ?: BookshelfGroupIds.ALL
        val filterId = groupEngine?.selectedFilter?.first() ?: BookshelfGroupIds.NONE
        val books = when {
            scopeId != BookshelfGroupIds.ALL ->
                groupEngine?.observeGroupBooks(scopeId)?.first()
                    ?: engine.observeShelf().first()
            filterId != BookshelfGroupIds.NONE && groupEngine != null ->
                groupEngine.observeFilteredShelf(filterId).first()
                    .filterIsInstance<BookshelfShelfEntryUiModel.Book>()
                    .map { it.book }
            groupEngine != null ->
                groupEngine.observeShelfWithGroups().first()
                    .filterIsInstance<BookshelfShelfEntryUiModel.Book>()
                    .map { it.book }
            else -> engine.observeShelf().first()
        }
        if (books.isEmpty()) return@runCatching 0

        // 只等首页可见张数（网格列数×3行 / 列表 6 行），余量不阻塞首帧：
        // 翻页预取（HomeRoute prefetchCovers）与显示路径会按需补齐
        val head = books.take(minOf(firstScreenCoverCount(style, density, screenWidthDp), limit))
        // 串行预取并等待（见 awaitPrefetchCovers）：冷启动首帧前的限时等待
        // 由调用方 withTimeoutOrNull 控制，超时后本协程随 scope 取消，未完成
        // 的封面回退为条目组合时的异步路径
        return awaitPrefetchCovers(
            context = context,
            items = head,
            widthPx = widthPx,
            heightPx = heightPx,
            coverUrl = { it.coverUrl },
            sourceOrigin = { it.origin },
        )
    }.getOrDefault(0)
}

/**
 * 首页可见封面张数估算（与 HomeRoute 分页几何同口径）：网格 = 列数 × 3 行
 *（标题占一行高，屏高按 3 行封面保守估），列表 = 一屏 6 行。
 */
internal fun firstScreenCoverCount(style: BookshelfStyle, density: Density, screenWidthDp: Int): Int =
    if (style.isGridLayout) {
        val columns = adaptiveGridColumns(screenWidthDp.dp, style.gridCoverWidth.dp)
        columns * FIRST_SCREEN_GRID_ROWS
    } else {
        FIRST_SCREEN_LIST_ROWS
    }

private const val FIRST_SCREEN_GRID_ROWS = 3
private const val FIRST_SCREEN_LIST_ROWS = 6

/**
 * 预热目标尺寸解析（纯函数，供 parity 测试钉住）：与 HomeRoute 显示路径
 * 同链同参——网格走 [adaptiveGridColumns] → [bookshelfGridCellWidth] →
 * 66:90 等比封面；列表走 [bookshelfListRowHeight]（[EInkTypography] 钉住
 * 行高 + [EInkSpacing] 间距）→ 宽 66:90 等比伸缩，最终经 [coverTargetSizePx]
 * 换算像素（缓存键逐字节一致的前提）。
 *
 * @return 宽×高像素；[screenWidthDp] 非法（<= 0）时 null（调用方放弃预热）。
 */
internal fun prewarmCoverTargetSize(
    style: BookshelfStyle,
    density: Density,
    screenWidthDp: Int,
): Pair<Int, Int>? {
    if (screenWidthDp <= 0) return null
    return if (style.isGridLayout) {
        val maxWidth = screenWidthDp.dp
        val columns = adaptiveGridColumns(maxWidth, style.gridCoverWidth.dp)
        val cellWidth = bookshelfGridCellWidth(maxWidth, columns)
        coverTargetSizePx(
            cellWidth,
            cellWidth * (EInkCoverHeight / EInkCoverWidth),
            density,
        )
    } else {
        val rowHeight = bookshelfListRowHeight(
            density = density,
            titleLineHeight = EInkTypography.titleMedium.lineHeight,
            authorLineHeight = EInkTypography.bodyMedium.lineHeight,
            chapterLineHeight = EInkTypography.bodyMedium.lineHeight,
            showLatestChapter = style.showLatestChapter,
            rowSpacing = EInkSpacing.xs,
            verticalPadding = EInkSpacing.xxs,
        )
        coverTargetSizePx(
            rowHeight * (EInkCoverWidth / EInkCoverHeight),
            rowHeight,
            density,
        )
    }
}

/** 网格预热上限：3 列 × 高屏 5 行的余量，再多的书不在第一页。 */
private const val PREWARM_GRID_BOOKS = 24

/** 列表预热上限：列表模式一屏只可见几本，按翻页预取同量级收敛。 */
private const val PREWARM_LIST_BOOKS = 12
