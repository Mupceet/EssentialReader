package io.legado.app.eink.bridge

import io.legado.app.constant.ReadTipType
import io.legado.app.constant.TIP_TYPE_PICKER_VALUES
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import io.legado.app.help.config.CustomTipPlaceholder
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

    /** 槽位自定义模板的宿主键，六个（与 [tipContentIds] 同序）。 */
    private val tipTemplateIds = listOf(
        Ids.HEADER_LEFT_TEMPLATE, Ids.HEADER_MIDDLE_TEMPLATE, Ids.HEADER_RIGHT_TEMPLATE,
        Ids.FOOTER_LEFT_TEMPLATE, Ids.FOOTER_MIDDLE_TEMPLATE, Ids.FOOTER_RIGHT_TEMPLATE,
    )

    @Test
    fun `完整目录覆盖全部62个参数且全部可用`() {
        assertEquals(62, catalog.params.size)
        assertEquals(62, catalog.params.map { it.id }.toSet().size)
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
    fun `槽位内容选项与完整模式同序且含自定义_默认值取宿主出厂值`() {
        val labels = mapOf(ReadTipType.tipTime to "时间", ReadTipType.tipCustom to "自定义")
        val withLabels = HostStyleCatalog.create(tipContentLabels = labels)

        fun optionsOf(id: String) = (withLabels.find(id) as ReaderStyleParam.Choice).options.map { it.value }

        // 六个槽位同一份选项：与完整模式槽位下拉同一份顺序契约，含图形型变体与「自定义」
        // （经典电量两种已移除）
        val expected = TIP_TYPE_PICKER_VALUES.toList()
        assertEquals(19, expected.size)
        assertEquals(expected.toSet().size, expected.size)
        assertTrue(ReadTipType.tipCustom in expected)
        assertTrue(expected.none { it == 15 || it == 16 })
        tipContentIds.forEach { id ->
            assertEquals("$id 选项", expected, optionsOf(id))
            // 只换槽位文本，不改占位高度
            assertFalse(catalog.find(id)!!.affectsLayout)
        }

        // 文案按类型配给；未提供的类型退化为空串
        val headerLeft = withLabels.find(Ids.HEADER_LEFT_CONTENT) as ReaderStyleParam.Choice
        assertEquals("时间", headerLeft.options.first { it.value == ReadTipType.tipTime }.label)
        assertEquals("自定义", headerLeft.options.first { it.value == ReadTipType.tipCustom }.label)
        assertEquals("", headerLeft.options.first { it.value == ReadTipType.tipBookName }.label)

        // 默认值与宿主 ReadBookConfig.Config 出厂值同源，且都在选项里（反显不落「未设置」）
        val defaults = mapOf(
            Ids.HEADER_LEFT_CONTENT to ReadTipType.tipTime,
            Ids.HEADER_MIDDLE_CONTENT to ReadTipType.tipNone,
            Ids.HEADER_RIGHT_CONTENT to ReadTipType.tipBattery,
            Ids.FOOTER_LEFT_CONTENT to ReadTipType.tipChapterTitle,
            Ids.FOOTER_MIDDLE_CONTENT to ReadTipType.tipNone,
            Ids.FOOTER_RIGHT_CONTENT to ReadTipType.tipPageAndTotal,
        )
        defaults.forEach { (id, value) ->
            val choice = catalog.find(id) as ReaderStyleParam.Choice
            assertEquals(value, choice.default)
            assertTrue("$id 默认值 $value 应在选项里", value in choice.options.map { it.value })
        }
    }

    @Test
    fun `槽位自定义模板为文本参数_声明全部占位符且不影响分页`() {
        // 缺省占位符表：与完整模式录入弹窗同一份枚举，记号当短名（含图形占位符）
        val expected = CustomTipPlaceholder.values().map {
            ReaderStyleParam.Text.Placeholder(it.token, it.key)
        }
        assertEquals(15, expected.size)
        assertTrue(expected.any { it.token == "{Battery}" })
        assertTrue(expected.any { it.token == "{BatteryInside}" })
        assertTrue(expected.any { it.token == "{BatteryIcon}" })
        tipTemplateIds.forEach { id ->
            val template = catalog.find(id) as? ReaderStyleParam.Text
            assertTrue("$id 应为文本参数", template != null)
            assertTrue("$id 可用", template!!.available)
            assertFalse("$id 只换槽位文本，不影响分页", template.affectsLayout)
            assertEquals(expected, template.placeholders)
            assertEquals("", template.default)
        }

        // 传入本地化短名：原样进目录
        val labeled = HostStyleCatalog.create(
            tipPlaceholders = listOf(ReaderStyleParam.Text.Placeholder("{BookName}", "书名")),
        )
        assertEquals(
            listOf(ReaderStyleParam.Text.Placeholder("{BookName}", "书名")),
            (labeled.find(Ids.FOOTER_RIGHT_TEMPLATE) as ReaderStyleParam.Text).placeholders,
        )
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
    fun `仅页眉页脚左右边距与槽位内容模板不影响分页`() {
        val paintOnly = setOf(
            Ids.HEADER_PADDING_LEFT, Ids.HEADER_PADDING_RIGHT,
            Ids.FOOTER_PADDING_LEFT, Ids.FOOTER_PADDING_RIGHT,
        ) + tipContentIds + tipTemplateIds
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
        // 0.8.7 起无「仅快照通道」参数：分段判断符（Text）与页脚字体（Font）均已入目录；
        // 其后槽位自定义模板六个文本参数同样入目录
        assertEquals(62, declaredIds.size)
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
