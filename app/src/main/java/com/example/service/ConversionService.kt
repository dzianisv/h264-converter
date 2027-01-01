package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service that keeps a conversion running while the app
 * is in the background (WL-14, v0.2.6).
 *
 * EVERY queue run starts this service — since v0.4.11 it is core,
 * not the Pro perk it was from v0.2.6 to v0.4.10: the owner's
 * 2027-01-01 report (a long free VidStab conversion the system
 * could kill in the background, with no notification at all)
 * ended the Pro gating. The service shows a low-priority ongoing
 * notification with the conversion's live progress bar and stops
 * itself when the queue run ends.
 *
 * The service STARTS without POST_NOTIFICATIONS (foreground
 * services are exempt), but on Android 13+ the notification is
 * only visible once the user grants it — MainActivity requests
 * it when a conversion starts (v0.4.11). Without the grant the
 * service still runs; Android lists it in the foreground-service
 * task manager instead of the drawer.
 */
class ConversionService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // WL-51 diagnostic logging (runs 47038118116, 47046136816):
        // onStartCommand ran and the 3-arg startForeground(id,
        // notification, DATA_SYNC) RETURNED without throwing, yet
        // the system logged "does not have any types" during the
        // call and activeNotifications stayed 0 — the type never
        // registered and no notification ever appeared. The 2-arg
        // form below lets the framework apply the manifest type
        // (dataSync, declared on the service) instead; the
        // areNotificationsEnabled / importance lines say whether
        // the notification path itself is suppressed on the device.
        Log.i(TAG, "onStartCommand action=${intent?.action} startId=$startId")
        when (intent?.action) {
            ACTION_START -> {
                createChannel()
                val manager = getSystemService(NotificationManager::class.java)
                val channel = manager?.getNotificationChannel(CHANNEL_ID)
                Log.i(TAG, "channel exists=${channel != null} importance=${channel?.importance} notificationsEnabled=${manager?.areNotificationsEnabled()}")
                val text = intent.getStringExtra(EXTRA_TEXT) ?: "Converting…"
                try {
                    @Suppress("DEPRECATION")
                    startForeground(NOTIFICATION_ID, buildNotification(text, intent))
                    Log.i(TAG, "startForeground returned; activeNotifications=${manager?.activeNotifications?.size} channelVisible=${manager?.activeNotifications?.any { it.notification.channelId == CHANNEL_ID }}")
                } catch (t: Throwable) {
                    Log.e(TAG, "startForeground threw", t)
                }
            }
            ACTION_UPDATE -> {
                val text = intent?.getStringExtra(EXTRA_TEXT) ?: return START_NOT_STICKY
                val manager = getSystemService(NotificationManager::class.java)
                manager?.notify(NOTIFICATION_ID, buildNotification(text, intent))
                Log.i(TAG, "ACTION_UPDATE notified; activeNotifications=${manager?.activeNotifications?.size}")
            }
            ACTION_STOP -> {
                Log.i(TAG, "ACTION_STOP")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Conversions",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = "Conversion progress while the app is in the background" },
            )
        }
    }

    /**
     * The ongoing conversion notification, WITH a progress bar
     * (v0.2.12 — before this the notification was text-only and
     * the owner reported the missing bar). Determinate when the
     * encoder reports a percent ([EXTRA_PERCENT] ≥ 0), otherwise
     * indeterminate — never a fake 0%.
     */
    internal fun buildNotification(text: String, intent: Intent?): Notification {
        val percent = intent?.getIntExtra(EXTRA_PERCENT, -1) ?: -1
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ReVid")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (percent in 0..100) {
            builder.setProgress(100, percent, false)
        } else {
            builder.setProgress(100, 0, true)
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "ConversionService"
        private const val CHANNEL_ID = "convert264_conversions"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_START = "com.example.action.CONVERSION_START"
        private const val ACTION_UPDATE = "com.example.action.CONVERSION_UPDATE"
        private const val ACTION_STOP = "com.example.action.CONVERSION_STOP"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PERCENT = "percent"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, ConversionService::class.java).setAction(ACTION_START),
            )
        }

        /** [percent] null = progress not reported yet (indeterminate bar). */
        fun update(context: Context, text: String, percent: Int? = null) {
            context.startService(
                Intent(context, ConversionService::class.java)
                    .setAction(ACTION_UPDATE)
                    .putExtra(EXTRA_TEXT, text)
                    .putExtra(EXTRA_PERCENT, percent ?: -1),
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ConversionService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
