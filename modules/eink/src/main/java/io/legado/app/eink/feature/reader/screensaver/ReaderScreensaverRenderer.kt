package io.legado.app.eink.feature.reader.screensaver

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import io.legado.app.eink.contract.ReaderTipSlot
import io.legado.app.eink.feature.reader.ReaderPageRenderStyle
import io.legado.app.eink.feature.reader.ReaderPageSnapshotPainter
import io.legado.app.eink.feature.reader.ReaderTipRowGeometry
import io.legado.app.eink.feature.reader.drawTipDivider
import io.legado.app.eink.feature.reader.drawTipRow
import io.legado.app.eink.feature.reader.tipRowPaint

/**
 * Renders the current reader page at the device's real display size.
 *
 * Coordinates are **window space**：the eink reader canvas is full-screen and
 * the snapshot already contains the content-padding offsets（同 live 阅读页，
 * 共用 [ReaderPageSnapshotPainter]）——快照按窗口坐标原样绘制，仅当窗口
 * 与设备面板尺寸不一致时整体缩放。页眉/页脚条带用与 live 同一份
 * [ReaderTipRowGeometry] 几何与配置参数（字号/字体/边距/分割线）绘制，
 * 内容项为锁屏专属锁定（页眉=书名、页脚=章节标题+页码）；状态栏带
 * （页眉隐且有带高时）填垂直居中的书名——带高来自系统栏，非条带几何。
 * The system illustration is applied last at full target size.
 *
 * 返回前按固件展示口径预旋落盘（[resolveReaderScreensaverPreRotateDegrees]）：
 * 0/90/270 下固件按 0 度原样展示 .rmb，发布图自带对应顺时针预旋；180 下
 * 固件自旋补偿，发布图保持窗口朝向原样（预旋会被二次旋转成整体倒置）。
 * **插图例外**：贴图资源仅按竖版设计，随最终落盘画布直贴（不随页面
 * 预旋、不缩放），90/270 横屏下贴图方向与正文方向相反是预期效果。
 */
internal class ReaderScreensaverRenderer {

    /**
     * Style 2: cover is the base layer and the system illustration is stretched
     * over the full cover. This mirrors iReader's `WallpaperBookManager`
     * composition instead of sharing the current page renderer.
     */
    fun renderCover(
        cover: Bitmap,
        illustration: Bitmap?,
        targetWidthPx: Int,
        targetHeightPx: Int,
        rotationDegrees: Int,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(targetWidthPx, targetHeightPx, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        // 封面为窗口朝向的背景层：横屏窗口统一等比 cover 铺满（全矩形
        // 拉伸会把竖版封面非均匀压扁），随页面一起预旋
        drawCoverFit(canvas, cover, targetWidthPx, targetHeightPx, illustrationPaint())
        val published = applyPublishPreRotation(bitmap, rotationDegrees)
        return drawIllustrationFullBleed(published, illustration)
    }

    fun render(
        request: ReaderScreensaverRequest,
        illustration: Bitmap?,
        targetWidthPx: Int,
        targetHeightPx: Int,
        rotationDegrees: Int,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(targetWidthPx, targetHeightPx, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val backgroundPaint = Paint().apply { color = request.colors.backgroundArgb }
        canvas.drawRect(
            0f,
            0f,
            targetWidthPx.toFloat(),
            targetHeightPx.toFloat(),
            backgroundPaint,
        )

        // 快照坐标系 = 窗口坐标（画布全屏，避让已并入排版 contentPadding）
        val sourceWidth = request.viewportWidthPx.coerceAtLeast(1)
        val sourceHeight = request.viewportHeightPx.coerceAtLeast(1)
        val bands = resolveReaderScreensaverBands(
            sourceHeightPx = sourceHeight,
            systemBarTopInsetPx = request.systemBarTopInsetPx,
            systemBarBottomInsetPx = request.systemBarBottomInsetPx,
            headerExtentPx = request.headerExtentPx,
            footerExtentPx = request.footerExtentPx,
            footerVisible = request.footerVisible,
        )

        canvas.save()
        canvas.scale(
            targetWidthPx.toFloat() / sourceWidth,
            targetHeightPx.toFloat() / sourceHeight,
        )
        // 正文裁剪到内容带（窗口坐标），快照行已含 contentPadding 偏移。
        // 顶部不裁：书签折角贴窗口右上角（状态栏显示时位于其下方），
        // 快照正文行本身从正文带开始，页眉/页脚另由下方覆盖层绘制
        canvas.save()
        canvas.clipRect(0f, 0f, sourceWidth.toFloat(), bands.bodyBottomPx)
        ReaderPageSnapshotPainter().draw(
            canvas = canvas,
            snapshot = request.page,
            style = ReaderPageRenderStyle(
                widthPx = sourceWidth,
                heightPx = sourceHeight,
                density = request.density,
                textColorArgb = request.colors.textArgb,
                backgroundColorArgb = request.colors.backgroundArgb,
                highlightColorArgb = request.colors.highlightArgb,
                imageAntiAlias = request.imageAntiAlias,
                bookmarkBadgeTopInsetPx = request.systemBarTopInsetPx,
            ),
        )
        canvas.restore()

        if (!request.headerVisible && request.systemBarTopInsetPx > 0f) {
            drawStatusBandBookName(canvas, request, sourceWidth)
        }
        if (request.headerVisible && request.headerExtentPx > 0f) {
            drawHeaderBand(canvas, request, sourceWidth)
        }
        drawFooterBand(canvas, request, sourceWidth)
        canvas.restore()

        val published = applyPublishPreRotation(bitmap, rotationDegrees)
        return drawIllustrationFullBleed(published, illustration)
    }

    /** 封面统一等比 cover 铺满：几何见 [resolveReaderScreensaverCoverFitRect]。 */
    private fun drawCoverFit(
        canvas: Canvas,
        source: Bitmap,
        targetWidthPx: Int,
        targetHeightPx: Int,
        paint: Paint,
    ) {
        val rect = resolveReaderScreensaverCoverFitRect(
            sourceWidthPx = source.width,
            sourceHeightPx = source.height,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx,
        )
        canvas.drawBitmap(
            source,
            null,
            RectF(
                rect.leftPx,
                rect.topPx,
                rect.leftPx + rect.widthPx,
                rect.topPx + rect.heightPx,
            ),
            paint,
        )
    }

    /**
     * 插图全幅直贴最终落盘画布（页面/封面预旋之后）：不随页面预旋、
     * 不缩放。画布竖向（0/180）时贴图与页面同向；90/270 横屏画布换向
     * 后页面横置，贴图方向与正文方向相反属预期。
     */
    private fun drawIllustrationFullBleed(published: Bitmap, illustration: Bitmap?): Bitmap {
        if (illustration == null || illustration.isRecycled) return published
        Canvas(published).drawBitmap(
            illustration,
            null,
            RectF(0f, 0f, published.width.toFloat(), published.height.toFloat()),
            illustrationPaint(),
        )
        return published
    }

    /**
     * 按固件展示口径预旋落盘画布（口径解析见
     * [resolveReaderScreensaverPreRotateDegrees]）：90° 整数倍旋转是精确
     * 像素重排（不用过滤位图，文字/贴图保持锐利），RGB_565 显式建画布
     * ——编码器强约束该配置。postRotate 绕原点旋转，非 0 角会把内容甩出
     * 负象限（画布留空全黑），必须按旋转后的包围盒平移回正象限。源位图
     * 即用即弃由本函数回收，调用方只持有返回值。
     */
    private fun applyPublishPreRotation(source: Bitmap, displayRotationDegrees: Int): Bitmap {
        val rotationDegrees = resolveReaderScreensaverPreRotateDegrees(displayRotationDegrees)
        if (rotationDegrees == 0) return source
        val natural = resolveReaderScreensaverNaturalSize(
            windowWidthPx = source.width,
            windowHeightPx = source.height,
            rotationDegrees = rotationDegrees,
        )
        val bitmap = Bitmap.createBitmap(
            natural.widthPx,
            natural.heightPx,
            Bitmap.Config.RGB_565,
        )
        val matrix = Matrix().apply {
            postRotate(rotationDegrees.toFloat())
            val bounds = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
            mapRect(bounds)
            postTranslate(-bounds.left, -bounds.top)
        }
        Canvas(bitmap).drawBitmap(source, matrix, Paint())
        source.recycle()
        return bitmap
    }

    /**
     * 状态栏带书名（页眉隐 + 有带高）：带高来自系统栏而非页眉条带几何，
     * 垂直居中；水平仍按页眉左右边距（含内容边距）内缩。
     */
    private fun drawStatusBandBookName(
        canvas: Canvas,
        request: ReaderScreensaverRequest,
        sourceWidth: Int,
    ) {
        val density = request.density
        val left = request.contentPaddingLeftPx + request.style.headerPaddingLeft * density
        val right = sourceWidth - request.contentPaddingRightPx -
            request.style.headerPaddingRight * density
        val availableHeight = request.systemBarTopInsetPx
        val paint = tipRowPaint(
            typeface = request.headerTypeface,
            configuredSizeSp = request.style.headerSize,
            configuredSizePx = request.headerSizePx,
            availablePx = availableHeight,
            density = density,
            colorArgb = request.colors.tipArgb,
        )
        val baseline = centeredBaseline(0f, availableHeight, paint)
        drawTipRow(
            canvas = canvas,
            paint = paint,
            canvasWidthPx = sourceWidth.toFloat(),
            rowLeftPx = left,
            rowRightPx = right,
            baselineY = baseline,
            leftSlot = ReaderTipSlot(request.bookName),
            middleSlot = null,
            rightSlot = null,
            density = density,
            batteryOutline = null,
        )
    }

    /** 页眉带书名：与 live 页眉同一份几何/字号/字体/边距/分割线。 */
    private fun drawHeaderBand(
        canvas: Canvas,
        request: ReaderScreensaverRequest,
        sourceWidth: Int,
    ) {
        val density = request.density
        val style = request.style
        val extentPx = request.headerExtentPx
        val bandTop = request.systemBarTopInsetPx
        val dividerExtent =
            if (style.headerDivider == true) ReaderTipRowGeometry.DIVIDER_THICKNESS_DP * density else 0f
        val paddingTopPx = style.headerPaddingTop * density
        val paddingBottomPx = style.headerPaddingBottom * density
        val paint = tipRowPaint(
            typeface = request.headerTypeface,
            configuredSizeSp = style.headerSize,
            configuredSizePx = request.headerSizePx,
            availablePx = (extentPx - paddingTopPx - paddingBottomPx - dividerExtent)
                .coerceAtLeast(1f),
            density = density,
            colorArgb = request.colors.tipArgb,
        )
        val metrics = paint.fontMetrics
        val rowLeft = request.contentPaddingLeftPx + style.headerPaddingLeft * density
        val rowRight = sourceWidth - request.contentPaddingRightPx -
            style.headerPaddingRight * density
        drawTipRow(
            canvas = canvas,
            paint = paint,
            canvasWidthPx = sourceWidth.toFloat(),
            rowLeftPx = rowLeft,
            rowRightPx = rowRight,
            baselineY = bandTop +
                ReaderTipRowGeometry.headerBaseline(paddingTopPx, metrics.ascent),
            leftSlot = ReaderTipSlot(request.bookName),
            middleSlot = null,
            rightSlot = null,
            density = density,
            batteryOutline = null,
        )
        if (style.headerDivider == true) {
            drawTipDivider(
                canvas = canvas,
                leftPx = rowLeft,
                rightPx = rowRight,
                yPx = bandTop + ReaderTipRowGeometry.extent(
                    paddingTopPx = paddingTopPx,
                    fontTopPx = metrics.ascent,
                    fontBottomPx = metrics.descent,
                    paddingBottomPx = paddingBottomPx,
                ),
                thicknessPx = dividerExtent,
                colorArgb = request.colors.tipArgb,
            )
        }
    }

    /** 页脚带：与 live 页脚同一份几何/参数（含自动翻页 2dp 条与分割线）。 */
    private fun drawFooterBand(
        canvas: Canvas,
        request: ReaderScreensaverRequest,
        sourceWidth: Int,
    ) {
        if (!request.footerVisible || request.footerExtentPx <= 0f) return
        val density = request.density
        val style = request.style
        val extentPx = request.footerExtentPx
        val footerTop = request.viewportHeightPx -
            request.systemBarBottomInsetPx - extentPx
        val progressHeight = 2f * density
        val dividerExtent =
            if (style.footerDivider == true) ReaderTipRowGeometry.DIVIDER_THICKNESS_DP * density else 0f
        if (request.autoPlay) {
            canvas.drawRect(
                0f,
                footerTop + dividerExtent,
                sourceWidth.toFloat(),
                footerTop + dividerExtent + progressHeight,
                Paint().apply { color = request.colors.textArgb },
            )
        }
        val paddingTopPx = style.footerPaddingTop * density
        val paddingBottomPx = style.footerPaddingBottom * density
        val paint = tipRowPaint(
            typeface = request.footerTypeface,
            configuredSizeSp = style.footerSize,
            configuredSizePx = request.footerSizePx,
            availablePx = (extentPx - paddingTopPx - paddingBottomPx -
                dividerExtent).coerceAtLeast(1f),
            density = density,
            colorArgb = request.colors.tipArgb,
        )
        val metrics = paint.fontMetrics
        val rowLeft = request.contentPaddingLeftPx + style.footerPaddingLeft * density
        val rowRight = sourceWidth - request.contentPaddingRightPx -
            style.footerPaddingRight * density
        if (style.footerDivider == true) {
            drawTipDivider(
                canvas = canvas,
                leftPx = rowLeft,
                rightPx = rowRight,
                yPx = footerTop,
                thicknessPx = dividerExtent,
                colorArgb = request.colors.tipArgb,
            )
        }
        drawTipRow(
            canvas = canvas,
            paint = paint,
            canvasWidthPx = sourceWidth.toFloat(),
            rowLeftPx = rowLeft,
            rowRightPx = rowRight,
            baselineY = footerTop + ReaderTipRowGeometry.footerBaseline(
                bandHeightPx = extentPx,
                paddingBottomPx = paddingBottomPx,
                fontBottomPx = metrics.descent,
            ),
            leftSlot = ReaderTipSlot(request.chapterTitle),
            middleSlot = null,
            rightSlot = ReaderTipSlot(request.pageAndTotal),
            density = density,
            batteryOutline = null,
        )
    }

    private fun illustrationPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = true
    }

    private fun centeredBaseline(top: Float, availableHeight: Float, paint: Paint): Float {
        val metrics = paint.fontMetrics
        return top + (availableHeight - (metrics.descent - metrics.ascent)) / 2f -
            metrics.ascent
    }
}
