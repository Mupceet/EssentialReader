package io.legado.app.eink.designsystem.content

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * E-Ink 竖直滚动容器：内容溢出视口时才接管拖动手势。
 *
 * 标准 `verticalScroll` 不问内容长短，手指一过触摸容差就消费移动事件。
 * 内容一屏放得下、根本滚不动的容器（阅读菜单面板、各设置页）因此会在
 * 控件还来得及响应时抢走手势——行/按钮上手指略有移动，点击就被取消
 * （真机反馈「在控件区域内移动就不响应了」）。
 *
 * 内容未溢出时滚动手势停用：指针事件不被消费，控件内移动后抬手照常
 * 触发点击（按压反色随之保持）。内容溢出视口后恢复标准滚动行为——此时
 * 拖动确实会滚动内容、控件随内容移动，点击按惯例在开始滚动时取消。
 *
 * 溢出与否取测量阶段写入的 [ScrollState.maxValue]（首次测量前为未知值
 * [Int.MAX_VALUE]，按可滚动处理，测量后自动更正）。
 */
@Composable
fun Modifier.einkVerticalScroll(
    state: ScrollState = rememberScrollState(),
): Modifier = verticalScroll(state, enabled = state.maxValue > 0)

/** [einkVerticalScroll] 的横向版本。 */
@Composable
fun Modifier.einkHorizontalScroll(
    state: ScrollState = rememberScrollState(),
): Modifier = horizontalScroll(state, enabled = state.maxValue > 0)
