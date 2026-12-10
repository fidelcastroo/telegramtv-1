package com.telegramplus.insights

import com.telegramplus.data.local.CustomPlaylistEntity
import com.telegramplus.data.local.CustomPlaylistItemEntity
import com.telegramplus.data.local.ProfileConstraints
import com.telegramplus.data.local.ProfilePreferenceWeightEntity
import com.telegramplus.data.local.UserInsightsDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class PlaylistWithItems(
    val playlist: CustomPlaylistEntity,
    val items: List<CustomPlaylistItemEntity>
)

data class PlaylistTargetItem(
    val itemKey: String,
    val itemId: String,
    val mediaType: String = "movie",
    val title: String,
    val posterUrl: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val sourceType: String = "TELEGRAM",
    val movieId: String = ""
) {
    fun toEntity(playlistId: String, profileId: String, addedAt: Long = System.currentTimeMillis()): CustomPlaylistItemEntity {
        return CustomPlaylistItemEntity(
            recordKey = CustomPlaylistItemEntity.buildKey(playlistId, itemKey),
            playlistId = playlistId,
            profileId = profileId,
            itemKey = itemKey,
            itemId = itemId,
            mediaType = mediaType,
            title = title,
            posterUrl = posterUrl,
            releaseInfo = releaseInfo,
            imdbRating = imdbRating,
            genresCsv = genres.joinToString("|"),
            castCsv = cast.joinToString("|"),
            tagsCsv = tags.joinToString("|"),
            sourceType = sourceType,
            movieId = movieId,
            addedAt = addedAt
        )
    }
}

class UserInsightsRepository(
    private val dao: UserInsightsDao
) {
    private val mutex = Mutex()

    @Volatile
    var onDataChanged: (() -> Unit)? = null

    fun observePlaylists(profileId: String): Flow<List<CustomPlaylistEntity>> =
        dao.observePlaylists(profileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID })

    fun observePlaylistItems(profileId: String): Flow<List<CustomPlaylistItemEntity>> =
        dao.observePlaylistItemsForProfile(profileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID })

    fun observeWeights(profileId: String): Flow<List<ProfilePreferenceWeightEntity>> =
        dao.observeWeightsForProfile(profileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID })

    suspend fun ensurePresetPlaylists(profileId: String) = withContext(Dispatchers.IO) {
        val pid = profileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
        mutex.withLock {
            val existing = dao.getPlaylistsForProfile(pid)
            val now = System.currentTimeMillis()
            val toCreate = buildList {
                if (existing.none { it.presetType == "FAVORITES" }) {
                    add(
                        CustomPlaylistEntity(
                            id = "${pid}__preset_favorites",
                            profileId = pid,
                            name = "En Beğendiklerim",
                            isPreset = true,
                            presetType = "FAVORITES",
                            sortOrder = 0,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }
                if (existing.none { it.presetType == "WATCHLIST" }) {
                    add(
                        CustomPlaylistEntity(
                            id = "${pid}__preset_watchlist",
                            profileId = pid,
                            name = "İzleyeceklerim",
                            isPreset = true,
                            presetType = "WATCHLIST",
                            sortOrder = 1,
                            createdAt = now + 1,
                            updatedAt = now + 1
                        )
                    )
                }
            }
            if (toCreate.isNotEmpty()) {
                dao.upsertPlaylists(toCreate)
            }
        }
    }

    suspend fun createCustomPlaylist(profileId: String, name: String): CustomPlaylistEntity? = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return@withContext null
        val pid = profileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
        ensurePresetPlaylists(pid)
        val created = mutex.withLock {
            val current = dao.getPlaylistsForProfile(pid)
            val nextOrder = (current.maxOfOrNull { it.sortOrder } ?: 1) + 1
            val now = System.currentTimeMillis()
            val entity = CustomPlaylistEntity(
                id = "${pid}_pl_$now",
                profileId = pid,
                name = cleanName,
                isPreset = false,
                presetType = "",
                sortOrder = nextOrder,
                createdAt = now,
                updatedAt = now
            )
            dao.upsertPlaylist(entity)
            entity
        }
        onDataChanged?.invoke()
        created
    }

    suspend fun renameCustomPlaylist(playlistId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isBlank()) return@withContext
        val existing = dao.getPlaylistById(playlistId) ?: return@withContext
        if (existing.isPreset) return@withContext
        dao.renamePlaylist(playlistId, clean, System.currentTimeMillis())
        onDataChanged?.invoke()
    }

    suspend fun deleteCustomPlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getPlaylistById(playlistId) ?: return@withContext
        if (existing.isPreset) return@withContext
        dao.deleteItemsInPlaylist(playlistId)
        dao.deletePlaylistById(playlistId)
        onDataChanged?.invoke()
    }

    suspend fun toggleItemInPlaylist(
        profileId: String,
        playlistId: String,
        item: CustomPlaylistItemEntity
    ): Boolean = withContext(Dispatchers.IO) {
        val pid = profileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
        val key = CustomPlaylistItemEntity.buildKey(playlistId, item.itemKey)
        val added = mutex.withLock {
            val existing = dao.getPlaylistItem(key)
            if (existing != null) {
                dao.deletePlaylistItemByKey(key)
                false
            } else {
                dao.upsertPlaylistItem(
                    item.copy(
                        recordKey = key,
                        playlistId = playlistId,
                        profileId = pid,
                        addedAt = System.currentTimeMillis()
                    )
                )
                applyWeightsLocked(
                    profileId = pid,
                    genres = item.genres,
                    tags = item.tags,
                    cast = item.cast,
                    delta = RecommendationEngine.DELTA_ADD_OR_LIKE,
                    isPositive = true
                )
                true
            }
        }
        onDataChanged?.invoke()
        added
    }

    suspend fun moveItemBetweenPlaylists(
        profileId: String,
        item: CustomPlaylistItemEntity,
        targetPlaylistId: String
    ) = withContext(Dispatchers.IO) {
        if (item.playlistId == targetPlaylistId) return@withContext
        val pid = profileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
        mutex.withLock {
            dao.deletePlaylistItemByKey(item.recordKey)
            val newKey = CustomPlaylistItemEntity.buildKey(targetPlaylistId, item.itemKey)
            dao.upsertPlaylistItem(
                item.copy(
                    recordKey = newKey,
                    playlistId = targetPlaylistId,
                    profileId = pid,
                    addedAt = System.currentTimeMillis()
                )
            )
        }
        onDataChanged?.invoke()
    }

    suspend fun removeItemFromPlaylist(recordKey: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            dao.deletePlaylistItemByKey(recordKey)
        }
        onDataChanged?.invoke()
    }

    suspend fun deleteAllDataForProfile(profileId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            dao.deletePlaylistItemsForProfile(profileId)
            dao.deletePlaylistsForProfile(profileId)
            dao.deleteWeightsForProfile(profileId)
        }
        onDataChanged?.invoke()
    }

    private suspend fun applyWeightsLocked(
        profileId: String,
        genres: List<String>,
        tags: List<String>,
        cast: List<String>,
        delta: Double,
        isPositive: Boolean
    ) {
        val now = System.currentTimeMillis()
        val toUpsert = ArrayList<ProfilePreferenceWeightEntity>()

        suspend fun accumulate(type: String, labels: List<String>) {
            labels.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.forEach { label ->
                val key = ProfilePreferenceWeightEntity.buildKey(profileId, type, label)
                val prev = dao.getWeightByKey(key)
                val nextScore = ((prev?.score ?: 0.0) + delta).coerceIn(-20.0, 100.0)
                toUpsert.add(
                    ProfilePreferenceWeightEntity(
                        recordKey = key,
                        profileId = profileId,
                        weightType = type,
                        label = prev?.label ?: label,
                        score = nextScore,
                        positiveEvents = (prev?.positiveEvents ?: 0) + if (isPositive) 1 else 0,
                        negativeEvents = (prev?.negativeEvents ?: 0) + if (!isPositive) 1 else 0,
                        updatedAt = now
                    )
                )
            }
        }

        accumulate(ProfilePreferenceWeightEntity.TYPE_GENRE, genres)
        accumulate(ProfilePreferenceWeightEntity.TYPE_TAG, tags)
        accumulate(ProfilePreferenceWeightEntity.TYPE_ACTOR, cast)

        if (toUpsert.isNotEmpty()) {
            dao.upsertWeights(toUpsert)
        }
    }
}
