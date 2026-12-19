# designsystem 去策略化 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把 designsystem 里的翻页按键/滚轮/键码格式策略移到 app 层，并把无生产调用方的刷新策略层删到只剩端口，运行行为逐条不变。

**Architecture:** 纯移动加纯删除，不写新逻辑。三个策略文件与三个测试用 `git mv` 换包，引用方只改 import 与 KDoc 措辞；刷新层删 2 个源文件、2 个测试文件和接口里带脏区的重载。设计文档：`docs/superpowers/specs/2026-12-19-eink-designsystem-depolicy-design.md`。

**Tech Stack:** Kotlin（随宿主构建）、JUnit4 JVM 单测、Gradle（`:modules:eink` 经宿主 `settings.gradle` 以 `project(":modules:eink")` 内嵌）。

## Global Constraints

- **行为基线不变**：随迁的三个策略测试共 37 例（`PageTurnKeyEventTest` 23、`PageKeyCodesTest` 9、`WheelPagingEventTest` 5）与枢纽测试 14 例（`EInkKeyEventHubTest` 9、`EInkWheelHubTest` 5）改动前后原样通过。
- **纯移动**：三个策略文件的函数签名、函数体、`internal` 可见性都不变，只改 `package` 声明与 KDoc 中陈述位置的措辞。
- **不碰 `EInkModalPresence`**：全局对象保持现状，留到第 3 步拆模块时处理。
- **20 处 `requestRefresh(EInkRefreshIntent.PageTurn)` 调用不动**；`EInkRefreshIntent` 八值枚举不裁剪。
- **构建环境**：Git Bash 下每次 Gradle 调用都要带 `ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk"` 与 `-Pkotlin.daemon.jvmargs=-Xmx4g`；JDK 21。
- **每次 Bash 调用都是独立 shell**：变量与工作目录不跨调用保留，命令一律写绝对路径。
- **文本改动后跑 `git diff --check`**；新增或修改的 KDoc 与注释用中文并写全（项目风格），既有英文注释不强行翻译。
- **不借任务改无关代码**；不顺手修规范里既有的章节号漂移。
- **提交与推送须经用户确认**：计划里的提交步骤默认停在「待确认」，得到明确授权才执行。

## 路径约定

| 记号 | 绝对路径（Git Bash） |
|---|---|
| 宿主根 | `/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules` |
| 子模块根 | 宿主根 `/eink-lib` |
| `M` | 子模块根 `/modules/eink/src/main/java/io/legado/app/eink` |
| `T` | 子模块根 `/modules/eink/src/test/java/io/legado/app/eink` |
| `R` | 子模块根 `/modules/eink/build/test-results/testDebugUnitTest` |

## 常用命令

**① 模块单测**（首次会配置整个宿主构建，可能超过 10 分钟，按后台任务跑）：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink:testDebugUnitTest -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain
```

预期末行：`BUILD SUCCESSFUL in <时长>`。若报任务不存在，改用 `:modules:eink:test`（跑全部变体的 JVM 单测）。

**② 数用例**：

```bash
cat /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/build/test-results/testDebugUnitTest/*.xml | grep -o 'tests="[0-9]*"' | awk -F'"' '{s+=$2} END{print s}'
```

预期：一个整数。

**③ 宿主编译**：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :app:compileAppCoreDebugKotlin -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain
```

预期末行：`BUILD SUCCESSFUL in <时长>`。

**④ 空白检查**（本计划的改动提交前已 `git add` 进暂存区，必须查 `--cached`；两条都要无输出）：

```bash
git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib diff --cached --check; echo "cached-exit=$?"; git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib diff --check; echo "wt-exit=$?"
```

预期：`cached-exit=0` 与 `wt-exit=0`，前面无任何告警行。

---

### Task 1: 基线 + 改动 A（三个策略文件移到 app 层）

**Files:**
- Move: `M/designsystem/pager/PageTurnKeyEvent.kt` → `M/app/PageTurnKeyEvent.kt`
- Move: `M/designsystem/pager/PageKeyCodes.kt` → `M/app/PageKeyCodes.kt`
- Move: `M/designsystem/pager/WheelPagingEvent.kt` → `M/app/WheelPagingEvent.kt`
- Move: `T/designsystem/pager/PageTurnKeyEventTest.kt` → `T/app/PageTurnKeyEventTest.kt`
- Move: `T/designsystem/pager/PageKeyCodesTest.kt` → `T/app/PageKeyCodesTest.kt`
- Move: `T/designsystem/pager/WheelPagingEventTest.kt` → `T/app/WheelPagingEventTest.kt`
- Modify: `M/app/EInkKeyEventHub.kt`（删 2 条 import，改 KDoc）
- Modify: `M/app/EInkWheelHub.kt`（删 1 条 import，改 KDoc）
- Modify: `M/app/EInkPagerInput.kt:17`（KDoc 一个词）
- Modify: `M/feature/home/PagingSettingsScreen.kt:31-43`（2 条 import 换包名）

**Interfaces:**
- Consumes: 无（本任务不依赖其他任务）。
- Produces: 包 `io.legado.app.eink.app` 内的三个 `internal` 纯函数，签名不变——
  `pagingKeyEvent(action: Int, keyCode: Int, repeatCount: Int, volumePagingEnabled: Boolean, prevKeyCodes: Set<Int>, nextKeyCodes: Set<Int>, modalPresent: Boolean, onPageUp: () -> Unit, onPageDown: () -> Unit): Boolean`
  `parseKeyCodes(encoded: String): Set<Int>`
  `formatKeyCodes(keyCodes: Collection<Int>): String`
  `wheelPagingEvent(axisValue: Float, pagingEnabled: Boolean, modalPresent: Boolean, onPageUp: () -> Unit, onPageDown: () -> Unit): Boolean`

- [x] **Step 0: 确认子模块工作区干净**

```bash
git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib status --short && git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib log --oneline -1
```

预期：第一行命令无输出；HEAD 为 `445488353`。若状态不空，停止并报告，不要在别人的改动上叠。

- [x] **Step 1: 跑基线单测（改任何文件之前）**

Run: 常用命令①，然后常用命令②。

预期：`BUILD SUCCESSFUL`；记下用例总数 `N` 与结果文件数 `M0`（下文以这两个数指代基线）。结果文件数这样取：

```bash
ls /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/build/test-results/testDebugUnitTest/*.xml | wc -l
```

再核对七个关键类的用例数：

```bash
R=/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/build/test-results/testDebugUnitTest; for c in designsystem.pager.PageTurnKeyEventTest designsystem.pager.PageKeyCodesTest designsystem.pager.WheelPagingEventTest app.EInkKeyEventHubTest app.EInkWheelHubTest designsystem.refresh.DefaultEInkRefreshPolicyTest designsystem.refresh.DirtyRegionTest; do printf '%s ' "$c"; grep -o 'tests="[0-9]*"' "$R/TEST-io.legado.app.eink.$c.xml"; done
```

预期：

```
designsystem.pager.PageTurnKeyEventTest tests="23"
designsystem.pager.PageKeyCodesTest tests="9"
designsystem.pager.WheelPagingEventTest tests="5"
app.EInkKeyEventHubTest tests="9"
app.EInkWheelHubTest tests="5"
designsystem.refresh.DefaultEInkRefreshPolicyTest tests="6"
designsystem.refresh.DirtyRegionTest tests="4"
```

任一数字不符或基线本身有失败：停止并报告，不带病重构。

- [x] **Step 2: 用 `git mv` 移动六个文件**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && M=modules/eink/src/main/java/io/legado/app/eink && T=modules/eink/src/test/java/io/legado/app/eink && git mv $M/designsystem/pager/PageTurnKeyEvent.kt $M/app/PageTurnKeyEvent.kt && git mv $M/designsystem/pager/PageKeyCodes.kt $M/app/PageKeyCodes.kt && git mv $M/designsystem/pager/WheelPagingEvent.kt $M/app/WheelPagingEvent.kt && git mv $T/designsystem/pager/PageTurnKeyEventTest.kt $T/app/PageTurnKeyEventTest.kt && git mv $T/designsystem/pager/PageKeyCodesTest.kt $T/app/PageKeyCodesTest.kt && git mv $T/designsystem/pager/WheelPagingEventTest.kt $T/app/WheelPagingEventTest.kt && git status --short
```

预期六行重命名：

```
R  modules/eink/src/main/java/io/legado/app/eink/app/PageKeyCodes.kt
R  modules/eink/src/main/java/io/legado/app/eink/app/PageTurnKeyEvent.kt
R  modules/eink/src/main/java/io/legado/app/eink/app/WheelPagingEvent.kt
R  modules/eink/src/test/java/io/legado/app/eink/app/PageKeyCodesTest.kt
R  modules/eink/src/test/java/io/legado/app/eink/app/PageTurnKeyEventTest.kt
R  modules/eink/src/test/java/io/legado/app/eink/app/WheelPagingEventTest.kt
```

- [x] **Step 3: 改六个文件的 `package` 声明**

六个文件（三个源文件、三个测试文件）的第 1 行都是：

```kotlin
package io.legado.app.eink.designsystem.pager
```

全部改为：

```kotlin
package io.legado.app.eink.app
```

测试文件只有这一处变化（它们除 `android.view.KeyEvent` 常量与 `org.junit` 外没有别的 import）。

- [x] **Step 4: 更正两个被移文件自身的 KDoc**

`M/app/PageTurnKeyEvent.kt` 第 15–17 行，改前：

```kotlin
 * 翻页按键事件语义（纯函数）：阅读页与分页列表的自定义翻页键 + 音量键
 * 判定共用同一套，实参注入开关与模态在场状态——设计系统不持有按键枢纽
 * 与设置端口。
```

改后：

```kotlin
 * 翻页按键事件语义（纯函数）：阅读页与分页列表的自定义翻页键 + 音量键
 * 判定共用同一套，实参注入开关与模态在场状态——本函数不持有按键枢纽
 * 与设置端口（读取在同包 [hubPagingKeyEvent]）。
```

`M/app/WheelPagingEvent.kt` 第 4–6 行，改前：

```kotlin
 * 滚轮翻页事件语义（纯函数）：阅读页与分页列表的鼠标滚轮
 * （AXIS_VSCROLL）翻页共用判定，实参注入开关与模态在场状态——设计
 * 系统不持有滚轮枢纽与设置端口。
```

改后：

```kotlin
 * 滚轮翻页事件语义（纯函数）：阅读页与分页列表的鼠标滚轮
 * （AXIS_VSCROLL）翻页共用判定，实参注入开关与模态在场状态——本函数
 * 不持有滚轮枢纽与设置端口（读取在同包 [hubWheelPagingEvent]）。
```

- [x] **Step 5: `EInkKeyEventHub.kt` 删 import 并改 KDoc**

删除这两行（原第 9–10 行）：

```kotlin
import io.legado.app.eink.designsystem.pager.pagingKeyEvent
import io.legado.app.eink.designsystem.pager.parseKeyCodes
```

第 8 行的 `import io.legado.app.eink.designsystem.control.EInkModalPresence` 保留。

`hubPagingKeyEvent` 的 KDoc，改前：

```kotlin
/**
 * 按键事件 → 翻页判定（阅读页与分页列表共用）：读取音量开关与自定义
 * 键集（宿主快照桥接，实时生效）与页内模态在场状态后委托 designsystem
 * 纯函数语义（pagingKeyEvent，见其 KDoc）。自定义键优先于标准翻页键
 * 与音量键且不受音量开关控制；标准翻页键同样不受音量开关控制。
 */
```

改后：

```kotlin
/**
 * 按键事件 → 翻页判定（阅读页与分页列表共用）：读取音量开关与自定义
 * 键集（宿主快照桥接，实时生效）与页内模态在场状态后委托同包纯函数
 * 语义（[pagingKeyEvent]，见其 KDoc）。自定义键优先于标准翻页键
 * 与音量键且不受音量开关控制；标准翻页键同样不受音量开关控制。
 */
```

- [x] **Step 6: `EInkWheelHub.kt` 删 import 并改 KDoc**

删除这一行（原第 7 行）：

```kotlin
import io.legado.app.eink.designsystem.pager.wheelPagingEvent
```

第 6 行的 `import io.legado.app.eink.designsystem.control.EInkModalPresence` 保留。

`hubWheelPagingEvent` 的 KDoc，改前：

```kotlin
/**
 * 滚轮事件 → 翻页判定（阅读页与分页列表共用）：读取开关（宿主快照
 * 桥接，实时生效）与页内模态在场状态后委托 designsystem 纯函数语义
 * （wheelPagingEvent，见其 KDoc）。
 */
```

改后：

```kotlin
/**
 * 滚轮事件 → 翻页判定（阅读页与分页列表共用）：读取开关（宿主快照
 * 桥接，实时生效）与页内模态在场状态后委托同包纯函数语义
 * （[wheelPagingEvent]，见其 KDoc）。
 */
```

- [x] **Step 7: `EInkPagerInput.kt` 改一个词**

第 17 行，改前：

```kotlin
 * 按键语义与阅读页共用 [hubPagingKeyEvent]（designsystem 纯函数
```

改后：

```kotlin
 * 按键语义与阅读页共用 [hubPagingKeyEvent]（app 层纯函数
```

第 9 行的 `import io.legado.app.eink.designsystem.pager.EInkPageSwipe` 保留（手势 Modifier 仍属 designsystem）。

- [x] **Step 8: `PagingSettingsScreen.kt` 换两条 import**

改前（第 31–32 行与第 42–43 行）：

```kotlin
import io.legado.app.eink.app.hubPagingKeyEvent
import io.legado.app.eink.app.hubWheelPagingEvent
```

```kotlin
import io.legado.app.eink.designsystem.pager.formatKeyCodes
import io.legado.app.eink.designsystem.pager.parseKeyCodes
```

改后：第 42–43 行两行删除，第 31 行之前加入 `formatKeyCodes`，第 32 行之后加入 `parseKeyCodes`，按字母序排成：

```kotlin
import io.legado.app.eink.app.formatKeyCodes
import io.legado.app.eink.app.hubPagingKeyEvent
import io.legado.app.eink.app.hubWheelPagingEvent
import io.legado.app.eink.app.parseKeyCodes
```

第 38 行的 `import io.legado.app.eink.designsystem.control.EInkModalPresence` 保留（本任务不碰模态在场）。

- [x] **Step 9: 模块单测与用例数**

Run: 常用命令①，然后常用命令②。

预期：`BUILD SUCCESSFUL`；用例总数等于 Step 1 记下的 `N`。再确认三个测试类已在新包下出结果、旧包下无残留：

```bash
R=/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/build/test-results/testDebugUnitTest; ls "$R" | grep -E "PageTurnKeyEventTest|PageKeyCodesTest|WheelPagingEventTest"
```

预期恰好三行：

```
TEST-io.legado.app.eink.app.PageKeyCodesTest.xml
TEST-io.legado.app.eink.app.PageTurnKeyEventTest.xml
TEST-io.legado.app.eink.app.WheelPagingEventTest.xml
```

- [x] **Step 10: 宿主编译**

Run: 常用命令③。预期：`BUILD SUCCESSFUL`。

- [x] **Step 11: 静态核对与空白检查**

```bash
grep -rn "android.view" /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink/designsystem; echo "exit=$?"
```

预期：无匹配行，`exit=1`（designsystem 内已无 Android 框架 import）。

Run: 常用命令④。预期：无输出。

- [x] **Step 12: 提交（待用户确认后才执行）**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git commit -m "refactor(eink): 翻页按键/滚轮/键码格式策略移出 designsystem——三文件与测试纯移动至 app 层，函数体与可见性不变"
```

回滚（仅当 `git status` 里只有本任务改动时可用）：`git -C <子模块根> reset --hard HEAD`。

---

### Task 2: 改动 C（刷新层收缩为端口）+ 规范留痕

**Files:**
- Delete: `M/designsystem/refresh/EInkRefreshPolicy.kt`
- Delete: `M/designsystem/refresh/EInkDeviceProfile.kt`
- Delete: `T/designsystem/refresh/DefaultEInkRefreshPolicyTest.kt`
- Delete: `T/designsystem/refresh/DirtyRegionTest.kt`
- Modify: `M/designsystem/refresh/EInkRefreshController.kt`（整文件重写）
- Modify: `M/designsystem/refresh/EInkRefreshIntent.kt:18-21`（KDoc）
- Modify: `eink-lib/modules/eink/docs/eink-design-system-spec-v2.0.md:1513`（§39 标题下加实现状态）

**Interfaces:**
- Consumes: 无。
- Produces: 收缩后的端口——
  `interface EInkRefreshController { fun requestRefresh(intent: EInkRefreshIntent) }`（单方法，无脏区重载）
  `object NoOpRefreshController : EInkRefreshController`
  `val LocalEInkRefreshController: ProvidableCompositionLocal<EInkRefreshController>`（默认 `NoOpRefreshController`）
  `enum EInkRefreshIntent` 八值不变。

- [x] **Step 1: 用 `git rm` 删除四个文件**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && D=modules/eink/src/main/java/io/legado/app/eink/designsystem/refresh && T=modules/eink/src/test/java/io/legado/app/eink/designsystem/refresh && git rm -q $D/EInkRefreshPolicy.kt $D/EInkDeviceProfile.kt $T/DefaultEInkRefreshPolicyTest.kt $T/DirtyRegionTest.kt && git status --short
```

预期四行删除（若 Task 1 未提交，前面还会列出 Task 1 的改动）：

```
D  modules/eink/src/main/java/io/legado/app/eink/designsystem/refresh/EInkDeviceProfile.kt
D  modules/eink/src/main/java/io/legado/app/eink/designsystem/refresh/EInkRefreshPolicy.kt
D  modules/eink/src/test/java/io/legado/app/eink/designsystem/refresh/DefaultEInkRefreshPolicyTest.kt
D  modules/eink/src/test/java/io/legado/app/eink/designsystem/refresh/DirtyRegionTest.kt
```

- [x] **Step 2: 重写 `EInkRefreshController.kt`**

整文件替换为：

```kotlin
package io.legado.app.eink.designsystem.refresh

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 刷新调度入口（规范 §67 Refresh-aware Rendering）。
 *
 * 组件只上报 [EInkRefreshIntent]；是否刷新、何时刷新、用什么波形由
 * Controller 实现决定。平台实现（BOOX/岩芯等）属宿主侧，本模块只定义
 * 端口——当前没有平台实现，[LocalEInkRefreshController] 取默认
 * [NoOpRefreshController]，各屏的调用是空操作：
 *
 * ```text
 * Component -> EInkRefreshIntent -> EInkRefreshController（平台侧实现）-> E-Ink HW
 * ```
 *
 * 实现必须主线程安全；重活内部派发。
 */
interface EInkRefreshController {

    /** 请求整屏范围的语义刷新。 */
    fun requestRefresh(intent: EInkRefreshIntent)
}

/**
 * A no-op [EInkRefreshController].
 *
 * Use this on non-E-Ink devices (phones, tablets, LCD readers) or while the
 * platform EPD bridge is not yet wired up. It satisfies the interface without
 * issuing any hardware calls, so UI code can call [requestRefresh]
 * unconditionally.
 */
object NoOpRefreshController : EInkRefreshController {
    override fun requestRefresh(intent: EInkRefreshIntent) {
        // No-op on non-E-Ink devices.
    }
}

/**
 * CompositionLocal providing the current [EInkRefreshController].
 *
 * Defaults to [NoOpRefreshController] so that any composable can read and call
 * it without first installing a provider — useful in previews and tests, and
 * safe on non-E-Ink hardware. A real device integration should override this
 * near the top of the composition (for example in the application Activity)
 * with a controller bound to the platform EPD API.
 */
val LocalEInkRefreshController = staticCompositionLocalOf<EInkRefreshController> {
    NoOpRefreshController
}
```

相对原文件的变化：删掉顶部无用的自引用 import、接口与 NoOp 里带 `region: DirtyRegion` 的重载、`DirtyRegion` 数据类；接口 KDoc 去掉对 `[EInkRefreshPolicy]` / `[EInkRefreshTier]` 链路和「合批见规范 §68」的引用，并写明当前无平台实现。NoOp 与 CompositionLocal 的 KDoc 原样保留。

- [x] **Step 3: 更正 `EInkRefreshIntent.kt` 的 KDoc**

第 18–21 行，改前：

```kotlin
 * 而不是直接要求 A2 / DU / GC16 等波形——那些属于 Device Adapter 层
 * （规范 §39/§43）。具体波形由 [EInkRefreshPolicy] 结合
 * [EInkDeviceProfile] 决定抽象档位，再由平台侧 Adapter 映射到硬件。
```

改后：

```kotlin
 * 而不是直接要求 A2 / DU / GC16 等波形——那些属于平台侧 Controller
 * 实现（规范 §39/§43），由它结合设备能力决定；本模块不建模刷新档位
 * 与设备档案。
```

- [x] **Step 4: 规范 §39 标题下加实现状态**

文件 `eink-lib/modules/eink/docs/eink-design-system-spec-v2.0.md` 第 1513–1515 行，改前：

```markdown
# 39. Refresh Architecture

组件不得直接调用：
```

改后：

```markdown
# 39. Refresh Architecture

> **实现状态（2026-12-19）**：本节端口（`EInkRefreshController` / `NoOpRefreshController` / `LocalEInkRefreshController`）与 §40 的 `EInkRefreshIntent` 已落地，各屏在翻页后上报 `PageTurn`。§41 Refresh Policy、§42 Device Profile、§43 Waveform Abstraction 与 §68 的脏区合批从未接入平台实现、无生产调用方，已于 2026-12-19 移除；需要时按本规范重建，并与真实平台适配器一同接入。

组件不得直接调用：
```

- [x] **Step 5: 模块单测与用例数**

Run: 常用命令①，然后常用命令②。

预期：`BUILD SUCCESSFUL`；用例总数等于 `N − 10`（被删的两个测试类共 6 + 4 例）。结果文件数比基线少 2：

```bash
ls /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/build/test-results/testDebugUnitTest/*.xml | wc -l
```

预期：`M0 − 2`。

- [x] **Step 6: 宿主编译**

Run: 常用命令③。预期：`BUILD SUCCESSFUL`。

- [x] **Step 7: 静态核对与空白检查**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src && grep -rn -E "EInkRefreshPolicy|EInkRefreshTier|EInkDeviceProfile|DefaultEInkRefreshPolicy|DirtyRegion" . ; echo "exit=$?"
```

预期：无匹配行，`exit=1`。

```bash
grep -rn "requestRefresh(" /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main --include="*.kt" | tr '\\' '/' | grep -v "designsystem/refresh/" | wc -l
```

预期：`20`（调用点一处未动；全部带 `EInkRefreshIntent.PageTurn`）。注意必须先用 `tr '\\' '/'` 归一化路径：Windows 下 grep 输出的是反斜杠路径，不过滤归一化的话 `designsystem/refresh/` 自身的两行方法声明（接口声明与 NoOp 实现）不会被排除，会数出 22。

Run: 常用命令④。预期：无输出。

- [x] **Step 8: 提交（待用户确认后才执行）**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src modules/eink/docs && git commit -m "refactor(eink-ds): 刷新层收缩为端口——移除无生产调用方的 Policy/DeviceProfile/Tier 与脏区重载，规范 §39 留实现状态"
```

---

### Task 3: 收尾——宿主指针与交付说明

**Files:**
- Modify: 宿主根 `eink-lib`（子模块指针，仅在 Task 1、Task 2 的提交已执行时）

- [x] **Step 1: 核对子模块终态**

```bash
git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib status --short && git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib log --oneline -3 && ls /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink/designsystem/pager /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink/designsystem/refresh
```

预期：状态为空（或只剩未提交的本计划改动）；`pager/` 恰好 4 个文件（`EInkFlowPagerState.kt`、`EInkGridPagerState.kt`、`EInkPageSwipe.kt`、`EInkPagerState.kt`）；`refresh/` 恰好 2 个文件（`EInkRefreshController.kt`、`EInkRefreshIntent.kt`）。

- [x] **Step 2: 推进宿主指针（待用户确认后才执行）**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git add eink-lib && git commit -m "chore(eink): 推进 eink-lib 指针（designsystem 去策略化——策略移 app 层、刷新层收缩为端口）"
```

- [x] **Step 3: 交付说明**

按 AGENTS.md「交付说明」四项写：职责范围（designsystem 去策略化 + 刷新层收缩）、设计取舍（纯移动保历史；留端口不留策略层；`EInkModalPresence` 留第 3 步）、实际运行的验证与结果（基线 `N`、改动后用例数、宿主编译、静态核对）、未验证风险（CI 不跑 `:modules:eink` 单测；真机无需验证——无运行路径变化）。

## 验证缺口说明

- CI 的 `verify.yml` 只跑 `testApp<Product>DebugUnitTest`，本计划的模块单测只有本地结果；把 `:modules:eink:testDebugUnitTest` 加进 CI 留到第 3 步。
- 真机：改动不涉及 UI、资源与运行路径，无需装机验证。
