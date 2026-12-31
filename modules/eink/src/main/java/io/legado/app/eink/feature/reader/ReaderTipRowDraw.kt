package io.legado.app.eink.feature.reader

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import io.legado.app.eink.contract.ReaderTextStyle
import io.legado.app.eink.contract.ReaderTipSlot
import io.legado.app.eink.contract.ReaderTipVisual

/**
 * 页眉/页脚条带的几何规则——逐式镜像宿主
 * `io.legado.app.feature.reader.core.model.ReaderTipRowLayout`：
 * 文字行盒按 includeFontPadding=false 口径（高 = descent − ascent，不含
 * leading），页眉基线自条带顶部锚定、页脚基线自底部锚定，分割线画在
 * 上下边距行之外（条带最底/最顶缘）。live 阅读页与屏保共用同一份，
 * 保证两端条带像素级一致。
 */
internal object ReaderTipRowGeometry {

    fun lineHeight(fontTopPx: Float, fontBottomPx: Float): Float =
        (fontBottomPx - fontTopPx).coerceAtLeast(0f)

    /** 条带预留高 = 上边距 + 行高 + 下边距 + 分割线厚度。 */
    fun extent(
        paddingTopPx: Float,
        fontTopPx: Float,
        fontBottomPx: Float,
        paddingBottomPx: Float,
        dividerExtentPx: Float = 0f,
    ): Float = paddingTopPx + lineHeight(fontTopPx, fontBottomPx) +
        paddingBottomPx + dividerExtentPx

    /** 页眉基线：文字顶贴上边距（= paddingTop − ascent）。 */
    fun headerBaseline(paddingTopPx: Float, fontTopPx: Float): Float =
        paddingTopPx - fontTopPx

    /** 页脚基线：文字底贴下边距（= 条带高 − paddingBottom − descent）。 */
    fun footerBaseline(bandHeightPx: Float, paddingBottomPx: Float, fontBottomPx: Float): Float =
        bandHeightPx - paddingBottomPx - fontBottomPx

    /** 分割线厚度（同宿主 0.5dp View）。 */
    const val DIVIDER_THICKNESS_DP = 0.5f

    /** 随状态栏（读回 null、显式选择 0）按页眉展开时的高度给折角定尺寸。
     * 仅用于折角，不能把这个高度计入正文分页或实际页眉占位。 */
    fun bookmarkHeaderExtentPx(
        style: ReaderTextStyle,
        density: Float,
        visibleExtentPx: Float,
        measureLineHeight: () -> Float,
    ): Float = when (style.headerMode) {
        1 -> visibleExtentPx
        2 -> 0f
        else -> (style.headerPaddingTop + style.headerPaddingBottom) * density +
            measureLineHeight() + if (style.headerDivider == true) DIVIDER_THICKNESS_DP * density else 0f
    }
}

/**
 * 条带文字画笔：字号优先使用宿主解析并跨桥的有效像素值（与完整模式
 * 正文/装饰同一 sp→px 口径，含字体缩放）；旧宿主未提供时回落配置
 * sp × density。仅退化配置（边距吃光条带）时按同一口径收缩，保证字形
 * 完整。live 页眉页脚与屏保同用。
 */
internal fun tipRowPaint(
    typeface: Typeface?,
    configuredSizeSp: Int?,
    configuredSizePx: Float?,
    availablePx: Float,
    density: Float,
    colorArgb: Int,
): TextPaint {
    val effectiveTypeface = typeface ?: Typeface.DEFAULT
    val requestedSize = configuredSizePx?.takeIf { it > 0f }
        ?: if (configuredSizeSp != null && configuredSizeSp > 0) {
            configuredSizeSp * density
        } else {
            availablePx * 14f / 20f
        }
    return TextPaint().apply {
        isAntiAlias = true
        flags = flags or Paint.SUBPIXEL_TEXT_FLAG
        this.color = colorArgb
        this.typeface = effectiveTypeface
        textSize = requestedSize
        val line = fontMetrics.descent - fontMetrics.ascent
        if (availablePx > 0f && line > availablePx && line > 0f) {
            textSize = requestedSize * availablePx / line
        }
    }
}

/**
 * 三槽 barrier：左槽可用右界 = min(可见中槽起始边, 右槽起始边)，槽宽为
 * 空 = 该槽不参与；无邻槽 = 行右缘。镜像宿主 `ReaderCanvasSurface.
 * drawTipRow` 对照旧 `view_book_page.xml` 的三槽约束（左槽 weight + barrier
 * 省略；中/右 wrap_content 不受邻槽约束）。中槽起始边以**整张画布**中心
 * 计（宿主 `size.width / 2f`），不是左右边距的中点；宽度一律传未省略
 * 全宽（宿主同款：右槽过长时左槽可用宽直接压到 0 不画）。
 */
internal fun tipRowBarrierX(
    canvasWidthPx: Float,
    rowRightPx: Float,
    middleWidthPx: Float?,
    rightWidthPx: Float?,
): Float = listOfNotNull(
    middleWidthPx?.let { canvasWidthPx / 2f - it / 2f },
    rightWidthPx?.let { rowRightPx - it },
).minOrNull() ?: rowRightPx

/**
 * 非文字槽（电池/箭头）的绘制宽度，与宿主 `visualTipWidthPx` 同式；带内嵌
 * 图形电池的文本槽（自定义模板）按原子序列计宽。
 */
internal fun tipVisualWidthPx(
    slot: ReaderTipSlot,
    paint: Paint,
    density: Float,
): Float {
    val unit = density
    val gap = 4f * unit
    val batteryWidth = 28f * unit
    val numberWidth = paint.measureText(slot.batteryPercent.coerceIn(0, 100).toString())
    val textWidth = paint.measureText(slot.text)
    return when (slot.visual) {
        ReaderTipVisual.BATTERY_OUTER -> batteryWidth + 2f * unit + numberWidth
        ReaderTipVisual.BATTERY_INNER ->
            (if (slot.text.isEmpty()) 0f else textWidth + gap) + batteryWidth
        ReaderTipVisual.BATTERY_ICON -> batteryWidth
        ReaderTipVisual.ARROW -> 12f * unit + 8f * unit + textWidth
        ReaderTipVisual.TEXT ->
            if (slot.hasInlineGraphics()) inlineTipWidth(slot, paint, density) else textWidth
    }
}

/** 内嵌图形电池的图标与同名槽位同宽（28dp），与相邻原子之间留 4dp（同「时间及电量」）。 */
private const val TIP_INLINE_BATTERY_WIDTH_DP = 28f
private const val TIP_INLINE_GAP_DP = 4f

/** 「电量」图形与外侧数字的间距（与 `BATTERY_OUTER` 槽同几何）。 */
private const val TIP_INLINE_NUMBER_GAP_DP = 2f

/** 槽位是否带内嵌图形电池（自定义模板的图形占位符）：按原子序列测宽与绘制。 */
private fun ReaderTipSlot.hasInlineGraphics(): Boolean =
    visual == ReaderTipVisual.TEXT && inlineGraphics.isNotEmpty()

/** 内嵌图形电池的宽度：电量为图标 + 间距 + 数字，其余只有图标。 */
private fun inlineBatteryWidth(style: ReaderTipVisual, paint: Paint, density: Float, batteryPercent: Int): Float {
    val icon = TIP_INLINE_BATTERY_WIDTH_DP * density
    return when (style) {
        ReaderTipVisual.BATTERY_OUTER ->
            icon + TIP_INLINE_NUMBER_GAP_DP * density +
                paint.measureText(batteryPercent.coerceIn(0, 100).toString())
        else -> icon
    }
}

private fun inlineTipWidth(
    atoms: List<ReaderTipAtom>,
    paint: Paint,
    density: Float,
    batteryPercent: Int,
): Float = ReaderTipInlineLayout.width(
    atoms,
    measureText = paint::measureText,
    measureBattery = { inlineBatteryWidth(it, paint, density, batteryPercent) },
    gap = TIP_INLINE_GAP_DP * density,
)

private fun inlineTipWidth(slot: ReaderTipSlot, paint: Paint, density: Float): Float =
    inlineTipWidth(ReaderTipInlineLayout.atoms(slot.text, slot.inlineGraphics), paint, density, slot.batteryPercent)

/** 内嵌图形槽按可用宽度省略后的原子序列（空 = 不绘制）。 */
private fun inlineTipAtoms(
    slot: ReaderTipSlot,
    paint: Paint,
    density: Float,
    availablePx: Float,
): List<ReaderTipAtom> = ReaderTipInlineLayout.ellipsize(
    atoms = ReaderTipInlineLayout.atoms(slot.text, slot.inlineGraphics),
    measureText = paint::measureText,
    measureBattery = { inlineBatteryWidth(it, paint, density, slot.batteryPercent) },
    gap = TIP_INLINE_GAP_DP * density,
    ellipsisWidth = paint.measureText(ReaderTipInlineLayout.ELLIPSIS),
    maxWidth = availablePx,
)

private fun tipSlotWidthPx(slot: ReaderTipSlot, paint: Paint, density: Float): Float =
    if (slot.visual == ReaderTipVisual.TEXT && !slot.hasInlineGraphics()) {
        paint.measureText(slot.text)
    } else {
        tipVisualWidthPx(slot, paint, density)
    }

private fun ReaderTipSlot?.isDrawn(): ReaderTipSlot? = this?.takeIf {
    it.visual != ReaderTipVisual.TEXT || it.text.isNotEmpty() || it.inlineGraphics.isNotEmpty()
}

/**
 * 三槽绘制（左 START / 中 CENTER / 右 END），逐式镜像宿主
 * `ReaderCanvasSurface.drawTipRow`：中槽以整张画布中心居中、右槽右对齐，
 * 两者只在整行宽度处省略（长文案会压到邻槽上，宿主同款不额外让位）；
 * 左槽在 [tipRowBarrierX] 处省略。图形槽按宿主 `drawVisualTip` 的几何/
 * 透明度/字体绘制；空槽不绘制。文本省略沿用宿主字符级截断（末尾 `…`）。
 *
 * @param canvasWidthPx 整张画布宽度（中槽居中基准，宿主同源）
 * @param rowLeftPx 行左缘（条带内左边距，含内容边距左）
 * @param rowRightPx 行右缘（条带宽 − 右边距，含内容边距右）
 * @param suppressRightSlotDraw 右槽仍参与 barrier 占位，但跳过绘制——书签
 * 角标显示时隐藏页眉右上角内容，同时保持左/中槽位置不跳动
 */
internal fun drawTipRow(
    canvas: Canvas,
    paint: TextPaint,
    canvasWidthPx: Float,
    rowLeftPx: Float,
    rowRightPx: Float,
    baselineY: Float,
    leftSlot: ReaderTipSlot?,
    middleSlot: ReaderTipSlot?,
    rightSlot: ReaderTipSlot?,
    density: Float,
    batteryOutline: Drawable.ConstantState?,
    suppressRightSlotDraw: Boolean = false,
) {
    val left = leftSlot.isDrawn()
    val middle = middleSlot.isDrawn()
    val right = rightSlot.isDrawn()
    val barrier = tipRowBarrierX(
        canvasWidthPx = canvasWidthPx,
        rowRightPx = rowRightPx,
        middleWidthPx = middle?.let { tipSlotWidthPx(it, paint, density) },
        rightWidthPx = right?.let { tipSlotWidthPx(it, paint, density) },
    )
    left?.let {
        drawAlignedSlot(
            slot = it,
            canvas = canvas,
            paint = paint,
            leftPx = rowLeftPx,
            baselineY = baselineY,
            alignment = ReaderTipAlignment.START,
            availablePx = (barrier - rowLeftPx).coerceAtLeast(0f),
            density = density,
            batteryOutline = batteryOutline,
        )
    }
    middle?.let {
        // 内嵌图标槽像图形槽一样按整槽宽定位（[leftPx] 是省略前的左缘，
        // 省略后的对齐在 drawAlignedSlot 里按剩余宽度收）
        val x = if (it.visual == ReaderTipVisual.TEXT && !it.hasInlineGraphics()) {
            canvasWidthPx / 2f
        } else {
            (canvasWidthPx - tipVisualWidthPx(it, paint, density)) / 2f
        }
        drawAlignedSlot(
            slot = it,
            canvas = canvas,
            paint = paint,
            leftPx = x,
            baselineY = baselineY,
            alignment = ReaderTipAlignment.CENTER,
            availablePx = (rowRightPx - rowLeftPx).coerceAtLeast(0f),
            density = density,
            batteryOutline = batteryOutline,
        )
    }
    if (!suppressRightSlotDraw) right?.let {
        val x = if (it.visual == ReaderTipVisual.TEXT && !it.hasInlineGraphics()) {
            rowRightPx
        } else {
            rowRightPx - tipVisualWidthPx(it, paint, density)
        }
        drawAlignedSlot(
            slot = it,
            canvas = canvas,
            paint = paint,
            leftPx = x,
            baselineY = baselineY,
            alignment = ReaderTipAlignment.END,
            availablePx = (rowRightPx - rowLeftPx).coerceAtLeast(0f),
            density = density,
            batteryOutline = batteryOutline,
        )
    }
}

private enum class ReaderTipAlignment { START, CENTER, END }

/**
 * 自定义模板的内嵌图形电池：自左向右依次画文本片与电池图形；三种样式与同名
 * 槽位同款——电量 = 图标（外框 + 按电量填充）+ 外侧数字，电量内显 = 外框 +
 * 框内数字，仅电量图标 = 图标。[leftPx] 是省略前整槽的左缘；省略后腾出的
 * 宽度按对齐方向收回（左槽贴左、中槽居中、右槽贴右）。
 */
private fun drawInlineSlot(
    slot: ReaderTipSlot,
    canvas: Canvas,
    paint: TextPaint,
    leftPx: Float,
    baselineY: Float,
    alignment: ReaderTipAlignment,
    availablePx: Float,
    density: Float,
    batteryOutline: Drawable.ConstantState?,
) {
    val full = ReaderTipInlineLayout.atoms(slot.text, slot.inlineGraphics)
    val shown = inlineTipAtoms(slot, paint, density, availablePx)
    if (shown.isEmpty()) return
    val freed = inlineTipWidth(full, paint, density, slot.batteryPercent) -
        inlineTipWidth(shown, paint, density, slot.batteryPercent)
    var x = when (alignment) {
        ReaderTipAlignment.START -> leftPx
        ReaderTipAlignment.CENTER -> leftPx + freed / 2f
        ReaderTipAlignment.END -> leftPx + freed
    }
    val gap = TIP_INLINE_GAP_DP * density
    val number = slot.batteryPercent.coerceIn(0, 100).toString()
    paint.textAlign = Paint.Align.LEFT
    shown.forEachIndexed { index, atom ->
        if (index > 0) x += gap
        when (atom) {
            is ReaderTipAtom.Text -> {
                canvas.drawText(atom.text, x, baselineY, paint)
                x += paint.measureText(atom.text)
            }
            is ReaderTipAtom.Battery -> {
                drawBatteryGlyph(
                    canvas,
                    x,
                    baselineY,
                    slot.batteryPercent,
                    paint,
                    batteryOutline,
                    density,
                    drawNumberInside = atom.style == ReaderTipVisual.BATTERY_INNER,
                    fillInner = atom.style != ReaderTipVisual.BATTERY_INNER,
                )
                if (atom.style == ReaderTipVisual.BATTERY_OUTER) {
                    canvas.drawText(
                        number,
                        x + (TIP_INLINE_BATTERY_WIDTH_DP + TIP_INLINE_NUMBER_GAP_DP) * density,
                        baselineY,
                        paint,
                    )
                }
                x += inlineBatteryWidth(atom.style, paint, density, slot.batteryPercent)
            }
        }
    }
}

private fun drawAlignedSlot(
    slot: ReaderTipSlot,
    canvas: Canvas,
    paint: TextPaint,
    leftPx: Float,
    baselineY: Float,
    alignment: ReaderTipAlignment,
    availablePx: Float,
    density: Float,
    batteryOutline: Drawable.ConstantState?,
) {
    if (slot.visual != ReaderTipVisual.TEXT) {
        drawSlot(slot, canvas, paint, leftPx, baselineY, density, batteryOutline)
        return
    }
    if (slot.hasInlineGraphics()) {
        drawInlineSlot(slot, canvas, paint, leftPx, baselineY, alignment, availablePx, density, batteryOutline)
        return
    }
    val text = ellipsizeTipText(slot.text, paint, availablePx)
    if (text.isEmpty()) return
    paint.textAlign = when (alignment) {
        ReaderTipAlignment.START -> Paint.Align.LEFT
        ReaderTipAlignment.CENTER -> Paint.Align.CENTER
        ReaderTipAlignment.END -> Paint.Align.RIGHT
    }
    canvas.drawText(text, leftPx, baselineY, paint)
    paint.textAlign = Paint.Align.LEFT
}

private fun drawSlot(
    slot: ReaderTipSlot,
    canvas: Canvas,
    paint: TextPaint,
    leftPx: Float,
    baselineY: Float,
    density: Float,
    batteryOutline: Drawable.ConstantState?,
) {
    paint.textAlign = Paint.Align.LEFT
    val unit = density
    val gap = 4f * unit
    val batteryWidth = 28f * unit
    val number = slot.batteryPercent.coerceIn(0, 100).toString()
    val textWidth = paint.measureText(slot.text)
    when (slot.visual) {
        ReaderTipVisual.BATTERY_OUTER -> {
            drawBatteryGlyph(
                canvas,
                leftPx,
                baselineY,
                slot.batteryPercent,
                paint,
                batteryOutline,
                density,
                drawNumberInside = false,
                fillInner = true,
            )
            canvas.drawText(number, leftPx + batteryWidth + 2f * unit, baselineY, paint)
        }

        ReaderTipVisual.BATTERY_INNER -> {
            val batteryLeft = if (slot.text.isEmpty()) leftPx else {
                canvas.drawText(slot.text, leftPx, baselineY, paint)
                leftPx + textWidth + gap
            }
            drawBatteryGlyph(
                canvas,
                batteryLeft,
                baselineY,
                slot.batteryPercent,
                paint,
                batteryOutline,
                density,
                drawNumberInside = true,
                fillInner = false,
            )
        }

        ReaderTipVisual.BATTERY_ICON -> drawBatteryGlyph(
            canvas,
            leftPx,
            baselineY,
            slot.batteryPercent,
            paint,
            batteryOutline,
            density,
            drawNumberInside = false,
            fillInner = true,
        )

        ReaderTipVisual.ARROW -> {
            val centerY = baselineY + (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f
            val arrow = Path().apply {
                moveTo(leftPx + 8f * unit, centerY - 5f * unit)
                lineTo(leftPx + 3f * unit, centerY)
                lineTo(leftPx + 8f * unit, centerY + 5f * unit)
            }
            canvas.drawPath(arrow, Paint(paint).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.5f * unit
                strokeCap = Paint.Cap.SQUARE
                strokeJoin = Paint.Join.MITER
                alpha = 194
            })
            canvas.drawText(slot.text, leftPx + 20f * unit, baselineY, paint)
        }

        ReaderTipVisual.TEXT -> Unit
    }
}

private fun drawBatteryGlyph(
    canvas: Canvas,
    left: Float,
    baseline: Float,
    batteryPercent: Int,
    paint: Paint,
    batteryOutline: Drawable.ConstantState?,
    density: Float,
    drawNumberInside: Boolean,
    fillInner: Boolean,
) {
    val unit = density
    val iconTop = baseline + (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f - 6f * unit
    batteryOutline?.newDrawable()?.mutate()?.apply {
        setTint(paint.color)
        alpha = 194
        setBounds(
            left.toInt(),
            (iconTop - 8f * unit).toInt(),
            (left + 28f * unit).toInt(),
            (iconTop + 20f * unit).toInt(),
        )
        draw(canvas)
    }
    val innerWidth = 17f * unit * batteryPercent.coerceIn(0, 100) / 100f
    if (fillInner && innerWidth > 0f) {
        val fill = Paint(paint).apply { style = Paint.Style.FILL }
        canvas.drawRoundRect(
            left + 4.2f * unit,
            iconTop + 2f * unit,
            left + 4.2f * unit + innerWidth,
            iconTop + 10f * unit,
            unit,
            unit,
            fill,
        )
    }
    if (drawNumberInside) {
        val numberPaint = Paint(paint).apply {
            textSize = 8f * unit
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val centerY =
            iconTop + 6f * unit - (numberPaint.fontMetrics.ascent + numberPaint.fontMetrics.descent) / 2f
        canvas.drawText(
            batteryPercent.coerceIn(0, 100).toString(),
            left + 12.8f * unit,
            centerY,
            numberPaint,
        )
    }
}

/**
 * 宿主同款省略：装不下就在末尾加省略号截断，装不下省略号本身则返回空串。
 */
private fun ellipsizeTipText(text: String, paint: Paint, maxWidthPx: Float): String {
    if (text.isEmpty()) return text
    if (maxWidthPx <= 0f) return ""
    if (paint.measureText(text) <= maxWidthPx) return text
    val ellipsis = "…"
    val ellipsisWidth = paint.measureText(ellipsis)
    var end = text.length
    while (end > 0 && paint.measureText(text, 0, end) + ellipsisWidth > maxWidthPx) end--
    return if (end <= 0) "" else text.substring(0, end) + ellipsis
}

/**
 * 分割线：水平通栏画在 [leftPx, rightPx]，厚度 0.5dp——宿主同款
 * （宿主随内容边距内缩，此处边距已并入调用方入参）。
 */
internal fun drawTipDivider(
    canvas: Canvas,
    leftPx: Float,
    rightPx: Float,
    yPx: Float,
    thicknessPx: Float,
    colorArgb: Int,
) {
    if (rightPx <= leftPx) return
    val paint = Paint().apply { color = colorArgb }
    canvas.drawRect(leftPx, yPx, rightPx, yPx + thicknessPx, paint)
}
