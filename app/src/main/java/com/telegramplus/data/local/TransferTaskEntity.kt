package com.telegramplus.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Immutable
@Entity(tableName = "transfer_tasks")
data class TransferTaskEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val direction: String = TransferDirection.UPLOAD.name,
    val accountEmail: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val transferredBytes: Long = 0L,
    val sourceUri: String? = null,
    val targetFolderId: String? = null,
    val targetFolderName: String = "TG TV+ Storage",
    val sessionUri: String? = null,
    val driveFileId: String? = null,
    val localOutputUri: String? = null,
    val localStagingPath: String? = null,
    val status: String = TransferStatus.PENDING.name,
    val statusDetail: String? = null,
    val errorMessage: String? = null,
    val verifiedMd5: String? = null,
    val pendingCoverUri: String? = null,
    val retryCount: Int = 0,
    val cloudTarget: String = "TELEGRAM",
    val telegramChannelId: Long? = null,
    val telegramFileId: String? = null,
    val folderPath: String = "/",
    val sourceAccountEmail: String? = null,
    val sourceCloudFileId: String? = null,
    val sourceFolderPath: String? = null,
    val deleteSourceAfterVerify: Boolean = false,
    val downloadMode: String = DownloadMode.DEVICE_PUBLIC.name,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val directionEnum: TransferDirection
        get() = runCatching { TransferDirection.valueOf(direction) }.getOrDefault(TransferDirection.UPLOAD)

    val statusEnum: TransferStatus
        get() = runCatching { TransferStatus.valueOf(status) }.getOrDefault(TransferStatus.PENDING)

    val downloadModeEnum: DownloadMode
        get() = runCatching { DownloadMode.valueOf(downloadMode) }.getOrDefault(DownloadMode.DEVICE_PUBLIC)

    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (transferredBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}
