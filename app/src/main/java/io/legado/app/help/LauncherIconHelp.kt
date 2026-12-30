package io.legado.app.help

import android.content.ComponentName
import android.content.pm.PackageManager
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

    fun changeIcon(icon: String?) {
        if (icon.isNullOrEmpty()) return
        var hasEnabled = false
        componentNames.forEach {
            if (icon.equals(it.className.substringAfterLast("."), true)) {
                hasEnabled = true
                //启用
                packageManager.setComponentEnabledSetting(
                    it,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            } else {
                //禁用
                packageManager.setComponentEnabledSetting(
                    it,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
        if (hasEnabled) {
            packageManager.setComponentEnabledSetting(
                ComponentName(appCtx, MainActivity::class.java.name),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } else {
            packageManager.setComponentEnabledSetting(
                ComponentName(appCtx, MainActivity::class.java.name),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    /**
     * 墨水屏 launcher 直达入口随 eInkMode 同步切换（见 Manifest LauncherEInk
     * 别名）：开启则记录当前全模式入口后停用全集、只留直达别名——冷启动直接
     * 落 EInkMainActivity，不再绕道全模式 MainActivity；关闭则恢复记录项
     * （缺省 MainActivity）。幂等：状态已一致时零操作，冷启动收集器重复调用
     * 即自愈。调用方须在启动全模式入口的 Intent 之前完成恢复（DISABLED 状态
     * 下的启动会被系统拒绝）。
     */
    fun syncEInkLauncher(eInkMode: Boolean) {
        // 别名在 Manifest 里缺省 disabled，DEFAULT 即停用：只有显式 ENABLED 算启用
        val aliasEnabled = packageManager.getComponentEnabledSetting(einkEntry) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        if (eInkMode == aliasEnabled) return
        if (eInkMode) {
            AppConfigStore.putString(PreferKey.einkLauncherRestoreEntry, currentFullModeEntry())
            setEnabled(einkEntry, true)
            fullModeEntries.forEach { setEnabled(it, false) }
        } else {
            setEnabled(einkEntry, false)
            restoreFullModeEntry(AppConfigStore.getString(PreferKey.einkLauncherRestoreEntry))
            AppConfigStore.putString(PreferKey.einkLauncherRestoreEntry, null)
        }
    }

    /** 当前启用的全模式入口类名：DEFAULT 按启用算（未动过图标时MainActivity 从未被显式置位）。 */
    private fun currentFullModeEntry(): String =
        fullModeEntries.firstOrNull { isEffectivelyEnabled(it) }?.className
            ?: MainActivity::class.java.name

    private fun restoreFullModeEntry(entryName: String?) {
        val target = entryName ?: MainActivity::class.java.name
        fullModeEntries.forEach { setEnabled(it, it.className == target) }
    }

    private fun isEffectivelyEnabled(component: ComponentName): Boolean {
        val state = packageManager.getComponentEnabledSetting(component)
        return state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
    }

    private fun setEnabled(component: ComponentName, enabled: Boolean) {
        packageManager.setComponentEnabledSetting(
            component,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

}
