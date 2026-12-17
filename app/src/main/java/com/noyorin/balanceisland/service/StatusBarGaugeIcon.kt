package com.noyorin.balanceisland.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.core.graphics.withRotation
import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.SnapshotDetail
import kotlin.math.roundToInt

/** Monochrome status-bar gauge specification derived from active balance or plan snapshots. */
sealed interface StatusBarGaugeSpec {
    data class DualArc(val topPercent: Int, val bottomPercent: Int) : StatusBarGaugeSpec
    data class SingleRing(val percent: Int) : StatusBarGaugeSpec
    data object Neutral : StatusBarGaugeSpec
}

internal object StatusBarGaugePolicy {
    fun resolve(
        visibleSnapshots: List<BalanceSnapshot>,
        settingsProvider: (String) -> AccountBalanceSettings? = { null }
    ): StatusBarGaugeSpec {
        if (visibleSnapshots.isEmpty()) return StatusBarGaugeSpec.Neutral
        val selected = visibleSnapshots.firstOrNull { unwrapPlanQuota(it.detail) != null }
            ?: visibleSnapshots.first()
        return resolveSnapshot(selected, settingsProvider)
    }

    fun resolveSnapshot(
        snapshot: BalanceSnapshot,
        settingsProvider: (String) -> AccountBalanceSettings? = { null }
    ): StatusBarGaugeSpec {
        unwrapPlanQuota(snapshot.detail)?.let { plan ->
            val primary = plan.primary
            val secondary = plan.secondary
            return when {
                primary != null && secondary != null -> StatusBarGaugeSpec.DualArc(
                    topPercent = primary.remainingPercent.coerceIn(0, 100),
                    bottomPercent = secondary.remainingPercent.coerceIn(0, 100)
                )
                primary != null -> StatusBarGaugeSpec.SingleRing(primary.remainingPercent.coerceIn(0, 100))
                secondary != null -> StatusBarGaugeSpec.SingleRing(secondary.remainingPercent.coerceIn(0, 100))
                else -> StatusBarGaugeSpec.Neutral
            }
        }

        return when (val detail = unwrapDetail(snapshot.detail)) {
            is SnapshotDetail.Budget -> {
                if (detail.limit <= 0.0) {
                    StatusBarGaugeSpec.Neutral
                } else {
                    val remaining = snapshot.balanceAmount ?: (detail.limit - detail.spent).coerceAtLeast(0.0)
                    val pct = ((remaining / detail.limit) * 100.0).roundToInt().coerceIn(0, 100)
                    StatusBarGaugeSpec.SingleRing(pct)
                }
            }
            is SnapshotDetail.Balance -> resolveBalanceRing(snapshot, settingsProvider)
            else -> StatusBarGaugeSpec.Neutral
        }
    }

    private fun resolveBalanceRing(
        snapshot: BalanceSnapshot,
        settingsProvider: (String) -> AccountBalanceSettings?
    ): StatusBarGaugeSpec {
        val balance = snapshot.balanceAmount?.takeIf(Double::isFinite)
            ?: return StatusBarGaugeSpec.Neutral
        val denominator = snapshot.balancePeakAmount?.takeIf { it.isFinite() && it > 0.0 }
            ?: settingsProvider(snapshot.credentialId)?.warningLine
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.times(2.0)
            ?: return StatusBarGaugeSpec.Neutral
        val pct = ((balance / denominator) * 100.0).roundToInt().coerceIn(0, 100)
        return StatusBarGaugeSpec.SingleRing(pct)
    }

    private tailrec fun unwrapDetail(detail: SnapshotDetail): SnapshotDetail = when (detail) {
        is SnapshotDetail.RateLimited -> {
            val previous = detail.previousDetail ?: return detail
            unwrapDetail(previous)
        }
        is SnapshotDetail.ManualOverride -> unwrapDetail(detail.baseDetail)
        else -> detail
    }

    private fun unwrapPlanQuota(detail: SnapshotDetail): SnapshotDetail.PlanQuota? =
        unwrapDetail(detail) as? SnapshotDetail.PlanQuota
}

/**
 * Floating-overlay view that renders an OpenAI-style circular dual-arc / ring quota gauge
 * directly inside the WindowManager overlay row with zero per-frame allocations.
 */
internal class OverlayGaugeIconView(context: Context) : View(context) {
    private val arcRect = RectF()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = withAlphaFraction(Color.WHITE, TRACK_ALPHA_FRACTION)
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val neutralTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = withAlphaFraction(Color.WHITE, NEUTRAL_TRACK_ALPHA_FRACTION)
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = withAlphaFraction(Color.WHITE, CENTER_ALPHA_FRACTION)
    }
    private val haloStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val haloFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var spec: StatusBarGaugeSpec = StatusBarGaugeSpec.Neutral
    private var activeColorArgb: Int = Color.WHITE
    private var outlineColorArgb: Int? = null
    private var outlineRadiusPx: Float = 0f

    fun update(
        spec: StatusBarGaugeSpec,
        activeColorArgb: Int,
        outlineColorArgb: Int?,
        outlineRadiusPx: Float
    ) {
        val normalizedRadius = if (outlineColorArgb != null && outlineRadiusPx > 0f) {
            outlineRadiusPx
        } else {
            0f
        }
        val normalizedOutline = if (normalizedRadius > 0f) outlineColorArgb else null
        if (
            this.spec == spec &&
            this.activeColorArgb == activeColorArgb &&
            this.outlineColorArgb == normalizedOutline &&
            this.outlineRadiusPx == normalizedRadius
        ) {
            return
        }

        this.spec = spec
        this.activeColorArgb = activeColorArgb
        this.outlineColorArgb = normalizedOutline
        this.outlineRadiusPx = normalizedRadius

        activePaint.color = activeColorArgb
        trackPaint.color = withAlphaFraction(activeColorArgb, TRACK_ALPHA_FRACTION)
        neutralTrackPaint.color = withAlphaFraction(activeColorArgb, NEUTRAL_TRACK_ALPHA_FRACTION)
        centerPaint.color = withAlphaFraction(activeColorArgb, CENTER_ALPHA_FRACTION)
        if (normalizedOutline != null) {
            val haloColor = withAlphaFraction(normalizedOutline, HALO_ALPHA_FRACTION)
            haloStrokePaint.color = haloColor
            haloFillPaint.color = haloColor
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return

        val offsetX = (width - size) / 2f
        val offsetY = (height - size) / 2f
        val centerX = offsetX + size / 2f
        val centerY = offsetY + size / 2f

        val strokeWidth = size * STROKE_WIDTH_RATIO
        val inset = size * INSET_RATIO
        arcRect.set(offsetX + inset, offsetY + inset, offsetX + size - inset, offsetY + size - inset)

        trackPaint.strokeWidth = strokeWidth
        activePaint.strokeWidth = strokeWidth
        neutralTrackPaint.strokeWidth = strokeWidth

        val maxHalo = (inset - strokeWidth / 2f).coerceAtLeast(0f)
        val halo = if (outlineColorArgb != null && outlineRadiusPx > 0f) {
            outlineRadiusPx.coerceAtMost(maxHalo)
        } else {
            0f
        }

        val halfDiamond = size * DIAMOND_HALF_RATIO
        val diamondCorner = size * DIAMOND_CORNER_RATIO

        if (halo > 0f) {
            haloStrokePaint.strokeWidth = strokeWidth + halo * 2f
            val haloHalf = halfDiamond + halo
            val haloCorner = diamondCorner + halo * 0.4f
            canvas.withRotation(DIAMOND_ROTATION_DEG, centerX, centerY) {
                drawRoundRect(
                    centerX - haloHalf,
                    centerY - haloHalf,
                    centerX + haloHalf,
                    centerY + haloHalf,
                    haloCorner,
                    haloCorner,
                    haloFillPaint
                )
            }
            when (spec) {
                is StatusBarGaugeSpec.DualArc,
                StatusBarGaugeSpec.Neutral -> {
                    canvas.drawArc(arcRect, TOP_ARC_START_DEG, TOP_ARC_SWEEP_DEG, false, haloStrokePaint)
                    canvas.drawArc(arcRect, BOTTOM_ARC_START_DEG, BOTTOM_ARC_SWEEP_DEG, false, haloStrokePaint)
                }
                is StatusBarGaugeSpec.SingleRing -> {
                    canvas.drawArc(arcRect, SINGLE_RING_START_DEG, SINGLE_RING_SWEEP_DEG, false, haloStrokePaint)
                }
            }
        }

        canvas.withRotation(DIAMOND_ROTATION_DEG, centerX, centerY) {
            drawRoundRect(
                centerX - halfDiamond,
                centerY - halfDiamond,
                centerX + halfDiamond,
                centerY + halfDiamond,
                diamondCorner,
                diamondCorner,
                centerPaint
            )
        }

        when (val current = spec) {
            is StatusBarGaugeSpec.DualArc -> {
                val topFrac = current.topPercent.coerceIn(0, 100) / 100f
                val bottomFrac = current.bottomPercent.coerceIn(0, 100) / 100f
                canvas.drawArc(arcRect, TOP_ARC_START_DEG, TOP_ARC_SWEEP_DEG, false, trackPaint)
                if (topFrac > 0f) {
                    canvas.drawArc(
                        arcRect,
                        TOP_ARC_START_DEG,
                        TOP_ARC_SWEEP_DEG * topFrac,
                        false,
                        activePaint
                    )
                }
                canvas.drawArc(arcRect, BOTTOM_ARC_START_DEG, BOTTOM_ARC_SWEEP_DEG, false, trackPaint)
                if (bottomFrac > 0f) {
                    canvas.drawArc(
                        arcRect,
                        BOTTOM_ARC_START_DEG,
                        BOTTOM_ARC_SWEEP_DEG * bottomFrac,
                        false,
                        activePaint
                    )
                }
            }

            is StatusBarGaugeSpec.SingleRing -> {
                val frac = current.percent.coerceIn(0, 100) / 100f
                canvas.drawArc(arcRect, SINGLE_RING_START_DEG, SINGLE_RING_SWEEP_DEG, false, trackPaint)
                if (frac > 0f) {
                    canvas.drawArc(
                        arcRect,
                        SINGLE_RING_START_DEG,
                        SINGLE_RING_SWEEP_DEG * frac,
                        false,
                        activePaint
                    )
                }
            }

            StatusBarGaugeSpec.Neutral -> {
                canvas.drawArc(arcRect, TOP_ARC_START_DEG, TOP_ARC_SWEEP_DEG, false, neutralTrackPaint)
                canvas.drawArc(arcRect, BOTTOM_ARC_START_DEG, BOTTOM_ARC_SWEEP_DEG, false, neutralTrackPaint)
            }
        }
    }

    private fun withAlphaFraction(argb: Int, fraction: Float): Int = Color.argb(
        (Color.alpha(argb) * fraction).roundToInt().coerceIn(0, 255),
        Color.red(argb),
        Color.green(argb),
        Color.blue(argb)
    )

    companion object {
        private const val STROKE_WIDTH_RATIO = 0.12f
        private const val INSET_RATIO = 0.11f
        private const val DIAMOND_HALF_RATIO = 0.145f
        private const val DIAMOND_CORNER_RATIO = 0.065f
        private const val DIAMOND_ROTATION_DEG = 45f
        private const val TOP_ARC_START_DEG = -140f
        private const val TOP_ARC_SWEEP_DEG = 100f
        private const val BOTTOM_ARC_START_DEG = 180f
        private const val BOTTOM_ARC_SWEEP_DEG = -180f
        private const val SINGLE_RING_START_DEG = -90f
        private const val SINGLE_RING_SWEEP_DEG = 360f
        private const val TRACK_ALPHA_FRACTION = 0.35f
        private const val NEUTRAL_TRACK_ALPHA_FRACTION = 0.72f
        private const val CENTER_ALPHA_FRACTION = 0.46f
        private const val HALO_ALPHA_FRACTION = 0.45f
    }
}
