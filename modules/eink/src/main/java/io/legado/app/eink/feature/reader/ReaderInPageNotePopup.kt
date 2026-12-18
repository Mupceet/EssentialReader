package io.legado.app.eink.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.eink.contract.ReaderEngine.ReaderInPageNoteResult
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkTheme
import kotlin.math.roundToInt

/**
 * 页内注释浮层锚点（px，画布坐标系）：命中链接的矩形——文本链接 = 行盒高 ×
 * run 横向区间；带链接图片 = 槽位矩形。浮层贴其上/下沿展示。
 */
@Stable
data class ReaderLinkAnchor(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** 画布两侧留白（dp）：浮层宽度 = 画布宽 − 2×留白，不做窄卡片。 */
private val PopupSideMargin = 16.dp

/** 浮层到链接锚点的间距（dp），与选区操作条同款。 */
private val PopupGap = 8.dp

/** 浮层内容内边距（dp）。 */
private val PopupPadding = 12.dp

/** 浮层正文字号比正文小六档（字号一档 = 1sp，即正文字号滑条 ±1 的步进）。 */
private val PopupFontSizeStepsSmaller = 6.sp

/** 浮层行高倍数（相对浮层自身字号）：与正文默认行距同款 1.2 倍行高。 */
private const val PopupLineHeightFactor = 1.2f

/** 浮层高度上限占画布高的比例：上限内放不下才滚动，链接周围始终留正文可见。 */
private const val MaxPopupHeightFraction = 0.45f

/**
 * 浮层摆位（纯函数，px 进 px 出，便于单测钉住规则）：
 * - 宽度 = 画布宽 − 2×留白（整卡横贯，注释正文可读性优先；x 恒为左留白）；
 * - 侧别取**空间更大的一侧**（上方空间 = 锚点上沿 − 间距；下方 = 画布底 −
 *   锚点下沿 − 间距）——注释正文常占多行，与定高且矮的选区操作条「首选
 *   上方」不同：浮层高度随内容走，贴小空间一侧会盖住锚点或只剩一两行；
 * - 高度 = min(该侧可用空间, 画布高 × [MaxPopupHeightFraction])：超限滚动。
 * 画布无尺寸（未完成首次测量）返回 null，调用方不渲染。
 */
internal fun inPageNotePlacement(
    anchor: ReaderLinkAnchor,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    sideMarginPx: Float,
    gapPx: Float,
): InPageNotePlacement? {
    if (canvasWidthPx <= 0f || canvasHeightPx <= 0f) return null
    val popupWidth = canvasWidthPx - sideMarginPx * 2f
    if (popupWidth <= 0f) return null
    val availableAbove = anchor.top - gapPx
    val availableBelow = canvasHeightPx - anchor.bottom - gapPx
    val useAbove = availableAbove >= availableBelow
    val maxHeight = canvasHeightPx * MaxPopupHeightFraction
    val height = (if (useAbove) availableAbove else availableBelow).coerceIn(0f, maxHeight)
    if (height <= 0f) return null
    val top = if (useAbove) anchor.top - gapPx - height else anchor.bottom + gapPx
    return InPageNotePlacement(useAbove, sideMarginPx, top, height, popupWidth)
}

/** 浮层摆位结果（px）：侧别、外层包裹框位置与尺寸（卡片在框内贴锚点侧对齐）。 */
internal data class InPageNotePlacement(
    val useAbove: Boolean,
    val x: Float,
    val top: Float,
    val height: Float,
    val width: Float,
)

/**
 * 页内注释浮层（0.8.5 改版）：点按书内链接后在**命中链接周围**就地展示注释
 * 正文，阅读位置不动。形态对齐选区操作条卡片（[EInkShapes.large] 圆角 +
 * 1dp 描边 + surface 实底，真机验证过的墨水屏浮层语言）——原底部面板离
 * 内容远、标头冗余（真机反馈）；无标头无按钮，点框外与系统返回关闭。
 *
 * 跳转不提供：跳到注释位置回不来（真机反馈），注释只在当前界面展示；正文
 * 超出摆位高度限内滚动。无可展示正文（JumpOnly）与目标无法定位（NotFound）
 * 都由 VM 先行处理，不留态；**加载中不渲染浮层**（真机反馈「先显示加载中
 * 再显示内容会跳」）——宿主侧只对本地书开此能力、正文本地解析通常瞬时，
 * 等正文到达一次成型（一整次刷新）；加载期点浮层外仍可取消请求。
 *
 * 摆位经 [inPageNotePlacement]：包裹框定死位置与高度上限，卡片在框内按侧别
 * 贴锚点对齐（上方贴底、下方贴顶）。整卡消费点击：点卡片内空白不穿透成
 * 「收浮层」。
 *
 * 正文字体与字号都随阅读页（宿主正文画笔的 typeface / textSizePx 跨桥），字号
 * 比正文**小六档**（正文调大浮层跟着变大但不盖过正文）——字号写死会在正文
 * 调大后显得突兀。行高按浮层字号同比例放大；任一为 null（宿主默认字体 / 页
 * 快照未就绪）回落主题排版。
 */
@Composable
internal fun ReaderInPageNotePopup(
    state: ReaderInPageNoteUiState,
    anchor: ReaderLinkAnchor,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    contentFontFamily: FontFamily?,
    contentTextSizePx: Float?,
    modifier: Modifier = Modifier,
) {
    // 只在可展示正文时组合：加载态不渲染（避免先小卡再长高的两段刷新），
    // JumpOnly/NotFound 已被 VM 清态，防御兜底
    val shown = state.result as? ReaderInPageNoteResult.Shown ?: return
    val density = LocalDensity.current
    val placement = inPageNotePlacement(
        anchor = anchor,
        canvasWidthPx = canvasWidthPx,
        canvasHeightPx = canvasHeightPx,
        sideMarginPx = with(density) { PopupSideMargin.toPx() },
        gapPx = with(density) { PopupGap.toPx() },
    ) ?: return
    val wrapperWidth = with(density) { placement.width.toDp() }
    val wrapperHeight = with(density) { placement.height.toDp() }
    Box(
        modifier = modifier
            .offset { IntOffset(placement.x.roundToInt(), placement.top.roundToInt()) }
            .width(wrapperWidth)
            .height(wrapperHeight),
    ) {
        Column(
            modifier = Modifier
                .align(if (placement.useAbove) Alignment.BottomCenter else Alignment.TopCenter)
                .fillMaxWidth()
                // 卡片贴内容自适应高度，超出包裹框上限（= 该侧可用空间与画布
                // 高上限的较小者）即滚动。背景/描边/内边距在 verticalScroll
                // **之前**：属于固定的卡片外观，不随内容滚走（真机反馈「上下
                // 边框随滚动移动」——写在 scroll 之后会被卷进滚动内容）
                .heightIn(max = wrapperHeight)
                .background(EInkTheme.colorScheme.surface, shape = EInkShapes.large)
                .border(1.dp, EInkTheme.colorScheme.outline, EInkShapes.large)
                // 消费卡片内空白点击，避免透传成下层「点浮层外收浮层」
                .einkClickable(onClick = {})
                .padding(PopupPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            // 正文随阅读页：字体与字号取宿主正文画笔（typeface / textSizePx 跨桥），
            // 字号比正文小六档（真机反馈逐轮收敛：同号 → 四档 → 六档）。行高按
            // 浮层字号同比例放大；null（宿主默认字体 / 页快照未就绪）回落主题排版
            val contentStyle = contentTextSizePx?.let { textSizePx ->
                val popupSizeSp =
                    with(density) { (textSizePx.toSp().value - PopupFontSizeStepsSmaller.value).sp }
                EInkTheme.typography.bodyMedium.copy(
                    fontSize = popupSizeSp,
                    lineHeight = popupSizeSp * PopupLineHeightFactor,
                )
            } ?: EInkTheme.typography.bodyMedium
            EInkText(
                text = shown.text,
                style = contentStyle,
                fontFamily = contentFontFamily,
            )
        }
    }
}
