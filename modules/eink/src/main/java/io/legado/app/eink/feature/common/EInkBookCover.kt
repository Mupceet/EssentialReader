package io.legado.app.eink.feature.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.resolveAsTypeface
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import coil3.request.allowHardware
import io.legado.app.eink.contract.EInkEngineRegistry
import io.legado.app.eink.designsystem.theme.EInkColorScheme
import io.legado.app.eink.designsystem.theme.EInkShapes
import io.legado.app.eink.designsystem.theme.EInkTheme

/** 封面尺寸（与 View 版 item_bookshelf_list.xml 一致：66dp × 90dp）。 */
val EInkCoverWidth = 66.dp
val EInkCoverHeight = 90.dp

/**
 * 列表模式封面基准高：66×90 在列表模式下观感偏小，2026-09 由用户决策
 * 抬至 120dp（默认字体倍率下的下限）；宽度由调用方按 66:90 比例推导
 * （120 × 66/90 = 88dp）。仅书架列表消费：网格模式只用 66:90 比例、
 * 搜索结果维持 66×90 不变。
 */
val EInkListCoverHeight = 120.dp

/**
 * 封面目标像素尺寸（Dp → px 向下取整）。
 *
 * 单点换算供三处共用：显示（[EInkBookCover]）、预取（[prefetchCovers]）、
 * 同步命中（[EInkAsyncImage]
 * 的内存缓存键）。像素值必须逐字节一致，预取写入的缓存项才能被显示路径
 * 以同一键同步命中。
 */
internal fun coverTargetSizePx(width: Dp, height: Dp, density: Density): Pair<Int, Int> =
    with(density) { width.toPx().toInt() to height.toPx().toInt() }

internal fun coverMemoryKey(url: String, widthPx: Int, heightPx: Int) =
    "eink-cover|$url|${widthPx}x$heightPx"

/**
 * 构建封面请求：显示与预取共用的唯一构造点。
 *
 * 二者必须产出完全相同的请求（含显式 `memoryCacheKey`），预取写入的内存
 * 缓存项才能被显示路径同步命中。显式键带目标尺寸：Coil 默认键不含尺寸
 * （无 transformations 时），列表 66dp 与网格 ~96dp 两种尺寸会写同一条目
 * 互相顶替（较小位图被 INEXACT 校验拒绝后又重抓）；分尺寸分键后互不干扰。
 *
 * http(s) 封面 data 为 [EInkCoverData]（经端口抓取字节），其余形态
 * （data: 内联/本地路径）原样交给模块图片栈内置 fetcher。目标尺寸由
 * 模块自设（[size]），不再跨桥。
 *
 * 解码为软件位图（`allowHardware(false)`）：墨水屏灰阶封面是静态小图，
 * GPU 纹理上传无收益，硬件位图路径每次要付 allocateHardwareBitmap +
 * CPU→gralloc 拷贝（真机 Neo 3 Ultra 实测单次 43~92ms）；软件位图留在
 * 进程内存，绘制零分配。缓存键不受影响（配置不在键内）。
 */
internal fun buildEInkCoverRequest(
    context: Context,
    url: String,
    sourceOrigin: String?,
    widthPx: Int,
    heightPx: Int,
): ImageRequest = ImageRequest.Builder(context)
    .data(coverRequestData(url, sourceOrigin))
    .size(widthPx, heightPx)
    .allowHardware(false)
    .memoryCacheKey(coverMemoryKey(url, widthPx, heightPx))
    .build()

/**
 * E-Ink 书籍封面（书架/搜索结果等列表项复用）。
 *
 * Feature 组件（迁移计划 T3.3 下沉）：依赖 [EInkEngineRegistry] 业务
 * 端口（CoverEngine），不属于 Design System（规范 §44），供书架/搜索/
 * 详情等多个 feature 共用，故落在 bookshelf 包。
 *
 * 封面加载与 [EInkAsyncImage] 共用缓存命中与异步显示逻辑，使用模块自有 ImageLoader
 * （[einkImageLoader]），不在 Compose 侧做 bitmap copy 或额外 LruCache；
 * 内存缓存与请求生命周期由模块图片栈管理，http(s) 封面字节经
 * CoverEngine 端口回到宿主管线（防盗链头/解密/持久缓存在宿主侧），
 * 非 http(s) 封面由内置 fetcher 直接解析。
 *
 * 封面统一 [EInkShapes.medium]（4dp）圆角裁剪，对齐 MD3 主工程
 * CoilBookCover 的 RoundedCornerShape(4.dp)；文字占位封面同理被裁剪，
 * 保持加载前后轮廓一致。阴影不做（E-Ink 零阴影规范，主工程亦为可选）。
 *
 * 无封面地址、用户开启“使用默认封面”、加载中或加载失败时，显示文字
 * 占位封面（竖排大字书卷式，见 [EInkDefaultCover]）。
 *
 * [overlay]：随封面渲染内容叠加的槽位（书架进度计数标等），参数告知
 * 当前是否正在渲染占位封面（无地址/默认封面开关/加载中/加载失败均为
 * 真）。叠加内容要按占位/真实封面分流摆放位置时依赖该参数——占位判定
 * 只在组件内部成立，调用侧无法预知加载结果。
 */
@Composable
fun EInkBookCover(
    url: String?,
    name: String,
    author: String? = null,
    modifier: Modifier = Modifier,
    width: Dp = EInkCoverWidth,
    height: Dp = EInkCoverHeight,
    sourceOrigin: String? = null,
    overlay: (@Composable BoxScope.(showingPlaceholder: Boolean) -> Unit)? = null,
) {
    // 单点 clip：加载图与占位共用同一圆角轮廓（draw 阶段裁剪，静态单帧）；
    // 三条路径统一包一层 Box，overlay 与内容同界
    if (url.isNullOrBlank() || EInkEngineRegistry.globalSettings.useDefaultCover) {
        Box(modifier = modifier.clip(EInkShapes.medium)) {
            EInkDefaultCover(name = name, author = author, modifier = Modifier.matchParentSize())
            overlay?.invoke(this, true)
        }
        return
    }

    val density = LocalDensity.current
    val (targetWidthPx, targetHeightPx) = coverTargetSizePx(width, height, density)

    val context = LocalContext.current

    val loader = einkImageLoader(context)
    val key = coverMemoryKey(url, targetWidthPx, targetHeightPx)
    val painter = rememberCachedPainter(loader, context, key)
    if (painter != null) {
        Box(modifier = modifier.clip(EInkShapes.medium)) {
            Image(
                painter,
                name,
                Modifier.matchParentSize(),
                contentScale = ContentScale.Crop
            )
            overlay?.invoke(this, false)
        }
        return
    }

    // 请求实例按入参 remember：重组间保持同一 ImageRequest，避免请求被
    // 反复重建。过渡动画零配置——模块自有 loader 即 Coil 默认（无 crossfade）
    val model: Any = remember(context, url, sourceOrigin, targetWidthPx, targetHeightPx) {
        buildEInkCoverRequest(context, url, sourceOrigin, targetWidthPx, targetHeightPx)
    }

    // 占位 lambda 稳定实例（键随 name/author 变化）：每次重组新建会让
    // EInkAsyncImage 的占位内容反复换实例。占位内容用 fillMaxSize（单例
    // Modifier）填满 EInkAsyncImage 自身边界，与外层传入的尺寸修饰效果一致
    val placeholderContent: @Composable () -> Unit = remember(name, author) {
        { EInkDefaultCover(name = name, author = author, modifier = Modifier.fillMaxSize()) }
    }

    LoadImage(
        model = model,
        contentDescription = name,
        modifier = modifier.clip(EInkShapes.medium),
        loader = loader,
        loading = placeholderContent,
        failure = placeholderContent,
        overlay = overlay,
    )
}

/**
 * 文字占位封面（竖排大字书卷式）：无封面时保证封面区域正常显示。
 *
 * 版式（参考用户的默认封面样例）：书名大字裸排贴右缘自上而下，每列
 * 至多 8 字、最多两列（右列先读），无框无印；作者小字竖排居标题块
 * 左侧、垂直锚定封面中线（位置稳定，不随书名长短浮动），尾缀「/ 著」
 * 落款。标签【…】与副标题（…）按解析规则不上封面。
 *
 * 字号规则：书名每列至多 8 字——8 字内单列（短名大字，上限 0.17W），
 * 超出折两列（右列先读、首列填满 8 字其余进次列，至多两列共 16 字，
 * 仍超出截断），字号由最长列推导——两列时恒为 8 字列字号（0.137W），
 * 所有长名书号一致（下限 0.07W）；作者列 0.085W、限高 0.88H，单列时
 * 居书名列左侧（0.55W），双列时随标题块左移，超长截「…」后仍补
 * 「/ 著」。空作者整列不画。书名列贴右缘——封面右上角不摆任何角标
 * （网格未读角标由调用侧置于左上角避让），封面绘制本身不感知角标。
 *
 * 字体与界面排版同源：从 Compose 字体解析器获取 [EInkTheme.typography] 的宿主字体
 * （[io.legado.app.eink.contract.EInkHostActivity.uiFontFamily] 注入，
 * 默认平台字体），与界面 Text 同一套字体解析，天然跟随字体切换；书名
 * Bold、作者 Normal，同为墨色。颜色全部由主题下发（纸面 surface、墨字
 * onSurface、界线 outline），灰阶对比靠“近黑字 + 近白纸”，不用中灰
 * 小字（E-Ink 低对比发虚）。不引入宿主的阴影/描边/自定义字色设置
 * （E-Ink 零阴影，主题单一下发）。
 *
 * 文本解析与截断在 [parseEInkCoverText] / [truncateEInkCoverTitle]
 * （纯函数，单测锚定 AO3 真实书目）；本函数只按上述比例绘制。
 *
 * 形状与外层 clip（EInkBookCover 的 coverModifier，medium）一致：内层
 * 半径小于外层掩模时，1dp 边框的四角弧线会被掩模切掉，视觉上四角缺损。
 */
@Composable
private fun EInkDefaultCover(
    name: String,
    author: String?,
    modifier: Modifier = Modifier,
) {
    val colors = EInkTheme.colorScheme
    // 与界面排版同源的字体族：排版系统全部样式挂载宿主 uiFontFamily
    //（默认平台字体），封面直绘消费同一族，保证界面字体统一
    val coverFontFamily = EInkTheme.typography.bodyMedium.fontFamily
    val resolver = LocalFontFamilyResolver.current
    Box(
        modifier = modifier
            .background(color = colors.surface, shape = EInkShapes.medium)
            .border(width = 1.dp, color = colors.outline, shape = EInkShapes.medium)
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val viewWidth = size.width
                    val viewHeight = size.height
                    if (viewWidth <= 0f || viewHeight <= 0f) {
                        return@drawWithCache onDrawBehind { }
                    }

                    val parsed = parseEInkCoverText(name)
                    onDrawBehind(
                        typoCoverDraw(
                            author,
                            parsed,
                            viewWidth,
                            viewHeight,
                            colors,
                            resolver.resolveAsTypeface(coverFontFamily, FontWeight.Bold).value,
                            resolver.resolveAsTypeface(coverFontFamily).value,
                        )
                    )
                }
        )
    }
}

/** 仅在尺寸、内容、主题或解析出的字体变化时重建画笔和字位。 */
private fun typoCoverDraw(
    author: String?,
    parsed: EInkCoverText,
    viewWidth: Float,
    viewHeight: Float,
    colors: EInkColorScheme,
    titleFont: Typeface,
    authorFont: Typeface,
): DrawScope.() -> Unit {
    val title = truncateEInkCoverTitle(parsed.title, 16)
    val titleCount = title.codePointCount(0, title.length)
    val columnLen = minOf(8, titleCount)
    val split = title.offsetByCodePoints(0, columnLen)
    val titleSize = minOf(
        viewWidth * 0.17f,
        viewHeight * 0.86f / (1f + 1.08f * (columnLen - 1).coerceAtLeast(0)),
    ).coerceAtLeast(viewWidth * 0.07f)
    val titlePitch = titleSize * 1.08f
    val titleTop = viewHeight * 0.07f
    val firstCenterX = viewWidth * 0.75f
    val secondCenterX = firstCenterX - titleSize * 1.35f
    val ink = colors.onSurface.toArgb()
    val titlePaint = coverPaint(titleFont, titleSize, ink)
    val titleBaseline = titleTop - titlePaint.fontMetricsInt.ascent

    // 落款两处接缝各加 0.45 个字距，整体仍以封面中线为锚点。
    val authorSize = viewWidth * 0.085f
    val pitch = authorSize * 1.15f
    val maxChars = ((viewHeight * 0.88f / pitch) - 3).toInt().coerceAtLeast(1)
    val byline = coverByline(author, maxChars)
    val count = byline.codePointCount(0, byline.length)
    val authorCenterX = if (titleCount > 8) {
        secondCenterX - (titleSize + authorSize) / 2f - viewWidth * 0.04f
    } else {
        viewWidth * 0.55f
    }
    val gap = pitch * 0.45f
    val height = (count - 1) * pitch + 2 * gap + authorSize
    val authorTop = ((viewHeight - height) / 2f).coerceAtLeast(viewHeight * 0.06f)
    val authorPaint = if (byline.isEmpty()) null else coverPaint(authorFont, authorSize, ink)
    val authorBaseline = authorTop - (authorPaint?.fontMetricsInt?.ascent ?: 0)
    return {
        val canvas = drawContext.canvas.nativeCanvas
        canvas.drawColumn(title, 0, split, firstCenterX, titleBaseline, titlePitch, titlePaint)
        canvas.drawColumn(title, split, title.length, secondCenterX, titleBaseline, titlePitch, titlePaint)
        if (authorPaint != null) {
            canvas.drawColumn(byline, 0, byline.length, authorCenterX, authorBaseline, pitch, authorPaint, gap)
        }
    }
}

private fun coverPaint(font: Typeface, size: Float, ink: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = font
    textSize = size
    color = ink
    textAlign = Paint.Align.CENTER
}

// 竖排字位已知，直接绘制原串的码点区间，避免逐字创建段落布局及临时字符串。
private fun Canvas.drawColumn(
    text: String,
    start: Int,
    end: Int,
    x: Float,
    baseline: Float,
    pitch: Float,
    paint: Paint,
    bylineGap: Float = 0f,
) {
    var offset = start
    var y = baseline
    while (offset < end) {
        val next = text.offsetByCodePoints(offset, 1)
        drawText(text, offset, next, x, y, paint)
        y += pitch
        if (bylineGap != 0f && next >= end - 2) y += bylineGap
        offset = next
    }
}
