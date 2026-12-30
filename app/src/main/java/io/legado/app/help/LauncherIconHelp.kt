package io.legado.app.help

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import io.legado.app.constant.PreferKey
import io.legado.app.help.config.AppConfigStore
import io.legado.app.ui.main.Launcher0
import io.legado.app.ui.main.Launcher1
import io.legado.app.ui.main.Launcher2
import io.legado.app.ui.main.Launcher3
import io.legado.app.ui.main.Launcher4
import io.legado.app.ui.main.Launcher5
import io.legado.app.ui.main.Launcher6
import io.legado.app.ui.main.LauncherW
import io.legado.app.ui.main.MainActivity
import splitties.init.appCtx

/**
 * Created by GKF on 2018/2/27.
 * 更换图标
 */
object LauncherIconHelp {
    private val packageManager: PackageManager = appCtx.packageManager
    private val componentNames = arrayListOf(
        ComponentName(appCtx, LauncherW::class.java.name),
        ComponentName(appCtx, Launcher0::class.java.name),
        ComponentName(appCtx, Launcher1::class.java.name),
        ComponentName(appCtx, Launcher2::class.java.name),
        ComponentName(appCtx, Launcher3::class.java.name),
        ComponentName(appCtx, Launcher4::class.java.name),
        ComponentName(appCtx, Launcher5::class.java.name),
        ComponentName(appCtx, Launcher6::class.java.name)
    )

    private val main = ComponentName(appCtx, MainActivity::class.java)
    private val legacy = ComponentName(appCtx, "io.legado.app.eink.LauncherEInk")
    private val entries = (listOf(main) + componentNames + legacy).associateBy { it.className }

    // 仅手动换图标时可能需要停用 MainActivity，掌阅固件在前台停用会杀任务。
    private var pendingDisable: ComponentName? = null

    @Synchronized
    fun changeIcon(icon: String?) {
        if (icon.isNullOrEmpty()) return
        val requested = componentNames.firstOrNull {
            icon.equals(it.className.substringAfterLast('.'), ignoreCase = true)
        } ?: main
        val enabled = enabledEntries()
        // 旧入口与默认图标相同，重复选择默认图标时保留已有桌面位置。
        if (requested == main && enabled == setOf(legacy.className)) return
        applyIcon(enabled, requested.className)
    }

    @Synchronized
    fun migrateLegacyIcon() {
        val saved = AppConfigStore.getString(PreferKey.einkLauncherRestoreEntry) ?: return
        val enabled = enabledEntries()
        val target = legacyIconTarget(enabled, legacy.className, componentNames.map { it.className }, saved)
        if (target != null) applyIcon(enabled, target)
        AppConfigStore.remove(PreferKey.einkLauncherRestoreEntry)
    }

    /**
     * 应用整体不可见（最后一个 Activity onStop）时套用挂起的入口停用。
     * 此时无前台 Activity，任何组件停用都安全；经 App 的 appVisible 流驱动。
     */
    @Synchronized
    fun onAppInvisible() {
        val pending = pendingDisable ?: return
        pendingDisable = null
        packageManager.setComponentEnabledSetting(
            pending, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
        )
    }

    private fun enabledEntries(): Set<String> =
        entries.filterValues { component ->
            when (packageManager.getComponentEnabledSetting(component)) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> component == main
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                else -> false
            }
        }.keys

    private fun applyIcon(enabled: Set<String>, target: String) {
        val changes = launcherChanges(enabled, target)
        // 两阶段拆分：MainActivity 本体的停用挂起（见 [pendingDisable]）；
        // 目标启用与别名停用立即套用（旧系统先开目标再关多余的收敛顺序不变）。
        val deferred = deferredLauncherDisable(enabled, target, main.className)
        pendingDisable = deferred?.let(entries::getValue)
        val immediate = changes.filter { it != deferred }
        if (immediate.isNotEmpty()) {
            if (Build.VERSION.SDK_INT >= 33) {
                packageManager.setComponentEnabledSettings(immediate.map { name ->
                    PackageManager.ComponentEnabledSetting(
                        entries.getValue(name), enabledState(name == target), PackageManager.DONT_KILL_APP
                    )
                })
            } else {
                for (name in immediate) {
                    packageManager.setComponentEnabledSetting(
                        entries.getValue(name), enabledState(name == target), PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
    }

    private fun enabledState(enabled: Boolean) = if (enabled) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } else {
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }
}

/** 只修复旧版遗留的双入口或恢复被覆盖的自选图标。唯一的默认图标原地保留。 */
internal fun legacyIconTarget(
    enabled: Set<String>,
    legacy: String,
    customIcons: List<String>,
    saved: String,
): String? {
    if (legacy !in enabled) return null
    return enabled.firstOrNull { it != legacy } ?: saved.takeIf { it in customIcons }
}

/** 旧系统必须先打开目标，再关掉多余入口。中断后重新执行也能收敛。 */
internal fun launcherChanges(enabled: Set<String>, target: String): List<String> =
    buildList {
        if (target !in enabled) add(target)
        addAll(enabled - target)
    }

/**
 * 要挂起到应用不可见后再套用的停用项：仅 Activity 本体（MainActivity）的
 * 停用——它可能正是前台 Activity 的组件，前台禁用会被固件杀任务。目标
 * 启用与别名停用即时安全，不进挂起；[target] 就是本体时也不挂起（它是启用）。
 */
internal fun deferredLauncherDisable(enabled: Set<String>, target: String, activityEntry: String): String? =
    activityEntry.takeIf { it != target && it in enabled }
