package io.legado.app.help

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import io.legado.app.constant.PreferKey
import io.legado.app.help.storage.alwaysIgnoredPreferenceKeys
import io.legado.app.ui.main.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class LegacyLauncherTest {
    @Test fun legacyIconAlsoUsesMainActivityForModeSelection() {
        val app = RuntimeEnvironment.getApplication()
        val legacy = ComponentName(app, "io.legado.app.eink.LauncherEInk")
        val info = app.packageManager.getActivityInfo(legacy, PackageManager.MATCH_DISABLED_COMPONENTS)
        assertEquals(MainActivity::class.java.name, info.targetActivity)
        assertTrue(!info.enabled)
    }
}

class LauncherSelectionTest {
    private val entries = listOf("Main", "Icon", "Ink")

    @Test fun keepSoleLegacyDefaultIconAndIgnoreObsoleteRestoreNames() {
        assertNull(legacyIconTarget(setOf("Ink"), "Ink", listOf("Icon"), "Main"))
        assertNull(legacyIconTarget(setOf("Ink"), "Ink", listOf("Icon"), "obsolete"))
        assertNull(legacyIconTarget(setOf("Ink"), "Ink", listOf("Icon"), "Ink"))
        assertTrue(PreferKey.einkLauncherRestoreEntry in alwaysIgnoredPreferenceKeys)
    }

    @Test fun migrateOnlyDuplicateOrOverriddenIcons() {
        val icons = listOf("Icon")
        assertEquals("Icon", legacyIconTarget(setOf("Ink"), "Ink", icons, "Icon"))
        assertEquals("Main", legacyIconTarget(setOf("Main", "Ink"), "Ink", icons, "Main"))
        assertEquals("Icon", legacyIconTarget(setOf("Icon", "Ink"), "Ink", icons, "Main"))
        assertNull(legacyIconTarget(setOf("Main"), "Ink", icons, "Icon"))
        assertNull(legacyIconTarget(setOf("Icon"), "Ink", icons, "Main"))
    }

    @Test fun enableFirstAndRepairInterruptedSwitches() {
        assertEquals(listOf("Icon", "Ink"), launcherChanges(setOf("Ink"), "Icon"))
        assertEquals(listOf("Main"), launcherChanges(emptySet(), "Main"))
        assertEquals(listOf("Icon", "Ink"), launcherChanges(entries.toSet(), "Main"))
        assertTrue(launcherChanges(setOf("Icon"), "Icon").isEmpty())
    }

    @Test fun everyPartialSwitchCanResumeWithoutLosingTheLastEntry() {
        for (mask in 0 until (1 shl entries.size)) {
            for (target in listOf("Main", "Icon")) {
                val enabled = entries.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.toMutableSet()
                for (name in launcherChanges(enabled, target)) {
                    if (name == target) enabled.add(name) else enabled.remove(name)
                    assertTrue(enabled.isNotEmpty())
                }
                assertEquals(setOf(target), enabled)
            }
        }
    }

    /** 用户手动换图标时，只有 MainActivity 本体的停用挂起。 */
    @Test fun onlyMainActivityDisableIsDeferredUntilInvisible() {
        assertEquals("Main", deferredLauncherDisable(setOf("Main"), target = "Icon", activityEntry = "Main"))
        assertNull(deferredLauncherDisable(setOf("Ink"), target = "Main", activityEntry = "Main"))
        assertNull(deferredLauncherDisable(setOf("Main"), target = "Main", activityEntry = "Main"))
        assertNull(deferredLauncherDisable(setOf("Icon"), target = "Main", activityEntry = "Main"))
        // 换图标（Icon 成目标）时 MainActivity 同样在用：本体停用也挂起
        assertEquals("Main", deferredLauncherDisable(setOf("Main", "Ink"), target = "Icon", activityEntry = "Main"))
    }
}
