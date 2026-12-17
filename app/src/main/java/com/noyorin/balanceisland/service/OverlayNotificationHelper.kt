package com.noyorin.balanceisland.service

import android.Manifest
import android.app.Notification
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
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.ui.MainActivity

class OverlayNotificationHelper(private val context: Context) {
    private val strings get() = AppLanguagePreferences.wrap(context)
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    fun createRunningChannel() {
        notificationManager.createNotificationChannel(
            NotificationChannel(
                RUNNING_CHANNEL_ID,
                strings.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
        runCatching {
            notificationManager.deleteNotificationChannel(LEGACY_ICON_CHANNEL_ID)
        }
    }

    fun buildForegroundNotification(
        config: OverlayDisplayConfig,
        visibleSnapshots: List<BalanceSnapshot> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): Notification {
        val localized = strings
        val providerCounts = visibleSnapshots.groupingBy { it.provider }.eachCount()
        val summaryLines = visibleSnapshots.map { snapshot ->
            val hasMulti = (providerCounts[snapshot.provider] ?: 0) > 1
            val tag = if (hasMulti) {
                OverlayDisplayEngine.accountQualifierTag(snapshot)
            } else {
                ""
            }
            val tagPrefix = if (tag.isNotEmpty()) " $tag" else ""
            val compact = DisplayTextFormatter.compact(
                context = localized,
                snapshot = snapshot,
                showToday = false,
                nowMillis = nowMillis,
                overflowMode = OverlayTextOverflowMode.INFINITE_MARQUEE,
                hasAccountQualifier = tag.isNotEmpty()
            )
            "${snapshot.provider.displayName}$tagPrefix · $compact"
        }

        val contentTitle = if (summaryLines.isNotEmpty()) {
            if (summaryLines.size > 1) {
                "${summaryLines.first()} (+${summaryLines.size - 1})"
            } else {
                summaryLines.first()
            }
        } else {
            localized.getString(R.string.notification_title)
        }
        val contentText = if (summaryLines.size > 1) {
            summaryLines[1]
        } else {
            localized.getString(R.string.notification_refresh_interval, config.refreshIntervalMinutes)
        }

        val builder = NotificationCompat.Builder(context, RUNNING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java)
                        .putExtra(IslandOverlayService.EXTRA_RESTORE_OVERLAY, true)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(
                0,
                localized.getString(R.string.notification_refresh),
                PendingIntent.getService(
                    context,
                    REFRESH_ACTION_REQUEST_CODE,
                    Intent(context, IslandOverlayService::class.java)
                        .setAction(IslandOverlayService.ACTION_REFRESH),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(
                0,
                localized.getString(R.string.notification_stop),
                PendingIntent.getService(
                    context,
                    STOP_ACTION_REQUEST_CODE,
                    Intent(context, IslandOverlayService::class.java)
                        .setAction(IslandOverlayService.ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

        if (summaryLines.size > 1) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(summaryLines.joinToString("\n")))
        }
        return builder.build()
    }

    fun updateRunningNotification(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        runCatching {
            notificationManager.notify(RUNNING_NOTIFICATION_ID, notification)
        }
    }

    fun notifySilentChanges(changes: List<BalanceChangeItem>) {
        if (changes.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        createChangeChannel()

        val summary = changes.joinToString("\n") { change ->
            "${change.providerName} · ${change.accountLabel} " +
                "${change.previousDisplay} → ${change.currentDisplay}"
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            CHANGE_NOTIFICATION_REQUEST_CODE,
            Intent(context, MainActivity::class.java)
                .putExtra(IslandOverlayService.EXTRA_RESTORE_OVERLAY, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            notifications.notify(
                CHANGE_NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANGE_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_launcher)
                    .setContentTitle(strings.getString(R.string.change_notification_title))
                    .setContentText(strings.getString(R.string.change_notification_text, summary))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                    .setContentIntent(contentIntent)
                    .setAutoCancel(true)
                    .setSilent(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .build()
            )
        } catch (_: SecurityException) {
            // Permission may be revoked between check and notify().
        }
    }

    private fun createChangeChannel() {
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANGE_CHANNEL_ID,
                strings.getString(R.string.change_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
    }

    companion object {
        private const val RUNNING_CHANNEL_ID = "balance_island_running"
        private const val LEGACY_ICON_CHANNEL_ID = "balance_overlay_status_icon"
        private const val CHANGE_CHANNEL_ID = "balance_island_change"
        const val RUNNING_NOTIFICATION_ID = 1001
        private const val CHANGE_NOTIFICATION_ID = 1002
        private const val STOP_ACTION_REQUEST_CODE = 1
        private const val REFRESH_ACTION_REQUEST_CODE = 2
        private const val CHANGE_NOTIFICATION_REQUEST_CODE = 1002
    }
}
