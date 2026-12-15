package com.noyorin.balanceisland.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.policy.AlertReason
import com.noyorin.balanceisland.domain.policy.AlertReasonKind
import com.noyorin.balanceisland.domain.policy.AnomalyChange
import com.noyorin.balanceisland.domain.policy.BalanceAlertPolicy
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.ui.MainActivity
import kotlin.math.abs

/** Emits threshold-crossing and fixed-drop balance notifications without exposing API keys. */
class BalanceAlertNotifier(
    context: Context,
    private val settingsStore: AccountSettingsStore,
    private val clock: AppClock = SystemAppClock
) {
    private val appContext = context.applicationContext
    private val strings get() = AppLanguagePreferences.wrap(appContext)

    fun evaluate(snapshot: BalanceSnapshot) {
        val amount = snapshot.balanceAmount ?: return
        if (!amount.isFinite() || snapshot.status == SnapshotStatus.ERROR) return
        val settings = settingsStore.get(snapshot.credentialId)
        if (!settings.alertEnabled) return

        val evaluation = BalanceAlertPolicy.evaluate(
            amount = amount,
            settings = settings,
            previous = settingsStore.getAlertState(snapshot.credentialId),
            nowMillis = clock.nowEpochMillis()
        )
        settingsStore.saveAlertState(snapshot.credentialId, evaluation.nextState)

        if (evaluation.reasons.isNotEmpty() && canNotify()) {
            val summary = evaluation.reasons.joinToString(text(R.string.list_separator)) { reason ->
                formatReason(reason)
            }
            notifyThreshold(snapshot, summary, settings.dropStep)
        }
        evaluation.anomaly?.let { notifyAnomaly(snapshot, it) }
    }

    private fun formatReason(reason: AlertReason): String = when (reason.kind) {
        AlertReasonKind.BELOW_WARNING_LINE ->
            text(R.string.alert_below_line, DisplayTextFormatter.money(reason.value ?: 0.0))
        AlertReasonKind.NEAR_WARNING_LINE -> text(R.string.alert_near_line)
        AlertReasonKind.DROPPED_BY_STEP ->
            text(R.string.alert_dropped, DisplayTextFormatter.money(reason.value ?: 0.0))
    }

    private fun notifyThreshold(snapshot: BalanceSnapshot, reason: String, dropStep: Double) {
        if (!canNotify()) return
        createChannel()

        val title = text(
            R.string.alert_title,
            snapshot.provider.displayName,
            snapshot.accountDisplayLabel
        )
        val primaryText = DisplayTextFormatter.primary(appContext, snapshot, clock.nowEpochMillis())
        val content = text(R.string.alert_content, primaryText, reason)
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            snapshot.credentialId.hashCode(),
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val bucket = ((snapshot.balanceAmount ?: 0.0) / dropStep).toInt()
        val notificationId = abs(snapshot.credentialId.hashCode() * 31 + bucket)
        try {
            NotificationManagerCompat.from(appContext).notify(
                notificationId,
                NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(content)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(content))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()
            )
        } catch (_: SecurityException) {
            // Permission may be revoked between check and notify().
        }
    }

    private fun notifyAnomaly(snapshot: BalanceSnapshot, change: AnomalyChange) {
        if (!canNotify()) return
        val currentAmount = snapshot.balanceAmount ?: return
        createChannel()
        val title = text(
            R.string.anomaly_title,
            snapshot.provider.displayName,
            snapshot.accountDisplayLabel
        )
        val content = text(
            R.string.anomaly_content,
            DisplayTextFormatter.currencyAmount(snapshot.currencyCode, change.previousAmount),
            signedAmount(snapshot.currencyCode, change.delta),
            DisplayTextFormatter.currencyAmount(snapshot.currencyCode, currentAmount)
        )
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            snapshot.credentialId.hashCode(),
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notificationId = (snapshot.credentialId.hashCode() * 31 + ANOMALY_SALT) and Int.MAX_VALUE
        try {
            NotificationManagerCompat.from(appContext).notify(
                notificationId,
                NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(content)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(content))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()
            )
        } catch (_: SecurityException) {
            // Permission may be revoked between check and notify().
        }
    }

    private fun canNotify(): Boolean {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return manager.areNotificationsEnabled()
    }

    private fun createChannel() {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                text(R.string.alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = text(R.string.alert_channel_description)
            }
        )
    }

    private fun signedAmount(currencyCode: String, value: Double): String =
        (if (value >= 0.0) "+" else "-") +
            DisplayTextFormatter.currencyAmount(currencyCode, abs(value))

    private fun text(id: Int, vararg args: Any): String = strings.getString(id, *args)

    companion object {
        private const val CHANNEL_ID = "balance_threshold_alerts"
        private const val ANOMALY_SALT = 0x41A7
    }
}
