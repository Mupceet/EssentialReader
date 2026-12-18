package io.legado.app.eink.contract

import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.compose.runtime.Stable

/**
 * 排版引擎产物的页快照：模块阅读页画布的唯一绘制依据。
 *
 * 渲染数据流：
 * ```text
 * 宿主排版引擎（页对象 / 文本行 / 列 / 图片）
 *        │ 宿主映射器（渲染侧唯一职责：字段漂移在此消化）
 *        ▼
 * ReaderPageSnapshot（坐标原样拷贝 + 画笔规格 + 图片槽位）
 *        │ 模块画布（ReaderPageSnapshotCanvas）
 *        ▼
 * 按 titleSpec/contentSpec 的画笔绘制行块；图片槽位按 loader 取位图
 * ```
 *
 * 宿主实现义务：把引擎排版结果（页对象）映射为本类型——这是宿主在
 * 渲染侧的唯一职责（模块自持画布，不注入宿主 View）。映射要点：
 *  - 坐标一律为引擎排版坐标系（px），原样拷贝不得换算；
 *  - 上游排版结构的字段漂移在映射器内消化，模块只有一份绘制实现；
 *  - 实例构建后引用不可变：映射方交出所有权后不得再修改内部数组
 *    与列表；每次排版版本变化构建一次（无逐帧开销）。
 */
@Stable
class ReaderPageSnapshot(
    /** 页所属章节标题（页眉/状态展示）。 */
    val title: String,

    /** 阅读进度文本（如「3/12」，页脚展示）。 */
    val readProgress: String,

    /** 标题行画笔规格（[ReaderPageLine.isTitle] 为 true 的行使用）。 */
    val titleSpec: ReaderPaintSpec,

    /** 正文行画笔规格（其余文本行使用）。 */
    val contentSpec: ReaderPaintSpec,

    /** 文本行（纯装饰性非文本元素不进入快照；图片经 [images] 槽位）。 */
    val lines: List<ReaderPageLine>,

    /** 图片槽位（本页全部插图，按行盒区域定位）。 */
    val images: List<ReaderImageSlot>,

    /**
     * 页级横线（宿主 `ReaderElement.Rule` 原样透传；缺省空 = 无，旧宿主兼容）。
     *
     * 当前两类来源：整页文字下划线（宿主「文字下划线」开关开启时分页器
     * 逐行产出——完整模式 overlayRules 画的是同一份元素）与章节分隔线
     * （`<hr>`/分隔段提示，完整模式 contentRules）。此前两者在墨水屏模式
     * 均被映射器丢弃（不渲染），本字段补齐该降级。坐标为引擎排版坐标系
     * px 原样拷贝；颜色为宿主灰度换算后的绝对灰（保留 alpha，口径同
     * [ReaderDecorationRun]），模块按值画线、不做几何推断。
     */
    val ruleLines: List<ReaderRuleLine> = emptyList(),

    /**
     * 页级段落标记（宿主 `ReaderElement.ParagraphMarker` 透传；缺省空 =
     * 无，旧宿主兼容，0.8.6 起）。
     *
     * 有序列表序号、无序列表圆点与引用竖条——排版期就不是正文文本，完整
     * 模式按同一元素的三个绘制分支画（序号文字/实心圆/斜线），墨水屏模块
     * 按同一语义绘制（见 [ReaderPageMarker] KDoc）。此前被映射器整类丢弃
     * （墨水屏列表无序号、注释条目连成一片，2026-12-18 真机反馈），本字段
     * 补齐该降级。标记是纯装饰：不产生行、不参与选区/命中/书签文本语义
     * （正文坐标空间不含它）、不参与段落边界推导；坐标为引擎排版坐标系 px
     * 原样拷贝，颜色为宿主灰度换算后的绝对灰（保留 alpha），模块按值绘制。
     * 序号的字号与颜色是宿主的映射义务（见 [ReaderPageMarker]），模块不推断。
     */
    val markers: List<ReaderPageMarker> = emptyList(),

    /**
     * 当前页是否带有书签角标（宿主 page.decoration.bookmarkBadge 原样
     * 拷贝）。模块页角绘制角标，顶栏书签按钮的选中态据此推导——模块不
     * 自持「当前页是否有书签」状态。
     */
    val bookmarkBadge: Boolean = false,

    /**
     * 本页内容填充比 (0, 1]：本页最低内容盒相对内容区高度的占比，1 = 满页。
     * 宿主映射义务：由分页几何计算——底部剩余不足一行正文行高视为满页
     * （与分页器「下一行放不下即换页」判据同源），无内容元素的空页填 1.0；
     * 旧宿主缺省 1.0 = 满页全时长。模块不自行做几何推断，唯一消费方是
     * 自动翻页单页时长缩放（ReaderViewModel.autoPageDurationMillis）。
     */
    val contentFillRatio: Float = 1f,
)

/**
 * 单文本行：[chunks] 的第 i 段绘制于横坐标 [x][i]，基线纵坐标 [baseY]。
 * [chunks] 与 [x]、[chapterPositions] 等长。
 */
@Stable
class ReaderPageLine(
    /** 行基线纵坐标（px，引擎排版坐标系）。 */
    val baseY: Float,

    /** true = 标题行，使用 [ReaderPageSnapshot.titleSpec] 的画笔规格。 */
    val isTitle: Boolean,

    /** 行内文本段（按绘制顺序；段间断行由引擎测量决定）。 */
    val chunks: List<String>,

    /** 各文本段起始横坐标（px；与 [chunks] 一一对应）。 */
    val x: FloatArray,

    /**
     * 各文本段首字符的章内字符位置（UTF-16 索引）。
     *
     * 坐标系：正文行 = 语义正文空间（与宿主 TextProcessAnchor.chapterPosition
     * 同一坐标系，跨行间隙为段落分隔符/占位字符）；标题行 = 标题空间，
     * 无正文语义——选区含标题行时，章内区间须取选区内首个正文行位置。
     * 行内各段按段长连续，无需额外段内偏移。
     *
     * 宿主实现义务：从排版元素 chapterPosition 原样拷贝，不做换算。
     */
    val chapterPositions: IntArray,

    /**
     * 行盒顶/底边界（px，排版元素 bounds 原样拷贝）。选择命中、高亮带、
     * 把手与菜单锚定的几何依据；模块不得用字体度量估算行高。
     */
    val top: Float,
    val bottom: Float,

    /**
     * 本行之后的段落边界数（契约 v2 书签载荷拼装依据，与宿主 page.text
     * 段落边界口径同构）：0 = 下一行是同段折行续行；1 = 段落在本行结束；
     * 空行/占位块每个累加 1（如空行分隔 = 2）。末行的值不参与拼装。
     * 宿主映射器实现义务：从排版块结构填充；缺省 0（旧宿主摘录退化为
     * 无段落分隔）。
     */
    val paragraphBreaksAfter: Int = 0,

    /**
     * 本行划线/高亮装饰（缺省空，与选中态无关、常驻）。区间为行内拼接
     * 文本的 UTF-16 索引；同行相邻同 markingId 且同款样式的 run 已在映射侧
     * 合并（不同标记不并入同一 run）。
     */
    val decorations: List<ReaderDecorationRun> = emptyList(),

    /**
     * 行内逐段画笔覆盖（与 [chunks] 平行；元素为 null 或列表短于 chunks
     * = 该段沿用行规格 [ReaderPageSnapshot.titleSpec]/[contentSpec]）。
     *
     * 来源是宿主高亮规则的字体覆盖（字号差/字重/自定义字体/字色）——
     * 引擎按这些参数**测量段宽**，模块若按行规格绘制，字形画不满或溢出
     * 引擎量出的槽位（段间出现多余空隙）。覆盖项由宿主映射器计算，模块
     * 只按值建画笔，不做字体加载与差值推断。
     */
    val chunkOverrides: List<ReaderChunkPaintOverride?> = emptyList(),

    /**
     * 本行的书内链接段（缺省空，旧宿主无链接）。区间为行内拼接文本的
     * UTF-16 半开区间，口径同 [decorations]；宿主映射器已合并相邻同链接段。
     */
    val links: List<ReaderLinkRun> = emptyList(),
)

/**
 * 图片槽位：页内一张图占用的行盒区域。
 *
 * [loader] 由宿主闭包提供（含位图解析与异常吞并，失败返回 null）；
 * 铺满/等比居中的矩形数学在模块画布完成（需位图实际尺寸，仅绘制期
 * 可得）。
 *
 * [source]/[action] 为交互元数据（与几何测量无关）：书源可在正文图片
 * 地址尾部携带 `,{"click":"…JS…"}` 选项——段评气泡即「行内小图 +
 * click 脚本」的用法。点按命中带 [action] 的槽位时，模块经
 * [ReaderEngine.dispatchImageAction] 上抛宿主执行（脚本求值与弹层
 * 都是宿主能力）；无 [action] 的图片不参与点按命中。
 */
class ReaderImageSlot(
    /** 行盒左边界（px）。 */
    val x0: Float,

    /** 行盒右边界（px）。 */
    val x1: Float,

    /** 行盒顶边界（px）。 */
    val lineTop: Float,

    /** 行盒底边界（px）。 */
    val lineBottom: Float,

    /** 行高（px，铺满/等比缩放计算用）。 */
    val lineHeight: Float,

    /** true = 图片独占整行（铺满行盒）；false = 行内嵌图（等比居中）。 */
    val fullLine: Boolean,

    /** 按目标尺寸解码位图；无法解码返回 null（模块渲染占位）。 */
    val loader: (width: Int, height: Int) -> Bitmap?,

    /**
     * 图片来源原样字符串（宿主排版元素 source 透传，含地址尾部可能的
     * `,{...}` 选项——与完整模式点击分派注入 JS 的 result 绑定同值）。
     */
    val source: String = "",

    /**
     * 点击动作脚本（宿主图片选项 `click` 键透传；null/空 = 无点击语义，
     * 槽位不参与点按命中）。
     */
    val action: String? = null,

    /**
     * 图片携带的书内链接（宿主排版元素 link 透传；null/空 = 无链接语义，
     * 槽位不参与链接点按命中）。典型用法是外层 `<a href>` 包住的小图
     * （注释图标）。
     */
    val link: String? = null,
)

/**
 * 画笔渲染规格：**仅测量耦合参数**——页快照中的列坐标是引擎按这些
 * 参数测量的，模块画布必须按同值绘制才不错位。
 *
 * 刻意排除项（既定产品取舍）：字色不进规格（模块按主题色自涂）；
 * 阴影不跨桥（E-Ink 阅读不渲染，宿主配置了也不生效）。斜体**跨桥**
 * （0.8.2 起）：合成斜体 skew 只剪切字形轮廓、不改步进宽，无对齐
 * 风险——基线斜体经本规格 [textSkewX]、高亮规则的斜体经
 * [ReaderChunkPaintOverride.skewX]。
 */
@Stable
class ReaderPaintSpec(
    /** 正文字号（px——测量耦合：字形宽度与行盒由它决定）。 */
    val textSizePx: Float,

    /** 字距（px，引擎测量值原样透传）。 */
    val letterSpacing: Float,

    /** 字体（null = 引擎默认字体）；字形宽度测量耦合。 */
    val typeface: Typeface?,

    /** 可变字重设置（如 "'wght' 700"）；null = 未设置。加粗影响字形宽度，测量耦合。 */
    val fontVariationSettings: String?,

    /**
     * 基线合成斜体（宿主引擎 `textSkewX` 同值，如 -0.25f；null/0 = 不倾斜）。
     * 纯视觉参数（skew 不改步进宽），但快照 spec 是分页期固化的——变更
     * 需重建页快照（目录 body.italic 标 affectsLayout=true 的原因）。
     */
    val textSkewX: Float? = null,
)

/**
 * 行内一段的画笔覆盖：字段 nullable（[fakeBold] 为 Boolean，false 即
 * 沿用），null/false = 沿用行规格对应项（[ReaderPaintSpec] 的
 * textSizePx/typeface/fontVariationSettings 与模块主题文字色）。
 * 缺省实例等价于无覆盖。
 *
 * 取值均为**引擎测量同源**参数——宿主映射器用引擎侧同一字体工厂解析
 * typeface（含字重映射）、同一字号值；模块按值绘制才能与段宽测量逐像素
 * 对齐。字色 [colorArgb] 是宿主灰度换算后的绝对灰（保留 alpha）——彩色
 * 规则色在墨水屏上的等价表达，宿主完成换算、模块不做色彩推断；null =
 * 模块主题文字色（既有口径）。
 */
@Stable
class ReaderChunkPaintOverride(
    /** 覆盖字号（px，绝对值非增量）。null = 行规格字号。 */
    val textSizePx: Float? = null,

    /** 覆盖字体（null = 行规格字体）。字形宽度测量耦合。 */
    val typeface: Typeface? = null,

    /** 覆盖可变字重设置（如 "'wght' 700"）。null = 行规格设置。 */
    val fontVariationSettings: String? = null,

    /** 覆盖字色（宿主灰度换算后的 ARGB 灰）。null = 模块主题文字色。 */
    val colorArgb: Int? = null,

    /**
     * 合成斜体倾斜（宿主引擎 `textSkewX` 同值，如 -0.25f）。null = 不倾斜。
     *
     * 例外说明：行规格层面斜体仍不跨桥（基线样式无斜体），但高亮规则的
     * isItalic 需要在墨水屏上表达——skew 只剪切成字形轮廓、不改步进宽
     * （引擎测量与模块测量都不受影响），故作为覆盖项无对齐风险地跨桥。
     */
    val skewX: Float? = null,

    /**
     * 合成加粗（宿主引擎 `isFakeBoldText` 同源）。false = 不加粗。
     *
     * 与斜体同理跨桥的合成效果：fake bold 只在绘制期对字形描边加宽、
     * 不改步进宽（引擎测量与模块测量都不受影响），无对齐风险。经典
     * 架构宿主的规则加粗即此口径（完整模式同为 fake bold，非 BOLD 字
     * 体面）；字重经 typeface/可变字重表达的宿主（MD3）不发射本字段。
     */
    val fakeBold: Boolean = false,
)

/**
 * 行内一段用户标记装饰。颜色**灰度跨桥**：宿主把规则/标记的彩色换算为
 * 灰（亮度公式、保留 alpha）后随 run 透传，模块按值绘制；null = 模块按
 * 主题自涂（线=主题文字色，高亮=主题高亮色，兼容旧宿主）。
 */
@Stable
class ReaderDecorationRun(
    /** 行内字符区间 [start, end)，按行内拼接文本的 UTF-16 索引。 */
    val start: Int,
    val end: Int,

    /**
     * 宿主 TextProcessStyle.underlineMode 原样透传
     * （1 实线 / 2 虚线 / 3 波浪 / 4 双线 / 5 SVG 花色 / 6 删除线 /
     * 7 荧光半高带；0 = 无下划线）。
     * 模块渲染：1/2/3/4/6/7 按语义绘制（6 = 行盒 52% 高度横线压过字形，
     * 7 = 行盒下半高亮带、色取 [underlineColorArgb]），5 及未知值降级为
     * 实线（明示不支持花色）。
     */
    val underlineMode: Int,

    /** true = 背景高亮带（TextProcessStyle.bgColor 非空的标记）。 */
    val highlight: Boolean,

    /**
     * 标记身份（宿主 book_marks.id，含宿主高亮规则等非用户标记来源的
     * 合成 id）。点按命中 → 端口操作（findMarking/deleteMarking）的定位键。
     * 宿主实现义务：装饰合并按 markingId + 样式签名分组，不同标记不并入
     * 同一 run。
     */
    val markingId: String,

    /**
     * 下划线绘制几何（px，宿主 `ReaderUnderline` 同源透传；null = 宿主未提供，
     * 模块按内置默认绘制）。
     *
     * 为什么透传而不是模块自算：完整模式的下划线 y = **行盒下沿 + offsetPx**，
     * 线宽 / 虚线节距 / 波浪幅度波长 / 双线间距都来自宿主样式；模块若自拟
     * 公式（早期为「基线下方 12% 行盒高」）会与宿主有明显落差——真机反馈
     * 「eink 画的线离文本底部太近」。透传后两种模式逐像素对齐，宿主改样式
     * 常量或高亮规则自带线宽也能如实呈现。
     */
    val underline: ReaderUnderlineGeometry? = null,

    /** 高亮带颜色（宿主灰度换算后；null = 模块主题高亮色）。 */
    val highlightColorArgb: Int? = null,

    /** 下划线/删除线/荧光带颜色（宿主灰度换算后；null = 模块主题文字色）。 */
    val underlineColorArgb: Int? = null,
)

/**
 * 行内一段书内链接（0.8.5 起）。区间为行内拼接文本的 UTF-16 半开区间
 * [start, end)；[link] 是宿主排版元素 link 的原样字符串（相对/绝对书内
 * 链接，解析在宿主侧）。
 *
 * 宿主映射义务：同行相邻且 link 全等的段合并为一个 run；无链接的段不成
 * run。模块给链接文本画下划线提示可点，点按命中经
 * [ReaderEngine.loadInPageNote] 就地取注释正文。
 */
@Stable
class ReaderLinkRun(
    val start: Int,
    val end: Int,
    val link: String,
)

/**
 * 页级横线（px，引擎排版坐标系）：模块按值绘制一条水平线。几何与完整
 * 模式 `ReaderRuleDrawCommand` 同源——整页文字下划线的 bounds 是零高
 * 矩形（top == bottom = 线 y），章节分隔线是线宽高的窄带（模块取窄带
 * 中点为线 y）。
 */
class ReaderRuleLine(
    /** 左端 x。 */
    val left: Float,
    /** 线上沿 y（整页下划线 = 线 y 本身）。 */
    val top: Float,
    /** 右端 x。 */
    val right: Float,
    /** 下沿 y（整页下划线与 [top] 相等）。 */
    val bottom: Float,
    /** 线色（宿主灰度换算后）。 */
    val colorArgb: Int,
    /** 线宽。 */
    val widthPx: Float,
    /** true = 虚线。 */
    val dashed: Boolean,
    /** 虚线墨长。 */
    val dashOnPx: Float,
    /** 虚线空长。 */
    val dashOffPx: Float,
)

/**
 * 页级段落标记（px，引擎排版坐标系，0.8.6 起）：有序列表序号 / 无序列表
 * 圆点 / 引用竖条。几何与完整模式 `ReaderElement.ParagraphMarker`
 * 同源原样拷贝，绘制语义按其三分支镜像：
 * - [label] 非空（有序列表序号）：以 [textSizePx] 字号、右对齐画在
 *   ([right], [bottom])——完整模式 drawNumberedParagraphMarker 同位；
 * - [circular] = true 且 [label] 为 null（无序列表圆点）：以 ([left], [top])
 *   为圆心、[strokeWidthPx]/2 为半径画实心圆；
 * - 其余（引用竖条）：([left], [top]) → ([right], [bottom]) 画线，线宽
 *   [strokeWidthPx]。
 *
 * 序号（[label] 非空）的 [textSizePx] 与 [colorArgb] 是宿主的映射义务：
 * 引擎给序号的是「行内首个文本项」的样式，而带注入段首缩进的列表项里
 * 那是零宽隐藏的缩进字形（正文基线样式）。墨水屏口径要求序号与条目文字
 * 同大同色（2026-12-18 真机反馈），宿主须改取条目首个文本字形的字号/字色
 * （EssentialReader 宿主见 `ReaderPageSnapshotMapper.itemFirstGlyphStyleAfter`）。
 * 这是墨水屏对完整模式的**有意偏离**（只改墨水屏，不动共享分页器）；圆点/
 * 引用条原样。
 *
 * 标记是排版装饰而非正文：不进入行结构、不占正文坐标（选区/命中/书签
 * 文本语义不含它），模块不做几何推断。
 */
@Stable
class ReaderPageMarker(
    /** 标记盒左缘。 */
    val left: Float,
    /** 标记盒上缘（圆点圆心 y）。 */
    val top: Float,
    /** 标记盒右缘（序号文字右对齐基点 x）。 */
    val right: Float,
    /** 标记盒下缘（序号文字基线 y）。 */
    val bottom: Float,
    /** 标记色（宿主灰度换算后；序号取条目首个文本字形，见类 KDoc）。 */
    val colorArgb: Int,
    /** 圆点半径基数 / 引用条线宽（px）。 */
    val strokeWidthPx: Float,
    /** true = 无序列表圆点；false = 引用竖条或序号（由 [label] 区分）。 */
    val circular: Boolean,
    /** 有序列表序号文本（null = 无序号标记：圆点或引用条）。 */
    val label: String? = null,
    /** 序号文字字号（px；[label] 为 null 时无意义；取条目首个文本字形，见类 KDoc）。 */
    val textSizePx: Float = 0f,
)

/**
 * 下划线几何（px）：与宿主 `ReaderUnderline` 一一对应，模块不再自拟参数。
 *
 * 坐标口径与宿主画布一致——同一页快照里元素 bounds / 行盒都是同一像素空间，
 * 因此 `y = line.bottom + offsetPx` 在两种模式下落在同一位置。
 */
data class ReaderUnderlineGeometry(
    /** 线宽（宿主 TextProcessStyle.underlineWidth）。 */
    val widthPx: Float,
    /** 行盒下沿之下的偏移（宿主 TextProcessStyle.underlineOffset；可负）。 */
    val offsetPx: Float,
    /** 虚线墨长。 */
    val dashOnPx: Float,
    /** 虚线空长。 */
    val dashOffPx: Float,
    /** 波浪幅度（±）。 */
    val waveAmplitudePx: Float,
    /** 波浪半波长（宿主 createWavePath 的 quad 段长）。 */
    val waveLengthPx: Float,
    /** 双线第二根相对第一根的额外间距（宿主再叠加一个线宽）。 */
    val doubleLineGapPx: Float,
)
