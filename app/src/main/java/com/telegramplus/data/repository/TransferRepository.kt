package com.telegramplus.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import com.telegramplus.data.local.DownloadMode
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferStatus
import com.telegramplus.data.local.TransferTaskDao
import com.telegramplus.data.local.TransferTaskEntity
import com.telegramplus.engine.TechLogStore
import com.telegramplus.telegram.TelegramVfsIndexSerializer
import com.telegramplus.util.MimeTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

@Immutable
data class ResolvedLocalFile(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

class TransferRepository(
    private val context: Context,
    private val taskDao: TransferTaskDao,
    private val logStore: TechLogStore
) {
    companion object {
        fun shouldSkipUploadFileName(name: String?): Boolean {
            val trimmed = name?.trim() ?: return true
            if (trimmed.isEmpty()) return true
            return trimmed.startsWith(".") ||
                trimmed.startsWith("~") ||
                trimmed.contains(".trashed", ignoreCase = true)
        }
    }

    val allTransfersFlow: Flow<List<TransferTaskEntity>> = taskDao.observeAll()

    suspend fun scanTreeForValidUploadUris(treeUri: Uri): List<Uri> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        runCatching {
            resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext emptyList()
        val result = mutableListOf<Uri>()
        val queue = ArrayDeque<String>()
        queue.addLast(rootDocId)
        val visited = HashSet<String>()

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_FLAGS
        )

        while (queue.isNotEmpty()) {
            val currentDocId = queue.removeFirst()
            if (!visited.add(currentDocId)) continue

            val childrenUri = runCatching {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
            }.getOrNull() ?: continue

            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)

                    while (cursor.moveToNext()) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                        if (docId.isNullOrBlank()) continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                        if (shouldSkipUploadFileName(name)) continue

                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                        val flags = if (flagsIdx >= 0 && !cursor.isNull(flagsIdx)) cursor.getInt(flagsIdx) else 0
                        if ((flags and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT) != 0) continue

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.addLast(docId)
                            continue
                        }

                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val openableStatSize = runCatching {
                            resolver.openFileDescriptor(docUri, "r")?.use { it.statSize }
                        }.getOrNull() ?: continue
                        if (openableStatSize == 0L) continue

                        val effectiveSize = when {
                            size > 0L -> size
                            openableStatSize > 0L -> openableStatSize
                            else -> 0L
                        }
                        if (effectiveSize > 0L) {
                            result.add(docUri)
                        }
                    }
                }
            }
        }
        result
    }

    suspend fun resolveLocalFiles(uris: List<Uri>): List<ResolvedLocalFile> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        uris.mapNotNull { uri ->
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            var displayName: String? = null
            var sizeBytes = -1L

            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
            }

            val finalName = displayName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

            if (shouldSkipUploadFileName(finalName)) {
                return@mapNotNull null
            }

            val rawMime = resolver.getType(uri)
            if (rawMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                return@mapNotNull null
            }

            val fdStatSize = runCatching {
                resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
            }.getOrNull() ?: return@mapNotNull null

            if (sizeBytes <= 0L) {
                sizeBytes = if (fdStatSize > 0L) {
                    fdStatSize
                } else {
                    runCatching {
                        resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                    }.getOrDefault(-1L)
                }
            }

            if (sizeBytes <= 0L) {
                return@mapNotNull null
            }

            val resolvedName = finalName!!
            val mimeType = MimeTypeResolver.resolve(resolvedName, rawMime)

            ResolvedLocalFile(
                uri = uri,
                displayName = resolvedName,
                mimeType = mimeType,
                sizeBytes = sizeBytes
            )
        }
    }

    suspend fun enqueueTelegramUploads(
        telegramLabel: String,
        channelId: Long,
        uris: List<Uri>,
        folderPath: String
    ): List<TransferTaskEntity> = withContext(Dispatchers.IO) {
        val resolved = resolveLocalFiles(uris)
        val normPath = TelegramVfsIndexSerializer.normalizeFolderPath(folderPath)
        val folderDisplay = if (normPath == "/") "TG TV+ Storage" else normPath
        val now = System.currentTimeMillis()
        val entities = resolved.mapIndexed { idx, file ->
            val vfsId = UUID.randomUUID().toString()
            TransferTaskEntity(
                direction = TransferDirection.UPLOAD.name,
                accountEmail = telegramLabel,
                fileName = file.displayName,
                mimeType = file.mimeType,
                totalBytes = file.sizeBytes,
                transferredBytes = 0L,
                sourceUri = file.uri.toString(),
                targetFolderId = normPath,
                targetFolderName = folderDisplay,
                cloudTarget = "TELEGRAM",
                telegramChannelId = channelId,
                telegramFileId = vfsId,
                folderPath = normPath,
                status = TransferStatus.PENDING.name,
                statusDetail = "Telegram Bulutu kuyruğunda",
                createdAt = now + idx,
                updatedAt = now + idx
            )
        }
        if (entities.isNotEmpty()) {
            taskDao.insertAll(entities)
            logStore.add("QUEUE", "${entities.size} dosya Telegram Bulutuna eklendi ($folderDisplay)")
        }
        entities
    }

    suspend fun enqueueTelegramDownload(
        telegramLabel: String,
        file: TelegramVfsFileEntity,
        downloadMode: DownloadMode = DownloadMode.APP_OFFLINE_VAULT
    ): TransferTaskEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val resolvedMime = MimeTypeResolver.resolve(file.fileName, file.mimeType)
        val effectiveMode = DownloadMode.APP_OFFLINE_VAULT
        val folderDisplay = "Uygulama İçi Şifreli Kasa (.tgv)"
        val task = TransferTaskEntity(
            direction = TransferDirection.DOWNLOAD.name,
            accountEmail = telegramLabel,
            fileName = file.fileName,
            mimeType = resolvedMime,
            totalBytes = file.totalSize,
            transferredBytes = 0L,
            driveFileId = file.fileId,
            telegramChannelId = file.channelId,
            telegramFileId = file.fileId,
            folderPath = file.folderPath,
            targetFolderName = folderDisplay,
            cloudTarget = "TELEGRAM",
            downloadMode = effectiveMode.name,
            status = TransferStatus.PENDING.name,
            statusDetail = "Şifreli çevrimdışı indirme kuyruğunda",
            createdAt = now,
            updatedAt = now
        )
        taskDao.upsert(task)
        logStore.add("QUEUE", "Şifreli Kasa (.tgv) indirme kuyruğuna eklendi: ${file.fileName}")
        task
    }

    suspend fun markPaused(taskId: String) {
        taskDao.updateStatus(taskId, TransferStatus.PAUSED.name, detail = "Duraklatıldı")
    }

    suspend fun markResumed(taskId: String) {
        taskDao.markResumed(taskId)
    }

    suspend fun markCancelled(taskId: String) {
        taskDao.updateStatus(taskId, TransferStatus.CANCELLED.name, detail = "İptal edildi")
    }

    suspend fun deleteTask(taskId: String) {
        taskDao.deleteById(taskId)
    }

    suspend fun clearFinished() {
        taskDao.clearFinished()
    }
}
