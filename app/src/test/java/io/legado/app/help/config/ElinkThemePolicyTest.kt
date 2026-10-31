package io.legado.app.help.config

import io.legado.app.constant.ReadMenuBlurMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElinkThemePolicyTest {

    @Test
    fun elinkThemeValueMatchesThemeResolverSource() {
        assertEquals("4", ElinkThemePolicy.APP_THEME_ELINK)
    }

    @Test
    fun isElinkThemeOnlyMatchesLiteral4() {
        assertTrue(ElinkThemePolicy.isElinkTheme("4"))
        assertFalse(ElinkThemePolicy.isElinkTheme("0"))
        assertFalse(ElinkThemePolicy.isElinkTheme("12"))
        assertFalse(ElinkThemePolicy.isElinkTheme(""))
        assertFalse(ElinkThemePolicy.isElinkTheme(null))
    }

    @Test
    fun darkThemeForcedLightOnlyForElink() {
        assertTrue(ElinkThemePolicy.effectiveDarkTheme(darkTheme = true, isElinkTheme = false))
        assertFalse(ElinkThemePolicy.effectiveDarkTheme(darkTheme = true, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectiveDarkTheme(darkTheme = false, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectiveDarkTheme(darkTheme = false, isElinkTheme = false))
    }

    @Test
    fun blurKeptOnlyWhenEnabledOutsideElink() {
        assertTrue(ElinkThemePolicy.effectiveEnableBlur(enableBlur = true, isElinkTheme = false))
        assertFalse(ElinkThemePolicy.effectiveEnableBlur(enableBlur = true, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectiveEnableBlur(enableBlur = false, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectiveEnableBlur(enableBlur = false, isElinkTheme = false))
    }

    @Test
    fun predictiveBackDisabledOnlyForElink() {
        assertTrue(ElinkThemePolicy.effectivePredictiveBack(true, isElinkTheme = false))
        assertFalse(ElinkThemePolicy.effectivePredictiveBack(true, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectivePredictiveBack(false, isElinkTheme = true))
    }

    @Test
    fun liquidGlassDisabledOnlyForElink() {
        assertTrue(ElinkThemePolicy.effectiveLiquidGlass(true, isElinkTheme = false))
        assertFalse(ElinkThemePolicy.effectiveLiquidGlass(true, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectiveLiquidGlass(false, isElinkTheme = true))
    }

    @Test
    fun liquidTopBarButtonStyleSuppressedForElink() {
        assertTrue(ElinkThemePolicy.isLiquidTopBarButtonStyle("liquid", isElinkTheme = false))
        assertFalse(ElinkThemePolicy.isLiquidTopBarButtonStyle("liquid", isElinkTheme = true))
        assertFalse(ElinkThemePolicy.isLiquidTopBarButtonStyle("tonal", isElinkTheme = false))
        assertFalse(ElinkThemePolicy.isLiquidTopBarButtonStyle(null, isElinkTheme = false))
    }

    @Test
    fun readMenuBlurModeForcedNoneForElink() {
        assertEquals(
            ReadMenuBlurMode.None,
            ElinkThemePolicy.effectiveReadMenuBlurMode(ReadMenuBlurMode.Haze, isElinkTheme = true),
        )
        assertEquals(
            ReadMenuBlurMode.None,
            ElinkThemePolicy.effectiveReadMenuBlurMode(ReadMenuBlurMode.LiquidGlass, isElinkTheme = true),
        )
        assertEquals(
            ReadMenuBlurMode.Haze,
            ElinkThemePolicy.effectiveReadMenuBlurMode(ReadMenuBlurMode.Haze, isElinkTheme = false),
        )
        assertEquals(
            ReadMenuBlurMode.None,
            ElinkThemePolicy.effectiveReadMenuBlurMode(ReadMenuBlurMode.None, isElinkTheme = true),
        )
    }

    @Test
    fun backgroundImageBlurRadiusZeroedForElink() {
        assertEquals(0, ElinkThemePolicy.effectiveBackgroundImageBlurRadius(12, isElinkTheme = true))
        assertEquals(12, ElinkThemePolicy.effectiveBackgroundImageBlurRadius(12, isElinkTheme = false))
        assertEquals(0, ElinkThemePolicy.effectiveBackgroundImageBlurRadius(0, isElinkTheme = false))
    }

    @Test
    fun coverShadowSuppressedOnlyForElink() {
        assertTrue(ElinkThemePolicy.effectiveCoverShadow(true, isElinkTheme = false))
        assertFalse(ElinkThemePolicy.effectiveCoverShadow(true, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectiveCoverShadow(false, isElinkTheme = true))
    }

    @Test
    fun capsuleShadowStrengthZeroedForElink() {
        assertEquals(0, ElinkThemePolicy.effectiveCapsuleShadowStrength(3, isElinkTheme = true))
        assertEquals(3, ElinkThemePolicy.effectiveCapsuleShadowStrength(3, isElinkTheme = false))
    }

    @Test
    fun imageCrossfadeKeptOnlyOutsideElink() {
        assertTrue(ElinkThemePolicy.effectiveImageCrossfade(true, isElinkTheme = false))
        assertFalse(ElinkThemePolicy.effectiveImageCrossfade(true, isElinkTheme = true))
        assertFalse(ElinkThemePolicy.effectiveImageCrossfade(false, isElinkTheme = true))
    }
}
