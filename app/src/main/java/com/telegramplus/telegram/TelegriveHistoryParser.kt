package com.telegramplus.telegram

import com.telegramplus.data.local.TelegramVfsChunkEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.util.MimeTypeResolver
import org.drinkless.tdlib.TdApi

data class TelegriveReconcileResult(
    val files: List<TelegramVfsFileEntity>,
    val chunks: List<TelegramVfsChunkEntity>,
    val activeItemCount: Int,
    val totalStoredBytes: Long
)

data class NativeMediaDescriptor(
    val tdFile: TdApi.File,
    val fileName: String,
    val mimeType: String,
    val totalSize: Long
)

object TelegriveHistoryParser {

    private val RESERVED_TAGS = setOf("starred", "trash", "telegrive", "tgtvplus")
    private val IGNORED_LABELS = setOf(
        "telegrive",
        "telegrive storage",
        "telegrive details",
        "telegrive index",
        "telegrive-index.json.gz",
        "tg tv+",
        "tg tv+ storage",
        "tg tv+ details",
        "tg tv+ index"
    )
    private val HASHTAG_REGEX = Regex("""(?<!\S)#([\p{L}\p{N}_/-]+)""")
    private val DIRECTIVE_REGEX = Regex("""^(?:klasör|klasor|folder|path|dizin|kategori)\s*[:=]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val EMOJI_FOLDER_REGEX = Regex("""^(?:📁|📂)\s*(.+)$""")
    private val SLASH_PATH_REGEX = Regex("""^/([\p{L}\p{N}_./ -]+)$""")
    private val MEDIA_EXT_REGEX = Regex(""".*\.(mp4|mkv|avi|mov|webm|m4v|ts|m2ts|mp3|m4a|flac|ogg|opus|wav|aac|pdf|zip|rar|7z|apk|jpg|jpeg|png|webp|gif|txt|srt|vtt|ass|doc|docx|xls|xlsx|ppt|pptx)$""", RegexOption.IGNORE_CASE)
    private val PROTOCOL_PREFIXES = listOf("tgdrive2;", "tgfolder2;", "tgfile2;", "tgpart2;", "tgindex2;")

    fun reconcileChannelMessages(
        channelId: Long,
        messages: List<TdApi.Message>,
        seedFiles: List<TelegramVfsFileEntity> = emptyList(),
        seedChunks: List<TelegramVfsChunkEntity> = emptyList()
    ): TelegriveReconcileResult {
        val foldersMap = LinkedHashMap<String, TelegramVfsFileEntity>()
        val filesMap = LinkedHashMap<String, TelegramVfsFileEntity>()
        val partsByFile = LinkedHashMap<String, MutableList<TelegramVfsChunkEntity>>()

        val folderByPathLower = HashMap<String, String>()
        val fileIdByMessageId = HashMap<Long, String>()
        val fileIdByTdFileId = HashMap<Int, String>()
        val fileIdByRemoteId = HashMap<String, String>()

        fun registerFileLookup(fileId: String, msgId: Long, tdFileId: Int, remoteId: String) {
            if (msgId != 0L && !fileIdByMessageId.containsKey(msgId)) {
                fileIdByMessageId[msgId] = fileId
            }
            if (tdFileId > 0 && !fileIdByTdFileId.containsKey(tdFileId)) {
                fileIdByTdFileId[tdFileId] = fileId
            }
            if (remoteId.isNotBlank() && !fileIdByRemoteId.containsKey(remoteId)) {
                fileIdByRemoteId[remoteId] = fileId
            }
        }

        // Seed from backup / existing Room entries so user renames/folder moves/stars are preserved
        for (entry in seedFiles) {
            if (entry.fileId.isBlank() || entry.fileName == TelegriveProtocol.INDEX_FILE_NAME) continue
            val normalizedEntry = if (entry.channelId == 0L) entry.copy(channelId = channelId) else entry
            if (normalizedEntry.isFolder) {
                foldersMap[normalizedEntry.fileId] = normalizedEntry
            } else {
                filesMap[normalizedEntry.fileId] = normalizedEntry
                if (normalizedEntry.firstMessageId != 0L) {
                    fileIdByMessageId[normalizedEntry.firstMessageId] = normalizedEntry.fileId
                }
            }
        }
        for (chunk in seedChunks) {
            if (chunk.fileId.isBlank() || !filesMap.containsKey(chunk.fileId)) continue
            val list = partsByFile.getOrPut(chunk.fileId) { mutableListOf() }
            if (list.none { it.partIndex == chunk.partIndex }) {
                list.add(chunk)
            }
            registerFileLookup(
                fileId = chunk.fileId,
                msgId = chunk.tdMessageId,
                tdFileId = chunk.tdFileId,
                remoteId = chunk.telegramFileId
            )
        }

        // Helper to resolve full folder path even before final normalization pass
        fun currentFolderFullPath(folder: TelegramVfsFileEntity, visited: MutableSet<String> = HashSet()): String {
            if (folder.parentFolderId.isBlank() || folder.parentFolderId == "root") {
                return TelegramVfsIndexSerializer.childFolderPath("/", folder.fileName)
            }
            if (!visited.add(folder.fileId)) {
                return TelegramVfsIndexSerializer.childFolderPath("/", folder.fileName)
            }
            val parent = foldersMap[folder.parentFolderId]
            return if (parent != null) {
                TelegramVfsIndexSerializer.childFolderPath(currentFolderFullPath(parent, visited), folder.fileName)
            } else {
                TelegramVfsIndexSerializer.childFolderPath(folder.folderPath, folder.fileName)
            }
        }

        fun rebuildFolderPathIndex() {
            folderByPathLower.clear()
            for (folder in foldersMap.values) {
                val full = TelegramVfsIndexSerializer.normalizeFolderPath(currentFolderFullPath(folder))
                folderByPathLower.putIfAbsent(full.lowercase(), folder.fileId)
            }
        }

        rebuildFolderPathIndex()

        fun ensureFolderHierarchy(
            rawFolderPath: String,
            timestampMs: Long,
            messageId: Long = 0L,
            isStarred: Boolean = false,
            isDeleted: Boolean = false
        ): TelegramVfsFileEntity? {
            val normPath = TelegramVfsIndexSerializer.normalizeFolderPath(rawFolderPath)
            if (normPath == "/") return null

            val segments = normPath.trim('/').split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) return null

            var currentParentId = "root"
            var currentParentPath = "/"
            var lastFolder: TelegramVfsFileEntity? = null

            for ((idx, rawSeg) in segments.withIndex()) {
                val cleanSeg = rawSeg.trim().replace("/", "_")
                if (cleanSeg.isBlank()) continue
                val candidateFullPath = TelegramVfsIndexSerializer.childFolderPath(currentParentPath, cleanSeg)
                val pathKey = candidateFullPath.lowercase()
                val existingId = folderByPathLower[pathKey]
                val existing = existingId?.let { foldersMap[it] }

                val folderEntity = if (existing != null) {
                    val updated = existing.copy(
                        firstMessageId = if (existing.firstMessageId == 0L && idx == segments.lastIndex && messageId != 0L) messageId else existing.firstMessageId,
                        isStarred = existing.isStarred || (idx == segments.lastIndex && isStarred),
                        isDeleted = existing.isDeleted && !(!isDeleted && idx == segments.lastIndex),
                        updatedAt = maxOf(existing.updatedAt, timestampMs)
                    )
                    foldersMap[updated.fileId] = updated
                    updated
                } else {
                    val deterministicId = "tg_fld_${channelId}_$pathKey"
                    val created = TelegramVfsFileEntity(
                        fileId = deterministicId,
                        fileName = cleanSeg,
                        totalSize = 0L,
                        mimeType = "inode/directory",
                        folderPath = currentParentPath,
                        parentFolderId = currentParentId,
                        channelId = channelId,
                        isChunked = false,
                        chunkSize = 0L,
                        isFolder = true,
                        isStarred = idx == segments.lastIndex && isStarred,
                        isDeleted = idx == segments.lastIndex && isDeleted,
                        firstMessageId = if (idx == segments.lastIndex) messageId else 0L,
                        createdAt = timestampMs,
                        updatedAt = timestampMs
                    )
                    foldersMap[created.fileId] = created
                    folderByPathLower[pathKey] = created.fileId
                    created
                }
                currentParentId = folderEntity.fileId
                currentParentPath = candidateFullPath
                lastFolder = folderEntity
            }
            return lastFolder
        }

        val sortedMessages = messages.distinctBy { it.id }.sortedBy { it.id }

        // Pass 1: Process explicit tgfolder2 messages & standalone folder text messages first
        for (msg in sortedMessages) {
            val formatted = extractFormattedTextCompat(msg)
            val record = TelegriveProtocol.parseRecord(formatted)
            val msgTimeMs = (msg.date.toLong().takeIf { it > 0L }?.times(1000L)) ?: System.currentTimeMillis()

            if (record is TelegriveRecord.Folder) {
                val added = if (record.addedMs > 0L) record.addedMs else msgTimeMs
                val changed = if (record.changedMs > 0L) record.changedMs else added
                val folderEntity = TelegramVfsFileEntity(
                    fileId = record.id,
                    fileName = record.name,
                    totalSize = 0L,
                    mimeType = "inode/directory",
                    folderPath = "/",
                    parentFolderId = record.parentFolderId.ifBlank { "root" },
                    channelId = channelId,
                    isChunked = false,
                    chunkSize = 0L,
                    isFolder = true,
                    isStarred = record.isStarred,
                    isDeleted = record.isDeleted,
                    firstMessageId = msg.id,
                    createdAt = added,
                    updatedAt = changed
                )
                foldersMap[record.id] = folderEntity
                rebuildFolderPathIndex()
            } else if (record == null && msg.content is TdApi.MessageText) {
                val paths = extractStandaloneTextFolderPaths(formatted)
                for (path in paths) {
                    val hasStar = formatted?.text?.contains("#starred", ignoreCase = true) == true
                    val hasTrash = formatted?.text?.contains("#trash", ignoreCase = true) == true
                    ensureFolderHierarchy(
                        rawFolderPath = path,
                        timestampMs = msgTimeMs,
                        messageId = msg.id,
                        isStarred = hasStar,
                        isDeleted = hasTrash
                    )
                }
            }
        }

        rebuildFolderPathIndex()

        // Pass 2: Process tgfile2, tgpart2, and native MessageVideo / MessageAudio / MessageDocument / etc.
        val seenMsgIds = HashSet<Long>()
        val seenTdFileIds = HashSet<Int>()

        for (msg in sortedMessages) {
            if (!seenMsgIds.add(msg.id)) continue
            val formatted = extractFormattedTextCompat(msg)
            val msgTimeMs = (msg.date.toLong().takeIf { it > 0L }?.times(1000L)) ?: System.currentTimeMillis()

            when (val record = TelegriveProtocol.parseRecord(formatted)) {
                is TelegriveRecord.DriveRoot,
                is TelegriveRecord.IndexBackup,
                is TelegriveRecord.Folder -> continue

                is TelegriveRecord.FilePart1 -> {
                    if (record.name == TelegriveProtocol.INDEX_FILE_NAME) continue
                    val tdFile = TdLibManager.extractMediaFile(msg)
                    val partSize = tdFile?.size?.takeIf { it > 0L }
                        ?: tdFile?.expectedSize?.takeIf { it > 0L }
                        ?: record.totalSize.coerceAtLeast(0L)
                    val canonicalTotalSize = record.totalSize.takeIf { it > 0L } ?: partSize.coerceAtLeast(0L)
                    val added = if (record.addedMs > 0L) record.addedMs else msgTimeMs
                    val changed = if (record.changedMs > 0L) record.changedMs else added
                    val resolvedMime = MimeTypeResolver.resolve(record.name, record.mimeType)

                    filesMap[record.id] = TelegramVfsFileEntity(
                        fileId = record.id,
                        fileName = record.name,
                        totalSize = canonicalTotalSize,
                        mimeType = resolvedMime,
                        folderPath = "/",
                        parentFolderId = record.folderId.ifBlank { "root" },
                        channelId = channelId,
                        isChunked = record.parts > 1,
                        chunkSize = if (record.parts > 1) TelegriveProtocol.CHUNK_SIZE_BYTES else canonicalTotalSize,
                        isFolder = false,
                        isStarred = record.isStarred,
                        isDeleted = record.isDeleted,
                        firstMessageId = msg.id,
                        createdAt = added,
                        updatedAt = changed
                    )

                    if (tdFile != null) {
                        if (tdFile.id > 0) seenTdFileIds.add(tdFile.id)
                        val remoteId = tdFile.remote?.id.orEmpty()
                        val list = partsByFile.getOrPut(record.id) { mutableListOf() }
                        list.removeAll { it.partIndex == 0 }
                        list.add(
                            TelegramVfsChunkEntity(
                                fileId = record.id,
                                partIndex = 0,
                                messageId = (msg.id shr 20).toInt(),
                                tdMessageId = msg.id,
                                tdFileId = tdFile.id,
                                telegramFileId = remoteId,
                                accessHash = 0L,
                                fileReferenceBase64 = "",
                                dcId = 2,
                                partSize = partSize
                            )
                        )
                        registerFileLookup(record.id, msg.id, tdFile.id, remoteId)
                    } else {
                        registerFileLookup(record.id, msg.id, 0, "")
                    }
                }

                is TelegriveRecord.FilePartN -> {
                    val tdFile = TdLibManager.extractMediaFile(msg) ?: continue
                    if (tdFile.id > 0) seenTdFileIds.add(tdFile.id)
                    val partIdx = (record.partNo - 1).coerceAtLeast(0)
                    val partSize = tdFile.size.takeIf { it > 0L }
                        ?: tdFile.expectedSize.takeIf { it > 0L }
                        ?: TelegriveProtocol.CHUNK_SIZE_BYTES
                    val remoteId = tdFile.remote?.id.orEmpty()
                    val list = partsByFile.getOrPut(record.fileId) { mutableListOf() }
                    list.removeAll { it.partIndex == partIdx }
                    list.add(
                        TelegramVfsChunkEntity(
                            fileId = record.fileId,
                            partIndex = partIdx,
                            messageId = (msg.id shr 20).toInt(),
                            tdMessageId = msg.id,
                            tdFileId = tdFile.id,
                            telegramFileId = remoteId,
                            accessHash = 0L,
                            fileReferenceBase64 = "",
                            dcId = 2,
                            partSize = partSize
                        )
                    )
                    registerFileLookup(record.fileId, msg.id, tdFile.id, remoteId)
                }

                null -> {
                    val media = extractNativeMediaDescriptor(msg, formatted) ?: continue
                    if (media.fileName == TelegriveProtocol.INDEX_FILE_NAME) continue
                    val tdFile = media.tdFile
                    val remoteId = tdFile.remote?.id.orEmpty()

                    // Deduplicate by tdFileId (when seen in this scan) or existing messageId / tdFileId / remoteId
                    if (tdFile.id > 0 && !seenTdFileIds.add(tdFile.id)) {
                        // Already processed this exact tdFileId in the current scan; avoid duplicate rows
                        continue
                    }

                    val existingMatchedId = fileIdByMessageId[msg.id]
                        ?: tdFile.id.takeIf { it > 0 }?.let { fileIdByTdFileId[it] }
                        ?: remoteId.takeIf { it.isNotBlank() }?.let { fileIdByRemoteId[it] }

                    val knownFolderNamesLower = foldersMap.values.map { it.fileName.lowercase() }.toSet()
                    val captionFolderPath = extractCaptionFolderPath(formatted, knownFolderNamesLower)
                    val hasStarTag = formatted?.text?.contains("#starred", ignoreCase = true) == true
                    val hasTrashTag = formatted?.text?.contains("#trash", ignoreCase = true) == true

                    val targetFolder = captionFolderPath?.let { path ->
                        ensureFolderHierarchy(path, msgTimeMs)
                    }

                    val existingEntity = existingMatchedId?.let { filesMap[it] }
                    if (existingEntity != null) {
                        val updatedTotalSize = maxOf(existingEntity.totalSize, media.totalSize)
                        val resolvedParentId = if (existingEntity.parentFolderId == "root" && targetFolder != null) {
                            targetFolder.fileId
                        } else {
                            existingEntity.parentFolderId
                        }
                        filesMap[existingEntity.fileId] = existingEntity.copy(
                            totalSize = updatedTotalSize,
                            mimeType = if (existingEntity.mimeType == "application/octet-stream") media.mimeType else existingEntity.mimeType,
                            parentFolderId = resolvedParentId,
                            firstMessageId = if (existingEntity.firstMessageId != 0L) existingEntity.firstMessageId else msg.id,
                            updatedAt = maxOf(existingEntity.updatedAt, msgTimeMs)
                        )

                        val list = partsByFile.getOrPut(existingEntity.fileId) { mutableListOf() }
                        val existingChunkIdx = list.indexOfFirst { it.partIndex == 0 }
                        val refreshedChunk = TelegramVfsChunkEntity(
                            rowId = if (existingChunkIdx >= 0) list[existingChunkIdx].rowId else 0L,
                            fileId = existingEntity.fileId,
                            partIndex = 0,
                            messageId = (msg.id shr 20).toInt(),
                            tdMessageId = msg.id,
                            tdFileId = if (tdFile.id > 0) tdFile.id else if (existingChunkIdx >= 0) list[existingChunkIdx].tdFileId else 0,
                            telegramFileId = remoteId.ifBlank { if (existingChunkIdx >= 0) list[existingChunkIdx].telegramFileId else "" },
                            accessHash = 0L,
                            fileReferenceBase64 = "",
                            dcId = 2,
                            partSize = updatedTotalSize
                        )
                        if (existingChunkIdx >= 0) {
                            list[existingChunkIdx] = refreshedChunk
                        } else {
                            list.add(refreshedChunk)
                        }
                        registerFileLookup(existingEntity.fileId, msg.id, refreshedChunk.tdFileId, refreshedChunk.telegramFileId)
                    } else {
                        val newFileId = "tg_msg_${channelId}_${msg.id}"
                        val newEntity = TelegramVfsFileEntity(
                            fileId = newFileId,
                            fileName = media.fileName,
                            totalSize = media.totalSize,
                            mimeType = media.mimeType,
                            folderPath = "/",
                            parentFolderId = targetFolder?.fileId ?: "root",
                            channelId = channelId,
                            isChunked = false,
                            chunkSize = media.totalSize,
                            isFolder = false,
                            isStarred = hasStarTag,
                            isDeleted = hasTrashTag,
                            firstMessageId = msg.id,
                            createdAt = msgTimeMs,
                            updatedAt = msgTimeMs
                        )
                        filesMap[newFileId] = newEntity
                        partsByFile[newFileId] = mutableListOf(
                            TelegramVfsChunkEntity(
                                fileId = newFileId,
                                partIndex = 0,
                                messageId = (msg.id shr 20).toInt(),
                                tdMessageId = msg.id,
                                tdFileId = tdFile.id,
                                telegramFileId = remoteId,
                                accessHash = 0L,
                                fileReferenceBase64 = "",
                                dcId = 2,
                                partSize = media.totalSize
                            )
                        )
                        registerFileLookup(newFileId, msg.id, tdFile.id, remoteId)
                    }
                }
            }
        }

        // Resolve canonical folderPath hierarchy for all folders and files
        val folderPathCache = HashMap<String, String>()
        fun resolvePathForParentId(parentId: String, visited: MutableSet<String> = HashSet()): String {
            if (parentId.isBlank() || parentId == "root") return "/"
            folderPathCache[parentId]?.let { return it }
            if (!visited.add(parentId)) return "/"
            val parent = foldersMap[parentId] ?: return "/"
            val parentPath = resolvePathForParentId(parent.parentFolderId, visited)
            val full = TelegramVfsIndexSerializer.childFolderPath(parentPath, parent.fileName)
            folderPathCache[parentId] = full
            return full
        }

        val resolvedFolders = foldersMap.values.map { folder ->
            folder.copy(folderPath = resolvePathForParentId(folder.parentFolderId))
        }
        val resolvedFiles = filesMap.values.map { file ->
            file.copy(folderPath = resolvePathForParentId(file.parentFolderId))
        }
        val allEntities = resolvedFolders + resolvedFiles
        val allChunks = partsByFile.values
            .flatten()
            .distinctBy { it.fileId to it.partIndex }
            .sortedWith(compareBy({ it.fileId }, { it.partIndex }))

        val activeCount = allEntities.count { !it.isDeleted }
        val totalBytes = TelegriveQuotaCalculator.computeActiveStoredBytes(allEntities)

        return TelegriveReconcileResult(
            files = allEntities,
            chunks = allChunks,
            activeItemCount = activeCount,
            totalStoredBytes = totalBytes
        )
    }

    fun extractFormattedTextCompat(msg: TdApi.Message?): TdApi.FormattedText? {
        return TdLibManager.extractFormattedText(msg)
    }

    fun extractNativeMediaDescriptor(
        msg: TdApi.Message,
        caption: TdApi.FormattedText?
    ): NativeMediaDescriptor? {
        val cleanCaptionName = extractDisplayTitleFromCaption(caption?.text.orEmpty())
        return when (val c = msg.content) {
            is TdApi.MessageVideo -> {
                val video = c.video ?: return null
                val tdFile = video.video ?: return null
                val mime = MimeTypeResolver.resolve(video.fileName.orEmpty(), video.mimeType)
                val ext = extensionForMime(mime, "mp4")
                val name = video.fileName?.trim()?.takeIf { it.isNotBlank() }
                    ?: cleanCaptionName?.let { ensureExtension(it, ext) }
                    ?: "Video_${msg.id}.$ext"
                val size = resolveTdFileSize(tdFile)
                NativeMediaDescriptor(tdFile, name, MimeTypeResolver.resolve(name, mime), size)
            }

            is TdApi.MessageAudio -> {
                val audio = c.audio ?: return null
                val tdFile = audio.audio ?: return null
                val mime = MimeTypeResolver.resolve(audio.fileName.orEmpty(), audio.mimeType)
                val ext = extensionForMime(mime, "mp3")
                val performerTitle = listOf(audio.performer.orEmpty().trim(), audio.title.orEmpty().trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" - ")
                    .takeIf { it.isNotBlank() }
                val name = audio.fileName?.trim()?.takeIf { it.isNotBlank() }
                    ?: performerTitle?.let { ensureExtension(it, ext) }
                    ?: cleanCaptionName?.let { ensureExtension(it, ext) }
                    ?: "Ses_${msg.id}.$ext"
                val size = resolveTdFileSize(tdFile)
                NativeMediaDescriptor(tdFile, name, MimeTypeResolver.resolve(name, mime), size)
            }

            is TdApi.MessageDocument -> {
                val doc = c.document ?: return null
                val tdFile = doc.document ?: return null
                val rawName = doc.fileName?.trim().orEmpty()
                if (rawName == TelegriveProtocol.INDEX_FILE_NAME) return null
                val mime = MimeTypeResolver.resolve(rawName, doc.mimeType)
                val ext = extensionForMime(mime, "bin")
                val name = rawName.takeIf { it.isNotBlank() }
                    ?: cleanCaptionName?.let { if (ext == "bin") it else ensureExtension(it, ext) }
                    ?: "Belge_${msg.id}"
                val size = resolveTdFileSize(tdFile)
                NativeMediaDescriptor(tdFile, name, MimeTypeResolver.resolve(name, mime), size)
            }

            is TdApi.MessageAnimation -> {
                val anim = c.animation ?: return null
                val tdFile = anim.animation ?: return null
                val mime = MimeTypeResolver.resolve(anim.fileName.orEmpty(), anim.mimeType)
                val ext = extensionForMime(mime, "mp4")
                val name = anim.fileName?.trim()?.takeIf { it.isNotBlank() }
                    ?: cleanCaptionName?.let { ensureExtension(it, ext) }
                    ?: "Animasyon_${msg.id}.$ext"
                val size = resolveTdFileSize(tdFile)
                NativeMediaDescriptor(tdFile, name, MimeTypeResolver.resolve(name, mime), size)
            }

            is TdApi.MessageVoiceNote -> {
                val voice = c.voiceNote ?: return null
                val tdFile = voice.voice ?: return null
                val mime = voice.mimeType?.takeIf { it.isNotBlank() } ?: "audio/ogg"
                val ext = extensionForMime(mime, "ogg")
                val name = cleanCaptionName?.let { ensureExtension(it, ext) } ?: "SesliMesaj_${msg.id}.$ext"
                val size = resolveTdFileSize(tdFile)
                NativeMediaDescriptor(tdFile, name, mime, size)
            }

            is TdApi.MessageVideoNote -> {
                val vn = c.videoNote ?: return null
                val tdFile = vn.video ?: return null
                val name = "VideoNot_${msg.id}.mp4"
                val size = resolveTdFileSize(tdFile)
                NativeMediaDescriptor(tdFile, name, "video/mp4", size)
            }

            is TdApi.MessagePhoto -> {
                val bestPhoto = c.photo?.sizes
                    ?.maxByOrNull { s -> s.photo?.size?.takeIf { it > 0L } ?: (s.width.toLong() * s.height.toLong()) }
                    ?.photo ?: return null
                val name = cleanCaptionName?.let { ensureExtension(it, "jpg") } ?: "Fotograf_${msg.id}.jpg"
                val size = resolveTdFileSize(bestPhoto)
                NativeMediaDescriptor(bestPhoto, name, "image/jpeg", size)
            }

            else -> null
        }
    }

    fun extractCaptionFolderPath(
        formatted: TdApi.FormattedText?,
        knownFolderNamesLower: Set<String> = emptySet()
    ): String? {
        val raw = formatted?.text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (PROTOCOL_PREFIXES.any { raw.contains(it) }) return null

        // 1. Check TDLib hashtag entities first
        val entityTags = formatted?.entities.orEmpty()
            .filter { it.type is TdApi.TextEntityTypeHashtag }
            .mapNotNull { entity ->
                val start = entity.offset.coerceAtLeast(0)
                val end = (entity.offset + entity.length).coerceAtMost(raw.length)
                if (start < end) raw.substring(start, end).removePrefix("#").trim() else null
            }
            .filter { it.isNotBlank() && it.lowercase() !in RESERVED_TAGS }
        if (entityTags.isNotEmpty()) {
            return normalizeExtractedPath(entityTags.first())
        }

        // 2. Check regex hashtags in raw text
        val regexTag = HASHTAG_REGEX.findAll(raw)
            .map { it.groupValues[1].trim() }
            .firstOrNull { it.isNotBlank() && it.lowercase() !in RESERVED_TAGS }
        if (!regexTag.isNullOrBlank()) {
            return normalizeExtractedPath(regexTag)
        }

        // 3. Check explicit folder directives, slash paths, emoji folder markers, or matching known folders
        val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }
        for (line in lines) {
            if (line.lowercase() in IGNORED_LABELS) continue
            if (line.contains("http://", true) || line.contains("https://", true)) continue

            DIRECTIVE_REGEX.matchEntire(line)?.let { m ->
                return normalizeExtractedPath(m.groupValues[1])
            }
            EMOJI_FOLDER_REGEX.matchEntire(line)?.let { m ->
                return normalizeExtractedPath(m.groupValues[1])
            }
            SLASH_PATH_REGEX.matchEntire(line)?.let { m ->
                val candidate = m.groupValues[1]
                if (!MEDIA_EXT_REGEX.matches(candidate) && candidate.length <= 120) {
                    return normalizeExtractedPath(candidate)
                }
            }
            if (knownFolderNamesLower.isNotEmpty() && line.lowercase() in knownFolderNamesLower) {
                return normalizeExtractedPath(line)
            }
        }
        return null
    }

    fun extractStandaloneTextFolderPaths(formatted: TdApi.FormattedText?): List<String> {
        val raw = formatted?.text?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        if (PROTOCOL_PREFIXES.any { raw.contains(it) }) return emptyList()

        val found = LinkedHashSet<String>()

        // 1. Hashtags
        formatted?.entities.orEmpty()
            .filter { it.type is TdApi.TextEntityTypeHashtag }
            .mapNotNull { entity ->
                val start = entity.offset.coerceAtLeast(0)
                val end = (entity.offset + entity.length).coerceAtMost(raw.length)
                if (start < end) raw.substring(start, end).removePrefix("#").trim() else null
            }
            .filter { it.isNotBlank() && it.lowercase() !in RESERVED_TAGS }
            .forEach { tag ->
                normalizeExtractedPath(tag)?.let { found.add(it) }
            }

        HASHTAG_REGEX.findAll(raw)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() && it.lowercase() !in RESERVED_TAGS }
            .forEach { tag ->
                normalizeExtractedPath(tag)?.let { found.add(it) }
            }

        // 2. Line-by-line explicit directives / slash paths / clean single-line folder label
        val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }
        for (line in lines) {
            if (line.lowercase() in IGNORED_LABELS) continue
            if (line.contains("http://", true) || line.contains("https://", true)) continue

            val dirMatch = DIRECTIVE_REGEX.matchEntire(line)
            if (dirMatch != null) {
                normalizeExtractedPath(dirMatch.groupValues[1])?.let { found.add(it) }
                continue
            }

            val emojiMatch = EMOJI_FOLDER_REGEX.matchEntire(line)
            if (emojiMatch != null) {
                normalizeExtractedPath(emojiMatch.groupValues[1])?.let { found.add(it) }
                continue
            }

            val slashMatch = SLASH_PATH_REGEX.matchEntire(line)
            if (slashMatch != null) {
                val candidate = slashMatch.groupValues[1]
                if (!MEDIA_EXT_REGEX.matches(candidate) && candidate.length <= 120) {
                    normalizeExtractedPath(candidate)?.let { found.add(it) }
                }
                continue
            }

            // Clean standalone short folder label (e.g. "filmler", "Eğitim Videoları")
            if (found.isEmpty() && lines.size == 1 && isCleanStandaloneFolderLabel(line)) {
                normalizeExtractedPath(line)?.let { found.add(it) }
            }
        }
        return found.toList()
    }

    private fun isCleanStandaloneFolderLabel(line: String): Boolean {
        if (line.length !in 1..48) return false
        if (line.lowercase() in IGNORED_LABELS) return false
        if (MEDIA_EXT_REGEX.matches(line)) return false
        if (line.any { it in setOf('.', '?', '!', ',', ';', '=', '@', '#', '\n', '\r') }) return false
        val words = line.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 3) return false
        return line.any { it.isLetterOrDigit() }
    }

    private fun normalizeExtractedPath(rawPath: String): String? {
        val cleaned = rawPath.trim()
            .trimStart('#')
            .replace('\\', '/')
            .trim('/')
        if (cleaned.isBlank() || cleaned.lowercase() in IGNORED_LABELS) return null
        val norm = TelegramVfsIndexSerializer.normalizeFolderPath("/$cleaned")
        return if (norm == "/") null else norm
    }

    private fun extractDisplayTitleFromCaption(rawCaption: String): String? {
        if (rawCaption.isBlank()) return null
        val candidateLines = rawCaption.lines()
            .map { it.trim() }
            .filter { line ->
                line.isNotBlank() &&
                    line.lowercase() !in IGNORED_LABELS &&
                    PROTOCOL_PREFIXES.none { line.startsWith(it) } &&
                    !DIRECTIVE_REGEX.matches(line) &&
                    !EMOJI_FOLDER_REGEX.matches(line) &&
                    !SLASH_PATH_REGEX.matches(line)
            }
            .map { line ->
                HASHTAG_REGEX.replace(line, "").trim()
            }
            .filter { it.isNotBlank() }

        return candidateLines.firstOrNull()?.take(120)
    }

    private fun resolveTdFileSize(tdFile: TdApi.File): Long {
        return tdFile.size.takeIf { it > 0L }
            ?: tdFile.expectedSize.takeIf { it > 0L }
            ?: 0L
    }

    private fun extensionForMime(mime: String, fallback: String): String {
        val lower = mime.lowercase()
        return when {
            lower == "video/x-matroska" -> "mkv"
            lower == "video/mp4" -> "mp4"
            lower == "video/webm" -> "webm"
            lower == "video/quicktime" -> "mov"
            lower == "video/mp2t" -> "ts"
            lower == "audio/mpeg" -> "mp3"
            lower == "audio/mp4" || lower == "audio/aac" -> "m4a"
            lower == "audio/flac" -> "flac"
            lower == "audio/ogg" || lower == "audio/opus" -> "ogg"
            lower == "application/pdf" -> "pdf"
            lower == "application/zip" -> "zip"
            lower == "image/jpeg" -> "jpg"
            lower == "image/png" -> "png"
            else -> fallback
        }
    }

    private fun ensureExtension(baseName: String, ext: String): String {
        val clean = baseName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.contains('.') && clean.substringAfterLast('.').length in 2..5) {
            return clean
        }
        return "$clean.$ext"
    }
}
