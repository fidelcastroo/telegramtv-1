package com.telegramplus.media

import android.util.Rational
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActivePipVideoSession(
    val title: String,
    val videoWidth: Int = 16,
    val videoHeight: Int = 9,
    val isPlaying: Boolean = true,
    val onTogglePlayPause: () -> Unit,
    val onSeekRelativeMs: (Long) -> Unit
)

/**
 * Coordinates the currently active video player session with MainActivity Picture-in-Picture
 * lifecycle events (Home button auto-PiP, RemoteActions, and UI chrome hiding).
 */
object PipPlaybackController {
    const val ACTION_PIP_CONTROL = "com.telegramplus.action.PIP_CONTROL"
    const val EXTRA_CONTROL_TYPE = "control_type"
    const val CONTROL_PLAY_PAUSE = 1
    const val CONTROL_REWIND_10S = 2
    const val CONTROL_FORWARD_10S = 3

    private val _activeSession = MutableStateFlow<ActivePipVideoSession?>(null)
    val activeSession: StateFlow<ActivePipVideoSession?> = _activeSession.asStateFlow()

    var onSessionUpdated: ((ActivePipVideoSession?) -> Unit)? = null

    fun registerSession(session: ActivePipVideoSession) {
        _activeSession.value = session
        onSessionUpdated?.invoke(session)
    }

    fun clearSession() {
        _activeSession.value = null
        onSessionUpdated?.invoke(null)
    }

    fun dispatchControl(controlType: Int) {
        val session = _activeSession.value ?: return
        when (controlType) {
            CONTROL_PLAY_PAUSE -> session.onTogglePlayPause()
            CONTROL_REWIND_10S -> session.onSeekRelativeMs(-10_000L)
            CONTROL_FORWARD_10S -> session.onSeekRelativeMs(10_000L)
        }
    }

    /**
     * Clamps aspect ratio into Android's mandatory Picture-in-Picture bounds (~1:2.39 to 2.39:1)
     * so ultra-wide or portrait videos never throw IllegalArgumentException.
     */
    fun computeClampedAspectRatio(width: Int, height: Int): Rational {
        if (width <= 0 || height <= 0) return Rational(16, 9)
        val ratio = width.toFloat() / height.toFloat()
        return when {
            ratio > 2.38f -> Rational(238, 100)
            ratio < 0.42f -> Rational(42, 100)
            else -> Rational(width, height)
        }
    }
}
