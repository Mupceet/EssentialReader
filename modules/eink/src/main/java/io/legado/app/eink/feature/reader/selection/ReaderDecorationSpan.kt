package io.legado.app.eink.feature.reader.selection

import io.legado.app.eink.contract.ReaderDecorationRun
import io.legado.app.eink.contract.ReaderLinkRun
import io.legado.app.eink.contract.ReaderPageLine

/**
 * 装饰 run → 行内 x 跨度（绘制用）。
 *
 * run 为行内拼接文本的 UTF-16 半开区间 [start, end)，x 换算与选区高亮带
 * 同一把尺（[charX] 逐字符前缀宽累加，段首从 [ReaderPageLine.x] 起算）。
 *
 * 越界（快照行文本变化后残留 run、或宿主映射异常）返回 null，绘制侧跳过，
 * 不按行尾钳制——残留 run 的长度不可信，宁缺勿错。
 *
 * 段首缩进（行首空白）经 [inkRange] 从句头剔掉：缩进是排版真实字符，
 * 标记区间含它时线/高亮会盖到那段空白上（真机反馈「段首的空白也有灰色
 * 背景及画线」）；区间余下全为空白时返回 null（不落墨迹）。
 */
fun decorationSpanX(
    line: ReaderPageLine,
    run: ReaderDecorationRun,
    measure: (String) -> Float,
): Pair<Float, Float>? = decorationSpanX(line, run) { _, text -> measure(text) }

/**
 * [decorationSpanX] 的逐段测量版：行内段带画笔覆盖（高亮规则的字号/字体
 * 覆盖）时按各段自己的画笔测宽，span 与字形才不错位。左缘取段起点真值
 * （[charStartX]——命中字距的段间空白不圈进首字，与完整模式元素
 * bounds.left 同口径），右缘到字形末端（[charEndX]，不吞段尾空白）。
 */
fun decorationSpanX(
    line: ReaderPageLine,
    run: ReaderDecorationRun,
    measureChunk: (chunkIndex: Int, text: String) -> Float,
): Pair<Float, Float>? = rangeSpanX(line, run.start, run.end, measureChunk)

/**
 * 行内半开区间 [start, end) → x 跨度：装饰 run 与链接 run 共用同一把尺
 * （[inkRange] 剔段首缩进、[charStartX]/[charEndX] 取真实字形边缘）。
 * 越界或空区间返回 null。
 */
internal fun rangeSpanX(
    line: ReaderPageLine,
    start: Int,
    end: Int,
    measureChunk: (chunkIndex: Int, text: String) -> Float,
): Pair<Float, Float>? {
    val text = lineText(line)
    if (start < 0 || end > text.length || start >= end) return null
    val (from, to) = inkRange(text, start, end) ?: return null
    return charStartX(line, from, measureChunk) to charEndX(line, to, measureChunk)
}

/** 链接 run → x 跨度（0.8.5 链接下划线绘制用，尺同装饰 run）。 */
fun linkSpanX(
    line: ReaderPageLine,
    link: ReaderLinkRun,
    measureChunk: (chunkIndex: Int, text: String) -> Float,
): Pair<Float, Float>? = rangeSpanX(line, link.start, link.end, measureChunk)
