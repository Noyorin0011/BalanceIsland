package com.noyorin.balanceisland.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine
import com.noyorin.balanceisland.domain.overlay.OverlayRotationState
import com.noyorin.balanceisland.service.StatusBarGaugePolicy
import com.noyorin.balanceisland.service.StatusBarGaugeSpec
import kotlinx.coroutines.delay

@Composable
fun StatusBarPreview(
    snapshots: List<BalanceSnapshot>,
    config: OverlayDisplayConfig,
    modifier: Modifier = Modifier,
    accountSettings: Map<String, AccountBalanceSettings> = emptyMap()
) {
    val context = LocalContext.current
    val isNightMode = isSystemInDarkTheme()
    val visibleSnapshots = remember(snapshots, config) {
        OverlayDisplayEngine.selectVisible(snapshots, config)
    }
    val needsPeriodicTick = remember(visibleSnapshots, config.contentMode) {
        visibleSnapshots.size > 1 ||
            config.contentMode == BalanceContentMode.AUTO_ROTATE ||
            visibleSnapshots.any {
                it.detail is SnapshotDetail.PlanQuota || it.detail is SnapshotDetail.RateLimited
            }
    }
    var rotationState by remember { mutableStateOf(OverlayRotationState()) }
    var previewTick by remember { mutableIntStateOf(0) }
    val previewNowMillis = remember(previewTick) { System.currentTimeMillis() }

    LaunchedEffect(visibleSnapshots, config.contentMode, needsPeriodicTick) {
        rotationState = rotationState.normalized(visibleSnapshots.size)
        if (visibleSnapshots.isNotEmpty() && needsPeriodicTick) {
            while (true) {
                delay(5_000L)
                previewTick++
                rotationState = rotationState.advanceTick(visibleSnapshots, config.contentMode)
            }
        }
    }

    val model = remember(snapshots, config, rotationState, isNightMode) {
        OverlayDisplayEngine.buildRenderModel(
            snapshots = snapshots,
            config = config,
            rotation = rotationState,
            isNightMode = isNightMode
        )
    }
    val displayColor = Color(model.displayTextColorArgb)
    val previewBackground = model.backgroundColorArgb?.let { Color(it) } ?: Color.Transparent
    val previewShadow = model.outlineColorArgb?.let { outlineArgb ->
        Shadow(
            color = Color(outlineArgb),
            offset = Offset.Zero,
            blurRadius = model.outlineRadiusDp * 2f
        )
    }
    val onePhysicalPixel = with(LocalDensity.current) { 1f.toDp() }
    val snapshot = model.selectedSnapshot

    // Dark simulated status-bar strip keeps light/transparent overlay presets readable against any wallpaper.
    val stripColor = if (isNightMode) {
        Color(0xFF070C16).copy(alpha = 0.62f)
    } else {
        Color(0xFF1A2434).copy(alpha = 0.72f)
    }
    val stripBorder = Color.White.copy(alpha = if (isNightMode) 0.14f else 0.30f)
    val showGaugeIcon = model.codexOverlayStyle == CodexOverlayStyle.GAUGE_ICON &&
        OverlayDisplayEngine.isPlanQuotaSnapshot(snapshot)
    val gaugeSpec = remember(snapshot, accountSettings, showGaugeIcon) {
        if (showGaugeIcon && snapshot != null) {
            StatusBarGaugePolicy.resolveSnapshot(snapshot) { accountSettings[it] }
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(stripColor, RoundedCornerShape(14.dp))
            .border(0.6.dp, stripBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .clickable(enabled = model.entryCount > 1) {
                    rotationState = rotationState.advanceManual(model.entryCount)
                }
                .background(
                    previewBackground,
                    RoundedCornerShape(if (model.hasBackgroundPill) 4.dp else 0.dp)
                )
                .padding(
                    horizontal = if (model.hasBackgroundPill) 3.dp else 0.dp,
                    vertical = if (model.hasBackgroundPill) onePhysicalPixel else 0.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when {
                snapshot == null -> {
                    Box(
                        Modifier
                            .size(model.iconSizeDp.dp)
                            .background(Color(0xFFFFBE46), CircleShape)
                    )
                }
                showGaugeIcon && gaugeSpec != null -> {
                    StatusBarGaugePreviewIcon(
                        spec = gaugeSpec,
                        activeColor = displayColor,
                        outlineColor = model.outlineColorArgb?.let(::Color),
                        outlineRadiusDp = model.outlineRadiusDp,
                        iconSizeDp = if (model.hasBackgroundPill) 14 else 16
                    )
                }
                else -> {
                    ProviderLogo(snapshot.provider, model.iconSizeDp)
                }
            }
            if (!showGaugeIcon || model.accountQualifier.isNotEmpty()) {
                Text(
                    text = when {
                        snapshot == null -> stringResource(R.string.configure_api)
                        showGaugeIcon -> " ${model.accountQualifier}"
                        else -> {
                            val compact = DisplayTextFormatter.compact(
                                context = context,
                                snapshot = snapshot,
                                showToday = model.showToday,
                                nowMillis = previewNowMillis,
                                contentWidthDp = model.contentWidthDp,
                                overflowMode = model.textOverflowMode,
                                hasAccountQualifier = model.accountQualifier.isNotEmpty()
                            )
                            " ${model.accountQualifier}$compact"
                        }
                    },
                    color = displayColor,
                    style = MaterialTheme.typography.bodySmall.copy(shadow = previewShadow),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (snapshot == null || showGaugeIcon) {
                        Modifier
                    } else {
                        Modifier.width(model.contentWidthDp.dp)
                    }
                )
            }
        }
    }
}

@Composable
private fun StatusBarGaugePreviewIcon(
    spec: StatusBarGaugeSpec,
    activeColor: Color,
    outlineColor: Color?,
    outlineRadiusDp: Float,
    iconSizeDp: Int
) {
    val outlinePx = with(LocalDensity.current) { outlineRadiusDp.dp.toPx() }
    Canvas(modifier = Modifier.size(iconSizeDp.dp)) {
        val strokeWidth = size.minDimension * 0.12f
        val inset = size.minDimension * 0.11f
        val arcTopLeft = Offset(inset, inset)
        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        val trackColor = activeColor.copy(alpha = activeColor.alpha * 0.35f)
        val neutralTrackColor = activeColor.copy(alpha = activeColor.alpha * 0.72f)
        val centerColor = activeColor.copy(alpha = activeColor.alpha * 0.46f)
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)

        val diamondHalf = size.minDimension * 0.145f
        val diamondRadius = CornerRadius(size.minDimension * 0.065f)
        val maxHalo = (inset - strokeWidth / 2f).coerceAtLeast(0f)
        val halo = if (outlineColor != null && outlinePx > 0f) outlinePx.coerceAtMost(maxHalo) else 0f

        if (halo > 0f && outlineColor != null) {
            val haloColor = outlineColor.copy(alpha = outlineColor.alpha * 0.45f)
            val haloStroke = Stroke(width = strokeWidth + halo * 2f, cap = StrokeCap.Round)
            val haloHalf = diamondHalf + halo
            val haloCorner = CornerRadius(diamondRadius.x + halo * 0.4f)
            rotate(degrees = 45f, pivot = center) {
                drawRoundRect(
                    color = haloColor,
                    topLeft = Offset(center.x - haloHalf, center.y - haloHalf),
                    size = Size(haloHalf * 2f, haloHalf * 2f),
                    cornerRadius = haloCorner
                )
            }
            when (spec) {
                is StatusBarGaugeSpec.DualArc,
                StatusBarGaugeSpec.Neutral -> {
                    drawArc(haloColor, -140f, 100f, false, arcTopLeft, arcSize, style = haloStroke)
                    drawArc(haloColor, 180f, -180f, false, arcTopLeft, arcSize, style = haloStroke)
                }
                is StatusBarGaugeSpec.SingleRing -> {
                    drawArc(haloColor, -90f, 360f, false, arcTopLeft, arcSize, style = haloStroke)
                }
            }
        }

        rotate(degrees = 45f, pivot = center) {
            drawRoundRect(
                color = centerColor,
                topLeft = Offset(center.x - diamondHalf, center.y - diamondHalf),
                size = Size(diamondHalf * 2f, diamondHalf * 2f),
                cornerRadius = diamondRadius
            )
        }

        when (spec) {
            is StatusBarGaugeSpec.DualArc -> {
                val topFrac = spec.topPercent.coerceIn(0, 100) / 100f
                val bottomFrac = spec.bottomPercent.coerceIn(0, 100) / 100f
                drawArc(trackColor, -140f, 100f, false, arcTopLeft, arcSize, style = stroke)
                if (topFrac > 0f) {
                    drawArc(activeColor, -140f, 100f * topFrac, false, arcTopLeft, arcSize, style = stroke)
                }
                drawArc(trackColor, 180f, -180f, false, arcTopLeft, arcSize, style = stroke)
                if (bottomFrac > 0f) {
                    drawArc(activeColor, 180f, -180f * bottomFrac, false, arcTopLeft, arcSize, style = stroke)
                }
            }
            is StatusBarGaugeSpec.SingleRing -> {
                val frac = spec.percent.coerceIn(0, 100) / 100f
                drawArc(trackColor, -90f, 360f, false, arcTopLeft, arcSize, style = stroke)
                if (frac > 0f) {
                    drawArc(activeColor, -90f, 360f * frac, false, arcTopLeft, arcSize, style = stroke)
                }
            }
            StatusBarGaugeSpec.Neutral -> {
                drawArc(neutralTrackColor, -140f, 100f, false, arcTopLeft, arcSize, style = stroke)
                drawArc(neutralTrackColor, 180f, -180f, false, arcTopLeft, arcSize, style = stroke)
            }
        }
    }
}
