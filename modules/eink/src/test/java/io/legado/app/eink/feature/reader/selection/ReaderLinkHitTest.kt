package io.legado.app.eink.feature.reader.selection

import io.legado.app.eink.contract.ReaderImageSlot
import io.legado.app.eink.contract.ReaderLinkRun
import io.legado.app.eink.contract.ReaderPageLine
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPaintSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 书内链接点按命中（图片槽位 / 行内 run）——0.8.5 页内注释的命中判定锚定。 */
class ReaderLinkHitTest {

    private val contentSpec = ReaderPaintSpec(
        textSizePx = 40f, letterSpacing = 0f, typeface = null, fontVariationSettings = null,
    )

    private fun slot(
        x0: Float,
        x1: Float,
        lineTop: Float = 30f,
        lineBottom: Float = 70f,
        link: String? = null,
    ) = ReaderImageSlot(
        x0 = x0, x1 = x1, lineTop = lineTop, lineBottom = lineBottom,
        lineHeight = lineBottom - lineTop, fullLine = true,
        loader = { _, _ -> null }, link = link,
    )

    private fun line(vararg links: ReaderLinkRun) = ReaderPageLine(
        baseY = 50f, isTitle = false, chunks = listOf("甲注释乙"),
        x = floatArrayOf(0f), chapterPositions = intArrayOf(0), top = 30f, bottom = 70f,
        links = links.toList(),
    )

    private fun page(images: List<ReaderImageSlot>, lines: List<ReaderPageLine>) = ReaderPageSnapshot(
        title = "章", readProgress = "1.0%", titleSpec = contentSpec, contentSpec = contentSpec,
        lines = lines, images = images,
    )

    @Test
    fun `带链接的图片槽位按矩形命中`() {
        val p = page(listOf(slot(100f, 140f, link = "#fn1")), emptyList())
        assertEquals("#fn1", imageLinkSlotAt(p, 120f, 50f)?.link)
    }

    @Test
    fun `无链接的图片槽位不参与命中`() {
        val p = page(listOf(slot(100f, 140f)), emptyList())
        assertNull(imageLinkSlotAt(p, 120f, 50f))
    }

    @Test
    fun `行内链接按字符区间命中右端开`() {
        val l = line(ReaderLinkRun(1, 3, "#fn1"))
        assertEquals("#fn1", findLinkAt(l, 1)?.link)
        assertEquals("#fn1", findLinkAt(l, 2)?.link)
        assertNull(findLinkAt(l, 3))
        assertNull(findLinkAt(l, 0))
    }

    @Test
    fun `槽位矩形四边端点均命中`() {
        val p = page(listOf(slot(100f, 140f, link = "#fn1")), emptyList())
        // 行盒矩形 x/y 双端含端点：左缘、右缘、上缘、下缘上的点按都算命中
        assertEquals("#fn1", imageLinkSlotAt(p, 100f, 50f)?.link)
        assertEquals("#fn1", imageLinkSlotAt(p, 140f, 50f)?.link)
        assertEquals("#fn1", imageLinkSlotAt(p, 120f, 30f)?.link)
        assertEquals("#fn1", imageLinkSlotAt(p, 120f, 70f)?.link)
    }

    @Test
    fun `空白链接的图片槽位不参与命中`() {
        val p = page(listOf(slot(100f, 140f, link = "  ")), emptyList())
        assertNull(imageLinkSlotAt(p, 120f, 50f))
    }

    @Test
    fun `多槽位首个含点的胜出——点在下槽则返回后槽`() {
        // 上下相邻槽位共享 y=70 边缘：该边缘上的点按两槽都含，按列表序首个胜出；
        // 点落在首槽下方时首槽不含，返回后面的槽位
        val p = page(
            listOf(
                slot(100f, 140f, lineTop = 30f, lineBottom = 70f, link = "#a"),
                slot(100f, 140f, lineTop = 70f, lineBottom = 110f, link = "#b"),
            ),
            emptyList(),
        )
        assertEquals("#a", imageLinkSlotAt(p, 120f, 50f)?.link)
        assertEquals("#a", imageLinkSlotAt(p, 120f, 70f)?.link)
        assertEquals("#b", imageLinkSlotAt(p, 120f, 90f)?.link)
    }

    @Test
    fun `无链接行任意字符下标均不命中`() {
        val l = line()
        assertNull(findLinkAt(l, -1))
        assertNull(findLinkAt(l, 0))
        assertNull(findLinkAt(l, 2))
        assertNull(findLinkAt(l, 100))
    }
}
