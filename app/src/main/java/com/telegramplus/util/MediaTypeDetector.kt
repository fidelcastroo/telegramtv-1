package com.telegramplus.util

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class DetectedMediaKind {
    AUDIO,
    VIDEO,
    IMAGE,
    OTHER
}

object MediaTypeDetector {

    val AUDIO_EXTENSIONS: Set<String> = setOf(
        "mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wma",
        "alac", "amr", "aiff", "aif", "mka", "ac3", "eac3", "dts", "wv", "ape", "mid", "midi"
    )

    val VIDEO_EXTENSIONS: Set<String> = setOf(
        "mp4", "mkv", "mov", "avi", "m4v", "ts", "m2ts", "mts", "flv", "wmv",
        "3gp", "mpg", "mpeg", "vob", "ogv", "webm"
    )

    val IMAGE_EXTENSIONS: Set<String> = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp"
    )

    private val AMBIGUOUS_CONTAINER_EXTENSIONS: Set<String> = setOf(
        "webm", "mp4", "3gp", "ogg"
    )

    fun extractExtension(nameOrUrl: String?): String {
        if (nameOrUrl.isNullOrBlank()) return ""
        val clean = nameOrUrl
            .substringBefore('#')
            .substringBefore('?')
            .substringAfterLast('/')
            .trim()
        val dotIdx = clean.lastIndexOf('.')
        if (dotIdx < 0 || dotIdx == clean.lastIndex) return ""
        return clean.substring(dotIdx + 1).lowercase()
    }

    fun detect(
        fileName: String? = null,
        mimeType: String? = null,
        uriOrUrl: String? = null
    ): DetectedMediaKind {
        val cleanMime = mimeType?.trim()?.lowercase()?.substringBefore(';').orEmpty()
        val ext = extractExtension(fileName).ifEmpty { extractExtension(uriOrUrl) }

        if (cleanMime.startsWith("audio/")) {
            return DetectedMediaKind.AUDIO
        }
        if (ext in AUDIO_EXTENSIONS) {
            return DetectedMediaKind.AUDIO
        }
        if (cleanMime.startsWith("video/") || ext in VIDEO_EXTENSIONS) {
            return DetectedMediaKind.VIDEO
        }
        if (cleanMime.startsWith("image/") || ext in IMAGE_EXTENSIONS) {
            return DetectedMediaKind.IMAGE
        }
        return DetectedMediaKind.OTHER
    }

    fun isAudio(
        fileName: String? = null,
        mimeType: String? = null,
        uriOrUrl: String? = null
    ): Boolean = detect(fileName, mimeType, uriOrUrl) == DetectedMediaKind.AUDIO

    fun isVideo(
        fileName: String? = null,
        mimeType: String? = null,
        uriOrUrl: String? = null
    ): Boolean = detect(fileName, mimeType, uriOrUrl) == DetectedMediaKind.VIDEO

    fun isImage(
        fileName: String? = null,
        mimeType: String? = null,
        uriOrUrl: String? = null
    ): Boolean = detect(fileName, mimeType, uriOrUrl) == DetectedMediaKind.IMAGE

    fun isAudioOrVideo(
        fileName: String? = null,
        mimeType: String? = null,
        uriOrUrl: String? = null
    ): Boolean {
        val kind = detect(fileName, mimeType, uriOrUrl)
        return kind == DetectedMediaKind.AUDIO || kind == DetectedMediaKind.VIDEO
    }

    suspend fun detectFromLocalUriOrMetadata(
        context: Context,
        uriString: String?,
        fileName: String? = null,
        mimeType: String? = null
    ): DetectedMediaKind {
        val fast = detect(fileName = fileName, mimeType = mimeType, uriOrUrl = uriString)
        val ext = extractExtension(fileName).ifEmpty { extractExtension(uriString) }
        val shouldProbeLocalTracks = !uriString.isNullOrBlank() &&
            (uriString.startsWith("content://") || uriString.startsWith("file://") || uriString.startsWith("/")) &&
            (fast == DetectedMediaKind.OTHER ||
                (fast == DetectedMediaKind.VIDEO && (ext.isEmpty() || ext in AMBIGUOUS_CONTAINER_EXTENSIONS)))

        if (!shouldProbeLocalTracks) {
            return fast
        }

        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                if (uriString!!.startsWith("/")) {
                    retriever.setDataSource(uriString)
                } else {
                    retriever.setDataSource(context, Uri.parse(uriString))
                }
                val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                    .equals("yes", ignoreCase = true)
                val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                    .equals("yes", ignoreCase = true)
                val probedMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    ?.trim()?.lowercase().orEmpty()
                when {
                    hasVideo -> DetectedMediaKind.VIDEO
                    hasAudio -> DetectedMediaKind.AUDIO
                    probedMime.startsWith("audio/") -> DetectedMediaKind.AUDIO
                    probedMime.startsWith("video/") -> DetectedMediaKind.VIDEO
                    else -> fast
                }
            } catch (_: Exception) {
                fast
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}
