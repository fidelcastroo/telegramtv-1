package com.telegramplus.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferTaskDao {

    @Query(
        "SELECT * FROM transfer_tasks ORDER BY " +
            "CASE status " +
            "WHEN 'RUNNING' THEN 0 " +
            "WHEN 'RETRYING' THEN 1 " +
            "WHEN 'WAITING_NETWORK' THEN 2 " +
            "WHEN 'PENDING' THEN 3 " +
            "WHEN 'PAUSED' THEN 4 " +
            "WHEN 'FAILED' THEN 5 " +
            "WHEN 'COMPLETED' THEN 6 " +
            "ELSE 7 END, createdAt ASC"
    )
    fun observeAll(): Flow<List<TransferTaskEntity>>

    @Query("SELECT * FROM transfer_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransferTaskEntity?

    @Query(
        "SELECT * FROM transfer_tasks WHERE direction = :direction " +
            "AND status IN ('PENDING', 'RUNNING', 'RETRYING', 'WAITING_NETWORK') " +
            "ORDER BY createdAt ASC"
    )
    suspend fun getRunnableTasksByDirection(direction: String): List<TransferTaskEntity>

    @Query("SELECT COUNT(*) FROM transfer_tasks WHERE status IN ('PENDING', 'RUNNING', 'RETRYING', 'WAITING_NETWORK')")
    suspend fun countActiveTasks(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TransferTaskEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TransferTaskEntity)

    @Query(
        "UPDATE transfer_tasks SET status = :status, statusDetail = :detail, " +
            "errorMessage = :error, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateStatus(
        id: String,
        status: String,
        detail: String? = null,
        error: String? = null,
        now: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE transfer_tasks SET transferredBytes = :bytes, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateProgress(
        id: String,
        bytes: Long,
        now: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE transfer_tasks SET sessionUri = :sessionUri, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateSessionUri(
        id: String,
        sessionUri: String?,
        now: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE transfer_tasks SET localStagingPath = :stagingPath, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateStagingPath(
        id: String,
        stagingPath: String?,
        now: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE transfer_tasks SET status = 'RETRYING', retryCount = :retryCount, " +
            "statusDetail = :detail, errorMessage = :error, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateRetry(
        id: String,
        retryCount: Int,
        detail: String?,
        error: String?,
        now: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE transfer_tasks SET status = 'COMPLETED', transferredBytes = :finalBytes, " +
            "driveFileId = COALESCE(:driveFileId, driveFileId), " +
            "localOutputUri = COALESCE(:localOutputUri, localOutputUri), " +
            "verifiedMd5 = :verifiedMd5, " +
            "statusDetail = :detail, errorMessage = NULL, updatedAt = :now WHERE id = :id"
    )
    suspend fun markCompleted(
        id: String,
        finalBytes: Long,
        driveFileId: String?,
        localOutputUri: String?,
        detail: String?,
        verifiedMd5: String? = null,
        now: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE transfer_tasks SET status = 'PENDING', statusDetail = 'Devam bekleniyor', " +
            "errorMessage = NULL, updatedAt = :now WHERE status IN ('RUNNING', 'RETRYING', 'WAITING_NETWORK')"
    )
    suspend fun resetInterruptedToPending(now: Long = System.currentTimeMillis())

    @Query(
        "UPDATE transfer_tasks SET status = 'PENDING', retryCount = 0, statusDetail = 'Devam etmeye hazır', " +
            "errorMessage = NULL, updatedAt = :now WHERE id = :id"
    )
    suspend fun markResumed(id: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM transfer_tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM transfer_tasks WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearFinished()
}
