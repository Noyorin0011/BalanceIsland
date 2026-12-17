package com.noyorin.balanceisland.service

import com.noyorin.balanceisland.display.ScreenOffRefreshMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPowerAndDragPolicyTest {

    @Test
    fun refreshPowerPolicyRespectsScreenOffModes() {
        assertEquals(
            1,
            RefreshPowerPolicy.effectiveLoopDelayMinutes(
                baseMinutes = 1,
                screenInteractive = true,
                screenOffMode = ScreenOffRefreshMode.PAUSE
            )
        )
        assertEquals(
            5,
            RefreshPowerPolicy.effectiveLoopDelayMinutes(
                baseMinutes = 5,
                screenInteractive = false,
                screenOffMode = ScreenOffRefreshMode.NORMAL
            )
        )
        assertEquals(
            30,
            RefreshPowerPolicy.effectiveLoopDelayMinutes(
                baseMinutes = 5,
                screenInteractive = false,
                screenOffMode = ScreenOffRefreshMode.REDUCED_30M
            )
        )
        assertEquals(
            60,
            RefreshPowerPolicy.effectiveLoopDelayMinutes(
                baseMinutes = 60,
                screenInteractive = false,
                screenOffMode = ScreenOffRefreshMode.REDUCED_30M
            )
        )
        assertNull(
            RefreshPowerPolicy.effectiveLoopDelayMinutes(
                baseMinutes = 5,
                screenInteractive = false,
                screenOffMode = ScreenOffRefreshMode.PAUSE
            )
        )
    }

    @Test
    fun shouldRunAutoRefreshGatesByScreenOffPauseAndWifiOnlyAndAllowsForce() {
        assertTrue(
            RefreshPowerPolicy.shouldRunAutoRefresh(
                force = false,
                screenInteractive = true,
                screenOffMode = ScreenOffRefreshMode.REDUCED_30M,
                wifiOnly = true,
                isUnmeteredOrWifi = true
            )
        )
        assertFalse(
            RefreshPowerPolicy.shouldRunAutoRefresh(
                force = false,
                screenInteractive = true,
                screenOffMode = ScreenOffRefreshMode.NORMAL,
                wifiOnly = true,
                isUnmeteredOrWifi = false
            )
        )
        assertFalse(
            RefreshPowerPolicy.shouldRunAutoRefresh(
                force = false,
                screenInteractive = false,
                screenOffMode = ScreenOffRefreshMode.PAUSE,
                wifiOnly = false,
                isUnmeteredOrWifi = true
            )
        )
        assertTrue(
            RefreshPowerPolicy.shouldRunAutoRefresh(
                force = true,
                screenInteractive = false,
                screenOffMode = ScreenOffRefreshMode.PAUSE,
                wifiOnly = true,
                isUnmeteredOrWifi = false
            )
        )
    }

    @Test
    fun overlayDragMathComputesClampedOffsetsForStartAndEndGravity() {
        // LEFT_SAFE (alignStart = true), density = 3f, baseInset = 48px (16dp)
        val leftResult = OverlayDragMath.computeOffsets(
            alignStart = true,
            startParamsX = 48,
            startParamsY = 0,
            deltaX = 60,
            deltaY = 30,
            baseInsetPx = 48,
            density = 3f
        )
        assertEquals(OverlayDragMath.DragOffsetResult(20, 10), leftResult)

        // RIGHT_SAFE (alignStart = false): dragging left (deltaX < 0) increases distance from right edge
        val rightResult = OverlayDragMath.computeOffsets(
            alignStart = false,
            startParamsX = 48,
            startParamsY = 15,
            deltaX = -90,
            deltaY = 15,
            baseInsetPx = 48,
            density = 3f
        )
        assertEquals(OverlayDragMath.DragOffsetResult(30, 10), rightResult)

        // Extreme drags clamp within [0..160] dp horizontal and [0..72] dp vertical
        val clamped = OverlayDragMath.computeOffsets(
            alignStart = true,
            startParamsX = 48,
            startParamsY = 0,
            deltaX = 2_000,
            deltaY = 1_000,
            baseInsetPx = 48,
            density = 3f
        )
        assertEquals(OverlayDragMath.DragOffsetResult(160, 72), clamped)

        val minClamped = OverlayDragMath.computeOffsets(
            alignStart = true,
            startParamsX = 48,
            startParamsY = 10,
            deltaX = -200,
            deltaY = -200,
            baseInsetPx = 48,
            density = 3f
        )
        assertEquals(OverlayDragMath.DragOffsetResult(0, 0), minClamped)
    }

    @Test
    fun visibilityPolicyHidesOnlyWhenLandscapeSettingAndOrientationMatch() {
        assertTrue(OverlayVisibilityPolicy.shouldHideForEnvironment(hideInLandscape = true, isLandscape = true))
        assertFalse(OverlayVisibilityPolicy.shouldHideForEnvironment(hideInLandscape = true, isLandscape = false))
        assertFalse(OverlayVisibilityPolicy.shouldHideForEnvironment(hideInLandscape = false, isLandscape = true))
    }

    @Test
    fun overlayScalePolicyShrinksIconsForLargerSmallestWidthAndSmallerFontScale() {
        val baseline = OverlayScalePolicy.iconSizePx(
            baseDp = 16,
            density = 3.0f,
            fontScale = 1.0f,
            smallestScreenWidthDp = 360
        )
        assertEquals(48, baseline)

        // PLC110 case: sw=411dp, 420dpi (density=2.625), fontScale=0.9 -> shrinks noticeably
        val plc110 = OverlayScalePolicy.iconSizePx(
            baseDp = 16,
            density = 2.625f,
            fontScale = 0.9f,
            smallestScreenWidthDp = 411
        )
        assertEquals(34, plc110)

        // Larger developer smallestScreenWidthDp (e.g. 480dp, 360dpi=2.25) shrinks further
        val sw480 = OverlayScalePolicy.iconSizePx(
            baseDp = 16,
            density = 2.25f,
            fontScale = 1.0f,
            smallestScreenWidthDp = 480
        )
        assertEquals(32, sw480)

        // Extreme clamping bounds [0.82, 1.12]
        assertEquals(
            39,
            OverlayScalePolicy.iconSizePx(
                baseDp = 16,
                density = 3.0f,
                fontScale = 0.5f,
                smallestScreenWidthDp = 900
            )
        )
        assertEquals(
            54,
            OverlayScalePolicy.iconSizePx(
                baseDp = 16,
                density = 3.0f,
                fontScale = 1.5f,
                smallestScreenWidthDp = 320
            )
        )
    }
}
