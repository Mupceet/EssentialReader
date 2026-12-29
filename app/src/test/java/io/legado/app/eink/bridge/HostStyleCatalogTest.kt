package io.legado.app.eink.bridge

import io.legado.app.constant.ReadTipType
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostStyleCatalogTest {

    private val catalog = HostStyleCatalog.create()

    /** 槽位内容类型的宿主键，六个。 */
    private val tipContentIds = listOf(
        Ids.HEADER_LEFT_CONTENT, Ids.HEADER_MIDDLE_CONTENT, Ids.HEADER_RIGHT_CONTENT,
        Ids.FOOTER_LEFT_CONTENT, Ids.FOOTER_MIDDLE_CONTENT, Ids.FOOTER_RIGHT_CONTENT,
    )

    @Test
    fun `完整目录覆盖全部56个参数且全部可用`() {
        assertEquals(56, catalog.params.size)
        assertEquals(56, catalog.params.map { it.id }.toSet().size)
        assertTrue(catalog.params.all { it.available })
    }

    @Test
    fun `分隔线已声明_0_8_2起恢复绘制`() {
        // 2026-11-02 停绘决策撤销：目录重新声明，snapshotStyle 读宿主真值，
        // 模块两渲染面（tip 行/屏保）按快照样式画线
        listOf(Ids.HEADER_DIVIDER, Ids.FOOTER_DIVIDER).forEach { id ->
            assertTrue("$id 应进目录（恢复绘制）", catalog.find(id) != null)
        }
        assertEquals(false, (catalog.find(Ids.HEADER_DIVIDER) as ReaderStyleParam.Toggle).default)
        assertEquals(true, (catalog.find(Ids.FOOTER_DIVIDER) as ReaderStyleParam.Toggle).default)
    }

    @Test
    fun `0_8_5入账_两端对齐底部对齐与页脚跟随默认开且影响分页`() {
        listOf(Ids.BODY_FULL_JUSTIFY, Ids.BODY_BOTTOM_JUSTIFY, Ids.FOOTER_FOLLOW_HEADER).forEach { id ->
            val toggle = catalog.find(id) as? ReaderStyleParam.Toggle
            assertTrue("$id 应为开关参数", toggle != null)
            assertTrue("$id 默认开", toggle!!.default)
            assertTrue("$id 影响分页", toggle.affectsLayout)
        }
    }

    @Test
    fun `0_8_5入账_分段判断符为文本参数_页脚字体为字体参数`() {
        val delimiter = catalog.find(Ids.TITLE_SEGMENT_DELIMITER) as? ReaderStyleParam.Text
        assertTrue(delimiter != null)
        assertEquals("", delimiter!!.default)
        assertTrue(catalog.find(Ids.FOOTER_FONT) is ReaderStyleParam.Font)
    }

    @Test
    fun `槽位内容选项为可文本化子集_默认值取宿主出厂值`() {
        val labels = mapOf(ReadTipType.tipTime to "时间", ReadTipType.tipCustom to "自定义")
        val withLabels = HostStyleCatalog.create(tipContentLabels = labels)

        fun optionsOf(id: String) = (withLabels.find(id) as ReaderStyleParam.Choice).options.map { it.value }

        // 六个槽位同一份选项：无 + 11 种可文本化类型，不含「自定义模板」（未配置模板）
        val expected = EINK_TIP_CONTENT_TYPES
        assertEquals(12, expected.size)
        assertEquals(expected.toSet().size, expected.size)
        assertFalse(ReadTipType.tipCustom in expected)
        tipContentIds.forEach { id ->
            assertEquals("$id 选项", expected, optionsOf(id))
            // 只换槽位文本，不改占位高度
            assertFalse(catalog.find(id)!!.affectsLayout)
        }

        // 文案按类型配给；未提供的类型退化为空串
        val headerLeft = withLabels.find(Ids.HEADER_LEFT_CONTENT) as ReaderStyleParam.Choice
        assertEquals("时间", headerLeft.options.first { it.value == ReadTipType.tipTime }.label)
        assertEquals("", headerLeft.options.first { it.value == ReadTipType.tipBookName }.label)

        // 默认值与宿主 ReadBookConfig.Config 出厂值同源
        assertEquals(ReadTipType.tipTime, (catalog.find(Ids.HEADER_LEFT_CONTENT) as ReaderStyleParam.Choice).default)
        assertEquals(ReadTipType.tipNone, (catalog.find(Ids.HEADER_MIDDLE_CONTENT) as ReaderStyleParam.Choice).default)
        assertEquals(ReadTipType.tipBattery, (catalog.find(Ids.HEADER_RIGHT_CONTENT) as ReaderStyleParam.Choice).default)
        assertEquals(ReadTipType.tipChapterTitle, (catalog.find(Ids.FOOTER_LEFT_CONTENT) as ReaderStyleParam.Choice).default)
        assertEquals(ReadTipType.tipNone, (catalog.find(Ids.FOOTER_MIDDLE_CONTENT) as ReaderStyleParam.Choice).default)
        assertEquals(ReadTipType.tipPageAndTotal, (catalog.find(Ids.FOOTER_RIGHT_CONTENT) as ReaderStyleParam.Choice).default)
    }

    @Test
    fun `自定义模板选项只出现在已配置模板的槽位`() {
        val withCustom = HostStyleCatalog.create(
            tipContentLabels = mapOf(ReadTipType.tipCustom to "自定义"),
            slotsWithCustomTemplate = setOf(Ids.HEADER_LEFT_CONTENT),
        )
        fun hasCustom(id: String) =
            (withCustom.find(id) as ReaderStyleParam.Choice).options.any { it.value == ReadTipType.tipCustom }

        assertTrue(hasCustom(Ids.HEADER_LEFT_CONTENT))
        val leftOptions = (withCustom.find(Ids.HEADER_LEFT_CONTENT) as ReaderStyleParam.Choice).options
        // 「自定义模板」的文案同样取自 read_tip 数组
        assertEquals("自定义", leftOptions.first { it.value == ReadTipType.tipCustom }.label)
        // 其余槽位与「无」都不受影响
        tipContentIds.drop(1).forEach { id -> assertFalse("$id", hasCustom(id)) }
        assertEquals(13, (withCustom.find(Ids.HEADER_LEFT_CONTENT) as ReaderStyleParam.Choice).options.size)
    }

    @Test
    fun `已配置模板的槽位只收非空模板`() {
        val slots = slotsWithCustomTemplate(
            mapOf(
                Ids.HEADER_LEFT_CONTENT to "{BookName}",
                Ids.HEADER_RIGHT_CONTENT to "   ",
                Ids.FOOTER_LEFT_CONTENT to "",
            ),
        )
        assertEquals(setOf(Ids.HEADER_LEFT_CONTENT), slots)
    }

    @Test
    fun `值域与默认值与宿主排版设置同源`() {
        fun stepped(id: String) = catalog.find(id) as ReaderStyleParam.Stepped
        assertEquals(5f..50f, stepped(Ids.BODY_SIZE).let { it.min..it.max })
        assertEquals(-0.5f..0.5f, stepped(Ids.BODY_LETTER_SPACING).let { it.min..it.max })
        assertEquals(0f..20f, stepped(Ids.BODY_LINE_SPACING).let { it.min..it.max })
        assertEquals(8f..60f, stepped(Ids.TITLE_SIZE).let { it.min..it.max })
        assertEquals(20f, stepped(Ids.TITLE_SIZE).default)
        assertEquals(100f..900f, stepped(Ids.BODY_WEIGHT).let { it.min..it.max })
        assertEquals(500f, stepped(Ids.BODY_WEIGHT).default)
        assertEquals(0f..200f, stepped(Ids.TITLE_TOP_SPACING).let { it.min..it.max })
        assertEquals(12f, stepped(Ids.HEADER_SIZE).default)
        // 标题分段族：位置 min=1 与宿主 UI 同源（0 走引擎不分割分支，不提供）；
        // 副标题间距与宿主「副标题间距」滑条同源（-30..30，默认 0）
        assertEquals(1f..20f, stepped(Ids.TITLE_SEGMENT_DISTANCE).let { it.min..it.max })
        assertEquals(-30f..30f, stepped(Ids.TITLE_SEGMENT_SPACING).let { it.min..it.max })
        assertEquals(0f, stepped(Ids.TITLE_SEGMENT_SPACING).default)
    }

    @Test
    fun `仅页眉页脚左右边距与槽位内容不影响分页`() {
        val paintOnly = setOf(
            Ids.HEADER_PADDING_LEFT, Ids.HEADER_PADDING_RIGHT,
            Ids.FOOTER_PADDING_LEFT, Ids.FOOTER_PADDING_RIGHT,
        ) + tipContentIds
        assertFalse(paintOnly.map { catalog.find(it)!!.affectsLayout }.any { it })
        assertTrue(
            catalog.params.filter { it.id !in paintOnly }.all { it.affectsLayout }
        )
    }

    @Test
    fun `标题位置选项与宿主语义同构`() {
        val choice = catalog.find(Ids.TITLE_MODE) as ReaderStyleParam.Choice
        assertEquals(listOf(0, 1, 2), choice.options.map { it.value })
        assertEquals(0, choice.default)

        val headerMode = catalog.find(Ids.HEADER_MODE) as ReaderStyleParam.Choice
        assertEquals(listOf(0, 1, 2), headerMode.options.map { it.value })
        assertEquals(0, headerMode.default)
    }

    @Test
    fun `目录id成员恰为ReaderStyleParamIds全部常量`() {
        val declaredIds = Ids::class.java.fields
            .filter { it.type == String::class.java } // 排除 object 的 INSTANCE 字段
            .map { it.get(null) as String }
        // 0.8.7 起无「仅快照通道」参数：分段判断符（Text）与页脚字体（Font）均已入目录
        assertEquals(56, declaredIds.size)
        assertEquals(declaredIds.toSet(), catalog.params.map { it.id }.toSet())
    }

    @Test
    fun `全部Stepped参数默认值落在值域内`() {
        catalog.params.filterIsInstance<ReaderStyleParam.Stepped>().forEach { param ->
            assertTrue(
                "${param.id} default=${param.default} 不在 ${param.min}..${param.max} 内",
                param.default >= param.min && param.default <= param.max,
            )
        }
    }
}
