package io.legado.app.eink.feature.home

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.eink.R
import io.legado.app.eink.app.EInkAppUpdateViewModel
import io.legado.app.eink.contract.BookshelfGroupIds
import io.legado.app.eink.contract.BookshelfItemUiModel
import io.legado.app.eink.contract.BookshelfShelfEntryUiModel
import io.legado.app.eink.designsystem.navigation.EInkOperationBar
import io.legado.app.eink.designsystem.navigation.EInkOperationBarIcon
import io.legado.app.eink.designsystem.navigation.EInkOperationTab
import io.legado.app.eink.designsystem.navigation.EInkPageArrows
import io.legado.app.eink.designsystem.navigation.EInkTopBar
import io.legado.app.eink.designsystem.pager.EInkPageController
import io.legado.app.eink.designsystem.pager.rememberEInkGridPagerState
import io.legado.app.eink.designsystem.pager.rememberEInkListPagerState
import io.legado.app.eink.designsystem.refresh.EInkRefreshIntent
import io.legado.app.eink.designsystem.refresh.LocalEInkRefreshController
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme
import io.legado.app.eink.feature.bookshelf.ADJUST_PAGE_SIZE_FALLBACK
import io.legado.app.eink.feature.bookshelf.BookAssignPanel
import io.legado.app.eink.feature.bookshelf.BookContextMenu
import io.legado.app.eink.feature.bookshelf.BookshelfScreen
import io.legado.app.eink.feature.bookshelf.BookshelfStylePanel
import io.legado.app.eink.feature.bookshelf.BookshelfViewModel
import io.legado.app.eink.feature.bookshelf.FilterAdjustPanel
import io.legado.app.eink.feature.bookshelf.FilterMenuTitleChip
import io.legado.app.eink.feature.bookshelf.GroupAdjustPanel
import io.legado.app.eink.feature.bookshelf.ShelfFilterMenu
import io.legado.app.eink.feature.bookshelf.ShelfGroupEntryDialogs
import io.legado.app.eink.feature.bookshelf.adjustPanelTargetPage
import io.legado.app.eink.feature.bookshelf.awaitLocalCovers
import io.legado.app.eink.feature.bookshelf.bookshelfGridCellWidth
import io.legado.app.eink.feature.bookshelf.bookshelfListRowHeight
import io.legado.app.eink.feature.bookshelf.stylePanelRowCount
import io.legado.app.eink.feature.bookshelf.syncedColumnsFor
import io.legado.app.eink.feature.bookshelf.prewarmFirstScreenCovers
import io.legado.app.eink.feature.common.EInkCoverHeight
import io.legado.app.eink.feature.common.EInkCoverWidth
import io.legado.app.eink.feature.common.coverTargetSizePx
import io.legado.app.eink.feature.common.prefetchCovers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 首页 Tab 下标。 */
internal object HomeTabs {
    const val BOOKSHELF = 0
    const val MINE = 1
}

/** 首页 Tab 文案（从左到右），同时作为头部标题。 */
private val HomeTabLabels = listOf("书架", "我的")

/** 首页 Tab 图标素材对（从左到右）：线性（未选中）+ 填充（选中），沿用 View 版底栏图标。 */
private val HomeTabIcons = listOf(
    R.drawable.eink_ic_bottom_books_e to R.drawable.eink_ic_bottom_books_s,
    R.drawable.eink_ic_bottom_person_e to R.drawable.eink_ic_bottom_person_s
)

/**
 * 首页 Route — ViewModel 感知层。
 *
 * 结构参考微信读书墨水屏版，搜索入口收敛为顶栏图标（不再占内容区
 * 纵向空间）：
 *  - 顶栏（大标题 headlineMedium + 右侧动作）：搜索图标常驻最右（点击进入搜索页，
 *    两 Tab 同一角位可达）；筛选按钮 = 顶层书架标题内容整块（书架 +
 *    图标 + 筛选名一并可点，打开筛选下拉）；组视图标题为面包屑
 *    「书架/分组名」（前缀提示点击退回顶层书架）；
 *    书架 Tab 另显示刷新按钮与书架样式入口（打开个性化配置面板
 *    [BookshelfStylePanel]，六项样式即改即提交、书架实时预览），
 *    "我的" Tab 仅搜索图标；
 *  - 中间内容区：书架 / 我的 两个 Tab；
 *  - 底部通用操作栏（[EInkOperationBar]）：左侧 Tab 切换，
 *    右侧上/下箭头按当前 Tab 整页翻页（书架条目 /「我的」条目，
 *    零动画整页跳转），不可翻页时置灰。
 *
 * 书架布局默认网格、由 [BookshelfUiState.isGridLayout] 驱动（顶栏不设
 * 直接切换按钮，布局经个性化配置面板写入宿主样式后回流），列表与网格
 * 各持一套固定页分页状态（[rememberEInkListPagerState] /
 * [rememberEInkGridPagerState]），经 [EInkPageController] 统一驱动
 * 底部操作栏翻页与页首对齐。orientation 与书架列表行高为分页几何键：
 * 旋转或字体缩放改变行高后，分页状态重建、页首回第一页并重新实测页项数。
 */
@Composable
internal fun HomeRoute(
    /** 书架被顶层屏覆盖（驻留层未放置）时为 true：数据/消息/输入全部冻结让位。 */
    covered: Boolean,
    startedInReader: Boolean,
    updateViewModel: EInkAppUpdateViewModel,
    onBookClick: (String) -> Unit,
    onBookLongClick: (BookshelfItemUiModel) -> Unit,
    onSearch: () -> Unit,
    onOpenFullMode: () -> Unit = {},
    onOpenFontSettings: () -> Unit = {},
    onOpenWebDavSync: () -> Unit = {},
    onOpenPagingSettings: () -> Unit = {},
    onOpenThemeDebug: () -> Unit = {},
    onOpenComponentGallery: () -> Unit = {},
    viewModel: BookshelfViewModel = viewModel()
) {
    // 驻留冻结：covered（书架驻留层）期间沿用离开时的 uiState——缓存泵角标、
    // 最后阅读重排等后台变化不驱动隐藏层重组（墨水屏整页闪烁源）；揭开时
    // 一次性跳到最新，只重组变化项。VM 后台收集不受影响，数据持续保鲜
    val latestUiState = viewModel.uiState.collectAsStateWithLifecycle()
    val uiState = rememberStaleWhenCovered(latestUiState, covered)

    // 直达阅读返回立即显示条目。门控跟随本次首页，进程内其他入口不共享。
    var coversReady by rememberSaveable { mutableStateOf(startedInReader) }
    if (!startedInReader) {
        // 内容帧的 draw 可能仍需数百毫秒。等这次组合提交并跨过绘制再上报。
        var shelfDrawn by remember { mutableStateOf(false) }
        ReportDrawnWhen { shelfDrawn }
        val showContent = !uiState.isLoading && (coversReady || uiState.isEmpty)
        LaunchedEffect(showContent) {
            if (showContent) {
                withFrameNanos { }
                shelfDrawn = true
            }
        }
    }

    // 一次性消息 → Toast（分组管理操作失败反馈；与 BookDetailRoute 等同一消费模式）。
    // 驻留期间暂停收集：书架后台产生的消息 Toast 会越过顶层屏弹出
    val context = LocalContext.current
    LaunchedEffect(viewModel, covered) {
        if (!covered) {
            viewModel.messages.collect { msg ->
                Toast.makeText(context, msg.format(context), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 分页几何键（旋转/分屏改变列数或行高）：变化后书架分页状态整体重建，
    // 页首回第一页并按新布局重新实测页项数
    val configuration = LocalConfiguration.current
    val orientation = configuration.orientation
    // 竖屏/横屏视口宽（min/max 维度，与当前方向无关）：面板提交时按当前
    // 形态格宽锚定同步另一方向档位（syncedColumnsFor）的换算基准
    val portraitViewportWidth =
        minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    val landscapeViewportWidth =
        maxOf(configuration.screenWidthDp, configuration.screenHeightDp).dp

    // 仅切换 UI 局部状态（当前 Tab），按 UDF 约定保留在 composable
    var selectedTab by rememberSaveable { mutableIntStateOf(HomeTabs.BOOKSHELF) }

    // 书架个性化配置面板显隐（UI 局部状态）：样式改动经 VM updateStyle
    // 乐观提交，面板关闭只卸载弹层组合。不随导航栈保存——面板仅属于
    // 书架界面在场的这段时间，离开首页即收起，返回不复活
    var showStylePanel by remember { mutableStateOf(false) }

    // 书架筛选面板显隐（UI 局部状态，同 showStylePanel 纪律：
    // 筛选下拉/管理筛选器面板显隐（同面板纪律：不随导航栈保存）
    var showFilterMenu by remember { mutableStateOf(false) }
    var showFilterManage by remember { mutableStateOf(false) }
    // 两个底部调整面板页索引（底部操作栏 ▲▼ 驱动；打开时归零/定位）
    var filterManagePage by remember { mutableIntStateOf(0) }
    // 书架样式面板翻页（同两调整面板：底部 ▲▼ 与面板内滑动驱动，每页
    // 行数实测反推；打开时归零。行高与调整面板不同构，单独持页大小）
    var stylePanelPage by remember { mutableIntStateOf(0) }
    val stylePanelPageSizeState = remember { mutableIntStateOf(ADJUST_PAGE_SIZE_FALLBACK) }
    var groupAdjustPage by remember { mutableIntStateOf(0) }
    // 底部调整面板每页行数：根 BoxWithConstraints 内按内容区高度更新
    //（箭头槽与对话框回调在其作用域外，经本状态读取）
    val adjustPageSizeState = remember { mutableIntStateOf(ADJUST_PAGE_SIZE_FALLBACK) }

    // 网格列数显示值与当前内容宽（根 BoxWithConstraints 内更新）：面板挂
    // Route 组合尾部（作用域外），经本状态读取——同 adjustPageSizeState
    // 手法；resolvedContentWidth 供面板回调锚定同步另一方向档位
    var resolvedGridColumns by remember { mutableIntStateOf(3) }
    var resolvedContentWidth by remember { mutableStateOf(0.dp) }

    // 条目长按菜单三态（UI 局部状态，同面板纪律：不随导航栈保存）
    var menuGroup by remember { mutableStateOf<BookshelfShelfEntryUiModel.Group?>(null) }
    var renamingGroup by remember { mutableStateOf<BookshelfShelfEntryUiModel.Group?>(null) }
    var dissolvingGroup by remember { mutableStateOf<BookshelfShelfEntryUiModel.Group?>(null) }

    // 分组排序面板（UI 局部状态，同面板纪律）：非空 = 打开，打开时定位到
    // 该组所在页；退出经面板回调一次性提交新序（无变则零落库）
    var sortPanel by remember { mutableStateOf<BookshelfShelfEntryUiModel.Group?>(null) }

    // 长按书菜单（UI 局部状态，同面板纪律；归组面板显隐由 VM assignBook 驱动）
    var menuBook by remember { mutableStateOf<BookshelfItemUiModel?>(null) }
    var creatingGroup by remember { mutableStateOf(false) }


    // 列表封面尺寸单点解析（同网格格宽约定：显示与预取共用同一 Dp 值，
    // 封面缓存键逐字节一致）：行高取基础封面高与字体缩放下文字实需高的
    // 较大值（bookshelfListRowHeight KDoc），宽按 66:90 等比随行高伸缩。
    // 三档行高必须与 BookListItem 实际渲染样式一致（作者/进度/最新章节
    // 均为 bodyMedium）：失配会在大字体倍率下竖向截断
    val typography = EInkTheme.typography
    val listCoverHeight = bookshelfListRowHeight(
        density = LocalDensity.current,
        titleLineHeight = typography.titleMedium.lineHeight,
        authorLineHeight = typography.bodyMedium.lineHeight,
        chapterLineHeight = typography.bodyMedium.lineHeight,
        showLatestChapter = uiState.style.showLatestChapter,
        rowSpacing = EInkSpacing.xs,
        verticalPadding = EInkSpacing.xxs
    )
    val listCoverWidth = listCoverHeight * (EInkCoverWidth / EInkCoverHeight)

    // 书架固定页分页：首次布局测出一页项数，之后按该项数整页跳转；
    // 列表与网格各一套状态，切换布局后各自停在离开时的页。
    // 行高是列表分页几何键（行高随字体缩放伸缩，不再恒定）：改变后
    // 分页状态重建、页首回第一页并按新行高重新实测页项数
    // 范围与筛选同入几何键：切组或切筛选即换书集，分页状态重建回第一页
    val listPager = rememberEInkListPagerState(
        orientation, listCoverHeight,
        uiState.selectedScopeId, uiState.selectedFilterId,
    )
    // 标题最大行数与每行列数（竖屏/横屏两键）都改变网格条目几何
    // （行高/列数），必须重建并重测页项数；对齐只改文字位置，不影响
    // 几何，不入键
    val gridPager = rememberEInkGridPagerState(
        orientation,
        uiState.style.gridColumns,
        uiState.style.landscapeGridColumns,
        uiState.style.titleMaxLines,
        uiState.selectedScopeId,
        uiState.selectedFilterId,
    )
    val pager: EInkPageController = if (uiState.isGridLayout) gridPager else listPager
    // 「我的」页独立分页状态（条目整页翻页，对齐书架约定；行高与方向
    // 无关，保持无参——不作为几何键）
    val minePager = rememberEInkListPagerState()
    val scope = rememberCoroutineScope()
    val totalBooks = uiState.entries.size

    // 翻页动作：底部操作栏 ▲▼ 与列表/网格滑动手势共用（固定页项数，零动画整页跳转）。
    // remember 稳定实例：下传后接收方（BookshelfScreen / 分页输入）不因
    // lambda 逐次更换而被迫重组；翻页后上报 PageTurn 意图（规范 §26/§40，
    // NoOp 控制器下零行为，设备 Adapter 接入后由 Policy 决定档位）
    val refresh = LocalEInkRefreshController.current
    val pageUp: () -> Unit = remember(pager, refresh, scope) {
        {
            scope.launch { pager.pageUp() }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }
    val pageDown: () -> Unit = remember(pager, totalBooks, refresh, scope) {
        {
            scope.launch { pager.pageDown(totalBooks) }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }
    // 「我的」页翻页动作（与书架同款零动画整页跳转；条目总数由列表
    // 布局信息提供，箭头槽内读取）
    val minePageUp: () -> Unit = remember(minePager, refresh, scope) {
        {
            scope.launch { minePager.pageUp() }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }
    val minePageDown: () -> Unit = remember(minePager, refresh, scope) {
        {
            scope.launch {
                minePager.pageDown(minePager.listState.layoutInfo.totalItemsCount)
            }
            refresh.requestRefresh(EInkRefreshIntent.PageTurn)
        }
    }

    // 数据变化（最后阅读排序更新/增删）后把实际滚动对齐回页首：
    // 列表原地重排后首可见项可能与 pageStart 脱钩。分页状态随导航栈
    // 保存恢复，从阅读页/搜索页返回时恢复离开时的 pageStart（不回
    // 第一页），本 realign 负责把恢复的滚动位置对齐到该页首；
    // 布局切换也走此处（对新分页状态对齐，未测量前 no-op）
    LaunchedEffect(uiState.entries, uiState.isGridLayout) {
        pager.realignToPageStart(uiState.entries.size)
    }

    // 预取所需 Context 与 Density（Route 作用域取一次，effect 内不重复解析）
    val prefetchContext = LocalContext.current
    val prefetchDensity = LocalDensity.current

    // 翻页箭头槽：canPageUp/canPageDown 读取分页状态（pageStart 为
    // mutableStateOf），在 Route 作用域读取会让整个首页随每次翻页重组；
    // 收敛到本槽内读取，翻页只重组箭头两个图标。按当前 Tab 分派：
    // 书架 Tab 驱动书架分页（不可翻页时置灰），「我的」Tab 驱动其条目
    // 分页（条目未满一页时两箭头同样置灰）
    val pageArrows: @Composable () -> Unit = {
        val isBookshelfTab = selectedTab == HomeTabs.BOOKSHELF
        if (isBookshelfTab && showStylePanel) {
            // 书架样式面板在场：底部箭头翻面板页（书架分页不动）
            val panelRows = stylePanelRowCount(
                uiState.selectedScopeId == BookshelfGroupIds.ALL,
                uiState.style.isGridLayout,
            )
            val panelPageSize = stylePanelPageSizeState.intValue
            EInkPageArrows(
                pageUpEnabled = stylePanelPage > 0,
                pageDownEnabled = stylePanelPage < (panelRows + panelPageSize - 1) / panelPageSize - 1,
                onPageUp = { stylePanelPage = adjustPanelTargetPage(stylePanelPage, -1, panelRows, panelPageSize) },
                onPageDown = { stylePanelPage = adjustPanelTargetPage(stylePanelPage, +1, panelRows, panelPageSize) },
            )
        } else if (isBookshelfTab && showFilterManage) {
            // 调整筛选器面板在场：底部箭头翻面板页（书架分页不动）
            val pageCount = (uiState.manageableFilters.size + adjustPageSizeState.intValue - 1) / adjustPageSizeState.intValue
            EInkPageArrows(
                pageUpEnabled = filterManagePage > 0,
                pageDownEnabled = filterManagePage < pageCount - 1,
                onPageUp = { filterManagePage = adjustPanelTargetPage(filterManagePage, -1, uiState.manageableFilters.size, adjustPageSizeState.intValue) },
                onPageDown = { filterManagePage = adjustPanelTargetPage(filterManagePage, +1, uiState.manageableFilters.size, adjustPageSizeState.intValue) },
            )
        } else if (isBookshelfTab && sortPanel != null) {
            // 调整分组面板在场：同款底部翻页
            val pageCount = (uiState.userGroups.size + adjustPageSizeState.intValue - 1) / adjustPageSizeState.intValue
            EInkPageArrows(
                pageUpEnabled = groupAdjustPage > 0,
                pageDownEnabled = groupAdjustPage < pageCount - 1,
                onPageUp = { groupAdjustPage = adjustPanelTargetPage(groupAdjustPage, -1, uiState.userGroups.size, adjustPageSizeState.intValue) },
                onPageDown = { groupAdjustPage = adjustPanelTargetPage(groupAdjustPage, +1, uiState.userGroups.size, adjustPageSizeState.intValue) },
            )
        } else {
            val activePager: EInkPageController = if (isBookshelfTab) pager else minePager
            val activeTotal = if (isBookshelfTab) totalBooks
            else minePager.listState.layoutInfo.totalItemsCount
            EInkPageArrows(
                pageUpEnabled = activePager.canPageUp(),
                pageDownEnabled = activePager.canPageDown(activeTotal),
                onPageUp = { if (isBookshelfTab) pageUp() else minePageUp() },
                onPageDown = { if (isBookshelfTab) pageDown() else minePageDown() }
            )
        }
    }

    // 格宽单点解析：显示（BookshelfScreen）与预取共用同一 Dp，封面缓存
    // 键逐字节一致（bookshelfGridCellWidth KDoc）。Route 级一次
    // BoxWithConstraints，不做逐项测量
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availableWidth = maxWidth
        // 显示列数 = 当前形态的字面档位（竖屏/横屏各取各的设定键，与宿主
        // 同规则）；显示与预热共用同一列数（封面缓存键一致的前提）
        val gridColumns = if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
            uiState.style.landscapeGridColumns
        } else {
            uiState.style.gridColumns
        }
        LaunchedEffect(viewModel) {
            if (coversReady) return@LaunchedEffect
            awaitLocalCovers(
                prewarm = {
                    val first = viewModel.uiState.first { !it.isLoading }
                    withContext(Dispatchers.IO) {
                        prewarmFirstScreenCovers(prefetchContext, first, prefetchDensity, availableWidth, gridColumns)
                    }
                },
                onReady = { coversReady = true },
            )
        }
        val gridCellWidth = bookshelfGridCellWidth(availableWidth, gridColumns)
        // 发布给作用域外的面板（同 adjustPageSizeState 手法）
        resolvedGridColumns = gridColumns
        resolvedContentWidth = availableWidth

        // 封面预取：当前页落定后预热下一页封面进内存缓存。加格宽/列表
        // 行高键：列数/屏宽/字体缩放变化时按新尺寸重新预热
        LaunchedEffect(uiState.entries, uiState.isGridLayout, gridCellWidth, listCoverHeight) {
            val activePager = if (uiState.isGridLayout) gridPager else listPager
            // 与显示严格同源：网格用 bookshelfGridCellWidth、列表用
            // bookshelfListRowHeight 的同一 Dp 值（coverTargetSizePx 单点
            // 换算），预取键与显示键逐字节一致
            val (coverWidthPx, coverHeightPx) = if (uiState.isGridLayout) {
                coverTargetSizePx(
                    gridCellWidth,
                    gridCellWidth * (EInkCoverHeight / EInkCoverWidth),
                    prefetchDensity
                )
            } else {
                coverTargetSizePx(listCoverWidth, listCoverHeight, prefetchDensity)
            }
            snapshotFlow { activePager.pageStart to activePager.pageItemCount }
                .collect { page ->
                    val start = page.first
                    val pageSize = page.second
                    if (pageSize <= 0) return@collect
                    // 混合条目只预取书籍封面：组磁贴封面不在翻页预取口径内
                    //（组视图内容为纯书籍条目，不受影响），书籍预取管线保持不变
                    val pageItems = uiState.entries
                        .drop(start + pageSize).take(pageSize)
                        .filterIsInstance<BookshelfShelfEntryUiModel.Book>()
                        .map { it.book }
                    prefetchCovers(
                        context = prefetchContext,
                        items = pageItems,
                        widthPx = coverWidthPx,
                        heightPx = coverHeightPx,
                        coverUrl = { it.coverUrl },
                        sourceOrigin = { it.origin },
                    )
                }
        }

        HomeScreen(
            selectedTab = selectedTab,
            onSelectTab = { target ->
                // 面板仅属于书架界面：切到「我的」即收起（底部操作条在面板
                // 点击层之外，Tab 切换是面板打开期间唯一可达的其它界面）
                if (selectedTab != target) {
                    // 面板仅属于书架界面：切 Tab 全量收起（样式/筛选/两调整
                    // 面板/长按菜单与输入弹框/归组面板，与样式面板同纪律）
                    showStylePanel = false
                    showFilterMenu = false
                    showFilterManage = false
                    sortPanel = null
                    creatingGroup = false
                    menuBook = null
                    menuGroup = null
                    renamingGroup = null
                    dissolvingGroup = null
                    viewModel.closeAssign()
                }
                selectedTab = target
            },
            headerTitle = if (selectedTab == HomeTabs.BOOKSHELF) {
                uiState.scopeGroupName ?: HomeTabLabels[selectedTab]
            } else {
                HomeTabLabels[selectedTab]
            },
            // 组视图面包屑前缀（方案 C）：分组名标题带「书架/」前缀
            // （bodyLarge、紧贴标题密排），提示点击标题退回顶层书架
            titlePrefix = if (
                selectedTab == HomeTabs.BOOKSHELF &&
                uiState.selectedScopeId != BookshelfGroupIds.ALL
            ) "${HomeTabLabels[HomeTabs.BOOKSHELF]}/" else null,
            // 标题点击（2026-10-28：顶层书架的筛选按钮 = 标题内容整块
            // 「书架 + 图标 + 筛选名」）：组视图退到顶层（会话级，所选分组
            // 记录保留）；顶层书架打开筛选下拉；其余（我的 Tab / 无可用
            // 筛选器）标题不可点
            onTitleClick = if (selectedTab == HomeTabs.BOOKSHELF) {
                if (uiState.selectedScopeId != BookshelfGroupIds.ALL) {
                    { viewModel.exitGroup() }
                } else if (uiState.filterSelectorAvailable) {
                    {
                        // 与其余顶栏面板入口同款互斥收起
                        showStylePanel = false
                        showFilterManage = false
                        sortPanel = null
                        showFilterMenu = !showFilterMenu
                    }
                } else {
                    null
                }
            } else {
                null
            },
            titleClickLabel = when {
                selectedTab == HomeTabs.BOOKSHELF &&
                    uiState.selectedScopeId != BookshelfGroupIds.ALL -> "返回书架"
                selectedTab == HomeTabs.BOOKSHELF &&
                    uiState.selectedScopeId == BookshelfGroupIds.ALL &&
                    uiState.filterSelectorAvailable -> "筛选"
                else -> null
            },
            contentOverlay = {
                // 底部调整面板挂内容区（不盖底部操作栏——▲▼ 承担面板翻页）；
                // 顶栏侧不共存由各入口的全量互斥状态保证（点其他入口即关面板）
                if (sortPanel != null && selectedTab == HomeTabs.BOOKSHELF &&
                    uiState.userGroups.isNotEmpty()
                ) {
                    GroupAdjustPanel(
                        groups = uiState.userGroups,
                        pageSize = adjustPageSizeState.intValue,
                        pageIndex = groupAdjustPage,
                        onPageSizeMeasured = { adjustPageSizeState.intValue = it },
                        onApplyAdjustments = viewModel::applyGroupAdjustments,
                        onHideBlocked = viewModel::notifyLastShownGuard,
                        // 面板内上下滑动整页翻动（与底部 ▲▼ 同一夹取判据）
                        onPageUp = { groupAdjustPage = adjustPanelTargetPage(groupAdjustPage, -1, uiState.userGroups.size, adjustPageSizeState.intValue) },
                        onPageDown = { groupAdjustPage = adjustPanelTargetPage(groupAdjustPage, +1, uiState.userGroups.size, adjustPageSizeState.intValue) },
                        onDismiss = { sortPanel = null },
                    )
                }
                if (showFilterManage && selectedTab == HomeTabs.BOOKSHELF &&
                    uiState.manageableFilters.isNotEmpty()
                ) {
                    FilterAdjustPanel(
                        filters = uiState.manageableFilters,
                        pageSize = adjustPageSizeState.intValue,
                        pageIndex = filterManagePage,
                        onPageSizeMeasured = { adjustPageSizeState.intValue = it },
                        onApplyAdjustments = viewModel::applyFilterAdjustments,
                        onHideBlocked = viewModel::notifyLastShownGuard,
                        // 面板内上下滑动整页翻动（与底部 ▲▼ 同一夹取判据）
                        onPageUp = { filterManagePage = adjustPanelTargetPage(filterManagePage, -1, uiState.manageableFilters.size, adjustPageSizeState.intValue) },
                        onPageDown = { filterManagePage = adjustPanelTargetPage(filterManagePage, +1, uiState.manageableFilters.size, adjustPageSizeState.intValue) },
                        onDismiss = { showFilterManage = false },
                    )
                }
                if (showFilterMenu && selectedTab == HomeTabs.BOOKSHELF &&
                    uiState.selectedScopeId == BookshelfGroupIds.ALL
                ) {
                    ShelfFilterMenu(
                        filters = uiState.filters,
                        selectedFilterId = uiState.selectedFilterId,
                        onSelectFilter = viewModel::selectFilter,
                        onOpenManage = {
                            showStylePanel = false
                            sortPanel = null
                            filterManagePage = 0
                            showFilterManage = true
                        },
                        onDismiss = { showFilterMenu = false },
                    )
                }
            },
            showRefresh = selectedTab == HomeTabs.BOOKSHELF,
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            onShowStylePanel = {
                showFilterMenu = false
                showFilterManage = false
                sortPanel = null
                stylePanelPage = 0
                showStylePanel = true
            },
            filterAction = if (
                selectedTab == HomeTabs.BOOKSHELF &&
                uiState.filterSelectorAvailable &&
                uiState.selectedScopeId == BookshelfGroupIds.ALL   // 组视图无筛选入口（spec D7）；与组视图可点击标题（退出分组）由 scopeId 互斥
            ) {
                { contentColor: Color ->
                    FilterMenuTitleChip(
                        activeFilterName = if (uiState.selectedFilterId == BookshelfGroupIds.NONE) null
                        else uiState.filters
                            .firstOrNull { it.groupId == uiState.selectedFilterId }?.name,
                        contentColor = contentColor,
                    )
                }
            } else {
                null
            },
            onSearchClick = onSearch,
            pageArrows = pageArrows,
            bookshelf = {
                BookshelfScreen(
                    state = uiState,
                    gridCellWidth = gridCellWidth,
                    gridColumns = gridColumns,
                    listCoverWidth = listCoverWidth,
                    listCoverHeight = listCoverHeight,
                    onBookClick = onBookClick,
                    // 长按拦截：分组展示关闭时直达详情（旧行为）；开启时长按菜单
                    // （详情/加入分组…）
                onBookLongClick = { book ->
                    if (uiState.style.groupsEnabled) menuBook = book else onBookLongClick(book)
                },
                    onGroupClick = { group -> viewModel.enterGroup(group.groupId) },
                    onGroupLongClick = { group -> menuGroup = group },
                    listState = listPager.listState,
                    gridState = gridPager.gridState,
                    onPageUp = pageUp,
                    onPageDown = pageDown,
                    emptyMessage = when {
                        uiState.selectedScopeId != BookshelfGroupIds.ALL -> "此分组暂无书籍"
                        uiState.selectedFilterId != BookshelfGroupIds.NONE -> "没有符合筛选的书籍"
                        else -> "书架为空"
                    },
                    // 双 Tab 常驻组合：仅当前 Tab 的分页区注册音量键，
                    // 隐藏分页区不得占住按键枢纽栈顶；驻留期间整层让位
                    //（阅读页音量键翻页优先）
                    inputEnabled = selectedTab == HomeTabs.BOOKSHELF && !covered,
                    coversReady = coversReady,
                )
            },
            mine = {
                MineScreen(
                    pager = minePager,
                    onPageUp = minePageUp,
                    onPageDown = minePageDown,
                    updateViewModel = updateViewModel,
                    onOpenFontSettings = onOpenFontSettings,
                    onOpenWebDavSync = onOpenWebDavSync,
                    onOpenPagingSettings = onOpenPagingSettings,
                    onOpenFullMode = onOpenFullMode,
                    onOpenThemeDebug = onOpenThemeDebug,
                onOpenComponentGallery = onOpenComponentGallery,
                inputEnabled = selectedTab != HomeTabs.BOOKSHELF && !covered
            )
            }
        )
    }

    // 面板挂在 Route 组合尾部（BoxWithConstraints 作用域外）：EInkDialog
    // 自带全屏点击层，面板开着时天然拦截顶栏按钮的重复点击
    if (showStylePanel) {
        // 行数口径与底部 ▲▼ 页数一致（面板行构成见 stylePanelRowCount）
        val stylePanelRows = stylePanelRowCount(
            uiState.selectedScopeId == BookshelfGroupIds.ALL,
            uiState.style.isGridLayout,
        )
        BookshelfStylePanel(
            style = uiState.style,
            gridColumns = resolvedGridColumns,
            // 选定列数 = 当前方向字面档位直接落库；另一方向按当前格宽锚定
            // 同步计算、两键一次原子提交（用户设一次，横竖屏/双模式自洽；
            // 旋转本身不写）
            onColumnsChange = { target ->
                val landscape = orientation == Configuration.ORIENTATION_LANDSCAPE
                val otherWidth = if (landscape) portraitViewportWidth else landscapeViewportWidth
                val synced = syncedColumnsFor(resolvedContentWidth, target, otherWidth)
                viewModel.updateStyle(
                    if (landscape) {
                        uiState.style.copy(landscapeGridColumns = target, gridColumns = synced)
                    } else {
                        uiState.style.copy(gridColumns = target, landscapeGridColumns = synced)
                    }
                )
            },
            onStyleChange = viewModel::updateStyle,
            onGroupsEnabledChange = viewModel::setGroupsEnabled,
            // 约束：顶层书架（无筛选/筛选视图）均可显示该开关——过渡默认
            // 选中已覆盖就地切换；仅组视图（点聚合条目进入）隐藏
            showGroupsToggle = uiState.selectedScopeId == BookshelfGroupIds.ALL,
            // 翻页（同底部调整面板）：每页行数面板实测回报，页索引由底部
            // ▲▼ 与面板内滑动驱动
            pageSize = stylePanelPageSizeState.intValue,
            pageIndex = stylePanelPage,
            onPageSizeMeasured = { stylePanelPageSizeState.intValue = it },
            onPageUp = { stylePanelPage = adjustPanelTargetPage(stylePanelPage, -1, stylePanelRows, stylePanelPageSizeState.intValue) },
            onPageDown = { stylePanelPage = adjustPanelTargetPage(stylePanelPage, +1, stylePanelRows, stylePanelPageSizeState.intValue) },
            onDismiss = { showStylePanel = false },
        )
    }


    // 条目长按管理菜单三态（spec D11 修订，P1）：动作菜单 → 重命名/解散
    // 二级弹框 / 排序面板，互斥由上方局部状态保证
    ShelfGroupEntryDialogs(
        menuGroup = menuGroup,
        renamingGroup = renamingGroup,
        dissolvingGroup = dissolvingGroup,
        onRename = { groupId, name ->
            viewModel.renameGroup(groupId, name)
            renamingGroup = null
        },
        onOpenAdjust = { group ->
            menuGroup = null
            showFilterMenu = false
            showStylePanel = false
            showFilterManage = false
            sortPanel = group
            val idx = uiState.userGroups.indexOfFirst { it.groupId == group.groupId }
            groupAdjustPage = (if (idx >= 0) idx else 0) / adjustPageSizeState.intValue
        },
        onDissolve = { groupId ->
            viewModel.dissolveGroup(groupId)
            dissolvingGroup = null
        },
        onDismiss = {
            menuGroup = null; renamingGroup = null; dissolvingGroup = null
        },
        onSwitchToRename = { group ->
            menuGroup = null; renamingGroup = group
        },
        onSwitchToDissolve = { group ->
            menuGroup = null; dissolvingGroup = group
        },
    )

    // 分组排序面板：组集合非空才挂载（外部解散至空时自然收起）；退出时
    // 顺序有变才经 VM 整表提交（面板内翻页/换位零落库）


    // 长按书上下文菜单（spec D1，P1）：详情走既有导航管线，加入分组打开归组面板
    BookContextMenu(
        book = menuBook,
        onOpenDetail = { book ->
            menuBook = null
            onBookLongClick(book)   // 既有 BookDetail 导航管线
        },
        onOpenAssign = { book ->
            menuBook = null
            viewModel.openAssign(book)
        },
        onDismiss = { menuBook = null },
    )
    // 创建分组弹框在场时隐藏归组面板（VM 目标书状态保留，创建关闭即复现）
    if (uiState.assignBook != null && !creatingGroup) {
        BookAssignPanel(
            book = uiState.assignBook,
            groups = uiState.userGroups,
            membership = uiState.assignMembership,
            onToggle = viewModel::toggleAssignMembership,
            onCreateGroupRequested = { creatingGroup = true },
            onDismiss = viewModel::closeAssign,
        )
    }

    // 创建分组弹框（与重命名同款交互；确认 = 建组并勾选当前书）
    if (creatingGroup && uiState.assignBook != null) {
        io.legado.app.eink.feature.bookshelf.GroupNameEditDialog(
            initialName = "",
            title = "创建分组",
            onConfirm = {
                viewModel.createGroupAndAssign(it)
                creatingGroup = false
            },
            onDismiss = { creatingGroup = false },
        )
    }
}

/**
 * 无状态首页外壳 — 顶栏（标题 + 搜索等动作）+ 内容区 + 底部操作栏。
 *
 * 内容通过 [bookshelf] / [mine] 槽位注入，外壳只负责布局。
 *
 * [pageArrows] 为翻页箭头槽：由承载层在其中读取分页状态并组合
 * [EInkPageArrows]，使翻页可用状态的读取收敛到箭头叶作用域。
 */
@Composable
internal fun HomeScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    headerTitle: String,
    titlePrefix: String? = null,
    showRefresh: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onShowStylePanel: () -> Unit,
    onSearchClick: () -> Unit,
    filterAction: (@Composable (Color) -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    titleClickLabel: String? = null,
    contentOverlay: @Composable () -> Unit = {},
    pageArrows: @Composable () -> Unit,
    bookshelf: @Composable () -> Unit,
    mine: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EInkTheme.colorScheme.background)
    ) {
        // 顶栏：左侧大标题（headlineMedium 28sp，比默认 titleLarge 22sp
        // 再大一档）；顶层书架的筛选按钮 = 标题内容整块（书架 + 图标 +
        // 筛选名，titleTrailing 槽随可点击标题渲染、整块按压反色）；组
        // 视图标题带「书架 /」面包屑前缀（titlePrefix，经 leading 槽整块
        // 按压反色）；右侧动作区（动作按钮新规格：撑满顶栏高、贴右屏、
        // 自带底部分隔线）；搜索图标常驻最右，两 Tab 同一角位
        EInkTopBar(
            title = headerTitle,
            onTitleClick = onTitleClick,
            titleClickLabel = titleClickLabel,
            titlePrefix = titlePrefix,
            titleStyle = EInkTheme.typography.headlineMedium,
            titleTrailing = filterAction,
            actionsFillMax = true,
            actions = {
                if (showRefresh) {
                    StyleConfigAction(onShowStylePanel)
                    RefreshAction(
                        isRefreshing = isRefreshing,
                        onClick = onRefresh
                    )
                }
                // 搜索入口常驻最右（两 Tab 同一角位；原顶部搜索条收敛为图标）
                SearchAction(onSearchClick)
            }
        )
        Box(modifier = Modifier.weight(1f)) {
            // 首次访问「我的」才组合其设置列表，此后切 Tab 保留分页与排版。
            HomePane(visible = selectedTab == HomeTabs.BOOKSHELF) { bookshelf() }
            var mineShown by remember { mutableStateOf(false) }
            if (selectedTab == HomeTabs.MINE || mineShown) {
                if (!mineShown) SideEffect { mineShown = true }
                HomePane(visible = selectedTab == HomeTabs.MINE) { mine() }
            }
            // 内容浮层（书架分组选择面板等）：锚定内容区顶部，位于顶栏
            // 之下、底部操作栏之上，面板外点击收起
            // 不变量：浮层根节点须自带 zIndex > HomePane 可见态的 1f，才能绘制/命中最前
            contentOverlay()
        }
        EInkOperationBar(
            tabs = HomeTabLabels.mapIndexed { index, label ->
                val (iconRes, selectedIconRes) = HomeTabIcons[index]
                EInkOperationTab(
                    icon = painterResource(iconRes),
                    selectedIcon = painterResource(selectedIconRes),
                    contentDescription = label
                )
            },
            selectedTabIndex = selectedTab,
            onTabSelect = onSelectTab,
            pageArrows = pageArrows
        )
    }
}

/**
 * 驻留冻结：[covered] 为真期间返回进入覆盖前的旧值（不随 [latest] 更新），
 * 揭开时一次性跳到最新值。书架驻留层用——隐藏期间的后台数据变化（缓存泵
 * 角标、最后阅读重排）不驱动隐藏重组，回到顶层才消费最新状态、只重组
 * 变化项。
 */
@Composable
private fun <T> rememberStaleWhenCovered(latest: State<T>, covered: Boolean): T {
    // 隐藏期间不读 State.value，后台变化不会让整个 HomeRoute 失效。
    val frozen = remember(covered) { latest.value }
    return if (covered) frozen else latest.value
}

/**
 * 常驻组合的内容 Pane：可见时 zIndex 置顶承接触摸与绘制；隐藏时「测量但
 * 不放置」——未放置的子树不绘制、不参与命中测试（Compose 命中遍历只走
 * isPlaced 的子节点）、不进入语义树，触摸不会穿透到底层 Pane（否则点击
 * 隐藏页空白会命中下层书架条目）；组合本身不销毁（页面状态与 ViewModel
 * 保留），切回仅触发一次重布局。
 */
@Composable
private fun HomePane(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (visible) 1f else 0f)
            .then(
                if (visible) {
                    Modifier
                } else {
                    Modifier.layout { measurable, constraints ->
                        // 测量保组合活跃（Lazy 列表预热），但不放置：零绘制/零命中/零语义
                        measurable.measure(constraints)
                        layout(0, 0) {}
                    }
                }
            )
    ) {
        content()
    }
}

/**
 * 头部刷新按钮：空闲时显示刷新图标；刷新中置灰并禁用，避免重复点击。
 *
 * 与 View 版对齐：下拉刷新和菜单“更新目录”都不支持停止，只做排队去重，
 * 因此 E-Ink 这里同样不提供停止图标，而是刷新期间禁用按钮。
 */
@Composable
private fun RefreshAction(isRefreshing: Boolean, onClick: () -> Unit) {
    // 刷新中禁用置灰（组件 disabledContent 中灰），避免重复点击
    EInkOperationBarIcon(
        icon = painterResource(R.drawable.eink_ic_refresh_black_24dp),
        contentDescription = if (isRefreshing) "刷新中" else "刷新",
        label = "刷新",
        enabled = !isRefreshing,
        onClick = onClick,
    )
}

/**
 * 书架个性化配置入口：点击打开样式面板（[BookshelfStylePanel]）。面板提交
 * 经 VM 乐观层实时预览。
 */
@Composable
private fun StyleConfigAction(onClick: () -> Unit) {
    EInkOperationBarIcon(
        icon = painterResource(R.drawable.eink_ic_style_edit),
        contentDescription = "书架个性化配置",
        label = "定制",
        onClick = onClick,
    )
}

/**
 * 顶栏搜索入口：点击进入搜索页。常驻两 Tab 动作区最右（同一角位），
 * 替代原 64dp 顶部搜索提示条，不再占内容区纵向空间。
 */
@Composable
private fun SearchAction(onClick: () -> Unit) {
    EInkOperationBarIcon(
        icon = painterResource(R.drawable.eink_ic_search),
        contentDescription = "搜索",
        label = "搜索",
        onClick = onClick,
    )
}
