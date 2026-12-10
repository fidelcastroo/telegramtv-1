package com.telegramplus.service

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
import androidx.core.content.ContextCompat
import com.telegramplus.MainActivity
import com.telegramplus.R
import com.telegramplus.TelegramTvApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class StreamProxyForegroundService : Service() {

    companion object {
        const val ACTION_START_PROXY = "com.telegramplus.action.START_STREAM_PROXY"
        const val ACTION_STOP_PROXY = "com.telegramplus.action.STOP_STREAM_PROXY"
        const val EXTRA_FILE_NAME = "extra_proxy_file_name"

        private const val CHANNEL_ID = "telegram_tv_stream_proxy_channel"
        private const val NOTIFICATION_ID = 4205
        private const val IDLE_TIMEOUT_MS = 30L * 60L * 1000L

        fun start(context: Context, fileName: String) {
            val intent = Intent(context, StreamProxyForegroundService::class.java).apply {
                action = ACTION_START_PROXY
                putExtra(EXTRA_FILE_NAME, fileName)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, StreamProxyForegroundService::class.java).apply {
                action = ACTION_STOP_PROXY
            }
            runCatching { context.startService(intent) }
        }
    }

    private val app by lazy { application as TelegramTvApplication }
    private val proxyServer by lazy { app.container.streamProxyServer }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var idleWatchdogJob: Job? = null
    private var currentFileName: String = "Video"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_PROXY) {
            proxyServer.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val name = intent?.getStringExtra(EXTRA_FILE_NAME)
        if (!name.isNullOrBlank()) {
            currentFileName = name
        }

        proxyServer.ensureStarted()
        startForegroundSafe(buildNotification(currentFileName))
        startIdleWatchdog()
        return START_NOT_STICKY
    }

    private fun startIdleWatchdog() {
        idleWatchdogJob?.cancel()
        idleWatchdogJob = serviceScope.launch {
            while (isActive) {
                delay(60_000L)
                if (!proxyServer.isRunning || proxyServer.idleMillis() >= IDLE_TIMEOUT_MS) {
                    proxyServer.stop()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }
            }
        }
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Harici Oynatıcı Akış Köprüsü",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "VLC / MX Player gibi harici oynatıcılar için yerel akış köprüsünü canlı tutar"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(fileName: String): Notification {
        val openPending = PendingIntent.getActivity(
            this,
            40,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this,
            41,
            Intent(this, StreamProxyForegroundService::class.java).apply {
                action = ACTION_STOP_PROXY
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_turbo)
            .setContentTitle("Harici oynatıcı yayını aktif")
            .setContentText("$fileName • Durdurmak için dokunun")
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Durdur", stopPending)
            .build()
    }

    override fun onDestroy() {
        idleWatchdogJob?.cancel()
        proxyServer.stop()
        serviceScope.cancel()
        super.onDestroy()
    }
}
