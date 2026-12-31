package io.legado.app.eink.feature.bookshelf

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.app.hubPagingKeyEvent
import io.legado.app.eink.contract.BookshelfStyle
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.designsystem.content.EInkHorizontalDivider
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkCloseButton
import io.legado.app.eink.designsystem.control.EInkModalPresenceEffect
import io.legado.app.eink.designsystem.control.EInkSliderRow
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.pager.EInkPageSwipe
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 书架底部操作条高度避让（操作条 56dp + 1dp 防重叠，对齐阅读页面板挂载）。 */
private val BookshelfBottomBarInset = 57.dp

/**
 * 书架样式面板内容高度上限比（内容区高的 60%）：面板自身避让底栏
 * 57dp，比底部调整面板（[ADJUST_PANEL_HEIGHT_RATIO] = 0.75）收一档。
 * 超出上限的行数由分页承接（每页行数实测反推），面板不撑高不挤压。
 */
internal const val STYLE_PANEL_HEIGHT_RATIO = 0.6f

/**
 * 书架样式面板行数（分页页数口径，与 [BookshelfStylePanel] 行构成一一
 * 对应——行构成变化时两处必须同步改）。
 */
internal fun stylePanelRowCount(showGroupsToggle: Boolean, isGridLayout: Boolean): Int =
    (if (showGroupsToggle) 1 else 0) + 4 + if (isGridLayout) 2 else 1

/**
 * 书架个性化配置面板（决策补充 7）：底部锚定卡片、悬于底部操作条上方、
 * 关 scrim 实时预览——容器形态与阅读页排版/边距面板一致（ReaderPanelContainer
 * 同款结构）。每档改动即提交（[onStyleChange] 传改后完整快照，VM 乐观层
 * 承接）。
 *
 * 行构成与布局联动：布局（书架布局/网格列表双按钮，选中高亮）与未读角标 /
 * 阅读进度 / 新章高亮恒显；网格布局追加每行列数（当前形态的字面档位，
 * 域 3..8——加减步进直接作用于当前方向设定键；提交时由调用方按格宽锚定
 * 同步另一方向档位一并落库，见 syncedColumnsFor）与
 * 书名行数（1..5 步进 1），列表布局追加最新章节。全部布尔/二选一行统一为
 * 双按钮并排、选中高亮，同值点击不提交。
 *
 * 分页（2026-12-31 真机反馈，同底部调整面板手法）：横屏下固定行集放不进
 * 高度上限（内容被挤压）——每页行数实测反推（标题栏与首行 onSizeChanged，
 * （上限 − 标题栏）÷ 行高；实测落定前面板移出视口防闪跳），翻页由底部
 * 操作栏 ▲▼ 与面板内上下滑动（[onPageUp]/[onPageDown]）驱动，[pageIndex]
 * 由承载层持有。
 */
@Composable
fun BookshelfStylePanel(
    style: BookshelfStyle,
    /** 当前形态的列数档位（滑条展示值：竖屏/横屏各取各的设定键）。 */
    gridColumns: Int,
    /** 选定列数提交（调用方同步另一方向档位后落库）。 */
    onColumnsChange: (Int) -> Unit,
    onStyleChange: (BookshelfStyle) -> Unit,
    onGroupsEnabledChange: (Boolean) -> Unit,
    showGroupsToggle: Boolean,
    /** 每页行数（承载层持有，实测反推回报；初值用保守回退档）。 */
    pageSize: Int,
    /** 当前页索引（承载层持有，底部 ▲▼ 与面板内滑动驱动）。 */
    pageIndex: Int,
    /** 实测每页行数回报（承载层写回状态，箭头页数同口径）。 */
    onPageSizeMeasured: (Int) -> Unit,
    onPageUp: () -> Unit,
    onPageDown: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 样式改动即提交，返回键只需收面板；不拦截会透传系统退出应用
    BackHandler(onBack = onDismiss)
    // 模态在场登记：面板打开期间书架的翻页键注册被模态放行压制
    EInkModalPresenceEffect()

    // 实体翻页键：面板自身是模态，只有其上另有模态（计数 > 1）时才放行
    // 系统；翻页键驱动面板翻页，与底部 ▲▼、面板内滑动同口径（排版设置
    // 弹框同款注册）
    val panelPageKey by rememberUpdatedState { forward: Boolean ->
        if (forward) onPageDown() else onPageUp()
    }
    DisposableEffect(EInkEngineRegistry.keyEventHub) {
        val unregister = EInkEngineRegistry.keyEventHub.register { event ->
            hubPagingKeyEvent(
                event = event,
                onPageUp = { panelPageKey(false) },
                onPageDown = { panelPageKey(true) },
                modalPresent = EInkEngineRegistry.modalPresence.count > 1,
            )
        }
        onDispose { unregister() }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // 底部避让操作条：面板与其背后的点击收起层都不遮盖操作条，
            // 保持其可见可点（对齐阅读页面板挂载方式）
            .padding(bottom = BookshelfBottomBarInset)
    ) {
        // 面板内容高度封顶（超出由分页承接），与每页行数推导同口径
        val maxContentHeight = maxHeight * STYLE_PANEL_HEIGHT_RATIO

        // 行构成（行数口径见 [stylePanelRowCount]，两处必须同步改）
        val rows: List<@Composable () -> Unit> = buildList {
            // 首项：支持分组展示（仅在筛选视图显示——分组展示态（无筛选/
            // 组视图）不显示本项，避免就地撕裂当前视图的交互）
            if (showGroupsToggle) {
                add {
                    ChoiceRow("支持分组展示", style.groupsEnabled, onText = "开启", offText = "关闭") { target ->
                        onGroupsEnabledChange(target)
                    }
                }
            }
            add {
                ChoiceRow("书架布局", style.isGridLayout, onText = "网格", offText = "列表") { target ->
                    onStyleChange(style.copy(isGridLayout = target))
                }
            }
            // 未读角标 / 新章高亮 / 阅读进度三种布局都生效，恒显；
            // 阅读进度置顶，未读角标与新章高亮功能相关相邻
            add {
                ChoiceRow("阅读进度", style.showReadProgress, onText = "显示", offText = "隐藏") { value ->
                    onStyleChange(style.copy(showReadProgress = value))
                }
            }
            add {
                ChoiceRow("未读角标", style.showUnreadBadge, onText = "显示", offText = "隐藏") { value ->
                    onStyleChange(style.copy(showUnreadBadge = value))
                }
            }
            add {
                ChoiceRow("新章高亮", style.highlightNewChapter, onText = "显示", offText = "隐藏") { value ->
                    onStyleChange(style.copy(highlightNewChapter = value))
                }
            }
            if (style.isGridLayout) {
                // 网格专属：每行列数 / 书名行数（四字标签，标签槽放宽不折行）
                add {
                    EInkSliderRow(
                        label = "每行列数",
                        value = gridColumns,
                        valueRange = BookshelfStyle.GRID_COLUMNS_RANGE,
                        thumbLabel = { "${it}列" },
                        onSetValue = onColumnsChange,
                        labelWidth = 80.dp,
                    )
                }
                add {
                    EInkSliderRow(
                        label = "书名行数",
                        value = style.titleMaxLines,
                        valueRange = 1..5,
                        thumbLabel = { "${it}行" },
                        onSetValue = { onStyleChange(style.copy(titleMaxLines = it)) },
                        labelWidth = 80.dp,
                    )
                }
            } else {
                // 列表专属：最新章节行
                add {
                    ChoiceRow("最新章节", style.showLatestChapter, onText = "显示", offText = "隐藏") { value ->
                        onStyleChange(style.copy(showLatestChapter = value))
                    }
                }
            }
        }
        val pageCount = (rows.size + pageSize - 1) / pageSize
        val safeIndex = pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        val page = rows.drop(safeIndex * pageSize).take(pageSize)

        // 透明点击层：点面板外空白处一次性收起
        Box(
            modifier = Modifier
                .fillMaxSize()
                .einkClickable(
                    role = Role.Button,
                    onClickLabel = "收起面板",
                    onClick = onDismiss
                ),
        )

        // 实测反推每页行数：上限 − 标题栏（首行同测，行集定高 48dp 同构）。
        // 实测落定前面板移出视口（offset 屏外——仍布局可测、不绘制不上墨），
        // 落定后归位一次性可见：避免回退行数先排一帧、实测行数再重排的闪跳
        val density = LocalDensity.current
        var headerDpVal by remember { mutableStateOf<Dp?>(null) }
        var rowDpVal by remember { mutableStateOf<Dp?>(null) }
        var settled by remember { mutableStateOf(false) }
        val measuredPageSize = if (headerDpVal != null && rowDpVal != null) {
            adjustPageSizeMeasured(maxContentHeight, headerDpVal!!, rowDpVal!!)
        } else {
            null
        }
        SideEffect {
            measuredPageSize?.let {
                if (it != pageSize) onPageSizeMeasured(it)
                settled = true
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                // 实测落定前移出视口（布局可测、屏外不绘制）
                .offset(y = if (settled) 0.dp else 10000.dp)
                .background(EInkTheme.colorScheme.surface)
                // 消费面板内空白处点击，避免透传到关闭层
                .einkClickable(onClick = {})
                // 面板内上下滑动整页翻动：与底部调整面板/分页列表同一套
                // 整页手势语义（行程过阈值才接管，行内按钮点击不受影响）
                .EInkPageSwipe(onPageUp = onPageUp, onPageDown = onPageDown),
        ) {
            EInkHorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        with(density) { headerDpVal = size.height.toDp() }
                    }
                    .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EInkText(
                    text = "书架样式",
                    style = EInkTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                EInkCloseButton(onClose = onDismiss)
            }
            EInkHorizontalDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxContentHeight)
                    .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
            ) {
                page.forEachIndexed { index, row ->
                    Box(
                        modifier = Modifier.then(
                            // 首行实测行高（行集定高同构，任一页首行即可代表）
                            if (index == 0) Modifier.onSizeChanged { size ->
                                with(density) { rowDpVal = size.height.toDp() }
                            } else {
                                Modifier
                            }
                        )
                    ) {
                        row()
                    }
                }
            }
        }
    }
}

/**
 * 二选一配置行（2026-10-17 统一）：标签 + [EInkSegmentedButton]
 * 多状态组合按钮（轨道相连两端圆角、选中圆角矩形实心高亮）。
 * 点击已选中段同样回调 [onSelect]，同值是否生效由调用方的状态比较决定。
 */
@Composable
private fun ChoiceRow(
    label: String,
    checked: Boolean,
    onText: String,
    offText: String,
    onSelect: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(EInkSpacing.s),
    ) {
        EInkText(
            text = label,
            style = EInkTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        io.legado.app.eink.designsystem.control.EInkSegmentedButton(
            options = listOf(onText, offText),
            selectedIndex = if (checked) 0 else 1,
            onSelect = { index -> onSelect(index == 0) },
            modifier = Modifier.width(128.dp),
        )
    }
}
