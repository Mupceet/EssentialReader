package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderFontArea
import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderFontSelection
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParam
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.feature.reader.ReaderTypographyItem.*
import io.legado.app.eink.feature.reader.ReaderTypographyLevel.ADVANCED
import io.legado.app.eink.feature.reader.ReaderTypographyLevel.BASIC
import io.legado.app.eink.feature.reader.ReaderTypographySection.BODY
import io.legado.app.eink.feature.reader.ReaderTypographySection.FOOTER
import io.legado.app.eink.feature.reader.ReaderTypographySection.HEADER
import io.legado.app.eink.feature.reader.ReaderTypographySection.TITLE
import kotlin.math.roundToInt

/*
 * 排版设置的页面定义层（设计 docs/superpowers/specs/
 * 2026-11-25-reader-typography-settings-design.md §4、§5.8）。
 *
 * 纯 Kotlin 声明：区 → 页 → 组 → 行 → 格。格是最小单位（一项
 * 设置）。只有滑条格两两成行，开关、分段、跳转这类格一律通栏（并排没有
 * 边界，看不清）；组只作声明归档，渲染时行与行直接相接、不另留间隙。只描述
 * 结构（参数 id、级别、分组、显示条件），不持有状态、不依赖 Compose。格如何呈现由
 * ReaderTypographyRows 按 [ReaderTypographyItem] 逐项接线，不做通用动态
 * 表单；新增参数时在 [ReaderTypographyItem] 加成员、归入某页的某一行（格
 * 组件的 `when` 对枚举穷尽，漏一处不过编译）。
 *
 * 标签约定：区名由一级页签给出，格标签不带区名前缀且不超过四字。
 */

/** 一级分类；一级导航顺序即声明序。 */
internal enum class ReaderTypographySection(val label: String) {
    BODY("正文"),
    TITLE("标题"),
    HEADER("页眉"),
    FOOTER("页脚"),
}

/** 配置页级别：同一区内基础页在前、高级页在后。 */
internal enum class ReaderTypographyLevel { BASIC, ADVANCED }

/** 弹框内的二级配置界面（不进页签；进入后标题行换成「‹ 返回 + 界面名」）。 */
internal enum class ReaderTypographySubPage(val title: String) {
    UNDERLINE("下划线"),
}

/** 格类型：格组件按「类型 + 行项」分派专用实现。 */
internal enum class ReaderRowType {
    /** 整型档位数值（弹框内为紧凑步进；宽度不足时标签在上）。 */
    SLIDER,

    /** 浮点参数按固定步进映射为整型档位的数值（字距、次行缩放）。 */
    STEP_SLIDER,

    /** 裸数值格：标签由行左侧承担，单行 48dp、占右半。 */
    BARE_SLIDER,

    /** 开关（两段：关 / 开）。 */
    TOGGLE,

    /** 互斥分段选项（下标即取值）。 */
    CHOICE,

    /** 下划线：无 / 实线 / 虚线（同时驱动总开关与虚线开关两个参数）。 */
    UNDERLINE_STYLE,

    /** 下划线配置入口：跳转格，进入下划线二级配置界面（样式与子项都在里面）。 */
    UNDERLINE_ENTRY,

    /**
     * 正文字体：系统默认 / 系统衬线 / 系统等宽 / 自定义四段。前三个是系统
     * 预设，选中即写入；「自定义」跳转完整的字体设置页选字体文件。
     */
    BODY_FONT,

    /** 字重：细体 / 常规 / 粗体 / 自定义四段；自定义时其下出现滑条格。 */
    WEIGHT,

    /** 标题字号：随正文一致 / 自定义两段；自定义时其下出现滑条格。 */
    TITLE_SIZE,

    /**
     * 标题、页眉、页脚字体：跟随正文 / 自定义两段。「跟随正文」选中即写入；
     * 「自定义」跳转完整的字体设置页选字体文件。
     */
    FONT_INHERIT,

    /** 简繁转换（非目录参数，宿主能力位门控）。 */
    CHINESE_CONVERTER,

    /**
     * 高亮规则：跳转格，进入墨水屏自有的规则管理页（列表、启停、排序、
     * 增删改、预设与导入导出）。规则本体由宿主排版引擎分页时消费，不是
     * 排版参数；宿主不提供规则数据端口时整格不出现。
     */
    HIGHLIGHT_RULES,

    /** 文本参数（标题分段判断符 / 正则）：点击打开录入弹框。 */
    TEXT,

    /**
     * 页眉 / 页脚槽位内容类型：点击打开弹框内的选项列表。选「自定义」时
     * 经 [ReaderTypographyItem.templateParamId] 对应的模板参数打开录入框
     * （宿主声明了该参数才有）。
     */
    CONTENT_CHOICE,
}

/** 字重三档预设的协议取值（细体 2 / 常规 0 / 粗体 1）；之外的值是自定义。 */
internal val WEIGHT_PRESET_VALUES = 0..2

/** 字重三预设（协议取值 → 文案），呈现顺序即声明序。 */
internal val WEIGHT_PRESETS = listOf(2 to "细体", 0 to "常规", 1 to "粗体")

/** 正文字体格的四段文案，顺序与 [BODY_FONT_PRESETS] 对应。 */
internal val BODY_FONT_OPTIONS = listOf("系统默认", "系统衬线", "系统等宽", "自定义")

/** 正文字体选择 → 四段按钮下标（系统默认 / 系统衬线 / 系统等宽 / 自定义）。 */
internal fun bodyFontOptionIndex(selection: ReaderFontSelection?): Int = when (selection) {
    ReaderFontSelection.Serif -> 1
    ReaderFontSelection.Mono -> 2
    is ReaderFontSelection.File -> 3
    else -> 0
}

/** 跟随类字体格的选项文案。 */
internal val INHERIT_FONT_OPTIONS = listOf("跟随正文", "自定义")

/** 下划线样式选项。 */
internal val UNDERLINE_STYLE_OPTIONS = listOf("无", "实线", "虚线")

/** 标题位置选项。 */
internal val TITLE_MODE_OPTIONS = listOf("居左", "居中", "隐藏")

/** 标题分段模式选项。 */
internal val TITLE_SEGMENT_MODE_OPTIONS = listOf("关闭", "按位置", "按符号", "按正则")

/** 页眉显示模式选项。 */
internal val HEADER_MODE_OPTIONS = listOf("随状态栏", "显示", "隐藏")

/** 页脚显隐选项：与页眉的「显示 / 隐藏」顺序一致。 */
internal val FOOTER_VISIBILITY_OPTIONS = listOf("显示", "隐藏")

/** 简繁转换选项。 */
internal val CHINESE_CONVERTER_OPTIONS = listOf("关闭", "繁转简", "简转繁")

/**
 * 行项显隐所依据的状态：样式快照、标题字号跟随位、目录（参数声明成
 * 预设档 / 锁定值时没有自定义滑条），以及宿主是否提供高亮规则的数据端口。
 */
internal class ReaderTypographyView(
    val style: ReaderTextStyle,
    val titleSizeFollowBody: Boolean,
    val catalog: ReaderStyleCatalog,
    /** 宿主是否提供高亮规则的数据端口；false = 旧宿主，不出现「高亮规则」格。 */
    val highlightRulesSupported: Boolean = false,
) {
    /** 字重是否处于自定义档（有值且不在三档预设里）。 */
    fun isCustomWeight(value: Int?): Boolean = value != null && value !in WEIGHT_PRESET_VALUES

    /** 字重参数是否有自定义滑条：声明成预设档或锁定值的宿主没有。 */
    fun weightAllowsCustom(id: String): Boolean = when (catalog.find(id)) {
        is ReaderStyleParam.Presets, is ReaderStyleParam.Locked -> false
        else -> true
    }

    /** 标题字号是否有自定义滑条：只有连续档参数才有。 */
    fun titleSizeAllowsCustom(): Boolean = catalog.find(Ids.TITLE_SIZE) is ReaderStyleParam.Stepped
}

/**
 * 行项。枚举成员即全部可呈现的格。
 *
 * [paramIds] 是该格依赖的目录参数——任一未声明或不可用即整格隐藏，空表示
 * 不依赖目录；[visibleWhen] 是随当前取值的条件显示。契约目录协商参数由
 * 完整性测试对账：每个 id 必须至少被一格引用（槽位内容格另经
 * [ReaderTypographyItem.templateParamId] 软引用模板参数——未声明只是不出
 * 录入框，内容格照常呈现）。
 */
internal enum class ReaderTypographyItem(
    val label: String,
    val type: ReaderRowType,
    val paramIds: List<String>,
    val visibleWhen: (ReaderTypographyView) -> Boolean = { true },
) {
    // ---- 正文 ----
    BODY_SIZE("字号", ReaderRowType.SLIDER, listOf(Ids.BODY_SIZE)),
    BODY_FONT("字体", ReaderRowType.BODY_FONT, listOf(Ids.BODY_FONT)),
    BODY_WEIGHT("字重", ReaderRowType.WEIGHT, listOf(Ids.BODY_WEIGHT)),
    // 自定义字重滑条：字重不在三档预设里时出现。不带头（不重复「字重」
    // 标题）、占右半的裸滑条（2026-12-28 真机反馈：完整一行太占地方）
    BODY_WEIGHT_CUSTOM("字重", ReaderRowType.BARE_SLIDER, listOf(Ids.BODY_WEIGHT),
        visibleWhen = { v -> v.weightAllowsCustom(Ids.BODY_WEIGHT) && v.isCustomWeight(v.style.bodyWeight) }),
    BODY_ITALIC("斜体", ReaderRowType.TOGGLE, listOf(Ids.BODY_ITALIC)),
    BODY_PADDING_TOP("上边距", ReaderRowType.SLIDER, listOf(Ids.BODY_PADDING_TOP)),
    BODY_PADDING_BOTTOM("下边距", ReaderRowType.SLIDER, listOf(Ids.BODY_PADDING_BOTTOM)),
    BODY_PADDING_LEFT("左边距", ReaderRowType.SLIDER, listOf(Ids.BODY_PADDING_LEFT)),
    BODY_PADDING_RIGHT("右边距", ReaderRowType.SLIDER, listOf(Ids.BODY_PADDING_RIGHT)),
    BODY_LINE_SPACING("行距", ReaderRowType.SLIDER, listOf(Ids.BODY_LINE_SPACING)),
    BODY_PARAGRAPH_SPACING("段距", ReaderRowType.SLIDER, listOf(Ids.BODY_PARAGRAPH_SPACING)),
    BODY_INDENT("缩进", ReaderRowType.SLIDER, listOf(Ids.BODY_INDENT)),
    BODY_LETTER_SPACING("字距", ReaderRowType.STEP_SLIDER, listOf(Ids.BODY_LETTER_SPACING)),
    // 两端对齐、底部对齐是宿主全局阅读设置，不随书
    BODY_ALIGNMENT("两端对齐", ReaderRowType.TOGGLE, listOf(Ids.BODY_FULL_JUSTIFY)),
    BODY_BOTTOM_JUSTIFY("底部对齐", ReaderRowType.TOGGLE, listOf(Ids.BODY_BOTTOM_JUSTIFY)),
    CHINESE_CONVERTER("简繁转换", ReaderRowType.CHINESE_CONVERTER, emptyList()),
    UNDERLINE_STYLE(
        "下划线", ReaderRowType.UNDERLINE_STYLE,
        listOf(Ids.BODY_UNDERLINE, Ids.BODY_UNDERLINE_DASHED),
    ),
    // 正文高级的下划线入口：跳转格，打开下划线二级配置界面
    UNDERLINE_ENTRY(
        "下划线", ReaderRowType.UNDERLINE_ENTRY,
        listOf(Ids.BODY_UNDERLINE, Ids.BODY_UNDERLINE_DASHED),
    ),
    // 下划线子项仅在下划线开启时显示，虚线两项仅虚线时显示
    UNDERLINE_WIDTH("线宽", ReaderRowType.SLIDER, listOf(Ids.BODY_UNDERLINE_WIDTH),
        visibleWhen = { it.style.bodyUnderline == true }),
    UNDERLINE_OFFSET("线字间距", ReaderRowType.SLIDER, listOf(Ids.BODY_UNDERLINE_OFFSET),
        visibleWhen = { it.style.bodyUnderline == true }),
    UNDERLINE_EXTEND("撑满整行", ReaderRowType.TOGGLE, listOf(Ids.BODY_UNDERLINE_EXTEND),
        visibleWhen = { it.style.bodyUnderline == true }),
    UNDERLINE_DASH_ON("虚线长度", ReaderRowType.SLIDER, listOf(Ids.BODY_UNDERLINE_DASH_ON),
        visibleWhen = { it.style.bodyUnderline == true && it.style.bodyUnderlineDashed == true }),
    UNDERLINE_DASH_OFF("虚线间隔", ReaderRowType.SLIDER, listOf(Ids.BODY_UNDERLINE_DASH_OFF),
        visibleWhen = { it.style.bodyUnderline == true && it.style.bodyUnderlineDashed == true }),
    // 规则不是排版参数，不依赖目录；宿主没有规则数据端口（旧宿主）时不出
    HIGHLIGHT_RULES("高亮规则", ReaderRowType.HIGHLIGHT_RULES, emptyList(),
        visibleWhen = { it.highlightRulesSupported }),

    // ---- 标题 ----
    TITLE_SIZE("字号", ReaderRowType.TITLE_SIZE, listOf(Ids.TITLE_SIZE)),
    // 标题字号 / 字重的自定义滑条：裸滑条单行（左侧留空、滑条在右半）
    TITLE_SIZE_CUSTOM("字号", ReaderRowType.BARE_SLIDER, listOf(Ids.TITLE_SIZE),
        visibleWhen = { v -> !v.titleSizeFollowBody && v.titleSizeAllowsCustom() }),
    TITLE_FONT("字体", ReaderRowType.FONT_INHERIT, listOf(Ids.TITLE_FONT)),
    TITLE_WEIGHT("字重", ReaderRowType.WEIGHT, listOf(Ids.TITLE_WEIGHT)),
    TITLE_WEIGHT_CUSTOM("字重", ReaderRowType.BARE_SLIDER, listOf(Ids.TITLE_WEIGHT),
        visibleWhen = { v -> v.weightAllowsCustom(Ids.TITLE_WEIGHT) && v.isCustomWeight(v.style.titleWeight) }),
    TITLE_MODE("位置", ReaderRowType.CHOICE, listOf(Ids.TITLE_MODE)),
    TITLE_TOP_SPACING("上边距", ReaderRowType.SLIDER, listOf(Ids.TITLE_TOP_SPACING)),
    TITLE_BOTTOM_SPACING("下边距", ReaderRowType.SLIDER, listOf(Ids.TITLE_BOTTOM_SPACING)),
    TITLE_SEGMENT_MODE("分段模式", ReaderRowType.CHOICE, listOf(Ids.TITLE_SEGMENT_MODE)),
    TITLE_SEGMENT_DISTANCE("分段位置", ReaderRowType.SLIDER, listOf(Ids.TITLE_SEGMENT_DISTANCE),
        visibleWhen = { it.style.titleSegmentMode == 1 }),
    // 分段判断符：按符号 / 按正则两种模式下呈现（格标签随模式为「分段符」或「正则」）
    TITLE_SEGMENT_DELIMITER("分段符", ReaderRowType.TEXT, listOf(Ids.TITLE_SEGMENT_DELIMITER),
        visibleWhen = { it.style.titleSegmentMode == 2 || it.style.titleSegmentMode == 3 }),
    TITLE_LINE_SPACING("行距", ReaderRowType.SLIDER, listOf(Ids.TITLE_LINE_SPACING)),
    TITLE_SEGMENT_SCALE("次行缩放", ReaderRowType.STEP_SLIDER, listOf(Ids.TITLE_SEGMENT_SCALE)),
    TITLE_SEGMENT_SPACING("主次间距", ReaderRowType.SLIDER, listOf(Ids.TITLE_SEGMENT_SPACING)),

    // ---- 页眉 ----
    HEADER_MODE("显示", ReaderRowType.CHOICE, listOf(Ids.HEADER_MODE)),
    HEADER_LEFT_CONTENT("左侧", ReaderRowType.CONTENT_CHOICE, listOf(Ids.HEADER_LEFT_CONTENT)),
    HEADER_MIDDLE_CONTENT("中间", ReaderRowType.CONTENT_CHOICE, listOf(Ids.HEADER_MIDDLE_CONTENT)),
    HEADER_RIGHT_CONTENT("右侧", ReaderRowType.CONTENT_CHOICE, listOf(Ids.HEADER_RIGHT_CONTENT)),
    HEADER_FONT("字体", ReaderRowType.FONT_INHERIT, listOf(Ids.HEADER_FONT)),
    HEADER_SIZE("字号", ReaderRowType.SLIDER, listOf(Ids.HEADER_SIZE)),
    HEADER_DIVIDER("分割线", ReaderRowType.TOGGLE, listOf(Ids.HEADER_DIVIDER)),
    HEADER_PADDING_TOP("上边距", ReaderRowType.SLIDER, listOf(Ids.HEADER_PADDING_TOP)),
    HEADER_PADDING_BOTTOM("下边距", ReaderRowType.SLIDER, listOf(Ids.HEADER_PADDING_BOTTOM)),
    HEADER_PADDING_LEFT("左边距", ReaderRowType.SLIDER, listOf(Ids.HEADER_PADDING_LEFT)),
    HEADER_PADDING_RIGHT("右边距", ReaderRowType.SLIDER, listOf(Ids.HEADER_PADDING_RIGHT)),

    // ---- 页脚 ----
    FOOTER_VISIBILITY("显示", ReaderRowType.CHOICE, listOf(Ids.FOOTER_VISIBILITY)),
    FOOTER_LEFT_CONTENT("左侧", ReaderRowType.CONTENT_CHOICE, listOf(Ids.FOOTER_LEFT_CONTENT)),
    FOOTER_MIDDLE_CONTENT("中间", ReaderRowType.CONTENT_CHOICE, listOf(Ids.FOOTER_MIDDLE_CONTENT)),
    FOOTER_RIGHT_CONTENT("右侧", ReaderRowType.CONTENT_CHOICE, listOf(Ids.FOOTER_RIGHT_CONTENT)),
    FOOTER_FOLLOW_HEADER("跟随页眉", ReaderRowType.TOGGLE, listOf(Ids.FOOTER_FOLLOW_HEADER)),
    // 页脚字体、字号仅在关闭「跟随页眉」时独立生效，才出现
    FOOTER_FONT("字体", ReaderRowType.FONT_INHERIT, listOf(Ids.FOOTER_FONT),
        visibleWhen = { it.style.footerFollowHeader == false }),
    FOOTER_SIZE("字号", ReaderRowType.SLIDER, listOf(Ids.FOOTER_SIZE),
        visibleWhen = { it.style.footerFollowHeader == false }),
    FOOTER_DIVIDER("分割线", ReaderRowType.TOGGLE, listOf(Ids.FOOTER_DIVIDER)),
    FOOTER_PADDING_TOP("上边距", ReaderRowType.SLIDER, listOf(Ids.FOOTER_PADDING_TOP)),
    FOOTER_PADDING_BOTTOM("下边距", ReaderRowType.SLIDER, listOf(Ids.FOOTER_PADDING_BOTTOM)),
    FOOTER_PADDING_LEFT("左边距", ReaderRowType.SLIDER, listOf(Ids.FOOTER_PADDING_LEFT)),
    FOOTER_PADDING_RIGHT("右边距", ReaderRowType.SLIDER, listOf(Ids.FOOTER_PADDING_RIGHT)),
    ;

    /**
     * 与本格同属一栏（页眉或页脚）的其它槽位内容格。宿主对同一内容类型只
     * 渲染第一个槽，选项列表据此把已被同栏其它槽选中的类型置灰。
     */
    fun siblingContentItems(): List<ReaderTypographyItem> = when (this) {
        HEADER_LEFT_CONTENT, HEADER_MIDDLE_CONTENT, HEADER_RIGHT_CONTENT ->
            listOf(HEADER_LEFT_CONTENT, HEADER_MIDDLE_CONTENT, HEADER_RIGHT_CONTENT) - this
        FOOTER_LEFT_CONTENT, FOOTER_MIDDLE_CONTENT, FOOTER_RIGHT_CONTENT ->
            listOf(FOOTER_LEFT_CONTENT, FOOTER_MIDDLE_CONTENT, FOOTER_RIGHT_CONTENT) - this
        else -> emptyList()
    }
}

/** 字体格所属的区域（跳转字体设置页时分流写入）。 */
internal val ReaderTypographyItem.fontArea: ReaderFontArea
    get() = when (this) {
        BODY_FONT -> ReaderFontArea.BODY
        TITLE_FONT -> ReaderFontArea.TITLE
        HEADER_FONT -> ReaderFontArea.HEADER
        else -> ReaderFontArea.FOOTER
    }

/** 槽位内容格对应的选项列表标题（二级导航行「‹ 返回」右侧）。 */
internal val ReaderTypographyItem.pickTitle: String
    get() = "${label}内容"

/** 滑条族：带轨的格——允许两两并排；单滑条行的标题由行左侧承担（可空）。 */
internal val ReaderRowType.isSliderFamily: Boolean
    get() = this == ReaderRowType.SLIDER || this == ReaderRowType.STEP_SLIDER || this == ReaderRowType.BARE_SLIDER

/** 数值格的当前值、档位与文案（格组件和弹框宽度估算共用同一口径）。 */
internal data class ReaderNumberSpec(
    val value: Int,
    val valueRange: IntRange,
    val valueLabel: (Int) -> String,
)

/** 分段格的选项文案；非分段格（或锁定态不呈现分段）返回 null。 */
internal fun ReaderTypographyItem.choiceOptions(view: ReaderTypographyView): List<String>? {
    val catalog = view.catalog
    return when (this) {
        BODY_FONT -> BODY_FONT_OPTIONS
        BODY_WEIGHT -> when (catalog.find(Ids.BODY_WEIGHT)) {
            is ReaderStyleParam.Locked -> null
            else -> WEIGHT_PRESETS.map { it.second } +
                if (view.weightAllowsCustom(Ids.BODY_WEIGHT)) listOf("自定义") else emptyList()
        }
        UNDERLINE_STYLE -> UNDERLINE_STYLE_OPTIONS
        TITLE_SIZE -> when (val param = catalog.find(Ids.TITLE_SIZE)) {
            is ReaderStyleParam.Locked -> null
            is ReaderStyleParam.Stepped -> if (param.available) listOf("随正文一致", "自定义") else null
            else -> null
        }
        TITLE_FONT, HEADER_FONT, FOOTER_FONT -> INHERIT_FONT_OPTIONS
        TITLE_WEIGHT -> when (catalog.find(Ids.TITLE_WEIGHT)) {
            is ReaderStyleParam.Locked -> null
            else -> WEIGHT_PRESETS.map { it.second } +
                if (view.weightAllowsCustom(Ids.TITLE_WEIGHT)) listOf("自定义") else emptyList()
        }
        TITLE_MODE -> TITLE_MODE_OPTIONS
        TITLE_SEGMENT_MODE -> TITLE_SEGMENT_MODE_OPTIONS
        HEADER_MODE -> HEADER_MODE_OPTIONS
        FOOTER_VISIBILITY -> FOOTER_VISIBILITY_OPTIONS
        CHINESE_CONVERTER -> CHINESE_CONVERTER_OPTIONS
        else -> null
    }
}

/** 字体格的当前字体选择；非字体格返回 null。 */
internal fun ReaderTypographyItem.fontSelection(style: ReaderTextStyle): ReaderFontSelection? =
    when (this) {
        BODY_FONT -> style.bodyFont
        TITLE_FONT -> style.titleFont
        HEADER_FONT -> style.headerFont
        FOOTER_FONT -> style.footerFont
        else -> null
    }

/**
 * 数值格的当前值、档位与显示文案。目录约束与默认值口径承接自原格组件，
 * 布局估算与格渲染共用这一份，避免两处各算一套档位。
 */
internal fun ReaderTypographyItem.numberSpec(view: ReaderTypographyView): ReaderNumberSpec? {
    val style = view.style
    val catalog = view.catalog

    fun intSpec(id: String, value: Int, label: (Int) -> String = { "$it" }): ReaderNumberSpec {
        val range = catalog.intRange(id)
        return ReaderNumberSpec(value.coerceIn(range), range, label)
    }

    fun steppedSpec(
        id: String,
        step: Float,
        rawIndex: Int,
        label: (Int) -> String,
    ): ReaderNumberSpec {
        val range = catalog.floatStepIndexRange(id, step)
        return ReaderNumberSpec(rawIndex.coerceIn(range), range, label)
    }

    return when (this) {
        BODY_SIZE -> intSpec(Ids.BODY_SIZE, style.textSize)
        BODY_WEIGHT_CUSTOM -> intSpec(Ids.BODY_WEIGHT, style.bodyWeight ?: 400)
        BODY_LINE_SPACING -> intSpec(Ids.BODY_LINE_SPACING, style.lineSpacing) { "%.1f倍".format(it / 10f) }
        BODY_PARAGRAPH_SPACING -> intSpec(Ids.BODY_PARAGRAPH_SPACING, style.paragraphSpacing) {
            "%.1f行".format(it / 10f)
        }
        BODY_INDENT -> intSpec(Ids.BODY_INDENT, style.indentChars) { "${it}字" }
        BODY_LETTER_SPACING -> steppedSpec(
            Ids.BODY_LETTER_SPACING,
            LETTER_SPACING_STEP,
            (style.letterSpacing / LETTER_SPACING_STEP).roundToInt(),
        ) { "%.2f".format(it * LETTER_SPACING_STEP) }
        BODY_PADDING_TOP -> intSpec(Ids.BODY_PADDING_TOP, style.paddingTop)
        BODY_PADDING_BOTTOM -> intSpec(Ids.BODY_PADDING_BOTTOM, style.paddingBottom)
        BODY_PADDING_LEFT -> intSpec(Ids.BODY_PADDING_LEFT, style.paddingLeft)
        BODY_PADDING_RIGHT -> intSpec(Ids.BODY_PADDING_RIGHT, style.paddingRight)
        UNDERLINE_WIDTH -> intSpec(
            Ids.BODY_UNDERLINE_WIDTH,
            style.bodyUnderlineWidth ?: catalog.defaultInt(Ids.BODY_UNDERLINE_WIDTH),
        )
        UNDERLINE_OFFSET -> intSpec(
            Ids.BODY_UNDERLINE_OFFSET,
            style.bodyUnderlineOffset ?: catalog.defaultInt(Ids.BODY_UNDERLINE_OFFSET),
        )
        UNDERLINE_DASH_ON -> intSpec(
            Ids.BODY_UNDERLINE_DASH_ON,
            (style.bodyUnderlineDashOn ?: catalog.defaultFloat(Ids.BODY_UNDERLINE_DASH_ON) ?: 6f).roundToInt(),
        )
        UNDERLINE_DASH_OFF -> intSpec(
            Ids.BODY_UNDERLINE_DASH_OFF,
            (style.bodyUnderlineDashOff ?: catalog.defaultFloat(Ids.BODY_UNDERLINE_DASH_OFF) ?: 6f).roundToInt(),
        )
        TITLE_SIZE_CUSTOM -> intSpec(Ids.TITLE_SIZE, style.titleSize ?: catalog.defaultInt(Ids.TITLE_SIZE))
        TITLE_WEIGHT_CUSTOM -> intSpec(Ids.TITLE_WEIGHT, style.titleWeight ?: 400)
        TITLE_TOP_SPACING -> intSpec(
            Ids.TITLE_TOP_SPACING,
            style.titleTopSpacing ?: catalog.defaultInt(Ids.TITLE_TOP_SPACING),
        )
        TITLE_BOTTOM_SPACING -> intSpec(
            Ids.TITLE_BOTTOM_SPACING,
            style.titleBottomSpacing ?: catalog.defaultInt(Ids.TITLE_BOTTOM_SPACING),
        )
        TITLE_SEGMENT_DISTANCE -> intSpec(
            Ids.TITLE_SEGMENT_DISTANCE,
            style.titleSegmentDistance ?: catalog.defaultInt(Ids.TITLE_SEGMENT_DISTANCE),
        ) { "第${it}字" }
        TITLE_LINE_SPACING -> intSpec(
            Ids.TITLE_LINE_SPACING,
            style.titleLineSpacing ?: catalog.defaultInt(Ids.TITLE_LINE_SPACING),
        ) { "%.1f倍".format(it / 10f) }
        TITLE_SEGMENT_SCALE -> steppedSpec(
            Ids.TITLE_SEGMENT_SCALE,
            SEGMENT_SCALE_STEP,
            ((style.titleSegmentScale ?: 1f) / SEGMENT_SCALE_STEP).roundToInt(),
        ) { "%.1f倍".format(it * SEGMENT_SCALE_STEP) }
        TITLE_SEGMENT_SPACING -> intSpec(
            Ids.TITLE_SEGMENT_SPACING,
            style.titleSegmentSpacing ?: catalog.defaultInt(Ids.TITLE_SEGMENT_SPACING),
        ) { "%.1f倍".format(it / 10f) }
        HEADER_SIZE -> intSpec(Ids.HEADER_SIZE, style.headerSize ?: catalog.defaultInt(Ids.HEADER_SIZE))
        HEADER_PADDING_TOP -> intSpec(Ids.HEADER_PADDING_TOP, style.headerPaddingTop)
        HEADER_PADDING_BOTTOM -> intSpec(Ids.HEADER_PADDING_BOTTOM, style.headerPaddingBottom)
        HEADER_PADDING_LEFT -> intSpec(Ids.HEADER_PADDING_LEFT, style.headerPaddingLeft)
        HEADER_PADDING_RIGHT -> intSpec(Ids.HEADER_PADDING_RIGHT, style.headerPaddingRight)
        FOOTER_SIZE -> intSpec(Ids.FOOTER_SIZE, style.footerSize ?: catalog.defaultInt(Ids.FOOTER_SIZE))
        FOOTER_PADDING_TOP -> intSpec(Ids.FOOTER_PADDING_TOP, style.footerPaddingTop)
        FOOTER_PADDING_BOTTOM -> intSpec(Ids.FOOTER_PADDING_BOTTOM, style.footerPaddingBottom)
        FOOTER_PADDING_LEFT -> intSpec(Ids.FOOTER_PADDING_LEFT, style.footerPaddingLeft)
        FOOTER_PADDING_RIGHT -> intSpec(Ids.FOOTER_PADDING_RIGHT, style.footerPaddingRight)
        else -> null
    }
}

/**
 * 行：滑条格可以两格并排一行（等分）；其余格一格通栏。单滑条行（`lone`，
 * `columns` = 2）是标题在左半（可空）、滑条在右半的特殊形态，见
 * [ReaderTypographyCellRow]。
 */
internal data class ReaderTypographyRow(
    val items: List<ReaderTypographyItem>,
    /** 等分的列数；不小于格数，大于格数时余下的列留空。 */
    val columns: Int = items.size,
) {
    init {
        require(columns >= items.size && items.isNotEmpty()) { "行列数不小于格数，且不能为空" }
        // 并排的格之间没有边界，只有带滑轨的滑条格能分得清
        require(items.size == 1 || items.all { it.type == ReaderRowType.SLIDER || it.type == ReaderRowType.STEP_SLIDER }) {
            "只有滑条格可以并排：${items.map { it.name }}"
        }
    }
}

/**
 * 逻辑页：同一区内按用途组织的一组行。行再分成若干组，只用于声明层归档；
 * 渲染时行与行直接相接，不再按组另留间隙（2026-12-28 真机反馈：组间隙只在
 * 相邻单行格之间显现为更大的间隔，各 tab 的间距显得不一致）。
 */
internal class ReaderTypographyPage(
    val id: String,
    val section: ReaderTypographySection,
        /** 二级导航用的两字短名；区内只有一页时不出现。 */
    val shortTitle: String,
    val level: ReaderTypographyLevel,
    val groups: List<List<ReaderTypographyRow>>,
) {
    val rows: List<ReaderTypographyRow> = groups.flatten()

    /** 页内全部格，按行序。 */
    val items: List<ReaderTypographyItem> get() = rows.flatMap { it.items }
}

/**
 * 首层面板的项（有序成行）：最常调的四个数值参数（字距不常用，留在弹框里）。
 *
 * 「更多排版设置」是完整能力面板：这里的项在弹框页面总表里同样显示，两边
 * 重复展示、互不去重。本清单只决定首层面板显示哪些快捷项；完整性测试保证
 * 每个行项都归了页。
 */
internal object ReaderQuickTypography {
    val rows: List<ReaderTypographyRow> = listOf(
        lone(BODY_SIZE),
        lone(BODY_INDENT),
        lone(BODY_LINE_SPACING),
        lone(BODY_PARAGRAPH_SPACING),
    )

    val items: Set<ReaderTypographyItem> = rows.flatMap { it.items }.toSet()
}

/** 弹框页面总表（设计 §4.1）。 */
internal object ReaderTypographyPages {

    val pages: List<ReaderTypographyPage> = listOf(
        // 外观：字体 → 字重 → [字重微调] | 字号 · 缩进 → 行距 · 段距 | 留白。
        // 字体与字重置顶（2026-12-28 真机反馈）
        page(
            "body.appearance", BODY, "外观", BASIC,
            listOf(
                row(BODY_FONT),
                row(BODY_WEIGHT),
                lone(BODY_WEIGHT_CUSTOM),
            ),
            listOf(
                row(BODY_SIZE, BODY_INDENT),
                row(BODY_LINE_SPACING, BODY_PARAGRAPH_SPACING),
            ),
            listOf(
                row(BODY_PADDING_TOP, BODY_PADDING_BOTTOM),
                row(BODY_PADDING_LEFT, BODY_PADDING_RIGHT),
            ),
        ),
        // 高级排版：对齐与转换 → 字距 → 斜体 | 下划线 › | 高亮规则。字距与
        // 斜体是正文文字样式（2026-12-28 自外观页挪入）；下划线样式与子项
        // 收进二级配置界面（入口为跳转格，不再把下划线族摊在本页）
        page(
            "body.advanced", BODY, "高级", ADVANCED,
            listOf(
                row(BODY_ALIGNMENT),
                row(BODY_BOTTOM_JUSTIFY),
                row(CHINESE_CONVERTER),
                // 字距是单滑条：字距在左、滑条在右半（2026-12-28 同单滑条行口径）
                lone(BODY_LETTER_SPACING),
                row(BODY_ITALIC),
            ),
            listOf(
                row(UNDERLINE_ENTRY),
            ),
            listOf(
                row(HIGHLIGHT_RULES),
            ),
        ),
        // 标题外观：字号 → 字体 → 字重 → 位置 | 留白；分段与多行是专业参数，归高级页
        page(
            "title.appearance", TITLE, "外观", BASIC,
            listOf(
                row(TITLE_SIZE),
                lone(TITLE_SIZE_CUSTOM),
                row(TITLE_FONT),
                row(TITLE_WEIGHT),
                lone(TITLE_WEIGHT_CUSTOM),
                row(TITLE_MODE),
            ),
            listOf(row(TITLE_TOP_SPACING, TITLE_BOTTOM_SPACING)),
        ),
        // 高级设置：分段 | 多行
        page(
            "title.advanced", TITLE, "高级", ADVANCED,
            listOf(
                row(TITLE_SEGMENT_MODE),
                row(TITLE_SEGMENT_DISTANCE),
                row(TITLE_SEGMENT_DELIMITER),
                // 主次间距属于分段设置，排在分段模式 / 位置 / 判断符之后（第二行）
                lone(TITLE_SEGMENT_SPACING),
            ),
            listOf(
                // 四字标签并排时在两列宽里必然折行；主次间距、行距、次行缩放
                // 改为三个各自单行的数值格（2026-12-29 手机反馈）
                lone(TITLE_LINE_SPACING),
                lone(TITLE_SEGMENT_SCALE),
            ),
        ),
        // 页眉：外观（显示 / 样式，边距在底部）与信息（左中右内容槽位）。
        // 左中右原在外观页、边距原在「布局」页（2026-12-28 归并，布局页撤销）
        page(
            "header.appearance", HEADER, "外观", BASIC,
            listOf(
                row(HEADER_MODE),
            ),
            listOf(
                row(HEADER_FONT),
                lone(HEADER_SIZE),
                row(HEADER_DIVIDER),
            ),
            listOf(
                row(HEADER_PADDING_TOP, HEADER_PADDING_BOTTOM),
                row(HEADER_PADDING_LEFT, HEADER_PADDING_RIGHT),
            ),
        ),
        page(
            "header.info", HEADER, "信息", ADVANCED,
            listOf(
                row(HEADER_LEFT_CONTENT),
                row(HEADER_MIDDLE_CONTENT),
                row(HEADER_RIGHT_CONTENT),
            ),
        ),
        page(
            "footer.appearance", FOOTER, "外观", BASIC,
            listOf(
                row(FOOTER_VISIBILITY),
                row(FOOTER_FOLLOW_HEADER),
            ),
            listOf(
                row(FOOTER_FONT),
                lone(FOOTER_SIZE),
                row(FOOTER_DIVIDER),
            ),
            listOf(
                row(FOOTER_PADDING_TOP, FOOTER_PADDING_BOTTOM),
                row(FOOTER_PADDING_LEFT, FOOTER_PADDING_RIGHT),
            ),
        ),
        page(
            "footer.info", FOOTER, "信息", ADVANCED,
            listOf(
                row(FOOTER_LEFT_CONTENT),
                row(FOOTER_MIDDLE_CONTENT),
                row(FOOTER_RIGHT_CONTENT),
            ),
        ),
    )

    /** 某区的页（按总表顺序）。 */
    fun of(section: ReaderTypographySection): List<ReaderTypographyPage> =
        pages.filter { it.section == section }

    /** 按 id 取页；id 来自 [pages] 本身，不存在即编程错误。 */
    fun page(id: String): ReaderTypographyPage = pages.first { it.id == id }

    /** 正文高级的二级配置界面：下划线（样式与全部子项；滑条为单行滑条）。 */
    val underlineSubPage: ReaderTypographyPage = page(
        "body.underline", BODY, "下划线", ADVANCED,
        listOf(row(UNDERLINE_STYLE)),
        listOf(row(UNDERLINE_EXTEND)),
        listOf(
            lone(UNDERLINE_WIDTH),
            lone(UNDERLINE_OFFSET),
            lone(UNDERLINE_DASH_ON),
            lone(UNDERLINE_DASH_OFF),
        ),
    )

    private fun page(
        id: String,
        section: ReaderTypographySection,
        shortTitle: String,
        level: ReaderTypographyLevel,
        vararg groups: List<ReaderTypographyRow>,
    ) = ReaderTypographyPage(id, section, shortTitle, level, groups.toList())
}

private fun row(vararg items: ReaderTypographyItem) = ReaderTypographyRow(items.toList())

/** 单滑条行：标题在左半（可空，裸滑条即空），滑条占右半。 */
private fun lone(item: ReaderTypographyItem) = ReaderTypographyRow(listOf(item), columns = 2)

// ---- 可用性折叠 ----

/** 格所依赖的目录参数全部已声明且可用。 */
internal fun ReaderTypographyItem.isAvailable(catalog: ReaderStyleCatalog): Boolean =
    paramIds.all { catalog.available(it) }

/** 格当前是否可见：目录可用 × 条件显示；简繁转换另受宿主能力位门控。 */
internal fun ReaderTypographyItem.isVisible(
    view: ReaderTypographyView,
    chineseConverterSupported: Boolean,
): Boolean = (this != ReaderTypographyItem.CHINESE_CONVERTER || chineseConverterSupported) &&
    visibleWhen(view) &&
    isAvailable(view.catalog)

/**
 * 一组行里当前可见的行：不可用、条件不满足的格直接去掉，一行不剩则整行
 * 不出现；去掉一部分时余下的格重新成行。
 */
internal fun visibleReaderTypographyRows(
    rows: List<ReaderTypographyRow>,
    view: ReaderTypographyView,
    chineseConverterSupported: Boolean,
): List<ReaderTypographyRow> = rows.mapNotNull { row ->
    val cells = row.items.filter { it.isVisible(view, chineseConverterSupported) }
    when {
        cells.isEmpty() -> null
        cells.size == row.items.size -> row
        else -> ReaderTypographyRow(cells, row.columns)
    }
}

/** 首层面板当前可见的行。 */
internal fun quickTypographyRows(
    view: ReaderTypographyView,
    chineseConverterSupported: Boolean,
): List<ReaderTypographyRow> =
    visibleReaderTypographyRows(ReaderQuickTypography.rows, view, chineseConverterSupported)

/**
 * 页内当前可见的行：目录可用性 × 条件显示过滤。弹框是完整能力面板，与首层
 * 面板重复展示同样项、不去重。
 */
internal fun ReaderTypographyPage.visibleRows(
    view: ReaderTypographyView,
    chineseConverterSupported: Boolean,
): List<ReaderTypographyRow> = visibleReaderTypographyRows(rows, view, chineseConverterSupported)

/** 页内是否至少有一格可见（否则整页隐藏）。 */
internal fun ReaderTypographyPage.isVisible(
    view: ReaderTypographyView,
    chineseConverterSupported: Boolean,
): Boolean = items.any { it.isVisible(view, chineseConverterSupported) }

/** 某区当前可见的页；为空时该区的一级导航隐藏。 */
internal fun visibleReaderTypographyPages(
    section: ReaderTypographySection,
    view: ReaderTypographyView,
    chineseConverterSupported: Boolean,
): List<ReaderTypographyPage> = ReaderTypographyPages.of(section)
    .filter { it.isVisible(view, chineseConverterSupported) }

// ---- 行高与续页拆分 ----

/** 单行格行高（dp）：分段、开关、跳转格与单行数值格。 */
internal const val READER_ROW_HEIGHT_DP = 48

/** 高亮规则样式页等旧双列滑条格的行高（dp）；排版弹框已改用自适应单行步进。 */
internal const val READER_SLIDER_CELL_HEIGHT_DP = 72

/** 翻页区占位（dp）：箭头行（不放分隔线）；只在多页时出现。 */
internal const val READER_PAGER_HEIGHT_DP = 40

/** 单数值行的标签 / 控件间距与高亮规则编辑页双列格的间距（dp）；弹框双列数值另用 ReaderPairGap。 */
internal const val CELL_GAP_DP = 16

/** 物理页：逻辑页按设备容量装订后的实际呈现单位；[continuation] 0 = 首页，≥1 为续页序号。 */
internal data class ReaderPhysicalPage(
    val page: ReaderTypographyPage,
    val continuation: Int,
    val rowLayouts: List<ReaderTypographyRowLayout>,
) {
    val rows: List<ReaderTypographyRow> get() = rowLayouts.map { it.row }
}

/**
 * 逻辑页 → 物理页。整页装得下（不出翻页区）即单页；否则每页预留
 * [pagerHeightDp] 给翻页区后按行序贪心装入，装不下即开启续页；行高由弹框
 * 根据实际宽度算好的 [ReaderTypographyRowLayout.heightDp] 提供（含标签在上
 * 的双行高度与单行字体名展开行），每页至少放一行。行不跨页拆分。
 */
internal fun paginateReaderTypographyPage(
    page: ReaderTypographyPage,
    rowLayouts: List<ReaderTypographyRowLayout>,
    capacityDp: Int,
    pagerHeightDp: Int,
): List<ReaderPhysicalPage> {
    val singlePageHeight = rowLayouts.sumOf { it.heightDp }
    if (singlePageHeight <= capacityDp) {
        return listOf(ReaderPhysicalPage(page, 0, rowLayouts))
    }

    val perPage = capacityDp - pagerHeightDp
    val result = mutableListOf<ReaderPhysicalPage>()
    var current = mutableListOf<ReaderTypographyRowLayout>()
    var usedDp = 0
    for (layout in rowLayouts) {
        val height = layout.heightDp
        if (current.isNotEmpty()) {
            if (usedDp + height > perPage) {
                result += ReaderPhysicalPage(page, result.size, current)
                current = mutableListOf()
                usedDp = 0
            }
        }
        current += layout
        usedDp += height
    }
    if (current.isNotEmpty()) {
        result += ReaderPhysicalPage(page, result.size, current)
    }
    return result
}

/**
 * 某一行项所在的物理页序号——锚点：条件行变化后重新分页时仍停在包含它的
 * 那一页；不在任何页时为 -1。
 */
internal fun List<ReaderPhysicalPage>.physicalIndexOf(item: ReaderTypographyItem): Int =
    indexOfFirst { physical -> physical.rows.any { item in it.items } }

/**
 * 同框选择列表每页行数：整列表装得下（不出翻页区）按整个行区算，否则扣掉
 * 翻页区；至少一行。
 */
internal fun pickPageSize(optionCount: Int, rowAreaDp: Int): Int {
    val rows = rowAreaDp / READER_ROW_HEIGHT_DP
    if (optionCount <= rows) return rows.coerceAtLeast(1)
    return ((rowAreaDp - READER_PAGER_HEIGHT_DP) / READER_ROW_HEIGHT_DP).coerceAtLeast(1)
}

// ---- 位置记忆 ----

/**
 * 每区上次停留的页 id 编码为可保存的字符串（`区名:页id|区名:页id`），
 * 供 `rememberSaveable` 保存；空串 = 无记忆。
 */
internal fun encodeLastPages(lastPages: Map<ReaderTypographySection, String>): String =
    lastPages.entries.joinToString("|") { "${it.key.name}:${it.value}" }

/** [encodeLastPages] 的逆；无法识别的条目忽略。 */
internal fun decodeLastPages(encoded: String): Map<ReaderTypographySection, String> =
    encoded.split('|').mapNotNull { raw ->
        val separator = raw.indexOf(':')
        val section = if (separator > 0) {
            ReaderTypographySection.entries.firstOrNull { it.name == raw.substring(0, separator) }
        } else {
            null
        }
        section?.let { it to raw.substring(separator + 1) }
    }.toMap()

// ---- 字体显示名 ----

/** 当前是字体文件时的显示名：枚举里的名字去扩展名；不在枚举（文件已移走）时退回路径末段。 */
internal fun customFontName(selection: ReaderFontSelection?, options: List<ReaderFontOption>): String? =
    (selection as? ReaderFontSelection.File)?.let { fontDisplayName(it.path, options) }

/** 字体文件的显示名（去扩展名；不在枚举时退回路径末段）。 */
internal fun fontDisplayName(path: String, options: List<ReaderFontOption>): String =
    options.firstOrNull { it.path == path }?.name?.substringBeforeLast(".")
        ?: path.substringAfterLast('/')

// ---- 槽位内容类型 ----

/** 槽位内容「无」（宿主 ReadTipType.tipNone 同构）：不绘制，可多槽同选。 */
internal const val TIP_CONTENT_NONE = 0

/** 槽位内容「自定义」（宿主 ReadTipType.tipCustom 同构）：显示该槽的自定义模板。 */
internal const val TIP_CONTENT_CUSTOM = 18

/** 槽位内容格的当前取值（宿主 ReadTipType 同构 Int）；null = 宿主不管理。 */
internal fun ReaderTypographyItem.contentValue(style: ReaderTextStyle): Int? = when (this) {
    HEADER_LEFT_CONTENT -> style.headerLeftContent
    HEADER_MIDDLE_CONTENT -> style.headerMiddleContent
    HEADER_RIGHT_CONTENT -> style.headerRightContent
    FOOTER_LEFT_CONTENT -> style.footerLeftContent
    FOOTER_MIDDLE_CONTENT -> style.footerMiddleContent
    FOOTER_RIGHT_CONTENT -> style.footerRightContent
    else -> null
}

/** 把槽位内容格写成 [value]；非槽位内容格原样返回。 */
internal fun ReaderTypographyItem.withContentValue(style: ReaderTextStyle, value: Int): ReaderTextStyle =
    when (this) {
        HEADER_LEFT_CONTENT -> style.copy(headerLeftContent = value)
        HEADER_MIDDLE_CONTENT -> style.copy(headerMiddleContent = value)
        HEADER_RIGHT_CONTENT -> style.copy(headerRightContent = value)
        FOOTER_LEFT_CONTENT -> style.copy(footerLeftContent = value)
        FOOTER_MIDDLE_CONTENT -> style.copy(footerMiddleContent = value)
        FOOTER_RIGHT_CONTENT -> style.copy(footerRightContent = value)
        else -> style
    }

/** 槽位内容格对应的自定义模板参数 id；非槽位内容格为 null。 */
internal val ReaderTypographyItem.templateParamId: String?
    get() = when (this) {
        HEADER_LEFT_CONTENT -> Ids.HEADER_LEFT_TEMPLATE
        HEADER_MIDDLE_CONTENT -> Ids.HEADER_MIDDLE_TEMPLATE
        HEADER_RIGHT_CONTENT -> Ids.HEADER_RIGHT_TEMPLATE
        FOOTER_LEFT_CONTENT -> Ids.FOOTER_LEFT_TEMPLATE
        FOOTER_MIDDLE_CONTENT -> Ids.FOOTER_MIDDLE_TEMPLATE
        FOOTER_RIGHT_CONTENT -> Ids.FOOTER_RIGHT_TEMPLATE
        else -> null
    }

/** 槽位内容格的当前自定义模板；null = 宿主不管理。 */
internal fun ReaderTypographyItem.templateValue(style: ReaderTextStyle): String? = when (this) {
    HEADER_LEFT_CONTENT -> style.headerLeftTemplate
    HEADER_MIDDLE_CONTENT -> style.headerMiddleTemplate
    HEADER_RIGHT_CONTENT -> style.headerRightTemplate
    FOOTER_LEFT_CONTENT -> style.footerLeftTemplate
    FOOTER_MIDDLE_CONTENT -> style.footerMiddleTemplate
    FOOTER_RIGHT_CONTENT -> style.footerRightTemplate
    else -> null
}

/** 把槽位内容格的自定义模板写成 [value]；非槽位内容格原样返回。 */
internal fun ReaderTypographyItem.withTemplateValue(style: ReaderTextStyle, value: String): ReaderTextStyle =
    when (this) {
        HEADER_LEFT_CONTENT -> style.copy(headerLeftTemplate = value)
        HEADER_MIDDLE_CONTENT -> style.copy(headerMiddleTemplate = value)
        HEADER_RIGHT_CONTENT -> style.copy(headerRightTemplate = value)
        FOOTER_LEFT_CONTENT -> style.copy(footerLeftTemplate = value)
        FOOTER_MIDDLE_CONTENT -> style.copy(footerMiddleTemplate = value)
        FOOTER_RIGHT_CONTENT -> style.copy(footerRightTemplate = value)
        else -> style
    }

/**
 * 槽位内容格的模板录入能力：宿主目录为该槽声明了可用的模板文本参数时返回
 * 其占位符表（记号 + 点选按钮上的短名），否则 null——选「自定义」不出录入
 * 框、只写内容类型（旧宿主的「自定义」只在已配置模板的槽位出现，照常生效）。
 */
internal fun ReaderTypographyItem.templatePlaceholders(
    catalog: ReaderStyleCatalog,
): List<ReaderStyleParam.Text.Placeholder>? =
    templateParamId?.let { id ->
        (catalog.find(id) as? ReaderStyleParam.Text)?.takeIf { it.available }?.placeholders
    }

/**
 * 本槽选项里应置灰的取值：同一栏其它槽已选的内容类型。宿主对同一内容类型
 * 只渲染第一个槽——选了却不显示，不如直接禁用；「无」不绘制，可多槽同选；
 * 「自定义」按模板区分（同栏同模板才只渲染首个），其它槽的自定义不占本槽。
 */
internal fun disabledContentValues(item: ReaderTypographyItem, style: ReaderTextStyle): Set<Int> =
    item.siblingContentItems()
        .mapNotNull { it.contentValue(style) }
        .filter { it != TIP_CONTENT_NONE && it != TIP_CONTENT_CUSTOM }
        .toSet()

// ---- 自定义模板 ----

/**
 * 模板里出现的占位符内部名：`{` 到下一个 `}` 之间的非空串（与宿主
 * `CustomTipPlaceholder.extractPlaceholders` 同规则）；未闭合的 `{` 忽略。
 */
internal fun extractTipPlaceholders(template: String): List<String> {
    if (template.isEmpty()) return emptyList()
    val result = mutableListOf<String>()
    var index = 0
    while (index < template.length) {
        val open = template.indexOf('{', index)
        if (open < 0) break
        val close = template.indexOf('}', open + 1)
        if (close < 0) break
        val inside = template.substring(open + 1, close)
        if (inside.isNotEmpty()) result += inside
        index = close + 1
    }
    return result
}

/**
 * 自定义模板的合法性：不能全为空白；宿主声明了占位符表时，模板里的每个
 * `{Xxx}` 都须在表内。返回给用户看的错误文案，null = 合法。
 */
internal fun validateTipTemplate(
    text: String,
    placeholders: List<ReaderStyleParam.Text.Placeholder>,
): String? {
    if (text.isBlank()) return "模板不能为空"
    if (placeholders.isEmpty()) return null
    val tokens = placeholders.map { it.token }.toSet()
    val unknown = extractTipPlaceholders(text).firstOrNull { "{$it}" !in tokens }
    return unknown?.let { "模板包含未知占位符：{$it}" }
}

/** 录入框下方的占位符点选按钮：按钮文案用短名，点按插入记号。 */
internal fun tipTemplateInsertions(
    placeholders: List<ReaderStyleParam.Text.Placeholder>,
): List<ReaderTextInsertion> = placeholders.map { ReaderTextInsertion(label = it.label, text = it.token) }

/** 模板录入框下方的说明：有占位符按钮时提示点按插入；宿主未声明占位符表时不显示。 */
internal fun tipTemplateHint(placeholders: List<ReaderStyleParam.Text.Placeholder>): String? =
    placeholders.takeIf { it.isNotEmpty() }?.let { "点按下方按钮，占位符插入到光标处" }

// ---- 分段判断符 ----

/**
 * 标题分段判断符的合法性：不能全为空白；按正则模式还须可编译。返回给用户
 * 看的错误文案，null = 合法。只校验不改动文本——按符号模式的判断符可能
 * 本身就是空白字符。
 */
internal fun validateSegmentDelimiter(text: String, regex: Boolean): String? {
    if (text.isBlank()) return "不能为空"
    if (!regex) return null
    return runCatching { Regex(text) }
        .exceptionOrNull()
        ?.let { "正则无效：${it.message ?: "无法编译"}" }
}
