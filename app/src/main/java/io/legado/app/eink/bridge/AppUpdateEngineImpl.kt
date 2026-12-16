package io.legado.app.eink.bridge

import io.legado.app.constant.AppConst
import io.legado.app.domain.gateway.OtherSettingsGateway
import io.legado.app.eink.contract.AppDownloadProgress
import io.legado.app.eink.contract.AppDownloadState
import io.legado.app.eink.contract.AppUpdateEngine
import io.legado.app.eink.contract.AppUpdateInfo
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.config.LocalConfig
import io.legado.app.help.update.AppUpdate
import io.legado.app.help.update.UpToDateException
import io.legado.app.model.Download
import io.legado.app.model.DownloadProgressStore
import io.legado.app.model.DownloadProgressStore.DownloadProgress
import io.legado.app.ui.main.ProcessStartupUpdateCheckGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import splitties.init.appCtx
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 应用更新端口实现：转发完整模式同一条更新链（AppUpdateGitHub 双通道
 * 检查 + DownloadService 下载安装），渠道遵循宿主「更新至版本」设置——
 * E-Ink 侧不新增任何更新语义，两个模式看到同一个更新源。
 */
object AppUpdateEngineImpl : AppUpdateEngine {

    /**
     * 检查挂靠的宿主作用域：不随 E-Ink 入口退出而取消（入口重建后
     * 重新装配的是注册表条目，进行中的检查结果由 UI 侧状态承接）。
     */
    private val checkScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val otherSettingsGateway: OtherSettingsGateway by lazy {
        org.koin.core.context.GlobalContext.get().get()
    }

    /**
     * 启动自动检查门控：eink 自有闸实例——不与完整模式 MainActivity 的闸
     * 共享单例（宿主侧保持上游类形态原样，不为跨模式去重改造原代码）。
     * 跨模式往返各消耗一次是接受的代价：设置键与检查链路仍同一套，
     * 重复表现为多一次启动检查。闸语义仍是「本模式生命周期最多一次」。
     */
    private val einkStartupUpdateCheckGate = ProcessStartupUpdateCheckGate()

    override fun shouldAutoCheckOnStart(): Boolean {
        return einkStartupUpdateCheckGate.consume(
            otherSettingsGateway.currentSettings.autoCheckUpdateOnStart
        )
    }

    override suspend fun checkUpdate(): AppUpdateInfo? {
        val update = AppUpdate.gitHubUpdate
            ?: throw NoStackTraceException("更新源不可用")
        return try {
            update.awaitUpdateInfo(checkScope).toAppUpdateInfo()
        } catch (e: UpToDateException) {
            null
        }
    }

    override suspend fun consumeVersionUpdateLog(): String? {
        val appInfo = AppConst.appInfo
        if (LocalConfig.versionCode == appInfo.versionCode) return null
        // 与完整模式共用版本标记：先进入任一模式消费后，另一模式不再重复展示
        LocalConfig.versionCode = appInfo.versionCode
        return runCatching {
            appCtx.assets.open("updateLog.md").readBytes().decodeToString()
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    override fun startDownload(update: AppUpdateInfo) {
        // 防御：正常路径下 checkUpdate 返回的资产直链/文件名必非空
        //（GitHub API 资产字段保证），此处仅阻断理论上的空值透传
        if (update.downloadUrl.isBlank() || update.fileName.isBlank()) return
        _downloadProgress.value = null
        Download.start(appCtx, update.downloadUrl, update.fileName)
        // progressOf 派生自 StateFlow：collect 首个发射即当前快照，
        // 同地址残留行（上一轮已完成/进行中）无需额外补读
        progressJob?.cancel()
        progressJob = checkScope.launch {
            DownloadProgressStore.progressOf(update.downloadUrl).collect {
                _downloadProgress.value = it?.toAppDownloadProgress()
            }
        }
    }

    private val _downloadProgress = MutableStateFlow<AppDownloadProgress?>(null)
    override val downloadProgress: StateFlow<AppDownloadProgress?> =
        _downloadProgress.asStateFlow()

    private var progressJob: Job? = null

    private fun DownloadProgress.toAppDownloadProgress() =
        AppDownloadProgress(
            state = state.toAppDownloadState(),
            bytesSoFar = bytesSoFar,
            totalBytes = totalBytes,
        )

    private fun AppUpdate.UpdateInfo.toAppUpdateInfo() = AppUpdateInfo(
        versionName = tagName,
        note = updateLog,
        downloadUrl = downloadUrl,
        fileName = fileName
    )
}

/**
 * 模型层下载状态 → 契约状态机投影（1:1，类型穷尽）。
 */
internal fun DownloadProgressStore.DownloadState.toAppDownloadState(): AppDownloadState =
    when (this) {
        DownloadProgressStore.DownloadState.PENDING -> AppDownloadState.PENDING
        DownloadProgressStore.DownloadState.RUNNING -> AppDownloadState.RUNNING
        DownloadProgressStore.DownloadState.PAUSED -> AppDownloadState.PAUSED
        DownloadProgressStore.DownloadState.SUCCEEDED -> AppDownloadState.SUCCEEDED
        DownloadProgressStore.DownloadState.FAILED -> AppDownloadState.FAILED
    }

/**
 * [AppUpdate.AppUpdateInterface.check] 的回调链 → suspend 桥接。
 *
 * 回调在 Coroutine 构造返回后同步挂接，分发竞态窗口为微秒级而网络
 * 检查至少毫秒级，实际不可触发「太快完成回调不执行」；continuation
 * 已取消时 resume 为 no-op（isActive 双保险）。
 */
private suspend fun AppUpdate.AppUpdateInterface.awaitUpdateInfo(
    scope: CoroutineScope
): AppUpdate.UpdateInfo = suspendCancellableCoroutine { continuation ->
    try {
        check(scope)
            .onSuccess { if (continuation.isActive) continuation.resume(it) }
            .onError { if (continuation.isActive) continuation.resumeWithException(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        continuation.resumeWithException(e)
    }
}
