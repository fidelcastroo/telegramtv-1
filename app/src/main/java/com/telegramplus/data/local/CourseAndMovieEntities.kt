package com.telegramplus.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

// =====================================================================
// MODULE 1: COURSE ENTITIES (YouTube Playlist & Education Experience)
// =====================================================================

@Immutable
@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val coverUriOrUrl: String? = null,
    val accountEmail: String? = null,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "course_lessons",
    indices = [Index(value = ["courseId", "sortOrder"])]
)
data class CourseLessonEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val title: String,
    val sourceType: String, // "TELEGRAM" or "LOCAL"
    val driveFileId: String? = null,
    val localUri: String? = null,
    val accountEmail: String? = null,
    val mimeType: String = "video/mp4",
    val thumbnailUrl: String? = null,
    val sortOrder: Int = 0,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isCompleted: Boolean = false,
    val completedAt: Long? = null
)

@Immutable
@Entity(tableName = "course_stats")
data class CourseStatsEntity(
    @PrimaryKey val dateKey: String, // yyyy-MM-dd
    val studySeconds: Long = 0L,
    val lessonsCompletedCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
data class CourseStatsSummary(
    val totalStudySeconds: Long = 0L,
    val todayStudySeconds: Long = 0L,
    val completedLessonsCount: Int = 0,
    val totalLessonsCount: Int = 0,
    val completedCoursesCount: Int = 0,
    val totalCoursesCount: Int = 0
) {
    val overallProgressPercent: Int
        get() = if (totalLessonsCount > 0) {
            ((completedLessonsCount * 100f) / totalLessonsCount.toFloat()).toInt().coerceIn(0, 100)
        } else {
            0
        }
}

// =====================================================================
// MODULE 2: MOVIE & SERIES ENTITIES (Netflix Style, Virtual Episodes, Archive)
// =====================================================================

@Immutable
@Entity(tableName = "movie_categories")
data class MovieCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "movies",
    indices = [Index(value = ["categoryId"]), Index(value = ["profileId"])]
)
data class MovieEntity(
    @PrimaryKey val id: String,
    val title: String,
    val overview: String = "",
    val categoryId: String? = null,
    val sourceType: String, // "TELEGRAM" or "LOCAL"
    val driveFileId: String? = null,
    val localUri: String? = null,
    val accountEmail: String? = null,
    val mimeType: String = "video/mp4",
    val posterUriOrUrl: String? = null,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val virtualEpisodeMinutes: Int? = null,
    val subtitleVttContent: String? = null,
    val subtitleName: String? = null,
    val subtitleOffsetY: Float = 0.12f,
    val subtitleFontScale: Float = 1.0f,
    val subtitle2VttContent: String? = null,
    val subtitle2Name: String? = null,
    val subtitle2OffsetY: Float = 0.78f,
    val subtitle2FontScale: Float = 1.0f,
    val subtitle1Enabled: Boolean = true,
    val subtitle2Enabled: Boolean = true,
    val shaderSharpnessLevel: Int = 0, // 0 = Off, 1 = Balanced, 2 = High Clarity
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "virtual_episodes",
    indices = [Index(value = ["movieId", "episodeNumber"])]
)
data class VirtualEpisodeEntity(
    @PrimaryKey val id: String,
    val movieId: String,
    val episodeNumber: Int,
    val title: String,
    val description: String = "",
    val coverUriOrUrl: String? = null,
    val startMs: Long,
    val endMs: Long,
    val lastPositionMs: Long = 0L,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null
)

// Completely independent archive table (no FK to movies or Telegrive files).
// Survives even if source video is deleted from Telegrive or device storage.
@Immutable
@Entity(
    tableName = "watched_archive",
    indices = [Index(value = ["profileId"])]
)
data class WatchedArchiveEntity(
    @PrimaryKey val id: String,
    val title: String,
    val posterUriOrUrl: String? = null,
    val durationMinutes: Int = 0,
    val overview: String = "",
    val categoryName: String? = null,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val watchedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "catalog_virtual_episodes",
    indices = [Index(value = ["profileId", "mediaKey", "episodeNumber"])]
)
data class CatalogVirtualEpisodeEntity(
    @PrimaryKey val id: String,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val mediaKey: String,
    val title: String = "",
    val episodeNumber: Int,
    val episodeTitle: String,
    val startMs: Long,
    val endMs: Long,
    val lastPositionMs: Long = 0L,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null,
    val segmentMinutes: Int,
    val totalDurationMs: Long,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toVirtualEpisodeEntity(): VirtualEpisodeEntity = VirtualEpisodeEntity(
        id = id,
        movieId = mediaKey,
        episodeNumber = episodeNumber,
        title = episodeTitle,
        description = "",
        coverUriOrUrl = null,
        startMs = startMs,
        endMs = endMs,
        lastPositionMs = lastPositionMs,
        isWatched = isWatched,
        watchedAt = watchedAt
    )
}

// =====================================================================
// DAOs
// =====================================================================

@Dao
interface CourseDao {

    @Query("SELECT * FROM courses ORDER BY updatedAt DESC")
    fun observeAllCourses(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses ORDER BY updatedAt DESC")
    suspend fun getAllCourses(): List<CourseEntity>

    @Query("SELECT * FROM courses WHERE id = :courseId LIMIT 1")
    fun observeCourse(courseId: String): Flow<CourseEntity?>

    @Query("SELECT * FROM courses WHERE id = :courseId LIMIT 1")
    suspend fun getCourseById(courseId: String): CourseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourse(course: CourseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourses(courses: List<CourseEntity>)

    @Query("UPDATE courses SET title = :title, description = :description, updatedAt = :updatedAt WHERE id = :courseId")
    suspend fun updateCourseMeta(courseId: String, title: String, description: String, updatedAt: Long)

    @Query("UPDATE courses SET title = :title, description = :description, coverUriOrUrl = :coverUriOrUrl, updatedAt = :updatedAt WHERE id = :courseId")
    suspend fun updateCourseDetails(courseId: String, title: String, description: String, coverUriOrUrl: String?, updatedAt: Long)

    @Query("UPDATE courses SET coverUriOrUrl = :coverUriOrUrl, updatedAt = :updatedAt WHERE id = :courseId")
    suspend fun updateCourseCover(courseId: String, coverUriOrUrl: String?, updatedAt: Long)

    @Query("UPDATE courses SET isCompleted = :completed, updatedAt = :updatedAt WHERE id = :courseId")
    suspend fun setCourseCompleted(courseId: String, completed: Boolean, updatedAt: Long)

    @Query("DELETE FROM courses WHERE id = :courseId")
    suspend fun deleteCourseById(courseId: String)

    @Query("SELECT * FROM course_lessons ORDER BY sortOrder ASC")
    fun observeAllLessons(): Flow<List<CourseLessonEntity>>

    @Query("SELECT * FROM course_lessons ORDER BY sortOrder ASC")
    suspend fun getAllLessons(): List<CourseLessonEntity>

    @Query("SELECT * FROM course_lessons WHERE courseId = :courseId ORDER BY sortOrder ASC")
    fun observeLessonsForCourse(courseId: String): Flow<List<CourseLessonEntity>>

    @Query("SELECT * FROM course_lessons WHERE courseId = :courseId ORDER BY sortOrder ASC")
    suspend fun getLessonsForCourse(courseId: String): List<CourseLessonEntity>

    @Query("SELECT * FROM course_lessons WHERE id = :lessonId LIMIT 1")
    suspend fun getLessonById(lessonId: String): CourseLessonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLesson(lesson: CourseLessonEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLessons(lessons: List<CourseLessonEntity>)

    @Query("UPDATE course_lessons SET title = :title WHERE id = :lessonId")
    suspend fun renameLesson(lessonId: String, title: String)

    @Query("UPDATE course_lessons SET lastPositionMs = :positionMs, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END WHERE id = :lessonId")
    suspend fun updateLessonProgress(lessonId: String, positionMs: Long, durationMs: Long)

    @Query("UPDATE course_lessons SET isCompleted = :completed, completedAt = :completedAt WHERE id = :lessonId")
    suspend fun setLessonCompleted(lessonId: String, completed: Boolean, completedAt: Long?)

    @Query("UPDATE course_lessons SET sortOrder = :sortOrder WHERE id = :lessonId")
    suspend fun updateLessonOrder(lessonId: String, sortOrder: Int)

    @Query("DELETE FROM course_lessons WHERE id = :lessonId")
    suspend fun deleteLessonById(lessonId: String)

    @Query("DELETE FROM course_lessons WHERE courseId = :courseId")
    suspend fun deleteLessonsForCourse(courseId: String)

    @Query("SELECT * FROM course_stats ORDER BY dateKey DESC")
    fun observeAllStats(): Flow<List<CourseStatsEntity>>

    @Query("SELECT * FROM course_stats ORDER BY dateKey DESC")
    suspend fun getAllStats(): List<CourseStatsEntity>

    @Query("SELECT * FROM course_stats WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getStatsForDate(dateKey: String): CourseStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStats(stats: CourseStatsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatsAll(stats: List<CourseStatsEntity>)

    @Transaction
    suspend fun addStudySeconds(dateKey: String, deltaSeconds: Long, nowMs: Long = System.currentTimeMillis()) {
        if (deltaSeconds <= 0L) return
        val existing = getStatsForDate(dateKey)
        val updated = if (existing == null) {
            CourseStatsEntity(dateKey = dateKey, studySeconds = deltaSeconds, lessonsCompletedCount = 0, updatedAt = nowMs)
        } else {
            existing.copy(studySeconds = existing.studySeconds + deltaSeconds, updatedAt = nowMs)
        }
        upsertStats(updated)
    }

    @Transaction
    suspend fun incrementCompletedLessonsStat(dateKey: String, nowMs: Long = System.currentTimeMillis()) {
        val existing = getStatsForDate(dateKey)
        val updated = if (existing == null) {
            CourseStatsEntity(dateKey = dateKey, studySeconds = 0L, lessonsCompletedCount = 1, updatedAt = nowMs)
        } else {
            existing.copy(lessonsCompletedCount = existing.lessonsCompletedCount + 1, updatedAt = nowMs)
        }
        upsertStats(updated)
    }
}

@Dao
interface MovieDao {

    @Query("SELECT * FROM movie_categories ORDER BY sortOrder ASC, createdAt ASC")
    fun observeCategories(): Flow<List<MovieCategoryEntity>>

    @Query("SELECT * FROM movie_categories ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllCategories(): List<MovieCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(category: MovieCategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(categories: List<MovieCategoryEntity>)

    @Query("UPDATE movie_categories SET name = :name WHERE id = :categoryId")
    suspend fun renameCategory(categoryId: String, name: String)

    @Query("DELETE FROM movie_categories WHERE id = :categoryId")
    suspend fun deleteCategoryById(categoryId: String)

    @Query("UPDATE movies SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategoryOnMovies(categoryId: String)

    @Query("SELECT * FROM movies ORDER BY createdAt DESC")
    fun observeAllMovies(): Flow<List<MovieEntity>>

    @Query("SELECT * FROM movies WHERE profileId = :profileId ORDER BY createdAt DESC")
    fun observeMoviesForProfile(profileId: String): Flow<List<MovieEntity>>

    @Query("SELECT * FROM movies ORDER BY createdAt DESC")
    suspend fun getAllMovies(): List<MovieEntity>

    @Query("SELECT * FROM movies WHERE id = :movieId LIMIT 1")
    fun observeMovie(movieId: String): Flow<MovieEntity?>

    @Query("SELECT * FROM movies WHERE id = :movieId LIMIT 1")
    suspend fun getMovieById(movieId: String): MovieEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovie(movie: MovieEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovies(movies: List<MovieEntity>)

    @Query("DELETE FROM movies WHERE profileId = :profileId")
    suspend fun deleteMoviesForProfile(profileId: String)

    @Query("UPDATE movies SET categoryId = :categoryId WHERE id = :movieId")
    suspend fun setMovieCategory(movieId: String, categoryId: String?)

    @Query("UPDATE movies SET title = :title, overview = :overview, posterUriOrUrl = :posterUriOrUrl WHERE id = :movieId")
    suspend fun updateMovieDetails(movieId: String, title: String, overview: String, posterUriOrUrl: String?)

    @Query("UPDATE movies SET lastPositionMs = :positionMs, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END WHERE id = :movieId")
    suspend fun updateMovieProgress(movieId: String, positionMs: Long, durationMs: Long)

    @Query("UPDATE movies SET virtualEpisodeMinutes = :segmentMinutes, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END WHERE id = :movieId")
    suspend fun updateMovieSplitConfig(movieId: String, segmentMinutes: Int?, durationMs: Long)

    @Query("UPDATE movies SET subtitleVttContent = :vtt, subtitleName = :name WHERE id = :movieId")
    suspend fun updateMovieSubtitle(movieId: String, vtt: String?, name: String?)

    @Query("UPDATE movies SET subtitleOffsetY = :offsetY, subtitleFontScale = :fontScale WHERE id = :movieId")
    suspend fun updateMovieSubtitleAppearance(movieId: String, offsetY: Float, fontScale: Float)

    @Query("UPDATE movies SET subtitle2VttContent = :vtt, subtitle2Name = :name WHERE id = :movieId")
    suspend fun updateMovieSubtitle2(movieId: String, vtt: String?, name: String?)

    @Query("UPDATE movies SET subtitle2OffsetY = :offsetY, subtitle2FontScale = :fontScale WHERE id = :movieId")
    suspend fun updateMovieSubtitle2Appearance(movieId: String, offsetY: Float, fontScale: Float)

    @Query("UPDATE movies SET subtitle1Enabled = :slot1Enabled, subtitle2Enabled = :slot2Enabled WHERE id = :movieId")
    suspend fun updateMovieSubtitleEnabled(movieId: String, slot1Enabled: Boolean, slot2Enabled: Boolean)

    @Query("UPDATE movies SET posterUriOrUrl = :posterUriOrUrl WHERE id = :movieId")
    suspend fun updateMoviePoster(movieId: String, posterUriOrUrl: String?)

    @Query("UPDATE movies SET durationMs = :durationMs WHERE id = :movieId")
    suspend fun updateMovieDuration(movieId: String, durationMs: Long)

    @Query("DELETE FROM movies WHERE id = :movieId")
    suspend fun deleteMovieById(movieId: String)

    @Query("SELECT * FROM virtual_episodes ORDER BY episodeNumber ASC")
    fun observeAllVirtualEpisodes(): Flow<List<VirtualEpisodeEntity>>

    @Query("SELECT * FROM virtual_episodes ORDER BY episodeNumber ASC")
    suspend fun getAllVirtualEpisodes(): List<VirtualEpisodeEntity>

    @Query("SELECT * FROM virtual_episodes WHERE movieId = :movieId ORDER BY episodeNumber ASC")
    fun observeVirtualEpisodesForMovie(movieId: String): Flow<List<VirtualEpisodeEntity>>

    @Query("SELECT * FROM virtual_episodes WHERE movieId = :movieId ORDER BY episodeNumber ASC")
    suspend fun getVirtualEpisodesForMovie(movieId: String): List<VirtualEpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVirtualEpisodes(episodes: List<VirtualEpisodeEntity>)

    @Query("UPDATE virtual_episodes SET title = :title, description = :description, coverUriOrUrl = :coverUriOrUrl WHERE id = :episodeId")
    suspend fun updateVirtualEpisodeMeta(episodeId: String, title: String, description: String, coverUriOrUrl: String?)

    @Query("UPDATE virtual_episodes SET title = :title WHERE movieId = :movieId")
    suspend fun updateVirtualEpisodeTitlesForMovie(movieId: String, title: String)

    @Query("UPDATE virtual_episodes SET lastPositionMs = :positionMs WHERE id = :episodeId")
    suspend fun updateVirtualEpisodeProgress(episodeId: String, positionMs: Long)

    @Query("UPDATE virtual_episodes SET isWatched = :watched, watchedAt = :watchedAt WHERE id = :episodeId")
    suspend fun setVirtualEpisodeWatched(episodeId: String, watched: Boolean, watchedAt: Long?)

    @Query("DELETE FROM virtual_episodes WHERE movieId = :movieId")
    suspend fun deleteVirtualEpisodesForMovie(movieId: String)

    // Catalog Movie Virtual Episodes
    @Query("SELECT * FROM catalog_virtual_episodes WHERE profileId = :profileId ORDER BY episodeNumber ASC")
    fun observeCatalogVirtualEpisodesForProfile(profileId: String): Flow<List<CatalogVirtualEpisodeEntity>>

    @Query("SELECT * FROM catalog_virtual_episodes ORDER BY episodeNumber ASC")
    suspend fun getAllCatalogVirtualEpisodes(): List<CatalogVirtualEpisodeEntity>

    @Query("SELECT * FROM catalog_virtual_episodes WHERE profileId = :profileId AND mediaKey = :mediaKey ORDER BY episodeNumber ASC")
    suspend fun getCatalogVirtualEpisodesForMedia(profileId: String, mediaKey: String): List<CatalogVirtualEpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogVirtualEpisodes(episodes: List<CatalogVirtualEpisodeEntity>)

    @Query("UPDATE catalog_virtual_episodes SET lastPositionMs = :positionMs, updatedAt = :updatedAt WHERE id = :episodeId")
    suspend fun updateCatalogVirtualEpisodeProgress(episodeId: String, positionMs: Long, updatedAt: Long)

    @Query("UPDATE catalog_virtual_episodes SET isWatched = :watched, watchedAt = :watchedAt, updatedAt = :updatedAt WHERE id = :episodeId")
    suspend fun setCatalogVirtualEpisodeWatched(episodeId: String, watched: Boolean, watchedAt: Long?, updatedAt: Long)

    @Query("DELETE FROM catalog_virtual_episodes WHERE profileId = :profileId AND mediaKey = :mediaKey")
    suspend fun deleteCatalogVirtualEpisodesForMedia(profileId: String, mediaKey: String)

    @Query("DELETE FROM catalog_virtual_episodes WHERE profileId = :profileId")
    suspend fun deleteCatalogVirtualEpisodesForProfile(profileId: String)

    // Independent Watched Archive (Moviebase / TV Time log)
    @Query("SELECT * FROM watched_archive ORDER BY watchedAt DESC")
    fun observeWatchedArchive(): Flow<List<WatchedArchiveEntity>>

    @Query("SELECT * FROM watched_archive WHERE profileId = :profileId ORDER BY watchedAt DESC")
    fun observeWatchedArchiveForProfile(profileId: String): Flow<List<WatchedArchiveEntity>>

    @Query("SELECT * FROM watched_archive ORDER BY watchedAt DESC")
    suspend fun getAllWatchedArchive(): List<WatchedArchiveEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchedArchive(entry: WatchedArchiveEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchedArchiveAll(entries: List<WatchedArchiveEntity>)

    @Query("DELETE FROM watched_archive WHERE id = :archiveId")
    suspend fun deleteWatchedArchiveById(archiveId: String)

    @Query("DELETE FROM watched_archive WHERE profileId = :profileId")
    suspend fun deleteWatchedArchiveForProfile(profileId: String)
}
