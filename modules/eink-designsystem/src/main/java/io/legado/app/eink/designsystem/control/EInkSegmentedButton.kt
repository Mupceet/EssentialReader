package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkText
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
) {
    val colors = EInkTheme.colorScheme
    Row(
        modifier = modifier
            .height(height)
            .border(1.dp, colors.outline, EInkShapes.medium),
    ) {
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
                    style = EInkTheme.typography.bodyMedium,
                    color = if (selected) colors.background else colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    // 定宽均分：未选中态收窄边距（宽度紧张时保证四字完整
                    // 显示）；自适应：统一 s 边距，切换选中不改段宽
                    modifier = Modifier.padding(
                        horizontal = if (distributeEvenly) {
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
