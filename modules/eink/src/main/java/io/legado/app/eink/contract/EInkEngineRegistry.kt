package io.legado.app.eink.contract

import io.legado.app.eink.app.EInkKeyEventHub
import io.legado.app.eink.app.EInkWheelHub
import io.legado.app.eink.contract.EInkEngineRegistry.install
import io.legado.app.eink.contract.EInkEngineRegistry.keyEventHub
import io.legado.app.eink.designsystem.control.EInkModalPresence
import io.legado.app.eink.platform.IReaderEpdcPageTurnEffect

/**
 * E-Ink 引擎端口注册表（service locator）。
 *
 * :modules:eink 内的全部 ViewModel 经此获取宿主提供的引擎能力端口，
 * 模块本身不依赖任何引擎类型 —— 这是「模块可整体嵌入任意 legado 系
 * 上游」的关键。
 *
 * 装配与取用时序：
 * ```text
 * 宿主入口 attachBaseContext
 *    └─ onInstallEngines() ──► 宿主 bridge（如 EInkBridge.install()）
 *                                └─ install(8 个必填端口实现 + 可选 appUpdateEngine / marksEngine / bookshelfGroupEngine / backupSyncEngine / pageTurnEffectEngine / bookSourceEngine)
 *                                      └─ 静态注册表整体替换（last-wins）
 *                                             │ keyEventHub/wheelHub 一并重建
 *                                             ▼
 * 模块侧任意取用（VM 构造 / Screen 组合 / 入口模板）
 *    EInkEngineRegistry.readerEngine / globalSettings / tocEngine / …
 *    └─ 已注册 ──► 返回端口实现
 *    └─ 未注册 ──► IllegalStateException（指名缺失端口与修复入口）
 * ```
 *
 * 不选择逐 ViewModel 注入 Factory 的原因：E-Ink 导航控制器
 * （EInkNavController）使用默认 AndroidViewModelFactory 构造 VM，
 * 逐屏改注入管道侵入性大于收益；注册表在单 Activity 架构下由
 * 入口模板生命周期兜底（VM 组合必然晚于 Activity onCreate）。
 *
 * 失败模式：端口未注册即被访问时，getter 抛出的
 * IllegalStateException 会指名缺失的端口与修复入口 —— 而非 lateinit
 * 的裸字段崩溃栈。install 允许重复调用（同进程内入口 Activity 重入，
 * 静态注册表仍在），语义为整体替换（last-wins）；每次进入 E-Ink
 * 重新装配同时承担宿主设置快照对齐（[keyEventHub]/[wheelHub] 亦随之重置），
 * 装配模板见 app 侧 EInkBridge.install。
 *
 * 移植到新上游时：模块树原样复制，仅重写宿主侧 bridge/ 下的端口实现
 * 并在入口子类的 onInstallEngines 钩子中调用 [install]
 * （见同目录 EINK-PORTING.md 移植手册）。
 */
object EInkEngineRegistry {

    private var _globalSettings: GlobalSettings? = null
    private var _bookshelfEngine: BookshelfEngine? = null
    private var _searchEngine: SearchEngine? = null
    private var _tocEngine: TocEngine? = null
    private var _bookDetailEngine: BookDetailEngine? = null
    private var _changeSourceEngine: ChangeSourceEngine? = null
    private var _coverEngine: CoverEngine? = null
    private var _readerEngine: ReaderEngine? = null
    private var _appUpdateEngine: AppUpdateEngine? = null
    private var _marksEngine: MarksEngine? = null
    private var _bookshelfGroupEngine: BookshelfGroupEngine? = null
    private var _backupSyncEngine: BackupSyncEngine? = null
    private var _pageTurnEffectEngine: PageTurnEffectEngine? = null
    private var _bookSourceEngine: BookSourceEngine? = null

    /** 模块自有的按键枢纽（非宿主端口）：每次 install 重置，丢弃陈旧 handler。 */
    private var _keyEventHub = EInkKeyEventHub()

    /** 模块自有的滚轮枢纽（非宿主端口）：每次 install 重置，丢弃陈旧 handler。 */
    private var _wheelHub = EInkWheelHub()

    /** 全局设置端口（多屏与「我的」页读写全部设置项）。 */
    val globalSettings: GlobalSettings
        get() = require(_globalSettings, "GlobalSettings")

    /** 书架端口（书架流、目录批量刷新、预缓存联动、启动清理）。 */
    val bookshelfEngine: BookshelfEngine
        get() = require(_bookshelfEngine, "BookshelfEngine")

    /** 搜索端口（搜索历史 + 多书源搜索会话）。 */
    val searchEngine: SearchEngine
        get() = require(_searchEngine, "SearchEngine")

    /** 目录端口（目录页数据、联网拉取、进度写回）。 */
    val tocEngine: TocEngine
        get() = require(_tocEngine, "TocEngine")

    /** 详情端口（查找链、目录预取、书架操作）。 */
    val bookDetailEngine: BookDetailEngine
        get() = require(_bookDetailEngine, "BookDetailEngine")

    /** 换源端口（跨源搜索与换源迁移）。 */
    val changeSourceEngine: ChangeSourceEngine
        get() = require(_changeSourceEngine, "ChangeSourceEngine")

    /** 封面端口（宿主图片请求策略的唯一出口）。 */
    val coverEngine: CoverEngine
        get() = require(_coverEngine, "CoverEngine")

    /** 阅读端口（会话状态机 + 排版引擎转发面）。 */
    val readerEngine: ReaderEngine
        get() = require(_readerEngine, "ReaderEngine")

    /**
     * 应用更新端口——三个可选端口之一（其余为 [marksEngine] /
     * [bookshelfGroupEngine]）：未注册 = 宿主无 app 级
     * 更新能力（companion 宿主的合法状态），「我的」页检查更新入口随之
     * 不渲染，不参与 install 必填校验。
     */
    val appUpdateEngine: AppUpdateEngine?
        get() = _appUpdateEngine

    /**
     * 书签/笔记端口——**可选**端口：未注册 = 宿主无书签/笔记能力，
     * 阅读内批注/书签入口与目录页书签/笔记 Tab 一起降级，见 [MarksEngine]
     * 接口 KDoc，不参与 install 必填校验。
     */
    val marksEngine: MarksEngine?
        get() = _marksEngine

    /**
     * 书架分组端口——**可选**端口：未注册 = 宿主无分组浏览能力，
     * 书架选择器不渲染（书架维持全量平铺），不参与 install 必填校验。
     */
    val bookshelfGroupEngine: BookshelfGroupEngine?
        get() = _bookshelfGroupEngine

    /**
     * 云端备份端口——**可选**端口：未注册 = 宿主无云端备份能力
     * （companion 宿主的合法状态），启动「发现新备份」检查静默跳过，
     * 不参与 install 必填校验。
     */
    val backupSyncEngine: BackupSyncEngine?
        get() = _backupSyncEngine

    /**
     * 硬件翻页波纹端口——**可选**端口：install 缺省装配模块内置掌阅实现
     * [IReaderEpdcPageTurnEffect]（设备能力自门控，非掌阅固件 supported=
     * false，档位行不渲染、翻页不触发效果）；显式传 null = 关闭，其它
     * 固件宿主传自实现，见 [PageTurnEffectEngine] 接口 KDoc。
     */
    val pageTurnEffectEngine: PageTurnEffectEngine?
        get() = _pageTurnEffectEngine

    /**
     * 书源管理端口——**可选**端口：未注册 = 宿主无书源管理能力，
     * 「我的 → 书源管理」入口不渲染，不参与 install 必填校验，
     * 见 [BookSourceEngine] 接口 KDoc。
     */
    val bookSourceEngine: BookSourceEngine?
        get() = _bookSourceEngine

    /** 模块自有按键枢纽（入口基类分发、阅读页注册处理器；恒可用）。 */
    val keyEventHub: EInkKeyEventHub
        get() = _keyEventHub

    /** 模块自有滚轮枢纽（入口基类分发、分页区注册处理器；恒可用）。 */
    val wheelHub: EInkWheelHub
        get() = _wheelHub

    /**
     * 模块自有的页内模态在场登记（非宿主端口）：入口 setContent 经
     * [io.legado.app.eink.designsystem.control.LocalEInkModalPresence] 下发给
     * DS，按键枢纽在事件时读 [EInkModalPresence.isPresent]。与两个枢纽
     * 不同，**不随 [install] 重置**——登记的生命周期归组合（弹框/面板
     * 进入与离开组合时成对增减），不归引擎装配；重置会让在场弹框从计数
     * 里消失。
     */
    val modalPresence = EInkModalPresence()

    /**
     * 注册全部引擎端口实现。由模块入口模板 [EInkHostActivity]
     * 在 attachBaseContext（宿主 onInstallEngines 钩子）调用，必须早于任何
     * E-Ink Composable 组合（VM 构造）。重复调用为整体替换。
     *
     * 升级提示：整体替换不保留上次装配的可选端口——宿主升级模块后，
     * install 新增的可选端口参数默认 null，须在装配点显式传入，否则
     * 对应 UI 入口静默消失（无报错）。例外：[pageTurnEffectEngine]
     * 0.8.4 起缺省装配内置掌阅实现，宿主不传不会因升级静默丢失（显式
     * 传 null 的关闭宿主除外）。
     *
     * @param globalSettings 全局设置视图实现。
     * @param bookshelfEngine 书架端口实现。
     * @param searchEngine 搜索端口实现。
     * @param tocEngine 目录端口实现。
     * @param bookDetailEngine 详情端口实现。
     * @param changeSourceEngine 换源端口实现。
     * @param coverEngine 封面端口实现。
     * @param readerEngine 阅读端口实现。
     * @param appUpdateEngine 应用更新端口实现（可选，默认 null：
     *   宿主无更新能力时不传，「我的」页入口不渲染）。
     * @param marksEngine 书签/笔记端口实现（可选，默认 null：
     *   宿主无书签/笔记能力时不传，阅读内批注/书签入口与目录页书签/
     *   笔记 Tab 一起降级，见接口 KDoc）。
     * @param bookshelfGroupEngine 书架分组端口实现（可选，默认 null：
     *   宿主无分组浏览能力时不传，书架选择器不渲染）。
     * @param backupSyncEngine 云端备份端口实现（可选，默认 null：
     *   宿主无备份能力时不传，启动「发现云端新备份」检查静默跳过）。
     * @param pageTurnEffectEngine 硬件翻页波纹端口实现（可选，**默认
     *   [IReaderEpdcPageTurnEffect]**——掌阅固件设备能力自门控，宿主
     *   无需任何 bridge 代码；显式传 null = 关闭（档位行不渲染），其它
     *   固件宿主传自实现）。
     * @param bookSourceEngine 书源管理端口实现（可选，默认 null：宿主
     *   无书源管理能力时不传，「我的 → 书源管理」入口不渲染）。
     */
    fun install(
        globalSettings: GlobalSettings,
        bookshelfEngine: BookshelfEngine,
        searchEngine: SearchEngine,
        tocEngine: TocEngine,
        bookDetailEngine: BookDetailEngine,
        changeSourceEngine: ChangeSourceEngine,
        coverEngine: CoverEngine,
        readerEngine: ReaderEngine,
        appUpdateEngine: AppUpdateEngine? = null,
        marksEngine: MarksEngine? = null,
        bookshelfGroupEngine: BookshelfGroupEngine? = null,
        backupSyncEngine: BackupSyncEngine? = null,
        pageTurnEffectEngine: PageTurnEffectEngine? = IReaderEpdcPageTurnEffect,
        bookSourceEngine: BookSourceEngine? = null,
    ) {
        _globalSettings = globalSettings
        _bookshelfEngine = bookshelfEngine
        _searchEngine = searchEngine
        _tocEngine = tocEngine
        _bookDetailEngine = bookDetailEngine
        _changeSourceEngine = changeSourceEngine
        _coverEngine = coverEngine
        _readerEngine = readerEngine
        _appUpdateEngine = appUpdateEngine
        _marksEngine = marksEngine
        _bookshelfGroupEngine = bookshelfGroupEngine
        _backupSyncEngine = backupSyncEngine
        _pageTurnEffectEngine = pageTurnEffectEngine
        _bookSourceEngine = bookSourceEngine
        _keyEventHub = EInkKeyEventHub()
        _wheelHub = EInkWheelHub()
    }

    /**
     * 未初始化端口的统一报错。
     *
     * @param value 端口实现（null = 未注册）。
     * @param port 端口名（写进错误信息，指名修复入口）。
     */
    private fun <T : Any> require(value: T?, port: String): T =
        checkNotNull(value) {
            ":modules:eink 引擎端口未注册：$port。宿主入口需先调用 EInkEngineRegistry.install(...) 完成装配（见 contract/EINK-PORTING.md 移植手册）"
        }
}
