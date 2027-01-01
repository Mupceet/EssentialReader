package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.content.MIN_FONT_SIZE
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 多状态分段按钮（2026-10-17 沉淀；消费者：底部调整面板显隐开关、
 * 阅读设置面板水波纹档位等多档互斥项）。
 *
 * 形态：相连多段——**轨道整体仅左右两端圆角**，段间结合处无分割线、
 * 无圆角（通高矩形）；**选中段为正常圆角矩形实心高亮**（四角圆角、
 * 2dp 内缩，onSurface 底 + background 反色字）；未选中段透明底 onSurface 字。
 * 选中高亮覆盖整段（包括 [optionMinWidth] 撑出的宽度），不会在短文案段里
 * 缩成只包住文字的小块。
 * 轨道宽度两模式（[distributeEvenly]）：定宽均分（消费方传定宽
 * modifier，段 weight 均分、高亮铺满整段）；内容自适应（各段按
 * 文案收紧、轨道随内容收缩——消费方不得给轨道传 weight /
 * fillMaxWidth，否则会撑满可用最大宽，挤掉兄弟段与同行标签；
 * 内部高亮用 matchParentSize 只覆盖实际段宽）。
 * 自适应模式可用 [optionHorizontalPadding] 收紧每段留白，[optionMinWidth]
 * 给短文案一个最小触控宽度；两者默认值保持原有口径。
 * 定宽均分模式可启用 [autoShrinkText]：段文案放不下时不裁字，整排统一收缩
 * 字号（决策见 [resolveSegmentTextShrink]）——优先收字号；缩到 14sp 全局下限
 * （[MIN_FONT_SIZE]）后，两种选中态统一改按未选中态边距再收；到下限仍放不下
 * 钉在下限、交给省略号兜底。所有段同一字号，不会因选中态边距差、文案长短差
 * 出现段间大小不一。阅读排版首层面板的字体四段行（手机窄屏放不下）启用；
 * 其余消费方维持原行为。自适应模式下本参数为 no-op。
 * E-Ink 约束：静态单帧、零动画零阴影。
 *
 * [height] 默认 36dp（与 EInkButton 默认同高）；消费方在宽屏上可放大到
 * 40 / 44dp，均分与自适应两种模式都按该高度测量。
 */
@Composable
fun EInkSegmentedButton(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    // true=各段均分给定宽度（定宽消费方，如书架 ChoiceRow）；
    // false=各段按文案收紧、轨道随内容收缩（不定宽消费方，如阅读
    // 面板水波纹档位行——weight 会强制各段吃满余宽挤没同行标签）
    distributeEvenly: Boolean = true,
    /** 自适应模式（[distributeEvenly] 为 false）下每段文案两侧的留白；默认沿用原口径。 */
    optionHorizontalPadding: Dp = EInkSpacing.s,
    /** 自适应模式下每段的最小宽度；0 表示不额外设下限。定宽均分模式不受影响。 */
    optionMinWidth: Dp = 0.dp,
    /** 分段轨道高度（默认 36dp）。 */
    height: Dp = 36.dp,
    /** 定宽均分模式下段文案放不下时整排统一收缩字号；自适应模式下为 no-op。 */
    autoShrinkText: Boolean = false,
) {
    val colors = EInkTheme.colorScheme
    val container = modifier
        .height(height)
        .border(1.dp, colors.outline, EInkShapes.medium)
    if (autoShrinkText && distributeEvenly) {
        // 收缩决策需要轨道定宽：weight 消费方 incoming constraints 即最终宽度
        BoxWithConstraints(modifier = container) {
            val shrink = rememberSegmentTextShrink(
                options = options,
                trackWidth = maxWidth,
                base = EInkTheme.typography.bodyMedium,
            )
            EInkSegmentedTrack(
                options = options,
                selectedIndex = selectedIndex,
                onSelect = onSelect,
                distributeEvenly = true,
                optionHorizontalPadding = optionHorizontalPadding,
                optionMinWidth = optionMinWidth,
                shrink = shrink,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        EInkSegmentedTrack(
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            distributeEvenly = distributeEvenly,
            optionHorizontalPadding = optionHorizontalPadding,
            optionMinWidth = optionMinWidth,
            shrink = null,
            modifier = container,
        )
    }
}

/** 分段轨道：相连多段 + 选中实心高亮，渲染口径与未收缩时完全一致。 */
@Composable
private fun EInkSegmentedTrack(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    distributeEvenly: Boolean,
    optionHorizontalPadding: Dp,
    optionMinWidth: Dp,
    shrink: SegmentTextShrink?,
    modifier: Modifier = Modifier,
) {
    val colors = EInkTheme.colorScheme
    Row(modifier = modifier) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            Box(
                modifier = (if (distributeEvenly) Modifier.weight(1f) else Modifier)
                    .then(
                        if (!distributeEvenly && optionMinWidth > 0.dp) {
                            Modifier.widthIn(min = optionMinWidth)
                        } else {
                            Modifier
                        }
                    )
                    .fillMaxHeight()
                    .einkClickable(
                        enabled = true,
                        role = Role.Button,
                        onClickLabel = option,
                    ) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                // 选中高亮用 matchParentSize 覆盖实际段宽：定宽均分时铺满整段，
                // 自适应时也不会被 optionMinWidth 撑出的空白留在高亮外。
                if (selected) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(
                                start = if (index == 0) 2.dp else 0.dp,
                                end = if (index == options.lastIndex) 2.dp else 0.dp,
                                top = 2.dp,
                                bottom = 2.dp,
                            )
                            .background(colors.onSurface, EInkShapes.medium),
                    )
                }
                EInkText(
                    text = option,
                    fontSize = shrink?.fontSize ?: TextUnit.Unspecified,
                    style = if (shrink != null) {
                        EInkTheme.typography.bodyMedium.copy(lineHeight = shrink.lineHeight)
                    } else {
                        EInkTheme.typography.bodyMedium
                    },
                    color = if (selected) colors.background else colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    // 收缩到下限仍放不下时省略收尾；原字号路径维持裁切原状
                    overflow = if (shrink != null) TextOverflow.Ellipsis else TextOverflow.Clip,
                    // 定宽均分：未选中态收窄边距（宽度紧张时保证四字完整
                    // 显示）；自适应：统一 s 边距，切换选中不改段宽。
                    // 收缩命中 14sp 下限后两种选中态统一按未选中态边距，
                    // 让同一字号在选中态也放得下
                    modifier = Modifier.padding(
                        horizontal = shrink?.uniformPadding
                            ?: if (distributeEvenly) {
                                if (selected) EInkSpacing.s else EInkSpacing.xxs
                            } else {
                                optionHorizontalPadding
                            },
                    ),
                )
            }
        }
    }
}

/** 定宽均分模式收缩后的段文案字号档；[uniformPadding] 非空表示两种选中态都按它渲染。 */
internal data class SegmentTextShrink(
    val fontSize: TextUnit,
    val lineHeight: TextUnit,
    val uniformPadding: Dp? = null,
)

/**
 * 分段按钮统一字号收缩决策（纯计算，不碰文本渲染，可单测）。
 *
 * 已知每段宽 [trackWidth] / 段数与最宽段文案的实测像素宽 [widestTextPx]：
 * - 原字号按选中态边距（s）预算放得下 → null（维持现状）；
 * - 放不下则整排收字号，行高按同一比例收缩；未跌破 [MIN_FONT_SIZE] 前，
 *   两种选中态边距不变（预算按更宽的选中态边距算，未选中态有富余）；
 * - 收到下限仍放不下 → 两种选中态统一改按未选中态边距（xxs）再收；
 * - 到下限仍放不下 → 钉在下限（省略号由渲染侧兜底）。
 */
internal fun resolveSegmentTextShrink(
    base: TextStyle,
    trackWidth: Dp,
    optionCount: Int,
    widestTextPx: Float,
    density: Density,
): SegmentTextShrink? {
    val baseSize = base.fontSize
    val baseLineHeight = base.lineHeight
    if (optionCount <= 0 || widestTextPx <= 0f || !trackWidth.value.isFinite() ||
        !baseSize.isSp || !baseLineHeight.isSp
    ) {
        return null
    }
    val perSegment = trackWidth / optionCount
    val selectedBudget = with(density) { (perSegment - EInkSpacing.s * 2).toPx() }
    val ratio = selectedBudget / widestTextPx
    if (ratio >= 1f) return null
    val fitted = baseSize * ratio
    if (fitted >= MIN_FONT_SIZE) {
        return SegmentTextShrink(fitted, baseLineHeight * ratio)
    }
    // 选中态边距预算收到 14sp 以下：改按未选中态边距统一两态再收
    val looseBudget = with(density) { (perSegment - EInkSpacing.xxs * 2).toPx() }
    val looseRatio = looseBudget / widestTextPx
    val looseFitted = baseSize * looseRatio
    return if (looseFitted >= MIN_FONT_SIZE) {
        SegmentTextShrink(looseFitted, baseLineHeight * looseRatio, uniformPadding = EInkSpacing.xxs)
    } else {
        SegmentTextShrink(
            fontSize = MIN_FONT_SIZE,
            lineHeight = baseLineHeight * looseRatio.coerceAtMost(1f),
            uniformPadding = EInkSpacing.xxs,
        )
    }
}

/** 按当前轨道定宽测出最宽段文案并算收缩决策；轨道 / 文案 / 样式不变即复用。 */
@Composable
private fun rememberSegmentTextShrink(
    options: List<String>,
    trackWidth: Dp,
    base: TextStyle,
): SegmentTextShrink? {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(options, trackWidth, base, textMeasurer, density) {
        val widest = options.maxOfOrNull { textMeasurer.measure(it, base).size.width }?.toFloat()
            ?: return@remember null
        resolveSegmentTextShrink(base, trackWidth, options.size, widest, density)
    }
}
