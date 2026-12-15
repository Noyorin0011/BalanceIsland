package com.noyorin.balanceisland.display

import org.junit.Assert.assertEquals
import org.junit.Test

class AppBackgroundPreferencesTest {
    @Test
    fun computeTargetSizePreservesAspectRatioWithinMaxEdge() {
        assertEquals(1200 to 900, AppBackgroundPreferences.computeTargetSize(1200, 900, 1600))
        assertEquals(1600 to 1200, AppBackgroundPreferences.computeTargetSize(3200, 2400, 1600))
        assertEquals(900 to 1600, AppBackgroundPreferences.computeTargetSize(1800, 3200, 1600))
        assertEquals(1 to 1, AppBackgroundPreferences.computeTargetSize(0, 0, 1600))
    }

    @Test
    fun calculateInSampleSizeDownsamplesOversizedImages() {
        assertEquals(1, AppBackgroundPreferences.calculateInSampleSize(1200, 900, 1600))
        assertEquals(1, AppBackgroundPreferences.calculateInSampleSize(1600, 1200, 1600))
        assertEquals(2, AppBackgroundPreferences.calculateInSampleSize(4000, 3000, 1600))
        assertEquals(4, AppBackgroundPreferences.calculateInSampleSize(6400, 4800, 1600))
        assertEquals(1, AppBackgroundPreferences.calculateInSampleSize(0, 0, 1600))
    }

    @Test
    fun clampDimAlphaConstrainsAndRounds() {
        assertEquals(0f, AppBackgroundPreferences.clampDimAlpha(-0.4f), 0.0001f)
        assertEquals(0.65f, AppBackgroundPreferences.clampDimAlpha(0.9f), 0.0001f)
        assertEquals(0.24f, AppBackgroundPreferences.clampDimAlpha(0.243f), 0.0001f)
        assertEquals(
            AppBackgroundPreferences.DEFAULT_DIM_ALPHA,
            AppBackgroundPreferences.clampDimAlpha(Float.NaN),
            0.0001f
        )
    }

    @Test
    fun clampFrostIntensityConstrainsAndRounds() {
        assertEquals(0f, AppBackgroundPreferences.clampFrostIntensity(-0.2f), 0.0001f)
        assertEquals(0.70f, AppBackgroundPreferences.clampFrostIntensity(1.4f), 0.0001f)
        assertEquals(0.42f, AppBackgroundPreferences.clampFrostIntensity(0.424f), 0.0001f)
        assertEquals(
            AppBackgroundPreferences.DEFAULT_FROST_INTENSITY,
            AppBackgroundPreferences.clampFrostIntensity(Float.NaN),
            0.0001f
        )
    }

    @Test
    fun clampAccentHueConstrainsRoundsAndCoversAllPresets() {
        assertEquals(0f, AppBackgroundPreferences.clampAccentHue(-15f), 0.0001f)
        assertEquals(360f, AppBackgroundPreferences.clampAccentHue(420f), 0.0001f)
        assertEquals(214f, AppBackgroundPreferences.clampAccentHue(213.6f), 0.0001f)
        assertEquals(
            AppBackgroundPreferences.DEFAULT_CUSTOM_ACCENT_HUE,
            AppBackgroundPreferences.clampAccentHue(Float.NaN),
            0.0001f
        )
        assertEquals(7, AppThemeColorPreset.entries.size)
    }
}
