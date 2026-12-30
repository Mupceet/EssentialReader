package io.legado.app.eink.designsystem.control

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.legado.app.eink.designsystem.content.EInkHorizontalDivider
import io.legado.app.eink.designsystem.content.EInkText
import io.legado.app.eink.designsystem.content.EInkVerticalDivider
import io.legado.app.eink.designsystem.interaction.EInkPressBlock
import io.legado.app.eink.designsystem.interaction.einkClickable
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkSpacing
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 弹框面板占屏宽的比例（默认形态；内容密集的弹框可在调用方自行收窄）。 */
const val EInkDialogWidthFraction = 0.86f

/**
 * 通用对话框外壳（DS 规范 §20 E-Ink Native）：白底面板 + 1dp 实线 border +
 * 全屏透明点击层，页内组装、不使用独立弹框窗口——无系统 dim/动画/shadow
 * 问题面，打开/关闭与内容变化全部走应用侧 eink 刷新管线；页面离开时弹框
 * 随组合卸载，无窗口泄漏。
 *
 * 两种形态：
 * - 确认弹框（默认）：标题 + [belowTitle] + [content] + 动作区
 *   （§35 按压反色；[onConfirm] 传 null 时确认按钮呈禁用态）。
 *   动作区与面板边框融合成格线：内容下方一条通宽横线，取消/确认
 *   为无描边等分格，两格之间竖线上接横线、下接面板底边——按压时整格
 *   反白（§35），不出现按钮小框描边。
 *   三动作形态：[onNeutral] 非空时主按钮行上方加一整行第三动作，上下
 *   各一条通宽横线（文案长于两字时三等分行会省略截断，且直接应答关系
 *   应保持二元对位——如「恢复进度」弹框的「以本设备为准」）。
 * - 面板弹框：[onClose] 非空时标题行右侧显示 × 关闭钮并在标题行下加分隔线；
 *   [title] 为 null 时省略整行，由 [belowTitle] 自行组织导航与关闭钮。
 *   [showActions] = false 隐藏底部按钮组（排版调参等实时预览场景，背后
 *   内容不被遮盖）。
 *
 * 收起路径：系统返回 → [onDismiss]；弹框外点击 → [onBackdropClick]（默认与
 * [onDismiss] 一致，供「逐级回退」与「一次收起」分离的调用方使用）；
 * × → [onClose]。
 *
 * 组合契约：必须组合在全屏容器（Screen 根 Box）的子级，不得放进滚动或
 * 受限容器——覆盖与点击拦截范围以组合位置为准。内容（表单、输入行、
 * 说明文字）由调用方在 [content] 插槽组合；输入行用 [EInkTextField]
 * 组合（无容器内核，描边与内边距由调用方决定）。
 *
 * IME 避让（DS §20 Dialog / §21 输入）：根 Box 自带 imePadding——弹框自身
 * 上抬到键盘上方；无输入场景 ime 插图为 0，无行为变化。宿主阅读区不响应
 * ime 插图（系统栏避让走 contentPadding、画布尺寸不随插图缩放），故输入型
 * 弹框打开键盘不会引起正文重排。非输入弹框若上方还叠着输入型弹框，传
 * [avoidIme] = false 保持不动——否则键盘弹出时它也会跟着上移。
 *
 * 遮罩：默认无背景（四周透出页面 / 下层内容，排版弹框据此做实时预览）。
 * 嵌套弹框（上层弹框叠在下层弹框或页面之上）传 [scrim] = true，整屏铺
 * 主题纱罩（[EInkColorScheme.scrim]：日间白纱、夜间黑纱），下层内容淡出、
 * 底色不变，层级一眼可辨（对齐微信读书的纱罩观感）。
 *
 * 定位：[contentAlignment] 默认居中；输入型弹框可传 `TopCenter` + [panelPadding]
 * 把卡片固定到顶部（键盘弹出时输入区不被顶走，符合墨水屏长文输入习惯）。
 * 背板（点击层）铺满全屏，不受 [panelPadding] 影响。
 */
@Composable
fun EInkDialog(
    onDismiss: () -> Unit,
    title: String?,
    confirmText: String = "确定",
    cancelText: String = "取消",
    onConfirm: (() -> Unit)? = null,
    neutralText: String? = null,
    onNeutral: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    onBackdropClick: (() -> Unit)? = null,
    showActions: Boolean = true,
    contentAlignment: Alignment = Alignment.Center,
    panelPadding: PaddingValues = PaddingValues(0.dp),
    /** 是否随 IME 插图让根 Box 上抬（输入型弹框 true；被输入弹框叠加的非输入弹框 false）。 */
    avoidIme: Boolean = true,
    /** 是否整屏铺主题纱罩（半透明背景色）：嵌套弹框传 true，默认透明（透出下层作预览）。 */
    scrim: Boolean = false,
    belowTitle: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    // 系统返回 = 逐级回退的 onDismiss：组合期注册、收起随组合注销；
    // 晚于页面自身 BackHandler 组合，弹框打开期间优先接管返回键
    BackHandler(onBack = onDismiss)
    // 模态在场登记：外围按键类输入（音量键翻页等）经 EInkModalPresence
    // 观察到弹框在场即放行，不在弹框背后继续翻页
    EInkModalPresenceEffect()
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 输入型弹框（书签/笔记编辑）键盘弹出时卡片整体抬到键盘上方；
            // 无输入场景 ime 插图为 0，零行为变化。宿主阅读区不避让 ime。
            // 非输入弹框被输入弹框叠加时传 avoidIme = false，保持不动。
            .then(if (avoidIme) Modifier.imePadding() else Modifier)
            // 嵌套弹框：整屏纱罩淡出下层，最上层卡片仍保持清晰
            .then(if (scrim) Modifier.background(EInkTheme.colorScheme.scrim) else Modifier)
            // 透明点击层承担模态拦截：点弹框外收起，面板外内容不可交互
            .einkClickable(
                role = Role.Button,
                onClickLabel = "关闭",
                onClick = onBackdropClick ?: onDismiss
            ),
        contentAlignment = contentAlignment
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(EInkDialogWidthFraction)
                .padding(panelPadding)
                .background(EInkTheme.colorScheme.surface, shape = EInkShapes.medium)
                .border(1.dp, EInkTheme.colorScheme.outline, EInkShapes.medium)
                // 裁剪到面板形状：动作区贴边格线与整格反白按压态
                // 不越过 4dp 圆角盖成直角
                .clip(EInkShapes.medium)
                // 消费面板内空白处点击，避免透传到点击层误关
                .einkClickable(onClick = {})
            // 内边距下放到各行级：面板形态的分隔线要通到面板左右边缘
        ) {
            if (title != null) {
                Row(
                    // 标题行与常态面板统一：横 m、纵 s 对称（52dp，36dp 关闭钮撑高）
                    modifier = Modifier.padding(horizontal = EInkSpacing.m, vertical = EInkSpacing.s),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EInkText(
                        text = title,
                        style = EInkTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    onClose?.let { EInkCloseButton(onClose = it) }
                }
                if (onClose != null) EInkHorizontalDivider()
            }
            // 标题下面板级插槽：无横向内边距，分隔线/进度行类元素
            // 通到面板左右边缘的口径与 onClose 分隔线一致；null 不渲染
            belowTitle?.invoke()
            // Column 而非 Box：内容插槽可平铺多个兄弟组件（如滑条行组），
            // 逐行纵向堆叠
            Column(
                modifier = Modifier.padding(
                    start = EInkSpacing.m,
                    end = EInkSpacing.m,
                    // 动作区自身无纵向留白（横线即区域边界），
                    // 内容与横线之间的呼吸感统一由这里承担
                    bottom = EInkSpacing.m
                )
            ) {
                content()
            }
            if (showActions) {
                // 与面板边框融合的格线动作区：横线取面板描边色连通左右，
                // 按钮为无描边等分格贴边；竖线上接横线、下接面板底边
                Column(modifier = Modifier.fillMaxWidth()) {
                    EInkHorizontalDivider(color = EInkTheme.colorScheme.outline)
                    if (onNeutral != null && neutralText != null) {
                        EInkButton(
                            text = neutralText,
                            onClick = onNeutral,
                            modifier = Modifier.fillMaxWidth(),
                            height = 44.dp,
                            bordered = false,
                        )
                        EInkHorizontalDivider(color = EInkTheme.colorScheme.outline)
                    }
                    // IntrinsicSize.Min：等分格定行高，竖线才只通本行——
                    // 松约束下 fillMaxHeight 会撑满剩余空间把弹框拉满屏
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        EInkButton(
                            text = cancelText,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                            bordered = false,
                        )
                        EInkVerticalDivider(color = EInkTheme.colorScheme.outline)
                        EInkButton(
                            text = confirmText,
                            enabled = onConfirm != null,
                            onClick = { onConfirm?.invoke() },
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                            bordered = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 标题行关闭钮（×）：默认 36dp 触控目标（与按钮体系同高）、按压反色（§35）。
 * [EInkDialog] 与自组面板的标题行共用——自组标题行的面板直接用它，保证
 * 关闭钮的尺寸与反馈和弹框一致。
 *
 * @param onClose 点击回调
 */
@Composable
fun EInkCloseButton(modifier: Modifier = Modifier, onClose: () -> Unit) {
    EInkPressBlock(
        onClick = onClose,
        modifier = modifier.size(36.dp),
    ) { colors, _ ->
        EInkText(
            text = "×",
            style = EInkTheme.typography.titleLarge,
            color = colors.secondaryContentColor,
        )
    }
}
