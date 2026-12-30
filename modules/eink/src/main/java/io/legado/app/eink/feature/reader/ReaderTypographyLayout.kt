package io.legado.app.eink.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.designsystem.theme.EInkTheme
import kotlin.math.roundToInt

/*
 * 「更多排版设置」弹框的响应布局：先按实际可用宽度量出每格是单行还是
 * 标签在上 / 控件在下，再拿这些行高去分页。只服务这个弹框，不改动高亮
 * 规则编辑页、首层面板等共用格形态的尺寸口径。
 */

/** 最密的外观页有七行，另留一条翻页区的高度，单页时可容纳展开的字体名。 */
internal const val READER_TYPOGRAPHY_MAX_ROW_AREA_DP = 7 * READER_ROW_HEIGHT_DP + READER_PAGER_HEIGHT_DP

/** 两列数值格之间的间距（弹框内用紧凑值，给标签与步进控件留宽度）。 */
internal val ReaderPairGap = 6.dp

/** 标签与右侧控件的间距。 */
internal val ReaderLabelControlGap = 2.dp

/** 双行格中标签行与控件行的间距。 */
internal val ReaderStackedGap = 4.dp

/** 分段按钮每段文案两侧的留白。 */
internal val ReaderChoiceOptionPadding = 3.dp

/** 分段按钮每段的最小宽度。 */
internal val ReaderChoiceMinOptionWidth = 40.dp

/** 紧凑数值步进控件的左右步进按钮宽度。 */
internal val ReaderNumberSideButtonWidth = 26.dp

/** 数值按钮的最小宽度（文案更长时按文案撑开）。 */
internal val ReaderNumberValueMinWidth = 26.dp

/** 数值按钮里文案两侧的留白。 */
internal val ReaderNumberValuePadding = 2.dp

/** 标签行高度（dp）。 */
internal const val READER_STACKED_LABEL_HEIGHT_DP = 24

/** 控件行（分段按钮 / 数值步进）高度。 */
internal val ReaderControlHeight = 36.dp

/** 字体名独立一行时的高度（dp）。 */
internal const val READER_FONT_NAME_HEIGHT_DP = 24

/**
 * 弹框内控件的宽度分档尺寸：按弹框内容宽度选择紧凑 / 标准 / 大档。
 * 手机窄屏沿用紧凑值；宽屏放大步进按钮、分段按钮和控件高度，避免把
 * 为手机宽度收紧的尺寸原样铺到大屏上。
 */
@Stable
internal data class ReaderTypographyMetrics(
    val choiceOptionPadding: Dp,
    val choiceMinOptionWidth: Dp,
    val numberSideButtonWidth: Dp,
    val numberValueMinWidth: Dp,
    val numberValuePadding: Dp,
    val controlHeight: Dp,
) {
    val stackedRowHeightDp: Int
        get() = READER_STACKED_LABEL_HEIGHT_DP +
            ReaderStackedGap.value.roundToInt() + controlHeight.value.roundToInt()
}

internal val ReaderTypographyCompactMetrics = ReaderTypographyMetrics(
    choiceOptionPadding = ReaderChoiceOptionPadding,
    choiceMinOptionWidth = ReaderChoiceMinOptionWidth,
    numberSideButtonWidth = ReaderNumberSideButtonWidth,
    numberValueMinWidth = ReaderNumberValueMinWidth,
    numberValuePadding = ReaderNumberValuePadding,
    controlHeight = ReaderControlHeight,
)

internal val ReaderTypographyMediumMetrics = ReaderTypographyMetrics(
    choiceOptionPadding = 5.dp,
    choiceMinOptionWidth = 56.dp,
    numberSideButtonWidth = 32.dp,
    numberValueMinWidth = 32.dp,
    numberValuePadding = 3.dp,
    controlHeight = 40.dp,
)

internal val ReaderTypographyLargeMetrics = ReaderTypographyMetrics(
    choiceOptionPadding = 7.dp,
    choiceMinOptionWidth = 80.dp,
    numberSideButtonWidth = 40.dp,
    numberValueMinWidth = 40.dp,
    numberValuePadding = 4.dp,
    controlHeight = 44.dp,
)

private val ReaderTypographyMediumMinWidth = 360.dp
private val ReaderTypographyLargeMinWidth = 480.dp

/** 按弹框内容宽度选控件尺寸档：<360dp 紧凑，360–479dp 标准，≥480dp 大。 */
internal fun readerTypographyMetrics(contentWidth: Dp): ReaderTypographyMetrics = when {
    contentWidth < ReaderTypographyMediumMinWidth -> ReaderTypographyCompactMetrics
    contentWidth < ReaderTypographyLargeMinWidth -> ReaderTypographyMediumMetrics
    else -> ReaderTypographyLargeMetrics
}

/** 当前弹框的控件尺寸档；高亮规则编辑页等非弹框调用回落到紧凑档。 */
internal val LocalReaderTypographyMetrics = staticCompositionLocalOf {
    ReaderTypographyCompactMetrics
}

/** 一格在弹框中的布局决定：哪里折行、数值控件多宽。 */
@Stable
internal data class ReaderTypographyCellLayout(
    val stacked: Boolean = false,
    /** 数值格的中心按钮宽度；非数值格为 null。 */
    val numberValueWidth: Dp? = null,
)

/** 一行的布局决定：按行项对齐的格布局与整个行高。 */
@Stable
internal data class ReaderTypographyRowLayout(
    val row: ReaderTypographyRow,
    val cells: List<ReaderTypographyCellLayout>,
    val heightDp: Int,
)

/**
 * 数值中心的宽度：按当前显示的文案实测宽度 + 两侧留白。
 * 不同参数的档位范围可以不同，但当前显示同一个文案时，输入框宽度必须一致
 * （手机反馈：主次间距与行距都显示 1.2倍，却因各自最大档位文案不同而一宽一窄）。
 */
internal fun readerNumberValueWidth(
    spec: ReaderNumberSpec,
    measure: (String, TextStyle) -> Dp,
    valueStyle: TextStyle,
    minWidth: Dp = ReaderNumberValueMinWidth,
    padding: Dp = ReaderNumberValuePadding,
): Dp {
    val label = spec.valueLabel(spec.value)
    return maxOf(
        minWidth,
        measure(label, valueStyle) + padding * 2,
    )
}

/** 数值步进控件总宽：左右步进钮 + 中间数值钮。 */
internal fun readerNumberControlWidth(
    valueWidth: Dp,
    sideButtonWidth: Dp = ReaderNumberSideButtonWidth,
): Dp = sideButtonWidth * 2 + valueWidth

/**
 * 量出当前逻辑页每一行在 [contentWidth] 下的布局与高度；控件尺寸按
 * [metrics]（弹框内容宽度分档）取值。规则：
 * - 分段/字体格：标签 + 自适应分段按钮放得下则单行 48；放不下则标签在上、
 *   按钮在下，双行高度随控件尺寸档。当前是自定义字体且单行时，字体名另起一行（+24）；
 *   双行时字体名挪到标签行右侧，行高不增加；
 * - 数值格：标签 + 紧凑步进放得下则单行 48；放不下则标签在上、步进在下，
 *   双行高度随控件尺寸档。单滑条行（columns = 2 且只有一个格）由行左侧承担标签，恒为
 *   单行 48；
 * - 其余格（开关、跳转、锁定）恒单行 48。
 */
internal fun resolveReaderTypographyRowLayouts(
    rows: List<ReaderTypographyRow>,
    view: ReaderTypographyView,
    fontOptions: List<ReaderFontOption>,
    contentWidth: Dp,
    measure: (String, TextStyle) -> Dp,
    bodyStyle: TextStyle,
    valueStyle: TextStyle,
    metrics: ReaderTypographyMetrics = readerTypographyMetrics(contentWidth),
): List<ReaderTypographyRowLayout> {
    fun choiceControlWidth(options: List<String>): Dp {
        var total = 0.dp
        for (option in options) {
            total += maxOf(
                metrics.choiceMinOptionWidth,
                measure(option, bodyStyle) + metrics.choiceOptionPadding * 2,
            )
        }
        return total
    }

    return rows.map { row ->
        val loneSlider = row.columns == 2 && row.items.size == 1
        val cellWidth = if (row.columns == 1) contentWidth else (contentWidth - ReaderPairGap) / 2
        val cells = row.items.map { item ->
            val numberSpec = item.numberSpec(view)
            if (numberSpec != null) {
                val valueWidth = readerNumberValueWidth(
                    spec = numberSpec,
                    measure = measure,
                    valueStyle = valueStyle,
                    minWidth = metrics.numberValueMinWidth,
                    padding = metrics.numberValuePadding,
                )
                if (loneSlider) {
                    return@map ReaderTypographyCellLayout(numberValueWidth = valueWidth)
                }
                val labelWidth = measure(item.label, bodyStyle)
                val fits = labelWidth + ReaderLabelControlGap +
                    readerNumberControlWidth(valueWidth, metrics.numberSideButtonWidth) <= cellWidth
                ReaderTypographyCellLayout(stacked = !fits, numberValueWidth = valueWidth)
            } else {
                val options = item.choiceOptions(view)
                if (options == null) {
                    return@map ReaderTypographyCellLayout()
                }
                val labelWidth = measure(item.label, bodyStyle)
                val fits = labelWidth + ReaderLabelControlGap + choiceControlWidth(options) <= cellWidth
                if (!fits) {
                    ReaderTypographyCellLayout(stacked = true)
                } else {
                    ReaderTypographyCellLayout(stacked = false)
                }
            }
        }
        val cellHeights = row.items.mapIndexed { index, item ->
            val layout = cells[index]
            when {
                layout.numberValueWidth != null -> {
                    if (layout.stacked) metrics.stackedRowHeightDp else READER_ROW_HEIGHT_DP
                }
                item.choiceOptions(view) != null -> {
                    if (layout.stacked) {
                        metrics.stackedRowHeightDp
                    } else {
                        READER_ROW_HEIGHT_DP + (customFontName(
                            item.fontSelection(view.style),
                            fontOptions,
                        )?.let { READER_FONT_NAME_HEIGHT_DP } ?: 0)
                    }
                }
                else -> READER_ROW_HEIGHT_DP
            }
        }
        ReaderTypographyRowLayout(
            row = row,
            cells = cells,
            heightDp = cellHeights.maxOrNull() ?: 0,
        )
    }
}

/** 组合内取当前弹框内容宽度，并按实际字体测量结果记住这一页的布局。 */
@Composable
internal fun rememberReaderTypographyRowLayouts(
    rows: List<ReaderTypographyRow>,
    view: ReaderTypographyView,
    fontOptions: List<ReaderFontOption>,
    contentWidth: Dp,
    metrics: ReaderTypographyMetrics = readerTypographyMetrics(contentWidth),
): List<ReaderTypographyRowLayout> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val bodyStyle = EInkTheme.typography.bodyMedium
    val valueStyle = EInkTheme.typography.labelMedium
    return remember(rows, view.style, view.titleSizeFollowBody, view.catalog, fontOptions, contentWidth, metrics, density, bodyStyle, valueStyle, measurer) {
        resolveReaderTypographyRowLayouts(
            rows = rows,
            view = view,
            fontOptions = fontOptions,
            contentWidth = contentWidth,
            measure = { text, style ->
                with(density) {
                    measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toDp()
                }
            },
            bodyStyle = bodyStyle,
            valueStyle = valueStyle,
            metrics = metrics,
        )
    }
}
