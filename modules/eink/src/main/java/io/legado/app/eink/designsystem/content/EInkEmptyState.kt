package io.legado.app.eink.designsystem.content

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.legado.app.eink.designsystem.theme.EInkTheme

/**
 * 空态 / 居中提示（规范 §34 Empty State）：占满可用区域，居中一行
 * `bodyLarge` 文案，无插图、无动画。
 *
 * 低视觉成本组件：静态单帧，出现与消失各一次文本替换。文案内的换行
 * 照常折成多行，行内保持左对齐（居中的是文本块整体）——与此前各屏
 * 手写的居中提示逐项一致，目录页「暂无书签」类两行文案的观感不变。
 *
 * 规范 §34 的 Icon / Description / Action 槽目前没有消费者，不预先
 * 提供；出现需要它们的界面时再扩展。
 *
 * @param text 提示文案
 * @param modifier 布局定位；组件在其上追加 [fillMaxSize]。在纵向无界
 *   的滚动容器（如 `LazyColumn` 的 item）内使用时，须由调用方给定
 *   有界高度
 */
@Composable
fun EInkEmptyState(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        EInkText(text = text, style = EInkTheme.typography.bodyLarge)
    }
}
