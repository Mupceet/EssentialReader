package io.legado.app.domain.model.settings

data class LabSettings(
    /** 「启用实验室」默认开：与仓库 toLabSettings 读取默认一致，新装机即见墨水屏模式入口 */
    val enabled: Boolean = true,
    val eyeProtection: Boolean = false,
    /** 墨水屏模式当前状态：「我的」页顶栏开关；条目显隐门控是 [enabled] */
    val eInkMode: Boolean = false,
)
