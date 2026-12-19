package io.legado.app.eink.designsystem.content

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.R
import io.legado.app.eink.designsystem.interaction.EInkActionColors
import io.legado.app.eink.designsystem.interaction.EInkPressBlock
import io.legado.app.eink.designsystem.interaction.eInkActionColors
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 列表项（规范 §60）：标题 + 可选副文案 + 尾部槽的一行。设置入口、菜单
 * 动作、选项行等「一行一件事」的界面骨架统一由它承载。
 *
 * 两种形态由 [onClick] 决定：
 *  - 非空：整行是 [EInkPressBlock]——按压瞬时反色（规范 §35 分层反馈的
 *    唯一机制），`Role.Button`，[enabled] 为 false 时整行弱化且不可点；
 *  - null：纯布局行，不响应点击，文字取常态配色。**纯布局行的文字颜色
 *    不随 [enabled] 变化**——禁用态由尾部控件自己表达（如开关行：只有
 *    开关变灰、标签不变）。
 *
 * 结构：`Column(weight 1)` 放标题与副文案，有尾部内容时留 8dp 间隙，
 * 再放 [trailing]。副文案固定 `bodyMedium` + 次级内容色、上距 2dp。
 *
 * 参数按真实消费者开：标题字号（三档在用）、单行上限、内边距。规范 §60
 * 的 leading 槽与 selected 态目前没有消费者，不预先提供。
 *
 * @param headline 标题文案
 * @param modifier 布局定位（如固定行高 `Modifier.height(48.dp)`）；组件
 *   在其上追加 [fillMaxWidth]
 * @param onClick 点击回调；null = 纯布局行
 * @param supportingText 副文案（当前值、说明）；null 不显示
 * @param trailing 尾部内容槽，参数为随按压反色的次级内容色；默认右箭头
 *   [EInkListItemArrow]，传 null 不显示尾部
 * @param enabled 仅对可点行生效
 * @param onClickLabel 无障碍点击描述，透传给 [EInkPressBlock]
 * @param headlineStyle 标题字号样式
 * @param headlineMaxLines 标题最多行数；超出行以省略号收尾
 * @param contentPadding 行内边距（默认横 16dp、纵 8dp）
 */
@Composable
fun EInkListItem(
    headline: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    supportingText: String? = null,
    trailing: (@Composable (contentColor: Color) -> Unit)? = { EInkListItemArrow(contentColor = it) },
    enabled: Boolean = true,
    onClickLabel: String? = null,
    headlineStyle: TextStyle = EInkTheme.typography.bodyMedium,
    headlineMaxLines: Int = Int.MAX_VALUE,
    contentPadding: PaddingValues = PaddingValues(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
) {
    // 两种形态共用同一份内容：颜色只来自入参，按压反色随之一致翻转
    val content: @Composable (colors: EInkActionColors) -> Unit = { colors ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EInkText(
                    text = headline,
                    style = headlineStyle,
                    color = colors.contentColor,
                    maxLines = headlineMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supportingText != null) {
                    EInkText(
                        text = supportingText,
                        style = EInkTheme.typography.bodyMedium,
                        color = colors.secondaryContentColor,
                        modifier = Modifier.padding(top = EInkSpacing.xxs),
                    )
                }
            }
            // 无尾部内容时不留间隙：标题列占满整行宽度
            if (trailing != null) {
                Spacer(modifier = Modifier.padding(start = EInkSpacing.s))
                trailing(colors.secondaryContentColor)
            }
        }
    }
    if (onClick != null) {
        EInkPressBlock(
            onClick = onClick,
            enabled = enabled,
            onClickLabel = onClickLabel,
            modifier = modifier.fillMaxWidth(),
        ) { colors, _ ->
            content(colors)
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            content(eInkActionColors(pressed = false))
        }
    }
}

/**
 * [EInkListItem] 的默认尾部：右箭头，24dp，颜色随按压反色。箭头是行内
 * 唯一的图标，只表达「可进入」，不带无障碍描述——行的语义由文字与
 * 点击动作承担。
 *
 * @param contentColor 箭头颜色（列表项传入的次级内容色）
 */
@Composable
fun EInkListItemArrow(contentColor: Color) {
    Image(
        painter = painterResource(R.drawable.eink_ic_keyboard_arrow_right),
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        colorFilter = ColorFilter.tint(contentColor),
    )
}
