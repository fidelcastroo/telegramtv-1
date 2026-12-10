package com.telegramplus.telegram

import org.drinkless.tdlib.TdApi
import java.util.Locale

sealed class TelegriveRecord {
    data class DriveRoot(
        val id: String,
        val indexMessageId: Long,
        val addedMs: Long
    ) : TelegriveRecord()

    data class Folder(
        val id: String,
        val name: String,
        val parentFolderId: String,
        val addedMs: Long,
        val changedMs: Long,
        val isStarred: Boolean,
        val isDeleted: Boolean
    ) : TelegriveRecord()

    data class FilePart1(
        val id: String,
        val name: String,
        val folderId: String,
        val mimeType: String,
        val totalSize: Long,
        val parts: Int,
        val addedMs: Long,
        val changedMs: Long,
        val isStarred: Boolean,
        val isDeleted: Boolean
    ) : TelegriveRecord()

    data class FilePartN(
        val fileId: String,
        val partNo: Int,
        val totalParts: Int,
        val totalSize: Long
    ) : TelegriveRecord()

    data class IndexBackup(
        val version: Int,
        val itemsCount: Int,
        val updatedMs: Long
    ) : TelegriveRecord()
}

/**
 * Telegrive v2 metadata formatter and parser:
 * - Bold file/folder header at top
 * - Hashtags (#Klasor_Adi, #starred, #trash)
 * - Expandable quote ("Telegrive details") at bottom containing `;`-delimited, `%`-hex-escaped records:
 *   tgdrive2 / tgfolder2 / tgfile2 / tgpart2 / tgindex2
 */
object TelegriveProtocol {

    const val CHUNK_SIZE_BYTES = 536_870_912L // 512 MiB
    const val CHANNEL_TITLE = "TG TV+"
    const val INDEX_FILE_NAME = "telegrive-index.json.gz"
    const val DETAILS_HEADER = "TG TV+ details"

    val KNOWN_CHANNEL_TITLE_ALIASES: List<String> = listOf(
        "TG+TV",
        "TG TV+",
        "Telegram TV+",
        "Telegrive"
    )

    private val COMPACT_CHANNEL_TITLES = setOf(
        "tg+tv",
        "tgtv+",
        "telegramtv+",
        "telegrive"
    )

    private val ALPHA_CHANNEL_TITLES = setOf(
        "tgtv",
        "telegramtv",
        "telegrive"
    )

    fun matchesStorageChannelTitle(title: String?): Boolean {
        val trimmed = title?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        val compact = lower.replace(Regex("\\s+"), "")
        val alpha = lower.replace(Regex("[^a-z0-9]"), "")
        return compact in COMPACT_CHANNEL_TITLES ||
            alpha in ALPHA_CHANNEL_TITLES ||
            trimmed.contains("TG+TV", ignoreCase = true) ||
            trimmed.contains("TG TV+", ignoreCase = true) ||
            trimmed.contains("Telegram TV+", ignoreCase = true) ||
            trimmed.contains("Telegrive", ignoreCase = true)
    }

    fun channelTitlePriority(title: String?): Int {
        val trimmed = title?.trim().orEmpty()
        if (trimmed.isEmpty()) return 0
        val compact = trimmed.lowercase(Locale.ROOT).replace(Regex("\\s+"), "")
        return when {
            compact == "tg+tv" || compact == "tgtv+" -> 3
            compact == "telegramtv+" -> 2
            matchesStorageChannelTitle(trimmed) -> 1
            else -> 0
        }
    }

    fun containsIndexSignature(rawText: String?, documentFileName: String? = null): Boolean {
        if (documentFileName.equals(INDEX_FILE_NAME, ignoreCase = true)) return true
        val text = rawText.orEmpty()
        if (text.isBlank()) return false
        return text.contains("tgindex2", ignoreCase = true) ||
            text.contains("TG TV+ Index", ignoreCase = true) ||
            text.contains("Telegrive Index", ignoreCase = true)
    }

    fun containsStorageSignature(rawText: String?, documentFileName: String? = null): Boolean {
        if (containsIndexSignature(rawText, documentFileName)) return true
        val text = rawText.orEmpty()
        if (text.isBlank()) return false
        return text.contains("tgdrive2;", ignoreCase = true) ||
            text.contains("tgfile2;", ignoreCase = true) ||
            text.contains("tgfolder2;", ignoreCase = true) ||
            text.contains("tgpart2;", ignoreCase = true)
    }

    fun escapeValue(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '%' -> sb.append("%25")
                ';' -> sb.append("%3B")
                '=' -> sb.append("%3D")
                '\n' -> sb.append("%0A")
                '\r' -> sb.append("%0D")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun unescapeValue(encoded: String): String {
        if (!encoded.contains('%')) return encoded
        val sb = StringBuilder(encoded.length)
        var i = 0
        while (i < encoded.length) {
            val ch = encoded[i]
            if (ch == '%' && i + 2 < encoded.length) {
                val hex = encoded.substring(i + 1, i + 3)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    sb.append(code.toChar())
                    i += 3
                    continue
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    fun toFolderHashtag(folderName: String?): String? {
        val clean = folderName?.trim()?.takeIf {
            it.isNotEmpty() && it != "/" && !it.equals("root", true) &&
                !it.equals("Telegrive Storage", true) && !it.equals("TG TV+ Storage", true)
        } ?: return null
        val normalized = buildString(clean.length) {
            for (ch in clean) {
                when {
                    ch.isLetterOrDigit() -> append(ch)
                    ch == '_' -> append(ch)
                    else -> append('_')
                }
            }
        }.replace(Regex("_+"), "_").trim('_')
        if (normalized.isEmpty()) return null
        return "#$normalized"
    }

    fun buildDriveRootFormattedText(
        driveUuid: String,
        indexMessageId: Long,
        addedMs: Long
    ): TdApi.FormattedText {
        val metaLine = "tgdrive2;id=${escapeValue(driveUuid)};index=$indexMessageId;added=$addedMs"
        return buildTelegriveFormattedText(
            boldTitle = CHANNEL_TITLE,
            hashtags = emptyList(),
            metaLine = metaLine
        )
    }

    fun buildFolderFormattedText(
        folderId: String,
        folderName: String,
        parentFolderId: String,
        parentFolderName: String?,
        addedMs: Long,
        changedMs: Long,
        isStarred: Boolean,
        isDeleted: Boolean
    ): TdApi.FormattedText {
        val tags = buildList {
            toFolderHashtag(parentFolderName)?.let { add(it) }
            if (isStarred) add("#starred")
            if (isDeleted) add("#trash")
        }
        val metaLine = "tgfolder2;id=${escapeValue(folderId)};name=${escapeValue(folderName)};" +
            "parent=${escapeValue(parentFolderId.ifBlank { "root" })};added=$addedMs;changed=$changedMs"
        return buildTelegriveFormattedText(
            boldTitle = folderName,
            hashtags = tags,
            metaLine = metaLine
        )
    }

    fun buildFilePart1FormattedText(
        fileId: String,
        fileName: String,
        folderId: String,
        folderName: String?,
        mimeType: String,
        totalSize: Long,
        totalParts: Int,
        addedMs: Long,
        changedMs: Long,
        isStarred: Boolean,
        isDeleted: Boolean
    ): TdApi.FormattedText {
        val tags = buildList {
            toFolderHashtag(folderName)?.let { add(it) }
            if (isStarred) add("#starred")
            if (isDeleted) add("#trash")
        }
        val metaLine = "tgfile2;id=${escapeValue(fileId)};name=${escapeValue(fileName)};" +
            "folder=${escapeValue(folderId.ifBlank { "root" })};type=${escapeValue(mimeType)};" +
            "size=$totalSize;parts=$totalParts;added=$addedMs;changed=$changedMs"
        return buildTelegriveFormattedText(
            boldTitle = fileName,
            hashtags = tags,
            metaLine = metaLine
        )
    }

    fun buildFilePartNFormattedText(
        fileName: String,
        fileId: String,
        partNo: Int,
        totalParts: Int,
        totalSize: Long
    ): TdApi.FormattedText {
        val metaLine = "tgpart2;file=${escapeValue(fileId)};part=$partNo;parts=$totalParts;size=$totalSize"
        return buildTelegriveFormattedText(
            boldTitle = "$fileName (Parça $partNo/$totalParts)",
            hashtags = emptyList(),
            metaLine = metaLine
        )
    }

    fun buildIndexFormattedText(
        itemsCount: Int,
        updatedMs: Long
    ): TdApi.FormattedText {
        val metaLine = "tgindex2;version=2;items=$itemsCount;updated=$updatedMs"
        return buildTelegriveFormattedText(
            boldTitle = "TG TV+ Index",
            hashtags = emptyList(),
            metaLine = metaLine
        )
    }

    fun buildTelegriveFormattedText(
        boldTitle: String,
        hashtags: List<String>,
        metaLine: String
    ): TdApi.FormattedText {
        val sb = StringBuilder()
        val entities = mutableListOf<TdApi.TextEntity>()

        val titleStart = sb.length
        sb.append(boldTitle)
        val titleLen = sb.length - titleStart
        if (titleLen > 0) {
            entities.add(TdApi.TextEntity(titleStart, titleLen, TdApi.TextEntityTypeBold()))
        }

        val cleanTags = hashtags.map { it.trim() }.filter { it.startsWith("#") && it.length > 1 }.distinct()
        if (cleanTags.isNotEmpty()) {
            sb.append("\n")
            cleanTags.forEachIndexed { idx, tag ->
                if (idx > 0) sb.append(" ")
                val tagStart = sb.length
                sb.append(tag)
                entities.add(TdApi.TextEntity(tagStart, sb.length - tagStart, TdApi.TextEntityTypeHashtag()))
            }
        }

        sb.append("\n\n")
        val quoteStart = sb.length
        sb.append(DETAILS_HEADER).append("\n").append(metaLine)
        val quoteLen = sb.length - quoteStart
        entities.add(
            TdApi.TextEntity(
                quoteStart,
                quoteLen,
                TdApi.TextEntityTypeExpandableBlockQuote()
            )
        )

        return TdApi.FormattedText(sb.toString(), entities.toTypedArray())
    }

    fun parseRecord(formattedText: TdApi.FormattedText?): TelegriveRecord? {
        val rawText = formattedText?.text ?: return null
        return parseRecord(rawText)
    }

    fun parseRecord(rawText: String): TelegriveRecord? {
        if (rawText.isBlank()) return null
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val metaLine = lines.lastOrNull {
            it.startsWith("tgdrive2;") ||
                it.startsWith("tgfolder2;") ||
                it.startsWith("tgfile2;") ||
                it.startsWith("tgpart2;") ||
                it.startsWith("tgindex2;")
        } ?: return null

        val hasStarredTag = rawText.contains("#starred", ignoreCase = true)
        val hasTrashTag = rawText.contains("#trash", ignoreCase = true)

        val parts = metaLine.split(';')
        val kind = parts.firstOrNull() ?: return null
        val kv = HashMap<String, String>(parts.size)
        for (i in 1 until parts.size) {
            val token = parts[i]
            val eq = token.indexOf('=')
            if (eq > 0) {
                val key = token.substring(0, eq)
                val value = unescapeValue(token.substring(eq + 1))
                kv[key] = value
            }
        }

        return when (kind) {
            "tgdrive2" -> TelegriveRecord.DriveRoot(
                id = kv["id"].orEmpty(),
                indexMessageId = kv["index"]?.toLongOrNull() ?: 0L,
                addedMs = kv["added"]?.toLongOrNull() ?: 0L
            )
            "tgfolder2" -> {
                val id = kv["id"]?.takeIf { it.isNotBlank() } ?: return null
                TelegriveRecord.Folder(
                    id = id,
                    name = kv["name"]?.ifBlank { "Klasör" } ?: "Klasör",
                    parentFolderId = kv["parent"]?.ifBlank { "root" } ?: "root",
                    addedMs = kv["added"]?.toLongOrNull() ?: 0L,
                    changedMs = kv["changed"]?.toLongOrNull() ?: 0L,
                    isStarred = hasStarredTag,
                    isDeleted = hasTrashTag
                )
            }
            "tgfile2" -> {
                val id = kv["id"]?.takeIf { it.isNotBlank() } ?: return null
                TelegriveRecord.FilePart1(
                    id = id,
                    name = kv["name"]?.ifBlank { "Dosya" } ?: "Dosya",
                    folderId = kv["folder"]?.ifBlank { "root" } ?: "root",
                    mimeType = kv["type"]?.ifBlank { "application/octet-stream" } ?: "application/octet-stream",
                    totalSize = kv["size"]?.toLongOrNull() ?: 0L,
                    parts = (kv["parts"]?.toIntOrNull() ?: 1).coerceAtLeast(1),
                    addedMs = kv["added"]?.toLongOrNull() ?: 0L,
                    changedMs = kv["changed"]?.toLongOrNull() ?: 0L,
                    isStarred = hasStarredTag,
                    isDeleted = hasTrashTag
                )
            }
            "tgpart2" -> {
                val fileId = kv["file"]?.takeIf { it.isNotBlank() } ?: return null
                TelegriveRecord.FilePartN(
                    fileId = fileId,
                    partNo = (kv["part"]?.toIntOrNull() ?: 1).coerceAtLeast(1),
                    totalParts = (kv["parts"]?.toIntOrNull() ?: 1).coerceAtLeast(1),
                    totalSize = kv["size"]?.toLongOrNull() ?: 0L
                )
            }
            "tgindex2" -> TelegriveRecord.IndexBackup(
                version = kv["version"]?.toIntOrNull() ?: 2,
                itemsCount = kv["items"]?.toIntOrNull() ?: 0,
                updatedMs = kv["updated"]?.toLongOrNull() ?: 0L
            )
            else -> null
        }
    }
}
