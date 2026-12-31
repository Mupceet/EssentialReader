package io.legado.app.eink.feature.reader

import io.legado.app.eink.contract.ReaderTipInlineGraphic
import io.legado.app.eink.contract.ReaderTipVisual

/*
 * 文本内嵌图形电池的排版原子（自定义模板里 `{Battery}` / `{BatteryInside}` /
 * `{BatteryIcon}` 的解析产物）：槽位文案按落点拆成「文本片 / 图形电池」的
 * 序列，宽度、省略与绘制都按原子计。逐式镜像宿主
 * `feature/reader/core/model/ReaderTipInline.kt`（ReaderTipInlineLayout），
 * 两端的单测用例同形。
 */
internal sealed interface ReaderTipAtom {
    data class Text(val text: String) : ReaderTipAtom

    /**
     * 图形电池：[style] 取 [ReaderTipVisual.BATTERY_OUTER]（图标 + 外侧数字）、
     * [ReaderTipVisual.BATTERY_INNER]（框内数字）、[ReaderTipVisual.BATTERY_ICON]
     * （仅图标）之一，与同名槽位类型同款。
     */
    data class Battery(val style: ReaderTipVisual) : ReaderTipAtom
}

/**
 * 内嵌图形电池的排版几何：纯函数，不依赖画布；文字宽度经 [measureText]、
 * 各电池样式的宽度经 [measureBattery] 传入。
 */
internal object ReaderTipInlineLayout {

    /** 省略号（与纯文本槽位的截断同款）。 */
    const val ELLIPSIS = "…"

    /**
     * 把槽位文案按图形落点拆成原子序列：空文本片丢弃；越界或倒序的落点
     * 忽略（宿主解析产物恒为升序且在 `0..text.length` 内，这里只兜底）。
     */
    fun atoms(text: String, graphics: List<ReaderTipInlineGraphic>): List<ReaderTipAtom> {
        val result = mutableListOf<ReaderTipAtom>()
        var start = 0
        for (graphic in graphics) {
            if (graphic.at !in start..text.length) continue
            if (graphic.at > start) result += ReaderTipAtom.Text(text.substring(start, graphic.at))
            result += ReaderTipAtom.Battery(graphic.visual)
            start = graphic.at
        }
        if (start < text.length) result += ReaderTipAtom.Text(text.substring(start))
        return result
    }

    private fun atomWidth(
        atom: ReaderTipAtom,
        measureText: (String) -> Float,
        measureBattery: (ReaderTipVisual) -> Float,
    ): Float = when (atom) {
        is ReaderTipAtom.Text -> measureText(atom.text)
        is ReaderTipAtom.Battery -> measureBattery(atom.style)
    }

    /**
     * 原子序列的宽度：文本片实测、图形电池按样式，相邻原子之间留 [gap]。
     */
    fun width(
        atoms: List<ReaderTipAtom>,
        measureText: (String) -> Float,
        measureBattery: (ReaderTipVisual) -> Float,
        gap: Float,
    ): Float {
        var width = 0f
        atoms.forEachIndexed { index, atom ->
            if (index > 0) width += gap
            width += atomWidth(atom, measureText, measureBattery)
        }
        return width
    }

    /**
     * 装不下 [maxWidth] 时从末尾截断（对照纯文本槽位的 `ellipsizeTipText`）：
     * 放得下的原子照留；第一个放不下的原子若是文本片，按字符截到连省略号
     * 一起装得下为止；其后全部丢弃，末尾补省略号（宽 [ellipsisWidth]）。
     * 连一个字带省略号都放不下时返回空（槽位不绘制）。
     */
    fun ellipsize(
        atoms: List<ReaderTipAtom>,
        measureText: (String) -> Float,
        measureBattery: (ReaderTipVisual) -> Float,
        gap: Float,
        ellipsisWidth: Float,
        maxWidth: Float,
    ): List<ReaderTipAtom> {
        if (width(atoms, measureText, measureBattery, gap) <= maxWidth) return atoms
        if (maxWidth < ellipsisWidth) return emptyList()
        val kept = mutableListOf<ReaderTipAtom>()
        var used = 0f
        for (atom in atoms) {
            val lead = if (kept.isEmpty()) 0f else gap
            val atomWidth = atomWidth(atom, measureText, measureBattery)
            if (used + lead + atomWidth + ellipsisWidth <= maxWidth) {
                kept += atom
                used += lead + atomWidth
                continue
            }
            if (atom is ReaderTipAtom.Text) {
                var end = atom.text.length
                while (end > 0 &&
                    used + lead + measureText(atom.text.substring(0, end)) + ellipsisWidth > maxWidth
                ) {
                    end--
                }
                if (end > 0) kept += ReaderTipAtom.Text(atom.text.substring(0, end))
            }
            break
        }
        if (kept.isEmpty()) return emptyList()
        return kept + ReaderTipAtom.Text(ELLIPSIS)
    }
}
