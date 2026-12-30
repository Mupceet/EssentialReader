package io.legado.app.eink.contract

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import io.legado.app.eink.app.EInkApp
import io.legado.app.eink.designsystem.control.LocalEInkModalPresence
import io.legado.app.eink.designsystem.theme.EInkTheme
import io.legado.app.eink.feature.bookshelf.FIRST_SCREEN_COVER_WAIT_MS
import io.legado.app.eink.feature.bookshelf.markFirstScreenCoversReady
import io.legado.app.eink.feature.bookshelf.prewarmFirstScreenCovers
import io.legado.app.eink.platform.IReaderEpdcPageTurnEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * E-Ink 单 Activity 入口模板基类——宿主差异的全部剩余面 = 两个抽象钩子
 * （[onInstallEngines] 与 [onExitToFullMode]）加一个可选字体钩子
 * （[uiFontFamily]，默认跟随平台默认字体）。
 *
 * 基类为 [AppCompatActivity]（而非最小面 [androidx.activity.ComponentActivity]）：
 * 宿主经端口（如 [EInkEngineRegistry.readerEngine] 的图片动作分派）弹
 * DialogFragment 层（段评半屏 WebView 等）需要 Fragment 事务宿主——入口
 * 即宿主 UI 弹层的唯一 Activity 宿主。模块自身仍不组合任何 Fragment/
 * Material3 界面；宿主子类的主题须为 AppCompat 系（Material3 主题天然满足）。
 *
 * 遵循 E-Ink Design System 规范 §54: 推荐单 Activity 架构，所有 E-Ink
 * 屏幕通过 Compose 状态路由（[EInkApp]）管理。
 *
 * 典型启动与退出流程：
 * ```text
 * attachBaseContext
 *  ├─ onInstallEngines()        ← 宿主钩子①：注册全部端口进 Registry
 *  └─ fontScale 包装            ← GlobalSettings 同步读 → Configuration Context
 * onCreate
 *  ├─ 启动清理                  ← IO 协程：deleteBooksNotInBookshelf()
 *  ├─ 直达最近阅读解析          ← defaultToRead 开启时 lastReadBookUrl()
 *  ├─ 首屏封面预热              ← IO 协程：第一页封面进内存缓存（与组合并行）
 *  └─ setContent ─► EInkTheme(深浅 State, uiFontFamily()) { EInkRoot }
 *                        └─ EInkApp 初始栈：[书架] 或 [书架, 阅读页]
 *
 * 系统按键 ─► dispatchKeyEvent ─► keyEventHub.dispatch ─► 活跃屏幕处理器
 *                                   └─ 未消费 ─► 默认分发（Compose 树 → 系统）
 * 「退出到完整模式」─► onExitToFullMode(context)   ← 宿主钩子②
 * ```
 *
 * 基类用 final 生命周期方法编排三条顺序约束，宿主无法破坏：
 *  - [onInstallEngines] 在 attachBaseContext 首行调用（早于任何端口读取
 *    与任何 Compose 组合；此时 Activity 尚未 attach base context，
 *    实现不得使用本 Activity 的 resources/context）；
 *  - 应用内字体缩放在 attach 阶段经 GlobalSettings 端口同步读取并包装
 *    Configuration（写入方在其落盘中立即可见，recreate 入口后生效）；
 *  - 初始导航值（直达最近阅读）在组合外同步解析。
 *
 * 黑白主题完全跟随系统深浅色——不消费宿主主题模式设置、无配色钩子；
 * 唯一的主题入口是可选 UI 字体钩子 [uiFontFamily]（外观全局字体的注入点）。
 * 入口 Manifest 需声明 uiMode configChanges（不重建）；深浅切换由
 * [onConfigurationChanged] 以下发的 newConfig 推进深浅 State 驱动主题重组，
 * 不能依赖 LocalConfiguration——入口包装冻结了 resources 配置，
 * [isSystemInDarkTheme] 一类经它读取的链路随包装失效（见其 KDoc）。
 *
 * 根布局职责（纯 Foundation，无 Material3）:
 *  - Edge-to-Edge：窗口始终延伸到系统栏后方，系统栏避让由各界面自行用
 *    insets padding 完成（阅读界面自管，其余界面见 [EInkApp]）；
 *  - 铺设主题背景色（延伸到系统栏区域）；
 *  - 系统栏图标颜色跟随主题背景亮度（浅底黑图标 / 深底白图标）。
 */
abstract class EInkHostActivity : AppCompatActivity() {

    /**
     * 系统当前深浅色（true = 深色）。组合内读取驱动 [EInkTheme] 重组，
     * 由 [onConfigurationChanged] 以下发的 newConfig 推进——不读
     * `resources.configuration`：入口包装冻结了该配置（见其 KDoc）。
     */
    private val systemDarkTheme = mutableStateOf(false)

    /**
     * 系统当前深浅色快照，供宿主钩子读取（如退出完整模式前的网关深浅色
     * 补偿）。同样不要改读 `resources.configuration`：使用中切换系统
     * 深浅后它是旧值。
     */
    protected val isSystemDarkTheme: Boolean
        get() = systemDarkTheme.value

    /**
     * 宿主引擎装配：把各端口实现注册进 [EInkEngineRegistry]
     * （装配模板见本仓宿主侧 `eink/bridge/EInkBridge`）。
     *
     * 调用时机：attachBaseContext 首行——早于任何端口读取与任何
     * Composable 组合；此时本 Activity 尚未 attach base context，实现
     * **不得**使用本 Activity 的 resources/context。
     *
     * 重复调用语义：整体替换（last-wins）；每次进入 E-Ink 重新装配，
     * 同时承担宿主设置快照对齐（防跨模式往返陈旧值）。
     */
    protected abstract fun onInstallEngines()

    /**
     * 「退出到完整模式」出口（E-Ink 内由 [EInkApp] 的「我的」页触发）。
     *
     * 宿主实现通常：关闭入口分流开关（下次冷启动不再进入 E-Ink）并以
     * NEW_TASK + CLEAR_TASK 跳转完整模式入口——导入导出等管理功能在
     * 完整模式中完成。
     *
     * @param context 组合内取得的 Context（启动跳转用）。
     */
    protected abstract fun onExitToFullMode(context: Context)

    /**
     * E-Ink 界面全局 UI 字体（可选宿主钩子③，默认 null = 平台默认字体，
     * 即跟随系统字体替换）。
     *
     * 消费范围：[EInkTheme] 下全部 Compose 文字（排版系统 15 个样式统一
     * 挂载）；**不含** Canvas 直绘文本——无封面的文字占位封面与阅读页
     * 快照走各自字体链，不受本钩子影响。
     *
     * 在组合内调用：宿主可订阅自身状态流（如外观设置网关）实现换字
     * 实时重组生效，也可只读一次依赖入口 recreate 生效。加载自定义字体
     * 文件的开销由宿主自管（建议复用宿主既有缓存，避免逐组合重复加载）。
     *
     * **字重约束（覆写必读）**：返回族必须字重可解析——FontList 形态
     * （如 `FontFamily(Font(file = ...))`），**禁止** `FontFamily(typeface)`
     * 直接包装已加载的 android.graphics.Typeface。LoadedFontFamily 对
     * 所有字重请求原样返回该 Typeface（不进 Compose 字重合成路径），
     * 排版系统 12 个 FontWeight.Bold 样式（display/headline/title/label）
     * 会静默降为 Regular——界面标题整体丢失加粗，且模块侧无法从返回值
     * 探测或修复。正确形态下 Bold 请求经 Typeface.create 合成假粗，与
     * 平台默认字体的加粗渲染同机制（参照本仓 ui/theme/ThemeComponents.kt
     * 的 loadCustomFont；细节见 contract/EINK-PORTING.md §4）。
     */
    @Composable
    protected open fun uiFontFamily(): FontFamily? = null

    /**
     * 字体文件夹选择钩子（可选，非 Composable）：模块「切换字体文件夹」
     * 入口先经本钩子询问——宿主返回 **true** 表示接管本次选择（以自有
     * 文件选择 UI 实现，适用于无系统 DocumentsUI 的设备/固件：部分低版
     * 本及国产墨水屏 ROM 裁剪了 SAF 选择器，模块自带的 OpenDocumentTree
     * 无法弹出）。选择结果经 [onResult] 回传（主线程）：文件夹字符串
     * （content uri 或文件路径，取值域同 [io.legado.app.eink.contract.ReaderEngine.setFontFolder]，
     * 模块原样落库）；用户取消回传 null。返回 **false** = 不接管，模块
     * 回落自带 SAF 选择器（默认行为，md3 等宿主不受影响）。
     *
     * 接管方注意：回调引用跨 Activity 重建不保证存活（进程回收场景
     * 结果丢弃即可，用户重点一次）；重复进入时以最后一次回调为准。
     */
    open fun onPickFontFolder(onResult: (uriString: String?) -> Unit): Boolean = false

    /**
     * attach 期编排：先装配端口（必须早于下方 fontScale 的端口读取），
     * 再按 GlobalSettings.fontScaleSetting 包装字体缩放 Context。
     */
    final override fun attachBaseContext(newBase: Context) {
        // 端口装配必须早于下方经 GlobalSettings 的 fontScale 读取
        onInstallEngines()
        super.attachBaseContext(newBase.wrapEInkFontScale())
    }

    /**
     * 启动编排：edge-to-edge → 后台清理隐藏行 → 组合外解析直达阅读
     * 初始栈 → 进入组合（主题跟随系统深浅色）。
     */
    final override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 标准透明状态栏声明；个别墨水屏固件仍会铺底，阅读页书签
        // 折角另行按状态栏高度下移，不依赖这里的透明是否真正生效
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // 系统深浅 State 以入口时的实际配置初始化（首次渲染即正确，
        // 不等首次配置回调）
        systemDarkTheme.value = resolveEInkDarkTheme(resources.configuration.uiMode)
        // 清理未加书架的隐藏行（详情页预取、未加架阅读都会落这类行）
        lifecycleScope.launch(Dispatchers.IO) {
            EInkEngineRegistry.bookshelfEngine.deleteBooksNotInBookshelf()
        }
        // 直达最近阅读：开关开启时解析最近阅读书，以 [书架, 阅读页]
        // 初始栈启动（阅读页返回即书架）
        val lastReadBookUrl = if (EInkEngineRegistry.globalSettings.defaultToRead) {
            EInkEngineRegistry.bookshelfEngine.lastReadBookUrl()
        } else {
            null
        }
        // 直达阅读同样预取（书架点击路径见 EInkApp.onBookClick）：内容装载
        // 与首帧组合并行，阅读页 attach 时直接消费
        lastReadBookUrl?.let { EInkEngineRegistry.readerEngine.prefetchOpen(it) }
        // 首屏封面预热（对齐完整模式 BookshelfCoverPreloader 的启动期抢跑）。
        // 冷启动时序定案（真机 Neo 3 Ultra trace）：fire-and-forget 与首帧
        // 并行赛跑，弱 SoC 上 80 张解码 500ms+ 必输——首帧画文字占位、封面
        // 到位后整页二次重组（260ms 帧 + 一次整页刷新）。现在两段式：
        //  1. setContent **立即**调用，首帧组合骨架（顶栏/底栏/同几何空
        //     格子），点击图标即见界面，无白屏、不随设备性能退化；
        //  2. 预热串行跑在 IO，首页可见张数就绪置 [firstScreenCoversReady]，
        //     书架区一次性切条目（封面全在缓存，零异步到位）；
        //  3. 上限兜底：[FIRST_SCREEN_COVER_WAIT_MS] 到点无论封面齐否都切
        //     条目，未就绪的回退异步路径——无「等了白等」的悬崖。
        // 直达阅读时书架不首屏组合：预热仍并行抢跑（书架返回时命中），
        // 不走骨架门控
        if (lastReadBookUrl == null) {
            lifecycleScope.launch {
                val coversReady = withTimeoutOrNull(FIRST_SCREEN_COVER_WAIT_MS) {
                    withContext(Dispatchers.IO) { prewarmFirstScreenCovers(this@EInkHostActivity) }
                }
                if (coversReady == null) Log.d(TAG, "first-screen cover prewarm timed out")
                markFirstScreenCoversReady()
            }
        } else {
            lifecycleScope.launch(Dispatchers.IO) {
                prewarmFirstScreenCovers(this@EInkHostActivity)
            }
        }
        einkContent(lastReadBookUrl)
    }

    /** 入口组合内容（两条启动路径共用）。 */
    private fun einkContent(initialReaderBookUrl: String?) {
        setContent {
            // 模态在场登记的实例下发：DS 的弹框与自组面板经此登记，按键
            // 枢纽读同一实例（EInkEngineRegistry.modalPresence）
            CompositionLocalProvider(LocalEInkModalPresence provides EInkEngineRegistry.modalPresence) {
                EInkTheme(
                    darkTheme = systemDarkTheme.value,
                    fontFamily = uiFontFamily(),
                ) {
                    EInkRoot(
                        initialReaderBookUrl = initialReaderBookUrl,
                        exitToFullMode = ::onExitToFullMode,
                    )
                }
            }
        }
    }

    /**
     * 前台入口挂载（onStart/onStop 成对，主线程生命周期挂点）：为模块
     * 内置的掌阅 EPDC 水波纹实现提供旋转读数的窗口来源（见
     * [io.legado.app.eink.platform.IReaderEpdcPageTurnEffect]）；其它
     * 需要前台窗口的模块侧逻辑同源可挂。宿主子类 onStart 须调用
     * super（墨本主线入口即如此）。
     */
    override fun onStart() {
        super.onStart()
        IReaderEpdcPageTurnEffect.attachEntryActivity(this)
    }

    override fun onStop() {
        IReaderEpdcPageTurnEffect.detachEntryActivity(this)
        super.onStop()
    }

    /**
     * 旋转获取链路验证读数（调试）：入口 Manifest 声明
     * orientation|screenSize configChanges（旋转不重建）且入口包装冻结
     * resources.configuration——旋转正确性取决于 Display 实时查询，此处
     * 与 [onConfigurationChanged] 挂点读数供真机核对（不依赖 EPDC 能力，
     * 任何设备可触发；R8 release 剥离 Log，仅 debug/noR8 构建输出，
     * logcat 过滤 TAG「PageTurnRipple」）。
     */
    override fun onResume() {
        super.onResume()
        IReaderEpdcPageTurnEffect.debugLogRotation("onResume")
    }

    /**
     * 系统配置变化（uiMode 在 Manifest configChanges 中声明 → 不重建，
     * 由此处接收框架下发的 newConfig）。
     *
     * 深浅色为何显式推进 State 而不用 [isSystemInDarkTheme]/LocalConfiguration：
     * 入口在 attachBaseContext 经 createConfigurationContext 包装 Context
     * （应用内字体缩放），传入的全量 Configuration 被冻结，
     * resources/LocalConfiguration 不随后续系统配置切换更新——真机实证为
     * 「使用中切换系统深浅主题不生效，仅冷启动正确」。改由下发的
     * newConfig 驱动 [systemDarkTheme]，重组与系统实际深浅严格同步。
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        systemDarkTheme.value = resolveEInkDarkTheme(newConfig.uiMode)
        IReaderEpdcPageTurnEffect.debugLogRotation("onConfigurationChanged")
    }

    /**
     * 按键分发入口：翻页键（标准翻页键/音量键/自定义键）**先于 Compose 树**
     * 交给活跃屏幕的处理器（[io.legado.app.eink.app.EInkKeyEventHub]，见其
     * KDoc）。系统默认顺序是先分发给 View/Compose 树、树不消费才到
     * Activity.onKeyDown——带滚动容器的分页列表（书架等）会在 Compose 内部
     * 消费 PageUp/PageDown/方向键的按下，枢纽排在末端就永远收不到，表现为
     * 「阅读页能翻、书架不能翻」。
     *
     * 枢纽消费（true）则不再下传；未消费交回默认分发——返回键、输入框文字
     * 键、弹框内的方向导航（弹框在场时处理器不消费）照常。空格不是翻页键，
     * 输入框里敲空格不受影响。
     */
    final override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (EInkEngineRegistry.keyEventHub.dispatch(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * 通用运动事件（滚轮等）优先交给活跃屏幕的处理器
     * （[io.legado.app.eink.app.EInkWheelHub]，如滚轮翻页）；非竖直滚动
     * 或无人消费时交还系统默认行为。
     */
    final override fun onGenericMotionEvent(event: MotionEvent?): Boolean {
        if (event != null && EInkEngineRegistry.wheelHub.dispatch(event)) {
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    /**
     * 应用内字体缩放（语义对齐宿主完整模式的界面字体缩放）：设置值 ÷10，
     * 0.8~1.6 之外或未设置（null）时保持原 Context 跟随系统缩放。
     */
    private fun Context.wrapEInkFontScale(): Context {
        val setting = EInkEngineRegistry.globalSettings.fontScaleSetting ?: return this
        val config = Configuration(resources.configuration)
        config.fontScale = resolveEInkFontScale(setting, config.fontScale)
        return createConfigurationContext(config)
    }
}

/**
 * [EInkHostActivity] 的字体缩放纯函数。
 *
 * @param fontScaleSetting 原始设置值（÷10 为倍率，如 11 = 1.1 倍）。
 * @param systemFontScale 系统当前字体缩放（区间外回落值）。
 * @return 解析后的 fontScale：设置值有效取 `setting / 10f`，越界回落
 *   [systemFontScale]（不截断）。
 */
internal fun resolveEInkFontScale(fontScaleSetting: Int, systemFontScale: Float): Float =
    (fontScaleSetting / 10f).takeIf { it in 0.8f..1.6f } ?: systemFontScale

/**
 * [EInkHostActivity] 的系统深浅色纯函数。
 *
 * @param uiMode `Configuration.uiMode` 原值。
 * @return night 掩码位为 `UI_MODE_NIGHT_YES` 视为深色，其余
 *   （NO / UNDEFINED）一律视为浅色。
 */
internal fun resolveEInkDarkTheme(uiMode: Int): Boolean =
    (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

/**
 * 根布局：铺主题背景 + 系统栏图标外观随底色亮度切换 + 承载 [EInkApp]。
 */
@Composable
private fun EInkRoot(
    /** 直达最近阅读的 bookUrl（defaultToRead 关闭或无最近阅读为 null）。 */
    initialReaderBookUrl: String?,
    /** 宿主退出出口（透传基类抽象钩子）。 */
    exitToFullMode: (Context) -> Unit,
) {
    val scheme = EInkTheme.colorScheme

    // 系统栏图标外观随主题底色切换：亮底 → 深色图标；暗底 → 浅色图标
    val view = LocalView.current
    DisposableEffect(scheme.background) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            val isLightBackground = scheme.background.luminance() > 0.5f
            controller.isAppearanceLightStatusBars = isLightBackground
            controller.isAppearanceLightNavigationBars = isLightBackground
        }
        onDispose { }
    }

    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        EInkApp(
            initialReaderBookUrl = initialReaderBookUrl,
            onExitToFullMode = { exitToFullMode(context) },
        )
    }
}

private const val TAG = "EInkHostActivity"
