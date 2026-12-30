package io.legado.app.help

import io.legado.app.constant.PreferKey
import io.legado.app.help.storage.alwaysIgnoredPreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherSelectionTest {
    private val entries = listOf("Main", "Icon", "Ink")

    @Test fun restoreOnlyKnownFullModeEntries() {
        assertEquals("Main", launcherTarget(entries, false, "Ink"))
        assertEquals("Main", launcherTarget(entries, false, "obsolete"))
        assertEquals("Icon", launcherTarget(entries, false, "Icon"))
        assertEquals("Ink", launcherTarget(entries, true, "Icon"))
        assertTrue(PreferKey.einkLauncherRestoreEntry in alwaysIgnoredPreferenceKeys)
    }

    @Test fun enableFirstAndRepairInterruptedSwitches() {
        assertEquals(listOf("Icon", "Ink"), launcherChanges(setOf("Ink"), "Icon"))
        assertEquals(listOf("Ink"), launcherChanges(emptySet(), "Ink"))
        assertEquals(listOf("Main", "Icon"), launcherChanges(entries.toSet(), "Ink"))
        assertTrue(launcherChanges(setOf("Icon"), "Icon").isEmpty())
    }

    @Test fun everyPartialSwitchCanResumeWithoutLosingTheLastEntry() {
        for (mask in 0 until (1 shl entries.size)) {
            for (target in entries) {
                val enabled = entries.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.toMutableSet()
                for (name in launcherChanges(enabled, target)) {
                    if (name == target) enabled.add(name) else enabled.remove(name)
                    assertTrue(enabled.isNotEmpty())
                }
                assertEquals(setOf(target), enabled)
            }
        }
    }
}
