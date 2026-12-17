package com.noyorin.balanceisland.domain.overlay

import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.display.ProviderDisplayMode
import com.noyorin.balanceisland.display.StatusBarContrast
import com.noyorin.balanceisland.display.StatusBarVisualStyle

data class OverlayRotationState(
    val visibleIndex: Int = 0,
    val showTodayDetail: Boolean = false
) {
    fun normalized(entryCount: Int): OverlayRotationState =
        if (entryCount <= 0) OverlayRotationState(0, false)
        else copy(visibleIndex = visibleIndex.coerceIn(0, entryCount - 1) % entryCount)

    fun advanceTick(
        visibleSnapshots: List<BalanceSnapshot>,
        contentMode: BalanceContentMode
    ): OverlayRotationState {
        if (visibleSnapshots.isEmpty()) return OverlayRotationState(0, false)
        val safeIndex = visibleIndex.coerceIn(0, visibleSnapshots.lastIndex)
        val current = visibleSnapshots[safeIndex]
        val hasTodayDetail = current.todayUsedAmount != null && current.balanceAmount != null
        return if (contentMode == BalanceContentMode.AUTO_ROTATE) {
            if (!showTodayDetail && hasTodayDetail) {
                OverlayRotationState(visibleIndex = safeIndex, showTodayDetail = true)
            } else {
                OverlayRotationState(
                    visibleIndex = (safeIndex + 1) % visibleSnapshots.size,
                    showTodayDetail = false
                )
            }
        } else {
            OverlayRotationState(
                visibleIndex = (safeIndex + 1) % visibleSnapshots.size,
                showTodayDetail = false
            )
        }
    }

    fun advanceManual(entryCount: Int): OverlayRotationState =
        if (entryCount <= 1) OverlayRotationState(0, false)
        else OverlayRotationState(
            visibleIndex = (visibleIndex.coerceAtLeast(0) + 1) % entryCount,
            showTodayDetail = false
        )
}

data class OverlayRenderModel(
    val entryCount: Int,
    val selectedSnapshot: BalanceSnapshot?,
    val showToday: Boolean,
    val accountQualifier: String,
    val displayTextColorArgb: Int,
    val hasBackgroundPill: Boolean,
    val backgroundColorArgb: Int?,
    val outlineColorArgb: Int?,
    val outlineRadiusDp: Float,
    val iconSizeDp: Int,
    val contentWidthDp: Int,
    val textOverflowMode: OverlayTextOverflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
    val codexOverlayStyle: CodexOverlayStyle = CodexOverlayStyle.TEXT
)

object OverlayDisplayEngine {
    const val WARNING_COLOR_ARGB = 0xFFFFA63D.toInt()
    const val CRITICAL_COLOR_ARGB = 0xFFFF5260.toInt()
    const val ERROR_COLOR_ARGB = 0xFFFF6470.toInt()
    const val TRANSLUCENT_PILL_BG_ARGB = 0x9E000000.toInt()
    private const val MAX_ACCOUNT_TAG_CHARS = 4

    fun truncateCodePoints(raw: String, maxCodePoints: Int = MAX_ACCOUNT_TAG_CHARS): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || maxCodePoints <= 0) return ""
        var index = 0
        var count = 0
        while (index < trimmed.length && count < maxCodePoints) {
            index += Character.charCount(trimmed.codePointAt(index))
            count++
        }
        return trimmed.substring(0, index)
    }

    fun selectVisible(
        snapshots: List<BalanceSnapshot>,
        config: OverlayDisplayConfig
    ): List<BalanceSnapshot> = when (config.mode) {
        ProviderDisplayMode.AUTO_CONFIGURED -> snapshots
        ProviderDisplayMode.CUSTOM_GROUP -> snapshots.filter { it.provider in config.providerGroup }
        else -> {
            val targetProvider = config.mode.provider
            if (targetProvider == null) snapshots
            else snapshots.filter { it.provider == targetProvider }.ifEmpty { snapshots }
        }
    }

    fun buildRenderModel(
        snapshots: List<BalanceSnapshot>,
        config: OverlayDisplayConfig,
        rotation: OverlayRotationState,
        isNightMode: Boolean
    ): OverlayRenderModel {
        val visible = selectVisible(snapshots, config)
        val count = visible.size
        val normalized = rotation.normalized(count)
        val snapshot = visible.getOrNull(normalized.visibleIndex)
        val visualStyle = config.visualStyle

        val normalTextColorArgb = if (visualStyle == StatusBarVisualStyle.ADAPTIVE_TEXT) {
            StatusBarContrast.textColorForNightMode(isNightMode)
        } else {
            config.textColor.argb
        }
        val displayTextColorArgb = when (snapshot?.status) {
            SnapshotStatus.CRITICAL -> CRITICAL_COLOR_ARGB
            SnapshotStatus.WARNING -> WARNING_COLOR_ARGB
            SnapshotStatus.ERROR -> ERROR_COLOR_ARGB
            else -> normalTextColorArgb
        }
        val hasBackgroundPill = visualStyle == StatusBarVisualStyle.TRANSLUCENT_PILL ||
            visualStyle == StatusBarVisualStyle.ADAPTIVE_PILL
        val backgroundColorArgb = when (visualStyle) {
            StatusBarVisualStyle.TRANSLUCENT_PILL -> TRANSLUCENT_PILL_BG_ARGB
            StatusBarVisualStyle.ADAPTIVE_PILL ->
                StatusBarContrast.backgroundColorFor(displayTextColorArgb)
            else -> null
        }
        val outlineColorArgb = when (visualStyle) {
            StatusBarVisualStyle.OUTLINED_TEXT,
            StatusBarVisualStyle.ADAPTIVE_TEXT ->
                StatusBarContrast.outlineColorFor(displayTextColorArgb)
            else -> null
        }
        val outlineRadiusDp = when (visualStyle) {
            StatusBarVisualStyle.OUTLINED_TEXT -> 1.35f
            StatusBarVisualStyle.ADAPTIVE_TEXT -> 1.0f
            else -> 0f
        }
        val sameProviderCount = snapshot?.let { selected ->
            visible.count { it.provider == selected.provider }
        } ?: 0
        val qualifier = resolveAccountQualifier(snapshot = snapshot, sameProviderCount = sameProviderCount)
        val showToday = config.contentMode == BalanceContentMode.TODAY_AND_BALANCE ||
            (config.contentMode == BalanceContentMode.AUTO_ROTATE && normalized.showTodayDetail)

        return OverlayRenderModel(
            entryCount = count,
            selectedSnapshot = snapshot,
            showToday = showToday,
            accountQualifier = qualifier,
            displayTextColorArgb = displayTextColorArgb,
            hasBackgroundPill = hasBackgroundPill,
            backgroundColorArgb = backgroundColorArgb,
            outlineColorArgb = outlineColorArgb,
            outlineRadiusDp = outlineRadiusDp,
            iconSizeDp = if (hasBackgroundPill) 13 else 15,
            contentWidthDp = config.contentWidthDp,
            textOverflowMode = config.textOverflowMode,
            codexOverlayStyle = config.codexOverlayStyle
        )
    }

    fun isPlanQuotaSnapshot(snapshot: BalanceSnapshot?): Boolean {
        if (snapshot == null) return false
        val plan = when (val detail = snapshot.detail) {
            is SnapshotDetail.PlanQuota -> detail
            is SnapshotDetail.RateLimited -> {
                if (snapshot.updatedAtEpochMillis > 0L) {
                    unwrapPlanQuota(detail.previousDetail)
                } else {
                    null
                }
            }
            else -> null
        } ?: return false
        return plan.primary != null || plan.secondary != null
    }

    private tailrec fun unwrapPlanQuota(detail: SnapshotDetail?): SnapshotDetail.PlanQuota? =
        when (detail) {
            is SnapshotDetail.PlanQuota -> detail
            is SnapshotDetail.RateLimited -> unwrapPlanQuota(detail.previousDetail)
            else -> null
        }

    private fun resolveAccountQualifier(
        snapshot: BalanceSnapshot?,
        sameProviderCount: Int
    ): String {
        if (snapshot == null || sameProviderCount <= 1) return ""
        return accountQualifierTag(snapshot)
    }

    fun accountQualifierTag(snapshot: BalanceSnapshot): String {
        val rawLabel = snapshot.accountLabel.trim()
        val planHandle = resolvePlanAccountHandle(snapshot.detail)?.trim()
        val source = rawLabel.takeIf { it.isNotBlank() && !isAutoMaskedEmail(it) }
            ?: planHandle?.takeIf { it.isNotBlank() }
            ?: rawLabel.takeIf { it.isNotBlank() }
            ?: snapshot.keySuffix.trim().takeIf { it.isNotBlank() }
            ?: snapshot.provider.displayName
        val candidate = if (source.contains('@') && !isAutoMaskedEmail(source)) {
            source.substringBefore('@').ifBlank { source }
        } else {
            source
        }
        val shortTag = truncateCodePoints(candidate, MAX_ACCOUNT_TAG_CHARS)
        return if (shortTag.isEmpty()) "" else "[$shortTag]"
    }

    private fun isAutoMaskedEmail(raw: String): Boolean = raw.contains("***@")

    private fun resolvePlanAccountHandle(detail: SnapshotDetail): String? = when (detail) {
        is SnapshotDetail.PlanQuota -> detail.accountHandle
        is SnapshotDetail.RateLimited -> detail.previousDetail?.let(::resolvePlanAccountHandle)
        else -> null
    }
}
