package com.telegramplus.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TransferTaskEntity::class,
        RecentFileEntity::class,
        PlaybackProgressEntity::class,
        CourseEntity::class,
        CourseLessonEntity::class,
        CourseStatsEntity::class,
        MovieCategoryEntity::class,
        MovieEntity::class,
        VirtualEpisodeEntity::class,
        WatchedArchiveEntity::class,
        TelegramVfsFileEntity::class,
        TelegramVfsChunkEntity::class,
        TelegramUploadCheckpointEntity::class,
        OfflineVaultEntity::class,
        ProfileEntity::class,
        CatalogVirtualEpisodeEntity::class,
        CustomPlaylistEntity::class,
        CustomPlaylistItemEntity::class,
        ProfilePreferenceWeightEntity::class
    ],
    version = 15,
    exportSchema = false
)
abstract class DriveDatabase : RoomDatabase() {
    abstract fun transferTaskDao(): TransferTaskDao
    abstract fun recentAndPlaybackDao(): RecentAndPlaybackDao
    abstract fun courseDao(): CourseDao
    abstract fun movieDao(): MovieDao
    abstract fun telegramVfsDao(): TelegramVfsDao
    abstract fun offlineVaultDao(): OfflineVaultDao
    abstract fun profileDao(): ProfileDao
    abstract fun userInsightsDao(): UserInsightsDao

    companion object {
        @Volatile
        private var INSTANCE: DriveDatabase? = null

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE movies ADD COLUMN profileId TEXT NOT NULL DEFAULT '${ProfileConstraints.DEFAULT_PROFILE_ID}'"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_movies_profileId ON movies(profileId)")

                db.execSQL(
                    "ALTER TABLE watched_archive ADD COLUMN profileId TEXT NOT NULL DEFAULT '${ProfileConstraints.DEFAULT_PROFILE_ID}'"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_watched_archive_profileId ON watched_archive(profileId)")

                db.execSQL(
                    "ALTER TABLE recent_files ADD COLUMN profileId TEXT NOT NULL DEFAULT '${ProfileConstraints.DEFAULT_PROFILE_ID}'"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_recent_files_accountEmail_profileId_openedAt ON recent_files(accountEmail, profileId, openedAt)"
                )

                db.execSQL(
                    "ALTER TABLE playback_progress ADD COLUMN profileId TEXT NOT NULL DEFAULT '${ProfileConstraints.DEFAULT_PROFILE_ID}'"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_playback_progress_accountEmail_profileId ON playback_progress(accountEmail, profileId)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS profiles (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        avatarColorIndex INTEGER NOT NULL DEFAULT 0,
                        faceStyleIndex INTEGER NOT NULL DEFAULT 0,
                        pinHash TEXT,
                        isChild INTEGER NOT NULL DEFAULT 0,
                        sortOrder INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS addon_watch_history (
                        recordKey TEXT NOT NULL PRIMARY KEY,
                        profileId TEXT NOT NULL,
                        itemKey TEXT NOT NULL,
                        title TEXT NOT NULL,
                        subtitle TEXT NOT NULL DEFAULT '',
                        mediaType TEXT NOT NULL DEFAULT 'movie',
                        posterUrl TEXT,
                        streamUrl TEXT NOT NULL DEFAULT '',
                        headersJson TEXT NOT NULL DEFAULT '{}',
                        positionMs INTEGER NOT NULL DEFAULT 0,
                        durationMs INTEGER NOT NULL DEFAULT 0,
                        inMyList INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_addon_watch_history_profileId_updatedAt ON addon_watch_history(profileId, updatedAt)"
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS catalog_virtual_episodes (
                        id TEXT NOT NULL PRIMARY KEY,
                        profileId TEXT NOT NULL DEFAULT '${ProfileConstraints.DEFAULT_PROFILE_ID}',
                        mediaKey TEXT NOT NULL,
                        title TEXT NOT NULL DEFAULT '',
                        episodeNumber INTEGER NOT NULL,
                        episodeTitle TEXT NOT NULL,
                        startMs INTEGER NOT NULL,
                        endMs INTEGER NOT NULL,
                        lastPositionMs INTEGER NOT NULL DEFAULT 0,
                        isWatched INTEGER NOT NULL DEFAULT 0,
                        watchedAt INTEGER,
                        segmentMinutes INTEGER NOT NULL,
                        totalDurationMs INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_catalog_virtual_episodes_profileId_mediaKey_episodeNumber ON catalog_virtual_episodes(profileId, mediaKey, episodeNumber)"
                )
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_playlists (
                        id TEXT NOT NULL PRIMARY KEY,
                        profileId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        isPreset INTEGER NOT NULL DEFAULT 0,
                        presetType TEXT NOT NULL DEFAULT '',
                        sortOrder INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_custom_playlists_profileId_updatedAt ON custom_playlists(profileId, updatedAt)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_playlist_items (
                        recordKey TEXT NOT NULL PRIMARY KEY,
                        playlistId TEXT NOT NULL,
                        profileId TEXT NOT NULL,
                        itemKey TEXT NOT NULL,
                        itemId TEXT NOT NULL,
                        mediaType TEXT NOT NULL,
                        title TEXT NOT NULL,
                        posterUrl TEXT,
                        releaseInfo TEXT,
                        imdbRating TEXT,
                        genresCsv TEXT NOT NULL DEFAULT '',
                        castCsv TEXT NOT NULL DEFAULT '',
                        tagsCsv TEXT NOT NULL DEFAULT '',
                        sourceAddonId TEXT NOT NULL DEFAULT '',
                        sourceBaseUrl TEXT NOT NULL DEFAULT '',
                        addedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_custom_playlist_items_playlistId_addedAt ON custom_playlist_items(playlistId, addedAt)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_custom_playlist_items_profileId_itemKey ON custom_playlist_items(profileId, itemKey)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS profile_preference_weights (
                        recordKey TEXT NOT NULL PRIMARY KEY,
                        profileId TEXT NOT NULL,
                        weightType TEXT NOT NULL,
                        label TEXT NOT NULL,
                        score REAL NOT NULL DEFAULT 0.0,
                        positiveEvents INTEGER NOT NULL DEFAULT 0,
                        negativeEvents INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_profile_preference_weights_profileId_weightType ON profile_preference_weights(profileId, weightType)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS watch_analytics (
                        id TEXT NOT NULL PRIMARY KEY,
                        profileId TEXT NOT NULL,
                        dateKey TEXT NOT NULL,
                        itemKey TEXT NOT NULL,
                        title TEXT NOT NULL,
                        mediaType TEXT NOT NULL DEFAULT 'movie',
                        genresCsv TEXT NOT NULL DEFAULT '',
                        watchedDurationMs INTEGER NOT NULL DEFAULT 0,
                        totalDurationMs INTEGER NOT NULL DEFAULT 0,
                        completionRatio REAL NOT NULL DEFAULT 0.0,
                        isCompleted INTEGER NOT NULL DEFAULT 0,
                        hourOfDay INTEGER NOT NULL DEFAULT 12,
                        watchedAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_watch_analytics_profileId_dateKey ON watch_analytics(profileId, dateKey)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_watch_analytics_profileId_watchedAtMs ON watch_analytics(profileId, watchedAtMs)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS profile_badges (
                        recordKey TEXT NOT NULL PRIMARY KEY,
                        profileId TEXT NOT NULL,
                        badgeId TEXT NOT NULL,
                        unlocked INTEGER NOT NULL DEFAULT 0,
                        unlockedAtMs INTEGER NOT NULL DEFAULT 0,
                        currentProgress INTEGER NOT NULL DEFAULT 0,
                        targetProgress INTEGER NOT NULL DEFAULT 1,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_profile_badges_profileId ON profile_badges(profileId)"
                )
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS addon_watch_history")
                db.execSQL("ALTER TABLE movies ADD COLUMN sourcePageUrl TEXT")
                db.execSQL("ALTER TABLE movies ADD COLUMN streamHeadersJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_playlist_items_v14 (
                        recordKey TEXT NOT NULL PRIMARY KEY,
                        playlistId TEXT NOT NULL,
                        profileId TEXT NOT NULL,
                        itemKey TEXT NOT NULL,
                        itemId TEXT NOT NULL,
                        mediaType TEXT NOT NULL,
                        title TEXT NOT NULL,
                        posterUrl TEXT,
                        releaseInfo TEXT,
                        imdbRating TEXT,
                        genresCsv TEXT NOT NULL DEFAULT '',
                        castCsv TEXT NOT NULL DEFAULT '',
                        tagsCsv TEXT NOT NULL DEFAULT '',
                        sourceType TEXT NOT NULL DEFAULT 'WEB',
                        sourcePageUrl TEXT NOT NULL DEFAULT '',
                        streamUrl TEXT NOT NULL DEFAULT '',
                        headersJson TEXT NOT NULL DEFAULT '{}',
                        movieId TEXT NOT NULL DEFAULT '',
                        addedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO custom_playlist_items_v14 (
                        recordKey, playlistId, profileId, itemKey, itemId, mediaType, title, posterUrl,
                        releaseInfo, imdbRating, genresCsv, castCsv, tagsCsv,
                        sourceType, sourcePageUrl, streamUrl, headersJson, movieId, addedAt
                    )
                    SELECT
                        recordKey, playlistId, profileId, itemKey, itemId, mediaType, title, posterUrl,
                        releaseInfo, imdbRating, genresCsv, castCsv, tagsCsv,
                        'WEB', sourceBaseUrl, '', '{}', '', addedAt
                    FROM custom_playlist_items
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE custom_playlist_items")
                db.execSQL("ALTER TABLE custom_playlist_items_v14 RENAME TO custom_playlist_items")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_playlist_items_playlistId_addedAt ON custom_playlist_items(playlistId, addedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_playlist_items_profileId_itemKey ON custom_playlist_items(profileId, itemKey)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS watch_analytics")
                db.execSQL("DROP TABLE IF EXISTS profile_badges")

                db.execSQL("DELETE FROM movies WHERE sourceType = 'WEB'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS movies_v15 (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        overview TEXT NOT NULL,
                        categoryId TEXT,
                        sourceType TEXT NOT NULL,
                        driveFileId TEXT,
                        localUri TEXT,
                        accountEmail TEXT,
                        mimeType TEXT NOT NULL,
                        posterUriOrUrl TEXT,
                        durationMs INTEGER NOT NULL,
                        lastPositionMs INTEGER NOT NULL,
                        virtualEpisodeMinutes INTEGER,
                        subtitleVttContent TEXT,
                        subtitleName TEXT,
                        subtitleOffsetY REAL NOT NULL,
                        subtitleFontScale REAL NOT NULL,
                        subtitle2VttContent TEXT,
                        subtitle2Name TEXT,
                        subtitle2OffsetY REAL NOT NULL,
                        subtitle2FontScale REAL NOT NULL,
                        subtitle1Enabled INTEGER NOT NULL,
                        subtitle2Enabled INTEGER NOT NULL,
                        shaderSharpnessLevel INTEGER NOT NULL,
                        profileId TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO movies_v15 (
                        id, title, overview, categoryId, sourceType, driveFileId, localUri,
                        accountEmail, mimeType, posterUriOrUrl, durationMs, lastPositionMs,
                        virtualEpisodeMinutes, subtitleVttContent, subtitleName, subtitleOffsetY,
                        subtitleFontScale, subtitle2VttContent, subtitle2Name, subtitle2OffsetY,
                        subtitle2FontScale, subtitle1Enabled, subtitle2Enabled,
                        shaderSharpnessLevel, profileId, createdAt
                    )
                    SELECT
                        id, title, overview, categoryId, sourceType, driveFileId, localUri,
                        accountEmail, mimeType, posterUriOrUrl, durationMs, lastPositionMs,
                        virtualEpisodeMinutes, subtitleVttContent, subtitleName, subtitleOffsetY,
                        subtitleFontScale, subtitle2VttContent, subtitle2Name, subtitle2OffsetY,
                        subtitle2FontScale, subtitle1Enabled, subtitle2Enabled,
                        shaderSharpnessLevel, profileId, createdAt
                    FROM movies
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE movies")
                db.execSQL("ALTER TABLE movies_v15 RENAME TO movies")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_movies_categoryId ON movies(categoryId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_movies_profileId ON movies(profileId)")

                db.execSQL("DELETE FROM custom_playlist_items WHERE sourceType = 'WEB'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_playlist_items_v15 (
                        recordKey TEXT NOT NULL PRIMARY KEY,
                        playlistId TEXT NOT NULL,
                        profileId TEXT NOT NULL,
                        itemKey TEXT NOT NULL,
                        itemId TEXT NOT NULL,
                        mediaType TEXT NOT NULL,
                        title TEXT NOT NULL,
                        posterUrl TEXT,
                        releaseInfo TEXT,
                        imdbRating TEXT,
                        genresCsv TEXT NOT NULL,
                        castCsv TEXT NOT NULL,
                        tagsCsv TEXT NOT NULL,
                        sourceType TEXT NOT NULL,
                        movieId TEXT NOT NULL,
                        addedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO custom_playlist_items_v15 (
                        recordKey, playlistId, profileId, itemKey, itemId, mediaType, title,
                        posterUrl, releaseInfo, imdbRating, genresCsv, castCsv, tagsCsv,
                        sourceType, movieId, addedAt
                    )
                    SELECT
                        recordKey, playlistId, profileId, itemKey, itemId, mediaType, title,
                        posterUrl, releaseInfo, imdbRating, genresCsv, castCsv, tagsCsv,
                        sourceType, movieId, addedAt
                    FROM custom_playlist_items
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE custom_playlist_items")
                db.execSQL("ALTER TABLE custom_playlist_items_v15 RENAME TO custom_playlist_items")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_playlist_items_playlistId_addedAt ON custom_playlist_items(playlistId, addedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_playlist_items_profileId_itemKey ON custom_playlist_items(profileId, itemKey)")
            }
        }

        fun getInstance(context: Context): DriveDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DriveDatabase::class.java,
                    "drive_client.db"
                )
                    .addMigrations(MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
