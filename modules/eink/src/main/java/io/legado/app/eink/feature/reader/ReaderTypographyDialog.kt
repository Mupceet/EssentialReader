package io.legado.app.eink.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.R
import io.legado.app.eink.app.hubPagingKeyEvent
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.designsystem.content.EInkHorizontalDivider
import io.legado.app.eink.designsystem.content.EInkListItem
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkButton
import io.legado.app.eink.designsystem.control.EInkCloseButton
import io.legado.app.eink.designsystem.control.EInkDialog
import io.legado.app.eink.designsystem.control.EInkDialogWidthFraction
import io.legado.app.eink.designsystem.navigation.EInkPageArrows
import io.legado.app.eink.designsystem.navigation.EInkPageIndicator
import io.legado.app.eink.designsystem.navigation.EInkProminentTabHeight as SectionTabsHeight
import io.legado.app.eink.designsystem.navigation.EInkTabHeight as PageTabsHeight
import io.legado.app.eink.designsystem.navigation.EInkTabs
import io.legado.app.eink.designsystem.pager.EInkPageSwipe
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme
import io.legado.app.eink.feature.reader.ReaderTypographyItem.TITLE_SEGMENT_DELIMITER
import kotlin.math.roundToInt

/*
 * 更多排版设置弹框（设计 docs/superpowers/specs/
 * 2026-11-25-reader-typography-settings-design.md §5）。
 */

/** 矮屏沿用原来的可用高度比例，高屏再按行区容量封顶。 */
private const val MAX_DIALOG_HEIGHT_FRACTION = 0.72f

/** 导航行下的分隔线块：上间距 + 1dp 线；没有导航行时是同高的留白。 */
private val DividerBlock: Dp = 9.dp

/** 翻页箭头胶囊高度（[EInkPageArrows]）。 */
private val PagerArrowsHeight: Dp = 40.dp

/** 列表行尾部内容的高度：与开关单钮、分段按钮同高。 */
private val PickTrailingHeight: Dp = 36.dp

/**
 * 居中透明卡片，背后的阅读内容即实时预览。首行是一级页签（正文 / 标题 /
 * 页眉 / 页脚）与关闭钮，其下二级页签（当前区的页）点击直达——两级是同一个设计
 * 系统页签组件（[EInkTabs]），两级页签行都在面板级插槽（belowTitle）里：
 * 结构线通到面板左右两端、选中指示条叠在结构线上，同一种效果；二级用
 * 紧凑形态，字号小一档、指示条 2dp。内容区不滚动，放不下时按行序拆成
 * 续页，经翻页区箭头或实体翻页键切换，零动画直接替换；单页不出翻页区。
 * 选项列表另可上下滑动翻页（[EInkPageSwipe]），设置页与二级配置界面不接滑动。
 *
 * 行布局是一套按实际可用宽度计算的自适应格子（[ReaderTypographyCellRow] /
 * [ReaderTypographyLayout]）：分段与字体行的标签和按钮放不下时改为标签在上，
 * 数值行用紧凑步进、点数值开直接输入弹框，字体自定义名作为展开项跟随布局
 * 放置；翻页区使用无胶囊描边的轻量箭头。只服务本弹框，高亮规则编辑页保持
 * 原有格形态。字体格上直接选系统预设 / 跟随正文，选「自定义」才
 * 跳转完整的字体设置页；槽位内容格的选择不叠弹框，同框换页：二级页签行换成
 * 「‹ 返回 + 对象名」，行区换成选项列表（多页时上下滑动、翻页区箭头、实体翻页键
 * 三者等价），选定即写回（选项列表不关、停在当前页，「已选」标记随之移动）；其中的「自定义」在
 * 宿主提供模板参数时叠一个模板录入框（已选的再点即重新编辑），确认后内容类型与
 * 模板一次写回，取消不改任何值。
 * 系统返回逐级回退（选择列表 → 设置页 → 关闭弹框），× 与点弹框
 * 外直接关闭。
 *
 * 位置记忆：每个区记住上次停留的页，关闭重开、旋转、去字体设置页再回来
 * 都恢复。[anchor] 是锚点格——条件行出现或消失导致重新分页后，停在包含
 * 锚点的物理页。
 */
@Composable
internal fun ReaderTypographyDialog(
    catalog: ReaderStyleCatalog,
    style: ReaderTextStyle,
    titleSizeFollowBody: Boolean,
    fontOptions: List<ReaderFontOption>,
    chineseConverterType: Int,
    chineseConverterSupported: Boolean,
    /** 宿主是否提供高亮规则的数据端口（[ReaderTypographyView.highlightRulesSupported]）。 */
    highlightRulesSupported: Boolean,
    sharedLayout: Boolean,
    actions: ReaderTypographyActions,
    onClose: () -> Unit,
    onBackdropClick: () -> Unit,
) {
    var section by rememberSaveable { mutableStateOf(ReaderTypographySection.BODY) }
    var lastPagesEncoded by rememberSaveable { mutableStateOf("") }
    var anchor by rememberSaveable { mutableStateOf<ReaderTypographyItem?>(null) }
    // 同框选项列表的目标格（槽位内容）；null = 显示设置页
    var pickTarget by rememberSaveable { mutableStateOf<ReaderTypographyItem?>(null) }
    // 选项列表自身的页序，换目标即回首页
    var pickPage by remember(pickTarget) { mutableIntStateOf(0) }
    // 二级配置界面（下划线）：非空时二级页签行换成「‹ 返回 + 界面名」
    var subPage by rememberSaveable { mutableStateOf<ReaderTypographySubPage?>(null) }
    var subPageIndex by remember(subPage) { mutableIntStateOf(0) }
    // 分段判断符录入：文本输入弹框，叠在本弹框之上
    var textEditTarget by remember { mutableStateOf<ReaderTypographyItem?>(null) }
    // 槽位自定义模板录入的目标格；非空时叠一个文本输入弹框
    var templateEditTarget by remember { mutableStateOf<ReaderTypographyItem?>(null) }
    // 数值格的直接录入目标；非空时叠一个数值输入弹框
    var numberEdit by remember { mutableStateOf<ReaderNumberEdit?>(null) }

    val view = ReaderTypographyView(style, titleSizeFollowBody, catalog, highlightRulesSupported)

    // 没有任何可见页的区不进一级导航（旧宿主目录可能整区不可用）
    val sections = ReaderTypographySection.entries.filter {
        visibleReaderTypographyPages(it, view, chineseConverterSupported).isNotEmpty()
    }
    val currentSection = section.takeIf { it in sections } ?: sections.firstOrNull() ?: return
    val pages = visibleReaderTypographyPages(currentSection, view, chineseConverterSupported)
    val lastPages = decodeLastPages(lastPagesEncoded)
    val page = pages.firstOrNull { it.id == lastPages[currentSection] } ?: pages.first()
    val rows = page.visibleRows(view, chineseConverterSupported)

    // 当前停留页落账到位置记忆（切页签、切区、默认落点都经这里）
    LaunchedEffect(currentSection, page.id) {
        lastPagesEncoded = encodeLastPages(lastPages + (currentSection to page.id))
    }

    val rowData = ReaderTypographyRowData(
        style = style,
        titleSizeFollowBody = titleSizeFollowBody,
        fontOptions = fontOptions,
        chineseConverterType = chineseConverterType,
    )
    // 目标格已不在当前页（目录或取值变化）时收起选项列表
    val pick = pickTarget?.takeIf { it in page.items }
    // 选项点击：「自定义」在宿主提供模板参数时先录模板（取消不改任何值），
    // 其余选项直接写回
    val pickRows = pick?.let { target ->
        target.contentPickRows(catalog, style) { value ->
            if (value == TIP_CONTENT_CUSTOM && target.templatePlaceholders(catalog) != null) {
                templateEditTarget = target
            } else {
                actions.setTipContent(target, value)
            }
        }
    }.orEmpty()
    val subDef = if (subPage == ReaderTypographySubPage.UNDERLINE) {
        ReaderTypographyPages.underlineSubPage
    } else {
        null
    }
    val subRows = subDef?.visibleRows(view, chineseConverterSupported).orEmpty()

    // 弹框内容宽度 = 屏宽 × 弹框面板占比 - 面板左右内边距；行布局按它实测
    // 标签与控件的宽度，再拿算好的行高去分页。
    val contentWidth = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp()
    } * EInkDialogWidthFraction - EInkSpacing.m * 2
    // 控件尺寸按弹框内容宽度分档；行布局与格组件共用同一份 metrics。
    val metrics = remember(contentWidth) { readerTypographyMetrics(contentWidth) }
    val pageLayouts = rememberReaderTypographyRowLayouts(rows, view, fontOptions, contentWidth, metrics)
    val subLayouts = rememberReaderTypographyRowLayouts(subRows, view, fontOptions, contentWidth, metrics)

    // 面板高度固定，不随页内容变化（切页时弹框不跳）；下限保证至少容纳一行。
    // 两级页签和作用范围提示都在内容区之外，先扣掉。可用高度取窗口
    // 容器尺寸而非 Configuration.screenHeightDp：后者在分屏 / 多窗口下与实际
    // 可用区域不一致；容器尺寸是像素，按密度换算
    val availableHeight = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }
    val scopeHintHeight = if (sharedLayout) ScopeHintHeight else 0.dp
    // 用双排页签的高度统一封顶，切换到仅有一页的区域也不改变面板高度。
    val panelHeight = minOf(
        availableHeight * MAX_DIALOG_HEIGHT_FRACTION,
        SectionTabsHeight + PageTabsHeight + EInkSpacing.m + scopeHintHeight +
            DividerBlock + READER_TYPOGRAPHY_MAX_ROW_AREA_DP.dp,
    )
    // 二级页签行（选项列表 / 二级配置界面打开时是「‹ 返回」行）：当前区只有
    // 一页且没在选择时不占位。行与一级页签同住 belowTitle 面板级插槽（结构线
    // 通到面板左右两端），高度在这里扣掉
    val pageTabsHeight = if (pick != null || subDef != null || pages.size > 1) PageTabsHeight else 0.dp
    val contentHeight = (
        panelHeight - SectionTabsHeight - EInkSpacing.m - scopeHintHeight - pageTabsHeight
        ).coerceAtLeast(DividerBlock + READER_ROW_HEIGHT_DP.dp)
    // 行区高度（dp）：续页容量按它算，多页再扣翻页区
    val rowAreaDp = (contentHeight - DividerBlock).value.roundToInt()

    val physical = paginateReaderTypographyPage(page, pageLayouts, rowAreaDp, READER_PAGER_HEIGHT_DP)
    val pageIndex = anchor?.let { physical.physicalIndexOf(it) }?.coerceAtLeast(0) ?: 0
    val shown = physical.getOrNull(pageIndex)
    val subPhysical = subDef?.let {
        paginateReaderTypographyPage(it, subLayouts, rowAreaDp, READER_PAGER_HEIGHT_DP)
    }.orEmpty()
    val subShown = subPhysical.getOrNull(
        subPageIndex.coerceIn(0, subPhysical.lastIndex.coerceAtLeast(0)),
    )

    val pickRowsPerPage = pickPageSize(pickRows.size, rowAreaDp)
    val pickPageCount = (pickRows.size + pickRowsPerPage - 1) / pickRowsPerPage
    val pickShown = pickPage.coerceIn(0, (pickPageCount - 1).coerceAtLeast(0))

    val openPage: (String) -> Unit = { pageId ->
        lastPagesEncoded = encodeLastPages(lastPages + (currentSection to pageId))
        anchor = null
    }
    val switchSection: (ReaderTypographySection) -> Unit = { target ->
        section = target
        anchor = null
        pickTarget = null
        subPage = null
    }
    val goTo: (Int) -> Unit = { index ->
        // 目标页首格作锚点：其后条件行变化重新分页时仍停在这一页
        anchor = physical.getOrNull(index)?.rows?.firstOrNull()?.items?.firstOrNull()
    }

    // 实体翻页键：弹框自身是模态，只有其上另有模态（录入框）时才放行系统；
    // 选项列表打开期间翻选项列表
    val onPageKey by rememberUpdatedState { forward: Boolean ->
        when {
            pick != null -> {
                val target = pickShown + if (forward) 1 else -1
                if (target in 0 until pickPageCount) pickPage = target
            }
            subDef != null -> {
                val target = subPageIndex + if (forward) 1 else -1
                if (target in subPhysical.indices) subPageIndex = target
            }
            else -> {
                val target = pageIndex + if (forward) 1 else -1
                if (target in physical.indices) goTo(target)
            }
        }
    }
    DisposableEffect(EInkEngineRegistry.keyEventHub) {
        val unregister = EInkEngineRegistry.keyEventHub.register { event ->
            hubPagingKeyEvent(
                event = event,
                onPageUp = { onPageKey(false) },
                onPageDown = { onPageKey(true) },
                modalPresent = EInkEngineRegistry.modalPresence.count > 1,
            )
        }
        onDispose { unregister() }
    }

    EInkDialog(
        // 系统返回逐级回退：二级配置界面 / 选项列表 → 设置页 → 关闭弹框
        onDismiss = {
            when {
                subPage != null -> subPage = null
                pickTarget != null -> pickTarget = null
                else -> onClose()
            }
        },
        title = null,
        onBackdropClick = onBackdropClick,
        showActions = false,
        // 本弹框自身无输入（分段符 / 正则走叠加的 ReaderTextEntryDialog）：不随
        // IME 上抬，键盘弹出时整个排版弹框与背后正文保持不动
        avoidIme = false,
        // 面板级插槽：页签结构线通到面板左右两端。二级页签 / 选项列表
        // 导航行与一级页签同住这里——指示条叠在结构线上、左右靠边，与
        // 一级页签同效果
        belowTitle = {
            val paneName = stringResource(R.string.eink_reader_typography)
            val closeLabel = stringResource(R.string.eink_reader_close_typography)
            EInkTabs(
                labels = sections.map { it.label },
                selectedIndex = sections.indexOf(currentSection),
                onSelect = { switchSection(sections[it]) },
                prominent = true,
                // 面板本身可点击，单独划分语义边界，避免 paneTitle 被合并进面板。
                // 页签与关闭钮各自可点击，仍保留独立的读屏焦点。
                modifier = Modifier.semantics(mergeDescendants = true) { paneTitle = paneName },
                trailing = {
                    EInkCloseButton(
                        modifier = Modifier
                            .size(width = 44.dp, height = SectionTabsHeight)
                            .semantics { contentDescription = closeLabel },
                        onClose = onClose,
                    )
                },
            )
            when {
                subDef != null -> SettingPickHeader(
                    title = subPage?.title.orEmpty(),
                    onBack = { subPage = null },
                )
                pick == null -> {
                    if (pages.size > 1) {
                        EInkTabs(
                            labels = pages.map { it.shortTitle },
                            selectedIndex = pages.indexOf(page),
                            onSelect = { openPage(pages[it].id) },
                            compact = true,
                        )
                    }
                }
                else -> SettingPickHeader(title = pick.pickTitle, onBack = { pickTarget = null })
            }
        },
    ) {
        // 内容区定高：面板高度不随页内容变化；行区靠 weight 分配剩余高度
        Column(modifier = Modifier.fillMaxWidth().height(contentHeight)) {
            // 二级导航行已整体上移进 belowTitle：行区开头与一级页签单页时
            // 同样留一口气
            Spacer(modifier = Modifier.height(DividerBlock))

            // 行区：占满固定区之外的剩余高度，不滚动
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    // 选项列表多页时上下滑动翻页：与书架 / 目录等分页列表同一套
                    // 整页手势（行程过阈值才接管，行内点击不受影响），翻到头不
                    // 动作。设置页与二级配置界面不接滑动（行区有滑条格），仍只走
                    // 翻页区箭头与实体翻页键
                    .EInkPageSwipe(
                        enabled = pick != null && pickPageCount > 1,
                        onPageUp = { if (pickShown > 0) pickPage = pickShown - 1 },
                        onPageDown = { if (pickShown < pickPageCount - 1) pickPage = pickShown + 1 },
                    ),
            ) {
                if (pick != null) {
                    pickRows.drop(pickShown * pickRowsPerPage).take(pickRowsPerPage).forEach { row ->
                        key(row.key) { PickListRow(row = row) }
                    }
                } else {
                    val displayLayouts =
                        if (subDef != null) subShown?.rowLayouts.orEmpty() else shown?.rowLayouts.orEmpty()
                    displayLayouts.forEach { rowLayout ->
                        key(rowLayout.row) {
                            ReaderTypographyCellRow(row = rowLayout.row, layout = rowLayout) { item, cellLayout ->
                                key(item) {
                                    CompositionLocalProvider(
                                        LocalReaderTypographyMetrics provides metrics,
                                    ) {
                                        ReaderTypographyCell(
                                            item = item,
                                            view = view,
                                            catalog = catalog,
                                            data = rowData,
                                            actions = actions,
                                            layout = cellLayout,
                                            onPick = { pickTarget = it },
                                            onEditText = { textEditTarget = it },
                                            onOpenUnderline = {
                                                pickTarget = null
                                                subPageIndex = 0
                                                subPage = ReaderTypographySubPage.UNDERLINE
                                            },
                                            onEditNumber = { numberEdit = it },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 翻页区：页序在左、箭头在右；单页不显示。不放分隔线（内容区内
            // 无法通到面板两端，负内边距为 Compose 所不容）
            val current = when {
                pick != null -> pickShown
                subDef != null -> subPageIndex.coerceIn(0, subPhysical.lastIndex.coerceAtLeast(0))
                else -> pageIndex
            }
            val count = when {
                pick != null -> pickPageCount
                subDef != null -> subPhysical.size
                else -> physical.size
            }
            if (count > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(PagerArrowsHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EInkPageIndicator(currentPage = current + 1, pageCount = count)
                    Spacer(modifier = Modifier.weight(1f))
                    EInkPageArrows(
                        pageUpEnabled = current > 0,
                        pageDownEnabled = current < count - 1,
                        onPageUp = {
                            when {
                                pick != null -> pickPage = current - 1
                                subDef != null -> subPageIndex = current - 1
                                else -> goTo(current - 1)
                            }
                        },
                        onPageDown = {
                            when {
                                pick != null -> pickPage = current + 1
                                subDef != null -> subPageIndex = current + 1
                                else -> goTo(current + 1)
                            }
                        },
                        compact = true,
                    )
                }
            }
        }
        if (sharedLayout) ScopeSharedLayoutHint()
    }

    // 录入弹框与主弹框同级组合（EInkDialog 要求全屏容器子级）
    textEditTarget?.let { target ->
        if (target == TITLE_SEGMENT_DELIMITER) {
            val regex = style.titleSegmentMode == 3
            ReaderTextEntryDialog(
                title = if (regex) "输入正则表达式" else "输入分段符",
                initial = style.titleSegmentDelimiter.orEmpty(),
                confirmText = "应用",
                validate = { validateSegmentDelimiter(it, regex) },
                multiline = regex,
                onConfirm = {
                    actions.setTitleSegmentDelimiter(it)
                    textEditTarget = null
                },
                onDismiss = { textEditTarget = null },
                // 叠在排版弹框上：整屏纱罩淡出下层弹框，避免两个白底卡片叠着抢眼
                scrim = true,
            )
        }
    }

    // 槽位自定义模板录入：叠在排版弹框（及其上的选项列表）之上。占位符表
    // 取自宿主为该槽声明的模板参数——做成可点选插入的按钮；确认时内容类型与
    // 模板一次写回
    templateEditTarget?.let { target ->
        val placeholders = target.templatePlaceholders(catalog).orEmpty()
        ReaderTextEntryDialog(
            title = "自定义模板",
            initial = target.templateValue(style).orEmpty(),
            confirmText = "应用",
            validate = { validateTipTemplate(it, placeholders) },
            onConfirm = {
                actions.setTipTemplate(target, it)
                templateEditTarget = null
            },
            onDismiss = { templateEditTarget = null },
            scrim = true,
            supportingText = tipTemplateHint(placeholders),
            insertions = tipTemplateInsertions(placeholders),
        )
    }

    numberEdit?.let { edit ->
        ReaderTextEntryDialog(
            title = "输入${edit.label}",
            initial = readerNumberText(edit.valueLabel(edit.currentValue)) ?: edit.currentValue.toString(),
            confirmText = "应用",
            validate = { text ->
                when (val result = parseReaderNumberInput(text, edit.valueRange, edit.valueLabel)) {
                    is ReaderNumberInputResult.Accepted -> null
                    is ReaderNumberInputResult.Rejected -> result.message
                }
            },
            onConfirm = { text ->
                when (val result = parseReaderNumberInput(text, edit.valueRange, edit.valueLabel)) {
                    is ReaderNumberInputResult.Accepted -> {
                        edit.onSetValue(result.value)
                        numberEdit = null
                    }
                    is ReaderNumberInputResult.Rejected -> Unit
                }
            },
            onDismiss = { numberEdit = null },
            supportingText = "范围：${readerNumberRangeText(edit.valueRange, edit.valueLabel)}",
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done,
            ),
        )
    }
}

/** 底部「排版作用范围」提示的占位高度。 */
private val ScopeHintHeight: Dp = 28.dp

/** 排版配置为所有书籍共用时的提示（只读；开关本身在宿主阅读设置里改）。 */
@Composable
private fun ScopeSharedLayoutHint() {
    EInkText(
        text = "所有书籍共用这套排版",
        style = EInkTheme.typography.labelMedium,
        color = EInkTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = EInkSpacing.xs),
    )
}

/**
 * 选项列表打开时的二级页签行：「‹ 返回」+ 对象名（替下二级页签）。行高与
 * [EInkTabs] 同档（[PageTabsHeight] 44dp）、内容垂直居中，底部结构线叠在
 * 行高内、与页签结构线同位——打开 / 收起选项列表不跳动。返回钮无描边，
 * 文本与内容区左缘对齐（左侧留 [EInkSpacing.m] 边距，按钮自身再留 s 内距）；
 * 对象名标题整行居中（两侧留出返回钮宽度，超长省略不压返回钮）。
 */
@Composable
private fun SettingPickHeader(title: String, onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(PageTabsHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.padding(start = EInkSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EInkButton(
                text = "‹ 返回",
                onClick = onBack,
                bordered = false,
                contentPadding = PaddingValues(horizontal = EInkSpacing.s),
                style = EInkTheme.typography.bodyMedium,
                onClickLabel = "返回排版设置",
            )
        }
        // 标题整行居中；左右各让出返回钮的宽度，超长省略不压返回钮
        EInkText(
            text = title,
            style = EInkTheme.typography.titleSmall,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 72.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // 结构线与页签同位：叠在行高底部，不占额外高度
        EInkHorizontalDivider(modifier = Modifier.align(Alignment.BottomStart))
    }
}

/** 选项列表的一行：选项名在左，已选的在右侧标「已选」；整行可点、按压反色。 */
@Composable
private fun PickListRow(row: ReaderPickRow) {
    EInkListItem(
        headline = row.label,
        modifier = Modifier.height(READER_ROW_HEIGHT_DP.dp),
        onClick = row.onClick,
        enabled = !row.disabled,
        onClickLabel = row.onClickLabel ?: if (row.selected) {
            "当前${row.label}"
        } else if (row.disabled) {
            "${row.label}（同栏其它位置已使用）"
        } else {
            "选择${row.label}"
        },
        headlineStyle = EInkTheme.typography.bodyMedium,
        contentPadding = PaddingValues(vertical = ReaderRowVerticalPadding),
        trailing = { contentColor ->
            Box(
                modifier = Modifier.height(PickTrailingHeight),
                contentAlignment = Alignment.Center,
            ) {
                if (row.selected) {
                    EInkText(
                        text = "已选",
                        style = EInkTheme.typography.labelMedium,
                        color = contentColor,
                    )
                }
            }
        },
    )
}
