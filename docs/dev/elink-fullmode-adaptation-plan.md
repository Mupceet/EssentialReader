# 完整模式 Elink（电子书模式）墨水屏适配方案

> **2026-12-01 修订（上游 #2668 合并后，以本段为准；2026-12-03 更新入口）**：完整模式的
> 动画、模糊、弹层、描边降级改以上游「全局电纸书模式」（`eInkGlobalMode`，规格见
> `global-eink-mode-spec.md`）为底座，本方案不再自建平行机制。已定：
>
> - **D1 撤销**：Elink 跟随用户深浅色（上游备有暗色单色调色板 `miuixEInkDarkColors` 等），
>   `ElinkThemePolicy` 已整体删除（含 `effectiveDarkTheme`）。上游 `9355ddbde` 同样让阅读正文在
>   电纸书模式下跟随亮暗（暗色走夜间配色），口径一致。
> - **切片 1（持续动画静态化）不再实施**：其暂存改动不重放。Compose 动画 API 的无限
>   动画在上游开关打开时由 `MotionDurationScale=0` 冻结（已读 animation-core 1.12.1
>   源码确认）；非 Compose 动画链与语义化静态占位留待真机复核后再定。
> - **入口（2026-12-03 定）**：两个开关各自独立、分处两页。上游「电纸书模式」随上游
>   `94c9e8b40` 移入「外观」设置；本仓「墨水屏模式」（墨水屏专用界面入口，`eInkMode`）
>   保留在「我的」页原位，条目显隐仍只跟实验室「启用实验室」联动。把两者合并成单一
>   入口的方案（下拉三档、长按进入、三段式 标准模式/低刷模式/纯净模式）均已作废。
> - **切片 0 已撤销**：`ElinkThemePolicy` / `LocalIsElinkTheme` 已删除，`AppTheme` 恢复上游
>   实现；不再保留本仓平行规则，完整模式电纸书行为跟随上游。
> - 其余切片（2-6）待真机开着上游开关复核后，按「上游未覆盖的缺口」重新定界。
>
> 下文 §1「主题即开关」、§3.2 恒 light、切片 1 等表述保留为历史记录。

> 状态：方案与切片计划，未实施。背景差距分析已完成（模糊/动画/交互/阅读器五路盘点，
> 结论见本文现状基线）。本文授权按切片实施，不授权顺手重构。

## 1. 范围与非目标

**范围**：完整模式宿主 UI（`io.legado.app` 下除 `io.legado.app.eink` 与 `modules/` 专用
E-Ink UI 之外的全部界面），含 MD3 与 Miuix 双引擎、完整模式阅读器、遗留 View 层残量。

**非目标**：

- 不动专用 E-Ink UI（`modules/eink`、`app/eink`）。
- 不新增墨水屏设置面板：Elink 主题（appTheme "4"）本身就是开关。它已由实验室开关门控
  可见性（`ThemeConfigViewModel.kt:80`），选中即代表用户接受墨水屏形态，所有强制行为
  挂在主题上而非新偏好键，避免设置矩阵膨胀。
- 不清理与适配无关的死代码（`AnimationExtensions` 等），触达文件内顺手处理除外。
- 不 fork Miuix 库；库内建且无参数的行为只能在 wrapper 换实现或传参。

## 2. 现状基线（差距分析结论摘要）

Elink 当前真实覆盖面只有三层：

1. **配色**：`ElinkColorScheme`（黑白+灰阶）+ View 侧 `Theme.Base.Elink`。
2. **阅读内核三处门控**：自动翻页 DISCRETE（`ReaderAutoPagePolicy.kt:10`）、划线去虚线
   （`LegacyReaderPaginationStyleFactory.kt:74`）、搜索高亮改下划线（`SearchResult.kt:32`），
   外加 E-Ink 独立背景/文字/翻页动画槽位（`ReadBookConfig.kt:546-561`）。
3. **View 层 3 个 Preference 对话框**（去窗口动画+去 dim+E-Ink 边框）。

**外壳 UI（顶栏/底栏/导航/列表/弹层/播放页/全部共享组件）零适配**。三类头号问题：

- **P0 持续动画**：不定态加载指示器（~50 文件）、MD3 下拉刷新旋转圈、朗读胶囊 20s 无限
  旋转、流动光 AGSL 动态背景、骨架 shimmer、AI 思考循环点、漫画自动阅读滚动。
- **P0 模糊**：haze 毛玻璃链（`theme.enableBlur` 门控但 Elink 不强制关）、kyant 液态玻璃
  （样式开关默认关+API33）、miuix-blur textureBlur 链（**绕过全局开关**：依赖
  `LocalAppState.enableBlur` 默认 true 且全仓无 provides 点，`MiuixUtils.kt:38,142`）、
  全局背景图有图必糊、Coil 全局 crossfade(true)、封面/胶囊阴影、半透明蒙层。
- **P1 全屏转场**：Nav3 slide+fade 480/360（`MainActivity.kt:810-885`）、阅读 600ms 交叉
  淡化、弹层 dim+动画（Sheet 96/Dialog 85/Menu 52 文件）、主页 tab pager 动画横滑、
  预测性返回跟手（有 `predictiveBackEnabled` 开关未联动）。

另有 P2 交互形态（连续 Slider ~124 处、涟漪无全局开关、颜色单信道选中态、Switch 动画、
Tab↔Pager 跟手 ~30 文件）与 P3 灰阶可辨性（热力图 6 档纯颜色等），详见分析报告。

MD3/Miuix 差异：约九成问题 shared（经 `AppXxx` wrapper）；引擎差异集中在库内建行为——
MD3 侧 expressive MotionScheme/ripple 可在 wrapper 统一降级，Miuix 侧按压渐变、Switch
弹性、`WindowDialog` 动画为库内实现，只能换实现或传参（如 `enableWindowDim=false`）。

## 3. 方案

### 3.1 门控机制

统一判定源：`theme.appTheme == "4"`，不新增偏好键。命名用 **Elink** 前缀，与实验室
`eInkMode`（专用 E-Ink UI 入口开关）严格区分。

```text
ui/theme/ElinkThemePolicy.kt      纯函数：判定 + 全部强制联动规则（可单测）
ui/theme/LocalIsElinkTheme.kt     staticCompositionLocalOf<Boolean>，AppTheme 提供一次，
                                  全部共享 wrapper 只读它，不再各自解析 appTheme
AppConfig.isEInkMode              复活为非 Compose 入口（View 层/Application 层），
                                  实现改走 ElinkThemePolicy
```

- `AppTheme`（`AppTheme.kt:170-189` 既有 CompositionLocalProvider 块）内 provides
  `LocalIsElinkTheme`；preview 分支提供 false。
- 阅读器内部既有 `pageAnimEInk`/`bgTypeEInk` 等槽位名不动，仅消费侧接到 policy。
- 长期应收敛现存散落的 `appTheme == "4"` 内联判断到 policy（触达时顺手，不做专项 PR）。

### 3.2 强制联动矩阵（Elink 打开时运行时强制，不改用户存储值）

| 项 | 强制值 | 落点 |
|---|---|---|
| 深浅色 | **恒 light**（墨水屏黑底白字刷新负担重且无意义） | `AppTheme` darkTheme 参数；先例：ReadStyleResolver 已让 EInk 优先于 Night |
| `theme.enableBlur` | false（整条 haze 链随 `LocalHazeState=null` 短路） | policy `effectiveEnableBlur()` |
| `LocalAppState.enableBlur` | **provides false**（堵 textureBlur 绕过） | MainScreen/AppTheme 组装点 |
| 液态玻璃 | useLiquidGlass=false、topBarButtonStyle≠liquid、readMenuBlurMode=**None** | 各消费点读 policy |
| 背景图模糊 | blur=0（AppBackground/AppScaffold/stackBlur 三处） | policy `effectiveBgBlur()` |
| Coil crossfade | false（wrapper+显式点门控；ImageLoader builder 启动时门控） | `CoverImageRequest`、`appModule.kt:569`、SourceIcon、RssArticles |
| 阴影 | 封面 showShadow=false、听书胶囊 shadowStrength=0 | 消费点读 policy |
| `predictiveBackEnabled` | 运行时 false（`BaseActivity.kt:111` + NavDisplay/predictive 传参点） | policy `effectivePredictiveBack()` |

联动规则全部收敛在 `ElinkThemePolicy` 纯函数内，`ElinkThemePolicyTest` 锚定。

### 3.3 组件降级矩阵（shared wrapper 一处改、双引擎受益）

| wrapper（唯一入口） | Elink 行为 |
|---|---|
| `AppCircularProgressIndicator` / `AppContainedLoadingIndicator` / `AppLinearProgressIndicator` | 不定态 → 静态文本「加载中」；定态进度 → 文本百分比（下载/缓存类） |
| 裸用 material3 指示器的 7 处 | 先收敛进 App 包装再统一降级 |
| `AppPullToRefresh` | MD3 分支 `enabled=false` + 顶部静态「刷新中」文本行（对齐 Miuix 既有文字式） |
| `AppSlider`（~124 处） | `onValueChange` 不下发业务、`onValueChangeFinished` 才提交（既有范式 `SliderSettingItem.kt:84-92` 推广）；阅读排版滑条同口径，去掉逐 tick 整书重排 |
| `AppModalBottomSheet` | Miuix：`enableWindowDim=false`；关内容 `animateContentSize`；MD3：**首步技术验证** M3 ModalBottomSheet 的 scrim 可否参数化，不能则 wrapper 内 eink 分支换自建 Popup 承载（96 调用方无感）；开合滑动动画先保留（单次过渡），真机复核后再定是否收紧直切 |
| `AppAlertDialog` | 同上口径：去 dim/动画（Miuix `WindowDialog` 传参；MD3 验证 properties/scrim 可达性） |
| `RoundDropdownMenu` | Miuix 路径本无进出场；MD3 DropdownMenu expressive fade → eink 走无动画分支 |
| `LocalIndication`（AppTheme 级） | Elink 下 provides `ElinkFlatIndication`：静态按压容器色，**无涟漪无动画**（完全无反馈伤害可用性）；显式 `ripple(` 的 6 处（TopBarButton/SeriesIconButton/AppNavigationBar）改读 LocalIndication |
| `IconSwitch`/`AdaptiveSwitch`/`TinySwitch`（+SwitchSettingItem/CompactSettingItems） | eink 分支换自绘 `ElinkSwitch`（双色轨+方形拇指、零过渡，~30 行）；MD3 Switch 轨迹动画与 Miuix 弹性均无参数可关 |
| `AnimatedText` | eink snap（搜索计数/漫画页脚逐字符滚动 → 瞬变） |
| `VerticalFastScroller` / `FadingEdge` | 滚动伴随 tween → snap；边缘渐隐保留（静态无动画） |
| `FloatingBottomBar` / 液态玻璃组件 | 随强制联动整体退化为实色底栏（既有非玻璃分支已存在，验证即可） |

### 3.4 转场与手势

- **Nav3**：`transitionSpec`/`popTransitionSpec` eink 下 `EnterTransition.None togetherWith
  ExitTransition.None`（先例：`modalOverlayEntryMetadata` 已用 None+None）；
  `MainNavGraph` reader/bookInfo metadata 同改；`ModalOverlaySceneStrategy` 两个 Scene
  eink 直切（不走 Animatable 进度）；`PlayerMorphHost`/`ReadAloudPlayerMorphHost` eink
  跳过 morph 直接切换。
- **主页 tab**：`MainScreen.kt:261,538` eink 下 `userScrollEnabled=false` +
  `scrollToPage` 直切；书架分组 pager 同口径。
- **Tab↔Pager 组合 ~30 文件**：共享同步件 `PagerTabSync` 支持直切模式；sheet 内组合在
  P2 切片机械过一遍（低频小面积，最后做）。
- **阅读菜单/画布**：`ReaderMenuPrimitives.kt:34-73` slide+fade → snap；画布入场
  fadeIn 400（`ReadBookRouteScreen.kt:694`）与背景 alpha tween → snap
  （`animateAppearance=false` 门控参数已存在，接入 policy 即可）。
- **scrim/蒙层**：静态保留（墨水屏上等同灰色叠加，可接受），只去渐变动画（fade → snap）。

### 3.5 阅读器专项

- **翻页动画**：`pageAnimEInk` 槽位保留用户选择，但 eink 下**禁用仿真与 FADE**（卷页
  三道渐变与全屏交叉淡化在墨水屏必坏），设置面板过滤不可选项；cover/slide 的移动页
  阴影渐变清零（`ReaderCoverShadowPolicy`、`ReaderCurlVisualPolicy` 已是集中点，eink 置 0）。
- **滚动模式**：fling 惯性禁用（`rememberSplineBasedDecay` 消费点 gate）；
  `noAnimScrollPage` eink 下运行时强制 true（`ReaderGestureSettingsPolicy.kt:27` 集中点，
  不改存储值）。
- **划词**：平台放大镜关闭（`ReaderCanvasSurface.kt:969`）；选择手柄去 shadowLayer、
  主题色改纯黑（白底黑柄）；选区底色维持现状（已是 39% 灰）。
- **页眉页脚/时间电量**：现状已友好（文本变化驱动、每分钟一次），不动。

### 3.6 灰阶可辨性（P3）

- `SelectionItemCard` 单选：eink 下选中态加描边（形状第二信道）；`CardTabRow` 同。
- Miuix `NavigationBarItem`（`AppNavigationBar.kt:192-227`）：补 pill/描边形状信道，
  同时解决 `indication = null` 无按压反馈。
- 热力图 6 档：eink 灰阶映射 + 描边密度（或数字标注）。
- Elink error 色保留红色：黑白屏无害，不动。
- 遗留 View 层（AndroidAlertBuilder 被注释的弹窗适配、平台 Activity 转场、XML ripple）：
  **先真机盘点完整模式下哪些 View 弹窗仍可达**，按可达清单恢复既有注释实现，不做全量。

## 4. 切片计划

每切片一个可独立回滚的 PR；UI 项一律真机验证通过后才提交（既定工作流），架构/逻辑
切片按常规验证。顺序按严重度与依赖：

| # | 切片 | 内容 | 验证 |
|---|---|---|---|
| 0 | **门控基建** | ElinkThemePolicy（判定+联动矩阵纯函数）、LocalIsElinkTheme 提供点、AppConfig.isEInkMode 复活、恒 light、LocalAppState provides 修复点；ElinkThemePolicyTest | `:app:compileAppDebugKotlin` + `testAppDebugUnitTest`（policy 单测）；可先提交 |
| 1 | **P0 持续动画静态化** | 三个进度包装+7 处裸用收敛、下拉刷新文字式、胶囊旋转、shimmer、AI 循环点、试听/点阵、BgEffectBackground 静态化、漫画自动阅读 | 编译；真机：加载/播放/生成期间屏幕完全静止 |
| 2 | **P0 模糊与联动收口** | 背景图三处 blur、crossfade 四点+builder、液态玻璃/readMenuBlurMode 强制、阴影清零、predictiveBack 联动；实色底栏/顶栏回归 | 编译；真机：顶/底栏无灰雾、封面无晕、翻图无双影 |
| 3 | **P1 转场直切** | Nav3 transitionSpec+metadata、OverlaySceneStrategy、morph 直切、主页/书架 pager 直切锁横滑、阅读菜单/画布入场 snap、scrim fade→snap | 编译；真机：逐页进出、tab 切换、弹层开合无连续刷新 |
| 4 | **P2 弹层与滑条** | AppModalBottomSheet/AppAlertDialog 降级（含 MD3 scrim 技术验证）、animateContentSize 关闭、AppSlider 松手提交全量、阅读排版滑条去实时重排 | 编译；真机：拖动滑条无逐帧刷新、弹层无灰度渐变 |
| 5 | **P2 交互控件** | ElinkFlatIndication+显式 ripple 点、ElinkSwitch、AnimatedText snap、快速滚动条/FadingEdge snap、放大镜关闭、Tab↔Pager 主路径 | 编译；真机：点按有静态反馈、开关/滑条无动画、划词无放大镜 |
| 6 | **P3 灰阶与杂项** | 选中态形状信道（SelectionItemCard/CardTabRow/Miuix 导航）、热力图灰阶、阅读器专项（翻页禁仿真/FADE、阴影清零、fling/noAnim 强制、手柄灰阶化）、View 层按可达清单恢复 | 编译；真机：灰阶下选中态可辨、阅读翻页设置符合约束 |

依赖关系：0 → 全部；1/2 互不依赖可并行；3 依赖 0；4 依赖 3（弹层直切口径一致）；
5/6 依赖 0，可穿插。

## 5. 验证纪律

- 编译：`.\gradlew.bat :app:compileAppDebugKotlin`；policy/纯函数：`testAppDebugUnitTest`
  局部；交付前 `git diff --check`；发版前跑主验证集。
- 每切片交付说明：职责范围、关键取舍、实际验证与结果、未验证风险（真机项显式列出）。
- 真机验证口径：观测墨水屏刷新行为（静止性、无灰雾、无双影），不只看截图。

## 6. 未决问题（实施前需拍板）

- **D1 恒 light**：推荐 Elink 强制 light（方案已按此写）；若要支持墨水屏反转模式需另立键。
- **D2 翻页动画禁用面**：推荐只禁仿真/FADE，cover/slide/scroll/none 留给用户。
- **D3 按压反馈**：推荐静态按压色（非完全无反馈）；若用户偏好零反馈，ElinkFlatIndication
  退化为 no-op 即可。
- **D4 弹层开合动画**：推荐先保留单次滑动过渡、只去 dim 与内容动画；真机若仍拖影明显，
  再在 wrapper 内收紧为直切。
- **D5 ImageLoader crossfade**：builder 门控在主题切换后不热生效（新加载仍淡入直至重启）；
  推荐先接受，wrapper 四点门控已覆盖高频路径。
