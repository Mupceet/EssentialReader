package io.legado.app.eink.designsystem.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.eink.designsystem.interaction.EInkPressBlock
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 操作栏文本标签开关的环境值：false 时带 [label] 的按钮降级为纯图标
 * 形态（图标尺寸回 28dp、Image 无障碍描述恢复）。默认 true（图标+文本）。
 * 由应用根部从 GlobalSettings.operationBarLabels（快照档）读取后提供，
 * 切换即全栏重组生效。
 */
val LocalOperationBarLabelsEnabled = staticCompositionLocalOf { true }

/**
 * 操作栏图标按钮（公共组件，规范 §35/§42 操作条图标按钮层）。
 *
 * 形态（2026-12-20 UX 改版）：
 *  - [label] 非 null：「图标 + 文本」竖排按钮——图标在上（[LabeledIconSize]）、
 *    固定标签档文本在下（12sp，见文件尾标签字号常量），整体居中；动作
 *    按钮的默认形态，全部操作栏动作按钮统一带文本。纯图标保留给语义
 *    自明的按钮：底栏 Tab（图标对表达选中态）、翻页箭头胶囊。文本与
 *    图标同源配色（[colors.contentColor]），随按压反色、选中实心块反白、
 *    禁用中灰；
 *  - [label] 为 null：纯图标按钮（改版前唯一形态，保留给组件预览等场景）。
 *
 * 尺寸：高度默认撑满底部通用操作栏 [EInkOperationBar]（56dp），
 * 可用 [height]/[iconSize] 覆写。带文本形态在 56dp 内竖排两行块
 * （24dp 图标 + 2dp 间距 + 16sp 行高 = 42dp，上下各 7dp），栏高与
 * 改版前一致（真机反馈：周边不留旷边）。宽度默认自适应（[width] 传 null）：
 * 假设 [AdaptiveButtonCount] 枚按钮均分屏幕宽度；屏幕足够宽
 * （均分结果超过收敛上限）时收敛为「高度 × [LocalOperationBarWidthRatio]」，
 * 避免宽屏上按钮过宽。收敛倍数默认 1.7（约 95dp，底部操作栏规格）；
 * 顶栏（EInkTopBar 动作模式）经该环境值降为 [TopBarWidthRatio]
 * （1 倍，宽度与高度一致的方形触摸区）。带文本按钮的标签 ≤3 字
 * （12sp 下约 36dp），收敛宽度恒可容纳。
 *
 * 无障碍：带 [label] 时语义名由文本承载（[Image] 的 contentDescription
 * 置 null，避免读屏重复播报），[contentDescription] 转为动作标签
 * （onClickLabel），可保留比标签更完整的动作描述（如「刷新本章」）。
 *
 * 分层反馈（规范 §35/§42）：
 *  - 选中：提供 [selectedIcon] 填充变体素材（`_e`/`_s` 素材对）时，
 *    容器保持白底，仅图标切换为填充变体；未提供素材对时保持
 *    实心色块（primary/onPrimary）选中。无选中语义的按钮（如返回）
 *    不传 [selectedIcon] 且 [selected] 恒为 false；
 *  - 按压：瞬时反色（容器 onSurface / 图标与文本 surface，含 120ms 最短
 *    保持），按压期间覆盖选中样式；
 *  - 禁用：中灰 disabledContent，容器透明。
 */
@Composable
fun EInkOperationBarIcon(
    icon: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedIcon: Painter? = null,
    label: String? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    role: Role = Role.Button,
    width: Dp? = null,
    height: Dp = DefaultHeight,
    iconSize: Dp? = null,
) {
    // 宽度自适应：min(屏幕宽 / 5, 收敛倍数 × 高度)。手机类窄屏均分
    // 屏宽（触控目标仍 ≥48dp），宽屏收敛为固定规格；收敛倍数由所属
    // 操作条经 [LocalOperationBarWidthRatio] 覆写（顶栏 1.0 方形、底栏
    // 默认 1.7）。
    // 屏宽优先取操作栏实测布局宽（LocalOperationBarAvailableWidth，旋转
    // 即时更新）；栏外（顶栏动作等）回落 Configuration——其受收敛上限
    // 约束，configChanges 下滞后值不致溢出
    val screenWidth = LocalOperationBarAvailableWidth.current
        ?: LocalConfiguration.current.screenWidthDp.dp
    val resolvedWidth = width ?: minOf(
        screenWidth / AdaptiveButtonCount,
        height * LocalOperationBarWidthRatio.current
    )
    // 文本标签显隐：label 非 null 且开关开启才走带文本形态；开关关闭
    // （LocalOperationBarLabelsEnabled = false）降级纯图标——图标尺寸回
    // 28dp、Image 无障碍描述恢复（纯图标形态下语义名只能由 Image 承载）
    val showLabel = label != null && LocalOperationBarLabelsEnabled.current
    // 图标尺寸：显式传入优先；缺省时纯图标形态 28dp（与 48dp 按钮配
    // 24dp 图标同比例），带文本形态降为 24dp——文本已锚定语义，图标
    // 让出一档保持两行块的重心平衡
    val resolvedIconSize = iconSize
        ?: if (showLabel) LabeledIconSize else DefaultIconSize
    // 有素材对时选中只切换素材，配色保持白底（selected 不入配色解析）；
    // 无素材对时选中回落实心色块（按压反色块原语共享配色，规范 §35）
    EInkPressBlock(
        onClick = onClick,
        modifier = modifier
            .width(resolvedWidth)
            .height(height),
        enabled = enabled,
        selected = selected && selectedIcon == null,
        role = role,
        onClickLabel = contentDescription,
    ) { colors, _ ->
        if (!showLabel) {
            Image(
                painter = if (selected && selectedIcon != null) selectedIcon else icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(resolvedIconSize),
                colorFilter = ColorFilter.tint(colors.contentColor)
            )
        } else {
            // 图标 + 文本竖排：语义名由文本承载（Image 无障碍描述置 null，
            // 见 KDoc 无障碍段），contentDescription 经 onClickLabel 保留
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Image(
                    painter = if (selected && selectedIcon != null) selectedIcon else icon,
                    contentDescription = null,
                    modifier = Modifier.size(resolvedIconSize),
                    colorFilter = ColorFilter.tint(colors.contentColor)
                )
                Spacer(modifier = Modifier.height(LabelIconGap))
                // 12sp 标签是 MIN_FONT_SIZE（14sp）钳制的唯一明示豁免：
                // 固定 UI 语汇（≤3 字操作名）+ 图标冗余表达 + 2026-12-20
                // UX 改版裁定，不走 EInkText 的内容文本下限
                BasicText(
                    text = label,
                    style = EInkTheme.typography.labelSmall.copy(
                        color = colors.contentColor,
                        fontSize = LabelFontSize,
                        lineHeight = LabelLineHeight,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

/** 默认尺寸对齐底部通用操作栏（EInkOperationBar，56dp 高），需与该组件 BarHeight 保持同步。 */
private val DefaultHeight = 56.dp

/** 宽度自适应基准：假设的操作条按钮数量（均分屏幕宽度）。 */
private const val AdaptiveButtonCount = 5

/** 宽度收敛上限相对高度的倍数（约 95dp，暂定可微调）。 */
private const val DefaultWidthRatio = 1.7f

/** 底部操作栏图标按钮的宽度收敛上限，供响应式槽位计算封顶（与组件内规则同源）。 */
val OperationBarIconButtonMaxWidth: Dp = DefaultHeight * DefaultWidthRatio

/** 顶栏动作按钮宽度收敛倍数：1.0 即宽度与高度一致的方形触摸区（56 × 56dp）。 */
const val TopBarWidthRatio = 1.0f

/** 宽度收敛倍数的环境覆写：所属操作条（顶栏/底栏）经 CompositionLocalProvider 提供，默认 [DefaultWidthRatio]。 */
val LocalOperationBarWidthRatio = staticCompositionLocalOf { DefaultWidthRatio }

/** 默认图标尺寸：纯图标形态沿用改版前规格（28dp）。 */
private val DefaultIconSize = 28.dp

/** 带文本形态的图标尺寸：24dp，文本已锚定语义，图标让一档保持重心平衡。 */
private val LabeledIconSize = 24.dp

/** 带文本形态的图标与标签间距。 */
private val LabelIconGap = 2.dp

/** 操作栏标签字号：12sp，低于设计系统 14sp 下限的操作栏明示豁免（见组件内注释）。 */
private val LabelFontSize = 12.sp

/** 操作栏标签行高：与 14sp labelSmall 的行距同源；56dp 栏高内两行块（42dp）上下各留 7dp。 */
private val LabelLineHeight = 16.sp
