package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkListItem
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 尾部开关块宽度：容纳两字文案并留白，与现有各屏一致。 */
private val SwitchWidth = 64.dp

/**
 * 开关行（规范 §32 Switch）：左侧标签 + 可选副文案，尾部「开 / 关」块
 * 即开关本体。状态立即切换，无动画滑块。
 *
 * **只有尾部开关可点，整行不响应点击**（沿用现有各屏的触摸行为）。
 * 尾部块是选中态的 [EInkButton]：开启时轨道内缩实心（反色字），关闭
 * 时描边轨道；`Role.Switch`。
 *
 * 无障碍：开关块的无障碍名称是标签，状态是「开 / 关」文案的
 * `stateDescription`，读屏播报「标签，开关，开」——此前开关块只有
 * 「开 / 关」两个字，听不出是哪一项。
 *
 * 禁用时只有开关块弱化，标签与副文案颜色不变（[EInkListItem] 的纯布局
 * 行不随 `enabled` 变色）。
 *
 * @param checked 当前开关状态
 * @param onToggle 点击开关的回调（翻转由调用方提交）
 * @param label 标签文案
 * @param modifier 布局定位（如固定行高）；组件在其上追加 `fillMaxWidth`
 * @param description 副文案（行为说明）；null 不显示
 * @param enabled 开关是否可用
 * @param labelStyle 标签字号样式
 * @param contentPadding 行内边距
 * @param checkedText 开启态文案
 * @param uncheckedText 关闭态文案
 */
@Composable
fun EInkSwitchRow(
    checked: Boolean,
    onToggle: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
    labelStyle: TextStyle = EInkTheme.typography.titleMedium,
    contentPadding: PaddingValues = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.m),
    checkedText: String = "开",
    uncheckedText: String = "关",
) {
    EInkListItem(
        headline = label,
        modifier = modifier,
        supportingText = description,
        headlineStyle = labelStyle,
        contentPadding = contentPadding,
        trailing = {
            EInkButton(
                text = if (checked) checkedText else uncheckedText,
                onClick = onToggle,
                enabled = enabled,
                selected = checked,
                role = Role.Switch,
                // 必须合并：按钮的点击语义与这里同在一个布局节点上，外层
                // 语义不合并会裂成「只有名称」和「只有点击动作」两个焦点
                modifier = Modifier
                    .width(SwitchWidth)
                    .semantics(mergeDescendants = true) {
                        contentDescription = label
                        stateDescription = if (checked) checkedText else uncheckedText
                    },
            )
        },
    )
}
