package io.legado.app.eink.designsystem.control

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.legado.app.eink.designsystem.content.MIN_FONT_SIZE
import io.legado.app.eink.designsystem.theme.EInkTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 定宽均分分段按钮的统一字号收缩决策守护（[resolveSegmentTextShrink]）：
 * - 原字号放得下 → null，维持现状（存量消费方零变化的前提）；
 * - 优先收字号，行高同比例收缩，选中态边距不动；
 * - 收到 14sp 全局下限仍放不下 → 两种选中态统一改按未选中态边距再收；
 * - 到下限仍放不下 → 钉在下限（省略号由渲染侧兜底）；
 * - 异常入参（无段 / 无限宽 / 零宽文案）一律返回 null 不收缩。
 * density=1：px 与 dp 同值，断言确定。
 */
class EInkSegmentedButtonShrinkTest {

    private val density = Density(1f)
    private val base = EInkTypography.bodyMedium // 16sp / 24sp

    @Test
    fun `原字号放得下不收缩`() {
        // 每段 100dp，选中态预算 100-16=84dp ≥ 最宽文案 64px
        assertNull(resolve(trackWidth = 400.dp, optionCount = 4, widestTextPx = 64f))
    }

    @Test
    fun `放不下时先收字号且行高同比例收缩`() {
        // 预算 84 / 文案 90 → 缩到 16×(84/90)，行高 24×(84/90)
        val shrink = resolve(trackWidth = 400.dp, optionCount = 4, widestTextPx = 90f)!!
        assertEquals(14.933f, shrink.fontSize.value, 0.01f)
        assertEquals(22.4f, shrink.lineHeight.value, 0.01f)
        // 未跌破下限：选中态边距不动
        assertNull(shrink.uniformPadding)
    }

    @Test
    fun `选中态预算收到下限以下改统一未选中态边距`() {
        // 选中态预算 84 / 文案 100 → 13.44sp < 14；未选中态预算 96 / 100 → 15.36sp
        val shrink = resolve(trackWidth = 400.dp, optionCount = 4, widestTextPx = 100f)!!
        assertEquals(15.36f, shrink.fontSize.value, 0.01f)
        assertEquals(23.04f, shrink.lineHeight.value, 0.01f)
        assertEquals(2.dp, shrink.uniformPadding)
    }

    @Test
    fun `未选中态预算也收不到下限则钉在下限`() {
        // 未选中态预算 96 / 文案 130 → 11.82sp < 14 → 钉 14sp、行高按比例收
        val shrink = resolve(trackWidth = 400.dp, optionCount = 4, widestTextPx = 130f)!!
        assertEquals(MIN_FONT_SIZE, shrink.fontSize)
        assertEquals(17.72f, shrink.lineHeight.value, 0.02f)
        assertEquals(2.dp, shrink.uniformPadding)
    }

    @Test
    fun `异常入参一律不收缩`() {
        assertNull(resolve(trackWidth = Dp.Infinity, optionCount = 4, widestTextPx = 64f))
        assertNull(resolve(trackWidth = 400.dp, optionCount = 0, widestTextPx = 64f))
        assertNull(resolve(trackWidth = 400.dp, optionCount = 4, widestTextPx = 0f))
    }

    private fun resolve(trackWidth: Dp, optionCount: Int, widestTextPx: Float) =
        resolveSegmentTextShrink(
            base = base,
            trackWidth = trackWidth,
            optionCount = optionCount,
            widestTextPx = widestTextPx,
            density = density,
        )
}
