package io.legado.app.eink.bridge

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookSource
import io.legado.app.help.book.ChapterCacheTheme
import io.legado.app.help.book.isLocal
import io.legado.app.eink.contract.ReaderChunkPaintOverride
import io.legado.app.eink.contract.ReaderDecorationRun
import io.legado.app.eink.contract.ReaderImageSlot
import io.legado.app.eink.contract.ReaderLinkRun
import io.legado.app.eink.contract.ReaderPageLine
import io.legado.app.eink.contract.ReaderPageMarker
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPaintSpec
import io.legado.app.eink.contract.ReaderRuleLine
import io.legado.app.eink.contract.ReaderUnderlineGeometry
import io.legado.app.feature.reader.core.model.ReaderElement
import io.legado.app.feature.reader.core.model.ReaderPage
import io.legado.app.feature.reader.core.model.ReaderTextStyle
import io.legado.app.feature.reader.core.model.ReaderUnderline
import io.legado.app.feature.reader.platform.ReaderAndroidPaintFactory
import io.legado.app.feature.reader.platform.ReaderAndroidPaginationStyle
import io.legado.app.model.ImageProvider
import io.legado.app.model.ReadBook
import io.legado.app.model.localBook.LocalBookSemanticHtml
import java.text.DecimalFormat
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ReaderPage → 模块快照映射器（宿主唯一新增渲染职责）。
 *
 * 上游排版核心（feature/reader/core）的页对象是扁平元素流：每个
 * [ReaderElement.Text] 是一个排版簇（CJK 逐字），自带测量好的横坐标与
 * 基线；同一视觉行的元素共享行顶 y。本映射器把它折叠回模块画布的
 * 「行 → 段」结构，并消化字段漂移：
 *  - 行的标题性由元素的 emphasized 承载（分页器对标题段落恒写 true）；
 *  - API35+ 的逐字字距半格补偿（View 版画布行为）在映射期算进 x 坐标，
 *    模块不再感知；
 *  - 图片元素自带最终布局矩形（缩放/居中已由分页器算好），槽位整框
 *    透传，模块按 fullLine 铺满即与引擎布局一致；
 *  - 划线/高亮样式（ReaderTextStyle.underline/backgroundArgb）折叠为行内
 *    装饰 run（相邻且样式签名 + markingId 全等的段合并——run.markingId 是
 *    模块点按命中的定位键，不同标记不并入同一 run）；颜色以**灰度**跨桥
 *    （亮度公式换算、保留 alpha，见 [toEInkGrayArgb]）——墨水屏无彩色，
 *    灰度是规则彩色的等价表达，模块按值绘制；
 *  - 高亮规则的字体覆盖（字号差/字重/自定义字体/字色）折为逐段画笔覆盖
 *    [ReaderChunkPaintOverride]——引擎按覆盖参数测宽，模块按同值绘制才
 *    不会画不满/溢出测宽槽；覆盖判定与基线（排版样式工厂的 body/title
 *    style）比对，无差异不发射；
 *  - 段落边界（paragraphBreaksAfter）从排版块结构推导：元素携带块序号
 *    （paragraphIndex），同一文本块的折行续行间 0、块末行 1、其后每个
 *    空行/占位块（Spacer 等，不产生行）累加 1——与分页器拼 pageText 的
 *    `append('\n')` 口径（段末/空行各一个）同构。
 *  - 页级横线（ReaderElement.Rule——整页文字下划线与章节分隔线）原样
 *    透传为 [ReaderRuleLine]（几何拷贝、颜色灰度换算），Rule 的段末证据
 *    职责保持不变。
 *  - 页级段落标记（ReaderElement.ParagraphMarker——有序列表序号/无序圆点/
 *    引用条）透传为 [ReaderPageMarker]（几何拷贝、颜色灰度换算），不产生
 *    行、不参与段落边界推导；模块按完整模式三分支语义绘制（0.8.6 起——
 *    此前整类丢弃，墨水屏列表无序号）。其中**有序表序号的字号与颜色改随
 *    条目首个文本字形**（墨水屏口径，有意偏离完整模式且不动共享分页器，
 *    见 [itemFirstGlyphStyleAfter]）；圆点/引用条原样。
 *
 * 画笔规格只拷贝测量耦合参数（字号/字距/字体/可变字重）——快照坐标
 * 是引擎按这些参数测量的，模块必须按同值绘制才不错位；阴影等纯视觉
 * 效果不跨桥（E-Ink 阅读不渲染，既定产品取舍），斜体跨桥：skew 只剪切
 * 字形轮廓、不改步进宽、无对齐风险——基线斜体随规格（textSkewX，
 * 0.8.2 起；此前经「元素样式 merge 正文基线」的通路逐段覆盖生效），
 * 规则斜体仅在与基线不同时经逐段覆盖（加斜 / 显式去斜）。
 *
 * 在引擎回调线程调用，产物不可变、跨线程安全。
 */
internal object ReaderPageSnapshotMapper {

    /** 生产入口：规格取分页同源样式画笔，进度文本由分页方按页上下文计算。 */
    fun map(
        page: ReaderPage,
        paginationStyle: ReaderAndroidPaginationStyle,
        sessionBook: Book?,
        readProgress: String,
        bookmarkBadge: Boolean = false,
    ): ReaderPageSnapshot =
        mapWithSpecs(
            page = page,
            titleSpec = paginationStyle.titlePaint.copyPaintSpec(),
            contentSpec = paginationStyle.bodyPaint.copyPaintSpec(),
            sdkInt = Build.VERSION.SDK_INT,
            sessionBook = sessionBook,
            readProgress = readProgress,
            bookmarkBadge = bookmarkBadge,
            titleBaseline = ReaderChunkBaseline(
                fontPath = paginationStyle.titleStyle.fontPath,
                fontWeight = paginationStyle.titleStyle.fontWeight,
                fontFamily = paginationStyle.titleStyle.fontFamily,
                colorArgb = paginationStyle.titlePaint.color,
            ),
            contentBaseline = ReaderChunkBaseline(
                fontPath = paginationStyle.bodyStyle.fontPath,
                fontWeight = paginationStyle.bodyStyle.fontWeight,
                fontFamily = paginationStyle.bodyStyle.fontFamily,
                colorArgb = paginationStyle.bodyPaint.color,
            ),
            contentFillRatio = contentFillRatio(
                page = page,
                bodyLineAdvancePx =
                    paginationStyle.bodyTextHeightPx + paginationStyle.lineSpacingExtra,
            ),
            imageLoader = ::defaultImageLoader,
        )

    /** 纯函数核心（单测直接喂规格与 SDK 版本）。 */
    internal fun mapWithSpecs(
        page: ReaderPage,
        titleSpec: ReaderPaintSpec,
        contentSpec: ReaderPaintSpec,
        sdkInt: Int,
        sessionBook: Book?,
        readProgress: String,
        bookmarkBadge: Boolean = false,
        contentFillRatio: Float = 1f,
        imageLoader: (Book, String) -> (Int, Int) -> Bitmap?,
        /** 标题行覆盖判定基线（缺省 = 无基准可比：不发射字体与字色覆盖）。 */
        titleBaseline: ReaderChunkBaseline = ReaderChunkBaseline(),
        /** 正文行覆盖判定基线（缺省同上）。 */
        contentBaseline: ReaderChunkBaseline = ReaderChunkBaseline(),
    ): ReaderPageSnapshot {
        val staged = ArrayList<LineBuffer>()
        val images = ArrayList<ReaderImageSlot>()
        val ruleLines = ArrayList<ReaderRuleLine>()
        val markers = ArrayList<ReaderPageMarker>()
        var buffer: LineBuffer? = null
        // 覆盖签名 → 共享实例（页内等值段复用同一覆盖对象，模块画笔缓存按值命中）
        val overrideInterned = HashMap<ChunkOverrideSignature, ReaderChunkPaintOverride>()
        // 段落边界推导状态（见类 KDoc）：元素 paragraphIndex 是分页器写入的块序号
        var lastTextBlockIndex: Int? = null
        var pendingBlankLines = 0
        var trailingBlockElement = false
        // 页内注释只对本地书成立（契约 ReaderPageLine.links / ReaderImageSlot.link 的取文方
        // 只解析本地书）：且只下发书内链接（与完整模式/加载器同一把尺，见
        // [isInternalLink]）——网络书、外链与不支持的协议不下发、不带下划线，
        // 点按行为与该特性引入前一致
        val linkPassthrough = sessionBook?.isLocal == true

        // 按下标遍历：段落标记要向后找同行的条目首个文本字形
        for (elementIndex in page.elements.indices) {
            val element = page.elements[elementIndex]
            when (element) {
                is ReaderElement.Text -> {
                    val blockIndex = element.paragraphIndex
                    if (blockIndex != lastTextBlockIndex) {
                        if (lastTextBlockIndex == null) {
                            // 页首空行：宿主 page.text 的前导 \n（宿主落库 `bookmarkDisplayText` 的 trim 消化该前导），不计入任何行
                            pendingBlankLines = 0
                        } else {
                            // 新文本块开始 = 上一个文本块已收尾：残留 buffer 的末行先落盘，
                            // 其段末边界 = 1 + 其后累计的空行块数
                            buffer?.flushInto(staged)
                            buffer = null
                            staged.lastOrNull()?.let { it.breaksAfter = 1 + pendingBlankLines }
                            pendingBlankLines = 0
                        }
                        lastTextBlockIndex = blockIndex
                    }
                    trailingBlockElement = false
                    var line = buffer
                    // 同一视觉行的元素共享行顶 y（分页器逐行使用同一 y 值）
                    if (line != null && element.bounds.top != line.top) {
                        line.flushInto(staged)
                        line = null
                    }
                    if (line == null) {
                        line = LineBuffer().also {
                            it.top = element.bounds.top
                            it.bottom = element.bounds.bottom
                            it.baseY = element.baselinePx
                            it.isTitle = element.emphasized
                        }
                        buffer = line
                    } else if (element.bounds.bottom > line.bottom) {
                        line.bottom = element.bounds.bottom
                    }
                    val spec = if (element.emphasized) titleSpec else contentSpec
                    // API 35+ drawText 会将 letterSpacing 应用在两侧，View 版同样补偿半格
                    val halfSpacing =
                        if (sdkInt >= 35) spec.letterSpacing * spec.textSizePx * 0.5f else 0f
                    line.chunks.add(element.value)
                    line.xs.add(element.bounds.left + halfSpacing)
                    line.chapterPositions.add(element.chapterPosition)
                    line.underlineModes.add(element.style.underline?.mode ?: 0)
                    line.highlights.add(element.style.backgroundArgb != null)
                    line.highlightGrays.add(element.style.backgroundArgb?.toEInkGrayArgb())
                    line.underlineGrays.add(element.style.underline?.colorArgb?.toEInkGrayArgb())
                    line.markingIds.add(element.markingId.orEmpty())
                    line.links.add(element.link?.takeIf { linkPassthrough && isInternalLink(it) }.orEmpty())
                    // 下划线几何透传给模块（宿主样式即唯一真源，见 ReaderUnderlineGeometry）
                    line.underlines.add(element.style.underline?.toGeometry())
                    line.chunkOverrideCandidates.add(
                        element.chunkOverride(
                            spec = spec,
                            baseline = if (element.emphasized) titleBaseline else contentBaseline,
                            sdkInt = sdkInt,
                            interned = overrideInterned,
                        )
                    )
                }

                is ReaderElement.Image -> {
                    buffer?.flushInto(staged)
                    buffer = null
                    // 独立图片块：其前的文本块已收尾（pageText 里段末 \n 先于 \uFFFC）
                    trailingBlockElement = true
                    val book = sessionBook
                    images.add(
                        ReaderImageSlot(
                            x0 = element.bounds.left,
                            x1 = element.bounds.right,
                            lineTop = element.bounds.top,
                            lineBottom = element.bounds.bottom,
                            lineHeight = element.bounds.height,
                            fullLine = true,
                            loader = if (book != null) {
                                imageLoader(book, element.source)
                            } else {
                                { _, _ -> null }
                            },
                            // 交互元数据原样透传（点击动作分派用，见契约
                            // ReaderImageSlot KDoc）；与几何测量无关
                            source = element.source,
                            action = element.action,
                            // 书内链接（外层 <a href> 包住的小图）：模块点按命中后经
                            // loadInPageNote 取注释正文（0.8.5）；非本地书与外链不下发
                            link = element.link?.takeIf { linkPassthrough && isInternalLink(it) },
                        )
                    )
                }

                is ReaderElement.Spacer ->
                    // 空行块（BlankLine）：宿主 pageText 为它单独补一个 \n，
                    // 累加进上一个文本块的段末边界（空行分隔 = 2）
                    pendingBlankLines++

                is ReaderElement.Rule -> {
                    // 分隔线是独立块：其前的文本块已收尾（pageText 补过段末 \n），
                    // 自身不产生行也不补 \n，仅作末行段末证据
                    trailingBlockElement = true
                    // 同一元素顺带透传为页级横线（整页文字下划线/章节分隔线）：
                    // 几何原样拷贝（完整模式 ReaderRuleDrawCommand 同源），
                    // 颜色灰度换算（口径同行内装饰）
                    ruleLines += ReaderRuleLine(
                        left = element.bounds.left,
                        top = element.bounds.top,
                        right = element.bounds.right,
                        bottom = element.bounds.bottom,
                        colorArgb = element.colorArgb.toEInkGrayArgb(),
                        widthPx = element.widthPx,
                        dashed = element.dashed,
                        dashOnPx = element.dashOnPx,
                        dashOffPx = element.dashOffPx,
                    )
                }

                is ReaderElement.ParagraphMarker -> {
                    // 段落标记（列表序号/圆点/引用条）：纯装饰原样透传——不产生
                    // 行、不置段末证据（标记先于其段落首行文本发射，属块首装饰，
                    // 段落边界推导只认块末结构）。绘制语义镜像完整模式
                    // ReaderCanvasSurface 三分支（序号右对齐 (right,bottom)、
                    // 圆点 (left,top) 圆心、引用条 (left,top)→(right,bottom)），
                    // 颜色灰度换算（口径同行内装饰）
                    // 有序表序号例外：字号与颜色随条目首个文本字形（见
                    // [itemFirstGlyphStyleAfter]）；圆点/引用条原样
                    val itemStyle =
                        if (element.label != null) page.itemFirstGlyphStyleAfter(elementIndex) else null
                    markers += ReaderPageMarker(
                        left = element.bounds.left,
                        top = element.bounds.top,
                        right = element.bounds.right,
                        bottom = element.bounds.bottom,
                        colorArgb = (itemStyle?.colorArgb ?: element.colorArgb).toEInkGrayArgb(),
                        strokeWidthPx = element.strokeWidthPx,
                        circular = element.circular,
                        label = element.label,
                        textSizePx = itemStyle?.fontSizePx ?: element.textSizePx,
                    )
                }

                else -> Unit // 评论/动作等元素：E-Ink 不渲染（同 View 画布 else 分支）
            }
        }
        buffer?.flushInto(staged)
        // 末行按页内可见结构填实际边界：空行累计 +（其后还有独立非文本块时的）段末 1；
        // 页尾无任何后续元素时无法区分「同段续行跨页」与「块在页底收尾」，按续行 0 填
        // （末行值不参与模块拼装，见契约 ReaderPageLine.paragraphBreaksAfter）
        staged.lastOrNull()?.let {
            it.breaksAfter = pendingBlankLines + if (pendingBlankLines > 0 || trailingBlockElement) 1 else 0
        }
        return ReaderPageSnapshot(
            title = page.chapterTitle,
            readProgress = readProgress,
            titleSpec = titleSpec,
            contentSpec = contentSpec,
            lines = staged.map { it.toLine() },
            images = images,
            ruleLines = ruleLines,
            markers = markers,
            bookmarkBadge = bookmarkBadge,
            contentFillRatio = contentFillRatio,
        )
    }

    /**
     * 书内链接判定：与完整模式内链跳转、页内注释加载器同一把尺
     * （[LocalBookSemanticHtml.classifyLink]，纯正则分类、无 IO）。无 scheme
     * 的引用（`#fn1`、`notes.xhtml#n1`）与 MOBI `filepos:` / `kindle:pos:`
     * 形态为书内链接；`http(s)` / `mailto` / `tel` / 协议相对 `//…` 外链与
     * `javascript:` 等不支持的协议不判内链——外链点按本就是死路（加载器
     * 判 external → NotFound），不下发即不带下划线，点按无响应与特性前一致。
     */
    private fun isInternalLink(link: String): Boolean =
        LocalBookSemanticHtml.classifyLink(link) == LocalBookSemanticHtml.LinkKind.INTERNAL

    /**
     * 有序表序号所在行里、序号之后的首个非空白文本字形的样式（没有 = null）。
     *
     * 墨水屏口径：序号随条目文字同大同色（2026-12-18 真机反馈；只改墨水屏，
     * 共享分页器与完整模式不动）。分页器给序号的是「行内首个文本项」的样式：
     * 生产链路每段都带阅读器注入的段首缩进，列表项是结构块，这两个缩进字形
     * 被保留为零宽隐藏项（正文基线样式）排在条目文字之前——序号因此落回
     * 正文大小与正文色。这里跳过空白项、只认同行（行顶相同）的文本字形；
     * 找不到（条目首行没有文字）返回 null，调用方沿用引擎给的值。
     */
    private fun ReaderPage.itemFirstGlyphStyleAfter(markerIndex: Int): ReaderTextStyle? {
        val lineTop = elements[markerIndex].bounds.top
        for (index in markerIndex + 1 until elements.size) {
            val text = elements[index] as? ReaderElement.Text ?: continue
            if (text.bounds.top != lineTop) return null
            if (text.value.isBlank()) continue
            return text.style
        }
        return null
    }

    /** 行内累积中的文本段；flush 落盘到暂存区，边界确定后经 [toLine] 物化。 */
    private class LineBuffer {
        val chunks = ArrayList<String>()
        val xs = ArrayList<Float>()
        val chapterPositions = ArrayList<Int>()
        // 与 chunks 平行的逐段装饰签名（underline.mode；backgroundArgb 是否非空；
        // 两者的灰度色；markingId 归一后的标记身份——null 表示非用户标记来源，归一为空串）
        val underlineModes = ArrayList<Int>()
        val highlights = ArrayList<Boolean>()
        val highlightGrays = ArrayList<Int?>()
        val underlineGrays = ArrayList<Int?>()
        val markingIds = ArrayList<String>()
        // 与 chunks 平行的宿主下划线几何（ReaderUnderline → 契约 ReaderUnderlineGeometry）
        val underlines = ArrayList<ReaderUnderlineGeometry?>()
        // 与 chunks 平行的逐段画笔覆盖（null = 沿用行规格；页内已按签名共享实例）
        val chunkOverrideCandidates = ArrayList<ReaderChunkPaintOverride?>()
        // 与 chunks 平行的逐段书内链接（null/空 = 无链接；flush 时折成 ReaderLinkRun）
        val links = ArrayList<String>()
        var top = 0f
        var bottom = 0f
        var baseY = 0f
        var isTitle = false

        /** 本行之后的段落边界数（映射主循环按块结构回填，见类 KDoc）。 */
        var breaksAfter = 0

        /** flush 时构建的行内装饰 run（构建逻辑与合并键见 [buildDecorations]）。 */
        private var decorations: List<ReaderDecorationRun> = emptyList()

        /** flush 时构建的行内链接 run（构建逻辑见 [buildLinks]）。 */
        private var linkRuns: List<ReaderLinkRun> = emptyList()

        /** flush 时把相邻同签名段合并为行内装饰 run（行内拼接文本 UTF-16 索引）。
         *  合并键 = (underlineMode, highlight, highlightGray, underlineGray, markingId,
         *  underlineGeometry) 全等：不同标记/不同灰度不并入同一 run
         *  （run.markingId 是点按命中的定位键，灰度是 run 自带绘制色）。 */
        private fun buildDecorations(): List<ReaderDecorationRun> {
            val runs = ArrayList<ReaderDecorationRun>()
            var runStart = -1
            var runMode = 0
            var runHighlight = false
            var runHighlightGray: Int? = null
            var runUnderlineGray: Int? = null
            var runMarkingId = ""
            var runUnderline: ReaderUnderlineGeometry? = null
            var offset = 0
            for (i in chunks.indices) {
                val mode = underlineModes[i]
                val highlight = highlights[i]
                val highlightGray = highlightGrays[i]
                val underlineGray = underlineGrays[i]
                val markingId = markingIds[i]
                val underline = underlines[i]
                val same = runStart >= 0 && mode == runMode && highlight == runHighlight &&
                    highlightGray == runHighlightGray && underlineGray == runUnderlineGray &&
                    markingId == runMarkingId && underline == runUnderline
                if (!same) {
                    // 无签名段（0, false）只负责截断前序 run，自身不成 run
                    if (runStart >= 0 && (runMode != 0 || runHighlight)) {
                        runs.add(
                            ReaderDecorationRun(
                                runStart, offset, runMode, runHighlight, runMarkingId, runUnderline,
                                highlightColorArgb = runHighlightGray,
                                underlineColorArgb = runUnderlineGray,
                            )
                        )
                    }
                    runStart = offset
                    runMode = mode
                    runHighlight = highlight
                    runHighlightGray = highlightGray
                    runUnderlineGray = underlineGray
                    runMarkingId = markingId
                    runUnderline = underline
                }
                offset += chunks[i].length
            }
            if (runStart >= 0 && (runMode != 0 || runHighlight)) {
                runs.add(
                    ReaderDecorationRun(
                        runStart, offset, runMode, runHighlight, runMarkingId, runUnderline,
                        highlightColorArgb = runHighlightGray,
                        underlineColorArgb = runUnderlineGray,
                    )
                )
            }
            return runs
        }

        /** 把相邻且 link 全等的段合并为链接 run（行内拼接文本 UTF-16 索引）；无链接段不成 run。 */
        private fun buildLinks(): List<ReaderLinkRun> {
            val runs = ArrayList<ReaderLinkRun>()
            var runStart = -1
            var runLink = ""
            var offset = 0
            for (i in chunks.indices) {
                val link = links[i]
                if (runStart >= 0 && link != runLink) {
                    if (runLink.isNotEmpty()) runs += ReaderLinkRun(runStart, offset, runLink)
                    runStart = -1
                }
                if (runStart < 0 && link.isNotEmpty()) {
                    runStart = offset
                    runLink = link
                }
                offset += chunks[i].length
            }
            if (runStart >= 0 && runLink.isNotEmpty()) runs += ReaderLinkRun(runStart, offset, runLink)
            return runs
        }

        fun flushInto(lines: MutableList<LineBuffer>) {
            if (chunks.isEmpty()) return
            decorations = buildDecorations()
            linkRuns = buildLinks()
            lines.add(this)
        }

        /** 边界回填完成后物化为契约行（paragraphBreaksAfter 见映射主循环）。 */
        fun toLine(): ReaderPageLine = ReaderPageLine(
            baseY = baseY,
            isTitle = isTitle,
            chunks = chunks,
            x = xs.toFloatArray(),
            chapterPositions = chapterPositions.toIntArray(),
            top = top,
            bottom = bottom,
            paragraphBreaksAfter = breaksAfter,
            decorations = decorations,
            chunkOverrides = if (chunkOverrideCandidates.all { it == null }) {
                emptyList()
            } else {
                chunkOverrideCandidates
            },
            links = linkRuns,
        )
    }

    /**
     * 阅读进度文本（沿用旧 TextPage.readProgress 公式）：章节进度加上页内
     * 进度折算，"0.0%" 格式；未到末章末页却算出 100.0% 时钳到 "99.9%"。
     */
    internal fun readProgress(
        chapterIndex: Int,
        localPageIndex: Int,
        chapterPageCount: Int,
        chapterSize: Int,
    ): String {
        val formatter = DecimalFormat("0.0%")
        if (chapterSize == 0 || chapterPageCount == 0 && chapterIndex == 0) {
            return "0.0%"
        }
        if (chapterPageCount == 0) {
            return formatter.format((chapterIndex + 1.0f) / chapterSize.toDouble())
        }
        var percent = formatter.format(
            chapterIndex * 1.0f / chapterSize +
                1.0f / chapterSize * ((localPageIndex + 1) / chapterPageCount.toDouble())
        )
        if (percent == "100.0%" &&
            (chapterIndex + 1 != chapterSize || localPageIndex + 1 != chapterPageCount)
        ) {
            percent = "99.9%"
        }
        return percent
    }

    /**
     * 内容填充比 (0, 1]：本页最低渲染内容盒（文本/图片元素）bottom 相对
     * 内容区高度的占比；契约 ReaderPageSnapshot.contentFillRatio 的计算
     * 义务，模块自动翻页单页时长缩放消费。判满容差与分页器「下一行放不下
     * 即换页」同源：底部剩余不足一行正文行高视为满页；无渲染内容元素
     * 或内容区退化（高度 ≤ 0）填 1.0 维持满页时长。
     */
    internal fun contentFillRatio(page: ReaderPage, bodyLineAdvancePx: Float): Float {
        val contentHeight = page.contentBottomPx - page.contentTopPx
        if (contentHeight <= 0f) return 1f
        var maxBottom = Float.NEGATIVE_INFINITY
        for (element in page.elements) {
            val bottom = when (element) {
                is ReaderElement.Text -> element.bounds.bottom
                is ReaderElement.Image -> element.bounds.bottom
                else -> null
            } ?: continue
            if (bottom > maxBottom) maxBottom = bottom
        }
        if (maxBottom == Float.NEGATIVE_INFINITY) return 1f
        if (page.contentBottomPx - maxBottom < bodyLineAdvancePx.coerceAtLeast(1f)) return 1f
        return ((maxBottom - page.contentTopPx) / contentHeight).coerceIn(0f, 1f)
    }

    private val themeImageScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val themeImageLoads = ConcurrentHashMap<String, Unit>()

    /**
     * 位图解析闭包：捕获映射时那一次的会话书（换书瞬间旧页不误取新书目录，
     * 与 View 版 ImageColumn 一致）；尺寸 ≤ 0 直接返回 null（对齐旧画布
     * 取图前防护），异常吞并返回 null，由画布跳过槽位。
     *
     * 主题感知书源的图片需按当前主题指纹读取；当前主题尚未落盘时先返回 null，
     * 由后台加载完成后触发当前页重映射，避免在画布线程阻塞下载。
     */
    private fun defaultImageLoader(book: Book, src: String): (Int, Int) -> Bitmap? =
        { w, h ->
            if (w <= 0 || h <= 0) {
                null
            } else {
                val source = ReadBook.bookSource
                val theme = ChapterCacheTheme.forImage(source, src)
                if (theme == null) {
                    runCatching { ImageProvider.getImage(book, src, w, h) }.getOrNull()
                } else {
                    ImageProvider.loadReaderBitmapIfCached(book, src, theme)
                        ?: run {
                            scheduleThemeImageLoad(book, src, source, theme, w, h)
                            null
                        }
                }
            }
        }

    private fun scheduleThemeImageLoad(
        book: Book,
        src: String,
        source: BookSource?,
        theme: ChapterCacheTheme,
        width: Int,
        height: Int,
    ) {
        val key = "${book.bookUrl}|${theme.fingerprint}|$width|$height|$src"
        if (themeImageLoads.putIfAbsent(key, Unit) != null) return
        themeImageScope.launch {
            try {
                val bitmap = ImageProvider.loadReaderBitmap(book, src, source, width, height, theme)
                if (!ImageProvider.isErrorBitmap(bitmap)) {
                    withContext(Dispatchers.Main) {
                        ReaderEngineImpl.notifyThemeImageLoaded(book.bookUrl)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            } finally {
                themeImageLoads.remove(key)
            }
        }
    }
}

/**
 * 引擎画笔 → 渲染规格（只拷贝测量耦合参数；color 由模块主题自涂，
 * 阴影/斜体/linearText 等纯视觉效果不跨桥）。这些 getter 的 API 级别
 * 均 ≤ 26（= :app minSdk），无需门控。
 *
 * [fontVariationSettings] 一律不跨桥：工厂写入 `'wght' N` 后
 * setFontVariationSettings 已把变轴烘焙进 paint.typeface（框架语义 =
 * createFromTypefaceWithVariation 克隆并替换 typeface），字符串是冗余
 * 信息——再跨桥会让模块 applySpec 每次绘制对烘焙克隆体二次克隆
 * （iFlytek Cube2 定制 minikin 二次克隆坏字体族 SIGSEGV，2026-11-09
 * 崩溃报告；标准平台也是逐帧无谓克隆字体族的纯开销）。
 */
internal fun Paint.copyPaintSpec(): ReaderPaintSpec = ReaderPaintSpec(
    textSizePx = textSize, // API 1
    letterSpacing = letterSpacing, // API 21
    typeface = typeface, // API 1（变轴已烘焙其中，见 KDoc）
    fontVariationSettings = null,
    // 基线合成斜体（0.8.2 起跨桥；引擎工厂 italic 时写 -0.25f，见
    // SYNTHETIC_ITALIC_SKEW_X 口径）
    textSkewX = textSkewX.takeIf { it != 0f },
)

/** 覆盖判定基线：排版样式工厂的 body/title style 参数（元素无差异时不发射覆盖）。 */
internal data class ReaderChunkBaseline(
    val fontPath: String = "",
    val fontWeight: Int = 400,
    val fontFamily: String = "sans-serif",
    /** 基线字色（null = 无基准可比，跳过字色覆盖判定——单测缺省路径）。 */
    val colorArgb: Int? = null,
)

/** 覆盖签名（typeface 恒为工厂缓存实例，按引用等值即参数等值）。 */
private data class ChunkOverrideSignature(
    val textSizePx: Float?,
    val typeface: Typeface?,
    val fontVariationSettings: String?,
    val colorArgb: Int?,
    val skewX: Float?,
)

/**
 * 元素样式 → 逐段画笔覆盖（与基线无差异返回 null，模块沿用行规格）。
 *
 * 与引擎测量同源：typeface 经 [ReaderAndroidPaintFactory.loadTypeface]
 * （斜体恒 false——工厂口径，斜体只经 skewX 不改字宽）；可变字重仅在
 * API 28+ 且自载 typeface（字体参数异基线）时发射——模块对 weight-alias
 * 恰好写一次，与完整模式逐段引擎画笔的写入次数同构；低版本工厂把字重折进
 * typeface 的 BOLD 档不发射（镜像同口径）；
 * 字色做灰度换算（墨水屏等价表达，基线色跳过）；斜体发射
 * [SYNTHETIC_ITALIC_SKEW_X]（bridge 镜像常量）同款合成倾斜。
 */
private fun ReaderElement.Text.chunkOverride(
    spec: ReaderPaintSpec,
    baseline: ReaderChunkBaseline,
    sdkInt: Int,
    interned: MutableMap<ChunkOverrideSignature, ReaderChunkPaintOverride>,
): ReaderChunkPaintOverride? {
    val style = style
    val textSize = style.fontSizePx.takeIf { it != spec.textSizePx }
    val fontParamsDiffer = style.fontPath != baseline.fontPath ||
        style.fontWeight != baseline.fontWeight ||
        style.fontFamily != baseline.fontFamily
    // 自载 typeface 是工厂 weight-alias（变轴未烘焙）
    val typeface = if (fontParamsDiffer) {
        ReaderAndroidPaintFactory.loadTypeface(style.fontPath, style.fontWeight, false, style.fontFamily)
    } else {
        null
    }
    // 可变字重只伴随自载 typeface 发射：字体参数同基线的段变轴已烘焙进
    // 基线 typeface（copyPaintSpec 不跨桥字符串），再发射即模块端二次
    // 应用（iFlytek Cube2 崩溃路径）；同基线但字重 400 的段不发射，
    // 不再经行规格回落继承正文 wght（对齐完整模式的 400 观感）。
    val variation = if (sdkInt >= 28 && fontParamsDiffer) {
        style.fontWeight.takeIf { it != 400 }?.let { "'wght' $it" }
    } else {
        null
    }
    val color = baseline.colorArgb
        ?.let { base -> style.colorArgb.takeIf { it != base }?.toEInkGrayArgb() }
    // 合成斜体：skew 只剪切成字形轮廓、不改步进宽，跨桥无对齐风险
    // （倾斜量见 SYNTHETIC_ITALIC_SKEW_X，镜像引擎 textSkewX 口径）。
    // 基线斜体已随行规格（spec.textSkewX）跨桥——覆盖仅在与基线**不同**
    // 时发射：规则加斜（基线正）/ 规则显式去斜（基线斜，写 0f 表达）；
    // 与基线一致（含都斜）不发射，斜体正文不再每 chunk 背 skew-only 覆盖。
    // 注意元素样式是 merge 产物（italic = 规则 ?: 正文基线），故不能用
    // style.italic 单边判断，须对 spec 差分。
    val skewX = when {
        style.italic == true && spec.textSkewX == null -> SYNTHETIC_ITALIC_SKEW_X
        style.italic == false && spec.textSkewX != null -> 0f
        else -> null
    }
    if (textSize == null && typeface == null && variation == null && color == null && skewX == null) {
        return null
    }
    val signature = ChunkOverrideSignature(textSize, typeface, variation, color, skewX)
    return interned.getOrPut(signature) {
        ReaderChunkPaintOverride(
            textSizePx = textSize,
            typeface = typeface,
            fontVariationSettings = variation,
            colorArgb = color,
            skewX = skewX,
        )
    }
}

/**
 * 彩色 → 墨水屏灰度（BT.709 亮度，保留 alpha）：彩色规则色在灰阶屏上的
 * 等价表达。宿主完成换算，模块不做色彩推断。
 */
internal fun Int.toEInkGrayArgb(): Int {
    val alpha = this ushr 24
    val r = (this shr 16) and 0xFF
    val g = (this shr 8) and 0xFF
    val b = this and 0xFF
    val y = (0.2126f * r + 0.7152f * g + 0.0722f * b).roundToInt().coerceIn(0, 255)
    return (alpha shl 24) or (y shl 16) or (y shl 8) or y
}

/**
 * 合成斜体倾斜量：镜像 `ReaderAndroidPaintFactory.create` 的
 * `textSkewX = -0.25f`（引擎口径——阅读器斜体一律 skew 合成，不换字体
 * italic 面）。刻意不改引擎文件抽公共常量：bridge 只读引擎行为，不为
 * bridge 需求动引擎平台层；引擎侧若调整该值，这里须同步。
 */
internal const val SYNTHETIC_ITALIC_SKEW_X = -0.25f

/**
 * 宿主下划线样式 → 模块绘制几何（px）：字段一一对应，模块不再自拟公式。
 * 完整模式画布用 `y = 行盒下沿 + offsetPx`，模块据此绘制即逐像素对齐
 * （见 [ReaderUnderlineGeometry]）。
 */
internal fun ReaderUnderline.toGeometry(): ReaderUnderlineGeometry = ReaderUnderlineGeometry(
    widthPx = widthPx,
    offsetPx = offsetPx,
    dashOnPx = dashOnPx,
    dashOffPx = dashOffPx,
    waveAmplitudePx = waveAmplitudePx,
    waveLengthPx = waveLengthPx,
    doubleLineGapPx = doubleLineGapPx,
)
