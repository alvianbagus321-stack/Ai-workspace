package com.example.device

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CompletableDeferred

/**
 * Android 14+ (API 34+) compliant MediaProjection foreground service.
 * Displays a visible ongoing indicator whenever a user-authorized screen capture session is active
 * and supports immediate one-tap stop from the notification shade.
 */
class NexaCaptureForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "nexa_screen_capture_channel"
        const val NOTIFICATION_ID = 4101
        const val ACTION_START = "com.example.action.START_CAPTURE_SERVICE"
        const val ACTION_STOP = "com.example.action.STOP_CAPTURE_SERVICE"

        @Volatile
        private var foregroundReadySignal: CompletableDeferred<Unit>? = null

        fun prepareStartSignal(): CompletableDeferred<Unit> {
            val deferred = CompletableDeferred<Unit>()
            foregroundReadySignal = deferred
            return deferred
        }

        fun createStartIntent(context: Context): Intent =
            Intent(context, NexaCaptureForegroundService::class.java).setAction(ACTION_START)

        fun createStopIntent(context: Context): Intent =
            Intent(context, NexaCaptureForegroundService::class.java).setAction(ACTION_STOP)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ScreenCaptureController.stopActiveCaptureSession(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureNotificationChannel()
        val notification = buildOngoingNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundReadySignal?.complete(Unit)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_capture),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.notification_channel_capture_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildOngoingNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            createStopIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Nexa Screen Capture Active")
            .setContentText("User-authorized screenshot session is active. Tap Stop to end immediately.")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop Capture", stopIntent)
            .build()
    }
}
