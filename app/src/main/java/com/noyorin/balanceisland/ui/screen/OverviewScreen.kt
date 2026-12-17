package com.noyorin.balanceisland.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.CredentialSummary
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.plan.PlanWindowClassifier
import com.noyorin.balanceisland.domain.policy.BillingPeriodPhase
import com.noyorin.balanceisland.domain.policy.ProviderBillingRulePolicy
import com.noyorin.balanceisland.ui.MainUiState
import com.noyorin.balanceisland.ui.components.AeroKeyTag
import com.noyorin.balanceisland.ui.components.AeroSubCard
import com.noyorin.balanceisland.ui.components.CompactButton
import com.noyorin.balanceisland.ui.components.CompactOutlinedButton
import com.noyorin.balanceisland.ui.components.LocalGlassEnvironment
import com.noyorin.balanceisland.ui.components.ProviderLogo
import com.noyorin.balanceisland.ui.components.SettingsGroupCard
import com.noyorin.balanceisland.ui.components.StatusBarPreview
import com.noyorin.balanceisland.ui.components.aeroDividerColor
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun OverviewScreen(
    state: MainUiState,
    onRefreshAll: () -> Unit,
    onNavigateToAccounts: () -> Unit,
    onReauthorizeOpenAi: (String) -> Unit
) {
    SettingsGroupCard(
        title = stringResource(R.string.overview_preview_title),
        helpBody = stringResource(R.string.overview_preview_help)
    ) {
        StatusBarPreview(
            snapshots = state.snapshots,
            config = state.displayConfig
        )
    }

    val unreadableCredentials = state.credentials.filter { it.needsReauth }
    if (unreadableCredentials.isNotEmpty()) {
        SettingsGroupCard(
            title = stringResource(R.string.keystore_reauth_section),
            helpBody = stringResource(R.string.keystore_reauth_help)
        ) {
            unreadableCredentials.forEachIndexed { index, summary ->
                ReauthWarningRow(summary = summary, onNavigateToAccounts = onNavigateToAccounts)
                if (index < unreadableCredentials.lastIndex) {
                    HorizontalDivider(color = aeroDividerColor())
                }
            }
        }
    }

    SettingsGroupCard(title = stringResource(R.string.section_account_status)) {
        if (state.snapshots.isEmpty()) {
            Text(
                text = stringResource(R.string.no_accounts),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            CompactButton(
                onClick = onNavigateToAccounts,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.go_add_account))
            }
        } else {
            state.snapshots.forEach { snapshot ->
                SnapshotRow(
                    snapshot = snapshot,
                    onReauthorizeOpenAi = { onReauthorizeOpenAi(snapshot.accountLabel) }
                )
            }
            CompactButton(
                onClick = onRefreshAll,
                enabled = !state.refreshing,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(stringResource(if (state.refreshing) R.string.refreshing else R.string.refresh_all))
            }
        }
    }
}

@Composable
private fun ReauthWarningRow(
    summary: CredentialSummary,
    onNavigateToAccounts: () -> Unit
) {
    AeroSubCard(
        tint = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.62f),
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderLogo(summary.provider, 22)
            Text(
                text = summary.provider.displayName,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (summary.displayLabel != summary.provider.displayName) {
                AeroKeyTag(summary.displayLabel)
            }
            Spacer(Modifier.weight(1f))
            CompactOutlinedButton(onClick = onNavigateToAccounts) {
                Text(stringResource(R.string.menu_accounts))
            }
        }
    }
}

@Composable
private fun SnapshotRow(
    snapshot: BalanceSnapshot,
    onReauthorizeOpenAi: () -> Unit
) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val isDark = LocalGlassEnvironment.current.isDarkTheme
    val detail = snapshot.detail
    var expanded by rememberSaveable(snapshot.credentialId) { mutableStateOf(false) }
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "snapshot_chevron"
    )
    var rateLimitNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(snapshot.credentialId, detail) {
        if (detail is SnapshotDetail.RateLimited) {
            while (true) {
                delay(15_000L)
                rateLimitNowMillis = System.currentTimeMillis()
            }
        }
    }
    val formatterNow = if (detail is SnapshotDetail.RateLimited) {
        rateLimitNowMillis
    } else {
        remember(snapshot.updatedAtEpochMillis, snapshot.credentialId) { System.currentTimeMillis() }
    }
    val timestampText = remember(snapshot.updatedAtEpochMillis, locale) {
        if (snapshot.updatedAtEpochMillis > 0) {
            SimpleDateFormat("MM-dd HH:mm", locale).format(Date(snapshot.updatedAtEpochMillis))
        } else {
            null
        }
    }
    val secondaryText = DisplayTextFormatter.secondary(context, snapshot, formatterNow)
    val tagText = snapshotTagText(snapshot)

    AeroSubCard(
        modifier = Modifier.clickable { expanded = !expanded },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
    ) {
        if (detail is SnapshotDetail.PlanQuota) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ProviderLogo(snapshot.provider, 24)
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = snapshot.provider.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tagText.isNotBlank()) {
                        AeroKeyTag(tagText)
                    }
                    if (detail.planType.isNotBlank()) {
                        Text(
                            text = detail.planType.uppercase(Locale.US),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Box(Modifier.size(8.dp).background(statusColor(snapshot.status), CircleShape))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = stringResource(
                        if (expanded) R.string.overview_collapse_details else R.string.overview_expand_details
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronAngle }
                )
            }
            detail.primary?.let { QuotaWindowBar(window = it) }
            detail.secondary?.let { QuotaWindowBar(window = it) }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ProviderLogo(snapshot.provider, 24)
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = snapshot.provider.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tagText.isNotBlank()) {
                        AeroKeyTag(tagText)
                    }
                }
                Text(
                    text = DisplayTextFormatter.primary(context, snapshot, formatterNow),
                    color = snapshotTextColor(snapshot),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Box(Modifier.size(8.dp).background(statusColor(snapshot.status), CircleShape))
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = stringResource(
                        if (expanded) R.string.overview_collapse_details else R.string.overview_expand_details
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronAngle }
                )
            }

            val balanceProgress = remember(snapshot) { resolveBalanceProgress(snapshot) }
            val conciseLine = when {
                snapshot.todayUsedAmount != null -> stringResource(
                    if (snapshot.todayUsageIsEstimated) {
                        R.string.snapshot_today_estimated
                    } else {
                        R.string.snapshot_today_used
                    },
                    DisplayTextFormatter.currencyAmount(snapshot.currencyCode, snapshot.todayUsedAmount)
                )
                snapshot.status == SnapshotStatus.ERROR ||
                    detail is SnapshotDetail.RateLimited ||
                    detail is SnapshotDetail.AuthExpired -> secondaryText
                else -> null
            }
            val showCollapsedErrorOrRateLimit = snapshot.status == SnapshotStatus.ERROR ||
                detail is SnapshotDetail.RateLimited ||
                detail is SnapshotDetail.AuthExpired
            val hasBillingRule = remember(snapshot.provider) {
                ProviderBillingRulePolicy.evaluate(snapshot.provider, System.currentTimeMillis()) != null
            }

            if (balanceProgress != null) {
                BalanceUsageProgressSection(
                    progress = balanceProgress,
                    currencyCode = snapshot.currencyCode,
                    status = snapshot.status
                )
            }

            val metaShowsError = showCollapsedErrorOrRateLimit && conciseLine != null
            val metaShowsBilling = !metaShowsError && hasBillingRule
            val metaShowsConciseFallback = !metaShowsError && !metaShowsBilling &&
                balanceProgress == null && conciseLine != null

            if (metaShowsError || metaShowsBilling || metaShowsConciseFallback || timestampText != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = if (balanceProgress != null) 0.dp else 31.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        metaShowsError -> {
                            Text(
                                text = conciseLine,
                                color = if (snapshot.status == SnapshotStatus.ERROR) {
                                    Color(0xFFC47070)
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        metaShowsBilling -> {
                            LiveBillingCountdownText(
                                provider = snapshot.provider,
                                isDark = isDark,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        metaShowsConciseFallback -> {
                            Text(
                                text = conciseLine,
                                color = MaterialTheme.colorScheme.secondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        else -> {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    if (timestampText != null) {
                        Text(
                            text = timestampText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(durationMillis = 150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HorizontalDivider(color = aeroDividerColor())
                    if (balanceProgress != null && balanceProgress.isHighWaterMark) {
                        Text(
                            text = stringResource(
                                R.string.balance_progress_peak,
                                DisplayTextFormatter.currencyAmount(
                                    snapshot.currencyCode,
                                    balanceProgress.ceiling
                                )
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (balanceProgress != null && conciseLine != null && !showCollapsedErrorOrRateLimit) {
                        Text(
                            text = conciseLine,
                            color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (secondaryText.isNotBlank()) {
                        Text(
                            text = secondaryText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

        if (detail is SnapshotDetail.PlanQuota) {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(durationMillis = 200)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(durationMillis = 150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HorizontalDivider(color = aeroDividerColor())
                    if (secondaryText.isNotBlank()) {
                        Text(
                            text = secondaryText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (timestampText != null) {
                        Text(
                            text = timestampText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

        if (detail is SnapshotDetail.AuthExpired) {
            CompactOutlinedButton(
                onClick = onReauthorizeOpenAi,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.oauth_reauthorize))
            }
        }
    }
}

private data class BalanceProgressData(
    val remaining: Double,
    val used: Double,
    val ceiling: Double,
    val isHighWaterMark: Boolean
)

private fun resolveBalanceProgress(snapshot: BalanceSnapshot): BalanceProgressData? {
    if (snapshot.status == SnapshotStatus.ERROR || snapshot.isManualBalance) return null
    val effectiveDetail = (snapshot.detail as? SnapshotDetail.RateLimited)?.previousDetail
        ?: snapshot.detail
    if (effectiveDetail is SnapshotDetail.Budget && effectiveDetail.limit > 0.0) {
        val ceiling = effectiveDetail.limit
        val used = effectiveDetail.spent.coerceIn(0.0, ceiling)
        val remaining = (ceiling - used).coerceAtLeast(0.0)
        return BalanceProgressData(
            remaining = remaining,
            used = used,
            ceiling = ceiling,
            isHighWaterMark = false
        )
    }
    if (effectiveDetail is SnapshotDetail.Balance &&
        effectiveDetail.purchased != null &&
        effectiveDetail.purchased > 0.0
    ) {
        val ceiling = effectiveDetail.purchased
        val remaining = (snapshot.balanceAmount ?: (ceiling - (effectiveDetail.used ?: 0.0)))
            .coerceIn(0.0, ceiling)
        val used = (ceiling - remaining).coerceAtLeast(0.0)
        return BalanceProgressData(
            remaining = remaining,
            used = used,
            ceiling = ceiling,
            isHighWaterMark = false
        )
    }
    val balance = snapshot.balanceAmount ?: return null
    if (snapshot.balancePeakAmount == null &&
        !snapshot.todayUsageIsEstimated &&
        snapshot.todayUsedAmount == null
    ) {
        return null
    }
    val remaining = balance.coerceAtLeast(0.0)
    val ceiling = maxOf(
        snapshot.balancePeakAmount ?: 0.0,
        remaining + (snapshot.todayUsedAmount ?: 0.0),
        remaining
    )
    if (ceiling <= 0.0) return null
    val used = (ceiling - remaining).coerceAtLeast(0.0)
    return BalanceProgressData(
        remaining = remaining,
        used = used,
        ceiling = ceiling,
        isHighWaterMark = true
    )
}

@Composable
private fun BalanceUsageProgressSection(
    progress: BalanceProgressData,
    currencyCode: String,
    status: SnapshotStatus
) {
    val isDark = LocalGlassEnvironment.current.isDarkTheme
    val activeColor = when (status) {
        SnapshotStatus.CRITICAL -> Color(0xFFC47070)
        SnapshotStatus.WARNING -> Color(0xFFC9A06B)
        else -> MaterialTheme.colorScheme.primary
    }
    val usedBarColor = if (isDark) {
        Color(0xFF8B9AB5).copy(alpha = 0.44f)
    } else {
        Color(0xFF64748B).copy(alpha = 0.30f)
    }
    val usedDotColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val fraction = (progress.remaining / progress.ceiling).toFloat().coerceIn(0f, 1f)
    val hasUsed = progress.used > 0.0001
    val remainingPercent = (fraction * 100.0).roundToInt().coerceIn(0, 100)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        BalanceWavyProgressBar(
            remainingFraction = fraction,
            hasUsed = hasUsed,
            activeColor = activeColor,
            usedColor = usedBarColor
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(activeColor, CircleShape)
                    )
                    Text(
                        text = stringResource(
                            R.string.balance_progress_remaining,
                            DisplayTextFormatter.currencyAmount(currencyCode, progress.remaining)
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(usedDotColor, CircleShape)
                    )
                    Text(
                        text = stringResource(
                            R.string.balance_progress_used,
                            DisplayTextFormatter.currencyAmount(currencyCode, progress.used)
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "$remainingPercent%",
                color = if (remainingPercent <= 15) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

private class WavePathCache {
    val path = Path()
    var waveStart = Float.NaN
    var waveEnd = Float.NaN
    var centerY = Float.NaN
    var amplitudePx = Float.NaN
    var wavelengthPx = Float.NaN
}

@Composable
private fun BalanceWavyProgressBar(
    remainingFraction: Float,
    hasUsed: Boolean,
    activeColor: Color,
    usedColor: Color,
    modifier: Modifier = Modifier
) {
    val animatedFraction by animateFloatAsState(
        targetValue = remainingFraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 360f),
        label = "balance_wavy_fraction"
    )
    val waveCache = remember { WavePathCache() }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp)
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val strokePx = 3.2.dp.toPx()
        val halfStroke = strokePx / 2f
        val centerY = size.height / 2f
        val dotRadius = 2.dp.toPx()
        val gapPx = 6.dp.toPx()
        val minSegPx = 10.dp.toPx()
        val wavelengthPx = 13.dp.toPx()
        val amplitudePx = minOf(2.3.dp.toPx(), (size.height - strokePx) / 2f)

        val startX = halfStroke
        val showEndDot = hasUsed || animatedFraction < 0.999f
        val trackRightEnd = if (showEndDot) {
            (size.width - dotRadius * 2f - 4.dp.toPx()).coerceAtLeast(startX)
        } else {
            (size.width - halfStroke).coerceAtLeast(startX)
        }

        fun drawSineWave(waveStart: Float, waveEnd: Float) {
            val len = waveEnd - waveStart
            if (len <= 1f) return
            if (waveCache.waveStart != waveStart ||
                waveCache.waveEnd != waveEnd ||
                waveCache.centerY != centerY ||
                waveCache.amplitudePx != amplitudePx ||
                waveCache.wavelengthPx != wavelengthPx
            ) {
                val steps = maxOf(12, ceil((len / 2f).toDouble()).toInt())
                waveCache.path.reset()
                waveCache.path.moveTo(waveStart, centerY)
                for (i in 1..steps) {
                    val t = i.toFloat() / steps
                    val x = waveStart + len * t
                    val y = centerY + amplitudePx *
                        sin(2.0 * PI * (x - waveStart) / wavelengthPx).toFloat()
                    waveCache.path.lineTo(x, y)
                }
                waveCache.waveStart = waveStart
                waveCache.waveEnd = waveEnd
                waveCache.centerY = centerY
                waveCache.amplitudePx = amplitudePx
                waveCache.wavelengthPx = wavelengthPx
            }
            drawPath(
                path = waveCache.path,
                color = activeColor,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        if (animatedFraction <= 0.001f) {
            if (trackRightEnd > startX) {
                drawLine(
                    color = usedColor,
                    start = Offset(startX, centerY),
                    end = Offset(trackRightEnd, centerY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
            if (showEndDot) {
                drawCircle(
                    color = activeColor.copy(alpha = 0.85f),
                    radius = dotRadius,
                    center = Offset(size.width - dotRadius, centerY)
                )
            }
        } else if (!hasUsed && animatedFraction >= 0.999f) {
            drawSineWave(startX, trackRightEnd)
        } else {
            val usableSpan = trackRightEnd - startX - gapPx
            if (usableSpan > minSegPx * 2f) {
                val rawActiveLen = usableSpan * animatedFraction
                val activeLen = if (hasUsed) {
                    rawActiveLen.coerceIn(minSegPx, usableSpan - minSegPx)
                } else {
                    rawActiveLen.coerceIn(minSegPx, usableSpan)
                }
                val waveEndX = startX + activeLen
                val usedStartX = waveEndX + gapPx
                drawSineWave(startX, waveEndX)
                if (trackRightEnd > usedStartX) {
                    drawLine(
                        color = usedColor,
                        start = Offset(usedStartX, centerY),
                        end = Offset(trackRightEnd, centerY),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                }
                if (showEndDot) {
                    drawCircle(
                        color = activeColor.copy(alpha = 0.85f),
                        radius = dotRadius,
                        center = Offset(size.width - dotRadius, centerY)
                    )
                }
            } else {
                drawSineWave(startX, trackRightEnd)
            }
        }
    }
}

private fun snapshotTagText(snapshot: BalanceSnapshot): String {
    if (snapshot.accountLabel.isNotBlank()) return snapshot.accountLabel
    return snapshot.keySuffix
}

@Composable
private fun LiveBillingCountdownText(
    provider: Provider,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val hasRule = remember(provider) {
        ProviderBillingRulePolicy.evaluate(provider, System.currentTimeMillis()) != null
    }
    if (!hasRule) return

    var nowMillis by remember(provider) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(provider) {
        while (true) {
            delay(1_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val billingStatus = ProviderBillingRulePolicy.evaluate(provider, nowMillis) ?: return
    val billingText = stringResource(
        if (billingStatus.phase == BillingPeriodPhase.PEAK) {
            R.string.billing_peak_countdown
        } else {
            R.string.billing_off_peak_countdown
        },
        ProviderBillingRulePolicy.formatCountdown(billingStatus.remainingMillis)
    )
    val billingColor = when (billingStatus.phase) {
        BillingPeriodPhase.PEAK -> if (isDark) Color(0xFFD66A6A) else Color(0xFFB84343)
        BillingPeriodPhase.OFF_PEAK -> if (isDark) Color(0xFF7FA98F) else Color(0xFF4F7A61)
    }
    Text(
        text = billingText,
        color = billingColor,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
private fun LiveQuotaResetText(resetAtEpochSeconds: Long) {
    val context = LocalContext.current
    var nowMillis by remember(resetAtEpochSeconds) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(resetAtEpochSeconds) {
        while (true) {
            val remainingMs = resetAtEpochSeconds * 1000L - System.currentTimeMillis()
            val delayMs = if (remainingMs in 1L..120_000L) 1_000L else 30_000L
            delay(delayMs)
            nowMillis = System.currentTimeMillis()
        }
    }
    val resetText = DisplayTextFormatter.formatCountdown(context, resetAtEpochSeconds, nowMillis)
    Text(
        text = stringResource(R.string.plan_reset_countdown, resetText),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelSmall
    )
}

@Composable
private fun QuotaWindowBar(
    window: QuotaWindow
) {
    val isDark = LocalGlassEnvironment.current.isDarkTheme
    val context = LocalContext.current
    val kind = PlanWindowClassifier.classify(window.windowSeconds)
    val label = window.customLabel?.takeIf { it.isNotBlank() }
        ?: DisplayTextFormatter.formatPlanWindowLabel(context, kind)
    val activeColor = when {
        window.remainingPercent <= 5 -> Color(0xFFC47070)
        window.remainingPercent <= 15 -> Color(0xFFC9A06B)
        else -> MaterialTheme.colorScheme.primary
    }
    val usedColor = if (isDark) {
        Color(0xFF8B9AB5).copy(alpha = 0.44f)
    } else {
        Color(0xFF64748B).copy(alpha = 0.30f)
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$label ${window.remainingPercent}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            window.resetAtEpochSeconds?.let { resetAtSeconds ->
                LiveQuotaResetText(resetAtEpochSeconds = resetAtSeconds)
            }
        }
        BalanceWavyProgressBar(
            remainingFraction = (window.remainingPercent / 100f).coerceIn(0f, 1f),
            hasUsed = window.remainingPercent < 100,
            activeColor = activeColor,
            usedColor = usedColor
        )
    }
}

@Composable
private fun snapshotTextColor(snapshot: BalanceSnapshot): Color = when (snapshot.status) {
    SnapshotStatus.WARNING -> Color(0xFFC9A06B)
    SnapshotStatus.CRITICAL -> Color(0xFFC47070)
    SnapshotStatus.ERROR -> Color(0xFFC47070)
    else -> MaterialTheme.colorScheme.onSurface
}

private fun statusColor(status: SnapshotStatus) = when (status) {
    SnapshotStatus.OK -> Color(0xFF7FA98F)
    SnapshotStatus.WARNING -> Color(0xFFC9A06B)
    SnapshotStatus.CRITICAL -> Color(0xFFC47070)
    SnapshotStatus.ERROR -> Color(0xFFC47070)
    SnapshotStatus.NOT_CONFIGURED -> Color(0xFF8C919B)
}
