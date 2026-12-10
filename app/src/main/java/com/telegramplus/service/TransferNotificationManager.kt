package com.telegramplus.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.telegramplus.MainActivity
import com.telegramplus.R
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.engine.GlobalTransferTelemetry
import com.telegramplus.util.Formatters

class TransferNotificationManager(private val context: Context) {

    companion object {
        const val CHANNEL_PROGRESS_ID = "telegram_tv_transfer_progress"
        const val CHANNEL_DONE_ID = "telegram_tv_transfer_completed"
        const val FOREGROUND_NOTIFICATION_ID = 4101
    }

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }

            val doneChannel = NotificationChannel(
                CHANNEL_DONE_ID,
                context.getString(R.string.notification_completed_title),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Tamamlanan yükleme ve indirme bildirimleri"
            }

            notificationManager.createNotificationChannel(progressChannel)
            notificationManager.createNotificationChannel(doneChannel)
        }
    }

    fun buildForegroundNotification(
        telemetry: GlobalTransferTelemetry,
        primaryFileName: String?,
        pendingCount: Int
    ): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TRANSFERS, true)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pausePending = PendingIntent.getService(
            context,
            10,
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_PAUSE_ALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelPending = PendingIntent.getService(
            context,
            11,
            Intent(context, TransferForegroundService::class.java).apply {
                action = TransferForegroundService.ACTION_CANCEL_ALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val activeList = telemetry.activeTasks.values.toList()
        val totalBytes = activeList.sumOf { it.totalBytes }
        val transferredBytes = activeList.sumOf { it.transferredBytes }
        val progressPercent = if (totalBytes > 0L) {
            ((transferredBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }

        val speedParts = buildList {
            if (telemetry.activeUploadCount > 0) {
                add("↑ ${Formatters.formatSpeedMBps(telemetry.totalUploadBytesPerSec)}")
            }
            if (telemetry.activeDownloadCount > 0) {
                add("↓ ${Formatters.formatSpeedMBps(telemetry.totalDownloadBytesPerSec)}")
            }
        }
        val totalSpeed = telemetry.totalUploadBytesPerSec + telemetry.totalDownloadBytesPerSec
        val etaStr = Formatters.formatEta((totalBytes - transferredBytes).coerceAtLeast(0L), totalSpeed)

        val title = when {
            activeList.size == 1 -> {
                val single = activeList.first()
                val dir = if (single.direction == TransferDirection.UPLOAD) "Yükleniyor" else "İndiriliyor"
                "$dir • ${primaryFileName ?: "Telegram TV"} (${progressPercent}%)"
            }
            activeList.size > 1 -> "Telegram TV • ${activeList.size} aktif aktarım (${progressPercent}%)"
            else -> "Telegram TV • Aktarım hazırlanıyor..."
        }

        val detail = buildString {
            if (speedParts.isNotEmpty()) {
                append(speedParts.joinToString("  |  "))
                append(" • Kalan: ")
                append(etaStr)
            } else {
                append("Bağlantı kuruluyor...")
            }
            if (pendingCount > activeList.size) {
                append(" • Kuyrukta +${pendingCount - activeList.size}")
            }
        }

        return NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.drawable.ic_notification_turbo)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(contentPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, progressPercent, totalBytes <= 0L)
            .addAction(0, context.getString(R.string.action_pause), pausePending)
            .addAction(0, context.getString(R.string.action_cancel), cancelPending)
            .build()
    }

    fun updateForegroundNotification(
        telemetry: GlobalTransferTelemetry,
        primaryFileName: String?,
        pendingCount: Int
    ) {
        runCatching {
            notificationManager.notify(
                FOREGROUND_NOTIFICATION_ID,
                buildForegroundNotification(telemetry, primaryFileName, pendingCount)
            )
        }
    }

    fun showCompletedSummary(completedUploads: Int, completedDownloads: Int) {
        val parts = buildList {
            if (completedUploads > 0) add("$completedUploads dosya TG TV+ bulutuna yüklendi")
            if (completedDownloads > 0) add("$completedDownloads dosya TelegramTV klasörüne indirildi")
        }
        if (parts.isEmpty()) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TRANSFERS, true)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            2,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DONE_ID)
            .setSmallIcon(R.drawable.ic_notification_turbo)
            .setContentTitle(context.getString(R.string.notification_completed_title))
            .setContentText(parts.joinToString(" • "))
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .build()

        runCatching {
            notificationManager.notify((System.currentTimeMillis() % 100000).toInt() + 5000, notification)
        }
    }
}
