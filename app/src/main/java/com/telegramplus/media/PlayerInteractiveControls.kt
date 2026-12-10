package com.telegramplus.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

fun Context.findHostActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

/**
 * Netflix-style in-app brightness lock:
 * - Reads initial system brightness into [lockedBrightness] once on mount (default 0.6f fallback).
 * - Applies [lockedBrightness] exclusively to the Activity window (`screenBrightness`), never altering system brightness.
 * - Observes `Settings.System.SCREEN_BRIGHTNESS` via ContentObserver: if the user adjusts system brightness
 *   from Quick Settings while the player is open, immediately re-locks the player window and triggers [onSystemInterference].
 * - Restores `BRIGHTNESS_OVERRIDE_NONE` when disposed.
 */
@Composable
fun PlayerBrightnessLockEffect(
    lockedBrightness: Float,
    isActive: Boolean = true,
    onSystemInterference: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    val latestBrightness by rememberUpdatedState(lockedBrightness.coerceIn(0.05f, 1.0f))
    val latestInterferenceCallback by rememberUpdatedState(onSystemInterference)

    LaunchedEffect(activity, latestBrightness, isActive) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        if (isActive) {
            if (lp.screenBrightness != latestBrightness) {
                lp.screenBrightness = latestBrightness
                window.attributes = lp
            }
        }
    }

    DisposableEffect(activity, isActive) {
        val window = activity?.window
        if (!isActive || window == null) {
            onDispose { }
        } else {
            val resolver = context.contentResolver
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    val lp = window.attributes
                    lp.screenBrightness = latestBrightness
                    window.attributes = lp
                    latestInterferenceCallback()
                }
            }
            runCatching {
                resolver.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                    false,
                    observer
                )
            }
            onDispose {
                runCatching { resolver.unregisterContentObserver(observer) }
                runCatching {
                    val lp = window.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                }
            }
        }
    }
}

fun readInitialPlayerBrightness(context: Context): Float {
    val raw = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(150)
    return (raw / 255f).coerceIn(0.15f, 1.0f)
}

/**
 * Unified Video Gesture Surface:
 * - Single tap anywhere toggles HUD controls (`onSingleTap`).
 * - Double tap on left half (< 45% width) seeks 10s backward (`onSeekRelative(-10_000L)`) with visual "-10 sn" animation.
 * - Double tap on right half (> 55% width) seeks 10s forward (`onSeekRelative(10_000L)`) with visual "+10 sn" animation.
 * - Right-half vertical drag adjusts system volume (`AudioManager.STREAM_MUSIC`) with right-side HUD indicator.
 * - Left-half vertical drag adjusts in-app window brightness (`onBrightnessChange`) with left-side HUD indicator.
 * - Long-press on center/right for >= 400ms switches playback to 2.0x (`onTemporary2xChanged(true)`) with top badge.
 */
@Composable
fun VideoPlayerGestureSurface(
    brightness: Float,
    onBrightnessChange: (Float) -> Unit,
    onTemporary2xChanged: (Boolean) -> Unit,
    onSingleTap: () -> Unit,
    isPipMode: Boolean,
    systemBrightnessAlertVisible: Boolean,
    onSeekRelative: ((deltaMs: Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestBrightness by rememberUpdatedState(brightness)
    val latestOnBrightness by rememberUpdatedState(onBrightnessChange)
    val latestOn2x by rememberUpdatedState(onTemporary2xChanged)
    val latestOnTap by rememberUpdatedState(onSingleTap)
    val latestOnSeekRelative by rememberUpdatedState(onSeekRelative)

    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val maxVolume = remember(audioManager) { (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1) }
    var currentVolume by remember { mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVolume / 2)) }
    var isVolumeDragging by remember { mutableStateOf(false) }
    var lastVolumeAdjustMs by remember { mutableLongStateOf(0L) }

    var is2xHoldActive by remember { mutableStateOf(false) }
    var isBrightnessDragging by remember { mutableStateOf(false) }
    var lastBrightnessAdjustMs by remember { mutableLongStateOf(0L) }
    var displayBrightness by remember { mutableFloatStateOf(brightness) }

    var showLeftDoubleTapAnim by remember { mutableStateOf(false) }
    var showRightDoubleTapAnim by remember { mutableStateOf(false) }

    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapX by remember { mutableFloatStateOf(0f) }
    var lastTapY by remember { mutableFloatStateOf(0f) }
    var pendingSingleTapJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(brightness) {
        displayBrightness = brightness
    }

    LaunchedEffect(lastBrightnessAdjustMs) {
        if (lastBrightnessAdjustMs > 0L) {
            delay(1300L)
            isBrightnessDragging = false
        }
    }

    LaunchedEffect(lastVolumeAdjustMs) {
        if (lastVolumeAdjustMs > 0L) {
            delay(1300L)
            isVolumeDragging = false
        }
    }

    if (isPipMode) {
        Box(modifier = modifier.fillMaxSize())
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val surfaceWidth = size.width.toFloat().coerceAtLeast(1f)
                    val surfaceHeight = size.height.toFloat().coerceAtLeast(1f)
                    val startX = down.position.x
                    val startY = down.position.y
                    val isRightHalf = startX > (surfaceWidth * 0.5f)
                    val isLeftHalf = startX <= (surfaceWidth * 0.5f)
                    val startBrightness = latestBrightness
                    val startVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: currentVolume

                    var movedBeyondSlop = false
                    var holdTriggered = false
                    var dragBrightnessMode = false
                    var dragVolumeMode = false

                    val holdJob: Job? = scope.launch {
                        delay(450L)
                        if (!movedBeyondSlop) {
                            holdTriggered = true
                            is2xHoldActive = true
                            latestOn2x(true)
                        }
                    }

                    var lastEventX = startX
                    var lastEventY = startY

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                break
                            }
                            lastEventX = change.position.x
                            lastEventY = change.position.y
                            val dx = lastEventX - startX
                            val dy = lastEventY - startY
                            val distSq = dx * dx + dy * dy

                            if (distSq > 225f && !holdTriggered) { // ~15px slop
                                movedBeyondSlop = true
                                holdJob?.cancel()
                                pendingSingleTapJob?.cancel()
                                if (abs(dy) > abs(dx)) {
                                    if (isLeftHalf) {
                                        dragBrightnessMode = true
                                    } else {
                                        dragVolumeMode = true
                                    }
                                }
                            }

                            if (dragBrightnessMode && isLeftHalf) {
                                val deltaFraction = -dy / (surfaceHeight * 0.72f)
                                val updated = (startBrightness + deltaFraction).coerceIn(0.05f, 1.0f)
                                displayBrightness = updated
                                isBrightnessDragging = true
                                lastBrightnessAdjustMs = System.currentTimeMillis()
                                latestOnBrightness(updated)
                                change.consume()
                            } else if (dragVolumeMode && isRightHalf) {
                                val deltaFraction = -dy / (surfaceHeight * 0.72f)
                                val targetVol = (startVolume + (deltaFraction * maxVolume).roundToInt()).coerceIn(0, maxVolume)
                                if (targetVol != currentVolume) {
                                    currentVolume = targetVol
                                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                }
                                isVolumeDragging = true
                                lastVolumeAdjustMs = System.currentTimeMillis()
                                change.consume()
                            }
                        }
                    } finally {
                        holdJob?.cancel()
                        if (holdTriggered) {
                            is2xHoldActive = false
                            latestOn2x(false)
                        } else if (!movedBeyondSlop && !dragBrightnessMode && !dragVolumeMode) {
                            val now = System.currentTimeMillis()
                            val dt = now - lastTapTimeMs
                            val distTapSq = (lastEventX - lastTapX) * (lastEventX - lastTapX) + (lastEventY - lastTapY) * (lastEventY - lastTapY)
                            val isDoubleTap = dt in 40..320 && distTapSq < 4000f

                            if (isDoubleTap) {
                                pendingSingleTapJob?.cancel()
                                lastTapTimeMs = 0L
                                if (lastEventX < surfaceWidth * 0.45f) {
                                    showLeftDoubleTapAnim = true
                                    scope.launch {
                                        delay(650L)
                                        showLeftDoubleTapAnim = false
                                    }
                                    latestOnSeekRelative?.invoke(-10_000L)
                                } else if (lastEventX > surfaceWidth * 0.55f) {
                                    showRightDoubleTapAnim = true
                                    scope.launch {
                                        delay(650L)
                                        showRightDoubleTapAnim = false
                                    }
                                    latestOnSeekRelative?.invoke(10_000L)
                                } else {
                                    latestOnTap()
                                }
                            } else {
                                lastTapTimeMs = now
                                lastTapX = lastEventX
                                lastTapY = lastEventY
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = scope.launch {
                                    delay(280L)
                                    latestOnTap()
                                }
                            }
                        }
                    }
                }
            }
    ) {
        // Left Double-Tap (-10 sn) Animated Ripple
        AnimatedVisibility(
            visible = showLeftDoubleTapAnim,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 1.15f),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 56.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.82f),
                shape = CircleShape,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                modifier = Modifier
                    .size(80.dp)
                    .testTag("player_seek_backward_badge")
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay10,
                        contentDescription = "-10 sn",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "-10 sn",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Right Double-Tap (+10 sn) Animated Ripple
        AnimatedVisibility(
            visible = showRightDoubleTapAnim,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 1.15f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 56.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.82f),
                shape = CircleShape,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                modifier = Modifier
                    .size(80.dp)
                    .testTag("player_seek_forward_badge")
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forward10,
                        contentDescription = "+10 sn",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "+10 sn",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Top-center YouTube-style "2x Hız ⏩" badge
        AnimatedVisibility(
            visible = is2xHoldActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.80f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                modifier = Modifier.testTag("player_2x_speed_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "2x Hız",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = "2x Hız",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Left-center live in-app brightness indicator
        AnimatedVisibility(
            visible = isBrightnessDragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 28.dp)
        ) {
            val pct = (displayBrightness * 100f).roundToInt().coerceIn(5, 100)
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier.testTag("player_brightness_indicator")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessHigh,
                        contentDescription = "Parlaklık",
                        tint = Color(0xFFFFD54F),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "%$pct",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }
        }

        // Right-center live system volume indicator
        AnimatedVisibility(
            visible = isVolumeDragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 28.dp)
        ) {
            val volPct = if (maxVolume > 0) ((currentVolume.toFloat() / maxVolume) * 100f).roundToInt().coerceIn(0, 100) else 0
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier.testTag("player_volume_indicator")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (currentVolume == 0) Icons.Rounded.VolumeOff else if (volPct < 50) Icons.Rounded.VolumeDown else Icons.Rounded.VolumeUp,
                        contentDescription = "Ses",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "%$volPct",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }
        }

        // Netflix-style System Brightness Lock Notification Banner
        AnimatedVisibility(
            visible = systemBrightnessAlertVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp, start = 24.dp, end = 24.dp)
        ) {
            Surface(
                color = Color(0xE6141820),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                modifier = Modifier.testTag("brightness_lock_warning_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Parlaklık ayarı şu anda Telegram TV oynatıcısı tarafından yönetiliyor.",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = Color.White
                    )
                }
            }
        }
    }
}
