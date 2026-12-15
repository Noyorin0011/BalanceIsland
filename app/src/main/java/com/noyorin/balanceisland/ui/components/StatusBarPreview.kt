package com.noyorin.balanceisland.ui.components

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine
import com.noyorin.balanceisland.domain.overlay.OverlayRotationState
import kotlinx.coroutines.delay

@Composable
fun StatusBarPreview(
    snapshots: List<BalanceSnapshot>,
    config: OverlayDisplayConfig,
    modifier: Modifier = Modifier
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
            if (snapshot != null) {
                ProviderLogo(snapshot.provider, model.iconSizeDp)
            } else {
                Box(
                    Modifier
                        .size(model.iconSizeDp.dp)
                        .background(Color(0xFFFFBE46), CircleShape)
                )
            }
            Text(
                text = if (snapshot == null) {
                    stringResource(R.string.configure_api)
                } else {
                    val compact = DisplayTextFormatter.compact(
                        context = context,
                        snapshot = snapshot,
                        showToday = model.showToday,
                        nowMillis = previewNowMillis
                    )
                    " ${model.accountQualifier}$compact"
                },
                color = displayColor,
                style = MaterialTheme.typography.bodySmall.copy(shadow = previewShadow),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (snapshot == null) Modifier else Modifier.width(model.contentWidthDp.dp)
            )
        }
    }
}
