# designsystem 拆为独立 Gradle 模块（三步整改第 3 步）设计

日期：2026-12-20
分支：子模块 `eink-lib`（`eink/lib`，基点 `487d36927`）；宿主 `eink/port/md3/modules` 推进指针，并修改 `settings.gradle` 与 CI。
状态：设计定稿，待实施

## 背景与目标

前两步清掉了 designsystem 里的产品策略，补齐了基础控件。DS 现在依赖面很窄——只依赖 Compose、`activity-compose`、协程和一个用 Coil 的文件——但它仍是 `:modules:eink` 里的一个包，边界只靠约定。

本步目标：

1. DS 成为独立 Android library 模块 `:modules:eink-designsystem`，依赖方向由 Gradle 编译边界强制：DS 不声明对 eink 模块的依赖，反向引用直接编译失败。
2. DS 不再有进程级全局可变状态，不再依赖 Coil。跨项目复用时只带 Compose、`activity-compose` 与协程。
3. 两种既有消费形态保持可用：源码嵌入（含 AGP<9 宿主）与二进制 POM。
4. CI 执行两个模块的单测与 DS 模块 lint。
5. 运行时行为与外观零变化。

## 已确认决策

| 决策点 | 结论 |
|---|---|
| 拆分范围 | 拆模块 + 全部边界整理：`EInkModalPresence` 去全局化、4 个被 feature 引用的 internal 符号转正、`EInkAsyncImage` 移出 DS |
| 在场状态归属 | `EInkEngineRegistry` 持有实例（与按键枢纽同一归属），入口经 CompositionLocal 提供给 DS |
| CI 门禁 | 加 `:modules:eink:testDebugUnitTest`、`:modules:eink-designsystem:testDebugUnitTest`、`:modules:eink-designsystem:lintDebug`；运行时模块的既有 lint Error 不在本步处理 |
| 版本注释 | 写 0.8.6 条目（含第 1 步删除的 5 个公开类型），`version = "0.8.5"` 不动 |
| 提交方式 | 沿用前两步：直接在 `eink/lib` 提交并推进宿主指针，文档另起 `docs(eink)` 提交，不推送 |
| 通用目标 | 先拆 Android library 模块；出现非 Android 目标时再单独立项 commonMain |

## 落地方式

| 方式 | 说明 | 结论 |
|---|---|---|
| 先整理边界，再物理拆分 | 边界整理各自独立提交；迁移提交只做 `git mv` 与接线 | **采用**。每个提交可编译、可单独回滚，文件历史可追溯 |
| 一步到位 | 单个大提交建模块并带上全部修改 | 否决。`git mv` 与内容修改混杂，评审与 bisect 困难 |
| 按包分批迁移 | theme → interaction → … 逐包搬 | 否决。不到 40 个文件且依赖面窄，中间态需临时放宽可见性，还会短暂出现空壳模块 |

## 模块布局

```text
eink-lib/
  settings.gradle.kts              # 独立构建：增加 include(":modules:eink-designsystem")
  modules/
    eink/                          # 运行时：contract / app / feature / platform … 与 debug 画廊
    eink-designsystem/              # DS：theme / interaction / content / control / navigation / pager / refresh
      build.gradle.kts             # 主栈（AGP 9）
      build-agp8.gradle.kts        # AGP<9 宿主源码嵌入用，与主脚本逐段同步
      docs/                        # DS 规范与迁移计划（自 modules/eink/docs 迁入）
      src/main/res/drawable/       # 4 个 DS 自有矢量图标
      src/main/java/io/legado/app/eink/designsystem/
      src/test/java/io/legado/app/eink/designsystem/
```

| 项 | 取值 | 依据 |
|---|---|---|
| Gradle 路径 | `:modules:eink-designsystem` | 与插件化设计已确认的 `modules/eink-contract` 同一命名模式，两者可并存 |
| namespace | `io.legado.app.eink.designsystem` | 与 Kotlin 包一致；R 类随之变为该包下的 `R` |
| Maven 坐标 | `io.legado.app.eink:eink-designsystem`，版本与 `eink` 同步 | `eink` 的 POM 引用它 |
| SDK 与字节码 | `compileSdk 35`、`minSdk 21`、Java 17 字节码 / JDK 21 工具链 | 与 `:modules:eink` 相同的保守档约束（可被低 minSdk 宿主依赖、AAR 元数据地板） |
| 依赖 | `compose-bom`、`compose-ui`、`ui-graphics`、`foundation`、`runtime`、`activity-compose`、`coroutines-core`；测试 `junit`、`coroutines-test` | DS 现有 import 的全部外部面 |
| 发布 | release 单变体 + sources jar，`maven-publish` | 与 `:modules:eink` 相同 |
| 版本目录 | 继续共用 `modules/eink/gradle/libs.versions.toml` | 搬迁会同时牵动两个 settings 与移植手册，留待契约模块落地时一并处理 |

接线：

- `eink-lib/settings.gradle.kts` 与宿主 `settings.gradle` 各增加 include（宿主另配 `projectDir = eink-lib/modules/eink-designsystem`）。
- `:modules:eink` 两份构建脚本各加 `implementation(project(":modules:eink-designsystem"))`。宿主 `:app` 不加直接依赖——它本来就不 import DS。

## 边界整理（拆分前，在单模块内完成）

### 在场状态去全局化

现状：`object EInkModalPresence` 是 DS 里唯一的进程级可变全局。`EInkDialog` 登记它，`app` 的两个按键枢纽读它，4 个 feature 面板各手写一段 `DisposableEffect` 登记，`PagingSettingsScreen` 读 `isPresent`。

改后 DS 只定义类型、注入点与登记行为，不持有任何实例。定义放在新文件 `designsystem/control/EInkModalPresence.kt`（自 `EInkDialog.kt` 拆出）：

```kotlin
@Stable
class EInkModalPresence {
    var count: Int by mutableIntStateOf(0); private set
    val isPresent: Boolean get() = count > 0
    fun acquire() { count += 1 }
    fun release() { count -= 1 }
}

/** null = 宿主不观察页内模态；DS 的弹框照常工作，只是不登记。 */
val LocalEInkModalPresence: ProvidableCompositionLocal<EInkModalPresence?> = staticCompositionLocalOf { null }

/** 进入组合即登记在场、离开即注销。 */
@Composable
fun EInkModalPresenceEffect(presence: EInkModalPresence? = LocalEInkModalPresence.current) {
    if (presence == null) return
    DisposableEffect(presence) {
        presence.acquire()
        onDispose { presence.release() }
    }
}
```

- `EInkDialog` 内部改调 `EInkModalPresenceEffect()`。
- 运行时：`EInkEngineRegistry.modalPresence`（`val`，与 `keyEventHub` / `wheelHub` 并列）。它**不随 `install` 重置**——登记的生命周期归组合，不归引擎装配；这一点与枢纽不同，KDoc 写明。
- `EInkHostActivity.setContent` 用 `CompositionLocalProvider` 把实例下发到 `EInkTheme` 之外。
- 两个按键枢纽改读 `EInkEngineRegistry.modalPresence.isPresent`，与同处读取 `globalSettings` 的方式一致。
- 4 个 feature 面板的手写 `DisposableEffect` 换成 `EInkModalPresenceEffect()`；`PagingSettingsScreen` 在组合期取 `LocalEInkModalPresence.current` 存为局部值，回调里读。`ReaderScreen` 里那条未使用的 import 一并删除。

`CompositionLocal` 默认 `null` 而不是报错：观察模态是宿主的可选集成，DS 复用到别的项目时不应被迫先接一套按键路由。本运行时在入口恒提供实例，行为与现状逐项一致。

### 内部符号转正

拆成两个模块后 internal 对 feature 不可见，以下四个是 feature 正在使用的 DS 契约，去掉 `internal` 并补 KDoc：

| 符号 | feature 引用 | 作为公开契约的理由 |
|---|---|---|
| `EInkCloseButton` | 3 个文件 | 对话框与自组面板标题行共用的关闭钮 |
| `EInkInfoRowIconSize` | 书架列表行高计算 | 行高公式与组件同源，常量复制会静默失同步 |
| `OperationBarIconButtonMaxWidth` | 详情页响应式槽位 | 与操作栏按钮宽度规则同源 |
| `EInkListPagerState.awaitPositionReady()` | 目录页、字体设置页 | 分页状态使用协议的一部分 |

其余 internal（`sliderThumbWidth`、`settledPageCount`、`planFlowPageUp`、`createTypographySystem`、`FlowPageUpPlan`、`EInkSwipeDirection`、`EInkSwipeArbitration`、`EInkPalette`）无外部引用，保持 internal，拆分后成为真正的模块私有。

### Coil 封装件移出

`widget/EInkAsyncImage.kt` 是 DS 里唯一依赖 Coil 的文件，属于封面图片管线而非设计令牌或组件规范。移到 `feature/common`（包 `io.legado.app.eink.feature.common`），4 个使用方改 import。DS 的 `widget` 包随之清空删除。

## 物理迁移

一个提交完成，文件内容只改 R 的 import：

- `git mv` DS 的 38 个 Kotlin 文件（现有文件减 `EInkAsyncImage`，加上新增的 `EInkModalPresence.kt`）、7 个测试文件（6 个既有，加上新增的 `EInkModalPresenceTest`，3 例守护计数语义）、2 份 DS 文档（`eink-design-system-spec-v2.0.md`、`eink-design-system-v2-migration-plan.md`）。Kotlin 包名不变。
- 4 个图标（`eink_ic_arrow_back`、`eink_ic_close`、`eink_ic_keyboard_arrow_left`、`eink_ic_keyboard_arrow_right`）迁入 DS 模块；宿主与运行时的其他资源对它们零引用。
- DS 内 4 处 `io.legado.app.eink.R` 改为 `io.legado.app.eink.designsystem.R`。
- feature 有 8 个文件把 `eink_ic_arrow_back` 当顶栏返回图标用，改为引用 DS 模块的 R（import 别名）。`MineScreen` 的 KDoc 有一处对 `eink_ic_keyboard_arrow_right` 的文字提及，随手改为不含资源名的措辞。

## 发布与接入

- **二进制消费**：`eink` 的 POM 会多出 `eink-designsystem` 的运行时域依赖，与现有 Coil 依赖的传递方式相同（移植手册 §2A）。发布命令须两个模块都发。需要在编译期直接使用 DS 类型的宿主，自行添加该坐标。
- **源码嵌入**：宿主 settings 多挂一个模块；AGP<9 宿主两个模块都要选 `build-agp8.gradle.kts`。
- **文档**：README 的集成方式与文档分工表、`EINK-PORTING.md` §2 步骤 2/3 与 §2A 同步更新。
- **版本日志**：两份构建脚本同步写 0.8.6 条目，覆盖拆包形态、DS 去全局状态与去 Coil、第 1 步删除的 5 个公开类型、第 2 步新增的六个控件。`version` 不动。

## CI 与门禁

Verify 流水线的测试步骤追加三个任务；测试报告上传路径追加两个模块的产物目录。矩阵按产品各跑一遍，单次增量约一到两分钟。

DS 模块不设 lint baseline：现有 5 条 Warning（`EInkLoading` 的 `ModifierParameter`、`EInkPageSwipe` 的 `ComposableNaming`、`ImmediatePress` 两处 `MultipleAwaitPointerEventScopes`、`EInkOperationBarIcon` 的 `ConfigurationScreenWidthHeight`）不阻断，本步不修。

## 行为基线与验证

行为基线 = 模块单测原样通过（拆分后 DS 43 例 = 既有 40 + 新增 3，运行时 477 例）+ 宿主编译 + 真机冒烟。每个提交验证后再进入下一个。

| 验证 | 命令 | 通过标准 |
|---|---|---|
| 模块单测 + 宿主编译 | `:modules:eink:testDebugUnitTest :modules:eink-designsystem:testDebugUnitTest :app:compileAppCoreDebugKotlin` | `BUILD SUCCESSFUL`；整理阶段 520 例（基线 517 + 新增 3），拆分后 43 + 477 例，零失败 |
| DS lint | `:modules:eink-designsystem:lintDebug` | 0 Error |
| 宿主全量验证集（构建图已变，必须跑） | `testAppCoreDebugUnitTest lintAppCoreDebug verifyConfigArchitecture assembleAppCoreDebug` | `BUILD SUCCESSFUL` |
| Release 资源合并 | `assembleAppCoreRelease` | `BUILD SUCCESSFUL` |
| 独立构建（第二套工具链） | 在 `eink-lib` 内 `./gradlew :modules:eink:testDebugUnitTest :modules:eink-designsystem:testDebugUnitTest` | `BUILD SUCCESSFUL` |
| POM 检查 | `:modules:eink:generatePomFileForReleasePublication` 后查看生成文件 | 含 `eink-designsystem` 的 runtime 依赖，版本与 `eink` 一致 |
| 静态核对 | grep DS 目录对 `io.legado.app.eink.` 非 designsystem 包的 import；grep 运行时对 `designsystem.internal` 的依赖 | 均为零 |

真机冒烟（本会话无法验证）：打开任一 `EInkDialog` 与任一手组面板时按音量键不翻页、按返回键只关弹框；关闭后翻页恢复。预期零变化。

回滚：按提交逆序 revert；删除 DS 模块目录并还原 include 即回到单模块形态。

## 风险与未验证项

- **二进制消费方的编译期可见性**：原先 DS 类型随 `eink` 制品在编译期可见，拆分后变成运行时域传递。本宿主不受影响；其他直接使用 DS 类型的 AAR 消费方需自行加坐标，属发布形态变化，已由版本条目与移植手册说明。
- **独立构建未进 CI**：`eink-lib` 自己的构建只在本步本地验证一次，之后仍靠人工。
- **两份构建脚本需同步维护**：DS 模块多出一对 `build.gradle.kts` / `build-agp8.gradle.kts`，沿用现有「一起改」约定。
- 真机冒烟未做；模块单测是纯 JVM，证明不了运行时接线。

## 不在本设计内

- `eink-contract` 模块拆分——归插件化设计，其第 1 节已确认方案。
- convention plugin 与 `explicitApi()`：`eink-lib` 尚无 build-logic 基建。
- 运行时模块 4 个既有 lint Error 与 DS 的 5 条 Warning。
- 图标转 `ImageVector`、版本目录搬迁。
- `AGENTS.md` 的「当前工程事实」未列 `:modules:eink`（既有漂移），本步不改该文件。
