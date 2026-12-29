package io.legado.app.eink.feature.reader.screensaver

internal data class ReaderScreensaverBands(
    /** 正文带顶（窗口坐标）：顶部内容边距 + 页眉预留。 */
    val bodyTopPx: Float,
    /** 正文带底 = 页脚带顶（窗口坐标）。 */
    val bodyBottomPx: Float,
)

/**
 * 窗口坐标下的屏保分带：阅读画布为全屏窗口（系统栏 overlay 其上、
 * 避让已并入排版 contentPadding），快照行坐标即窗口坐标——正文带 =
 * [systemBarTopInsetPx + headerExtentPx, 底部内容边距之上]；页眉隐时
 * headerExtent 恒为 0（extent 随可见性塌缩），带顶自然上移；页脚同理。
 */
internal fun resolveReaderScreensaverBands(
    sourceHeightPx: Int,
    systemBarTopInsetPx: Float,
    systemBarBottomInsetPx: Float,
    headerExtentPx: Float,
    footerExtentPx: Float,
    footerVisible: Boolean,
): ReaderScreensaverBands {
    val footerTop = sourceHeightPx.toFloat() - systemBarBottomInsetPx -
        (if (footerVisible && footerExtentPx > 0f) footerExtentPx else 0f)
    return ReaderScreensaverBands(
        bodyTopPx = systemBarTopInsetPx.coerceAtLeast(0f) +
            headerExtentPx.coerceAtLeast(0f),
        bodyBottomPx = footerTop,
    )
}

/** 面板原生朝向下的屏保画布尺寸（像素）。 */
internal data class ReaderScreensaverNaturalSize(
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * 屏保发布预旋角：固件锁屏对已发布 .rmb 的展示口径随显示旋转不同——
 * 0/90/270 按 0 度原样展示，发布图必须自带同角度顺时针预旋；180 场景
 * 固件自旋 180 度补偿（设备正常支持翻转），发布图必须保持窗口朝向原样，
 * 预旋会被固件二次旋转成整体倒置。入参为 `Display.rotation × 90`，
 * 非 0/90/180/270 直接抛出——旋转值只能来自系统 API，宁可发布失败不猜口径。
 */
internal fun resolveReaderScreensaverPreRotateDegrees(
    displayRotationDegrees: Int,
): Int {
    require(
        displayRotationDegrees == 0 || displayRotationDegrees == 90 ||
            displayRotationDegrees == 180 || displayRotationDegrees == 270,
    ) { "Invalid display rotation degrees: $displayRotationDegrees" }
    return if (displayRotationDegrees == 180) 0 else displayRotationDegrees
}

/**
 * 窗口朝向内容顺时针预旋 [rotationDegrees] 后的落盘画布尺寸：90/270
 * 交换窗口宽高，0/180 保持。入参是发布预旋角——由
 * [resolveReaderScreensaverPreRotateDegrees] 按固件展示口径从显示旋转
 * 解析（0/90/270 固件按 0 度原样展示 .rmb，发布图必须自带这份预旋，
 * 否则横屏用户看到的是整体横置的旧竖版图；180 固件自旋补偿，发布图
 * 保持窗口朝向，不会走到预旋）。非 0/90/180/270 直接抛出——旋转值
 * 只能来自系统 API，宁可发布失败也不猜口径。
 */
internal fun resolveReaderScreensaverNaturalSize(
    windowWidthPx: Int,
    windowHeightPx: Int,
    rotationDegrees: Int,
): ReaderScreensaverNaturalSize {
    require(
        rotationDegrees == 0 || rotationDegrees == 90 ||
            rotationDegrees == 180 || rotationDegrees == 270,
    ) { "Invalid display rotation degrees: $rotationDegrees" }
    return if (rotationDegrees == 90 || rotationDegrees == 270) {
        ReaderScreensaverNaturalSize(windowHeightPx, windowWidthPx)
    } else {
        ReaderScreensaverNaturalSize(windowWidthPx, windowHeightPx)
    }
}

/** 统一缩放居中铺满（cover）后的绘制矩形（目标画布坐标，像素）。 */
internal data class ReaderScreensaverCoverFitRect(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
)

/**
 * 等比缩放铺满（cover）：按 max(横比, 竖比) 放大到盖住目标画布、居中裁掉
 * 溢出边。封面资源按面板原生（竖向）比例发布，横屏窗口若按全矩形拉伸
 * 会非均匀变形（横竖窗口比互为倒数）；竖屏窗口与资源同比例时退化 1:1
 * 全铺，与既有行为逐像素一致。缩放尺寸向上取整，保证放大边两侧都不
 * 露底缝。插图不走此几何——贴图按面板原生方向直贴（见渲染器）。
 */
internal fun resolveReaderScreensaverCoverFitRect(
    sourceWidthPx: Int,
    sourceHeightPx: Int,
    targetWidthPx: Int,
    targetHeightPx: Int,
): ReaderScreensaverCoverFitRect {
    require(sourceWidthPx > 0 && sourceHeightPx > 0) {
        "Invalid source size: ${sourceWidthPx}x$sourceHeightPx"
    }
    require(targetWidthPx > 0 && targetHeightPx > 0) {
        "Invalid target size: ${targetWidthPx}x$targetHeightPx"
    }
    val scale = maxOf(
        targetWidthPx.toFloat() / sourceWidthPx,
        targetHeightPx.toFloat() / sourceHeightPx,
    )
    val widthPx = kotlin.math.ceil(sourceWidthPx * scale)
    val heightPx = kotlin.math.ceil(sourceHeightPx * scale)
    return ReaderScreensaverCoverFitRect(
        leftPx = (targetWidthPx - widthPx) / 2f,
        topPx = (targetHeightPx - heightPx) / 2f,
        widthPx = widthPx.toFloat(),
        heightPx = heightPx.toFloat(),
    )
}
