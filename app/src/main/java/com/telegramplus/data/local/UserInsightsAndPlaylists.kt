package com.telegramplus.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "custom_playlists",
    indices = [Index(value = ["profileId", "updatedAt"])]
)
data class CustomPlaylistEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val name: String,
    val isPreset: Boolean = false,
    val presetType: String = "", // "FAVORITES", "WATCHLIST", ""
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "custom_playlist_items",
    indices = [
        Index(value = ["playlistId", "addedAt"]),
        Index(value = ["profileId", "itemKey"])
    ]
)
data class CustomPlaylistItemEntity(
    @PrimaryKey val recordKey: String, // "$playlistId::$itemKey"
    val playlistId: String,
    val profileId: String,
    val itemKey: String, // "${type}::${id}"
    val itemId: String,
    val mediaType: String,
    val title: String,
    val posterUrl: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val genresCsv: String = "",
    val castCsv: String = "",
    val tagsCsv: String = "",
    val sourceType: String = "TELEGRAM", // "TELEGRAM" or "LOCAL"
    val movieId: String = "",
    val addedAt: Long = System.currentTimeMillis()
) {
    val genres: List<String>
        get() = genresCsv.split("|").map { it.trim() }.filter { it.isNotBlank() }

    val cast: List<String>
        get() = castCsv.split("|").map { it.trim() }.filter { it.isNotBlank() }

    val tags: List<String>
        get() = tagsCsv.split("|").map { it.trim() }.filter { it.isNotBlank() }

    companion object {
        fun buildKey(playlistId: String, itemKey: String): String = "$playlistId::$itemKey"
    }
}

@Entity(
    tableName = "profile_preference_weights",
    indices = [Index(value = ["profileId", "weightType"])]
)
data class ProfilePreferenceWeightEntity(
    @PrimaryKey val recordKey: String, // "$profileId::$weightType::$normalizedKey"
    val profileId: String,
    val weightType: String, // "GENRE", "TAG", "ACTOR"
    val label: String,
    val score: Double = 0.0,
    val positiveEvents: Int = 0,
    val negativeEvents: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val TYPE_GENRE = "GENRE"
        const val TYPE_TAG = "TAG"
        const val TYPE_ACTOR = "ACTOR"

        fun normalizeLabel(raw: String): String = raw.trim().lowercase()

        fun buildKey(profileId: String, weightType: String, label: String): String =
            "$profileId::$weightType::${normalizeLabel(label)}"
    }
}

@Dao
interface UserInsightsDao {

    // --- Custom Playlists ---
    @Query("SELECT * FROM custom_playlists WHERE profileId = :profileId ORDER BY isPreset DESC, sortOrder ASC, createdAt ASC")
    fun observePlaylists(profileId: String): Flow<List<CustomPlaylistEntity>>

    @Query("SELECT * FROM custom_playlists WHERE profileId = :profileId ORDER BY isPreset DESC, sortOrder ASC, createdAt ASC")
    suspend fun getPlaylistsForProfile(profileId: String): List<CustomPlaylistEntity>

    @Query("SELECT * FROM custom_playlists ORDER BY profileId ASC, sortOrder ASC")
    suspend fun getAllPlaylists(): List<CustomPlaylistEntity>

    @Query("SELECT * FROM custom_playlists WHERE id = :id LIMIT 1")
    suspend fun getPlaylistById(id: String): CustomPlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: CustomPlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(playlists: List<CustomPlaylistEntity>)

    @Query("UPDATE custom_playlists SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renamePlaylist(id: String, name: String, updatedAt: Long)

    @Query("DELETE FROM custom_playlist_items WHERE playlistId = :playlistId")
    suspend fun deleteItemsInPlaylist(playlistId: String)

    @Query("DELETE FROM custom_playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: String)

    @Query("DELETE FROM custom_playlists WHERE profileId = :profileId")
    suspend fun deletePlaylistsForProfile(profileId: String)

    @Query("DELETE FROM custom_playlist_items WHERE profileId = :profileId")
    suspend fun deletePlaylistItemsForProfile(profileId: String)

    // --- Playlist Items ---
    @Query("SELECT * FROM custom_playlist_items WHERE profileId = :profileId ORDER BY addedAt DESC")
    fun observePlaylistItemsForProfile(profileId: String): Flow<List<CustomPlaylistItemEntity>>

    @Query("SELECT * FROM custom_playlist_items ORDER BY addedAt DESC")
    suspend fun getAllPlaylistItems(): List<CustomPlaylistItemEntity>

    @Query("SELECT * FROM custom_playlist_items WHERE recordKey = :recordKey LIMIT 1")
    suspend fun getPlaylistItem(recordKey: String): CustomPlaylistItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistItem(item: CustomPlaylistItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistItems(items: List<CustomPlaylistItemEntity>)

    @Query("DELETE FROM custom_playlist_items WHERE recordKey = :recordKey")
    suspend fun deletePlaylistItemByKey(recordKey: String)

    @Query("DELETE FROM custom_playlist_items WHERE playlistId = :playlistId AND itemKey = :itemKey")
    suspend fun deletePlaylistItem(playlistId: String, itemKey: String)

    // --- Preference Weights ---
    @Query("SELECT * FROM profile_preference_weights WHERE profileId = :profileId ORDER BY score DESC")
    fun observeWeightsForProfile(profileId: String): Flow<List<ProfilePreferenceWeightEntity>>

    @Query("SELECT * FROM profile_preference_weights WHERE profileId = :profileId")
    suspend fun getWeightsForProfile(profileId: String): List<ProfilePreferenceWeightEntity>

    @Query("SELECT * FROM profile_preference_weights ORDER BY updatedAt DESC")
    suspend fun getAllWeights(): List<ProfilePreferenceWeightEntity>

    @Query("SELECT * FROM profile_preference_weights WHERE recordKey = :recordKey LIMIT 1")
    suspend fun getWeightByKey(recordKey: String): ProfilePreferenceWeightEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeight(weight: ProfilePreferenceWeightEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeights(weights: List<ProfilePreferenceWeightEntity>)

    @Query("DELETE FROM profile_preference_weights WHERE profileId = :profileId")
    suspend fun deleteWeightsForProfile(profileId: String)
}
