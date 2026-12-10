package com.telegramplus.data.model

import androidx.compose.runtime.Immutable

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
        get() = mimeType?.startsWith("video/", ignoreCase = true) == true ||
            name.endsWith(".mp4", ignoreCase = true) ||
            name.endsWith(".mkv", ignoreCase = true) ||
            name.endsWith(".mov", ignoreCase = true) ||
            name.endsWith(".webm", ignoreCase = true) ||
            name.endsWith(".avi", ignoreCase = true) ||
            name.endsWith(".m4v", ignoreCase = true) ||
            name.endsWith(".ts", ignoreCase = true) ||
            name.endsWith(".m2ts", ignoreCase = true)

    val isAudio: Boolean
        get() = mimeType?.startsWith("audio/", ignoreCase = true) == true ||
            name.endsWith(".mp3", ignoreCase = true) ||
            name.endsWith(".m4a", ignoreCase = true) ||
            name.endsWith(".flac", ignoreCase = true) ||
            name.endsWith(".wav", ignoreCase = true) ||
            name.endsWith(".ogg", ignoreCase = true) ||
            name.endsWith(".aac", ignoreCase = true) ||
            name.endsWith(".opus", ignoreCase = true)

    val isImage: Boolean
        get() = mimeType?.startsWith("image/", ignoreCase = true) == true ||
            name.endsWith(".jpg", ignoreCase = true) ||
            name.endsWith(".jpeg", ignoreCase = true) ||
            name.endsWith(".png", ignoreCase = true) ||
            name.endsWith(".webp", ignoreCase = true) ||
            name.endsWith(".heic", ignoreCase = true)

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
