package io.legado.app.eink.contract

import io.legado.app.eink.arch.EInkImmutable

/**
 * 书架显示样式快照：宿主书架设置中对 E-Ink 生效的策划子集投影。
 *
 * 判定全集（48 键逐键依据）见
 * `docs/superpowers/specs/2026-09-09-eink-bookshelf-settings-passing-design.md`；
 * 未投影的宿主键为主动忽略或功能面缺失，不进本快照。
 *
 * 映射纪律（宿主构造义务）：
 *  - 字段按模块语义命名，不照搬宿主键名；宿主键到字段的对应关系见各成员
 *    KDoc，宿主实现不得扩大或收窄语义；
 *  - [gridColumns]/[landscapeGridColumns]/[titleMaxLines] 的非法值钳制在本层完成，模块收到的值恒可用；
 *  - 快照为实时档：宿主设置变化后经 Flow 发射新值，模块组合期订阅，
 *    立即重组（与 [GlobalSettings.useDefaultCover] 的快照状态档同语义）。
 *
 * 双宿主归宿：嵌入式宿主投影 `BookshelfSettingsGateway`；插件宿主无宿主
 * 书架设置可投影，发射本默认值的静态快照即合法实现（不是功能缺失，
 * 插件形态本就不承接宿主设置，见插件计划 §6.4 配置分叉）。
 */
@EInkImmutable
data class BookshelfStyle(
    /**
     * 是否显示阅读进度计数标（eink 自有键 `einkBookshelfShowReadProgress`，
     * 默认关；完整模式无此特性，不占宿主键位）。
     *
     * false 时网格与列表条目均不渲染封面上的阅读进度计数标；左上未读
     * 角标是另一路信息，不受本字段影响。
     */
    val showReadProgress: Boolean = false,

    /**
     * 是否显示未读章节数角标（宿主 `showUnread`）。
     *
     * false 时网格与列表条目均不渲染未读角标；刷新中的「…」角标是刷新态
     * 表达，不受本字段影响。
     */
    val showUnreadBadge: Boolean = true,

    /**
     * 本次目录刷新发现新章时角标是否反色高亮（宿主 `showUnreadNew`）。
     *
     * 模块侧组合规则与 View 版一致：高亮 = [showUnreadBadge] && 本字段 &&
     * hasNewChapter；未读角标整体隐藏时高亮随之无载体。
     */
    val highlightNewChapter: Boolean = true,

    /**
     * 列表条目是否显示最新章节行（宿主 `bookshelfShowLatestChapter`）。
     *
     * false 时列表条目隐藏该行，剩余信息行按既有 SpaceBetween 结构重排；
     * 网格条目本无该行，不受影响。
     */
    val showLatestChapter: Boolean = true,

    /**
     * 分组展示支持开关（宿主 `einkGroupsEnabled`，默认关）。关 = 顶层恒为
     * 平铺视图（筛选菜单无「无筛选」项）、长按书籍直达详情；开 = 完整分组
     * 能力（文件夹视图/分组条目/长按菜单/归组）。
     */
    val groupsEnabled: Boolean = false,

    /**
     * 书架默认布局：true = 网格，false = 列表（宿主 `bookshelfLayoutModePortrait`，
     * 0 = 列表、非 0 = 网格）。
     *
     * 默认值随宿主（实时档）；E-Ink 首页顶栏可切换，经
     * [BookshelfEngine.setStyle] 反向写宿主竖屏键（横屏变体不投影，
     * E-Ink 按竖屏形态设计）。
     */
    val isGridLayout: Boolean = true,

    /**
     * 网格竖屏列数（宿主 `bookshelfLayoutGridPortrait`；消费域
     * [GRID_COLUMNS_RANGE]，默认 3）。E-Ink 竖屏显示值（字面档位，与
     * 宿主「按当前方向取键」同规则）。
     *
     * 任一方向的面板提交都会按格宽锚定同步另一方向档位（横屏档位见
     * [landscapeGridColumns]）：以当前形态格宽为锚逆解另一方向列数，
     * 两键一次落库——用户设一次，横竖屏与完整模式自动自洽。旋转只切换
     * 显示键、不写入。宿主滑杆 1..15 不动，E-Ink 只在域内展示（面板
     * 滑杆同域）。宿主映射义务：coerceIn([GRID_COLUMNS_RANGE])。仅
     * [isGridLayout] = true 时消费；[BookshelfEngine.setStyle] 反向写回
     * 宿主竖屏键。
     */
    val gridColumns: Int = 3,

    /**
     * 网格横屏列数（宿主 `bookshelfLayoutGridLandscape`；消费域
     * [GRID_COLUMNS_RANGE]，宿主默认 7）。E-Ink 横屏显示值（字面档位）。
     *
     * 与 [gridColumns] 同一套设定/同步规则：面板在任一方向提交时，本档位
     * 由模块按当前格宽锚定计算并一并落库；宿主横屏书架（网格+固定列数）
     * 随之对齐。宿主映射义务：coerceIn([GRID_COLUMNS_RANGE])；
     * [BookshelfEngine.setStyle] 反向写回宿主横屏键（竖屏键由
     * [gridColumns] 承担）。
     */
    val landscapeGridColumns: Int = 7,

    /**
     * 网格标题最大行数（宿主 `bookshelfTitleMaxLines`，合法域 1..5，默认 2）。
     *
     * 仅网格消费：标题最小高度与 maxLines 随之伸缩，行高变化需重建网格
     * 分页状态；E-Ink 列表标题保持单行。宿主映射义务：越界（<=0 或 >5）
     * 回落 2。
     */
    val titleMaxLines: Int = 2,
) {

    companion object {

    /**
     * 每行列数（竖屏/横屏两键共用）的 E-Ink 消费域（3..8）：面板滑杆
     * 同域、宿主越界值钳制进域、方向间同步计算同域。
     */
    val GRID_COLUMNS_RANGE: IntRange = 3..8
    }
}
