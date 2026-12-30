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

    /** 全模式 launcher 入口全集（MainActivity + 图标别名体系，恰有一个启用）。 */
    private val fullModeEntries =
        listOf(ComponentName(appCtx, MainActivity::class.java.name)) + componentNames

    /** 墨水屏 launcher 直达别名（targetActivity=EInkMainActivity，见 Manifest）。 */
    private val einkEntry = ComponentName(appCtx, "io.legado.app.eink.LauncherEInk")

    private val entries = (fullModeEntries + einkEntry).associateBy { it.className }

    @Synchronized
    fun changeIcon(icon: String?) {
        if (icon.isNullOrEmpty()) return
        val requested = componentNames.firstOrNull {
            icon.equals(it.className.substringAfterLast('.'), ignoreCase = true)
        } ?: fullModeEntries.first()
        sync(requested.className)
    }

    // 退出按钮和设置流可并发调用。在锁内重读当前值，避免延迟到达的旧事件切回墨水屏。
    @Synchronized
    fun syncEInkLauncher() = sync(requestedIcon = null)

    private fun sync(requestedIcon: String?) {
        val eink = AppConfigStore.getBoolean(PreferKey.eInkMode) == true
        val enabled = entries.filterValues { component ->
            when (packageManager.getComponentEnabledSetting(component)) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> component == fullModeEntries.first()
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                else -> false
            }
        }.keys
        val saved = AppConfigStore.getString(PreferKey.einkLauncherRestoreEntry)
        val current = enabled.firstOrNull { it != einkEntry.className }
        val restore = requestedIcon ?: if (einkEntry.className in enabled || current == null) {
            saved ?: current
        } else {
            current
        }
        val names = entries.keys.toList()
        val full = launcherTarget(names, false, restore)
        if (eink && saved != full) AppConfigStore.putString(PreferKey.einkLauncherRestoreEntry, full)
        val target = launcherTarget(names, eink, full)
        val changes = launcherChanges(enabled, target)
        if (changes.isNotEmpty()) {
            if (Build.VERSION.SDK_INT >= 33) {
                packageManager.setComponentEnabledSettings(changes.map { name ->
                    PackageManager.ComponentEnabledSetting(
                        entries.getValue(name), enabledState(name == target), PackageManager.DONT_KILL_APP
                    )
                })
            } else {
                for (name in changes) {
                    packageManager.setComponentEnabledSetting(
                        entries.getValue(name), enabledState(name == target), PackageManager.DONT_KILL_APP
                    )
                }
            }
        }
        if (!eink && saved != null) AppConfigStore.putString(PreferKey.einkLauncherRestoreEntry, null)
    }

    private fun enabledState(enabled: Boolean) = if (enabled) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } else {
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }
}

/** 顺序与 fullModeEntries + einkEntry 一致，首项是默认入口，末项是墨水屏。 */
internal fun launcherTarget(entries: List<String>, eink: Boolean, restore: String?): String =
    if (eink) entries.last()
    else restore?.takeIf { it != entries.last() && it in entries } ?: entries.first()

/** 旧系统必须先打开目标，再关掉多余入口。中断后重新执行也能收敛。 */
internal fun launcherChanges(enabled: Set<String>, target: String): List<String> =
    buildList {
        if (target !in enabled) add(target)
        addAll(enabled - target)
    }
