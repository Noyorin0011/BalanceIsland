package com.noyorin.balanceisland.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.RoundedCorner
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import kotlin.math.abs
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.display.StatusBarPositionPreset
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine
import com.noyorin.balanceisland.domain.overlay.OverlayRenderModel
import com.noyorin.balanceisland.localization.AppLanguage
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.providers.ProviderRegistry

/**
 * Owns the single-line WindowManager overlay view tree and applies diffed updates
 * so marquee text scrolling is not disrupted when state refreshes.
 */
class OverlayWindowController(
    private val context: Context,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onDragOffsetsCommitted: (Int, Int) -> Unit = { _, _ -> }
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var windowOwnsView = false
    private var idleHidden = false
    private var environmentHidden = false
    private var dragEnabled = false
    private var isActivelyDragging = false

    private val root: OverlayContainerView
    private val row: LinearLayout
    private val iconView: ImageView
    private val gaugeIconView: OverlayGaugeIconView
    private val emptyBadge: TextView
    private val statusTextView: LowFpsMarqueeTextView
    private val params: WindowManager.LayoutParams

    private var latestConfig: OverlayDisplayConfig? = null
    private var lastRenderModel: OverlayRenderModel? = null
    private var lastLayoutKey: LayoutKey? = null
    private var lastRowStyleKey: RowStyleKey? = null
    private var lastIconKey: IconKey? = null
    private var lastTextKey: TextStyleKey? = null

    private var screenInteractive = true
    private var hasActiveSnapshot = false
    private var cachedLanguage: AppLanguage? = null
    private var cachedLocalizedContext: Context? = null

    init {
        emptyBadge = TextView(context).apply {
            text = "+"
            setTextColor(Color.BLACK)
            textSize = 10f
            gravity = Gravity.CENTER
            background = roundedBackground(Color.rgb(255, 190, 70), 9f)
        }
        iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        gaugeIconView = OverlayGaugeIconView(context)
        statusTextView = LowFpsMarqueeTextView(context)
        row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(emptyBadge)
            addView(iconView)
            addView(gaugeIconView)
            addView(statusTextView)
        }
        root = OverlayContainerView(context).apply {
            setOnClickListener { onTap() }
            setOnLongClickListener {
                onLongPress()
                true
            }
            addView(
                row,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL
                )
            )
        }
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            dp(STATUS_BAR_TEXT_HEIGHT_DP),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    fun ensureAttached(reveal: Boolean, config: OverlayDisplayConfig) {
        updateLayoutParams(config)
        OverlayWindowRegistration.ensureAttached(windowOwnsView) {
            windowManager.addView(root, params)
            windowOwnsView = true
        }
        if (reveal) {
            setVisible(true)
        }
    }

    fun setVisible(visible: Boolean) {
        val nextIdleHidden = !visible
        if (idleHidden == nextIdleHidden && !effectiveHidden() == root.isVisible) {
            return
        }
        idleHidden = nextIdleHidden
        applyEffectiveVisibility(restartMarquee = visible)
    }

    fun setEnvironmentHidden(hidden: Boolean) {
        if (environmentHidden == hidden) return
        environmentHidden = hidden
        applyEffectiveVisibility(restartMarquee = !hidden)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun setDragRepositionEnabled(enabled: Boolean) {
        if (dragEnabled == enabled) return
        dragEnabled = enabled
        if (!enabled) {
            isActivelyDragging = false
        }
        root.setOnTouchListener(if (enabled) createDragTouchListener() else null)
        lastRowStyleKey = null
        lastRenderModel?.let(::applyRowStyle)
        applyEffectiveVisibility(restartMarquee = !enabled)
    }

    fun setScreenInteractive(interactive: Boolean) {
        if (screenInteractive == interactive) return
        screenInteractive = interactive
        statusTextView.setMarqueeAllowed(canAnimateMarquee(), restart = interactive)
    }

    fun restartMarquee() = statusTextView.restartMarquee()

    fun onDisplayMetricsChanged() {
        lastLayoutKey = null
        lastRowStyleKey = null
        lastIconKey = null
        lastTextKey = null
        cachedLanguage = null
        cachedLocalizedContext = null
        statusTextView.invalidateDisplayMetrics()
    }

    fun isHidden(): Boolean = effectiveHidden()

    fun isIdleHidden(): Boolean = idleHidden

    fun render(
        model: OverlayRenderModel,
        config: OverlayDisplayConfig,
        language: AppLanguage,
        nowMillis: Long
    ) {
        lastRenderModel = model
        updateLayoutParams(config)
        applyRowStyle(model)

        val snapshot = model.selectedSnapshot
        val showGaugeIcon = model.codexOverlayStyle == CodexOverlayStyle.GAUGE_ICON &&
            OverlayDisplayEngine.isPlanQuotaSnapshot(snapshot)
        val res = displayResources()
        val resConfig = res.configuration
        val metrics = res.displayMetrics
        val outlineColor = model.outlineColorArgb
        val hasOutline = outlineColor != null && model.outlineRadiusDp > 0f
        val outlineRadiusPx = if (hasOutline) {
            model.outlineRadiusDp * metrics.density
        } else {
            0f
        }
        val gaugeSpec = if (showGaugeIcon && snapshot != null) {
            StatusBarGaugePolicy.resolveSnapshot(snapshot)
        } else {
            null
        }

        val iconKey = IconKey(
            provider = snapshot?.provider,
            iconSizeDp = model.iconSizeDp,
            showGaugeIcon = showGaugeIcon,
            hasBackgroundPill = model.hasBackgroundPill,
            densityDpi = resConfig.densityDpi,
            fontScale = resConfig.fontScale,
            smallestWidthDp = resConfig.smallestScreenWidthDp
        )
        if (iconKey != lastIconKey) {
            lastIconKey = iconKey
            val sizePx = scaledIconPx(model.iconSizeDp)
            when {
                snapshot == null -> {
                    emptyBadge.isVisible = true
                    iconView.isVisible = false
                    gaugeIconView.isVisible = false
                    emptyBadge.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                }
                showGaugeIcon -> {
                    emptyBadge.isVisible = false
                    iconView.isVisible = false
                    gaugeIconView.isVisible = true
                    val gaugeSizePx = scaledIconPx(
                        if (model.hasBackgroundPill) GAUGE_PILL_SIZE_DP else GAUGE_PLAIN_SIZE_DP
                    )
                    gaugeIconView.layoutParams = LinearLayout.LayoutParams(gaugeSizePx, gaugeSizePx)
                }
                else -> {
                    emptyBadge.isVisible = false
                    iconView.isVisible = true
                    gaugeIconView.isVisible = false
                    iconView.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                    val spec = ProviderRegistry.iconSpec(snapshot.provider)
                    iconView.setImageResource(spec.drawableRes)
                    val badgeBg = spec.badgeBackgroundArgb
                    if (badgeBg != null) {
                        val pad = dp(2)
                        iconView.setPadding(pad, pad, pad, pad)
                        iconView.background = roundedBackground(badgeBg, 9f)
                    } else {
                        iconView.setPadding(0, 0, 0, 0)
                        iconView.background = null
                    }
                    iconView.contentDescription = snapshot.provider.displayName
                }
            }
        }
        if (showGaugeIcon && gaugeSpec != null) {
            gaugeIconView.update(
                spec = gaugeSpec,
                activeColorArgb = model.displayTextColorArgb,
                outlineColorArgb = if (hasOutline) outlineColor else null,
                outlineRadiusPx = outlineRadiusPx
            )
            gaugeIconView.contentDescription = snapshot?.provider?.displayName
        }

        if (showGaugeIcon && model.accountQualifier.isEmpty()) {
            statusTextView.isVisible = false
            hasActiveSnapshot = false
            lastTextKey = null
            statusTextView.setMarqueeAllowed(allowed = false, restart = false)
            return
        }

        statusTextView.isVisible = true
        val localizedContext = localizedContextFor(language)
        val displayText = when {
            snapshot == null -> localizedContext.getString(R.string.configure_api)
            showGaugeIcon -> " ${model.accountQualifier}"
            else -> {
                val compactText = DisplayTextFormatter.compact(
                    context = localizedContext,
                    snapshot = snapshot,
                    showToday = model.showToday,
                    nowMillis = nowMillis,
                    contentWidthDp = model.contentWidthDp,
                    overflowMode = model.textOverflowMode,
                    hasAccountQualifier = model.accountQualifier.isNotEmpty()
                )
                " ${model.accountQualifier}$compactText"
            }
        }

        val textKey = TextStyleKey(
            text = displayText,
            language = language,
            colorArgb = model.displayTextColorArgb,
            outlineColorArgb = model.outlineColorArgb,
            outlineRadiusDp = model.outlineRadiusDp,
            isEmptyState = snapshot == null,
            contentWidthDp = model.contentWidthDp,
            overflowMode = model.textOverflowMode,
            showGaugeIcon = showGaugeIcon,
            densityDpi = resConfig.densityDpi,
            fontScale = resConfig.fontScale,
            smallestWidthDp = resConfig.smallestScreenWidthDp
        )
        if (textKey != lastTextKey) {
            lastTextKey = textKey
            val horizontalPad = if (hasOutline) dp(2) else 0
            val repeatLimit = if (model.textOverflowMode == OverlayTextOverflowMode.INFINITE_MARQUEE) {
                LowFpsMarqueeState.REPEAT_INFINITE
            } else {
                LowFpsMarqueeState.DEFAULT_REPEAT_LIMIT
            }

            hasActiveSnapshot = snapshot != null && !showGaugeIcon
            statusTextView.updateContent(
                text = displayText,
                textColorArgb = model.displayTextColorArgb,
                textSizeSp = if (snapshot == null) 12f else 11.5f,
                fixedWidthPx = if (snapshot == null || showGaugeIcon) null else dp(model.contentWidthDp),
                outlineColorArgb = if (hasOutline) outlineColor else null,
                outlineRadiusPx = outlineRadiusPx,
                horizontalPaddingPx = horizontalPad,
                restart = false,
                repeatLimit = repeatLimit
            )
            statusTextView.setMarqueeAllowed(
                allowed = canAnimateMarquee(),
                restart = false
            )
        }
    }

    fun updateLayoutParams(config: OverlayDisplayConfig) {
        latestConfig = config
        if (isActivelyDragging) return
        val preset = config.position
        val gravity = Gravity.TOP or if (preset.alignStart) Gravity.START else Gravity.END
        val baseInset = baseHorizontalInsetPx(preset)
        val nextX = baseInset + dp(config.horizontalOffsetDp)
        val nextY = dp(config.verticalOffsetDp)
        val nextHeight = dp(STATUS_BAR_TEXT_HEIGHT_DP)
        val nextLayoutKey = LayoutKey(
            preset = preset,
            x = nextX,
            y = nextY,
            height = nextHeight,
            densityDpi = displayResources().configuration.densityDpi
        )
        if (nextLayoutKey == lastLayoutKey) return
        lastLayoutKey = nextLayoutKey
        params.gravity = gravity
        params.x = nextX
        params.y = nextY
        params.width = WindowManager.LayoutParams.WRAP_CONTENT
        params.height = nextHeight
        if (windowOwnsView && root.isAttachedToWindow) {
            windowManager.updateViewLayout(root, params)
        }
    }

    fun destroy() {
        root.setOnTouchListener(null)
        isActivelyDragging = false
        statusTextView.release()
        if (windowOwnsView) {
            runCatching { windowManager.removeView(root) }
            windowOwnsView = false
        }
    }

    private fun applyRowStyle(model: OverlayRenderModel) {
        val rowStyleKey = RowStyleKey(
            hasBackgroundPill = model.hasBackgroundPill,
            backgroundColorArgb = model.backgroundColorArgb,
            dragHighlight = dragEnabled,
            densityDpi = displayResources().configuration.densityDpi
        )
        if (rowStyleKey == lastRowStyleKey) return
        lastRowStyleKey = rowStyleKey
        if (dragEnabled) {
            row.background = dragHighlightBackground()
            row.elevation = dp(2).toFloat()
            val hPad = dp(BACKGROUND_HORIZONTAL_PADDING_DP)
            val vPad = dp(1)
            row.setPadding(hPad, vPad, hPad, vPad)
        } else {
            row.background = model.backgroundColorArgb?.let {
                roundedBackground(it, BACKGROUND_RADIUS_DP)
            }
            row.elevation = if (model.hasBackgroundPill) dp(1).toFloat() else 0f
            val hPad = if (model.hasBackgroundPill) dp(BACKGROUND_HORIZONTAL_PADDING_DP) else 0
            val vPad = if (model.hasBackgroundPill) BACKGROUND_VERTICAL_PADDING_PX else 0
            row.setPadding(hPad, vPad, hPad, vPad)
        }
    }

    private fun effectiveHidden(): Boolean = !dragEnabled && (idleHidden || environmentHidden)

    private fun applyEffectiveVisibility(restartMarquee: Boolean) {
        val visible = !effectiveHidden()
        if (root.isVisible != visible) {
            root.isVisible = visible
        }
        statusTextView.setMarqueeAllowed(canAnimateMarquee(), restart = restartMarquee && visible)
    }

    private fun baseHorizontalInsetPx(preset: StatusBarPositionPreset): Int =
        if (preset.roundedCornerSafeArea) {
            safeHorizontalInsetPx(preset.alignStart)
        } else {
            dp(MIN_EDGE_INSET_DP)
        }

    @SuppressLint("ClickableViewAccessibility")
    private fun createDragTouchListener(): View.OnTouchListener {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startParamsX = 0
        var startParamsY = 0
        var baseInsetPx = 0
        var dragging = false
        var lastHorizontalDp = 0
        var lastVerticalDp = 0

        return View.OnTouchListener { view, event ->
            val config = latestConfig
            val preset = config?.position ?: StatusBarPositionPreset.LEFT_SAFE
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startParamsX = params.x
                    startParamsY = params.y
                    baseInsetPx = baseHorizontalInsetPx(preset)
                    lastHorizontalDp = config?.horizontalOffsetDp ?: 0
                    lastVerticalDp = config?.verticalOffsetDp ?: 0
                    dragging = false
                    isActivelyDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        isActivelyDragging = true
                    }
                    if (dragging) {
                        val nextOffsets = OverlayDragMath.computeOffsets(
                            alignStart = preset.alignStart,
                            startParamsX = startParamsX,
                            startParamsY = startParamsY,
                            deltaX = dx,
                            deltaY = dy,
                            baseInsetPx = baseInsetPx,
                            density = displayResources().displayMetrics.density
                        )
                        lastHorizontalDp = nextOffsets.horizontalOffsetDp
                        lastVerticalDp = nextOffsets.verticalOffsetDp
                        val nextX = baseInsetPx + dp(lastHorizontalDp)
                        val nextY = dp(lastVerticalDp)
                        if (params.x != nextX || params.y != nextY) {
                            params.x = nextX
                            params.y = nextY
                            lastLayoutKey = LayoutKey(
                                preset = preset,
                                x = nextX,
                                y = nextY,
                                height = params.height,
                                densityDpi = displayResources().configuration.densityDpi
                            )
                            if (windowOwnsView && root.isAttachedToWindow) {
                                windowManager.updateViewLayout(root, params)
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        dragging = false
                        isActivelyDragging = false
                        onDragOffsetsCommitted(lastHorizontalDp, lastVerticalDp)
                    } else {
                        view.performClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        isActivelyDragging = false
                        onDragOffsetsCommitted(lastHorizontalDp, lastVerticalDp)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun dragHighlightBackground(): GradientDrawable {
        val density = displayResources().displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(DRAG_HIGHLIGHT_FILL_ARGB)
            setStroke((1.5f * density).toInt().coerceAtLeast(1), DRAG_HIGHLIGHT_STROKE_ARGB)
            cornerRadius = BACKGROUND_RADIUS_DP * density
        }
    }

    private fun localizedContextFor(language: AppLanguage): Context {
        val cached = cachedLocalizedContext
        if (cached != null && cachedLanguage == language) {
            return cached
        }
        return AppLanguagePreferences.wrap(context).also { wrapped ->
            cachedLanguage = language
            cachedLocalizedContext = wrapped
        }
    }

    private fun canAnimateMarquee(): Boolean = OverlayTickPolicy.shouldAnimateMarquee(
        hasActiveSnapshot = hasActiveSnapshot,
        textOverflows = true,
        overlayVisible = !effectiveHidden(),
        screenInteractive = screenInteractive
    )

    private fun safeHorizontalInsetPx(alignStart: Boolean): Int {
        var inset = dp(MIN_SAFE_INSET_DP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val windowInsets = windowManager.currentWindowMetrics.windowInsets
            val cutout = windowInsets.displayCutout
            inset = maxOf(
                inset,
                if (alignStart) cutout?.safeInsetLeft ?: 0 else cutout?.safeInsetRight ?: 0
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val corner = if (alignStart) {
                    RoundedCorner.POSITION_TOP_LEFT
                } else {
                    RoundedCorner.POSITION_TOP_RIGHT
                }
                inset = maxOf(inset, windowInsets.getRoundedCorner(corner)?.radius ?: 0)
            }
        }
        return inset
    }

    private fun roundedBackground(color: Int, radiusDp: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = radiusDp * displayResources().displayMetrics.density
    }

    private fun displayResources() = context.resources

    private fun scaledIconPx(baseDp: Int): Int {
        val res = displayResources()
        val config = res.configuration
        return OverlayScalePolicy.iconSizePx(
            baseDp = baseDp,
            density = res.displayMetrics.density,
            fontScale = config.fontScale,
            smallestScreenWidthDp = config.smallestScreenWidthDp
        )
    }

    private fun dp(value: Int): Int = (value * displayResources().displayMetrics.density).toInt()

    private class OverlayContainerView(context: Context) : FrameLayout(context) {
        override fun performClick(): Boolean = super.performClick()
    }

    private data class LayoutKey(
        val preset: StatusBarPositionPreset,
        val x: Int,
        val y: Int,
        val height: Int,
        val densityDpi: Int
    )

    private data class RowStyleKey(
        val hasBackgroundPill: Boolean,
        val backgroundColorArgb: Int?,
        val dragHighlight: Boolean,
        val densityDpi: Int
    )

    private data class IconKey(
        val provider: Provider?,
        val iconSizeDp: Int,
        val showGaugeIcon: Boolean,
        val hasBackgroundPill: Boolean,
        val densityDpi: Int,
        val fontScale: Float,
        val smallestWidthDp: Int
    )

    private data class TextStyleKey(
        val text: String,
        val language: AppLanguage,
        val colorArgb: Int,
        val outlineColorArgb: Int?,
        val outlineRadiusDp: Float,
        val isEmptyState: Boolean,
        val contentWidthDp: Int,
        val overflowMode: OverlayTextOverflowMode,
        val showGaugeIcon: Boolean,
        val densityDpi: Int,
        val fontScale: Float,
        val smallestWidthDp: Int
    )

    companion object {
        private const val STATUS_BAR_TEXT_HEIGHT_DP = 22
        private const val GAUGE_PLAIN_SIZE_DP = 16
        private const val GAUGE_PILL_SIZE_DP = 14
        private const val BACKGROUND_RADIUS_DP = 4f
        private const val BACKGROUND_HORIZONTAL_PADDING_DP = 3
        private const val BACKGROUND_VERTICAL_PADDING_PX = 1
        private const val MIN_SAFE_INSET_DP = 16
        private const val MIN_EDGE_INSET_DP = 4
        private const val DRAG_HIGHLIGHT_FILL_ARGB = 0xB8000000.toInt()
        private const val DRAG_HIGHLIGHT_STROKE_ARGB = 0xFF68B4FF.toInt()
    }
}
