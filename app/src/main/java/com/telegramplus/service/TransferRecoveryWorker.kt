package com.telegramplus.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.telegramplus.TelegramTvApplication

class TransferRecoveryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TelegramTvApplication ?: return Result.success()
        val dao = app.container.database.transferTaskDao()
        dao.resetInterruptedToPending()
        val pendingCount = dao.countActiveTasks()
        if (pendingCount > 0) {
            runCatching { TransferForegroundService.startQueue(applicationContext) }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "telegram_tv_transfer_recovery"

        fun scheduleImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<TransferRecoveryWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
