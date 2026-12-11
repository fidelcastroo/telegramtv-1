package com.telegramplus.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.telegramplus.data.local.CatalogVirtualEpisodeEntity
import com.telegramplus.data.local.CourseDao
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.data.local.CourseStatsSummary
import com.telegramplus.data.local.MovieCategoryEntity
import com.telegramplus.data.local.MovieDao
import com.telegramplus.data.local.MovieEntity
import com.telegramplus.data.local.ProfileConstraints
import com.telegramplus.data.local.SettingsStore
import com.telegramplus.data.local.VirtualEpisodeEntity
import com.telegramplus.data.local.WatchedArchiveEntity
import com.telegramplus.media.CoverImageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class CourseLessonInput(
    val title: String,
    val sourceType: String, // "DRIVE" or "LOCAL"
    val driveFileId: String? = null,
    val localUri: String? = null,
    val accountEmail: String? = null,
    val mimeType: String = "video/mp4",
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L
)

data class LessonCompletionBanner(
    val courseId: String,
    val courseTitle: String,
    val lessonTitle: String,
    val completedCount: Int,
    val totalCount: Int,
    val percent: Int,
    val courseJustCompleted: Boolean
)

class CourseRepository(
    private val courseDao: CourseDao,
    private val context: Context? = null
) {

    @Volatile
    var onDataChanged: (() -> Unit)? = null

    private fun notifyChanged() {
        onDataChanged?.invoke()
    }

    val allCoursesFlow: Flow<List<CourseEntity>> = courseDao.observeAllCourses()
    val allLessonsFlow: Flow<List<CourseLessonEntity>> = courseDao.observeAllLessons()

    fun observeCourse(courseId: String): Flow<CourseEntity?> = courseDao.observeCourse(courseId)

    fun observeLessonsForCourse(courseId: String): Flow<List<CourseLessonEntity>> =
        courseDao.observeLessonsForCourse(courseId)

    val statsSummaryFlow: Flow<CourseStatsSummary> = combine(
        courseDao.observeAllStats(),
        courseDao.observeAllLessons(),
        courseDao.observeAllCourses()
    ) { statsList, lessons, courses ->
        val todayKey = todayDateKey()
        val totalSeconds = statsList.sumOf { it.studySeconds }
        val todaySeconds = statsList.firstOrNull { it.dateKey == todayKey }?.studySeconds ?: 0L
        val completedLessons = lessons.count { it.isCompleted }
        val completedCourses = courses.count { it.isCompleted }
        CourseStatsSummary(
            totalStudySeconds = totalSeconds,
            todayStudySeconds = todaySeconds,
            completedLessonsCount = completedLessons,
            totalLessonsCount = lessons.size,
            completedCoursesCount = completedCourses,
            totalCoursesCount = courses.size
        )
    }

    suspend fun createCourse(
        title: String,
        description: String = "",
        accountEmail: String? = null,
        coverUriOrUrl: String? = null,
        initialLessons: List<CourseLessonInput> = emptyList()
    ): CourseEntity {
        val now = System.currentTimeMillis()
        val courseId = UUID.randomUUID().toString()
        val resolvedCustomCover = persistLocalCoverIfNeeded(coverUriOrUrl)
        val fallbackCover = initialLessons.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
        val finalCover = resolvedCustomCover?.takeIf { it.isNotBlank() } ?: fallbackCover
        val course = CourseEntity(
            id = courseId,
            title = title.trim().ifBlank { "Yeni Kurs" },
            description = description.trim(),
            coverUriOrUrl = finalCover,
            accountEmail = accountEmail,
            isCompleted = false,
            createdAt = now,
            updatedAt = now
        )
        courseDao.upsertCourse(course)

        if (initialLessons.isNotEmpty()) {
            val lessonEntities = initialLessons.mapIndexed { idx, input ->
                CourseLessonEntity(
                    id = UUID.randomUUID().toString(),
                    courseId = courseId,
                    title = input.title.trim().ifBlank { "${idx + 1}. Bölüm" },
                    sourceType = input.sourceType,
                    driveFileId = input.driveFileId,
                    localUri = input.localUri,
                    accountEmail = input.accountEmail,
                    mimeType = input.mimeType,
                    thumbnailUrl = input.thumbnailUrl,
                    sortOrder = idx,
                    durationMs = input.durationMs
                )
            }
            courseDao.upsertLessons(lessonEntities)
        }
        notifyChanged()
        return course
    }

    suspend fun addLessonsToCourse(courseId: String, inputs: List<CourseLessonInput>) {
        if (inputs.isEmpty()) return
        val existing = courseDao.getLessonsForCourse(courseId)
        val startOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val newEntities = inputs.mapIndexed { index, input ->
            val order = startOrder + index
            CourseLessonEntity(
                id = UUID.randomUUID().toString(),
                courseId = courseId,
                title = input.title.trim().ifBlank { "${order + 1}. Bölüm" },
                sourceType = input.sourceType,
                driveFileId = input.driveFileId,
                localUri = input.localUri,
                accountEmail = input.accountEmail,
                mimeType = input.mimeType,
                thumbnailUrl = input.thumbnailUrl,
                sortOrder = order,
                durationMs = input.durationMs
            )
        }
        courseDao.upsertLessons(newEntities)
        recomputeCourseCompletion(courseId)
        notifyChanged()
    }

    suspend fun renameCourse(courseId: String, title: String, description: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        courseDao.updateCourseMeta(courseId, clean, description.trim(), System.currentTimeMillis())
        notifyChanged()
    }

    suspend fun updateCourseDetails(
        courseId: String,
        title: String,
        description: String,
        coverUriOrUrl: String?
    ) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val persisted = persistLocalCoverIfNeeded(coverUriOrUrl)
        courseDao.updateCourseDetails(courseId, clean, description.trim(), persisted, System.currentTimeMillis())
        notifyChanged()
    }

    suspend fun updateCourseCover(courseId: String, coverUriOrUrl: String?) {
        val persisted = persistLocalCoverIfNeeded(coverUriOrUrl)
        courseDao.updateCourseCover(courseId, persisted, System.currentTimeMillis())
        notifyChanged()
    }

    suspend fun updateCourseCoverFromBitmap(courseId: String, bitmap: Bitmap): String? {
        val ctx = context ?: return null
        val savedUri = withContext(Dispatchers.IO) {
            val dir = File(ctx.filesDir, "custom_covers").apply { mkdirs() }
            val outFile = File(dir, "course_cover_${UUID.randomUUID()}.jpg")
            val prepared = CoverImageHelper.prepareCoverFromBitmap(bitmap)
            outFile.writeBytes(prepared.fullJpegBytes)
            Uri.fromFile(outFile).toString()
        }
        courseDao.updateCourseCover(courseId, savedUri, System.currentTimeMillis())
        notifyChanged()
        return savedUri
    }

    suspend fun renameLesson(lessonId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        courseDao.renameLesson(lessonId, clean)
        notifyChanged()
    }

    suspend fun moveLesson(courseId: String, lessonId: String, moveUp: Boolean) {
        val lessons = courseDao.getLessonsForCourse(courseId).toMutableList()
        val idx = lessons.indexOfFirst { it.id == lessonId }
        if (idx < 0) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in lessons.indices) return
        val item = lessons.removeAt(idx)
        lessons.add(targetIdx, item)
        lessons.forEachIndexed { index, lesson ->
            courseDao.updateLessonOrder(lesson.id, index)
        }
        notifyChanged()
    }

    suspend fun reorderLessons(courseId: String, orderedIds: List<String>) {
        orderedIds.forEachIndexed { index, id ->
            courseDao.updateLessonOrder(id, index)
        }
        notifyChanged()
    }

    suspend fun deleteLesson(courseId: String, lessonId: String) {
        courseDao.deleteLessonById(lessonId)
        val remaining = courseDao.getLessonsForCourse(courseId)
        remaining.forEachIndexed { idx, l ->
            if (l.sortOrder != idx) courseDao.updateLessonOrder(l.id, idx)
        }
        recomputeCourseCompletion(courseId)
        notifyChanged()
    }

    suspend fun deleteCourse(courseId: String) {
        courseDao.deleteLessonsForCourse(courseId)
        courseDao.deleteCourseById(courseId)
        notifyChanged()
    }

    suspend fun updateLessonProgress(lessonId: String, positionMs: Long, durationMs: Long) {
        courseDao.updateLessonProgress(lessonId, positionMs.coerceAtLeast(0L), durationMs.coerceAtLeast(0L))
        notifyChanged()
    }

    suspend fun markLessonCompleted(
        lessonId: String,
        completed: Boolean = true
    ): LessonCompletionBanner? {
        val lesson = courseDao.getLessonById(lessonId) ?: return null
        val now = System.currentTimeMillis()
        val wasCompleted = lesson.isCompleted
        courseDao.setLessonCompleted(lessonId, completed, if (completed) now else null)
        if (completed && !wasCompleted) {
            courseDao.incrementCompletedLessonsStat(todayDateKey(), now)
        }
        val course = courseDao.getCourseById(lesson.courseId)
        val allLessons = courseDao.getLessonsForCourse(lesson.courseId)
        val totalCount = allLessons.size.coerceAtLeast(1)
        val completedCount = allLessons.count { it.isCompleted }
        val allDone = allLessons.isNotEmpty() && completedCount == allLessons.size
        courseDao.setCourseCompleted(lesson.courseId, allDone, now)
        notifyChanged()

        return if (completed && !wasCompleted) {
            val pct = ((completedCount * 100f) / totalCount.toFloat()).toInt().coerceIn(0, 100)
            LessonCompletionBanner(
                courseId = lesson.courseId,
                courseTitle = course?.title ?: "Kurs",
                lessonTitle = lesson.title,
                completedCount = completedCount,
                totalCount = totalCount,
                percent = pct,
                courseJustCompleted = allDone
            )
        } else {
            null
        }
    }

    private suspend fun recomputeCourseCompletion(courseId: String) {
        val allLessons = courseDao.getLessonsForCourse(courseId)
        val allDone = allLessons.isNotEmpty() && allLessons.all { it.isCompleted }
        courseDao.setCourseCompleted(courseId, allDone, System.currentTimeMillis())
    }

    // Rewatching or re-listening an already completed lesson NEVER adds study seconds to statistics.
    suspend fun recordCourseStudySecondsForLesson(lessonId: String?, seconds: Long) {
        if (seconds <= 0L) return
        if (lessonId != null) {
            val lesson = courseDao.getLessonById(lessonId)
            if (lesson?.isCompleted == true) return
        }
        courseDao.addStudySeconds(todayDateKey(), seconds)
        notifyChanged()
    }

    suspend fun recordCourseStudySeconds(seconds: Long) {
        recordCourseStudySecondsForLesson(null, seconds)
    }

    suspend fun getLessonsForCourse(courseId: String): List<CourseLessonEntity> =
        courseDao.getLessonsForCourse(courseId)

    private suspend fun persistLocalCoverIfNeeded(source: String?): String? = withContext(Dispatchers.IO) {
        if (source.isNullOrBlank()) return@withContext null
        val ctx = context ?: return@withContext source
        if (!source.startsWith("content://")) return@withContext source
        return@withContext runCatching {
            val dir = File(ctx.filesDir, "custom_covers").apply { mkdirs() }
            val outFile = File(dir, "course_${UUID.randomUUID()}.jpg")
            ctx.contentResolver.openInputStream(Uri.parse(source))?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            } ?: return@withContext source
            Uri.fromFile(outFile).toString()
        }.getOrDefault(source)
    }

    private fun todayDateKey(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MovieRepository(
    private val movieDao: MovieDao,
    private val context: Context,
    private val settingsStore: SettingsStore? = null
) {
    @Volatile
    var onDataChanged: (() -> Unit)? = null

    private fun notifyChanged() {
        onDataChanged?.invoke()
    }

    private val activeProfileIdFlow: Flow<String> = (settingsStore?.settingsFlow
        ?.map { it.activeProfileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID } }
        ?.distinctUntilChanged())
        ?: flowOf(ProfileConstraints.DEFAULT_PROFILE_ID)

    private suspend fun currentProfileId(): String =
        settingsStore?.current()?.activeProfileId?.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
            ?: ProfileConstraints.DEFAULT_PROFILE_ID

    val categoriesFlow: Flow<List<MovieCategoryEntity>> = movieDao.observeCategories()
    val moviesFlow: Flow<List<MovieEntity>> = activeProfileIdFlow.flatMapLatest { pid ->
        movieDao.observeMoviesForProfile(pid)
    }
    val allVirtualEpisodesFlow: Flow<List<VirtualEpisodeEntity>> = movieDao.observeAllVirtualEpisodes()
    val allCatalogVirtualEpisodesFlow: Flow<List<CatalogVirtualEpisodeEntity>> = activeProfileIdFlow.flatMapLatest { pid ->
        movieDao.observeCatalogVirtualEpisodesForProfile(pid)
    }
    val watchedArchiveFlow: Flow<List<WatchedArchiveEntity>> = activeProfileIdFlow.flatMapLatest { pid ->
        movieDao.observeWatchedArchiveForProfile(pid)
    }

    fun observeMovie(movieId: String): Flow<MovieEntity?> = movieDao.observeMovie(movieId)
    fun observeVirtualEpisodes(movieId: String): Flow<List<VirtualEpisodeEntity>> =
        movieDao.observeVirtualEpisodesForMovie(movieId)

    suspend fun createCategory(name: String): MovieCategoryEntity? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val cat = MovieCategoryEntity(
            id = UUID.randomUUID().toString(),
            name = clean,
            sortOrder = 0,
            createdAt = System.currentTimeMillis()
        )
        movieDao.upsertCategory(cat)
        notifyChanged()
        return cat
    }

    suspend fun renameCategory(categoryId: String, name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            movieDao.renameCategory(categoryId, clean)
            notifyChanged()
        }
    }

    suspend fun deleteCategory(categoryId: String) {
        movieDao.clearCategoryOnMovies(categoryId)
        movieDao.deleteCategoryById(categoryId)
        notifyChanged()
    }

    suspend fun addMovie(
        title: String,
        overview: String,
        categoryId: String?,
        sourceType: String,
        driveFileId: String?,
        localUri: String?,
        accountEmail: String?,
        mimeType: String,
        posterUriOrUrl: String?,
        durationMs: Long,
        virtualSegmentMinutes: Int? = null
    ): MovieEntity {
        val id = UUID.randomUUID().toString()
        val persistedPoster = persistLocalPosterSnapshotIfNeeded(posterUriOrUrl)
        val movie = MovieEntity(
            id = id,
            title = title.trim().ifBlank { "Adsız Film" },
            overview = overview.trim(),
            categoryId = categoryId,
            sourceType = sourceType,
            driveFileId = driveFileId,
            localUri = localUri,
            accountEmail = accountEmail,
            mimeType = mimeType,
            posterUriOrUrl = persistedPoster,
            durationMs = durationMs.coerceAtLeast(0L),
            virtualEpisodeMinutes = virtualSegmentMinutes,
            profileId = currentProfileId()
        )
        movieDao.upsertMovie(movie)
        if (virtualSegmentMinutes != null && virtualSegmentMinutes > 0 && durationMs > 0L) {
            generateVirtualEpisodes(id, durationMs, virtualSegmentMinutes)
        }
        notifyChanged()
        return movie
    }

    suspend fun assignMovieCategory(movieId: String, categoryId: String?) {
        movieDao.setMovieCategory(movieId, categoryId)
        notifyChanged()
    }

    suspend fun updateMovieDetails(movieId: String, title: String, overview: String, posterUriOrUrl: String?) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val persistedPoster = persistLocalPosterSnapshotIfNeeded(posterUriOrUrl)
        movieDao.updateMovieDetails(movieId, clean, overview.trim(), persistedPoster)
        movieDao.updateVirtualEpisodeTitlesForMovie(movieId, clean)
        notifyChanged()
    }

    suspend fun updateMoviePoster(movieId: String, posterUriOrUrl: String?): String? {
        val persisted = persistLocalPosterSnapshotIfNeeded(posterUriOrUrl)
        movieDao.updateMoviePoster(movieId, persisted)
        notifyChanged()
        return persisted
    }

    suspend fun updateMoviePosterFromBitmap(movieId: String, bitmap: Bitmap): String {
        val savedUri = withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "custom_covers").apply { mkdirs() }
            val outFile = File(dir, "movie_poster_${UUID.randomUUID()}.jpg")
            val prepared = CoverImageHelper.prepareCoverFromBitmap(bitmap)
            outFile.writeBytes(prepared.fullJpegBytes)
            Uri.fromFile(outFile).toString()
        }
        movieDao.updateMoviePoster(movieId, savedUri)
        notifyChanged()
        return savedUri
    }

    suspend fun updateMovieProgress(movieId: String, positionMs: Long, durationMs: Long) {
        movieDao.updateMovieProgress(movieId, positionMs.coerceAtLeast(0L), durationMs.coerceAtLeast(0L))
        notifyChanged()
    }

    suspend fun updateVirtualEpisodeProgress(episodeId: String, positionMs: Long) {
        movieDao.updateVirtualEpisodeProgress(episodeId, positionMs.coerceAtLeast(0L))
        notifyChanged()
    }

    suspend fun saveMovieSubtitleForSlot(
        movieId: String,
        slot: Int,
        vttContent: String?,
        subtitleName: String?
    ) {
        if (slot == 2) {
            movieDao.updateMovieSubtitle2(movieId, vttContent, subtitleName)
        } else {
            movieDao.updateMovieSubtitle(movieId, vttContent, subtitleName)
        }
        notifyChanged()
    }

    suspend fun saveMovieSubtitle(movieId: String, vttContent: String?, subtitleName: String?) {
        saveMovieSubtitleForSlot(movieId, 1, vttContent, subtitleName)
    }

    suspend fun updateSubtitleAppearanceForSlot(
        movieId: String,
        slot: Int,
        offsetY: Float,
        fontScale: Float
    ) {
        val clampedY = offsetY.coerceIn(0.03f, 0.85f)
        val clampedScale = fontScale.coerceIn(0.75f, 1.85f)
        if (slot == 2) {
            movieDao.updateMovieSubtitle2Appearance(movieId, clampedY, clampedScale)
        } else {
            movieDao.updateMovieSubtitleAppearance(movieId, clampedY, clampedScale)
        }
        notifyChanged()
    }

    suspend fun updateSubtitleAppearance(movieId: String, offsetY: Float, fontScale: Float) {
        updateSubtitleAppearanceForSlot(movieId, 1, offsetY, fontScale)
    }

    suspend fun updateSubtitleEnabled(movieId: String, slot1Enabled: Boolean, slot2Enabled: Boolean) {
        movieDao.updateMovieSubtitleEnabled(movieId, slot1Enabled, slot2Enabled)
        notifyChanged()
    }

    suspend fun updateMovieDuration(movieId: String, durationMs: Long) {
        if (durationMs > 0L) {
            movieDao.updateMovieDuration(movieId, durationMs)
            notifyChanged()
        }
    }

    suspend fun generateVirtualEpisodes(
        movieId: String,
        totalDurationMs: Long,
        segmentMinutes: Int
    ): List<VirtualEpisodeEntity> {
        val safeMinutes = segmentMinutes.coerceIn(1, 600)
        val safeDuration = totalDurationMs.coerceAtLeast(safeMinutes * 60_000L)
        val movieTitle = movieDao.getMovieById(movieId)?.title?.trim().orEmpty()
        val episodes = computeVirtualSlices(movieId, safeDuration, safeMinutes, movieTitle)
        movieDao.deleteVirtualEpisodesForMovie(movieId)
        movieDao.upsertVirtualEpisodes(episodes)
        movieDao.updateMovieSplitConfig(movieId, safeMinutes, safeDuration)
        notifyChanged()
        return episodes
    }

    suspend fun clearVirtualEpisodes(movieId: String) {
        movieDao.deleteVirtualEpisodesForMovie(movieId)
        movieDao.updateMovieSplitConfig(movieId, null, 0L)
        notifyChanged()
    }

    suspend fun updateVirtualEpisodeMeta(
        episodeId: String,
        title: String,
        description: String,
        coverUriOrUrl: String?
    ) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val persisted = persistLocalPosterSnapshotIfNeeded(coverUriOrUrl)
        movieDao.updateVirtualEpisodeMeta(episodeId, clean, description.trim(), persisted)
        notifyChanged()
    }

    suspend fun markVirtualEpisodeWatched(episodeId: String, watched: Boolean) {
        movieDao.setVirtualEpisodeWatched(episodeId, watched, if (watched) System.currentTimeMillis() else null)
        notifyChanged()
    }

    suspend fun generateCatalogVirtualEpisodes(
        mediaKey: String,
        title: String,
        totalDurationMs: Long,
        segmentMinutes: Int
    ): List<CatalogVirtualEpisodeEntity> {
        val profileId = currentProfileId()
        val safeMinutes = segmentMinutes.coerceIn(1, 600)
        val safeDuration = totalDurationMs.coerceAtLeast(safeMinutes * 60_000L)
        val cleanTitle = title.trim().ifBlank { "Film" }
        val now = System.currentTimeMillis()
        val slices = computeVirtualSlices(mediaKey, safeDuration, safeMinutes, cleanTitle).map { slice ->
            CatalogVirtualEpisodeEntity(
                id = "${profileId}::${slice.id}",
                profileId = profileId,
                mediaKey = mediaKey,
                title = cleanTitle,
                episodeNumber = slice.episodeNumber,
                episodeTitle = cleanTitle,
                startMs = slice.startMs,
                endMs = slice.endMs,
                lastPositionMs = 0L,
                isWatched = false,
                watchedAt = null,
                segmentMinutes = safeMinutes,
                totalDurationMs = safeDuration,
                updatedAt = now
            )
        }
        movieDao.deleteCatalogVirtualEpisodesForMedia(profileId, mediaKey)
        movieDao.upsertCatalogVirtualEpisodes(slices)
        notifyChanged()
        return slices
    }

    suspend fun clearCatalogVirtualEpisodes(mediaKey: String) {
        val profileId = currentProfileId()
        movieDao.deleteCatalogVirtualEpisodesForMedia(profileId, mediaKey)
        notifyChanged()
    }

    suspend fun updateCatalogVirtualEpisodeProgress(episodeId: String, positionMs: Long) {
        movieDao.updateCatalogVirtualEpisodeProgress(
            episodeId = episodeId,
            positionMs = positionMs.coerceAtLeast(0L),
            updatedAt = System.currentTimeMillis()
        )
        notifyChanged()
    }

    suspend fun markCatalogVirtualEpisodeWatched(episodeId: String, watched: Boolean) {
        val now = System.currentTimeMillis()
        movieDao.setCatalogVirtualEpisodeWatched(
            episodeId = episodeId,
            watched = watched,
            watchedAt = if (watched) now else null,
            updatedAt = now
        )
        notifyChanged()
    }

    suspend fun deleteMovie(movieId: String) {
        movieDao.deleteVirtualEpisodesForMovie(movieId)
        movieDao.deleteMovieById(movieId)
        notifyChanged()
        // Intentionally NEVER touches watched_archive — archive is completely independent!
    }

    // Archives a watched entry independently from source video / Drive file.
    suspend fun addToWatchedArchive(
        movie: MovieEntity,
        categoryName: String?
    ): WatchedArchiveEntity {
        val cachedPoster = persistLocalPosterSnapshotIfNeeded(movie.posterUriOrUrl)
        val durationMin = if (movie.durationMs > 0L) (movie.durationMs / 60_000L).toInt().coerceAtLeast(1) else 0
        val entry = WatchedArchiveEntity(
            id = UUID.randomUUID().toString(),
            title = movie.title,
            posterUriOrUrl = cachedPoster ?: movie.posterUriOrUrl,
            durationMinutes = durationMin,
            overview = movie.overview,
            categoryName = categoryName,
            profileId = movie.profileId.ifBlank { currentProfileId() },
            watchedAt = System.currentTimeMillis()
        )
        movieDao.upsertWatchedArchive(entry)
        notifyChanged()
        return entry
    }

    suspend fun addManualWatchedArchive(
        title: String,
        durationMinutes: Int,
        overview: String,
        posterUriOrUrl: String?,
        categoryName: String? = null
    ): WatchedArchiveEntity {
        val cachedPoster = persistLocalPosterSnapshotIfNeeded(posterUriOrUrl)
        val entry = WatchedArchiveEntity(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { "İzlenen Film" },
            posterUriOrUrl = cachedPoster ?: posterUriOrUrl,
            durationMinutes = durationMinutes.coerceAtLeast(0),
            overview = overview.trim(),
            categoryName = categoryName,
            profileId = currentProfileId(),
            watchedAt = System.currentTimeMillis()
        )
        movieDao.upsertWatchedArchive(entry)
        notifyChanged()
        return entry
    }

    suspend fun removeFromWatchedArchive(archiveId: String) {
        movieDao.deleteWatchedArchiveById(archiveId)
        notifyChanged()
    }

    private suspend fun persistLocalPosterSnapshotIfNeeded(source: String?): String? = withContext(Dispatchers.IO) {
        if (source.isNullOrBlank()) return@withContext null
        if (!source.startsWith("content://")) return@withContext source
        return@withContext runCatching {
            val archiveDir = File(context.filesDir, "custom_covers").apply { mkdirs() }
            val outFile = File(archiveDir, "poster_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(Uri.parse(source))?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            } ?: return@withContext source
            Uri.fromFile(outFile).toString()
        }.getOrDefault(source)
    }

    suspend fun normalizeVirtualEpisodeTitlesToMovieTitles(forceSyncAll: Boolean = false): Boolean {
        val moviesById = movieDao.getAllMovies().associateBy { it.id }
        val updatedVeps = movieDao.getAllVirtualEpisodes().mapNotNull { ep ->
            val parentTitle = moviesById[ep.movieId]?.title?.trim().orEmpty()
            if (parentTitle.isNotEmpty() &&
                ep.title != parentTitle &&
                (forceSyncAll || isLegacyAutoEpisodeTitle(ep.title))
            ) {
                ep.copy(title = parentTitle)
            } else {
                null
            }
        }
        if (updatedVeps.isNotEmpty()) {
            movieDao.upsertVirtualEpisodes(updatedVeps)
        }

        val updatedCatVeps = movieDao.getAllCatalogVirtualEpisodes().mapNotNull { catEp ->
            val parentTitle = catEp.title.trim()
            if (parentTitle.isNotEmpty() &&
                catEp.episodeTitle != parentTitle &&
                (forceSyncAll || isLegacyAutoEpisodeTitle(catEp.episodeTitle))
            ) {
                catEp.copy(episodeTitle = parentTitle, updatedAt = System.currentTimeMillis())
            } else {
                null
            }
        }
        if (updatedCatVeps.isNotEmpty()) {
            movieDao.upsertCatalogVirtualEpisodes(updatedCatVeps)
        }

        val changed = updatedVeps.isNotEmpty() || updatedCatVeps.isNotEmpty()
        if (changed) {
            notifyChanged()
        }
        return changed
    }

    companion object {
        private val LEGACY_AUTO_EPISODE_REGEX = Regex("""^(\d+\.\s*Bölüm|Bölüm\s*\d+)$""", RegexOption.IGNORE_CASE)

        fun isLegacyAutoEpisodeTitle(rawTitle: String?): Boolean {
            val trimmed = rawTitle?.trim().orEmpty()
            return trimmed.isEmpty() || LEGACY_AUTO_EPISODE_REGEX.matches(trimmed)
        }

        // Pure deterministic virtual episode calculator — does zero file cutting/rendering.
        fun computeVirtualSlices(
            movieId: String,
            totalDurationMs: Long,
            segmentMinutes: Int,
            movieTitle: String = ""
        ): List<VirtualEpisodeEntity> {
            val stepMs = segmentMinutes.coerceAtLeast(1).toLong() * 60_000L
            val safeTotal = totalDurationMs.coerceAtLeast(stepMs)
            val resolvedTitle = movieTitle.trim().ifBlank { "Film" }
            val result = ArrayList<VirtualEpisodeEntity>()
            var start = 0L
            var epNum = 1
            while (start < safeTotal) {
                val end = minOf(start + stepMs, safeTotal)
                result.add(
                    VirtualEpisodeEntity(
                        id = "${movieId}_ep_$epNum",
                        movieId = movieId,
                        episodeNumber = epNum,
                        title = resolvedTitle,
                        description = "",
                        coverUriOrUrl = null,
                        startMs = start,
                        endMs = end,
                        lastPositionMs = 0L,
                        isWatched = false,
                        watchedAt = null
                    )
                )
                if (end >= safeTotal) break
                start = end
                epNum++
            }
            return result
        }
    }
}
