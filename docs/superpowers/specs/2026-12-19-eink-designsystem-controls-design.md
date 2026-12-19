# designsystem 补齐基础控件（三步整改第 2 步）设计

日期：2026-12-19
分支：子模块 `eink-lib`（`eink/lib`，基点 `471b3d1e6`）；宿主 `eink/port/md3/modules` 仅推进指针。
状态：已实施（2026-12-20，未推送）；实施偏差见「实施结果与偏差」

## 背景与目标

第 1 步清掉了 designsystem 里的产品策略与空转抽象。designsystem 仍然不完整：开关、列表项、空态、文本输入、复选框、文字页签这些基础控件缺失，feature 只能手写，已出现跨 feature 的重复骨架。

本步目标：

1. designsystem 新增六个基础控件，挂在规范既有条目上（§60 List Item、§32 Selection Controls、§34 Empty State、§21 Text Input）。
2. 收敛**跨 feature** 的重复手写实现，调用点改用 DS 控件。
3. 除两处已批准的可见变化外，各调用点外观与触摸行为不变。

## 已确认决策

| 决策点 | 结论 |
|---|---|
| 迁移策略 | 收敛重复、像素保持：DS 控件的参数只开给有两个以上真实消费者的差异点；规范要求但暂无消费者的能力（`leading` 槽、`selected` 态）不加 |
| 可见变化 1 | 菜单动作行（`MenuActionRow`，6 处）迁移后获得 DS 标准按压反色——它目前是全模块唯一没有按压反馈的可点行 |
| 可见变化 2 | `PanelTabRow` 改用下划线式 `EInkTabs`。**位置更正**：它用在阅读界面「边距调整」弹框内的「正文 / 页眉 / 页脚」三个页签，不是阅读主菜单 |
| 单 feature 专属行 | `LabeledSettingRow`、`WeightSettingRow`、`ChoiceButtons`、`FontListRow`、`FilterMenuRow`、`ChoiceRow` 各只有一个实现、只在一个文件内使用，属规范 §44 的 Feature Component，留在 feature |
| 禁用态 | `MenuActionRow` 的 6 处调用全部是启用态，迁移不产生禁用态的可见变化 |
| 版本注释 | 第 1 步删除的 public 类型留到下次写 0.8.6 条目时一并登记，本步不动 `build.gradle.kts` |
| 执行与提交 | 沿用第 1 步：本会话内执行，每个控件在 `eink/lib` 上单独提交，最后推进宿主指针，文档另起 `docs(eink)` 提交，不推送 |

## 盘点结论与范围

| 族 | 现有手写实现 | 调用点 | 处理 |
|---|---|---|---|
| 空态 | `CenterMessage` ×3（逐字节相同）、`EmptyBookshelf` | 7 | → `EInkEmptyState`；`EmptyWithCurrent` 是「常驻行 + 说明」组合，留在 feature 并改用它 |
| 开关行 | `ToggleRow`、`PagingToggleRow`、`MineToggleRow`、`WebDavToggleRow` | 10 | → `EInkSwitchRow` |
| 可点行 | `MineEntry`、`OptionRow`、`SourceMenuActionRow`、`MenuActionRow`、`WebDavConfigRow` | 21 | → `EInkListItem` |
| 复选框 | `CheckBoxSquare` | 1 | → `EInkCheckbox`（规范 §32 点名的基础控件，自书架归组面板提升） |
| 文字页签 | `TocTabRow` / `TocTabItem`、`PanelTabRow` | 2 | → `EInkTabs`（以目录页下划线式为准） |
| 文本输入 | 三处手写 `BasicTextField` + DS 搜索条内一处 | 4 | → `EInkTextField` |

合计约 45 处调用点、13 个既有文件。单 feature 专属的 6 个行组件（25 处调用）不在范围内。

## 控件设计

所有新控件零 Material 依赖，只用既有 DS 原语（`EInkText`、`EInkPressBlock`、`EInkButton`、`einkClickable`、主题 token），KDoc 写全。

### 1. `EInkEmptyState` — `designsystem/content/EInkEmptyState.kt`

```kotlin
@Composable
fun EInkEmptyState(text: String, modifier: Modifier = Modifier)
```

`Box(modifier.fillMaxSize(), Center) { EInkText(text, bodyLarge) }`，与三份 `CenterMessage` 及 `EmptyBookshelf` 逐项相同。规范 §34 的 Icon / Description / Action 槽暂无消费者，不加。

迁移：换源、搜索、目录三份 `CenterMessage` 与书架 `EmptyBookshelf` 删除，7 处调用直接改用 `EInkEmptyState`。

### 2. `EInkSwitchRow` — `designsystem/control/EInkSwitchRow.kt`

```kotlin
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
)
```

内部委托 `EInkListItem`（`onClick = null`，`trailing` 放尾部开关）。尾部开关与现有四份实现逐字段一致：`EInkButton`、宽 64dp、`selected = checked`、`Role.Switch`。**只有尾部开关可点，整行不可点**，与现状相同。

| 现有实现 | 迁移后的参数 |
|---|---|
| `PagingToggleRow`（2 处） | 全部默认值，直接调用，原函数删除 |
| `MineToggleRow`（3 处） | 加 `description`，直接调用，原函数删除 |
| `WebDavToggleRow`（1 处） | 加 `description`、`enabled`，直接调用，原函数删除 |
| `ToggleRow`（阅读「其它」面板，4 处） | 保留为 feature 私有薄包装：`labelStyle = bodyMedium`、`contentPadding = PaddingValues(start = 16.dp, end = 24.dp)`、`modifier = Modifier.height(48.dp)` |

已知微小差异：现状只有 `ToggleRow` 在标签与开关之间没有 8dp 间隙，迁移后统一有。标签都是短文案且左对齐，间隙只让标签的可用换行宽度少 8dp，无可感知变化。

### 3. `EInkListItem` — `designsystem/content/EInkListItem.kt`

```kotlin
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
)
```

- `onClick` 非空：整行是 `EInkPressBlock`（按压反色、`Role.Button`）；为 null：纯布局行，不响应点击。
- `enabled` 只作用于可点行（禁用态整行弱化、不可点）；纯布局行的文字颜色不随 `enabled` 变化，禁用态由尾部控件自己表达——WebDAV 开关行禁用时现状就是只有开关变灰、标签不变，迁移后保持一致。
- 结构：`Column(weight 1)`（标题 + 可选副文案）→ 8dp 间隙 → 尾部槽。副文案固定 `bodyMedium` + 次级内容色、上距 2dp。
- `trailing` 默认是右箭头 `EInkListItemArrow`（公开组件：24dp、`eink_ic_keyboard_arrow_right`、随按压反色）；传 `null` 不显示尾部。

| 现有实现 | 迁移后的参数 | 可见变化 |
|---|---|---|
| `MenuActionRow`（书架 6 处） | 保留为 feature 薄包装（两个文件共用），委托时传 `trailing = null`、`headlineStyle = bodyLarge`、`onClickLabel = text`；6 处调用不动 | **获得按压反色**（已批准） |
| `SourceMenuActionRow`（阅读 2 处） | `trailing = null`、`headlineMaxLines = 1`；保留私有薄包装 | 无 |
| `MineEntry`（我的 7 处） | `supportingText = sublabel`、`headlineStyle = titleMedium`、`contentPadding` 纵向 16dp；保留私有薄包装 | 无 |
| `WebDavConfigRow`（1 处） | 同 `MineEntry` 的形态，`supportingText = value`；直接调用，原函数删除 | 无 |
| `OptionRow`（阅读 5 处） | `modifier = Modifier.height(48.dp)`、`contentPadding = PaddingValues(start = 16.dp, end = 24.dp)`；保留私有薄包装 | 无（间隙同上，≤8dp） |

### 4. `EInkCheckbox` — `designsystem/control/EInkCheckbox.kt`

```kotlin
@Composable
fun EInkCheckbox(checked: Boolean, modifier: Modifier = Modifier)
```

原样提升 `CheckBoxSquare`：20dp；未选 = 1dp `outline` 描边；选中 = `onSurface` 实心 + 中心 8dp `background` 色方点；零动画。符合规范 §32「unchecked = outline，checked = black fill + white mark」。组件本身不响应点击，点击由所在行承担（与现状相同）。

迁移：归组面板的勾选行把 `einkClickable(role = Role.Checkbox, …)` 换成 `Modifier.toggleable(value = checked, role = Role.Checkbox, …)`，关闭涟漪指示。触摸行为不变（点整行切换），读屏能读出勾选状态。`CheckBoxSquare` 删除。

### 5. `EInkTabs` — `designsystem/navigation/EInkTabs.kt`

```kotlin
@Composable
fun EInkTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
)
```

以目录页 `TocTabRow` / `TocTabItem` 为准提升：底部 1dp `divider` 结构线；各项 44dp 高、等分宽；选中项 `titleMedium` 加粗 + `onBackground` 色 + 文字下方 3dp 指示条（`drawBehind` 绘制，不占布局）；未选 `secondaryContent` 色。`Role.Tab` + `semantics { selected }`。刻意无按压反馈（原 KDoc 记录的真机结论：整块反色在这类大组件上过重）。

迁移：
- 目录页：`TocTabRow` 保留为私有薄包装，负责把 `TocTab` 枚举映射成 `labels`；`TocTabItem` 删除；外观不变。
- 边距调整弹框：`PanelTabRow` 删除，直接调用 `EInkTabs`。**可见变化（已批准）**：由「36dp 描边按钮组、选中内缩实心块、`bodyMedium`」变为下划线式；弹框内容区两侧有 16dp 内边距，结构线两端距面板边缘 16dp。
- 顺手修正注释与代码不符：目录页 KDoc 的「2dp 下划线」改为 3dp（代码为准）。

### 6. `EInkTextField` — `designsystem/control/EInkTextField.kt`

两个重载（同 `BasicTextField`、同 `EInkText` 的先例），参数相同：

```kotlin
value: String /* 或 TextFieldValue */, onValueChange, modifier: Modifier = Modifier,
hint: String? = null,
singleLine: Boolean = true,
textStyle: TextStyle = EInkTheme.typography.bodyMedium,
cursorBrush: Brush = SolidColor(EInkTheme.colorScheme.primary),
keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
keyboardActions: KeyboardActions = KeyboardActions.Default,
visualTransformation: VisualTransformation = VisualTransformation.None,
```

只包 `BasicTextField` 内核：文字颜色固定 `onSurface`；空值时在输入内容下层叠 `hint`（同字号、`onSurfaceVariant` 色）。**不带容器**——描边、背景、内边距由调用方决定。焦点请求、自动聚焦、拉起键盘等逻辑一律留在调用方。

| 调用方 | 容器（留在调用方） | 传入参数 |
|---|---|---|
| `WebDavFieldEditDialog` | 无描边，行内边距横 16 / 纵 8 | `TextFieldValue` 重载；`bodyLarge`；光标 `onSurface`；密码掩码与键盘类型 |
| `GroupNameEditDialog` | 同上 | `TextFieldValue` 重载；`bodyLarge`；光标 `onSurface` |
| `ReaderThoughtDialog` | 1dp `outline` 描边、`small` 圆角、高 96–168dp、可滚动 | `String` 重载；`singleLine = false`；键盘动作为 Done |
| `EInkSearchInputBar`（DS） | 44dp 胶囊描边 | `String` 重载；键盘动作为 Search；清空按钮移到输入框右侧同级 |

光标颜色两种现状（`onSurface` / `primary`）经参数各自保留，不统一。迁移后外观不变。

### 7. 组件画廊

`debug/ComponentGalleryScreen.kt` 新增「行与输入」一节，含六个控件的样例（开关行、带/不带副文案的列表项、空态、勾选行、页签、单行输入），每个控件的任务各自补上自己的样例。

## 语义补齐（不改触摸行为）

- `EInkSwitchRow`：尾部开关的无障碍名称带上标签，状态用「开 / 关」文本作 `stateDescription`，读屏播报「标签，开关，开」。
- 勾选行：`toggleable` 暴露勾选状态。
- `EInkTabs`：`Role.Tab` + `selected`（目录页原有，随提升进入 DS）。

## 实施顺序与提交形态

风险由低到高，每个控件一个提交，画廊样例随各自的提交：`EInkEmptyState` → `EInkListItem` → `EInkSwitchRow`（建立在 `EInkListItem` 之上，必须排在其后）→ `EInkCheckbox` → `EInkTabs` → `EInkTextField` → 收尾（模块 lint、宿主指针、文档提交）。任一提交验证不过即停，不带病进入下一个。

## 行为基线与验证

行为基线 = 模块单测 **517 例**原样通过（本步是纯 UI 组合改动，没有可抽成纯函数的新逻辑，不新增单测）。每个控件一个提交，提交前：

| 验证 | 命令 | 通过标准 |
|---|---|---|
| 模块单测 + 宿主编译 | `:modules:eink:testDebugUnitTest :app:compileAppCoreDebugKotlin` | `BUILD SUCCESSFUL`，517 例不变 |
| 空白检查 | `git diff --cached --check` | 无输出 |
| 静态核对 | grep 已删除的手写实现：`CenterMessage`、`EmptyBookshelf`、`WebDavConfigRow`、`PagingToggleRow`、`MineToggleRow`、`WebDavToggleRow`、`CheckBoxSquare`、`TocTabItem`、`PanelTabRow` | 源码零命中 |
| 静态核对 | grep 保留的薄包装（`MenuActionRow`、`MineEntry`、`OptionRow`、`SourceMenuActionRow`、`ToggleRow`、`TocTabRow`）的函数体 | 只剩对 DS 控件的委托，无手写布局 |
| 静态核对 | grep `BasicTextField(` | 只剩 `EInkTextField.kt` 内两处 |

收尾后另跑一次模块 lint（`:modules:eink:lintDebug`），它不在 CI 里。

**真机清单**（装机后逐项看，本会话无法验证）：我的页（设置行、开关行）；翻页设置页；WebDAV 同步页；阅读「其它」面板（开关行、选项行）与边距调整弹框（**页签样式变化**）；书架长按菜单与归组面板（**按压反色**、勾选行）；目录页；换源 / 搜索空态；三个输入弹框与搜索页输入。

## 风险与未验证项

- **没有 Compose UI 测试基建**：模块单测是纯 JVM，视觉回归只能靠画廊和真机清单。约 45 处替换是机械改动，但不是零风险。
- **文本输入是风险最高的一项**：焦点、键盘、密码掩码行为保持原样，但 `decorationBox` 的写法变了，需要真机重点看三个弹框与搜索页。
- **边距调整弹框页签**是本步最明显的视觉变化，结构线不贴面板边缘；若真机上观感不佳，回退方案是该处恢复原来的按钮式 `PanelTabRow`（实现留在 git 历史里），其余控件不受影响。
- CI 仍不执行 `:modules:eink` 单测（既有缺口，第 3 步补）。

## 顺带的注释更正（不动行为）

盘点带出几处注释与代码不符，或在本步之后会过时的表述，一并改掉：

- `EInkDialog` 的 KDoc「输入行暂不沉淀 DS（等第二个消费者），参照 EInkSearchBar 的 BasicTextField decorationBox 写法自行组合」→ 改为指向 `EInkTextField`。
- `ReaderThoughtDialog` 的 KDoc「输入行参照 EInkSearchInputBar 的 BasicTextField 写法」→ 同上。
- `EInkSearchBar.kt` 里一段悬空的 KDoc（不附着任何声明的「搜索条」说明）→ 删除。
- `BookshelfStylePanel` 的 `ChoiceRow` KDoc 写「同值点击不提交」，但 `ChoiceRow` 与 `EInkSegmentedButton` 的代码都没有这层防护（`onSelect` 无条件回调）→ 改为如实描述。`ChoiceRow` 本身留在 feature，行为不动。

## 实施结果与偏差（2026-12-20）

按上表六个控件各一个提交落地，外加一条注释收尾提交（子模块 `eink/lib`：`fc0d3caf7`、`5245a3ad3`、`8440dadd6`、`afb2e5152`、`d6a2045f0`、`5770e2d84`、`487d36927`）。实施中有三处与本设计的字面不同：

1. **语义合并**：`EInkSwitchRow` 的开关块与 `EInkTabs` 的页签，外层语义写成 `semantics(mergeDescendants = true)`。按钮/页签的点击语义与传入的 `modifier` 同在一个布局节点上，外层语义不合并会裂成「只有名称/选中态」和「只有点击动作」两个读屏焦点。页签这一点同时修正了目录页原实现的同类缺陷（读屏播报有变化，视觉不变）。
2. **搜索条点击热区**：`EInkSearchInputBar` 的输入内核加 `fillMaxHeight()` 占满 44dp 胶囊。原实现的文本域覆盖整个内层行，按原样改成 `Row` 的同级子项会把纵向热区缩到文字行高。像素位置不变；横向 16dp 内边距带与清空钮左侧间距不再属于输入框热区（原属于）。
3. **模块 lint 不是绿的**：`:modules:eink:lintDebug` 失败，4 个 Error 全在未改动的 `ReaderViewModel.kt:1563`（`MissingPermission` 1 个 + `NewApi` 3 个——模块为供低 minSdk 宿主依赖声明 `minSdk 21`，该处直接调用 API 23/24）。另有 23 Warning / 5 Hint，六个新文件零告警，落在本步改动文件里的 2 项都在改动区间之外。属既有问题，本步不修。

验证：七个提交各跑一轮「模块单测 + 宿主编译」，517 例 × 7 轮零失败；被删的 9 个手写实现源码树零残留，`BasicTextField(` 只剩 `EInkTextField.kt` 内两处，6 个薄包装只剩委托。真机清单未验。

## 不在本设计内

- 视觉统一（各处行高、标签字号归一）与开关行整行可切换：独立的产品决定。
- 单 feature 专属的 6 个行组件本身。
- `EInkTopBar` / `EInkDialog` 的参数瘦身、文案本地化、灰阶色板。
