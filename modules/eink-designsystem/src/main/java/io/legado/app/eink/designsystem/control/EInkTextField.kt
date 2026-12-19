package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 文本输入内核（规范 §21）：只包装 [BasicTextField] 的文字样式、光标、
 * 提示与键盘选项，**不带容器**——描边、背景、内边距由调用方决定。
 *
 * E-Ink 约束：光标不闪烁由主题根的 `LocalCursorBlinkEnabled` 统一关闭，
 * 无涟漪、无浮动标签、无动画下划线。焦点请求、自动聚焦、拉起键盘等
 * 逻辑一律留在调用方（各弹框的聚焦时机不同，不属于控件）。
 *
 * 提示文字在内容为空时叠在输入内容下层（同字号、次级内容色），与输入
 * 内容共用同一位置，聚焦后不会跳位。
 *
 * 两个重载对应 [BasicTextField] 的两种值类型（同 [EInkText] 对
 * `String` / `AnnotatedString` 的先例）：需要控制选区、组合区的调用方
 * 用 [TextFieldValue]，其余用 `String`。
 *
 * 沿用值参数的 [BasicTextField] 重载（与收敛前各处调用同源，行为逐项
 * 保持）；改用状态式输入框（`TextFieldState`）需重新验证焦点、选区与
 * 密码掩码行为，不属于本组件的沉淀范围。
 *
 * @param value 当前文本
 * @param onValueChange 文本变化回调
 * @param modifier 布局定位与焦点修饰（如 `focusRequester`）
 * @param hint 内容为空时显示的提示；null 不显示
 * @param singleLine 是否单行
 * @param textStyle 文字样式；颜色固定为 `onSurface`，不受入参颜色影响
 * @param cursorBrush 光标画刷
 * @param keyboardOptions 键盘类型与输入法动作
 * @param keyboardActions 输入法动作回调
 * @param visualTransformation 文本变换（如密码掩码）
 */
@Composable
fun EInkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    singleLine: Boolean = true,
    textStyle: TextStyle = EInkTheme.typography.bodyMedium,
    cursorBrush: Brush = SolidColor(EInkTheme.colorScheme.primary),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        textStyle = textStyle.copy(color = EInkTheme.colorScheme.onSurface),
        cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        decorationBox = { innerTextField ->
            EInkTextFieldHint(
                isEmpty = value.isEmpty(),
                hint = hint,
                hintStyle = textStyle,
                singleLine = singleLine,
                innerTextField = innerTextField,
            )
        },
    )
}

/** [EInkTextField] 的 `TextFieldValue` 重载：参数语义同 `String` 重载。 */
@Composable
fun EInkTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    singleLine: Boolean = true,
    textStyle: TextStyle = EInkTheme.typography.bodyMedium,
    cursorBrush: Brush = SolidColor(EInkTheme.colorScheme.primary),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        textStyle = textStyle.copy(color = EInkTheme.colorScheme.onSurface),
        cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        decorationBox = { innerTextField ->
            EInkTextFieldHint(
                isEmpty = value.text.isEmpty(),
                hint = hint,
                hintStyle = textStyle,
                singleLine = singleLine,
                innerTextField = innerTextField,
            )
        },
    )
}

/**
 * 输入区装饰：提示文字与输入内容叠放在同一盒子里。单行输入垂直居中
 * 对齐（与胶囊等定高容器配合），多行输入顶对齐。
 */
@Composable
private fun EInkTextFieldHint(
    isEmpty: Boolean,
    hint: String?,
    hintStyle: TextStyle,
    singleLine: Boolean,
    innerTextField: @Composable () -> Unit,
) {
    Box(
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
    ) {
        if (isEmpty && hint != null) {
            EInkText(
                text = hint,
                style = hintStyle,
                color = EInkTheme.colorScheme.onSurfaceVariant,
            )
        }
        innerTextField()
    }
}
