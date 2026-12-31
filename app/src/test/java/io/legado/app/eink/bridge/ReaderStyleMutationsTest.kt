package io.legado.app.eink.bridge

import io.legado.app.domain.gateway.ReadStyleBooleanKey
import io.legado.app.domain.gateway.ReadStyleIntKey
import io.legado.app.domain.gateway.ReadStyleMutation
import io.legado.app.domain.gateway.ReadStyleStringKey
import io.legado.app.eink.contract.ReaderFontSelection as FontSel
import io.legado.app.eink.contract.ReaderTextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderStyleMutationsTest {

    private fun ints(mutations: List<ReadStyleMutation>) =
        mutations.filterIsInstance<ReadStyleMutation.IntValue>()

    private fun strings(mutations: List<ReadStyleMutation>) =
        mutations.filterIsInstance<ReadStyleMutation.StringValue>()

    private fun booleans(mutations: List<ReadStyleMutation>) =
        mutations.filterIsInstance<ReadStyleMutation.BooleanValue>()

    @Test
    fun `扩展字段全null时只写17个基础键且不写TitleSize`() {
        val mutations = buildStyleMutations(ReaderTextStyle())
        assertEquals(17, mutations.size)
        assertTrue(strings(mutations).none { it.key == ReadStyleStringKey.TitleFont })
        assertTrue(ints(mutations).none { it.key == ReadStyleIntKey.TitleSize })
        assertTrue(ints(mutations).none { it.key == ReadStyleIntKey.TextBold })
        assertTrue(booleans(mutations).none { it.key == ReadStyleBooleanKey.TitleSizeRelative })
    }

    @Test
    fun `titleSize设置后写TitleSize不再钉平`() {
        val mutations = buildStyleMutations(ReaderTextStyle(textSize = 24, titleSize = 30))
        assertEquals(24, ints(mutations).first { it.key == ReadStyleIntKey.TextSize }.value)
        assertEquals(30, ints(mutations).first { it.key == ReadStyleIntKey.TitleSize }.value)
    }

    @Test
    fun `标题字号写回时固定为绝对模式`() {
        val mutations = buildStyleMutations(ReaderTextStyle(textSize = 24, titleSize = 30))
        val titleSizeRelative = booleans(mutations).single {
            it.key == ReadStyleBooleanKey.TitleSizeRelative
        }
        assertFalse(titleSizeRelative.value)
    }

    @Test
    fun `正文选文件字体时跟随正文的标题与页眉写空串`() {
        // 0.8.7：跟随 = 空串（宿主语义「空 = 回落正文字体」，引擎动态解析）；
        // 不再复制正文当前路径——否则正文换字体后跟随者不再跟随
        val mutations = buildStyleMutations(
            ReaderTextStyle(
                bodyFont = FontSel.File("/fonts/x.ttf"),
                titleFont = FontSel.FollowBody,
                headerFont = FontSel.FollowBody,
                footerFont = FontSel.FollowBody,
            ),
        )
        assertEquals("/fonts/x.ttf", strings(mutations).first { it.key == ReadStyleStringKey.TextFont }.value)
        assertEquals("", strings(mutations).first { it.key == ReadStyleStringKey.TitleFont }.value)
        assertEquals("", strings(mutations).first { it.key == ReadStyleStringKey.HeaderFont }.value)
        assertEquals("", strings(mutations).first { it.key == ReadStyleStringKey.FooterFont }.value)
    }

    @Test
    fun `正文为系统预设时跟随者写空串`() {
        val mutations = buildStyleMutations(
            ReaderTextStyle(
                bodyFont = FontSel.Serif,
                titleFont = FontSel.FollowBody,
                headerFont = FontSel.FollowBody,
            ),
        )
        assertEquals("", strings(mutations).first { it.key == ReadStyleStringKey.TextFont }.value)
        assertEquals("", strings(mutations).first { it.key == ReadStyleStringKey.TitleFont }.value)
        assertEquals("", strings(mutations).first { it.key == ReadStyleStringKey.HeaderFont }.value)
    }

    @Test
    fun `正文字体不管理时跟随仍写空串`() {
        val mutations = buildStyleMutations(ReaderTextStyle(titleFont = FontSel.FollowBody))
        assertEquals("", strings(mutations).first { it.key == ReadStyleStringKey.TitleFont }.value)
        // 正文字体不在快照里 → 不触碰正文键
        assertTrue(strings(mutations).none { it.key == ReadStyleStringKey.TextFont })
    }

    @Test
    fun `自定义的标题页眉页脚字体各写自己的路径`() {
        val mutations = buildStyleMutations(
            ReaderTextStyle(
                titleFont = FontSel.File("/fonts/title.ttf"),
                headerFont = FontSel.File("/fonts/header.ttf"),
                footerFont = FontSel.File("/fonts/footer.ttf"),
            ),
        )
        assertEquals("/fonts/title.ttf", strings(mutations).first { it.key == ReadStyleStringKey.TitleFont }.value)
        assertEquals("/fonts/header.ttf", strings(mutations).first { it.key == ReadStyleStringKey.HeaderFont }.value)
        assertEquals("/fonts/footer.ttf", strings(mutations).first { it.key == ReadStyleStringKey.FooterFont }.value)
    }

    @Test
    fun `页脚跟随开关与六个槽位内容类型映射宿主键`() {
        val mutations = buildStyleMutations(
            ReaderTextStyle(
                footerFollowHeader = false,
                headerLeftContent = 7,
                headerMiddleContent = 0,
                headerRightContent = 10,
                footerLeftContent = 1,
                footerMiddleContent = 0,
                footerRightContent = 6,
            ),
        )
        assertFalse(booleans(mutations).first { it.key == ReadStyleBooleanKey.ApplyHeaderStyle }.value)
        assertEquals(7, ints(mutations).first { it.key == ReadStyleIntKey.TipHeaderLeft }.value)
        assertEquals(0, ints(mutations).first { it.key == ReadStyleIntKey.TipHeaderMiddle }.value)
        assertEquals(10, ints(mutations).first { it.key == ReadStyleIntKey.TipHeaderRight }.value)
        assertEquals(1, ints(mutations).first { it.key == ReadStyleIntKey.TipFooterLeft }.value)
        assertEquals(0, ints(mutations).first { it.key == ReadStyleIntKey.TipFooterMiddle }.value)
        assertEquals(6, ints(mutations).first { it.key == ReadStyleIntKey.TipFooterRight }.value)
    }

    @Test
    fun `槽位自定义模板映射宿主键`() {
        val mutations = buildStyleMutations(
            ReaderTextStyle(
                headerLeftTemplate = "{BookName}",
                headerRightTemplate = "{Time}",
                footerRightTemplate = "{BookName} {ReadProgress}",
            ),
        )
        assertEquals("{BookName}", strings(mutations).first { it.key == ReadStyleStringKey.CustomTipHeaderLeft }.value)
        assertEquals("{Time}", strings(mutations).first { it.key == ReadStyleStringKey.CustomTipHeaderRight }.value)
        assertEquals(
            "{BookName} {ReadProgress}",
            strings(mutations).first { it.key == ReadStyleStringKey.CustomTipFooterRight }.value,
        )
        // 未给出的模板不跨桥写
        assertTrue(strings(mutations).none { it.key == ReadStyleStringKey.CustomTipHeaderMiddle })
        assertTrue(strings(mutations).none { it.key == ReadStyleStringKey.CustomTipFooterLeft })
    }

    @Test
    fun `跟随开关与槽位内容为null时不跨桥写`() {
        // 两端对齐、底部对齐同样不产生样式键（宿主在 applyStyle 里写全局设置）
        val mutations = buildStyleMutations(
            ReaderTextStyle(bodyFullJustify = false, bodyBottomJustify = false),
        )
        assertTrue(booleans(mutations).none { it.key == ReadStyleBooleanKey.ApplyHeaderStyle })
        assertTrue(ints(mutations).none { it.key in tipSlotKeys })
        assertTrue(strings(mutations).none { it.key in tipTemplateKeys })
        assertEquals(17, mutations.size)
    }

    @Test
    fun `页眉模式三态与页脚开关映射宿主模式值`() {
        val mutations = buildStyleMutations(
            ReaderTextStyle(headerMode = 2, footerVisible = false),
        )
        assertEquals(2, ints(mutations).first { it.key == ReadStyleIntKey.HeaderMode }.value)
        assertEquals(1, ints(mutations).first { it.key == ReadStyleIntKey.FooterMode }.value)

        val show = buildStyleMutations(
            ReaderTextStyle(headerMode = 1, footerVisible = true),
        )
        assertEquals(1, ints(show).first { it.key == ReadStyleIntKey.HeaderMode }.value)
        assertEquals(0, ints(show).first { it.key == ReadStyleIntKey.FooterMode }.value)

        val follow = buildStyleMutations(
            ReaderTextStyle(headerMode = 0),
        )
        assertEquals(0, ints(follow).first { it.key == ReadStyleIntKey.HeaderMode }.value)
    }

    @Test
    fun `页脚字号独立写入`() {
        val mutations = buildStyleMutations(ReaderTextStyle(footerSize = 14))
        assertEquals(14, ints(mutations).first { it.key == ReadStyleIntKey.FooterFontSize }.value)
    }

    @Test
    fun `页眉模式null时不跨桥写HeaderMode`() {
        val mutations = buildStyleMutations(ReaderTextStyle(footerVisible = true))
        assertTrue(ints(mutations).none { it.key == ReadStyleIntKey.HeaderMode })
        assertEquals(0, ints(mutations).first { it.key == ReadStyleIntKey.FooterMode }.value)
    }

    @Test
    fun `titleMode越界钳制到0到2`() {
        val mutations = buildStyleMutations(ReaderTextStyle(titleMode = 5))
        assertEquals(2, ints(mutations).first { it.key == ReadStyleIntKey.TitleMode }.value)
    }

    @Test
    fun `字重预设档直传其余钳到自定义区间`() {
        val mutations = buildStyleMutations(ReaderTextStyle(bodyWeight = 0, titleWeight = 2))
        assertEquals(0, ints(mutations).first { it.key == ReadStyleIntKey.TextBold }.value)
        assertEquals(2, ints(mutations).first { it.key == ReadStyleIntKey.TitleBold }.value)

        val clamped = buildStyleMutations(ReaderTextStyle(bodyWeight = 50, titleWeight = 950))
        assertEquals(100, ints(clamped).first { it.key == ReadStyleIntKey.TextBold }.value)
        assertEquals(900, ints(clamped).first { it.key == ReadStyleIntKey.TitleBold }.value)
    }

    @Test
    fun `缩进展开为全角空格`() {
        val mutations = buildStyleMutations(ReaderTextStyle(indentChars = 3))
        assertEquals("　　　", strings(mutations).first { it.key == ReadStyleStringKey.ParagraphIndent }.value)
    }

    private val tipSlotKeys = setOf(
        ReadStyleIntKey.TipHeaderLeft,
        ReadStyleIntKey.TipHeaderMiddle,
        ReadStyleIntKey.TipHeaderRight,
        ReadStyleIntKey.TipFooterLeft,
        ReadStyleIntKey.TipFooterMiddle,
        ReadStyleIntKey.TipFooterRight,
    )

    private val tipTemplateKeys = setOf(
        ReadStyleStringKey.CustomTipHeaderLeft,
        ReadStyleStringKey.CustomTipHeaderMiddle,
        ReadStyleStringKey.CustomTipHeaderRight,
        ReadStyleStringKey.CustomTipFooterLeft,
        ReadStyleStringKey.CustomTipFooterMiddle,
        ReadStyleStringKey.CustomTipFooterRight,
    )
}
