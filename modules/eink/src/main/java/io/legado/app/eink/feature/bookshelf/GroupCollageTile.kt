package io.legado.app.eink.feature.bookshelf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.contract.BookshelfCoverRefUiModel
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme
import io.legado.app.eink.feature.common.EInkBookCover

/**
 * 聚合条目嵌套封面拼贴磁贴（spec D9 2026-10-16 修订）：
 * 外层 2×2 = 前三本封面 + 右下递归 2×2（第四至七本），空白象限仅用于
 * 书籍数量不足；无图封面用书名+作者文字封面（同普通封面条目）。
 * 左下角完整矩形计数标（与磁贴左下角完全重合，白天主题白底黑字）。
 * E-Ink：静态单帧、零动画；象限尺寸显式计算（封面缓存键带尺寸）。
 */
private val COLLAGE_GAP = 2.dp

/** 预热与绘制必须先按 Dp 递归分格，最后才取整到像素。 */
internal fun quadrantExtent(size: Dp): Dp = (size - COLLAGE_GAP * 2) / 2

@Composable
fun GroupCollageTile(
    covers: List<BookshelfCoverRefUiModel>,
    bookCount: Int,
    tileWidth: Dp,
    tileHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = EInkTheme.colorScheme
    Box(
        modifier = modifier
            .size(tileWidth, tileHeight)
            .border(1.dp, colors.outline, EInkShapes.medium),
    ) {
        // 空组占位：竖排「未添加书籍」（逐字纵向）
        if (covers.isEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                "未添加书籍".forEach { ch ->
                    EInkText(
                        text = ch.toString(),
                        style = EInkTheme.typography.bodyMedium,
                        color = colors.outline,
                    )
                }
            }
            Box(modifier = Modifier.align(Alignment.BottomStart)) {
                ShelfCornerBadge("$bookCount 本")
            }
            return@Box
        }
        val quadrantWidth = quadrantExtent(tileWidth)
        val quadrantHeight = quadrantExtent(tileHeight)
        val innerWidth = quadrantExtent(quadrantWidth)
        val innerHeight = quadrantExtent(quadrantHeight)
        Layout(
            modifier = Modifier.fillMaxSize().padding(COLLAGE_GAP),
            content = {
                // 只组合有书的格子。请求尺寸沿用预热的 Dp 算法，布局按实际像素分配。
                for (i in 0 until minOf(covers.size, 7)) {
                    val cover = covers[i]
                    EInkBookCover(
                        url = cover.coverUrl,
                        name = cover.name,
                        author = cover.author,
                        modifier = Modifier.fillMaxSize(),
                        width = if (i < 3) quadrantWidth else innerWidth,
                        height = if (i < 3) quadrantHeight else innerHeight,
                        sourceOrigin = cover.origin,
                    )
                }
            },
        ) { children, constraints ->
            val gap = COLLAGE_GAP.roundToPx()
            val area = IntRect(0, 0, constraints.maxWidth, constraints.maxHeight)
            val inner = area.quadrant(3, gap)
            val bounds = Array(children.size) { i ->
                if (i < 3) area.quadrant(i, gap) else inner.quadrant(i - 3, gap)
            }
            val coversToPlace = children.mapIndexed { i, child ->
                val rect = bounds[i]
                child.measure(Constraints.fixed(rect.width, rect.height))
            }
            layout(area.width, area.height) {
                coversToPlace.forEachIndexed { i, cover ->
                    cover.placeRelative(bounds[i].left, bounds[i].top)
                }
            }
        }
        Box(modifier = Modifier.align(Alignment.BottomStart)) {
            ShelfCornerBadge("$bookCount 本")
        }
    }
}

/**
 * 封面左下角角标（组卡计数标与书籍进度标共用同一视觉）：带 1dp 边框的
 * 圆角矩形，叠在封面/磁贴左下角上（调用方 BottomStart 零内边距）；
 * 白天主题白底黑字，夜间随主题反转。空组占位复用。
 */
@Composable
internal fun ShelfCornerBadge(text: String) {
    val colors = EInkTheme.colorScheme
    Box(
        modifier = Modifier
            .background(colors.background, EInkShapes.medium)
            .border(1.dp, colors.outline, EInkShapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        EInkText(
            text = text,
            style = EInkTheme.typography.labelSmall,
            color = colors.onSurface,
            modifier = Modifier.padding(horizontal = EInkSpacing.s, vertical = EInkSpacing.xs),
        )
    }
}

/** 行优先分格。与两等权子项一致，奇数像素的余量留给末列和末行。 */
internal fun IntRect.quadrant(index: Int, gap: Int): IntRect {
    val midX = left + (width - gap).coerceAtLeast(0) / 2
    val midY = top + (height - gap).coerceAtLeast(0) / 2
    val firstColumn = index % 2 == 0
    val firstRow = index < 2
    return IntRect(
        if (firstColumn) left else minOf(midX + gap, right),
        if (firstRow) top else minOf(midY + gap, bottom),
        if (firstColumn) midX else right,
        if (firstRow) midY else bottom,
    )
}
