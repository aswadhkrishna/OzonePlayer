/*
 * Ozone Player (2026)
 * ArchiveTune (2026) | Original work by © Rukamori
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.musicrecognition

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import moe.rukamori.archivetune.R

class AudioCaptureProjectionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        readyLatch?.complete(Unit)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        readyLatch?.complete(Unit)
        readyLatch = null
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel =
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.music_recognition_capture_channel),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        setShowBadge(false)
                    }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.headphones)
            .setContentTitle(getString(R.string.music_recognition))
            .setContentText(getString(R.string.music_recognition_capturing_device_audio))
            .setOngoing(true)
            .setSilent(true)
            .build()

    companion object {
        private const val CHANNEL_ID = "ozone_recognition_audio_capture"
        private const val NOTIFICATION_ID = 4092

        @Volatile
        private var readyLatch: CompletableDeferred<Unit>? = null

        suspend fun startAndAwaitReady(context: Context) {
            val latch = CompletableDeferred<Unit>()
            readyLatch = latch
            val intent = Intent(context, AudioCaptureProjectionService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            withTimeoutOrNull(3_000L) {
                latch.await()
            }
        }

        fun stop(context: Context) {
            readyLatch?.complete(Unit)
            readyLatch = null
            runCatching {
                context.stopService(Intent(context, AudioCaptureProjectionService::class.java))
            }
        }
    }
}
