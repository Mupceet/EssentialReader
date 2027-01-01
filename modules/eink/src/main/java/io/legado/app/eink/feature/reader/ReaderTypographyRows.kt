package io.legado.app.eink.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.contract.ReaderFontArea
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.designsystem.content.EInkListItem
import io.legado.app.eink.designsystem.content.EInkListItemArrow
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkButton
import io.legado.app.eink.designsystem.control.EInkSegmentedButton
import io.legado.app.eink.designsystem.control.EInkSliderLabelWidth
import io.legado.app.eink.designsystem.control.EInkSliderRow
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme
import io.legado.app.eink.feature.reader.ReaderTypographyItem.*
import kotlin.math.roundToInt

/*
 * 排版设置的格子组件（设计 §6）。排版弹框与高亮规则编辑页共用同一套
 * Setting*Cell 里的开关 / 跳转等单行形态。
 *
 * [ReaderTypographyCell] 对 [ReaderTypographyItem] 逐项接线：页面定义层只
 * 回答「哪一格」，这里回答「怎么画、值从哪读、点了写哪」。不做通用动态表单。
 *
 * 弹框内的窄屏重排（2026-12-29 手机宽度反馈），控件尺寸按内容宽度分档：
 * - 分段 / 字体格：标签 + 自适应分段按钮放得下则单行 48dp；放不下则标签
 *   在上、按钮在下（按控件尺寸档 64 / 68 / 72dp）。按钮宽度按文案收紧，
 *   宽屏档放大最小段宽与留白；
 * - 数值格：紧凑步进控件（左减 / 中值 / 右加），步进按钮宽、中间值宽与
 *   控件高均随内容宽度分档放大；中值点击开数值输入框并提示范围，不再拖动；
 *   两列数值行尽量单行，放不下才回退标签在上；
 * - 自定义字体名是展开项：单行时另起一行，双行时并入标签行右侧；
 * - 行高由 [ReaderTypographyLayout] 按实际可用宽度算好，分页按它拆页；
 * - 跳转格（槽位内容、分段判断符）仍是标签在左、当前值靠右加箭头的列表行；
 *   开关、跳转等单行格沿用 [SettingToggleCell] / [SettingNavCell]。
 *
 * 高亮规则编辑页与首层面板仍走旧的拖动滑条 / 两行滑条（[SettingSliderCell]、
 * [EInkSliderRow]），不随本弹框的窄屏重排变化。
 */

/** 一段的宽度（dp）：开关单钮与分段按钮的每一段都是这个宽。 */
private val SegmentWidth = 80.dp

/** 一段里文案两侧的内边距合计（选中态各留 8dp）。 */
private val SegmentPadding = 16.dp

/** 段宽在实测文案外再留的余量（避免实测与排版取整差把最后一字裁掉）。 */
private val SegmentTextSlack = 2.dp

/** 两行滑条格的上行高度（dp）：标签与数值一行。 */
private val SliderCellHeaderHeight = 24.dp

/** 设计系统列表行的尾部内容高度：单行跳转格的尾部（当前值 + 箭头）。 */
private val NavTrailingHeight = 36.dp

/** 设计系统列表行的纵向内边距：6dp × 2 + 36dp 尾部 = 48dp，行高不随字号缩放变化。 */
internal val ReaderRowVerticalPadding = 6.dp

/** 格组件读取的数据（样式快照之外的部分）。 */
@Stable
internal class ReaderTypographyRowData(
    val style: ReaderTextStyle,
    val titleSizeFollowBody: Boolean,
    val fontOptions: List<ReaderFontOption>,
    val chineseConverterType: Int,
)

/** 用户动作：全部转发 ViewModel 写入口，格组件不持有排版状态。 */
@Stable
internal class ReaderTypographyActions(
    val setBodySize: (Int) -> Unit,
    val setBodyLetterSpacing: (Int) -> Unit,
    val setBodyIndent: (Int) -> Unit,
    val setBodyLineSpacing: (Int) -> Unit,
    val setBodyParagraphSpacing: (Int) -> Unit,
    val setBodyFont: (ReaderFontSelection) -> Unit,
    val setBodyWeight: (Int) -> Unit,
    val setBodyItalic: (Boolean) -> Unit,
    val setChineseConverterType: (Int) -> Unit,
    val setBodyPaddingTop: (Int) -> Unit,
    val setBodyPaddingBottom: (Int) -> Unit,
    val setBodyPaddingLeft: (Int) -> Unit,
    val setBodyPaddingRight: (Int) -> Unit,
    val setBodyFullJustify: (Boolean) -> Unit,
    val setBodyBottomJustify: (Boolean) -> Unit,
    val setBodyUnderline: (Boolean) -> Unit,
    val setBodyUnderlineWidth: (Int) -> Unit,
    val setBodyUnderlineOffset: (Int) -> Unit,
    val setBodyUnderlineExtend: (Boolean) -> Unit,
    val setBodyUnderlineDashed: (Boolean) -> Unit,
    val setBodyUnderlineDashOn: (Int) -> Unit,
    val setBodyUnderlineDashOff: (Int) -> Unit,
    val setTitleSize: (Int) -> Unit,
    val setTitleSizeFollowBody: (Boolean) -> Unit,
    val setTitleFont: (ReaderFontSelection) -> Unit,
    val setTitleWeight: (Int) -> Unit,
    val setTitleMode: (Int) -> Unit,
    val setTitleTopSpacing: (Int) -> Unit,
    val setTitleBottomSpacing: (Int) -> Unit,
    val setTitleLineSpacing: (Int) -> Unit,
    val setTitleSegmentMode: (Int) -> Unit,
    val setTitleSegmentDistance: (Int) -> Unit,
    val setTitleSegmentScale: (Int) -> Unit,
    val setTitleSegmentSpacing: (Int) -> Unit,
    val setTitleSegmentDelimiter: (String) -> Unit,
    val setHeaderMode: (Int) -> Unit,
    val setHeaderFont: (ReaderFontSelection) -> Unit,
    val setHeaderSize: (Int) -> Unit,
    val setHeaderDivider: (Boolean) -> Unit,
    val setHeaderPaddingTop: (Int) -> Unit,
    val setHeaderPaddingBottom: (Int) -> Unit,
    val setHeaderPaddingLeft: (Int) -> Unit,
    val setHeaderPaddingRight: (Int) -> Unit,
    val setFooterVisible: (Boolean) -> Unit,
    val setFooterFollowHeader: (Boolean) -> Unit,
    val setFooterFont: (ReaderFontSelection) -> Unit,
    val setFooterSize: (Int) -> Unit,
    val setFooterDivider: (Boolean) -> Unit,
    val setFooterPaddingTop: (Int) -> Unit,
    val setFooterPaddingBottom: (Int) -> Unit,
    val setFooterPaddingLeft: (Int) -> Unit,
    val setFooterPaddingRight: (Int) -> Unit,
    /** 槽位内容类型（页眉/页脚左中右）；[item] 为目标槽位格。 */
    val setTipContent: (ReaderTypographyItem, Int) -> Unit,
    /** 槽位内容选「自定义」：内容类型与模板一次写回；[item] 为目标槽位格。 */
    val setTipTemplate: (ReaderTypographyItem, String) -> Unit,
    /** 进入完整的字体设置页，按区域（正文 / 标题 / 页眉 / 页脚）分流写入。 */
    val onOpenFontSettings: (ReaderFontArea) -> Unit,
    /** 进入高亮规则管理页（宿主提供该能力时才有这一格）。 */
    val onOpenHighlightRules: () -> Unit,
) {
    /** 数值格统一写入口：布局与格组件只认这一份行项 → 写口映射。 */
    fun setNumber(item: ReaderTypographyItem, value: Int) {
        when (item) {
            BODY_SIZE -> setBodySize(value)
            BODY_WEIGHT_CUSTOM -> setBodyWeight(value)
            BODY_LINE_SPACING -> setBodyLineSpacing(value)
            BODY_PARAGRAPH_SPACING -> setBodyParagraphSpacing(value)
            BODY_INDENT -> setBodyIndent(value)
            BODY_LETTER_SPACING -> setBodyLetterSpacing(value)
            BODY_PADDING_TOP -> setBodyPaddingTop(value)
            BODY_PADDING_BOTTOM -> setBodyPaddingBottom(value)
            BODY_PADDING_LEFT -> setBodyPaddingLeft(value)
            BODY_PADDING_RIGHT -> setBodyPaddingRight(value)
            UNDERLINE_WIDTH -> setBodyUnderlineWidth(value)
            UNDERLINE_OFFSET -> setBodyUnderlineOffset(value)
            UNDERLINE_DASH_ON -> setBodyUnderlineDashOn(value)
            UNDERLINE_DASH_OFF -> setBodyUnderlineDashOff(value)
            TITLE_SIZE_CUSTOM -> setTitleSize(value)
            TITLE_WEIGHT_CUSTOM -> setTitleWeight(value)
            TITLE_TOP_SPACING -> setTitleTopSpacing(value)
            TITLE_BOTTOM_SPACING -> setTitleBottomSpacing(value)
            TITLE_SEGMENT_DISTANCE -> setTitleSegmentDistance(value)
            TITLE_LINE_SPACING -> setTitleLineSpacing(value)
            TITLE_SEGMENT_SCALE -> setTitleSegmentScale(value)
            TITLE_SEGMENT_SPACING -> setTitleSegmentSpacing(value)
            HEADER_SIZE -> setHeaderSize(value)
            HEADER_PADDING_TOP -> setHeaderPaddingTop(value)
            HEADER_PADDING_BOTTOM -> setHeaderPaddingBottom(value)
            HEADER_PADDING_LEFT -> setHeaderPaddingLeft(value)
            HEADER_PADDING_RIGHT -> setHeaderPaddingRight(value)
            FOOTER_SIZE -> setFooterSize(value)
            FOOTER_PADDING_TOP -> setFooterPaddingTop(value)
            FOOTER_PADDING_BOTTOM -> setFooterPaddingBottom(value)
            FOOTER_PADDING_LEFT -> setFooterPaddingLeft(value)
            FOOTER_PADDING_RIGHT -> setFooterPaddingRight(value)
            else -> error("不是数值格：$item")
        }
    }
}

/**
 * 一行：一列通栏；两列时每格等分。两列数值格之间用弹框专用的紧凑间距
 * [ReaderPairGap]；单数值行仍由左侧标签与右半控件组成（标签列宽为原口径），
 * 这样单行与双列行的控件都能在手机窄屏里放下。行高取 [layout] 预计算值
 * （标签在上 / 控件在下时随控件尺寸档变化）。并排只允许滑条格
 * （页面定义层已校验）。
 */
@Composable
internal fun ReaderTypographyCellRow(
    row: ReaderTypographyRow,
    layout: ReaderTypographyRowLayout,
    cell: @Composable (ReaderTypographyItem, ReaderTypographyCellLayout) -> Unit,
) {
    val single = row.items.singleOrNull()
    if (row.columns == 2 && single != null && single.type.isSliderFamily) {
        // 单数值行（无并列）：标签在左半（可空），控件占右半。标签列宽与
        // 原来的单行口径一致。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.heightDp.dp),
            horizontalArrangement = Arrangement.spacedBy(CELL_GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (single.type != ReaderRowType.BARE_SLIDER) CellLabel(single.label)
            }
            CompositionLocalProvider(LocalBareSliderRow provides true) {
                Box(modifier = Modifier.weight(1f)) {
                    cell(single, layout.cells.first())
                }
            }
        }
        return
    }
    if (row.columns == 1) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.heightDp.dp),
        ) {
            cell(row.items.single(), layout.cells.single())
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(layout.heightDp.dp),
        horizontalArrangement = Arrangement.spacedBy(ReaderPairGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(row.columns) { column ->
            Box(modifier = Modifier.weight(1f)) {
                row.items.getOrNull(column)?.let { item ->
                    cell(item, layout.cells[column])
                }
            }
        }
    }
}

/**
 * 格组件。[onPick] / [onEditText] 由容器提供：槽位内容的选择打开弹框内的
 * 选项列表、分段判断符打开录入弹框，容器据此接管它们的开合。字体格直接
 * 跳转完整的字体设置页；下划线入口格打开弹框内的下划线二级配置界面。
 *
 * [layout] 是弹框按当前可用宽度预计算出的单行 / 标签在上决定；数值格的
 * [onEditNumber] 由主弹框接管，打开数值录入弹框（这里不做拖动滑条）。
 */
@Composable
internal fun ReaderTypographyCell(
    item: ReaderTypographyItem,
    view: ReaderTypographyView,
    catalog: ReaderStyleCatalog,
    data: ReaderTypographyRowData,
    actions: ReaderTypographyActions,
    layout: ReaderTypographyCellLayout,
    onPick: (ReaderTypographyItem) -> Unit = {},
    onEditText: (ReaderTypographyItem) -> Unit = {},
    onOpenUnderline: () -> Unit = {},
    onEditNumber: (ReaderNumberEdit) -> Unit = {},
) {
    val style = data.style
    val number = item.numberSpec(view)
    if (number != null) {
        NumberCell(
            item = item,
            spec = number,
            layout = layout,
            onEditNumber = onEditNumber,
            onSetValue = { value -> actions.setNumber(item, value) },
        )
        return
    }
    when (item) {
        // 系统默认 / 系统衬线 / 系统等宽直接写入；「自定义」跳完整的字体设置页
        BODY_FONT -> BodyFontCell(item, style.bodyFont, data, actions, layout.stacked)
        BODY_WEIGHT -> WeightCell(item, view, style.bodyWeight, layout.stacked, actions.setBodyWeight)
        BODY_ITALIC -> ToggleCell(item, style.bodyItalic ?: false, actions.setBodyItalic)
        // 宿主默认（读回 null 时）为两端对齐
        BODY_ALIGNMENT -> ToggleCell(item, style.bodyFullJustify != false, actions.setBodyFullJustify)
        BODY_BOTTOM_JUSTIFY -> ToggleCell(item, style.bodyBottomJustify ?: true, actions.setBodyBottomJustify)
        UNDERLINE_STYLE -> ReaderChoiceCell(
            label = item.label,
            options = requireNotNull(item.choiceOptions(view)),
            selected = when {
                style.bodyUnderline != true -> 0
                style.bodyUnderlineDashed == true -> 2
                else -> 1
            },
            stacked = layout.stacked,
        ) { choice ->
            // 一格驱动两个参数：总开关 + 虚线开关（选「无」不改虚线开关）
            actions.setBodyUnderline(choice != 0)
            if (choice != 0) actions.setBodyUnderlineDashed(choice == 2)
        }
        UNDERLINE_ENTRY -> SettingNavCell(
            label = item.label,
            value = underlineStyleLabel(style),
            onClickLabel = "打开下划线设置",
            onClick = onOpenUnderline,
        )
        UNDERLINE_EXTEND -> ToggleCell(
            item, style.bodyUnderlineExtend ?: false, actions.setBodyUnderlineExtend,
        )
        TITLE_SIZE -> TitleSizeCell(view, layout.stacked, actions)
        TITLE_FONT -> InheritFontCell(item, style.titleFont, data, actions, layout.stacked)
        TITLE_WEIGHT -> WeightCell(item, view, style.titleWeight, layout.stacked, actions.setTitleWeight)
        TITLE_MODE -> ReaderChoiceCell(
            item.label,
            options = requireNotNull(item.choiceOptions(view)),
            selected = style.titleMode ?: 0,
            stacked = layout.stacked,
            onSelect = actions.setTitleMode,
        )
        TITLE_SEGMENT_MODE -> ReaderChoiceCell(
            item.label,
            options = requireNotNull(item.choiceOptions(view)),
            selected = style.titleSegmentMode ?: 0,
            stacked = layout.stacked,
            onSelect = actions.setTitleSegmentMode,
        )
        TITLE_SEGMENT_DELIMITER -> SettingNavCell(
            label = if (style.titleSegmentMode == 3) "正则" else item.label,
            value = style.titleSegmentDelimiter.orEmpty().ifBlank { "未设置" },
            onClickLabel = "编辑分段判断符",
            onClick = { onEditText(item) },
        )
        HEADER_MODE -> ReaderChoiceCell(
            item.label,
            options = requireNotNull(item.choiceOptions(view)),
            selected = style.headerMode ?: 0,
            stacked = layout.stacked,
            onSelect = actions.setHeaderMode,
        )
        HEADER_LEFT_CONTENT -> ContentCell(item, catalog, style, onPick)
        HEADER_MIDDLE_CONTENT -> ContentCell(item, catalog, style, onPick)
        HEADER_RIGHT_CONTENT -> ContentCell(item, catalog, style, onPick)
        HEADER_FONT -> InheritFontCell(item, style.headerFont, data, actions, layout.stacked)
        HEADER_DIVIDER -> ToggleCell(item, style.headerDivider ?: false, actions.setHeaderDivider)
        FOOTER_VISIBILITY -> ReaderChoiceCell(
            label = item.label,
            options = requireNotNull(item.choiceOptions(view)),
            selected = if (style.footerVisible == false) 1 else 0,
            stacked = layout.stacked,
            onSelect = { choice -> actions.setFooterVisible(choice == 0) },
        )
        FOOTER_LEFT_CONTENT -> ContentCell(item, catalog, style, onPick)
        FOOTER_MIDDLE_CONTENT -> ContentCell(item, catalog, style, onPick)
        FOOTER_RIGHT_CONTENT -> ContentCell(item, catalog, style, onPick)
        FOOTER_FOLLOW_HEADER -> ToggleCell(
            item, style.footerFollowHeader ?: true, actions.setFooterFollowHeader,
        )
        FOOTER_FONT -> InheritFontCell(item, style.footerFont, data, actions, layout.stacked)
        FOOTER_DIVIDER -> ToggleCell(item, style.footerDivider ?: true, actions.setFooterDivider)
        CHINESE_CONVERTER -> ReaderChoiceCell(
            item.label,
            // 关闭 / 繁转简 / 简转繁（转发宿主阅读设置，与完整模式同键）
            options = requireNotNull(item.choiceOptions(view)),
            selected = data.chineseConverterType,
            stacked = layout.stacked,
            onSelect = actions.setChineseConverterType,
        )
        // 跳转格不带当前值：规则是一份清单，没有单一取值可显示
        HIGHLIGHT_RULES -> SettingNavCell(
            label = item.label,
            value = "",
            onClickLabel = "打开高亮规则",
            onClick = actions.onOpenHighlightRules,
        )
        // 数值格已在函数开头按 numberSpec 统一走 NumberCell；这里只为穷尽性保留
        BODY_SIZE, BODY_WEIGHT_CUSTOM, BODY_LINE_SPACING, BODY_PARAGRAPH_SPACING,
        BODY_INDENT, BODY_LETTER_SPACING, BODY_PADDING_TOP, BODY_PADDING_BOTTOM,
        BODY_PADDING_LEFT, BODY_PADDING_RIGHT, UNDERLINE_WIDTH, UNDERLINE_OFFSET,
        UNDERLINE_DASH_ON, UNDERLINE_DASH_OFF, TITLE_SIZE_CUSTOM, TITLE_WEIGHT_CUSTOM,
        TITLE_TOP_SPACING, TITLE_BOTTOM_SPACING, TITLE_SEGMENT_DISTANCE, TITLE_LINE_SPACING,
        TITLE_SEGMENT_SCALE, TITLE_SEGMENT_SPACING, HEADER_SIZE, HEADER_PADDING_TOP,
        HEADER_PADDING_BOTTOM, HEADER_PADDING_LEFT, HEADER_PADDING_RIGHT, FOOTER_SIZE,
        FOOTER_PADDING_TOP, FOOTER_PADDING_BOTTOM, FOOTER_PADDING_LEFT, FOOTER_PADDING_RIGHT ->
            error("数值格应由 numberSpec 处理：$item")
    }
}

/** 下划线当前线型文案（入口跳转格与二级界面共用）。 */
private fun underlineStyleLabel(style: ReaderTextStyle): String = when {
    style.bodyUnderline != true -> "无"
    style.bodyUnderlineDashed == true -> "虚线"
    else -> "实线"
}

// ====================================================================
// 格形态
//
// 标签在左、控件靠右的单行格（开关 / 互斥选项 / 跳转）与两行滑条格抽成按
// 标签的通用件（Setting*Cell）：排版弹框的开关 / 跳转与高亮规则编辑页共用；
// 弹框的选项 / 数值 / 字体行则按窄屏重排换成 ReaderChoiceCell / NumberCell /
// FontCell，高亮规则编辑页维持原有的两行滑条与定宽分段。
// ====================================================================

/**
 * 旧两行滑条格（高亮规则编辑页在用）：上行标签，下行 − 滑条 ＋ 占满格宽，
 * 数值印在滑块上。[valueRange] 与 [value] 都是整型档位，浮点参数由调用方
 * 换算。排版弹框的数值格已改用紧凑步进（[NumberCell]）。
 */
/**
 * 单滑条行（无并列）标记：滑条格免去自身的标签行，命名由行左侧的标签
 * 承担（可空，见 [ReaderTypographyCellRow]）。
 */
private val LocalBareSliderRow = staticCompositionLocalOf { false }

@Composable
internal fun SettingSliderCell(
    label: String,
    value: Int,
    valueRange: IntRange,
    valueLabel: (Int) -> String,
    onSetValue: (Int) -> Unit,
) {
    if (LocalBareSliderRow.current) {
        EInkSliderRow(
            label = null,
            value = value,
            valueRange = valueRange,
            thumbLabel = valueLabel,
            onSetValue = onSetValue,
        )
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SliderCellHeaderHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CellLabel(label)
        }
        EInkSliderRow(
            label = null,
            value = value,
            valueRange = valueRange,
            thumbLabel = valueLabel,
            onSetValue = onSetValue,
        )
    }
}

/**
 * 弹框内数值格：紧凑步进控件。单行时标签在左、控件靠右；按可用宽度放不下
 * 时走 [layout] 的标签在上 / 控件在下（行高随控件尺寸档）；单数值行由行左侧
 * 承担标签，这里只画控件。点数值不在这条格子里拖，而是交给主弹框的输入弹框。
 */
@Composable
private fun NumberCell(
    item: ReaderTypographyItem,
    spec: ReaderNumberSpec,
    layout: ReaderTypographyCellLayout,
    onEditNumber: (ReaderNumberEdit) -> Unit,
    onSetValue: (Int) -> Unit,
) {
    val valueText = spec.valueLabel(spec.value)
    val metrics = LocalReaderTypographyMetrics.current
    val stepGlyphStyle = if (metrics.controlHeight > ReaderControlHeight) {
        EInkTheme.typography.titleLarge
    } else {
        EInkTheme.typography.titleMedium
    }
    val edit = ReaderNumberEdit(
        label = item.label,
        currentValue = spec.value,
        valueRange = spec.valueRange,
        valueLabel = spec.valueLabel,
        onSetValue = onSetValue,
    )
    val control: @Composable () -> Unit = {
        ReaderNumberStepper(
            label = item.label,
            valueText = valueText,
            valueWidth = layout.numberValueWidth ?: metrics.numberValueMinWidth,
            sideButtonWidth = metrics.numberSideButtonWidth,
            height = metrics.controlHeight,
            glyphStyle = stepGlyphStyle,
            onDecrement = {
                onSetValue((spec.value - 1).coerceIn(spec.valueRange.first, spec.valueRange.last))
            },
            onIncrement = {
                onSetValue((spec.value + 1).coerceIn(spec.valueRange.first, spec.valueRange.last))
            },
            onEditValue = { onEditNumber(edit) },
            decrementEnabled = spec.value > spec.valueRange.first,
            incrementEnabled = spec.value < spec.valueRange.last,
            modifier = Modifier,
        )
    }
    if (LocalBareSliderRow.current) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(READER_ROW_HEIGHT_DP.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            control()
        }
        return
    }
    if (layout.stacked) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.stackedRowHeightDp.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(READER_STACKED_LABEL_HEIGHT_DP.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CellLabel(item.label, modifier = Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(ReaderStackedGap))
            control()
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(READER_ROW_HEIGHT_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CellLabel(item.label, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(ReaderLabelControlGap))
        control()
    }
}

/**
 * 弹框内分段格：标签 + 自适应分段按钮。标签与按钮放得下就单行（48）；
 * 放不下则标签在上、按钮在下（行高随控件尺寸档变化）；按钮按文案收紧、
 * 不再等宽，长文案不再被裁。字体格的 [trailing] 用于双行时把自定义字体名
 * 放在标签行右侧。
 */
@Composable
private fun ReaderChoiceCell(
    label: String,
    options: List<String>,
    selected: Int,
    stacked: Boolean,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onSelect: (Int) -> Unit,
) {
    val metrics = LocalReaderTypographyMetrics.current
    if (stacked) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.stackedRowHeightDp.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(READER_STACKED_LABEL_HEIGHT_DP.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CellLabel(label, modifier = Modifier.weight(1f))
                trailing?.invoke(this)
            }
            Spacer(modifier = Modifier.height(ReaderStackedGap))
            ReaderChoiceControl(options, selected, onSelect, metrics)
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(READER_ROW_HEIGHT_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CellLabel(label, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(ReaderLabelControlGap))
        ReaderChoiceControl(options, selected, onSelect, metrics)
    }
}

@Composable
private fun ReaderChoiceControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    metrics: ReaderTypographyMetrics,
) {
    EInkSegmentedButton(
        options = options,
        selectedIndex = selected,
        onSelect = onSelect,
        distributeEvenly = false,
        optionHorizontalPadding = metrics.choiceOptionPadding,
        optionMinWidth = metrics.choiceMinOptionWidth,
        height = metrics.controlHeight,
    )
}

/**
 * 首层面板的正文字体四段选择：左侧「字体」标签与下方四条滑条标签对齐；
 * 系统默认 / 系统衬线 / 系统等宽 / 自定义四段均分余下宽度；「自定义」只
 * 跳转字体设置页并保持选中，本行不展开字体名。手机窄屏四段放不下时整排
 * 收缩字号（不裁字，见 [EInkSegmentedButton.autoShrinkText]）。
 */
@Composable
internal fun ReaderQuickFontRow(
    selection: ReaderFontSelection?,
    actions: ReaderTypographyActions,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = EInkSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EInkSpacing.xs),
    ) {
        EInkText(
            text = "字体",
            modifier = Modifier.widthIn(min = EInkSliderLabelWidth),
            style = EInkTheme.typography.bodyMedium,
        )
        EInkSegmentedButton(
            options = BODY_FONT_OPTIONS,
            selectedIndex = bodyFontOptionIndex(selection),
            onSelect = { index ->
                BODY_FONT_PRESETS.getOrNull(index)?.let(actions.setBodyFont)
                    ?: actions.onOpenFontSettings(ReaderFontArea.BODY)
            },
            modifier = Modifier.weight(1f),
            distributeEvenly = true,
            autoShrinkText = true,
        )
    }
}

/**
 * 首层面板的快捷滑条行：标签在左（最小 64dp，长标签展开），滑条占满余下
 * 宽度——比弹框里的半行滑条更长，便于拖动。
 */
@Composable
internal fun ReaderQuickSliderRow(
    item: ReaderTypographyItem,
    catalog: ReaderStyleCatalog,
    data: ReaderTypographyRowData,
    actions: ReaderTypographyActions,
) {
    val style = data.style
    val range = catalog.intRange(item.paramIds.first())
    when (item) {
        BODY_SIZE -> EInkSliderRow(
            label = item.label,
            value = style.textSize,
            valueRange = range,
            thumbLabel = { "$it" },
            onSetValue = actions.setBodySize,
        )
        BODY_INDENT -> EInkSliderRow(
            label = item.label,
            value = style.indentChars,
            valueRange = range,
            thumbLabel = { "${it}字" },
            onSetValue = actions.setBodyIndent,
        )
        BODY_LINE_SPACING -> EInkSliderRow(
            label = item.label,
            value = style.lineSpacing,
            valueRange = range,
            thumbLabel = { "%.1f倍".format(it / 10f) },
            onSetValue = actions.setBodyLineSpacing,
        )
        BODY_PARAGRAPH_SPACING -> EInkSliderRow(
            label = item.label,
            value = style.paragraphSpacing,
            valueRange = range,
            thumbLabel = { "%.1f行".format(it / 10f) },
            onSetValue = actions.setBodyParagraphSpacing,
        )
        else -> error("不是快捷面板的滑条项：$item")
    }
}

/** 开关格：标签在左，右缘一枚「开 / 关」单钮（开启实心）。 */
@Composable
internal fun SettingToggleCell(
    label: String,
    checked: Boolean,
    height: Dp = ReaderControlHeight,
    onSetValue: (Boolean) -> Unit,
) {
    ControlRow(label = label, controlWidth = SegmentWidth) {
        EInkButton(
            text = if (checked) "开" else "关",
            onClick = { onSetValue(!checked) },
            modifier = Modifier.width(SegmentWidth),
            selected = checked,
            role = Role.Switch,
            height = height,
        )
    }
}

/** 排版设置的开关格：标签取行项名。 */
@Composable
private fun ToggleCell(item: ReaderTypographyItem, checked: Boolean, onSetValue: (Boolean) -> Unit) {
    SettingToggleCell(
        label = item.label,
        checked = checked,
        onSetValue = onSetValue,
        height = LocalReaderTypographyMetrics.current.controlHeight,
    )
}

/** 正文字体的系统预设（协议取值；未设置即系统默认）。 */
private val BODY_FONT_PRESETS = listOf(
    ReaderFontSelection.Sans,
    ReaderFontSelection.Serif,
    ReaderFontSelection.Mono,
)

/**
 * 正文字体格：系统默认 / 系统衬线 / 系统等宽 / 自定义四段。前三段选中即
 * 写入；「自定义」跳转完整的字体设置页选字体文件，当前已是字体文件时
 * 选中「自定义」。字体名作为展开项：单行时在下方另起一行，双行时放在
 * 标签行右侧。
 */
@Composable
private fun BodyFontCell(
    item: ReaderTypographyItem,
    selection: ReaderFontSelection?,
    data: ReaderTypographyRowData,
    actions: ReaderTypographyActions,
    stacked: Boolean,
) {
    FontCell(
        label = item.label,
        options = BODY_FONT_OPTIONS,
        selected = bodyFontOptionIndex(selection),
        customName = customFontName(selection, data.fontOptions),
        stacked = stacked,
    ) { index ->
        BODY_FONT_PRESETS.getOrNull(index)
            ?.let(actions.setBodyFont)
            ?: actions.onOpenFontSettings(item.fontArea)
    }
}

/** 跟随类字体格（标题 / 页眉 / 页脚）：跟随正文 / 自定义两段，行为同 [BodyFontCell]。 */
@Composable
private fun InheritFontCell(
    item: ReaderTypographyItem,
    selection: ReaderFontSelection?,
    data: ReaderTypographyRowData,
    actions: ReaderTypographyActions,
    stacked: Boolean,
) {
    val setFont = when (item) {
        TITLE_FONT -> actions.setTitleFont
        HEADER_FONT -> actions.setHeaderFont
        else -> actions.setFooterFont
    }
    FontCell(
        label = item.label,
        options = INHERIT_FONT_OPTIONS,
        // 宿主把「与正文同路径」也读回为跟随态：不是字体文件即跟随
        selected = if (selection is ReaderFontSelection.File) 1 else 0,
        customName = customFontName(selection, data.fontOptions),
        stacked = stacked,
    ) { index ->
        if (index == 0) setFont(ReaderFontSelection.FollowBody) else actions.onOpenFontSettings(item.fontArea)
    }
}

/**
 * 字体格的共用骨架：标签 + 自适应分段按钮。当前是字体文件时，字体名
 * 作为展开项跟随布局走：双行时放标签行右侧，单行时另起一行靠右。
 */
@Composable
private fun FontCell(
    label: String,
    options: List<String>,
    selected: Int,
    customName: String?,
    stacked: Boolean,
    onSelect: (Int) -> Unit,
) {
    if (stacked) {
        ReaderChoiceCell(
            label = label,
            options = options,
            selected = selected,
            onSelect = onSelect,
            stacked = true,
            trailing = customName?.let { name ->
                {
                    Spacer(modifier = Modifier.width(EInkSpacing.s))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        FontNameText(name)
                    }
                }
            },
        )
        return
    }
    if (customName != null) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ReaderChoiceCell(
                label = label,
                options = options,
                selected = selected,
                onSelect = onSelect,
                stacked = false,
            )
            FontNameRow(customName)
        }
        return
    }
    ReaderChoiceCell(
        label = label,
        options = options,
        selected = selected,
        onSelect = onSelect,
        stacked = false,
    )
}

@Composable
private fun FontNameRow(name: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(READER_FONT_NAME_HEIGHT_DP.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FontNameText(name)
    }
}

@Composable
private fun FontNameText(name: String) {
    EInkText(
        text = name,
        style = EInkTheme.typography.labelMedium,
        color = EInkTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 互斥选项格：标签在左，右缘是几段相连的分段按钮（下标即取值）。 */
@Composable
internal fun SettingChoiceCell(
    label: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val segmentWidth = segmentWidth(options)
    ControlRow(label = label, controlWidth = segmentWidth * options.size) {
        EInkSegmentedButton(
            options = options,
            selectedIndex = selected,
            onSelect = onSelect,
            modifier = Modifier.width(segmentWidth * options.size),
        )
    }
}

/**
 * 一段的宽度：不小于 [SegmentWidth]；按最长文案的实测宽度（含字距，随界面
 * 字号缩放）+ 选中态两侧内边距 + 余量展开，保证「随正文一致」这类长文案
 * 选中时也不被裁掉。
 */
@Composable
internal fun segmentWidth(options: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = EInkTheme.typography.bodyMedium
    return remember(options, style, density, measurer) {
        val widest = options.maxOf { option ->
            measurer.measure(option, style, maxLines = 1, softWrap = false).size.width
        }
        maxOf(SegmentWidth, with(density) { widest.toDp() } + SegmentPadding + SegmentTextSlack)
    }
}

/** 单行格骨架：标签占剩余宽度（超长省略），控件靠格的右缘。 */
@Composable
internal fun ControlRow(label: String, controlWidth: Dp, control: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(READER_ROW_HEIGHT_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CellLabel(label, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(EInkSpacing.s))
        Box(modifier = Modifier.width(controlWidth), contentAlignment = Alignment.CenterEnd) { control() }
    }
}

@Composable
internal fun CellLabel(text: String, modifier: Modifier = Modifier) {
    EInkText(
        text = text,
        style = EInkTheme.typography.bodyMedium,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * 跳转格（列表行形态）：标签在左，当前值靠右加箭头，整行可点。[value]
 * 为空串时只有箭头（后面是一份清单、没有单一取值的格）。
 */
@Composable
internal fun SettingNavCell(label: String, value: String, onClickLabel: String, onClick: () -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        EInkListItem(
            headline = label,
            modifier = Modifier.height(READER_ROW_HEIGHT_DP.dp),
            onClick = onClick,
            onClickLabel = onClickLabel,
            headlineStyle = EInkTheme.typography.bodyMedium,
            contentPadding = PaddingValues(vertical = ReaderRowVerticalPadding),
            trailing = { contentColor ->
                // 当前值让出不到六成格宽：长字体名、长正则省略，不挤掉标签。
                // 值文本按权重让位（fill = false：够放时不占满），箭头恒得整宽
                Row(
                    modifier = Modifier
                        .widthIn(max = maxWidth * 0.6f)
                        .height(NavTrailingHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EInkText(
                        text = value,
                        color = contentColor,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(EInkSpacing.s))
                    EInkListItemArrow(contentColor = contentColor)
                }
            },
        )
    }
}

/** 槽位内容格：跳转格，当前内容类型靠右，点击打开弹框内的选项列表。 */
@Composable
private fun ContentCell(
    item: ReaderTypographyItem,
    catalog: ReaderStyleCatalog,
    style: ReaderTextStyle,
    onPick: (ReaderTypographyItem) -> Unit,
) {
    val choice = catalog.find(item.paramIds.single()) as? ReaderStyleParam.Choice
    val currentLabel = choice?.options
        ?.firstOrNull { it.value == item.contentValue(style) }
        ?.label
        ?.takeIf { it.isNotBlank() }
        ?: "未设置"
    SettingNavCell(
        label = item.label,
        value = currentLabel,
        onClickLabel = "选择${item.pickTitle}",
        onClick = { onPick(item) },
    )
}

/**
 * 字重格：细体 / 常规 / 粗体 / 自定义四段。进入自定义时按当前档位映射
 * 等效值，不写死默认；自定义滑条是其下的独立格（页面定义层按取值显隐）。
 * 宿主声明为预设档（[ReaderStyleParam.Presets]）时没有自定义段；声明为锁定
 * （[ReaderStyleParam.Locked]）时置灰呈现锁定值。
 */
@Composable
private fun WeightCell(
    item: ReaderTypographyItem,
    view: ReaderTypographyView,
    value: Int?,
    stacked: Boolean,
    onSetWeight: (Int) -> Unit,
) {
    val catalog = view.catalog
    val param = catalog.find(item.paramIds.first())
    when (param) {
        is ReaderStyleParam.Locked -> LockedCell(
            item.label, "${weightLabel(value ?: param.value.roundToInt())} · 固定",
        )
        else -> {
            // 未声明 / 不可用时格组件不会被调用（页面定义层已隐藏），此处仅兜底
            val shown = value ?: (param as? ReaderStyleParam.Presets)?.default
                ?: catalog.defaultInt(item.paramIds.first())
            val isCustom = shown !in WEIGHT_PRESET_VALUES
            val options = requireNotNull(item.choiceOptions(view))
            ReaderChoiceCell(
                label = item.label,
                options = options,
                selected = when {
                    !isCustom -> options.indexOf(weightLabel(shown))
                    "自定义" in options -> options.lastIndex
                    else -> -1
                },
                stacked = stacked,
            ) { index ->
                val preset = WEIGHT_PRESETS.firstOrNull { it.second == options[index] }?.first
                if (preset != null) onSetWeight(preset) else onSetWeight(presetToCustom(shown))
            }
        }
    }
}

private fun weightLabel(value: Int): String = WEIGHT_PRESETS.firstOrNull { it.first == value }?.second
    ?: value.toString()

/** 预设档 → 自定义等效值（与宿主 resolveWeight 同口径：1→900 / 2→300 / 其余→400）。 */
private fun presetToCustom(value: Int): Int = when (value) {
    1 -> 900
    2 -> 300
    else -> 400
}

/**
 * 标题字号格：随正文一致 / 自定义两段；自定义滑条是其下的独立格。宿主
 * 声明为锁定时置灰呈现锁定值，不提供两段。
 */
@Composable
private fun TitleSizeCell(
    view: ReaderTypographyView,
    stacked: Boolean,
    actions: ReaderTypographyActions,
) {
    val label = TITLE_SIZE.label
    when (val param = view.catalog.find(Ids.TITLE_SIZE)) {
        is ReaderStyleParam.Locked -> LockedCell(
            label, "${view.style.titleSize ?: param.value.roundToInt()} · 固定",
        )
        // 未声明 / 不可用 / 非连续档：格组件不会被调用，无呈现
        is ReaderStyleParam.Stepped -> if (param.available) {
            ReaderChoiceCell(
                label = label,
                options = requireNotNull(TITLE_SIZE.choiceOptions(view)),
                selected = if (view.titleSizeFollowBody) 0 else 1,
                stacked = stacked,
            ) { index -> actions.setTitleSizeFollowBody(index == 0) }
        }
        else -> Unit
    }
}

/** 锁定值格：值可见不可调，靠右置灰并标注「固定」。 */
@Composable
private fun LockedCell(label: String, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(READER_ROW_HEIGHT_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CellLabel(label, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(EInkSpacing.s))
        EInkText(
            text = text,
            color = EInkTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ====================================================================
// 弹框内的槽位内容选项列表
// ====================================================================

/** 选项列表的一行。 */
internal class ReaderPickRow(
    val key: String,
    val label: String,
    val onClick: () -> Unit,
    val selected: Boolean = false,
    val disabled: Boolean = false,
    /** 覆盖默认的无障碍动作名（如已选的「自定义」是重新编辑模板，不是「当前」）。 */
    val onClickLabel: String? = null,
)

/**
 * 槽位内容格的选项列表：取自目录选项；同栏其它槽已选的类型置灰（宿主只渲染
 * 第一个槽）。选项点击一律经 [onPick]，「自定义」是写类型还是先录模板由
 * 调用方决定。
 */
internal fun ReaderTypographyItem.contentPickRows(
    catalog: ReaderStyleCatalog,
    style: ReaderTextStyle,
    onPick: (Int) -> Unit,
): List<ReaderPickRow> {
    require(type == ReaderRowType.CONTENT_CHOICE) { "$name 不是槽位内容格" }
    val choice = catalog.find(paramIds.single()) as? ReaderStyleParam.Choice
    val disabled = disabledContentValues(this, style)
    return choice?.options.orEmpty().map { option ->
        val selected = option.value == contentValue(style)
        // 已选「自定义」且宿主提供模板录入时，再点即重新编辑模板
        val reeditTemplate = option.value == TIP_CONTENT_CUSTOM && selected &&
            templatePlaceholders(catalog) != null
        ReaderPickRow(
            key = "content:${option.value}",
            label = option.label,
            selected = selected,
            disabled = option.value in disabled,
            onClick = { onPick(option.value) },
            onClickLabel = if (reeditTemplate) "编辑自定义模板" else null,
        )
    }
}
