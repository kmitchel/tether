package com.kmitchel.tether.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.kmitchel.tether.MainActivity
import com.kmitchel.tether.R

/**
 * Foreground service keeping SSH sessions alive in the background with optional WakeLock.
 */
class SshSessionService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): SshSessionService = this@SshSessionService
    }

    private val binder = LocalBinder()
    private var wakeLock: PowerManager.WakeLock? = null
    private var activeSessionsCount: Int = 0
    var onDisconnectAllRequested: (() -> Unit)? = null

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT_ALL) {
            onDisconnectAllRequested?.invoke()
            updateActiveCount(0, holdWakeLock = false)
            return START_NOT_STICKY
        }
        val count = intent?.getIntExtra(EXTRA_SESSION_COUNT, activeSessionsCount) ?: activeSessionsCount
        val holdWakeLock = intent?.getBooleanExtra(EXTRA_WAKE_LOCK, false) ?: false
        updateActiveCount(count, holdWakeLock)
        return START_STICKY
    }

    fun updateActiveCount(count: Int, holdWakeLock: Boolean) {
        activeSessionsCount = count
        if (count <= 0) {
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        if (holdWakeLock) acquireWakeLock() else releaseWakeLock()
        startForeground(NOTIFICATION_ID, buildNotification(count))
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tether:ssh_session").apply {
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Active SSH Sessions",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Keeps open Tether SSH connections alive"
                },
            )
        }
    }

    private fun buildNotification(count: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SshSessionService::class.java).apply { action = ACTION_DISCONNECT_ALL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val label = if (count == 1) "1 active SSH session" else "$count active SSH sessions"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Tether")
            .setContentText(label)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect All", disconnectIntent)
            .build()
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "tether_ssh_sessions"
        const val NOTIFICATION_ID = 1001
        const val ACTION_DISCONNECT_ALL = "com.kmitchel.tether.DISCONNECT_ALL"
        const val EXTRA_SESSION_COUNT = "session_count"
        const val EXTRA_WAKE_LOCK = "wake_lock"

        fun sync(context: Context, activeCount: Int, holdWakeLock: Boolean) {
            val intent = Intent(context, SshSessionService::class.java).apply {
                putExtra(EXTRA_SESSION_COUNT, activeCount)
                putExtra(EXTRA_WAKE_LOCK, holdWakeLock)
            }
            if (activeCount > 0) {
                context.startForegroundService(intent)
            } else {
                context.stopService(intent)
            }
        }
    }
}
