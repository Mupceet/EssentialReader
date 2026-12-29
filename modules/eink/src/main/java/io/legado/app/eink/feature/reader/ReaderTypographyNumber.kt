package io.legado.app.eink.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.interaction.EInkPressBlock
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkTheme
import kotlin.math.abs

/**
 * 数值格的直接录入请求：弹框打开时把当前值、档位范围、文案和写入口
 * 一起交出去，主弹框据此模态输入；格本身不持有输入状态。
 */
internal data class ReaderNumberEdit(
    val label: String,
    val currentValue: Int,
    val valueRange: IntRange,
    val valueLabel: (Int) -> String,
    val onSetValue: (Int) -> Unit,
)

private val NumberInInput = Regex("^[+-]?(?:\\d+(?:[.,]\\d*)?|[.,]\\d+)$")
private val NumberInLabel = Regex("[-+]?\\d+(?:[.,]\\d+)?")

/** 标签里第一个数值的文本（供输入框初值）：去掉正号和单位，负号保留。 */
internal fun readerNumberText(label: String): String? =
    NumberInLabel.find(label)?.value?.replace(',', '.')?.removePrefix("+")

/** 输入范围提示：直接用档位两端的文案，带单位的字段也能读。 */
internal fun readerNumberRangeText(valueRange: IntRange, valueLabel: (Int) -> String): String =
    "${valueLabel(valueRange.first)} ~ ${valueLabel(valueRange.last)}"

internal sealed interface ReaderNumberInputResult {
    data class Accepted(val value: Int) : ReaderNumberInputResult
    data class Rejected(val message: String) : ReaderNumberInputResult
}

/**
 * 把用户输入的数值映射回档位：允许带正负号、小数和本地化逗号；
 * 范围外拒绝，范围内落到最近的档位。范围两端文案不匹配时落到索引兜底。
 */
internal fun parseReaderNumberInput(
    text: String,
    valueRange: IntRange,
    valueLabel: (Int) -> String,
): ReaderNumberInputResult {
    val raw = text.trim()
    if (!NumberInInput.matches(raw)) {
        return ReaderNumberInputResult.Rejected("请输入数字")
    }
    val input = raw.replace(',', '.').toDoubleOrNull()
        ?: return ReaderNumberInputResult.Rejected("请输入数字")
    val first = readerNumberText(valueLabel(valueRange.first))?.toDoubleOrNull()
    val last = readerNumberText(valueLabel(valueRange.last))?.toDoubleOrNull()
    if (first != null && last != null) {
        val min = minOf(first, last)
        val max = maxOf(first, last)
        if (input < min - NumberTolerance || input > max + NumberTolerance) {
            return ReaderNumberInputResult.Rejected("超出范围")
        }
    }
    var bestIndex = valueRange.first
    var bestDistance = Double.MAX_VALUE
    for (index in valueRange) {
        val labelValue = readerNumberText(valueLabel(index))?.toDoubleOrNull() ?: continue
        val distance = abs(labelValue - input)
        if (distance < bestDistance) {
            bestDistance = distance
            bestIndex = index
        }
    }
    if (bestDistance == Double.MAX_VALUE) {
        return ReaderNumberInputResult.Rejected("该设置不支持直接输入")
    }
    return ReaderNumberInputResult.Accepted(bestIndex)
}

/** 输入值与档位文案比较时的浮点容差。 */
private const val NumberTolerance = 1e-4

/**
 * 紧凑数值步进控件：左「−」、中间当前值、右「＋」。
 * 中间值是唯一的写入口：点开数值输入弹框，不再拖动。左右只做单档增减。
 * [sideButtonWidth] / [height] 由弹框按内容宽度选档（手机紧凑、宽屏放大）。
 * [glyphStyle] 由调用方按同一档位选择，宽档同步放大「− / ＋」字形。
 */
@Composable
internal fun ReaderNumberStepper(
    label: String,
    valueText: String,
    valueWidth: Dp,
    sideButtonWidth: Dp = ReaderNumberSideButtonWidth,
    height: Dp = ReaderControlHeight,
    glyphStyle: TextStyle,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onEditValue: () -> Unit,
    modifier: Modifier = Modifier,
    decrementEnabled: Boolean = true,
    incrementEnabled: Boolean = true,
) {
    val scheme = EInkTheme.colorScheme
    Row(
        modifier = modifier.height(height),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(
            glyph = "−",
            width = sideButtonWidth,
            height = height,
            style = glyphStyle,
            enabled = decrementEnabled,
            onClickLabel = "减小$label",
            onClick = onDecrement,
        )
        EInkPressBlock(
            onClick = onEditValue,
            modifier = Modifier
                .width(valueWidth)
                .height(height),
            selected = true,
            shape = EInkShapes.small,
            role = Role.Button,
            onClickLabel = "输入$label，当前$valueText",
        ) { colors, pressed ->
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        color = if (pressed) scheme.surface else Color.Transparent,
                        shape = EInkShapes.small,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                EInkText(
                    text = valueText,
                    color = if (pressed) scheme.onSurface else colors.contentColor,
                    style = EInkTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        StepButton(
            glyph = "＋",
            width = sideButtonWidth,
            height = height,
            style = glyphStyle,
            enabled = incrementEnabled,
            onClickLabel = "增大$label",
            onClick = onIncrement,
        )
    }
}

@Composable
private fun StepButton(
    glyph: String,
    width: Dp,
    height: Dp,
    style: TextStyle,
    enabled: Boolean,
    onClickLabel: String,
    onClick: () -> Unit,
) {
    EInkPressBlock(
        onClick = onClick,
        modifier = Modifier
            .width(width)
            .height(height),
        enabled = enabled,
        role = Role.Button,
        onClickLabel = onClickLabel,
    ) { colors, _ ->
        EInkText(
            text = glyph,
            color = colors.contentColor,
            style = style,
            maxLines = 1,
        )
    }
}
