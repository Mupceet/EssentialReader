package io.legado.app.eink.designsystem.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 常规与紧凑页签等高，供面板分页计算及同高返回行共用。 */
val EInkTabHeight = 44.dp

/** 兼作标题的页签上下各增加 4dp 留白。 */
val EInkProminentTabHeight = 52.dp

/** 选中指示条高度。 */
private val IndicatorHeight = 3.dp

/** 紧凑形态（二级页签）的选中指示条高度。 */
private val CompactIndicatorHeight = 2.dp

/** 页签行底部结构线高度：1dp 实灰，给下方内容一个视觉起点。 */
private val RuleHeight = 1.dp

/**
 * 文字页签行：底部一条结构线，各项等分宽度；选中项加粗 + 通底色 +
 * 文字下方一道指示条。
 *
 * 选中不只是加一条线，文字本身也进选中态（加粗、通底色；未选为次级
 * 灰、常规字重）——与列表行持久选中的表达同源（规范 §42：实心标记 +
 * 标题加粗，在墨水屏上比「去黑」可靠）。切换时行盒与基线都不变。
 *
 * **按压不做反色**：一枚页签可横跨 1/3 屏宽、高至少 44dp，整块翻黑在墨水屏上
 * 过重（真机反馈）；点页签的反馈由内容区即时切换承担。本组件因此不走
 * [io.legado.app.eink.designsystem.interaction.EInkPressBlock]。
 *
 * 指示条**不进布局**：用文字自身的实测宽度在 `drawBehind` 里画，三个
 * 页签的文字基线恒定对齐、切换不跳字。这里刻意不用
 * `Modifier.width(IntrinsicSize.Min)`——CJK 的最小固有宽度是「最短可
 * 断行宽度」即一个字宽，会把标签压成逐字竖排。
 *
 * 结构线随组件宽度通到两端：组件嵌在带横向内边距的容器里时（如
 * [io.legado.app.eink.designsystem.control.EInkDialog] 的 content 插槽），
 * 线两端会留出那段内边距——要求线通到面板边缘的场合，把本组件放到面板
 * 级插槽（[io.legado.app.eink.designsystem.control.EInkDialog] 的
 * belowTitle）。
 *
 * 无障碍：每项 `Role.Tab` 并暴露 `selected` 状态。
 *
 * @param labels 页签文案，从左到右
 * @param selectedIndex 当前选中的下标
 * @param onSelect 点击页签的回调，参数为下标
 * @param modifier 布局定位；组件在其上追加 [fillMaxWidth]
 * @param compact 紧凑形态：二级页签使用正文字号（bodyMedium），
 *   指示条 2dp；底部结构线与一级页签一致
 *   （指示条叠在线上、随组件宽度通到两端）
 * @param prominent 一级页签兼作面板标题时沿用 titleMedium，行高 52dp，仅选中项加重。
 * @param trailing 页签行末端可选操作，不参与页签等分，与页签共用底部结构线。
 */
@Composable
fun EInkTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    prominent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        // 结构线先画：垫在页签之下，选中指示条覆盖它（紧凑形态同样画线，
        // 与一级页签同效果）
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(RuleHeight)
                .background(EInkTheme.colorScheme.divider),
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { index, label ->
                EInkTab(
                    text = label,
                    selected = index == selectedIndex,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(index) },
                    compact = compact,
                    prominent = prominent && !compact,
                )
            }
            trailing?.invoke()
        }
    }
}

/**
 * 单个文字页签（[EInkTabs] 私有件）：文字垂直居中，选中时在其下方画
 * 指示条。指示条的纵坐标由「段高 + 文字盒高」折半得到段底——文字盒在
 * 段内垂直居中，其下沿即段底。
 */
@Composable
private fun EInkTab(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    compact: Boolean,
    prominent: Boolean,
) {
    val scheme = EInkTheme.colorScheme
    val contentColor = if (selected) scheme.onBackground else scheme.secondaryContent
    val density = LocalDensity.current
    val tabHeight = if (prominent) EInkProminentTabHeight else EInkTabHeight
    val tabHeightPx = with(density) { tabHeight.toPx() }
    val indicatorHeightPx = with(density) {
        (if (compact) CompactIndicatorHeight else IndicatorHeight).toPx()
    }
    Box(
        modifier = modifier
            .height(tabHeight)
            // 必须合并：与随后的点击语义同在一个布局节点上，外层语义
            // 不合并会把「选中态」和「点击动作」裂成两个读屏焦点
            .semantics(mergeDescendants = true) { this.selected = selected }
            .einkClickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EInkText(
            text = text,
            style = if (compact) EInkTheme.typography.bodyMedium else EInkTheme.typography.titleMedium,
            fontWeight = when {
                prominent && selected -> FontWeight.ExtraBold
                selected -> FontWeight.Bold
                else -> FontWeight.Normal
            },
            color = contentColor,
            modifier = Modifier.drawBehind {
                if (!selected) return@drawBehind
                val bottom = (tabHeightPx + size.height) / 2f
                drawRect(
                    color = scheme.onBackground,
                    topLeft = Offset(0f, bottom - indicatorHeightPx),
                    size = Size(size.width, indicatorHeightPx),
                )
            },
        )
    }
}
