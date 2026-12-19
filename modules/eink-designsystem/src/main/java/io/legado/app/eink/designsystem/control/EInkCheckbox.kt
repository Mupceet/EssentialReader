package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 勾选方框边长（触控热区由所在行承担）。 */
private val BoxSize = 20.dp

/** 选中态中心留白方点边长。 */
private val MarkSize = 8.dp

/**
 * 勾选方框（规范 §32 Checkbox）：未选 = 1dp `outline` 描边；选中 =
 * `onSurface` 实心 + 中心一枚 `background` 色小方点（即「黑底白标」，
 * 电泳屏上 1-bit 变换最锐利）。状态立即切换，零动画。
 *
 * 本组件只负责外观，**不响应点击**：点击热区由所在整行承担——20dp 远
 * 小于触控目标下限，行级点击才是墨水屏上可用的形态。所在行用
 * `Modifier.toggleable(value = checked, role = Role.Checkbox, …)` 承担
 * 点击与勾选态语义。
 *
 * @param checked 是否勾选
 * @param modifier 布局定位（尺寸、外边距）；组件在其上追加固定边长
 */
@Composable
fun EInkCheckbox(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = EInkTheme.colorScheme
    Box(
        modifier = modifier
            .size(BoxSize)
            .then(
                if (checked) {
                    Modifier.background(colors.onSurface, EInkShapes.small)
                } else {
                    Modifier.border(1.dp, colors.outline, EInkShapes.small)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Box(
                modifier = Modifier
                    .size(MarkSize)
                    .background(colors.background, EInkShapes.small)
            )
        }
    }
}
