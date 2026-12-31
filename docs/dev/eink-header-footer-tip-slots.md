# 墨水屏页眉页脚信息槽位遵从完整模式配置

日期：2026-11-16（2026-12-16 更新：视觉槽位与字号一致性；2027-01-01 更新：经典电池移除、
自定义模板的三个图形占位符 `{Battery}` / `{BatteryInside}` / `{BatteryIcon}` 内嵌绘制）
状态：已实现；真机复核待做
范围：eink-lib 契约与渲染 + 宿主桥（`ReaderEngineImpl`、槽位解析器抽取）

## 1. 背景与目标

完整模式的页眉/页脚内容可配置：页眉/页脚各有 左/中/右 三槽（`ReadBookConfig.tipHeaderLeft/Middle/Right`、`tipFooterLeft/Middle/Right`），每槽取 `ReadTipType` 的类型（时间、电量文本/图形、页数、进度、章节标题、书名、自定义模板、整书页数、箭头等），在阅读排版面板「自定义信息」配置。

墨水屏模式目标：用户在完整模式配置槽位内容，墨水屏遵从配置渲染（含中槽），且**文本、视觉图形、字号与几何与完整模式一致**。早期版本只传最终文本并做文本化降级（电量图形 → `NN%`、时间+图形电量 → `HH:mm NN%`、箭头 → 纯标题），会与完整模式的电池图标/箭头不一致；本更新已去掉该降级。

## 2. 已遵从的项目

- 可见性：`headerMode`（0 随状态栏/1 显示/2 隐藏）、`footerMode`（0 显示/1 隐藏）——桥 `ReaderEngineImpl.headerFooterVisibility()` 与 extent 工厂 `LegacyReaderPageDecorationFactory.header/footerExtentPx()` 按配置解析（不可见时 extent=0，分页不留带）。
- 内容：完整模式六槽配置经共享解析器产出每槽 `(text, visual, batteryPercent)`；同型多槽只取首个、空文本文本槽不绘制。
- 整书页数（`tipWholeBookPage` / `tipWholeBookPageAndProgress` / 自定义模板的 `{FullPageIndex}`、`{FullPageSize}`）：槽位文本读 `ReadBook.getWholeBookPageState`，两模式共用同一份估算协调器。估算的发起由 `ReaderChapterPager.syncPaginationEnvironment()` 承担——视口被接受与样式变更时，先把生效的分页输入发布为 ReadBook 分页环境、再请求估算，同完整模式 `ReadBookController` 的两处触发点。缺这一步时墨水屏冷启动估算永不发起（请求在分页环境为空时静默返回），槽位恒显「全文 - / -」，要进过一次完整模式才恢复（2026-12-17 修复，回归测试 `ReaderChapterPagerWholeBookPageTest`）。
- 字体：`headerFooterTypefaces()` 跨桥宿主的 `Typeface` 解析结果。
- 字号：宿主按完整模式同款 `spToPx()`（与正文分页同口径，含字体缩放）解析出 `headerSizePx` / `footerSizePx`，随 `ReaderTipTypefaces` 跨桥；模块直接使用像素值，不再自行 sp × density。
- 上下边距、分割线、左右边距：与宿主同源（`ReaderTextStyle` / extent / 边框绘制）。
- 绘制几何：`ReaderTipRowGeometry` 与宿主 `ReaderTipRowLayout` 同式；三槽左 barrier 省略、中槽以整张画布中心居中、右槽右对齐，省略算法镜像宿主 `ellipsizeTipText`。
- `headerFooterTipSlots()` 默认返回 null → 旧宿主回落模块默认装配（时间左/电量图形右、章节标题左/页数进度右）。

## 3. 解析与契约

### 3.1 宿主共享解析器（`ReaderTipSlotResolver`）

- `resolveSlot(type, context, customTemplate)` 返回 `ResolvedTipSlot(text, visual, batteryPercent, inlineGraphics)`：
  - 电量图形：`tipBattery` → `BATTERY_OUTER`（空文本）、`tipBatteryInside` → `BATTERY_INNER`（空文本）、`tipBatteryIcon` → `BATTERY_ICON`（空文本）；
  - `tipTimeBattery` → 时间文本 + `BATTERY_INNER`；
  - 箭头 2 种 → 章节标题 + `ARROW`；
  - 自定义模板：`ReaderTipValueFormatter.formatCustom` 单遍扫描代入占位符；`{Battery}`（电量）、
    `{BatteryInside}`（电量内显）、`{BatteryIcon}`（仅电量图标）不产生文字，各记为
    `inlineGraphics` 的一项 `ReaderTipInlineGraphic(at, style)`（文案里的落点 + 样式，按落点升序），
    槽位按「文本片 / 图形电池」原子序列绘制（两端各自的 `ReaderTipInlineLayout` 负责测宽、
    省略与排布，「电量」样式的宽度含外侧数字）；只有图形的模板文案为空也绘制；
  - 其余文本型走 `ReaderTipValueFormatter`，空文本返回 null。
- `resolveBand(context, slots)` 返回固定 3 项（左/中/右，null = 不绘制）：同（类型+模板）多槽只取首个、其余 null。
- 完整模式装饰工厂与 E-Ink 桥都调用该解析器，取值规则单一实现；解析器有独立单测看护（`ReaderTipSlotResolverTest` / `ReaderTipSlotResolverContextTest`）。
- 经典电池（原 `tipBatteryClassic` / `tipTimeBatteryClassic`，取值 15 / 16）已于 2027-01-01 从宿主与墨水屏
  移除（无人使用）：选项表、`read_tip` 文案、`ReaderTipVisual.BATTERY_CLASSIC` 与其 `number.ttf` 绘制
  一并删除；取值 15 / 16 不再复用，旧配置里的残留按未知类型处理（槽位留空，完整模式下拉显示原数字）。
- 电量百分比的文本类型（`tipBatteryPercentage` / `tipTimeBatteryPercentage`）保持直通文本，不属于图形降级。

### 3.2 契约（eink-lib `contract/`）

- `ReaderTipVisual`：`TEXT / BATTERY_OUTER / BATTERY_INNER / BATTERY_ICON / ARROW`（与宿主同构，逐项直通）。
- `ReaderTipSlot(text, visual, batteryPercent, inlineGraphics)`；`ReaderTipSlots(headerLeft..footerRight: ReaderTipSlot?)`；
  图形落点 `ReaderTipInlineGraphic(at, visual)`。
- `ReaderEngine.headerFooterTipSlots()` 默认 null。旧的文本通道 `headerFooterTipTexts` / `ReaderTipSlotTexts` 已移除。
- `ReaderTipTypefaces` 增加 `headerSizePx` / `footerSizePx`（宿主有效像素号）。

## 4. 模块渲染

- VM：`updateTipInfo()` 拉取 `headerFooterTipSlots()` 写入 `uiState.tipSlots`；旧宿主 null 时渲染回落默认装配（页眉右槽为 `BATTERY_OUTER` 图形，不再显示纯文本 `NN%`）。
- `ReaderHeader` / `ReaderFooter`：用 `ReaderTipSlot` 调 `drawTipRow`；电池轮廓矢量 `eink_ic_battery` 为宿主 `ic_battery` 的同形副本（模块内自持，不带主题 attr），绘制几何/透明度与宿主 `drawVisualTip`/`drawBatteryGlyph` 同式。自定义模板的内嵌图形（`inlineGraphics` 非空）按原子序列画：文本片 `drawText`、图形复用 `drawBatteryGlyph`（三种样式与「电量 / 电量内显 / 仅电量图标」槽同款，「电量」另在外侧画数字），图标 28dp、与相邻原子留 4dp；整槽像图形槽一样按宽度定位，省略腾出的宽度按对齐方向收回。
- 字号：`tipRowPaint` 优先使用跨桥的 `headerSizePx` / `footerSizePx`；仅旧宿主 null 时回落 `sp × density`。
- 分割线：0.5dp，页眉贴条带底缘、页脚贴条带顶缘。
- 屏保：复用同一 `drawTipRow` / `tipRowPaint` / 几何（含字号跨桥），内容保持锁屏锁定——页眉=书名、页脚=章节标题+页数进度（`pageAndTotal`），不消费用户六槽配置。

## 5. 不在本次范围

- 宿主 tip 颜色（`resolvedTipHeader/FooterColor`、`tipDividerColor`）跨桥——维持模块主题色（墨水屏黑白立场）。
- 屏保页眉页脚改为消费用户槽位配置——按锁屏静态内容设计，保持现状。
- `assets/font/number.ttf`：经典电池移除后主代码不再引用，暂留给 `LoadCustomFontTest` 当真实字体夹具。

## 6. 测试策略

- 宿主：槽位解析逐类型锚定视觉类型/文本/电量、自定义模板的图标位置、同型多槽去重、空槽、完整模式工厂回归；内嵌图标排版几何（`ReaderTipInlineLayoutTest`）。
- 模块：槽位流灌 uiState、旧宿主回落、三槽 barrier（含「中槽以整画布中心计」）、几何与字号公式。
- 真机：默认配置与自定义槽位（电池图形、时间+电池、箭头、中槽、长文本省略、横屏刘海、fontScale ≠ 1）与完整模式目验对比。
