package io.legado.app.eink.feature.common

import android.content.Context
import coil3.memory.MemoryCache
import io.legado.app.eink.contract.EInkEngineRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class LocalCover(val url: String, val widthPx: Int, val heightPx: Int)

/**
 * 首屏逐本填充内存缓存。远程封面只读宿主本地缓存，未命中交给显示请求。
 * 本地文件和内联图交给 Coil，content URI 可能访问网络，留给显示路径。
 */
internal suspend fun awaitPrefetchCovers(context: Context, items: List<LocalCover>) {
    if (items.isEmpty() || EInkEngineRegistry.globalSettings.useDefaultCover) return
    val imageLoader = einkImageLoader(context)
    for ((url, widthPx, heightPx) in items) {
        currentCoroutineContext().ensureActive()
        val key = coverMemoryKey(url, widthPx, heightPx)
        if (imageLoader.memoryCache?.get(MemoryCache.Key(key)) != null) continue
        val request = buildEInkCoverRequest(context, url, null, widthPx, heightPx)
        try {
            val local = when {
                request.data is EInkCoverData -> {
                    val bytes = EInkEngineRegistry.coverEngine.cachedCoverBytes(url) ?: continue
                    // 保留显示请求显式的 URL + 尺寸键，仅替换字节来源。
                    request.newBuilder().data(bytes).build()
                }
                url.startsWith("/") || url.startsWith("file:", true) ||
                    url.startsWith("data:", true) -> request
                else -> continue
            }
            imageLoader.execute(local)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 单张缓存损坏不能中断后面的条目。
        }
    }
}

/**
 * 封面预取：把下一页的封面提前载入模块 ImageLoader 的内存缓存。
 *
 * 翻页是同步组合整页新条目：封面若不在内存缓存，Coil 请求即便最终命中
 * 磁盘也要经协程派发，先画文字占位、到位后再重画——墨水屏上两次全页
 * 绘制就是两次屏幕刷新。当前页落定后在后台预取下一页（[enqueue] 只负责
 * 填充缓存，无目标、无 UI 反馈），下次翻页 EInkAsyncImage 的同步命中
 * 快路径直接绘制缓存位图：零占位帧、单次绘制。
 *
 * 请求经 [buildEInkCoverRequest] 与显示路径共用（同一显式缓存键），预取
 * 写入的条目显示时必然同步命中。
 *
 * @param coverUrl 条目取封面地址（空跳过）
 * @param sourceOrigin 条目取书源 origin（书源请求头）
 */
fun <T> prefetchCovers(
    context: Context,
    items: List<T>,
    widthPx: Int,
    heightPx: Int,
    coverUrl: (T) -> String?,
    sourceOrigin: (T) -> String?,
) {
    if (items.isEmpty()) return
    // 「使用默认封面」模式下不显示网络封面，预取纯浪费
    if (EInkEngineRegistry.globalSettings.useDefaultCover) return
    val imageLoader = einkImageLoader(context)
    for (item in items) {
        val url = coverUrl(item)
        if (url.isNullOrBlank()) continue
        imageLoader.enqueue(
            buildEInkCoverRequest(context, url, sourceOrigin(item), widthPx, heightPx)
        )
    }
}
