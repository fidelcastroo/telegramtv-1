package com.telegramplus.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.telegramplus.TelegramTvApplication
import com.telegramplus.cast.CastSessionState
import com.telegramplus.cast.DiscoveredCastDevice
import com.telegramplus.data.local.AudioEnhancementMode
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.data.local.CourseStatsSummary
import com.telegramplus.data.local.CustomPlaylistItemEntity
import com.telegramplus.data.local.MovieCategoryEntity
import com.telegramplus.data.local.MovieEntity
import com.telegramplus.data.local.ProfileConstraints
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.VirtualEpisodeEntity
import com.telegramplus.data.local.WatchedArchiveEntity
import com.telegramplus.data.repository.CourseLessonInput
import com.telegramplus.data.repository.LessonCompletionBanner
import com.telegramplus.data.repository.OnlineSubtitleRepository
import com.telegramplus.data.repository.OnlineSubtitleResult
import com.telegramplus.insights.PlaylistTargetItem
import com.telegramplus.insights.PlaylistWithItems
import com.telegramplus.media.Media3PlayerFactory
import com.telegramplus.media.SubtitleConverter
import com.telegramplus.service.CourseAudioPlaybackService
import com.telegramplus.service.CourseAudioState
import com.telegramplus.service.StreamProxyForegroundService
import com.telegramplus.telegram.TelegramVfsIndexSerializer
import com.telegramplus.util.DetectedMediaKind
import com.telegramplus.util.MediaTypeDetector
import com.telegramplus.util.MimeTypeResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class TelegramVideoPickerState(
    val isOpen: Boolean = false,
    val isImageMode: Boolean = false,
    val breadcrumbs: List<FolderCrumb> = listOf(FolderCrumb("/", "TG TV+ Storage")),
    val folders: List<TelegramVfsFileEntity> = emptyList(),
    val videos: List<TelegramVfsFileEntity> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
) {
    val currentFolder: FolderCrumb
        get() = breadcrumbs.lastOrNull() ?: FolderCrumb("/", "TG TV+ Storage")
}

@Immutable
data class OnlineSubtitleSearchState(
    val isOpen: Boolean = false,
    val targetSlot: Int = 1,
    val query: String = "",
    val languageFilter: String = "all",
    val isSearching: Boolean = false,
    val downloadingId: String? = null,
    val results: List<OnlineSubtitleResult> = emptyList(),
    val error: String? = null
)

@Immutable
data class ActiveCourseVideoSession(
    val course: CourseEntity,
    val lessons: List<CourseLessonEntity>,
    val currentLesson: CourseLessonEntity,
    val streamUrl: String,
    val startPositionMs: Long
)

@Immutable
data class ActiveMovieSession(
    val movie: MovieEntity,
    val episodes: List<VirtualEpisodeEntity>,
    val activeEpisode: VirtualEpisodeEntity?,
    val streamUrl: String,
    val startPositionMs: Long,
    val isLocalTrimmedEpisode: Boolean = false
)

class CourseAndMovieViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TelegramTvApplication
    private val container = app.container

    // Courses flows
    val courses: StateFlow<List<CourseEntity>> = container.courseRepository.allCoursesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allLessons: StateFlow<List<CourseLessonEntity>> = container.courseRepository.allLessonsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val courseStats: StateFlow<CourseStatsSummary> = container.courseRepository.statsSummaryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CourseStatsSummary())

    val courseAudioState: StateFlow<CourseAudioState> = CourseAudioPlaybackService.liveState

    val audioEnhancementMode: StateFlow<AudioEnhancementMode> = container.settingsStore.settingsFlow
        .map { AudioEnhancementMode.DOLBY_ATMOS }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AudioEnhancementMode.DOLBY_ATMOS)

    private val _isAudioPlayerExpanded = MutableStateFlow(false)
    val isAudioPlayerExpanded: StateFlow<Boolean> = _isAudioPlayerExpanded.asStateFlow()

    private val _completionBanner = MutableStateFlow<LessonCompletionBanner?>(null)
    val completionBanner: StateFlow<LessonCompletionBanner?> = _completionBanner.asStateFlow()

    // Movies flows
    val categories: StateFlow<List<MovieCategoryEntity>> = container.movieRepository.categoriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val movies: StateFlow<List<MovieEntity>> = container.movieRepository.moviesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allVirtualEpisodes: StateFlow<List<VirtualEpisodeEntity>> = container.movieRepository.allVirtualEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchedArchive: StateFlow<List<WatchedArchiveEntity>> = container.movieRepository.watchedArchiveFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Pickers & Active Player Sessions
    private val _telegramPicker = MutableStateFlow(TelegramVideoPickerState())
    val telegramPicker: StateFlow<TelegramVideoPickerState> = _telegramPicker.asStateFlow()

    private val _onlineSubSearch = MutableStateFlow(OnlineSubtitleSearchState())
    val onlineSubSearch: StateFlow<OnlineSubtitleSearchState> = _onlineSubSearch.asStateFlow()

    private val _activeCourseSession = MutableStateFlow<ActiveCourseVideoSession?>(null)
    val activeCourseSession: StateFlow<ActiveCourseVideoSession?> = _activeCourseSession.asStateFlow()

    private val _activeMovieSession = MutableStateFlow<ActiveMovieSession?>(null)
    val activeMovieSession: StateFlow<ActiveMovieSession?> = _activeMovieSession.asStateFlow()

    private val _playlistPickerTarget = MutableStateFlow<PlaylistTargetItem?>(null)
    val playlistPickerTarget: StateFlow<PlaylistTargetItem?> = _playlistPickerTarget.asStateFlow()

    val castSessionState: StateFlow<CastSessionState> = container.castToTvManager.state

    private val activeProfileIdFlow = container.settingsStore.settingsFlow
        .map { it.activeProfileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID } }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val playlistsWithItems: StateFlow<List<PlaylistWithItems>> = activeProfileIdFlow
        .flatMapLatest { pid ->
            container.userInsightsRepository.ensurePresetPlaylists(pid)
            combine(
                container.userInsightsRepository.observePlaylists(pid),
                container.userInsightsRepository.observePlaylistItems(pid)
            ) { lists, items ->
                val byPlaylist = items.groupBy { it.playlistId }
                lists.map { pl ->
                    PlaylistWithItems(
                        playlist = pl,
                        items = byPlaylist[pl.id].orEmpty()
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _episodeDownloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val episodeDownloadProgress: StateFlow<Map<String, Float>> = _episodeDownloadProgress.asStateFlow()
    private val _episodeDownloadErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val episodeDownloadErrors: StateFlow<Map<String, String>> = _episodeDownloadErrors.asStateFlow()
    private val episodeDownloadJobs = ConcurrentHashMap<String, Job>()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            container.courseCompletionEvents.collect { banner ->
                showCompletionBanner(banner)
            }
        }
    }

    private fun showCompletionBanner(banner: LessonCompletionBanner) {
        _completionBanner.value = banner
        viewModelScope.launch {
            delay(5_500L)
            if (_completionBanner.value == banner) {
                _completionBanner.value = null
            }
        }
    }

    fun dismissCompletionBanner() {
        _completionBanner.value = null
    }

    // =====================================================================
    // TELEGRAM (TELEGRIVE VFS) MEDIA PICKER
    // =====================================================================

    fun openTelegramVideoPicker(imagesOnly: Boolean = false) {
        _telegramPicker.value = TelegramVideoPickerState(isOpen = true, isImageMode = imagesOnly)
        loadTelegramPickerFolder("/")
    }

    fun closeTelegramVideoPicker() {
        _telegramPicker.value = TelegramVideoPickerState(isOpen = false)
    }

    fun openTelegramPickerFolder(folder: TelegramVfsFileEntity) {
        val nextPath = TelegramVfsIndexSerializer.childFolderPath(folder.folderPath, folder.fileName)
        _telegramPicker.update {
            it.copy(
                breadcrumbs = it.breadcrumbs + FolderCrumb(nextPath, folder.fileName),
                folders = emptyList(),
                videos = emptyList()
            )
        }
        loadTelegramPickerFolder(nextPath)
    }

    fun navigateTelegramPickerBreadcrumb(index: Int) {
        val next = _telegramPicker.value.breadcrumbs.take((index + 1).coerceAtLeast(1))
        _telegramPicker.update { it.copy(breadcrumbs = next, folders = emptyList(), videos = emptyList()) }
        loadTelegramPickerFolder(next.last().id)
    }

    private fun loadTelegramPickerFolder(folderPath: String) {
        val imagesOnly = _telegramPicker.value.isImageMode
        viewModelScope.launch {
            _telegramPicker.update { it.copy(isLoading = true, error = null) }
            try {
                val entries = container.telegramVfsRepository.listFolderEntries(folderPath)
                val folders = entries.filter { it.isFolder }
                val items = if (imagesOnly) {
                    entries.filter { !it.isFolder && isLikelyImage(it.fileName, it.mimeType) }
                } else {
                    entries.filter { !it.isFolder && isLikelyAudioOrVideo(it.fileName, it.mimeType) }
                }
                _telegramPicker.update {
                    it.copy(folders = folders, videos = items, isLoading = false, error = null)
                }
            } catch (e: Exception) {
                _telegramPicker.update {
                    it.copy(isLoading = false, error = e.message ?: "Telegram klasörü yüklenemedi")
                }
            }
        }
    }

    private fun isLikelyAudioOrVideo(name: String, mime: String?): Boolean {
        return MediaTypeDetector.isAudioOrVideo(fileName = name, mimeType = mime)
    }

    private fun isLikelyImage(name: String, mime: String?): Boolean {
        return MediaTypeDetector.isImage(fileName = name, mimeType = mime)
    }

    fun resolveLocalFileInputs(uris: List<Uri>): List<CourseLessonInput> {
        val cr = app.contentResolver
        return uris.mapIndexed { idx, uri ->
            runCatching {
                cr.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            var displayName = "Bölüm ${idx + 1}"
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0) {
                        c.getString(col)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                }
            }
            val cleanTitle = displayName.substringBeforeLast('.').ifBlank { displayName }
            val mime = MimeTypeResolver.resolve(displayName, cr.getType(uri))
            CourseLessonInput(
                title = cleanTitle,
                sourceType = "LOCAL",
                localUri = uri.toString(),
                mimeType = mime
            )
        }
    }

    fun telegramFilesToLessonInputs(files: List<TelegramVfsFileEntity>): List<CourseLessonInput> {
        return files.map { tgFile ->
            val cleanTitle = tgFile.fileName.substringBeforeLast('.').ifBlank { tgFile.fileName }
            CourseLessonInput(
                title = cleanTitle,
                sourceType = "TELEGRAM",
                driveFileId = tgFile.fileId,
                accountEmail = "telegram",
                mimeType = MimeTypeResolver.resolve(tgFile.fileName, tgFile.mimeType),
                thumbnailUrl = null,
                durationMs = 0L
            )
        }
    }

    // =====================================================================
    // MODULE 1: COURSE OPERATIONS & PLAYBACK
    // =====================================================================

    fun createCourse(
        title: String,
        description: String,
        coverUriOrUrl: String?,
        lessons: List<CourseLessonInput>
    ) {
        viewModelScope.launch {
            container.courseRepository.createCourse(
                title = title,
                description = description,
                accountEmail = "telegram",
                coverUriOrUrl = coverUriOrUrl,
                initialLessons = lessons
            )
            _messages.emit("\"$title\" kursu oluşturuldu (${lessons.size} bölüm)")
        }
    }

    fun addLessonsToCourse(courseId: String, lessons: List<CourseLessonInput>) {
        viewModelScope.launch {
            container.courseRepository.addLessonsToCourse(courseId, lessons)
            _messages.emit("${lessons.size} bölüm kursa eklendi")
        }
    }

    fun updateCourseDetails(
        courseId: String,
        title: String,
        description: String,
        coverUriOrUrl: String?
    ) {
        viewModelScope.launch {
            container.courseRepository.updateCourseDetails(courseId, title, description, coverUriOrUrl)
            val updated = container.database.courseDao().getCourseById(courseId)
            if (updated != null) {
                _activeCourseSession.update { sess ->
                    if (sess != null && sess.course.id == courseId) sess.copy(course = updated) else sess
                }
                CourseAudioPlaybackService.updateCourseInfoIfActive(
                    courseId = courseId,
                    newTitle = updated.title,
                    coverUriOrUrl = updated.coverUriOrUrl
                )
            }
            _messages.emit("Kurs bilgileri güncellendi")
        }
    }

    fun updateCourseCoverFromUri(courseId: String, uri: Uri, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            container.courseRepository.updateCourseCover(courseId, uri.toString())
            val updated = container.database.courseDao().getCourseById(courseId)
            if (updated != null) {
                _activeCourseSession.update { sess ->
                    if (sess != null && sess.course.id == courseId) sess.copy(course = updated) else sess
                }
            }
            _messages.emit("Kurs kapağı güncellendi")
            onDone()
        }
    }

    fun updateCourseCoverFromBitmap(courseId: String, bitmap: Bitmap, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            container.courseRepository.updateCourseCoverFromBitmap(courseId, bitmap)
            val updated = container.database.courseDao().getCourseById(courseId)
            if (updated != null) {
                _activeCourseSession.update { sess ->
                    if (sess != null && sess.course.id == courseId) sess.copy(course = updated) else sess
                }
            }
            _messages.emit("Sahneden yakalanan kurs kapağı kaydedildi")
            onDone()
        }
    }

    fun removeCourseCover(courseId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            container.courseRepository.updateCourseCover(courseId, null)
            val updated = container.database.courseDao().getCourseById(courseId)
            if (updated != null) {
                _activeCourseSession.update { sess ->
                    if (sess != null && sess.course.id == courseId) sess.copy(course = updated) else sess
                }
            }
            _messages.emit("Özel kurs kapağı kaldırıldı")
            onDone()
        }
    }

    fun renameLesson(lessonId: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            container.courseRepository.renameLesson(lessonId, clean)
            _activeCourseSession.update { sess ->
                if (sess == null) null
                else {
                    val updatedLessons = sess.lessons.map {
                        if (it.id == lessonId) it.copy(title = clean) else it
                    }
                    val updatedCurrent = if (sess.currentLesson.id == lessonId) {
                        sess.currentLesson.copy(title = clean)
                    } else sess.currentLesson
                    sess.copy(lessons = updatedLessons, currentLesson = updatedCurrent)
                }
            }
            CourseAudioPlaybackService.updateLessonTitleIfActive(lessonId, clean)
        }
    }

    fun moveLesson(courseId: String, lessonId: String, moveUp: Boolean) {
        viewModelScope.launch {
            container.courseRepository.moveLesson(courseId, lessonId, moveUp)
        }
    }

    fun deleteLesson(courseId: String, lessonId: String) {
        viewModelScope.launch {
            container.courseRepository.deleteLesson(courseId, lessonId)
        }
    }

    fun deleteCourse(courseId: String) {
        viewModelScope.launch {
            if (courseAudioState.value.courseId == courseId) {
                _isAudioPlayerExpanded.value = false
                CourseAudioPlaybackService.stopServicePlayback(app)
            }
            container.courseRepository.deleteCourse(courseId)
            _messages.emit("Kurs silindi")
        }
    }

    fun playCourseLesson(course: CourseEntity, lesson: CourseLessonEntity, overridePosMs: Long = -1L) {
        viewModelScope.launch {
            val lessons = container.courseRepository.getLessonsForCourse(course.id)
            val freshCourse = container.database.courseDao().getCourseById(course.id) ?: course
            val freshLesson = lessons.firstOrNull { it.id == lesson.id } ?: lesson
            val rawPos = if (overridePosMs >= 0L) overridePosMs else freshLesson.lastPositionMs
            val startPos = if (overridePosMs < 0L &&
                freshLesson.isCompleted &&
                freshLesson.durationMs > 0L &&
                rawPos >= (freshLesson.durationMs - 2_000L)
            ) {
                0L
            } else {
                rawPos.coerceAtLeast(0L)
            }

            val detectedKind = when {
                freshLesson.sourceType == "TELEGRAM" && !freshLesson.driveFileId.isNullOrBlank() -> {
                    val cachedVault = container.offlineVaultManager.getExistingVaultForTelegramFile(freshLesson.driveFileId)
                    val tgEntry = if (cachedVault == null) {
                        container.telegramVfsRepository.getFileWithChunks(freshLesson.driveFileId)?.first
                    } else null
                    val effectiveName = cachedVault?.fileName ?: tgEntry?.fileName ?: freshLesson.title
                    val effectiveMime = cachedVault?.mimeType ?: tgEntry?.mimeType ?: freshLesson.mimeType
                    MediaTypeDetector.detect(fileName = effectiveName, mimeType = effectiveMime)
                }
                else -> MediaTypeDetector.detectFromLocalUriOrMetadata(
                    context = app,
                    uriString = freshLesson.localUri,
                    fileName = freshLesson.title,
                    mimeType = freshLesson.mimeType
                )
            }

            if (detectedKind == DetectedMediaKind.AUDIO) {
                _activeCourseSession.value = null
                CourseAudioPlaybackService.startPlaylist(
                    context = app,
                    courseId = freshCourse.id,
                    startLessonId = freshLesson.id,
                    startPositionMs = startPos
                )
                _isAudioPlayerExpanded.value = true
                return@launch
            }

            if (courseAudioState.value.isActive) {
                _isAudioPlayerExpanded.value = false
                CourseAudioPlaybackService.stopServicePlayback(app)
            }
            val resolvedUrl = resolveLessonStreamUrl(freshLesson)
            if (resolvedUrl == null) {
                _messages.emit("Ders akışı başlatılamadı (oturum veya dosya bulunamadı)")
                return@launch
            }
            _activeCourseSession.value = ActiveCourseVideoSession(
                course = freshCourse,
                lessons = lessons,
                currentLesson = freshLesson,
                streamUrl = resolvedUrl,
                startPositionMs = startPos
            )
        }
    }

    fun handOffAudioOnlyCourseLesson(lessonId: String, positionMs: Long, speed: Float) {
        val session = _activeCourseSession.value ?: return
        viewModelScope.launch {
            container.courseRepository.updateLessonProgress(lessonId, positionMs, session.currentLesson.durationMs)
            _activeCourseSession.value = null
            CourseAudioPlaybackService.startPlaylist(
                context = app,
                courseId = session.course.id,
                startLessonId = lessonId,
                startPositionMs = positionMs,
                speed = speed
            )
            _isAudioPlayerExpanded.value = true
        }
    }

    fun openAudioFullPlayer() {
        if (courseAudioState.value.isActive) {
            _isAudioPlayerExpanded.value = true
        }
    }

    fun closeAudioFullPlayer() {
        _isAudioPlayerExpanded.value = false
    }

    fun toggleAudioPlayPause() {
        viewModelScope.launch { CourseAudioPlaybackService.togglePlayPause(app) }
    }

    fun skipAudioNext() {
        viewModelScope.launch { CourseAudioPlaybackService.skipNext(app) }
    }

    fun skipAudioPrevious() {
        viewModelScope.launch { CourseAudioPlaybackService.skipPrevious(app) }
    }

    fun seekAudioTo(posMs: Long) {
        viewModelScope.launch { CourseAudioPlaybackService.seekTo(app, posMs) }
    }

    fun seekAudioBy(deltaMs: Long) {
        viewModelScope.launch { CourseAudioPlaybackService.seekBy(app, deltaMs) }
    }

    fun setAudioSpeed(speed: Float) {
        viewModelScope.launch { CourseAudioPlaybackService.setSpeed(app, speed) }
    }

    fun stopBackgroundAudio() {
        _isAudioPlayerExpanded.value = false
        viewModelScope.launch { CourseAudioPlaybackService.stopServicePlayback(app) }
    }

    fun saveCourseLessonProgress(lessonId: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            container.courseRepository.updateLessonProgress(lessonId, positionMs, durationMs)
        }
    }

    fun recordCourseStudySecond(lessonId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            container.courseRepository.recordCourseStudySecondsForLesson(lessonId, 1L)
        }
    }

    fun markCourseLessonCompleted(lessonId: String, completed: Boolean = true) {
        viewModelScope.launch {
            val banner = container.courseRepository.markLessonCompleted(lessonId, completed)
            if (banner != null) {
                showCompletionBanner(banner)
            }
            _activeCourseSession.update { sess ->
                if (sess == null) null
                else {
                    val updatedLessons = container.courseRepository.getLessonsForCourse(sess.course.id)
                    val updatedCurrent = updatedLessons.firstOrNull { it.id == sess.currentLesson.id } ?: sess.currentLesson
                    sess.copy(lessons = updatedLessons, currentLesson = updatedCurrent)
                }
            }
        }
    }

    suspend fun refreshActiveCourseStreamUrl(): String? {
        val sess = _activeCourseSession.value ?: return null
        val freshLesson = withContext(Dispatchers.IO) {
            container.database.courseDao().getLessonById(sess.currentLesson.id)
        } ?: sess.currentLesson
        if (freshLesson.sourceType == "TELEGRAM" && !freshLesson.driveFileId.isNullOrBlank()) {
            val cached = container.offlineVaultManager.getExistingVaultForTelegramFile(freshLesson.driveFileId)
            if (cached == null) {
                container.tdLibManager.awaitReadyIfConfigured(10_000L)
            }
        }
        val resolved = resolveLessonStreamUrl(freshLesson) ?: return sess.streamUrl
        _activeCourseSession.update { cur ->
            if (cur != null && cur.currentLesson.id == freshLesson.id) {
                cur.copy(streamUrl = resolved)
            } else cur
        }
        return resolved
    }

    fun closeCourseVideoPlayer() {
        _activeCourseSession.value = null
    }

    private suspend fun resolveLessonStreamUrl(lesson: CourseLessonEntity): String? {
        return when {
            lesson.sourceType == "TELEGRAM" && !lesson.driveFileId.isNullOrBlank() -> {
                val cachedVault = container.offlineVaultManager.getExistingVaultForTelegramFile(lesson.driveFileId)
                if (cachedVault != null) {
                    StreamProxyForegroundService.start(app, cachedVault.fileName)
                    return container.streamProxyServer.registerVaultStreamAndBuildUrl(
                        vaultId = cachedVault.id,
                        fileName = cachedVault.fileName,
                        mimeType = cachedVault.mimeType,
                        fileSize = cachedVault.sizeBytes,
                        localFilePath = cachedVault.localFilePath,
                        keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
                    )
                }
                container.tdLibManager.awaitReadyIfConfigured(8_000L)
                val tgEntry = container.telegramVfsRepository.getFileWithChunks(lesson.driveFileId)?.first
                val resolvedName = tgEntry?.fileName?.takeIf { it.isNotBlank() } ?: lesson.title
                val resolvedMime = MimeTypeResolver.resolve(resolvedName, tgEntry?.mimeType ?: lesson.mimeType)
                StreamProxyForegroundService.start(app, resolvedName)
                container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                    vfsFileId = lesson.driveFileId,
                    fileName = resolvedName,
                    mimeType = resolvedMime,
                    fileSize = tgEntry?.totalSize ?: 0L
                )
            }
            else -> lesson.localUri
        }
    }

    suspend fun buildExternalPlayerRequestForLesson(lesson: CourseLessonEntity): Triple<String, String, String>? {
        val streamUrl = resolveLessonStreamUrl(lesson) ?: return null
        val mime = MimeTypeResolver.resolve(lesson.title, lesson.mimeType)
        return Triple(streamUrl, mime, lesson.title)
    }

    suspend fun buildExternalPlayerRequestForMovie(movie: MovieEntity): Triple<String, String, String>? {
        val streamUrl = resolveMovieStreamUrl(movie) ?: return null
        val mime = MimeTypeResolver.resolve(movie.title, movie.mimeType)
        return Triple(streamUrl, mime, movie.title)
    }

    // =====================================================================
    // MODULE 2: MOVIE, VIRTUAL EPISODES, SHADERS, DUAL SUBTITLES & WATCHED ARCHIVE
    // =====================================================================

    fun createMovieCategory(name: String) {
        viewModelScope.launch {
            val created = container.movieRepository.createCategory(name)
            if (created != null) {
                _messages.emit("Kategori oluşturuldu: ${created.name}")
            }
        }
    }

    fun renameMovieCategory(categoryId: String, name: String) {
        viewModelScope.launch {
            container.movieRepository.renameCategory(categoryId, name)
        }
    }

    fun deleteMovieCategory(categoryId: String) {
        viewModelScope.launch {
            container.movieRepository.deleteCategory(categoryId)
            _messages.emit("Kategori silindi")
        }
    }

    fun addTelegramMovie(
        file: TelegramVfsFileEntity,
        title: String,
        overview: String,
        categoryId: String?,
        virtualSegmentMinutes: Int?,
        customPosterUriOrUrl: String? = null
    ) {
        viewModelScope.launch {
            val effectiveTitle = title.ifBlank { file.fileName.substringBeforeLast('.').ifBlank { file.fileName } }
            val resolvedMime = MimeTypeResolver.resolve(file.fileName, file.mimeType)
            val durMs = probeDurationMs("TELEGRAM", file.fileId, null)
            container.movieRepository.addMovie(
                title = effectiveTitle,
                overview = overview,
                categoryId = categoryId,
                sourceType = "TELEGRAM",
                driveFileId = file.fileId,
                localUri = null,
                accountEmail = "telegram",
                mimeType = resolvedMime,
                posterUriOrUrl = customPosterUriOrUrl?.takeIf { it.isNotBlank() },
                durationMs = durMs,
                virtualSegmentMinutes = virtualSegmentMinutes
            )
            _messages.emit("\"$effectiveTitle\" Filmler kütüphanesine eklendi")
        }
    }

    fun addLocalMovie(
        uri: Uri,
        title: String,
        overview: String,
        categoryId: String?,
        durationMs: Long,
        posterUri: Uri?,
        virtualSegmentMinutes: Int?
    ) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val cr = app.contentResolver
            var displayName = title
            if (displayName.isBlank()) {
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (col >= 0) displayName = c.getString(col).orEmpty().substringBeforeLast('.')
                    }
                }
            }
            val mime = MimeTypeResolver.resolve(displayName, cr.getType(uri))
            val effectiveDur = if (durationMs > 0L) {
                durationMs
            } else {
                probeDurationMs("LOCAL", null, uri.toString())
            }
            container.movieRepository.addMovie(
                title = displayName.ifBlank { "Yerel Film" },
                overview = overview,
                categoryId = categoryId,
                sourceType = "LOCAL",
                driveFileId = null,
                localUri = uri.toString(),
                accountEmail = null,
                mimeType = mime,
                posterUriOrUrl = posterUri?.toString(),
                durationMs = effectiveDur,
                virtualSegmentMinutes = virtualSegmentMinutes
            )
            _messages.emit("Film kütüphaneye eklendi")
        }
    }

    fun assignMovieCategory(movieId: String, categoryId: String?) {
        viewModelScope.launch {
            container.movieRepository.assignMovieCategory(movieId, categoryId)
        }
    }

    fun updateMovieDetails(movieId: String, title: String, overview: String, posterUriOrUrl: String?) {
        viewModelScope.launch {
            container.movieRepository.updateMovieDetails(movieId, title, overview, posterUriOrUrl)
            val updated = container.database.movieDao().getMovieById(movieId)
            if (updated != null) {
                _activeMovieSession.update { sess ->
                    if (sess != null && sess.movie.id == movieId) {
                        sess.copy(
                            movie = updated,
                            episodes = sess.episodes.map { it.copy(title = updated.title) },
                            activeEpisode = sess.activeEpisode?.copy(title = updated.title)
                        )
                    } else sess
                }
            }
        }
    }

    fun updateMoviePosterFromUri(movieId: String, uri: Uri, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val saved = container.movieRepository.updateMoviePoster(movieId, uri.toString())
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(movie = sess.movie.copy(posterUriOrUrl = saved))
                } else sess
            }
            _messages.emit("Film kapağı güncellendi")
            onDone()
        }
    }

    fun updateMoviePosterFromBitmap(movieId: String, bitmap: Bitmap, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val saved = container.movieRepository.updateMoviePosterFromBitmap(movieId, bitmap)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(movie = sess.movie.copy(posterUriOrUrl = saved))
                } else sess
            }
            _messages.emit("Sahneden yakalanan film kapağı kaydedildi")
            onDone()
        }
    }

    fun removeMoviePoster(movieId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            container.movieRepository.updateMoviePoster(movieId, null)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(movie = sess.movie.copy(posterUriOrUrl = null))
                } else sess
            }
            _messages.emit("Film kapağı kaldırıldı")
            onDone()
        }
    }

    fun splitMovieIntoVirtualEpisodes(movieId: String, durationMs: Long, segmentMinutes: Int) {
        viewModelScope.launch {
            var resolvedDur = durationMs.coerceAtLeast(0L)
            if (resolvedDur <= 0L) {
                resolvedDur = probeAndSaveMovieDuration(movieId)
            }
            if (resolvedDur <= 0L) {
                _messages.emit("Süre bilgisi olmadan bölüm oluşturulamadı")
                return@launch
            }
            val eps = container.movieRepository.generateVirtualEpisodes(movieId, resolvedDur, segmentMinutes)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(
                        movie = sess.movie.copy(durationMs = resolvedDur),
                        episodes = eps
                    )
                } else sess
            }
            _messages.emit("${eps.size} sanal bölüm oluşturuldu (${segmentMinutes} dk)")
        }
    }

    fun clearMovieVirtualEpisodes(movieId: String) {
        viewModelScope.launch {
            container.movieRepository.clearVirtualEpisodes(movieId)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(episodes = emptyList(), activeEpisode = null)
                } else sess
            }
            _messages.emit("Sanal bölümleme kaldırıldı")
        }
    }

    fun updateVirtualEpisodeMeta(episodeId: String, title: String, description: String, coverUriOrUrl: String?) {
        val clean = title.trim()
        viewModelScope.launch {
            container.movieRepository.updateVirtualEpisodeMeta(episodeId, title, description, coverUriOrUrl)
            if (clean.isNotEmpty()) {
                _activeMovieSession.update { sess ->
                    if (sess == null) null
                    else {
                        sess.copy(
                            episodes = sess.episodes.map {
                                if (it.id == episodeId) it.copy(title = clean, description = description.trim()) else it
                            },
                            activeEpisode = sess.activeEpisode?.let {
                                if (it.id == episodeId) it.copy(title = clean, description = description.trim()) else it
                            }
                        )
                    }
                }
            }
        }
    }

    fun markVirtualEpisodeWatched(episodeId: String, watched: Boolean) {
        viewModelScope.launch {
            container.movieRepository.markVirtualEpisodeWatched(episodeId, watched)
            _activeMovieSession.update { sess ->
                if (sess == null) null
                else {
                    sess.copy(
                        episodes = sess.episodes.map {
                            if (it.id == episodeId) it.copy(isWatched = watched) else it
                        },
                        activeEpisode = sess.activeEpisode?.let {
                            if (it.id == episodeId) it.copy(isWatched = watched) else it
                        }
                    )
                }
            }
        }
    }

    fun saveVirtualEpisodeProgress(episodeId: String, positionMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            container.movieRepository.updateVirtualEpisodeProgress(episodeId, positionMs)
            _activeMovieSession.update { sess ->
                if (sess == null) null
                else {
                    sess.copy(
                        episodes = sess.episodes.map {
                            if (it.id == episodeId) it.copy(lastPositionMs = positionMs) else it
                        },
                        activeEpisode = sess.activeEpisode?.let {
                            if (it.id == episodeId) it.copy(lastPositionMs = positionMs) else it
                        }
                    )
                }
            }
        }
    }

    fun deleteMovie(movieId: String) {
        viewModelScope.launch {
            container.movieRepository.deleteMovie(movieId)
            _messages.emit("Film kütüphaneden kaldırıldı (İzlenenler arşivi korunur)")
        }
    }

    fun addMovieToWatchedArchive(movie: MovieEntity, categoryName: String?) {
        viewModelScope.launch {
            container.movieRepository.addToWatchedArchive(movie, categoryName)
            _messages.emit("\"${movie.title}\" İzlenenler Listesine eklendi")
        }
    }

    fun addManualWatchedArchive(title: String, durationMinutes: Int, overview: String, posterUri: String?) {
        viewModelScope.launch {
            container.movieRepository.addManualWatchedArchive(title, durationMinutes, overview, posterUri)
            _messages.emit("İzlenenler arşivine kaydedildi")
        }
    }

    fun removeFromWatchedArchive(archiveId: String) {
        viewModelScope.launch {
            container.movieRepository.removeFromWatchedArchive(archiveId)
            _messages.emit("İzlenenler listesinden kaldırıldı")
        }
    }

    fun playMovie(movie: MovieEntity, virtualEpisode: VirtualEpisodeEntity? = null) {
        viewModelScope.launch {
            val freshMovie = container.database.movieDao().getMovieById(movie.id) ?: movie
            val episodes = container.database.movieDao().getVirtualEpisodesForMovie(freshMovie.id)
            val freshEpisode = virtualEpisode?.let { target ->
                episodes.firstOrNull { it.id == target.id } ?: target
            }
            val trimmedEpFile = freshEpisode?.let { ep ->
                findCachedTrimmedEpisodeFile(ep.id)
            }
            val isTrimmed = trimmedEpFile != null
            val streamUrl = if (trimmedEpFile != null) {
                Uri.fromFile(trimmedEpFile).toString()
            } else {
                resolveMovieStreamUrl(freshMovie)
            }
            if (streamUrl == null) {
                _messages.emit("Film akışı açılamadı (oturum veya dosya bulunamadı)")
                return@launch
            }
            val startPos = if (freshEpisode != null) {
                if (isTrimmed) {
                    val epDur = (freshEpisode.endMs - freshEpisode.startMs).coerceAtLeast(1L)
                    val relPos = (freshEpisode.lastPositionMs - freshEpisode.startMs).coerceAtLeast(0L)
                    if (relPos in 1_500L until (epDur - 2_000L)) relPos else 0L
                } else {
                    val epPos = freshEpisode.lastPositionMs
                    if (epPos in (freshEpisode.startMs + 1_500L) until (freshEpisode.endMs - 2_000L)) {
                        epPos
                    } else {
                        freshEpisode.startMs
                    }
                }
            } else {
                val pos = freshMovie.lastPositionMs
                if (freshMovie.durationMs > 0L && pos >= (freshMovie.durationMs - 2_000L)) {
                    0L
                } else {
                    pos.coerceAtLeast(0L)
                }
            }
            _activeMovieSession.value = ActiveMovieSession(
                movie = freshMovie,
                episodes = episodes,
                activeEpisode = freshEpisode,
                streamUrl = streamUrl,
                startPositionMs = startPos,
                isLocalTrimmedEpisode = isTrimmed
            )
        }
    }

    private fun offlineEpisodesDir(): File = File(app.filesDir, "offline_episodes").apply {
        if (!exists()) mkdirs()
        val nomedia = File(this, ".nomedia")
        if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
    }

    private suspend fun findCachedTrimmedEpisodeFile(episodeId: String): File? = withContext(Dispatchers.IO) {
        val epDirFile = File(offlineEpisodesDir(), "ep_${episodeId}.mp4")
        if (epDirFile.exists() && epDirFile.length() > 100_000L) return@withContext epDirFile

        val keys = listOf("ep_$episodeId", "vep_$episodeId")
        for (key in keys) {
            val fromDb = container.offlineVaultManager.getExistingVaultForTelegramFile(key)
                ?.localFilePath
                ?.let(::File)
                ?.takeIf { it.exists() && it.length() > 100_000L }
            if (fromDb != null) return@withContext fromDb
        }

        val legacyDirect = File(container.offlineVaultManager.vaultDir, "vep_$episodeId.mp4")
        if (legacyDirect.exists() && legacyDirect.length() > 100_000L) legacyDirect else null
    }

    fun saveMovieProgress(movieId: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            container.movieRepository.updateMovieProgress(movieId, positionMs, durationMs)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(
                        movie = sess.movie.copy(
                            lastPositionMs = positionMs,
                            durationMs = if (durationMs > 0L) durationMs else sess.movie.durationMs
                        )
                    )
                } else {
                    sess
                }
            }
        }
    }

    // =====================================================================
    // MODULE 3: CUSTOM PLAYLISTS & CAST TO TV
    // =====================================================================

    fun createCustomPlaylist(name: String) {
        viewModelScope.launch {
            val pid = container.settingsStore.current().activeProfileId
                .ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
            val created = container.userInsightsRepository.createCustomPlaylist(pid, name)
            if (created != null) {
                _messages.emit("\"${created.name}\" oynatma listesi oluşturuldu")
            }
        }
    }

    fun renameCustomPlaylist(playlistId: String, newName: String) {
        viewModelScope.launch {
            container.userInsightsRepository.renameCustomPlaylist(playlistId, newName)
        }
    }

    fun deleteCustomPlaylist(playlistId: String) {
        viewModelScope.launch {
            container.userInsightsRepository.deleteCustomPlaylist(playlistId)
            _messages.emit("Oynatma listesi silindi")
        }
    }

    fun openPlaylistPickerForMovie(movie: MovieEntity) {
        _playlistPickerTarget.value = PlaylistTargetItem(
            itemKey = "movie::${movie.id}",
            itemId = movie.id,
            mediaType = if (allVirtualEpisodes.value.any { it.movieId == movie.id }) "series" else "movie",
            title = movie.title,
            posterUrl = movie.posterUriOrUrl,
            sourceType = movie.sourceType,
            movieId = movie.id
        )
    }

    fun dismissPlaylistPicker() {
        _playlistPickerTarget.value = null
    }

    fun toggleItemInPlaylist(playlistId: String, target: PlaylistTargetItem) {
        viewModelScope.launch {
            val pid = container.settingsStore.current().activeProfileId
                .ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
            val added = container.userInsightsRepository.toggleItemInPlaylist(
                profileId = pid,
                playlistId = playlistId,
                item = target.toEntity(playlistId = playlistId, profileId = pid)
            )
            _messages.emit(if (added) "\"${target.title}\" listeye eklendi" else "\"${target.title}\" listeden çıkarıldı")
        }
    }

    fun movePlaylistItem(item: CustomPlaylistItemEntity, targetPlaylistId: String) {
        viewModelScope.launch {
            val pid = container.settingsStore.current().activeProfileId
                .ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
            container.userInsightsRepository.moveItemBetweenPlaylists(pid, item, targetPlaylistId)
            _messages.emit("\"${item.title}\" başka listeye taşındı")
        }
    }

    fun removePlaylistItem(item: CustomPlaylistItemEntity) {
        viewModelScope.launch {
            container.userInsightsRepository.removeItemFromPlaylist(item.recordKey)
            _messages.emit("\"${item.title}\" listeden çıkarıldı")
        }
    }

    fun openPlaylistItem(item: CustomPlaylistItemEntity) {
        viewModelScope.launch {
            if (item.movieId.isNotBlank()) {
                val movie = withContext(Dispatchers.IO) {
                    container.database.movieDao().getMovieById(item.movieId)
                }
                if (movie != null) {
                    playMovie(movie)
                    return@launch
                }
            }
            _messages.emit("İçerik kaynağı bulunamadı")
        }
    }

    fun startCastDiscovery() {
        container.castToTvManager.startDiscovery()
    }

    fun castMediaToDevice(device: DiscoveredCastDevice, title: String, streamUrl: String) {
        viewModelScope.launch {
            container.castToTvManager.castMediaToDevice(device, title, streamUrl)
        }
    }

    fun stopCasting() {
        viewModelScope.launch {
            container.castToTvManager.stopCasting()
        }
    }

    fun openSystemCastSettings() {
        container.castToTvManager.openSystemCastSettings()
    }

    fun openInExternalTvPlayer(title: String, streamUrl: String) {
        container.castToTvManager.openInExternalTvPlayer(title, streamUrl)
    }

    fun downloadVirtualEpisode(movie: MovieEntity, episode: VirtualEpisodeEntity) {
        val epId = episode.id
        if (episodeDownloadJobs.containsKey(epId)) return
        val job = viewModelScope.launch(Dispatchers.IO) {
            val vaultKey = "ep_$epId"
            val episodesDir = offlineEpisodesDir()
            val outFile = File(episodesDir, "$vaultKey.mp4")
            val partFile = File(episodesDir, "$vaultKey.mp4.part")
            var extractor: MediaExtractor? = null
            var muxer: MediaMuxer? = null
            var rangeDataSource: RangeHttpMediaDataSource? = null
            try {
                _episodeDownloadErrors.update { it - epId }
                _episodeDownloadProgress.update { it + (epId to 0.01f) }
                runCatching { if (partFile.exists()) partFile.delete() }

                val localFile = if (movie.sourceType == "TELEGRAM" && !movie.driveFileId.isNullOrBlank()) {
                    null
                } else {
                    movie.localUri
                }

                extractor = MediaExtractor()
                if (!localFile.isNullOrBlank()) {
                    extractor.setDataSource(app, Uri.parse(localFile), null)
                } else {
                    val streamUrl = resolveMovieStreamUrl(movie)
                        ?: throw IllegalStateException("Telegram akışı hazırlanamadı")
                    rangeDataSource = RangeHttpMediaDataSource(streamUrl)
                    extractor.setDataSource(rangeDataSource)
                }

                val trackCount = extractor.trackCount
                if (trackCount <= 0) {
                    throw IllegalStateException("Medya akışında ses/video izi bulunamadı")
                }

                muxer = MediaMuxer(partFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val trackIndexMap = HashMap<Int, Int>()
                val lastTrackPtsMap = HashMap<Int, Long>()
                for (i in 0 until trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        val muxTrackIdx = runCatching { muxer.addTrack(format) }.getOrNull()
                        if (muxTrackIdx != null && muxTrackIdx >= 0) {
                            trackIndexMap[i] = muxTrackIdx
                            extractor.selectTrack(i)
                        }
                    }
                }
                if (trackIndexMap.isEmpty()) {
                    throw IllegalStateException("MP4 kapsayıcısı için uyumlu iz bulunamadı")
                }

                muxer.start()
                val startUs = episode.startMs.coerceAtLeast(0L) * 1000L
                val endUs = episode.endMs.coerceAtLeast(episode.startMs + 1_000L) * 1000L
                val spanUs = (endUs - startUs).coerceAtLeast(1_000_000L)

                if (startUs > 0L) {
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                }

                val buffer = ByteBuffer.allocate(1024 * 1024)
                val bufferInfo = MediaCodec.BufferInfo()
                var anchorUs = -1L
                var lastProgressEmitMs = 0L
                var writtenSamples = 0L

                while (currentCoroutineContext().isActive) {
                    buffer.clear()
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break

                    val sampleTimeUs = extractor.sampleTime
                    if (sampleTimeUs > endUs) break

                    val srcTrack = extractor.sampleTrackIndex
                    val dstTrack = trackIndexMap[srcTrack]
                    if (dstTrack != null && sampleTimeUs >= startUs - 3_000_000L) {
                        if (anchorUs < 0L) {
                            anchorUs = sampleTimeUs
                        }
                        val rawPts = (sampleTimeUs - anchorUs).coerceAtLeast(0L)
                        val prevPts = lastTrackPtsMap[dstTrack] ?: -1L
                        val safePts = if (rawPts > prevPts) rawPts else prevPts + 1L
                        lastTrackPtsMap[dstTrack] = safePts
                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = safePts
                        bufferInfo.flags = extractor.sampleFlags
                        muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                        writtenSamples++
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastProgressEmitMs >= 250L) {
                        lastProgressEmitMs = now
                        val frac = ((sampleTimeUs - startUs).toFloat() / spanUs.toFloat()).coerceIn(0.02f, 0.98f)
                        _episodeDownloadProgress.update { it + (epId to frac) }
                    }
                    extractor.advance()
                }

                muxer.stop()
                muxer.release()
                muxer = null
                extractor.release()
                extractor = null
                runCatching { rangeDataSource?.close() }
                rangeDataSource = null

                if (writtenSamples <= 0L || !partFile.exists() || partFile.length() <= 100_000L) {
                    throw IllegalStateException("Bölüm akışı geçersiz veya eksik (${partFile.length()} bayt)")
                }
                if (outFile.exists()) outFile.delete()
                if (!partFile.renameTo(outFile)) {
                    partFile.copyTo(outFile, overwrite = true)
                    partFile.delete()
                }
                if (!outFile.exists() || outFile.length() <= 100_000L) {
                    runCatching { outFile.delete() }
                    throw IllegalStateException("Çıktı MP4 dosyası doğrulanamadı")
                }

                _episodeDownloadProgress.update { it + (epId to 1f) }
                container.offlineVaultManager.saveVaultRecord(
                    vaultId = vaultKey,
                    vaultFile = outFile,
                    fileName = "${movie.title} - ${episode.episodeNumber}. Bölüm.mp4",
                    mimeType = "video/mp4",
                    sizeBytes = outFile.length(),
                    sourceCloud = "TELEGRAM",
                    sourceFileId = vaultKey
                )
                _messages.emit("${episode.episodeNumber}. bölüm cihazda çevrimdışı oynatma için indirildi")
            } catch (ce: CancellationException) {
                runCatching { if (partFile.exists()) partFile.delete() }
                runCatching { if (outFile.exists()) outFile.delete() }
                throw ce
            } catch (e: Exception) {
                runCatching { if (partFile.exists()) partFile.delete() }
                runCatching { if (outFile.exists()) outFile.delete() }
                val errMsg = e.message?.takeIf { it.isNotBlank() } ?: "Bilinmeyen akış hatası"
                _episodeDownloadErrors.update { it + (epId to errMsg) }
                _messages.emit("Bölüm indirilemedi: $errMsg")
            } finally {
                runCatching { muxer?.release() }
                runCatching { extractor?.release() }
                runCatching { rangeDataSource?.close() }
                episodeDownloadJobs.remove(epId)
                _episodeDownloadProgress.update { it - epId }
            }
        }
        episodeDownloadJobs[epId] = job
    }

    fun cancelVirtualEpisodeDownload(episodeId: String) {
        episodeDownloadJobs.remove(episodeId)?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val epPart = File(offlineEpisodesDir(), "ep_${episodeId}.mp4.part")
                if (epPart.exists()) epPart.delete()
                val legacyPart = File(container.offlineVaultManager.vaultDir, "vep_${episodeId}.mp4.part")
                if (legacyPart.exists()) legacyPart.delete()
            }
            _episodeDownloadProgress.update { it - episodeId }
            _episodeDownloadErrors.update { it - episodeId }
        }
    }

    fun deleteCachedVirtualEpisode(episodeId: String) {
        episodeDownloadJobs.remove(episodeId)?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val episodesDir = offlineEpisodesDir()
                listOf(
                    File(episodesDir, "ep_${episodeId}.mp4"),
                    File(episodesDir, "ep_${episodeId}.mp4.part"),
                    File(container.offlineVaultManager.vaultDir, "vep_${episodeId}.mp4"),
                    File(container.offlineVaultManager.vaultDir, "vep_${episodeId}.mp4.part")
                ).forEach { file ->
                    if (file.exists()) file.delete()
                }
            }
            // Always remove DB records unconditionally
            container.offlineVaultManager.deleteCachedMediaBySourceIds(
                listOf("ep_$episodeId", "vep_$episodeId")
            )
            _episodeDownloadProgress.update { it - episodeId }
            _episodeDownloadErrors.update { it - episodeId }
            _messages.emit("İndirilen bölüm cihazdan silindi")
        }
    }

    fun handleCourseLessonAutoDelete(lessonId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!container.settingsStore.current().autoDeleteCompletedDownloads) return@launch
            val lesson = container.database.courseDao().getLessonById(lessonId) ?: return@launch
            val sourceIds = listOfNotNull(lesson.driveFileId?.takeIf { it.isNotBlank() })
            if (sourceIds.isEmpty()) return@launch
            val deleted = container.offlineVaultManager.deleteCachedMediaBySourceIds(sourceIds)
            if (deleted.isNotEmpty()) {
                container.autoDeleteToastEvents.tryEmit("İzlenen indirilen içerik otomatik olarak silindi")
            }
        }
    }

    fun handleMovieOrEpisodeAutoDelete(movieId: String, episodeId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!container.settingsStore.current().autoDeleteCompletedDownloads) return@launch
            val movie = container.database.movieDao().getMovieById(movieId)
            val sourceIds = buildList {
                if (!episodeId.isNullOrBlank()) {
                    add("ep_$episodeId")
                    add("vep_$episodeId")
                    val allEps = container.database.movieDao().getVirtualEpisodesForMovie(movieId)
                    val isFinalOrAllWatched = allEps.isNotEmpty() && allEps.all { it.isWatched || it.id == episodeId }
                    if (isFinalOrAllWatched && !movie?.driveFileId.isNullOrBlank()) {
                        add(movie!!.driveFileId!!)
                    }
                } else if (!movie?.driveFileId.isNullOrBlank()) {
                    add(movie!!.driveFileId!!)
                }
            }
            if (sourceIds.isEmpty()) return@launch
            val deleted = container.offlineVaultManager.deleteCachedMediaBySourceIds(sourceIds)
            if (deleted.isNotEmpty()) {
                container.autoDeleteToastEvents.tryEmit("İzlenen indirilen içerik otomatik olarak silindi")
            }
        }
    }

    fun updateMovieSubtitleAppearance(movieId: String, slot: Int, offsetY: Float, fontScale: Float) {
        val clampedY = offsetY.coerceIn(0.03f, 0.85f)
        val clampedScale = fontScale.coerceIn(0.75f, 1.85f)
        viewModelScope.launch {
            container.movieRepository.updateSubtitleAppearanceForSlot(movieId, slot, clampedY, clampedScale)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(
                        movie = if (slot == 2) {
                            sess.movie.copy(subtitle2OffsetY = clampedY, subtitle2FontScale = clampedScale)
                        } else {
                            sess.movie.copy(subtitleOffsetY = clampedY, subtitleFontScale = clampedScale)
                        }
                    )
                } else {
                    sess
                }
            }
        }
    }

    fun setMovieSubtitleEnabled(movieId: String, slot: Int, enabled: Boolean) {
        viewModelScope.launch {
            val currentMovie = _activeMovieSession.value?.movie?.takeIf { it.id == movieId }
                ?: container.database.movieDao().getMovieById(movieId)
                ?: return@launch
            val slot1 = if (slot == 1) enabled else currentMovie.subtitle1Enabled
            val slot2 = if (slot == 2) enabled else currentMovie.subtitle2Enabled
            container.movieRepository.updateSubtitleEnabled(movieId, slot1, slot2)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(movie = sess.movie.copy(subtitle1Enabled = slot1, subtitle2Enabled = slot2))
                } else sess
            }
        }
    }

    fun applyLocalSubtitleToMovie(movieId: String, slot: Int, subtitleUri: Uri, fileName: String) {
        viewModelScope.launch {
            val vttResult = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = app.contentResolver.openInputStream(subtitleUri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Altyazı dosyası okunamadı")
                    SubtitleConverter.convertToWebVtt(bytes, fileName)
                }
            }
            vttResult.onSuccess { vtt ->
                container.movieRepository.saveMovieSubtitleForSlot(movieId, slot, vtt, fileName)
                _activeMovieSession.update { sess ->
                    if (sess != null && sess.movie.id == movieId) {
                        val updatedMovie = if (slot == 2) {
                            sess.movie.copy(subtitle2VttContent = vtt, subtitle2Name = fileName, subtitle2Enabled = true)
                        } else {
                            sess.movie.copy(subtitleVttContent = vtt, subtitleName = fileName, subtitle1Enabled = true)
                        }
                        sess.copy(movie = updatedMovie)
                    } else {
                        sess
                    }
                }
                _messages.emit("$slot. altyazı yüklendi: $fileName")
            }.onFailure { err ->
                _messages.emit("Altyazı okunamadı: ${err.message}")
            }
        }
    }

    fun clearMovieSubtitle(movieId: String, slot: Int) {
        viewModelScope.launch {
            container.movieRepository.saveMovieSubtitleForSlot(movieId, slot, null, null)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    val updatedMovie = if (slot == 2) {
                        sess.movie.copy(subtitle2VttContent = null, subtitle2Name = null)
                    } else {
                        sess.movie.copy(subtitleVttContent = null, subtitleName = null)
                    }
                    sess.copy(movie = updatedMovie)
                } else {
                    sess
                }
            }
        }
    }

    // Online Subtitle Search (All Languages Supported, Supports Slot 1 and Slot 2)
    fun openOnlineSubtitleSearch(initialTitle: String, targetSlot: Int = 1) {
        val cleaned = OnlineSubtitleRepository.cleanMovieSearchQuery(initialTitle)
        _onlineSubSearch.value = OnlineSubtitleSearchState(
            isOpen = true,
            targetSlot = targetSlot,
            query = cleaned,
            languageFilter = "all"
        )
        if (cleaned.isNotBlank()) {
            executeOnlineSubtitleSearch(cleaned, "all")
        }
    }

    fun closeOnlineSubtitleSearch() {
        _onlineSubSearch.value = OnlineSubtitleSearchState(isOpen = false)
    }

    fun executeOnlineSubtitleSearch(query: String, languageFilter: String) {
        _onlineSubSearch.update {
            it.copy(query = query, languageFilter = languageFilter, isSearching = true, error = null)
        }
        viewModelScope.launch {
            val res = container.onlineSubtitleRepository.searchSubtitles(query, languageFilter)
            res.onSuccess { list ->
                _onlineSubSearch.update {
                    it.copy(
                        isSearching = false,
                        results = list,
                        error = if (list.isEmpty()) "\"$query\" için altyazı dosyası bulunamadı." else null
                    )
                }
            }.onFailure { err ->
                _onlineSubSearch.update {
                    it.copy(
                        isSearching = false,
                        results = emptyList(),
                        error = err.message ?: "Çevrimiçi altyazı araması başarısız"
                    )
                }
            }
        }
    }

    fun downloadAndApplyOnlineSubtitle(movieId: String, item: OnlineSubtitleResult) {
        val targetSlot = _onlineSubSearch.value.targetSlot
        _onlineSubSearch.update { it.copy(downloadingId = item.id, error = null) }
        viewModelScope.launch {
            val res = container.onlineSubtitleRepository.downloadAndConvertToWebVtt(item)
            res.onSuccess { vtt ->
                container.movieRepository.saveMovieSubtitleForSlot(movieId, targetSlot, vtt, item.fileName)
                _activeMovieSession.update { sess ->
                    if (sess != null && sess.movie.id == movieId) {
                        val updatedMovie = if (targetSlot == 2) {
                            sess.movie.copy(subtitle2VttContent = vtt, subtitle2Name = item.fileName, subtitle2Enabled = true)
                        } else {
                            sess.movie.copy(subtitleVttContent = vtt, subtitleName = item.fileName, subtitle1Enabled = true)
                        }
                        sess.copy(movie = updatedMovie)
                    } else {
                        sess
                    }
                }
                _onlineSubSearch.value = OnlineSubtitleSearchState(isOpen = false)
                _messages.emit("$targetSlot. çevrimiçi altyazı uygulandı: ${item.fileName}")
            }.onFailure { err ->
                _onlineSubSearch.update {
                    it.copy(downloadingId = null, error = "İndirme hatası: ${err.message}")
                }
            }
        }
    }

    suspend fun refreshActiveMovieStreamUrl(): String? {
        val sess = _activeMovieSession.value ?: return null
        val freshMovie = withContext(Dispatchers.IO) {
            container.database.movieDao().getMovieById(sess.movie.id)
        } ?: sess.movie
        if (freshMovie.sourceType == "TELEGRAM" && !freshMovie.driveFileId.isNullOrBlank()) {
            val cached = container.offlineVaultManager.getExistingVaultForTelegramFile(freshMovie.driveFileId)
            if (cached == null) {
                container.tdLibManager.awaitReadyIfConfigured(10_000L)
            }
        }
        val resolved = resolveMovieStreamUrl(freshMovie) ?: return sess.streamUrl
        _activeMovieSession.update { cur ->
            if (cur != null && cur.movie.id == freshMovie.id) {
                cur.copy(streamUrl = resolved)
            } else cur
        }
        return resolved
    }

    fun closeMoviePlayer() {
        _activeMovieSession.value = null
    }

    suspend fun probeAndSaveMovieDuration(movieId: String): Long {
        // Stage 1: Room cached durationMs > 0
        val movie = withContext(Dispatchers.IO) {
            container.database.movieDao().getMovieById(movieId)
        } ?: return 0L
        if (movie.durationMs > 0L) return movie.durationMs

        val probed = probeDurationMs(movie.sourceType, movie.driveFileId, movie.localUri)
        if (probed > 0L) {
            container.movieRepository.updateMovieDuration(movieId, probed)
            _activeMovieSession.update { sess ->
                if (sess != null && sess.movie.id == movieId) {
                    sess.copy(movie = sess.movie.copy(durationMs = probed))
                } else sess
            }
        }
        return probed
    }

    private suspend fun probeDurationMs(
        sourceType: String,
        fileId: String?,
        localUri: String?
    ): Long = withContext(Dispatchers.IO) {
        // Stage 2: TDLib message metadata duration (Video/Audio/Animation/Voice)
        if (sourceType == "TELEGRAM" && !fileId.isNullOrBlank()) {
            val tgDur = runCatching {
                container.tdLibManager.awaitReadyIfConfigured(6_000L)
                val pair = container.telegramVfsRepository.getFileWithChunks(fileId)
                val vfsFile = pair?.first
                val chunks = pair?.second.orEmpty()
                val chatId = vfsFile?.channelId?.takeIf { it != 0L }
                    ?: container.settingsStore.current().telegramChannelId
                val candidateMsgIds = listOfNotNull(
                    vfsFile?.firstMessageId?.takeIf { it != 0L },
                    chunks.firstOrNull()?.tdMessageId?.takeIf { it != 0L }
                ).distinct()
                var foundDur = 0L
                for (msgId in candidateMsgIds) {
                    foundDur = container.tdLibManager.getMessageMediaDurationMs(chatId, msgId)
                    if (foundDur > 0L) break
                }
                foundDur
            }.getOrDefault(0L)
            if (tgDur > 0L) return@withContext tgDur
        }

        // Stage 3: Probe via local proxy (http://127.0.0.1) or local URI inside 10s timeout
        withTimeoutOrNull(10_000L) {
            var resolvedMediaUrl: String? = null
            if (sourceType == "LOCAL" && !localUri.isNullOrBlank()) {
                resolvedMediaUrl = localUri
            } else if (sourceType == "TELEGRAM" && !fileId.isNullOrBlank()) {
                val cachedVault = container.offlineVaultManager.getExistingVaultForTelegramFile(fileId)
                resolvedMediaUrl = if (cachedVault != null) {
                    StreamProxyForegroundService.start(app, cachedVault.fileName)
                    container.streamProxyServer.registerVaultStreamAndBuildUrl(
                        vaultId = cachedVault.id,
                        fileName = cachedVault.fileName,
                        mimeType = cachedVault.mimeType,
                        fileSize = cachedVault.sizeBytes,
                        localFilePath = cachedVault.localFilePath,
                        keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
                    )
                } else {
                    container.tdLibManager.awaitReadyIfConfigured(6_000L)
                    val tgEntry = container.telegramVfsRepository.getFileWithChunks(fileId)?.first
                    val fileName = tgEntry?.fileName ?: "video.mp4"
                    val mime = MimeTypeResolver.resolve(fileName, tgEntry?.mimeType)
                    StreamProxyForegroundService.start(app, fileName)
                    container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                        vfsFileId = fileId,
                        fileName = fileName,
                        mimeType = mime,
                        fileSize = tgEntry?.totalSize ?: 0L
                    )
                }
            }

            if (resolvedMediaUrl.isNullOrBlank()) return@withTimeoutOrNull 0L

            // 3a. MediaMetadataRetriever
            val retriever = MediaMetadataRetriever()
            val mmrDur = try {
                if (sourceType == "LOCAL") {
                    retriever.setDataSource(app, Uri.parse(resolvedMediaUrl))
                } else {
                    retriever.setDataSource(resolvedMediaUrl, emptyMap())
                }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            } catch (_: Exception) {
                0L
            } finally {
                runCatching { retriever.release() }
            }
            if (mmrDur > 0L) return@withTimeoutOrNull mmrDur

            // 3b. MediaExtractor (using Range-backed MediaDataSource for HTTP proxy)
            val extractor = MediaExtractor()
            var rangeDs: RangeHttpMediaDataSource? = null
            val extractorDur = try {
                if (sourceType == "LOCAL") {
                    extractor.setDataSource(app, Uri.parse(resolvedMediaUrl), null)
                } else {
                    rangeDs = RangeHttpMediaDataSource(resolvedMediaUrl)
                    extractor.setDataSource(rangeDs)
                }
                var maxDurMs = 0L
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        val durMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                        if (durMs > maxDurMs) maxDurMs = durMs
                    }
                }
                maxDurMs.coerceAtLeast(0L)
            } catch (_: Exception) {
                0L
            } finally {
                runCatching { extractor.release() }
                runCatching { rangeDs?.close() }
            }
            if (extractorDur > 0L) return@withTimeoutOrNull extractorDur

            // 3c. Headless ExoPlayer container duration probe
            probeDurationViaHeadlessExoPlayer(resolvedMediaUrl)
        } ?: 0L
    }

    @OptIn(UnstableApi::class)
    private suspend fun probeDurationViaHeadlessExoPlayer(mediaUrl: String): Long =
        withTimeoutOrNull(8_000L) {
            withContext(Dispatchers.Main) {
                val deferred = CompletableDeferred<Long>()
                var player: ExoPlayer? = null
                try {
                    val dsFactory = Media3PlayerFactory.createResilientDataSourceFactory(
                        context = app,
                        streamUrl = mediaUrl,
                        bypassCache = true
                    )
                    val msFactory = Media3PlayerFactory.createResilientMediaSourceFactory(dsFactory)
                    player = ExoPlayer.Builder(app)
                        .setMediaSourceFactory(msFactory)
                        .build()
                    val listener = object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            val p = player ?: return
                            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                                val dur = p.duration
                                if (!deferred.isCompleted) {
                                    deferred.complete(if (dur != C.TIME_UNSET && dur > 0L) dur else 0L)
                                }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            if (!deferred.isCompleted) deferred.complete(0L)
                        }
                    }
                    player.addListener(listener)
                    player.playWhenReady = false
                    player.volume = 0f
                    player.setMediaItem(MediaItem.fromUri(mediaUrl))
                    player.prepare()
                    deferred.await()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    0L
                } finally {
                    runCatching {
                        player?.stop()
                        player?.release()
                    }
                }
            }
        } ?: 0L

    private suspend fun resolveMovieStreamUrl(movie: MovieEntity): String? {
        return when {
            movie.sourceType == "TELEGRAM" && !movie.driveFileId.isNullOrBlank() -> {
                val cachedVault = container.offlineVaultManager.getExistingVaultForTelegramFile(movie.driveFileId)
                if (cachedVault != null) {
                    StreamProxyForegroundService.start(app, cachedVault.fileName)
                    return container.streamProxyServer.registerVaultStreamAndBuildUrl(
                        vaultId = cachedVault.id,
                        fileName = cachedVault.fileName,
                        mimeType = cachedVault.mimeType,
                        fileSize = cachedVault.sizeBytes,
                        localFilePath = cachedVault.localFilePath,
                        keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
                    )
                }
                container.tdLibManager.awaitReadyIfConfigured(8_000L)
                val tgEntry = container.telegramVfsRepository.getFileWithChunks(movie.driveFileId)?.first
                val resolvedName = tgEntry?.fileName ?: "${movie.title}.mp4"
                val resolvedMime = MimeTypeResolver.resolve(resolvedName, tgEntry?.mimeType ?: movie.mimeType)
                StreamProxyForegroundService.start(app, resolvedName)
                container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                    vfsFileId = movie.driveFileId,
                    fileName = resolvedName,
                    mimeType = resolvedMime,
                    fileSize = tgEntry?.totalSize ?: 0L
                )
            }
            else -> movie.localUri
        }
    }

    /**
     * HTTP Range-backed MediaDataSource powered by Media3 DefaultHttpDataSource so
     * MediaExtractor can accurately seek and demux time ranges over 127.0.0.1 proxy streams.
     */
    @OptIn(UnstableApi::class)
    private class RangeHttpMediaDataSource(private val streamUrl: String) : MediaDataSource() {
        private val uri = Uri.parse(streamUrl)
        private val lock = Any()
        private val httpDataSource: DefaultHttpDataSource = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .createDataSource()

        @Volatile
        private var cachedTotalSize: Long = -1L
        private var currentStreamPos: Long = -1L
        private var isStreamOpen: Boolean = false

        override fun getSize(): Long {
            val existing = cachedTotalSize
            if (existing > 0L) return existing
            synchronized(lock) {
                if (cachedTotalSize > 0L) return cachedTotalSize
                val probeSource = DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15_000)
                    .setReadTimeoutMs(15_000)
                    .createDataSource()
                try {
                    val opened = probeSource.open(
                        DataSpec.Builder()
                            .setUri(uri)
                            .setPosition(0L)
                            .setLength(1L)
                            .build()
                    )
                    val contentRange = probeSource.responseHeaders["Content-Range"]?.firstOrNull()
                        ?: probeSource.responseHeaders["content-range"]?.firstOrNull()
                    val parsedTotal = contentRange?.substringAfter('/', "")?.trim()?.toLongOrNull()
                    val total = parsedTotal ?: if (opened > 0L && opened != C.LENGTH_UNSET.toLong()) opened else -1L
                    cachedTotalSize = total
                    return total
                } catch (_: Exception) {
                    return -1L
                } finally {
                    runCatching { probeSource.close() }
                }
            }
        }

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size <= 0) return 0
            val total = getSize()
            if (total > 0L && position >= total) return -1

            synchronized(lock) {
                var attempts = 0
                while (attempts < 2) {
                    try {
                        if (!isStreamOpen || currentStreamPos != position) {
                            closeActiveStreamLocked()
                            val spec = DataSpec.Builder()
                                .setUri(uri)
                                .setPosition(position)
                                .setLength(C.LENGTH_UNSET.toLong())
                                .build()
                            httpDataSource.open(spec)
                            isStreamOpen = true
                            currentStreamPos = position
                        }
                        val read = httpDataSource.read(buffer, offset, size)
                        if (read == C.RESULT_END_OF_INPUT) {
                            closeActiveStreamLocked()
                            return -1
                        }
                        if (read > 0) {
                            currentStreamPos += read.toLong()
                        }
                        return read
                    } catch (ioe: IOException) {
                        closeActiveStreamLocked()
                        attempts++
                        if (attempts >= 2) throw ioe
                    }
                }
                return -1
            }
        }

        private fun closeActiveStreamLocked() {
            if (isStreamOpen) {
                runCatching { httpDataSource.close() }
                isStreamOpen = false
                currentStreamPos = -1L
            }
        }

        override fun close() {
            synchronized(lock) {
                closeActiveStreamLocked()
            }
        }
    }
}
