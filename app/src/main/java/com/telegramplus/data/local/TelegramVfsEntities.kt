package com.telegramplus.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(
    tableName = "telegram_vfs_files",
    indices = [
        Index(value = ["folderPath", "isDeleted"]),
        Index(value = ["channelId", "isDeleted"])
    ]
)
data class TelegramVfsFileEntity(
    @PrimaryKey val fileId: String,
    val fileName: String,
    val totalSize: Long,
    val mimeType: String,
    val folderPath: String = "/",
    val channelId: Long,
    val isChunked: Boolean = false,
    val chunkSize: Long = 0L,
    val isFolder: Boolean = false,
    val isDeleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val parentFolderId: String = "root",
    val isStarred: Boolean = false,
    val firstMessageId: Long = 0L
)

@Immutable
@Entity(
    tableName = "telegram_vfs_chunks",
    indices = [
        Index(value = ["fileId", "partIndex"], unique = true)
    ]
)
data class TelegramVfsChunkEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    val fileId: String,
    val partIndex: Int,
    val messageId: Int,
    val telegramFileId: String,
    val accessHash: Long,
    val fileReferenceBase64: String,
    val dcId: Int,
    val partSize: Long,
    val tdMessageId: Long = 0L,
    val tdFileId: Int = 0
)

@Immutable
@Entity(tableName = "telegram_upload_checkpoints")
data class TelegramUploadCheckpointEntity(
    @PrimaryKey val taskId: String,
    val vfsFileId: String,
    val channelId: Long,
    val currentChunkIndex: Int = 0,
    val currentTelegramRandomFileId: Long = 0L,
    val currentPartIndex: Int = 0,
    val totalUploadedBytes: Long = 0L,
    val completedChunksJson: String = "[]",
    val updatedAt: Long = System.currentTimeMillis()
)
