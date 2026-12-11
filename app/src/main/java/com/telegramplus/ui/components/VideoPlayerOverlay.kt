package com.telegramplus.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import com.telegramplus.cloud.WatchPartyMessage
import com.telegramplus.cloud.WatchPartyRoom
import com.telegramplus.ui.theme.SignalGreen
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.TelegramTvApplication
import com.telegramplus.media.CinematicSharpenEffect
import com.telegramplus.media.DriveMediaCache
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.telegramplus.data.local.AudioEnhancementMode
import com.telegramplus.data.local.VirtualEpisodeEntity
import com.telegramplus.data.model.CloudMediaItem
import com.telegramplus.media.ActivePipVideoSession
import com.telegramplus.media.ImmersiveVideoSystemBars
import com.telegramplus.media.Media3PlayerFactory
import com.telegramplus.media.PipPlaybackController
import com.telegramplus.media.PlayerBrightnessLockEffect
import com.telegramplus.media.SubtitleConverter
import com.telegramplus.media.VideoPlayerGestureSurface
import com.telegramplus.media.VirtualEpisodeWindow
import com.telegramplus.media.readInitialPlayerBrightness
import com.telegramplus.media.rememberCinematicAudioBinding
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.util.Formatters
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale

@kotlin.OptIn(ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerOverlay(
    file: CloudMediaItem,
    customStreamUrl: String? = null,
    isTelegramMedia: Boolean = true,
    initialPositionMs: Long = 0L,
    linkedSubtitleVtt: String? = null,
    isLiveStream: Boolean = false,
    showDownloadButton: Boolean = true,
    showCoverPhotoButton: Boolean = true,
    subtitleFontScale: Float = 1.0f,
    onSubtitleFontScaleChange: (Float) -> Unit = {},
    isInPipMode: Boolean = false,
    onOpenSubtitleManager: () -> Unit = {},
    onOpenCoverPhoto: () -> Unit = {},
    onOpenExternalPlayer: (() -> Unit)? = null,
    onRefreshStreamUrl: (suspend () -> String?)? = null,
    onSavePlaybackProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    virtualEpisodes: List<VirtualEpisodeEntity> = emptyList(),
    activeVirtualEpisode: VirtualEpisodeEntity? = null,
    onSwitchVirtualEpisode: (VirtualEpisodeEntity) -> Unit = {},
    onSaveVirtualEpisodeProgress: (episodeId: String, positionMs: Long) -> Unit = { _, _ -> },
    onMarkVirtualEpisodeWatched: (episodeId: String, watched: Boolean) -> Unit = { _, _ -> },
    activeWatchParty: WatchPartyRoom? = null,
    onOpenWatchPartyDialog: () -> Unit = {},
    watchPartyMessages: List<WatchPartyMessage> = emptyList(),
    onSendWatchPartyChat: (String) -> Unit = {},
    onSendWatchPartyReaction: (String) -> Unit = {},
    onSyncWatchPartyHost: (positionMs: Long, isPlaying: Boolean, speed: Float) -> Unit = { _, _, _ -> },
    onOpenCastDialog: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onAutoSwitchToAudio: ((positionMs: Long) -> Unit)? = null,
    onPlaybackCompletedAutoDelete: () -> Unit = {},
    onDownload: () -> Unit,
    onClose: () -> Unit
) {
    ImmersiveVideoSystemBars()

    val context = LocalContext.current
    val activity = context as? Activity
    val epWindow = remember(activeVirtualEpisode) {
        activeVirtualEpisode?.let { VirtualEpisodeWindow.fromEntity(it) }
    }

    val initialStreamUrl = remember(file.id) {
        customStreamUrl.orEmpty()
    }
    var activeStreamUrl by remember(file.id) { mutableStateOf(initialStreamUrl) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackStateInt by remember(file.id) { mutableIntStateOf(Player.STATE_BUFFERING) }
    var seekResetToken by remember(file.id) { mutableIntStateOf(0) }
    var recoveryStatusText by remember(file.id) {
        mutableStateOf<String?>(if (isTelegramMedia) "Telegram akışı hazırlanıyor..." else "Akış hazırlanıyor...")
    }
    var errorText by remember(file.id) { mutableStateOf<String?>(null) }
    var autoRecoverAttempts by remember(file.id) { mutableIntStateOf(0) }
    var pendingAutoRetryToken by remember(file.id) { mutableIntStateOf(0) }
    var manualRetryToken by remember(file.id) { mutableIntStateOf(0) }
    var hasStartedPlaying by remember(file.id, manualRetryToken) { mutableStateOf(false) }
    val resolvedInitialPos = remember(file.id, initialPositionMs, epWindow) {
        epWindow?.clampAbsoluteSeek(initialPositionMs) ?: initialPositionMs.coerceAtLeast(0L)
    }
    var currentPosMs by remember { mutableLongStateOf(resolvedInitialPos) }
    var durationMs by remember { mutableLongStateOf(file.durationMillis ?: 0L) }
    var bufferedPercent by remember { mutableIntStateOf(0) }
    var networkSpeedBytesPerSec by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var tempSpeedBefore2x by remember { mutableStateOf<Float?>(null) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var episodeMenuExpanded by remember { mutableStateOf(false) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var settingsDrawerOpen by remember { mutableStateOf(false) }
    var episodeAutoCompletedId by remember { mutableStateOf<String?>(null) }
    var completedAutoDeleteFired by remember(file.id, activeVirtualEpisode?.id) { mutableStateOf(false) }
    var lowerThirdBadgeVisible by remember { mutableStateOf(false) }
    var subtitlePanelOpen by remember { mutableStateOf(false) }
    var subtitlesEnabled by remember { mutableStateOf(true) }
    var subtitleOffsetMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderFraction by remember { mutableFloatStateOf(0f) }
    var videoWidth by remember { mutableIntStateOf(16) }
    var videoHeight by remember { mutableIntStateOf(9) }
    var brightness by remember { mutableFloatStateOf(readInitialPlayerBrightness(context)) }
    var systemBrightnessBannerVisible by remember { mutableStateOf(false) }
    var autoAudioSwitched by remember(file.id) { mutableStateOf(false) }
    var showRestartFromBeginningPill by remember(file.id, initialPositionMs, activeVirtualEpisode?.id) {
        val threshold = epWindow?.let { it.startMs + 3_000L } ?: 3_000L
        mutableStateOf(resolvedInitialPos >= threshold)
    }
    val bandwidthMeter = remember(context) {
        Media3PlayerFactory.createBandwidthMeter(context)
    }
    val trackSelector = remember(file.id) {
        Media3PlayerFactory.createAdaptiveTrackSelector(context)
    }

    LaunchedEffect(systemBrightnessBannerVisible) {
        if (systemBrightnessBannerVisible) {
            delay(3_200L)
            systemBrightnessBannerVisible = false
        }
    }

    PlayerBrightnessLockEffect(
        lockedBrightness = brightness,
        isActive = !isInPipMode,
        onSystemInterference = { systemBrightnessBannerVisible = true }
    )

    // Helper to build a MediaItem with optional linked WebVTT shifted by subtitleOffsetMs
    fun buildMediaItem(streamUrl: String, vttRaw: String?, offsetMs: Long): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(
                if (streamUrl.startsWith("/")) Uri.fromFile(File(streamUrl))
                else Uri.parse(streamUrl)
            )
            .setCustomCacheKey("tg_vid_${file.id}")
        Media3PlayerFactory.inferSafeMimeType(file.name, file.mimeType, streamUrl)?.let { safeMime ->
            builder.setMimeType(safeMime)
        }
        val subtitleConfigs = buildList {
            if (!vttRaw.isNullOrBlank()) {
                val shifted = if (offsetMs == 0L) vttRaw else SubtitleConverter.shiftWebVtt(vttRaw, offsetMs)
                val subDir = File(context.cacheDir, "player_subs").apply { mkdirs() }
                val subFile = File(subDir, "sub_${file.id}_${offsetMs}.vtt")
                runCatching { subFile.writeText(shifted, Charsets.UTF_8) }
                add(
                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subFile))
                        .setMimeType(MimeTypes.TEXT_VTT)
                        .setLanguage("tr")
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            }
        }
        if (subtitleConfigs.isNotEmpty()) {
            builder.setSubtitleConfigurations(subtitleConfigs)
        }
        return builder.build()
    }

    val exoPlayer = remember(file.id) {
        val dataSourceFactory = Media3PlayerFactory.createResilientDataSourceFactory(
            context = context,
            streamUrl = initialStreamUrl,
            transferListener = bandwidthMeter,
            bypassCache = isLiveStream
        )
        val mediaSourceFactory = Media3PlayerFactory.createResilientMediaSourceFactory(dataSourceFactory)

        ExoPlayer.Builder(context, Media3PlayerFactory.createRenderersFactory(context))
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(Media3PlayerFactory.createPlayerLoadControl())
            .setBandwidthMeter(bandwidthMeter)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .apply {
                Media3PlayerFactory.configureAudioStability(this, isVideo = true)
                setVideoEffects(listOf(CinematicSharpenEffect()))
                setMediaItem(buildMediaItem(initialStreamUrl, linkedSubtitleVtt, 0L))
                if (resolvedInitialPos > 0L && !isLiveStream) {
                    seekTo(resolvedInitialPos)
                }
                prepare()
                playWhenReady = true
            }
    }

    var lastSwitchedEpId by remember(file.id) { mutableStateOf(activeVirtualEpisode?.id) }
    LaunchedEffect(activeVirtualEpisode?.id, exoPlayer) {
        val nextEp = activeVirtualEpisode ?: return@LaunchedEffect
        if (nextEp.id != lastSwitchedEpId) {
            lastSwitchedEpId = nextEp.id
            episodeAutoCompletedId = null
            val win = VirtualEpisodeWindow.fromEntity(nextEp)
            val targetMs = win.resolveInitialResumeMs(nextEp.lastPositionMs)
            seekResetToken++
            exoPlayer.seekTo(targetMs)
            currentPosMs = targetMs
            exoPlayer.playWhenReady = true
        }
    }

    rememberCinematicAudioBinding(exoPlayer, AudioEnhancementMode.DOLBY_ATMOS)

    // React dynamically if linkedSubtitleVtt arrives asynchronously or user adjusts sync offset
    var appliedSubSignature by remember(file.id) { mutableStateOf("${linkedSubtitleVtt?.hashCode()}_0") }
    LaunchedEffect(linkedSubtitleVtt, subtitleOffsetMs, exoPlayer) {
        val nextSig = "${linkedSubtitleVtt?.hashCode()}_$subtitleOffsetMs"
        if (nextSig != appliedSubSignature && !linkedSubtitleVtt.isNullOrBlank()) {
            appliedSubSignature = nextSig
            val savedPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val wasPlaying = exoPlayer.playWhenReady
            exoPlayer.setMediaItem(buildMediaItem(activeStreamUrl, linkedSubtitleVtt, subtitleOffsetMs), savedPos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = wasPlaying
        }
    }

    // Apply subtitle enabled/disabled track selection preference cleanly
    LaunchedEffect(subtitlesEnabled, exoPlayer) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
            .build()
    }

    // Auto-dismiss "Baştan Başlat" pill after 4 seconds
    LaunchedEffect(showRestartFromBeginningPill) {
        if (showRestartFromBeginningPill) {
            delay(4_000L)
            showRestartFromBeginningPill = false
        }
    }

    LaunchedEffect(pendingAutoRetryToken, manualRetryToken) {
        if (pendingAutoRetryToken > 0 || manualRetryToken > 0) {
            if (pendingAutoRetryToken > 0 && manualRetryToken == 0) {
                delay(minOf(800L * autoRecoverAttempts.coerceAtLeast(1), 2_400L))
            }
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
            errorText = null
            isBuffering = true
            DriveMediaCache.invalidateStreamCache(
                context = context,
                streamUrl = activeStreamUrl,
                customCacheKey = "tg_vid_${file.id}"
            )
            (context.applicationContext as? TelegramTvApplication)
                ?.container
                ?.streamProxyServer
                ?.invalidateStreamByUrl(activeStreamUrl)
            val refreshed = runCatching { onRefreshStreamUrl?.invoke() }.getOrNull()
            val targetUrl = refreshed?.takeIf { it.isNotBlank() } ?: activeStreamUrl
            activeStreamUrl = targetUrl
            exoPlayer.setMediaItem(buildMediaItem(targetUrl, linkedSubtitleVtt, subtitleOffsetMs), resumePos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    // 40-second stall watchdog: runs strictly while actively buffering (STATE_BUFFERING / pre-ready)
    // and resets immediately on STATE_READY, isPlaying, or any user seek.
    LaunchedEffect(
        exoPlayer,
        playbackStateInt,
        isPlaying,
        isSeeking,
        errorText,
        seekResetToken,
        manualRetryToken,
        pendingAutoRetryToken
    ) {
        val activelyBuffering = playbackStateInt == Player.STATE_BUFFERING ||
            (!hasStartedPlaying && playbackStateInt != Player.STATE_READY && playbackStateInt != Player.STATE_ENDED)
        if (activelyBuffering && !isPlaying && !isSeeking && errorText == null) {
            var lastPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            var lastBuffered = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            var lastProgressMs = System.currentTimeMillis()
            while (
                (exoPlayer.playbackState == Player.STATE_BUFFERING ||
                    (!hasStartedPlaying && exoPlayer.playbackState != Player.STATE_READY && exoPlayer.playbackState != Player.STATE_ENDED)) &&
                !exoPlayer.isPlaying &&
                !isSeeking &&
                errorText == null
            ) {
                delay(500L)
                if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying) {
                    hasStartedPlaying = true
                    isBuffering = false
                    recoveryStatusText = null
                    break
                }
                val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val curBuf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                if (curPos != lastPos || curBuf > lastBuffered + 16_384L) {
                    lastPos = curPos
                    lastBuffered = curBuf
                    lastProgressMs = System.currentTimeMillis()
                }
                val stalledFor = System.currentTimeMillis() - lastProgressMs
                if (stalledFor >= 4_500L && autoRecoverAttempts == 0) {
                    recoveryStatusText = if (isTelegramMedia) {
                        "Telegram akış parçaları bekleniyor..."
                    } else {
                        "Akış hazırlanıyor..."
                    }
                }
                if (stalledFor >= Media3PlayerFactory.BUFFER_STALL_TIMEOUT_MS) {
                    if (autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS) {
                        autoRecoverAttempts++
                        recoveryStatusText = "Akış yeniden bağlanılıyor ($autoRecoverAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS})..."
                        pendingAutoRetryToken++
                        break
                    } else {
                        exoPlayer.pause()
                        exoPlayer.playWhenReady = false
                        isBuffering = false
                        recoveryStatusText = null
                        errorText = "Akış açılamadı veya zaman aşımına uğradı"
                        break
                    }
                }
            }
        }
    }

    DisposableEffect(exoPlayer) {
        fun checkAudioOnlyTracksAndHandoff() {
            if (onAutoSwitchToAudio != null &&
                !autoAudioSwitched &&
                !isLiveStream &&
                exoPlayer.playbackState == Player.STATE_READY
            ) {
                val tracks = exoPlayer.currentTracks
                val hasVideo = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                val hasAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
                if (hasAudio && !hasVideo) {
                    autoAudioSwitched = true
                    exoPlayer.playWhenReady = false
                    exoPlayer.pause()
                    onAutoSwitchToAudio(exoPlayer.currentPosition.coerceAtLeast(0L))
                }
            }
        }

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                playbackStateInt = playbackState
                isBuffering = playbackState == Player.STATE_BUFFERING && errorText == null
                if (playbackState == Player.STATE_READY) {
                    hasStartedPlaying = true
                    isBuffering = false
                    errorText = null
                    recoveryStatusText = null
                    autoRecoverAttempts = 0
                    if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
                    checkAudioOnlyTracksAndHandoff()
                } else if (playbackState == Player.STATE_BUFFERING && recoveryStatusText == null) {
                    recoveryStatusText = if (isTelegramMedia) "İlk veri tamponu bekleniyor..." else "Akış hazırlanıyor..."
                } else if (playbackState == Player.STATE_ENDED) {
                    val dur = exoPlayer.duration.coerceAtLeast(durationMs)
                    val pos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
                    if (!isLiveStream && dur > 30_000L && pos < dur - 15_000L &&
                        autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS
                    ) {
                        autoRecoverAttempts++
                        recoveryStatusText = "Akış kesildi, kaldığı yerden yenileniyor ($autoRecoverAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS})..."
                        pendingAutoRetryToken++
                    } else if (!isLiveStream && dur > 0L) {
                        onSavePlaybackProgress(dur, dur)
                        if (!completedAutoDeleteFired) {
                            completedAutoDeleteFired = true
                            onPlaybackCompletedAutoDelete()
                        }
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                checkAudioOnlyTracksAndHandoff()
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    hasStartedPlaying = true
                    isBuffering = false
                    errorText = null
                    recoveryStatusText = null
                } else {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.coerceAtLeast(durationMs)
                    if (pos > 0L) onSavePlaybackProgress(pos, dur)
                    epWindow?.let { win -> onSaveVirtualEpisodeProgress(win.episodeId, pos.coerceIn(win.startMs, win.endMs)) }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                if (autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS) {
                    autoRecoverAttempts++
                    recoveryStatusText = "Akış yeniden bağlanılıyor ($autoRecoverAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS})..."
                    pendingAutoRetryToken++
                } else {
                    recoveryStatusText = null
                    errorText = if (!isTelegramMedia) {
                        "Akış açılamadı veya zaman aşımına uğradı"
                    } else {
                        Media3PlayerFactory.describePlaybackError(error)
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val finalPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val finalDur = exoPlayer.duration.coerceAtLeast(durationMs)
            if (finalPos > 0L) {
                onSavePlaybackProgress(finalPos, finalDur)
            }
            epWindow?.let { win -> onSaveVirtualEpisodeProgress(win.episodeId, finalPos.coerceIn(win.startMs, win.endMs)) }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(exoPlayer, file.name, isPlaying, videoWidth, videoHeight, epWindow) {
        PipPlaybackController.registerSession(
            ActivePipVideoSession(
                title = file.name,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                isPlaying = isPlaying,
                onTogglePlayPause = {
                    val win = epWindow
                    if (win != null && !exoPlayer.isPlaying && win.isAtOrPastEnd(exoPlayer.currentPosition, toleranceMs = 250L)) {
                        episodeAutoCompletedId = null
                        seekResetToken++
                        exoPlayer.seekTo(win.startMs)
                        currentPosMs = win.startMs
                        exoPlayer.play()
                    } else if (exoPlayer.isPlaying) {
                        exoPlayer.pause()
                    } else {
                        exoPlayer.play()
                    }
                },
                onSeekRelativeMs = { deltaMs ->
                    val win = epWindow
                    val target = if (win != null) {
                        win.clampAbsoluteSeek(exoPlayer.currentPosition + deltaMs)
                    } else if (deltaMs < 0) {
                        (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
                    } else {
                        val raw = exoPlayer.currentPosition + deltaMs
                        if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                    }
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(target)
                    currentPosMs = target
                    onSavePlaybackProgress(target, durationMs)
                    win?.let { onSaveVirtualEpisodeProgress(it.episodeId, target.coerceIn(it.startMs, it.endMs)) }
                }
            )
        )
        onDispose {
            PipPlaybackController.clearSession()
        }
    }

    // Update live playback position, buffer %, network speed & persist resume position every 3s
    LaunchedEffect(exoPlayer, epWindow) {
        var tick = 0
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (!isSeeking) {
                currentPosMs = pos
            }
            if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
            bufferedPercent = exoPlayer.bufferedPercentage.coerceIn(0, 100)
            networkSpeedBytesPerSec = (bandwidthMeter.bitrateEstimate / 8L).coerceAtLeast(0L)
            epWindow?.let { win ->
                if (exoPlayer.isPlaying && win.isAtOrPastEnd(pos)) {
                    exoPlayer.pause()
                    exoPlayer.playWhenReady = false
                    exoPlayer.seekTo(win.endMs)
                    currentPosMs = win.endMs
                    if (episodeAutoCompletedId != win.episodeId) {
                        episodeAutoCompletedId = win.episodeId
                        onMarkVirtualEpisodeWatched(win.episodeId, true)
                        onSaveVirtualEpisodeProgress(win.episodeId, win.endMs)
                    }
                    if (!completedAutoDeleteFired) {
                        completedAutoDeleteFired = true
                        onPlaybackCompletedAutoDelete()
                    }
                    controlsVisible = true
                }
            }
            if (!isLiveStream && epWindow == null && durationMs > 30_000L && pos >= (durationMs * 0.985).toLong() && !completedAutoDeleteFired) {
                completedAutoDeleteFired = true
                onPlaybackCompletedAutoDelete()
            }
            tick++
            if (tick % 6 == 0 && exoPlayer.isPlaying && pos > 0L) {
                onSavePlaybackProgress(pos, durationMs)
                epWindow?.let { win -> onSaveVirtualEpisodeProgress(win.episodeId, pos.coerceIn(win.startMs, win.endMs)) }
            }
            delay(500L)
        }
    }

    // Auto-hide controls after 3.5 seconds while playing
    LaunchedEffect(controlsVisible, isPlaying, speedMenuExpanded, episodeMenuExpanded, subtitlePanelOpen, isSeeking, settingsDrawerOpen, isScreenLocked) {
        if (controlsVisible && isPlaying && !speedMenuExpanded && !episodeMenuExpanded && !subtitlePanelOpen && !isSeeking && !settingsDrawerOpen && !isScreenLocked) {
            delay(3500L)
            controlsVisible = false
        }
    }

    BackHandler {
        if (isScreenLocked) {
            isScreenLocked = false
        } else if (settingsDrawerOpen) {
            settingsDrawerOpen = false
        } else if (subtitlePanelOpen) {
            subtitlePanelOpen = false
        } else {
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("video_player_overlay")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                    keepScreenOn = true
                    subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleFontScale)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                view.subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subtitleFontScale)
            },
            modifier = Modifier.fillMaxSize()
        )

        VideoPlayerGestureSurface(
            brightness = brightness,
            onBrightnessChange = { brightness = it },
            onTemporary2xChanged = { active ->
                if (!isScreenLocked) {
                    if (active) {
                        if (tempSpeedBefore2x == null) tempSpeedBefore2x = playbackSpeed
                        playbackSpeed = 2.0f
                        Media3PlayerFactory.applySafeSpeed(exoPlayer, 2.0f)
                    } else {
                        val prev = tempSpeedBefore2x ?: 1.0f
                        tempSpeedBefore2x = null
                        playbackSpeed = prev
                        Media3PlayerFactory.applySafeSpeed(exoPlayer, prev)
                    }
                }
            },
            onSingleTap = {
                if (isScreenLocked) {
                    // Tap while locked
                } else if (settingsDrawerOpen) {
                    settingsDrawerOpen = false
                } else if (subtitlePanelOpen) {
                    subtitlePanelOpen = false
                } else {
                    controlsVisible = !controlsVisible
                }
            },
            onSeekRelative = { deltaMs ->
                if (!isScreenLocked) {
                    val win = epWindow
                    val target = if (win != null) {
                        win.clampAbsoluteSeek(exoPlayer.currentPosition + deltaMs)
                    } else {
                        val raw = exoPlayer.currentPosition + deltaMs
                        if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
                    }
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(target)
                    currentPosMs = target
                    onSavePlaybackProgress(target, durationMs)
                    win?.let { onSaveVirtualEpisodeProgress(it.episodeId, target.coerceIn(it.startMs, it.endMs)) }
                }
            },
            isPipMode = isInPipMode,
            systemBrightnessAlertVisible = systemBrightnessBannerVisible
        )

        if (activeWatchParty != null) {
            WatchPartyPlayerHud(
                room = activeWatchParty,
                messages = watchPartyMessages,
                onSendChat = onSendWatchPartyChat,
                onSendReaction = onSendWatchPartyReaction,
                onOpenRoomSheet = onOpenWatchPartyDialog,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            )
        }

        TelegramTvVideoWatermarkOverlay(
            title = activeVirtualEpisode?.title ?: file.name,
            isInPipMode = isInPipMode,
            showBottomTitle = !lowerThirdBadgeVisible
        )

        EpisodeTransitionLowerThirdBadge(
            episodeKey = activeVirtualEpisode?.id ?: file.id,
            episodeLabel = activeVirtualEpisode?.let {
                "BÖLÜM ${it.episodeNumber} / ${virtualEpisodes.size.coerceAtLeast(1)}"
            },
            title = activeVirtualEpisode?.title ?: file.name,
            isInPipMode = isInPipMode,
            onVisibilityChanged = { lowerThirdBadgeVisible = it }
        )

        LaunchedEffect(activeWatchParty?.positionMs, activeWatchParty?.isPlaying) {
            val room = activeWatchParty ?: return@LaunchedEffect
            if (!room.isHost) {
                val delta = kotlin.math.abs(exoPlayer.currentPosition - room.positionMs)
                if (delta > 2_500L) {
                    exoPlayer.seekTo(room.positionMs)
                    currentPosMs = room.positionMs
                }
                if (exoPlayer.isPlaying != room.isPlaying) {
                    exoPlayer.playWhenReady = room.isPlaying
                }
            }
        }

        LaunchedEffect(currentPosMs, isPlaying, playbackSpeed) {
            val room = activeWatchParty
            if (room != null && room.isHost) {
                if (kotlin.math.abs(currentPosMs - room.positionMs) > 1_500L || room.isPlaying != isPlaying) {
                    onSyncWatchPartyHost(currentPosMs, isPlaying, playbackSpeed)
                }
            }
        }

        if (isBuffering && errorText == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                if (!recoveryStatusText.isNullOrBlank() && !isInPipMode) {
                    Surface(
                        color = Color(0xBB0E1118),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = recoveryStatusText!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // 4-second "Baştan Başlat" floating pill when auto-resumed
        AnimatedVisibility(
            visible = showRestartFromBeginningPill && !isInPipMode && errorText == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 18.dp, bottom = 92.dp)
        ) {
            Surface(
                color = Color(0xDD14161D),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        val startTarget = epWindow?.startMs ?: 0L
                        seekResetToken++
                        exoPlayer.seekTo(startTarget)
                        currentPosMs = startTarget
                        showRestartFromBeginningPill = false
                    }
                    .testTag("video_restart_from_beginning_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Baştan Başlat",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        if (errorText != null) {
            Surface(
                color = Color(0xEE161820),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = onClose) {
                            Text("Kapat", color = Color(0xFFB8C2D4))
                        }
                        if (onOpenExternalPlayer != null) {
                            OutlinedButton(
                                onClick = {
                                    exoPlayer.pause()
                                    onOpenExternalPlayer()
                                }
                            ) {
                                Text("Harici Aç", color = Color.White)
                            }
                        }
                        Button(
                            onClick = {
                                autoRecoverAttempts = 0
                                recoveryStatusText = if (isTelegramMedia) "Telegram akışı yenileniyor..." else "Akış hazırlanıyor..."
                                errorText = null
                                isBuffering = true
                                manualRetryToken++
                            }
                        ) {
                            Text("Tekrar Dene")
                        }
                    }
                }
            }
        }

        // Screen Lock floating unlock button
        AnimatedVisibility(
            visible = isScreenLocked && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 18.dp, start = 18.dp)
        ) {
            Surface(
                color = Color(0xCC1A1C24),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, Color(0x55FFFFFF)),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { isScreenLocked = false }
                    .testTag("player_unlock_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Kilidi Aç",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Kilidi Aç",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Main Controls Overlay
        AnimatedVisibility(
            visible = !isInPipMode && !isScreenLocked && !settingsDrawerOpen && (controlsVisible || errorText != null),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar with cinematic back, title, subtitle, watch party, lock & settings
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xD9000000), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0x991A1C22))
                            .border(1.dp, Color(0x28FFFFFF), CircleShape)
                            .testTag("video_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Geri",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp)
                    ) {
                        val mainTitle = activeVirtualEpisode?.title ?: file.name
                        Text(
                            text = mainTitle,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitleText = buildString {
                            if (activeVirtualEpisode != null) {
                                append("Bölüm ${activeVirtualEpisode.episodeNumber}/${virtualEpisodes.size}")
                                if (file.name.isNotBlank()) append(" • ${file.name}")
                            } else {
                                val speedStr = if (networkSpeedBytesPerSec > 0L) {
                                    Formatters.formatSpeedMBps(networkSpeedBytesPerSec.toDouble())
                                } else {
                                    "Önbellek"
                                }
                                append("Tampon %$bufferedPercent • $speedStr")
                                if (file.sizeLong > 0L) append(" • ${Formatters.formatBytes(file.sizeLong)}")
                            }
                        }
                        Text(
                            text = subtitleText,
                            color = Color(0xFFB0B7C3),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Birlikte İzle Button
                        Surface(
                            color = if (activeWatchParty != null) SignalGreen.copy(alpha = 0.25f) else Color(0x33FFFFFF),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, if (activeWatchParty != null) SignalGreen else Color(0x55FFFFFF)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onOpenWatchPartyDialog)
                                .testTag("video_watch_party_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = "Birlikte İzle",
                                    tint = if (activeWatchParty != null) SignalGreen else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = activeWatchParty?.let { "Oda: ${it.roomCode}" } ?: "Birlikte İzle",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (onAddToPlaylist != null) {
                            IconButton(
                                onClick = onAddToPlaylist,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x991A1C22))
                                    .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                    .testTag("video_add_to_playlist_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = "Listeye Ekle",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (onOpenCastDialog != null) {
                            IconButton(
                                onClick = onOpenCastDialog,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x991A1C22))
                                    .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                    .testTag("video_cast_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cast,
                                    contentDescription = "TV'ye Yansıt",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Ekran Kilidi Button
                        IconButton(
                            onClick = { isScreenLocked = true },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0x991A1C22))
                                .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                .testTag("player_lock_screen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = "Ekranı Kilitle",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Ayarlar Gear Button
                        IconButton(
                            onClick = { settingsDrawerOpen = true },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0x991A1C22))
                                .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                .testTag("player_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Ayarlar",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Subtitle Live Control Panel (Sync Shift & Settings)
                if (subtitlePanelOpen) {
                    Surface(
                        color = Color(0xEE14161D),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 64.dp, end = 12.dp, start = 12.dp)
                            .fillMaxWidth(0.88f)
                            .testTag("video_subtitle_panel")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Altyazı (${file.linkedSubtitleName ?: "Dahili"})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = subtitlesEnabled,
                                    onCheckedChange = { subtitlesEnabled = it }
                                )
                            }

                            // Yazı Boyutu presets
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Yazı Boyutu",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFB8C2D4)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(
                                        0.8f to "Küçük",
                                        1.0f to "Normal",
                                        1.3f to "Büyük",
                                        1.6f to "Dev"
                                    ).forEach { (scale, label) ->
                                        FilterChip(
                                            selected = kotlin.math.abs(subtitleFontScale - scale) < 0.08f,
                                            onClick = { onSubtitleFontScaleChange(scale) },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }

                            // Live Sync Shift (-5.0s .. +5.0s, 0.5s steps)
                            if (!linkedSubtitleVtt.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = "Senkron Kaydırma",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color(0xFFB8C2D4)
                                        )
                                        val secStr = String.format(Locale.US, "%+.1f sn", subtitleOffsetMs / 1000.0)
                                        Text(
                                            text = secStr,
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                subtitleOffsetMs = (subtitleOffsetMs - 500L).coerceAtLeast(-5_000L)
                                            },
                                            modifier = Modifier.testTag("subtitle_shift_minus")
                                        ) {
                                            Icon(Icons.Rounded.Remove, contentDescription = "-0.5 sn", tint = Color.White)
                                        }
                                        TextButton(onClick = { subtitleOffsetMs = 0L }) {
                                            Text("0s", color = Color.White)
                                        }
                                        IconButton(
                                            onClick = {
                                                subtitleOffsetMs = (subtitleOffsetMs + 500L).coerceAtMost(5_000L)
                                            },
                                            modifier = Modifier.testTag("subtitle_shift_plus")
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "+0.5 sn", tint = Color.White)
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    subtitlePanelOpen = false
                                    onOpenSubtitleManager()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Kalıcı Altyazı Ekle / Yönet (.srt, .vtt, .ass)", color = Color.White)
                            }
                        }
                    }
                }

                // Center Playback Controls (Exact 5-button cinematic cluster) — hidden while error dialog is visible
                if (errorText == null) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val sortedVeps = remember(virtualEpisodes) { virtualEpisodes.sortedBy { it.episodeNumber } }
                        val currentEpIdx = sortedVeps.indexOfFirst { it.id == activeVirtualEpisode?.id }
                        val prevEp = if (currentEpIdx > 0) sortedVeps[currentEpIdx - 1] else null
                        val nextEp = if (currentEpIdx >= 0 && currentEpIdx < sortedVeps.size - 1) sortedVeps[currentEpIdx + 1] else null

                        // Button 1: Previous Episode / Track
                        IconButton(
                            onClick = {
                                if (prevEp != null) {
                                    onSwitchVirtualEpisode(prevEp)
                                } else {
                                    val minBound = epWindow?.startMs ?: 0L
                                    seekResetToken++
                                    exoPlayer.seekTo(minBound)
                                    currentPosMs = minBound
                                }
                            },
                            enabled = prevEp != null || currentPosMs > 5_000L,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0x991A1C22))
                                .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                .testTag("video_prev_virtual_ep")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Önceki",
                                tint = if (prevEp != null || currentPosMs > 5_000L) Color.White else Color(0x55FFFFFF),
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Button 2: 10s Backward
                        IconButton(
                            onClick = {
                                val minBound = epWindow?.startMs ?: 0L
                                val t = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(minBound)
                                if (epWindow != null && !epWindow.isAtOrPastEnd(t, toleranceMs = 200L)) {
                                    episodeAutoCompletedId = null
                                }
                                autoRecoverAttempts = 0
                                seekResetToken++
                                exoPlayer.seekTo(t)
                                currentPosMs = t
                                onSavePlaybackProgress(t, durationMs)
                                epWindow?.let { onSaveVirtualEpisodeProgress(it.episodeId, t.coerceIn(it.startMs, it.endMs)) }
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color(0x991A1C22))
                                .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                .testTag("video_replay_10_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = "10 saniye geri",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        // Button 3: Large White Circular Play/Pause with Black Icon
                        IconButton(
                            onClick = {
                                val win = epWindow
                                if (win != null && !exoPlayer.isPlaying && win.isAtOrPastEnd(exoPlayer.currentPosition, toleranceMs = 250L)) {
                                    episodeAutoCompletedId = null
                                    seekResetToken++
                                    exoPlayer.seekTo(win.startMs)
                                    currentPosMs = win.startMs
                                    exoPlayer.play()
                                } else if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    exoPlayer.play()
                                }
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .testTag("video_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Duraklat" else "Oynat",
                                tint = Color.Black,
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        // Button 4: 10s Forward
                        IconButton(
                            onClick = {
                                val win = epWindow
                                autoRecoverAttempts = 0
                                if (win != null) {
                                    val t = win.clampAbsoluteSeek(exoPlayer.currentPosition + 10_000L)
                                    if (win.isAtOrPastEnd(t, toleranceMs = 150L)) {
                                        seekResetToken++
                                        exoPlayer.seekTo(win.endMs)
                                        exoPlayer.playWhenReady = false
                                        exoPlayer.pause()
                                        currentPosMs = win.endMs
                                        if (episodeAutoCompletedId != win.episodeId) {
                                            episodeAutoCompletedId = win.episodeId
                                            onMarkVirtualEpisodeWatched(win.episodeId, true)
                                            onSaveVirtualEpisodeProgress(win.episodeId, win.endMs)
                                        }
                                        if (!completedAutoDeleteFired) {
                                            completedAutoDeleteFired = true
                                            onPlaybackCompletedAutoDelete()
                                        }
                                    } else {
                                        seekResetToken++
                                        exoPlayer.seekTo(t)
                                        currentPosMs = t
                                        onSaveVirtualEpisodeProgress(win.episodeId, t)
                                    }
                                    onSavePlaybackProgress(currentPosMs, durationMs)
                                } else {
                                    val target = exoPlayer.currentPosition + 10_000L
                                    val clamped = if (durationMs > 0L) target.coerceAtMost(durationMs) else target
                                    seekResetToken++
                                    exoPlayer.seekTo(clamped)
                                    currentPosMs = clamped
                                    onSavePlaybackProgress(clamped, durationMs)
                                }
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color(0x991A1C22))
                                .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                .testTag("video_forward_10_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = "10 saniye ileri",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        // Button 5: Next Episode / Track
                        IconButton(
                            onClick = {
                                if (nextEp != null) {
                                    onSwitchVirtualEpisode(nextEp)
                                } else if (durationMs > 0L) {
                                    val endTarget = epWindow?.endMs ?: durationMs
                                    seekResetToken++
                                    exoPlayer.seekTo(endTarget)
                                    currentPosMs = endTarget
                                }
                            },
                            enabled = nextEp != null || (durationMs > 0L && currentPosMs < durationMs - 5_000L),
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0x991A1C22))
                                .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                .testTag("video_next_virtual_ep")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Sonraki",
                                tint = if (nextEp != null || (durationMs > 0L && currentPosMs < durationMs - 5_000L)) Color.White else Color(0x55FFFFFF),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Bottom Seekbar + Duration + Aspect/Fullscreen Buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xD9000000))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    val effectiveDur = epWindow?.durationMs ?: durationMs.coerceAtLeast(1L)
                    val safeDuration = effectiveDur.coerceAtLeast(1L)
                    val isEffectivelyLive = isLiveStream || exoPlayer.isCurrentMediaItemLive

                    if (!isEffectivelyLive) {
                        val sliderPos = if (isSeeking) {
                            seekSliderFraction
                        } else if (epWindow != null) {
                            epWindow.progressFraction(currentPosMs)
                        } else {
                            (currentPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                        }
                        Slider(
                            value = sliderPos,
                            onValueChange = { frac ->
                                isSeeking = true
                                seekSliderFraction = frac.coerceIn(0f, 1f)
                                currentPosMs = epWindow?.absoluteTargetFromFraction(seekSliderFraction)
                                    ?: (seekSliderFraction * safeDuration).toLong()
                            },
                            onValueChangeFinished = {
                                val win = epWindow
                                autoRecoverAttempts = 0
                                if (win != null) {
                                    val target = win.absoluteTargetFromFraction(seekSliderFraction)
                                    val wasPlaying = exoPlayer.playWhenReady
                                    seekResetToken++
                                    if (win.isAtOrPastEnd(target, toleranceMs = 150L)) {
                                        exoPlayer.seekTo(win.endMs)
                                        exoPlayer.playWhenReady = false
                                        exoPlayer.pause()
                                        currentPosMs = win.endMs
                                        if (episodeAutoCompletedId != win.episodeId) {
                                            episodeAutoCompletedId = win.episodeId
                                            onMarkVirtualEpisodeWatched(win.episodeId, true)
                                        }
                                        onSaveVirtualEpisodeProgress(win.episodeId, win.endMs)
                                        onSavePlaybackProgress(win.endMs, durationMs)
                                    } else {
                                        episodeAutoCompletedId = null
                                        exoPlayer.seekTo(target)
                                        exoPlayer.playWhenReady = wasPlaying
                                        currentPosMs = target
                                        onSaveVirtualEpisodeProgress(win.episodeId, target)
                                        onSavePlaybackProgress(target, durationMs)
                                    }
                                } else {
                                    val target = (seekSliderFraction * safeDuration).toLong()
                                    val wasPlaying = exoPlayer.playWhenReady
                                    seekResetToken++
                                    exoPlayer.seekTo(target)
                                    exoPlayer.playWhenReady = wasPlaying
                                    currentPosMs = target
                                    onSavePlaybackProgress(target, durationMs)
                                }
                                isSeeking = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = Color(0x4DFFFFFF)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val displayCur = epWindow?.relativePositionMs(currentPosMs) ?: currentPosMs
                        val displayDur = epWindow?.durationMs ?: durationMs
                        Text(
                            text = if (isEffectivelyLive) {
                                "CANLI YAYIN"
                            } else {
                                "${Formatters.formatDurationMillis(displayCur) ?: "00:00"} / ${Formatters.formatDurationMillis(displayDur) ?: "--:--"}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Fullscreen Toggle Button
                            IconButton(
                                onClick = {
                                    isLandscape = !isLandscape
                                    activity?.requestedOrientation = if (isLandscape) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    }
                                },
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x991A1C22))
                                    .border(1.dp, Color(0x28FFFFFF), CircleShape)
                                    .testTag("video_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = if (isLandscape) "Dikey Görünüm" else "Yatay Tam Ekran",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Modern Cinematic Settings Drawer (matching telegram-tv-video-ayarlar screenshot)
        AnimatedVisibility(
            visible = settingsDrawerOpen && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { settingsDrawerOpen = false }
                    )
            ) {
                Surface(
                    color = Color(0xF215171C),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, Color(0xFF282C34)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(end = 16.dp, top = 12.dp, bottom = 12.dp)
                        .widthIn(min = 290.dp, max = 360.dp)
                        .fillMaxWidth(0.86f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("player_settings_drawer")
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Ayarlar",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { settingsDrawerOpen = false },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Ayarları Kapat",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // VİDEO HIZI
                        SettingsSegmentedPillRow(
                            title = "VİDEO HIZI",
                            options = listOf(
                                0.75f to "0.75x",
                                1.0f to "1.0x",
                                1.25f to "1.25x",
                                1.5f to "1.5x",
                                2.0f to "2.0x"
                            ),
                            selectedValue = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                .minByOrNull { kotlin.math.abs(it - playbackSpeed) } ?: 1.0f,
                            onSelect = { speed ->
                                playbackSpeed = speed
                                Media3PlayerFactory.applySafeSpeed(exoPlayer, speed)
                            }
                        )

                        // ALTYAZI
                        SettingsSegmentedPillRow(
                            title = "ALTYAZI",
                            options = listOf(
                                false to "Kapalı",
                                true to "Türkçe"
                            ),
                            selectedValue = subtitlesEnabled,
                            onSelect = { subtitlesEnabled = it }
                        )

                        // Subtitle Sync / Settings Button
                        OutlinedButton(
                            onClick = {
                                settingsDrawerOpen = false
                                subtitlePanelOpen = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Altyazı Senkronu ve Gelişmiş Ayarlar", color = Color.White, fontSize = 12.sp)
                        }

                        if (virtualEpisodes.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    settingsDrawerOpen = false
                                    episodeMenuExpanded = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Bölümler (${virtualEpisodes.size})", color = Color.White, fontSize = 12.sp)
                            }
                        }

                        if (showCoverPhotoButton) {
                            OutlinedButton(
                                onClick = {
                                    settingsDrawerOpen = false
                                    exoPlayer.pause()
                                    onOpenCoverPhoto()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Kapak Fotoğrafı Ekle", color = Color.White, fontSize = 12.sp)
                            }
                        }

                        if (onOpenExternalPlayer != null) {
                            OutlinedButton(
                                onClick = {
                                    settingsDrawerOpen = false
                                    exoPlayer.pause()
                                    onOpenExternalPlayer()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Harici Oynatıcıda Aç", color = Color.White, fontSize = 12.sp)
                            }
                        }

                        if (showDownloadButton) {
                            OutlinedButton(
                                onClick = {
                                    settingsDrawerOpen = false
                                    onDownload()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cihaza / Kasaya İndir", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> SettingsSegmentedPillRow(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = Color(0xFF8E95A2),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Surface(
            color = Color(0xFF0A0B0E),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                options.forEach { (value, label) ->
                    val isSelected = value == selectedValue
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isSelected) Color.White else Color.Transparent)
                            .clickable { onSelect(value) }
                            .padding(vertical = 9.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
