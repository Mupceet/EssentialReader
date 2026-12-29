package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderFontOption
import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleGrays
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus
import io.legado.app.eink.contract.ReaderHighlightRuleLimits as Limits
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * 高亮规则管理页的纯逻辑层：文案、档位换算、校验。不依赖 Compose，单测锚定。
 *
 * 数值滑条都走整型档位（EInkSliderRow 只认 IntRange）：线宽、线距按 0.1dp
 * 一档，命中字距、命中行距按 0.5dp 一档——与完整模式规则编辑弹层的步进一致。
 */

/** 编辑页的两个页签：规则信息 / 样式（含命中排版设置）。 */
internal enum class HighlightRuleEditPage(val label: String) {
    RULE("规则"),
    STYLE("样式"),
}

/** 取值弹框的目标（取值多的格不铺分段，点开弹框就地选；字体格跳字体设置页）。 */
internal enum class HighlightRulePick(val title: String) {
    TEXT_COLOR("字色"),
    UNDERLINE_COLOR("下划线颜色"),
    BG_COLOR("背景色"),
    UNDERLINE_STYLE("下划线样式"),
    PROFILES("应用排版"),
}

/** 滑条档位与数值的换算。 */
internal object HighlightRuleDial {

    /** 下划线宽度：0.1 ~ 10dp，0.1dp 一档。 */
    val underlineWidth: IntRange = 1..100

    /** 下划线与字的间距：0 ~ 20dp，0.1dp 一档。 */
    val underlineOffset: IntRange = 0..200

    /** 命中字距、命中行距：0 ~ 40dp，0.5dp 一档。 */
    val matchSpacing: IntRange = 0..80

    val fontSizeOffset: IntRange = Limits.FONT_SIZE_OFFSET_MIN..Limits.FONT_SIZE_OFFSET_MAX

    fun widthIndex(value: Float): Int = (value * 10f).roundToInt().coerceIn(underlineWidth)
    fun widthValue(index: Int): Float = index / 10f

    fun offsetIndex(value: Float): Int = (value * 10f).roundToInt().coerceIn(underlineOffset)
    fun offsetValue(index: Int): Float = index / 10f

    fun spacingIndex(value: Float): Int = (value * 2f).roundToInt().coerceIn(matchSpacing)
    fun spacingValue(index: Int): Float = index / 2f

    fun tenthLabel(index: Int): String = "%.1f".format(index / 10f)
    fun spacingLabel(index: Int): String = "%.1f".format(index / 2f)

    fun fontSizeLabel(value: Int): String = when {
        value > 0 -> "+$value"
        else -> "$value"
    }
}

/** 作用范围三档的文案（全部 / 标题 / 正文）。 */
internal val HIGHLIGHT_SCOPE_OPTIONS = listOf("全部", "标题", "正文")

/** 作用范围三档的取值（同完整模式），顺序对应 [HIGHLIGHT_SCOPE_OPTIONS]。 */
internal val HIGHLIGHT_SCOPE_VALUES = listOf(
    ReaderHighlightRule.TARGET_ALL,
    ReaderHighlightRule.TARGET_TITLE,
    ReaderHighlightRule.TARGET_BODY,
)

/** 作用范围取值 → 分段下标；未知取值按「全部」。 */
internal fun scopeIndex(scope: Int): Int =
    HIGHLIGHT_SCOPE_VALUES.indexOf(scope).takeIf { it >= 0 } ?: 0

internal fun scopeValue(index: Int): Int =
    HIGHLIGHT_SCOPE_VALUES[index.coerceIn(0, HIGHLIGHT_SCOPE_VALUES.lastIndex)]

/** 字重三档，顺序对应 [Limits.FONT_WEIGHTS]（细体 / 常规 / 粗体）。 */
internal val HIGHLIGHT_WEIGHT_OPTIONS = listOf("细体", "常规", "粗体")

/**
 * 下划线样式选项：不含 SVG（墨水屏不渲染）。规则已是 SVG 时格上照实
 * 显示，换选其它样式即覆盖。
 */
internal val HIGHLIGHT_UNDERLINE_MODES = listOf(
    ReaderHighlightRule.UNDERLINE_NONE,
    ReaderHighlightRule.UNDERLINE_SOLID,
    ReaderHighlightRule.UNDERLINE_DASHED,
    ReaderHighlightRule.UNDERLINE_WAVE,
    ReaderHighlightRule.UNDERLINE_DOUBLE,
    ReaderHighlightRule.UNDERLINE_STRIKE,
    ReaderHighlightRule.UNDERLINE_MARK,
)

internal fun underlineModeLabel(mode: Int): String = when (mode) {
    ReaderHighlightRule.UNDERLINE_NONE -> "无"
    ReaderHighlightRule.UNDERLINE_SOLID -> "实线"
    ReaderHighlightRule.UNDERLINE_DASHED -> "虚线"
    ReaderHighlightRule.UNDERLINE_WAVE -> "波浪"
    ReaderHighlightRule.UNDERLINE_DOUBLE -> "双线"
    ReaderHighlightRule.UNDERLINE_SVG -> "自定义SVG"
    ReaderHighlightRule.UNDERLINE_STRIKE -> "删除线"
    ReaderHighlightRule.UNDERLINE_MARK -> "荧光"
    else -> "未知($mode)"
}

internal fun scopeLabel(scope: Int): String = when (scope) {
    ReaderHighlightRule.TARGET_TITLE -> "标题"
    ReaderHighlightRule.TARGET_BODY -> "正文"
    else -> "全部"
}

/**
 * 字重档位下标：三档之外的值（导入规则带进来的 500 一类）落到最接近的
 * 一档——完整模式的字重下拉也只有这三档。
 */
internal fun weightIndex(weight: Int): Int =
    Limits.FONT_WEIGHTS.indexOf(weight).takeIf { it >= 0 }
        ?: Limits.FONT_WEIGHTS.indices.minBy { abs(Limits.FONT_WEIGHTS[it] - weight) }

/**
 * 颜色文案：未设即「默认」；灰阶档位报档名，其它颜色报八位十六进制
 * （与完整模式的 #AARRGGBB 同形——背景色多是半透明，只报 RGB 分不清）。
 */
internal fun grayLabel(argb: Int?): String {
    if (argb == null) return "默认"
    return ReaderHighlightRuleGrays.firstOrNull { it.argb == argb }?.label
        ?: "#%08X".format(argb)
}

/** 列表与顶栏显示的规则名：名称为空退回正则，都没有即「未命名规则」。 */
internal fun ReaderHighlightRule.displayName(): String =
    name.ifBlank { pattern.ifBlank { "未命名规则" } }

/**
 * 列表行第二行的样式摘要（只列墨水屏上看得见的项）：作用范围打头，其后
 * 是文字与装饰，再是命中排版，最后是绑定（全局不写）。没有任何样式即
 * 「无样式」。
 */
internal fun ReaderHighlightRule.summary(): String {
    val parts = ArrayList<String>()
    parts.add("作用于${scopeLabel(targetScope)}")
    if (textColor != null) parts.add("字色 ${grayLabel(textColor)}")
    if (bgColor != null) parts.add("背景色 ${grayLabel(bgColor)}")
    if (underlineMode != ReaderHighlightRule.UNDERLINE_NONE) {
        parts.add(underlineModeLabel(underlineMode))
    }
    if (fontSizeOffset != 0) parts.add("字号${HighlightRuleDial.fontSizeLabel(fontSizeOffset)}")
    if (isItalic) parts.add("斜体")
    if (fontWeight != 400) parts.add(HIGHLIGHT_WEIGHT_OPTIONS[weightIndex(fontWeight)])
    if (!fontPath.isNullOrBlank()) parts.add("自定义字体")
    if (letterSpacingBefore > 0f || letterSpacingAfter > 0f) {
        parts.add("命中字距 ${decimalDp(letterSpacingBefore)} / ${decimalDp(letterSpacingAfter)}")
    }
    if (lineSpacingTop > 0f || lineSpacingBottom > 0f) {
        parts.add("命中行距 ${decimalDp(lineSpacingTop)} / ${decimalDp(lineSpacingBottom)}")
    }
    val binding = if (profiles.isEmpty()) "全局" else "排版 " + profiles.joinToString("、")
    val style = if (parts.size == 1) "无样式" else parts.drop(1).joinToString(" · ")
    return "${parts[0]} · $style · $binding"
}

private fun decimalDp(value: Float): String = "%.1f".format(value)

/**
 * 预览默认示例句：与宿主 HighlightRule.DEFAULT_SAMPLE_TEXT 保持同一句——
 * 引号外留着「张三：」和「他惊了！」，命中字距 / 命中行距能看出只作用在
 * 中间那一段上；多一句让示例在预览里能折行。
 */
internal const val HIGHLIGHT_PREVIEW_DEFAULT_SAMPLE =
    "张三：我是李四。他惊了！他从没想过会在这里碰上老同学，一时竟不知道说什么好，" +
        "旁边的王五看得直乐，这一幕他可等了很久了。"

/** 默认示例句里被上样的那一段（与宿主 HighlightRule.SAMPLE_HIT_TEXT 对齐）。 */
internal const val HIGHLIGHT_PREVIEW_SAMPLE_HIT = "我是李四。"

/** 预览框实际展示的示例文本：规则里的 sampleText 为空时回落到默认示例句。 */
internal fun ReaderHighlightRule.previewSampleText(): String =
    sampleText.ifBlank { HIGHLIGHT_PREVIEW_DEFAULT_SAMPLE }

/**
 * 预览里被上样的区间：示例文本含默认命中段时钉死在字面区间上（与宿主
 * previewHitRange 同口径，用户改正则不影响预览）；不含时退回按正则命中，
 * 正则也匹配不到就没有上样。
 */
internal fun ReaderHighlightRule.previewHitRange(
    sample: String = previewSampleText(),
): IntRange? {
    val literal = sample.indexOf(HIGHLIGHT_PREVIEW_SAMPLE_HIT)
    if (literal >= 0) return literal until literal + HIGHLIGHT_PREVIEW_SAMPLE_HIT.length
    if (pattern.isBlank()) return null
    return runCatching { Regex(pattern).find(sample) }.getOrNull()
        ?.range
        ?.takeIf { !it.isEmpty() }
}

/**
 * 样式页配置项翻页：整页放得下就不翻页；放不下时按行序贪心分页（行高 48 /
 * 双列滑条行 72），每页至少一行，行不跨页。翻页组件在底部操作栏，不占行区。
 */
internal fun paginateHighlightStyleRows(
    rowHeights: List<Int>,
    rowAreaDp: Int,
): List<IntRange> {
    if (rowHeights.isEmpty()) return emptyList()
    if (rowHeights.sum() <= rowAreaDp) return listOf(rowHeights.indices)
    val perPage = rowAreaDp.coerceAtLeast(1)
    val pages = ArrayList<IntRange>()
    var start = 0
    while (start < rowHeights.size) {
        var end = start
        var used = 0
        while (end < rowHeights.size) {
            val height = rowHeights[end]
            if (end > start && used + height > perPage) break
            used += height
            end += 1
        }
        pages += start until end
        start = end
    }
    return pages
}

/** 字体格的取值文案：未设即「默认」，否则字体文件名（去扩展名）。 */
internal fun ruleFontLabel(path: String?, options: List<ReaderFontOption>): String =
    path?.let { fontDisplayName(it, options) } ?: "默认"

/** 应用排版的取值文案：空即「全局」，否则逐个列出。 */
internal fun profilesLabel(profiles: List<String>): String =
    profiles.takeIf { it.isNotEmpty() }?.joinToString("、") ?: "全局"

/**
 * 正则校验：空着算合法（规则不命中任何文字，完整模式同样允许保存）；
 * 非空必须能编译。返回给用户看的错误文案，null = 合法。
 */
internal fun validateHighlightPattern(text: String): String? {
    if (text.isBlank()) return null
    return runCatching { Regex(text) }
        .exceptionOrNull()
        ?.let { "正则无效：${it.message ?: "无法编译"}" }
}

/** 导入项状态文案（确认清单行尾）。 */
internal fun importStatusLabel(status: ReaderHighlightRuleImportStatus): String = when (status) {
    ReaderHighlightRuleImportStatus.NEW -> "新增"
    ReaderHighlightRuleImportStatus.UPDATE -> "更新"
    ReaderHighlightRuleImportStatus.EXISTING -> "已有"
}
