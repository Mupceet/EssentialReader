package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderTipInlineGraphic
import io.legado.app.eink.contract.ReaderTipVisual
import io.legado.app.eink.feature.reader.ReaderTipAtom.Battery
import io.legado.app.eink.feature.reader.ReaderTipAtom.Text
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 内嵌图形电池的排版几何：原子拆分、宽度、省略。与宿主
 * `ReaderTipInlineLayoutTest` 同形用例（两端逐式镜像）；文字宽度用「每字
 * 10px」的假测量，图标 28px、「电量」样式另加 2px + 两位数字 20px、间隙 4px、
 * 省略号 10px，算式可直接手算。
 */
class ReaderTipInlineLayoutTest {

    private val measure: (String) -> Float = { it.length * 10f }
    private val icon = 28f
    private val outer = 28f + 2f + 20f
    private val gap = 4f
    private val ellipsis = 10f

    private val measureBattery: (ReaderTipVisual) -> Float = {
        if (it == ReaderTipVisual.BATTERY_OUTER) outer else icon
    }

    private fun width(atoms: List<ReaderTipAtom>) =
        ReaderTipInlineLayout.width(atoms, measure, measureBattery, gap)

    private fun ellipsize(atoms: List<ReaderTipAtom>, maxWidth: Float) =
        ReaderTipInlineLayout.ellipsize(atoms, measure, measureBattery, gap, ellipsis, maxWidth)

    @Test
    fun `按图形落点拆成原子_空文本片丢弃`() {
        assertEquals(emptyList<ReaderTipAtom>(), ReaderTipInlineLayout.atoms("", emptyList()))
        assertEquals(listOf(Text("ab")), ReaderTipInlineLayout.atoms("ab", emptyList()))
        // 12:05 [图标] 第2页 [内显] → 文本 / 图标 / 文本 / 内显（末尾空片丢弃）
        assertEquals(
            listOf(
                Text("12:05 "),
                Battery(ReaderTipVisual.BATTERY_ICON),
                Text("第2页 "),
                Battery(ReaderTipVisual.BATTERY_INNER),
            ),
            ReaderTipInlineLayout.atoms(
                "12:05 第2页 ",
                listOf(
                    ReaderTipInlineGraphic(6, ReaderTipVisual.BATTERY_ICON),
                    ReaderTipInlineGraphic(10, ReaderTipVisual.BATTERY_INNER),
                ),
            ),
        )
        // 同一落点多枚图形、首尾空片：都保留
        assertEquals(
            listOf(Battery(ReaderTipVisual.BATTERY_OUTER), Battery(ReaderTipVisual.BATTERY_ICON)),
            ReaderTipInlineLayout.atoms(
                "",
                listOf(
                    ReaderTipInlineGraphic(0, ReaderTipVisual.BATTERY_OUTER),
                    ReaderTipInlineGraphic(0, ReaderTipVisual.BATTERY_ICON),
                ),
            ),
        )
        // 越界 / 倒序的落点忽略
        assertEquals(
            listOf(Text("abc"), Battery(ReaderTipVisual.BATTERY_ICON)),
            ReaderTipInlineLayout.atoms(
                "abc",
                listOf(
                    ReaderTipInlineGraphic(9, ReaderTipVisual.BATTERY_ICON),
                    ReaderTipInlineGraphic(3, ReaderTipVisual.BATTERY_ICON),
                    ReaderTipInlineGraphic(1, ReaderTipVisual.BATTERY_ICON),
                ),
            ),
        )
    }

    @Test
    fun `宽度按样式_文本片加图形加相邻间隙`() {
        // "12:05 " 60 + 4 + 图标 28 + 4 + "第2页 " 40 + 4 + 内显 28
        val atoms = ReaderTipInlineLayout.atoms(
            "12:05 第2页 ",
            listOf(
                ReaderTipInlineGraphic(6, ReaderTipVisual.BATTERY_ICON),
                ReaderTipInlineGraphic(10, ReaderTipVisual.BATTERY_INNER),
            ),
        )
        assertEquals(168f, width(atoms), 0f)
        // 「电量」样式自带外侧数字：图标 28 + 间距 2 + 数字 20
        assertEquals(50f, width(listOf(Battery(ReaderTipVisual.BATTERY_OUTER))), 0f)
        assertEquals(28f, width(listOf(Battery(ReaderTipVisual.BATTERY_ICON))), 0f)
        assertEquals(0f, width(emptyList()), 0f)
    }

    @Test
    fun `装得下原样返回`() {
        val atoms = ReaderTipInlineLayout.atoms(
            "ab cd",
            listOf(ReaderTipInlineGraphic(2, ReaderTipVisual.BATTERY_ICON)),
        )
        // "ab" 20 | 28 | " cd" 30
        assertEquals(atoms, ellipsize(atoms, 86f))
        assertEquals(atoms, ellipsize(atoms, 1_000f))
    }

    @Test
    fun `装不下时丢尾部原子并补省略号`() {
        val atoms = ReaderTipInlineLayout.atoms(
            "ab cd",
            listOf(ReaderTipInlineGraphic(2, ReaderTipVisual.BATTERY_ICON)),
        )
        // 放得下 文本 + 图标（52），放不下 +4+30（86）：保留到图标，补省略号
        assertEquals(
            listOf(Text("ab"), Battery(ReaderTipVisual.BATTERY_ICON), Text("…")),
            ellipsize(atoms, 70f),
        )
        // 连图标都放不下（20 + 4 + 28 + 10 = 62 > 60）：截到首片文本
        assertEquals(listOf(Text("ab"), Text("…")), ellipsize(atoms, 60f))
    }

    @Test
    fun `被截处的文本片按字符截断`() {
        val atoms = ReaderTipInlineLayout.atoms(
            "abcdef",
            listOf(ReaderTipInlineGraphic(0, ReaderTipVisual.BATTERY_ICON)),
        )
        // 28 | "abcdef" 60：28 + 4 + 30 + 10 = 72 ≤ 73，再多一个字 82 > 73：文本片截到 3 字
        assertEquals(
            listOf(Battery(ReaderTipVisual.BATTERY_ICON), Text("abc"), Text("…")),
            ellipsize(atoms, 73f),
        )
        // 文本片一个字都放不下：只留图标 + 省略号
        assertEquals(
            listOf(Battery(ReaderTipVisual.BATTERY_ICON), Text("…")),
            ellipsize(atoms, 50f),
        )
    }

    @Test
    fun `连省略号都放不下返回空`() {
        val atoms = ReaderTipInlineLayout.atoms(
            "abcdef",
            listOf(ReaderTipInlineGraphic(0, ReaderTipVisual.BATTERY_ICON)),
        )
        assertEquals(emptyList<ReaderTipAtom>(), ellipsize(atoms, 9f))
        // 省略号放得下但没有任何原子能留：同样为空（对照纯文本槽位不单画省略号）
        assertEquals(
            emptyList<ReaderTipAtom>(),
            ellipsize(listOf(Battery(ReaderTipVisual.BATTERY_ICON)), 12f),
        )
        assertEquals(emptyList<ReaderTipAtom>(), ellipsize(atoms, 0f))
    }
}
