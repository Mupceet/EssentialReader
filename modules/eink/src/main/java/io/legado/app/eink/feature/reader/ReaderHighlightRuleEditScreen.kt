package io.legado.app.eink.feature.reader

import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.R
import io.legado.app.eink.app.EInkPagerInput
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleGrays
import io.legado.app.eink.contract.ReaderHighlightRuleLimits as Limits
import io.legado.app.eink.designsystem.R as DesignSystemR
import io.legado.app.eink.designsystem.control.EInkCheckbox
import io.legado.app.eink.designsystem.content.EInkHorizontalDivider
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkDialog
import io.legado.app.eink.designsystem.control.EInkSliderRow
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.navigation.EInkOperationBar
import io.legado.app.eink.designsystem.navigation.EInkOperationBarIcon
import io.legado.app.eink.designsystem.navigation.EInkPageArrows
import io.legado.app.eink.designsystem.navigation.EInkTabs
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/*
 * 高亮规则编辑页：三个页签（规则 / 样式 / 排版）里的设置行，改动留在草稿，
 * 底栏「保存」才落库；返回即放弃（与完整模式规则弹层一致）。
 *
 * 行是与更多排版设置弹框同一套格子（ReaderTypographyRows 的 Setting*Cell）：
 * 字号偏移用单行滑条；线宽 / 线距、字距前后、行距上下用双列滑条（标签在上、
 * 滑条在下），数值印在滑块上，开关与分段通栏靠右。取值格的形态按取值
 * 多少分流：颜色、下划线样式、应用排版点开**取值弹框**就地选（单选选定
 * 即回，应用排版是多选勾选框、返回键收起），不占一级导航；字体跳完整的
 * 字体设置页（与排版字体格同一界面，选定回填草稿即回）。
 */

/** 需要文本录入弹框的字段。 */
private enum class HighlightRuleTextField(val title: String) {
    NAME("规则名称"),
    PATTERN("匹配正则"),
    SAMPLE("示例文本"),
}

/** 同框选项列表里的一行。 */
private class PickOption(
    val label: String,
    val selected: Boolean,
    val onClickLabel: String,
    val onClick: () -> Unit,
    /** 色样（颜色选项）：画在文字左侧的小方块。 */
    val swatch: Color? = null,
    /** true = 多选形态：行首是勾选框，点选不离开列表。 */
    val checkbox: Boolean = false,
)

/** 草稿改动回调：对当前草稿套一次字段变更。 */
private typealias DraftChange = (ReaderHighlightRule) -> ReaderHighlightRule

/**
 * 编辑页（无状态，[state.editing] 非空时由 Route 组合）。根为 Box：取值、
 * 录入与删除确认弹框必须组合在全屏容器子级（EInkDialog 组合契约）。
 */
@Composable
internal fun ReaderHighlightRuleEditScreen(
    state: ReaderHighlightRuleViewModel.UiState,
    onIntent: (HighlightRuleIntent) -> Unit,
    onOpenFontPicker: () -> Unit,
) {
    val draft = state.editing ?: return
    val rule = draft.rule
    // 取值弹框是编辑页的本地状态：不占一级导航，页签保持在场
    var pick by remember { mutableStateOf<HighlightRulePick?>(null) }
    var textField by remember { mutableStateOf<HighlightRuleTextField?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    // 样式页的翻页状态提到编辑页：翻页组件放在底部操作栏，样式页只负责行区
    val stylePager = remember(draft.rule.id, draft.isNew) { StylePagerState() }

    val update: (DraftChange) -> Unit = { change ->
        onIntent(HighlightRuleIntent.UpdateDraft(change))
    }

    // 返回键：编辑页（不保存）；取值 / 录入 / 删除确认弹框各自接管返回键
    BackHandler { onIntent(HighlightRuleIntent.CancelEdit) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            PageTitle(if (draft.isNew) "新建规则" else "编辑规则")
            EInkHorizontalDivider()
            EInkTabs(
                labels = HighlightRuleEditPage.entries.map { it.label },
                selectedIndex = state.editPage.ordinal,
                onSelect = {
                    onIntent(HighlightRuleIntent.SelectPage(HighlightRuleEditPage.entries[it]))
                },
            )

            // 设置行两侧留页面边距：这套格在排版弹框里的留白由 EInkDialog
            // 的内容内边距给出，全屏页没有那一层，不加就贴到屏幕两侧。
            // 页签行在弹框里本来就是通栏的，不加
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = EInkSpacing.m),
            ) {
                when (state.editPage) {
                    HighlightRuleEditPage.RULE -> RulePage(
                        rule = rule,
                        state = state,
                        update = update,
                        onOpenPick = { pick = it },
                        onEditText = { textField = it },
                        onOpenFontPicker = onOpenFontPicker,
                    )

                    HighlightRuleEditPage.STYLE -> StylePage(
                        rule = rule,
                        state = state,
                        update = update,
                        onOpenPick = { pick = it },
                        onEditText = { textField = it },
                        onOpenFontPicker = onOpenFontPicker,
                        pager = stylePager,
                    )
                }
            }

            EInkOperationBar(
                tabs = emptyList(),
                selectedTabIndex = 0,
                onTabSelect = {},
                // 翻页箭头与字体选择页一致：始终显示，不展示页码，不可翻页时置灰
                showPageArrows = true,
                pageArrows = {
                    val current = stylePager.page.coerceIn(
                        0,
                        (stylePager.pageCount - 1).coerceAtLeast(0),
                    )
                    val onStyle = state.editPage == HighlightRuleEditPage.STYLE
                    EInkPageArrows(
                        pageUpEnabled = onStyle && current > 0,
                        pageDownEnabled = onStyle && current < stylePager.pageCount - 1,
                        onPageUp = {
                            if (onStyle) stylePager.page = (current - 1).coerceAtLeast(0)
                        },
                        onPageDown = {
                            if (onStyle) {
                                stylePager.page = (current + 1)
                                    .coerceAtMost(stylePager.pageCount - 1)
                            }
                        },
                    )
                },
                navigationIcon = {
                    EInkOperationBarIcon(
                        icon = painterResource(DesignSystemR.drawable.eink_ic_arrow_back),
                        contentDescription = "返回",
                        label = "不保存",
                        onClick = { onIntent(HighlightRuleIntent.CancelEdit) },
                    )
                },
                actions = {
                    EInkOperationBarIcon(
                        icon = painterResource(R.drawable.eink_ic_check),
                        contentDescription = "保存规则",
                        label = "保存",
                        enabled = !state.busy,
                        onClick = { onIntent(HighlightRuleIntent.Save) },
                    )
                    // 新建规则还没落库，没有可删的东西
                    if (!draft.isNew) {
                        EInkOperationBarIcon(
                            icon = painterResource(R.drawable.eink_ic_selection_delete),
                            contentDescription = "删除规则",
                            label = "删除",
                            enabled = !state.busy,
                            onClick = { confirmDelete = true },
                        )
                    }
                },
            )
        }

        when (val target = textField) {
            HighlightRuleTextField.NAME -> ReaderTextEntryDialog(
                title = target.title,
                initial = rule.name,
                confirmText = "应用",
                validate = { null },
                onConfirm = { text ->
                    update { it.copy(name = text) }
                    textField = null
                },
                onDismiss = { textField = null },
            )

            HighlightRuleTextField.PATTERN -> ReaderTextEntryDialog(
                title = target.title,
                initial = rule.pattern,
                confirmText = "应用",
                validate = ::validateHighlightPattern,
                multiline = true,
                onConfirm = { text ->
                    update { it.copy(pattern = text) }
                    textField = null
                },
                onDismiss = { textField = null },
            )

            HighlightRuleTextField.SAMPLE -> ReaderTextEntryDialog(
                title = target.title,
                initial = rule.previewSampleText(),
                confirmText = "应用",
                validate = { null },
                multiline = true,
                onConfirm = { text ->
                    update { it.copy(sampleText = text) }
                    textField = null
                },
                onDismiss = { textField = null },
            )

            null -> Unit
        }

        pick?.let { target ->
            HighlightRulePickDialog(
                pick = target,
                rule = rule,
                state = state,
                update = update,
                onDismiss = { pick = null },
            )
        }

        if (confirmDelete) {
            EInkDialog(
                onDismiss = { confirmDelete = false },
                title = "删除规则",
                confirmText = "删除",
                onConfirm = {
                    confirmDelete = false
                    onIntent(HighlightRuleIntent.Delete(rule.id))
                },
            ) {
                EInkText(
                    text = "确定删除「${rule.displayName()}」？删除后不可恢复。",
                    style = EInkTheme.typography.bodyMedium,
                )
            }
        }
    }
}

// ====================================================================
// 三个页签的设置行
// ====================================================================

/** 行组：组只作声明层归档，渲染时行与行直接相接（与排版弹框一致，2026-12-28 真机反馈）。 */
@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) { content() }
}

/** 规则页：名称 → 正则 → 作用范围 ｜ 启用 → 应用排版。 */
@Composable
private fun RulePage(
    rule: ReaderHighlightRule,
    state: ReaderHighlightRuleViewModel.UiState,
    update: (DraftChange) -> Unit,
    onOpenPick: (HighlightRulePick) -> Unit,
    onEditText: (HighlightRuleTextField) -> Unit,
    onOpenFontPicker: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Group {
            SettingNavCell(
                label = "名称",
                value = rule.name.ifBlank { "未命名" },
                onClickLabel = "编辑名称",
                onClick = { onEditText(HighlightRuleTextField.NAME) },
            )
            SettingNavCell(
                label = "正则",
                value = rule.pattern.ifBlank { "未设置" },
                onClickLabel = "编辑正则",
                onClick = { onEditText(HighlightRuleTextField.PATTERN) },
            )
            SettingChoiceCell(
                label = "作用范围",
                options = HIGHLIGHT_SCOPE_OPTIONS,
                selected = scopeIndex(rule.targetScope),
                onSelect = { index -> update { it.copy(targetScope = scopeValue(index)) } },
            )
        }
        Group {
            SettingToggleCell(label = "启用", checked = rule.enabled) { value ->
                update { it.copy(enabled = value) }
            }
            // 没有任何具名排版、规则也没绑定时没有可选的东西，整格不出
            if (state.profiles.isNotEmpty() || rule.profiles.isNotEmpty()) {
                SettingNavCell(
                    label = "应用排版",
                    value = profilesLabel(rule.profiles),
                    onClickLabel = "选择应用排版",
                    onClick = { onOpenPick(HighlightRulePick.PROFILES) },
                )
            }
        }
    }
}

/** 样式页翻页状态：样式页按可用高度算页数并同步，底部操作栏显示翻页箭头。 */
private class StylePagerState {
    var page by mutableIntStateOf(0)
    var pageCount by mutableIntStateOf(1)
}

/** 样式页的一行（翻页按行拆分，行不跨页）；高度与排版弹框同口径：单行 48、双列滑条行 72。 */
private enum class StyleRow(val heightDp: Int) {
    WEIGHT(READER_ROW_HEIGHT_DP),
    ITALIC(READER_ROW_HEIGHT_DP),
    FONT(READER_ROW_HEIGHT_DP),
    FONT_SIZE(READER_ROW_HEIGHT_DP),
    LETTER_SPACING(READER_SLIDER_CELL_HEIGHT_DP),
    LINE_SPACING(READER_SLIDER_CELL_HEIGHT_DP),
    UNDERLINE(READER_ROW_HEIGHT_DP),
    UNDERLINE_SIZE(READER_SLIDER_CELL_HEIGHT_DP),
    TEXT_COLOR(READER_ROW_HEIGHT_DP),
    UNDERLINE_COLOR(READER_ROW_HEIGHT_DP),
    BG_COLOR(READER_ROW_HEIGHT_DP),
}

private fun styleRows(hasUnderline: Boolean): List<StyleRow> = buildList {
    add(StyleRow.WEIGHT)
    add(StyleRow.ITALIC)
    add(StyleRow.FONT)
    add(StyleRow.FONT_SIZE)
    // 字距 / 行距设置在下划线配置之前
    add(StyleRow.LETTER_SPACING)
    add(StyleRow.LINE_SPACING)
    add(StyleRow.UNDERLINE)
    // 线宽、线距只在有下划线时才有意义
    if (hasUnderline) add(StyleRow.UNDERLINE_SIZE)
    // 字色、背景色使用频率低；线色同属下划线低频率细项，一起收在底部
    add(StyleRow.TEXT_COLOR)
    if (hasUnderline) add(StyleRow.UNDERLINE_COLOR)
    add(StyleRow.BG_COLOR)
}

/**
 * 样式页（原「排版」页已并入）：
 * 顶部预览框固定不翻页、可点击编辑示例文本；下方配置项一页放不下时按行翻页，
 * 预览框位置不变。行序：字重 → 斜体 → 字体 → 字号偏移 → [字距前 · 字距后] →
 * [行距上 · 行距下] → 下划线 → [线宽 · 线距] ｜ 字色 → [线色] → 背景色。
 */
@Composable
private fun StylePage(
    rule: ReaderHighlightRule,
    state: ReaderHighlightRuleViewModel.UiState,
    update: (DraftChange) -> Unit,
    onOpenPick: (HighlightRulePick) -> Unit,
    onEditText: (HighlightRuleTextField) -> Unit,
    onOpenFontPicker: () -> Unit,
    pager: StylePagerState,
) {
    val hasUnderline = rule.underlineMode != ReaderHighlightRule.UNDERLINE_NONE
    val rows = remember(hasUnderline) { styleRows(hasUnderline) }
    Column(modifier = Modifier.fillMaxWidth()) {
        HighlightStylePreview(
            rule = rule,
            onEditSample = { onEditText(HighlightRuleTextField.SAMPLE) },
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .EInkPagerInput(
                    enabled = pager.pageCount > 1,
                    onPageUp = {
                        pager.page = (pager.page - 1).coerceAtLeast(0)
                    },
                    onPageDown = {
                        pager.page = (pager.page + 1)
                            .coerceAtMost((pager.pageCount - 1).coerceAtLeast(0))
                    },
                ),
        ) {
            val availableDp = maxHeight.value.roundToInt()
            val pages = remember(rows, availableDp) {
                paginateHighlightStyleRows(
                    rowHeights = rows.map { it.heightDp },
                    rowAreaDp = availableDp,
                )
            }
            val shownPage = pager.page.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
            // 翻页状态由编辑页持有：同步页数并钳制当前页（切页/条件行变化后不越界）
            SideEffect {
                pager.pageCount = pages.size
                if (pager.page != shownPage) pager.page = shownPage
            }
            val shown = pages.getOrNull(shownPage)
            Column(modifier = Modifier.fillMaxSize()) {
                if (shown != null) {
                    rows.subList(shown.first, shown.last + 1).forEach { row ->
                        key(row) {
                            StyleRowContent(
                                row = row,
                                rule = rule,
                                state = state,
                                update = update,
                                onOpenPick = onOpenPick,
                                onOpenFontPicker = onOpenFontPicker,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 样式页的一行内容（翻页后只组合当前页的行）。 */
@Composable
private fun StyleRowContent(
    row: StyleRow,
    rule: ReaderHighlightRule,
    state: ReaderHighlightRuleViewModel.UiState,
    update: (DraftChange) -> Unit,
    onOpenPick: (HighlightRulePick) -> Unit,
    onOpenFontPicker: () -> Unit,
) {
    when (row) {
        StyleRow.WEIGHT -> SettingChoiceCell(
            label = "字重",
            options = HIGHLIGHT_WEIGHT_OPTIONS,
            selected = weightIndex(rule.fontWeight),
            onSelect = { index -> update { it.copy(fontWeight = Limits.FONT_WEIGHTS[index]) } },
        )
        StyleRow.ITALIC -> SettingToggleCell(label = "斜体", checked = rule.isItalic) { value ->
            update { it.copy(isItalic = value) }
        }
        // 字体统一走完整的字体设置页（选定回填草稿），编辑页不自建列表
        StyleRow.FONT -> SettingNavCell(
            label = "字体",
            value = ruleFontLabel(rule.fontPath, state.fontOptions),
            onClickLabel = "选择字体",
            onClick = onOpenFontPicker,
        )
        StyleRow.FONT_SIZE -> EInkSliderRow(
            label = "字号偏移",
            value = rule.fontSizeOffset.coerceIn(HighlightRuleDial.fontSizeOffset),
            valueRange = HighlightRuleDial.fontSizeOffset,
            thumbLabel = HighlightRuleDial::fontSizeLabel,
            onSetValue = { value -> update { it.copy(fontSizeOffset = value) } },
        )
        StyleRow.UNDERLINE -> SettingNavCell(
            label = "下划线",
            value = underlineModeLabel(rule.underlineMode),
            onClickLabel = "选择下划线样式",
            onClick = { onOpenPick(HighlightRulePick.UNDERLINE_STYLE) },
        )
        StyleRow.UNDERLINE_SIZE -> SliderPair(
            left = {
                SettingSliderCell(
                    label = "线宽",
                    value = HighlightRuleDial.widthIndex(rule.underlineWidth),
                    valueRange = HighlightRuleDial.underlineWidth,
                    valueLabel = HighlightRuleDial::tenthLabel,
                    onSetValue = { value ->
                        update { it.copy(underlineWidth = HighlightRuleDial.widthValue(value)) }
                    },
                )
            },
            right = {
                SettingSliderCell(
                    label = "线距",
                    value = HighlightRuleDial.offsetIndex(rule.underlineOffset),
                    valueRange = HighlightRuleDial.underlineOffset,
                    valueLabel = HighlightRuleDial::tenthLabel,
                    onSetValue = { value ->
                        update { it.copy(underlineOffset = HighlightRuleDial.offsetValue(value)) }
                    },
                )
            },
        )
        StyleRow.LETTER_SPACING -> SliderPair(
            left = {
                SettingSliderCell(
                    label = "字距前",
                    value = HighlightRuleDial.spacingIndex(rule.letterSpacingBefore),
                    valueRange = HighlightRuleDial.matchSpacing,
                    valueLabel = HighlightRuleDial::spacingLabel,
                    onSetValue = { value ->
                        update { it.copy(letterSpacingBefore = HighlightRuleDial.spacingValue(value)) }
                    },
                )
            },
            right = {
                SettingSliderCell(
                    label = "字距后",
                    value = HighlightRuleDial.spacingIndex(rule.letterSpacingAfter),
                    valueRange = HighlightRuleDial.matchSpacing,
                    valueLabel = HighlightRuleDial::spacingLabel,
                    onSetValue = { value ->
                        update { it.copy(letterSpacingAfter = HighlightRuleDial.spacingValue(value)) }
                    },
                )
            },
        )
        StyleRow.LINE_SPACING -> SliderPair(
            left = {
                SettingSliderCell(
                    label = "行距上",
                    value = HighlightRuleDial.spacingIndex(rule.lineSpacingTop),
                    valueRange = HighlightRuleDial.matchSpacing,
                    valueLabel = HighlightRuleDial::spacingLabel,
                    onSetValue = { value ->
                        update { it.copy(lineSpacingTop = HighlightRuleDial.spacingValue(value)) }
                    },
                )
            },
            right = {
                SettingSliderCell(
                    label = "行距下",
                    value = HighlightRuleDial.spacingIndex(rule.lineSpacingBottom),
                    valueRange = HighlightRuleDial.matchSpacing,
                    valueLabel = HighlightRuleDial::spacingLabel,
                    onSetValue = { value ->
                        update { it.copy(lineSpacingBottom = HighlightRuleDial.spacingValue(value)) }
                    },
                )
            },
        )
        StyleRow.TEXT_COLOR -> SettingNavCell(
            label = "字色",
            value = grayLabel(rule.textColor),
            onClickLabel = "选择字色",
            onClick = { onOpenPick(HighlightRulePick.TEXT_COLOR) },
        )
        StyleRow.UNDERLINE_COLOR -> SettingNavCell(
            label = "线色",
            value = grayLabel(rule.underlineColor),
            onClickLabel = "选择下划线颜色",
            onClick = { onOpenPick(HighlightRulePick.UNDERLINE_COLOR) },
        )
        StyleRow.BG_COLOR -> SettingNavCell(
            label = "背景色",
            value = grayLabel(rule.bgColor),
            onClickLabel = "选择背景色",
            onClick = { onOpenPick(HighlightRulePick.BG_COLOR) },
        )
    }
}

/** 两格滑条并排一行（等分，中间留 [CELL_GAP_DP]）；标签在上、滑条在下。 */
@Composable
private fun SliderPair(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CELL_GAP_DP.dp),
    ) {
        Box(modifier = Modifier.weight(1f)) { left() }
        Box(modifier = Modifier.weight(1f)) { right() }
    }
}

/** 命中区间在某一行上的包围盒（px），供背景 / 半带 / 下划线逐行绘制。 */
private data class PreviewHitLine(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

private fun previewHitLines(
    layout: TextLayoutResult,
    start: Int,
    endExclusive: Int,
): List<PreviewHitLine> {
    if (start >= endExclusive) return emptyList()
    val firstLine = layout.getLineForOffset(start)
    val lastLine = layout.getLineForOffset(endExclusive - 1)
    return (firstLine..lastLine).mapNotNull { line ->
        val lineStart = layout.getLineStart(line)
        val lineEnd = layout.getLineEnd(line)
        val from = maxOf(start, lineStart)
        val to = minOf(endExclusive, lineEnd)
        if (to <= from) return@mapNotNull null
        val left = layout.getBoundingBox(from).left
        val right = if (to >= lineEnd) {
            layout.getLineRight(line)
        } else {
            layout.getBoundingBox(to - 1).right
        }
        PreviewHitLine(
            left = left,
            top = layout.getLineTop(line),
            right = right,
            bottom = layout.getLineBottom(line),
        )
    }
}

/**
 * 规则字体文件派生的双字重预览族：[normal] 原样；[bold] 为 Typeface.create
 * 合成假粗。不共用单一 FontFamily：FontFamily(typeface) 对所有字重请求原样
 * 返回该 Typeface（不进 Compose 字重合成路径），命中段的「粗体」会静默降为
 * 常规——与字体设置页预览同一手法（该文件私有，feature 内自有副本不跨页共享）。
 */
private class HighlightPreviewFamilies(typeface: Typeface) {
    val normal: FontFamily = FontFamily(typeface)
    val bold: FontFamily = FontFamily(Typeface.create(typeface, Typeface.BOLD))

    /** 按规则字重取分档：粗体档（三档取值 300/400/700，导入值最近档归并）合成假粗。 */
    fun forWeight(weight: Int): FontFamily = if (weight >= 600) bold else normal
}

/**
 * 规则字体 path → 双字重预览族：经宿主端口 loadFontTypeface 在 IO 上下文异步
 * 加载 Typeface（宿主侧进程级缓存，同路径不重复解码），加载失败为 null →
 * 命中段回落界面字体。path 不变不重新加载；null（未设字体）不发起加载。
 */
@Composable
private fun rememberHighlightPreviewFamilies(path: String?): HighlightPreviewFamilies? {
    if (path == null) return null
    val typeface by produceState<Typeface?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching { EInkEngineRegistry.readerEngine.loadFontTypeface(path) }.getOrNull()
        }
    }
    return remember(typeface) { typeface?.let(::HighlightPreviewFamilies) }
}

/**
 * 样式实时预览框：按草稿规则画示例文本，只给命中那一段上样（默认示例句与宿主
 * 完整模式同一句：张三：我是李四。……；示例含「我是李四。」时钉字面区间，改示例
 * 后按正则命中）。点框打开录入弹框编辑示例文本，保存后随规则落库、加载回来。
 *
 * 模块内近似绘制：字色、背景色、字重、斜体、字号偏移、命中字距、下划线线型 /
 * 粗细 / 线距 / 线色与荧光半带即时呈现；规则字体文件经宿主端口 loadFontTypeface
 * 异步加载进预览（双字重分档，加载失败回落界面字体），只作用于命中段。
 */
@Composable
private fun HighlightStylePreview(rule: ReaderHighlightRule, onEditSample: () -> Unit) {
    val baseStyle = EInkTheme.typography.bodyLarge
    val normalColor = EInkTheme.colorScheme.onSurface
    val sample = rule.previewSampleText()
    val hit = rule.previewHitRange(sample)
    val hitColor = rule.textColor?.let(::Color) ?: normalColor
    val bgColor = rule.bgColor?.let(::Color)
    val underlineColor = rule.underlineColor?.let(::Color) ?: hitColor
    val hasUnderline = rule.underlineMode != ReaderHighlightRule.UNDERLINE_NONE
    val visual = underlineVisualOf(rule.underlineMode)
    // 规则字体文件 → 双字重预览族（粗体经 Typeface.create 合成假粗）；未设或
    // 加载失败为 null → 命中段沿用界面字体（paragraphStyle 的 fontFamily）
    val previewFamilies = rememberHighlightPreviewFamilies(rule.fontPath)
    val hitFontFamily = previewFamilies?.forWeight(rule.fontWeight)
    val density = LocalDensity.current
    val extraLineHeight = with(density) {
        (rule.lineSpacingTop + rule.lineSpacingBottom).coerceAtLeast(0f).dp.toSp().value
    }
    val paragraphStyle = baseStyle.copy(
        color = normalColor,
        lineHeight = (
            baseStyle.lineHeight.value + extraLineHeight + maxOf(rule.fontSizeOffset, 0)
            ).coerceAtLeast(8f).sp,
    )
    val spacingBefore = with(density) {
        rule.letterSpacingBefore.coerceAtLeast(0f).dp.toSp()
    }
    val spacingAfter = with(density) {
        rule.letterSpacingAfter.coerceAtLeast(0f).dp.toSp()
    }
    val beforeGap = hit != null && rule.letterSpacingBefore > 0f && hit.first > 0
    val afterGap = hit != null && rule.letterSpacingAfter > 0f && hit.last < sample.lastIndex
    val placeholders = mutableListOf<AnnotatedString.Range<Placeholder>>()
    var hitStart = 0
    var hitEnd = 0
    val text = buildAnnotatedString {
        if (hit == null) {
            append(sample)
        } else {
            append(sample, 0, hit.first)
            // 命中字距是命中段与相邻字之间的空白：用行内占位块留出精确宽度，
            // 不改命中段字与字的字距，也不拆开末字的字形（与宿主 matchRanges 同口径）
            if (beforeGap) {
                val start = length
                append('\uFFFC')
                placeholders += AnnotatedString.Range(
                    Placeholder(
                        width = spacingBefore,
                        height = baseStyle.fontSize,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                    ),
                    start,
                    start + 1,
                )
            }
            hitStart = length
            append(sample, hit.first, hit.last + 1)
            hitEnd = length
            if (afterGap) {
                val start = length
                append('\uFFFC')
                placeholders += AnnotatedString.Range(
                    Placeholder(
                        width = spacingAfter,
                        height = baseStyle.fontSize,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                    ),
                    start,
                    start + 1,
                )
            }
            append(sample, hit.last + 1, sample.length)
            addStyle(
                SpanStyle(
                    color = hitColor,
                    fontSize = (baseStyle.fontSize.value + rule.fontSizeOffset).coerceAtLeast(8f).sp,
                    fontWeight = FontWeight(rule.fontWeight.coerceIn(1, 1000)),
                    fontStyle = if (rule.isItalic) FontStyle.Italic else FontStyle.Normal,
                    fontFamily = hitFontFamily,
                ),
                hitStart,
                hitEnd,
            )
        }
    }
    val textMeasurer = rememberTextMeasurer()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = EInkSpacing.s),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, EInkTheme.colorScheme.outline, EInkShapes.small)
                .einkClickable(onClickLabel = "编辑示例文本", onClick = onEditSample)
                .padding(EInkSpacing.s),
        ) {
            val maxWidthPx = with(density) { maxWidth.roundToPx() }
            val layout = textMeasurer.measure(
                text = text,
                style = paragraphStyle,
                placeholders = placeholders,
                constraints = Constraints(maxWidth = maxWidthPx),
            )
            val offsetPx = with(density) { rule.underlineOffset.dp.toPx() }
            val strokePx = with(density) { rule.underlineWidth.dp.toPx() }
            val extraPx = if (hasUnderline &&
                visual != ReaderUnderlineVisual.HALF_BAND &&
                visual != ReaderUnderlineVisual.STRIKE_THROUGH
            ) {
                offsetPx + strokePx * 4f + with(density) { 4.dp.toPx() }
            } else {
                with(density) { 2.dp.toPx() }
            }
            val hitLines = if (hit != null) {
                previewHitLines(layout, hitStart, hitEnd)
            } else {
                emptyList()
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(with(density) { (layout.size.height + extraPx).toDp() }),
            ) {
                if (bgColor != null) {
                    hitLines.forEach { line ->
                        drawRect(
                            color = bgColor,
                            topLeft = Offset(line.left, line.top),
                            size = Size(line.right - line.left, line.bottom - line.top),
                        )
                    }
                }
                if (hasUnderline && visual == ReaderUnderlineVisual.HALF_BAND) {
                    hitLines.forEach { line ->
                        val halfTop = line.top + (line.bottom - line.top) / 2f
                        drawRect(
                            color = underlineColor,
                            topLeft = Offset(line.left, halfTop),
                            size = Size(line.right - line.left, line.bottom - halfTop),
                        )
                    }
                }
                drawText(layout, topLeft = Offset.Zero)
                if (hasUnderline) {
                    hitLines.forEach { line ->
                        val y = when (visual) {
                            ReaderUnderlineVisual.STRIKE_THROUGH -> (line.top + line.bottom) / 2f
                            else -> line.bottom + offsetPx
                        }
                        when (visual) {
                            ReaderUnderlineVisual.HALF_BAND -> Unit
                            ReaderUnderlineVisual.SOLID -> drawLine(
                                color = underlineColor,
                                start = Offset(line.left, y),
                                end = Offset(line.right, y),
                                strokeWidth = strokePx,
                            )
                            ReaderUnderlineVisual.DASHED -> drawLine(
                                color = underlineColor,
                                start = Offset(line.left, y),
                                end = Offset(line.right, y),
                                strokeWidth = strokePx,
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(
                                        with(density) { 4.dp.toPx() },
                                        with(density) { 3.dp.toPx() },
                                    ),
                                ),
                            )
                            ReaderUnderlineVisual.DOUBLE -> {
                                val gap = strokePx * 2f + with(density) { 1.dp.toPx() }
                                drawLine(
                                    underlineColor,
                                    Offset(line.left, y),
                                    Offset(line.right, y),
                                    strokePx,
                                )
                                drawLine(
                                    underlineColor,
                                    Offset(line.left, y + gap),
                                    Offset(line.right, y + gap),
                                    strokePx,
                                )
                            }
                            ReaderUnderlineVisual.WAVE -> {
                                val waveHeight = with(density) { 1.5.dp.toPx() }
                                val period = with(density) { 6.dp.toPx() }
                                val path = Path().apply {
                                    moveTo(line.left, y)
                                    var x = line.left + period / 2f
                                    var up = true
                                    while (x <= line.right) {
                                        lineTo(x, if (up) y - waveHeight else y + waveHeight)
                                        x += period / 2f
                                        up = !up
                                    }
                                    lineTo(line.right, y)
                                }
                                drawPath(path, underlineColor, style = Stroke(width = strokePx))
                            }
                            ReaderUnderlineVisual.STRIKE_THROUGH -> drawLine(
                                color = underlineColor,
                                start = Offset(line.left, y),
                                end = Offset(line.right, y),
                                strokeWidth = strokePx,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ====================================================================
// 取值弹框
// ====================================================================

/**
 * 取值弹框：短列表就地选，不占一级导航（弹框打开期间页签保持在场）。
 * 单选选定即回；应用排版是多选勾选框，点选不关、返回键收起。
 */
@Composable
private fun HighlightRulePickDialog(
    pick: HighlightRulePick,
    rule: ReaderHighlightRule,
    state: ReaderHighlightRuleViewModel.UiState,
    update: (DraftChange) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = pickOptions(pick, rule, state, update, onDismiss)
    EInkDialog(onDismiss = onDismiss, title = pick.title, showActions = false) {
        Column(modifier = Modifier.fillMaxWidth()) {
            options.forEach { option -> PickRow(option) }
        }
    }
}

/** 各取值格的选项：单选选定即回（[close]）；应用排版是多选，点选不离开。 */
private fun pickOptions(
    pick: HighlightRulePick,
    rule: ReaderHighlightRule,
    state: ReaderHighlightRuleViewModel.UiState,
    update: (DraftChange) -> Unit,
    close: () -> Unit,
): List<PickOption> {
    fun choose(change: DraftChange) {
        update(change)
        close()
    }

    fun colorOptions(current: Int?, apply: (Int?) -> DraftChange): List<PickOption> =
        listOf(
            PickOption(
                label = "默认",
                selected = current == null,
                onClickLabel = if (current == null) "当前默认" else "选择默认",
                onClick = { choose(apply(null)) },
            ),
        ) + ReaderHighlightRuleGrays.map { gray ->
            val selected = current == gray.argb
            PickOption(
                label = gray.label,
                selected = selected,
                onClickLabel = if (selected) "当前${gray.label}" else "选择${gray.label}",
                onClick = { choose(apply(gray.argb)) },
                swatch = Color(gray.argb),
            )
        }

    return when (pick) {
        HighlightRulePick.TEXT_COLOR -> colorOptions(rule.textColor) { value ->
            { it.copy(textColor = value) }
        }

        HighlightRulePick.UNDERLINE_COLOR -> colorOptions(rule.underlineColor) { value ->
            { it.copy(underlineColor = value) }
        }

        HighlightRulePick.BG_COLOR -> colorOptions(rule.bgColor) { value ->
            { it.copy(bgColor = value) }
        }

        HighlightRulePick.UNDERLINE_STYLE -> HIGHLIGHT_UNDERLINE_MODES.map { mode ->
            val selected = rule.underlineMode == mode
            val label = underlineModeLabel(mode)
            PickOption(
                label = label,
                selected = selected,
                onClickLabel = if (selected) "当前$label" else "选择$label",
                onClick = {
                    choose {
                        it.copy(
                            underlineMode = mode,
                            // 换成「无」就不留线色（保存口径同）
                            underlineColor = it.underlineColor
                                .takeIf { mode != ReaderHighlightRule.UNDERLINE_NONE },
                        )
                    }
                },
            )
        }

        HighlightRulePick.PROFILES -> {
            // 「全局」= 不绑定任何排版；选了具名排版就不再是全局
            val global = rule.profiles.isEmpty()
            listOf(
                PickOption(
                    label = "全局",
                    selected = global,
                    onClickLabel = if (global) "当前全局" else "设为全局",
                    onClick = { update { it.copy(profiles = emptyList()) } },
                    checkbox = true,
                ),
            ) + (state.profiles + rule.profiles).distinct().map { name ->
                val selected = name in rule.profiles
                PickOption(
                    label = name,
                    selected = selected,
                    onClickLabel = if (selected) "取消绑定 $name" else "绑定到 $name",
                    onClick = {
                        update {
                            it.copy(profiles = if (selected) it.profiles - name else it.profiles + name)
                        }
                    },
                    checkbox = true,
                )
            }
        }
    }
}

/** 取值弹框的行：色样 / 勾选框在左（多选形态），已选的单选项在右标「已选」。 */
@Composable
private fun PickRow(option: PickOption) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(READER_ROW_HEIGHT_DP.dp)
            .einkClickable(role = Role.Button, onClickLabel = option.onClickLabel, onClick = option.onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        option.swatch?.let { color ->
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .background(color, EInkShapes.small),
            )
            Spacer(modifier = Modifier.width(EInkSpacing.s))
        }
        if (option.checkbox) {
            EInkCheckbox(checked = option.selected)
            Spacer(modifier = Modifier.width(EInkSpacing.m))
        }
        EInkText(
            text = option.label,
            style = EInkTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (option.selected && !option.checkbox) {
            Spacer(modifier = Modifier.width(EInkSpacing.s))
            EInkText(text = "已选", style = EInkTheme.typography.labelMedium)
        }
    }
}
