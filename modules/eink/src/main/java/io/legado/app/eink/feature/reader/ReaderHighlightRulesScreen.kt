package io.legado.app.eink.feature.reader

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.eink.R
import io.legado.app.eink.app.EInkPagerInput
import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleImportItem
import io.legado.app.eink.contract.ReaderHighlightRuleSource
import io.legado.app.eink.designsystem.R as DesignSystemR
import io.legado.app.eink.designsystem.control.EInkCheckbox
import io.legado.app.eink.designsystem.content.EInkEmptyState
import io.legado.app.eink.designsystem.content.EInkHorizontalDivider
import io.legado.app.eink.designsystem.content.EInkListItem
import io.legado.app.eink.designsystem.content.EInkLoading
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkDialog
import io.legado.app.eink.designsystem.control.EInkSegmentedButton
import io.legado.app.eink.designsystem.control.EInkTextField
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.navigation.EInkOperationBar
import io.legado.app.eink.designsystem.navigation.EInkOperationBarIcon
import io.legado.app.eink.designsystem.navigation.EInkPageArrows
import io.legado.app.eink.designsystem.pager.EInkListPagerState
import io.legado.app.eink.designsystem.pager.rememberEInkListPagerState
import io.legado.app.eink.designsystem.refresh.EInkRefreshIntent
import io.legado.app.eink.designsystem.refresh.LocalEInkRefreshController
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme
import io.legado.app.eink.feature.home.FontSettingsRoute
import kotlinx.coroutines.launch

/*
 * 高亮规则管理页：规则列表（启停、排序、进入编辑）+ 预设与导入导出。
 * 编辑页在同目录 ReaderHighlightRuleEditScreen，由本 Route 在编辑中时整页
 * 替换；取值是就地弹框（不占一级导航），字体格跳完整的字体设置页（整页
 * 盖在编辑页上，选定回填草稿即回）。返回键逐级回退：
 * 弹框 / 字体页 → 编辑页 → 导入清单 → 阅读页。
 */

/** 页面标题行高（与字体设置、目录等阅读页子页同规格：居中标题，返回在底栏）。 */
internal val HighlightRuleTitleHeight = 56.dp

/** 开关分段的宽度（与书架分组调整面板的「显示 | 隐藏」同宽）。 */
private val SwitchWidth = 116.dp

/** 本页的弹框。 */
private sealed interface HighlightRuleDialog {
    data object ImportMenu : HighlightRuleDialog
    data object ExportMenu : HighlightRuleDialog
    data object ImportText : HighlightRuleDialog
    data object DeleteSelected : HighlightRuleDialog
}

/**
 * 高亮规则 Route — ViewModel 感知层。
 *
 * 列表为固定行高分页（名称 + 样式摘要两行，[rememberEInkListPagerState]），
 * 翻页键、底栏箭头与上下滑动同一动作。文件导入 / 导出经 SAF 取 uri 交
 * ViewModel（pending 标志防 launcher 复用结果误触发）。编辑页的字体格
 * 整页组合 [FontSettingsRoute] 的规则选择形态（选定回填草稿），不新增
 * 导航条目——草稿在本页的 ViewModel 里，跨条目反而要搬运。
 */
@Composable
fun ReaderHighlightRulesRoute(onBack: () -> Unit) {
    val viewModel: ReaderHighlightRuleViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    // 一次性消息 → Toast（组合期订阅：SharedFlow 无 replay）
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    // 分享链接 → 剪贴板
    LaunchedEffect(viewModel, clipboard) {
        viewModel.clipboard.collect { text ->
            clipboard.setText(AnnotatedString(text))
            Toast.makeText(context, "已复制分享链接", Toast.LENGTH_SHORT).show()
        }
    }

    var pendingImport by remember { mutableStateOf(false) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && pendingImport) {
            viewModel.onIntent(
                HighlightRuleIntent.StartImport(ReaderHighlightRuleSource.File(uri.toString()))
            )
        }
        pendingImport = false
    }
    var pendingExport by remember { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null && pendingExport) {
            viewModel.onIntent(HighlightRuleIntent.ExportToFile(uri.toString()))
        }
        pendingExport = false
    }
    val importFile: () -> Unit = {
        pendingImport = true
        importLauncher.launch(arrayOf("application/json", "text/plain"))
    }
    val exportFile: () -> Unit = {
        pendingExport = true
        exportLauncher.launch("highlightRule.json")
    }
    var dialog by remember { mutableStateOf<HighlightRuleDialog?>(null) }
    // 编辑页的字体格 → 完整字体设置页（选定 / 默认回填草稿即回）
    var fontPicker by remember { mutableStateOf(false) }

    // 两个分页状态放在 Route 层：进编辑页时列表页离开组合，放在它里面会被
    // 丢弃，返回后列表跳回第一页
    val listPager = rememberEInkListPagerState()
    val reviewPager = rememberEInkListPagerState()

    // 导入确认清单盖在列表上：返回键先收清单，不退出本页（编辑页、弹框各自
    // 接管返回键）
    BackHandler(enabled = uiState.importReview != null) {
        viewModel.onIntent(HighlightRuleIntent.CancelImport)
    }
    // 管理多选态下返回键先退出管理态，不离开规则列表
    BackHandler(enabled = uiState.importReview == null && uiState.selecting) {
        viewModel.onIntent(HighlightRuleIntent.ToggleSelecting)
    }

    // 根为 Box：弹框必须组合在全屏容器子级（EInkDialog 组合契约）
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EInkTheme.colorScheme.background),
    ) {
        val editing = uiState.editing
        if (editing != null) {
            ReaderHighlightRuleEditScreen(
                state = uiState,
                onIntent = viewModel::onIntent,
                onOpenFontPicker = { fontPicker = true },
            )
            // 字体选择页整页盖在编辑页上（组合序在编辑页 BackHandler 之后，
            // 返回键先收字体页）；点选经 onPicked 回填草稿即回
            if (fontPicker) {
                BackHandler { fontPicker = false }
                FontSettingsRoute(
                    fromReader = true,
                    onBack = { fontPicker = false },
                    selectedPath = editing.rule.fontPath,
                    onPicked = { path ->
                        viewModel.onIntent(
                            HighlightRuleIntent.UpdateDraft { it.copy(fontPath = path) }
                        )
                        fontPicker = false
                    },
                )
            }
        } else {
            HighlightRulesScreen(
                state = uiState,
                pager = listPager,
                reviewPager = reviewPager,
                onBack = onBack,
                onImportFile = importFile,
                onExportFile = exportFile,
                onNew = { viewModel.onIntent(HighlightRuleIntent.New) },
                onToggle = { id, enabled ->
                    viewModel.onIntent(HighlightRuleIntent.ToggleEnabled(id, enabled))
                },
                onMove = { id, up -> viewModel.onIntent(HighlightRuleIntent.Move(id, up)) },
                onEdit = { id -> viewModel.onIntent(HighlightRuleIntent.Edit(id)) },
                onIntent = viewModel::onIntent,
                onShowDialog = { dialog = it },
            )
        }

        when (val current = dialog) {
            HighlightRuleDialog.ImportMenu -> EInkDialog(
                onDismiss = { dialog = null },
                title = "导入规则",
                showActions = false,
            ) {
                DialogOption("预设规则", "内置的常用规则，只补缺失的") {
                    dialog = null
                    viewModel.onIntent(
                        HighlightRuleIntent.StartImport(ReaderHighlightRuleSource.Presets)
                    )
                }
                DialogOption("从文件导入", "highlightRule.json / txt") {
                    dialog = null
                    importFile()
                }
                DialogOption("从网址或文本导入", "规则链接，或粘贴的规则 JSON") {
                    dialog = HighlightRuleDialog.ImportText
                }
            }

            HighlightRuleDialog.ExportMenu -> EInkDialog(
                onDismiss = { dialog = null },
                title = "导出规则",
                showActions = false,
            ) {
                DialogOption("导出到文件", "保存为 highlightRule.json") {
                    dialog = null
                    exportFile()
                }
                DialogOption("复制分享链接", "上传当前排版的规则并复制链接") {
                    dialog = null
                    viewModel.onIntent(HighlightRuleIntent.ExportUrl)
                }
            }

            HighlightRuleDialog.ImportText -> ImportTextDialog(
                onDismiss = { dialog = null },
                onImport = { text ->
                    dialog = null
                    viewModel.onIntent(
                        HighlightRuleIntent.StartImport(ReaderHighlightRuleSource.Text(text))
                    )
                },
            )

            HighlightRuleDialog.DeleteSelected -> EInkDialog(
                onDismiss = { dialog = null },
                title = "删除所选规则",
                confirmText = "删除",
                onConfirm = {
                    dialog = null
                    viewModel.onIntent(HighlightRuleIntent.DeleteSelected)
                },
            ) {
                EInkText(
                    text = "确定删除已选的 ${uiState.selectedRuleIds.size} 条规则？删除后不可恢复。",
                    style = EInkTheme.typography.bodyMedium,
                )
            }

            null -> Unit
        }
    }
}

/** 列表页（无状态）：标题 → 列表 / 导入确认清单 → 底部操作栏。 */
@Composable
private fun HighlightRulesScreen(
    state: ReaderHighlightRuleViewModel.UiState,
    pager: EInkListPagerState,
    reviewPager: EInkListPagerState,
    onBack: () -> Unit,
    onImportFile: () -> Unit,
    onExportFile: () -> Unit,
    onNew: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onMove: (String, Boolean) -> Unit,
    onEdit: (String) -> Unit,
    onIntent: (HighlightRuleIntent) -> Unit,
    onShowDialog: (HighlightRuleDialog) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val refresh = LocalEInkRefreshController.current

    // 列表条数变化（删除、导入）后把页首拉回合法位置；首帧不动
    var sizedCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.rules.size) {
        val previous = sizedCount
        sizedCount = state.rules.size
        if (previous != null && previous != state.rules.size) {
            pager.realignToPageStart(state.rules.size)
        }
    }

    // 翻页动作 remember 稳定实例 + 翻页刷新意图（同目录页口径）
    val pageUp: () -> Unit = remember(pager, refresh, scope) {
        {
            scope.launch { pager.pageUp() }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }
    val pageDown: () -> Unit = remember(pager, state.rules.size, refresh, scope) {
        {
            scope.launch { pager.pageDown(state.rules.size) }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }
    val review = state.importReview
    // 清单行数含首行「全部」（分页容量按行数算）
    val reviewRows = review?.items?.size?.plus(1) ?: 0
    val reviewPageUp: () -> Unit = remember(reviewPager, refresh, scope) {
        {
            scope.launch { reviewPager.pageUp() }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }
    val reviewPageDown: () -> Unit = remember(reviewPager, reviewRows, refresh, scope) {
        {
            scope.launch { reviewPager.pageDown(reviewRows) }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }
    val titleAction: (@Composable () -> Unit)? = if (
        review == null && state.supported && !state.loading
    ) {
        {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 导出不常用，移到标题行右侧，底栏只保留返回 / 新建 / 导入；
                // 选择态下标题右侧只留删除。
                if (!state.selecting) {
                    EInkOperationBarIcon(
                        icon = painterResource(R.drawable.eink_ic_note_export),
                        contentDescription = "导出规则",
                        label = "导出",
                        width = 56.dp,
                        enabled = state.rules.isNotEmpty() && !state.busy,
                        onClick = { onShowDialog(HighlightRuleDialog.ExportMenu) },
                    )
                }
                EInkOperationBarIcon(
                    icon = painterResource(
                        if (state.selecting) R.drawable.eink_ic_selection_delete else R.drawable.eink_ic_style_edit,
                    ),
                    contentDescription = if (state.selecting) "删除所选规则" else "管理规则",
                    label = if (state.selecting) "删除" else "管理",
                    width = 56.dp,
                    enabled = if (state.selecting) {
                        state.selectedRuleIds.isNotEmpty() && !state.busy
                    } else {
                        state.rules.isNotEmpty() && !state.busy
                    },
                    onClick = {
                        if (state.selecting) {
                            onShowDialog(HighlightRuleDialog.DeleteSelected)
                        } else {
                            onIntent(HighlightRuleIntent.ToggleSelecting)
                        }
                    },
                )
            }
        }
    } else {
        null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PageTitle("高亮规则", action = titleAction)
        EInkHorizontalDivider()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                !state.supported -> EInkEmptyState("当前宿主不支持高亮规则管理")
                state.loading -> EInkLoading(modifier = Modifier.fillMaxSize())
                review != null -> ImportReviewList(
                    review = review,
                    listState = reviewPager.listState,
                    onPageUp = reviewPageUp,
                    onPageDown = reviewPageDown,
                    onToggle = { onIntent(HighlightRuleIntent.ToggleImportItem(it)) },
                    onToggleAll = { onIntent(HighlightRuleIntent.ToggleImportAll(it)) },
                )
                state.rules.isEmpty() -> EInkEmptyState(
                    "暂无高亮规则\n底栏「新建」添加，或「导入」选取预设规则"
                )
                else -> LazyColumn(
                    state = pager.listState,
                    userScrollEnabled = false,
                    overscrollEffect = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .EInkPagerInput(onPageUp = pageUp, onPageDown = pageDown),
                ) {
                    itemsIndexed(state.rules, key = { _, rule -> rule.id }) { index, rule ->
                        HighlightRuleRow(
                            rule = rule,
                            first = index == 0,
                            last = index == state.rules.lastIndex,
                            selecting = state.selecting,
                            selected = rule.id in state.selectedRuleIds,
                            onToggle = { onToggle(rule.id, it) },
                            onEdit = { onEdit(rule.id) },
                            onMove = { onMove(rule.id, it) },
                            onSelect = { onIntent(HighlightRuleIntent.ToggleRuleSelection(rule.id)) },
                        )
                    }
                }
            }
        }

        // 底部操作栏：导入确认清单在场时是清单动作，否则是列表动作（返回 / 新建 /
        // 导入）；导出已移到标题行右侧，翻页胶囊不再被四个按钮挤出。
        // 翻页胶囊只在内容真的跨页时出现（不足一页的列表不预留翻页位）
        val showPager = if (review != null) {
            reviewPager.canPageUp() || reviewPager.canPageDown(reviewRows)
        } else {
            pager.canPageUp() || pager.canPageDown(state.rules.size)
        }
        EInkOperationBar(
            tabs = emptyList(),
            selectedTabIndex = 0,
            onTabSelect = {},
            showPageArrows = showPager,
            navigationIcon = {
                EInkOperationBarIcon(
                    icon = painterResource(DesignSystemR.drawable.eink_ic_arrow_back),
                    contentDescription = when {
                        review != null -> "取消导入"
                        state.selecting -> "退出管理"
                        else -> "返回"
                    },
                    label = if (review != null || state.selecting) "取消" else "返回",
                    onClick = {
                        when {
                            review != null -> onIntent(HighlightRuleIntent.CancelImport)
                            state.selecting -> onIntent(HighlightRuleIntent.ToggleSelecting)
                            else -> onBack()
                        }
                    },
                )
            },
            actions = {
                if (review != null) {
                    EInkOperationBarIcon(
                        icon = painterResource(R.drawable.eink_ic_check),
                        contentDescription = "导入所选规则",
                        label = "导入所选",
                        enabled = state.importSelectedCount > 0 && !state.busy,
                        onClick = { onIntent(HighlightRuleIntent.ConfirmImport) },
                    )
                } else if (!state.selecting) {
                    EInkOperationBarIcon(
                        icon = painterResource(R.drawable.eink_ic_book_add),
                        contentDescription = "新建规则",
                        label = "新建",
                        enabled = state.supported,
                        onClick = onNew,
                    )
                    EInkOperationBarIcon(
                        icon = painterResource(R.drawable.eink_ic_download_line),
                        contentDescription = "导入规则",
                        label = "导入",
                        enabled = state.supported,
                        onClick = { onShowDialog(HighlightRuleDialog.ImportMenu) },
                    )
                }
            },
            pageArrows = {
                if (review != null) {
                    EInkPageArrows(
                        pageUpEnabled = reviewPager.canPageUp(),
                        pageDownEnabled = reviewPager.canPageDown(reviewRows),
                        onPageUp = reviewPageUp,
                        onPageDown = reviewPageDown,
                    )
                } else {
                    EInkPageArrows(
                        pageUpEnabled = pager.canPageUp(),
                        pageDownEnabled = pager.canPageDown(state.rules.size),
                        onPageUp = pageUp,
                        onPageDown = pageDown,
                    )
                }
            },
        )
    }
}

/** 居中标题行（返回在底部操作栏）；编辑页共用。 */
@Composable
internal fun PageTitle(text: String, action: (@Composable () -> Unit)? = null) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(HighlightRuleTitleHeight),
        contentAlignment = Alignment.Center,
    ) {
        EInkText(text = text, style = EInkTheme.typography.titleLarge)
        if (action != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = EInkSpacing.xs),
            ) {
                action()
            }
        }
    }
}

/**
 * 规则行：名称 + 样式摘要占剩余宽度，点文字区进编辑；其后是「开 | 关」
 * 分段与 ▲▼ 排序（与书架分组调整面板同一形态）。停用的规则名称置灰。
 * 行高随内容（两行文字），各行同构故等高——列表分页按首行实测。
 */
@Composable
private fun HighlightRuleRow(
    rule: ReaderHighlightRule,
    first: Boolean,
    last: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onMove: (Boolean) -> Unit,
    onSelect: () -> Unit,
) {
    if (selecting) {
        // 管理多选态：整行切换勾选，开关与排序箭头暂不出现
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onSelect() })
                .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EInkCheckbox(checked = selected)
            Spacer(modifier = Modifier.width(EInkSpacing.m))
            HighlightRuleText(
                rule = rule,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = EInkSpacing.xxs),
            )
        }
        return
    }
    val name = rule.displayName()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HighlightRuleText(
            rule = rule,
            modifier = Modifier
                .weight(1f)
                .einkClickable(
                    role = Role.Button,
                    onClickLabel = "编辑规则 $name",
                    onClick = onEdit,
                )
                .padding(vertical = EInkSpacing.xxs),
        )
        EInkSegmentedButton(
            options = listOf("开", "关"),
            selectedIndex = if (rule.enabled) 0 else 1,
            onSelect = { onToggle(it == 0) },
            modifier = Modifier
                .width(SwitchWidth)
                .padding(start = EInkSpacing.s),
        )
        SortArrowButton("▲", enabled = !first, onClickLabel = "上移 $name") { onMove(true) }
        SortArrowButton("▼", enabled = !last, onClickLabel = "下移 $name") { onMove(false) }
    }
}

/** 规则行两行文字（名称 + 样式摘要）；正常态与多选态共用，保证行高一致。 */
@Composable
private fun HighlightRuleText(rule: ReaderHighlightRule, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        EInkText(
            text = rule.displayName(),
            style = EInkTheme.typography.bodyLarge,
            color = if (rule.enabled) {
                EInkTheme.colorScheme.onSurface
            } else {
                EInkTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        EInkText(
            text = rule.summary(),
            style = EInkTheme.typography.labelMedium,
            color = EInkTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 排序箭头文本按钮（与书架分组调整面板同形态，行内共用件）。 */
@Composable
private fun SortArrowButton(symbol: String, enabled: Boolean, onClickLabel: String, onClick: () -> Unit) {
    EInkText(
        text = symbol,
        style = EInkTheme.typography.titleMedium,
        color = if (enabled) EInkTheme.colorScheme.onSurface else EInkTheme.colorScheme.outline,
        modifier = Modifier
            .einkClickable(enabled = enabled, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
            .padding(horizontal = EInkSpacing.s, vertical = EInkSpacing.xxs),
    )
}

/**
 * 导入确认清单：首行「全部」一键全选 / 全不选，其后每条一行（勾选框 +
 * 规则名 + 与库里现有规则的关系）。定高行分页，翻页键与底栏箭头同一动作。
 */
@Composable
private fun ImportReviewList(
    review: ReaderHighlightRuleViewModel.ImportReview,
    listState: LazyListState,
    onPageUp: () -> Unit,
    onPageDown: () -> Unit,
    onToggle: (Int) -> Unit,
    onToggleAll: (Boolean) -> Unit,
) {
    val allSelected = review.items.isNotEmpty() && review.items.all { it.selected }
    val rowCount = review.items.size + 1
    Column(modifier = Modifier.fillMaxSize()) {
        EInkText(
            text = "${review.title} · 已勾选 ${review.items.count { it.selected }} / ${review.items.size}",
            style = EInkTheme.typography.labelMedium,
            color = EInkTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.xs),
        )
        LazyColumn(
            state = listState,
            userScrollEnabled = false,
            overscrollEffect = null,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .EInkPagerInput(onPageUp = onPageUp, onPageDown = onPageDown),
        ) {
            item(key = "all") {
                CheckRow(
                    label = "全部",
                    checked = allSelected,
                    onClickLabel = if (allSelected) "全不选" else "全选",
                    onClick = { onToggleAll(!allSelected) },
                )
            }
            itemsIndexed(review.items, key = { _, item -> item.rule.id }) { index, item ->
                CheckRow(
                    label = item.rule.displayName(),
                    checked = item.selected,
                    onClickLabel = if (item.selected) "取消勾选" else "勾选",
                    trailing = importStatusLabel(item.status),
                    onClick = { onToggle(index) },
                )
            }
        }
    }
}

/** 勾选行：整行即点击热区（勾选框本身不响应点击），行尾可带状态文字。 */
@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    onClickLabel: String,
    onClick: () -> Unit,
    trailing: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            // 勾选框本身不响应点击，整行是热区；语义是勾选框
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() })
            .padding(horizontal = EInkSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EInkCheckbox(checked = checked)
        Spacer(modifier = Modifier.width(EInkSpacing.m))
        EInkText(
            text = label,
            style = EInkTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) {
            Spacer(modifier = Modifier.width(EInkSpacing.s))
            EInkText(
                text = trailing,
                style = EInkTheme.typography.labelMedium,
                color = EInkTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 菜单弹框里的一行：名称 + 说明，整行可点。 */
@Composable
private fun DialogOption(title: String, description: String, onClick: () -> Unit) {
    EInkListItem(
        headline = title,
        supportingText = description,
        onClick = onClick,
        onClickLabel = title,
        headlineMaxLines = 1,
    )
}

/** 网址 / 文本导入：粘贴规则链接或 JSON，确认后交宿主解析。 */
@Composable
private fun ImportTextDialog(onDismiss: () -> Unit, onImport: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    EInkDialog(
        onDismiss = onDismiss,
        title = "导入规则",
        confirmText = "导入",
        onConfirm = { onImport(text) },
        scrim = true,
    ) {
        EInkTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            hint = "粘贴规则 JSON，或规则文件的网址",
            singleLine = false,
        )
    }
}
