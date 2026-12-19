package io.legado.app.eink.designsystem.control

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.R
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 搜索输入条（搜索页）：聚焦时拉起输入法，右侧为动作槽（搜索/停止按钮）。
 *
 * @param onImeAction 输入法"搜索"键回调（与点击搜索按钮同一触发）
 * @param autoFocus 进入即聚焦并拉起输入法
 * @param onClear 输入框内一键清空回调：非空且有输入时在胶囊右端显示 ✕ 图标
 */
@Composable
fun EInkSearchInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "搜索书名 / 作者",
    onImeAction: () -> Unit = {},
    autoFocus: Boolean = false,
    onClear: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) {
        // 只在该搜索条首次进入时自动聚焦拉起输入法；从详情页等返回时
        // 不再抢焦点（rememberSaveable 跨返回保留），除非用户主动点击输入框。
        var autoFocused by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(focusRequester) {
            if (!autoFocused) {
                autoFocused = true
                runCatching { focusRequester.requestFocus() }
            }
        }
    }
    SearchBarShell(
        modifier = modifier,
        input = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EInkSpacing.m),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 输入内核占满胶囊高度：点击热区与收敛前一致（原文本域覆盖
                // 整个内层行），文字由内核垂直居中，位置不变
                EInkTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .focusRequester(focusRequester),
                    hint = hint,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onImeAction() }),
                )
                if (onClear != null && value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .padding(start = EInkSpacing.s)
                            .einkClickable(
                                role = Role.Button,
                                onClickLabel = "清空输入",
                                onClick = onClear,
                            )
                            .padding(EInkSpacing.s),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.eink_ic_close),
                            contentDescription = null,
                            modifier = Modifier.size(ClearIconSize),
                            colorFilter = ColorFilter.tint(
                                EInkTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        },
        trailing = action
    )
}

/**
 * 搜索条外壳：64dp 行高 + 16dp 水平内边距 + 44dp 描边输入框 + 可选尾部动作。
 */
@Composable
private fun SearchBarShell(
    modifier: Modifier = Modifier,
    input: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SearchBarHeight)
            .padding(horizontal = EInkSpacing.m),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(SearchInputHeight)
                .border(
                    width = 1.dp,
                    color = EInkTheme.colorScheme.outline,
                    shape = EInkShapes.capsule
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            input()
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(EInkSpacing.m))
            trailing()
        }
    }
}

private val SearchBarHeight = 64.dp
private val SearchInputHeight = 44.dp

/** 输入框内清空 ✕ 图标尺寸（44dp 胶囊内，热区由两侧 8dp 内边距扩展）。 */
private val ClearIconSize = 20.dp
