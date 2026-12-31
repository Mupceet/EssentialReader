package io.legado.app.feature.reader.legacy

import io.legado.app.R
import io.legado.app.constant.ReadTipType
import io.legado.app.feature.reader.core.model.ReaderTipInlineGraphic
import io.legado.app.feature.reader.core.model.ReaderTipValueContext
import io.legado.app.feature.reader.core.model.ReaderTipValueFormatter
import io.legado.app.feature.reader.core.model.ReaderTipValueType
import io.legado.app.feature.reader.core.model.ReaderTipVisual
import io.legado.app.model.ReadBook
import splitties.init.appCtx
import java.text.DecimalFormat

/**
 * 页眉/页脚信息槽位共享解析器：完整模式装饰工厂与 E-Ink 桥共用一份。
 * 解析产物同时携带文本与视觉类型（电量图形/箭头保持原样，不再文本化
 * 降级）；同型多槽只取首个、空文本文本槽留空。
 */
object ReaderTipSlotResolver {

    /** 单个槽位的最终渲染模型（所属条带与对齐由槽位下标决定）。 */
    data class ResolvedTipSlot(
        val text: String,
        val visual: ReaderTipVisual = ReaderTipVisual.TEXT,
        val batteryPercent: Int = 0,
        /**
         * [text] 内嵌图形电池的落点与样式：自定义模板里 `{Battery}` /
         * `{BatteryInside}` / `{BatteryIcon}` 的解析产物，只在
         * [ReaderTipVisual.TEXT] 下出现，绘制见 `ReaderTipInlineLayout`。
         */
        val inlineGraphics: List<ReaderTipInlineGraphic> = emptyList(),
    )

    /** ReadTipType → 文本取值类型。 */
    fun type(type: Int): ReaderTipValueType = when (type) {
        ReadTipType.tipNone -> ReaderTipValueType.NONE
        ReadTipType.tipChapterTitle -> ReaderTipValueType.CHAPTER_TITLE
        ReadTipType.tipTime -> ReaderTipValueType.TIME
        ReadTipType.tipBattery,
        ReadTipType.tipBatteryPercentage,
        ReadTipType.tipBatteryInside,
        ReadTipType.tipBatteryIcon -> ReaderTipValueType.BATTERY
        ReadTipType.tipPage -> ReaderTipValueType.PAGE
        ReadTipType.tipTotalProgress -> ReaderTipValueType.TOTAL_PROGRESS
        ReadTipType.tipPageAndTotal -> ReaderTipValueType.PAGE_AND_TOTAL
        ReadTipType.tipBookName -> ReaderTipValueType.BOOK_NAME
        ReadTipType.tipTimeBattery,
        ReadTipType.tipTimeBatteryPercentage -> ReaderTipValueType.TIME_BATTERY
        ReadTipType.tipTotalProgress1 -> ReaderTipValueType.CHAPTER_INDEX_AND_TOTAL
        ReadTipType.tipChapterTitleArrow,
        ReadTipType.tipChapterTitleArrowClassic -> ReaderTipValueType.CHAPTER_TITLE_ARROW
        ReadTipType.tipCustom -> ReaderTipValueType.CUSTOM
        ReadTipType.tipWholeBookPage -> ReaderTipValueType.WHOLE_BOOK_PAGE
        ReadTipType.tipWholeBookPageAndProgress -> ReaderTipValueType.WHOLE_BOOK_PAGE_AND_PROGRESS
        else -> ReaderTipValueType.NONE
    }

    /**
     * 单槽解析；null = 不绘制。图形槽保留视觉类型与电量，文本槽给格式化
     * 文本；tipNone/空文本文本槽返回 null。
     */
    fun resolveSlot(
        type: Int,
        context: ReaderTipValueContext,
        customTemplate: String = "",
    ): ResolvedTipSlot? = when (type) {
        ReadTipType.tipNone -> null
        ReadTipType.tipBattery -> ResolvedTipSlot(
            text = "",
            visual = ReaderTipVisual.BATTERY_OUTER,
            batteryPercent = context.batteryPercent,
        )
        ReadTipType.tipBatteryInside -> ResolvedTipSlot(
            text = "",
            visual = ReaderTipVisual.BATTERY_INNER,
            batteryPercent = context.batteryPercent,
        )
        ReadTipType.tipBatteryIcon -> ResolvedTipSlot(
            text = "",
            visual = ReaderTipVisual.BATTERY_ICON,
            batteryPercent = context.batteryPercent,
        )
        ReadTipType.tipTimeBattery -> ResolvedTipSlot(
            text = context.time,
            visual = ReaderTipVisual.BATTERY_INNER,
            batteryPercent = context.batteryPercent,
        )
        ReadTipType.tipChapterTitleArrow,
        ReadTipType.tipChapterTitleArrowClassic -> ResolvedTipSlot(
            text = context.chapterTitle,
            visual = ReaderTipVisual.ARROW,
            batteryPercent = context.batteryPercent,
        )
        // 自定义模板：三个图形占位符不产生文字，记为内嵌图形的落点与样式；只有图形
        // 的模板（文案为空）照样绘制
        ReadTipType.tipCustom -> ReaderTipValueFormatter.formatCustom(customTemplate, context).let { custom ->
            if (custom.text.isEmpty() && custom.graphics.isEmpty()) {
                null
            } else {
                ResolvedTipSlot(
                    text = custom.text,
                    batteryPercent = context.batteryPercent,
                    inlineGraphics = custom.graphics,
                )
            }
        }
        else -> {
            val text = ReaderTipValueFormatter.format(type(type), context, customTemplate)
            if (text.isEmpty()) null else ResolvedTipSlot(text = text)
        }
    }

    /**
     * 一个条带（页眉或页脚）按配置位产出槽位：同（类型+模板）多槽只取
     * 首个、其余为 null——对照完整模式工厂 tips() 的 seen 去重语义；
     * 返回值固定 3 项，下标对应 左/中/右。
     */
    fun resolveBand(
        context: ReaderTipValueContext,
        slots: List<Pair<Int, String>>,
    ): List<ResolvedTipSlot?> {
        val seen = mutableSetOf<Pair<Int, String>>()
        return List(slots.size) { index ->
            val config = slots[index]
            if (!seen.add(config)) {
                null
            } else {
                resolveSlot(config.first, context, config.second)
            }
        }
    }

    /**
     * 阅读进度，逐条对照旧 `TextPage.readProgress`（自工厂平移，行为不变）：
     * `chapterSize == 0` 或"首页且章还没排出页" → `0.0%`；章还没排出页 → 按章计；
     * 其余按"章 + 页"计，且未真正读完时不允许显示 100%。
     */
    fun readProgress(chapterIndex: Int, pageIndex: Int, pageCount: Int, chapterCount: Int): String {
        if (chapterCount == 0 || (pageCount == 0 && chapterIndex == 0)) return ZERO_PROGRESS
        val formatter = DecimalFormat("0.0%")
        if (pageCount == 0) {
            return formatter.format((chapterIndex + 1.0f) / chapterCount.toDouble())
        }
        var progress = formatter.format(
            chapterIndex * 1.0f / chapterCount +
                1.0f / chapterCount * (pageIndex + 1) / pageCount.toDouble(),
        )
        if (progress == "100.0%" && (chapterIndex + 1 != chapterCount || pageIndex + 1 != pageCount)) {
            progress = "99.9%"
        }
        return progress
    }

    /**
     * 槽位取值上下文（完整模式 create 与 E-Ink 桥共用）：时间由调用方传入
     * 现值（完整模式工厂保留「空则现取」兜底，E-Ink 桥恒传现值）、电量钳
     * 0..100、章数至少 1、页数未知给 `-`、整书页数文案本地化并带 `- / -`
     * 兜底。整书页数状态取 [ReadBook.getWholeBookPageState]（两模式共用
     * 同一份全局分页状态）。
     */
    fun buildContext(
        bookName: String,
        chapterTitle: String,
        chapterIndex: Int,
        pageIndex: Int,
        chapterPageCount: Int,
        chapterCount: Int,
        time: String,
        batteryPercent: Int,
    ): ReaderTipValueContext {
        val wholeBook = ReadBook.getWholeBookPageState(chapterIndex, pageIndex)
        return ReaderTipValueContext(
            bookName = bookName,
            chapterTitle = chapterTitle,
            time = time,
            batteryPercent = batteryPercent.coerceIn(0, 100),
            chapterIndex = chapterIndex,
            chapterCount = chapterCount.coerceAtLeast(1),
            pageIndex = pageIndex,
            pageCount = chapterPageCount.coerceAtLeast(1),
            readProgress = readProgress(
                chapterIndex = chapterIndex,
                pageIndex = pageIndex,
                pageCount = chapterPageCount,
                chapterCount = chapterCount,
            ),
            pageCountText = if (chapterPageCount <= 0) {
                ReaderTipValueFormatter.UNKNOWN_PAGE_COUNT
            } else {
                chapterPageCount.toString()
            },
            wholeBookPageText = when {
                wholeBook == null -> appCtx.getString(R.string.whole_book_page_unavailable)
                !wholeBook.estimated && wholeBook.allPreviousChaptersExact -> appCtx.getString(
                    R.string.whole_book_page_format,
                    wholeBook.currentPage,
                    wholeBook.totalPages,
                )

                else -> appCtx.getString(
                    R.string.whole_book_page_estimated_format,
                    wholeBook.currentPage.toString(),
                    wholeBook.totalPages.toString(),
                )
            },
            wholeBookPageIndex = wholeBook?.currentPage,
            wholeBookPageCount = wholeBook?.totalPages,
        )
    }

    private const val ZERO_PROGRESS = "0.0%"
}
