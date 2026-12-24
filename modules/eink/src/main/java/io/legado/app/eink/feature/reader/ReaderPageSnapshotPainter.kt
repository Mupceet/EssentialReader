package io.legado.app.eink.feature.reader

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import io.legado.app.eink.contract.ReaderImageSlot
import io.legado.app.eink.contract.ReaderPageLine
import io.legado.app.eink.contract.ReaderPageSnapshot
import io.legado.app.eink.contract.ReaderPaintSpec
import io.legado.app.eink.feature.reader.selection.decorationSpanX
import io.legado.app.eink.feature.reader.selection.linkSpanX

/**
 * Snapshot geometry and colors needed to draw a reader page.
 *
 * Coordinates are window pixel space (the canvas is full-screen; system bars
 * overlay it and the snapshot already contains the content-padding offsets).
 * The off-screen screensaver renderer scales the canvas before invoking the
 * painter when the window differs from the device display.
 */
internal data class ReaderPageRenderStyle(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float,
    val textColorArgb: Int,
    val backgroundColorArgb: Int,
    val highlightColorArgb: Int,
    val imageAntiAlias: Boolean,
    /** 状态栏未隐藏时的顶部高度，书签折角整体下移该高度（px）。 */
    val bookmarkBadgeTopInsetPx: Float = 0f,
)

/**
 * 下划线 mode → 绘制形态。完整模式（ReaderPageDecorationDrawCache）的
 * 语义映射在模块侧的等价物：6 删除线（行盒 52% 高度横线压过字形）、
 * 7 荧光（行盒下半高亮带）此前误入「行底实线」分支，本枚举锚定语义，
 * 模块单测锁定 mode→形态映射。
 */
internal enum class ReaderUnderlineVisual {
    SOLID, DASHED, WAVE, DOUBLE, STRIKE_THROUGH, HALF_BAND,
}

internal fun underlineVisualOf(mode: Int): ReaderUnderlineVisual = when (mode) {
    2 -> ReaderUnderlineVisual.DASHED
    3 -> ReaderUnderlineVisual.WAVE
    4 -> ReaderUnderlineVisual.DOUBLE
    6 -> ReaderUnderlineVisual.STRIKE_THROUGH
    7 -> ReaderUnderlineVisual.HALF_BAND
    // 1 实线；5 SVG 花色及未知值降级实线（明示不支持花色）
    else -> ReaderUnderlineVisual.SOLID
}

/** 书签折角（dog-ear）几何（px）：右上角斜折，折起纸面是角点的镜像。 */
internal data class ReaderBookmarkFoldGeometry(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
    val flapApexX: Float,
    val flapApexY: Float,
)

private const val BOOKMARK_FOLD_WIDTH_DP = 60f
private const val BOOKMARK_FOLD_HEIGHT_DP = 36f
private const val BOOKMARK_FOLD_SHADOW_START = 0.25f
private const val BOOKMARK_FOLD_SHADOW_END = 0.40f
private const val BOOKMARK_FOLD_SHADOW_DEPTH_RATIO = 0.18f
private const val BOOKMARK_TAP_AREA_DP = 80f

/** 书内链接下划线相对装饰下划线宽度的比例：比标记线细，读作「可点」而非「划线」。 */
private const val LINK_UNDERLINE_SCALE = 0.75f

/**
 * 折角贴窗口右上角：折线从顶边向内 [widthPx] 处斜到右边向下
 * [heightPx] 处（宽扁约 1.6:1），被折走的右上角与折起纸面关于折线
 * 对称，因此纸面顶点是角点的镜像、会伸到右侧折点下方，形成斜角
 * 变形的折页。[topInsetPx] 为顶部系统状态栏高度，未隐藏状态栏时
 * 折角整体下移该高度。live 与屏保共用同一几何。
 */
internal fun readerBookmarkFoldGeometry(
    viewportWidthPx: Int,
    density: Float,
    topInsetPx: Float = 0f,
): ReaderBookmarkFoldGeometry {
    val widthPx = BOOKMARK_FOLD_WIDTH_DP * density
    val heightPx = BOOKMARK_FOLD_HEIGHT_DP * density
    val t = widthPx * widthPx / (widthPx * widthPx + heightPx * heightPx)
    return ReaderBookmarkFoldGeometry(
        leftPx = viewportWidthPx - widthPx,
        topPx = topInsetPx,
        widthPx = widthPx,
        heightPx = heightPx,
        flapApexX = viewportWidthPx - 2f * widthPx * (1f - t),
        flapApexY = topInsetPx + 2f * t * heightPx,
    )
}

/**
 * 折角书签的点击热区：覆盖折角可见范围（右上角宽 60dp、高为纸面顶点）。
 * 实际命中区向左侧/下方扩到至少 80dp 见方，便于手指点击；不依赖当前页
 * 是否已有书签——未显示折角时同一角落仍可作为添加入口。
 */
internal fun readerBookmarkFoldHit(
    x: Float,
    y: Float,
    viewportWidthPx: Int,
    density: Float,
    topInsetPx: Float = 0f,
): Boolean {
    val fold = readerBookmarkFoldGeometry(viewportWidthPx, density, topInsetPx)
    val visualHeight = maxOf(fold.heightPx, fold.flapApexY - fold.topPx)
    val targetSize = maxOf(BOOKMARK_TAP_AREA_DP * density, fold.widthPx, visualHeight)
    val right = fold.leftPx + fold.widthPx
    val top = fold.topPx
    val left = right - targetSize
    val bottom = top + targetSize
    return x >= left && x <= right && y >= top && y <= bottom
}

/**
 * Android-canvas implementation shared by the live Compose reader canvas and
 * the lock-screen renderer.
 *
 * Keeping the page drawing here makes both surfaces consume the same snapshot
 * geometry, decorations, image slots, and font paint rules. A painter instance
 * owns mutable [Paint] objects and must not be shared between draw calls that
 * can run concurrently.
 */
internal class ReaderPageSnapshotPainter {

    private val titlePaint = Paint()
    private val contentPaint = Paint()
    private val highlightPaint = Paint()
    private val imagePaint = Paint()
    private val linePaint = Paint().apply { isAntiAlias = true }
    // 段落标记画笔：引用条/圆点（style 按分支切换）；序号文字专用右对齐画笔
    private val markerPaint = Paint().apply { isAntiAlias = true }
    private val markerTextPaint = Paint().apply {
        isAntiAlias = true
        textAlign = Paint.Align.RIGHT
    }

    /** 覆盖段派生画笔缓存（键含行规格身份与覆盖字段；防页内样式膨胀）。 */
    private val overridePaints = HashMap<OverridePaintKey, Paint>()

    private data class OverridePaintKey(
        val isTitle: Boolean,
        val textSizePx: Float,
        val typeface: Typeface?,
        val fontVariationSettings: String?,
        val colorArgb: Int,
        val skewX: Float,
        val fakeBold: Boolean,
    )

    fun draw(
        canvas: Canvas,
        snapshot: ReaderPageSnapshot,
        style: ReaderPageRenderStyle,
    ) {
        titlePaint.applySpec(snapshot.titleSpec, style.textColorArgb)
        contentPaint.applySpec(snapshot.contentSpec, style.textColorArgb)

        fun basePaintOf(line: ReaderPageLine): Paint =
            if (line.isTitle) titlePaint else contentPaint

        /** 段级画笔：无覆盖 = 行画笔；有覆盖 = 规格合并后的派生画笔（缓存）。 */
        fun chunkPaint(line: ReaderPageLine, index: Int): Paint {
            val override = line.chunkOverrides.getOrNull(index) ?: return basePaintOf(line)
            val base = if (line.isTitle) snapshot.titleSpec else snapshot.contentSpec
            val merged = ReaderPaintSpec(
                textSizePx = override.textSizePx ?: base.textSizePx,
                letterSpacing = base.letterSpacing,
                typeface = override.typeface ?: base.typeface,
                fontVariationSettings = override.fontVariationSettings ?: base.fontVariationSettings,
                // 覆盖斜体优先；无覆盖沿用基线斜体（0.8.2 起基线 skew 跨桥）
                textSkewX = override.skewX ?: base.textSkewX,
            )
            val color = override.colorArgb ?: style.textColorArgb
            val key = OverridePaintKey(
                isTitle = line.isTitle,
                textSizePx = merged.textSizePx,
                typeface = merged.typeface,
                fontVariationSettings = merged.fontVariationSettings,
                colorArgb = color,
                skewX = merged.textSkewX ?: 0f,
                fakeBold = override.fakeBold,
            )
            return overridePaints.getOrPut(key) {
                Paint().apply {
                    applySpec(merged, color)
                    // 合成加粗：绘制期描边加宽、不改步进宽，选区/装饰测量不受影响
                    isFakeBoldText = override.fakeBold
                }
            }.also {
                if (overridePaints.size > 64) overridePaints.clear()
            }
        }

        fun measureChunk(line: ReaderPageLine): (Int, String) -> Float =
            { index, text -> chunkPaint(line, index).measureText(text) }

        // Highlight bands stay below glyphs. 荧光（mode 7）是行盒下半的
        // 高亮带，与背景高亮同画在字形之下；色取 run 灰度，缺省主题高亮色。
        for (line in snapshot.lines) {
            val measure = measureChunk(line)
            for (run in line.decorations) {
                val visual = underlineVisualOf(run.underlineMode)
                if (!run.highlight && visual != ReaderUnderlineVisual.HALF_BAND) continue
                val span = decorationSpanX(line, run, measure) ?: continue
                // 两者并存（bgColor + 荧光）时与完整模式一致：整行带与下半带叠画
                if (run.highlight) {
                    highlightPaint.color = run.highlightColorArgb ?: style.highlightColorArgb
                    canvas.drawRect(span.first, line.top, span.second, line.bottom, highlightPaint)
                }
                if (visual == ReaderUnderlineVisual.HALF_BAND) {
                    highlightPaint.color = run.underlineColorArgb ?: style.highlightColorArgb
                    val half = line.top + (line.bottom - line.top) * 0.5f
                    canvas.drawRect(span.first, half, span.second, line.bottom, highlightPaint)
                }
            }
        }

        for (line in snapshot.lines) {
            for (index in line.chunks.indices) {
                canvas.drawText(line.chunks[index], line.x[index], line.baseY, chunkPaint(line, index))
            }
        }

        // 页级段落标记（列表序号/圆点/引用条）：宿主 ReaderElement.ParagraphMarker
        // 透传，绘制语义镜像完整模式 ReaderCanvasSurface 三分支。标记居于段首
        // 缩进留白，与字形无重叠，画在文本之后即可
        for (marker in snapshot.markers) {
            val label = marker.label
            when {
                label != null -> {
                    // 序号用正文字体（阅读字体随 contentSpec 跨桥）：真机反馈
                    // 「序号风格与正文不同好丑」。有意偏离完整模式——其 marker
                    // 画笔恒为平台默认字体；若完整模式要对齐另议
                    markerTextPaint.color = marker.colorArgb
                    markerTextPaint.textSize = marker.textSizePx
                    markerTextPaint.typeface = contentPaint.typeface
                    canvas.drawText(label, marker.right, marker.bottom, markerTextPaint)
                }

                marker.circular -> {
                    markerPaint.color = marker.colorArgb
                    markerPaint.style = Paint.Style.FILL
                    canvas.drawCircle(marker.left, marker.top, marker.strokeWidthPx / 2f, markerPaint)
                }

                else -> {
                    markerPaint.color = marker.colorArgb
                    markerPaint.style = Paint.Style.STROKE
                    markerPaint.strokeWidth = marker.strokeWidthPx
                    canvas.drawLine(marker.left, marker.top, marker.right, marker.bottom, markerPaint)
                }
            }
        }

        imagePaint.isAntiAlias = style.imageAntiAlias
        for (slot in snapshot.images) {
            drawImageSlot(canvas, slot, imagePaint)
        }

        // 下划线画在字形之上（删除线必须压过字形；其余线在行盒下沿之下，
        // 与字形无重叠，先后仅影响同色叠加，保持既有顺序）。荧光带已在
        // 字形之下处理，这里跳过。
        for (line in snapshot.lines) {
            val measure = measureChunk(line)
            for (run in line.decorations) {
                if (run.underlineMode == 0) continue
                val visual = underlineVisualOf(run.underlineMode)
                if (visual == ReaderUnderlineVisual.HALF_BAND) continue
                val span = decorationSpanX(line, run, measure) ?: continue
                val geometry = run.underline
                val strokeWidth =
                    geometry?.widthPx ?: EInkUnderlineDefaults.widthPx(style.density)
                val colorArgb = run.underlineColorArgb ?: style.textColorArgb
                val y = line.bottom +
                    (geometry?.offsetPx ?: EInkUnderlineDefaults.offsetPx(style.density))
                when (visual) {
                    ReaderUnderlineVisual.DASHED -> drawDashedLine(
                        canvas = canvas,
                        left = span.first,
                        right = span.second,
                        y = y,
                        strokeWidth = strokeWidth,
                        colorArgb = colorArgb,
                        dashOnPx = geometry?.dashOnPx
                            ?: EInkUnderlineDefaults.dashOnPx(style.density),
                        dashOffPx = geometry?.dashOffPx
                            ?: EInkUnderlineDefaults.dashOffPx(style.density),
                    )

                    ReaderUnderlineVisual.WAVE -> drawWaveLine(
                        canvas = canvas,
                        left = span.first,
                        right = span.second,
                        y = y,
                        strokeWidth = strokeWidth,
                        colorArgb = colorArgb,
                        waveLengthPx = geometry?.waveLengthPx
                            ?: EInkUnderlineDefaults.waveLengthPx(style.density),
                        waveAmplitudePx = geometry?.waveAmplitudePx
                            ?: EInkUnderlineDefaults.waveAmplitudePx(style.density),
                    )

                    ReaderUnderlineVisual.DOUBLE -> {
                        drawSolidLine(canvas, span.first, span.second, y, strokeWidth, colorArgb)
                        drawSolidLine(
                            canvas,
                            span.first,
                            span.second,
                            y + (geometry?.doubleLineGapPx
                                ?: EInkUnderlineDefaults.doubleLineGapPx(style.density)) +
                                strokeWidth,
                            strokeWidth,
                            colorArgb,
                        )
                    }

                    // 完整模式 ReaderUnderlineDrawCommand mode 6：行盒 52% 高度
                    ReaderUnderlineVisual.STRIKE_THROUGH -> drawSolidLine(
                        canvas,
                        span.first,
                        span.second,
                        line.top + (line.bottom - line.top) * 0.52f,
                        strokeWidth,
                        colorArgb,
                    )

                    ReaderUnderlineVisual.SOLID -> drawSolidLine(
                        canvas,
                        span.first,
                        span.second,
                        y,
                        strokeWidth,
                        colorArgb,
                    )

                    ReaderUnderlineVisual.HALF_BAND -> Unit // 已在字形之下处理
                }
            }
        }

        // 书内链接下划线（0.8.5）：链接文本画一条细实线——墨水屏无彩色，线是
        // 唯一的可点提示（完整模式链接文本同样带下划线）。画在标记装饰之后：
        // 同一线位两者并存时链接线在上，不改任何装饰几何。
        for (line in snapshot.lines) {
            val measure = measureChunk(line)
            for (link in line.links) {
                val span = linkSpanX(line, link, measure) ?: continue
                drawSolidLine(
                    canvas,
                    span.first,
                    span.second,
                    line.bottom + EInkUnderlineDefaults.offsetPx(style.density),
                    EInkUnderlineDefaults.widthPx(style.density) * LINK_UNDERLINE_SCALE,
                    style.textColorArgb,
                )
            }
        }

        // 页级横线（整页文字下划线/章节分隔线）：宿主 ReaderElement.Rule
        // 透传，与完整模式 overlayRules/contentRules 同一份几何。画在最后
        // 与完整模式 overlay 收尾一致——线位于行盒下沿之下或独立行带，
        // 与字形无重叠。y 取窄带中点：整页下划线 top == bottom（即线 y），
        // 分隔线窄带中点与完整模式斜线描边的视觉中心一致。
        for (line in snapshot.ruleLines) {
            val y = (line.top + line.bottom) / 2f
            if (line.dashed) {
                drawDashedLine(
                    canvas = canvas,
                    left = line.left,
                    right = line.right,
                    y = y,
                    strokeWidth = line.widthPx,
                    colorArgb = line.colorArgb,
                    dashOnPx = line.dashOnPx,
                    dashOffPx = line.dashOffPx,
                )
            } else {
                drawSolidLine(canvas, line.left, line.right, y, line.widthPx, line.colorArgb)
            }
        }

        if (snapshot.bookmarkBadge) {
            drawBookmarkFold(canvas, style)
        }
    }

    /**
     * 右上角折角：被折走的页角画深色三角，折起纸面盖住正文，纸面下缘
     * 另投一个向右侧折点收尖的阴影三角。画在正文之后，得到纸角遮住
     * 正文的真实效果。
     */
    private fun drawBookmarkFold(canvas: Canvas, style: ReaderPageRenderStyle) {
        val fold = readerBookmarkFoldGeometry(
            viewportWidthPx = style.widthPx,
            density = style.density,
            topInsetPx = style.bookmarkBadgeTopInsetPx,
        )
        val left = fold.leftPx
        val top = fold.topPx
        val right = left + fold.widthPx
        val foldBottom = top + fold.heightPx
        val flapX = fold.flapApexX
        val flapY = fold.flapApexY

        highlightPaint.isAntiAlias = true
        highlightPaint.style = Paint.Style.FILL
        highlightPaint.color = style.textColorArgb

        // 被折走露出的右上角
        val corner = Path().apply {
            moveTo(left, top)
            lineTo(right, top)
            lineTo(right, foldBottom)
            close()
        }
        canvas.drawPath(corner, highlightPaint)

        // 折起纸面下方投出的阴影三角：沿纸面下缘从折角顶点向右侧折点收尖
        val shadowStartX = flapX + (right - flapX) * BOOKMARK_FOLD_SHADOW_START
        val shadowStartY = flapY + (foldBottom - flapY) * BOOKMARK_FOLD_SHADOW_START
        val shadowEndX = flapX + (right - flapX) * BOOKMARK_FOLD_SHADOW_END
        val shadowEndY = flapY + (foldBottom - flapY) * BOOKMARK_FOLD_SHADOW_END +
            fold.heightPx * BOOKMARK_FOLD_SHADOW_DEPTH_RATIO
        val shadow = Path().apply {
            moveTo(right, foldBottom)
            lineTo(shadowStartX, shadowStartY)
            lineTo(shadowEndX, shadowEndY)
            close()
        }
        canvas.drawPath(shadow, highlightPaint)

        // 折起的纸面三角（角点关于折线的镜像为纸面顶点）
        val folded = Path().apply {
            moveTo(left, top)
            lineTo(right, foldBottom)
            lineTo(flapX, flapY)
            close()
        }
        highlightPaint.color = style.backgroundColorArgb
        canvas.drawPath(folded, highlightPaint)

        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = style.density
        // 圆头连接：折角左尖点 (left, top) 夹角仅约 31°，默认斜接会让描边
        // 沿角平分线外探约 1.87dp，在尖点左上方探出一截细尖刺（状态栏
        // 显示时折角不在屏幕上缘、不被裁切，2026-12-24 真机反馈）
        linePaint.strokeJoin = Paint.Join.ROUND
        linePaint.color = style.textColorArgb
        linePaint.pathEffect = null
        val outline = Path().apply {
            moveTo(left, top)
            lineTo(right, foldBottom)
            lineTo(flapX, flapY)
            close()
        }
        // 描边以路径为中心、自带半宽：圆头在尖点处仍会探出顶边约 0.5dp，
        // 在顶边左端留一个小凸点。描边约束在顶边之下，左上角收成与顶边
        // 齐平的小圆角
        val checkpoint = canvas.save()
        canvas.clipRect(
            left - style.density, top, right + style.density, flapY + style.density,
        )
        canvas.drawPath(outline, linePaint)
        canvas.restoreToCount(checkpoint)
        // linePaint 为共享画笔：恢复默认连接方式，不影响后续实线/虚线绘制
        linePaint.strokeJoin = Paint.Join.MITER
    }

    private fun drawSolidLine(
        canvas: Canvas,
        left: Float,
        right: Float,
        y: Float,
        strokeWidth: Float,
        colorArgb: Int,
    ) {
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = strokeWidth
        linePaint.color = colorArgb
        linePaint.pathEffect = null
        canvas.drawLine(left, y, right, y, linePaint)
    }

    private fun drawDashedLine(
        canvas: Canvas,
        left: Float,
        right: Float,
        y: Float,
        strokeWidth: Float,
        colorArgb: Int,
        dashOnPx: Float,
        dashOffPx: Float,
    ) {
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = strokeWidth
        linePaint.color = colorArgb
        linePaint.pathEffect = DashPathEffect(
            floatArrayOf(dashOnPx.coerceAtLeast(0.1f), dashOffPx.coerceAtLeast(0.1f)),
            0f,
        )
        canvas.drawLine(left, y, right, y, linePaint)
        linePaint.pathEffect = null
    }

    private fun drawWaveLine(
        canvas: Canvas,
        left: Float,
        right: Float,
        y: Float,
        strokeWidth: Float,
        colorArgb: Int,
        waveLengthPx: Float,
        waveAmplitudePx: Float,
    ) {
        val wavelength = waveLengthPx.coerceAtLeast(0.1f)
        val path = Path().apply {
            moveTo(left, y)
            var x = left
            var up = true
            while (x < right) {
                val next = (x + wavelength).coerceAtMost(right)
                val mid = (x + next) / 2f
                if (up) {
                    quadTo(mid, y - waveAmplitudePx, next, y)
                } else {
                    quadTo(mid, y + waveAmplitudePx, next, y)
                }
                up = !up
                x = next
            }
        }
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = strokeWidth
        linePaint.color = colorArgb
        linePaint.pathEffect = null
        canvas.drawPath(path, linePaint)
    }

    private fun drawImageSlot(canvas: Canvas, slot: ReaderImageSlot, paint: Paint) {
        val width = (slot.x1 - slot.x0).toInt()
        val height = slot.lineHeight.toInt()
        if (width <= 0 || height <= 0) return
        val bitmap = slot.loader(width, height) ?: return
        if (bitmap.width <= 0 || bitmap.height <= 0) return
        val rect = if (slot.fullLine) {
            RectF(slot.x0, slot.lineTop, slot.x1, slot.lineBottom)
        } else {
            val imageHeight = (slot.x1 - slot.x0) / bitmap.width * bitmap.height
            val verticalInset = (slot.lineHeight - imageHeight) / 2f
            RectF(
                slot.x0,
                slot.lineTop + verticalInset,
                slot.x1,
                slot.lineBottom - verticalInset,
            )
        }
        canvas.drawBitmap(bitmap, null, rect, paint)
    }
}

/**
 * Applies the measurement-coupled snapshot paint specification.
 *
 * The selection layer also uses this function so hit testing and live drawing
 * keep using the exact same font metrics as the shared page painter.
 */
internal fun Paint.applySpec(spec: ReaderPaintSpec, colorArgb: Int) {
    isAntiAlias = true
    color = colorArgb
    textSize = spec.textSizePx
    letterSpacing = spec.letterSpacing
    typeface = spec.typeface ?: Typeface.DEFAULT
    // 基线合成斜体（0.8.2 起跨桥；skew 不改步进宽，无对齐风险）
    textSkewX = spec.textSkewX ?: 0f
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        // 目标为空且画笔本无 variation 时跳过写入：此前是无条件写 ""（全新画笔为
        // null→"" 的首次写入）。iFlytek EBook Cube2（Android 16，定制
        // libeinkhwui/minikin）对空串也会走 Typeface.createFromTypefaceWithVariation
        // 克隆字体族，其默认字体族内含 null Font，minikin::Font::isAxisSupported
        // 直接空指针 SIGSEGV——墨水屏快照页每次绘制必经此处（含选区测量与屏保
        // 渲染），2026-11-05 崩溃报告 12 次同栈启动即崩；标准平台对空串短路，
        // 语义无变化。目标为空但画笔仍持有非空 variation 时才写 "" 清除，
        // 维持"幂等、重复设置无害"的既有语义。
        val variation = spec.fontVariationSettings
        if (variation.isNullOrBlank()) {
            if (!fontVariationSettings.isNullOrBlank()) fontVariationSettings = ""
        } else {
            fontVariationSettings = variation
        }
    }
}

internal object EInkUnderlineDefaults {
    fun widthPx(density: Float): Float = density
    fun offsetPx(density: Float): Float = 2f * density
    fun dashOnPx(density: Float): Float = 8f * density
    fun dashOffPx(density: Float): Float = 5f * density
    fun waveAmplitudePx(density: Float): Float = 3f * density
    fun waveLengthPx(density: Float): Float = 12f * density
    fun doubleLineGapPx(density: Float): Float = 3f * density
}
