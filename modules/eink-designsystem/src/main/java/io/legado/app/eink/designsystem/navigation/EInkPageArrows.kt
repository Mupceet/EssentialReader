package io.legado.app.eink.designsystem.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.R
import io.legado.app.eink.designsystem.interaction.EInkPressBlock
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 统一的上/下翻页箭头组件。
 *
 * 视觉样式：上下箭头共同包在一个胶囊（长圆）边框内，中间用竖线分隔；
 * 竖线贯通胶囊上下边。单个箭头为宽 60dp、高 40dp 的触控目标，
 * 不可用时置灰，按下瞬时反色（最短保持 120ms，规范 §35）。
 *
 * [compact] 为真时去掉胶囊描边与中间竖线，按钮和图标收小，用于内容密集的
 * 弹框翻页区；默认形态与使用方保持原样。
 */
@Composable
fun EInkPageArrows(
    pageUpEnabled: Boolean,
    pageDownEnabled: Boolean,
    onPageUp: () -> Unit,
    onPageDown: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val scheme = EInkTheme.colorScheme
    val touchTarget = if (compact) CompactArrowTouchTarget else ArrowTouchTarget
    val buttonWidth = if (compact) CompactArrowButtonWidth else ArrowButtonWidth
    val iconSize = if (compact) CompactArrowIconSize else ArrowIconSize
    Row(
        modifier = modifier
            .height(touchTarget)
            .then(
                if (compact) {
                    Modifier
                } else {
                    Modifier
                        .clip(CircleShape)
                        .background(Color.Transparent)
                        .border(width = CapsuleBorder, color = scheme.outline, shape = CircleShape)
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PageArrowIcon(
            iconRes = R.drawable.eink_ic_keyboard_arrow_left,
            enabled = pageUpEnabled,
            contentDescription = "上一页",
            onClick = onPageUp,
            buttonWidth = buttonWidth,
            touchTarget = touchTarget,
            iconSize = iconSize,
        )
        if (!compact) {
            Box(
                modifier = Modifier
                    .width(DividerWidth)
                    .height(ArrowTouchTarget)
                    .background(scheme.outline)
            )
        }
        PageArrowIcon(
            iconRes = R.drawable.eink_ic_keyboard_arrow_right,
            enabled = pageDownEnabled,
            contentDescription = "下一页",
            onClick = onPageDown,
            buttonWidth = buttonWidth,
            touchTarget = touchTarget,
            iconSize = iconSize,
        )
    }
}

@Composable
private fun PageArrowIcon(
    iconRes: Int,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    buttonWidth: Dp,
    touchTarget: Dp,
    iconSize: Dp,
) {
    // 按压反色块原语（120ms 最短保持 + 配色解析内聚，规范 §35）
    EInkPressBlock(
        onClick = onClick,
        enabled = enabled,
        onClickLabel = contentDescription,
        modifier = Modifier
            .width(buttonWidth)
            .height(touchTarget),
    ) { colors, _ ->
        Image(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            colorFilter = ColorFilter.tint(colors.contentColor)
        )
    }
}

/** 箭头按钮高度 / 胶囊高度。 */
private val ArrowTouchTarget = 40.dp

/** 单个箭头按钮宽度。 */
private val ArrowButtonWidth = 60.dp

/** 图标显示尺寸。 */
private val ArrowIconSize = 24.dp

/** 胶囊边框宽度。 */
private val CapsuleBorder = 1.dp

/** 上下箭头之间的竖向分隔线宽度。 */
private val DividerWidth = 1.dp

/** 紧凑形态的按钮高度。 */
private val CompactArrowTouchTarget = 36.dp

/** 紧凑形态的单个按钮宽度。 */
private val CompactArrowButtonWidth = 40.dp

/** 紧凑形态的图标尺寸。 */
private val CompactArrowIconSize = 18.dp

/** 翻页胶囊总宽（2 × 箭头按钮 + 竖线），供承载层做底部槽位空间判定。 */
val EInkPageArrowsWidth: Dp = ArrowButtonWidth * 2 + DividerWidth
