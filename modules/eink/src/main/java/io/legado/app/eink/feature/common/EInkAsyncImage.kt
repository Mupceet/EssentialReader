package io.legado.app.eink.feature.common

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.asPainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest

/**
 * E-Ink 统一的图片加载组件。
 *
 * 对应 JBusDriver 的 AppAsyncImage / MD3 主工程的 Coil AsyncImage：全站
 * 所有网络图片都通过这一个薄封装进入图片库的 Compose 入口，保证
 * ContentScale、占位/失败态一致。
 *
 * 底层使用 Coil：[imageLoader] 由调用方注入（封面管线传入模块自有
 * loader，见 feature/common 的 einkImageLoader），默认回落进程
 * SingletonImageLoader。调用方不要再自行 copy bitmap 或维护第二份
 * LruCache。
 *
 * 刻意不用 SubcomposeAsyncImage（其文档明示子组合慢、不宜用于 Lazy
 * 列表；墨水屏弱 SoC 上会拖慢整页翻帧）：加载中/失败占位以普通 Box
 * 叠层绘制，请求本身仍走无子组合的 [AsyncImage]。
 *
 * 内存缓存命中走同步快路径：[AsyncImagePainter] 即使命中也要经协程派发
 * 才拿到位图（首帧画占位、到位后重画），墨水屏上每次重绘都是一次屏幕
 * 刷新，整页条目如此翻页即两次全页绘制。对设置了显式 `memoryCacheKey`
 * 的请求（封面管线，键由显示/预取共用构造保证一致），组合期直接读缓存
 * 同步绘制：零请求、零占位帧、单次绘制。未命中回落异步路径。
 */
@Composable
fun EInkAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    imageLoader: ImageLoader? = null,
    contentScale: ContentScale = ContentScale.Crop,
    loading: (@Composable () -> Unit)? = null,
    failure: (@Composable () -> Unit)? = null,
) {
    val loader = imageLoader ?: SingletonImageLoader.get(LocalContext.current)
    val request = model as? ImageRequest
    val key = request?.memoryCacheKey
    val painter = if (key != null) rememberCachedPainter(loader, request.context, key) else null
    if (painter != null) {
        Image(painter, contentDescription, modifier, contentScale = contentScale)
    } else {
        LoadImage(model, contentDescription, modifier, loader, contentScale, loading, failure)
    }
}

// 预热命中直接显示，未命中也只查一次。离开组合后再翻回时重新探查。
@Composable
internal fun rememberCachedPainter(loader: ImageLoader, context: Context, key: String): Painter? =
    remember(loader, context, key) {
        loader.memoryCache?.get(MemoryCache.Key(key))?.image?.asPainter(context)
    }

@Composable
internal fun LoadImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier,
    loader: ImageLoader,
    contentScale: ContentScale = ContentScale.Crop,
    loading: (@Composable () -> Unit)?,
    failure: (@Composable () -> Unit)?,
    overlay: (@Composable BoxScope.(showingPlaceholder: Boolean) -> Unit)? = null,
) {
    // null = 请求尚未出首个状态，与 Loading 一样先显示占位（对齐
    // GlideImage「占位立即可见」的行为）
    var state by remember(loader, model) { mutableStateOf<AsyncImagePainter.State?>(null) }
    Box(modifier = modifier) {
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            imageLoader = loader,
            modifier = Modifier.matchParentSize(),
            contentScale = contentScale,
            onState = { state = it },
        )
        when (state) {
            is AsyncImagePainter.State.Error -> {
                failure?.invoke()
                overlay?.invoke(this, true)
            }
            is AsyncImagePainter.State.Success -> overlay?.invoke(this, false)
            else -> {
                loading?.invoke()
                overlay?.invoke(this, true)
            }
        }
    }
}
