package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParam
import kotlin.math.roundToInt

/** 目录 → UI 呈现辅助：值域/默认档/可用性（步进粒度与标签由调用方定）。 */

internal fun ReaderStyleCatalog.available(id: String): Boolean =
    find(id)?.available ?: false

private fun ReaderStyleCatalog.stepped(id: String): ReaderStyleParam.Stepped? =
    find(id) as? ReaderStyleParam.Stepped

/**
 * 整型值域（Stepped 取边界 / Locked 取锁定值单点；参数缺失时 0..0，
 * 仅作展示兜底，不用于钳制）。
 */
internal fun ReaderStyleCatalog.intRange(id: String): IntRange = when (val p = find(id)) {
    is ReaderStyleParam.Stepped -> p.min.roundToInt()..p.max.roundToInt()
    is ReaderStyleParam.Locked -> p.value.roundToInt()..p.value.roundToInt()
    else -> 0..0
}

/** 整型钳制（参数缺失时不钳制，原值透传）。 */
internal fun ReaderStyleCatalog.clampInt(id: String, value: Int): Int {
    val p = stepped(id) ?: return value
    return value.coerceIn(p.min.roundToInt(), p.max.roundToInt())
}

/** 整型默认值。 */
internal fun ReaderStyleCatalog.defaultInt(id: String): Int =
    stepped(id)?.default?.roundToInt()
        ?: (find(id) as? ReaderStyleParam.Presets)?.default
        ?: 0

/** 浮点参数按步进映射为整型档位域（如字距 -0.5..0.5、步进 0.05 → -10..10）。 */
internal fun ReaderStyleCatalog.floatStepIndexRange(id: String, step: Float): IntRange {
    val p = stepped(id) ?: return 0..0
    return (p.min / step).roundToInt()..(p.max / step).roundToInt()
}

/** 浮点默认值；参数缺失或非数值类型时为 null（调用方保持现值）。 */
internal fun ReaderStyleCatalog.defaultFloat(id: String): Float? =
    (find(id) as? ReaderStyleParam.Stepped)?.default
