package io.legado.app.eink.feature.reader

import android.app.Activity
import android.content.ClipData
import android.graphics.Paint
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.appcompat.content.res.AppCompatResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.legado.app.eink.app.hubPagingKeyEvent
import io.legado.app.eink.app.hubWheelPagingEvent
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.R
import io.legado.app.eink.contract.MarkingNoteUpdate
import io.legado.app.eink.contract.PageBookmarkToggle
import io.legado.app.eink.contract.ReaderEngine
import io.legado.app.eink.contract.ReaderFontArea
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkDialog
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkTheme
import io.legado.app.eink.feature.reader.selection.FlipTrigger
import io.legado.app.eink.feature.reader.selection.ReaderMarkingAction
import io.legado.app.eink.feature.reader.selection.ReaderSelectionActionBar
import io.legado.app.eink.feature.reader.selection.ReaderSelectionOverlay
import io.legado.app.eink.feature.reader.selection.ReaderSelectionSegment
import io.legado.app.eink.feature.reader.selection.ReaderSelectionSession
import io.legado.app.eink.feature.reader.selection.ReaderTextHit
import io.legado.app.eink.feature.reader.selection.ReaderSelectionUi
import io.legado.app.eink.feature.reader.selection.ReaderTapDispatch
import io.legado.app.eink.feature.reader.selection.ReaderThoughtDialog
import io.legado.app.eink.feature.reader.selection.buildSelection
import io.legado.app.eink.feature.reader.selection.captureSegment
import io.legado.app.eink.feature.reader.selection.chapterPositionOf
import io.legado.app.eink.feature.reader.selection.charEndX
import io.legado.app.eink.feature.reader.selection.charStartX
import io.legado.app.eink.feature.reader.selection.draggingEndpointIsStart
import io.legado.app.eink.feature.reader.selection.findDecorationAt
import io.legado.app.eink.feature.reader.selection.findLinkAt
import io.legado.app.eink.feature.reader.selection.flipCaptureRange
import io.legado.app.eink.feature.reader.selection.flipDirectionForDrag
import io.legado.app.eink.feature.reader.selection.flipEdgeHit
import io.legado.app.eink.feature.reader.selection.handleAnchors
import io.legado.app.eink.feature.reader.selection.hitTest
import io.legado.app.eink.feature.reader.selection.imageActionSlotAt
import io.legado.app.eink.feature.reader.selection.imageLinkSlotAt
import io.legado.app.eink.feature.reader.selection.joinSegments
import io.legado.app.eink.feature.reader.selection.markingIdForSelection
import io.legado.app.eink.feature.reader.selection.mergeSegment
import io.legado.app.eink.feature.reader.selection.moveEndpoint
import io.legado.app.eink.feature.reader.selection.offPageHandleIsStart
import io.legado.app.eink.feature.reader.selection.pendingPreviewAfterPageVersion
import io.legado.app.eink.feature.reader.selection.readerTapDispatch
import io.legado.app.eink.feature.reader.selection.selectionFromChapterRange
import io.legado.app.eink.feature.reader.selection.selectionActions
import io.legado.app.eink.feature.reader.selection.selectionOfDecoration
import io.legado.app.eink.feature.reader.selection.selectionRuns
import io.legado.app.eink.feature.reader.selection.snapToWordRange
import io.legado.app.eink.feature.reader.screensaver.ReaderScreensaverColors
import io.legado.app.eink.feature.reader.screensaver.ReaderScreensaverPublisher
import io.legado.app.eink.feature.reader.screensaver.toScreensaverRequest
import kotlinx.coroutines.launch

/**
 * 点按标记浮条状态（v2 Task 6）：命中 markingId + run 派生选区——浮条
 * 锚定（selectionRuns 行内区间 → x 复用）与 COPY/DELETE 动作、定位键共用
 * [selection]；[commitSelection] 为想法弹层预览专用（完整原文覆写行内截
 * 段；契约 v2 起更新按 id 提交，不再作为落库选区）。
 */
@Stable
private data class ReaderMarkingBar(
    val markingId: String,
    val selection: ReaderSelectionUi,
    val commitSelection: ReaderSelectionUi,
)

/**
 * 想法弹框草稿（v2.2 统一，契约 v2 加 id 分派）：两个入口（选区操作条 /
 * 点按标记操作条）共用**同一个弹框**。[markingId] null = 新建（确认走
 * createMarking）；非空 = 更新已有标记的想法（确认走 updateMarkingNote，
 * 锚点不变）。[note] 预填——已有想法带出宿主记录的笔记内容，划线/新选区
 * 为空串；[selection] 是弹层预览选区（点按入口用完整原文覆写行内截段；
 * 仅新建路径作为提交选区）。
 *
 * 保存时按内容判类型：note 非空 = 想法（虚线），清空 = 划线（实线）。
 */
@Stable
private data class ReaderThoughtDraft(
    val markingId: String?,
    val note: String,
    val selection: ReaderSelectionUi,
)

/**
 * 阅读 Route — ViewModel 感知层。
 *
 * 全屏说明：窗口在 Activity 层始终 Edge-to-Edge（进出阅读无布局跳动）；
 * 状态栏默认显示，「其它设置 → 隐藏状态栏」开启时收起（转发完整模式
 * 同键设置），页眉接管 时间/电量；菜单展开期恢复状态栏显示（对齐
 * 完整模式 toolBarHide 语义），顶栏/面板避让到其下方。
 *
 * 职责：
 * - 按设置保持屏幕常亮；
 * - 返回键：面板 → 控件 → 退出阅读 的逐级回退；面板/弹框外空白区
 *   点击则一次性收起到干净阅读界面；退出时未加书架的书经「加入书架」
 *   弹框提示（确认 = 加入并退出，取消 = 直接退出）；
 * - 一次性消息 → Toast；
 * - 页内长按选区状态在此持有：翻页/重排（pageVersion 推进）自动清空。
 *   v2.1 点击式（设计 §3.5/§4）：长按选词 → 灰底选中带 + pin 把手；松手
 *   **不落库**，弹选区操作条（复制/想法/画线，选区落在已有标记上时第三键
 *   换删除）；画线/想法由用户明确选择后才落库，落库期间选中带只读续显到
 *   装饰到位（避免「线先消失、再出现」）。v2.2 点按已有标记（设计 §4
 *   「点已有标记」）：hitTest 命中装饰 run → findMarking → **划线与想法
 *   一律先弹同一操作条**，想法键再开编辑更新弹框（预填 note + 复制/删除）
 *   ——两个入口（选区落在标记上 / 点按标记）的弹框形态与内容完全一致；
 *   标记失效静默回落分区行为；
 * - 面板开关为 UI 局部状态（remember）；排版走全屏弹框，开关同样
 *   是 UI 局部状态，数据来自 [ReaderUiState]。
 */
@Composable
fun ReaderRoute(
    bookUrl: String,
    onBack: () -> Unit,
    onOpenToc: (String) -> Unit,
    onChangeSource: (String) -> Unit,
    onOpenDetail: (name: String, author: String, bookUrl: String) -> Unit,
    onOpenFontSettings: (ReaderFontArea) -> Unit,
    onOpenHighlightRules: () -> Unit,
    viewModel: ReaderViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    val screensaverPublisher = remember(context.applicationContext) {
        ReaderScreensaverPublisher(context.applicationContext)
    }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    val colorScheme = EInkTheme.colorScheme
    val tipTypefaces = EInkEngineRegistry.readerEngine.headerFooterTypefaces()
    // 系统栏/刘海「忽略可见性」采样（与宿主完整模式 ReadBookRouteScreen
    // 同口径）：显隐动画期间恒定。画布保持全屏（系统栏 overlay 其上），
    // 避让值经宿主策略解析（配置同源：hideNavigationBar/
    // paddingDisplayCutouts/多窗），并入分页 contentPadding——两套阅读
    // 界面排版输入一致，切换不再跳。
    val rootWindowInsets = ViewCompat.getRootWindowInsets(view)
    val systemBarsIgnoringVisibility = rootWindowInsets
        ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
    val displayCutoutInsets = rootWindowInsets?.getInsets(WindowInsetsCompat.Type.displayCutout())
    val systemBarInsetsSample = ReaderEngine.ReaderSystemBarInsets(
        statusBarTopPx = systemBarsIgnoringVisibility?.top ?: 0,
        navigationBarBottomPx = systemBarsIgnoringVisibility?.bottom ?: 0,
        cutoutLeftPx = displayCutoutInsets?.left ?: 0,
        cutoutTopPx = displayCutoutInsets?.top ?: 0,
        cutoutRightPx = displayCutoutInsets?.right ?: 0,
        cutoutBottomPx = displayCutoutInsets?.bottom ?: 0,
    )
    val contentPadding = remember(systemBarInsetsSample, uiState.hideStatusBar) {
        EInkEngineRegistry.readerEngine.resolveContentPadding(
            insets = systemBarInsetsSample,
            hideStatusBar = uiState.hideStatusBar,
        )
    }
    val contentPaddingValues = with(LocalDensity.current) {
        PaddingValues(
            start = contentPadding.left.toDp(),
            top = contentPadding.top.toDp(),
            end = contentPadding.right.toDp(),
            bottom = contentPadding.bottom.toDp(),
        )
    }
    val headerExtentPx = EInkEngineRegistry.readerEngine.headerDecorationExtentPx
    // 自动页眉可能随状态栏消失。即使启动时就显示状态栏，也用相同的字体度量折角。
    val bookmarkHeaderExtentPx = remember(
        uiState.style, density, headerExtentPx, tipTypefaces.header, tipTypefaces.headerSizePx,
    ) {
        ReaderTipRowGeometry.bookmarkHeaderExtentPx(uiState.style, density, headerExtentPx) {
            val metrics = tipRowPaint(
                typeface = tipTypefaces.header,
                configuredSizeSp = uiState.style.headerSize ?: 14,
                configuredSizePx = tipTypefaces.headerSizePx,
                availablePx = 0f, // 测量自然行高，不按当前页眉占位收缩
                density = density,
                colorArgb = colorScheme.onSurfaceVariant.toArgb(),
            ).fontMetrics
            ReaderTipRowGeometry.lineHeight(metrics.ascent, metrics.descent)
        }
    }
    val bookmarkFold = ReaderBookmarkFoldLayout(
        topInsetPx = contentPadding.top.toFloat(),
        topGapPx = bookmarkHeaderExtentPx + uiState.style.paddingTop * density,
        rightGapPx = contentPadding.right + uiState.style.paddingRight * density,
        textSizePx = uiState.page?.contentSpec?.textSizePx ?: 0f,
    )
    val screensaverRequest = uiState.toScreensaverRequest(
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        density = density,
        colors = ReaderScreensaverColors(
            backgroundArgb = colorScheme.background.toArgb(),
            textArgb = colorScheme.onBackground.toArgb(),
            highlightArgb = colorScheme.secondaryContainer.toArgb(),
            tipArgb = colorScheme.onSurfaceVariant.toArgb(),
        ),
        headerTypeface = tipTypefaces.header,
        footerTypeface = tipTypefaces.footer,
        imageAntiAlias = EInkEngineRegistry.globalSettings.useAntiAlias,
        headerExtentPx = headerExtentPx,
        bookmarkFold = bookmarkFold,
        footerExtentPx = EInkEngineRegistry.readerEngine.footerDecorationExtentPx,
        systemBarTopInsetPx = contentPadding.top.toFloat(),
        systemBarBottomInsetPx = contentPadding.bottom.toFloat(),
        contentPaddingLeftPx = contentPadding.left.toFloat(),
        contentPaddingRightPx = contentPadding.right.toFloat(),
        headerSizePx = tipTypefaces.headerSizePx,
        footerSizePx = tipTypefaces.footerSizePx,
    )
    val latestScreensaverRequest by rememberUpdatedState(screensaverRequest)

    DisposableEffect(screensaverPublisher) {
        screensaverPublisher.start()
        onDispose {
            latestScreensaverRequest?.let(screensaverPublisher::updateRequest)
            screensaverPublisher.close(flush = true)
        }
    }
    SideEffect {
        screensaverRequest?.let(screensaverPublisher::updateRequest)
    }
    LaunchedEffect(
        uiState.pageVersion,
        viewportWidthPx,
        viewportHeightPx,
        contentPadding,
        colorScheme,
    ) {
        screensaverRequest?.let { request ->
            screensaverPublisher.updateRequest(request)
            screensaverPublisher.requestPublish()
        }
    }
    // 排版视口上报：全屏画布尺寸 + 内容边距任一变化即重报（画布尺寸
    // 稳定后边距仍会随开关/多窗/刘海独立变化）
    LaunchedEffect(viewportWidthPx, viewportHeightPx, contentPadding) {
        if (viewportWidthPx > 0 && viewportHeightPx > 0) {
            viewModel.updateViewSize(viewportWidthPx, viewportHeightPx, contentPadding)
        }
    }
    // 按键转发枢纽：宿主入口 Activity onKeyDown/onKeyUp 经注册表下发
    val keyEventHub = EInkEngineRegistry.keyEventHub
    val wheelHub = EInkEngineRegistry.wheelHub
    var panel by remember { mutableStateOf<ReaderPanel?>(null) }
    // 更多排版设置弹框（居中分页，承载全部排版参数）：居中透明卡片，
    // 打开期间操作条与顶栏隐藏；返回键逐级回退到操作条在场态。开关用
    // rememberSaveable 保存——去独立字体设置页（EInkScreen.FontSettings）
    // 选完返回后弹框仍在、停在原页
    var showTypographyDialog by rememberSaveable { mutableStateOf(false) }
    // 边距调整弹框（首层排版面板入口）：居中透明卡片，操作条与面板隐藏，
    // 保证正文四周边距实时可见；关闭回到排版面板展开态
    var showMarginDialog by rememberSaveable { mutableStateOf(false) }
    // 点击区域蒙层（九宫格简化版，其它面板入口）：全屏覆盖含操作条，
    // 自持返回键（蒙层内 BackHandler 后组合优先于 Route 链）；退出即
    // 落盘生效，面板状态保留——关闭后回到其它面板展开态
    var tapZoneEditor by remember { mutableStateOf(false) }
    // 退出阅读的「加入书架」提示：未加书架的书经任一出口（系统返回 /
    // 操作条返回）离开时弹出，形态对齐详情页「移出书架」确认框；
    // 确认 = 加入并退出，取消 = 直接退出
    var showAddToShelfPrompt by remember { mutableStateOf(false) }

    // 章节付费确认（顶栏「购买本章」）：确认后由 VM 走端口求值 payAction
    // ——付费页经宿主全屏浏览器弹框打开；购买成功宿主自动清缓存重载本章
    var showPayConfirm by remember { mutableStateOf(false) }
    // 书源信息行的操作下拉（登录/购买本章；书源具备对应能力才可展开）
    var showSourceMenu by remember { mutableStateOf(false) }

    // 页内长按选区（Screen 无状态渲染，选区状态在此持有）：选区坐标绑定
    // 单页快照，pageVersion 推进（翻页/重排/批注落库重绘）即自动清空，
    // 同时承载批注保存重绘后的清区时序
    var selection by remember { mutableStateOf<ReaderSelectionUi?>(null) }
    // 跨页续选会话（v2 Task 8，设计 §3.4/§4）：null = 无会话（单页直选
    // 行为不变）。首次翻页请求时以当前选区极值建会话；松手提交或清区置
    // null。会话期间 selection 语义变为「会话区间 ∩ 当前页」的页内视觉，
    // 累计真值在会话状态里
    var selectionSession by remember { mutableStateOf<ReaderSelectionSession?>(null) }
    // 落库冻结：用户在操作条上选「画线/想法」后发起落库即置 true——把手停用
    // （调界停用），选中带只读续显到正式装饰真的出现在页上（见
    // pendingPreviewAfterPageVersion），避免「线先消失、再出现」的闪断。
    // 页变清态与选区清空（点外）一并复位，下一轮选区从可调界态开始
    var selectionFrozen by remember { mutableStateOf(false) }
    // 落库待确认的提交选区：非空 = 一次画线/想法仍在「等装饰」窗口内——
    // 宿主重排推进 pageVersion 时不清选中带，直到新快照带上该标记
    // （markingRenderedForRange）；装饰呈现/落库失败/区间离页/点按清区即复位
    var committedSelection by remember { mutableStateOf<ReaderSelectionUi?>(null) }
    // v2 想法弹层（v2.2 统一，契约 v2 加 id 分派）：thoughtDraft 非空即弹层
    // 打开——两个入口（选区操作条「想法」/ 点按标记操作条「想法」）共用同一
    // 弹框；markingId 分派新建（createMarking）/更新（updateMarkingNote），
    // 预览取其 selection.selectedText，不经端口解析（设计 §5）
    var thoughtDraft by remember { mutableStateOf<ReaderThoughtDraft?>(null) }
    // v2 点按标记浮条（Task 6，设计 §4「点已有标记」）：非空 = 点按命中已有
    // 划线或想法（类型由 note 派生），浮条锚定命中 run 几何（无选区/把手/
    // 下划线预览），markingId 供删除键即时可用（松手场景无 id 的时序此处不存在）
    var markingBar by remember { mutableStateOf<ReaderMarkingBar?>(null) }
    // 页内注释浮层锚点（0.8.5 改版）：命中链接的画布矩形，浮层贴其周围展示。
    // 位置是视图事实，不进 VM——正文状态在 uiState.inPageNote，锚点在此与
    // 之同生死（页变/选区建立/浮层关闭一并清）
    var inPageNoteAnchor by remember { mutableStateOf<ReaderLinkAnchor?>(null) }
    // pageVersion 推进 = 选区所在内容已被替换：选区、冻结态、想法弹层与
    // 点按浮条/浮窗一并清空，浮层随内容变化关闭，不残留幽灵浮层（在途
    // 提交按各自现读现判护栏落失效/失败分支）。松手落划线后的宿主重排
    // （createMarking → relayout）受下方待确认门控：仅当新快照真的带上了
    // 该标记（正式装饰在位）预览才退场，否则按提交区间重锚续显。
    // 续选会话挂起（v2 Task 8，设计 §4）：会话进行中（session != null）
    // 翻页推进 pageVersion 不清选区，而是把**被拖端点**吸附到新页翻页边
    // （向后翻 = 起始把手吸附新页末正文行末字符、向前翻 = 结束把手吸附新页
    // 首正文行首字符）。注意这是**赋值**不是取极值：手指随后往回收，区间
    // 跟着收——旧实现的 min/max 单向累计正是「一跨页就飞、且收不回来」的
    // 根因。会话结束置 null 后本效应恢复清态语义。uiState.page 与
    // pageVersion 同批更新，效应执行时已持新快照。跳章/自动翻页等非续选
    // 页变在会话中同样走挂起分支，不做额外处理（风险已记录设计 §9）
    LaunchedEffect(uiState.pageVersion) {
        val sessionNow = selectionSession
        if (sessionNow != null) {
            uiState.page?.let { page ->
                // 吸附边按**本次翻页方向**定（与来页的接缝那一侧）：下翻吸新页首行
                // 首字符、上翻吸新页末行末字符。注意与被拖端无关——反向续拖时手指
                // 拖的还是原来那一端，接缝边才是选区该接着长的方向
                val edgeHit = flipEdgeHit(page, handleIsStart = !sessionNow.lastFlipForward)
                val edgePos = edgeHit?.let { hit ->
                    page.lines.getOrNull(hit.lineIndex)
                        ?.let { line -> chapterPositionOf(line, hit.charIndex) }
                }
                val moved = if (edgePos != null) sessionNow.moveDragged(edgePos) else sessionNow
                selectionSession = moved
                selection = if (captureSegment(page, moved.startPos, moved.endPos) != null) {
                    selectionFromChapterRange(page, moved.startPos, moved.endPos) ?: selection
                } else {
                    // 翻页边零宽锚点（会话区间与页正文暂无交集的过渡态）：
                    // 把手吸附新页翻页边，后续 move 自然展开「翻页边 → 手指
                    // 位置」。不走 selectionFromChapterRange 的覆盖全页兜底
                    edgeHit?.let { buildSelection(page, it, it) } ?: selection
                }
            }
            return@LaunchedEffect
        }
        // 待确认落库的划线预览：装饰已在新页呈现才退场；宿主重排链路可能先推
        // 一帧还没并入标记的页（内容缓存/异步重排时序），此时按提交区间重锚
        // 续显预览——预览与正式装饰同形，交接处不产生视觉空档（见策略 KDoc）
        pendingPreviewAfterPageVersion(uiState.page, committedSelection)?.let { kept ->
            selection = kept
            return@LaunchedEffect
        }
        selection = null
        selectionFrozen = false
        committedSelection = null
        thoughtDraft = null
        markingBar = null
        // 页内注释浮层随内容变化关闭：锚点是旧页坐标，正文也不再对应本页
        inPageNoteAnchor = null
        viewModel.dismissInPageNote()
    }
    val scope = rememberCoroutineScope()

    // 剪贴板（点按浮条「复制」/想法浮窗「复制」共用）
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()

    // 选区状态清场（复制/删除/落库收尾/点选区外共用）
    fun clearSelectionState() {
        selection = null
        selectionFrozen = false
        committedSelection = null
        selectionSession = null
    }

    // 复制（选区操作条与点按标记操作条共用）
    fun copyText(text: String) {
        clipboardScope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("text", text)))
            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
        }
    }

    // v2.1 点击式交互（设计 §4）：松手只弹操作条，落库/删除/复制都由用户在
    // 操作条上明确选择后执行——不再「松手即存」。画线/想法落库发起即冻结
    // 把手并登记待确认提交 committedSelection：选中带只读续显，直到新快照
    // 真的带上该装饰（页变效应按 pendingPreviewAfterPageVersion 判在位），
    // 期间不闪断；落库失败 toast「保存失败」并清态（选中带不能留着冒充已
    // 落库）。两类不请求落库：端口未注册（降级宿主整体不启用）、含标题选区
    // （§3.4 静默忽略，操作条只留复制）。
    fun commitLine(target: ReaderSelectionUi) {
        selectionFrozen = true
        committedSelection = target
        scope.launch {
            if (!viewModel.createMarking(target, note = "")) {
                Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()
                clearSelectionState()
            }
        }
    }

    // 选区操作条动作分派：动作集由 selectionActions 决定（新区间 复制/画线/
    // 想法；已有标记 复制/想法/删除），这里按动作执行副作用。点击「想法」在
    // 已有想法时进入编辑（预填 findMarking 的 note，按 id updateMarkingNote
    // （锚点不变）提交），已有划线时转为想法；预览文本取标记完整原文（跨行
    // 标记的行内截段只是浮条锚定口径）。
    val onSelectionAction: (ReaderMarkingAction) -> Unit = { action ->
        val target = selection
        if (target == null) {
            // 现读现判：动作发起时选区已被并发清空（点选区外/页变）则静默丢弃
        } else {
            val markingId = uiState.page?.let { markingIdForSelection(it, target) }
            when (action) {
                ReaderMarkingAction.COPY -> {
                    copyText(target.selectedText)
                    clearSelectionState()
                }

                ReaderMarkingAction.LINE -> {
                    // 已有标记的区间不出现该键（动作集保证），防御性忽略
                    if (markingId == null) commitLine(target)
                }

                ReaderMarkingAction.THOUGHT -> {
                    if (markingId == null) {
                        thoughtDraft = ReaderThoughtDraft(markingId = null, note = "", selection = target)
                    } else {
                        scope.launch {
                            when (val detail = viewModel.findMarking(markingId)) {
                                // 标记失效（换源清理/无会话）：清态，不弹层
                                null -> clearSelectionState()
                                // 已有想法带出笔记内容、已有划线为空——弹框同一份，按 id 更新
                                else -> thoughtDraft = ReaderThoughtDraft(
                                    markingId = markingId,
                                    note = detail.note,
                                    selection = target.copy(selectedText = detail.selectedText),
                                )
                            }
                        }
                    }
                }

                ReaderMarkingAction.DELETE -> scope.launch {
                    when {
                        markingId == null -> clearSelectionState()
                        viewModel.deleteMarking(markingId) -> clearSelectionState()
                        else -> Toast.makeText(context, "删除失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // 松手/抬手统一入口（v2.1）：只合成跨页会话的最终选区并结束会话，**不落库**
    // ——落库由用户在操作条上选「画线/想法」触发。合成 = joinSegments（已捕获
    // 页段 + 末页 capture，按 startPos 排序、gap>0 补换行）+ 会话区间极值。
    // includesTitle 如实传递会话建立时记录值（操作条据此只留复制键）。
    val finalizeSelection: () -> Unit = {
        val sessionNow = selectionSession
        val page = uiState.page
        val current = selection
        when {
            sessionNow != null && page != null && current != null -> {
                val lastSegment = captureSegment(page, sessionNow.startPos, sessionNow.endPos)
                // 末页 capture 经重叠覆盖合并：会话内翻回已累计页再松手时，
                // 该页已有翻页时刻捕获，直接追加会被 joinSegments 重复拼接
                val all = lastSegment?.let { mergeSegment(sessionNow.segments, it) }
                    ?: sessionNow.segments
                val final = if (all.isEmpty()) {
                    current
                } else {
                    current.copy(
                        selectedText = joinSegments(all),
                        bodyStart = sessionNow.startPos,
                        bodyEnd = sessionNow.endPos,
                        includesTitle = sessionNow.includesTitle,
                    )
                }
                selectionSession = null
                // 翻页零宽过渡期的空选区静默丢弃（无文本可复制/可标记）
                selection = final.takeIf { it.selectedText.isNotBlank() }
            }

            else -> selectionSession = null
        }
    }

    // 翻页请求（v2 Task 8，设计 §4 页顶/页底按住翻页）：方向 -1 上一页 /
    // +1 下一页。翻页成功才建立/推进会话——无页可翻维持现状（失败的翻页
    // 不得把当前选区会话化，普通选区原样保留）。成功时先按 flipCaptureRange
    // 捕获离页整段（被拖侧端 = 会话边界、对侧端 = 离开页正文边——被选部分
    // 直到页边，提交范围与 selectedText 严格一致）经 mergeSegment 入会话，
    // 再翻页；翻页推进 pageVersion 后由上方页变效应吸附翻页边（会话挂起使
    // 选区不被清）。会话不存在时以当前选区极值建会话（首个翻页请求即会话
    // 起点），includesTitle 按当时选区如实带入（capture 只收正文，会话期间
    // 标题不可达，见 commitSelection 的标题门禁）
    val onFlipRequest: (Int) -> Unit = { direction ->
        val page = uiState.page
        val visual = selection
        if (page != null && visual != null) {
            val moved = if (direction < 0) viewModel.prevPage() else viewModel.nextPage()
            if (moved) {
                val base = selectionSession
                    ?: ReaderSelectionSession.from(visual, draggingEnd = direction > 0)
                // 只记录翻页方向（决定页变后被拖端吸附哪条边），不改被拖端——
                // 手指拖的始终是同一端，翻页改侧会让固定端漂到远端（见 withFlip）
                val session = base.withFlip(forward = direction > 0)
                val range = flipCaptureRange(page, direction, session.startPos, session.endPos)
                val segment = range?.let { captureSegment(page, it.first, it.second) }
                selectionSession = session.withSegments(
                    segment?.let { mergeSegment(session.segments, it) } ?: session.segments,
                )
            }
        }
    }

    // 点按标记操作条动作（v2 Task 6，设计 §4「点已有标记」）：与选区操作条
    // 同组件同语义（复制/想法/删除）。复制 = 命中 run 文本落剪贴板 + toast +
    // 收操作条；想法 = 想法弹层（确认后按 id updateMarkingNote（锚点不变），
    // 划线转想法，虚线随宿主重排新快照呈现）；删除 = deleteMarking
    // 即时可用（markingId 现成），成功收操作条、失败 toast 保留现场
    val onMarkingAction: (ReaderMarkingAction) -> Unit = { action ->
        // 现读操作条状态：动作发起时已被页变/新点按清空则静默丢弃
        markingBar?.let { bar ->
            when (action) {
                ReaderMarkingAction.COPY -> {
                    copyText(bar.selection.selectedText)
                    markingBar = null
                }

                // 想法：一律开同一弹框，只有预填内容不同（已有想法带出笔记，
                // 划线为空 = 划线转想法）。与选区操作条完全一致
                ReaderMarkingAction.THOUGHT -> scope.launch {
                    // 现读现判：动作发起后操作条已被并发清空则静默丢弃
                    val target = markingBar
                    if (target == null) return@launch
                    val detail = viewModel.findMarking(target.markingId)
                    when {
                        // 标记失效（换源清理）：收条即可，不弹层
                        detail == null -> markingBar = null
                        else -> thoughtDraft = ReaderThoughtDraft(
                            markingId = target.markingId,
                            note = detail.note,
                            selection = target.commitSelection,
                        )
                    }
                }

                ReaderMarkingAction.DELETE -> {
                    scope.launch {
                        // 现读现判：删除发起时浮条已被并发清空则落失效分支
                        val target = markingBar
                        when {
                            target == null -> Unit
                            viewModel.deleteMarking(target.markingId) -> markingBar = null
                            else -> Toast.makeText(
                                context, "删除失败", Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }

                // 已有标记的区间不出现该键（动作集保证），防御性忽略
                ReaderMarkingAction.LINE -> Unit
            }
        }
    }

    // 点按命中标记（v2 Task 6，v2.2 修订）：Screen 完成几何命中（hitTest +
    // 装饰 run + markingId 非空过滤）后上抛，**划线与想法一律先弹操作条**
    // （复制/想法/删除）——想法不再直接弹编辑框：用户点「想法」才出现编辑
    // 更新弹框，与「选区已落在标记上 → 操作条 → 想法」的入口完全一致。
    // 标记失效（换源清理/无会话/端口缺失）→ 静默回落分区行为（[onMiss]）。
    // 发起时刻页版本作护栏：findMarking 在途期间页已翻/重排则 run 行内几何
    // 过期，静默丢弃（浮条锚定旧页坐标会锚错位置）
    val onMarkingTap: (ReaderSelectionUi, String, () -> Unit) -> Unit = { tapped, markingId, onMiss ->
        val versionAtTap = uiState.pageVersion
        scope.launch {
            val detail = viewModel.findMarking(markingId)
            if (uiState.pageVersion != versionAtTap) return@launch
            if (detail == null) {
                // 标记失效：不弹操作条，回落分区行为（可能翻页/唤菜单）
                markingBar = null
                onMiss()
                return@launch
            }
            markingBar = ReaderMarkingBar(
                markingId = markingId,
                selection = tapped,
                // 预览选区以标记完整原文（findMarking detail，可跨行）覆写 run
                // 行内截段：契约 v2 起弹层预览取完整原文，更新按 id
                // updateMarkingNote（锚点不变），不再作为落库选区；
                // COPY/锚定仍用行内截段，start/end/bodyStart/bodyEnd
                // 只是提示位（点按位置在标记内 → 命中原完整区间）
                commitSelection = tapped.copy(selectedText = detail.selectedText),
            )
        }
    }

    // 页面书签 toggle（v2 Task 9，设计 §4）：顶栏书签钮与阅读区竖直下拉
    // 共用；端口在位才可达（降级宿主两者皆不渲染/不响应，见 ReaderScreen）；
    // 下拉入口另受「下拉添加书签」开关门控（默认关），顶栏钮不受限。
    // Unavailable（端口缺失/无页/无会话书）→ toast「操作失败」；Added/Removed
    // 均静默——角标变化随宿主重排的新快照即反馈
    val onPageBookmarkToggle: () -> Unit = {
        scope.launch {
            if (viewModel.togglePageBookmark() == PageBookmarkToggle.Unavailable) {
                Toast.makeText(context, "操作失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 字体文件列表：更多排版设置弹框打开时拉取（只用于显示字体名；选字体
    // 跳转完整的字体设置页，换文件夹也在那一页）
    val fontOptions by viewModel.fontOptions.collectAsStateWithLifecycle()
    LaunchedEffect(showTypographyDialog) {
        if (showTypographyDialog) {
            viewModel.loadFontOptions()
        }
    }

    // 宿主没有高亮规则的数据端口（旧宿主）时不出那一格
    val highlightRulesSupported = EInkEngineRegistry.readerEngine.highlightRules != null

    // 排版设置的用户动作：全部转发 VM 写入口，格组件不持有排版状态
    val typographyActions = remember(viewModel, onOpenHighlightRules) {
        ReaderTypographyActions(
            setBodySize = viewModel::setTextSize,
            setBodyLetterSpacing = viewModel::setLetterSpacing,
            setBodyIndent = viewModel::setIndent,
            setBodyLineSpacing = viewModel::setLineSpacing,
            setBodyParagraphSpacing = viewModel::setParagraphSpacing,
            setBodyFont = viewModel::setBodyFont,
            setBodyWeight = viewModel::setBodyWeight,
            setBodyItalic = viewModel::setBodyItalic,
            setChineseConverterType = viewModel::setChineseConverterType,
            setBodyPaddingTop = viewModel::setPaddingTop,
            setBodyPaddingBottom = viewModel::setPaddingBottom,
            setBodyPaddingLeft = viewModel::setPaddingLeft,
            setBodyPaddingRight = viewModel::setPaddingRight,
            setBodyUnderline = viewModel::setBodyUnderline,
            setBodyUnderlineWidth = viewModel::setBodyUnderlineWidth,
            setBodyUnderlineOffset = viewModel::setBodyUnderlineOffset,
            setBodyUnderlineExtend = viewModel::setBodyUnderlineExtend,
            setBodyUnderlineDashed = viewModel::setBodyUnderlineDashed,
            setBodyUnderlineDashOn = viewModel::setBodyUnderlineDashOn,
            setBodyUnderlineDashOff = viewModel::setBodyUnderlineDashOff,
            setBodyFullJustify = viewModel::setBodyFullJustify,
            setBodyBottomJustify = viewModel::setBodyBottomJustify,
            setTitleSize = viewModel::setTitleSize,
            setTitleSizeFollowBody = viewModel::setTitleSizeFollowBody,
            setTitleFont = viewModel::setTitleFont,
            setTitleWeight = viewModel::setTitleWeight,
            setTitleMode = viewModel::setTitleMode,
            setTitleTopSpacing = viewModel::setTitleTopSpacing,
            setTitleBottomSpacing = viewModel::setTitleBottomSpacing,
            setTitleLineSpacing = viewModel::setTitleLineSpacing,
            setTitleSegmentMode = viewModel::setTitleSegmentMode,
            setTitleSegmentDistance = viewModel::setTitleSegmentDistance,
            setTitleSegmentScale = viewModel::setTitleSegmentScale,
            setTitleSegmentSpacing = viewModel::setTitleSegmentSpacing,
            setTitleSegmentDelimiter = viewModel::setTitleSegmentDelimiter,
            setHeaderMode = viewModel::setHeaderMode,
            setHeaderFont = viewModel::setHeaderFont,
            setHeaderSize = viewModel::setHeaderSize,
            setHeaderDivider = viewModel::setHeaderDivider,
            setHeaderPaddingTop = viewModel::setHeaderPaddingTop,
            setHeaderPaddingBottom = viewModel::setHeaderPaddingBottom,
            setHeaderPaddingLeft = viewModel::setHeaderPaddingLeft,
            setHeaderPaddingRight = viewModel::setHeaderPaddingRight,
            setFooterVisible = viewModel::setFooterVisible,
            setFooterFollowHeader = viewModel::setFooterFollowHeader,
            setFooterFont = viewModel::setFooterFont,
            setFooterSize = viewModel::setFooterSize,
            setFooterDivider = viewModel::setFooterDivider,
            setFooterPaddingTop = viewModel::setFooterPaddingTop,
            setFooterPaddingBottom = viewModel::setFooterPaddingBottom,
            setFooterPaddingLeft = viewModel::setFooterPaddingLeft,
            setFooterPaddingRight = viewModel::setFooterPaddingRight,
            setTipContent = viewModel::setTipContent,
            setTipTemplate = viewModel::setTipTemplate,
            onOpenFontSettings = onOpenFontSettings,
            onOpenHighlightRules = onOpenHighlightRules,
        )
    }

    LaunchedEffect(bookUrl) {
        viewModel.attach(bookUrl)
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { msg ->
            Toast.makeText(context, msg.format(context), Toast.LENGTH_SHORT).show()
        }
    }
    // 从字体设置页回来（弹框的字体格跳转过去）：Route 重新进入组合——操作
    // 条被 attach 的兜底收起，而弹框开关是 rememberSaveable、被恢复。恢复
    // 操作条可见，关闭弹框才回到「操作条在场」的常规态。须排在 attach 之后
    // （组合顺序即执行顺序），且读实时状态而非组合期快照
    LaunchedEffect(showTypographyDialog) {
        if (showTypographyDialog && !viewModel.uiState.value.controlsVisible) {
            viewModel.toggleControls()
        }
    }

    // 保持屏幕常亮：仅自动翻页运行中申请；离开阅读页时清除标记
    // （常亮只作用于阅读页）
    DisposableEffect(uiState.autoPlay) {
        val window = (view.context as? Activity)?.window
        if (uiState.autoPlay) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // 隐藏状态栏（转发完整模式同键设置）：显示状态跟随开关值，唯一例外
    // 是顶部操作条在场时强制显示——墨水屏固件的状态栏未必随
    // insetsController.hide() 真正退场（常驻绘制或保留顶部触控拦截），
    // 操作条顶格排版时图标落进状态栏区域内不可操作；强制显示后操作条经
    // 插图消费链自动下移让位（见顶部操作条顶避让）。顶栏在场条件与
    // [topBarVisible] 同源（缓存面板期顶栏保持可见，状态栏随之保持显示，
    // 与无面板的菜单态一致；排版弹框期顶栏随弹框隐藏）；进度与翻页/其它
    // 面板与排版弹框不受例外影响，保持跟随开关——排版弹框的页眉调参
    // 实时预览语义不变。对齐完整模式沉浸条件「开关开启 && 操作条收起」
    // （ReadBookController 的 toolBarHide && 开关，菜单展开期恢复显示）；
    // 正文侧避让只跟随开关本身（contentPadding 按忽略可见性采样解析，
    // 菜单开合不重排——与完整模式占位 View 语义一致）。导航栏同款管理
    // （完整模式 upSystemUiVisibility 同源语义）：开关开启且操作条收起时
    // 一并收起，避让同步归零。旧平台（API < 30）legacy 布局标记
    // LAYOUT_STABLE 下系统栏插图冻结在「栏可见」尺寸、不随 hide() 归零，
    // 不能依赖可见性感知插图收缩。离开阅读页（含去目录/换源）时恢复显示，
    // 其余界面不受影响。
    val topBarShown = uiState.controlsVisible && !showTypographyDialog && !showMarginDialog &&
        (panel?.keepsTopBar ?: true)
    val statusBarHidden = uiState.hideStatusBar && !topBarShown
    val navigationBarHidden = EInkEngineRegistry.globalSettings.hideNavigationBar && !topBarShown
    DisposableEffect(statusBarHidden, navigationBarHidden) {
        val controller = (view.context as? Activity)?.window
            ?.let { WindowCompat.getInsetsController(it, view) }
        if (statusBarHidden || navigationBarHidden) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (statusBarHidden) {
            controller?.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.statusBars())
        }
        if (navigationBarHidden) {
            controller?.hide(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.navigationBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.statusBars())
            controller?.show(WindowInsetsCompat.Type.navigationBars())
        }
    }

    // 翻页按键（标准翻页键/音量键/自定义键）与滚轮（对齐 View 版 ReadBookController
    // 判定优先级与滚轮方向）：语义与分页列表共用 hubPagingKeyEvent /
    // hubWheelPagingEvent（首按翻页、长按重复不翻、抬起吞掉；滚轮 200ms
    // 冷却）；页内模态弹框（边距调整/想法等）在场时放行系统。开关关闭
    // 或离开阅读页时处理器注销/放行。
    DisposableEffect(keyEventHub, wheelHub) {
        val unregisterKeys = keyEventHub.register { event ->
            hubPagingKeyEvent(
                event,
                onPageUp = viewModel::prevPage,
                onPageDown = viewModel::nextPage,
            )
        }
        val unregisterWheel = wheelHub.register { axis ->
            hubWheelPagingEvent(
                axis,
                onPageUp = viewModel::prevPage,
                onPageDown = viewModel::nextPage,
            )
        }
        onDispose {
            unregisterKeys()
            unregisterWheel()
        }
    }

    // 自动翻页随界面可见性暂停/恢复：退后台（ON_STOP）暂停倒计时，
    // 避免后台继续翻页；回前台（ON_START）重新起算。应用内离开阅读
    // 目的地（目录/换源等）时组合整体卸载（EInkApp when 直换），由
    // onDispose 暂停、返回时经 effect 体恢复
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    viewModel.onReaderHidden()
                    screensaverPublisher.requestPublish(immediate = true)
                }
                Lifecycle.Event.ON_START -> viewModel.onReaderShown()
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.onActivityPaused()
                    screensaverPublisher.requestPublish(immediate = true)
                }
                Lifecycle.Event.ON_RESUME -> viewModel.onActivityResumed()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onReaderShown()
        // 组合晚于 ON_RESUME（首帧在 RESUMED 态组合）时补发恢复位
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.onActivityResumed()
        }
        onDispose {
            // 宿主同形（MainNavGraph onDispose→pauseReader）：阅读组合卸载
            // （退出阅读/去目录/换源）补一次暂停同步上传——宿主 NavDisplay
            // 在应用内导航时同样卸载阅读路由并补发 pause；真实 ON_PAUSE 已
            // 处理过则 VM 侧幂等跳过
            viewModel.onReaderDisposed()
            viewModel.onReaderHidden()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 退出阅读统一出口：书籍已装载（bookUrl 有值；装载中/加载失败不提示，
    // 避免空书名弹框）且未加书架时先弹「加入书架」提示，其余直接退出。
    // 去目录/换源/详情不算退出——会话延续，回来继续读
    val exitReader = {
        if (uiState.bookUrl.isNotEmpty() && !uiState.inBookshelf) {
            showAddToShelfPrompt = true
        } else {
            onBack()
        }
    }

    // 返回键逐级回退：排版弹框 → 收起操作条 → 页内注释浮层 → 退出阅读
    BackHandler {
        when {
            showTypographyDialog -> showTypographyDialog = false
            showMarginDialog -> showMarginDialog = false
            panel != null -> panel = null
            uiState.controlsVisible -> viewModel.hideControls()
            inPageNoteAnchor != null -> {
                inPageNoteAnchor = null
                viewModel.dismissInPageNote()
            }
            else -> exitReader()
        }
    }

    // 状态栏活值（浮层避让用）：跟随真实显隐——开关关闭期为真实栏高；
    // 开关开启且顶部操作条不在场时状态栏隐藏恒 0；操作条在场强制显示时
    // 即真实栏高（消费方字体浮层/想法弹框均只在操作条不在场的界面态打开）
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // 操作条返回图标：关闭设置面板 → 退出阅读。
    // 排版弹框期间操作条整体隐藏（保证调参实时可见），其首级返回
    // 由系统返回键/点击弹框外区域承担，关闭后回到操作条在场态
    val onBarBack = {
        if (panel != null) panel = null else exitReader()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ReaderScreen(
            state = uiState,
            // 顶栏仅缓存面板期保持可见（经顶栏进入、无顶部反馈需求）；
            // 其余面板期隐藏——排版/其它为页眉等顶部调参预览，进度与翻页
            // 为跳章后新章标题行的章节反馈（顶栏会盖住正文顶部）——与
            // 状态栏强制显示例外共用 topBarShown（见上，面板集合见
            // ReaderPanel.keepsTopBar）；底部操作条常驻可见，承载面板期间
            // 的返回与选中态；排版弹层例外：操作条隐藏，保证排版调参实时可见
            topBarVisible = topBarShown,
            bottomBarVisible = uiState.controlsVisible && !showTypographyDialog && !showMarginDialog,
            contentPaddingValues = contentPaddingValues,
            contentPaddingPx = contentPadding,
            headerExtentPx = headerExtentPx,
            bookmarkFold = bookmarkFold,
            // 下拉书签顶部排除区 = 状态栏框架高度（忽略可见性采样，隐藏时
            // 非 0；与 contentPadding 的「隐藏时为 0」口径不同，见
            // ReaderDragArbitration 空间门控）
            statusBarFrameTopPx = systemBarsIgnoringVisibility?.top ?: 0,
            onPrevPage = viewModel::prevPage,
            onNextPage = viewModel::nextPage,
            onCenterTap = {
                // 打开阅读菜单时，若自动翻页正在运行则停止；并自动打开
                // 进度与翻页面板（未开启自动翻页时不自动打开——该面板
                // 隐藏顶栏，跳章后的章节标题反馈需要顶部可见，不宜作为
                // 菜单默认展开态）。
                val openingControls = !uiState.controlsVisible
                viewModel.toggleControls()
                if (openingControls && uiState.autoPlay) {
                    panel = ReaderPanel.PROGRESS
                }
            },
            onContentSized = { width, height ->
                viewportWidthPx = width
                viewportHeightPx = height
            },
            // 加载失败页的退出按钮同走退出门控（装载失败 bookUrl 为空即直退）
            onBack = exitReader,
            onBarBack = onBarBack,
            // 换源后路由参数已失效（旧书行连同章节被删、新书换了 bookUrl），
            // 与 onOpenDetail 同一取值：优先会话书的当前 bookUrl。目录据此
            // 直接命中换源时已入库的新目录；二次换源也才能解析到当前书
            // 离开阅读页的三个出口（目录 / 换源 / 详情）先收起操作条再导航：
            // 回来时本就是干净阅读状态，不会在回程第一帧才收起而闪一下
            //（真机反馈"回阅读界面时才开始消失"）
            onOpenToc = {
                viewModel.hideControls()
                onOpenToc(uiState.bookUrl.ifEmpty { bookUrl })
            },
            onChangeSource = {
                viewModel.hideControls()
                onChangeSource(uiState.bookUrl.ifEmpty { bookUrl })
            },
            onOpenDetail = {
                // 换源后以引擎当前持有的书为准（bookUrl 与路由参数可能不同）
                if (uiState.bookUrl.isNotEmpty()) {
                    viewModel.hideControls()
                    onOpenDetail(uiState.bookName, uiState.bookAuthor, uiState.bookUrl)
                }
            },
            onRefresh = viewModel::refreshChapter,
            onOpenCachePanel = { panel = ReaderPanel.CACHE },
            onTogglePageBookmark = onPageBookmarkToggle,
            onOpenSourceMenu = { showSourceMenu = true },
            selectedPanel = panel,
            onOpenPanel = { target ->
                // 再次点击已打开的面板按钮 = 关闭（取消选中）
                val toggleOff = panel == target
                panel = if (toggleOff) null else target
            },
            onRetry = { viewModel.attach(bookUrl, isManualRetry = true) },
            selection = selection,
            session = selectionSession,
            selectionEnabled = viewModel.selectionEnabled,
            pageBookmarkEnabled = viewModel.pageBookmarkEnabled,
            // 落库冻结后把手停用（调界停用），选中带只读保留到重排的新快照
            handlesEnabled = !selectionFrozen,
            // 选区是否已落在用户标记上（动作集分派：已有标记 → 复制/想法/删除）
            selectionHasMarking = uiState.page?.let { page ->
                selection?.let { markingIdForSelection(page, it) != null }
            } == true,
            // 选区操作条可见性：选区在场 + 未落库冻结（动作已完成）+ 无弹层
            // + 非续选会话（拖拽中）——拖手柄/长按拖拽期由 Screen 另行隐藏
            selectionBarVisible = selection != null && !selectionFrozen &&
                committedSelection == null && selectionSession == null &&
                thoughtDraft == null,
            // 点按标记浮条（Task 6）：无选区时锚定命中 run 几何展示三键
            markingSelection = markingBar?.selection,
            // 操作条可见性：想法弹层打开期间收条（取消后回来，两入口一致）
            markingBarVisible = markingBar != null && thoughtDraft == null,
            onSelectionChange = { sel ->
                when {
                    // 会话进行中：视觉由 onDraggedHit 按章内区间推导，页内合成
                    // 结果不参与（会话真值是章内两端点，不再是页内命中）
                    selectionSession != null && sel != null -> Unit
                    sel != null -> {
                        selection = sel
                        // 新选区建立（长按选词）：点按标记浮条与页内注释浮层
                        // 随行关闭，避免选区预览与浮层叠加
                        markingBar = null
                        inPageNoteAnchor = null
                        viewModel.dismissInPageNote()
                    }
                    else -> {
                        // 清区路径（点外/点按浮条外）随行复位冻结与待确认提交，
                        // 下一轮选区从可调界态开始；会话防御性终止（挂起恢复）
                        selection = null
                        selectionFrozen = false
                        committedSelection = null
                        selectionSession = null
                    }
                }
            },
            // 拖拽期手指的原始命中（v2 Task 8 会话真值）：被拖端点 = 命中所在
            // 行的章内位置，直接赋值给会话（可增可减）——跨页后手指往回收，
            // 区间跟着收；旧实现按 min/max 累计，正是「一跨页就飞、收不回来」
            // 的根因。命中行失效/落在标题行（标题空间无正文语义）时忽略本次
            // 移动，维持原视觉
            onDraggedHit = { hit ->
                val sessionNow = selectionSession
                val page = uiState.page
                val line = page?.lines?.getOrNull(hit.lineIndex)
                if (sessionNow != null && page != null && line != null && !line.isTitle) {
                    val movedSession = sessionNow.moveDragged(
                        chapterPositionOf(line, hit.charIndex),
                    )
                    selectionSession = movedSession
                    selection = if (
                        captureSegment(page, movedSession.startPos, movedSession.endPos) != null
                    ) {
                        selectionFromChapterRange(
                            page,
                            movedSession.startPos,
                            movedSession.endPos,
                        ) ?: selection
                    } else {
                        // 会话区间与页正文暂无交集（翻页刷新窗口的过渡态）：
                        // 维持原视觉（覆盖全页兜底会污染下一次端点归属）
                        selection
                    }
                }
            },
            // 松手/抬手统一入口（v2.1）：只合成会话选区，不落库
            onSelectionFinalized = finalizeSelection,
            // 选区操作条动作（复制/画线/想法/删除）——动作集由 selectionActions
            // 按「是否已有标记 / 是否可标记」分派，见 Screen
            onSelectionAction = onSelectionAction,
            // 跨页续选会话（v2 Task 8）：页顶/页底按住翻页请求
            onFlipRequest = onFlipRequest,
            onMarkingTap = onMarkingTap,
            // 点按标记操作条外：只收操作条（吞掉本次点按，见 ReaderTapDispatch）
            onMarkingBarDismiss = { markingBar = null },
            onMarkingAction = onMarkingAction,
            // 可交互图片点击（段评气泡）→ 宿主执行动作脚本（脚本求值与
            // 弹层都在宿主侧，旧宿主默认无操作）
            onImageAction = viewModel::dispatchImageAction,
            // 书内链接点按 → 记录命中矩形锚点 + 宿主取注释正文，浮层贴链接
            // 周围就地展示（0.8.5 改版）
            onLinkTap = { link, anchor ->
                inPageNoteAnchor = anchor
                viewModel.openInPageNote(link)
            },
            inPageNote = uiState.inPageNote,
            inPageNoteAnchor = inPageNoteAnchor,
            onInPageNoteDismiss = {
                inPageNoteAnchor = null
                viewModel.dismissInPageNote()
            },
        )

        // 面板/弹框外空白区一次性收起：直接回到干净阅读界面
        // （× 与系统返回、操作条返回仍为逐级回退）
        val dismissToCleanReading = {
            panel = null
            showTypographyDialog = false
            showMarginDialog = false
            viewModel.hideControls()
        }
        // 设置面板与阅读内容对齐（Edge-to-Edge 下避免被系统栏遮挡），
        // 底部避开常驻操作条，保持其可见可点；
        // 排版弹框期间面板隐藏，关闭弹框后回到操作条在场态
        panel?.takeIf { !showTypographyDialog && !showMarginDialog }?.let { current ->
            val onClose = { panel = null }
            // 面板与阅读内容对齐（Edge-to-Edge 下避免被系统栏遮挡），
            // 避让与正文同源同值（contentPaddingValues：宿主策略按忽略
            // 可见性采样解析），底部避开常驻操作条，保持其可见可点。
            // 顶栏保持可见的面板（缓存，见 topBarShown）：覆盖层顶部再
            // 避让顶栏占位——含「隐藏状态栏」开启期的强制状态栏背衬高度，
            // 透明背板/面板卡片不遮挡顶栏按钮的点击
            val panelTopInset = if (current.keepsTopBar) {
                ReaderTopBarInset + forcedStatusBarTop()
            } else {
                0.dp
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPaddingValues)
                    .padding(top = panelTopInset, bottom = ReaderBottomBarInset)
            ) {
                when (current) {
                    ReaderPanel.LAYOUT -> ReaderPanelContainer(
                        title = "排版设置",
                        onClose = onClose,
                        onBackdropClick = dismissToCleanReading,
                    ) {
                        ReaderLayoutPanel(
                            view = ReaderTypographyView(
                                style = uiState.style,
                                titleSizeFollowBody = uiState.titleSizeFollowBody,
                                catalog = viewModel.styleCatalog,
                                highlightRulesSupported = highlightRulesSupported,
                            ),
                            data = ReaderTypographyRowData(
                                style = uiState.style,
                                titleSizeFollowBody = uiState.titleSizeFollowBody,
                                fontOptions = fontOptions,
                                chineseConverterType = uiState.chineseConverterType,
                            ),
                            actions = typographyActions,
                            onOpenTypography = { showTypographyDialog = true },
                            onOpenMargins = { showMarginDialog = true },
                        )
                    }

                    ReaderPanel.PROGRESS -> ReaderPanelContainer(
                        title = "进度与翻页",
                        onClose = onClose,
                        onBackdropClick = dismissToCleanReading,
                    ) {
                        ReaderProgressPanel(
                            state = uiState,
                            onPrevChapter = viewModel::prevChapter,
                            onNextChapter = viewModel::nextChapter,
                            onSkipToPage = viewModel::skipToPage,
                            onSetAutoInterval = viewModel::setAutoPlayInterval,
                            onToggleAutoPlay = viewModel::toggleAutoPlay,
                        )
                    }

                    ReaderPanel.OTHER -> ReaderPanelContainer(
                        title = "其它设置",
                        onClose = onClose,
                        onBackdropClick = dismissToCleanReading,
                        // 含满宽行（点击区域设置 OptionRow）：横向内边距
                        // 由行组件自管，按压块/点击区铺满屏幕宽度
                        contentHorizontalPadding = 0.dp,
                    ) {
                        ReaderOtherPanel(
                            state = uiState,
                            onTogglePullDownBookmark = viewModel::togglePullDownBookmark,
                            onSetPageTurnRippleMode = viewModel::setPageTurnRippleMode,
                            onToggleHideStatusBar = viewModel::toggleHideStatusBar,
                            onToggleShowReviewBubbles = viewModel::toggleShowReviewBubbles,
                            onToggleSourceInfoBar = viewModel::toggleSourceInfoBar,
                            onOpenTapZones = { tapZoneEditor = true },
                        )
                    }

                    ReaderPanel.CACHE -> ReaderPanelContainer(
                        title = "缓存",
                        onClose = onClose,
                        onBackdropClick = dismissToCleanReading,
                        // 缓存行同为满宽 OptionRow，同其它面板
                        contentHorizontalPadding = 0.dp,
                    ) {
                        ReaderCachePanel(
                            onCache = { count ->
                                viewModel.cacheChapters(count)
                                panel = null
                            }
                        )
                    }
                }
            }
        }

        // 更多排版设置：居中分页弹框，背后的阅读内容即实时预览；
        // × 与系统返回回到操作条在场态，点弹框外一次性收起
        if (showTypographyDialog) {
            ReaderTypographyDialog(
                catalog = viewModel.styleCatalog,
                style = uiState.style,
                titleSizeFollowBody = uiState.titleSizeFollowBody,
                fontOptions = fontOptions,
                chineseConverterType = uiState.chineseConverterType,
                chineseConverterSupported = EInkEngineRegistry.globalSettings.supportsChineseConverter,
                highlightRulesSupported = highlightRulesSupported,
                sharedLayout = EInkEngineRegistry.globalSettings.sharedLayout,
                actions = typographyActions,
                onClose = { showTypographyDialog = false },
                onBackdropClick = dismissToCleanReading,
            )
        }

        // 边距调整弹框：首层排版面板入口，操作条与面板隐藏（见 bottomBarVisible /
        // 面板组合条件），关闭回到排版面板展开态
        if (showMarginDialog) {
            ReaderMarginDialog(
                catalog = viewModel.styleCatalog,
                style = uiState.style,
                onSetPaddingTop = viewModel::setPaddingTop,
                onSetPaddingBottom = viewModel::setPaddingBottom,
                onSetPaddingLeft = viewModel::setPaddingLeft,
                onSetPaddingRight = viewModel::setPaddingRight,
                onSetHeaderPaddingTop = viewModel::setHeaderPaddingTop,
                onSetHeaderPaddingBottom = viewModel::setHeaderPaddingBottom,
                onSetHeaderPaddingLeft = viewModel::setHeaderPaddingLeft,
                onSetHeaderPaddingRight = viewModel::setHeaderPaddingRight,
                onSetFooterPaddingTop = viewModel::setFooterPaddingTop,
                onSetFooterPaddingBottom = viewModel::setFooterPaddingBottom,
                onSetFooterPaddingLeft = viewModel::setFooterPaddingLeft,
                onSetFooterPaddingRight = viewModel::setFooterPaddingRight,
                onClose = { showMarginDialog = false },
                onBackdropClick = dismissToCleanReading,
            )
        }

        // 点击区域蒙层（九宫格简化版）：全屏覆盖（面板/操作条/阅读手势
        // 全部遮挡），退出即写自有偏好并更新分发快照——关闭后回到其它
        // 面板展开态（panel 状态未动）
        if (tapZoneEditor) {
            ReaderTapZoneOverlay(
                initial = uiState.tapZones,
                onApply = { zones ->
                    viewModel.applyTapZones(zones)
                    tapZoneEditor = false
                },
            )
        }

        // 退出阅读「加入书架」提示（形态对齐详情页移出书架确认框）：
        // 确认 = 加入落库完成后退出（await——Route 卸载即 VM 清理，发即弃
        // 的加架协程会在退出导航瞬间被取消）；取消/返回/点外 = 直接退出。
        // exiting 防重入：慢速墨水屏确认回显延迟期间的双击只执行一次
        var exitingWithShelf by remember { mutableStateOf(false) }
        if (showAddToShelfPrompt) {
            EInkDialog(
                onDismiss = {
                    showAddToShelfPrompt = false
                    onBack()
                },
                title = "加入书架",
                confirmText = "加入",
                onConfirm = {
                    if (!exitingWithShelf) {
                        exitingWithShelf = true
                        scope.launch {
                            val added = viewModel.addToBookshelfAwait()
                            Toast.makeText(
                                context,
                                if (added) "已加入书架" else "操作失败",
                                Toast.LENGTH_SHORT
                            ).show()
                            onBack()
                        }
                    }
                },
            ) {
                EInkText(
                    text = "《${uiState.bookName}》尚未加入书架，是否加入？",
                    style = EInkTheme.typography.bodyMedium
                )
            }
        }
        // 书源信息行操作下拉（锚定信息行右端下方）：登录（经宿主书源
        // 登录界面）与购买本章（复用付费确认弹框）；能力之外不渲染对应项
        if (showSourceMenu) {
            val info = uiState.sourceInfo
            if (info != null && (info.hasLogin || info.hasPayAction)) {
                ReaderSourceMenu(
                    statusBarTop = forcedStatusBarTop(),
                    hasLogin = info.hasLogin,
                    hasPayAction = info.hasPayAction,
                    onLogin = {
                        showSourceMenu = false
                        val opened = EInkEngineRegistry.bookSourceEngine
                            ?.openSourceLogin(info.url) == true
                        if (!opened) {
                            Toast.makeText(context, "宿主不支持书源登录", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onPay = {
                        showSourceMenu = false
                        showPayConfirm = true
                    },
                    onDismiss = { showSourceMenu = false },
                )
            }
        }

        // 章节付费确认（形态对齐完整模式 ConfirmChapterPay：正文 = 当前
        // 章节标题）；确认即关弹层，执行反馈走 messages 流的 Toast
        if (showPayConfirm) {
            EInkDialog(
                onDismiss = { showPayConfirm = false },
                title = "购买本章",
                confirmText = "购买",
                onConfirm = {
                    showPayConfirm = false
                    viewModel.requestChapterPay()
                },
            ) {
                EInkText(
                    text = "是否购买当前章节《${uiState.chapterTitle}》？",
                    style = EInkTheme.typography.bodyMedium,
                )
            }
        }

        // 云端进度恢复确认（宿主 ConfirmRestoreProgress 同义；文案对齐
        // 宿主 restore_progress / found_cloud_progress）。第三动作
        // 「以本设备为准」：无条件上传本设备进度覆盖云端（宿主菜单
        // 「覆盖云端进度」同义）——主动回退阅读后用它消除「每次进书
        // 都提示恢复」的冲突态
        uiState.cloudProgressPrompt?.let {
            EInkDialog(
                onDismiss = { viewModel.dismissCloudProgress() },
                title = "恢复进度",
                confirmText = "恢复",
                neutralText = "以本设备为准",
                onNeutral = { viewModel.coverCloudProgress() },
                onConfirm = { viewModel.confirmCloudProgress() },
            ) {
                EInkText(
                    text = "发现云端进度，是否恢复？",
                    style = EInkTheme.typography.bodyMedium
                )
            }
        }

        // 想法弹层（v2.2 统一，设计 §5）：选区操作条「想法」与点按标记操作条
        // 「想法」共用**同一个弹框**——顶部大弹框 + 自动拉起输入法（见
        // ReaderThoughtDialog），唯一差别是预填的笔记内容（已有想法带出内容，
        // 划线/新选区为空）。确认经端口落库，**类型按内容判定**：note 非空 =
        // 想法（虚线），清空 = 划线（实线）——想法清空内容即自动变回划线。
        // 护栏沿用 v1：
        // - pageVersion 推进（落库重排/翻页/点按重绘）连同清空
        //   thoughtDraft，内容变化即关弹层，不残留幽灵弹层；
        // - 确认时 thoughtDraft 现读现判，落库前弹层选区已被并发清空
        //   则落「选区已失效」分支；
        // - saving 防重入：慢速墨水屏确认回显延迟期间的双击只落库一次。
        // 成功关弹层并登记待确认提交（与画线同一收尾）：选中带只读续显到新
        // 快照真的带上装饰（pageVersion 效应按 pendingPreviewAfterPageVersion
        // 判在位），再清态；失败 toast「保存失败」弹层保留可重试。
        var saving by remember { mutableStateOf(false) }
        thoughtDraft?.let { draft ->
            ReaderThoughtDialog(
                thoughtText = draft.note,
                selectedText = draft.selection.selectedText,
                // 顶部大弹框避让状态栏（活值：开关开启期状态栏不在场为 0）
                topInset = statusBarTop,
                onDismiss = { thoughtDraft = null },
                onConfirm = confirm@{ note ->
                    if (saving) return@confirm
                    saving = true
                    scope.launch {
                        try {
                            // 现读现判：确认发起后选区快照已被页变/点按清空
                            // 则落失效分支（thoughtDraft 非空时即弹层快照）
                            val target = thoughtDraft
                            when {
                                target == null -> Toast.makeText(
                                    context, "选区已失效", Toast.LENGTH_SHORT
                                ).show()

                                // 新建：内容判类型（空 = 划线实线 / 非空 = 想法虚线）
                                target.markingId == null -> when {
                                    viewModel.createMarking(target.selection, note) -> {
                                        thoughtDraft = null
                                        // 操作条不回来：动作已完成（装饰随重排呈现）
                                        markingBar = null
                                        selectionFrozen = true
                                        committedSelection = target.selection
                                    }

                                    else -> Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()
                                }

                                // 更新：按 id 状态转换，锚点不变；NotFound = 标记已失效（清态收层）
                                else -> when (val result =
                                    viewModel.updateMarkingNote(target.markingId, note)
                                ) {
                                    MarkingNoteUpdate.Success -> {
                                        thoughtDraft = null
                                        markingBar = null
                                        selectionFrozen = true
                                        committedSelection = target.selection
                                    }

                                    is MarkingNoteUpdate.Failure ->
                                        Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()

                                    MarkingNoteUpdate.NotFound -> {
                                        thoughtDraft = null
                                        markingBar = null
                                        clearSelectionState()
                                        Toast.makeText(context, "标记已失效", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        } finally {
                            saving = false
                        }
                    }
                },
            )
        }
    }
}

/**
 * 无状态阅读 Screen — 纯渲染。
 *
 * 结构：页眉（书名/进度）→ 正文 Canvas（引擎排版区域）→ 页脚（章节/页码）。
 * 操作条覆盖在正文之上，不改变排版区域尺寸（布局稳定，规范 §15）。
 *
 * 操作条可见性：设置面板打开期间底部操作条保持可见（承载分层返回
 * [onBarBack] 与面板选中态 [selectedPanel]）；顶栏仅缓存面板期保持
 * 可见（经顶栏进入、无顶部反馈需求），其余面板期隐藏以保持页眉调参
 * 预览与跳章后的章节标题反馈。
 *
 * 系统栏避让由本界面自管（[contentPaddingValues] / [contentPaddingPx]，
 * 宿主策略按忽略可见性采样解析）：窗口 Edge-to-Edge、画布全屏不随系统
 * 栏缩放，状态栏默认可见，页眉紧贴状态栏下方；「隐藏状态栏」开启时
 * 状态栏收起，状态栏区域转为页眉区域（页眉上移占位），正文始终从页眉
 * 之下开始排版。菜单展开期状态栏恢复显示，正文不移位不重排；顶栏以
 * surface 实底自屏幕上缘铺起（垫在透明状态栏后方），内容按高度快照
 * 固定避让、一步落位。
 *
 * 手势（规范 §16）：
 * - 操作条可见时：点/滑动正文任意处收起操作条；
 * - 操作条隐藏时：按点击分区（九宫格简化版，[state.tapZones]，中心格
 *   固定唤操作条、其余格默认下一页；其它面板「点击区域」蒙层可在
 *   上一页/下一页间改配）分发菜单/下一页/上一页；无选区点按
 *   命中带动作脚本的图片槽位（段评气泡）改为上抛 [onImageAction]（脚本
 *   求值与弹层在宿主侧）；
 *   - 带书内链接的图片槽位与文本书内链接（0.8.5）上抛 [onLinkTap]（链接串 +
 *     命中矩形锚点）——链接解析与注释正文在宿主侧，模块以锚点为基准在链接
 *     周围就地展示注释浮层（[ReaderInPageNotePopup]，无标头无跳转）；链接
 *     文本画细下划线提示可点；
 *   命中已有标记（行内装饰 run 且 markingId 非空
 *   ——空串为宿主高亮规则等非用户标记来源，视为未命中）改为上抛
 *   [onMarkingTap]（划线/想法 →
 *   同一操作条，想法键再开编辑更新弹框；标记失效静默回落分区行为；
 *   [selectionEnabled] = false
 *   降级宿主不启用）；浮层在场时点按只收它们并吞掉本次点按（选区经
 *   [onSelectionChange] 置空清区、点按标记操作条经 [onMarkingBarDismiss] 收取、
 *   页内注释浮层经 [onInPageNoteDismiss] 收取），
 *   不翻页、不唤操作条，也不查标记（见 readerTapDispatch）；
 * - 长按正文选词（震动反馈；[selectionEnabled] = false 笔记能力关闭时
 *   整体不启用——契约 §3.3 降级语义，不选词不触觉），拖拽延伸选区末端：
 *   拖动期正文铺灰底选中带 + 两侧 pin 把手（高度 = 行高），长按手势内松手
 *   （含拖拽延伸）经 [onSelectionFinalized] 只合成选区、**不落库**，改由
 *   选区操作条（[selectionBarVisible]：新区间 复制/画线/想法；选区已落在
 *   用户标记上 复制/想法/删除）执行副作用——落库/删除都发生在用户明确选择
 *   之后，键位不存在落库时序导致的禁用态。选区存在期间点按只清选区、水平
 *   滑动不翻页；把手拖拽调整端点（抓取即经 [onHandleDragStart] 收操作条、
 *   松手回来），端点可越过对方（区间归一、把手换边）；跨页续选
 *   （v2 Task 8，设计
 *   §3.4/§4）：端点拖入页顶/页底触发带（首/末行行盒）按住超长按时值经
 *   [onFlipRequest] 上抛翻页方向，会话内累计选区、松手合成完整章内区间
 *   （会话合成在 Route 侧）；[markingSelection] 非空时（无选区）点按标记
 *   操作条以命中 run 几何锚定展示三键，动作经 [onMarkingAction] 上抛
 *   （删除即时可用），点操作条外经 [onMarkingBarDismiss] 收取；
 * - 水平滑动翻页，判定对齐 View 版：触发距离读引擎 pageTouchSlop（AppConfig.pageTouchSlop 经端口）
 *   （完整版设置"翻页触发距离"，0 = 系统 slop，Compose 版只读不设），
 *   松手前反向回拖取消；无跟手移动，翻页整页立即替换。与竖直下拉书签
 *   （累计下拉 ≥ 80dp toggle 一次，须「下拉添加书签」开（默认关）、向下
 *   强竖直优势且无选区、操作条收起、书签能力在位）经统一仲裁共存，
 *   判据见 ReaderDragArbitration。
 *
 * 选区状态由调用方持有（[selection] / [onSelectionChange]），翻页/重排
 * （pageVersion 推进）清空也由调用方承担；松手/抬手合成经
 * [onSelectionFinalized] 上抛，选区操作条动作经 [onSelectionAction] 上抛，
 * 点按标记操作条动作经 [onMarkingAction] 上抛。
 */
@Composable
internal fun ReaderScreen(
    state: ReaderUiState,
    topBarVisible: Boolean,
    bottomBarVisible: Boolean,
    contentPaddingValues: PaddingValues,
    contentPaddingPx: ReaderEngine.ReaderContentPadding,
    headerExtentPx: Float,
    bookmarkFold: ReaderBookmarkFoldLayout,
    // 状态栏框架高度（getInsetsIgnoringVisibility(systemBars()).top，
    // 隐藏时非 0）：下拉书签认领的顶部排除区——隐藏状态栏时该区下拉
    // 归属系统「下滑显示状态栏」手势（BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE），
    // 应用侧再认领会双触发（见 ReaderDragArbitration 空间门控）
    statusBarFrameTopPx: Int,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onCenterTap: () -> Unit,
    onContentSized: (Int, Int) -> Unit,
    onBack: () -> Unit,
    onBarBack: () -> Unit,
    onOpenToc: () -> Unit,
    onChangeSource: () -> Unit,
    onOpenDetail: () -> Unit,
    onRefresh: () -> Unit,
    onOpenCachePanel: () -> Unit,
    onTogglePageBookmark: () -> Unit,
    onOpenSourceMenu: () -> Unit,
    selectedPanel: ReaderPanel?,
    onOpenPanel: (ReaderPanel) -> Unit,
    onRetry: () -> Unit,
    selection: ReaderSelectionUi?,
    session: ReaderSelectionSession?,
    selectionEnabled: Boolean,
    pageBookmarkEnabled: Boolean,
    handlesEnabled: Boolean,
    selectionHasMarking: Boolean,
    selectionBarVisible: Boolean,
    markingSelection: ReaderSelectionUi?,
    markingBarVisible: Boolean,
    onSelectionChange: (ReaderSelectionUi?) -> Unit,
    onDraggedHit: (ReaderTextHit) -> Unit,
    onSelectionFinalized: () -> Unit,
    onSelectionAction: (ReaderMarkingAction) -> Unit,
    onFlipRequest: (Int) -> Unit,
    onMarkingTap: (selection: ReaderSelectionUi, markingId: String, onMiss: () -> Unit) -> Unit,
    onMarkingBarDismiss: () -> Unit,
    onMarkingAction: (ReaderMarkingAction) -> Unit,
    onImageAction: (action: String, source: String) -> Unit,
    onLinkTap: (link: String, anchor: ReaderLinkAnchor) -> Unit,
    inPageNote: ReaderInPageNoteUiState?,
    inPageNoteAnchor: ReaderLinkAnchor?,
    onInPageNoteDismiss: () -> Unit,
) {
    // 纯净阅读底色/字色随日/夜间主题（决策 B1/B2 修订：仍不读取
    // bgStrEInk / textColorEInk 等用户配色配置，颜色由主题统一下发）。
    // 画布全屏（窗口尺寸，系统栏 overlay 其上）：系统栏避让并入分页
    // contentPadding（见 [contentPaddingPx]），画布不随系统栏缩放——
    // 与宿主完整模式「全屏画布 + 内容边距避让」同构，两套界面排版
    // 输入一致
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EInkTheme.colorScheme.background)
    ) {
        val density = LocalDensity.current
        // 像素换算因子（density 本体是 Density 对象，用于 toDp/toPx 接收者）
        val densityFactor = density.density
        // ===== 长按选择手势支撑 =====
        val haptics = LocalHapticFeedback.current
        // pointerInput 闭包跨手势存活：page/selection 经 State 读实时值，
        // 不以其为 pointerInput key——长按选词即改写 selection，以之为 key
        // 会在拖拽中途重启、打断手势（覆盖层同理由，见 ReaderSelectionOverlay）
        val currentPage by rememberUpdatedState(state.page)
        val currentSelection by rememberUpdatedState(selection)
        // 续选会话同样是跨手势存活的实时值：不包 State 会在手势开始时被捕获成
        // null 并一直用，翻页判据退化成"只看把手侧"——真机表现为"手柄能往回翻，
        // 同一个手势里（不抬手）翻不回去"
        val currentSession by rememberUpdatedState(session)
        // controlsVisible/error 同理：长按检测器不以之为 key——键在手势中途
        // 翻转会重启检测器，onDragEnd/onDragCancel 均不执行，松手落划线丢失
        // 而选区留在屏上（僵死选区）；长按守卫改读 State 实时值
        val currentControlsVisible by rememberUpdatedState(state.controlsVisible)
        val currentError by rememberUpdatedState(state.error)
        // 点击分区同样跨手势实时读：蒙层退出更新分区时不重启手势检测器
        // （同上不以之为 pointerInput key，避免中途打断在途拖拽）
        val currentTapZones by rememberUpdatedState(state.tapZones)
        // 页角书签点击热区：能力/状态栏避让高度/回调都跨手势实时读，
        // 不因它们变化重启点击检测器
        val currentPageBookmarkEnabled by rememberUpdatedState(pageBookmarkEnabled)
        val currentBookmarkFold by rememberUpdatedState(bookmarkFold)
        val currentOnTogglePageBookmark by rememberUpdatedState(onTogglePageBookmark)
        // 下拉添加书签开关同法实时读：其它设置面板中途切换时在途手势
        // 不重启，下一手势即按新值参与书签认领
        val currentPullDownBookmark by rememberUpdatedState(state.pullDownBookmark)
        // 顶部排除区（状态栏框架高度）同法实时读：分屏/旋转导致 inset
        // 变化时不重启手势检测器
        val currentStatusBarFrameTop by rememberUpdatedState(statusBarFrameTopPx.toFloat())
        // 与页画布同规格的测量闭包（applySpec 幂等，重复设置无害）：
        // 长按命中测试与浮条锚点按引擎同款字体度量
        val themeForeground = EInkTheme.colorScheme.onBackground
        val titleSpec = state.page?.titleSpec
        val contentSpec = state.page?.contentSpec
        val measureTitle = remember(titleSpec, themeForeground) {
            val paint = Paint()
            val spec = titleSpec
            { text: String ->
                spec?.let { paint.applySpec(it, themeForeground.toArgb()) }
                paint.measureText(text)
            }
        }
        val measureContent = remember(contentSpec, themeForeground) {
            val paint = Paint()
            val spec = contentSpec
            { text: String ->
                spec?.let { paint.applySpec(it, themeForeground.toArgb()) }
                paint.measureText(text)
            }
        }
        // 测量闭包经 State 实时读：长按检测器不再以 pageVersion 为 key
        // （续选会话翻页推进 pageVersion，重启会打断在途拖拽），翻页后
        // 端点吸附/命中须用新快照的同规格测量
        val currentMeasureContent by rememberUpdatedState(measureContent)
        // 选中手势进行中（长按拖拽延伸 / 把手调界）：操作条离场，抬手回来
        // （v2.1 §4「修改时弹框隐藏，抬起回到操作条」）
        var selectionDragActive by remember { mutableStateOf(false) }
        // 画布实测宽：操作条 x 钳制不越界
        var canvasWidthPx by remember { mutableStateOf(0) }
        // 画布实测高：页内注释浮层摆位（上/下侧别与高度上限）需要
        var canvasHeightPx by remember { mutableStateOf(0) }
        // 排版画布铺满整个阅读区（页眉/页脚装饰空间含在内，由宿主分页器
        // 预留——与完整模式「画布全屏 + 装饰画在预留区」同构）。页眉/页脚
        // 以宿主预留高度定高叠加在画布上，落在正文避让出的预留区内
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    canvasWidthPx = size.width
                    canvasHeightPx = size.height
                    onContentSized(size.width, size.height)
                }
                .pointerInput(
                    state.controlsVisible,
                    selection != null,
                    markingSelection != null,
                    inPageNote != null,
                ) {
                        detectTapGestures { offset ->
                            when (
                                readerTapDispatch(
                                    controlsVisible = state.controlsVisible,
                                    hasSelection = selection != null,
                                    hasMarkingBar = markingSelection != null,
                                    hasInPageNote = inPageNote != null,
                                )
                            ) {
                                // 收起操作条
                                ReaderTapDispatch.COLLAPSE_CONTROLS -> {
                                    onCenterTap()
                                    return@detectTapGestures
                                }
                                // 浮条态（选区浮条）：点浮条外只收浮条清选区，
                                // 吞掉本次点按——不翻页、不唤菜单（对齐完整模式
                                // ReaderCanvasSurface：选区外的按下 suppressTap）。
                                // 穿透会把「收浮条」误读成翻页/开菜单，且操作条
                                // 展开期浮条本就不组合，收起后浮条状态复现成
                                // 幽灵浮条（见 ReaderTapDispatch KDoc）
                                ReaderTapDispatch.DISMISS_SELECTION -> {
                                    onSelectionChange(null)
                                    return@detectTapGestures
                                }
                                // 浮条态（点按标记浮条）：同上只收浮条，不露出
                                // 下层分区行为
                                ReaderTapDispatch.DISMISS_MARKING_BAR -> {
                                    onMarkingBarDismiss()
                                    return@detectTapGestures
                                }
                                // 页内注释浮层态（0.8.5 改版）：点浮层外只收
                                // 浮层，吞掉本次点按——注释阅读中点按不翻页、
                                // 不唤菜单（同收浮条语义）
                                ReaderTapDispatch.DISMISS_IN_PAGE_NOTE -> {
                                    onInPageNoteDismiss()
                                    return@detectTapGestures
                                }
                                ReaderTapDispatch.ZONE_OR_MARKING_HIT -> Unit
                            }
                            // 右上角折角书签热区：有书签时点按移除、无书签时点按添加，
                            // 优先于点击分区与正文标记/图片命中（折角绘制在它们之上）。
                            // 仅阅读态生效：操作条/选区/浮条展开时前面的分支已先行返回。
                            if (
                                currentPageBookmarkEnabled &&
                                currentError == null &&
                                currentPage != null &&
                                currentBookmarkFold.hit(
                                    x = offset.x,
                                    y = offset.y,
                                    viewportWidthPx = size.width,
                                    viewportHeightPx = size.height,
                                    density = densityFactor,
                                )
                            ) {
                                currentOnTogglePageBookmark()
                                return@detectTapGestures
                            }
                            // 分区行为（九宫格简化版，完整模式「点击区域」
                            // 的子集）：按格分发 菜单/下一页/上一页——标记
                            // 未命中与标记失效静默回落时共用
                            val zoneBehavior = {
                                when (
                                    currentTapZones.actionAt(
                                        offset.x, offset.y,
                                        size.width.toFloat(), size.height.toFloat(),
                                    )
                                ) {
                                    ReaderTapZoneAction.MENU -> onCenterTap()
                                    ReaderTapZoneAction.NEXT_PAGE -> onNextPage()
                                    ReaderTapZoneAction.PREVIOUS_PAGE -> onPrevPage()
                                }
                            }
                            // 无选区点按（v2 Task 6，设计 §4「点已有标记」）：
                            // 命中已有标记（装饰 run 覆盖命中字符且 markingId
                            // 非空——空串为宿主高亮规则等非用户标记来源，视为
                            // 未命中）→ 上抛查详情分浮条/浮窗；未命中或降级
                            // 宿主（选择交互整体不启用）→ 原分区行为。
                            // 可交互图片（段评气泡，带动作脚本）优先于标记与
                            // 分区命中——行内小图矩形嵌在视觉行内，文本命中
                            // 会把气泡点按误读成相邻文字（见 imageActionSlotAt）
                            val page = currentPage
                            if (page != null) {
                                imageActionSlotAt(page, offset.x, offset.y)?.let { slot ->
                                    val action = slot.action
                                    if (!action.isNullOrEmpty()) {
                                        onImageAction(action, slot.source)
                                        return@detectTapGestures
                                    }
                                }
                                // 带书内链接的图片（注释小图等，0.8.5）：同可交互图片，
                                // 行内小图矩形嵌在视觉行内，文本命中会把它误读成相邻
                                // 文字，故先于标记与文本链接判定。锚点 = 槽位矩形，
                                // 浮层贴其周围展示
                                imageLinkSlotAt(page, offset.x, offset.y)?.let { slot ->
                                    onLinkTap(
                                        slot.link.orEmpty(),
                                        ReaderLinkAnchor(
                                            slot.x0, slot.lineTop, slot.x1, slot.lineBottom,
                                        ),
                                    )
                                    return@detectTapGestures
                                }
                            }
                            val textHit = if (page != null) {
                                hitTest(page, offset.x, offset.y, measureContent)
                            } else {
                                null
                            }
                            if (selectionEnabled && page != null && textHit != null) {
                                val run = page.lines.getOrNull(textHit.lineIndex)
                                    ?.let { line -> findDecorationAt(line, textHit.charIndex) }
                                if (run != null && run.markingId.isNotEmpty()) {
                                    selectionOfDecoration(page, textHit.lineIndex, run)
                                        ?.let { marking ->
                                            onMarkingTap(marking, run.markingId, zoneBehavior)
                                            return@detectTapGestures
                                        }
                                }
                            }
                            // 文本书内链接（上标注释号等，0.8.5）：已有标记未命中才判定；
                            // 不依赖 selectionEnabled——链接不是选区交互。锚点 =
                            // 行盒高 × run 横向区间（段起点真值 + 前缀宽测量，与
                            // 选区浮条锚定同一把尺），浮层贴其周围展示
                            if (textHit != null) {
                                val linkLine = page?.lines?.getOrNull(textHit.lineIndex)
                                val link = linkLine?.let { findLinkAt(it, textHit.charIndex) }
                                if (link != null && linkLine != null) {
                                    val measure = measureContent
                                    onLinkTap(
                                        link.link,
                                        ReaderLinkAnchor(
                                            left = charStartX(linkLine, link.start) { _, text ->
                                                measure(text)
                                            },
                                            top = linkLine.top,
                                            right = charEndX(linkLine, link.end) { _, text ->
                                                measure(text)
                                            },
                                            bottom = linkLine.bottom,
                                        ),
                                    )
                                    return@detectTapGestures
                                }
                            }
                            zoneBehavior()
                        }
                    }
                    .pointerInput(selectionEnabled) {
                        // 水平翻页 × 竖直下拉书签统一仲裁（单一所有权，判据见
                        // ReaderDragArbitration，对齐完整模式 ReaderCanvasSurface）。
                        // 替代原两个独立检测器的先到先得竞争：竖直侧对方向与
                        // 竖直优势均无门控，起手带下坠的横滑被其以 8dp 任意
                        // 方向抖动整笔抢走后，书签触发不了（需净下拉 80dp）、
                        // 翻页检测器已取消，整次滑动被吞。
                        // - 书签认领：向下且 |Σy| > |Σx|×1.5 且当前可达（「下拉
                        //   添加书签」开关开（默认关）/端口在位/操作条收起/
                        //   无选区/无排版错误）；起手不在状态栏框架内（隐藏
                        //   状态栏时该区下拉归属系统「下滑显示状态栏」，同笔
                        //   认领会双触发）；认领后主导性
                        //   翻转即交接翻页并锁存（本次手势不再回书签）；
                        // - 翻页认领：|Σx| ≥ 触摸 slop（与原独立横向检测器的
                        //   认领时机一致）；触发距离 = 引擎 pageTouchSlop（px），
                        //   0 = 系统 touch slop；松手前最后一次增量与滑动方向
                        //   相反则取消（等价 View 版 isCancel）；选区存在期间
                        //   水平手势不翻页（端点调整只经把手拖拽）；
                        // - 超过 slop 或已认领的位移一律消费（压掉点按）；书签
                        //   不可达（开关关/端口缺失等）时同样只吞并滑动不
                        //   产生动作；
                        // - 一次手势至多 toggle 一次书签，结束/取消复位。
                        // 检测器不以 controls/selection/error 为 key（拖拽中途
                        // 翻转状态不重启手势），实时值经 rememberUpdatedState 读取。
                        val touchSlop = viewConfiguration.touchSlop
                        val pullTriggerPx =
                            ReaderDragArbitration.PULL_TRIGGER_DISTANCE_DP.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var totalX = 0f
                            var totalY = 0f
                            var arbitration = ReaderDragArbitrationState()
                            var pullTriggered = false
                            // 认领翻页瞬间的累计 Σx 记入行程，其后按事件增量
                            // 累加；书签期横移同样计入——交接后无需重走触发距离
                            var dragAccum = 0f
                            var lastDelta = 0f
                            var released = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: break
                                // 他方消费（长按选择接管）或指针取消：本次手势
                                // 整体作废，不翻页、不触发书签
                                if (change.isConsumed) break
                                if (!change.pressed) {
                                    released = true
                                    break
                                }
                                val delta = change.positionChange()
                                if (delta.x != 0f) lastDelta = delta.x
                                totalX += delta.x
                                totalY += delta.y
                                val pastSlop =
                                    ReaderDragArbitration.isPastSlop(totalX, totalY, touchSlop)
                                val next = ReaderDragArbitration.arbitrate(
                                    arbitration,
                                    totalX,
                                    totalY,
                                    touchSlop,
                                    bookmarkReady = currentPullDownBookmark &&
                                        pageBookmarkEnabled &&
                                        !currentControlsVisible && currentError == null &&
                                        currentSelection == null,
                                    gestureStartY = down.position.y,
                                    statusBarFrameTopPx = currentStatusBarFrameTop,
                                )
                                val justClaimedHorizontal =
                                    next.owner == ReaderDragOwner.HORIZONTAL &&
                                        arbitration.owner != ReaderDragOwner.HORIZONTAL
                                arbitration = next
                                when (next.owner) {
                                    ReaderDragOwner.PULL -> {
                                        if (!pullTriggered && totalY >= pullTriggerPx) {
                                            pullTriggered = true
                                            onTogglePageBookmark()
                                        }
                                    }

                                    ReaderDragOwner.HORIZONTAL ->
                                        if (justClaimedHorizontal) dragAccum = totalX
                                        else dragAccum += delta.x

                                    ReaderDragOwner.PENDING -> Unit
                                }
                                if (pastSlop || next.owner != ReaderDragOwner.PENDING) {
                                    change.consume()
                                }
                            }
                            if (released && arbitration.owner == ReaderDragOwner.HORIZONTAL) {
                                if (currentControlsVisible) {
                                    onCenterTap() // 收起操作条，不翻页
                                } else if (currentSelection == null) {
                                    val slop =
                                        EInkEngineRegistry.readerEngine.pageTouchSlop.toFloat()
                                    when {
                                        lastDelta * dragAccum < 0f -> Unit // 回拖取消
                                        dragAccum < -slop -> onNextPage()
                                        dragAccum > slop -> onPrevPage()
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(selectionEnabled) {
                        // 长按选词 + 拖拽延伸：键不含 selection/controlsVisible/
                        // pageVersion——长按选词即改写选区状态、控件开合也可发生在
                        // 手势中途、续选会话翻页推进 pageVersion（v2 Task 8），以之
                        // 为 key 会在拖拽中途重启打断手势（onDragEnd/onDragCancel
                        // 不再执行，选区僵死），实时值经 rememberUpdatedState 读取。
                        // 仅「本次长按新建选区」的拖拽延伸末端（startHit 固定）；
                        // 已有选区时长按不重建，端点调整只经把手拖拽
                        var dragCreatedSelection = false
                        // 长按拖拽被拖端点侧别：默认拖末端，越过起点后换侧
                        // （固定端不跟随，见 draggingEndpointIsStart）
                        var dragMovesStart = false
                        // 页顶/页底按住翻页触发状态机（每次按住一个，v2 Task 8）
                        var flipTrigger: FlipTrigger? = null
                        detectDragGesturesAfterLongPress(
                            onDragStart = { offset ->
                                dragCreatedSelection = false
                                dragMovesStart = false
                                flipTrigger = null
                                selectionDragActive = true
                                // 笔记能力关闭：选择交互整体不启用（契约
                                // §3.3 降级语义）——不选词、不触觉，长按
                                // 手势整体旁路；点按标记浮条/浮窗同随能力
                                // 关闭不可达（能力关闭根本没有选区，松手
                                // 冻结语义随门控消解）
                                if (!selectionEnabled) {
                                    return@detectDragGesturesAfterLongPress
                                }
                                if (!currentControlsVisible && currentError == null &&
                                    currentSelection == null
                                ) {
                                    val page = currentPage
                                    if (page != null) {
                                        val hit = hitTest(
                                            page, offset.x, offset.y, currentMeasureContent
                                        )
                                        if (hit != null) {
                                            // 词区间两端闭合：裸长按即选中完整词，
                                            // 不产生零长度选区（复制为空/批注失效）
                                            val (wordStart, wordEnd) = snapToWordRange(
                                                page, hit
                                            )
                                            buildSelection(page, wordStart, wordEnd)?.let { created ->
                                                onSelectionChange(created)
                                                haptics.performHapticFeedback(
                                                    HapticFeedbackType.LongPress
                                                )
                                                dragCreatedSelection = true
                                            }
                                        }
                                    }
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val page = currentPage
                                val sel = currentSelection
                                if (!dragCreatedSelection || page == null || sel == null) {
                                    return@detectDragGesturesAfterLongPress
                                }
                                val hit = hitTest(
                                    page, change.position.x, change.position.y,
                                    currentMeasureContent,
                                )
                                if (hit != null) {
                                    // 续选会话进行中：被拖端点直接按手指命中赋值给
                                    // 会话（与把手拖拽同一条通路，见 onDraggedHit
                                    // KDoc）——长按拖拽路径漏喂会话时，翻页后继续
                                    // 拖会静默无效：光标停在翻页边、端点不前进，
                                    // 最终只标到离页那一段（真机反馈）
                                    onDraggedHit(hit)
                                    // 会话中不再做页内合成：真值是章内两端点，页内结果
                                    // 本来就被忽略；更要紧的是**不能再拿旧页命中与当前页
                                    // 拼选区**——翻页刷新窗口里旧命中行内下标可能超出
                                    // 当前行长度（真机崩溃：buildSelection substring 越界）
                                    if (currentSession == null) {
                                        // 长按拖拽延伸默认拖末端；端点越过起点后换侧
                                        // （见 draggingEndpointIsStart——固定端不跟随）
                                        val moved = moveEndpoint(page, sel, dragMovesStart, hit)
                                        onSelectionChange(moved)
                                        dragMovesStart = draggingEndpointIsStart(moved, hit)
                                    }
                                }
                                // 页顶/页底按住翻页（v2 Task 8，长按拖拽路径）：
                                // 被拖端点的把手侧按命中与选区起点比较——命中在
                                // 起点之前或恰在起点（拖拽已越过/贴住起点向上）
                                // 判起始把手页顶带，否则结束把手判页底带；命中为
                                // 空（拖出文本行盒）时按越出边归属
                                // （offPageHandleIsStart：页顶外 = 起始侧、
                                // 页底外 = 结束侧，行盒之间空档不判触发）——会话
                                // 内反向拖出页缘（前向翻页后拖出页顶 / 向后翻页
                                // 后拖出页底）的双向翻页依赖此归属。端点进带并
                                // 持续按住超长按时值上抛一次，出带重新武装
                                // （FlipTrigger）
                                val draggingStart = when {
                                    hit != null ->
                                        hit.lineIndex < sel.startHit.lineIndex ||
                                            (
                                                hit.lineIndex == sel.startHit.lineIndex &&
                                                    hit.charIndex <= sel.startHit.charIndex
                                                )

                                    else -> offPageHandleIsStart(page, change.position.y) ?: false
                                }
                                // 会话中按"该方向还能不能更长"判翻页
                                // （[flipDirectionForDrag]）——下翻后结束端贴在新页
                                // 首行，只看把手侧永远翻不回上一页
                                val direction = flipDirectionForDrag(
                                    page = page,
                                    session = currentSession,
                                    hit = hit,
                                    y = change.position.y,
                                    fallbackDraggingStart = draggingStart,
                                )
                                val trigger = flipTrigger ?: FlipTrigger(
                                    viewConfiguration.longPressTimeoutMillis
                                ).also { flipTrigger = it }
                                trigger.onDirection(
                                    direction, SystemClock.elapsedRealtime()
                                )?.let(onFlipRequest)
                            },
                            onDragEnd = {
                                // 松手（v2.1）：只合成选区并弹选区操作条，
                                // 不落库——副作用由用户在操作条上选择动作触发
                                selectionDragActive = false
                                if (dragCreatedSelection) onSelectionFinalized()
                            },
                            onDragCancel = {
                                // 手势取消视同松手：合成选区 + 回操作条，不落库
                                selectionDragActive = false
                                if (dragCreatedSelection) onSelectionFinalized()
                            },
                        )
                    }
            ) {
            ReaderPageSnapshotCanvas(
                page = state.page,
                pageVersion = state.pageVersion,
                modifier = Modifier.fillMaxSize(),
                bookmarkFold = bookmarkFold,
            )
            // 选区覆盖层：灰色选中带垫在页画布下方（zIndex 由覆盖层自管），
            // 把手/指针独占在正文上方；操作条以 zIndex(2f) 组合在本层之上
            ReaderSelectionOverlay(
                snapshot = state.page,
                selection = selection,
                session = session,
                handlesEnabled = handlesEnabled,
                onSelectionChange = onSelectionChange,
                onDraggedHit = onDraggedHit,
                onFlipRequest = onFlipRequest,
                // 抓取把手 = 进入调界：操作条离场（手势中不给点击目标）
                onHandleDragStart = { selectionDragActive = true },
                onHandleRelease = {
                    // 抬手：合成会话选区 + 操作条回来（不落库）
                    selectionDragActive = false
                    onSelectionFinalized()
                },
                modifier = Modifier.matchParentSize(),
            )
            // 选区操作条（v2.1）：松手/抬手后显示，拖拽调界期间隐藏；动作集
            // 由选区是否落在用户标记上决定（新区间 复制/画线/想法；已有标记
            // 复制/想法/删除），含标题选区只留复制
            if (
                selectionBarVisible && selection != null && !selectionDragActive &&
                !state.controlsVisible
            ) {
                state.page?.let { page ->
                    AnchoredSelectionActionBar(
                        page = page,
                        selection = selection,
                        measureTitle = measureTitle,
                        measureContent = measureContent,
                        canvasWidthPx = canvasWidthPx,
                        actions = selectionActions(
                            hasMarking = selectionHasMarking,
                            canMark = selectionEnabled && !selection.includesTitle,
                        ),
                        onAction = onSelectionAction,
                    )
                }
            }
            // 点按标记操作条（v2 Task 6，设计 §4「点已有标记」）：无选区时以
            // 命中 run 几何锚定展示三键（与选区操作条同组件同语义）。选区
            // 存在（长按/落库待确认冻结）随行关闭（Route onSelectionChange /
            // 页变清态），操作条展开期隐藏
            if (
                selection == null && markingBarVisible && markingSelection != null &&
                !state.controlsVisible
            ) {
                state.page?.let { page ->
                    AnchoredSelectionActionBar(
                        page = page,
                        selection = markingSelection,
                        measureTitle = measureTitle,
                        measureContent = measureContent,
                        canvasWidthPx = canvasWidthPx,
                        actions = selectionActions(
                            hasMarking = true,
                            canMark = selectionEnabled,
                        ),
                        onAction = onMarkingAction,
                    )
                }
            }
            // 页内注释浮层（0.8.5 改版）：锚定命中链接周围就地展示注释正文，
            // 无标头无跳转（真机反馈：底部面板离内容远；跳过去回不来）。
            // 选区/浮条/菜单在场时随行隐藏——它们互斥，进入任一形态即收浮层
            if (
                inPageNote != null && inPageNoteAnchor != null &&
                selection == null && markingSelection == null &&
                !state.controlsVisible
            ) {
                ReaderInPageNotePopup(
                    state = inPageNote,
                    anchor = inPageNoteAnchor,
                    canvasWidthPx = canvasWidthPx.toFloat(),
                    canvasHeightPx = canvasHeightPx.toFloat(),
                    // 浮层正文随阅读页的字体与字号（正文排版画笔的 typeface / textSizePx）
                    contentFontFamily = state.page?.contentSpec?.typeface?.let { FontFamily(it) },
                    contentTextSizePx = state.page?.contentSpec?.textSizePx,
                    modifier = Modifier.zIndex(2f),
                )
            }
            // 加载提示与错误页互斥（错误页优先）：两者都是整屏居中浮层，
            // 双真时文字相互叠加（墨水屏残影下尤其明显）。加载态入态已
            // 清 error（attach/refreshChapter），本条件是渲染侧兜底
            if (state.isLoading && state.page == null && state.error == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    // 正文区占位提示随正文字号与文案（宿主 data_loading）：
                    // 宿主占位/消息页用正文画笔排版，切换正文时字号不跳变
                    EInkText(
                        text = "加载数据中…",
                        fontSize = state.style.textSize.sp,
                        color = EInkTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.error != null) {
                ErrorView(
                    message = state.error,
                    tipFontSize = state.style.textSize.sp,
                    onRetry = onRetry,
                    onBack = onBack,
                )
            }
            }
        if (state.headerVisible) {
            val extentPx = headerExtentPx
            // 页眉带 = 窗口绝对 [contentPadding.top, +extent)：画布全屏后
            // 覆盖层自避让（此前由 readerSystemBarInsets 布局层承担）
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = contentPaddingValues.calculateTopPadding())
                    .height(with(density) { extentPx.toDp() })
            ) {
                ReaderHeader(
                    state = state,
                    extentPx = extentPx,
                    rowLeftPx = contentPaddingPx.left +
                        state.style.headerPaddingLeft * densityFactor,
                    rowRightPx = canvasWidthPx - contentPaddingPx.right -
                        state.style.headerPaddingRight * densityFactor,
                )
            }
        }
        if (state.footerVisible) {
            val extentPx = EInkEngineRegistry.readerEngine.footerDecorationExtentPx
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = contentPaddingValues.calculateBottomPadding())
                    .height(with(density) { extentPx.toDp() })
            ) {
                ReaderFooter(
                    state = state,
                    extentPx = extentPx,
                    rowLeftPx = contentPaddingPx.left +
                        state.style.footerPaddingLeft * densityFactor,
                    rowRightPx = canvasWidthPx - contentPaddingPx.right -
                        state.style.footerPaddingRight * densityFactor,
                )
            }
        }

        if (topBarVisible) {
            // 顶避让取「忽略可见性」的固定栏高而非 safeDrawing：show(statusBars)
            // 的插图回调晚于重组一帧以上，可见性感知的 safeDrawing 在栏显示前
            // 读 0——顶栏会先画在屏幕顶端、栏高到达后再被顶下来（打开菜单的
            // 可见跳动）。getInsetsIgnoringVisibility 与状态栏显隐无关，顶栏
            // 一次定位；刘海顶取恒定的 displayCutout 与之取 max。画布全屏后
            // 外层不再消费插图，此处无条件自避让（取值见 [forcedStatusBarTop]）
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    // surface 先铺：开关开启期状态栏被强制显示（见
                    // statusBarHidden），实底从屏幕上缘垫在状态栏图标后方，
                    // 盖住其后透出的正文首行；随后的固定栏高避让把操作条
                    // 内容落在状态栏下方（图标不再落进状态栏区域不可操作）
                    .background(EInkTheme.colorScheme.surface)
                    .padding(top = forcedStatusBarTop())
            ) {
                // Column：顶栏与信息行纵向顺排（Box 子级会堆叠——信息行
                // 曾与顶栏重叠即此因），信息行贴顶栏下边缘
                Column {
                    ReaderTopBar(
                        state = state,
                        // 页面书签钮（v2 Task 9，设计 §4）：选中态 = 当前页快照
                        // bookmarkBadge；书签能力关闭（pageBookmarkEnabled =
                        // false）时整颗不渲染（契约 §3.3 降级语义）
                        bookmarkEnabled = pageBookmarkEnabled,
                        bookmarkBadge = state.page?.bookmarkBadge == true,
                        onOpenDetail = onOpenDetail,
                        onChangeSource = onChangeSource,
                        onRefresh = onRefresh,
                        onOpenCachePanel = onOpenCachePanel,
                        onToggleBookmark = onTogglePageBookmark,
                    )
                    // 书源信息行（「其它设置 → 显示书源信息」开启时）：左当前
                    // 章节名、右书源名；具备登录/付费能力时书源名可点开下拉
                    // （章节付费入口收敛于此，顶栏不再设付费图标）
                    if (state.sourceInfoBarEnabled && state.chapterTitle.isNotEmpty()) {
                        ReaderSourceInfoBar(
                            chapterTitle = state.chapterTitle,
                            sourceInfo = state.sourceInfo,
                            onOpenMenu = onOpenSourceMenu,
                        )
                    }
                }
            }
        }
        if (bottomBarVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = contentPaddingValues.calculateBottomPadding())
            ) {
                ReaderBottomBar(
                    state = state,
                    selectedPanel = selectedPanel,
                    onBarBack = onBarBack,
                    onOpenToc = onOpenToc,
                    onOpenPanel = onOpenPanel,
                )
            }
        }
    }
}

/**
 * 操作条锚定组合：选区/run 几何（selectionRuns 行内区间 → x + 行盒）→
 * 选区上方（放不下取下方）的 [ReaderSelectionActionBar]。选区操作条
 * （选区驱动）与点按标记操作条（[markingSelection] = run 派生选区）共用
 * 同一锚定机制——run 行内区间即字符索引，派生选区天然落在命中行盒上。
 * 锚定几何缺失（页快照与选区行下标错位、页翻动在途）时不展示，不做错位
 * 操作条。
 */
@Composable
private fun AnchoredSelectionActionBar(
    page: ReaderPageSnapshot,
    selection: ReaderSelectionUi,
    measureTitle: (String) -> Float,
    measureContent: (String) -> Float,
    canvasWidthPx: Int,
    actions: List<ReaderMarkingAction>,
    onAction: (ReaderMarkingAction) -> Unit,
) {
    val runs = selectionRuns(page, selection, measureTitle, measureContent)
    val anchors = handleAnchors(runs) ?: return
    ReaderSelectionActionBar(
        anchorLeft = anchors.first.x,
        anchorTop = anchors.first.top,
        anchorRight = anchors.second.x,
        anchorBottom = runs.last().bottom,
        canvasWidth = canvasWidthPx.toFloat(),
        actions = actions,
        onAction = onAction,
    )
}

/**
 * 「隐藏状态栏」开启期的固定顶避让高度：菜单展开期状态栏被强制显示，
 * 可见性感知的 safeDrawing 在栏显示前读 0（定位跳动），故取与显隐无关
 * 的 getInsetsIgnoringVisibility；刘海顶取恒定的 displayCutout 与之取
 * max。顶栏装载与进度面板覆盖层避让共用本值；画布全屏后（避让并入
 * 排版 contentPadding）顶栏无条件自避让本值。
 */
@Composable
private fun forcedStatusBarTop(): Dp {
    val topBarView = LocalView.current
    val density = LocalDensity.current
    val forcedStatusBarTopPx = remember(topBarView) {
        ViewCompat.getRootWindowInsets(topBarView)
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
            ?.top ?: 0
    }
    return maxOf(
        WindowInsets.displayCutout.only(WindowInsetsSides.Top)
            .asPaddingValues().calculateTopPadding(),
        with(density) { forcedStatusBarTopPx.toDp() },
    )
}

/**
 * 页眉：内容遵从完整模式槽位配置（uiState.tipSlots，旧宿主回落：时间
 * 左/电量右），中槽居中、左槽在 barrier 处省略、中/右槽只在整行宽度处
 * 省略（镜像宿主三槽约束，见 [drawTipRow]）。绘制参数与宿主同源同规则：
 * 配置字号/字体（端口解析链
 * [io.legado.app.eink.contract.ReaderEngine.headerFooterTypefaces]）、
 * 上下边距、分割线（showHeaderLine：0.5dp 画在条带最底缘、贴正文侧）、
 * 几何基线（文字顶贴上边距，includeFontPadding=false 口径）——经
 * [ReaderTipRowGeometry] 镜像宿主 ReaderTipRowLayout，与屏保同一份，
 * 两端条带像素级一致。左右行缘 [rowLeftPx]/[rowRightPx] 由调用方并入
 * 内容边距与左右边距。
 */
@Composable
private fun ReaderHeader(
    state: ReaderUiState,
    extentPx: Float,
    rowLeftPx: Float,
    rowRightPx: Float,
) {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val dividerColor = EInkTheme.colorScheme.outline.toArgb()
    val tipColor = EInkTheme.colorScheme.onSurfaceVariant.toArgb()
    val tipTypefaces = EInkEngineRegistry.readerEngine.headerFooterTypefaces()
    val tipTypeface = tipTypefaces.header
    val batteryOutline = remember(context) {
        AppCompatResources.getDrawable(context, R.drawable.eink_ic_battery)?.constantState
    }
    val style = state.style
    val dividerExtent =
        if (style.headerDivider == true) ReaderTipRowGeometry.DIVIDER_THICKNESS_DP * density else 0f
    val paddingTopPx = style.headerPaddingTop * density
    val paddingBottomPx = style.headerPaddingBottom * density
    val availablePx = (extentPx - paddingTopPx - paddingBottomPx - dividerExtent)
        .coerceAtLeast(1f)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val native = drawContext.canvas.nativeCanvas
        val paint = tipRowPaint(
            typeface = tipTypeface,
            configuredSizeSp = style.headerSize,
            configuredSizePx = tipTypefaces.headerSizePx,
            availablePx = availablePx,
            density = density,
            colorArgb = tipColor,
        )
        val metrics = paint.fontMetrics
        val baseline = ReaderTipRowGeometry.headerBaseline(paddingTopPx, metrics.ascent)
        drawTipRow(
            canvas = native,
            paint = paint,
            canvasWidthPx = size.width,
            rowLeftPx = rowLeftPx,
            rowRightPx = rowRightPx,
            baselineY = baseline,
            leftSlot = state.headerLeftSlot,
            middleSlot = state.headerMiddleSlot,
            rightSlot = state.headerRightSlot,
            density = density,
            batteryOutline = batteryOutline,
            // 书签折角显示时隐藏页眉右上角内容；右槽宽度仍占位，
            // 左/中槽的位置不随翻页在有、无书签页面间跳动
            suppressRightSlotDraw = state.page?.bookmarkBadge == true,
        )
        if (style.headerDivider == true) {
            val dividerY = ReaderTipRowGeometry.extent(
                paddingTopPx = paddingTopPx,
                fontTopPx = metrics.ascent,
                fontBottomPx = metrics.descent,
                paddingBottomPx = paddingBottomPx,
            )
            drawTipDivider(
                canvas = native,
                leftPx = rowLeftPx,
                rightPx = rowRightPx,
                yPx = dividerY,
                thicknessPx = dividerExtent,
                colorArgb = dividerColor,
            )
        }
    }
}

/**
 * 页脚：内容遵从完整模式槽位配置（uiState.tipSlots，旧宿主回落：章节
 * 标题左/页数及进度右），三槽省略语义同 [drawTipRow]；绘制参数与宿主
 * 同源（配置字号：applyHeaderStyle 跟随页眉档在宿主桥解析、字体、上下
 * 边距、文字底贴下边距的基线、分割线贴正文侧画在条带顶缘）。自动翻页
 * 进度条是模块自有 2dp 装饰，画在分割线之下、**不占文字预算**（宿主
 * extent 无此项，扣减会让字号与宿主不一致）。左右行缘由调用方并入
 * 内容边距。
 */
@Composable
private fun ReaderFooter(
    state: ReaderUiState,
    extentPx: Float,
    rowLeftPx: Float,
    rowRightPx: Float,
) {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val dividerColor = EInkTheme.colorScheme.outline.toArgb()
    val tipColor = EInkTheme.colorScheme.onSurfaceVariant.toArgb()
    val barColor = EInkTheme.colorScheme.primary
    val tipTypefaces = EInkEngineRegistry.readerEngine.headerFooterTypefaces()
    val tipTypeface = tipTypefaces.footer
    val batteryOutline = remember(context) {
        AppCompatResources.getDrawable(context, R.drawable.eink_ic_battery)?.constantState
    }
    val style = state.style
    val dividerExtent =
        if (style.footerDivider == true) ReaderTipRowGeometry.DIVIDER_THICKNESS_DP * density else 0f
    val progressHeightPx = 2f * density
    val paddingTopPx = style.footerPaddingTop * density
    val paddingBottomPx = style.footerPaddingBottom * density
    Canvas(modifier = Modifier.fillMaxSize()) {
        val native = drawContext.canvas.nativeCanvas
        val bandHeightPx = size.height
        val availablePx =
            (bandHeightPx - paddingTopPx - paddingBottomPx - dividerExtent)
                .coerceAtLeast(1f)
        val paint = tipRowPaint(
            typeface = tipTypeface,
            configuredSizeSp = style.footerSize,
            configuredSizePx = tipTypefaces.footerSizePx,
            availablePx = availablePx,
            density = density,
            colorArgb = tipColor,
        )
        val metrics = paint.fontMetrics
        if (style.footerDivider == true) {
            drawTipDivider(
                canvas = native,
                leftPx = rowLeftPx,
                rightPx = rowRightPx,
                yPx = 0f,
                thicknessPx = dividerExtent,
                colorArgb = dividerColor,
            )
        }
        if (state.autoPlay) {
            // 进度条：分割线之下 2dp，按时间进度从左到右以主色填充
            // （未运行不绘制、不占高度预算——与背景融合不可见）
            drawRect(
                color = barColor,
                topLeft = Offset(0f, dividerExtent),
                size = Size(
                    size.width * state.autoPlayProgress.coerceIn(0f, 1f),
                    progressHeightPx,
                ),
            )
        }
        val baseline = ReaderTipRowGeometry.footerBaseline(
            bandHeightPx = bandHeightPx,
            paddingBottomPx = paddingBottomPx,
            fontBottomPx = metrics.descent,
        )
        drawTipRow(
            canvas = native,
            paint = paint,
            canvasWidthPx = size.width,
            rowLeftPx = rowLeftPx,
            rowRightPx = rowRightPx,
            baselineY = baseline,
            leftSlot = state.footerLeftSlot,
            middleSlot = state.footerMiddleSlot,
            rightSlot = state.footerRightSlot,
            density = density,
            batteryOutline = batteryOutline,
        )
    }
}

/**
 * 渲染字体的行需求比：每 1px 字号对应的 (bottom − top)——BoringLayout
 * 与 StaticLayout 的自然行高口径（含 fontPadding 语义），比宿主 extent
 * 的 (descent − ascent) 更保守，钳制取大口径不会裁字形。测量失败返回 0
 * （调用侧视为不可钳制，保持请求字号）。
 */
internal fun android.graphics.Typeface.fontLineRequirementRatio(): Float = runCatching {
    val probe = Paint().apply {
        typeface = this@fontLineRequirementRatio
        textSize = 100f
    }
    (probe.fontMetrics.bottom - probe.fontMetrics.top) / 100f
}.getOrDefault(0f)

/**
 * 页眉/页脚字号按渲染字体行需求钳制：行盒高度锚定条带可用高度（宿主预留 −
 * 模块装饰 − 配置边距），渲染字体（"系统默认"回落正文字体）行需求可超过
 * 宿主度量字体的预留（外加 2dp 进度条透支），不钳制时单行文字下缘被裁。
 * 钳制后 行需求 ≤ 可用高度；预算内的字体不受影响。
 */
internal fun clampTipFontSizeToAvailablePx(
    requestedFontSizePx: Float,
    availablePx: Float,
    fontLineRequirementRatio: Float?,
): Float {
    if (availablePx <= 0f) return requestedFontSizePx
    val ratio = fontLineRequirementRatio ?: return requestedFontSizePx
    if (ratio <= 0f) return requestedFontSizePx
    return minOf(requestedFontSizePx, availablePx / ratio)
}

/**
 * 配置字号换算为像素锚定的 Compose 字号：配置值按 dp 解释，再换算回
 * 当前 density 下的 sp。这样实际绘制像素不随应用内 fontScale 放大，
 * 与宿主按像素预留的页眉/页脚条带一致。
 */
internal fun configuredTipFontSizeSp(configuredSizeSp: Int, density: Density): TextUnit =
    with(density) { configuredSizeSp.dp.toSp() }

@Composable
private fun ErrorView(
    message: String,
    tipFontSize: TextUnit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 正文区错误文案随正文字号（宿主把获取失败等消息当正文排版），
        // 重试/返回是操作按钮，保持设计系统默认字号
        EInkText(
            text = "加载失败",
            fontSize = tipFontSize,
        )
        EInkText(
            text = message,
            fontSize = tipFontSize,
            color = EInkTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Row(modifier = Modifier.padding(top = 16.dp)) {
            Box(
                modifier = Modifier
                    .einkClickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                EInkText(text = "重试", color = EInkTheme.colorScheme.onSurface)
            }
            Box(
                modifier = Modifier
                    .einkClickable(role = Role.Button, onClick = onBack)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                EInkText(text = "返回", color = EInkTheme.colorScheme.onSurface)
            }
        }
    }
}
