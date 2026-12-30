package io.legado.app.eink.feature.common

import android.content.Context
import coil3.memory.MemoryCache
import io.legado.app.eink.contract.EInkEngineRegistry
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 封面解码并发闸（进程级，预取路径专用）：真机 trace（Neo 3 Ultra）冷启动
 * 80 张封面在 Coil 默认 IO 池上并发解码（单张 44~100ms），与首帧 measure
 * 直接抢核。串行预取后单张变快、首帧不被拖慢；显示路径不经此闸——用户
 * 滚动到的新条目始终可立即加载，只是预取让路。
 */
private val prefetchGate = Semaphore(permits = 1)

/**
 * 可等待的封面预取：与 [prefetchCovers] 同请求构造（缓存键一致，显示时
 * 同步命中），区别是**逐张串行执行并等待全部完成**——供冷启动首帧前限时
 * 等待（见 BookshelfCoverPrewarm.prewarmFirstScreenCovers）。[prefetchCovers]
 * 仍是翻页预取的即发即忘形态。
 *
 * @return 实际完成（成功写入内存缓存）的张数；失败项跳过不中断。
 */
internal suspend fun <T> awaitPrefetchCovers(
    context: Context,
    items: List<T>,
    widthPx: Int,
    heightPx: Int,
    coverUrl: (T) -> String?,
    sourceOrigin: (T) -> String?,
): Int {
    if (items.isEmpty()) return 0
    if (EInkEngineRegistry.globalSettings.useDefaultCover) return 0
    val imageLoader = einkImageLoader(context)
    var completed = 0
    for (item in items) {
        val url = coverUrl(item)
        if (url.isNullOrBlank()) continue
        val request = buildEInkCoverRequest(context, url, sourceOrigin(item), widthPx, heightPx)
        val key = request.memoryCacheKey
        // 已在内存缓存的直接计入，不占闸
        if (key != null && imageLoader.memoryCache?.get(MemoryCache.Key(key)) != null) {
            completed++
            continue
        }
        prefetchGate.withPermit {
            runCatching { imageLoader.execute(request) }
                .onSuccess { if (it.image != null) completed++ }
        }
    }
    return completed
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
