package io.legado.app.feature.reader.legacy

import io.legado.app.constant.ReadTipType
import io.legado.app.feature.reader.core.model.ReaderTipValueContext
import io.legado.app.feature.reader.core.model.ReaderTipVisual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 槽位解析器语义锚定：图形槽保留视觉类型（不再文本化降级）、同型多槽
 * 只取首个、tipNone/空模板槽留空、文本型直通。上下文构建（本地化整书
 * 页数文案）在 ReaderTipSlotResolverContextTest（Robolectric）。
 */
class ReaderTipSlotResolverTest {

    private val context = ReaderTipValueContext(
        bookName = "书名",
        chapterTitle = "章节",
        time = "10:05",
        batteryPercent = 85,
        chapterIndex = 2,
        chapterCount = 10,
        pageIndex = 3,
        pageCount = 15,
        readProgress = "23.4%",
    )

    @Test
    fun `电量图形槽保留视觉类型与电量`() {
        val outer = ReaderTipSlotResolver.resolveSlot(ReadTipType.tipBattery, context)!!
        assertEquals("", outer.text)
        assertEquals(ReaderTipVisual.BATTERY_OUTER, outer.visual)
        assertEquals(85, outer.batteryPercent)

        val inside = ReaderTipSlotResolver.resolveSlot(ReadTipType.tipBatteryInside, context)!!
        assertEquals("", inside.text)
        assertEquals(ReaderTipVisual.BATTERY_INNER, inside.visual)

        val icon = ReaderTipSlotResolver.resolveSlot(ReadTipType.tipBatteryIcon, context)!!
        assertEquals("", icon.text)
        assertEquals(ReaderTipVisual.BATTERY_ICON, icon.visual)
    }

    @Test
    fun `时间加图形电量为时间文本加图形类型`() {
        val slot = ReaderTipSlotResolver.resolveSlot(ReadTipType.tipTimeBattery, context)!!
        assertEquals("10:05", slot.text)
        assertEquals(ReaderTipVisual.BATTERY_INNER, slot.visual)
        assertEquals(85, slot.batteryPercent)
    }

    @Test
    fun `箭头槽为章节标题文本加箭头类型`() {
        listOf(
            ReadTipType.tipChapterTitleArrow,
            ReadTipType.tipChapterTitleArrowClassic,
        ).forEach { type ->
            val slot = ReaderTipSlotResolver.resolveSlot(type, context)!!
            assertEquals("章节", slot.text)
            assertEquals(ReaderTipVisual.ARROW, slot.visual)
        }
    }

    @Test
    fun `文本型直通`() {
        fun text(type: Int) = ReaderTipSlotResolver.resolveSlot(type, context)!!.text
        assertEquals("10:05", text(ReadTipType.tipTime))
        assertEquals("章节", text(ReadTipType.tipChapterTitle))
        assertEquals("书名", text(ReadTipType.tipBookName))
        assertEquals("4/15  23.4%", text(ReadTipType.tipPageAndTotal))
        assertEquals("3/10", text(ReadTipType.tipTotalProgress1))
        // 电量百分比本就是文本型
        assertEquals("85%", text(ReadTipType.tipBatteryPercentage))
        assertEquals("10:05 85%", text(ReadTipType.tipTimeBatteryPercentage))
        assertEquals(
            ReaderTipVisual.TEXT,
            ReaderTipSlotResolver.resolveSlot(ReadTipType.tipBatteryPercentage, context)!!.visual,
        )
    }

    @Test
    fun `自定义模板解析`() {
        assertEquals(
            "书名 章节",
            ReaderTipSlotResolver.resolveSlot(
                ReadTipType.tipCustom,
                context,
                "{BookName} {ChapterTitle}",
            )!!.text,
        )
    }

    @Test
    fun `自定义模板里的图形占位符记为内嵌落点_只有图形的模板也绘制`() {
        val slot = ReaderTipSlotResolver.resolveSlot(
            ReadTipType.tipCustom,
            context,
            "{Time} {Battery}",
        )!!
        assertEquals("10:05 ", slot.text)
        assertEquals(
            listOf(io.legado.app.feature.reader.core.model.ReaderTipInlineGraphic(6, ReaderTipVisual.BATTERY_OUTER)),
            slot.inlineGraphics,
        )
        assertEquals(ReaderTipVisual.TEXT, slot.visual)
        assertEquals(85, slot.batteryPercent)

        val graphicOnly = ReaderTipSlotResolver.resolveSlot(ReadTipType.tipCustom, context, "{BatteryInside}")!!
        assertEquals("", graphicOnly.text)
        assertEquals(
            listOf(io.legado.app.feature.reader.core.model.ReaderTipInlineGraphic(0, ReaderTipVisual.BATTERY_INNER)),
            graphicOnly.inlineGraphics,
        )
    }

    @Test
    fun `tipNone 与空模板留空`() {
        assertNull(ReaderTipSlotResolver.resolveSlot(ReadTipType.tipNone, context))
        assertNull(ReaderTipSlotResolver.resolveSlot(ReadTipType.tipCustom, context, ""))
    }

    @Test
    fun `同型多槽只取首个`() {
        val slots = ReaderTipSlotResolver.resolveBand(
            context,
            listOf(
                ReadTipType.tipTime to "",
                ReadTipType.tipTime to "",     // 重复：留空
                ReadTipType.tipBookName to "",
            ),
        )
        assertEquals(listOf("10:05", null, "书名"), slots.map { it?.text })
    }

    @Test
    fun `同型不同模板不算重复`() {
        val slots = ReaderTipSlotResolver.resolveBand(
            context,
            listOf(
                ReadTipType.tipCustom to "{BookName}",
                ReadTipType.tipCustom to "{ChapterTitle}",
            ),
        )
        assertEquals(listOf("书名", "章节"), slots.map { it?.text })
    }

    @Test
    fun `重复配置的图形槽也只有首个绘制`() {
        val slots = ReaderTipSlotResolver.resolveBand(
            context,
            listOf(
                ReadTipType.tipBattery to "",
                ReadTipType.tipBattery to "",
                ReadTipType.tipTime to "",
            ),
        )
        assertEquals(ReaderTipVisual.BATTERY_OUTER, slots[0]?.visual)
        assertNull(slots[1])
        assertEquals("10:05", slots[2]?.text)
    }

    @Test
    fun `进度公式未到末页封顶 99_9`() {
        // 第 3/10 章、第 4/15 页：2/10 + 1/10*4/15 = 22.7%
        assertEquals("22.7%", ReaderTipSlotResolver.readProgress(2, 3, 15, 10))
        // 末章末页允许 100.0%
        assertEquals("100.0%", ReaderTipSlotResolver.readProgress(9, 14, 15, 10))
        // 非末页但舍入到 100.0% → 钳 99.9%（0.99 + 0.01×996/1000 = 99.996%）
        assertEquals("99.9%", ReaderTipSlotResolver.readProgress(99, 995, 1000, 100))
        // 章还没排出页且是首页 → 0.0%
        assertEquals("0.0%", ReaderTipSlotResolver.readProgress(0, 0, 0, 10))
        // 章还没排出页、非首页 → 按章计
        assertEquals("40.0%", ReaderTipSlotResolver.readProgress(3, 0, 0, 10))
    }
}
