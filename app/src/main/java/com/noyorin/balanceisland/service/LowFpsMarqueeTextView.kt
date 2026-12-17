package com.noyorin.balanceisland.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import kotlin.math.ceil

/**
 * Pure frame-paced marquee state machine running at [FRAME_INTERVAL_MS] (20 fps).
 *
 * Designed separately from [View] so timing, step clamping, and lap-stop rules are
 * deterministic and unit-testable on the JVM.
 */
internal class LowFpsMarqueeState {

    enum class Phase {
        IDLE,
        INITIAL_DELAY,
        SCROLLING,
        LAP_PAUSE
    }

    data class StepResult(
        val needsInvalidate: Boolean,
        val nextDelayMs: Long?
    )

    private data class ActiveConfig(
        val textWidthPx: Float,
        val viewportWidthPx: Float,
        val speedPxPerSecond: Float,
        val gapPx: Float,
        val repeatLimit: Int
    )

    var phase: Phase = Phase.IDLE
        private set

    var offsetPx: Float = 0f
        private set

    var completedLaps: Int = 0
        private set

    var lapDistancePx: Float = 0f
        private set

    val isAnimating: Boolean
        get() = phase != Phase.IDLE

    private var activeConfig: ActiveConfig? = null
    private var phaseStartedAtMs: Long = 0L
    private var lastTickMs: Long = 0L

    fun configure(
        nowMs: Long,
        allowed: Boolean,
        textWidthPx: Float,
        viewportWidthPx: Float,
        speedPxPerSecond: Float,
        gapPx: Float = viewportWidthPx / 3f,
        repeatLimit: Int = DEFAULT_REPEAT_LIMIT,
        restart: Boolean = false
    ): StepResult {
        val canScroll = allowed &&
            viewportWidthPx > 0f &&
            textWidthPx > viewportWidthPx &&
            speedPxPerSecond > 0f &&
            gapPx >= 0f &&
            repeatLimit != 0
        if (!canScroll) {
            val neededDraw = stop()
            return StepResult(needsInvalidate = neededDraw, nextDelayMs = null)
        }

        val nextConfig = ActiveConfig(
            textWidthPx = textWidthPx,
            viewportWidthPx = viewportWidthPx,
            speedPxPerSecond = speedPxPerSecond,
            gapPx = gapPx,
            repeatLimit = repeatLimit
        )
        if (activeConfig == nextConfig && !restart) {
            return StepResult(
                needsInvalidate = false,
                nextDelayMs = currentScheduleDelayMs(nowMs)
            )
        }

        val neededDraw = offsetPx != 0f
        activeConfig = nextConfig
        lapDistancePx = textWidthPx + gapPx
        offsetPx = 0f
        completedLaps = 0
        phase = Phase.INITIAL_DELAY
        phaseStartedAtMs = nowMs
        lastTickMs = nowMs
        return StepResult(needsInvalidate = neededDraw, nextDelayMs = INITIAL_DELAY_MS)
    }

    fun onTick(nowMs: Long): StepResult {
        return when (phase) {
            Phase.IDLE -> StepResult(needsInvalidate = false, nextDelayMs = null)

            Phase.INITIAL_DELAY -> {
                val elapsed = (nowMs - phaseStartedAtMs).coerceAtLeast(0L)
                if (elapsed < INITIAL_DELAY_MS) {
                    StepResult(
                        needsInvalidate = false,
                        nextDelayMs = INITIAL_DELAY_MS - elapsed
                    )
                } else {
                    phase = Phase.SCROLLING
                    lastTickMs = nowMs
                    StepResult(needsInvalidate = false, nextDelayMs = FRAME_INTERVAL_MS)
                }
            }

            Phase.LAP_PAUSE -> {
                val elapsed = (nowMs - phaseStartedAtMs).coerceAtLeast(0L)
                if (elapsed < LAP_PAUSE_MS) {
                    StepResult(
                        needsInvalidate = false,
                        nextDelayMs = LAP_PAUSE_MS - elapsed
                    )
                } else {
                    phase = Phase.SCROLLING
                    lastTickMs = nowMs
                    StepResult(needsInvalidate = false, nextDelayMs = FRAME_INTERVAL_MS)
                }
            }

            Phase.SCROLLING -> advanceScroll(nowMs)
        }
    }

    fun stop(): Boolean {
        val neededDraw = offsetPx != 0f
        phase = Phase.IDLE
        offsetPx = 0f
        completedLaps = 0
        lapDistancePx = 0f
        activeConfig = null
        phaseStartedAtMs = 0L
        lastTickMs = 0L
        return neededDraw
    }

    private fun advanceScroll(nowMs: Long): StepResult {
        val config = activeConfig ?: return StepResult(needsInvalidate = false, nextDelayMs = null)
        val rawDeltaMs = (nowMs - lastTickMs).coerceAtLeast(0L)
        lastTickMs = nowMs
        if (rawDeltaMs == 0L) {
            return StepResult(needsInvalidate = false, nextDelayMs = FRAME_INTERVAL_MS)
        }

        val clampedDeltaMs = rawDeltaMs.coerceAtMost(MAX_STEP_DELTA_MS)
        val nextOffset = offsetPx + config.speedPxPerSecond * (clampedDeltaMs / 1000f)
        if (nextOffset < lapDistancePx) {
            offsetPx = nextOffset
            return StepResult(needsInvalidate = true, nextDelayMs = FRAME_INTERVAL_MS)
        }

        completedLaps += 1
        offsetPx = 0f
        if (config.repeatLimit > 0 && completedLaps >= config.repeatLimit) {
            phase = Phase.IDLE
            return StepResult(needsInvalidate = true, nextDelayMs = null)
        }

        phase = Phase.LAP_PAUSE
        phaseStartedAtMs = nowMs
        return StepResult(needsInvalidate = true, nextDelayMs = LAP_PAUSE_MS)
    }

    private fun currentScheduleDelayMs(nowMs: Long): Long? {
        return when (phase) {
            Phase.IDLE -> null
            Phase.INITIAL_DELAY -> (INITIAL_DELAY_MS - (nowMs - phaseStartedAtMs)).coerceAtLeast(0L)
            Phase.LAP_PAUSE -> (LAP_PAUSE_MS - (nowMs - phaseStartedAtMs)).coerceAtLeast(0L)
            Phase.SCROLLING -> FRAME_INTERVAL_MS
        }
    }

    companion object {
        const val FRAME_INTERVAL_MS = 50L
        const val INITIAL_DELAY_MS = 1_200L
        const val LAP_PAUSE_MS = 1_200L
        const val MAX_STEP_DELTA_MS = 200L
        const val SPEED_DP_PER_SECOND = 28f
        const val DEFAULT_REPEAT_LIMIT = 1
        const val REPEAT_INFINITE = -1
    }
}

/**
 * Status-bar overlay text view that bakes text + optional outline shadow into a single
 * bitmap once per update and scrolls overflowing text at 20 fps instead of display VSYNC.
 */
internal class LowFpsMarqueeTextView(context: Context) : View(context) {

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val marqueeState = LowFpsMarqueeState()

    private var text: String = ""
    private var textColorArgb: Int = Color.WHITE
    private var textSizeSp: Float = 12f
    private var fixedWidthPx: Int? = null
    private var outlineColorArgb: Int? = null
    private var outlineRadiusPx: Float = 0f
    private var marqueeAllowed: Boolean = false
    private var repeatLimit: Int = LowFpsMarqueeState.DEFAULT_REPEAT_LIMIT

    private var measuredTextWidthPx: Float = 0f
    private var shadowPadPx: Int = 0
    private var textBitmap: Bitmap? = null
    private var bitmapDirty: Boolean = false

    private val tickRunnable = Runnable { handleTick() }

    fun updateContent(
        text: String,
        textColorArgb: Int,
        textSizeSp: Float,
        fixedWidthPx: Int?,
        outlineColorArgb: Int?,
        outlineRadiusPx: Float,
        horizontalPaddingPx: Int,
        restart: Boolean,
        repeatLimit: Int = LowFpsMarqueeState.DEFAULT_REPEAT_LIMIT
    ) {
        val sanitizedRadius = outlineRadiusPx.coerceAtLeast(0f)
        val normalizedOutlineColor = if (sanitizedRadius > 0f) outlineColorArgb else null
        val normalizedOutlineRadius = if (normalizedOutlineColor != null) sanitizedRadius else 0f

        val textChanged = this.text != text
        val repeatLimitChanged = this.repeatLimit != repeatLimit
        val visualChanged = textChanged ||
            this.textColorArgb != textColorArgb ||
            this.textSizeSp != textSizeSp ||
            this.outlineColorArgb != normalizedOutlineColor ||
            this.outlineRadiusPx != normalizedOutlineRadius
        val paddingChanged = paddingLeft != horizontalPaddingPx || paddingRight != horizontalPaddingPx
        val widthSpecChanged = this.fixedWidthPx != fixedWidthPx
        val layoutChanged = widthSpecChanged ||
            paddingChanged ||
            (fixedWidthPx == null && (textChanged || this.textSizeSp != textSizeSp))

        this.text = text
        this.textColorArgb = textColorArgb
        this.textSizeSp = textSizeSp
        this.fixedWidthPx = fixedWidthPx
        this.outlineColorArgb = normalizedOutlineColor
        this.outlineRadiusPx = normalizedOutlineRadius
        this.repeatLimit = repeatLimit

        if (paddingChanged) {
            setPadding(horizontalPaddingPx, 0, horizontalPaddingPx, 0)
        }

        if (visualChanged) {
            textPaint.color = textColorArgb
            textPaint.textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                textSizeSp,
                resources.displayMetrics
            )
            if (normalizedOutlineColor != null && normalizedOutlineRadius > 0f) {
                textPaint.setShadowLayer(normalizedOutlineRadius, 0f, 0f, normalizedOutlineColor)
                shadowPadPx = ceil(normalizedOutlineRadius).toInt().coerceAtLeast(1)
            } else {
                textPaint.clearShadowLayer()
                shadowPadPx = 0
            }
            measuredTextWidthPx = if (text.isEmpty()) 0f else textPaint.measureText(text)
            bitmapDirty = true
            rebuildBitmap()
            invalidate()
        }

        if (layoutChanged) {
            requestLayout()
        }

        syncMarquee(restart = restart || textChanged || repeatLimitChanged)
    }

    fun setMarqueeAllowed(allowed: Boolean, restart: Boolean = allowed) {
        if (marqueeAllowed == allowed && !restart) {
            return
        }
        marqueeAllowed = allowed
        syncMarquee(restart = restart)
    }

    fun restartMarquee() {
        if (!marqueeAllowed) return
        syncMarquee(restart = true)
    }

    fun invalidateDisplayMetrics() {
        textPaint.textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            textSizeSp,
            resources.displayMetrics
        )
        measuredTextWidthPx = if (text.isEmpty()) 0f else textPaint.measureText(text)
        bitmapDirty = true
        rebuildBitmap()
        requestLayout()
        invalidate()
        syncMarquee(restart = false)
    }

    fun release() {
        cancelScheduledTick()
        marqueeAllowed = false
        marqueeState.stop()
        textBitmap = null
        bitmapDirty = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = fixedWidthPx ?: (ceil(measuredTextWidthPx).toInt() + paddingLeft + paddingRight)
        val resolvedWidth = resolveSize(desiredWidth.coerceAtLeast(0), widthMeasureSpec)

        val fm = textPaint.fontMetricsInt
        val fontHeight = (fm.descent - fm.ascent).coerceAtLeast(1)
        val desiredHeight = fontHeight + shadowPadPx * 2 + paddingTop + paddingBottom
        val resolvedHeight = resolveSize(desiredHeight, heightMeasureSpec)

        setMeasuredDimension(resolvedWidth, resolvedHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) {
            syncMarquee(restart = marqueeAllowed)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (bitmapDirty && text.isNotEmpty()) {
            rebuildBitmap()
        }
        syncMarquee(restart = marqueeAllowed)
    }

    override fun onDetachedFromWindow() {
        cancelScheduledTick()
        if (marqueeState.stop()) {
            invalidate()
        }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = textBitmap ?: return
        val contentLeft = paddingLeft
        val contentRight = (width - paddingRight).coerceAtLeast(contentLeft)
        val contentWidth = contentRight - contentLeft
        if (contentWidth <= 0 || height <= 0) return

        val bitmapTop = (height - bitmap.height) / 2f
        val overflows = measuredTextWidthPx > contentWidth
        if (!overflows) {
            canvas.drawBitmap(bitmap, contentLeft - shadowPadPx.toFloat(), bitmapTop, bitmapPaint)
            return
        }

        canvas.withClip(contentLeft, 0, contentRight, height) {
            val offsetPx = marqueeState.offsetPx
            val drawX = contentLeft - shadowPadPx.toFloat() - offsetPx
            drawBitmap(bitmap, drawX, bitmapTop, bitmapPaint)

            val lapDistancePx = marqueeState.lapDistancePx
            if (offsetPx > 0f && lapDistancePx > 0f) {
                val wrapX = drawX + lapDistancePx
                if (wrapX < contentRight) {
                    drawBitmap(bitmap, wrapX, bitmapTop, bitmapPaint)
                }
            }
        }
    }

    private fun rebuildBitmap() {
        bitmapDirty = false
        if (text.isEmpty() || measuredTextWidthPx <= 0f) {
            textBitmap = null
            return
        }
        val textWidthPx = ceil(measuredTextWidthPx).toInt()
            .coerceAtLeast(1)
            .coerceAtMost(MAX_BITMAP_WIDTH_PX)
        val fm = textPaint.fontMetricsInt
        val textHeightPx = (fm.descent - fm.ascent).coerceAtLeast(1)
        val pad = shadowPadPx
        val bmpWidth = (textWidthPx + pad * 2).coerceAtLeast(1)
        val bmpHeight = (textHeightPx + pad * 2).coerceAtLeast(1)

        val bitmap = createBitmap(bmpWidth, bmpHeight)
        val canvas = Canvas(bitmap)
        canvas.drawText(text, pad.toFloat(), (pad - fm.ascent).toFloat(), textPaint)
        textBitmap = bitmap
    }

    private fun syncMarquee(restart: Boolean) {
        cancelScheduledTick()
        if (!isAttachedToWindow) {
            if (marqueeState.stop()) {
                invalidate()
            }
            return
        }

        val viewportWidthPx = (width - paddingLeft - paddingRight).coerceAtLeast(0).toFloat()
        val density = resources.displayMetrics.density
        val result = marqueeState.configure(
            nowMs = SystemClock.uptimeMillis(),
            allowed = marqueeAllowed,
            textWidthPx = measuredTextWidthPx,
            viewportWidthPx = viewportWidthPx,
            speedPxPerSecond = LowFpsMarqueeState.SPEED_DP_PER_SECOND * density,
            gapPx = maxOf(viewportWidthPx / 3f, MIN_GAP_DP * density),
            repeatLimit = this.repeatLimit,
            restart = restart
        )
        if (result.needsInvalidate) {
            invalidate()
        }
        scheduleNextTick(result.nextDelayMs)
    }

    private fun handleTick() {
        if (!isAttachedToWindow || !marqueeAllowed) {
            if (marqueeState.stop()) {
                invalidate()
            }
            return
        }
        val result = marqueeState.onTick(SystemClock.uptimeMillis())
        if (result.needsInvalidate) {
            invalidate()
        }
        scheduleNextTick(result.nextDelayMs)
    }

    private fun scheduleNextTick(delayMs: Long?) {
        if (delayMs == null || !isAttachedToWindow || !marqueeAllowed) return
        postDelayed(tickRunnable, delayMs)
    }

    private fun cancelScheduledTick() {
        removeCallbacks(tickRunnable)
    }

    private companion object {
        private const val MIN_GAP_DP = 24f
        private const val MAX_BITMAP_WIDTH_PX = 4096
    }
}
