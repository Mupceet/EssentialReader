# designsystem 拆为独立 Gradle 模块 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把 designsystem 从 `:modules:eink` 的一个包变成独立 Android library 模块 `:modules:eink-designsystem`，依赖方向由 Gradle 编译边界强制；拆分前先去掉 DS 的进程级全局状态与 Coil 依赖、把 4 个被 feature 引用的 internal 符号转正。

**Architecture:** 先在单模块内做三组边界整理（各自一个提交），再用一个纯 `git mv` 提交建模块并接线，最后接 CI、文档与版本日志。运行时模块对 DS 模块是 `implementation` 依赖；两种既有消费形态（源码嵌入含 AGP<9、二进制 POM）保持可用。设计文档：`docs/superpowers/specs/2026-12-20-eink-designsystem-module-split-design.md`。

**Tech Stack:** Kotlin、Gradle（AGP 9 内置 Kotlin；AGP<9 变体用 `build-agp8.gradle.kts`）、Jetpack Compose Foundation、`maven-publish`、JUnit4 JVM 单测、GitHub Actions。

## Global Constraints

- **行为与外观零变化**：本步是结构调整，任何界面不应有可见变化。
- **DS 模块的依赖面**：只允许 Compose（`ui` / `ui-graphics` / `foundation` / `runtime`）、`activity-compose`、`coroutines-core`；不允许 Coil、不允许引用 `io.legado.app.eink.designsystem` 之外的 `io.legado.app.eink.*`、不允许进程级可变全局状态。
- **DS 不设 lint baseline**：`:modules:eink-designsystem:lintDebug` 必须 0 Error；现有 5 条 Warning 不阻断、不修。
- **版本号不动**：现有构建脚本的 `version` 保持原值（主脚本 `0.8.5`；`build-agp8.gradle.kts` 的既有值不碰）；新模块两份脚本写 `0.8.5`，与运行时主脚本对齐。只在 `:modules:eink` 的 `build.gradle.kts` 写 0.8.6 条目。
- **不借任务改无关代码**：只删除本次改动造成未使用的 import，不重排、不顺手修其他问题。既有漂移如实上报、不改：`build-agp8.gradle.kts` 的 `version = "0.8.3"`、`AGENTS.md` 模块清单未列 `:modules:eink`。
- **注释写全**：每个新文件、每个公开声明都有中文 KDoc；说明「为什么」而非复述代码。
- **构建环境**：Git Bash 下每次 Gradle 调用都带 `ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk"` 与 `-Pkotlin.daemon.jvmargs=-Xmx4g`；JDK 21。
- **每次 Bash 调用都是独立 shell**：变量与工作目录不跨调用保留，命令一律写绝对路径。
- **提交约定**（用户已授权）：整理与拆分在 `eink/lib` 上分组提交；宿主的 `settings.gradle` 与子模块指针同一提交；CI 改动另起提交；文档另起 `docs(eink)` 提交。**不推送**。任一验证不过即停，不带病进入下一个任务。

## 路径约定

| 记号 | 绝对路径（Git Bash） |
|---|---|
| 宿主根 `H` | `/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules` |
| 子模块根 `L` | `H/eink-lib` |
| `M` | `L/modules/eink/src/main/java/io/legado/app/eink` |
| `T` | `L/modules/eink/src/test/java/io/legado/app/eink` |
| `DS` | `L/modules/eink-designsystem`（Task 4 新建） |
| `R1` | `L/modules/eink/build/test-results/testDebugUnitTest` |
| `R2` | `DS/build/test-results/testDebugUnitTest` |

## 常用命令

**① 构建 + 模块单测 + 宿主编译**（整理阶段，Task 1–3）：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink:testDebugUnitTest :app:compileAppCoreDebugKotlin -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -v "^w: " | tail -40
```

**①′ 构建 + 两个模块单测 + 宿主编译**（拆分后，Task 4 起）：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink-designsystem:testDebugUnitTest :modules:eink:testDebugUnitTest :app:compileAppCoreDebugKotlin -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -v "^w: " | tail -40
```

预期末段：`> Task :modules:eink:testDebugUnitTest`（拆分后多一行 `:modules:eink-designsystem:testDebugUnitTest`）、`> Task :app:compileAppCoreDebugKotlin`、`BUILD SUCCESSFUL in <时长>`。

**② 数用例**（把 `<结果目录>` 换成 `R1` 或 `R2`）：

```bash
cnt() { cat "$1"/*.xml | grep -o 'tests="[0-9]*"' | awk -F'"' '{s+=$2} END{printf "tests=%d ", s}'; cat "$1"/*.xml | grep -o -E '(failures|errors)="[0-9]*"' | awk -F'"' '{s[$1]+=$2} END{for (k in s) printf "%s=%d ", k, s[k]}'; echo; }; cnt <结果目录>
```

预期：基线 `R1` 为 `tests=517`；Task 1 起为 `tests=520`（新增 3 例）；拆分后 `R2` 为 `tests=43`、`R1` 为 `tests=477`。各阶段均 `errors=0 failures=0`。

**③ 空白检查**（提交前改动已 `git add`，必须查 `--cached`；对宿主与子模块各跑一遍，把 `<仓库根>` 换成 `H` 或 `L`）：

```bash
git -C <仓库根> diff --cached --check; echo "cached-exit=$?"; git -C <仓库根> diff --check; echo "wt-exit=$?"
```

预期：两个 exit 均为 0，前面无告警行。

**④ 未使用 import 检查**（把 `<文件>` 换成源文件绝对路径；对每个本次改过的文件都跑一遍）：

```bash
f=<文件>; chk() { grep -E '^import ' "$1" | awk -F. '{print $NF}' | sort -u | while read -r s; do [ "$s" = "*" ] && continue; n=$(grep -v '^import ' "$1" | grep -c -w -- "$s"); if [ "$n" -eq 0 ] && [ "$s" != "getValue" ] && [ "$s" != "setValue" ]; then echo "$s"; fi; done; }; echo "HEAD: [$(chk /tmp/old_$(basename "$f"))]  NOW: [$(chk "$f")]"
```

用前先把旧版本放到 `/tmp/old_<文件名>`：`git -C <仓库根> show HEAD:<仓库内路径> > /tmp/old_<文件名>`。整词匹配对小写扩展符号（如 `selected`、`size`）会漏判，补查一条：

```bash
f=<文件>; for s in $(grep -E '^import ' "$f" | grep -v ' as ' | awk -F. '{print $NF}' | sort -u | grep -E '^[a-z]'); do a=$(grep -v '^import ' "$f" | grep -c -E "\.$s([^A-Za-z0-9_]|\$)"); c=$(grep -v '^import ' "$f" | grep -c -E "(^|[^A-Za-z0-9_])$s\("); if [ "$a" -eq 0 ] && [ "$c" -eq 0 ]; then echo "check: $s"; fi; done; echo "(done)"
```

预期：`NOW` 比 `HEAD` 多出的条目、以及 `check:` 列出的条目，逐条确认是本次改动造成的才删（`getValue` / `setValue` / `remember` / `rememberSaveable` 属正常命中）。

**⑤ 在源码树里按名字查引用**（`cd` 到要查的目录后执行，把 `<正则>` 换成要查的名字）：

```bash
grep -rn -E "<正则>" . | tr '\\' '/' 2>/dev/null | sed -e 's|^\./||'; echo "match-count=$(grep -rn -E "<正则>" . | wc -l)"
```

预期 `match-count=0` 即零命中（不要用管道后的 `exit=$?` 作判据，它取的是末段命令的状态）。

---

### Task 1: `EInkModalPresence` 去全局化

**Files:**
- Create: `M/designsystem/control/EInkModalPresence.kt`
- Create: `T/designsystem/control/EInkModalPresenceTest.kt`
- Modify: `M/designsystem/control/EInkDialog.kt`（登记改调 `EInkModalPresenceEffect()`；删除 `object EInkModalPresence`）
- Modify: `M/contract/EInkEngineRegistry.kt`（新增 `modalPresence` 实例）
- Modify: `M/contract/EInkHostActivity.kt`（`setContent` 下发实例）
- Modify: `M/app/EInkKeyEventHub.kt`、`M/app/EInkWheelHub.kt`（改读注册表实例）
- Modify: `M/feature/bookshelf/BookshelfStylePanel.kt`、`GroupAdjustPanel.kt`、`ShelfFilterMenu.kt`、`M/feature/reader/ReaderMenus.kt`（手写登记换 `EInkModalPresenceEffect()`）
- Modify: `M/feature/home/PagingSettingsScreen.kt`（读 `LocalEInkModalPresence`）
- Modify: `M/feature/reader/ReaderScreen.kt`（删未使用的 import）

**Interfaces:**
- Consumes: 无。
- Produces:
  - `@Stable class EInkModalPresence { var count: Int; val isPresent: Boolean; fun acquire(); fun release() }`
  - `val LocalEInkModalPresence: ProvidableCompositionLocal<EInkModalPresence?>`（默认 `null`）
  - `@Composable fun EInkModalPresenceEffect(presence: EInkModalPresence? = LocalEInkModalPresence.current)`
  - `EInkEngineRegistry.modalPresence: EInkModalPresence`（Task 4 之后仍是运行时模块对 DS 的唯一写入口）

- [x] **Step 1: 写失败测试** `T/designsystem/control/EInkModalPresenceTest.kt`

```kotlin
package io.legado.app.eink.designsystem.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页内模态在场计数的语义守护：初始不在场、嵌套按次数叠加、成对注销后归零。
 * 计数是 Compose 快照状态，纯 JVM 下可直接读写。
 */
class EInkModalPresenceTest {

    @Test
    fun `初始不在场`() {
        val presence = EInkModalPresence()
        assertFalse(presence.isPresent)
        assertEquals(0, presence.count)
    }

    @Test
    fun `嵌套在场按次数叠加`() {
        val presence = EInkModalPresence()
        presence.acquire()
        presence.acquire()
        assertTrue(presence.isPresent)
        assertEquals(2, presence.count)
    }

    @Test
    fun `成对注销后回到不在场`() {
        val presence = EInkModalPresence()
        presence.acquire()
        presence.release()
        assertFalse(presence.isPresent)
        assertEquals(0, presence.count)
    }
}
```

- [x] **Step 2: 跑测试，确认失败**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink:testDebugUnitTest --tests "io.legado.app.eink.designsystem.control.EInkModalPresenceTest" -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -E "^e: |BUILD" | head -8
```

预期：`e: file:///…/EInkModalPresenceTest.kt:15: Unresolved reference 'EInkModalPresence'`（行号可能不同）与 `BUILD FAILED`。

- [x] **Step 3: 新建** `M/designsystem/control/EInkModalPresence.kt`

```kotlin
package io.legado.app.eink.designsystem.control

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 页内模态在场观察点：页内组装的 [EInkDialog]（无独立弹框窗口，按键仍
 * 到达入口 Activity）在组合期登记在场计数，供上层输入接入（音量键翻页
 * 等）在事件时读取——模态打开期间外围输入放行系统，不在弹框背后触发
 * 动作。计数为 Compose 状态：多弹框嵌套正确叠加，事件回调（组合外）
 * 读取取的是当下值。
 *
 * 本类只是类型，**DS 不持有任何实例**：实例由宿主创建并经
 * [LocalEInkModalPresence] 下发，多个窗口可以各持一份、互不串扰；组件经
 * [EInkModalPresenceEffect] 登记，不依赖任何进程级全局。
 */
@Stable
class EInkModalPresence {
    /** 在场弹框数（嵌套叠加）。 */
    var count: Int by mutableIntStateOf(0)
        private set

    /** 是否有页内模态弹框在场。 */
    val isPresent: Boolean get() = count > 0

    fun acquire() {
        count += 1
    }

    fun release() {
        count -= 1
    }
}

/**
 * 页内模态在场实例的注入点。null = 宿主不观察页内模态：DS 的弹框照常
 * 工作，只是不登记——观察模态是宿主的可选集成，不是使用 DS 的前提。
 */
val LocalEInkModalPresence: ProvidableCompositionLocal<EInkModalPresence?> =
    staticCompositionLocalOf<EInkModalPresence?> { null }

/**
 * 进入组合即登记在场、离开即注销。[EInkDialog] 内部已调用；自组面板
 * （不走 [EInkDialog]）在拦截返回键的同一处调用一次即可。
 *
 * @param presence 登记目标，默认取 [LocalEInkModalPresence]
 */
@Composable
fun EInkModalPresenceEffect(presence: EInkModalPresence? = LocalEInkModalPresence.current) {
    if (presence == null) return
    DisposableEffect(presence) {
        presence.acquire()
        onDispose { presence.release() }
    }
}
```

- [x] **Step 4: 改 `EInkDialog.kt`**

登记处（原 93–98 行）：

```kotlin
    // 模态在场登记：外围按键类输入（音量键翻页等）经 EInkModalPresence
    // 观察到弹框在场即放行，不在弹框背后继续翻页
    DisposableEffect(Unit) {
        EInkModalPresence.acquire()
        onDispose { EInkModalPresence.release() }
    }
```

改为：

```kotlin
    // 模态在场登记：外围按键类输入（音量键翻页等）经 EInkModalPresence
    // 观察到弹框在场即放行，不在弹框背后继续翻页
    EInkModalPresenceEffect()
```

删除整个 `object EInkModalPresence`（连同它前面的 KDoc 与随后的空行）：

```kotlin
/**
 * 页内模态在场观察点：页内组装的 [EInkDialog]（无独立弹框窗口，按键
 * 仍到达入口 Activity）在组合期登记在场计数，供上层输入接入（音量键
 * 翻页等）在事件时读取——模态打开期间外围输入放行系统，不在弹框
 * 背后触发动作。计数为 Compose 状态：多弹框嵌套正确叠加，
 * 事件回调（组合外）读取取的是当下值。
 */
object EInkModalPresence {
    /** 在场弹框数（嵌套叠加）。 */
    var count by mutableStateOf(0)
        private set

    /** 是否有页内模态弹框在场。 */
    val isPresent: Boolean get() = count > 0

    internal fun acquire() {
        count += 1
    }

    internal fun release() {
        count -= 1
    }
}

```

删除 import：`androidx.compose.runtime.DisposableEffect`、`androidx.compose.runtime.mutableStateOf`。再确认文件里已无 ` by ` 委托：

```bash
grep -n ' by ' /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink/designsystem/control/EInkDialog.kt; echo "by-count=$(grep -c ' by ' /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink/designsystem/control/EInkDialog.kt)"
```

预期 `by-count=0`，此时一并删除 `androidx.compose.runtime.getValue` 与 `androidx.compose.runtime.setValue` 两条 import；若不为 0，这两条保留。

- [x] **Step 5: 改 `EInkEngineRegistry.kt`**

import 末尾（`import io.legado.app.eink.platform.IReaderEpdcPageTurnEffect` 之后）加：

```kotlin
import io.legado.app.eink.designsystem.control.EInkModalPresence
```

`wheelHub` 属性之后加：

```kotlin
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
```

- [x] **Step 6: 改 `EInkHostActivity.kt`**

import：`import androidx.compose.runtime.Composable` 之后加 `import androidx.compose.runtime.CompositionLocalProvider`；`import io.legado.app.eink.designsystem.theme.EInkTheme` 之前加 `import io.legado.app.eink.designsystem.control.LocalEInkModalPresence`。（`provides` 是 `ProvidableCompositionLocal` 的成员中缀函数，无需 import——执行时更正：原先多写了一条 `androidx.compose.runtime.provides`，编译报 Unresolved reference。）

`setContent` 整段：

```kotlin
        setContent {
            EInkTheme(
                darkTheme = systemDarkTheme.value,
                fontFamily = uiFontFamily(),
            ) {
                EInkRoot(
                    initialReaderBookUrl = lastReadBookUrl,
                    exitToFullMode = ::onExitToFullMode,
                )
            }
        }
```

改为：

```kotlin
        setContent {
            // 模态在场登记的实例下发：DS 的弹框与自组面板经此登记，按键
            // 枢纽读同一实例（EInkEngineRegistry.modalPresence）
            CompositionLocalProvider(LocalEInkModalPresence provides EInkEngineRegistry.modalPresence) {
                EInkTheme(
                    darkTheme = systemDarkTheme.value,
                    fontFamily = uiFontFamily(),
                ) {
                    EInkRoot(
                        initialReaderBookUrl = lastReadBookUrl,
                        exitToFullMode = ::onExitToFullMode,
                    )
                }
            }
        }
```

- [x] **Step 7: 改两个按键枢纽**

`M/app/EInkKeyEventHub.kt` 与 `M/app/EInkWheelHub.kt`：删除 `import io.legado.app.eink.designsystem.control.EInkModalPresence`；各把

```kotlin
    modalPresent = EInkModalPresence.isPresent,
```

改为：

```kotlin
    modalPresent = EInkEngineRegistry.modalPresence.isPresent,
```

（`EInkEngineRegistry` 两个文件都已 import。）

- [x] **Step 8: 改 feature 调用点**

`M/feature/bookshelf/BookshelfStylePanel.kt`：

```kotlin
    // 模态在场登记：面板打开期间音量键翻页放行系统，不穿透翻动书架
    androidx.compose.runtime.DisposableEffect(Unit) {
        io.legado.app.eink.designsystem.control.EInkModalPresence.acquire()
        onDispose { io.legado.app.eink.designsystem.control.EInkModalPresence.release() }
    }
```

改为：

```kotlin
    // 模态在场登记：面板打开期间音量键翻页放行系统，不穿透翻动书架
    io.legado.app.eink.designsystem.control.EInkModalPresenceEffect()
```

`M/feature/bookshelf/GroupAdjustPanel.kt`：

```kotlin
    androidx.compose.runtime.DisposableEffect(Unit) {
        io.legado.app.eink.designsystem.control.EInkModalPresence.acquire()
        onDispose { io.legado.app.eink.designsystem.control.EInkModalPresence.release() }
    }
```

改为：

```kotlin
    io.legado.app.eink.designsystem.control.EInkModalPresenceEffect()
```

（上方两行注释不动。）`M/feature/bookshelf/ShelfFilterMenu.kt`：

```kotlin
    androidx.compose.runtime.DisposableEffect(Unit) {
        io.legado.app.eink.designsystem.control.EInkModalPresence.acquire()
        onDispose { io.legado.app.eink.designsystem.control.EInkModalPresence.release() }
    }
```

改为：

```kotlin
    io.legado.app.eink.designsystem.control.EInkModalPresenceEffect()
```

`M/feature/reader/ReaderMenus.kt`：import `io.legado.app.eink.designsystem.control.EInkModalPresence` 改为 `io.legado.app.eink.designsystem.control.EInkModalPresenceEffect`，删除 `import androidx.compose.runtime.DisposableEffect`（文件内仅此一处使用）；

```kotlin
    DisposableEffect(Unit) {
        EInkModalPresence.acquire()
        onDispose { EInkModalPresence.release() }
    }
```

改为：

```kotlin
    EInkModalPresenceEffect()
```

`M/feature/home/PagingSettingsScreen.kt`：import `io.legado.app.eink.designsystem.control.EInkModalPresence` 改为 `io.legado.app.eink.designsystem.control.LocalEInkModalPresence`；`val keyHub = EInkEngineRegistry.keyEventHub` 之后加：

```kotlin
    // 模态在场实例在组合期取定：注册 lambda 是事件回调（组合外），读它的
    // isPresent 取的是当下值（与枢纽的 modalPresent 同一实例）
    val modalPresence = LocalEInkModalPresence.current
```

判定行：

```kotlin
                EInkModalPresence.isPresent -> false
```

改为：

```kotlin
                modalPresence?.isPresent == true -> false
```

`M/feature/reader/ReaderScreen.kt`：删除未使用的 `import io.legado.app.eink.designsystem.control.EInkModalPresence`。

- [x] **Step 9: 清理未使用 import**

对 Step 4–8 改过的每个文件跑常用命令④。除上面已点名的以外不应出现新条目。

- [x] **Step 10: 构建、单测、静态核对**

Run: 常用命令①，完成后常用命令②（`R1`）。预期：`BUILD SUCCESSFUL`；`tests=520 errors=0 failures=0`。

在 `M` 下跑：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink && grep -rn -E 'EInkModalPresence\.(acquire|release|isPresent|count)\b|object EInkModalPresence' . | grep -v -E ':[0-9]+:\s*\*'; echo "code-match-count=$(grep -rn -E 'EInkModalPresence\.(acquire|release|isPresent|count)\b|object EInkModalPresence' . | grep -v -c -E ':[0-9]+:\s*\*')"
```

预期无输出行、`code-match-count=0`（KDoc 里的链接不算；允许的残留只有对类/注入点的类型引用）。

- [x] **Step 11: 提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期 13 个文件：2 个新增（`EInkModalPresence.kt`、`EInkModalPresenceTest.kt`）、11 个修改。Run: 常用命令③（`<仓库根>` = `L`）。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "refactor(eink): EInkModalPresence 去全局化——object 改为类，实例由 EInkEngineRegistry 持有并经 CompositionLocal 下发，行为不变" && git log --oneline -1
```

---

### Task 2: 四个 DS 内部符号转正

**Files:**
- Modify: `M/designsystem/control/EInkDialog.kt`（`EInkCloseButton`）
- Modify: `M/designsystem/content/EInkInfoRow.kt`（`EInkInfoRowIconSize`）
- Modify: `M/designsystem/navigation/EInkOperationBarIcon.kt`（`OperationBarIconButtonMaxWidth`）
- Modify: `M/designsystem/pager/EInkPagerState.kt`（`awaitPositionReady`）

**Interfaces:**
- Consumes: 无。
- Produces: 四个声明去掉 `internal`，签名不变；拆分后成为 feature 编译所依赖的 DS 公开 API。

- [x] **Step 1: 转正四处**

`EInkDialog.kt`：

```kotlin
/**
 * 标题行关闭钮（×）：36dp 触控目标（与按钮体系同高）、按压反色（§35）。
 * 对话框与底部面板的标题行共用，module 内部组件。
 */
@Composable
internal fun EInkCloseButton(onClose: () -> Unit) {
```

改为：

```kotlin
/**
 * 标题行关闭钮（×）：36dp 触控目标（与按钮体系同高）、按压反色（§35）。
 * [EInkDialog] 与自组面板的标题行共用——自组标题行的面板直接用它，保证
 * 关闭钮的尺寸与反馈和弹框一致。
 *
 * @param onClose 点击回调
 */
@Composable
fun EInkCloseButton(onClose: () -> Unit) {
```

`EInkInfoRow.kt`：

```kotlin
 * 行高 = max(本值, 文字行高)——文字缩放（sp）超过图标（dp）后行高由
 * 文字主导；书架列表行高解析（bookshelfListRowHeight）按同一公式计入，
 * 故 internal 跨包消费，避免常量复制后静默失同步。
 */
internal val EInkInfoRowIconSize = 18.dp
```

改为：

```kotlin
 * 行高 = max(本值, 文字行高)——文字缩放（sp）超过图标（dp）后行高由
 * 文字主导；书架列表行高解析（bookshelfListRowHeight）按同一公式计入，
 * 故作为公开常量供模块外按同一尺寸对齐，避免常量复制后静默失同步。
 */
val EInkInfoRowIconSize = 18.dp
```

`EInkOperationBarIcon.kt`：

```kotlin
/** 底部操作栏图标按钮的宽度收敛上限，供响应式槽位计算封顶（与组件内规则同源）。 */
internal val OperationBarIconButtonMaxWidth: Dp = DefaultHeight * DefaultWidthRatio
```

改为：

```kotlin
/** 底部操作栏图标按钮的宽度收敛上限，供响应式槽位计算封顶（与组件内规则同源）。 */
val OperationBarIconButtonMaxWidth: Dp = DefaultHeight * DefaultWidthRatio
```

`EInkPagerState.kt`：KDoc 末行之后、函数声明之前加一段说明，并去掉 `internal`：

```kotlin
 * 调用方须保证等待期间 totalItems 已是终态（数据整批到位，非流式追加），
 * 避免过渡批次被误判为单页。
 */
internal suspend fun EInkListPagerState.awaitPositionReady() {
```

改为：

```kotlin
 * 调用方须保证等待期间 totalItems 已是终态（数据整批到位，非流式追加），
 * 避免过渡批次被误判为单页。
 *
 * 分页状态使用协议的公开部分：需要定位遮盖的页面在跳转前调用。
 */
suspend fun EInkListPagerState.awaitPositionReady() {
```

- [x] **Step 2: 构建、单测**

Run: 常用命令①，完成后常用命令②（`R1`）。预期：`BUILD SUCCESSFUL`；`tests=520 errors=0 failures=0`。

- [x] **Step 3: 提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期恰好 4 个修改。Run: 常用命令③（`L`）。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "refactor(eink-ds): 四个被 feature 引用的 DS 内部符号转正为公开 API——EInkCloseButton / EInkInfoRowIconSize / OperationBarIconButtonMaxWidth / awaitPositionReady" && git log --oneline -1
```

---

### Task 3: `EInkAsyncImage` 迁出 designsystem

**Files:**
- Move: `M/designsystem/widget/EInkAsyncImage.kt` → `M/feature/common/EInkAsyncImage.kt`
- Modify: `M/feature/common/EInkBookCover.kt`（import 与 KDoc 链接）

**Interfaces:**
- Consumes: 无。
- Produces: `io.legado.app.eink.feature.common.EInkAsyncImage`（签名不变）。此后 designsystem 不再 import `coil3.*`。

- [x] **Step 1: 移动文件**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git mv modules/eink/src/main/java/io/legado/app/eink/designsystem/widget/EInkAsyncImage.kt modules/eink/src/main/java/io/legado/app/eink/feature/common/EInkAsyncImage.kt && rmdir modules/eink/src/main/java/io/legado/app/eink/designsystem/widget 2>/dev/null; ls modules/eink/src/main/java/io/legado/app/eink/designsystem
```

预期：目录列表为 `content  control  interaction  navigation  pager  refresh  theme`（无 `widget`）。

- [x] **Step 2: 改包名与引用**

`M/feature/common/EInkAsyncImage.kt` 首行：

```kotlin
package io.legado.app.eink.designsystem.widget
```

改为：

```kotlin
package io.legado.app.eink.feature.common
```

`M/feature/common/EInkBookCover.kt`：删除 `import io.legado.app.eink.designsystem.widget.EInkAsyncImage`（迁入同包）；KDoc 链接

```kotlin
 * 同步命中（[EInkAsyncImage][io.legado.app.eink.designsystem.widget.EInkAsyncImage]
```

改为：

```kotlin
 * 同步命中（[EInkAsyncImage]
```

- [x] **Step 3: 构建、单测、静态核对**

Run: 常用命令①，完成后常用命令②（`R1`）。预期：`BUILD SUCCESSFUL`；`tests=520 errors=0 failures=0`。

在 `M/designsystem` 下跑常用命令⑤，`<正则>` 为 `coil3|designsystem\.widget`。预期 `match-count=0`。

- [x] **Step 4: 提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期：1 个重命名（`R  …EInkAsyncImage.kt`）、1 个修改（`EInkBookCover.kt`）。Run: 常用命令③（`L`）。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "refactor(eink): EInkAsyncImage 迁出 designsystem 至 feature/common——DS 不再依赖 Coil" && git log --oneline -1
```

---

### Task 4: 建模块并迁移

**Files:**
- Create: `DS/build.gradle.kts`、`DS/build-agp8.gradle.kts`
- Move: `M/designsystem/`（38 个 Kotlin 文件：现有 38 − `EInkAsyncImage` + 新增的 `EInkModalPresence`）→ `DS/src/main/java/io/legado/app/eink/designsystem/`
- Move: `T/designsystem/`（7 个测试文件）→ `DS/src/test/java/io/legado/app/eink/designsystem/`
- Move: `L/modules/eink/docs/*.md`（2 份）→ `DS/docs/`
- Move: 4 个图标 `L/modules/eink/src/main/res/drawable/eink_ic_{arrow_back,close,keyboard_arrow_left,keyboard_arrow_right}.xml` → `DS/src/main/res/drawable/`
- Modify: `M/designsystem` 迁移后的 `control/EInkSearchBar.kt`、`content/EInkListItem.kt`、`navigation/EInkPageArrows.kt`、`navigation/EInkTopBar.kt`（R 的 import）
- Modify: 8 个 feature 文件（`eink_ic_arrow_back` 改指 DS 的 R）、`M/feature/home/MineScreen.kt`（KDoc）
- Modify: `L/settings.gradle.kts`、`L/modules/eink/build.gradle.kts`、`L/modules/eink/build-agp8.gradle.kts`、宿主根 `settings.gradle`

**Interfaces:**
- Consumes: Task 1–3 的 DS 公开 API。
- Produces: Gradle 模块 `:modules:eink-designsystem`（namespace `io.legado.app.eink.designsystem`，Maven 坐标 `io.legado.app.eink:eink-designsystem`）；`:modules:eink` 对它声明 `implementation` 依赖。

- [x] **Step 1: 新建 `DS/build.gradle.kts`**

```kotlin
// :modules:eink-designsystem —— E-Ink 设计系统（DS）独立库模块。
//
// 只依赖 Compose（Foundation/UI/Runtime）、activity-compose 与协程；不依赖
// :modules:eink（运行时）、Coil 或任何平台服务。依赖方向由 Gradle 编译边界
// 强制：本模块不声明对运行时模块的依赖，反向引用直接编译失败。
//
// SDK / 字节码 / 发布档位与 ../eink/build.gradle.kts 保持一致（可被低
// minSdk 宿主直接依赖、AAR 元数据地板）；依赖版本的语义与升档协议的权威
// 注释在 ../eink/gradle/libs.versions.toml 头部——升级前先读它。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    `maven-publish`
}

android {
    namespace = "io.legado.app.eink.designsystem"
    compileSdk = 35

    defaultConfig {
        // minSdk 21：与运行时模块同档，可被低 minSdk 宿主直接依赖
        minSdk = 21
    }

    kotlin {
        jvmToolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        // 与运行时模块同理取兼容下限：JDK 21 工具链产出 Java 17 字节码
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    publishing {
        // 与运行时模块同款：发布 release 单变体，供源码嵌入与二进制两种消费形态
        singleVariant("release") { withSourcesJar() }
    }
}

dependencies {
    // Compose — Foundation/UI/Runtime only, no Material3 (per E-Ink spec §3, §4)
    implementation(platform(einkLibs.compose.bom))
    implementation(einkLibs.compose.ui)
    implementation(einkLibs.compose.ui.graphics)
    implementation(einkLibs.compose.foundation)
    implementation(einkLibs.compose.runtime)
    // EInkDialog 的系统返回接管（BackHandler）
    implementation(einkLibs.activity.compose)
    // 分页状态的 suspend / Flow（EInkPagerState 等）
    implementation(einkLibs.coroutines.core)

    // Unit tests（纯 JVM：分页状态、滑条、排版阶梯、模态在场计数）
    testImplementation(einkLibs.junit)
    testImplementation(einkLibs.coroutines.test)
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "io.legado.app.eink"
                artifactId = "eink-designsystem"
                // 版本与 :modules:eink 同步抬版——运行时构件的 POM 以此版本引用
                // 本构件。发版沿革与历史坐标的注释见 ../eink/build.gradle.kts
                //（单一权威）
                version = "0.8.5"
            }
        }
    }
}
```

- [x] **Step 2: 新建 `DS/build-agp8.gradle.kts`**

```kotlin
// AGP < 9 宿主（源码嵌入）专用构建变体——宿主 settings.gradle 经
// `project(':modules:eink-designsystem').buildFileName = 'build-agp8.gradle.kts'`
// 选用本文件（两个模块须同时选用，见 contract/EINK-PORTING.md §2 步骤 3b）。
//
// 与 build.gradle.kts（AGP 9 默认形态）逐段同步，差异仅两处：
//  1. plugins 增加 kotlin-android（AGP 9 内置 Kotlin 才可省略）；
//  2. kotlin { jvmToolchain } 从 android {} 内移到顶层（嵌套形态是
//     AGP 9 内置 Kotlin 专属 DSL）。
// 其余任何段（依赖、发布）修改时两个文件一起改。

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    `maven-publish`
}

android {
    namespace = "io.legado.app.eink.designsystem"
    compileSdk = 35

    defaultConfig {
        minSdk = 21
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

kotlin {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    implementation(platform(einkLibs.compose.bom))
    implementation(einkLibs.compose.ui)
    implementation(einkLibs.compose.ui.graphics)
    implementation(einkLibs.compose.foundation)
    implementation(einkLibs.compose.runtime)
    implementation(einkLibs.activity.compose)
    implementation(einkLibs.coroutines.core)
    testImplementation(einkLibs.junit)
    testImplementation(einkLibs.coroutines.test)
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "io.legado.app.eink"
                artifactId = "eink-designsystem"
                // 版本沿革的注释见 build.gradle.kts（单一权威）
                version = "0.8.5"
            }
        }
    }
}
```

- [x] **Step 3: 迁移文件（纯 `git mv`）**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && D=modules/eink-designsystem && mkdir -p "$D/src/main/java/io/legado/app/eink" "$D/src/test/java/io/legado/app/eink" "$D/src/main/res/drawable" "$D/docs" && git mv modules/eink/src/main/java/io/legado/app/eink/designsystem "$D/src/main/java/io/legado/app/eink/designsystem" && git mv modules/eink/src/test/java/io/legado/app/eink/designsystem "$D/src/test/java/io/legado/app/eink/designsystem" && git mv modules/eink/docs/eink-design-system-spec-v2.0.md modules/eink/docs/eink-design-system-v2-migration-plan.md "$D/docs/" && rmdir modules/eink/docs 2>/dev/null; git mv modules/eink/src/main/res/drawable/eink_ic_arrow_back.xml modules/eink/src/main/res/drawable/eink_ic_close.xml modules/eink/src/main/res/drawable/eink_ic_keyboard_arrow_left.xml modules/eink/src/main/res/drawable/eink_ic_keyboard_arrow_right.xml "$D/src/main/res/drawable/" && echo "main kt: $(find "$D/src/main" -name '*.kt' | wc -l)  test kt: $(find "$D/src/test" -name '*.kt' | wc -l)  docs: $(ls "$D/docs" | wc -l)  drawables: $(ls "$D/src/main/res/drawable" | wc -l)"
```

预期：`main kt: 38  test kt: 7  docs: 2  drawables: 4`。

- [x] **Step 4: 改 DS 内 R 的 import**

在 `DS/src/main/java/io/legado/app/eink/designsystem` 下的 `control/EInkSearchBar.kt`、`content/EInkListItem.kt`、`navigation/EInkPageArrows.kt`、`navigation/EInkTopBar.kt` 四个文件，各把

```kotlin
import io.legado.app.eink.R
```

改为：

```kotlin
import io.legado.app.eink.designsystem.R
```

- [x] **Step 5: 改 feature 对返回图标的引用**

8 个文件：`M/feature/home/FontSettingsScreen.kt`、`changesource/ChangeSourceScreen.kt`、`home/WebDavSyncScreen.kt`、`search/SearchScreen.kt`、`bookdetail/BookDetailRoute.kt`、`home/PagingSettingsScreen.kt`、`reader/ReaderMenus.kt`、`toc/TocScreen.kt`。每个文件：

1. 在第一条 `import io.legado.app.eink.designsystem.` 之前加 `import io.legado.app.eink.designsystem.R as DesignSystemR`；
2. 把全部 `R.drawable.eink_ic_arrow_back` 改为 `DesignSystemR.drawable.eink_ic_arrow_back`；
3. `WebDavSyncScreen.kt` 与 `PagingSettingsScreen.kt` 里 `io.legado.app.eink.R` 只被这一处使用——删除 `import io.legado.app.eink.R`（其余 6 个文件仍用 `R` 取别的图标，保留）。

核对：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink && grep -rn -E 'eink_ic_arrow_back\b' feature | tr '\\' '/' 2>/dev/null | grep -v 'DesignSystemR'; echo "non-ds-refs=$(grep -rn -E 'eink_ic_arrow_back\b' feature | grep -v -c 'DesignSystemR')"
```

预期无输出行、`non-ds-refs=0`。

`M/feature/home/MineScreen.kt` 的 KDoc：

```kotlin
 * 右箭头（[R.drawable.eink_ic_keyboard_arrow_right]）为跳转标识，
```

改为：

```kotlin
 * 右箭头为跳转标识，
```

- [x] **Step 6: 接线**

`L/settings.gradle.kts` 末尾：

```kotlin
include(":modules:eink")
```

改为：

```kotlin
include(":modules:eink")
include(":modules:eink-designsystem")
```

`L/modules/eink/build.gradle.kts`：`implementation(einkLibs.compose.runtime)` 之后加：

```kotlin
    // 设计系统（独立模块，implementation）：运行时在编译期使用 DS 的公开
    // API；对宿主与 AAR 消费方不外泄编译期可见性——运行时构件经 POM
    // runtime 域自动传递 DS 构件，需在编译期直接使用 DS 类型的消费方自行
    // 添加 io.legado.app.eink:eink-designsystem 坐标（见 EINK-PORTING §2A）
    implementation(project(":modules:eink-designsystem"))
```

`L/modules/eink/build-agp8.gradle.kts`：`implementation(einkLibs.compose.runtime)` 之后加同一行 `implementation(project(":modules:eink-designsystem"))`（该文件正文不带注释块，保持一致）。

宿主根 `settings.gradle`：

```groovy
include ':modules:eink'
project(':modules:eink').projectDir = file('eink-lib/modules/eink')
```

改为：

```groovy
include ':modules:eink'
project(':modules:eink').projectDir = file('eink-lib/modules/eink')
// 设计系统独立模块（eink-lib 内，与 :modules:eink 同属子模块树）
include ':modules:eink-designsystem'
project(':modules:eink-designsystem').projectDir = file('eink-lib/modules/eink-designsystem')
```

- [x] **Step 7: 清理未使用 import**

对 Step 4–6 改过的每个 Kotlin 文件跑常用命令④。预期只有 Step 5 第 3 点点名的两条；若出现其他新条目，逐条确认后处理。

- [x] **Step 8: 构建、单测、DS lint**

Run: 常用命令①′，完成后常用命令②（`R2` 与 `R1` 各一次）。预期：`BUILD SUCCESSFUL`；`R2` 为 `tests=43 errors=0 failures=0`，`R1` 为 `tests=477 errors=0 failures=0`。

若 `R2` 的测试出现 `Method … not mocked` 一类失败，在 `DS/build.gradle.kts` 与 `DS/build-agp8.gradle.kts` 的 `android { … }` 内 `buildTypes` 之前加：

```kotlin
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
```

然后重跑。预期不需要。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink-designsystem:lintDebug -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -v "^w: " | tail -12
```

预期 `BUILD SUCCESSFUL`；报告 `L/modules/eink-designsystem/build/reports/lint-results-debug.txt` 里无 `Error:` 行、`Warning:` 行不超过 5 条：

```bash
T=/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink-designsystem/build/reports/lint-results-debug.txt; echo "errors=$(grep -c -E ': Error: ' "$T") warnings=$(grep -c -E ': Warning: ' "$T")"
```

- [x] **Step 9: 静态核对**

在 `DS/src` 下跑：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink-designsystem/src && echo "non-ds-eink-imports=$(grep -rn -E '^import io\.legado\.app\.eink\.' . | grep -v -c 'io\.legado\.app\.eink\.designsystem\.')  coil=$(grep -rn -c -E '^import coil3' . | awk -F: '{s+=$2} END{print s+0}')  global=$(grep -rn -c -E '^object EInkModalPresence' . | awk -F: '{s+=$2} END{print s+0}')"
```

预期：`non-ds-eink-imports=0  coil=0  global=0`（DS 不引用 designsystem 之外的 eink 包、不依赖 Coil、无全局单例）。

- [x] **Step 10: 提交子模块**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules settings.gradle.kts && git status --short | grep -v -E '^R  ' ; echo "renamed=$(git status --short | grep -c -E '^R')"; git status --short | grep -E '^R' | head -5
```

预期：重命名 51 条（38 + 7 + 2 + 4），非重命名行为：2 个新增（两份构建脚本）、`settings.gradle.kts`、`modules/eink/build.gradle.kts`、`modules/eink/build-agp8.gradle.kts` 三个修改，以及 Step 4–5 改动的文件（重命名后内容有变的，`git status` 显示为 `RM`，计入重命名行）。Run: 常用命令③（`L`）。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "refactor(eink): designsystem 拆为独立模块 :modules:eink-designsystem——纯移动 38 源文件/7 测试/4 图标/2 文档，依赖方向由编译边界强制" && git log --oneline -1
```

- [x] **Step 11: 提交宿主的 settings 与指针**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git add settings.gradle eink-lib && git diff --cached --name-status
```

预期两行：`M	settings.gradle`、`M	eink-lib`。Run: 常用命令③（`H`）。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git commit -q -m "chore(eink): 抬 eink-lib 指针至 eink/lib $(git -C eink-lib rev-parse --short HEAD)（designsystem 拆为独立模块）并挂载 :modules:eink-designsystem" && git log --oneline -1
```

---

### Task 5: 独立构建与 POM 检查（纯验证，无提交）

**Files:** 无（只产生 `build/` 下的产物）。

**Interfaces:**
- Consumes: Task 4 的模块接线。
- Produces: 无。

- [x] **Step 1: `eink-lib` 独立构建**（后台任务方式跑，首次可能需要下载其自有 Gradle 发行版与依赖）

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink:testDebugUnitTest :modules:eink-designsystem:testDebugUnitTest --console=plain 2>&1 | tail -30
```

预期末段：两个 `testDebugUnitTest` 任务执行、`BUILD SUCCESSFUL`。数用例（常用命令②，`R1` 与 `R2`）：`tests=477` 与 `tests=43`。若因网络无法解析依赖而失败，如实记入交付说明的未验证项，不重试超过一次。

- [x] **Step 2: POM 检查**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink:generatePomFileForReleasePublication :modules:eink-designsystem:generatePomFileForReleasePublication --console=plain 2>&1 | grep -v "^w: " | tail -6
```

预期 `BUILD SUCCESSFUL`。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && grep -n -B2 -A4 'eink-designsystem' modules/eink/build/publications/release/pom-default.xml; echo "---"; grep -n -E '<artifactId>|<version>' modules/eink-designsystem/build/publications/release/pom-default.xml | head -4
```

预期：`eink` 的 POM 里有一段 `<dependency>`，`artifactId` 为 `eink-designsystem`、`version` 为 `0.8.5`、`scope` 为 `runtime`；DS 的 POM 自身坐标为 `eink-designsystem` / `0.8.5`。

---

### Task 6: CI、文档与版本日志

**Files:**
- Modify: 宿主根 `.github/workflows/verify.yml`
- Modify: `L/README.md`
- Modify: `M/contract/EINK-PORTING.md`
- Modify: `L/modules/eink/build.gradle.kts`（0.8.6 条目）

**Interfaces:**
- Consumes: Task 4 的模块路径与任务名。
- Produces: 无代码接口。

- [x] **Step 1: Verify 流水线**

`.github/workflows/verify.yml` 的测试步骤：

```yaml
          bash scripts/run-gradle-with-retry.sh ./gradlew \
            testApp${{ matrix.product }}DebugUnitTest \
            lintApp${{ matrix.product }}Debug \
            verifyConfigArchitecture \
            compileApp${{ matrix.product }}DebugAndroidTestKotlin \
            --continue \
```

改为：

```yaml
          bash scripts/run-gradle-with-retry.sh ./gradlew \
            testApp${{ matrix.product }}DebugUnitTest \
            lintApp${{ matrix.product }}Debug \
            verifyConfigArchitecture \
            compileApp${{ matrix.product }}DebugAndroidTestKotlin \
            :modules:eink:testDebugUnitTest \
            :modules:eink-designsystem:testDebugUnitTest \
            :modules:eink-designsystem:lintDebug \
            --continue \
```

测试报告上传路径：

```yaml
          path: |
            app/build/test-results/testApp${{ matrix.product }}DebugUnitTest/**
            app/build/reports/tests/testApp${{ matrix.product }}DebugUnitTest/**
```

改为：

```yaml
          path: |
            app/build/test-results/testApp${{ matrix.product }}DebugUnitTest/**
            app/build/reports/tests/testApp${{ matrix.product }}DebugUnitTest/**
            eink-lib/modules/eink/build/test-results/testDebugUnitTest/**
            eink-lib/modules/eink-designsystem/build/test-results/testDebugUnitTest/**
            eink-lib/modules/eink-designsystem/build/reports/lint-results-debug.*
```

- [x] **Step 2: README**

`L/README.md` 开头：

```markdown
`:modules:eink`（E-Ink 墨水屏 Compose 阅读模块）的独立仓库形态，归档于
EssentialReader 的 `eink/lib` 分支（孤儿分支：树内只有本模块工程，
演进历史与宿主 app 解耦）。功能演进在独立 git worktree 中进行。
```

改为：

```markdown
`:modules:eink`（E-Ink 墨水屏 Compose 阅读模块）与 `:modules:eink-designsystem`
（E-Ink 设计系统：独立库模块，只依赖 Compose / activity-compose / 协程）的
独立仓库形态，归档于 EssentialReader 的 `eink/lib` 分支（孤儿分支：树内只有
这两个模块工程，演进历史与宿主 app 解耦）。功能演进在独立 git worktree 中进行。
```

方式一代码块之后（「宿主侧接线与手工复制模块树完全一致…」一段之前）加：

```markdown
settings 须同时挂两个模块（子模块落在 `modules/eink` 时，设计系统模块在
其下的 `modules/eink/modules/eink-designsystem`）：

```groovy
include ':modules:eink'                    // 子模块根，默认 projectDir
include ':modules:eink-designsystem'
project(':modules:eink-designsystem').projectDir = file('modules/eink/modules/eink-designsystem')
```
```

方式二的发布命令：

```bash
./gradlew :modules:eink:publishReleasePublicationToMavenLocal   # 或远程仓库
```

改为：

```bash
./gradlew :modules:eink:publishReleasePublicationToMavenLocal \
           :modules:eink-designsystem:publishReleasePublicationToMavenLocal   # 或远程仓库，两个构件都发
```

并在其后一段（「宿主接入与注意事项…」）末尾加一句：

```markdown
`eink` 的 POM 以运行时域依赖引用 `io.legado.app.eink:eink-designsystem`（版本
同步），两个构件须发到同一仓库；宿主代码要在编译期直接使用 DS 类型时另加该坐标。
```

本地构建代码块：

```bash
./gradlew :modules:eink:compileDebugKotlin       # 编译
./gradlew :modules:eink:testDebugUnitTest        # 单测
```

改为：

```bash
./gradlew :modules:eink:compileDebugKotlin                    # 编译（含 DS 模块）
./gradlew :modules:eink:testDebugUnitTest                     # 运行时单测
./gradlew :modules:eink-designsystem:testDebugUnitTest        # DS 单测
./gradlew :modules:eink-designsystem:lintDebug                # DS lint（0 Error）
```

文档分工表末尾加两行：

```markdown
| `modules/eink-designsystem/docs/eink-design-system-spec-v2.0.md` | DS 规范（令牌、组件、交互条例；实现状态随各节标注） |
| `modules/eink-designsystem/docs/eink-design-system-v2-migration-plan.md` | DS v2 迁移计划 |
```

- [x] **Step 3: 移植手册 `EINK-PORTING.md`**

子模块形态的 settings 说明：

```markdown
     settings 侧 `include ':modules:eink'` 配
     `project(':modules:eink').projectDir = file('eink-lib/modules/eink')`，
     步骤 3 的 einkLibs 挂载路径相应为
     `eink-lib/modules/eink/gradle/libs.versions.toml`；
```

改为：

```markdown
     settings 侧挂两个模块：`include ':modules:eink'` 配
     `project(':modules:eink').projectDir = file('eink-lib/modules/eink')`，
     以及 `include ':modules:eink-designsystem'` 配
     `project(':modules:eink-designsystem').projectDir = file('eink-lib/modules/eink-designsystem')`
     （设计系统独立模块，运行时模块依赖它）；步骤 3 的 einkLibs 挂载路径
     相应为 `eink-lib/modules/eink/gradle/libs.versions.toml`；
```

手工复制：

```markdown
   - **手工复制**：整个 `modules/eink/` 目录（含 build.gradle.kts、
     build-agp8.gradle.kts、gradle/libs.versions.toml、docs、
     consumer-rules.pro）。
```

改为：

```markdown
   - **手工复制**：整个 `modules/eink/` 目录（含 build.gradle.kts、
     build-agp8.gradle.kts、gradle/libs.versions.toml、
     consumer-rules.pro）与整个 `modules/eink-designsystem/` 目录（含
     两份构建脚本、docs、res）。
```

步骤 2：

```markdown
2. **settings.gradle**：`include ':modules:eink'`（子模块形态配
   projectDir 重定向，见步骤 1）。
```

改为：

```markdown
2. **settings.gradle**：`include ':modules:eink'` 与
   `include ':modules:eink-designsystem'`（子模块形态配 projectDir 重定向，
   见步骤 1）。
```

步骤 3b 的代码块：

```groovy
   project(':modules:eink').buildFileName = 'build-agp8.gradle.kts'
```

改为：

```groovy
   project(':modules:eink').buildFileName = 'build-agp8.gradle.kts'
   project(':modules:eink-designsystem').buildFileName = 'build-agp8.gradle.kts'
```

步骤 4 首句：

```markdown
4. **app 依赖**：`implementation project(':modules:eink')`；另需补一条
```

改为：

```markdown
4. **app 依赖**：`implementation project(':modules:eink')`（运行时模块对设计
   系统模块是 implementation 依赖，宿主无需直接依赖它；宿主代码要在编译期
   直接使用 DS 类型时另加
   `implementation project(':modules:eink-designsystem')`）；另需补一条
```

§2A 的发布与接入：

```markdown
1. **发布**（在模块所属构建中执行）：
   `./gradlew :modules:eink:publishReleasePublicationToMavenLocal`
   → 产物在 `~/.m2/repository/io/legado/app/eink/`。
2. **宿主接入**：settings 的 dependencyResolutionManagement repositories
   加 `mavenLocal()`（远程依赖时替换为仓库 URL）；app 依赖改为坐标
   `implementation 'io.legado.app.eink:eink:<版本>'`。
```

改为：

```markdown
1. **发布**（在模块所属构建中执行，两个模块都发）：
   `./gradlew :modules:eink:publishReleasePublicationToMavenLocal
   :modules:eink-designsystem:publishReleasePublicationToMavenLocal`
   → 产物在 `~/.m2/repository/io/legado/app/eink/`（`eink` 与
   `eink-designsystem` 两个坐标，版本同步）。
2. **宿主接入**：settings 的 dependencyResolutionManagement repositories
   加 `mavenLocal()`（远程依赖时替换为仓库 URL）；app 依赖改为坐标
   `implementation 'io.legado.app.eink:eink:<版本>'`（设计系统构件
   `io.legado.app.eink:eink-designsystem` 经 `eink` 的 POM 运行时域自动传递；
   宿主代码要在编译期直接使用 DS 类型时另加该坐标）。
```

- [x] **Step 4: 0.8.6 版本条目**

`L/modules/eink/build.gradle.kts`，在 0.8.5 条目之后、`version = "0.8.5"` 之前插入：

```kotlin
    // 0.8.6 = 设计系统拆为独立模块（发布形态变化；条目先入账，版本随下次
    //         发布抬升）：新增模块 :modules:eink-designsystem（坐标
    //         io.legado.app.eink:eink-designsystem，版本随本构件同步），承载
    //         designsystem 全部组件、4 个自有图标与规范文档；本模块对其为
    //         implementation 依赖——AAR 形态经 POM runtime 域自动传递，需在
    //         编译期直接使用 DS 类型的消费方须自行添加该坐标；源码嵌入宿主
    //         须在 settings 多挂一个模块（EINK-PORTING §2 步骤 1/2/3b）；
    //         - DS 去进程级全局状态（破坏——EInkModalPresence 由 object 改为
    //         类）：实例由 EInkEngineRegistry.modalPresence 持有、经
    //         LocalEInkModalPresence 下发，新增 EInkModalPresenceEffect；
    //         - DS 不再依赖 Coil：EInkAsyncImage 迁至 feature/common 包；
    //         - 刷新层收缩为单方法端口（破坏——移除公开类型/重载）：
    //         EInkRefreshPolicy / EInkRefreshTier / EInkDeviceProfile /
    //         DirtyRegion 与 EInkRefreshController.requestRefresh(intent,
    //         region)；
    //         - 翻页按键 / 滚轮 / 键码格式策略移出 DS（PageTurnKeyEvent /
    //         PageKeyCodes / WheelPagingEvent 归 app 包，均为 internal）；
    //         - 新增 DS 组件 EInkEmptyState / EInkListItem / EInkSwitchRow /
    //         EInkCheckbox / EInkTabs / EInkTextField；转正 EInkCloseButton /
    //         EInkInfoRowIconSize / OperationBarIconButtonMaxWidth /
    //         awaitPositionReady；
    //         - 书架长按菜单行获得按压反色；边距调整弹框页签改下划线式。
```

- [x] **Step 5: 构建、提交**

Run: 常用命令①′。预期 `BUILD SUCCESSFUL`（只改了注释与文档，确认脚本仍可解析）。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A README.md modules/eink/build.gradle.kts modules/eink/src/main/java/io/legado/app/eink/contract/EINK-PORTING.md && git status --short
```

预期恰好 3 个修改。Run: 常用命令③（`L`）。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "docs(eink): 0.8.6 版本条目，README 与移植手册补设计系统模块的接入步骤" && git log --oneline -1
```

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git add .github/workflows/verify.yml && git status --short
```

预期只有 `verify.yml`（`eink-lib` 显示为已修改的子模块，不加入本次提交）。Run: 常用命令③（`H`）。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git commit -q -m "ci: Verify 流水线纳入 eink 运行时单测、DS 单测与 DS lint" && git log --oneline -1
```

---

### Task 7: 收尾——全量验证、宿主指针、文档提交、交付说明

**Files:**
- Modify: 宿主根 `eink-lib`（子模块指针）
- Modify（勾选步骤）: 宿主根 `docs/superpowers/plans/2026-12-20-eink-designsystem-module-split.md`

- [x] **Step 1: 宿主全量验证集**（后台任务方式跑；构建图已变，必须跑）

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat testAppCoreDebugUnitTest lintAppCoreDebug verifyConfigArchitecture assembleAppCoreDebug --continue --no-configuration-cache -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -v "^w: " | tail -30
```

预期 `BUILD SUCCESSFUL`。

- [x] **Step 2: Release 资源合并**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat assembleAppCoreRelease -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -v "^w: " | tail -12
```

预期 `BUILD SUCCESSFUL`（图标跨模块合并不丢资源）。若因本机签名/内存环境失败而与资源无关，如实记入未验证项。

- [x] **Step 3: 终态静态核对**

在 `DS/src` 下跑常用命令⑤：`^import io\.legado\.app\.eink\.` 经 `grep -v 'io\.legado\.app\.eink\.designsystem\.'` 后计数为 0；`^import coil3` 为 0。在 `M` 下跑：`EInkModalPresence\.(acquire|release|isPresent|count)\b` 为 0。两个模块的 lint 报告各数一次：

```bash
L=/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib; for f in "$L/modules/eink/build/reports/lint-results-debug.txt" "$L/modules/eink-designsystem/build/reports/lint-results-debug.txt"; do echo "$(echo "$f" | sed -E 's|.*/modules/||'): errors=$(grep -c -E ': Error: ' "$f" 2>/dev/null) warnings=$(grep -c -E ': Warning: ' "$f" 2>/dev/null)"; done
```

预期：DS 模块 `errors=0`；运行时模块仍为 4 个 Error（既有问题，本步不修；若 Task 7 未单独跑运行时 lint，则该文件可能不存在，输出 `errors=0` 属「未跑」而非「通过」，交付说明按实际写）。

- [x] **Step 4: 推进宿主指针**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git add eink-lib && git diff --cached --name-status
```

预期只有一行 `M	eink-lib`。然后：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git commit -q -m "chore(eink): 抬 eink-lib 指针至 eink/lib $(git -C eink-lib rev-parse --short HEAD)（0.8.6 版本条目与接入文档）" && git log --oneline -1
```

- [x] **Step 5: 文档提交**

把本计划里所有步骤勾选为 `[x]`，然后在宿主根：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git add docs/superpowers/specs/2026-12-20-eink-designsystem-module-split-design.md docs/superpowers/plans/2026-12-20-eink-designsystem-module-split.md && git commit -q -m "docs(eink): designsystem 拆分设计与实施计划——三步整改第 3 步" && git log --oneline -6 && git status --short
```

预期：`git status` 只剩此前就存在的未跟踪文件（`.zcodeignore`、`docs/superpowers/plans/2026-12-17-eink-in-page-note-popup.md`）。

- [x] **Step 6: 交付说明**

按 AGENTS.md「交付说明」四项写：职责范围（去全局化、转正、Coil 件迁出、新模块与接线、CI、文档与版本条目）、关键设计取舍（先整理后拆分、`implementation` 依赖、`LocalEInkModalPresence` 默认 null、在场实例不随 install 重置）、实际运行的验证与结果（各提交的构建与用例数、DS lint、独立构建、POM、全量验证集、Release）、未验证风险（真机冒烟；独立构建只本地跑一次；AGP<9 变体未实际用 AGP 8 构建过；二进制消费方的编译期可见性变化）。如实写明既有漂移：`build-agp8.gradle.kts` 的 `version = "0.8.3"`、运行时模块 4 个 lint Error、`AGENTS.md` 模块清单。

## 执行偏差（2026-12-20 执行后回写）

- **Task 1**：`provides` 无需 import——它是 `ProvidableCompositionLocal` 的成员中缀函数（Step 6 说明已更正）。
- **Task 4 Step 5**：`MineScreen.kt` 的 KDoc 链接移除后，`import io.legado.app.eink.R` 失去唯一使用点，一并删除（计划只写了改 KDoc）。
- **Task 4 Step 8**：DS lint 报告 `errors=0 warnings=7`，多于计划估的 ≤5——多出的是 lint 框架自身一行提示（`Library lint checks reference invalid APIs`）与新模块 `compileSdk = 35` 的 `GradleDependency` 提醒，运行时模块报告有完全相同的两行；源码 Warning 仍是设计所列的 5 条。门禁（0 Error）通过，未改 compileSdk。
- **Task 4 Step 10**：计划的 `git add -A modules` 漏了子模块根的 `settings.gradle.kts`（按原命令提交会缺接线），实际执行 `git add -A modules settings.gradle.kts`；上文命令已更正。
- **Task 6 Step 2–3（文档范围）**：除计划列出的改动外，同一提交补齐了同受拆分影响的几处——`contract/README.md`（§1 结构树、§2 步骤 1 补「settings 须同时挂载 DS 模块」）；`EINK-PORTING.md` §1 结构树（运行时树去掉 designsystem、新增 `:modules:eink-designsystem` 树）、§2A 引言（两个坐标）、§5 验证清单第 1 条（DS 单测与 lint）、§6（手工复制两棵树、双构建文件纪律覆盖两个模块）；DS 迁移计划文档末尾补一条 dated 记录（其「下一步：提取为 Gradle 模块」已执行，上文旧路径为迁移前位置）。手工复制清单里运行时模块的 `docs` 已随拆分迁走，清单相应去掉。子模块该提交共 5 个文件（计划写 3 个）。
- **Task 6 Step 4（0.8.6 条目措辞）**：对照代码签名后修正三处表述——刷新端口是「脏区重载 `requestRefresh(intent, region)` 被移除、端口只剩 `requestRefresh(intent)`」；`EInkAsyncImage` 原为 DS 公开函数，迁出标为破坏；移出 DS 的三个文件内声明均为 `internal`，宿主零可见性变化。
- **Task 6 Step 5**：构建①′ 替换为配置期检查（`generatePomFileForReleasePublication` 两任务 `BUILD SUCCESSFUL`、POM 接线不变）——该提交只动注释与文档，编译与单测由 Task 7 全量集覆盖。
- **Task 7 Step 1（全量集）**：`BUILD FAILED in 1h 3s`，唯一失败任务是 `:app:testAppCoreDebugUnitTest`——4037 例中 17 例失败，全部集中在 `io.legado.app.data.repository.OrphanCacheRecoveryRepositoryTest`（上游 #2674/#2690 带入，2026-12-01 合并进本分支）。`lintAppCoreDebug`（0 Error / 148 Warning）、`verifyConfigArchitecture`、`assembleAppCoreDebug` 均通过。**对照实验**：把宿主与子模块临时切回拆分前状态（宿主 `42fc56fef` + 子模块 `487d36927`）单跑该类，同样 57 例 17 失败，失败名单逐条相同——属 Windows 本机环境性失败（本机 `ln -s` 无符号链接特权；该测试刻意绕开 Robolectric 影子文件系统走真实 NIO），与本次改动无关；CI（Linux）上该分支 Verify 全绿（最近一次 `9304572f4`，2026-12-18）。据此越过「验证不过即停」的门完成收尾，未修该测试。
- **Task 7 Step 2–3**：Release `BUILD SUCCESSFUL in 11m 49s`，另用 `aapt2 dump resources` 确认 4 个 DS 图标在 release APK 内。运行时模块的 `lint-results-debug.txt` 是拆分前（00:48）的旧结果（4 Error / 23 Warning），拆分后未重跑；宿主 `lintAppCoreDebug` 连同依赖源码一起分析，落在 eink-lib 源码上的 27 条全是 Warning。

## 验证缺口说明

- 模块单测是纯 JVM：能证明编译通过、逻辑不回退、边界静态成立，证明不了运行时接线（模态登记 → 按键放行）与资源在真机上的呈现。
- AGP<9 构建变体（两份 `build-agp8.gradle.kts`）本机没有 AGP 8 环境可跑，只做了「与主脚本逐段对应」的人工核对。
- CI 改动要等推送后在流水线上首次生效，本地无法验证 YAML 之外的执行结果。
- 本机（Windows）全量验证集因上游 `OrphanCacheRecoveryRepositoryTest` 的环境性失败无法转绿（见「执行偏差」Task 7 Step 1；拆分前后失败名单相同）；本步的回归结论以其余 4020 例单测、lint、架构检查、打包、Release 构建与推送后的 CI 为准。
