package com.telegramplus.data.model

import androidx.compose.runtime.Immutable
import com.telegramplus.util.MediaTypeDetector

@Immutable
data class CloudMediaItem(
    val id: String,
    val name: String,
    val mimeType: String? = null,
    val size: String? = null,
    val modifiedTime: String? = null,
    val thumbnailLink: String? = null,
    val trashed: Boolean = false,
    val durationMillis: Long? = null,
    val properties: Map<String, String>? = null
) {
    val sizeLong: Long
        get() = size?.toLongOrNull() ?: 0L

    val isFolder: Boolean
        get() = mimeType == FOLDER_MIME

    val isVideo: Boolean
        get() = MediaTypeDetector.isVideo(fileName = name, mimeType = mimeType)

    val isAudio: Boolean
        get() = MediaTypeDetector.isAudio(fileName = name, mimeType = mimeType)

    val isImage: Boolean
        get() = MediaTypeDetector.isImage(fileName = name, mimeType = mimeType)

    val isApk: Boolean
        get() = mimeType == "application/vnd.android.package-archive" ||
            name.endsWith(".apk", ignoreCase = true)

    val isPdf: Boolean
        get() = mimeType == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)

    val isZip: Boolean
        get() = mimeType == "application/zip" ||
            mimeType == "application/x-zip-compressed" ||
            name.endsWith(".zip", ignoreCase = true) ||
            name.endsWith(".rar", ignoreCase = true) ||
            name.endsWith(".7z", ignoreCase = true)

    val customCoverFileId: String?
        get() = null

    val highResThumbnailUrl: String?
        get() = thumbnailLink

    val fullPreviewImageUrl: String?
        get() = thumbnailLink

    val linkedSubtitleName: String?
        get() = properties?.get("linkedSubtitleName")?.takeIf { it.isNotBlank() }

    companion object {
        const val FOLDER_MIME = "application/vnd.telegramtv.folder"
        const val PROP_TELEGRAM_STREAM_URL = "tgStreamUrl"
    }
}
