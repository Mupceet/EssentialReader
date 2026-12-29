package io.legado.app.eink.contract

import androidx.compose.runtime.Stable

/*
 * 高亮规则的数据端口（[ReaderEngine.highlightRules]）。
 *
 * 规则本体（正则、作用域、样式）是宿主排版引擎的输入：分页时由宿主直接
 * 消费，命中后的绘制表达经排版产物带到模块（下划线形态、灰度、逐段字体
 * 覆盖）。模块侧只做管理界面——列表、启停、排序、增删改、预设与导入导出——
 * 数据与完整模式同库同形。
 */

/**
 * 高亮规则在模块侧的投影：只带墨水屏渲染得到、编辑要改的字段。
 *
 * 实体里墨水屏不渲染的部分（SVG 下划线、背景图与九宫格、边框、夜间色）不投影
 * ——保存按字段打补丁，这些字段原样保留，不会被清掉。
 *
 * 颜色是 ARGB；null = 不设该项。墨水屏上按宿主灰度换算呈现，模块界面
 * 只提供灰阶档位（见 [ReaderHighlightRuleGrays]）。
 */
@Stable
data class ReaderHighlightRule(
    val id: String,
    val name: String = "",
    val pattern: String = "",
    /** 预览示例文本（编辑页预览框可改，随规则保存）；空 = 使用宿主默认示例句。 */
    val sampleText: String = "",
    /** 作用范围：[TARGET_ALL] / [TARGET_TITLE] / [TARGET_BODY]。 */
    val targetScope: Int = TARGET_ALL,
    val enabled: Boolean = true,
    val textColor: Int? = null,
    val bgColor: Int? = null,
    /** 下划线样式：[UNDERLINE_NONE] 与 1..7（取值同完整模式）。 */
    val underlineMode: Int = UNDERLINE_NONE,
    val underlineColor: Int? = null,
    val underlineWidth: Float = 1f,
    val underlineOffset: Float = 2f,
    /** 字体文件路径（[ReaderFontOption.path]）；null = 不替换字体。 */
    val fontPath: String? = null,
    val fontWeight: Int = 400,
    val isItalic: Boolean = false,
    val fontSizeOffset: Int = 0,
    val letterSpacingBefore: Float = 0f,
    val letterSpacingAfter: Float = 0f,
    val lineSpacingTop: Float = 0f,
    val lineSpacingBottom: Float = 0f,
    /** 绑定的排版名；空 = 全局（对所有排版生效）。 */
    val profiles: List<String> = emptyList(),
) {
    companion object {
        const val TARGET_ALL = 0
        const val TARGET_TITLE = 1
        const val TARGET_BODY = 2

        const val UNDERLINE_NONE = 0
        /** 实线下划线。 */
        const val UNDERLINE_SOLID = 1
        /** 虚线下划线。 */
        const val UNDERLINE_DASHED = 2
        /** 波浪下划线。 */
        const val UNDERLINE_WAVE = 3
        /** 双下划线。 */
        const val UNDERLINE_DOUBLE = 4
        /** 自定义 SVG：墨水屏不渲染，界面不提供该选项，已有值原样保留。 */
        const val UNDERLINE_SVG = 5
        /** 删除线。 */
        const val UNDERLINE_STRIKE = 6
        /** 荧光（行盒下半高亮带）。 */
        const val UNDERLINE_MARK = 7
    }
}

/**
 * 数值取值范围：与宿主落库清洗的钳制口径一致——界面滑条按此出档，
 * 超出范围的值存不进去。步长为 0.1 / 0.5 的量在界面上按整型档位换算。
 */
object ReaderHighlightRuleLimits {
    /** 下划线宽度（dp）。 */
    const val UNDERLINE_WIDTH_MIN = 0.1f
    const val UNDERLINE_WIDTH_MAX = 10f

    /** 下划线与字的间距（dp）。 */
    const val UNDERLINE_OFFSET_MIN = 0f
    const val UNDERLINE_OFFSET_MAX = 20f

    /** 字号偏移（sp）。 */
    const val FONT_SIZE_OFFSET_MIN = -10
    const val FONT_SIZE_OFFSET_MAX = 10

    /** 命中字距、命中行距（dp）。 */
    const val MATCH_SPACING_MIN = 0f
    const val MATCH_SPACING_MAX = 40f

    /** 字重三档（细体 / 常规 / 粗体）。 */
    val FONT_WEIGHTS = listOf(300, 400, 700)
}

/**
 * 灰阶档位（字色、背景色、下划线色共用）。[argb] 是写入规则的值，界面按
 * [label] 呈现；宿主渲染时按亮度换算，纯灰即原样。
 */
class ReaderHighlightRuleGray(val argb: Int, val label: String)

/** 界面提供的灰阶，由浅到深。 */
val ReaderHighlightRuleGrays: List<ReaderHighlightRuleGray> = listOf(
    ReaderHighlightRuleGray(0xFFC8C8C8.toInt(), "浅灰"),
    ReaderHighlightRuleGray(0xFF8A8A8A.toInt(), "中灰"),
    ReaderHighlightRuleGray(0xFF555555.toInt(), "深灰"),
    ReaderHighlightRuleGray(0xFF000000.toInt(), "黑"),
)

/** 导入来源。 */
sealed interface ReaderHighlightRuleSource {
    /** 宿主内置的预设规则（只补缺失的，不覆盖用户改过的）。 */
    data object Presets : ReaderHighlightRuleSource

    /** 规则 JSON 文本（数组或单个对象）。 */
    data class Text(val text: String) : ReaderHighlightRuleSource

    /** 规则文件（内容 uri 字符串，json / txt）。 */
    data class File(val uri: String) : ReaderHighlightRuleSource
}

/** 导入项与库里现有规则的关系。 */
enum class ReaderHighlightRuleImportStatus { NEW, UPDATE, EXISTING }

/** 待确认的一条导入项。 */
data class ReaderHighlightRuleImportItem(
    val rule: ReaderHighlightRule,
    val status: ReaderHighlightRuleImportStatus,
    /** 进确认清单时的默认勾选：已有且一致的默认不勾，其余默认勾。 */
    val selected: Boolean,
)

/** [ReaderHighlightRuleEngine.exportToFile] / [exportAsUrl] 的结果。 */
sealed interface ReaderHighlightRuleExport {
    /** 导出到文件成功。 */
    data object Saved : ReaderHighlightRuleExport

    /** 上传成功，[url] 是分享链接。 */
    data class Link(val url: String) : ReaderHighlightRuleExport

    /** 失败（文件不可写、上传失败）；[message] 可直接展示。 */
    data class Failed(val message: String) : ReaderHighlightRuleExport
}

/** [ReaderHighlightRuleEngine.startImport] 的结果。 */
sealed interface ReaderHighlightRuleImport {
    /** 解析成功，待用户勾选确认。 */
    data class Ready(val items: List<ReaderHighlightRuleImportItem>) : ReaderHighlightRuleImport

    /** 读取或解析失败（文件不可读、格式无效、网络错误）；[message] 可直接展示。 */
    data class Failed(val message: String) : ReaderHighlightRuleImport
}

/**
 * 高亮规则端口：模块管理界面的全部数据读写。
 *
 * 规则按宿主阅读引擎当前会话的那一份排版读写，与完整模式「排版 → 高亮
 * 规则」是同一份数据。suspend 方法在调用方协程上下文执行，宿主内部自行
 * 调度 IO，不抛异常。
 */
interface ReaderHighlightRuleEngine {

    /** 当前排版的全部规则（含停用的），按生效顺序。 */
    suspend fun rules(): List<ReaderHighlightRule>

    /** 可绑定的排版名（「应用排版」的候选）。 */
    suspend fun profiles(): List<String>

    /**
     * 整表提交：按列表顺序落库，列表外的当前排版规则即删除或解除绑定。
     * 每条规则只写投影里的字段，实体其余字段原样保留；id 在库里不存在即
     * 新增。返回落库后的规则（宿主清洗、钳制之后的值）。
     *
     * 规则是排版输入：保存后宿主即按新规则重排正文，模块回到阅读页看到
     * 的就是新效果。
     */
    suspend fun save(rules: List<ReaderHighlightRule>): List<ReaderHighlightRule>

    /**
     * 解析一份导入（预设 / 文本 / 文件），返回待用户勾选的清单。解析出的
     * 规则整条暂存在宿主，[confirmImport] 时整条入库——投影之外的字段
     * （背景图、夜间色等）随导入原样保留。再次调用或 [cancelImport] 即
     * 丢弃上一份。
     */
    suspend fun startImport(source: ReaderHighlightRuleSource): ReaderHighlightRuleImport

    /** 确认导入 [ids] 指定的暂存规则（新增或按 id 覆盖），返回落库后的规则。 */
    suspend fun confirmImport(ids: List<String>): List<ReaderHighlightRule>

    /** 放弃当前暂存的导入。 */
    fun cancelImport()

    /** 当前排版全部规则的 JSON（与完整模式导出的文件同形）。 */
    suspend fun exportJson(): String

    /** 把当前排版的规则 JSON 写入文件（内容 uri 字符串）。 */
    suspend fun exportToFile(uri: String): ReaderHighlightRuleExport

    /** 上传当前排版的规则 JSON 取分享链接（完整模式「复制链接」同流程）。 */
    suspend fun exportAsUrl(): ReaderHighlightRuleExport
}
