package io.legado.app.eink.bridge

import io.legado.app.data.entities.HighlightRule
import io.legado.app.data.repository.configNames
import io.legado.app.data.repository.toJsonArray
import io.legado.app.eink.contract.ReaderHighlightRule
import io.legado.app.eink.contract.ReaderHighlightRuleImportItem
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.EXISTING
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.NEW
import io.legado.app.eink.contract.ReaderHighlightRuleImportStatus.UPDATE

/*
 * 高亮规则实体 ↔ 模块投影的互转与合并（纯函数，HighlightRuleEngineImpl 用）。
 *
 * 实体里墨水屏不渲染的字段（SVG 下划线、背景图与九宫格、边框、夜间色、
 * 命中长度偏移）不进投影：保存按字段打补丁，它们原样保留。
 */

/** 实体 → 投影。 */
internal fun HighlightRule.toRuleProjection(): ReaderHighlightRule = ReaderHighlightRule(
    id = id,
    name = name,
    pattern = pattern,
    sampleText = sampleText,
    targetScope = targetScope,
    enabled = enabled,
    textColor = textColor,
    bgColor = bgColor,
    underlineMode = underlineMode,
    underlineColor = underlineColor,
    underlineWidth = underlineWidth,
    underlineOffset = underlineOffset,
    fontPath = fontPath?.takeIf { it.isNotBlank() },
    fontWeight = fontWeight,
    isItalic = isItalic,
    fontSizeOffset = fontSizeOffset,
    letterSpacingBefore = letterSpacingBefore,
    letterSpacingAfter = letterSpacingAfter,
    lineSpacingTop = lineSpacingTop,
    lineSpacingBottom = lineSpacingBottom,
    profiles = configName.orEmpty().configNames(),
)

/**
 * 投影 → 实体：只动投影里的字段，其余原样。夜间色跟随白天的开关——白天
 * 色取消时夜间色一并取消（与阅读页规则编辑弹层保存口径一致：夜间色为空
 * 即跟随白天，只留夜间色会让规则在夜间凭空生效）。下划线色只在有下划线
 * 时保留。
 */
internal fun HighlightRule.withProjection(rule: ReaderHighlightRule): HighlightRule = copy(
    name = rule.name,
    pattern = rule.pattern,
    sampleText = rule.sampleText,
    targetScope = rule.targetScope,
    enabled = rule.enabled,
    textColor = rule.textColor,
    textColorNight = rule.textColor?.let { textColorNight },
    bgColor = rule.bgColor,
    bgColorNight = rule.bgColor?.let { bgColorNight },
    underlineMode = rule.underlineMode,
    underlineColor = rule.underlineColor.takeIf { rule.underlineMode != ReaderHighlightRule.UNDERLINE_NONE },
    underlineColorNight = underlineColorNight
        .takeIf { rule.underlineMode != ReaderHighlightRule.UNDERLINE_NONE && rule.underlineColor != null },
    underlineWidth = rule.underlineWidth,
    underlineOffset = rule.underlineOffset,
    fontPath = rule.fontPath,
    fontWeight = rule.fontWeight,
    isItalic = rule.isItalic,
    fontSizeOffset = rule.fontSizeOffset,
    letterSpacingBefore = rule.letterSpacingBefore,
    letterSpacingAfter = rule.letterSpacingAfter,
    lineSpacingTop = rule.lineSpacingTop,
    lineSpacingBottom = rule.lineSpacingBottom,
    configName = rule.profiles.takeIf { it.isNotEmpty() }?.toJsonArray(),
)

/**
 * 整表保存时要显式删掉的全局规则。
 *
 * 全局规则没有排版绑定可摘除：`saveForConfig` 的按排版分支只清理绑定到当前
 * 排版的旧规则，不会删除未出现在新表里的全局规则。e-ink 管理页的整表保存
 * 覆盖当前排版的生效列表（全局 + 绑定），因此缺失的全局规则由调用方显式
 * 删除；绑定到其他/当前排版的规则仍交给 `saveForConfig` 按绑定清理。
 */
internal fun removedGlobalRules(
    existing: List<HighlightRule>,
    savedIds: Set<String>,
): List<HighlightRule> = existing.filter {
    it.configName.isNullOrBlank() && it.id !in savedIds
}

/**
 * 导入合并：库里已有的按 id 覆盖，没有的追加在末尾（与阅读页规则弹层的
 * saveImported 同口径）。
 */
internal fun mergeImportedHighlightRules(
    current: List<HighlightRule>,
    imported: List<HighlightRule>,
): List<HighlightRule> {
    val importedById = imported.associateBy { it.id }
    return current.map { importedById[it.id] ?: it } +
        imported.filter { importedRule -> current.none { it.id == importedRule.id } }
}

/**
 * 导入清单：与库里同 id 的规则整条相同即「已有」，不同即「更新」，没有即
 * 「新增」。[defaultSelected] 按状态给默认勾选。
 */
internal fun highlightRuleImportItems(
    rules: List<HighlightRule>,
    existing: List<HighlightRule>,
    defaultSelected: (ReaderHighlightRuleImportStatus) -> Boolean,
): List<ReaderHighlightRuleImportItem> {
    val existingById = existing.associateBy { it.id }
    return rules.map { rule ->
        val old = existingById[rule.id]
        val status = when {
            old == null -> NEW
            old != rule -> UPDATE
            else -> EXISTING
        }
        ReaderHighlightRuleImportItem(
            rule = rule.toRuleProjection(),
            status = status,
            selected = defaultSelected(status),
        )
    }
}
