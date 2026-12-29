package io.legado.app.eink.bridge

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 排版落盘防抖窗口（毫秒）：连续调参只在停止变化后落盘一次。 */
internal const val STYLE_SAVE_DEBOUNCE_MILLIS = 1_000L

/**
 * 排版落盘防抖：[submit] 取消上一次待写并重新计时，到点才落盘；[flush]
 * 把待写立即落盘（离开阅读页、保存进度时调用），无待写则不动作。
 *
 * 内存态不经本类——调用方在 [submit] 前已同步更新内存配置，实时预览
 * 不依赖落盘。代价：防抖窗口内进程被杀会丢失最后一笔改动。
 *
 * 只在调用方线程使用 [submit] / [flush]（宿主里均为 applyStyle / unregister
 * 所在的主线程）；[save] 在 [scope] 上执行。
 */
internal class StyleSaveDebouncer(
    private val scope: CoroutineScope,
    private val save: () -> Unit,
    private val delayMillis: Long = STYLE_SAVE_DEBOUNCE_MILLIS,
) {
    private var pending: Job? = null

    /** 提交一次待写：重置计时。 */
    fun submit() {
        pending?.cancel()
        pending = scope.launch {
            delay(delayMillis)
            save()
        }
    }

    /** 立即落盘待写；返回是否确有待写被落盘。 */
    fun flush(): Boolean {
        val job = pending ?: return false
        pending = null
        if (!job.isActive) return false
        job.cancel()
        save()
        return true
    }
}
