package com.telegramplus.ui.components

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.telegramplus.TelegramTvApplication
import com.telegramplus.data.local.AudioEnhancementMode
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.data.local.VirtualEpisodeEntity
import com.telegramplus.data.model.CloudMediaItem
import com.telegramplus.data.repository.LessonCompletionBanner
import com.telegramplus.media.ActivePipVideoSession
import com.telegramplus.media.CinematicSharpenEffect
import com.telegramplus.media.DriveMediaCache
import com.telegramplus.media.ImmersiveVideoSystemBars
import com.telegramplus.media.Media3PlayerFactory
import com.telegramplus.media.PipPlaybackController
import com.telegramplus.media.PlayerBrightnessLockEffect
import com.telegramplus.media.SubtitleConverter
import com.telegramplus.media.VideoPlayerGestureSurface
import com.telegramplus.media.VirtualEpisodeWindow
import com.telegramplus.media.readInitialPlayerBrightness
import com.telegramplus.media.rememberCinematicAudioBinding
import com.telegramplus.service.CourseAudioState
import com.telegramplus.ui.theme.DownloadViolet
import com.telegramplus.ui.theme.MiniPlayerBorder
import com.telegramplus.ui.theme.MiniPlayerSurface
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.TurboEmerald
import com.telegramplus.ui.viewmodel.ActiveCourseVideoSession
import com.telegramplus.ui.viewmodel.ActiveMovieSession
import com.telegramplus.util.Formatters
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private fun enterVideoPipMode(activity: Activity?, videoWidth: Int, videoHeight: Int) {
    if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    runCatching {
        val paramsBuilder = PictureInPictureParams.Builder()
        if (videoWidth > 0 && videoHeight > 0) {
            paramsBuilder.setAspectRatio(Rational(videoWidth.coerceIn(1, 239), videoHeight.coerceIn(1, 239)))
        }
        activity.enterPictureInPictureMode(paramsBuilder.build())
    }
}

@Composable
private fun PlayerCircleIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    sizeDp: androidx.compose.ui.unit.Dp = 42.dp,
    iconSizeDp: androidx.compose.ui.unit.Dp = 20.dp,
    enabled: Boolean = true
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(Color(0x991A1C22))
            .border(1.dp, Color(0x28FFFFFF), CircleShape)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) Color.White else Color(0x55FFFFFF),
            modifier = Modifier.size(iconSizeDp)
        )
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

@Composable
private fun TelegramTvVideoPlayerHud(
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    currentPosMs: Long,
    durationMs: Long,
    sliderValue: Float,
    isLandscape: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSettings: () -> Unit,
    onPrevious: () -> Unit,
    onReplay10: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward10: () -> Unit,
    onNext: () -> Unit,
    onSliderChange: (Float) -> Unit,
    onSliderChangeFinished: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenCast: (() -> Unit)? = null,
    showCenterControls: Boolean = true
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerCircleIconButton(
                onClick = onBack,
                contentDescription = "Geri",
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                iconSizeDp = 24.dp
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp)
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = Color(0xFFB0B7C3),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onOpenCast != null) {
                    PlayerCircleIconButton(
                        onClick = onOpenCast,
                        contentDescription = "TV'ye Yansıt",
                        icon = Icons.Rounded.Cast,
                        iconSizeDp = 19.dp,
                        modifier = Modifier.testTag("player_cast_button")
                    )
                }
                PlayerCircleIconButton(
                    onClick = onEnterPip,
                    contentDescription = "Resim İçinde Resim",
                    icon = Icons.Rounded.PictureInPictureAlt,
                    iconSizeDp = 19.dp
                )
                PlayerCircleIconButton(
                    onClick = onOpenSettings,
                    contentDescription = "Ayarlar",
                    icon = Icons.Rounded.Settings,
                    iconSizeDp = 20.dp,
                    modifier = Modifier.testTag("player_settings_button")
                )
            }
        }

        // Center Transport Controls (hidden while an error dialog is displayed)
        if (showCenterControls) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerCircleIconButton(
                    onClick = onPrevious,
                    enabled = hasPrevious,
                    contentDescription = "Önceki",
                    icon = Icons.Rounded.SkipPrevious,
                    sizeDp = 46.dp,
                    iconSizeDp = 22.dp
                )
                PlayerCircleIconButton(
                    onClick = onReplay10,
                    contentDescription = "10 saniye geri",
                    icon = Icons.Rounded.Replay10,
                    sizeDp = 52.dp,
                    iconSizeDp = 26.dp
                )
                IconButton(
                    onClick = onTogglePlayPause,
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
                PlayerCircleIconButton(
                    onClick = onForward10,
                    contentDescription = "10 saniye ileri",
                    icon = Icons.Rounded.Forward10,
                    sizeDp = 52.dp,
                    iconSizeDp = 26.dp
                )
                PlayerCircleIconButton(
                    onClick = onNext,
                    enabled = hasNext,
                    contentDescription = "Sonraki",
                    icon = Icons.Rounded.SkipNext,
                    sizeDp = 46.dp,
                    iconSizeDp = 22.dp
                )
            }
        }

        // Bottom Slider + Time + Fullscreen Toggle
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Slider(
                value = sliderValue.coerceIn(0f, 1f),
                onValueChange = onSliderChange,
                onValueChangeFinished = onSliderChangeFinished,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color(0x4DFFFFFF)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${Formatters.formatDurationMillis(currentPosMs) ?: "00:00"} / ${Formatters.formatDurationMillis(durationMs) ?: "--:--"}",
                    color = Color.White,
                    fontFamily = MonoFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                PlayerCircleIconButton(
                    onClick = onToggleFullscreen,
                    contentDescription = if (isLandscape) "Dikey Görünüm" else "Yatay Tam Ekran",
                    icon = if (isLandscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    sizeDp = 40.dp,
                    iconSizeDp = 20.dp
                )
            }
        }
    }
}

@Composable
private fun TelegramTvPlayerSettingsDrawer(
    visible: Boolean,
    playbackSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    subtitleEnabled: Boolean,
    onSelectSubtitleEnabled: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    extraActions: @Composable () -> Unit = {}
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x55000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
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
                    .widthIn(min = 290.dp, max = 350.dp)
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
                            onClick = onDismiss,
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
                        onSelect = onSelectSpeed
                    )

                    extraActions()
                }
            }
        }
    }
}

@Composable
private fun DrawerUtilityChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        color = Color(0xFF0A0B0E),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, Color(0xFF282C34)),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

// Floating top celebration/progress banner emitted whenever a Course lesson completes
@Composable
fun LessonCompletionBannerOverlay(
    banner: LessonCompletionBanner?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = banner != null,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (banner != null) {
            Surface(
                color = Color(0xF0111827),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, TurboEmerald.copy(alpha = 0.7f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lesson_completion_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = TurboEmerald,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${banner.completedCount}/${banner.totalCount} Ders Tamamlandı • %${banner.percent} İlerleme",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = if (banner.courseJustCompleted) {
                                "${banner.courseTitle} kursu tamamen bitti!"
                            } else {
                                "${banner.lessonTitle} tamamlandı"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFA7F3D0),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = Color.White)
                    }
                }
            }
        }
    }
}

// =====================================================================
// MODULE 1 PLAYER: COURSE VIDEO PLAYER
// - Strictly stops on lesson end & auto-completes (NO auto-next)
// - Completed rewatches never add duplicate study time
// - Supports Cover Photo action & fast SeekParameters.CLOSEST_SYNC
// =====================================================================

@OptIn(UnstableApi::class)
@Composable
fun CourseVideoPlayerOverlay(
    session: ActiveCourseVideoSession,
    isInPipMode: Boolean = false,
    onAutoDetectedAudioOnly: (lessonId: String, positionMs: Long, speed: Float) -> Unit = { _, _, _ -> },
    onSelectLesson: (CourseLessonEntity) -> Unit,
    onSaveProgress: (lessonId: String, posMs: Long, durMs: Long) -> Unit,
    onRecordStudySecond: (lessonId: String) -> Unit,
    onMarkLessonCompleted: (lessonId: String) -> Unit,
    onOpenCoverPhoto: () -> Unit = {},
    onOpenExternalPlayer: (() -> Unit)? = null,
    onRefreshStreamUrl: (suspend () -> String?)? = null,
    onPlaybackCompletedAutoDelete: (lessonId: String) -> Unit = {},
    onClose: () -> Unit
) {
    ImmersiveVideoSystemBars()

    val context = LocalContext.current
    val activity = context as? Activity
    val lesson = session.currentLesson
    val isTelegramMedia = lesson.sourceType == "TELEGRAM"
    val currentIdx = session.lessons.indexOfFirst { it.id == lesson.id }.coerceAtLeast(0)
    val prevLesson = session.lessons.getOrNull(currentIdx - 1)
    val nextLesson = session.lessons.getOrNull(currentIdx + 1)

    var activeStreamUrl by remember(lesson.id) { mutableStateOf(session.streamUrl) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackStateInt by remember(lesson.id) { mutableIntStateOf(Player.STATE_BUFFERING) }
    var seekResetToken by remember(lesson.id) { mutableIntStateOf(0) }
    var recoveryStatusText by remember(lesson.id) {
        mutableStateOf<String?>(if (isTelegramMedia) "Telegram dersi hazırlanıyor..." else "Ders akışı hazırlanıyor...")
    }
    var errorText by remember(lesson.id) { mutableStateOf<String?>(null) }
    var autoRecoverAttempts by remember(lesson.id) { mutableIntStateOf(0) }
    var pendingAutoRetryToken by remember(lesson.id) { mutableIntStateOf(0) }
    var manualRetryToken by remember(lesson.id) { mutableIntStateOf(0) }
    var currentPosMs by remember(lesson.id) { mutableLongStateOf(session.startPositionMs.coerceAtLeast(0L)) }
    var durationMs by remember(lesson.id) { mutableLongStateOf(lesson.durationMs.coerceAtLeast(0L)) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var tempSpeedBefore2x by remember { mutableStateOf<Float?>(null) }
    var settingsDrawerOpen by remember { mutableStateOf(false) }
    var lowerThirdBadgeVisible by remember { mutableStateOf(false) }
    var completedAutoDeleteFired by remember(lesson.id) { mutableStateOf(false) }
    var localSubVtt by remember(lesson.id) { mutableStateOf<String?>(null) }
    var localSubEnabled by remember(lesson.id) { mutableStateOf(false) }
    var localSubOffsetY by remember(lesson.id) { mutableFloatStateOf(0.12f) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderFraction by remember { mutableFloatStateOf(0f) }
    var videoWidth by remember { mutableIntStateOf(16) }
    var videoHeight by remember { mutableIntStateOf(9) }
    var brightness by remember { mutableFloatStateOf(readInitialPlayerBrightness(context)) }
    var systemBrightnessBannerVisible by remember { mutableStateOf(false) }
    var autoAudioSwitched by remember(lesson.id) { mutableStateOf(false) }

    val courseSharpenEffect = remember(lesson.id) {
        CinematicSharpenEffect()
    }

    val localCourseSubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var name = "altyazi.srt"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0) c.getString(col)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
            }
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (raw != null && raw.isNotEmpty()) {
                localSubVtt = SubtitleConverter.convertToWebVtt(raw, name)
                localSubEnabled = true
            }
        }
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

    fun buildCourseMediaItem(streamUrl: String): MediaItem {
        val uri = if (streamUrl.startsWith("/")) Uri.fromFile(File(streamUrl)) else Uri.parse(streamUrl)
        val builder = MediaItem.Builder().setUri(uri)
        Media3PlayerFactory.inferSafeMimeType(lesson.title, lesson.mimeType, streamUrl)?.let { safeMime ->
            builder.setMimeType(safeMime)
        }
        return builder.build()
    }

    val courseBandwidthMeter = remember(context) {
        Media3PlayerFactory.createBandwidthMeter(context)
    }
    val courseTrackSelector = remember(lesson.id) {
        Media3PlayerFactory.createAdaptiveTrackSelector(context)
    }

    val exoPlayer = remember(lesson.id) {
        val dataSourceFactory = Media3PlayerFactory.createResilientDataSourceFactory(
            context = context,
            streamUrl = session.streamUrl,
            transferListener = courseBandwidthMeter
        )
        val mediaSourceFactory = Media3PlayerFactory.createResilientMediaSourceFactory(dataSourceFactory)

        ExoPlayer.Builder(context, Media3PlayerFactory.createRenderersFactory(context))
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(courseTrackSelector)
            .setLoadControl(Media3PlayerFactory.createPlayerLoadControl())
            .setBandwidthMeter(courseBandwidthMeter)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .apply {
                Media3PlayerFactory.configureAudioStability(this, isVideo = true)
                setVideoEffects(listOf(courseSharpenEffect))
                setMediaItem(buildCourseMediaItem(session.streamUrl))
                if (session.startPositionMs >= 1_500L) {
                    seekTo(session.startPositionMs)
                }
                prepare()
                playWhenReady = true
            }
    }

    rememberCinematicAudioBinding(exoPlayer, AudioEnhancementMode.DOLBY_ATMOS)

    LaunchedEffect(pendingAutoRetryToken, manualRetryToken) {
        if (pendingAutoRetryToken > 0 || manualRetryToken > 0) {
            if (pendingAutoRetryToken > 0 && manualRetryToken == 0) {
                delay(minOf(800L * autoRecoverAttempts.coerceAtLeast(1), 2_400L))
            }
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
            errorText = null
            isBuffering = true
            DriveMediaCache.invalidateStreamCache(context, activeStreamUrl)
            (context.applicationContext as? TelegramTvApplication)
                ?.container
                ?.streamProxyServer
                ?.invalidateStreamByUrl(activeStreamUrl)
            val refreshed = runCatching { onRefreshStreamUrl?.invoke() }.getOrNull()
            val targetUrl = refreshed?.takeIf { it.isNotBlank() } ?: activeStreamUrl
            activeStreamUrl = targetUrl
            exoPlayer.setMediaItem(buildCourseMediaItem(targetUrl), resumePos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(
        exoPlayer,
        playbackStateInt,
        isPlaying,
        isSeeking,
        errorText,
        seekResetToken,
        manualRetryToken,
        pendingAutoRetryToken,
        lesson.id
    ) {
        if (playbackStateInt == Player.STATE_BUFFERING && !isPlaying && !isSeeking && errorText == null) {
            var lastPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            var lastBuffered = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            var lastProgressMs = System.currentTimeMillis()
            while (exoPlayer.playbackState == Player.STATE_BUFFERING && !exoPlayer.isPlaying && !isSeeking && errorText == null) {
                delay(500L)
                if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying) {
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
                        "Ders bağlantısı bekleniyor..."
                    }
                }
                if (stalledFor >= Media3PlayerFactory.BUFFER_STALL_TIMEOUT_MS) {
                    if (autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS) {
                        autoRecoverAttempts++
                        recoveryStatusText = "Akış yeniden bağlanılıyor ($autoRecoverAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS})..."
                        pendingAutoRetryToken++
                        break
                    } else {
                        isBuffering = false
                        recoveryStatusText = null
                        errorText = "Ders yüklenemedi: Akış zaman aşımına uğradı"
                        break
                    }
                }
            }
        }
    }

    DisposableEffect(exoPlayer, lesson.id) {
        fun checkAudioOnlyTracksAndHandoff() {
            if (!autoAudioSwitched && exoPlayer.playbackState == Player.STATE_READY) {
                val tracks = exoPlayer.currentTracks
                val hasVideo = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                val hasAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
                if (hasAudio && !hasVideo) {
                    autoAudioSwitched = true
                    exoPlayer.playWhenReady = false
                    exoPlayer.pause()
                    onAutoDetectedAudioOnly(
                        lesson.id,
                        exoPlayer.currentPosition.coerceAtLeast(0L),
                        playbackSpeed
                    )
                }
            }
        }

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                playbackStateInt = playbackState
                isBuffering = playbackState == Player.STATE_BUFFERING && errorText == null
                if (playbackState == Player.STATE_READY) {
                    errorText = null
                    recoveryStatusText = null
                    autoRecoverAttempts = 0
                    if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
                    checkAudioOnlyTracksAndHandoff()
                } else if (playbackState == Player.STATE_BUFFERING && recoveryStatusText == null) {
                    recoveryStatusText = if (isTelegramMedia) "İlk veri tamponu bekleniyor..." else "Tamponlanıyor..."
                } else if (playbackState == Player.STATE_ENDED) {
                    val finalDur = exoPlayer.duration.coerceAtLeast(durationMs)
                    val curPos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
                    if (finalDur > 30_000L && curPos < finalDur - 15_000L &&
                        autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS
                    ) {
                        autoRecoverAttempts++
                        recoveryStatusText = "Akış kesildi, kaldığı yerden yenileniyor ($autoRecoverAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS})..."
                        pendingAutoRetryToken++
                    } else {
                        // Strictly pause at lesson end and mark completed — NEVER auto-next
                        exoPlayer.playWhenReady = false
                        recoveryStatusText = null
                        onSaveProgress(lesson.id, finalDur, finalDur)
                        onMarkLessonCompleted(lesson.id)
                        if (!completedAutoDeleteFired) {
                            completedAutoDeleteFired = true
                            onPlaybackCompletedAutoDelete(lesson.id)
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
                    isBuffering = false
                    errorText = null
                    recoveryStatusText = null
                } else {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.coerceAtLeast(durationMs)
                    if (pos > 0L) onSaveProgress(lesson.id, pos, dur)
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
                    errorText = "Ders yüklenemedi: ${Media3PlayerFactory.describePlaybackError(error)}"
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(durationMs)
            if (pos > 0L) onSaveProgress(lesson.id, pos, dur)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(exoPlayer, lesson.title, isPlaying, videoWidth, videoHeight) {
        PipPlaybackController.registerSession(
            ActivePipVideoSession(
                title = lesson.title,
                videoWidth = videoWidth,
                videoHeight = videoHeight,
                isPlaying = isPlaying,
                onTogglePlayPause = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                onSeekRelativeMs = { deltaMs ->
                    val target = if (deltaMs < 0) {
                        (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
                    } else {
                        val raw = exoPlayer.currentPosition + deltaMs
                        if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                    }
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(target)
                    currentPosMs = target
                    onSaveProgress(lesson.id, target, durationMs)
                }
            )
        )
        onDispose {
            PipPlaybackController.clearSession()
        }
    }

    // Track exact wall-clock study seconds using SystemClock.elapsedRealtime() ONLY while actually playing
    LaunchedEffect(exoPlayer, lesson.id, lesson.isCompleted) {
        var lastPlayingElapsedMs = 0L
        var accumulatedPlayingMs = 0L
        var lastSavedPositionAtElapsedMs = SystemClock.elapsedRealtime()
        while (true) {
            delay(350L)
            val nowElapsed = SystemClock.elapsedRealtime()
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (!isSeeking) {
                currentPosMs = pos
            }
            if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
            val activelyPlaying = exoPlayer.isPlaying && exoPlayer.playbackState == Player.STATE_READY
            if (activelyPlaying) {
                if (lastPlayingElapsedMs > 0L) {
                    val deltaMs = (nowElapsed - lastPlayingElapsedMs).coerceIn(0L, 2_000L)
                    accumulatedPlayingMs += deltaMs
                    while (accumulatedPlayingMs >= 1_000L) {
                        accumulatedPlayingMs -= 1_000L
                        if (!lesson.isCompleted) {
                            onRecordStudySecond(lesson.id)
                        }
                    }
                }
                lastPlayingElapsedMs = nowElapsed
                if (nowElapsed - lastSavedPositionAtElapsedMs >= 3_000L && pos > 0L) {
                    lastSavedPositionAtElapsedMs = nowElapsed
                    onSaveProgress(lesson.id, pos, durationMs)
                }
                if (durationMs > 30_000L && pos >= (durationMs * 0.985).toLong() && !completedAutoDeleteFired) {
                    completedAutoDeleteFired = true
                    onPlaybackCompletedAutoDelete(lesson.id)
                }
            } else {
                lastPlayingElapsedMs = 0L
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, settingsDrawerOpen, isSeeking) {
        if (controlsVisible && isPlaying && !settingsDrawerOpen && !isSeeking) {
            delay(3500L)
            controlsVisible = false
        }
    }

    BackHandler {
        if (settingsDrawerOpen) settingsDrawerOpen = false else onClose()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("course_video_player_overlay")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                    keepScreenOn = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
            },
            modifier = Modifier.fillMaxSize()
        )

        VideoPlayerGestureSurface(
            brightness = brightness,
            onBrightnessChange = { brightness = it },
            onTemporary2xChanged = { active ->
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
            },
            onSingleTap = {
                if (settingsDrawerOpen) settingsDrawerOpen = false
                else controlsVisible = !controlsVisible
            },
            isPipMode = isInPipMode,
            systemBrightnessAlertVisible = systemBrightnessBannerVisible
        )

        DraggableSubtitleOverlay(
            vttContent = localSubVtt,
            currentPositionMs = currentPosMs,
            syncOffsetMs = 0L,
            enabled = localSubEnabled,
            offsetYFractionFromBottom = localSubOffsetY,
            fontScale = 1.0f,
            showDragHint = false,
            slotTag = "course_sub",
            dragHintText = "",
            activeTextColor = Color.White,
            onOffsetYCommitted = { newY -> localSubOffsetY = newY }
        )

        TelegramTvVideoWatermarkOverlay(
            title = lesson.title,
            isInPipMode = isInPipMode,
            showBottomTitle = !lowerThirdBadgeVisible
        )

        EpisodeTransitionLowerThirdBadge(
            episodeKey = lesson.id,
            episodeLabel = "DERS ${currentIdx + 1} / ${session.lessons.size.coerceAtLeast(1)}",
            title = lesson.title,
            isInPipMode = isInPipMode,
            onVisibilityChanged = { lowerThirdBadgeVisible = it }
        )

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

        errorText?.let { err ->
            Surface(
                color = Color(0xEE181A22),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = err,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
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
                                recoveryStatusText = if (isTelegramMedia) "Telegram akışı yenileniyor..." else "Yeniden bağlanılıyor..."
                                errorText = null
                                isBuffering = true
                                manualRetryToken++
                            }
                        ) {
                            Text("Yeniden Dene")
                        }
                    }
                }
            }
        }

        val safeDur = durationMs.coerceAtLeast(1L)
        val sliderFrac = if (isSeeking) seekSliderFraction else (currentPosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

        AnimatedVisibility(
            visible = !isInPipMode && !settingsDrawerOpen && (controlsVisible || errorText != null),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            TelegramTvVideoPlayerHud(
                title = lesson.title,
                subtitle = "${session.course.title} • Ders ${currentIdx + 1}/${session.lessons.size}",
                isPlaying = isPlaying,
                hasPrevious = prevLesson != null,
                hasNext = nextLesson != null,
                currentPosMs = currentPosMs,
                durationMs = durationMs,
                sliderValue = sliderFrac,
                isLandscape = isLandscape,
                onBack = onClose,
                onEnterPip = { enterVideoPipMode(activity, videoWidth, videoHeight) },
                onOpenSettings = { settingsDrawerOpen = true },
                onPrevious = { prevLesson?.let(onSelectLesson) },
                onReplay10 = {
                    val t = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(t)
                    currentPosMs = t
                    onSaveProgress(lesson.id, t, durationMs)
                },
                onTogglePlayPause = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                onForward10 = {
                    val raw = exoPlayer.currentPosition + 10_000L
                    val t = if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(t)
                    currentPosMs = t
                    onSaveProgress(lesson.id, t, durationMs)
                },
                onNext = { nextLesson?.let(onSelectLesson) },
                onSliderChange = { frac ->
                    isSeeking = true
                    seekSliderFraction = frac.coerceIn(0f, 1f)
                    currentPosMs = (seekSliderFraction * safeDur).toLong()
                },
                onSliderChangeFinished = {
                    val target = (seekSliderFraction * safeDur).toLong()
                    val wasPlaying = exoPlayer.playWhenReady
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(target)
                    exoPlayer.playWhenReady = wasPlaying
                    currentPosMs = target
                    onSaveProgress(lesson.id, target, durationMs)
                    isSeeking = false
                },
                onToggleFullscreen = {
                    isLandscape = !isLandscape
                    activity?.requestedOrientation = if (isLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                },
                showCenterControls = (errorText == null)
            )
        }

        if (!isInPipMode) {
            TelegramTvPlayerSettingsDrawer(
                visible = settingsDrawerOpen,
                playbackSpeed = playbackSpeed,
                onSelectSpeed = { spd ->
                    playbackSpeed = spd
                    Media3PlayerFactory.applySafeSpeed(exoPlayer, spd)
                },
                subtitleEnabled = localSubEnabled && !localSubVtt.isNullOrBlank(),
                onSelectSubtitleEnabled = { enable ->
                    if (!enable) {
                        localSubEnabled = false
                    } else if (!localSubVtt.isNullOrBlank()) {
                        localSubEnabled = true
                    } else {
                        localCourseSubLauncher.launch(arrayOf("*/*"))
                    }
                },
                onDismiss = { settingsDrawerOpen = false },
                extraActions = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DrawerUtilityChip(
                            label = "SRT Seç",
                            icon = Icons.Rounded.UploadFile,
                            onClick = { localCourseSubLauncher.launch(arrayOf("*/*")) }
                        )
                        DrawerUtilityChip(
                            label = "Kapak",
                            icon = Icons.Rounded.Image,
                            onClick = {
                                settingsDrawerOpen = false
                                exoPlayer.pause()
                                onOpenCoverPhoto()
                            }
                        )
                    }
                    if (onOpenExternalPlayer != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DrawerUtilityChip(
                                label = "Harici Aç",
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                onClick = {
                                    settingsDrawerOpen = false
                                    exoPlayer.pause()
                                    onOpenExternalPlayer()
                                }
                            )
                        }
                    }
                }
            )
        }
    }
}

// =====================================================================
// MODULE 1 FLOATING MINI AUDIO PLAYER + FULLSCREEN AUDIO PLAYER
// Matches telegram-tv-mini-oynatici & telegram-tv-ses-oynatici mockups
// =====================================================================

@Composable
private fun ConcentricAudioArtwork(
    coverUriOrUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    ringRadiusScale: Float = 1f
) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(Color(0xFF3E2972), Color(0xFF28194E)))
        ),
        contentAlignment = Alignment.Center
    ) {
        if (!coverUriOrUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUriOrUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                val baseR = (size.minDimension * 0.14f) * ringRadiusScale
                drawCircle(
                    color = Color(0xFF5D3FD3).copy(alpha = 0.55f),
                    radius = baseR * 2.5f,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = (3.5f * ringRadiusScale))
                )
                drawCircle(
                    color = Color(0xFF7B5CFA).copy(alpha = 0.72f),
                    radius = baseR * 1.75f,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = (3.5f * ringRadiusScale))
                )
                drawCircle(
                    color = Color(0xFFB197FC),
                    radius = baseR,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = (3.8f * ringRadiusScale))
                )
                drawCircle(
                    color = Color(0xFFD0BFFF),
                    radius = baseR * 0.35f,
                    center = center
                )
            }
        }
    }
}

@Composable
fun CourseMiniAudioBar(
    state: CourseAudioState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isActive) return

    val safeDur = state.durationMs.coerceAtLeast(1L)
    val progress = if (state.isEnded) 1f else (state.positionMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

    Surface(
        color = MiniPlayerSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MiniPlayerBorder),
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onExpand)
            .testTag("course_mini_audio_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ConcentricAudioArtwork(
                    coverUriOrUrl = state.coverUriOrUrl,
                    contentDescription = state.courseTitle,
                    ringRadiusScale = 0.8f,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(11.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentLessonTitle.ifBlank { state.courseTitle },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.isEnded) {
                            "Tamamlandı • ${Formatters.formatDurationMillis(state.durationMs) ?: "--:--"}"
                        } else {
                            "${Formatters.formatDurationMillis(state.positionMs) ?: "00:00"} / ${Formatters.formatDurationMillis(state.durationMs) ?: "--:--"}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = if (state.isEnded) TurboEmerald else Color(0xFFC4B5FD),
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("mini_audio_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (state.isPlaying && !state.isEnded) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying && !state.isEnded) "Duraklat" else "Oynat",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(
                    onClick = onNext,
                    enabled = state.hasNext,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("mini_audio_next_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Sonraki Ders",
                        tint = if (state.hasNext) Color.White else Color(0x55FFFFFF),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = Color.White,
                trackColor = Color(0x33FFFFFF),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }
    }
}

@Composable
fun CourseAudioFullOverlay(
    state: CourseAudioState,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onStopAndClose: () -> Unit
) {
    if (!state.isActive) return

    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }
    var speedMenuExpanded by remember { mutableStateOf(false) }

    BackHandler { onCollapse() }

    Surface(
        color = Color(0xFF050508),
        modifier = Modifier
            .fillMaxSize()
            .testTag("course_audio_full_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF271847), Color(0xFF100B1C), Color(0xFF050508))
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar matching mockup
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = Color(0x26FFFFFF),
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("collapse_audio_player_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Küçült",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (state.isEnded) "TAMAMLANDI" else "SESLİ DERS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        ),
                        color = if (state.isEnded) TurboEmerald else Color(0xFFC4B5FD)
                    )
                    if (state.totalLessons > 0) {
                        Text(
                            text = "${state.lessonIndex + 1} / ${state.totalLessons}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color(0xFFA8B3C5)
                        )
                    }
                }
                Surface(
                    color = Color(0x26FFFFFF),
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(onClick = onStopAndClose, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Durdur ve Kapat",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Large rounded square artwork
            Surface(
                color = Color(0xFF2A1D4E),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, Color(0x2FFFFFFF)),
                shadowElevation = 18.dp,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .widthIn(max = 290.dp)
                    .aspectRatio(1f)
            ) {
                ConcentricAudioArtwork(
                    coverUriOrUrl = state.coverUriOrUrl,
                    contentDescription = state.courseTitle,
                    ringRadiusScale = 1.4f,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Titles, slider, transport, chips & switch-to-video button
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = state.currentLessonTitle.ifBlank { "Kurs Dersi" },
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.courseTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF9CA3AF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val safeDur = state.durationMs.coerceAtLeast(1L)
                val previewPos = if (isSeeking) (seekFraction * safeDur).toLong() else state.positionMs
                val remainingMs = (state.durationMs - previewPos).coerceAtLeast(0L)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = if (isSeeking) seekFraction else (state.positionMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            isSeeking = true
                            seekFraction = frac.coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            onSeekTo((seekFraction * safeDur).toLong())
                            isSeeking = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color(0x33FFFFFF)
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = Formatters.formatDurationMillis(previewPos) ?: "00:00",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color(0xFFA8B3C5)
                        )
                        Text(
                            text = "-${Formatters.formatDurationMillis(remainingMs) ?: "--:--"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color(0xFFA8B3C5)
                        )
                    }
                }

                // Transport Bar (⏮ ↺10 [White Circle] ↻10 ⏭)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onPrev, enabled = state.hasPrev, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "Önceki",
                            tint = if (state.hasPrev) Color.White else Color(0x44FFFFFF),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    IconButton(onClick = { onSeekBy(-10_000L) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Duraklat" else "Oynat",
                            tint = Color.Black,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    IconButton(onClick = { onSeekBy(10_000L) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = onNext, enabled = state.hasNext, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Sonraki",
                            tint = if (state.hasNext) Color.White else Color(0x44FFFFFF),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Two dark pills row: Speed chip ("1.0x") & Audio DSP chip ("Dolby Atmos" / "Orta")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Surface(
                            color = Color(0xFF17181E),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color(0xFF282B34)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { speedMenuExpanded = true }
                        ) {
                            Text(
                                text = "${state.playbackSpeed}x",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = speedMenuExpanded,
                            onDismissRequest = { speedMenuExpanded = false }
                        ) {
                            listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                DropdownMenuItem(
                                    text = { Text(if (kotlin.math.abs(state.playbackSpeed - spd) < 0.05f) "✓ ${spd}x" else "${spd}x") },
                                    onClick = {
                                        onSetSpeed(spd)
                                        speedMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// MODULE 2 PLAYER: MOVIE CINEMA PLAYER
// - Single ExoPlayer + mutable AtomicReference CAS GLSL Shader (zero crash)
// - Immersive edge-to-edge display cutout fit (Galaxy A25 5G 1080x2340)
// - True resume persistence for both movies & virtual episodes
// - In-player manual Episode Picker drawer (no forced auto-next)
// - Dual independent draggable & scalable subtitles (1st + 2nd tracks)
// =====================================================================

@OptIn(UnstableApi::class)
@Composable
fun MovieCinemaPlayerOverlay(
    session: ActiveMovieSession,
    isInPipMode: Boolean = false,
    onSaveProgress: (movieId: String, posMs: Long, durMs: Long) -> Unit,
    onSaveEpisodeProgress: (episodeId: String, posMs: Long) -> Unit,
    onUpdateSubtitleAppearance: (movieId: String, slot: Int, offsetY: Float, fontScale: Float) -> Unit,
    onSetSubtitleEnabled: (movieId: String, slot: Int, enabled: Boolean) -> Unit,
    onPickLocalSubtitle: (movieId: String, slot: Int, uri: Uri, fileName: String) -> Unit,
    onClearSubtitle: (movieId: String, slot: Int) -> Unit,
    onOpenOnlineSubtitleSearch: (movieTitle: String, slot: Int) -> Unit,
    onMarkVirtualEpisodeWatched: (episodeId: String, watched: Boolean) -> Unit,
    onSwitchVirtualEpisode: (VirtualEpisodeEntity) -> Unit,
    onOpenCoverPhoto: () -> Unit = {},
    onOpenExternalPlayer: (() -> Unit)? = null,
    onRefreshStreamUrl: (suspend () -> String?)? = null,
    onOpenCastDialog: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onPlaybackCompletedAutoDelete: (movieId: String, episodeId: String?) -> Unit = { _, _ -> },
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity
    val movie = session.movie
    val isTelegramMedia = movie.sourceType == "TELEGRAM"
    val activeEp = session.activeEpisode

    val isTrimmedEp = session.isLocalTrimmedEpisode && activeEp != null
    val timelineBaseMs = if (isTrimmedEp && activeEp != null) activeEp.startMs else 0L
    val epWindow = remember(activeEp?.id, activeEp?.startMs, activeEp?.endMs, isTrimmedEp) {
        activeEp?.let { ep ->
            if (isTrimmedEp) {
                VirtualEpisodeWindow(
                    episodeId = ep.id,
                    title = ep.title,
                    startMs = 0L,
                    endMs = (ep.endMs - ep.startMs).coerceAtLeast(1L)
                )
            } else {
                VirtualEpisodeWindow.fromEntity(ep)
            }
        }
    }
    val saveMappedEpisodePos: (VirtualEpisodeWindow, Long) -> Unit = { win, playerPosMs ->
        val clamped = win.clampAbsoluteSeek(playerPosMs)
        onSaveEpisodeProgress(win.episodeId, (timelineBaseMs + clamped).coerceAtLeast(0L))
    }

    ImmersiveVideoSystemBars()

    var activeStreamUrl by remember(movie.id) { mutableStateOf(session.streamUrl) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackStateInt by remember(movie.id) { mutableIntStateOf(Player.STATE_BUFFERING) }
    var seekResetToken by remember(movie.id) { mutableIntStateOf(0) }
    var recoveryStatusText by remember(movie.id) {
        mutableStateOf<String?>(if (isTelegramMedia) "Telegram akışı hazırlanıyor..." else "Film akışı hazırlanıyor...")
    }
    var errorText by remember(movie.id) { mutableStateOf<String?>(null) }
    var autoRecoverAttempts by remember(movie.id) { mutableIntStateOf(0) }
    var pendingAutoRetryToken by remember(movie.id) { mutableIntStateOf(0) }
    var manualRetryToken by remember(movie.id) { mutableIntStateOf(0) }
    var currentPosMs by remember(movie.id, activeEp?.id) {
        mutableLongStateOf(
            epWindow?.clampAbsoluteSeek(session.startPositionMs)
                ?: session.startPositionMs.coerceAtLeast(0L)
        )
    }
    var durationMs by remember(movie.id) { mutableLongStateOf(movie.durationMs.coerceAtLeast(0L)) }
    val effectiveDurMs = epWindow?.durationMs ?: durationMs.coerceAtLeast(1L)
    var controlsVisible by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var tempSpeedBefore2x by remember { mutableStateOf<Float?>(null) }
    var settingsDrawerOpen by remember { mutableStateOf(false) }
    var subtitlePanelOpen by remember { mutableStateOf(false) }
    var activeSubSlot by remember { mutableIntStateOf(1) }
    var episodePanelOpen by remember { mutableStateOf(false) }
    var subtitle1OffsetMs by remember { mutableLongStateOf(0L) }
    var subtitle2OffsetMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderFraction by remember {
        mutableFloatStateOf(
            epWindow?.progressFraction(session.startPositionMs) ?: 0f
        )
    }
    var episodeAutoCompletedId by remember(activeEp?.id) { mutableStateOf<String?>(null) }
    var completedAutoDeleteFired by remember(movie.id, activeEp?.id) { mutableStateOf(false) }
    var lowerThirdBadgeVisible by remember { mutableStateOf(false) }
    var videoWidth by remember { mutableIntStateOf(16) }
    var videoHeight by remember { mutableIntStateOf(9) }
    var brightness by remember { mutableFloatStateOf(readInitialPlayerBrightness(context)) }
    var systemBrightnessBannerVisible by remember { mutableStateOf(false) }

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

    val localSubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var name = "altyazi.srt"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0) c.getString(col)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
            }
            onPickLocalSubtitle(movie.id, activeSubSlot, uri, name)
        }
    }

    val sharpenEffect = remember(movie.id) {
        CinematicSharpenEffect()
    }

    fun buildMovieMediaItem(streamUrl: String): MediaItem {
        val uri = if (streamUrl.startsWith("/")) Uri.fromFile(File(streamUrl)) else Uri.parse(streamUrl)
        val builder = MediaItem.Builder().setUri(uri)
        Media3PlayerFactory.inferSafeMimeType(movie.title, movie.mimeType, streamUrl)?.let { safeMime ->
            builder.setMimeType(safeMime)
        }
        return builder.build()
    }

    val movieBandwidthMeter = remember(context) {
        Media3PlayerFactory.createBandwidthMeter(context)
    }
    val movieTrackSelector = remember(movie.id) {
        Media3PlayerFactory.createAdaptiveTrackSelector(context)
    }

    val exoPlayer = remember(movie.id) {
        val dataSourceFactory = Media3PlayerFactory.createResilientDataSourceFactory(
            context = context,
            streamUrl = activeStreamUrl,
            transferListener = movieBandwidthMeter,
            bypassCache = Media3PlayerFactory.isAdaptiveStreamUrl(activeStreamUrl)
        )
        val mediaSourceFactory = Media3PlayerFactory.createResilientMediaSourceFactory(dataSourceFactory)

        ExoPlayer.Builder(context, Media3PlayerFactory.createRenderersFactory(context))
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(movieTrackSelector)
            .setLoadControl(Media3PlayerFactory.createPlayerLoadControl())
            .setBandwidthMeter(movieBandwidthMeter)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .apply {
                Media3PlayerFactory.configureAudioStability(this, isVideo = true)
                setVideoEffects(listOf(sharpenEffect))
                setMediaItem(buildMovieMediaItem(session.streamUrl))
                val initTarget = epWindow?.clampAbsoluteSeek(session.startPositionMs) ?: session.startPositionMs
                if (initTarget > 0L) {
                    seekTo(initTarget)
                }
                prepare()
                playWhenReady = true
            }
    }

    rememberCinematicAudioBinding(exoPlayer, AudioEnhancementMode.DOLBY_ATMOS)

    LaunchedEffect(pendingAutoRetryToken, manualRetryToken) {
        if (pendingAutoRetryToken > 0 || manualRetryToken > 0) {
            if (pendingAutoRetryToken > 0 && manualRetryToken == 0) {
                delay(minOf(800L * autoRecoverAttempts.coerceAtLeast(1), 2_400L))
            }
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
            errorText = null
            isBuffering = true
            DriveMediaCache.invalidateStreamCache(context, activeStreamUrl)
            (context.applicationContext as? TelegramTvApplication)
                ?.container
                ?.streamProxyServer
                ?.invalidateStreamByUrl(activeStreamUrl)
            val refreshed = runCatching { onRefreshStreamUrl?.invoke() }.getOrNull()
            val targetUrl = refreshed?.takeIf { it.isNotBlank() } ?: activeStreamUrl
            activeStreamUrl = targetUrl
            exoPlayer.setMediaItem(buildMovieMediaItem(targetUrl), resumePos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(
        exoPlayer,
        playbackStateInt,
        isPlaying,
        isSeeking,
        errorText,
        seekResetToken,
        manualRetryToken,
        pendingAutoRetryToken,
        movie.id
    ) {
        if (playbackStateInt == Player.STATE_BUFFERING && !isPlaying && !isSeeking && errorText == null) {
            var lastPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            var lastBuffered = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            var lastProgressMs = System.currentTimeMillis()
            while (exoPlayer.playbackState == Player.STATE_BUFFERING && !exoPlayer.isPlaying && !isSeeking && errorText == null) {
                delay(500L)
                if (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.isPlaying) {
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
                        "Akış bağlantısı bekleniyor..."
                    }
                }
                if (stalledFor >= Media3PlayerFactory.BUFFER_STALL_TIMEOUT_MS) {
                    if (autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS) {
                        autoRecoverAttempts++
                        recoveryStatusText = "Akış yeniden bağlanılıyor ($autoRecoverAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS})..."
                        pendingAutoRetryToken++
                        break
                    } else {
                        isBuffering = false
                        recoveryStatusText = null
                        errorText = "Oynatma zaman aşımına uğradı. Lütfen tekrar deneyin."
                        break
                    }
                }
            }
        }
    }

    // Track last handled episode ID and stream URL so switching between trimmed local and remote episodes works cleanly
    var lastHandledEpisodeId by remember(movie.id) {
        mutableStateOf(activeEp?.id)
    }
    LaunchedEffect(activeEp?.id, session.streamUrl) {
        val nextEp = activeEp
        val urlChanged = session.streamUrl != activeStreamUrl
        if (urlChanged) {
            activeStreamUrl = session.streamUrl
        }
        if ((nextEp != null && nextEp.id != lastHandledEpisodeId) || urlChanged) {
            if (nextEp != null) {
                lastHandledEpisodeId = nextEp.id
                val nextWindow = if (session.isLocalTrimmedEpisode) {
                    VirtualEpisodeWindow(
                        episodeId = nextEp.id,
                        title = nextEp.title,
                        startMs = 0L,
                        endMs = (nextEp.endMs - nextEp.startMs).coerceAtLeast(1L)
                    )
                } else {
                    VirtualEpisodeWindow.fromEntity(nextEp)
                }
                val nextBase = if (session.isLocalTrimmedEpisode) nextEp.startMs else 0L
                val mappedLastPos = (nextEp.lastPositionMs - nextBase).coerceAtLeast(0L)
                val epResume = nextWindow.resolveInitialResumeMs(mappedLastPos)
                episodeAutoCompletedId = null
                isSeeking = false
                seekSliderFraction = nextWindow.progressFraction(epResume)
                currentPosMs = epResume
                seekResetToken++
                if (urlChanged) {
                    exoPlayer.setMediaItem(buildMovieMediaItem(session.streamUrl), epResume)
                    exoPlayer.prepare()
                } else {
                    exoPlayer.seekTo(epResume)
                }
                exoPlayer.playWhenReady = true
            } else if (urlChanged) {
                seekResetToken++
                exoPlayer.setMediaItem(buildMovieMediaItem(session.streamUrl), session.startPositionMs)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                playbackStateInt = playbackState
                isBuffering = playbackState == Player.STATE_BUFFERING && errorText == null
                if (playbackState == Player.STATE_READY) {
                    errorText = null
                    recoveryStatusText = null
                    autoRecoverAttempts = 0
                    if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
                    val win = epWindow
                    if (win != null) {
                        val raw = exoPlayer.currentPosition.coerceAtLeast(0L)
                        if (raw < win.startMs - 500L || raw > win.endMs + 500L) {
                            val clamped = win.clampAbsoluteSeek(session.startPositionMs)
                            exoPlayer.seekTo(clamped)
                            currentPosMs = clamped
                        }
                    }
                } else if (playbackState == Player.STATE_BUFFERING && recoveryStatusText == null) {
                    recoveryStatusText = if (isTelegramMedia) "İlk veri tamponu bekleniyor..." else "Tamponlanıyor..."
                } else if (playbackState == Player.STATE_ENDED) {
                    val win = epWindow
                    val dur = exoPlayer.duration.coerceAtLeast(durationMs)
                    val curPos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
                    val expectedEnd = win?.endMs ?: dur
                    if (expectedEnd > 30_000L && curPos < expectedEnd - 15_000L &&
                        autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS
                    ) {
                        autoRecoverAttempts++
                        recoveryStatusText = "Akış kesildi, kaldığı yerden yenileniyor ($autoRecoverAttempts/${Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS})..."
                        pendingAutoRetryToken++
                    } else {
                        recoveryStatusText = null
                        if (win != null) {
                            exoPlayer.playWhenReady = false
                            if (episodeAutoCompletedId != win.episodeId) {
                                episodeAutoCompletedId = win.episodeId
                                onMarkVirtualEpisodeWatched(win.episodeId, true)
                                saveMappedEpisodePos(win, win.endMs)
                            }
                            if (!completedAutoDeleteFired) {
                                completedAutoDeleteFired = true
                                onPlaybackCompletedAutoDelete(movie.id, win.episodeId)
                            }
                            currentPosMs = win.endMs
                        } else {
                            if (dur > 0L) onSaveProgress(movie.id, dur, dur)
                            if (!completedAutoDeleteFired) {
                                completedAutoDeleteFired = true
                                onPlaybackCompletedAutoDelete(movie.id, null)
                            }
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    isBuffering = false
                    errorText = null
                    recoveryStatusText = null
                } else {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.coerceAtLeast(durationMs)
                    val win = epWindow
                    if (win != null) {
                        saveMappedEpisodePos(win, pos)
                    } else if (pos > 0L) {
                        onSaveProgress(movie.id, pos, dur)
                    }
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
                    errorText = Media3PlayerFactory.describePlaybackError(error)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(durationMs)
            val win = epWindow
            if (win != null) {
                saveMappedEpisodePos(win, pos)
            } else if (pos > 0L) {
                onSaveProgress(movie.id, pos, dur)
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(exoPlayer, movie.title, activeEp?.title, isPlaying, videoWidth, videoHeight) {
        PipPlaybackController.registerSession(
            ActivePipVideoSession(
                title = activeEp?.title ?: movie.title,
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
                    if (win != null && !win.isAtOrPastEnd(target, toleranceMs = 200L)) {
                        episodeAutoCompletedId = null
                    }
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(target)
                    currentPosMs = target
                    if (win != null) {
                        saveMappedEpisodePos(win, target)
                    } else {
                        onSaveProgress(movie.id, target, durationMs)
                    }
                }
            )
        )
        onDispose {
            PipPlaybackController.clearSession()
        }
    }

    LaunchedEffect(exoPlayer, activeEp?.id) {
        var tick = 0
        while (true) {
            delay(150L)
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration

            val win = epWindow
            if (win != null) {
                if (pos < win.startMs - 500L) {
                    exoPlayer.seekTo(win.startMs)
                    if (!isSeeking) currentPosMs = win.startMs
                } else if (!isSeeking) {
                    currentPosMs = win.clampAbsoluteSeek(pos)
                }

                // Virtual Episode hard completion boundary — stops playback strictly at win.endMs
                if (win.isAtOrPastEnd(pos, toleranceMs = 150L)) {
                    if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                        exoPlayer.playWhenReady = false
                        exoPlayer.pause()
                    }
                    if (pos > win.endMs + 250L) {
                        exoPlayer.seekTo(win.endMs)
                    }
                    if (!isSeeking) currentPosMs = win.endMs
                    if (episodeAutoCompletedId != win.episodeId) {
                        episodeAutoCompletedId = win.episodeId
                        onMarkVirtualEpisodeWatched(win.episodeId, true)
                        saveMappedEpisodePos(win, win.endMs)
                        controlsVisible = true
                        if (session.episodes.size > 1) {
                            episodePanelOpen = true
                        }
                    }
                    if (!completedAutoDeleteFired) {
                        completedAutoDeleteFired = true
                        onPlaybackCompletedAutoDelete(movie.id, win.episodeId)
                    }
                }

                tick++
                if (tick % 13 == 0 && exoPlayer.isPlaying) {
                    saveMappedEpisodePos(win, pos)
                }
            } else {
                if (!isSeeking) {
                    currentPosMs = pos
                }
                if (durationMs > 30_000L && pos >= (durationMs * 0.985).toLong() && !completedAutoDeleteFired) {
                    completedAutoDeleteFired = true
                    onPlaybackCompletedAutoDelete(movie.id, null)
                }
                tick++
                if (tick % 13 == 0 && exoPlayer.isPlaying && pos > 0L) {
                    onSaveProgress(movie.id, pos, durationMs)
                }
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, settingsDrawerOpen, subtitlePanelOpen, episodePanelOpen, isSeeking) {
        if (controlsVisible && isPlaying && !settingsDrawerOpen && !subtitlePanelOpen && !episodePanelOpen && !isSeeking) {
            delay(3800L)
            controlsVisible = false
        }
    }

    BackHandler {
        when {
            settingsDrawerOpen -> settingsDrawerOpen = false
            episodePanelOpen -> episodePanelOpen = false
            subtitlePanelOpen -> subtitlePanelOpen = false
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("movie_cinema_player_overlay")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                    keepScreenOn = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
            },
            modifier = Modifier.fillMaxSize()
        )

        VideoPlayerGestureSurface(
            brightness = brightness,
            onBrightnessChange = { brightness = it },
            onTemporary2xChanged = { active ->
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
            },
            onSingleTap = {
                when {
                    settingsDrawerOpen -> settingsDrawerOpen = false
                    subtitlePanelOpen -> subtitlePanelOpen = false
                    episodePanelOpen -> episodePanelOpen = false
                    else -> controlsVisible = !controlsVisible
                }
            },
            isPipMode = isInPipMode,
            systemBrightnessAlertVisible = systemBrightnessBannerVisible
        )

        // Independent Draggable & Scalable Subtitle Track 1 (Bottom default)
        DraggableSubtitleOverlay(
            vttContent = movie.subtitleVttContent,
            currentPositionMs = timelineBaseMs + currentPosMs,
            syncOffsetMs = subtitle1OffsetMs,
            enabled = movie.subtitle1Enabled,
            offsetYFractionFromBottom = movie.subtitleOffsetY,
            fontScale = movie.subtitleFontScale,
            showDragHint = subtitlePanelOpen && activeSubSlot == 1,
            slotTag = "sub1",
            dragHintText = "1. Altyazı konumu • Yukarı/aşağı sürükleyin",
            activeTextColor = Color.White,
            onOffsetYCommitted = { newY ->
                onUpdateSubtitleAppearance(movie.id, 1, newY, movie.subtitleFontScale)
            }
        )

        // Independent Draggable & Scalable Subtitle Track 2 (Upper default, warm gold tint)
        DraggableSubtitleOverlay(
            vttContent = movie.subtitle2VttContent,
            currentPositionMs = timelineBaseMs + currentPosMs,
            syncOffsetMs = subtitle2OffsetMs,
            enabled = movie.subtitle2Enabled,
            offsetYFractionFromBottom = movie.subtitle2OffsetY,
            fontScale = movie.subtitle2FontScale,
            showDragHint = subtitlePanelOpen && activeSubSlot == 2,
            slotTag = "sub2",
            dragHintText = "2. Altyazı konumu • Yukarı/aşağı sürükleyin",
            activeTextColor = Color(0xFFFFE082),
            onOffsetYCommitted = { newY ->
                onUpdateSubtitleAppearance(movie.id, 2, newY, movie.subtitle2FontScale)
            }
        )

        TelegramTvVideoWatermarkOverlay(
            title = activeEp?.title ?: movie.title,
            isInPipMode = isInPipMode,
            showBottomTitle = !lowerThirdBadgeVisible
        )

        EpisodeTransitionLowerThirdBadge(
            episodeKey = activeEp?.id ?: movie.id,
            episodeLabel = activeEp?.let {
                "BÖLÜM ${it.episodeNumber} / ${session.episodes.size.coerceAtLeast(1)}"
            },
            title = activeEp?.title ?: movie.title,
            isInPipMode = isInPipMode,
            onVisibilityChanged = { lowerThirdBadgeVisible = it }
        )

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

        errorText?.let { err ->
            Surface(
                color = Color(0xEE181A22),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = err,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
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
                                recoveryStatusText = if (isTelegramMedia) "Telegram akışı yenileniyor..." else "Yeniden bağlanılıyor..."
                                errorText = null
                                isBuffering = true
                                manualRetryToken++
                            }
                        ) {
                            Text("Yeniden Dene")
                        }
                    }
                }
            }
        }

        val activeEpIdx = remember(session.episodes, activeEp?.id) {
            session.episodes.indexOfFirst { it.id == activeEp?.id }
        }
        val prevEp = if (activeEpIdx > 0) session.episodes.getOrNull(activeEpIdx - 1) else null
        val nextEp = if (activeEpIdx >= 0) session.episodes.getOrNull(activeEpIdx + 1) else null

        val sliderVal = if (isSeeking) {
            seekSliderFraction
        } else if (epWindow != null) {
            epWindow.progressFraction(currentPosMs)
        } else {
            (currentPosMs.toFloat() / effectiveDurMs.toFloat()).coerceIn(0f, 1f)
        }
        val displayCur = epWindow?.relativePositionMs(currentPosMs) ?: currentPosMs

        AnimatedVisibility(
            visible = !isInPipMode && !settingsDrawerOpen && !episodePanelOpen && !subtitlePanelOpen && (controlsVisible || errorText != null),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            TelegramTvVideoPlayerHud(
                title = activeEp?.title ?: movie.title,
                subtitle = if (activeEp != null) {
                    "${movie.title} • Bölüm ${activeEp.episodeNumber}/${session.episodes.size}"
                } else {
                    when (movie.sourceType) {
                        "TELEGRAM" -> "TG TV+"
                        else -> "Cihaz"
                    }
                },
                isPlaying = isPlaying,
                hasPrevious = prevEp != null,
                hasNext = nextEp != null,
                currentPosMs = displayCur,
                durationMs = effectiveDurMs,
                sliderValue = sliderVal,
                isLandscape = isLandscape,
                onBack = onClose,
                onEnterPip = { enterVideoPipMode(activity, videoWidth, videoHeight) },
                onOpenSettings = { settingsDrawerOpen = true },
                onPrevious = { prevEp?.let(onSwitchVirtualEpisode) },
                onReplay10 = {
                    val minBound = epWindow?.startMs ?: 0L
                    val t = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(minBound)
                    if (epWindow != null && !epWindow.isAtOrPastEnd(t, toleranceMs = 200L)) {
                        episodeAutoCompletedId = null
                    }
                    autoRecoverAttempts = 0
                    seekResetToken++
                    exoPlayer.seekTo(t)
                    currentPosMs = t
                    val win = epWindow
                    if (win != null) {
                        saveMappedEpisodePos(win, t)
                    } else {
                        onSaveProgress(movie.id, t, durationMs)
                    }
                },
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
                onForward10 = {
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
                                saveMappedEpisodePos(win, win.endMs)
                            }
                            if (!completedAutoDeleteFired) {
                                completedAutoDeleteFired = true
                                onPlaybackCompletedAutoDelete(movie.id, win.episodeId)
                            }
                            if (session.episodes.size > 1) episodePanelOpen = true
                        } else {
                            seekResetToken++
                            exoPlayer.seekTo(t)
                            currentPosMs = t
                            saveMappedEpisodePos(win, t)
                        }
                    } else {
                        val raw = exoPlayer.currentPosition + 10_000L
                        val t = if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                        seekResetToken++
                        exoPlayer.seekTo(t)
                        currentPosMs = t
                        onSaveProgress(movie.id, t, durationMs)
                    }
                },
                onNext = { nextEp?.let(onSwitchVirtualEpisode) },
                onSliderChange = { frac ->
                    isSeeking = true
                    seekSliderFraction = frac.coerceIn(0f, 1f)
                    currentPosMs = epWindow?.absoluteTargetFromFraction(seekSliderFraction)
                        ?: (seekSliderFraction * effectiveDurMs).toLong()
                },
                onSliderChangeFinished = {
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
                            saveMappedEpisodePos(win, win.endMs)
                            if (!completedAutoDeleteFired) {
                                completedAutoDeleteFired = true
                                onPlaybackCompletedAutoDelete(movie.id, win.episodeId)
                            }
                            if (session.episodes.size > 1) episodePanelOpen = true
                        } else {
                            episodeAutoCompletedId = null
                            exoPlayer.seekTo(target)
                            exoPlayer.playWhenReady = wasPlaying
                            currentPosMs = target
                            saveMappedEpisodePos(win, target)
                        }
                    } else {
                        val target = (seekSliderFraction * effectiveDurMs).toLong()
                        val wasPlaying = exoPlayer.playWhenReady
                        seekResetToken++
                        exoPlayer.seekTo(target)
                        exoPlayer.playWhenReady = wasPlaying
                        currentPosMs = target
                        onSaveProgress(movie.id, target, durationMs)
                    }
                    isSeeking = false
                },
                onToggleFullscreen = {
                    isLandscape = !isLandscape
                    activity?.requestedOrientation = if (isLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                },
                onOpenCast = onOpenCastDialog,
                showCenterControls = (errorText == null)
            )
        }

        if (!isInPipMode) {
            val anySubEnabled = (movie.subtitle1Enabled && !movie.subtitleVttContent.isNullOrBlank()) ||
                (movie.subtitle2Enabled && !movie.subtitle2VttContent.isNullOrBlank())

            TelegramTvPlayerSettingsDrawer(
                visible = settingsDrawerOpen,
                playbackSpeed = playbackSpeed,
                onSelectSpeed = { spd ->
                    playbackSpeed = spd
                    Media3PlayerFactory.applySafeSpeed(exoPlayer, spd)
                },
                subtitleEnabled = anySubEnabled,
                onSelectSubtitleEnabled = { enable ->
                    if (!enable) {
                        onSetSubtitleEnabled(movie.id, 1, false)
                        onSetSubtitleEnabled(movie.id, 2, false)
                    } else if (!movie.subtitleVttContent.isNullOrBlank()) {
                        onSetSubtitleEnabled(movie.id, 1, true)
                    } else {
                        settingsDrawerOpen = false
                        subtitlePanelOpen = true
                    }
                },
                onDismiss = { settingsDrawerOpen = false },
                extraActions = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DrawerUtilityChip(
                            label = "Altyazı & Senkron",
                            icon = Icons.Rounded.ClosedCaption,
                            onClick = {
                                settingsDrawerOpen = false
                                subtitlePanelOpen = true
                            }
                        )
                        if (session.episodes.isNotEmpty()) {
                            DrawerUtilityChip(
                                label = "Bölümler",
                                icon = Icons.Rounded.PlaylistPlay,
                                onClick = {
                                    settingsDrawerOpen = false
                                    episodePanelOpen = true
                                }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DrawerUtilityChip(
                            label = "Kapak / Afiş",
                            icon = Icons.Rounded.Image,
                            onClick = {
                                settingsDrawerOpen = false
                                exoPlayer.pause()
                                onOpenCoverPhoto()
                            }
                        )
                        if (onOpenExternalPlayer != null) {
                            DrawerUtilityChip(
                                label = "Harici Aç",
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                onClick = {
                                    settingsDrawerOpen = false
                                    exoPlayer.pause()
                                    onOpenExternalPlayer()
                                }
                            )
                        }
                    }
                    if (onAddToPlaylist != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DrawerUtilityChip(
                                label = "Listeye Ekle",
                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                onClick = {
                                    settingsDrawerOpen = false
                                    onAddToPlaylist()
                                }
                            )
                        }
                    }
                }
            )
        }

        // Virtual Episodes Panel (opened from Ayarlar or on episode finish)
        if (!isInPipMode && episodePanelOpen && session.episodes.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { episodePanelOpen = false }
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
                        .widthIn(min = 290.dp, max = 350.dp)
                        .fillMaxWidth(0.86f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("movie_episodes_panel")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Bölümler (${session.episodes.count { it.isWatched }}/${session.episodes.size})",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { episodePanelOpen = false }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(session.episodes, key = { index, ep -> "player_ep_${ep.id}_$index" }) { _, ep ->
                                val isCurrent = activeEp?.id == ep.id
                                val epDur = (ep.endMs - ep.startMs).coerceAtLeast(1L)
                                val frac = when {
                                    ep.isWatched -> 1f
                                    ep.lastPositionMs > ep.startMs + 1_500L -> ((ep.lastPositionMs - ep.startMs).toFloat() / epDur.toFloat()).coerceIn(0f, 1f)
                                    else -> 0f
                                }
                                Surface(
                                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else Color(0xFF1D2230),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, if (isCurrent) MaterialTheme.colorScheme.primary else Color(0x22FFFFFF)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            episodePanelOpen = false
                                            onSwitchVirtualEpisode(ep)
                                        }
                                ) {
                                    Column {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = ep.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val epRel = (ep.lastPositionMs - ep.startMs).coerceIn(0L, epDur)
                                                val epSubtitle = if (!ep.isWatched && epRel > 1_500L && epRel < epDur - 2_000L) {
                                                    "Süre: ${Formatters.formatDurationMillis(epDur) ?: "--:--"} • Kaldığı: ${Formatters.formatDurationMillis(epRel)}"
                                                } else {
                                                    "Süre: ${Formatters.formatDurationMillis(epDur) ?: "--:--"}"
                                                }
                                                Text(
                                                    text = epSubtitle,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                    color = Color(0xFFB8C2D4)
                                                )
                                            }
                                            if (ep.isWatched) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = "İzlendi", tint = TurboEmerald, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        if (frac > 0f) {
                                            LinearProgressIndicator(
                                                progress = { frac },
                                                color = if (ep.isWatched) TurboEmerald else MaterialTheme.colorScheme.primary,
                                                trackColor = Color(0x33FFFFFF),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(2.5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dual Subtitle Panel (opened from Ayarlar drawer)
        if (!isInPipMode && subtitlePanelOpen) {
            val slotVtt = if (activeSubSlot == 2) movie.subtitle2VttContent else movie.subtitleVttContent
            val slotName = if (activeSubSlot == 2) movie.subtitle2Name else movie.subtitleName
            val slotEnabled = if (activeSubSlot == 2) movie.subtitle2Enabled else movie.subtitle1Enabled
            val slotOffsetY = if (activeSubSlot == 2) movie.subtitle2OffsetY else movie.subtitleOffsetY
            val slotScale = if (activeSubSlot == 2) movie.subtitle2FontScale else movie.subtitleFontScale
            val slotSyncMs = if (activeSubSlot == 2) subtitle2OffsetMs else subtitle1OffsetMs

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { subtitlePanelOpen = false }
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
                        .fillMaxWidth(0.9f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("movie_subtitle_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .padding(16.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Altyazı & Senkron", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { subtitlePanelOpen = false }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = activeSubSlot == 1,
                                onClick = { activeSubSlot = 1 },
                                label = { Text("1. Altyazı") },
                                modifier = Modifier.weight(1f).testTag("subtitle_slot_1_chip")
                            )
                            FilterChip(
                                selected = activeSubSlot == 2,
                                onClick = { activeSubSlot = 2 },
                                label = { Text("2. Altyazı") },
                                modifier = Modifier.weight(1f).testTag("subtitle_slot_2_chip")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = slotName ?: "$activeSubSlot. Altyazı Yok",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (activeSubSlot == 2) Color(0xFFFFE082) else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = slotEnabled,
                                onCheckedChange = { onSetSubtitleEnabled(movie.id, activeSubSlot, it) }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    subtitlePanelOpen = false
                                    onOpenOnlineSubtitleSearch(movie.title, activeSubSlot)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_online_subtitle_search_button")
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text("Çevrimiçi Ara", color = Color.White, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { localSubLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pick_local_movie_subtitle_button")
                            ) {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text("Cihazdan Seç", color = Color.White, maxLines = 1)
                            }
                        }

                        Text(
                            text = "Yazı Boyutu (${String.format(Locale.US, "%.1fx", slotScale)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFB8C2D4)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.8f to "Küçük", 1.0f to "Normal", 1.3f to "Büyük", 1.65f to "Dev").forEach { (sc, lbl) ->
                                FilterChip(
                                    selected = kotlin.math.abs(slotScale - sc) < 0.08f,
                                    onClick = { onUpdateSubtitleAppearance(movie.id, activeSubSlot, slotOffsetY, sc) },
                                    label = { Text(lbl) }
                                )
                            }
                        }

                        if (!slotVtt.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Konumu dikey sürükleyin",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFA7F3D0)
                                )
                                TextButton(
                                    onClick = {
                                        val defaultY = if (activeSubSlot == 2) 0.78f else 0.12f
                                        onUpdateSubtitleAppearance(movie.id, activeSubSlot, defaultY, slotScale)
                                    }
                                ) {
                                    Text("Sıfırla", color = MaterialTheme.colorScheme.primary)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Senkron: ${String.format(Locale.US, "%+.1f sn", slotSyncMs / 1000.0)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                    color = Color.White
                                )
                                Row {
                                    IconButton(onClick = {
                                        val next = (slotSyncMs - 500L).coerceAtLeast(-5000L)
                                        if (activeSubSlot == 2) subtitle2OffsetMs = next else subtitle1OffsetMs = next
                                    }) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "-0.5s", tint = Color.White)
                                    }
                                    IconButton(onClick = {
                                        val next = (slotSyncMs + 500L).coerceAtMost(5000L)
                                        if (activeSubSlot == 2) subtitle2OffsetMs = next else subtitle1OffsetMs = next
                                    }) {
                                        Icon(Icons.Rounded.Add, contentDescription = "+0.5s", tint = Color.White)
                                    }
                                    TextButton(onClick = { onClearSubtitle(movie.id, activeSubSlot) }) {
                                        Text("Kaldır", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// STANDALONE AUDIO / MP3 PLAYER OVERLAY (Drive + Telegram + Offline Vault)
// Integrates real CinematicAudioEngine ("Orta" / "Dolby Atmos") directly
// =====================================================================

@OptIn(UnstableApi::class)
@Composable
fun StandaloneAudioPlayerOverlay(
    file: CloudMediaItem,
    streamUrl: String,
    isLocalVault: Boolean,
    initialPositionMs: Long = 0L,
    onSavePlaybackProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onPlaybackCompletedAutoDelete: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(true) }
    var isEnded by remember(file.id, streamUrl) { mutableStateOf(false) }
    var completedAutoDeleteFired by remember(file.id, streamUrl) { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var autoRecoverAttempts by remember(file.id) { mutableIntStateOf(0) }
    var pendingAutoRetryToken by remember(file.id) { mutableIntStateOf(0) }
    var currentPosMs by remember(file.id, streamUrl) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var durationMs by remember(file.id, streamUrl) { mutableLongStateOf(file.durationMillis ?: 0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    val exoPlayer = remember(file.id) {
        val dataSourceFactory = Media3PlayerFactory.createResilientDataSourceFactory(
            context = context,
            streamUrl = streamUrl
        )
        val mediaSourceFactory = Media3PlayerFactory.createResilientMediaSourceFactory(dataSourceFactory)
        val mediaUri = if (streamUrl.startsWith("/")) Uri.fromFile(File(streamUrl)) else Uri.parse(streamUrl)
        val itemBuilder = MediaItem.Builder().setUri(mediaUri)
        Media3PlayerFactory.inferSafeMimeType(file.name, file.mimeType)?.let { itemBuilder.setMimeType(it) }

        ExoPlayer.Builder(context, Media3PlayerFactory.createRenderersFactory(context))
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(Media3PlayerFactory.createPlayerLoadControl())
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                Media3PlayerFactory.configureAudioStability(this, isVideo = false)
                setMediaItem(itemBuilder.build())
                if (initialPositionMs >= 2_000L) {
                    seekTo(initialPositionMs)
                }
                prepare()
                playWhenReady = true
            }
    }

    rememberCinematicAudioBinding(exoPlayer, AudioEnhancementMode.DOLBY_ATMOS)

    LaunchedEffect(pendingAutoRetryToken) {
        if (pendingAutoRetryToken > 0) {
            delay(minOf(800L * autoRecoverAttempts.coerceAtLeast(1), 2_400L))
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
            errorText = null
            isBuffering = true
            DriveMediaCache.invalidateStreamCache(context, streamUrl)
            (context.applicationContext as? TelegramTvApplication)
                ?.container
                ?.streamProxyServer
                ?.invalidateStreamByUrl(streamUrl)
            exoPlayer.prepare()
            if (resumePos > 0L) exoPlayer.seekTo(resumePos)
            exoPlayer.playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    errorText = null
                    autoRecoverAttempts = 0
                    if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
                } else if (playbackState == Player.STATE_ENDED) {
                    val finalDur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
                    val curPos = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
                    if (!isLocalVault && finalDur > 30_000L && curPos < finalDur - 15_000L &&
                        autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS
                    ) {
                        autoRecoverAttempts++
                        pendingAutoRetryToken++
                    } else {
                        exoPlayer.playWhenReady = false
                        isPlaying = false
                        isEnded = true
                        if (finalDur > 0L) {
                            durationMs = finalDur
                            currentPosMs = finalDur
                            onSavePlaybackProgress(finalDur, finalDur)
                        }
                        if (!completedAutoDeleteFired) {
                            completedAutoDeleteFired = true
                            onPlaybackCompletedAutoDelete()
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    isEnded = true
                    return
                }
                isPlaying = playing
                if (playing) {
                    isEnded = false
                    isBuffering = false
                    errorText = null
                } else {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.coerceAtLeast(durationMs)
                    if (pos > 0L) onSavePlaybackProgress(pos, dur)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                if (autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS) {
                    autoRecoverAttempts++
                    pendingAutoRetryToken++
                } else {
                    errorText = Media3PlayerFactory.describePlaybackError(error)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(durationMs)
            if (pos > 0L) onSavePlaybackProgress(pos, dur)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            delay(400L)
            if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (!isSeeking) {
                currentPosMs = pos
            }
            val prematureRemoteEof = !isLocalVault && durationMs > 30_000L && pos < durationMs - 15_000L &&
                autoRecoverAttempts < Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS
            if (!prematureRemoteEof && (exoPlayer.playbackState == Player.STATE_ENDED ||
                (durationMs > 1_000L && pos >= durationMs && (exoPlayer.isPlaying || exoPlayer.playWhenReady || !isEnded)))
            ) {
                exoPlayer.playWhenReady = false
                if (exoPlayer.isPlaying) exoPlayer.pause()
                isPlaying = false
                isEnded = true
                if (!isSeeking) currentPosMs = durationMs
                onSavePlaybackProgress(durationMs, durationMs)
                if (!completedAutoDeleteFired) {
                    completedAutoDeleteFired = true
                    onPlaybackCompletedAutoDelete()
                }
            }
            tick++
            if (tick % 8 == 0 && exoPlayer.isPlaying && currentPosMs > 0L) {
                onSavePlaybackProgress(currentPosMs, durationMs)
            }
        }
    }

    BackHandler { onClose() }

    Surface(
        color = Color(0xFF0A0E17),
        modifier = Modifier
            .fillMaxSize()
            .testTag("standalone_audio_player_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF162134), Color(0xFF0A0E17))))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("standalone_audio_close_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri", tint = Color.White)
                }
                val sourceLabel = if (isLocalVault) "ÇEVRİMDIŞI KASA" else "TELEGRAM SES"
                Text(
                    text = if (isEnded) "$sourceLabel • TAMAMLANDI" else sourceLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isEnded) TurboEmerald else MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.size(48.dp))
            }

            Surface(
                color = Color(0xFF182235),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 260.dp)
                    .aspectRatio(1f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = file.name,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(96.dp)
                    )
                    if (isBuffering && errorText == null) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 18.dp)
                                .size(24.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                errorText?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable {
                            errorText = null
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                        }
                    ) {
                        Text(
                            text = "$err • Tekrar dene",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                val safeDur = durationMs.coerceAtLeast(1L)
                val previewPos = if (isSeeking) (seekFraction * safeDur).toLong() else currentPosMs
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = if (isSeeking) seekFraction else (currentPosMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            isSeeking = true
                            seekFraction = frac.coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            val target = (seekFraction * safeDur).toLong()
                            isEnded = durationMs > 1_000L && target >= durationMs
                            autoRecoverAttempts = 0
                            exoPlayer.seekTo(target)
                            currentPosMs = target
                            onSavePlaybackProgress(target, durationMs)
                            isSeeking = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color(0x44FFFFFF)
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = Formatters.formatDurationMillis(previewPos) ?: "00:00",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color(0xFFB8C2D4)
                        )
                        Text(
                            text = Formatters.formatDurationMillis(durationMs) ?: "--:--",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = Color(0xFFB8C2D4)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val t = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            isEnded = false
                            autoRecoverAttempts = 0
                            exoPlayer.seekTo(t)
                            currentPosMs = t
                            onSavePlaybackProgress(t, durationMs)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                if (exoPlayer.playbackState == Player.STATE_ENDED || isEnded) {
                                    exoPlayer.seekTo(0L)
                                    currentPosMs = 0L
                                }
                                isEnded = false
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("standalone_audio_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying && !isEnded) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying && !isEnded) "Duraklat" else "Oynat",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            val raw = exoPlayer.currentPosition + 10_000L
                            val t = if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                            autoRecoverAttempts = 0
                            exoPlayer.seekTo(t)
                            currentPosMs = t
                            onSavePlaybackProgress(t, durationMs)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        FilterChip(
                            selected = kotlin.math.abs(playbackSpeed - spd) < 0.05f,
                            onClick = {
                                playbackSpeed = spd
                                Media3PlayerFactory.applySafeSpeed(exoPlayer, spd)
                            },
                            label = { Text("${spd}x") }
                        )
                    }
                }
            }
        }
    }
}
