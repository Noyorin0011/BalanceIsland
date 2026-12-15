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
import androidx.core.content.edit
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.plan.PlanResetEvent
import com.noyorin.balanceisland.domain.plan.PlanWindowKind
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.ui.MainActivity

class PlanResetNotifier(
    context: Context,
    private val settingsStore: AccountSettingsStore
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val strings get() = AppLanguagePreferences.wrap(appContext)

    fun notifyIfEnabled(
        credentialId: String,
        accountDisplayLabel: String,
        events: List<PlanResetEvent>
    ) {
        if (events.isEmpty()) return
        if (!settingsStore.get(credentialId).planResetAlertEnabled) return

        val unseen = events.filter { event ->
            val key = lastNotifiedKey(credentialId, event.kind)
            prefs.getLong(key, 0L) < event.resetAtSeconds
        }
        if (unseen.isEmpty()) return

        prefs.edit {
            unseen.forEach { event ->
                putLong(lastNotifiedKey(credentialId, event.kind), event.resetAtSeconds)
            }
        }

        if (!canNotify()) return
        createChannel()

        val content = unseen.joinToString(strings.getString(R.string.list_separator)) { event ->
            val window = DisplayTextFormatter.formatPlanWindowLabel(strings, event.kind)
            event.remainingPercent?.let {
                strings.getString(R.string.plan_reset_notification_window, window, it)
            } ?: strings.getString(R.string.plan_reset_notification_window_unknown, window)
        }
        val title = strings.getString(
            R.string.plan_reset_notification_title_for_account,
            accountDisplayLabel
        )
        val notificationId = (credentialId.hashCode() * 31 + BASE_NOTIFICATION_ID) and Int.MAX_VALUE
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
            )
        } catch (_: SecurityException) {
            // Permission may be revoked between check and notify().
        }
    }

    fun remove(credentialId: String) {
        prefs.edit {
            PlanWindowKind.entries.forEach { kind ->
                remove(lastNotifiedKey(credentialId, kind))
            }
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
                strings.getString(R.string.plan_reset_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = strings.getString(R.string.plan_reset_channel_description)
            }
        )
    }

    private fun lastNotifiedKey(credentialId: String, kind: PlanWindowKind) =
        "last_notified_${credentialId}_${kind.name}"

    companion object {
        private const val PREFS_NAME = "plan_reset_notifications"
        private const val CHANNEL_ID = "plan_reset_alerts"
        private const val BASE_NOTIFICATION_ID = 0x504C414E
    }
}
