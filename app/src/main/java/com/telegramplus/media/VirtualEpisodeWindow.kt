package com.telegramplus.media

import androidx.compose.runtime.Immutable
import com.telegramplus.data.local.VirtualEpisodeEntity

/**
 * Pure virtual playback window for a sliced episode inside a longer movie file.
 * Maps absolute movie timestamps [startMs, endMs] to a strict [0, durationMs] episode timeline
 * so the player UI, seek bar, forward/rewind actions, and completion logic never leak the
 * full movie duration or play past [endMs].
 */
@Immutable
data class VirtualEpisodeWindow(
    val episodeId: String,
    val title: String,
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(1L)

    fun relativePositionMs(rawPlayerPosMs: Long): Long =
        (rawPlayerPosMs - startMs).coerceIn(0L, durationMs)

    fun progressFraction(rawPlayerPosMs: Long): Float =
        (relativePositionMs(rawPlayerPosMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

    fun absoluteTargetFromFraction(fraction: Float): Long =
        (startMs + (fraction.coerceIn(0f, 1f) * durationMs).toLong()).coerceIn(startMs, endMs)

    fun clampAbsoluteSeek(rawTargetMs: Long): Long =
        rawTargetMs.coerceIn(startMs, endMs)

    fun isAtOrPastEnd(rawPlayerPosMs: Long, toleranceMs: Long = 0L): Boolean =
        rawPlayerPosMs >= (endMs - toleranceMs).coerceAtLeast(startMs)

    fun resolveInitialResumeMs(
        savedLastPosMs: Long,
        resumeMarginMs: Long = 1_500L,
        endMarginMs: Long = 2_000L
    ): Long = if (savedLastPosMs in (startMs + resumeMarginMs) until (endMs - endMarginMs)) {
        savedLastPosMs
    } else {
        startMs
    }

    companion object {
        fun fromEntity(episode: VirtualEpisodeEntity): VirtualEpisodeWindow =
            VirtualEpisodeWindow(
                episodeId = episode.id,
                title = episode.title,
                startMs = episode.startMs.coerceAtLeast(0L),
                endMs = episode.endMs.coerceAtLeast(episode.startMs + 1L)
            )
    }
}
