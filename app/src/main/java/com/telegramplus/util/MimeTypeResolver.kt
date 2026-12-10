package com.telegramplus.util

import android.webkit.MimeTypeMap

// Centralized MIME type resolver ensuring Telegrive and external players (VLC, MX Player)
// always receive accurate media MIME types (e.g. .ts -> video/mp2t instead of text/vnd.trolltech.linguist).
object MimeTypeResolver {

    private val EXTENSION_MIME_MAP: Map<String, String> = mapOf(
        // Video formats (strict priority for Telegrive & hardware video players)
        "ts" to "video/mp2t",
        "m2ts" to "video/mp2t",
        "mts" to "video/mp2t",
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "avi" to "video/x-msvideo",
        "mov" to "video/quicktime",
        "flv" to "video/x-flv",
        "wmv" to "video/x-ms-wmv",
        "3gp" to "video/3gpp",
        // Android packages
        "apk" to "application/vnd.android.package-archive",
        // Images
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "heic" to "image/heic",
        "heif" to "image/heif",
        // Audio
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "alac" to "audio/mp4",
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "opus" to "audio/opus",
        "aac" to "audio/aac",
        "wma" to "audio/x-ms-wma",
        "amr" to "audio/amr",
        "aiff" to "audio/aiff",
        "aif" to "audio/aiff",
        "mka" to "audio/x-matroska",
        "ac3" to "audio/ac3",
        "eac3" to "audio/eac3",
        "dts" to "audio/vnd.dts",
        "wv" to "audio/wavpack",
        "ape" to "audio/ape",
        "mid" to "audio/midi",
        "midi" to "audio/midi",
        // Documents & Archives
        "pdf" to "application/pdf",
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed"
    )

    private val BOGUS_OR_GENERIC_MIMES: Set<String> = setOf(
        "",
        "application/octet-stream",
        "binary/octet-stream",
        "text/vnd.trolltech.linguist",
        "application/x-linguist",
        "*/*"
    )

    fun resolve(fileName: String, contentResolverMime: String? = null): String {
        val ext = extractExtension(fileName)
        if (ext.isNotEmpty()) {
            EXTENSION_MIME_MAP[ext]?.let { return it }
        }

        val cleanedInput = contentResolverMime?.trim()?.lowercase().orEmpty()
        if (cleanedInput.isNotEmpty() && cleanedInput !in BOGUS_OR_GENERIC_MIMES) {
            return contentResolverMime!!.trim()
        }

        if (ext.isNotEmpty()) {
            val systemGuess = runCatching {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            }.getOrNull()?.trim()
            if (!systemGuess.isNullOrBlank() && systemGuess.lowercase() !in BOGUS_OR_GENERIC_MIMES) {
                return systemGuess
            }
        }

        return "application/octet-stream"
    }

    private fun extractExtension(fileName: String): String {
        val cleanName = fileName.substringAfterLast('/').substringBefore('?').trim()
        val dotIdx = cleanName.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx == cleanName.lastIndex) return ""
        return cleanName.substring(dotIdx + 1).lowercase()
    }
}
