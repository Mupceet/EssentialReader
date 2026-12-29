package io.legado.app.eink.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.legado.app.eink.contract.ReaderStyleCatalog
import io.legado.app.eink.contract.ReaderStyleParamIds as Ids
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.designsystem.control.EInkDialog
import io.legado.app.eink.designsystem.control.EInkSliderRow
import io.legado.app.eink.designsystem.navigation.EInkTabs

/**
 * 边距调整弹框：屏幕居中的卡片，四周透明——页眉 / 页脚 / 正文边距调整时
 * 实时可见效果（档位滑条，逐 dp 可调）。经 [EInkDialog] 面板形态承载
 * （默认不加遮罩，透出阅读内容）。
 *
 * 内含三个 Tab：正文 / 页眉 / 页脚，每个 Tab 各 4 行档位滑条：上边距、
 * 下边距、左边距、右边距。× / 系统返回经 [onClose] 回到排版展开态；点击
 * 弹框外空白区域经 [onBackdropClick] 一次性收起到干净阅读界面。
 */
@Composable
internal fun ReaderMarginDialog(
    catalog: ReaderStyleCatalog,
    style: ReaderTextStyle,
    onSetPaddingTop: (Int) -> Unit,
    onSetPaddingBottom: (Int) -> Unit,
    onSetPaddingLeft: (Int) -> Unit,
    onSetPaddingRight: (Int) -> Unit,
    onSetHeaderPaddingTop: (Int) -> Unit,
    onSetHeaderPaddingBottom: (Int) -> Unit,
    onSetHeaderPaddingLeft: (Int) -> Unit,
    onSetHeaderPaddingRight: (Int) -> Unit,
    onSetFooterPaddingTop: (Int) -> Unit,
    onSetFooterPaddingBottom: (Int) -> Unit,
    onSetFooterPaddingLeft: (Int) -> Unit,
    onSetFooterPaddingRight: (Int) -> Unit,
    onClose: () -> Unit,
    onBackdropClick: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    EInkDialog(
        onDismiss = onClose,
        title = "边距调整",
        onClose = onClose,
        onBackdropClick = onBackdropClick,
        showActions = false,
        // 页签行放面板级插槽（无横向内边距）：底部结构线与标题分隔线一样
        // 通到面板左右边缘
        belowTitle = {
            EInkTabs(
                labels = listOf("正文", "页眉", "页脚"),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
            )
        },
    ) {
        when (selectedTab) {
            0 -> MarginRows(
                topDp = style.paddingTop,
                bottomDp = style.paddingBottom,
                leftDp = style.paddingLeft,
                rightDp = style.paddingRight,
                maxVertical = catalog.intRange(Ids.BODY_PADDING_TOP).last,
                maxHorizontal = catalog.intRange(Ids.BODY_PADDING_LEFT).last,
                onSetTop = onSetPaddingTop,
                onSetBottom = onSetPaddingBottom,
                onSetLeft = onSetPaddingLeft,
                onSetRight = onSetPaddingRight,
            )

            1 -> MarginRows(
                topDp = style.headerPaddingTop,
                bottomDp = style.headerPaddingBottom,
                leftDp = style.headerPaddingLeft,
                rightDp = style.headerPaddingRight,
                maxVertical = catalog.intRange(Ids.HEADER_PADDING_TOP).last,
                maxHorizontal = catalog.intRange(Ids.HEADER_PADDING_LEFT).last,
                onSetTop = onSetHeaderPaddingTop,
                onSetBottom = onSetHeaderPaddingBottom,
                onSetLeft = onSetHeaderPaddingLeft,
                onSetRight = onSetHeaderPaddingRight,
            )

            else -> MarginRows(
                topDp = style.footerPaddingTop,
                bottomDp = style.footerPaddingBottom,
                leftDp = style.footerPaddingLeft,
                rightDp = style.footerPaddingRight,
                maxVertical = catalog.intRange(Ids.FOOTER_PADDING_TOP).last,
                maxHorizontal = catalog.intRange(Ids.FOOTER_PADDING_LEFT).last,
                onSetTop = onSetFooterPaddingTop,
                onSetBottom = onSetFooterPaddingBottom,
                onSetLeft = onSetFooterPaddingLeft,
                onSetRight = onSetFooterPaddingRight,
            )
        }
    }
}

/** 单个区域的边距 4 行档位滑条：上边距、下边距、左边距、右边距。 */
@Composable
private fun MarginRows(
    topDp: Int,
    bottomDp: Int,
    leftDp: Int,
    rightDp: Int,
    maxVertical: Int,
    maxHorizontal: Int,
    onSetTop: (Int) -> Unit,
    onSetBottom: (Int) -> Unit,
    onSetLeft: (Int) -> Unit,
    onSetRight: (Int) -> Unit,
) {
    EInkSliderRow(
        label = "上边距",
        value = topDp,
        valueRange = 0..maxVertical,
        thumbLabel = { "$it" },
        onSetValue = onSetTop,
    )
    EInkSliderRow(
        label = "下边距",
        value = bottomDp,
        valueRange = 0..maxVertical,
        thumbLabel = { "$it" },
        onSetValue = onSetBottom,
    )
    EInkSliderRow(
        label = "左边距",
        value = leftDp,
        valueRange = 0..maxHorizontal,
        thumbLabel = { "$it" },
        onSetValue = onSetLeft,
    )
    EInkSliderRow(
        label = "右边距",
        value = rightDp,
        valueRange = 0..maxHorizontal,
        thumbLabel = { "$it" },
        onSetValue = onSetRight,
    )
}
