package com.telegramplus.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TelegramVfsDao {

    @Query(
        "SELECT * FROM telegram_vfs_files " +
            "WHERE folderPath = :folderPath AND isDeleted = :isDeleted " +
            "ORDER BY isFolder DESC, updatedAt DESC"
    )
    fun observeByFolder(folderPath: String, isDeleted: Boolean): Flow<List<TelegramVfsFileEntity>>

    @Query(
        "SELECT * FROM telegram_vfs_files " +
            "WHERE isDeleted = :isDeleted " +
            "ORDER BY isFolder DESC, updatedAt DESC"
    )
    fun observeAllByDeleted(isDeleted: Boolean): Flow<List<TelegramVfsFileEntity>>

    @Query(
        "SELECT * FROM telegram_vfs_files " +
            "WHERE isDeleted = 0 AND fileName LIKE '%' || :query || '%' " +
            "ORDER BY isFolder DESC, updatedAt DESC"
    )
    suspend fun searchActive(query: String): List<TelegramVfsFileEntity>

    @Query("SELECT * FROM telegram_vfs_files WHERE folderPath = :folderPath AND isFolder = 1 AND isDeleted = 0 ORDER BY fileName ASC")
    suspend fun listSubfolders(folderPath: String): List<TelegramVfsFileEntity>

    @Query("SELECT * FROM telegram_vfs_files WHERE folderPath = :folderPath AND isDeleted = 0 ORDER BY isFolder DESC, fileName ASC")
    suspend fun listFolderEntries(folderPath: String): List<TelegramVfsFileEntity>

    @Query("SELECT * FROM telegram_vfs_files WHERE isFolder = 1 AND isDeleted = 0 ORDER BY folderPath ASC, fileName ASC")
    suspend fun getAllFolders(): List<TelegramVfsFileEntity>

    @Query("SELECT * FROM telegram_vfs_files WHERE isStarred = 1 AND isDeleted = 0 ORDER BY isFolder DESC, updatedAt DESC")
    fun observeStarred(): Flow<List<TelegramVfsFileEntity>>

    @Query("SELECT * FROM telegram_vfs_files WHERE fileId = :fileId LIMIT 1")
    suspend fun getFileById(fileId: String): TelegramVfsFileEntity?

    @Query("SELECT * FROM telegram_vfs_files")
    suspend fun getAllFilesSnapshot(): List<TelegramVfsFileEntity>

    @Query("SELECT * FROM telegram_vfs_chunks WHERE fileId = :fileId ORDER BY partIndex ASC")
    suspend fun getChunksForFile(fileId: String): List<TelegramVfsChunkEntity>

    @Query("SELECT * FROM telegram_vfs_chunks ORDER BY fileId ASC, partIndex ASC")
    suspend fun getAllChunksSnapshot(): List<TelegramVfsChunkEntity>

    @Query(
        "SELECT COALESCE(SUM(totalSize), 0) FROM (" +
            "SELECT DISTINCT fileId, totalSize FROM telegram_vfs_files " +
            "WHERE isFolder = 0 AND isDeleted = 0 AND totalSize > 0 " +
            "AND fileName != 'telegrive-index.json.gz'" +
            ")"
    )
    fun observeTotalStoredBytes(): Flow<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFile(file: TelegramVfsFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFiles(files: List<TelegramVfsFileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<TelegramVfsChunkEntity>)

    @Query("UPDATE telegram_vfs_chunks SET tdFileId = :tdFileId WHERE rowId = :rowId")
    suspend fun updateChunkTdFileId(rowId: Long, tdFileId: Int)

    @Query("DELETE FROM telegram_vfs_chunks WHERE fileId = :fileId")
    suspend fun deleteChunksForFile(fileId: String)

    @Transaction
    suspend fun saveFileWithChunks(file: TelegramVfsFileEntity, chunks: List<TelegramVfsChunkEntity>) {
        upsertFile(file)
        deleteChunksForFile(file.fileId)
        if (chunks.isNotEmpty()) {
            insertChunks(chunks)
        }
    }

    @Transaction
    suspend fun replaceEntireVfs(files: List<TelegramVfsFileEntity>, chunks: List<TelegramVfsChunkEntity>) {
        clearAllChunks()
        clearAllFiles()
        if (files.isNotEmpty()) upsertFiles(files)
        if (chunks.isNotEmpty()) insertChunks(chunks)
    }

    @Query("UPDATE telegram_vfs_files SET fileName = :newName, updatedAt = :now WHERE fileId = :fileId")
    suspend fun renameFile(fileId: String, newName: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE telegram_vfs_files SET isStarred = :starred, updatedAt = :now WHERE fileId = :fileId")
    suspend fun setStarred(fileId: String, starred: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE telegram_vfs_files SET folderPath = :folderPath, parentFolderId = :parentFolderId, updatedAt = :now WHERE fileId = :fileId")
    suspend fun moveEntry(fileId: String, folderPath: String, parentFolderId: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE telegram_vfs_files SET isDeleted = :deleted, updatedAt = :now WHERE fileId = :fileId")
    suspend fun setDeleted(fileId: String, deleted: Boolean, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM telegram_vfs_files WHERE fileId = :fileId")
    suspend fun deleteFileRecord(fileId: String)

    @Transaction
    suspend fun deleteFilePermanently(fileId: String) {
        deleteChunksForFile(fileId)
        deleteFileRecord(fileId)
    }

    @Query("DELETE FROM telegram_vfs_files")
    suspend fun clearAllFiles()

    @Query("DELETE FROM telegram_vfs_chunks")
    suspend fun clearAllChunks()

    @Query("SELECT * FROM telegram_upload_checkpoints WHERE taskId = :taskId LIMIT 1")
    suspend fun getCheckpoint(taskId: String): TelegramUploadCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCheckpoint(checkpoint: TelegramUploadCheckpointEntity)

    @Query("DELETE FROM telegram_upload_checkpoints WHERE taskId = :taskId")
    suspend fun deleteCheckpoint(taskId: String)
}
