# designsystem 去策略化（三步整改第 1 步）设计

日期：2026-12-19
分支：子模块 `eink-lib`（`eink/lib`，基点 `445488353`）；宿主 `eink/port/md3/modules` 仅推进指针。提交分支与时机另定。
状态：设计定稿，待实施

## 背景与目标

2026-12-19 检视结论：`designsystem`（37 文件 / 4720 行）依赖方向干净——零 `contract/app/feature` import、零 Material——但含三类非通用内容：产品策略下沉（翻页按键/滚轮/键码格式规则）、进程级全局状态（`EInkModalPresence`）、空转抽象（刷新策略层）。

整改分三步，每步独立成 PR：**① 去策略化（本步）→ ② 补齐基础控件并收敛 feature 重复 → ③ 拆独立 Gradle 模块**。

本步目标：

1. `designsystem` 不再承载按键/滚轮/键码格式的产品规则，规则移到 app 层。
2. 删除无生产调用方的刷新策略层，刷新端口收成最小面。
3. 运行行为逐条不变。

## 已确认决策

| 决策点 | 结论 |
|---|---|
| 本步范围 | 改动 A + C；模态在场状态去全局化不在本步，留到第 3 步拆模块时处理 |
| 策略函数去向 | app 层，与 `hubPagingKeyEvent` / `hubWheelPagingEvent` 同包；纯移动，函数体与 `internal` 可见性不变 |
| 刷新管线 | 不接真实实现；删策略层，留端口与全部 20 处调用 |
| 灰阶色板 | 三步都不动；两套色板作为 DS 的 token 空间保留，是否开放为设置项属产品决策 |
| 通用目标 | 第 3 步先拆 Android library 模块；commonMain 等出现非 Android 目标时另立项 |

## 改动 A：三个策略文件移到 app 层

| 从（`designsystem/pager/`） | 到（`app/`） | 内容 | 包外引用方 |
|---|---|---|---|
| `PageTurnKeyEvent.kt` | `PageTurnKeyEvent.kt` | `pagingKeyEvent` | `app/EInkKeyEventHub.kt` |
| `PageKeyCodes.kt` | `PageKeyCodes.kt` | `parseKeyCodes` / `formatKeyCodes` | `app/EInkKeyEventHub.kt`、`feature/home/PagingSettingsScreen.kt` |
| `WheelPagingEvent.kt` | `WheelPagingEvent.kt` | `wheelPagingEvent` | `app/EInkWheelHub.kt` |

- 文件名、函数签名、函数体、`internal` 可见性全部不变，只改 `package` 声明；用 `git mv` 保留历史。
- 三个测试文件 `PageTurnKeyEventTest` / `PageKeyCodesTest` / `WheelPagingEventTest` 同步移到 `src/test/.../app/`，内容只改 `package`。
- 引用方改动仅限 import：`EInkKeyEventHub.kt` 删 2 条、`EInkWheelHub.kt` 删 1 条跨包 import（改同包引用），`PagingSettingsScreen.kt` 2 条 import 换包名。
- KDoc 只更正陈述位置的措辞，共 5 处：两个被移文件自身的「设计系统不持有…枢纽与设置端口」，以及 `EInkKeyEventHub.kt`、`EInkWheelHub.kt`、`EInkPagerInput.kt` 的「委托 designsystem 纯函数语义」；判定语义的描述不动。

移完后 `designsystem/pager/` 只剩 4 个文件（`EInkPagerState` / `EInkGridPagerState` / `EInkFlowPagerState` / `EInkPageSwipe`），`designsystem` 包内不再出现 `android.view.*` import。

## 改动 C：刷新层收缩为端口

**删除**（均无生产调用方，仅单测引用）：

| 文件 | 内容 |
|---|---|
| `designsystem/refresh/EInkRefreshPolicy.kt` | `EInkRefreshTier`、`EInkRefreshPolicy`、`DefaultEInkRefreshPolicy` |
| `designsystem/refresh/EInkDeviceProfile.kt` | `EInkDeviceProfile` |
| `designsystem/refresh/EInkRefreshController.kt` 内 | `requestRefresh(intent, region)` 重载（接口声明与 NoOp 实现）、`DirtyRegion`、文件顶部无用的自引用 import |
| `src/test/.../designsystem/refresh/` | `DefaultEInkRefreshPolicyTest.kt`、`DirtyRegionTest.kt` |

**保留**：`EInkRefreshController` 接口（收成单方法 `requestRefresh(intent)`）、`NoOpRefreshController`、`LocalEInkRefreshController`、`EInkRefreshIntent` 八值枚举、7 个文件加组件画廊共 20 处 `requestRefresh(EInkRefreshIntent.PageTurn)` 调用。`EInkRefreshIntent` 的 KDoc 原引用 `[EInkRefreshPolicy]` / `[EInkDeviceProfile]`，改为不点名已删类型的表述。

行为：删除前后 20 处调用都落到 `NoOpRefreshController`，运行行为不变。

**文档留痕**：DS 规范 `eink-design-system-spec-v2.0.md` 在 `# 39. Refresh Architecture` 标题下加一段「实现状态」——§39 端口与 §40 Intent 已落地；§41 Policy、§42 Device Profile、§43 Waveform Abstraction 与 §68 脏区合批未接平台实现、无生产调用方，已于本步移除，需要时按规范重建并接真实平台适配器。规范其余章节与 `eink-design-system-v2-migration-plan.md`（历史计划）不动。

## 行为基线与验证

行为基线 = 下列测试重构前后原样通过：

- 随迁的 3 个策略测试（翻页按键判定、键码串编解码、滚轮判定）；
- `app/EInkKeyEventHubTest`、`app/EInkWheelHubTest`（枢纽分发与孤儿抬起）。

| 验证 | 命令 | 通过标准 |
|---|---|---|
| 模块单测 | `.\gradlew.bat :modules:eink:testDebugUnitTest` | 改动前先跑一次取基线；改动后全绿，用例总数 = 基线 − 被删 2 个测试类的用例数，其余用例一个不少 |
| 宿主编译 | `.\gradlew.bat :app:compileAppCoreDebugKotlin` | 通过 |
| 空白检查 | `git -C eink-lib diff --check` | 无输出 |
| 静态核对 | `modules/eink/src` 内 grep `android.view`（限 `designsystem`）、`EInkRefreshPolicy`、`EInkDeviceProfile`、`EInkRefreshTier`、`DirtyRegion` | 源码与测试零命中；`docs/` 内只剩规范与历史迁移计划的既有提及加文档留痕 |

A、C 各自独立可验证：A 只动包结构，C 只删无引用代码；两者无依赖，分两个提交。

## 风险与未验证项

- **真机风险为零**：无 UI、无资源、无运行路径变化。
- **CI 不覆盖本模块单测**（既有缺口，非本步引入）：`verify.yml` 只跑 `testApp<Product>DebugUnitTest`（`:app`），`:modules:eink` 的 95 个测试文件从未在 CI 执行；本步的单测验证只有本地结果。补 CI 任务建议并入第 3 步（届时新增模块必须改 CI 任务清单）。
- **规范与代码的既有漂移不在本步处理**：规范状态仍是 Proposed，KDoc 引用的「§35 分层反馈 / §42 / §78 Rule 11」与现规范章节号对不上，留到第 2 步设计控件时统一校正。

## 不在本设计内

- 第 2 步：`EInkSwitch` 行、列表项、文字 Tab、文本输入、空态五个基础控件与 feature 手写实现的收敛。
- 第 3 步：`:modules:eink-designsystem` 独立 Gradle 模块；届时一并处理 `EInkModalPresence` 去全局化与其余 `internal` 跨包引用（`EInkCloseButton`、`awaitPositionReady`、`OperationBarIconButtonMaxWidth` 等）。
