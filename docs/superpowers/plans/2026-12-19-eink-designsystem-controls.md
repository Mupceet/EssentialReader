# designsystem 补齐基础控件 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** designsystem 新增六个基础控件（空态、列表项、开关行、复选框、文字页签、文本输入），并把 feature 里跨文件重复的手写实现收敛到这些控件上，除两处已批准的可见变化外外观与触摸行为不变。

**Architecture:** 新控件只组合既有 DS 原语（`EInkText`、`EInkPressBlock`、`EInkButton`、`einkClickable`、主题 token），零 Material 依赖；`EInkSwitchRow` 建立在 `EInkListItem` 之上。feature 侧保留少量只做委托的薄包装（`MenuActionRow`、`MineEntry`、`OptionRow`、`SourceMenuActionRow`、`ToggleRow`、`TocTabRow`）以保持调用点简洁，手写布局全部删除。设计文档：`docs/superpowers/specs/2026-12-19-eink-designsystem-controls-design.md`。

**Tech Stack:** Kotlin（随宿主构建）、Jetpack Compose Foundation（`BasicTextField`、`toggleable`、`semantics`）、JUnit4 JVM 单测、Gradle。

## Global Constraints

- **像素保持**：除下列两处已批准的可见变化外，任何调用点的外观与触摸行为不变——① `MenuActionRow` 6 处获得按压反色；② 边距调整弹框页签由按钮式改为下划线式。
- **`enabled` 只作用于可点行**：纯布局行的文字颜色不随 `enabled` 变化。
- **零 Material 依赖**：新控件只用 `androidx.compose.foundation` / `runtime` / `ui` 与既有 DS 原语。
- **注释写全**：每个新文件、每个公开函数都有中文 KDoc；说明「为什么」而非复述代码。
- **不新增单测**：本步是纯 UI 组合改动，无可抽成纯函数的新逻辑；行为基线 = 模块单测 **517 例**原样通过（基线在第 1 步收尾提交 `471b3d1e6` 上实测）。
- **不借任务改无关代码**：只删除本次改动造成未使用的 import，不重排、不顺手修其他文件的问题。
- **构建环境**：Git Bash 下每次 Gradle 调用都带 `ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk"` 与 `-Pkotlin.daemon.jvmargs=-Xmx4g`；JDK 21。
- **每次 Bash 调用都是独立 shell**：变量与工作目录不跨调用保留，命令一律写绝对路径。
- **提交约定**（用户已授权）：每个任务验证通过后在 `eink/lib` 上提交一次，不推送；任一验证不过即停，不带病进入下一个任务。
- **真机不在本会话验证范围**：视觉回归靠组件画廊与交付说明里的真机清单。

## 路径约定

| 记号 | 绝对路径（Git Bash） |
|---|---|
| 宿主根 | `/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules` |
| 子模块根 | 宿主根 `/eink-lib` |
| `M` | 子模块根 `/modules/eink/src/main/java/io/legado/app/eink` |
| `R` | 子模块根 `/modules/eink/build/test-results/testDebugUnitTest` |

## 常用命令

**① 构建 + 模块单测 + 宿主编译**（后台任务方式跑）：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink:testDebugUnitTest :app:compileAppCoreDebugKotlin -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -v "^w: " | tail -40
```

预期末段：`> Task :modules:eink:testDebugUnitTest`、`> Task :app:compileAppCoreDebugKotlin`、`BUILD SUCCESSFUL in <时长>`。

**② 数用例**：

```bash
R=/d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/build/test-results/testDebugUnitTest; cat "$R"/*.xml | grep -o 'tests="[0-9]*"' | awk -F'"' '{s+=$2} END{print s}'; cat "$R"/*.xml | grep -o -E '(failures|errors)="[0-9]*"' | awk -F'"' '{s[$1]+=$2} END{for (k in s) print k s[k]}'
```

预期：第一行 `517`，随后 `errors=0` 与 `failures=0`。

**③ 空白检查**（提交前改动已 `git add`，必须查 `--cached`）：

```bash
git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib diff --cached --check; echo "cached-exit=$?"; git -C /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib diff --check; echo "wt-exit=$?"
```

预期：`cached-exit=0` 与 `wt-exit=0`，前面无告警行。

**④ 未使用 import 检查**（把 `<文件>` 换成要检查的源文件绝对路径；对每个本次改过的文件都跑一遍）：

```bash
f=<文件>; grep -E '^import ' "$f" | awk -F. '{print $NF}' | sort -u | while read -r s; do n=$(grep -v '^import ' "$f" | grep -c -w -- "$s"); if [ "$n" -eq 0 ] && [ "$s" != "getValue" ] && [ "$s" != "setValue" ]; then echo "unused: $s"; fi; done; echo "(done)"
```

预期：只出现「本次改动之前就已未使用」的 import（对照方法：对 `git show HEAD:<仓库内路径>` 的旧版本跑同一条命令）。本次改动新产生的未使用 import 必须删除；旧版本里就未使用的不动。`getValue` / `setValue` 是委托操作符导入，已排除。

**⑤ 在源码树里按名字查引用**（把 `<正则>` 换成要查的名字）：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src && grep -rn -E "<正则>" . | tr '\\' '/' | sed -e 's|^\./||' ; echo "exit=$?"
```

预期：没有任何输出行即零命中。（执行时更正：`exit=` 取的是管道末段 `sed` 的状态码，恒为 0，不能作判据。）Windows 下 grep 输出是反斜杠路径，按目录过滤前必须先 `tr '\\' '/'`。

---

### Task 1: `EInkEmptyState` 并收敛四处居中提示

**Files:**
- Create: `M/designsystem/content/EInkEmptyState.kt`
- Modify: `M/feature/changesource/ChangeSourceScreen.kt`（1 处调用、`EmptyWithCurrent` 函数体、删除 `CenterMessage`）
- Modify: `M/feature/search/SearchScreen.kt`（2 处调用、删除 `CenterMessage`）
- Modify: `M/feature/toc/TocScreen.kt`（3 处调用、删除 `CenterMessage`）
- Modify: `M/feature/bookshelf/BookshelfScreen.kt`（1 处调用、删除 `EmptyBookshelf`）
- Modify: `M/debug/ComponentGalleryScreen.kt`（新增一节样例）

**Interfaces:**
- Consumes: 无。
- Produces: `@Composable fun EInkEmptyState(text: String, modifier: Modifier = Modifier)`——在其 `modifier` 上追加 `fillMaxSize()`，内容为居中的 `bodyLarge` 文本。

- [x] **Step 1: 新建 `EInkEmptyState.kt`**

```kotlin
package io.legado.app.eink.designsystem.content

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 空态 / 居中提示（规范 §34 Empty State）：占满可用区域，居中一行
 * `bodyLarge` 文案，无插图、无动画。
 *
 * 低视觉成本组件：静态单帧，出现与消失各一次文本替换。文案内的换行
 * 照常折成多行，行内保持左对齐（居中的是文本块整体）——与此前各屏
 * 手写的居中提示逐项一致，目录页「暂无书签」类两行文案的观感不变。
 *
 * 规范 §34 的 Icon / Description / Action 槽目前没有消费者，不预先
 * 提供；出现需要它们的界面时再扩展。
 *
 * @param text 提示文案
 * @param modifier 布局定位；组件在其上追加 [fillMaxSize]。在纵向无界
 *   的滚动容器（如 `LazyColumn` 的 item）内使用时，须由调用方给定
 *   有界高度
 */
@Composable
fun EInkEmptyState(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        EInkText(text = text, style = EInkTheme.typography.bodyLarge)
    }
}
```

- [x] **Step 2: 迁移 `ChangeSourceScreen.kt`**

错误分支：

```kotlin
            state.error != null -> CenterMessage(state.error)
```

改为：

```kotlin
            state.error != null -> EInkEmptyState(text = state.error)
```

`EmptyWithCurrent` 函数体里居中说明的部分：

```kotlin
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            EInkText(text = "未找到其它书源", style = EInkTheme.typography.bodyLarge)
        }
```

改为：

```kotlin
        EInkEmptyState(
            text = "未找到其它书源",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
```

删除文件末尾的整个函数（连同它前面的空行）：

```kotlin
@Composable
private fun CenterMessage(message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EInkText(text = message, style = EInkTheme.typography.bodyLarge)
    }
}
```

加 import：`import io.legado.app.eink.designsystem.content.EInkEmptyState`（放在 `io.legado.app.eink.designsystem.content.*` 一组里，按字母序）。

- [x] **Step 3: 迁移 `SearchScreen.kt`**

```kotlin
                    showEmptyResult -> CenterMessage("无搜索结果")
                    else -> CenterMessage("输入书名开始搜索")
```

改为：

```kotlin
                    showEmptyResult -> EInkEmptyState(text = "无搜索结果")
                    else -> EInkEmptyState(text = "输入书名开始搜索")
```

删除文件末尾同样的 `CenterMessage` 函数（原文同 Step 2），加同一条 import。

- [x] **Step 4: 迁移 `TocScreen.kt`**

三处调用：

```kotlin
                    state.error != null -> CenterMessage(state.error)
```

```kotlin
                    state.isEmpty -> CenterMessage("无章节")
```

```kotlin
        CenterMessage(emptyText)
```

依次改为：

```kotlin
                    state.error != null -> EInkEmptyState(text = state.error)
```

```kotlin
                    state.isEmpty -> EInkEmptyState(text = "无章节")
```

```kotlin
        EInkEmptyState(text = emptyText)
```

删除文件末尾同样的 `CenterMessage` 函数（原文同 Step 2），加同一条 import。

- [x] **Step 5: 迁移 `BookshelfScreen.kt`**

```kotlin
            state.isEmpty -> EmptyBookshelf(modifier = Modifier.fillMaxSize(), message = emptyMessage)
```

改为：

```kotlin
            state.isEmpty -> EInkEmptyState(text = emptyMessage)
```

删除整个函数（连同它前面的空行）：

```kotlin
@Composable
private fun EmptyBookshelf(modifier: Modifier = Modifier, message: String) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        EInkText(message, style = EInkTheme.typography.bodyLarge)
    }
}
```

加同一条 import。

- [x] **Step 6: 组件画廊加样例**

在 `M/debug/ComponentGalleryScreen.kt` 的 `LazyColumn` 里，把下面一项插到 `item(key = "control-slider") {` 之前：

```kotlin
                item(key = "content-empty") {
                    SectionHeader("Content · 空态 / 居中提示")
                    EmptyStateSample()
                }
```

把下面的函数插到 `// Control` 分隔注释之前（即 `ContentSamples()` 函数之后）：

```kotlin
/** 空态样例：`LazyColumn` 纵向无界，样例须自带界高度。 */
@Composable
private fun EmptyStateSample() {
    EInkEmptyState(
        text = "暂无内容\n第二行说明保持左对齐",
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
    )
}
```

加 import：`import io.legado.app.eink.designsystem.content.EInkEmptyState`（放在 `content.EInkHorizontalDivider` 那条之前）。

- [x] **Step 7: 清理未使用 import**

对 Step 2–6 改过的五个文件各跑一遍常用命令④。本次改动可能产生的未使用 import：`Box`、`Alignment`、`fillMaxSize`、`EInkText`、`EInkTheme`、`Modifier`（取决于各文件其余代码是否还用到）。只删「旧版本在用、现在不用」的那几条。

- [x] **Step 8: 构建、单测、静态核对**

Run: 常用命令①（后台），完成后常用命令②。预期：`BUILD SUCCESSFUL`；`517`、`errors=0`、`failures=0`。

Run: 常用命令⑤，`<正则>` 为 `CenterMessage|EmptyBookshelf`。预期 `exit=1`（源码树零命中）。

- [x] **Step 9: 暂存、空白检查、提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期恰好 6 个文件：1 个新增（`content/EInkEmptyState.kt`）、5 个修改。

Run: 常用命令③。预期两个 exit 均为 0。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "feat(eink-ds): 新增 EInkEmptyState 并收敛四处居中提示——换源/搜索/目录/书架改用 DS 空态，外观不变" && git log --oneline -1
```

---

### Task 2: `EInkListItem` 并收敛可点行骨架

**Files:**
- Create: `M/designsystem/content/EInkListItem.kt`
- Modify: `M/feature/bookshelf/BookAssignPanel.kt`（`MenuActionRow` 函数体）
- Modify: `M/feature/home/MineScreen.kt`（`MineEntry` 函数体）
- Modify: `M/feature/reader/ReaderMenus.kt`（`OptionRow`、`SourceMenuActionRow` 函数体）
- Modify: `M/feature/home/WebDavSyncScreen.kt`（删除 `WebDavConfigRow`，1 处调用改直接调用）
- Modify: `M/debug/ComponentGalleryScreen.kt`（新增一节样例）

**Interfaces:**
- Consumes: 既有 DS 原语 `EInkText`、`EInkPressBlock`、`eInkActionColors`。
- Produces:
  - `@Composable fun EInkListItem(headline: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, supportingText: String? = null, trailing: (@Composable (contentColor: Color) -> Unit)? = { EInkListItemArrow(contentColor = it) }, enabled: Boolean = true, onClickLabel: String? = null, headlineStyle: TextStyle = EInkTheme.typography.bodyMedium, headlineMaxLines: Int = Int.MAX_VALUE, contentPadding: PaddingValues = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.s))`
  - `@Composable fun EInkListItemArrow(contentColor: Color)`——默认尾部右箭头。

- [x] **Step 1: 新建 `EInkListItem.kt`**

```kotlin
package io.legado.app.eink.designsystem.content

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.eink.R
import io.legado.app.eink.designsystem.interaction.EInkActionColors
import io.legado.app.eink.designsystem.interaction.EInkPressBlock
import io.legado.app.eink.designsystem.interaction.eInkActionColors
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 列表项（规范 §60）：标题 + 可选副文案 + 尾部槽的一行。设置入口、菜单
 * 动作、选项行等「一行一件事」的界面骨架统一由它承载。
 *
 * 两种形态由 [onClick] 决定：
 *  - 非空：整行是 [EInkPressBlock]——按压瞬时反色（规范 §35 分层反馈的
 *    唯一机制），`Role.Button`，[enabled] 为 false 时整行弱化且不可点；
 *  - null：纯布局行，不响应点击，文字取常态配色。**纯布局行的文字颜色
 *    不随 [enabled] 变化**——禁用态由尾部控件自己表达（如开关行：只有
 *    开关变灰、标签不变）。
 *
 * 结构：`Column(weight 1)` 放标题与副文案，有尾部内容时留 8dp 间隙，
 * 再放 [trailing]。副文案固定 `bodyMedium` + 次级内容色、上距 2dp。
 *
 * 参数按真实消费者开：标题字号（三档在用）、单行上限、内边距。规范 §60
 * 的 leading 槽与 selected 态目前没有消费者，不预先提供。
 *
 * @param headline 标题文案
 * @param modifier 布局定位（如固定行高 `Modifier.height(48.dp)`）；组件
 *   在其上追加 [fillMaxWidth]
 * @param onClick 点击回调；null = 纯布局行
 * @param supportingText 副文案（当前值、说明）；null 不显示
 * @param trailing 尾部内容槽，参数为随按压反色的次级内容色；默认右箭头
 *   [EInkListItemArrow]，传 null 不显示尾部
 * @param enabled 仅对可点行生效
 * @param onClickLabel 无障碍点击描述，透传给 [EInkPressBlock]
 * @param headlineStyle 标题字号样式
 * @param headlineMaxLines 标题最多行数；超出行以省略号收尾
 * @param contentPadding 行内边距（默认横 16dp、纵 8dp）
 */
@Composable
fun EInkListItem(
    headline: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    supportingText: String? = null,
    trailing: (@Composable (contentColor: Color) -> Unit)? = { EInkListItemArrow(contentColor = it) },
    enabled: Boolean = true,
    onClickLabel: String? = null,
    headlineStyle: TextStyle = EInkTheme.typography.bodyMedium,
    headlineMaxLines: Int = Int.MAX_VALUE,
    contentPadding: PaddingValues = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
) {
    // 两种形态共用同一份内容：颜色只来自入参，按压反色随之一致翻转
    val content: @Composable (colors: EInkActionColors) -> Unit = { colors ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EInkText(
                    text = headline,
                    style = headlineStyle,
                    color = colors.contentColor,
                    maxLines = headlineMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supportingText != null) {
                    EInkText(
                        text = supportingText,
                        style = EInkTheme.typography.bodyMedium,
                        color = colors.secondaryContentColor,
                        modifier = Modifier.padding(top = EInkSpacing.xxs),
                    )
                }
            }
            // 无尾部内容时不留间隙：标题列占满整行宽度
            if (trailing != null) {
                Spacer(modifier = Modifier.padding(start = EInkSpacing.s))
                trailing(colors.secondaryContentColor)
            }
        }
    }
    if (onClick != null) {
        EInkPressBlock(
            onClick = onClick,
            enabled = enabled,
            onClickLabel = onClickLabel,
            modifier = modifier.fillMaxWidth(),
        ) { colors, _ ->
            content(colors)
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            content(eInkActionColors(pressed = false))
        }
    }
}

/**
 * [EInkListItem] 的默认尾部：右箭头，24dp，颜色随按压反色。箭头是行内
 * 唯一的图标，只表达「可进入」，不带无障碍描述——行的语义由文字与
 * 点击动作承担。
 *
 * @param contentColor 箭头颜色（列表项传入的次级内容色）
 */
@Composable
fun EInkListItemArrow(contentColor: Color) {
    Image(
        painter = painterResource(R.drawable.eink_ic_keyboard_arrow_right),
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        colorFilter = ColorFilter.tint(contentColor),
    )
}
```

- [x] **Step 2: `BookAssignPanel.kt` 的 `MenuActionRow` 改为委托**

原函数（含 KDoc）：

```kotlin
/** 菜单/动作文本行（长按菜单、归组面板创建入口共用）。 */
@Composable
internal fun MenuActionRow(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    EInkText(
        text = text,
        style = EInkTheme.typography.bodyLarge,
        color = if (enabled) EInkTheme.colorScheme.onSurface else EInkTheme.colorScheme.outline,
        modifier = Modifier
            .fillMaxWidth()
            .einkClickable(enabled = enabled, role = Role.Button, onClickLabel = text, onClick = onClick)
            .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
    )
}
```

改为：

```kotlin
/**
 * 菜单/动作文本行（长按菜单、归组面板创建入口共用）：委托 DS 列表项。
 * 菜单行不带尾部、标题用 `bodyLarge`，整行按压瞬时反色（与其它可点行
 * 一致）；点击描述即行文案。
 */
@Composable
internal fun MenuActionRow(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    EInkListItem(
        headline = text,
        onClick = onClick,
        trailing = null,
        enabled = enabled,
        onClickLabel = text,
        headlineStyle = EInkTheme.typography.bodyLarge,
    )
}
```

6 处调用不动。加 import：`import io.legado.app.eink.designsystem.content.EInkListItem`。

- [x] **Step 3: `MineScreen.kt` 的 `MineEntry` 改为委托**

整个函数替换为。改前原文：

```kotlin
/**
 * 设置项行：左侧主信息（设置名）+ 副信息（当前值，弱化色小字），尾部
 * 右箭头图标（[R.drawable.eink_ic_keyboard_arrow_right]）为跳转标识，
 * 整行点击进入设置页。
 */
@Composable
private fun MineEntry(
    label: String,
    onClick: () -> Unit,
    sublabel: String? = null
) {
    // 按压瞬时反色（规范 §35，按压反色块原语内聚 120ms 最短保持）——裸
    // clickable 在全局禁涟漪下按压零反馈
    EInkPressBlock(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) { colors, _ ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EInkText(
                    text = label,
                    style = EInkTheme.typography.titleMedium,
                    color = colors.contentColor
                )
                if (sublabel != null) {
                    EInkText(
                        text = sublabel,
                        style = EInkTheme.typography.bodyMedium,
                        color = colors.secondaryContentColor,
                        modifier = Modifier.padding(top = EInkSpacing.xxs)
                    )
                }
            }
            Spacer(modifier = Modifier.padding(start = EInkSpacing.s))
            Image(
                painter = painterResource(R.drawable.eink_ic_keyboard_arrow_right),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(colors.secondaryContentColor)
            )
        }
    }
}
```

改后：

```kotlin
/**
 * 设置项行：左侧主信息（设置名）+ 副信息（当前值，弱化色小字），尾部
 * 右箭头（[R.drawable.eink_ic_keyboard_arrow_right]）为跳转标识，
 * 整行点击进入设置页。委托 DS [EInkListItem]，本页取「大字号 + 宽松
 * 行距」一档。
 */
@Composable
private fun MineEntry(
    label: String,
    onClick: () -> Unit,
    sublabel: String? = null
) {
    EInkListItem(
        headline = label,
        onClick = onClick,
        supportingText = sublabel,
        headlineStyle = EInkTheme.typography.titleMedium,
        contentPadding = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
    )
}
```

加 import：`androidx.compose.foundation.layout.PaddingValues` 与 `io.legado.app.eink.designsystem.content.EInkListItem`。

- [x] **Step 4: `ReaderMenus.kt` 的 `OptionRow` 与 `SourceMenuActionRow` 改为委托**

`OptionRow` 整个函数替换为。改前原文：

```kotlin
/**
 * 选项行（整行点击，按压反色）：所在面板（其它/缓存）以
 * contentHorizontalPadding = 0 装载，行天然铺满屏幕宽度——按压块与
 * 点击区随之满宽；行内内容自管内边距：标签左缘对齐面板内容（m），
 * 箭头右缘对齐开关行按钮边框（m+s，见 [ToggleRow]）。
 */
@Composable
private fun OptionRow(label: String, onClick: () -> Unit) {
    EInkPressBlock(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) { colors, _ ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = EInkSpacing.m, end = EInkSpacing.m + EInkSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EInkText(
                text = label,
                style = EInkTheme.typography.bodyMedium,
                color = colors.contentColor,
            )
            Spacer(modifier = Modifier.weight(1f))
            Image(
                painter = painterResource(R.drawable.eink_ic_keyboard_arrow_right),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(colors.secondaryContentColor),
            )
        }
    }
}
```

改后：

```kotlin
/**
 * 选项行（整行点击，按压反色）：所在面板（其它/缓存）以
 * contentHorizontalPadding = 0 装载，行天然铺满屏幕宽度——按压块与
 * 点击区随之满宽；行高固定 48dp，内边距为标签左缘 16dp、箭头右缘
 * 24dp（m+s，与 [ToggleRow] 开关块边框对齐）。委托 DS [EInkListItem]。
 */
@Composable
private fun OptionRow(label: String, onClick: () -> Unit) {
    EInkListItem(
        headline = label,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        contentPadding = PaddingValues(start = EInkSpacing.m, end = EInkSpacing.m + EInkSpacing.s),
    )
}
```

`SourceMenuActionRow` 的函数体（`EInkPressBlock(...)` 整段）替换为：

```kotlin
    EInkListItem(
        headline = label,
        onClick = onClick,
        trailing = null,
        headlineMaxLines = 1,
    )
```

加 import：`io.legado.app.eink.designsystem.content.EInkListItem`；`PaddingValues` 若文件尚未导入则加 `androidx.compose.foundation.layout.PaddingValues`。

- [x] **Step 5: `WebDavSyncScreen.kt` 删除 `WebDavConfigRow` 并直接调用**

删除整个函数（从 `/**` 注释起，到函数右花括号）：

```kotlin
/**
 * 配置行：与「我的」页设置行同款「主信息 + 副信息」结构（副信息为当前
 * 值），尾部右箭头为可编辑标识，整行点击弹编辑框；按压瞬时反色（§35）。
 */
@Composable
private fun WebDavConfigRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    EInkPressBlock(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) { colors, _ ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EInkText(
                    text = label,
                    style = EInkTheme.typography.titleMedium,
                    color = colors.contentColor,
                )
                EInkText(
                    text = value,
                    style = EInkTheme.typography.bodyMedium,
                    color = colors.secondaryContentColor,
                    modifier = Modifier.padding(top = EInkSpacing.xxs),
                )
            }
            Spacer(modifier = Modifier.padding(start = EInkSpacing.s))
            Image(
                painter = painterResource(R.drawable.eink_ic_keyboard_arrow_right),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(colors.secondaryContentColor),
            )
        }
    }
}
```

调用处：

```kotlin
                        WebDavConfigRow(
                            label = field.label,
                            value = state.config.displayValue(field),
                            onClick = { editing = field },
                        )
```

改为：

```kotlin
                        EInkListItem(
                            headline = field.label,
                            supportingText = state.config.displayValue(field),
                            headlineStyle = EInkTheme.typography.titleMedium,
                            contentPadding = PaddingValues(
                                horizontal = EInkSpacing.m,
                                vertical = EInkSpacing.m,
                            ),
                            onClick = { editing = field },
                        )
```

加 import：`androidx.compose.foundation.layout.PaddingValues`（若未导入）与 `io.legado.app.eink.designsystem.content.EInkListItem`。

- [x] **Step 6: 组件画廊加样例**

把下面一项插到 `item(key = "control-slider") {` 之前（即 Task 1 的 `content-empty` 之后）：

```kotlin
                item(key = "content-listitem") {
                    SectionHeader("Content · 列表项（默认箭头 / 无尾部 / 固定行高）")
                    ListItemSamples()
                }
```

把下面的函数插到 `EmptyStateSample()` 之后、`// Control` 分隔注释之前：

```kotlin
/** 列表项样例：三种在用形态——带副文案与箭头、无尾部的菜单动作行、固定行高的选项行。 */
@Composable
private fun ListItemSamples() {
    Column(modifier = Modifier.fillMaxWidth()) {
        EInkListItem(
            headline = "设置项（副文案 + 右箭头）",
            supportingText = "副文案：当前值或说明",
            headlineStyle = EInkTheme.typography.titleMedium,
            contentPadding = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
            onClick = {},
        )
        EInkHorizontalDivider()
        EInkListItem(
            headline = "菜单动作行（无尾部，按压反色）",
            headlineStyle = EInkTheme.typography.bodyLarge,
            trailing = null,
            onClick = {},
        )
        EInkHorizontalDivider()
        EInkListItem(
            headline = "选项行（固定 48dp）",
            modifier = Modifier.height(48.dp),
            contentPadding = PaddingValues(start = EInkSpacing.m, end = EInkSpacing.m + EInkSpacing.s),
            onClick = {},
        )
    }
}
```

加 import：`androidx.compose.foundation.layout.PaddingValues` 与 `io.legado.app.eink.designsystem.content.EInkListItem`。

- [x] **Step 7: 清理未使用 import**

对 Step 2–6 改过的五个文件各跑常用命令④。本次改动可能新产生的未使用 import：`BookAssignPanel.kt`——`einkClickable`、`Role`（若勾选行之外不再使用，Task 4 之前勾选行仍在用 `Role`）；`MineScreen.kt`——`Image`、`painterResource`、`ColorFilter`、`EInkPressBlock`、`Spacer`、`size`；`ReaderMenus.kt`——`EInkPressBlock`；`WebDavSyncScreen.kt`——`Image`、`painterResource`、`ColorFilter`、`EInkPressBlock`、`Spacer`。以命令实际输出为准。

- [x] **Step 8: 构建、单测、静态核对**

Run: 常用命令①，完成后常用命令②。预期：`BUILD SUCCESSFUL`；`517`、`errors=0`、`failures=0`。

Run: 常用命令⑤，`<正则>` 为 `WebDavConfigRow`。预期 `exit=1`。

- [x] **Step 9: 暂存、空白检查、提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期恰好 6 个文件：1 个新增（`content/EInkListItem.kt`）、5 个修改。

Run: 常用命令③。预期两个 exit 均为 0。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "feat(eink-ds): 新增 EInkListItem 并收敛可点行骨架——我的/阅读/书架/WebDAV 五处手写行改委托 DS，菜单行获得按压反色" && git log --oneline -1
```

---

### Task 3: `EInkSwitchRow` 并收敛四份开关行

**Files:**
- Create: `M/designsystem/control/EInkSwitchRow.kt`
- Modify: `M/feature/reader/ReaderMenus.kt`（`ToggleRow` 函数体）
- Modify: `M/feature/home/PagingSettingsScreen.kt`（删除 `PagingToggleRow`，2 处调用改名）
- Modify: `M/feature/home/MineScreen.kt`（删除 `MineToggleRow`，3 处调用改名）
- Modify: `M/feature/home/WebDavSyncScreen.kt`（删除 `WebDavToggleRow`，1 处调用改名）
- Modify: `M/debug/ComponentGalleryScreen.kt`（新增一节样例）

**Interfaces:**
- Consumes: Task 2 的 `EInkListItem`；既有 `EInkButton`。
- Produces: `@Composable fun EInkSwitchRow(checked: Boolean, onToggle: () -> Unit, label: String, modifier: Modifier = Modifier, description: String? = null, enabled: Boolean = true, labelStyle: TextStyle = EInkTheme.typography.titleMedium, contentPadding: PaddingValues = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.m), checkedText: String = "开", uncheckedText: String = "关")`。参数名 `label` / `description` / `checked` / `enabled` / `onToggle` 与被替换的四个私有函数一致，调用点可一比一改名。

- [x] **Step 1: 新建 `EInkSwitchRow.kt`**

```kotlin
package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkListItem
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 尾部开关块宽度：容纳两字文案并留白，与现有各屏一致。 */
private val SwitchWidth = 64.dp

/**
 * 开关行（规范 §32 Switch）：左侧标签 + 可选副文案，尾部「开 / 关」块
 * 即开关本体。状态立即切换，无动画滑块。
 *
 * **只有尾部开关可点，整行不响应点击**（沿用现有各屏的触摸行为）。
 * 尾部块是选中态的 [EInkButton]：开启时轨道内缩实心（反色字），关闭
 * 时描边轨道；`Role.Switch`。
 *
 * 无障碍：开关块的无障碍名称是标签，状态是「开 / 关」文案的
 * `stateDescription`，读屏播报「标签，开关，开」——此前开关块只有
 * 「开 / 关」两个字，听不出是哪一项。
 *
 * 禁用时只有开关块弱化，标签与副文案颜色不变（[EInkListItem] 的纯布局
 * 行不随 `enabled` 变色）。
 *
 * @param checked 当前开关状态
 * @param onToggle 点击开关的回调（翻转由调用方提交）
 * @param label 标签文案
 * @param modifier 布局定位（如固定行高）；组件在其上追加 `fillMaxWidth`
 * @param description 副文案（行为说明）；null 不显示
 * @param enabled 开关是否可用
 * @param labelStyle 标签字号样式
 * @param contentPadding 行内边距
 * @param checkedText 开启态文案
 * @param uncheckedText 关闭态文案
 */
@Composable
fun EInkSwitchRow(
    checked: Boolean,
    onToggle: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
    labelStyle: TextStyle = EInkTheme.typography.titleMedium,
    contentPadding: PaddingValues = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
    checkedText: String = "开",
    uncheckedText: String = "关",
) {
    EInkListItem(
        headline = label,
        modifier = modifier,
        supportingText = description,
        headlineStyle = labelStyle,
        contentPadding = contentPadding,
        trailing = {
            EInkButton(
                text = if (checked) checkedText else uncheckedText,
                onClick = onToggle,
                enabled = enabled,
                selected = checked,
                role = Role.Switch,
                modifier = Modifier
                    .width(SwitchWidth)
                    // 必须合并：按钮的点击语义与这里同在一个布局节点上，外层
                    // 语义不合并会裂成「只有名称」和「只有点击动作」两个焦点
                    .semantics(mergeDescendants = true) {
                        contentDescription = label
                        stateDescription = if (checked) checkedText else uncheckedText
                    },
            )
        },
    )
}
```

- [x] **Step 2: `ReaderMenus.kt` 的 `ToggleRow` 改为委托**

整个函数（从 `/**` 注释起）替换为：

```kotlin
/**
 * 开关行：标签在左（纯展示），开/关块在右。所在面板（其它）以
 * contentHorizontalPadding = 0 装载，行自管内边距：标签左缘 16dp、
 * 开/关块右边框 24dp（m+s，与 [OptionRow] 箭头对齐）；行高固定 48dp
 * 与同面板选项行齐高、标签用正文档字号。委托 DS [EInkSwitchRow]。
 */
@Composable
internal fun ToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    EInkSwitchRow(
        label = label,
        checked = checked,
        onToggle = onToggle,
        labelStyle = EInkTheme.typography.bodyMedium,
        contentPadding = PaddingValues(start = EInkSpacing.m, end = EInkSpacing.m + EInkSpacing.s),
        modifier = Modifier.height(48.dp),
    )
}
```

加 import：`io.legado.app.eink.designsystem.control.EInkSwitchRow`。

- [x] **Step 3: `PagingSettingsScreen.kt`**

删除整个函数（从 `/**` 注释起）：

```kotlin
/**
 * 行为开关行（单行：开关名自明，无需副文案）：左侧开关名纯展示，
 * 右侧开/关块即开关本体（EInkButton，开启实心、Role.Switch）。
 */
@Composable
private fun PagingToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EInkText(
            text = label,
            style = EInkTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.padding(start = EInkSpacing.s))
        EInkButton(
            text = if (checked) "开" else "关",
            onClick = onToggle,
            modifier = Modifier.width(64.dp),
            selected = checked,
            role = Role.Switch,
        )
    }
}
```

两处调用把函数名 `PagingToggleRow(` 改为 `EInkSwitchRow(`，参数不动。加 import：`io.legado.app.eink.designsystem.control.EInkSwitchRow`。

- [x] **Step 4: `MineScreen.kt`**

删除整个 `MineToggleRow` 函数，原文：

```kotlin
/**
 * 行为开关行：与 [MineEntry] 同款「主信息 + 副信息」结构（纯展示），
 * 右侧开/关块即开关本体（EInkButton，开启实心，样式对齐阅读页
 * ToggleRow）。
 */
@Composable
private fun MineToggleRow(
    label: String,
    description: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            EInkText(
                text = label,
                style = EInkTheme.typography.titleMedium
            )
            EInkText(
                text = description,
                style = EInkTheme.typography.bodyMedium,
                color = EInkTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = EInkSpacing.xxs)
            )
        }
        Spacer(modifier = Modifier.padding(start = EInkSpacing.s))
        // 开/关块即开关本体（EInkButton，开启实心），行内文字纯展示
        EInkButton(
            text = if (checked) "开" else "关",
            onClick = onToggle,
            modifier = Modifier.width(64.dp),
            selected = checked,
            role = Role.Switch
        )
    }
}
```三处调用把 `MineToggleRow(` 改为 `EInkSwitchRow(`，参数不动。加 import：`io.legado.app.eink.designsystem.control.EInkSwitchRow`。

- [x] **Step 5: `WebDavSyncScreen.kt`**

删除整个 `WebDavToggleRow` 函数，原文：

```kotlin
/**
 * 行为开关行（「我的」页开关行同款结构）：左侧「主信息 + 副信息」纯
 * 展示，右侧开/关块即开关本体（EInkButton，开启实心、Role.Switch）。
 */
@Composable
private fun WebDavToggleRow(
    label: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            EInkText(
                text = label,
                style = EInkTheme.typography.titleMedium,
            )
            EInkText(
                text = description,
                style = EInkTheme.typography.bodyMedium,
                color = EInkTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = EInkSpacing.xxs),
            )
        }
        Spacer(modifier = Modifier.padding(start = EInkSpacing.s))
        EInkButton(
            text = if (checked) "开" else "关",
            onClick = onToggle,
            enabled = enabled,
            modifier = Modifier.width(64.dp),
            selected = checked,
            role = Role.Switch,
        )
    }
}
```调用处把 `WebDavToggleRow(` 改为 `EInkSwitchRow(`，参数不动。加 import：`io.legado.app.eink.designsystem.control.EInkSwitchRow`。

- [x] **Step 6: 组件画廊加样例**

把下面一项插到 `item(key = "control-search") {` 之前：

```kotlin
                item(key = "control-switch") {
                    SectionHeader("Control · 开关行（仅开关可点）")
                    SwitchRowSample()
                }
```

把下面的函数插到 `// Navigation` 分隔注释之前（即 `SampleTriggerButton()` 之后）：

```kotlin
/** 开关行样例：默认形态、带副文案、禁用态（仅开关变灰）。 */
@Composable
private fun SwitchRowSample() {
    var checked by rememberSaveable { mutableStateOf(true) }
    Column(modifier = Modifier.fillMaxWidth()) {
        EInkSwitchRow(checked = checked, onToggle = { checked = !checked }, label = "开关行（点右侧开 / 关）")
        EInkHorizontalDivider()
        EInkSwitchRow(
            checked = false,
            onToggle = {},
            label = "带副文案的开关行",
            description = "副文案说明这一项控制什么",
        )
        EInkHorizontalDivider()
        EInkSwitchRow(checked = true, onToggle = {}, label = "禁用态（只有开关变灰）", enabled = false)
    }
}
```

加 import：`io.legado.app.eink.designsystem.control.EInkSwitchRow`。

- [x] **Step 7: 清理未使用 import**

对 Step 2–6 改过的五个文件各跑常用命令④。本次改动可能新产生的未使用 import：`PagingSettingsScreen.kt`——`Spacer`、`width`、`Role`、`EInkButton`；`MineScreen.kt`、`WebDavSyncScreen.kt`——`Spacer`、`width`、`Role`、`EInkButton`；`ReaderMenus.kt`——`width`。以命令实际输出为准。

- [x] **Step 8: 构建、单测、静态核对**

Run: 常用命令①，完成后常用命令②。预期：`BUILD SUCCESSFUL`；`517`、`errors=0`、`failures=0`。

Run: 常用命令⑤，`<正则>` 为 `PagingToggleRow|MineToggleRow|WebDavToggleRow`。预期 `exit=1`。

- [x] **Step 9: 暂存、空白检查、提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期恰好 6 个文件：1 个新增（`control/EInkSwitchRow.kt`）、5 个修改。

Run: 常用命令③。预期两个 exit 均为 0。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "feat(eink-ds): 新增 EInkSwitchRow 并收敛四份开关行——尾部开关的无障碍名称带上标签与状态，外观不变" && git log --oneline -1
```

---

### Task 4: `EInkCheckbox` 与勾选行语义

**Files:**
- Create: `M/designsystem/control/EInkCheckbox.kt`
- Modify: `M/feature/bookshelf/BookAssignPanel.kt`（勾选行改 `toggleable`，删除 `CheckBoxSquare`）
- Modify: `M/debug/ComponentGalleryScreen.kt`（新增一节样例）

**Interfaces:**
- Consumes: 无。
- Produces: `@Composable fun EInkCheckbox(checked: Boolean, modifier: Modifier = Modifier)`——纯展示的 20dp 勾选方框，不响应点击。

- [x] **Step 1: 新建 `EInkCheckbox.kt`**

```kotlin
package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 勾选方框边长（触控热区由所在行承担）。 */
private val BoxSize = 20.dp

/** 选中态中心留白方点边长。 */
private val MarkSize = 8.dp

/**
 * 勾选方框（规范 §32 Checkbox）：未选 = 1dp `outline` 描边；选中 =
 * `onSurface` 实心 + 中心一枚 `background` 色小方点（即「黑底白标」，
 * 电泳屏上 1-bit 变换最锐利）。状态立即切换，零动画。
 *
 * 本组件只负责外观，**不响应点击**：点击热区由所在整行承担——20dp 远
 * 小于触控目标下限，行级点击才是墨水屏上可用的形态。所在行用
 * `Modifier.toggleable(value = checked, role = Role.Checkbox, …)` 承担
 * 点击与勾选态语义。
 *
 * @param checked 是否勾选
 * @param modifier 布局定位（尺寸、外边距）；组件在其上追加固定边长
 */
@Composable
fun EInkCheckbox(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = EInkTheme.colorScheme
    Box(
        modifier = modifier
            .size(BoxSize)
            .then(
                if (checked) {
                    Modifier.background(colors.onSurface, EInkShapes.small)
                } else {
                    Modifier.border(1.dp, colors.outline, EInkShapes.small)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Box(
                modifier = Modifier
                    .size(MarkSize)
                    .background(colors.background, EInkShapes.small)
            )
        }
    }
}
```

- [x] **Step 2: `BookAssignPanel.kt` 的勾选行**

行的修饰链：

```kotlin
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .einkClickable(
                            role = Role.Checkbox,
                            onClickLabel = group.name,
                        ) {
                            onToggle(group.groupId, !checked)
                        }
                        .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckBoxSquare(checked = checked)
```

改为：

```kotlin
                // 整行可点并承担勾选态语义：toggleable 让读屏播报
                // 「组名，复选框，已勾选 / 未勾选」，触摸行为与此前一致
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = { onToggle(group.groupId, it) },
                            indication = null,
                            interactionSource = NoRippleInteractionSource,
                        )
                        .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EInkCheckbox(checked = checked)
```

删除整个函数（连同它前面的 KDoc 与空行）：

```kotlin
/** 勾选方框：选中 = onSurface 实心 + 中心留白方点；未选 = 1dp outline 描边。零动画。 */
@Composable
private fun CheckBoxSquare(checked: Boolean) {
    val colors = EInkTheme.colorScheme
    Box(
        modifier = Modifier
            .size(20.dp)
            .then(
                if (checked) {
                    Modifier.background(colors.onSurface, EInkShapes.small)
                } else {
                    Modifier.border(1.dp, colors.outline, EInkShapes.small)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(colors.background, EInkShapes.small)
            )
        }
    }
}
```

加 import：`androidx.compose.foundation.selection.toggleable`、`io.legado.app.eink.designsystem.control.EInkCheckbox`、`io.legado.app.eink.designsystem.interaction.NoRippleInteractionSource`。

- [x] **Step 3: 组件画廊加样例**

把下面一项插到 `item(key = "control-search") {` 之前（即 Task 3 的 `control-switch` 之后）：

```kotlin
                item(key = "control-checkbox") {
                    SectionHeader("Control · 复选框（整行可点）")
                    CheckboxSample()
                }
```

把下面的函数插到 `SwitchRowSample()` 之后、`// Navigation` 分隔注释之前：

```kotlin
/** 勾选行样例：方框只负责外观，整行 toggleable 承担点击与勾选态语义。 */
@Composable
private fun CheckboxSample() {
    var checked by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { checked = it },
                indication = null,
                interactionSource = NoRippleInteractionSource,
            )
            .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EInkCheckbox(checked = checked)
        EInkText(
            text = "勾选行（读屏播报勾选状态）",
            modifier = Modifier.padding(start = EInkSpacing.s),
        )
        Spacer(modifier = Modifier.weight(1f))
        EInkText(
            text = "3 本",
            style = EInkTheme.typography.bodySmall,
            color = EInkTheme.colorScheme.outline,
        )
    }
}
```

加 import：`androidx.compose.foundation.selection.toggleable`、`io.legado.app.eink.designsystem.control.EInkCheckbox`、`io.legado.app.eink.designsystem.interaction.NoRippleInteractionSource`。

- [x] **Step 4: 清理未使用 import**

对 `BookAssignPanel.kt` 与 `ComponentGalleryScreen.kt` 各跑常用命令④。`BookAssignPanel.kt` 里 `background`、`border`、`EInkShapes` 可能因 `CheckBoxSquare` 删除而变为未使用；`einkClickable` 是否仍被使用取决于 Task 2 之后该文件其余代码。以命令实际输出为准。

- [x] **Step 5: 构建、单测、静态核对**

Run: 常用命令①，完成后常用命令②。预期：`BUILD SUCCESSFUL`；`517`、`errors=0`、`failures=0`。

Run: 常用命令⑤，`<正则>` 为 `CheckBoxSquare`。预期 `exit=1`。

- [x] **Step 6: 暂存、空白检查、提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期恰好 3 个文件：1 个新增（`control/EInkCheckbox.kt`）、2 个修改。

Run: 常用命令③。预期两个 exit 均为 0。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "feat(eink-ds): 新增 EInkCheckbox——归组面板勾选行改 toggleable，读屏可读出勾选状态" && git log --oneline -1
```

---

### Task 5: `EInkTabs` 与页签收敛

**Files:**
- Create: `M/designsystem/navigation/EInkTabs.kt`
- Modify: `M/feature/toc/TocScreen.kt`（`TocTabRow` 改为委托，删除 `TocTabItem` 与三个页签常量）
- Modify: `M/feature/reader/ReaderMenus.kt`（删除 `PanelTabRow`，边距调整弹框改直接调用）
- Modify: `M/debug/ComponentGalleryScreen.kt`（新增一节样例）

**Interfaces:**
- Consumes: 既有 `EInkText`、`einkClickable`。
- Produces: `@Composable fun EInkTabs(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier)`。

- [x] **Step 1: 新建 `EInkTabs.kt`**

```kotlin
package io.legado.app.eink.designsystem.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 页签段高（触控目标 ≥44dp，与顶栏动作按钮同档）。 */
private val TabHeight = 44.dp

/** 选中指示条高度。 */
private val IndicatorHeight = 3.dp

/** 页签行底部结构线高度：1dp 实灰，给下方内容一个视觉起点。 */
private val RuleHeight = 1.dp

/**
 * 文字页签行：底部一条结构线，各项等分宽度；选中项加粗 + 通底色 +
 * 文字下方一道指示条。
 *
 * 选中不只是加一条线，文字本身也进选中态（加粗、通底色；未选为次级
 * 灰、常规字重）——与列表行持久选中的表达同源（规范 §42：实心标记 +
 * 标题加粗，在墨水屏上比「去黑」可靠）。切换时行盒与基线都不变。
 *
 * **按压不做反色**：一枚页签横跨 1/3 屏宽、高 44dp，整块翻黑在墨水屏上
 * 过重（真机反馈）；点页签的反馈由内容区即时切换承担。本组件因此不走
 * [io.legado.app.eink.designsystem.interaction.EInkPressBlock]。
 *
 * 指示条**不进布局**：用文字自身的实测宽度在 `drawBehind` 里画，三个
 * 页签的文字基线恒定对齐、切换不跳字。这里刻意不用
 * `Modifier.width(IntrinsicSize.Min)`——CJK 的最小固有宽度是「最短可
 * 断行宽度」即一个字宽，会把标签压成逐字竖排。
 *
 * 无障碍：每项 `Role.Tab` 并暴露 `selected` 状态。
 *
 * @param labels 页签文案，从左到右
 * @param selectedIndex 当前选中的下标
 * @param onSelect 点击页签的回调，参数为下标
 * @param modifier 布局定位；组件在其上追加 [fillMaxWidth]
 */
@Composable
fun EInkTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        // 结构线先画：垫在页签之下，选中指示条覆盖它
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(RuleHeight)
                .background(EInkTheme.colorScheme.divider),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                EInkTab(
                    text = label,
                    selected = index == selectedIndex,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(index) },
                )
            }
        }
    }
}

/**
 * 单个文字页签（[EInkTabs] 私有件）：文字垂直居中，选中时在其下方画
 * 指示条。指示条的纵坐标由「段高 + 文字盒高」折半得到段底——文字盒在
 * 段内垂直居中，其下沿即段底。
 */
@Composable
private fun EInkTab(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val scheme = EInkTheme.colorScheme
    val contentColor = if (selected) scheme.onBackground else scheme.secondaryContent
    val density = LocalDensity.current
    val tabHeightPx = with(density) { TabHeight.toPx() }
    val indicatorHeightPx = with(density) { IndicatorHeight.toPx() }
    Box(
        modifier = modifier
            .height(TabHeight)
            // 必须合并：与随后的点击语义同在一个布局节点上，外层语义
            // 不合并会把「选中态」和「点击动作」裂成两个读屏焦点
            .semantics(mergeDescendants = true) { this.selected = selected }
            .einkClickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EInkText(
            text = text,
            style = EInkTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = contentColor,
            modifier = Modifier.drawBehind {
                if (!selected) return@drawBehind
                val bottom = (tabHeightPx + size.height) / 2f
                drawRect(
                    color = scheme.onBackground,
                    topLeft = Offset(0f, bottom - indicatorHeightPx),
                    size = Size(size.width, indicatorHeightPx),
                )
            },
        )
    }
}
```

- [x] **Step 2: `TocScreen.kt` 的 `TocTabRow` 改为委托**

先确认三个页签常量除页签外无引用：

Run: 常用命令⑤，`<正则>` 为 `TocTabHeight|TocTabIndicatorHeight|TocTabRuleHeight`。预期命中的行全部在 `TocScreen.kt` 的常量声明与 `TocTabRow` / `TocTabItem` 两个函数内（常量声明 3 行 + 函数内引用）。若有其他引用，停止并报告。

把 `TocTabRow` 与 `TocTabItem` 两个函数连同它们的 KDoc（从 `TocTabRow` 的 `/**` 起，到 `TocTabItem` 的右花括号）整体替换为：

```kotlin
/**
 * 标题下三段切换（目录 / 书签 / 笔记）：委托 DS [EInkTabs]，这里只把
 * [TocTab] 枚举映射成页签文案与下标。能力门控（0.6.0）：未声明能力的
 * Tab 段不渲染，下标随渲染中的段同步。
 */
@Composable
private fun TocTabRow(
    selected: TocTab,
    showBookmarks: Boolean,
    showNotes: Boolean,
    onSelect: (TocTab) -> Unit,
) {
    val tabs = buildList {
        add(TocTab.Chapters to "目录")
        if (showBookmarks) add(TocTab.Bookmarks to "书签")
        if (showNotes) add(TocTab.Notes to "笔记")
    }
    EInkTabs(
        labels = tabs.map { it.second },
        selectedIndex = tabs.indexOfFirst { it.first == selected }.coerceAtLeast(0),
        onSelect = { onSelect(tabs[it].first) },
    )
}
```

删除三个常量声明（连同各自的 KDoc）：

```kotlin
/** 标题下三段切换的段高（与顶栏动作按钮同档，触控目标 ≥44dp）。 */
private val TocTabHeight = 44.dp

/** 选中下划线（black indicator，规范 §14）高度。 */
private val TocTabIndicatorHeight = 3.dp

/** Tab 行底结构线高度：1dp 实灰（规范 §11），给下方列表一个视觉起点。 */
private val TocTabRuleHeight = 1.dp
```

加 import：`io.legado.app.eink.designsystem.navigation.EInkTabs`。

- [x] **Step 3: `ReaderMenus.kt` 删除 `PanelTabRow`，边距调整弹框改直接调用**

删除整个函数（连同 KDoc 与空行）：

```kotlin
/** 面板 Tab 行：选中项反白，按压瞬时反色，零动画直接切换。 */
@Composable
internal fun PanelTabRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = EInkSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(EInkSpacing.s),
    ) {
        labels.forEachIndexed { index, label ->
            EInkButton(
                text = label,
                onClick = { onSelect(index) },
                modifier = Modifier.weight(1f),
                selected = index == selected,
                style = EInkTheme.typography.bodyMedium,
                role = Role.Tab,
            )
        }
    }
}
```

调用处：

```kotlin
        PanelTabRow(
            labels = listOf("正文", "页眉", "页脚"),
            selected = selectedTab,
            onSelect = { selectedTab = it }
        )
```

改为（这是已批准的可见变化：按钮组 → 下划线式）：

```kotlin
        EInkTabs(
            labels = listOf("正文", "页眉", "页脚"),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it }
        )
```

加 import：`io.legado.app.eink.designsystem.navigation.EInkTabs`。

- [x] **Step 4: 组件画廊加样例**

把下面一项插到 `item(key = "nav-arrows") {` 之前（即 `nav-topbar` 之后）：

```kotlin
                item(key = "nav-tabs") {
                    SectionHeader("Navigation · 文字页签（下划线式）")
                    TabsSample()
                }
```

把下面的函数插到 `TopBarSamples()` 之前（`// Navigation` 分隔注释之后）：

```kotlin
/** 文字页签样例：点击切换，选中项加粗 + 指示条。 */
@Composable
private fun TabsSample() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier = Modifier.fillMaxWidth()) {
        EInkTabs(
            labels = listOf("目录", "书签", "笔记"),
            selectedIndex = selected,
            onSelect = { selected = it }
        )
        EInkText(
            text = "当前页签下标：$selected",
            style = EInkTheme.typography.bodyMedium,
            modifier = Modifier.padding(EInkSpacing.m)
        )
    }
}
```

加 import：`io.legado.app.eink.designsystem.navigation.EInkTabs`。

- [x] **Step 5: 清理未使用 import**

对 `TocScreen.kt`、`ReaderMenus.kt`、`ComponentGalleryScreen.kt` 各跑常用命令④。`TocScreen.kt` 里可能因页签提升而变为未使用的 import：`drawBehind`、`Offset`、`Size`、`LocalDensity`、`selected`、`Role`、`FontWeight`（取决于文件其余代码）；`ReaderMenus.kt` 里 `Arrangement` 视其余代码而定。以命令实际输出为准。

- [x] **Step 6: 构建、单测、静态核对**

Run: 常用命令①，完成后常用命令②。预期：`BUILD SUCCESSFUL`；`517`、`errors=0`、`failures=0`。

Run: 常用命令⑤，`<正则>` 为 `TocTabItem|PanelTabRow|TocTabHeight|TocTabIndicatorHeight|TocTabRuleHeight`。预期 `exit=1`。

- [x] **Step 7: 暂存、空白检查、提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期恰好 4 个文件：1 个新增（`navigation/EInkTabs.kt`）、3 个修改。

Run: 常用命令③。预期两个 exit 均为 0。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "feat(eink-ds): 新增 EInkTabs——目录页页签提升入 DS，边距调整弹框页签改下划线式" && git log --oneline -1
```

---

### Task 6: `EInkTextField` 与输入收敛

**Files:**
- Create: `M/designsystem/control/EInkTextField.kt`
- Modify: `M/designsystem/control/EInkSearchBar.kt`（`EInkSearchInputBar` 的输入内核）
- Modify: `M/designsystem/control/EInkDialog.kt`（KDoc 里「输入行暂不沉淀 DS」一句更正）
- Modify: `M/feature/home/WebDavSyncScreen.kt`（`WebDavFieldEditDialog`）
- Modify: `M/feature/bookshelf/ShelfGroupEntryMenu.kt`（`GroupNameEditDialog`）
- Modify: `M/feature/reader/selection/ReaderSelectionSheets.kt`（`ReaderThoughtDialog`）
- Modify: `M/debug/ComponentGalleryScreen.kt`（新增一节样例）

**Interfaces:**
- Consumes: 既有 `EInkText`。
- Produces（两个重载，除 `value` / `onValueChange` 的类型外参数相同）:
  - `@Composable fun EInkTextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String? = null, singleLine: Boolean = true, textStyle: TextStyle = EInkTheme.typography.bodyMedium, cursorBrush: Brush = SolidColor(EInkTheme.colorScheme.primary), keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default, visualTransformation: VisualTransformation = VisualTransformation.None)`
  - 同签名但 `value: TextFieldValue`、`onValueChange: (TextFieldValue) -> Unit`。

- [x] **Step 1: 新建 `EInkTextField.kt`**

```kotlin
package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 文本输入内核（规范 §21）：只包装 [BasicTextField] 的文字样式、光标、
 * 提示与键盘选项，**不带容器**——描边、背景、内边距由调用方决定。
 *
 * E-Ink 约束：光标不闪烁由主题根的 `LocalCursorBlinkEnabled` 统一关闭，
 * 无涟漪、无浮动标签、无动画下划线。焦点请求、自动聚焦、拉起键盘等
 * 逻辑一律留在调用方（各弹框的聚焦时机不同，不属于控件）。
 *
 * 提示文字在内容为空时叠在输入内容下层（同字号、次级内容色），与输入
 * 内容共用同一位置，聚焦后不会跳位。
 *
 * 两个重载对应 [BasicTextField] 的两种值类型（同 [EInkText] 对
 * `String` / `AnnotatedString` 的先例）：需要控制选区、组合区的调用方
 * 用 [TextFieldValue]，其余用 `String`。
 *
 * @param value 当前文本
 * @param onValueChange 文本变化回调
 * @param modifier 布局定位与焦点修饰（如 `focusRequester`）
 * @param hint 内容为空时显示的提示；null 不显示
 * @param singleLine 是否单行
 * @param textStyle 文字样式；颜色固定为 `onSurface`，不受入参颜色影响
 * @param cursorBrush 光标画刷
 * @param keyboardOptions 键盘类型与输入法动作
 * @param keyboardActions 输入法动作回调
 * @param visualTransformation 文本变换（如密码掩码）
 */
@Composable
fun EInkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    singleLine: Boolean = true,
    textStyle: TextStyle = EInkTheme.typography.bodyMedium,
    cursorBrush: Brush = SolidColor(EInkTheme.colorScheme.primary),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        textStyle = textStyle.copy(color = EInkTheme.colorScheme.onSurface),
        cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        decorationBox = { innerTextField ->
            EInkTextFieldHint(
                isEmpty = value.isEmpty(),
                hint = hint,
                hintStyle = textStyle,
                singleLine = singleLine,
                innerTextField = innerTextField,
            )
        },
    )
}

/** [EInkTextField] 的 `TextFieldValue` 重载：参数语义同 `String` 重载。 */
@Composable
fun EInkTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    singleLine: Boolean = true,
    textStyle: TextStyle = EInkTheme.typography.bodyMedium,
    cursorBrush: Brush = SolidColor(EInkTheme.colorScheme.primary),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        textStyle = textStyle.copy(color = EInkTheme.colorScheme.onSurface),
        cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        decorationBox = { innerTextField ->
            EInkTextFieldHint(
                isEmpty = value.text.isEmpty(),
                hint = hint,
                hintStyle = textStyle,
                singleLine = singleLine,
                innerTextField = innerTextField,
            )
        },
    )
}

/**
 * 输入区装饰：提示文字与输入内容叠放在同一盒子里。单行输入垂直居中
 * 对齐（与胶囊等定高容器配合），多行输入顶对齐。
 */
@Composable
private fun EInkTextFieldHint(
    isEmpty: Boolean,
    hint: String?,
    hintStyle: TextStyle,
    singleLine: Boolean,
    innerTextField: @Composable () -> Unit,
) {
    Box(
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
    ) {
        if (isEmpty && hint != null) {
            EInkText(
                text = hint,
                style = hintStyle,
                color = EInkTheme.colorScheme.onSurfaceVariant,
            )
        }
        innerTextField()
    }
}
```

- [x] **Step 2: `EInkSearchBar.kt` 的 `EInkSearchInputBar` 改用新内核**

把 `input = { … }` 这一整段（从 `input = {` 到与之配对的 `},`）替换为：

```kotlin
        input = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EInkSpacing.m),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 输入内核占满胶囊高度：点击热区与收敛前一致（原文本域覆盖
                // 整个内层行），文字由内核垂直居中，位置不变
                EInkTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .focusRequester(focusRequester),
                    hint = hint,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onImeAction() }),
                )
                if (onClear != null && value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .padding(start = EInkSpacing.s)
                            .einkClickable(
                                role = Role.Button,
                                onClickLabel = "清空输入",
                                onClick = onClear,
                            )
                            .padding(EInkSpacing.s),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.eink_ic_close),
                            contentDescription = null,
                            modifier = Modifier.size(ClearIconSize),
                            colorFilter = ColorFilter.tint(
                                EInkTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        },
```

被替换掉的旧内容是：外层 `Row(…padding(horizontal = EInkSpacing.m)…)` 里先一个 `Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart)`，其内 `if (value.isEmpty()) { EInkText(hint…) }` 与 `innerTextField()`，再是清空按钮 `Box`。清空按钮的代码原样保留，只是从 `BasicTextField` 的 `decorationBox` 里移到了与输入框同级的 `Row` 中。

把不再使用的 import 删掉：`androidx.compose.foundation.text.BasicTextField`、`androidx.compose.ui.graphics.SolidColor`（若文件内无其他使用）、`io.legado.app.eink.designsystem.content.EInkText`（提示文字已移入输入内核）。加 import：`androidx.compose.foundation.text.KeyboardActions` 与 `KeyboardOptions` 已在；`androidx.compose.foundation.layout.fillMaxHeight`（输入内核占满 44dp 胶囊高度——原文本域覆盖整个内层行，不加会把纵向点击热区缩到文字行高）；新增 `io.legado.app.eink.designsystem.control.EInkTextField` 与本文件同包，**不需要 import**。

同时删除文件里那段悬空的 KDoc（第 40–46 行，位于 `EInkSearchInputBar` 真正的 KDoc 之前）：

```kotlin
/**
 * 搜索条（搜索页输入样式）。
 *
 * 几何规格固定：外层高 64dp + 水平 16dp 内边距，输入框高 44dp、
 * 1dp 描边两端圆角（胶囊形，EInkShapes.capsule），右侧可选动作槽。
 * 首页搜索入口已收敛为顶栏搜索图标，提示条样式已下线。
 */
```

同一个文件里 `EInkDialog` 的 KDoc 还写着输入行没有沉淀进 DS，一并更正。改前：

```kotlin
 * 组合契约：必须组合在全屏容器（Screen 根 Box）的子级，不得放进滚动或
 * 受限容器——覆盖与点击拦截范围以组合位置为准。内容（表单、输入行、
 * 说明文字）由调用方在 [content] 插槽组合；输入行暂不沉淀 DS（等第二个
 * 消费者），参照 EInkSearchBar 的 BasicTextField decorationBox 写法自行组合。
```

改后：

```kotlin
 * 组合契约：必须组合在全屏容器（Screen 根 Box）的子级，不得放进滚动或
 * 受限容器——覆盖与点击拦截范围以组合位置为准。内容（表单、输入行、
 * 说明文字）由调用方在 [content] 插槽组合；输入行用 [EInkTextField]
 * 组合（无容器内核，描边与内边距由调用方决定）。
```

- [x] **Step 3: `WebDavSyncScreen.kt` 的 `WebDavFieldEditDialog`**

```kotlin
            BasicTextField(
                value = textValue,
                onValueChange = { textValue = it },
                singleLine = true,
                cursorBrush = SolidColor(EInkTheme.colorScheme.onSurface),
                textStyle = EInkTheme.typography.bodyLarge.copy(
                    color = EInkTheme.colorScheme.onSurface
                ),
                visualTransformation = if (isPassword && !passwordVisible) {
                    PasswordVisualTransformation(mask = '•')
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = if (isPassword) {
                    KeyboardOptions(keyboardType = KeyboardType.Password)
                } else {
                    KeyboardOptions.Default
                },
                // 文本域自带焦点节点：仅挂 focusRequester（勿加 focusable，
                // 会另立焦点节点抢走 requestFocus，文本域仍无光标）
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )
```

改为：

```kotlin
            EInkTextField(
                value = textValue,
                onValueChange = { textValue = it },
                textStyle = EInkTheme.typography.bodyLarge,
                cursorBrush = SolidColor(EInkTheme.colorScheme.onSurface),
                visualTransformation = if (isPassword && !passwordVisible) {
                    PasswordVisualTransformation(mask = '•')
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = if (isPassword) {
                    KeyboardOptions(keyboardType = KeyboardType.Password)
                } else {
                    KeyboardOptions.Default
                },
                // 文本域自带焦点节点：仅挂 focusRequester（勿加 focusable，
                // 会另立焦点节点抢走 requestFocus，文本域仍无光标）
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )
```

删 import `androidx.compose.foundation.text.BasicTextField`，加 import `io.legado.app.eink.designsystem.control.EInkTextField`。

- [x] **Step 4: `ShelfGroupEntryMenu.kt` 的 `GroupNameEditDialog`**

```kotlin
            BasicTextField(
                value = textValue,
                onValueChange = { textValue = it },
                singleLine = true,
                cursorBrush = SolidColor(EInkTheme.colorScheme.onSurface),
                textStyle = EInkTheme.typography.bodyLarge.copy(color = EInkTheme.colorScheme.onSurface),
                // 文本域自带焦点节点：仅挂 focusRequester（勿加 focusable，
                // 会另立焦点节点抢走 requestFocus，文本域仍无光标）
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
```

改为：

```kotlin
            EInkTextField(
                value = textValue,
                onValueChange = { textValue = it },
                textStyle = EInkTheme.typography.bodyLarge,
                cursorBrush = SolidColor(EInkTheme.colorScheme.onSurface),
                // 文本域自带焦点节点：仅挂 focusRequester（勿加 focusable，
                // 会另立焦点节点抢走 requestFocus，文本域仍无光标）
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
```

删 import `androidx.compose.foundation.text.BasicTextField`，加 import `io.legado.app.eink.designsystem.control.EInkTextField`。

- [x] **Step 5: `ReaderSelectionSheets.kt` 的 `ReaderThoughtDialog`**

```kotlin
                BasicTextField(
                    value = note,
                    onValueChange = { note = it },
                    textStyle = EInkTheme.typography.bodyMedium.copy(
                        color = EInkTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(EInkTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
```

改为（容器 `Box`——描边、内边距、96–168dp 高度、滚动——原样保留）：

```kotlin
                EInkTextField(
                    value = note,
                    onValueChange = { note = it },
                    singleLine = false,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
```

同时更正该函数 KDoc 里关于输入行来源的三行（改前）：

```kotlin
 * 预览文本取本地选区/快照命中 run，不经端口。输入行参照 EInkSearchInputBar
 * 的 BasicTextField 写法（输入行暂不沉淀 DS）；IME 避让由 EInkDialog 自带
 * imePadding 承担。
```

改为：

```kotlin
 * 预览文本取本地选区/快照命中 run，不经端口。输入内核用 DS
 * [EInkTextField]（描边容器由本弹框组合）；IME 避让由 EInkDialog 自带
 * imePadding 承担。
```

删 import `androidx.compose.foundation.text.BasicTextField`、`androidx.compose.ui.graphics.SolidColor`（若无其他使用），加 import `io.legado.app.eink.designsystem.control.EInkTextField`。

- [x] **Step 6: 组件画廊加样例**

把下面一项插到 `item(key = "control-dialog") {` 之前（即 `control-search` 之后）：

```kotlin
                item(key = "control-textfield") {
                    SectionHeader("Control · 文本输入（无容器内核 / 多行带描边）")
                    TextFieldSamples()
                }
```

把下面的函数插到 `SearchSamples()` 之后：

```kotlin
/** 文本输入样例：单行无容器、多行带描边容器，容器由调用方组合。 */
@Composable
private fun TextFieldSamples() {
    var single by rememberSaveable { mutableStateOf("") }
    var multi by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = EInkSpacing.m),
        verticalArrangement = Arrangement.spacedBy(EInkSpacing.s)
    ) {
        EInkTextField(
            value = single,
            onValueChange = { single = it },
            modifier = Modifier.fillMaxWidth(),
            hint = "单行输入（无容器）",
            textStyle = EInkTheme.typography.bodyLarge
        )
        EInkTextField(
            value = multi,
            onValueChange = { multi = it },
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, EInkTheme.colorScheme.outline, EInkShapes.small)
                .padding(8.dp)
                .heightIn(min = 96.dp),
            singleLine = false
        )
    }
}
```

加 import：`androidx.compose.foundation.layout.heightIn`、`io.legado.app.eink.designsystem.control.EInkTextField`。

- [x] **Step 7: 清理未使用 import**

对 Step 2–6 改过的五个文件各跑常用命令④。以命令实际输出为准，只删本次改动新产生的。

- [x] **Step 8: 构建、单测、静态核对**

Run: 常用命令①，完成后常用命令②。预期：`BUILD SUCCESSFUL`；`517`、`errors=0`、`failures=0`。

Run: 常用命令⑤，`<正则>` 为 `BasicTextField\(`。预期恰好 2 行命中，都在 `main/java/io/legado/app/eink/designsystem/control/EInkTextField.kt` 内。

- [x] **Step 9: 暂存、空白检查、提交**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git status --short
```

预期恰好 7 个文件：1 个新增（`control/EInkTextField.kt`）、6 个修改。

Run: 常用命令③。预期两个 exit 均为 0。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git commit -q -m "feat(eink-ds): 新增 EInkTextField——三处弹框输入与搜索条改用 DS 输入内核，外观不变" && git log --oneline -1
```

---

### Task 7: 收尾——lint、终态核对、宿主指针、交付说明

**Files:**
- Modify: `M/debug/ComponentGalleryScreen.kt`（类 KDoc 的章节清单）
- Modify: `M/feature/bookshelf/BookshelfStylePanel.kt`（`ChoiceRow` 的 KDoc 更正，不动代码）
- Modify: 宿主根 `eink-lib`（子模块指针）

- [x] **Step 1: 更新画廊 KDoc 的章节清单**

```kotlin
 * 即时目视验证：灰阶与语义色、形状、按压/选中/禁用交互、内容组件、
 * 滑条、按钮与搜索条、顶栏两种动作模式、翻页箭头/页码、底部操作栏、
 * 固定页分页联动、封面占位。
```

改为：

```kotlin
 * 即时目视验证：灰阶与语义色、形状、按压/选中/禁用交互、内容组件、
 * 空态与列表项、滑条、按钮、开关行与复选框、搜索条与文本输入、
 * 对话框、顶栏两种动作模式、文字页签、翻页箭头/页码、底部操作栏、
 * 固定页分页联动、封面占位。
```

`BookshelfStylePanel.kt` 里 `ChoiceRow` 的 KDoc 声称「同值点击不提交」，但 `ChoiceRow` 与 `EInkSegmentedButton` 的代码都没有这层防护（`onSelect` 无条件回调），只改注释。改前：

```kotlin
/**
 * 二选一配置行（2026-10-17 统一）：标签 + [EInkSegmentedButton]
 * 多状态组合按钮（轨道相连两端圆角、选中圆角矩形实心高亮）；
 * 同值点击不提交。
 */
```

改为：

```kotlin
/**
 * 二选一配置行（2026-10-17 统一）：标签 + [EInkSegmentedButton]
 * 多状态组合按钮（轨道相连两端圆角、选中圆角矩形实心高亮）。
 * 点击已选中段同样回调 [onSelect]，同值是否生效由调用方的状态比较决定。
 */
```

- [x] **Step 2: 模块 lint**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && ANDROID_HOME="C:\\Users\\laiguizhong\\AppData\\Local\\Android\\Sdk" ./gradlew.bat :modules:eink:lintDebug -Pkotlin.daemon.jvmargs=-Xmx4g --console=plain 2>&1 | grep -v "^w: " | tail -40
```

预期 `BUILD SUCCESSFUL`。报告在 `eink-lib/modules/eink/build/reports/lint-results-debug.html`（与 `.xml`）。若 lint 失败或有新告警，逐条对照是否由本步的六个新文件或改动行引起：是则修，否则如实写进交付说明、不顺手修。（执行结果：`BUILD FAILED`——4 个 Error 全在未改动的 `ReaderViewModel.kt:1563`，本步新文件与改动行零告警，按本条不修，详见设计文档「实施结果与偏差」。）

- [x] **Step 3: 终态静态核对**

Run: 常用命令⑤，`<正则>` 为 `CenterMessage|EmptyBookshelf|WebDavConfigRow|PagingToggleRow|MineToggleRow|WebDavToggleRow|CheckBoxSquare|TocTabItem|PanelTabRow`。预期 `exit=1`。

Run: 常用命令⑤，`<正则>` 为 `BasicTextField\(`。预期恰好 2 行，均在 `EInkTextField.kt`。

保留的薄包装函数体核对：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib/modules/eink/src/main/java/io/legado/app/eink/feature && grep -n -A14 -E "fun (MenuActionRow|MineEntry|OptionRow|SourceMenuActionRow|ToggleRow|TocTabRow)\(" bookshelf/BookAssignPanel.kt home/MineScreen.kt reader/ReaderMenus.kt toc/TocScreen.kt
```

预期：六个函数体都只有对 `EInkListItem` / `EInkSwitchRow` / `EInkTabs` 的调用，没有 `EInkPressBlock`、`Row(…padding…)` 之类手写布局。

- [x] **Step 4: 最后一轮构建与单测**

Run: 常用命令①，完成后常用命令②。预期：`BUILD SUCCESSFUL`；`517`、`errors=0`、`failures=0`。

- [x] **Step 5: 提交画廊 KDoc、推进宿主指针**

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules/eink-lib && git add -A modules/eink/src && git diff --cached --check && git commit -q -m "docs(eink-ds): 组件画廊章节清单补齐本步新增的六节，ChoiceRow 注释更正为与代码一致" && git log --oneline -8 && git status --short
```

预期：`git log` 最上 7 条是 Task 1–6 的六个提交加这一条；`git status` 无输出。

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git add eink-lib && git diff --cached --name-status
```

预期只有一行 `M	eink-lib`。然后（哈希由命令替换取子模块 HEAD，不手填）：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git commit -q -m "chore(eink): 抬 eink-lib 指针至 eink/lib $(git -C eink-lib rev-parse --short HEAD)（designsystem 补齐六个基础控件并收敛手写实现）" && git log --oneline -1
```

- [x] **Step 6: 文档提交**

把本计划里所有步骤勾选为 `[x]`，然后在宿主根：

```bash
cd /d/Projects/AndroidProjects/EssentialReader-eink-port-md3-modules && git add docs/superpowers/specs/2026-12-19-eink-designsystem-controls-design.md docs/superpowers/plans/2026-12-19-eink-designsystem-controls.md && git commit -q -m "docs(eink): designsystem 补齐基础控件设计与实施计划——三步整改第 2 步" && git log --oneline -3 && git status --short
```

预期：`git status` 只剩此前就存在的未跟踪文件（`.zcodeignore`、`docs/superpowers/plans/2026-12-17-eink-in-page-note-popup.md`）。

- [x] **Step 7: 交付说明**

按 AGENTS.md「交付说明」四项写：职责范围（六个控件 + 收敛清单：删除 9 个手写实现、6 个改为委托）、设计取舍（像素保持、`enabled` 边界、两处可见变化、保留薄包装的理由）、实际运行的验证与结果（六个提交各自的构建与 517 例、lint 结果、静态核对）、未验证风险（真机清单逐项；无 Compose UI 测试；CI 不跑模块单测）。真机清单见设计文档「行为基线与验证」一节。

## 验证缺口说明

- 模块单测是纯 JVM，没有 Compose UI 测试基建：本计划的验证只能证明「编译通过、既有 517 例不回退、手写实现已清除」，证明不了像素。视觉回归靠组件画廊与真机清单。
- CI 的 `verify.yml` 不执行 `:modules:eink` 的任何任务，本计划全部结果只有本地效力。
