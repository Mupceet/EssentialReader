plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    `maven-publish`
}

android {
    namespace = "io.legado.app.eink"
    // 35 ＝ 依赖集地板（模块 AAR 元数据 minCompileSdk 跟随本值）。
    // 版本约束、家族调研结论与升档协议的权威注释在模块
    // gradle/libs.versions.toml 头部——改 compileSdk 前先读它。
    compileSdk = 35

    defaultConfig {
        // minSdk 21：可被低 minSdk 宿主直接依赖，库 minSdk 高于宿主会导致 manifest merge 失败
        minSdk = 21
    }

    kotlin {
        jvmToolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    buildFeatures {
        compose = true
        // MineScreen 排版调试入口按变体裁剪（BuildConfig.DEBUG 编译期常量）
        buildConfig = true
    }

    compileOptions {
        // 同理取兼容下限：产出 Java 17 字节码（JDK 21 工具链 + target 17）
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            consumerProguardFiles("consumer-rules.pro")
        }
    }

    testOptions {
        // VM 级单测（ReaderViewModelStyleBaseTest）需实例化 android.app
        // Application stub 作 AndroidViewModel 构造参数——stub 方法返回
        // 默认值而非抛异常；既有纯 JVM 测试不触碰 android API，不受影响
        unitTests.isReturnDefaultValues = true
    }

    publishing {
        // 宿主经 Maven Local / 远程仓库消费预构建产物（发布 release 单变体）
        singleVariant("release") { withSourcesJar() }
    }
}

dependencies {
    // ── 依赖经模块自有版本目录 einkLibs 钉「保守档」 ──
    // （modules/eink/gradle/libs.versions.toml，随模块树复制；根 settings
    // 4 行 versionCatalogs 挂载。）单一坐标服务新旧宿主：保守版进 POM、
    // 新栈宿主解析自动取 max。**版本的语义、家族调研结论与升档协议的
    // 权威注释在该 toml 头部——升级任何依赖前先读它**（误升只会抬高
    // 旧宿主门槛，对新栈宿主零收益）。

    // Compose — Foundation/UI/Runtime only, no Material3 (per E-Ink spec §3, §4)
    implementation(platform(einkLibs.compose.bom))
    implementation(einkLibs.compose.ui)
    implementation(einkLibs.compose.ui.graphics)
    implementation(einkLibs.compose.foundation)
    implementation(einkLibs.compose.runtime)
    // 设计系统（独立模块，implementation）：运行时在编译期使用 DS 的公开
    // API；对宿主与 AAR 消费方不外泄编译期可见性——运行时构件经 POM
    // runtime 域自动传递 DS 构件，需在编译期直接使用 DS 类型的消费方自行
    // 添加 io.legado.app.eink:eink-designsystem 坐标（见 EINK-PORTING §2A）
    implementation(project(":modules:eink-designsystem"))

    // ViewModel + 协程（模块承载全部 E-Ink ViewModel）
    implementation(einkLibs.coroutines.core)
    implementation(einkLibs.coroutines.android)
    // 入口基类 EInkHostActivity 为 AppCompatActivity（宿主 DialogFragment
    // 弹层——段评半屏 WebView 等——的事务宿主，见其 KDoc）；模块自身
    // 仍不组合任何 AppCompat UI
    implementation(einkLibs.appcompat)
    implementation(einkLibs.lifecycle.viewmodel.compose)
    implementation(einkLibs.lifecycle.runtime.compose)
    implementation(einkLibs.activity.compose)

    // 图片加载（EInkAsyncImage / EInkBookCover 封面）— implementation：
    // 契约 CoverEngine 为纯 Kotlin 字节端口（fetchCoverBytes），签名不
    // 暴露任何图片框架类型，宿主编译期零 Coil 可见性、app 依赖清单无需
    // 添加（AAR 形态经 POM runtime 域自动传递）。模块自有 ImageLoader +
    // 封面 Fetcher，网络字节经 CoverEngine 端口回到宿主管线（防盗链/
    // 解密/持久缓存在宿主侧，见 contract/CoverEngine KDoc）
    implementation(einkLibs.coil.compose)
    implementation(einkLibs.coil.network.okhttp)

    // ── Xposed API 官方构件（Hanvon 清理免疫模块用） ──
    // de.robv.android.xposed:api:82 官方 jar 直接入库（源
    // https://api.xposed.info/de/robv/android/xposed/api/82/api-82.jar，
    // 25478 字节，SHA-256 f48c635f…8e25；该 API 2016-04-15 定型后冻结，
    // 纯接口无实现无传递依赖，入库零风险）。入库而非声明仓库的原因：
    // Gradle 仓库无法由库模块向宿主 settings 传递，vendored 后所有
    // 源码嵌入宿主零额外配置（AAR 消费方本就无感——compileOnly 不进 POM）。
    // 仍须 compileOnly：绝不进 dex 与 POM，运行期由 LSPosed 在宿主进程
    // 提供真实 bridge，打进 dex 反而会与之冲突。模块本体：
    // src/main/java/io/legado/app/eink/hanvon/（入口声明在
    // assets/xposed_init，保活规则在 consumer-rules.pro，三者缺一不可）。
    compileOnly(files("libs/xposed-api-82.jar"))

    // Tooling (debug only)
    debugImplementation(einkLibs.compose.ui.tooling)
    debugImplementation(einkLibs.compose.ui.tooling.preview)

    // Unit tests（纯函数 JVM 测试，无需 Robolectric）
    testImplementation(einkLibs.junit)
    // 并发单元测试（onEachParallel / CacheBookPump 的虚拟时间验证）
    testImplementation(einkLibs.coroutines.test)
}


afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "io.legado.app.eink"
                artifactId = "eink"
                // 0.1.0 = 旧栈（AGP8.13/K2.3）构建、develop 宿主在用；
                // 0.2.0 = 本仓主栈（AGP9/K2.4/Java21）构建，跨栈消费核对 §0；
                // 0.3.0 = 契约破坏性变更（移除 setTextBold/textBold 端口）；
                // 0.4.0 = 新增可选宿主 UI 字体钩子（EInkTheme.fontFamily /
                //         EInkHostActivity.uiFontFamily）+ 系统深浅色改
                //         onConfigurationChanged 推进 State（修复使用中切换
                //         不生效）+ 排版阶梯重排与界面样式对位（body 18/16/14
                //         统一 Normal，title/label 抬档；列表行高计入行距
                //         内边距并随阶梯自适应）+ 段评查看：图片槽位带
                //         source/action 交互元数据、ReaderEngine 新增
                //         dispatchImageAction（默认无操作，旧宿主点按无响应）
                //         且入口基类改 AppCompatActivity（源码级基类变更，
                //         宿主子类须随 AAR 重编译）；
                // 0.5.0 = 0.4.0 设版后陆续并入的特性整体发布：云端进度同步
                //         触发链路（ReaderSyncTrigger / applyCloudProgress /
                //         onCloudProgressNewer + 恢复弹框「以本设备为准」）
                //         + 可选端口三件（ReaderSelectionEngine / MarksEngine /
                //         BookshelfGroupEngine）与配套 UI + AppUpdateEngine
                //         可选更新端口（启动自动检查 + gh-proxy 加速 + 弹框
                //         内嵌下载进度）+ 阅读字体选择两级交互浮层 +
                //         einkReaderTapZones / einkReaderPullDownBookmark 落
                //         宿主专属 prefs 文件 + 移除保持屏幕常亮（仅自动翻页
                //         场景常亮）。依赖集抬至 Compose UI 1.12 / Coil 3.6.2，
                //         宿主专属 prefs 文件 + 移除保持屏幕常亮（仅自动翻页
                //         场景常亮）。依赖集抬至 Compose UI 1.12 / Coil 3.6.2，
                //         AAR 消费方 compileSdk 须 ≥ 37；
                // 0.6.0 = 契约能力粒度四件套（宿主侧提案落地）：
                //         ReaderStyleParam 新增 Locked（仅默认值可用 → UI 置灰
                //         锁定态）；设置弹层按目录守卫（参数未声明整行隐藏，
                //         不再出现 0..0 死滑条）；ReaderSelectionEngine 增
                //         supportsMarkings/supportsPageBookmark、MarksEngine 增
                //         supportsBookmarks/supportsMarkings（默认均 true，旧
                //         宿主零改动）——目录页 Tab、下拉书签/顶栏书签钮/
                //         页角标/长按选择按能力显隐；GlobalSettings 增
                //         supportsReviewBubbles（false = 隐藏段评开关）；
    // 0.6.1 = ReaderStyleParam 新增 Presets（协议预设档集、无
    //         自定义滑条——字重行 allowCustom = false 时隐藏
    //         「自定义」按钮与滑条）；
    // 0.7.0 = 契约清理轮（2026-09-20 发布）：PendingJumpConfirm 迁出 contract 包
    //         （模块内部类型，宿主零引用）；移除 BookshelfEngine.
    //         setCacheWorkingState（模块不再调用，契约面不留废弃成员）；
    //         CoverEngine 改纯 Kotlin 字节端口 fetchCoverBytes——签名不再
    //         暴露 Coil 类型，Coil 降为 implementation（宿主零 Coil
    //         可见性，模块自有 ImageLoader + 封面 Fetcher）；另含
    //         TITLE_WEIGHT Presets 分支补齐与信息弹层逐行目录守卫；
    //         **依赖集永久钉保守档**（BOM 2025.11.00 / Foundation 1.9.4 /
    //         Coil 3.0.4 / lifecycle-compose 2.8.7 / activity 1.8.2 /
    //         appcompat 1.7.0，compileSdk 35＝依赖集 AAR 元数据地板，经
    //         模块自有版本目录 einkLibs 声明、脱离宿主根目录）——单一
    //         坐标服务新旧宿主，消费门槛 AGP ≥ 8.6.0 / K2.3 / Java 17 /
    //         minSdk 21；
    // 0.7.1 = ReaderSelectionEngine 契约 v2（未单独设版，随 0.8.0 一并发布；
    //         该端口现已并入 MarksEngine）：
    //         saveMarking 拆为 createMarking（仅新选区）+ updateMarkingNote
    //         (id, note)（唯一状态转换路径，锚点不变，结构性杜绝跨宿主把
    //         划线⇄想法转换实现成重复添加）；thought 字段删除（类型恒由
    //         note 派生）；togglePageBookmark 增 ReaderPageBookmarkContent
    //         载荷（书签显示字段由模块携带，宿主不自定显示语义）；
    //         ReaderPageLine 增 paragraphBreaksAfter（书签摘录按段落边界
    //         拼装，与宿主 page.text 口径同构——宿主映射器实现义务）；
    //         ReaderSelectionEngine 并入 MarksEngine（能力位按特性全有全无：
    //         supportsMarkings/supportsBookmarks 各管阅读内 + 目录页两表面，
    //         两同名不同义的能力位与 KDoc 免责声明消亡；注册表撤
    //         selectionEngine 槽）；
    // 孪生坐标 0.5.0-oldstack / 0.6.1-min21（已退役，保留为历史坐标）：
    // 统一前为分开服务旧栈与 minSdk 21 宿主的过渡产物，0.7.0 起主坐标
    // 即覆盖两类消费形态，不再发布孪生；
    // 0.8.0 = 契约清理轮（破坏性变更——宿主经源码子模块引入，随指针
    //         重适配；二进制消费方须同步改写）：
    //         三态 Boolean? 全部 sealed 化（startCache→StartCacheResult、
    //         加/移书架→SessionShelfOpResult、updateMarkingNote→
    //         MarkingNoteUpdate、togglePageBookmark→PageBookmarkToggle，
    //         Failure 分支携带 cause）；findBook/currentReadingBook 裸
    //         Pair 具名化（BookDetailResolved / ChangeSourceBook）；
    //         命名统一（ChapterUiModel.index→chapterIndex、
    //         ChangeSourceResultUiModel.latestChapter→latestChapterTitle、
    //         BookDetailUiModel.displayCover/displayIntro→coverUrl/intro、
    //         BookshelfCoverRefUiModel.url→coverUrl、排版目录
    //         HEADER_VISIBILITY→HEADER_MODE 对齐快照字段）；
    //         onSearchFinish 移除死参数 hasMore（声明过「可发起下一页
    //         搜索」但无请求机制，明示单轮全源语义）；ChangeSourceBookUiModel
    //         撤 originName/latestChapterTitle 默认值（漏回填从静默降级
    //         变编译错误）；
    // 0.8.1 = 排版参数总账补全（声明完备轮，非破坏——新增 id/字段均带默认）：
    //         id 注册表覆盖宿主排版引擎全部输入参数并分三组声明（目录协商/
    //         仅快照通道/刻意排除——斜体·阴影·颜色·背景·分隔线绘制·页脚
    //         字体·titleSizeRelative·遗留 sub 键等处置逐项入账）；高亮规则
    //         样式词汇表入账（跨桥承载 + 边框/背景图/SVG 花色不跨桥声明）；
    //         新增目录协商参数 10 个（整页文字下划线族 7：总开关/线粗/间距/
    //         延伸/虚线开关/虚线墨长/虚线空长——经页快照 ruleLines 跨桥
    //         渲染，dashed 存在宿主排版层对 E-Ink 的既有硬门控如实声明；
    //         标题分段族 3：模式/位置/缩放）+ 仅快照通道 1 个（分段判断符，
    //         文本参数无目录控件类型）；ReaderTextStyle 对应新增 11 个可空
    //         字段。模块设置 UI 行按约定暂不呈现（手写呈现待排期）；
    // 0.8.2 = 排版支持立场修订（三项用户决策落地）：
    //         正文斜体支持修正——基线斜体此前已经「元素样式 merge 正文
    //         基线」通路逐段覆盖生效（0.8.1 总账误记为不跨桥，勘误）；
    //         本版将其归位到 ReaderPaintSpec.textSkewX 规格通路，修复
    //         斜体正文内无斜体规则段被硬置正体的继承缺陷（覆盖画笔
    //         原为 override ?: 0f 硬置零，改为回落基线），并收敛覆盖发射为
    //         「与基线不同才覆盖」（规则加斜/显式去斜），斜体正文不再
    //         每 chunk 背 skew-only 覆盖；页眉/页脚分隔线恢复声明与绘制
    //         （撤销 2026-11-02 停绘决策——模块 tip 行与屏保的画线代码
    //         本就在，恢复=宿主 snapshotStyle 放开恒 false + 目录重新
    //         声明两行，几何预留此前从未中断）；页脚字体值通道先行
    //         （FOOTER_FONT id + footerFont 快照字段 + 写入映射，呈现待
    //         后续与宿主同构独立配置、届时配套 applyHeaderStyle
    //         语义）；总账三组声明随立场同步修订；
    // 0.8.3 = 总账勘误入账（非破坏——新增 id/字段均带默认）：
    //         title.segment-spacing（宿主「副标题间距」titleLineSpacingSub）
    //         补全 id + 目录协商行 + ReaderTextStyle 快照字段 + 写入映射 +
    //         路由键——0.8.1/0.8.2 总账曾误记为「宿主遗留键，排版核心测量
    //         未消费」而排除，实为分页测量输入（宿主排版核心以
    //         titleSegmentSpacingPx = 标题字高 × 值/10 计入分段行距，
    //         宿主排版设置有活跃滑条 -30..30）；footerFont 字段 KDoc 补记
    //         applyHeaderStyle 口径差（读回归一正文 vs 渲染跟随页眉），
    //         呈现落地时须与 footerSize 同步处理；README §4 协商扩展字段数
    //         27→30（0.8.2 漏更 29 一并修正）；
    // 0.8.4 = 可选端口 PageTurnEffectEngine 增设模块内置现成实现
    //         platform/IReaderEpdcPageTurnEffect 并设 install 缺省装配
    //         （掌阅固件 EPDCDevice 反射：品牌门控 + 固件探测 + effect
    //         编码 + 旋转读数整体自包含，宿主零 bridge 代码，显式 null
    //         关闭；旋转读数改经入口基类 EInkHostActivity
    //         onStart/onStop 挂载的前台入口提供，不再依赖宿主 bridge 供给；
    //         iReader 品牌判据与屏保能力门控合并为 platform 级共用）；非
    //         破坏——纯新增公共对象与入口基类生命周期间接挂点，未注册/未
    //         挂载行为不变，旧宿主零改动；
    // 0.8.5 = 页内注释跨桥（非破坏——新增字段/成员均带默认）：
    //         ReaderPageLine 增 links（行内书内链接 run，宿主映射器合并相邻
    //         同链接段）、ReaderImageSlot 增 link（带链接小图，null = 不参与
    //         点按命中）、ReaderEngine 增 loadInPageNote（suspend，三态 sealed
    //         ReaderInPageNoteResult：Shown / JumpOnly / NotFound；默认 NotFound
    //         = 旧宿主点按链接无响应的诚实降级）。模块侧点按分发插入链接命中
    //         （带链接图片 → 已有标记 → 文本链接 → 分区）、链接文本画细下划线、
    //         EInkDialog 底部弹框就地展示注释正文；
    // 0.8.6 = 设计系统拆为独立模块（发布形态变化，条目先入账、版本随下次
    //         发布抬升）：新增模块 :modules:eink-designsystem（坐标
    //         io.legado.app.eink:eink-designsystem，版本随本构件同步），承载
    //         designsystem 全部组件、4 个自有图标与规范文档；本模块对其为
    //         implementation 依赖——AAR 形态经 POM runtime 域自动传递，需在
    //         编译期直接使用 DS 类型的消费方须自行添加该坐标；源码嵌入宿主
    //         须在 settings 多挂一个模块（EINK-PORTING §2 步骤 1/2/3b）；
    //         - DS 去进程级全局状态（破坏——EInkModalPresence 由 object 改为
    //         类）：实例由 EInkEngineRegistry.modalPresence 持有、经
    //         LocalEInkModalPresence 下发，新增 EInkModalPresenceEffect；
    //         - 刷新层收缩为单方法端口（破坏——移除公开类型与重载）：
    //         EInkRefreshPolicy / EInkRefreshTier / EInkDeviceProfile /
    //         DirtyRegion 及 EInkRefreshController 的 requestRefresh(intent,
    //         region) 脏区重载一并移除，端口只剩 requestRefresh(intent)；
    //         - DS 不再依赖 Coil（破坏——EInkAsyncImage 迁出 DS 公开包，现
    //         位于 feature/common 包）；
    //         - 翻页按键 / 滚轮 / 键码格式策略移出 DS（PageTurnKeyEvent /
    //         PageKeyCodes / WheelPagingEvent 三文件归 app 包，声明均为
    //         internal，宿主零可见性变化）；
    //         - 新增 DS 组件 EInkEmptyState / EInkListItem / EInkSwitchRow /
    //         EInkCheckbox / EInkTabs / EInkTextField；转正 EInkCloseButton /
    //         EInkInfoRowIconSize / OperationBarIconButtonMaxWidth /
    //         awaitPositionReady；
    //         - 书架长按菜单行获得按压反色；边距调整弹框页签改下划线式。
        //         - 按压反色与点击取消同口径：指针移出控件（含最小触控目标外扩
        //         范围）或手势被消费后立即撤下，不再等到抬指；按下已被内层控件
        //         消费时外层不进入按压态；
        //         - 容器在能产生动作之前不抢手势（控件内移动后抬手照常响应）：
        //         EInkPageSwipe 累计行程达到翻页阈值才消费指针事件（松手翻页
        //         判定不变）；新增 DS einkVerticalScroll / einkHorizontalScroll
        //         （内容溢出视口才启用滚动手势），阅读菜单面板、信息配置弹层、
        //         翻页设置与 WebDAV 同步页改用；
        //         - 书架条目长按改为移动超过触摸容差即作废（新增 DS
        //         einkLongClickable，书/分组条目改用；点击、无障碍语义不变）：
        //         分页容器不再在容差处消费事件，长按须自带移动作废，否则慢
        //         滑动时先触发长按、吃掉翻页。
        //         - 目录页新增章节缓存入口（契约破坏——TocEngine 新增抽象
        //         成员 startCache(bookUrl, fromChapterIndex, count, cacheAll)，
        //         结果复用 StartCacheResult）：目录页可能无活动阅读会话
        //         （书籍详情进目录），缓存发起按 bookUrl 独立解析书籍、起点
        //         由模块显式给出（当前阅读章），不复用绑会话的
        //         ReaderEngine.startCache（无会话时旧实现静默失效甚至缓存
        //         错书）；宿主实现参照 TocEngineImpl（落库书解析 + CacheBook
        //         Range 请求，语义以接口 KDoc 为权威）。目录 Tab 顶栏「缓存」
        //         钮（本地书/章节未就绪置灰）打开阅读页同款底部面板（后
        //         50/100/200 章、全本，起点 = 当前章，与阅读页缓存面板同位
        //         规格），发起后提示与阅读页同文案，缓存标记经既有
        //         chapterCacheSaved 流实时跟进。
    // 0.8.7 = 排版设置分页弹框入账（非破坏——新增 id/字段/类型均带默认）：
    //         body.full-justify / body.bottom-justify（宿主全局阅读设置，
    //         总账此前漏记）、footer.follow-header（自「刻意排除」移回）、
    //         header|footer.{left,middle,right}-content 六个槽位内容类型
    //         （Choice，选项与文案由宿主目录提供）、ReaderStyleParam.Text
    //         新类型 + title.segment-delimiter 入目录、footer.font 入目录；
    //         GlobalSettings.sharedLayout 只读位（排版作用范围提示）；
    //         ReaderTextStyle 新增 9 个可空协商扩展字段，README §4 计数
    //         30→39。宿主侧配套（契约面不变）：跟随正文改写空串（引擎级
    //         跟随）、解除 E-Ink 会话的虚线门控、排版落盘防抖；
                version = "0.8.5"
            }
        }
    }
}
