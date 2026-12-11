package com.telegramplus.service

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.telegramplus.TelegramTvApplication
import com.telegramplus.MainActivity
import com.telegramplus.data.local.AudioEnhancementMode
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.media.CinematicAudioEngine
import com.telegramplus.media.DriveMediaCache
import com.telegramplus.media.Media3PlayerFactory
import com.telegramplus.util.MimeTypeResolver
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> ListenableFuture<T>.awaitListenable(context: Context): T =
    suspendCancellableCoroutine { cont ->
        addListener(
            {
                try {
                    cont.resume(get())
                } catch (e: ExecutionException) {
                    cont.resumeWithException(e.cause ?: e)
                } catch (e: Throwable) {
                    cont.resumeWithException(e)
                }
            },
            androidx.core.content.ContextCompat.getMainExecutor(context)
        )
        cont.invokeOnCancellation { cancel(false) }
    }

@Immutable
data class CourseAudioState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isEnded: Boolean = false,
    val courseId: String? = null,
    val courseTitle: String = "",
    val coverUriOrUrl: String? = null,
    val currentLessonId: String? = null,
    val currentLessonTitle: String = "",
    val lessonIndex: Int = 0,
    val totalLessons: Int = 0,
    val hasPrev: Boolean = false,
    val hasNext: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f
)

@OptIn(UnstableApi::class)
class CourseAudioPlaybackService : MediaSessionService() {

    companion object {
        const val CUSTOM_CMD_STOP_AUDIO = "com.telegramplus.COURSE_AUDIO_STOP"
        const val CUSTOM_CMD_START_PLAYLIST = "com.telegramplus.COURSE_AUDIO_START"
        const val CUSTOM_CMD_SKIP_NEXT = "com.telegramplus.COURSE_AUDIO_NEXT"
        const val CUSTOM_CMD_SKIP_PREV = "com.telegramplus.COURSE_AUDIO_PREV"
        const val EXTRA_COURSE_ID = "extra_course_id"
        const val EXTRA_LESSON_ID = "extra_lesson_id"
        const val EXTRA_POSITION_MS = "extra_position_ms"
        const val EXTRA_SPEED = "extra_speed"

        private val _liveState = MutableStateFlow(CourseAudioState())
        val liveState: StateFlow<CourseAudioState> = _liveState.asStateFlow()

        @Volatile
        private var activeInstance: CourseAudioPlaybackService? = null

        fun updateLessonTitleIfActive(lessonId: String, newTitle: String) {
            val clean = newTitle.trim()
            if (clean.isEmpty()) return
            activeInstance?.let { svc ->
                svc.playlistLessons = svc.playlistLessons.map {
                    if (it.id == lessonId) it.copy(title = clean) else it
                }
            }
            val current = _liveState.value
            if (current.isActive && current.currentLessonId == lessonId) {
                _liveState.value = current.copy(currentLessonTitle = clean)
            }
        }

        fun updateCourseInfoIfActive(courseId: String, newTitle: String, coverUriOrUrl: String?) {
            val clean = newTitle.trim()
            if (clean.isEmpty()) return
            activeInstance?.let { svc ->
                svc.activeCourse?.let { cur ->
                    if (cur.id == courseId) {
                        svc.activeCourse = cur.copy(title = clean, coverUriOrUrl = coverUriOrUrl)
                    }
                }
            }
            val current = _liveState.value
            if (current.isActive && current.courseId == courseId) {
                _liveState.value = current.copy(
                    courseTitle = clean,
                    coverUriOrUrl = coverUriOrUrl ?: current.coverUriOrUrl
                )
            }
        }

        suspend fun startPlaylist(
            context: Context,
            courseId: String,
            startLessonId: String,
            startPositionMs: Long = -1L,
            speed: Float = 1.0f
        ) {
            val serviceIntent = Intent(context, CourseAudioPlaybackService::class.java)
            context.startForegroundService(serviceIntent)

            val args = Bundle().apply {
                putString(EXTRA_COURSE_ID, courseId)
                putString(EXTRA_LESSON_ID, startLessonId)
                putLong(EXTRA_POSITION_MS, startPositionMs)
                putFloat(EXTRA_SPEED, speed.coerceIn(0.5f, 2.5f))
            }
            withController(context) { controller ->
                controller.sendCustomCommand(SessionCommand(CUSTOM_CMD_START_PLAYLIST, Bundle.EMPTY), args)
            }
        }

        suspend fun togglePlayPause(context: Context) {
            withController(context) { c ->
                if (c.isPlaying) {
                    c.pause()
                } else {
                    if (c.playbackState == Player.STATE_ENDED) {
                        c.seekTo(0L)
                    }
                    c.play()
                }
            }
        }

        suspend fun skipNext(context: Context) {
            withController(context) { c ->
                c.sendCustomCommand(SessionCommand(CUSTOM_CMD_SKIP_NEXT, Bundle.EMPTY), Bundle.EMPTY)
            }
        }

        suspend fun skipPrevious(context: Context) {
            withController(context) { c ->
                c.sendCustomCommand(SessionCommand(CUSTOM_CMD_SKIP_PREV, Bundle.EMPTY), Bundle.EMPTY)
            }
        }

        suspend fun seekTo(context: Context, positionMs: Long) {
            withController(context) { c ->
                c.seekTo(positionMs.coerceAtLeast(0L))
            }
        }

        suspend fun seekBy(context: Context, deltaMs: Long) {
            withController(context) { c ->
                val dur = c.duration.coerceAtLeast(0L)
                val target = (c.currentPosition + deltaMs).coerceAtLeast(0L)
                c.seekTo(if (dur > 0L) target.coerceAtMost(dur) else target)
            }
        }

        suspend fun setSpeed(context: Context, speed: Float) {
            withController(context) { c ->
                val clamped = speed.coerceIn(0.5f, 2.5f)
                c.playbackParameters = if (kotlin.math.abs(clamped - 1.0f) < 0.01f) {
                    androidx.media3.common.PlaybackParameters.DEFAULT
                } else {
                    androidx.media3.common.PlaybackParameters(clamped, 1.0f)
                }
            }
        }

        suspend fun stopServicePlayback(context: Context) {
            withController(context) { c ->
                c.sendCustomCommand(SessionCommand(CUSTOM_CMD_STOP_AUDIO, Bundle.EMPTY), Bundle.EMPTY)
            }
        }

        private suspend fun withController(context: Context, action: (MediaController) -> Unit) {
            val token = SessionToken(context, ComponentName(context, CourseAudioPlaybackService::class.java))
            val controller = runCatching {
                MediaController.Builder(context, token).buildAsync().awaitListenable(context)
            }.getOrNull() ?: return
            try {
                action(controller)
            } finally {
                controller.release()
            }
        }

        private data class ResolvedAudioSource(
            val uri: Uri,
            val fileName: String,
            val mimeType: String,
            val isRemoteTelegramStream: Boolean
        )

        private suspend fun resolvePlayableUri(app: TelegramTvApplication, lesson: CourseLessonEntity): ResolvedAudioSource {
            return when {
                lesson.sourceType == "TELEGRAM" && !lesson.driveFileId.isNullOrBlank() -> {
                    val cachedVault = app.container.offlineVaultManager.getExistingVaultForTelegramFile(lesson.driveFileId)
                    if (cachedVault != null) {
                        val resolvedMime = MimeTypeResolver.resolve(cachedVault.fileName, cachedVault.mimeType)
                        StreamProxyForegroundService.start(app, cachedVault.fileName)
                        val vaultUrl = app.container.streamProxyServer.registerVaultStreamAndBuildUrl(
                            vaultId = cachedVault.id,
                            fileName = cachedVault.fileName,
                            mimeType = resolvedMime,
                            fileSize = cachedVault.sizeBytes,
                            localFilePath = cachedVault.localFilePath,
                            keyBytes = app.container.offlineVaultManager.getOrCreateMasterKey()
                        )
                        return ResolvedAudioSource(Uri.parse(vaultUrl), cachedVault.fileName, resolvedMime, isRemoteTelegramStream = false)
                    }
                    app.container.tdLibManager.awaitReadyIfConfigured(8_000L)
                    val tgEntry = app.container.telegramVfsRepository.getFileWithChunks(lesson.driveFileId)?.first
                    val resolvedName = tgEntry?.fileName?.takeIf { it.isNotBlank() } ?: lesson.title
                    val resolvedMime = MimeTypeResolver.resolve(resolvedName, tgEntry?.mimeType ?: lesson.mimeType)
                    StreamProxyForegroundService.start(app, resolvedName)
                    val proxyUrl = app.container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                        vfsFileId = lesson.driveFileId,
                        fileName = resolvedName,
                        mimeType = resolvedMime,
                        fileSize = tgEntry?.totalSize ?: 0L
                    )
                    ResolvedAudioSource(Uri.parse(proxyUrl), resolvedName, resolvedMime, isRemoteTelegramStream = true)
                }
                else -> {
                    val localStr = lesson.localUri.orEmpty()
                    val resolvedMime = MimeTypeResolver.resolve(lesson.title, lesson.mimeType)
                    ResolvedAudioSource(Uri.parse(localStr), lesson.title, resolvedMime, isRemoteTelegramStream = false)
                }
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var studyTickerJob: Job? = null
    private var audioModeObserverJob: Job? = null
    private val cinematicAudioEngine = CinematicAudioEngine()
    @Volatile
    private var latestAudioMode: AudioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS

    private var activeCourse: CourseEntity? = null
    private var playlistLessons: List<CourseLessonEntity> = emptyList()
    private var currentLessonIdx: Int = 0
    private var activeLessonIdTracked: String? = null
    private var activeCourseIdTracked: String? = null
    private var completionFiredForLessonId: String? = null
    private var audioRecoveryAttempts: Int = 0
    @Volatile
    private var activeAudioIsRemoteStream: Boolean = false

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        val app = application as TelegramTvApplication

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(40_000)
            .setReadTimeoutMs(40_000)
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val loadControl = Media3PlayerFactory.createPlayerLoadControl()

        val exo = ExoPlayer.Builder(this, Media3PlayerFactory.createRenderersFactory(this))
            .setMediaSourceFactory(Media3PlayerFactory.createResilientMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .apply {
                Media3PlayerFactory.configureAudioStability(this, isVideo = false)
                pauseAtEndOfMediaItems = true
            }

        // Single-item ExoPlayer + ForwardingPlayer handles manual Next/Prev in app & lockscreen notifications
        // while strictly pausing at lesson completion (NEVER auto-advances to next lesson).
        val sessionPlayer = object : ForwardingPlayer(exo) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(COMMAND_SEEK_TO_NEXT)
                    .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(COMMAND_SEEK_TO_PREVIOUS)
                    .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> currentLessonIdx < playlistLessons.lastIndex
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> currentLessonIdx > 0
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean = currentLessonIdx < playlistLessons.lastIndex
            override fun hasPreviousMediaItem(): Boolean = currentLessonIdx > 0

            override fun play() {
                if (exo.playbackState == Player.STATE_ENDED) {
                    exo.seekTo(0L)
                }
                super.play()
            }

            override fun seekTo(positionMs: Long) {
                completionFiredForLessonId = null
                audioRecoveryAttempts = 0
                super.seekTo(positionMs)
                persistCurrentPosition(exo)
                syncCurrentItemState(exo)
            }

            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                completionFiredForLessonId = null
                audioRecoveryAttempts = 0
                super.seekTo(mediaItemIndex, positionMs)
                persistCurrentPosition(exo)
                syncCurrentItemState(exo)
            }

            override fun seekToNext() = handleManualNext()
            override fun seekToNextMediaItem() = handleManualNext()

            override fun seekToPrevious() = handleManualPrevious()
            override fun seekToPreviousMediaItem() = handleManualPrevious()
        }

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    audioRecoveryAttempts = 0
                }
                if (playbackState == Player.STATE_ENDED) {
                    val currentLesson = playlistLessons.getOrNull(currentLessonIdx)
                    val knownDur = exo.duration.takeIf { it > 0L } ?: (currentLesson?.durationMs ?: 0L)
                    val curPos = exo.currentPosition.coerceAtLeast(0L)
                    if (activeAudioIsRemoteStream &&
                        knownDur > 30_000L &&
                        curPos < knownDur - 15_000L &&
                        audioRecoveryAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS &&
                        currentLesson != null
                    ) {
                        recoverInterruptedAudioStream(app, exo, currentLesson, curPos)
                        return
                    }
                    handlePlaybackEnded(app, exo)
                    return
                }
                syncCurrentItemState(exo)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying && exo.playbackState != Player.STATE_ENDED) {
                    persistCurrentPosition(exo)
                }
                syncCurrentItemState(exo)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                cinematicAudioEngine.attachToSession(audioSessionId, latestAudioMode)
            }

            override fun onPlayerError(error: PlaybackException) {
                app.container.logStore.add("COURSE_AUDIO", "Ses oynatma hatası: ${error.message}")
                val targetLesson = playlistLessons.getOrNull(currentLessonIdx)
                if (audioRecoveryAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS && targetLesson != null) {
                    recoverInterruptedAudioStream(app, exo, targetLesson, exo.currentPosition.coerceAtLeast(0L))
                }
            }
        })

        player = exo
        if (exo.audioSessionId != C.AUDIO_SESSION_ID_UNSET && exo.audioSessionId > 0) {
            cinematicAudioEngine.attachToSession(exo.audioSessionId, latestAudioMode)
        }
        audioModeObserverJob = serviceScope.launch {
            latestAudioMode = AudioEnhancementMode.DOLBY_ATMOS
            val sid = exo.audioSessionId
            if (sid != C.AUDIO_SESSION_ID_UNSET && sid > 0) {
                cinematicAudioEngine.attachToSession(sid, AudioEnhancementMode.DOLBY_ATMOS)
            } else {
                cinematicAudioEngine.setMode(AudioEnhancementMode.DOLBY_ATMOS)
            }
        }

        val stopCommand = SessionCommand(CUSTOM_CMD_STOP_AUDIO, Bundle.EMPTY)
        val closeButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName("Kapat")
            .setSessionCommand(stopCommand)
            .setIconResId(android.R.drawable.ic_menu_close_clear_cancel)
            .build()

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPi = PendingIntent.getActivity(
            this,
            901,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(stopCommand)
                    .add(SessionCommand(CUSTOM_CMD_START_PLAYLIST, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_CMD_SKIP_NEXT, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_CMD_SKIP_PREV, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    CUSTOM_CMD_STOP_AUDIO -> {
                        shutdownAudioPlayback()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CUSTOM_CMD_START_PLAYLIST -> {
                        val cId = args.getString(EXTRA_COURSE_ID).orEmpty()
                        val lId = args.getString(EXTRA_LESSON_ID).orEmpty()
                        val posMs = args.getLong(EXTRA_POSITION_MS, -1L)
                        val spd = args.getFloat(EXTRA_SPEED, 1.0f)
                        serviceScope.launch {
                            loadCourseAndPlayLesson(cId, lId, posMs, spd)
                        }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CUSTOM_CMD_SKIP_NEXT -> {
                        handleManualNext()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    CUSTOM_CMD_SKIP_PREV -> {
                        handleManualPrevious()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivityPi)
            .setCallback(callback)
            .setCustomLayout(ImmutableList.of(closeButton))
            .build()

        setMediaNotificationProvider(DefaultMediaNotificationProvider(this))
        startStudyTimeTracker(app, exo)
    }

    private suspend fun loadCourseAndPlayLesson(
        courseId: String,
        lessonId: String,
        overridePositionMs: Long,
        speed: Float
    ) {
        val app = application as TelegramTvApplication
        val course = app.container.database.courseDao().getCourseById(courseId) ?: return
        val lessons = app.container.courseRepository.getLessonsForCourse(courseId)
        if (lessons.isEmpty()) return

        activeCourse = course
        activeCourseIdTracked = courseId
        playlistLessons = lessons

        val idx = lessons.indexOfFirst { it.id == lessonId }.coerceAtLeast(0)
        playIndex(idx, overridePositionMs, speed)
    }

    private suspend fun playIndex(
        index: Int,
        overridePositionMs: Long = -1L,
        overrideSpeed: Float? = null
    ) {
        val exo = player ?: return
        val app = application as TelegramTvApplication
        val course = activeCourse ?: return
        if (index !in playlistLessons.indices) return

        // Persist outgoing lesson position first
        activeLessonIdTracked?.let { prevId ->
            if (prevId != playlistLessons[index].id) {
                val prevPos = exo.currentPosition.coerceAtLeast(0L)
                val prevDur = exo.duration.coerceAtLeast(0L)
                if (prevPos > 0L) {
                    app.container.courseRepository.updateLessonProgress(prevId, prevPos, prevDur)
                }
            }
        }

        // Refresh lesson entity so lastPositionMs and isCompleted are current
        val freshLessons = app.container.courseRepository.getLessonsForCourse(course.id)
        if (freshLessons.isNotEmpty()) {
            playlistLessons = freshLessons
        }
        val safeIdx = index.coerceIn(0, playlistLessons.lastIndex)
        currentLessonIdx = safeIdx
        val targetLesson = playlistLessons[safeIdx]
        activeLessonIdTracked = targetLesson.id
        completionFiredForLessonId = null

        val rawPos = if (overridePositionMs >= 0L) overridePositionMs else targetLesson.lastPositionMs
        // Rewatching a finished lesson starts cleanly from 00:00 if saved position was at the end
        val startMs = if (targetLesson.isCompleted &&
            targetLesson.durationMs > 0L &&
            rawPos >= (targetLesson.durationMs - 2_000L)
        ) {
            0L
        } else {
            rawPos.coerceAtLeast(0L)
        }

        val resolvedSource = resolvePlayableUri(app, targetLesson)
        activeAudioIsRemoteStream = resolvedSource.isRemoteTelegramStream
        audioRecoveryAttempts = 0
        val extras = Bundle().apply {
            putString(EXTRA_COURSE_ID, course.id)
            putString(EXTRA_LESSON_ID, targetLesson.id)
        }
        val artworkStr = targetLesson.thumbnailUrl ?: course.coverUriOrUrl
        val metadata = MediaMetadata.Builder()
            .setTitle(targetLesson.title)
            .setArtist(course.title)
            .setAlbumTitle(course.title)
            .setArtworkUri(artworkStr?.let { Uri.parse(it) })
            .setExtras(extras)
            .build()

        val itemBuilder = MediaItem.Builder()
            .setMediaId(targetLesson.id)
            .setUri(resolvedSource.uri)
            .setMediaMetadata(metadata)
        Media3PlayerFactory.inferSafeMimeType(
            fileName = resolvedSource.fileName,
            rawMimeType = resolvedSource.mimeType,
            streamUrl = resolvedSource.uri.toString()
        )?.let { safeMime ->
            itemBuilder.setMimeType(safeMime)
        }
        val mediaItem = itemBuilder.build()

        exo.setMediaItem(mediaItem, startMs)
        overrideSpeed?.let { Media3PlayerFactory.applySafeSpeed(exo, it) }
        exo.prepare()
        exo.playWhenReady = true
        syncCurrentItemState(exo)
    }

    private fun recoverInterruptedAudioStream(
        app: TelegramTvApplication,
        exo: ExoPlayer,
        targetLesson: CourseLessonEntity,
        resumeMs: Long
    ) {
        audioRecoveryAttempts++
        val oldUrl = exo.currentMediaItem?.localConfiguration?.uri?.toString()
        DriveMediaCache.invalidateStreamCache(this, oldUrl)
        app.container.streamProxyServer.invalidateStreamByUrl(oldUrl)
        targetLesson.driveFileId?.let { app.container.streamProxyServer.invalidateStreamCache(it) }
        app.container.logStore.add(
            "COURSE_AUDIO",
            "Ses akışı kesildi/erken bitti, önbellek temizlenip kaldığı yerden yenileniyor ($audioRecoveryAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS}, pos=${resumeMs}ms)"
        )
        serviceScope.launch {
            delay(800L * audioRecoveryAttempts)
            runCatching {
                val refreshedSource = resolvePlayableUri(app, targetLesson)
                activeAudioIsRemoteStream = refreshedSource.isRemoteTelegramStream
                val updatedItem = exo.currentMediaItem?.buildUpon()?.setUri(refreshedSource.uri)?.build()
                if (updatedItem != null) {
                    exo.setMediaItem(updatedItem, resumeMs)
                } else {
                    exo.seekTo(resumeMs)
                }
                exo.prepare()
                exo.playWhenReady = true
            }
        }
    }

    private fun handleManualNext() {
        val nextIdx = currentLessonIdx + 1
        if (nextIdx in playlistLessons.indices) {
            serviceScope.launch { playIndex(nextIdx) }
        }
    }

    private fun handleManualPrevious() {
        val prevIdx = currentLessonIdx - 1
        if (prevIdx in playlistLessons.indices) {
            serviceScope.launch { playIndex(prevIdx) }
        } else {
            player?.seekTo(0L)
        }
    }

    private fun handlePlaybackEnded(app: TelegramTvApplication, exo: ExoPlayer) {
        exo.playWhenReady = false
        if (exo.isPlaying) {
            exo.pause()
        }
        val finishedId = exo.currentMediaItem?.mediaId ?: activeLessonIdTracked
        val currentLesson = playlistLessons.getOrNull(currentLessonIdx)
        val finalDur = exo.duration.takeIf { it > 0L }
            ?: currentLesson?.durationMs?.takeIf { it > 0L }
            ?: exo.currentPosition.coerceAtLeast(0L)

        if (finishedId != null) {
            playlistLessons = playlistLessons.map { lesson ->
                if (lesson.id == finishedId) {
                    lesson.copy(
                        isCompleted = true,
                        lastPositionMs = finalDur,
                        durationMs = if (finalDur > 0L) finalDur else lesson.durationMs
                    )
                } else lesson
            }
        }

        // Update UI & notification state synchronously before async DB persistence completes
        syncCurrentItemState(exo, forceEnded = true)

        if (finishedId != null && completionFiredForLessonId != finishedId) {
            completionFiredForLessonId = finishedId
            val sourceDriveId = currentLesson?.driveFileId
            serviceScope.launch {
                val banner = withContext(Dispatchers.IO) {
                    if (finalDur > 0L) {
                        app.container.courseRepository.updateLessonProgress(finishedId, finalDur, finalDur)
                    }
                    app.container.courseRepository.markLessonCompleted(finishedId, true)
                }
                if (banner != null) {
                    app.container.courseCompletionEvents.tryEmit(banner)
                }
                if (!sourceDriveId.isNullOrBlank() && app.container.settingsStore.current().autoDeleteCompletedDownloads) {
                    val deleted = app.container.offlineVaultManager.deleteCachedMediaBySourceIds(listOf(sourceDriveId))
                    if (deleted.isNotEmpty()) {
                        app.container.autoDeleteToastEvents.tryEmit("Dinlenen indirilen içerik otomatik olarak silindi")
                    }
                }
                activeCourseIdTracked?.let { cId ->
                    val refreshed = withContext(Dispatchers.IO) {
                        app.container.courseRepository.getLessonsForCourse(cId)
                    }
                    if (refreshed.isNotEmpty()) {
                        playlistLessons = refreshed
                    }
                }
            }
        }
    }

    private fun startStudyTimeTracker(app: TelegramTvApplication, exo: ExoPlayer) {
        studyTickerJob?.cancel()
        studyTickerJob = serviceScope.launch {
            var lastPlayingElapsedMs = 0L
            var accumulatedPlayingMs = 0L
            var lastPersistElapsedMs = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(350L)
                val nowElapsed = SystemClock.elapsedRealtime()
                val currentLesson = playlistLessons.getOrNull(currentLessonIdx)
                val dur = exo.duration.takeIf { it > 0L } ?: (currentLesson?.durationMs ?: 0L)
                val pos = exo.currentPosition.coerceAtLeast(0L)
                val prematureRemoteEof = activeAudioIsRemoteStream &&
                    dur > 30_000L &&
                    pos < dur - 15_000L &&
                    exo.playbackState == Player.STATE_ENDED
                if (prematureRemoteEof &&
                    audioRecoveryAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS &&
                    currentLesson != null
                ) {
                    lastPlayingElapsedMs = 0L
                    recoverInterruptedAudioStream(app, exo, currentLesson, pos)
                    continue
                }
                val reachedEnd = (exo.playbackState == Player.STATE_ENDED && !prematureRemoteEof) ||
                    (dur > 1_000L && pos >= dur && (exo.isPlaying || exo.playWhenReady || completionFiredForLessonId != (exo.currentMediaItem?.mediaId ?: activeLessonIdTracked)))
                if (reachedEnd) {
                    lastPlayingElapsedMs = 0L
                    handlePlaybackEnded(app, exo)
                    continue
                }
                if (exo.isPlaying && exo.playbackState == Player.STATE_READY) {
                    if (lastPlayingElapsedMs > 0L) {
                        val deltaMs = (nowElapsed - lastPlayingElapsedMs).coerceIn(0L, 2_000L)
                        accumulatedPlayingMs += deltaMs
                        val wholeSeconds = accumulatedPlayingMs / 1_000L
                        if (wholeSeconds > 0L) {
                            accumulatedPlayingMs %= 1_000L
                            val lessonId = exo.currentMediaItem?.mediaId ?: activeLessonIdTracked
                            // Completed lessons are NEVER double-counted into CourseStats on rewatch
                            withContext(Dispatchers.IO) {
                                app.container.courseRepository.recordCourseStudySecondsForLesson(lessonId, wholeSeconds)
                            }
                        }
                    }
                    lastPlayingElapsedMs = nowElapsed
                    if (nowElapsed - lastPersistElapsedMs >= 3_000L) {
                        lastPersistElapsedMs = nowElapsed
                        persistCurrentPosition(exo)
                    }
                } else {
                    lastPlayingElapsedMs = 0L
                }
                syncCurrentItemState(exo)
            }
        }
    }

    private fun persistCurrentPosition(exo: ExoPlayer) {
        val lessonId = exo.currentMediaItem?.mediaId ?: activeLessonIdTracked ?: return
        val pos = exo.currentPosition.coerceAtLeast(0L)
        val dur = exo.duration.coerceAtLeast(0L)
        val app = application as TelegramTvApplication
        serviceScope.launch(Dispatchers.IO) {
            app.container.courseRepository.updateLessonProgress(lessonId, pos, dur)
        }
    }

    private fun syncCurrentItemState(exo: ExoPlayer, forceEnded: Boolean = false) {
        val item = exo.currentMediaItem
        if (item == null) {
            if (_liveState.value.isActive) {
                _liveState.value = CourseAudioState(isActive = false)
            }
            return
        }
        val lessonId = item.mediaId
        val extras = item.mediaMetadata.extras
        val courseId = extras?.getString(EXTRA_COURSE_ID) ?: activeCourseIdTracked
        activeLessonIdTracked = lessonId
        activeCourseIdTracked = courseId

        val currentLesson = playlistLessons.getOrNull(currentLessonIdx)
        val dur = exo.duration.takeIf { it > 0L } ?: (currentLesson?.durationMs ?: 0L)
        val rawPos = exo.currentPosition.coerceAtLeast(0L)
        val isEndedState = forceEnded ||
            exo.playbackState == Player.STATE_ENDED ||
            (dur > 1_000L && rawPos >= dur && !exo.isPlaying)
        val effectivePlaying = if (isEndedState) false else exo.isPlaying
        val effectivePos = if (isEndedState && dur > 0L) dur else rawPos
        val resolvedLessonTitle = currentLesson?.title?.takeIf { it.isNotBlank() }
            ?: item.mediaMetadata.title?.toString().orEmpty()

        _liveState.value = CourseAudioState(
            isActive = true,
            isPlaying = effectivePlaying,
            isEnded = isEndedState,
            courseId = courseId,
            courseTitle = activeCourse?.title ?: item.mediaMetadata.albumTitle?.toString().orEmpty(),
            coverUriOrUrl = activeCourse?.coverUriOrUrl ?: currentLesson?.thumbnailUrl,
            currentLessonId = lessonId,
            currentLessonTitle = resolvedLessonTitle,
            lessonIndex = currentLessonIdx,
            totalLessons = playlistLessons.size,
            hasPrev = currentLessonIdx > 0,
            hasNext = currentLessonIdx < playlistLessons.lastIndex,
            positionMs = effectivePos,
            durationMs = dur.coerceAtLeast(0L),
            playbackSpeed = exo.playbackParameters.speed
        )
    }

    private fun shutdownAudioPlayback() {
        player?.let {
            persistCurrentPosition(it)
            it.stop()
            it.clearMediaItems()
        }
        playlistLessons = emptyList()
        activeCourse = null
        activeLessonIdTracked = null
        activeCourseIdTracked = null
        _liveState.value = CourseAudioState(isActive = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing in background if user swipes away task while listening to audio!
        val exo = player
        if (exo == null || (!exo.playWhenReady && !exo.isPlaying)) {
            shutdownAudioPlayback()
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        studyTickerJob?.cancel()
        audioModeObserverJob?.cancel()
        cinematicAudioEngine.release()
        player?.let { persistCurrentPosition(it) }
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        _liveState.value = CourseAudioState(isActive = false)
        serviceScope.cancel()
        super.onDestroy()
    }
}
