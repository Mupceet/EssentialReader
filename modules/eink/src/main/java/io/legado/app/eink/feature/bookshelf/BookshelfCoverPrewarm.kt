package io.legado.app.eink.feature.bookshelf

import android.content.Context
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.legado.app.eink.contract.BookshelfShelfEntryUiModel
import io.legado.app.eink.contract.BookshelfStyle
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTypography
import io.legado.app.eink.feature.common.EInkCoverHeight
import io.legado.app.eink.feature.common.EInkCoverWidth
import io.legado.app.eink.feature.common.LocalCover
import io.legado.app.eink.feature.common.coverTargetSizePx
import io.legado.app.eink.feature.common.awaitPrefetchCovers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal const val FIRST_SCREEN_COVER_WAIT_MS = 800L

/** 只限制界面等待时间。超时先放行，再由结构化并发回收可能尚未退出的 IO。 */
internal suspend fun awaitLocalCovers(
    prewarm: suspend () -> Unit,
    onReady: () -> Unit,
) = coroutineScope {
    val job = launch {
        try {
            prewarm()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 预热失败时保留正常的显示请求。
        }
    }
    withTimeoutOrNull(FIRST_SCREEN_COVER_WAIT_MS) { job.join() }
    onReady()
    job.cancel()
}

/** 分组磁贴占一个格子，前三张用外层象限，后四张用内层象限。 */
internal fun firstPageCovers(
    entries: List<BookshelfShelfEntryUiModel>,
    slots: Int,
    tile: DpSize,
    density: Density,
): List<LocalCover> = buildList {
    fun addCover(url: String?, size: DpSize) {
        if (url.isNullOrBlank()) return
        val (w, h) = coverTargetSizePx(size.width, size.height, density)
        if (w > 0 && h > 0) add(LocalCover(url, w, h))
    }
    val outer = DpSize(quadrantExtent(tile.width), quadrantExtent(tile.height))
    val inner = DpSize(quadrantExtent(outer.width), quadrantExtent(outer.height))
    for (entry in entries.take(slots)) {
        when (entry) {
            is BookshelfShelfEntryUiModel.Book -> addCover(entry.book.coverUrl, tile)
            is BookshelfShelfEntryUiModel.Group -> entry.covers.take(7).forEachIndexed { i, ref ->
                addCover(ref.coverUrl, if (i < 3) outer else inner)
            }
        }
    }
}

/** 只消费首页实际订阅的首份快照，无需为预热重查分组、书架或排序。 */
internal suspend fun prewarmFirstScreenCovers(
    context: Context,
    state: BookshelfUiState,
    density: Density,
    width: Dp,
) {
    if (state.entries.isEmpty() || EInkEngineRegistry.globalSettings.useDefaultCover) return
    val style = state.style
    val tile = prewarmCoverSize(style, density, width) ?: return
    val slots = if (style.isGridLayout) {
        (adaptiveGridColumns(width, style.gridCoverWidth.dp) * 3).coerceAtMost(24)
    } else 6
    awaitPrefetchCovers(context, firstPageCovers(state.entries, slots, tile, density))
}

/**
 * 预热目标尺寸解析（纯函数，供 parity 测试钉住）：与 HomeRoute 显示路径
 * 同链同参——网格走 [adaptiveGridColumns] → [bookshelfGridCellWidth] →
 * 66:90 等比封面；列表走 [bookshelfListRowHeight]（[EInkTypography] 钉住
 * 行高 + [EInkSpacing] 间距）→ 宽 66:90 等比伸缩，最终经 [coverTargetSizePx]
 * 换算像素（缓存键逐字节一致的前提）。
 *
 * @return 宽×高（Dp）；[screenWidthDp] 非法（<= 0）时 null（调用方放弃预热）。
 */
internal fun prewarmCoverSize(
    style: BookshelfStyle,
    density: Density,
    screenWidthDp: Dp,
): DpSize? {
    if (screenWidthDp <= 0.dp) return null
    return if (style.isGridLayout) {
        val maxWidth = screenWidthDp
        val columns = adaptiveGridColumns(maxWidth, style.gridCoverWidth.dp)
        val cellWidth = bookshelfGridCellWidth(maxWidth, columns)
        DpSize(
            cellWidth,
            cellWidth * (EInkCoverHeight / EInkCoverWidth),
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
        DpSize(
            rowHeight * (EInkCoverWidth / EInkCoverHeight),
            rowHeight,
        )
    }
}
