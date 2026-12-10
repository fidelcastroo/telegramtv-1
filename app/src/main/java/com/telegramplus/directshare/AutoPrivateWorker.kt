package com.telegramplus.directshare

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.util.concurrent.TimeUnit

class AutoPrivateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "AutoPrivateWorker"
        const val UNIQUE_WORK_NAME = "tgtv_direct_share_auto_private_24h"

        fun schedule(context: Context, delayMillis: Long = DIRECT_SHARE_EXPIRY_MILLIS) {
            val safeDelayMs = delayMillis.coerceAtLeast(1_000L)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<AutoPrivateWorker>()
                .setInitialDelay(safeDelayMs, TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }

    override suspend fun doWork(): Result {
        val store = DirectShareLocalStore(applicationContext)
        val snapshot = store.readSnapshot()

        val token = snapshot.githubToken.trim()
        val owner = snapshot.githubOwner.trim()
        val repo = snapshot.repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }

        if (token.isBlank() || owner.isBlank() || snapshot.isRepoPrivate) {
            return Result.success()
        }

        val apiClient = GitHubReleaseApiClient()
        return try {
            apiClient.setRepoVisibility(
                token = token,
                owner = owner,
                repoName = repo,
                isPrivate = true
            )
            val updated = store.updateLocal { current ->
                current.copy(
                    isRepoPrivate = true,
                    activeLink = null
                )
            }
            store.syncToCloudIfSignedIn(updated)
            Log.i(TAG, "Repository $owner/$repo automatically locked back to Private after 24h")
            Result.success()
        } catch (e: GitHubApiException) {
            Log.w(TAG, "Auto-private failed (${e.statusCode}): ${e.message}")
            if (e.statusCode in listOf(401, 403, 404, 422)) {
                Result.failure()
            } else {
                Result.retry()
            }
        } catch (e: IOException) {
            Log.w(TAG, "Network error during auto-private, scheduling retry", e)
            Result.retry()
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error during auto-private", e)
            Result.failure()
        }
    }
}
