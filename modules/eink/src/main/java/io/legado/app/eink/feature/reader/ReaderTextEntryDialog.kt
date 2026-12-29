package io.legado.app.eink.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.control.EInkDialog
import io.legado.app.eink.designsystem.control.EInkTextField
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 文本录入弹框（排版分段判断符 / 正则、高亮规则名称 / 正则等）：初始选区置
 * 行尾、打开即聚焦；[multiline] 时编辑区支持多行（正则）。[validate] 返回
 * 错误文案（null = 合法）——不合法时
 * 「确定」禁用并显示原因，不写入；错误只在用户改动过之后才显示，避免
 * 一打开就报错。
 *
 * 形态同书架分组名编辑弹框（GroupNameEditDialog），输入行走设计系统
 * [EInkTextField]。
 *
 * [supportingText] 是输入框下的固定说明（数值格用它显示输入范围）；
 * [keyboardOptions] 供数值输入切到数字键盘。两者默认关闭，不影响文本录入。
 */
@Composable
internal fun ReaderTextEntryDialog(
    title: String,
    initial: String,
    confirmText: String,
    validate: (String) -> String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    /** 编辑弹框默认铺整屏纱罩淡出下层；无需纱罩时显式传 false。 */
    scrim: Boolean = true,
    /** 编辑区支持多行（正则等长表达式）。 */
    multiline: Boolean = false,
    /** 输入框下方的固定说明（如数值输入范围）；null 不显示。 */
    supportingText: String? = null,
    /** 输入法键盘类型；数值输入传数字键盘。 */
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    var textValue by remember(initial) {
        mutableStateOf(
            TextFieldValue(
                text = initial,
                selection = TextRange(initial.length),
            )
        )
    }
    var edited by remember(initial) { mutableStateOf(false) }
    val error = validate(textValue.text).takeIf { edited }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(initial) { focusRequester.requestFocus() }
    EInkDialog(
        onDismiss = onDismiss,
        title = title,
        confirmText = confirmText,
        onConfirm = if (validate(textValue.text) != null) null else ({ onConfirm(textValue.text) }),
        scrim = scrim,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
        ) {
            EInkTextField(
                value = textValue,
                onValueChange = {
                    textValue = it
                    edited = true
                },
                textStyle = EInkTheme.typography.bodyLarge,
                cursorBrush = SolidColor(EInkTheme.colorScheme.onSurface),
                singleLine = !multiline,
                keyboardOptions = keyboardOptions,
                // 文本域自带焦点节点：仅挂 focusRequester（勿加 focusable，
                // 会另立焦点节点抢走 requestFocus，文本域仍无光标）
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (multiline) Modifier.heightIn(min = 96.dp) else Modifier)
                    .focusRequester(focusRequester),
            )
            if (supportingText != null) {
                EInkText(
                    text = supportingText,
                    style = EInkTheme.typography.labelMedium,
                    color = EInkTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = EInkSpacing.xs),
                )
            }
            if (error != null) {
                EInkText(
                    text = error,
                    style = EInkTheme.typography.labelMedium,
                    color = EInkTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = EInkSpacing.xs),
                )
            }
        }
    }
}
