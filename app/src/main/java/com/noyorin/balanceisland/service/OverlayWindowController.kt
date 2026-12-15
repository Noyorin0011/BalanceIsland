package com.noyorin.balanceisland.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.StatusBarPositionPreset
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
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
    private val onLongPress: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var windowOwnsView = false
    private var overlayHidden = false

    private val root: FrameLayout
    private val row: LinearLayout
    private val iconView: ImageView
    private val emptyBadge: TextView
    private val statusTextView: TextView
    private val params: WindowManager.LayoutParams

    private var lastLayoutKey: LayoutKey? = null
    private var lastRowStyleKey: RowStyleKey? = null
    private var lastIconKey: IconKey? = null
    private var lastTextKey: TextStyleKey? = null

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
        statusTextView = TextView(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
            setHorizontallyScrolling(true)
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(10))
        }
        row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(emptyBadge)
            addView(iconView)
            addView(statusTextView)
        }
        root = FrameLayout(context).apply {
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
        val nextHidden = !visible
        if (overlayHidden == nextHidden && root.visibility == if (visible) View.VISIBLE else View.GONE) {
            return
        }
        overlayHidden = nextHidden
        root.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun isHidden(): Boolean = overlayHidden

    fun render(
        model: OverlayRenderModel,
        config: OverlayDisplayConfig,
        language: AppLanguage,
        nowMillis: Long
    ) {
        updateLayoutParams(config)

        val rowStyleKey = RowStyleKey(
            hasBackgroundPill = model.hasBackgroundPill,
            backgroundColorArgb = model.backgroundColorArgb
        )
        if (rowStyleKey != lastRowStyleKey) {
            lastRowStyleKey = rowStyleKey
            row.background = model.backgroundColorArgb?.let {
                roundedBackground(it, BACKGROUND_RADIUS_DP)
            }
            row.elevation = if (model.hasBackgroundPill) dp(1).toFloat() else 0f
            val hPad = if (model.hasBackgroundPill) dp(BACKGROUND_HORIZONTAL_PADDING_DP) else 0
            val vPad = if (model.hasBackgroundPill) BACKGROUND_VERTICAL_PADDING_PX else 0
            row.setPadding(hPad, vPad, hPad, vPad)
        }

        val snapshot = model.selectedSnapshot
        val iconKey = IconKey(
            provider = snapshot?.provider,
            iconSizeDp = model.iconSizeDp
        )
        if (iconKey != lastIconKey) {
            lastIconKey = iconKey
            val sizePx = dp(model.iconSizeDp)
            if (snapshot == null) {
                emptyBadge.visibility = View.VISIBLE
                iconView.visibility = View.GONE
                emptyBadge.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            } else {
                emptyBadge.visibility = View.GONE
                iconView.visibility = View.VISIBLE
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

        val localizedContext = AppLanguagePreferences.wrap(context)
        val displayText = if (snapshot == null) {
            localizedContext.getString(R.string.configure_api)
        } else {
            val compactText = DisplayTextFormatter.compact(
                context = localizedContext,
                snapshot = snapshot,
                showToday = model.showToday,
                nowMillis = nowMillis
            )
            " ${model.accountQualifier}$compactText"
        }

        val textKey = TextStyleKey(
            text = displayText,
            language = language,
            colorArgb = model.displayTextColorArgb,
            outlineColorArgb = model.outlineColorArgb,
            outlineRadiusDp = model.outlineRadiusDp,
            isEmptyState = snapshot == null,
            contentWidthDp = model.contentWidthDp
        )
        if (textKey != lastTextKey) {
            lastTextKey = textKey
            if (statusTextView.text.toString() != displayText) {
                statusTextView.text = displayText
            }
            statusTextView.setTextColor(model.displayTextColorArgb)
            statusTextView.textSize = if (snapshot == null) 12f else 11.5f
            if (snapshot == null) {
                statusTextView.minWidth = 0
                statusTextView.maxWidth = Int.MAX_VALUE
                statusTextView.isSelected = false
            } else {
                val widthPx = dp(model.contentWidthDp)
                statusTextView.minWidth = widthPx
                statusTextView.maxWidth = widthPx
                statusTextView.isSelected = true
            }
            val outlineColor = model.outlineColorArgb
            if (outlineColor != null && model.outlineRadiusDp > 0f) {
                val pad = dp(2)
                statusTextView.setPadding(pad, 0, pad, 0)
                statusTextView.setShadowLayer(
                    model.outlineRadiusDp * context.resources.displayMetrics.density,
                    0f,
                    0f,
                    outlineColor
                )
            } else {
                statusTextView.setPadding(0, 0, 0, 0)
                statusTextView.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            }
        }
    }

    fun updateLayoutParams(config: OverlayDisplayConfig) {
        val preset = config.position
        val gravity = Gravity.TOP or if (preset.alignStart) Gravity.START else Gravity.END
        val baseInset = if (preset.roundedCornerSafeArea) {
            safeHorizontalInsetPx(preset.alignStart)
        } else {
            dp(MIN_EDGE_INSET_DP)
        }
        val nextX = baseInset + dp(config.horizontalOffsetDp)
        val nextY = dp(config.verticalOffsetDp)
        val nextHeight = dp(STATUS_BAR_TEXT_HEIGHT_DP)
        val nextLayoutKey = LayoutKey(
            preset = preset,
            x = nextX,
            y = nextY,
            height = nextHeight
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
        if (windowOwnsView) {
            runCatching { windowManager.removeView(root) }
            windowOwnsView = false
        }
    }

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
        cornerRadius = radiusDp * context.resources.displayMetrics.density
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private data class LayoutKey(
        val preset: StatusBarPositionPreset,
        val x: Int,
        val y: Int,
        val height: Int
    )

    private data class RowStyleKey(
        val hasBackgroundPill: Boolean,
        val backgroundColorArgb: Int?
    )

    private data class IconKey(
        val provider: Provider?,
        val iconSizeDp: Int
    )

    private data class TextStyleKey(
        val text: String,
        val language: AppLanguage,
        val colorArgb: Int,
        val outlineColorArgb: Int?,
        val outlineRadiusDp: Float,
        val isEmptyState: Boolean,
        val contentWidthDp: Int
    )

    companion object {
        private const val STATUS_BAR_TEXT_HEIGHT_DP = 26
        private const val BACKGROUND_RADIUS_DP = 4f
        private const val BACKGROUND_HORIZONTAL_PADDING_DP = 3
        private const val BACKGROUND_VERTICAL_PADDING_PX = 1
        private const val MIN_SAFE_INSET_DP = 16
        private const val MIN_EDGE_INSET_DP = 4
    }
}
