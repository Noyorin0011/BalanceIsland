package com.noyorin.balanceisland.service

import com.noyorin.balanceisland.display.ScreenOffRefreshMode
import kotlin.math.roundToInt

/** Refresh throttling policy across interactive/screen-off and Wi-Fi-only preferences. */
internal object RefreshPowerPolicy {
    const val SCREEN_OFF_REDUCED_MIN_MINUTES = 30

    fun effectiveLoopDelayMinutes(
        baseMinutes: Int,
        screenInteractive: Boolean,
        screenOffMode: ScreenOffRefreshMode
    ): Int? {
        val safeBase = baseMinutes.coerceIn(1, 1_440)
        if (screenInteractive || screenOffMode == ScreenOffRefreshMode.NORMAL) {
            return safeBase
        }
        return when (screenOffMode) {
            ScreenOffRefreshMode.NORMAL -> safeBase
            ScreenOffRefreshMode.REDUCED_30M -> maxOf(safeBase, SCREEN_OFF_REDUCED_MIN_MINUTES)
            ScreenOffRefreshMode.PAUSE -> null
        }
    }

    fun shouldRunAutoRefresh(
        force: Boolean,
        screenInteractive: Boolean,
        screenOffMode: ScreenOffRefreshMode,
        wifiOnly: Boolean,
        isUnmeteredOrWifi: Boolean
    ): Boolean {
        if (force) return true
        if (!screenInteractive && screenOffMode == ScreenOffRefreshMode.PAUSE) return false
        if (wifiOnly && !isUnmeteredOrWifi) return false
        return true
    }
}

/** Converts overlay drag deltas into persisted margin-offset dp coordinates. */
internal object OverlayDragMath {
    data class DragOffsetResult(
        val horizontalOffsetDp: Int,
        val verticalOffsetDp: Int
    )

    fun computeOffsets(
        alignStart: Boolean,
        startParamsX: Int,
        startParamsY: Int,
        deltaX: Int,
        deltaY: Int,
        baseInsetPx: Int,
        density: Float
    ): DragOffsetResult {
        val safeDensity = density.takeIf { it > 0f } ?: 1f
        val nextParamsX = if (alignStart) startParamsX + deltaX else startParamsX - deltaX
        val nextParamsY = startParamsY + deltaY
        val horizontalOffsetDp = ((nextParamsX - baseInsetPx) / safeDensity)
            .roundToInt()
            .coerceIn(0, 160)
        val verticalOffsetDp = (nextParamsY / safeDensity)
            .roundToInt()
            .coerceIn(0, 72)
        return DragOffsetResult(
            horizontalOffsetDp = horizontalOffsetDp,
            verticalOffsetDp = verticalOffsetDp
        )
    }
}

internal object OverlayVisibilityPolicy {
    fun shouldHideForEnvironment(hideInLandscape: Boolean, isLandscape: Boolean): Boolean =
        hideInLandscape && isLandscape
}

internal object OverlayScalePolicy {
    private const val REFERENCE_SMALLEST_WIDTH_DP = 360f
    private const val MIN_SW_SCALE = 0.88f
    private const val MIN_COMBINED_SCALE = 0.82f
    private const val MAX_COMBINED_SCALE = 1.12f

    fun iconSizePx(
        baseDp: Int,
        density: Float,
        fontScale: Float,
        smallestScreenWidthDp: Int
    ): Int {
        val safeDensity = density.takeIf { it > 0f } ?: 1f
        val safeFontScale = fontScale.takeIf { it > 0f }?.coerceIn(0.85f, 1.15f) ?: 1f
        val swScale = if (smallestScreenWidthDp > REFERENCE_SMALLEST_WIDTH_DP.toInt()) {
            (REFERENCE_SMALLEST_WIDTH_DP / smallestScreenWidthDp.toFloat()).coerceAtLeast(MIN_SW_SCALE)
        } else {
            1f
        }
        val combined = (safeFontScale * swScale).coerceIn(MIN_COMBINED_SCALE, MAX_COMBINED_SCALE)
        return (baseDp * safeDensity * combined).roundToInt().coerceAtLeast(1)
    }
}
