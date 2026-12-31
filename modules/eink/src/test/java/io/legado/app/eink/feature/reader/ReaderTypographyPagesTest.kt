package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.FallbackReaderStyleCatalog
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderFontSelection.File
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.feature.reader.ReaderTypographyItem.*
import io.legado.app.eink.feature.reader.ReaderTypographyLevel.ADVANCED
import io.legado.app.eink.feature.reader.ReaderTypographyLevel.BASIC
import io.legado.app.eink.feature.reader.ReaderTypographyPages.page
import io.legado.app.eink.feature.reader.ReaderTypographySection.BODY
import io.legado.app.eink.feature.reader.ReaderTypographySection.FOOTER
import io.legado.app.eink.feature.reader.ReaderTypographySection.HEADER
import io.legado.app.eink.feature.reader.ReaderTypographySection.TITLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 排版设置的页面定义层（设计 docs/superpowers/specs/
 * 2026-11-25-reader-typography-settings-design.md §4、§5）。
 */
class ReaderTypographyPagesTest {

    private val catalog = fullReaderStyleCatalog()

    private fun view(
        style: ReaderTextStyle = ReaderTextStyle(),
        titleSizeFollowBody: Boolean = true,
        catalog: ReaderStyleCatalog = this.catalog,
        highlightRulesSupported: Boolean = false,
    ) = ReaderTypographyView(style, titleSizeFollowBody, catalog, highlightRulesSupported)

    private fun List<ReaderTypographyRow>.cells() = map { it.items }

    private fun List<ReaderTypographyRow>.layouts(heights: List<Int>): List<ReaderTypographyRowLayout> =
        mapIndexed { index, row ->
            ReaderTypographyRowLayout(
                row = row,
                cells = row.items.map { ReaderTypographyCellLayout() },
                heightDp = heights[index],
            )
        }

    private fun isSlider(item: ReaderTypographyItem) =
        item.type == ReaderRowType.SLIDER || item.type == ReaderRowType.STEP_SLIDER

    @Test
    fun `八个逻辑页，页面 id 唯一，基础页在高级页之前，每个行项只归一页`() {
        val pages = ReaderTypographyPages.pages

        assertEquals(8, pages.size)
        assertEquals(pages.size, pages.map { it.id }.toSet().size)
        assertEquals(ReaderTypographySection.entries, pages.map { it.section }.distinct())
        pages.groupBy { it.section }.values.forEach { sectionPages ->
            val levels = sectionPages.map { it.level }
            assertEquals(levels, levels.sortedBy { it.ordinal })
            assertTrue(sectionPages.all { it.rows.isNotEmpty() })
        }
        val items = pages.flatMap { it.items }
        val allItems = items + ReaderTypographyPages.underlineSubPage.items
        assertEquals("同一行项出现在两页", allItems.size, allItems.toSet().size)
        // 每个行项都归了页
        assertEquals(ReaderTypographyItem.entries.toSet(), allItems.toSet())
    }

    @Test
    fun `页签：正文 外观 高级，标题 外观 高级，页眉页脚 外观 布局`() {
        val view = view()
        fun titles(section: ReaderTypographySection) =
            visibleReaderTypographyPages(section, view, chineseConverterSupported = true).map { it.shortTitle }

        // 正文的第二页与标题的第二页同名「高级」
        assertEquals(listOf("外观", "高级"), titles(BODY))
        // 标题的留白并入了外观页；分段与主次行是专业参数，第二页是高级页
        assertEquals(listOf("外观", "高级"), titles(TITLE))
        assertEquals(
            listOf(BASIC, ADVANCED),
            visibleReaderTypographyPages(TITLE, view, chineseConverterSupported = true).map { it.level },
        )
        // 页眉 / 页脚：左中右内容槽位归「信息」页，边距并入外观页底部
        for (section in listOf(HEADER, FOOTER)) {
            assertEquals(listOf("外观", "信息"), titles(section))
        }
    }

    @Test
    fun `页面内容按声明顺序分组`() {
        // 正文外观 = 字体 → 字重 → [字重微调] | 字号 · 缩进 → 行距 · 段距 | 留白
        assertEquals(
            listOf(
                listOf(
                    listOf(BODY_FONT),
                    listOf(BODY_WEIGHT),
                    listOf(BODY_WEIGHT_CUSTOM),
                ),
                listOf(
                    listOf(BODY_SIZE, BODY_INDENT),
                    listOf(BODY_LINE_SPACING, BODY_PARAGRAPH_SPACING),
                ),
                listOf(
                    listOf(BODY_PADDING_TOP, BODY_PADDING_BOTTOM),
                    listOf(BODY_PADDING_LEFT, BODY_PADDING_RIGHT),
                ),
            ),
            page("body.appearance").groups.map { it.cells() },
        )
        // 高级排版 = 对齐与转换（含字距、斜体）| 下划线入口 | 高亮规则
        assertEquals(
            listOf(
                listOf(
                    listOf(BODY_ALIGNMENT),
                    listOf(BODY_BOTTOM_JUSTIFY),
                    listOf(CHINESE_CONVERTER),
                    listOf(BODY_LETTER_SPACING),
                    listOf(BODY_ITALIC),
                ),
                listOf(listOf(UNDERLINE_ENTRY)),
                listOf(listOf(HIGHLIGHT_RULES)),
            ),
            page("body.advanced").groups.map { it.cells() },
        )
        // 下划线二级配置界面 = 线型 | 撑满 | 四条单行滑条（不再双列）
        assertEquals(
            listOf(
                listOf(listOf(UNDERLINE_STYLE)),
                listOf(listOf(UNDERLINE_EXTEND)),
                listOf(
                    listOf(UNDERLINE_WIDTH),
                    listOf(UNDERLINE_OFFSET),
                    listOf(UNDERLINE_DASH_ON),
                    listOf(UNDERLINE_DASH_OFF),
                ),
            ),
            ReaderTypographyPages.underlineSubPage.groups.map { it.cells() },
        )
        // 标题外观 = 字号 → 字体 → 字重 → 位置 | 留白
        assertEquals(
            listOf(
                listOf(
                    listOf(TITLE_SIZE), listOf(TITLE_SIZE_CUSTOM), listOf(TITLE_FONT),
                    listOf(TITLE_WEIGHT), listOf(TITLE_WEIGHT_CUSTOM), listOf(TITLE_MODE),
                ),
                listOf(listOf(TITLE_TOP_SPACING, TITLE_BOTTOM_SPACING)),
            ),
            page("title.appearance").groups.map { it.cells() },
        )
        // 标题高级设置 = 分段 | 多行
        assertEquals(
            listOf(
                listOf(
                    listOf(TITLE_SEGMENT_MODE), listOf(TITLE_SEGMENT_DISTANCE),
                    listOf(TITLE_SEGMENT_DELIMITER), listOf(TITLE_SEGMENT_SPACING),
                ),
                listOf(listOf(TITLE_LINE_SPACING), listOf(TITLE_SEGMENT_SCALE)),
            ),
            page("title.advanced").groups.map { it.cells() },
        )
        // 页眉外观 = 显示 | 字体 → 分割线 → 字号 ｜ 四边距（收尾）
        assertEquals(
            listOf(
                listOf(listOf(HEADER_MODE)),
                listOf(listOf(HEADER_FONT), listOf(HEADER_SIZE), listOf(HEADER_DIVIDER)),
                listOf(
                    listOf(HEADER_PADDING_TOP, HEADER_PADDING_BOTTOM),
                    listOf(HEADER_PADDING_LEFT, HEADER_PADDING_RIGHT),
                ),
            ),
            page("header.appearance").groups.map { it.cells() },
        )
        // 页眉信息 = 左 / 中 / 右内容
        assertEquals(
            listOf(
                listOf(listOf(HEADER_LEFT_CONTENT), listOf(HEADER_MIDDLE_CONTENT), listOf(HEADER_RIGHT_CONTENT)),
            ),
            page("header.info").groups.map { it.cells() },
        )
        // 页脚外观 = 显示 → 跟随页眉 | 字体 → 字号 → 分割线 ｜ 四边距（收尾）
        assertEquals(
            listOf(
                listOf(listOf(FOOTER_VISIBILITY), listOf(FOOTER_FOLLOW_HEADER)),
                listOf(listOf(FOOTER_FONT), listOf(FOOTER_SIZE), listOf(FOOTER_DIVIDER)),
                listOf(
                    listOf(FOOTER_PADDING_TOP, FOOTER_PADDING_BOTTOM),
                    listOf(FOOTER_PADDING_LEFT, FOOTER_PADDING_RIGHT),
                ),
            ),
            page("footer.appearance").groups.map { it.cells() },
        )
        // 页脚信息 = 左 / 中 / 右内容
        assertEquals(
            listOf(
                listOf(listOf(FOOTER_LEFT_CONTENT), listOf(FOOTER_MIDDLE_CONTENT), listOf(FOOTER_RIGHT_CONTENT)),
            ),
            page("footer.info").groups.map { it.cells() },
        )
    }

    @Test
    fun `首层面板四项与完整弹框两边重复展示`() {
        val quick = ReaderQuickTypography.items
        val pages = ReaderTypographyPages.pages

        // 「更多排版设置」是完整能力面板：首层面板四项在弹框对应页里同样可见
        val dialogItems = pages
            .flatMap { page -> page.visibleRows(view(), chineseConverterSupported = true) }
            .flatMap { it.items }
            .toSet()
        assertTrue("弹框缺少首层面板项：${quick - dialogItems}", dialogItems.containsAll(quick))
        assertEquals(
            listOf(
                listOf(BODY_SIZE),
                listOf(BODY_INDENT),
                listOf(BODY_LINE_SPACING),
                listOf(BODY_PARAGRAPH_SPACING),
            ),
            quickTypographyRows(view(), chineseConverterSupported = true).cells(),
        )
        assertTrue(quick.all { isSlider(it) })
        // 快捷面板四条仍走拖动滑条（单行，标签在左、滑条占余下宽度）
        val quickRows = quickTypographyRows(view(), chineseConverterSupported = true)
        assertEquals(4, quickRows.size)
        quickRows.forEach { row ->
            assertEquals(1, row.items.size)
            assertEquals(2, row.columns)
        }
    }

    @Test
    fun `首层字体四段下标按当前字体选择`() {
        assertEquals(0, bodyFontOptionIndex(null))
        assertEquals(0, bodyFontOptionIndex(ReaderFontSelection.Sans))
        assertEquals(1, bodyFontOptionIndex(ReaderFontSelection.Serif))
        assertEquals(2, bodyFontOptionIndex(ReaderFontSelection.Mono))
        assertEquals(3, bodyFontOptionIndex(File("content://fonts/x.ttf")))
    }

    @Test
    fun `页脚显隐顺序与页眉一致_显示在隐藏之前`() {
        val current = view()
        assertEquals(listOf("随状态栏", "显示", "隐藏"), HEADER_MODE.choiceOptions(current))
        assertEquals(listOf("显示", "隐藏"), FOOTER_VISIBILITY.choiceOptions(current))
    }

    @Test
    fun `只有滑条格可以并排一行，其余格通栏`() {
        for (page in ReaderTypographyPages.pages) {
            page.rows.forEach { row ->
                assertTrue(
                    "${page.id} 的 ${row.items} 并排了非滑条格",
                    row.items.size == 1 || row.items.all { isSlider(it) },
                )
            }
        }
        // 开关与开关、分段与开关并排都是编程错误
        assertTrue(runCatching { ReaderTypographyRow(listOf(BODY_FONT, BODY_ITALIC)) }.isFailure)
        assertTrue(runCatching { ReaderTypographyRow(listOf(HEADER_LEFT_CONTENT, HEADER_RIGHT_CONTENT)) }.isFailure)
        assertTrue(runCatching { ReaderTypographyRow(listOf(HEADER_PADDING_TOP, HEADER_PADDING_BOTTOM)) }.isSuccess)
    }

    @Test
    fun `每个目录协商参数都有格，不再有待接入清单`() {
        // 模板参数经槽位内容格软引用：未声明只是不出录入框，内容格照常呈现
        val used = ReaderTypographyItem.entries.flatMap { it.paramIds + listOfNotNull(it.templateParamId) }
        val all = allReaderStyleParamIds().toSet()

        assertEquals("格引用的 id 必须真实存在", emptySet<String>(), used.toSet() - all)
        assertEquals("目录参数不得无格", emptySet<String>(), all - used.toSet())
        // 模板参数不进内容格的硬依赖：旧宿主不声明时内容格不能跟着隐藏
        assertTrue(ReaderTypographyItem.entries.none { Ids.HEADER_LEFT_TEMPLATE in it.paramIds })
        // 一个参数只归一格；正文 / 标题字重、标题字号各有「选项格 + 自定义滑条格」
        // 两格引用，下划线的两个参数各有「入口跳转格 + 二级界面线型格」两格引用
        val duplicated = used.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        assertEquals(
            setOf(
                Ids.BODY_WEIGHT, Ids.TITLE_WEIGHT, Ids.TITLE_SIZE,
                Ids.BODY_UNDERLINE, Ids.BODY_UNDERLINE_DASHED,
            ),
            duplicated,
        )
    }

    @Test
    fun `格标签不超过四字，不带区名前缀`() {
        ReaderTypographyItem.entries.forEach { item ->
            val length = item.label.codePointCount(0, item.label.length)
            assertTrue("${item.name} 的标签「${item.label}」超过四字", length <= 4)
        }
        mapOf(
            BODY_ALIGNMENT to "两端对齐",
            BODY_BOTTOM_JUSTIFY to "底部对齐",
            BODY_INDENT to "缩进",
            UNDERLINE_OFFSET to "线字间距",
            UNDERLINE_DASH_OFF to "虚线间隔",
            TITLE_SEGMENT_SPACING to "主次间距",
            TITLE_MODE to "位置",
            TITLE_TOP_SPACING to "上边距",
            TITLE_LINE_SPACING to "行距",
            HEADER_MODE to "显示",
            HEADER_LEFT_CONTENT to "左侧",
            FOOTER_VISIBILITY to "显示",
            FOOTER_FOLLOW_HEADER to "跟随页眉",
        ).forEach { (item, label) -> assertEquals(item.name, label, item.label) }
    }

    @Test
    fun `单条滑条行占半行宽，其余单格行通栏`() {
        val page = page("body.appearance")

        assertEquals(1, page.rows[0].columns) // 字体
        assertEquals(1, page.rows[1].columns) // 字重
        assertEquals(2, page.rows[2].columns) // 字重微调（裸滑条，滑条在右半）
        assertEquals(2, page.rows[3].columns) // 字号 · 缩进
        assertEquals(2, page.rows[4].columns) // 行距 · 段距
        assertEquals(2, page("body.advanced").rows[3].columns) // 字距（步进滑条）
        assertEquals(2, page("title.appearance").rows[1].columns) // 标题字号自定义（裸滑条）
        assertEquals(2, page("title.appearance").rows[4].columns) // 标题字重自定义（裸滑条）
        assertEquals(2, page("title.advanced").rows[3].columns) // 主次间距
        assertEquals(2, page("header.appearance").rows[2].columns) // 字号
        assertEquals(2, page("footer.appearance").rows[3].columns) // 字号
        // 列数不能小于格数
        assertTrue(runCatching { ReaderTypographyRow(listOf(BODY_SIZE, BODY_INDENT), columns = 1) }.isFailure)
    }

    // ---- 首层面板与弹框的分工 ----

    // ---- 条件显示与可用性折叠 ----

    @Test
    fun `高亮规则格归正文高级页，仅宿主提供规则端口时出现`() {
        val plain = view()
        val supported = view(highlightRulesSupported = true)

        // 旧宿主没有规则数据端口：整格不出
        assertFalse(HIGHLIGHT_RULES.isVisible(plain, chineseConverterSupported = true))
        assertTrue(HIGHLIGHT_RULES.isVisible(supported, chineseConverterSupported = true))
        assertTrue(HIGHLIGHT_RULES.isVisible(supported, chineseConverterSupported = false))

        // 高级页收尾（下划线入口之后）；单行通栏，与上一行直接相接
        val advanced = page("body.advanced")
        val rows = advanced.visibleRows(supported, chineseConverterSupported = true)
        val index = rows.indexOfFirst { HIGHLIGHT_RULES in it.items }
        assertEquals(listOf(HIGHLIGHT_RULES), rows[index].items)
        assertEquals(1, rows[index].columns)
        assertEquals(rows.lastIndex, index)
        // 下划线入口排在高亮规则之前
        val full = advanced.visibleRows(
            view(ReaderTextStyle(bodyUnderline = true, bodyUnderlineDashed = true), highlightRulesSupported = true),
            chineseConverterSupported = true,
        )
        assertEquals(listOf(UNDERLINE_ENTRY), full[full.lastIndex - 1].items)
        assertEquals(listOf(HIGHLIGHT_RULES), full.last().items)

        // 不是排版参数：不依赖目录
        assertTrue(HIGHLIGHT_RULES.paramIds.isEmpty())
    }

    @Test
    fun `简繁转换归高级页，仅宿主支持时出现`() {
        val advanced = page("body.advanced")
        fun items(supported: Boolean) = advanced.visibleRows(view(), supported).flatMap { it.items }

        assertEquals(
            listOf(BODY_ALIGNMENT, BODY_BOTTOM_JUSTIFY, BODY_LETTER_SPACING, BODY_ITALIC, UNDERLINE_ENTRY),
            items(false),
        )
        assertEquals(
            listOf(
                BODY_ALIGNMENT, BODY_BOTTOM_JUSTIFY, CHINESE_CONVERTER,
                BODY_LETTER_SPACING, BODY_ITALIC, UNDERLINE_ENTRY,
            ),
            items(true),
        )
    }

    @Test
    fun `格按目录可用性折叠，页内无可用格则整页隐藏`() {
        val fallback = FallbackReaderStyleCatalog.create()
        val old = view(catalog = fallback)

        // 旧宿主：正文字体 / 字重、对齐、下划线都不可用，且不支持简繁转换
        // → 外观页只剩留白（字号 / 缩进 / 行距 / 段距四项归首层面板）；高级页只剩字距
        assertEquals(listOf("外观", "高级"), visibleReaderTypographyPages(BODY, old, false).map { it.shortTitle })
        assertEquals(
            listOf(
                listOf(BODY_SIZE, BODY_INDENT),
                listOf(BODY_LINE_SPACING, BODY_PARAGRAPH_SPACING),
                listOf(BODY_PADDING_TOP, BODY_PADDING_BOTTOM),
                listOf(BODY_PADDING_LEFT, BODY_PADDING_RIGHT),
            ),
            page("body.appearance").visibleRows(old, false).cells(),
        )
        assertEquals(
            listOf(listOf(BODY_LETTER_SPACING)),
            page("body.advanced").visibleRows(old, false).cells(),
        )
        // 新宿主：不支持简繁转换时高级页仍在（字距 / 斜体 / 下划线），页签数不变
        assertEquals(2, visibleReaderTypographyPages(BODY, view(), false).size)
        // 旧宿主目录但支持简繁转换：高级页在字距之外多一行简繁
        assertEquals(listOf("外观", "高级"), visibleReaderTypographyPages(BODY, old, true).map { it.shortTitle })
        assertEquals(
            listOf(listOf(CHINESE_CONVERTER), listOf(BODY_LETTER_SPACING)),
            page("body.advanced").visibleRows(old, true).cells(),
        )
        // 旧宿主目录没有标题参数 → 标题整区隐藏
        assertFalse(page("title.appearance").isVisible(old, chineseConverterSupported = true))
        assertEquals(
            emptyList<ReaderTypographyPage>(),
            visibleReaderTypographyPages(TITLE, old, chineseConverterSupported = true),
        )
        // 旧宿主目录只有页眉 / 页脚边距 → 各剩「外观」一页，「信息」页隐藏
        for (section in listOf(HEADER, FOOTER)) {
            assertEquals(listOf("外观"), visibleReaderTypographyPages(section, old, true).map { it.shortTitle })
            assertEquals(listOf("外观", "信息"), visibleReaderTypographyPages(section, view(), true).map { it.shortTitle })
        }
        val headerRows = page("header.appearance").visibleRows(old, true)
        assertEquals(2, headerRows.size)
    }

    @Test
    fun `下划线子项随开关与线型显隐`() {
        val underline = ReaderTypographyPages.underlineSubPage

        fun visible(on: Boolean?, dashed: Boolean?) = underline.visibleRows(
            view(ReaderTextStyle(bodyUnderline = on, bodyUnderlineDashed = dashed)),
            chineseConverterSupported = false,
        ).flatMap { it.items }

        // 关：只剩线型选择
        assertEquals(listOf(UNDERLINE_STYLE), visible(false, false))
        // 实线：撑满整行与线宽 / 线字间距
        assertEquals(
            listOf(
                UNDERLINE_STYLE, UNDERLINE_EXTEND, UNDERLINE_WIDTH, UNDERLINE_OFFSET,
            ),
            visible(true, false),
        )
        // 虚线：再加虚线长度 / 虚线间隔
        assertEquals(
            listOf(
                UNDERLINE_STYLE, UNDERLINE_EXTEND, UNDERLINE_WIDTH, UNDERLINE_OFFSET,
                UNDERLINE_DASH_ON, UNDERLINE_DASH_OFF,
            ),
            visible(true, true),
        )
        // 虚线开关单独打开、下划线未开 → 虚线长度不出现
        assertFalse(UNDERLINE_DASH_ON in visible(false, true))
    }

    @Test
    fun `自定义滑条格只在取值脱离预设、且宿主支持连续档时出现`() {
        val appearance = page("body.appearance")
        fun bodyRows(style: ReaderTextStyle, catalog: ReaderStyleCatalog = this.catalog) =
            appearance.visibleRows(view(style, catalog = catalog), false).flatMap { it.items }

        // 字重未设置或落在三档预设里：没有滑条
        assertFalse(BODY_WEIGHT_CUSTOM in bodyRows(ReaderTextStyle()))
        assertFalse(BODY_WEIGHT_CUSTOM in bodyRows(ReaderTextStyle(bodyWeight = 1)))
        assertTrue(BODY_WEIGHT_CUSTOM in bodyRows(ReaderTextStyle(bodyWeight = 700)))

        // 标题字号跟随时没有滑条；自定义后出现在字号格之下
        val title = page("title.appearance")
        fun titleRows(followBody: Boolean, catalog: ReaderStyleCatalog = this.catalog) =
            title.visibleRows(view(titleSizeFollowBody = followBody, catalog = catalog), false).flatMap { it.items }
        assertEquals(listOf(TITLE_SIZE, TITLE_FONT, TITLE_WEIGHT, TITLE_MODE, TITLE_TOP_SPACING, TITLE_BOTTOM_SPACING), titleRows(true))
        assertEquals(
            listOf(
                TITLE_SIZE, TITLE_SIZE_CUSTOM, TITLE_FONT, TITLE_WEIGHT, TITLE_MODE,
                TITLE_TOP_SPACING, TITLE_BOTTOM_SPACING,
            ),
            titleRows(false),
        )

        // 宿主把字重声明为预设档：取值在预设外也没有自定义滑条
        val presets = ReaderStyleCatalog(
            catalog.params.map { param ->
                if (param.id == Ids.BODY_WEIGHT) {
                    ReaderStyleParam.Presets(param.id, available = true, affectsLayout = true, default = 0)
                } else {
                    param
                }
            },
        )
        assertFalse(BODY_WEIGHT_CUSTOM in bodyRows(ReaderTextStyle(bodyWeight = 700), presets))
        // 标题字号声明为锁定值：没有自定义滑条
        val locked = ReaderStyleCatalog(
            catalog.params.map { param ->
                if (param.id == Ids.TITLE_SIZE) ReaderStyleParam.Locked(param.id, value = 20f) else param
            },
        )
        assertFalse(TITLE_SIZE_CUSTOM in titleRows(false, locked))
    }

    @Test
    fun `分段规则行随分段模式显隐`() {
        val titleAdvanced = page("title.advanced")

        fun visible(mode: Int) =
            titleAdvanced.visibleRows(view(ReaderTextStyle(titleSegmentMode = mode)), false).flatMap { it.items }

        // 关闭：无分段规则行
        assertFalse(TITLE_SEGMENT_DISTANCE in visible(0))
        assertFalse(TITLE_SEGMENT_DELIMITER in visible(0))
        // 按位置：分段位置
        assertTrue(TITLE_SEGMENT_DISTANCE in visible(1))
        assertFalse(TITLE_SEGMENT_DELIMITER in visible(1))
        // 按符号 / 按正则：判断符录入
        assertFalse(TITLE_SEGMENT_DISTANCE in visible(2))
        assertTrue(TITLE_SEGMENT_DELIMITER in visible(2))
        assertFalse(TITLE_SEGMENT_DISTANCE in visible(3))
        assertTrue(TITLE_SEGMENT_DELIMITER in visible(3))
    }

    @Test
    fun `页脚字体与字号仅在关闭跟随页眉时出现`() {
        val footer = page("footer.appearance")

        fun visible(follow: Boolean?) = footer.visibleRows(
            view(ReaderTextStyle(footerFollowHeader = follow)), chineseConverterSupported = false,
        ).flatMap { it.items }

        assertTrue(FOOTER_FONT in visible(false))
        assertTrue(FOOTER_SIZE in visible(false))
        assertFalse(FOOTER_FONT in visible(true))
        assertFalse(FOOTER_SIZE in visible(true))
        // 宿主不管理该开关（旧宿主）→ 不呈现独立字体字号（宿主默认跟随页眉，调了没有效果）
        assertFalse(FOOTER_FONT in visible(null))
        assertFalse(FOOTER_SIZE in visible(null))
    }

    // ---- 数值规格、行布局与续页拆分 ----

    @Test
    fun `滑条格都有数值规格，其余格不误入数值口径`() {
        ReaderTypographyItem.entries.forEach { item ->
            val spec = item.numberSpec(view())
            if (item.type.isSliderFamily) {
                assertNotNull(item.name, spec)
            } else {
                assertNull(item.name, spec)
            }
        }
    }

    @Test
    fun `容量足够时整页装下，不出翻页区`() {
        val page = page("body.appearance")
        val rows = page.visibleRows(view(), false).takeLast(2)
        val layouts = rows.layouts(listOf(READER_ROW_HEIGHT_DP, READER_ROW_HEIGHT_DP))
        val physical = paginateReaderTypographyPage(
            page, layouts,
            capacityDp = 2 * READER_ROW_HEIGHT_DP, pagerHeightDp = READER_PAGER_HEIGHT_DP,
        )

        assertEquals(1, physical.size)
        assertEquals(rows, physical.single().rows)
        assertEquals(0, physical.single().continuation)
    }

    @Test
    fun `放不下时按行序拆成续页且不丢行`() {
        val page = page("body.appearance")
        val rows = page.visibleRows(view(), false).takeLast(2)
        // 行区放得下 1 行 + 翻页区：两行放不进单页，每页扣掉翻页区后是 1 行
        val layouts = rows.layouts(listOf(READER_ROW_HEIGHT_DP, READER_ROW_HEIGHT_DP))
        val physical = paginateReaderTypographyPage(
            page,
            layouts,
            capacityDp = READER_ROW_HEIGHT_DP + READER_PAGER_HEIGHT_DP,
            pagerHeightDp = READER_PAGER_HEIGHT_DP,
        )

        assertEquals(listOf(1, 1), physical.map { it.rows.size })
        assertEquals(rows, physical.flatMap { it.rows })
        assertEquals(listOf(0, 1), physical.map { it.continuation })
        assertEquals(0, physical.physicalIndexOf(BODY_PADDING_TOP))
        assertEquals(1, physical.physicalIndexOf(BODY_PADDING_RIGHT))
        assertEquals(-1, physical.physicalIndexOf(BODY_SIZE))
    }

    @Test
    fun `按布局行高拆页，不按行项类型重新估算`() {
        val page = page("body.appearance")
        val rows = page.visibleRows(view(), false)
        assertEquals(6, rows.size)
        // 手机窄屏：字体格标签在上（64），其余五行 48。
        val layouts = rows.layouts(listOf(64, 48, 48, 48, 48, 48))
        // 每页 200dp：64 + 48 + 48 = 160 装得下，再加一行 208 超出 → 3 / 3 行；
        // 若按旧的 48 行高估算会得到 4 / 2 行，这里用作行高确实来自布局的锚点。
        val paged = paginateReaderTypographyPage(
            page, layouts,
            capacityDp = 200 + READER_PAGER_HEIGHT_DP, pagerHeightDp = READER_PAGER_HEIGHT_DP,
        )
        assertEquals(listOf(3, 3), paged.map { it.rows.size })
        assertEquals(rows, paged.flatMap { it.rows })
    }

    @Test
    fun `选择列表整列表装得下不出翻页区，否则扣翻页区，至少一行`() {
        // 438dp 行区放得下 9 行
        assertEquals(9, pickPageSize(optionCount = 9, rowAreaDp = 438))
        assertEquals(9, pickPageSize(optionCount = 4, rowAreaDp = 438))
        // 10 项：每页扣掉翻页区后是 8 行
        assertEquals(8, pickPageSize(optionCount = 10, rowAreaDp = 438))
        // 行区不足一行加翻页区：仍保证至少一行
        assertEquals(1, pickPageSize(optionCount = 2, rowAreaDp = 80))
    }

    @Test
    fun `位置记忆编码往返`() {
        val lastPages = mapOf(BODY to "body.appearance", FOOTER to "footer.layout")

        assertEquals(lastPages, decodeLastPages(encodeLastPages(lastPages)))
        assertEquals(emptyMap<ReaderTypographySection, String>(), decodeLastPages(""))
    }

    @Test
    fun `字体名只在当前是字体文件时有`() {
        val options = listOf(ReaderFontOption("霞鹜文楷.ttf", "content://fonts/xw.ttf"))

        assertEquals("霞鹜文楷", customFontName(File("content://fonts/xw.ttf"), options))
        // 文件已移走（不在枚举里）：退回路径末段
        assertEquals("old.ttf", customFontName(File("content://fonts/old.ttf"), options))
        // 系统预设、跟随正文、未设置都不是字体文件——格上由分段按钮表达选中态
        assertNull(customFontName(null, options))
        assertNull(customFontName(ReaderFontSelection.Sans, options))
        assertNull(customFontName(ReaderFontSelection.Serif, options))
        assertNull(customFontName(ReaderFontSelection.Mono, options))
        assertNull(customFontName(ReaderFontSelection.FollowBody, options))
    }

    @Test
    fun `槽位内容读写与同栏去重`() {
        val style = ReaderTextStyle(
            headerLeftContent = 2,
            headerMiddleContent = TIP_CONTENT_NONE,
            headerRightContent = 7,
            footerLeftContent = 1,
        )

        assertEquals(2, HEADER_LEFT_CONTENT.contentValue(style))
        assertEquals(TIP_CONTENT_NONE, HEADER_MIDDLE_CONTENT.contentValue(style))
        assertNull(FOOTER_RIGHT_CONTENT.contentValue(style))
        assertNull(BODY_SIZE.contentValue(style))

        assertEquals(5, HEADER_LEFT_CONTENT.withContentValue(style, 5).headerLeftContent)
        // 只写目标槽，其它槽不动
        val changed = FOOTER_RIGHT_CONTENT.withContentValue(style, 6)
        assertEquals(6, changed.footerRightContent)
        assertEquals(1, changed.footerLeftContent)
        assertEquals(2, changed.headerLeftContent)

        // 同栏其它槽已选的类型置灰；「无」不算占用；另一栏不参与
        assertEquals(setOf(7), disabledContentValues(HEADER_LEFT_CONTENT, style))
        assertEquals(setOf(2), disabledContentValues(HEADER_RIGHT_CONTENT, style))
        assertEquals(setOf(1), disabledContentValues(FOOTER_RIGHT_CONTENT, style))
        assertEquals(emptySet<Int>(), disabledContentValues(BODY_SIZE, style))
    }

    @Test
    fun `自定义模板读写与同栏不去重`() {
        // 同栏另一槽已是自定义：按模板区分，不占本槽的「自定义」
        val style = ReaderTextStyle(
            headerLeftContent = TIP_CONTENT_CUSTOM,
            headerLeftTemplate = "{BookName}",
        )

        // 只有槽位内容格有模板参数；六个内容格各对应自己的模板 id
        assertNull(BODY_SIZE.templateParamId)
        assertEquals(Ids.HEADER_LEFT_TEMPLATE, HEADER_LEFT_CONTENT.templateParamId)
        assertEquals(Ids.FOOTER_RIGHT_TEMPLATE, FOOTER_RIGHT_CONTENT.templateParamId)

        assertEquals("{BookName}", HEADER_LEFT_CONTENT.templateValue(style))
        assertNull(HEADER_RIGHT_CONTENT.templateValue(style))
        assertEquals("{Time}", HEADER_LEFT_CONTENT.withTemplateValue(style, "{Time}").headerLeftTemplate)
        // 只写目标槽的模板，内容类型与其它槽不动
        val changed = FOOTER_RIGHT_CONTENT.withTemplateValue(style, "{ChapterTitle}")
        assertEquals("{ChapterTitle}", changed.footerRightTemplate)
        assertEquals("{BookName}", changed.headerLeftTemplate)
        assertEquals(TIP_CONTENT_CUSTOM, changed.headerLeftContent)

        // 同栏另一槽已是自定义：本槽的「自定义」不置灰；其它已选类型照常置灰
        val both = style.copy(headerRightContent = 2)
        assertEquals(emptySet<Int>(), disabledContentValues(HEADER_MIDDLE_CONTENT, style))
        assertEquals(setOf(2), disabledContentValues(HEADER_MIDDLE_CONTENT, both))
    }

    @Test
    fun `模板录入能力取自宿主目录的模板参数`() {
        assertEquals(FAKE_TIP_PLACEHOLDERS, HEADER_LEFT_CONTENT.templatePlaceholders(catalog))
        assertEquals(FAKE_TIP_PLACEHOLDERS, FOOTER_RIGHT_CONTENT.templatePlaceholders(catalog))
        // 旧宿主不声明模板参数：没有录入框，内容格照常可见
        val oldHost = ReaderStyleCatalog(
            listOf(
                ReaderStyleParam.Choice(
                    Ids.HEADER_LEFT_CONTENT, true, false,
                    listOf(
                        ReaderStyleParam.Choice.Option(0, "无"),
                        ReaderStyleParam.Choice.Option(TIP_CONTENT_CUSTOM, "自定义"),
                    ),
                    0,
                ),
            ),
        )
        assertNull(HEADER_LEFT_CONTENT.templatePlaceholders(oldHost))
        assertTrue(HEADER_LEFT_CONTENT.isAvailable(oldHost))
        // 声明了但不可用 / 不是文本参数：同样没有录入框
        val unavailable = ReaderStyleCatalog(
            listOf(
                ReaderStyleParam.Text(Ids.HEADER_LEFT_TEMPLATE, available = false, affectsLayout = false),
            ),
        )
        assertNull(HEADER_LEFT_CONTENT.templatePlaceholders(unavailable))
        val wrongType = ReaderStyleCatalog(
            listOf(ReaderStyleParam.Stepped(Ids.HEADER_LEFT_TEMPLATE, true, false, 0f, 1f, 0f)),
        )
        assertNull(HEADER_LEFT_CONTENT.templatePlaceholders(wrongType))
        assertNull(BODY_SIZE.templatePlaceholders(catalog))
    }

    @Test
    fun `自定义模板校验_空白与未知占位符拒绝`() {
        val placeholders = FAKE_TIP_PLACEHOLDERS

        assertEquals("模板不能为空", validateTipTemplate("", placeholders))
        assertEquals("模板不能为空", validateTipTemplate("   ", placeholders))
        // 没有占位符的固定文案合法
        assertNull(validateTipTemplate("阅读中", placeholders))
        assertNull(validateTipTemplate("{BookName} {Time}", placeholders))
        assertNull(validateTipTemplate("第 {Time} 页", placeholders))
        // 未闭合的花括号不当作占位符
        assertNull(validateTipTemplate("{BookName", placeholders))
        assertNull(validateTipTemplate("{}", placeholders))
        // 图形占位符与文字占位符同一套校验：表内的放行，表外的拒绝
        assertNull(validateTipTemplate("{Time} {Battery}", placeholders))
        assertEquals(
            "模板包含未知占位符：{BatteryIcon}",
            validateTipTemplate("{BookName} {BatteryIcon}", placeholders),
        )
        // 宿主未声明占位符表：不校验占位符，只拒空白
        assertNull(validateTipTemplate("{Anything}", emptyList()))
        assertNotNull(validateTipTemplate(" ", emptyList()))

        assertEquals(listOf("BookName", "Battery"), extractTipPlaceholders("{BookName} {Battery}"))
        assertEquals(emptyList<String>(), extractTipPlaceholders(""))
        // 有占位符表：说明改为提示点按插入，按钮文案用短名、点按插入记号
        assertEquals("点按下方按钮，占位符插入到光标处", tipTemplateHint(placeholders))
        assertNull(tipTemplateHint(emptyList()))
        assertEquals(
            listOf(
                ReaderTextInsertion("书名", "{BookName}"),
                ReaderTextInsertion("章节标题", "{ChapterTitle}"),
                ReaderTextInsertion("时间", "{Time}"),
                ReaderTextInsertion("电量", "{Battery}"),
            ),
            tipTemplateInsertions(placeholders),
        )
        assertEquals(emptyList<ReaderTextInsertion>(), tipTemplateInsertions(emptyList()))
    }

    @Test
    fun `选项列表_自定义已选且可录入时动作名为重新编辑`() {
        fun choice(templateEditable: Boolean = true) = ReaderStyleCatalog(
            listOf(
                ReaderStyleParam.Choice(
                    Ids.HEADER_LEFT_CONTENT, true, false,
                    listOf(
                        ReaderStyleParam.Choice.Option(0, "无"),
                        ReaderStyleParam.Choice.Option(2, "时间"),
                        ReaderStyleParam.Choice.Option(TIP_CONTENT_CUSTOM, "自定义"),
                    ),
                    2,
                ),
                ReaderStyleParam.Text(
                    Ids.HEADER_LEFT_TEMPLATE, available = templateEditable, affectsLayout = false,
                    placeholders = FAKE_TIP_PLACEHOLDERS,
                ),
            ),
        )
        val picks = mutableListOf<Int>()

        val plain = HEADER_LEFT_CONTENT.contentPickRows(choice(), ReaderTextStyle(headerLeftContent = 2)) { picks += it }
        assertEquals(listOf("无", "时间", "自定义"), plain.map { it.label })
        assertEquals(listOf(false, true, false), plain.map { it.selected })
        assertNull(plain[2].onClickLabel)
        plain[2].onClick()
        plain[0].onClick()
        assertEquals(listOf(TIP_CONTENT_CUSTOM, 0), picks)

        // 已选「自定义」且宿主提供模板录入：再点即重新编辑模板，无障碍动作名点明
        val customStyle = ReaderTextStyle(headerLeftContent = TIP_CONTENT_CUSTOM, headerLeftTemplate = "{Time}")
        val selected = HEADER_LEFT_CONTENT.contentPickRows(choice(), customStyle) { picks += it }
        assertEquals(listOf(false, false, true), selected.map { it.selected })
        assertEquals("编辑自定义模板", selected[2].onClickLabel)

        // 宿主不提供模板录入（旧宿主）：已选「自定义」仍是普通「当前」项
        val notEditable = HEADER_LEFT_CONTENT.contentPickRows(choice(templateEditable = false), customStyle) { }
        assertNull(notEditable[2].onClickLabel)
    }

    @Test
    fun `分段判断符校验_正则须可编译`() {
        assertNotNull(validateSegmentDelimiter("", regex = false))
        assertNotNull(validateSegmentDelimiter("   ", regex = true))

        assertNull(validateSegmentDelimiter("第", regex = false))
        // 按符号模式不要求是合法正则
        assertNull(validateSegmentDelimiter("[", regex = false))
        assertNull(validateSegmentDelimiter("第.{2}章", regex = true))

        val badRegex = validateSegmentDelimiter("[", regex = true)
        assertNotNull(badRegex)
        assertTrue(badRegex!!.startsWith("正则无效："))
    }
}
