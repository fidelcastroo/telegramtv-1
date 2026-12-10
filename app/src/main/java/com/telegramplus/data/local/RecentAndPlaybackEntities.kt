package com.telegramplus.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Immutable
@Entity(
    tableName = "recent_files",
    indices = [Index(value = ["accountEmail", "profileId", "openedAt"])]
)
data class RecentFileEntity(
    @PrimaryKey val recordKey: String, // "$profileId::$accountEmail::$fileId"
    val accountEmail: String,
    val fileId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val thumbnailUrl: String? = null,
    val customCoverFileId: String? = null,
    val durationMillis: Long? = null,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val openedAt: Long = System.currentTimeMillis()
) {
    companion object {
        fun buildKey(
            accountEmail: String,
            fileId: String,
            profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID
        ): String = "$profileId::$accountEmail::$fileId"
    }
}

@Immutable
@Entity(
    tableName = "playback_progress",
    indices = [Index(value = ["accountEmail", "profileId"])]
)
data class PlaybackProgressEntity(
    @PrimaryKey val recordKey: String, // "$profileId::$accountEmail::$fileId"
    val accountEmail: String,
    val fileId: String,
    val positionMs: Long,
    val durationMs: Long,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toDouble() / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

    val shouldResume: Boolean
        get() = positionMs >= 3_000L && (durationMs <= 0L || progressFraction < 0.95f)

    companion object {
        fun buildKey(
            accountEmail: String,
            fileId: String,
            profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID
        ): String = "$profileId::$accountEmail::$fileId"
    }
}

@Dao
interface RecentAndPlaybackDao {

    @Query("SELECT * FROM recent_files WHERE accountEmail = :accountEmail ORDER BY openedAt DESC LIMIT 20")
    fun observeRecentFiles(accountEmail: String): Flow<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files WHERE accountEmail = :accountEmail AND profileId = :profileId ORDER BY openedAt DESC LIMIT 20")
    fun observeRecentFilesForProfile(accountEmail: String, profileId: String): Flow<List<RecentFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecent(entity: RecentFileEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun upsertRecentIfAbsent(entity: RecentFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecentAll(entities: List<RecentFileEntity>)

    @Query("UPDATE recent_files SET thumbnailUrl = :thumbnailUrl, customCoverFileId = :customCoverFileId WHERE recordKey = :recordKey")
    suspend fun updateRecentThumbnail(recordKey: String, thumbnailUrl: String?, customCoverFileId: String?)

    @Query("DELETE FROM recent_files WHERE recordKey = :recordKey")
    suspend fun deleteRecent(recordKey: String)

    @Query("DELETE FROM recent_files WHERE accountEmail = :accountEmail")
    suspend fun clearRecentForAccount(accountEmail: String)

    @Query("DELETE FROM recent_files WHERE accountEmail = :accountEmail AND profileId = :profileId")
    suspend fun clearRecentForProfile(accountEmail: String, profileId: String)

    @Query("DELETE FROM recent_files WHERE profileId = :profileId")
    suspend fun deleteRecentForProfile(profileId: String)

    @Query("SELECT * FROM playback_progress WHERE accountEmail = :accountEmail")
    fun observePlaybackProgress(accountEmail: String): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE accountEmail = :accountEmail AND profileId = :profileId")
    fun observePlaybackProgressForProfile(accountEmail: String, profileId: String): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC")
    suspend fun getAllPlaybackProgress(): List<PlaybackProgressEntity>

    @Query("SELECT * FROM playback_progress WHERE recordKey = :recordKey LIMIT 1")
    suspend fun getPlaybackProgress(recordKey: String): PlaybackProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaybackProgress(entity: PlaybackProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaybackProgressAll(entities: List<PlaybackProgressEntity>)

    @Query("DELETE FROM playback_progress WHERE recordKey = :recordKey")
    suspend fun deletePlaybackProgress(recordKey: String)

    @Query("DELETE FROM playback_progress WHERE profileId = :profileId")
    suspend fun deletePlaybackProgressForProfile(profileId: String)
}
