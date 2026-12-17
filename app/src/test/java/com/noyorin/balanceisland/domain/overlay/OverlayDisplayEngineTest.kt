package com.noyorin.balanceisland.domain.overlay

import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.CredentialSummary
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.display.ProviderDisplayMode
import com.noyorin.balanceisland.display.StatusBarContrast
import com.noyorin.balanceisland.display.StatusBarTextColor
import com.noyorin.balanceisland.display.StatusBarVisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayDisplayEngineTest {
    private val dsMain = BalanceSnapshot(
        provider = Provider.DEEPSEEK,
        credentialId = "ds1",
        accountLabel = "",
        keySuffix = "1111",
        detail = SnapshotDetail.Balance(),
        balanceAmount = 25.0,
        currencyCode = "CNY",
        isManualBalance = false,
        status = SnapshotStatus.OK,
        updatedAtEpochMillis = 100L,
        todayUsedAmount = 2.5,
        todayUsageIsEstimated = true
    )
    private val dsAlt = dsMain.copy(credentialId = "ds2", keySuffix = "2222", status = SnapshotStatus.WARNING)
    private val codex = BalanceSnapshot(
        provider = Provider.CHATGPT_CODEX,
        credentialId = "codex1",
        accountLabel = "Work",
        keySuffix = "9999",
        detail = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(80, 2000L, 18000L),
            secondary = null
        ),
        balanceAmount = null,
        currencyCode = "",
        isManualBalance = false,
        status = SnapshotStatus.CRITICAL,
        updatedAtEpochMillis = 100L
    )

    @Test
    fun handlesEmptySnapshotsAndCustomWidths() {
        val config = OverlayDisplayConfig(contentWidthDp = 72)
        val model = OverlayDisplayEngine.buildRenderModel(
            snapshots = emptyList(),
            config = config,
            rotation = OverlayRotationState(visibleIndex = 3),
            isNightMode = false
        )
        assertEquals(0, model.entryCount)
        assertNull(model.selectedSnapshot)
        assertEquals(72, model.contentWidthDp)
    }

    @Test
    fun showsQualifiersForMultiKeyOrLabeledAccountsAndFiltersModes() {
        val all = listOf(dsMain, dsAlt, codex)
        val multiDs = OverlayDisplayEngine.buildRenderModel(
            snapshots = all,
            config = OverlayDisplayConfig(mode = ProviderDisplayMode.AUTO_CONFIGURED),
            rotation = OverlayRotationState(visibleIndex = 0),
            isNightMode = false
        )
        assertEquals("[1111]", multiDs.accountQualifier)
        assertEquals("1111", dsMain.accountDisplayLabel)
        assertFalse(dsMain.accountDisplayLabel.contains("•"))
        assertFalse(dsMain.accountDisplayLabel.contains("*"))
        assertEquals(3, multiDs.entryCount)

        // Single account of a provider omits prefix even with label or handle in both overflow modes.
        val singleCodexAdaptive = OverlayDisplayEngine.buildRenderModel(
            snapshots = listOf(codex),
            config = OverlayDisplayConfig(textOverflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE),
            rotation = OverlayRotationState(visibleIndex = 0),
            isNightMode = false
        )
        val singleCodexInfinite = OverlayDisplayEngine.buildRenderModel(
            snapshots = listOf(codex),
            config = OverlayDisplayConfig(textOverflowMode = OverlayTextOverflowMode.INFINITE_MARQUEE),
            rotation = OverlayRotationState(visibleIndex = 0),
            isNightMode = false
        )
        assertEquals("", singleCodexAdaptive.accountQualifier)
        assertEquals("", singleCodexInfinite.accountQualifier)
        assertEquals(OverlayTextOverflowMode.INFINITE_MARQUEE, singleCodexInfinite.textOverflowMode)

        val pinnedCodex = OverlayDisplayEngine.selectVisible(
            all,
            OverlayDisplayConfig(mode = ProviderDisplayMode.PIN_CHATGPT_CODEX)
        )
        assertEquals(listOf(codex), pinnedCodex)

        val customGroup = OverlayDisplayEngine.selectVisible(
            all,
            OverlayDisplayConfig(
                mode = ProviderDisplayMode.CUSTOM_GROUP,
                providerGroup = setOf(Provider.CHATGPT_CODEX)
            )
        )
        assertEquals(listOf(codex), customGroup)
    }

    @Test
    fun autoRotateFlipsTodayDetailOnlyWhenAvailableAndSkipsForPlanQuota() {
        val list = listOf(dsMain, codex)
        var rot = OverlayRotationState(0, false)

        // dsMain has todayUsedAmount -> first tick flips showTodayDetail to true on index 0
        rot = rot.advanceTick(list, BalanceContentMode.AUTO_ROTATE)
        assertEquals(OverlayRotationState(visibleIndex = 0, showTodayDetail = true), rot)

        // second tick advances to index 1 (codex) with showTodayDetail = false
        rot = rot.advanceTick(list, BalanceContentMode.AUTO_ROTATE)
        assertEquals(OverlayRotationState(visibleIndex = 1, showTodayDetail = false), rot)

        // codex has no todayUsedAmount -> next tick immediately moves back to index 0!
        rot = rot.advanceTick(list, BalanceContentMode.AUTO_ROTATE)
        assertEquals(OverlayRotationState(visibleIndex = 0, showTodayDetail = false), rot)
    }

    @Test
    fun appliesAdaptiveContrastAndStatusColorOverrides() {
        val adaptiveNight = OverlayDisplayEngine.buildRenderModel(
            snapshots = listOf(dsMain),
            config = OverlayDisplayConfig(
                visualStyle = StatusBarVisualStyle.ADAPTIVE_TEXT,
                textColor = StatusBarTextColor.CORAL,
                contentWidthDp = 320
            ),
            rotation = OverlayRotationState(0, false),
            isNightMode = true
        )
        assertEquals(StatusBarContrast.textColorForNightMode(true), adaptiveNight.displayTextColorArgb)
        assertFalse(adaptiveNight.hasBackgroundPill)
        assertEquals(320, adaptiveNight.contentWidthDp)

        val criticalModel = OverlayDisplayEngine.buildRenderModel(
            snapshots = listOf(codex),
            config = OverlayDisplayConfig(visualStyle = StatusBarVisualStyle.ADAPTIVE_PILL),
            rotation = OverlayRotationState(0, false),
            isNightMode = false
        )
        assertEquals(OverlayDisplayEngine.CRITICAL_COLOR_ARGB, criticalModel.displayTextColorArgb)
        assertTrue(criticalModel.hasBackgroundPill)
    }

    @Test
    fun credentialSummaryDisplayLabelShowsLastFourWithoutMaskingDots() {
        val unlabeled = CredentialSummary(
            id = "c1",
            provider = Provider.DEEPSEEK,
            label = "",
            keySuffix = "7f89"
        )
        assertEquals("7f89", unlabeled.displayLabel)
        assertFalse(unlabeled.displayLabel.contains("•"))
        assertFalse(unlabeled.displayLabel.contains("*"))

        val labeled = unlabeled.copy(label = "Prod")
        assertEquals("Prod", labeled.displayLabel)
    }

    @Test
    fun multiCodexQualifierPrefersCustomRemarkThenHandleThenEmailAndCapsAtFourChars() {
        val maskedEmailWithHandle = codex.copy(
            credentialId = "c1",
            accountLabel = "no***@gmail.com",
            detail = SnapshotDetail.PlanQuota(
                planType = "plus",
                primary = QuotaWindow(80, 2000L, 18000L),
                secondary = null,
                accountHandle = "NoyorinDev"
            )
        )
        val chineseRemark = codex.copy(
            credentialId = "c2",
            accountLabel = "主力测试账号",
            detail = SnapshotDetail.PlanQuota(
                planType = "pro",
                primary = QuotaWindow(90, 2000L, 18000L),
                secondary = null,
                accountHandle = "Ignored"
            )
        )
        val emailFallbackOnly = codex.copy(
            credentialId = "c3",
            accountLabel = "",
            keySuffix = "8888",
            detail = SnapshotDetail.PlanQuota(
                planType = "plus",
                primary = QuotaWindow(70, 2000L, 18000L),
                secondary = null,
                accountHandle = "alice@example.com"
            )
        )

        val visible = listOf(maskedEmailWithHandle, chineseRemark, emailFallbackOnly)
        assertEquals(
            "[Noyo]",
            OverlayDisplayEngine.buildRenderModel(
                snapshots = visible,
                config = OverlayDisplayConfig(),
                rotation = OverlayRotationState(visibleIndex = 0),
                isNightMode = false
            ).accountQualifier
        )
        assertEquals(
            "[主力测试]",
            OverlayDisplayEngine.buildRenderModel(
                snapshots = visible,
                config = OverlayDisplayConfig(),
                rotation = OverlayRotationState(visibleIndex = 1),
                isNightMode = false
            ).accountQualifier
        )
        assertEquals(
            "[alic]",
            OverlayDisplayEngine.buildRenderModel(
                snapshots = visible,
                config = OverlayDisplayConfig(textOverflowMode = OverlayTextOverflowMode.INFINITE_MARQUEE),
                rotation = OverlayRotationState(visibleIndex = 2),
                isNightMode = false
            ).accountQualifier
        )
        assertEquals("开发测试", OverlayDisplayEngine.truncateCodePoints("开发测试账号", 4))
        assertEquals("Alic", OverlayDisplayEngine.truncateCodePoints("AliceSmith", 4))
    }

    @Test
    fun identifiesPlanQuotaSnapshotsAndPropagatesCodexOverlayStyle() {
        assertTrue(OverlayDisplayEngine.isPlanQuotaSnapshot(codex))
        assertTrue(
            OverlayDisplayEngine.isPlanQuotaSnapshot(
                codex.copy(
                    detail = SnapshotDetail.RateLimited(
                        retryAtEpochMillis = 9_999L,
                        previousDetail = codex.detail
                    )
                )
            )
        )
        assertFalse(OverlayDisplayEngine.isPlanQuotaSnapshot(dsMain))
        assertFalse(
            OverlayDisplayEngine.isPlanQuotaSnapshot(
                codex.copy(detail = SnapshotDetail.AuthExpired("expired"))
            )
        )
        assertFalse(
            OverlayDisplayEngine.isPlanQuotaSnapshot(
                codex.copy(detail = SnapshotDetail.Error(SnapshotErrorKind.NETWORK))
            )
        )
        assertFalse(
            OverlayDisplayEngine.isPlanQuotaSnapshot(
                codex.copy(detail = SnapshotDetail.PlanQuota("plus", null, null))
            )
        )

        val gaugeModel = OverlayDisplayEngine.buildRenderModel(
            snapshots = listOf(codex),
            config = OverlayDisplayConfig(codexOverlayStyle = CodexOverlayStyle.GAUGE_ICON),
            rotation = OverlayRotationState(0, false),
            isNightMode = false
        )
        assertEquals(CodexOverlayStyle.GAUGE_ICON, gaugeModel.codexOverlayStyle)
    }
}
