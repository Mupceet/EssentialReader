package io.legado.app.eink.bridge

import io.legado.app.data.entities.HighlightRule
import io.legado.app.data.repository.configNames
import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.EXISTING
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.NEW
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.UPDATE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HighlightRuleProjectionTest {

    private val entity = HighlightRule(
        id = "r1",
        name = "对话",
        pattern = "“[^”]{1,9}”",
        sampleText = "她说：“好”。",
        position = 3,
        textColor = 0xFF111111.toInt(),
        textColorNight = 0xFF222222.toInt(),
        bgColor = 0x20FFEB3B,
        bgColorNight = 0x30FFEB3B,
        underlineMode = 5,
        underlineSvgPath = "M0,0 L1,1",
        underlineColor = 0xFF333333.toInt(),
        underlineColorNight = 0xFF444444.toInt(),
        bgImage = "/x/bg.png",
        npLeft = 0.2f,
        bgLengthOffsetLeft = 3f,
        manualNineSlice = false,
        borderColor = 0xFF555555.toInt(),
        configName = """["日间","夜间"]""",
    )

    @Test
    fun `保存只写投影字段 实体其余字段原样保留`() {
        assertEquals(entity.sampleText, entity.toRuleProjection().sampleText)
        val saved = entity.withProjection(
            entity.toRuleProjection().copy(name = "对话高亮", enabled = false, sampleText = "新的示例句"),
        )

        assertEquals("对话高亮", saved.name)
        assertEquals(false, saved.enabled)
        assertEquals("新的示例句", saved.sampleText)
        // 投影之外的字段一个都不动
        assertEquals(entity.position, saved.position)
        assertEquals(entity.underlineSvgPath, saved.underlineSvgPath)
        assertEquals(entity.bgImage, saved.bgImage)
        assertEquals(entity.npLeft, saved.npLeft)
        assertEquals(entity.bgLengthOffsetLeft, saved.bgLengthOffsetLeft)
        assertEquals(entity.manualNineSlice, saved.manualNineSlice)
        assertEquals(entity.borderColor, saved.borderColor)
        // 绑定的排版名经 GSON 重写（与完整模式保存同形），按解析结果比对
        assertEquals(entity.configName.orEmpty().configNames(), saved.configName.orEmpty().configNames())
        // 白天色没动，夜间色照旧
        assertEquals(entity.textColorNight, saved.textColorNight)
        assertEquals(entity.bgColorNight, saved.bgColorNight)
        assertEquals(entity.underlineColorNight, saved.underlineColorNight)
        assertEquals(entity.underlineColor, saved.underlineColor)
    }

    @Test
    fun `白天色取消时夜间色一并取消 没关则保留`() {
        val off = entity.withProjection(entity.toRuleProjection().copy(textColor = null, bgColor = null))
        assertNull(off.textColor)
        assertNull(off.textColorNight)
        assertNull(off.bgColor)
        assertNull(off.bgColorNight)

        val kept = entity.withProjection(entity.toRuleProjection().copy(textColor = 0xFF999999.toInt()))
        assertEquals(0xFF999999.toInt(), kept.textColor)
        assertEquals(entity.textColorNight, kept.textColorNight)
    }

    @Test
    fun `没有下划线时下划线色不保留 换样式时白天与夜间线色都在`() {
        val none = entity.withProjection(entity.toRuleProjection().copy(underlineMode = ReaderHighlightRule.UNDERLINE_NONE))
        assertEquals(ReaderHighlightRule.UNDERLINE_NONE, none.underlineMode)
        assertNull(none.underlineColor)
        assertNull(none.underlineColorNight)

        val wave = entity.withProjection(entity.toRuleProjection().copy(underlineMode = ReaderHighlightRule.UNDERLINE_WAVE))
        assertEquals(entity.underlineColor, wave.underlineColor)
        assertEquals(entity.underlineColorNight, wave.underlineColorNight)
    }

    @Test
    fun `应用排版在投影与实体间往返 空即全局`() {
        assertEquals(listOf("日间", "夜间"), entity.toRuleProjection().profiles)

        val global = entity.withProjection(entity.toRuleProjection().copy(profiles = emptyList()))
        assertNull(global.configName)

        val rebound = entity.withProjection(entity.toRuleProjection().copy(profiles = listOf("夜间")))
        assertEquals(listOf("夜间"), rebound.toRuleProjection().profiles)
    }

    @Test
    fun `投影读回时空白字体路径视为不替换字体`() {
        assertNull(entity.copy(fontPath = "  ").toRuleProjection().fontPath)
        assertEquals("/fonts/a.ttf", entity.copy(fontPath = "/fonts/a.ttf").toRuleProjection().fontPath)
    }

    @Test
    fun `整表保存只显式删除缺失的全局规则，绑定规则交给绑定清理`() {
        val existing = listOf(
            HighlightRule(id = "g1"),
            HighlightRule(id = "g2", configName = ""),
            HighlightRule(id = "b1", configName = """["日间"]"""),
        )

        assertEquals(
            listOf("g2"),
            removedGlobalRules(existing, setOf("g1", "b1")).map { it.id },
        )
        // 全都在新表里时没有要删的
        assertEquals(
            emptyList<String>(),
            removedGlobalRules(existing, setOf("g1", "g2", "b1")).map { it.id },
        )
    }

    @Test
    fun `导入合并按id覆盖 没有的追加在末尾`() {
        val current = listOf(
            HighlightRule(id = "a", name = "A"),
            HighlightRule(id = "b", name = "B"),
        )
        val imported = listOf(
            HighlightRule(id = "b", name = "B2"),
            HighlightRule(id = "c", name = "C"),
        )

        val merged = mergeImportedHighlightRules(current, imported)

        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
        assertEquals("B2", merged[1].name)
    }

    @Test
    fun `导入项状态按整条比对 默认勾选由调用方按状态决定`() {
        val existing = HighlightRule(id = "same", name = "N", position = 1)
        val changed = existing.copy(name = "M")
        val fresh = HighlightRule(id = "fresh", name = "F")

        val items = highlightRuleImportItems(
            rules = listOf(existing, changed, fresh),
            existing = listOf(existing),
            defaultSelected = { it == NEW },
        )

        assertEquals(listOf(EXISTING, UPDATE, NEW), items.map { it.status })
        assertEquals(listOf(false, false, true), items.map { it.selected })
        // 清单里的规则是投影：位次这类实体字段不出现在清单里
        assertEquals("F", items[2].rule.name)
    }
}
