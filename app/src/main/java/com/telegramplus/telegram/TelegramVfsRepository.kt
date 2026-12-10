package com.telegramplus.telegram

import android.content.Context
import android.util.Base64
import com.telegramplus.data.local.SettingsStore
import com.telegramplus.data.local.TelegramVfsChunkEntity
import com.telegramplus.data.local.TelegramVfsDao
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.engine.TechLogStore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@JsonClass(generateAdapter = true)
data class VfsIndexJsonRoot(
    val version: Int = 2,
    val channelId: Long = 0L,
    val updatedAt: Long = 0L,
    val files: List<VfsIndexJsonFile> = emptyList()
)

@JsonClass(generateAdapter = true)
data class VfsIndexJsonFile(
    val fileId: String = "",
    val fileName: String = "Dosya",
    val totalSize: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val folderPath: String = "/",
    val parentFolderId: String = "root",
    val channelId: Long = 0L,
    val isChunked: Boolean = false,
    val chunkSize: Long = 0L,
    val isFolder: Boolean = false,
    val isStarred: Boolean = false,
    val isDeleted: Boolean = false,
    val firstMessageId: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val chunks: List<VfsIndexJsonChunk> = emptyList()
)

@JsonClass(generateAdapter = true)
data class VfsIndexJsonChunk(
    val partIndex: Int = 0,
    val messageId: Int = 0,
    val tdMessageId: Long = 0L,
    val tdFileId: Int = 0,
    val telegramFileId: String = "",
    val accessHash: Long = 0L,
    val fileReferenceBase64: String = "",
    val dcId: Int = 2,
    val partSize: Long = 0L
)

data class VfsIndexSnapshot(
    val channelId: Long,
    val files: List<TelegramVfsFileEntity>,
    val chunks: List<TelegramVfsChunkEntity>
)

object TelegramVfsIndexSerializer {

    private val moshi: Moshi by lazy { Moshi.Builder().build() }
    private val adapter by lazy { moshi.adapter(VfsIndexJsonRoot::class.java) }

    fun serializeGzip(
        channelId: Long,
        files: List<TelegramVfsFileEntity>,
        chunks: List<TelegramVfsChunkEntity>
    ): ByteArray {
        val chunksByFile = chunks.groupBy { it.fileId }
        val root = VfsIndexJsonRoot(
            version = 2,
            channelId = channelId,
            updatedAt = System.currentTimeMillis(),
            files = files.map { f ->
                VfsIndexJsonFile(
                    fileId = f.fileId,
                    fileName = f.fileName,
                    totalSize = f.totalSize,
                    mimeType = f.mimeType,
                    folderPath = f.folderPath,
                    parentFolderId = f.parentFolderId,
                    channelId = f.channelId,
                    isChunked = f.isChunked,
                    chunkSize = f.chunkSize,
                    isFolder = f.isFolder,
                    isStarred = f.isStarred,
                    isDeleted = f.isDeleted,
                    firstMessageId = f.firstMessageId,
                    createdAt = f.createdAt,
                    updatedAt = f.updatedAt,
                    chunks = chunksByFile[f.fileId].orEmpty()
                        .sortedBy { it.partIndex }
                        .map { c ->
                            VfsIndexJsonChunk(
                                partIndex = c.partIndex,
                                messageId = c.messageId,
                                tdMessageId = c.tdMessageId,
                                tdFileId = c.tdFileId,
                                telegramFileId = c.telegramFileId,
                                accessHash = c.accessHash,
                                fileReferenceBase64 = c.fileReferenceBase64,
                                dcId = c.dcId,
                                partSize = c.partSize
                            )
                        }
                )
            }
        )

        val rawJson = adapter.toJson(root).toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(rawJson) }
        return baos.toByteArray()
    }

    fun deserializeGzip(gzipBytes: ByteArray): VfsIndexSnapshot {
        val rawJson = GZIPInputStream(ByteArrayInputStream(gzipBytes)).use { it.readBytes() }
        val root = adapter.fromJson(String(rawJson, Charsets.UTF_8)) ?: VfsIndexJsonRoot()
        val defaultChannelId = root.channelId

        val filesById = LinkedHashMap<String, TelegramVfsFileEntity>()
        val chunksByKey = LinkedHashMap<Pair<String, Int>, TelegramVfsChunkEntity>()

        for (fObj in root.files) {
            val fileId = fObj.fileId.takeIf { it.isNotBlank() } ?: continue
            val cleanName = fObj.fileName.ifBlank { "Dosya" }
            if (cleanName == TelegriveProtocol.INDEX_FILE_NAME) continue
            val chId = if (fObj.channelId != 0L) fObj.channelId else defaultChannelId
            val now = System.currentTimeMillis()
            val normalizedSize = if (fObj.isFolder) 0L else fObj.totalSize.coerceAtLeast(0L)
            val entity = TelegramVfsFileEntity(
                fileId = fileId,
                fileName = cleanName,
                totalSize = normalizedSize,
                mimeType = fObj.mimeType.ifBlank { "application/octet-stream" },
                folderPath = normalizeFolderPath(fObj.folderPath),
                parentFolderId = fObj.parentFolderId.ifBlank { "root" },
                channelId = chId,
                isChunked = fObj.isChunked,
                chunkSize = if (fObj.isFolder) 0L else fObj.chunkSize.coerceAtLeast(0L),
                isFolder = fObj.isFolder,
                isStarred = fObj.isStarred,
                isDeleted = fObj.isDeleted,
                firstMessageId = fObj.firstMessageId,
                createdAt = if (fObj.createdAt > 0L) fObj.createdAt else now,
                updatedAt = if (fObj.updatedAt > 0L) fObj.updatedAt else now
            )
            val prev = filesById[fileId]
            if (prev == null || entity.updatedAt >= prev.updatedAt) {
                filesById[fileId] = entity
            }

            fObj.chunks.forEachIndexed { idx, cObj ->
                val partIndex = if (cObj.partIndex >= 0) cObj.partIndex else idx
                chunksByKey[fileId to partIndex] = TelegramVfsChunkEntity(
                    fileId = fileId,
                    partIndex = partIndex,
                    messageId = cObj.messageId,
                    tdMessageId = if (cObj.tdMessageId != 0L) cObj.tdMessageId else cObj.messageId.toLong(),
                    tdFileId = cObj.tdFileId,
                    telegramFileId = cObj.telegramFileId,
                    accessHash = cObj.accessHash,
                    fileReferenceBase64 = cObj.fileReferenceBase64,
                    dcId = if (cObj.dcId > 0) cObj.dcId else 2,
                    partSize = cObj.partSize.coerceAtLeast(0L)
                )
            }
        }
        return VfsIndexSnapshot(
            channelId = defaultChannelId,
            files = filesById.values.toList(),
            chunks = chunksByKey.values.sortedWith(compareBy({ it.fileId }, { it.partIndex }))
        )
    }

    fun normalizeFolderPath(raw: String): String {
        val trimmed = raw.trim().replace('\\', '/')
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val cleaned = "/" + trimmed.split('/').filter { it.isNotBlank() && it != "." && it != ".." }.joinToString("/")
        return if (cleaned.isEmpty()) "/" else cleaned
    }

    fun childFolderPath(parentPath: String, folderName: String): String {
        val normParent = normalizeFolderPath(parentPath)
        val cleanName = folderName.trim().replace("/", "_")
        return if (normParent == "/") "/$cleanName" else "$normParent/$cleanName"
    }
}

object TelegriveQuotaCalculator {
    fun computeActiveStoredBytes(files: List<TelegramVfsFileEntity>): Long {
        return files
            .asSequence()
            .filter {
                !it.isFolder &&
                    !it.isDeleted &&
                    it.totalSize > 0L &&
                    it.fileId.isNotBlank() &&
                    it.fileName != TelegriveProtocol.INDEX_FILE_NAME
            }
            .distinctBy { it.fileId }
            .sumOf { it.totalSize }
    }
}

class TelegramVfsRepository(
    private val context: Context,
    private val vfsDao: TelegramVfsDao,
    private val settingsStore: SettingsStore,
    private val logStore: TechLogStore
) {
    companion object {
        const val VFS_INDEX_FILENAME = TelegriveProtocol.INDEX_FILE_NAME
    }

    private val syncMutex = Mutex()
    private val indexPushMutex = Mutex()

    @Volatile
    var onIndexChanged: (() -> Unit)? = null

    private fun notifyIndexChanged() {
        onIndexChanged?.invoke()
    }

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    fun observeFolder(folderPath: String, isTrash: Boolean): Flow<List<TelegramVfsFileEntity>> {
        return vfsDao.observeByFolder(
            folderPath = TelegramVfsIndexSerializer.normalizeFolderPath(folderPath),
            isDeleted = isTrash
        )
    }

    fun observeAllByTrash(isTrash: Boolean): Flow<List<TelegramVfsFileEntity>> {
        return vfsDao.observeAllByDeleted(isDeleted = isTrash)
    }

    fun observeTotalStoredBytes(): Flow<Long> = vfsDao.observeTotalStoredBytes()

    suspend fun searchActive(query: String): List<TelegramVfsFileEntity> {
        return vfsDao.searchActive(query.trim())
    }

    suspend fun listSubfolders(folderPath: String): List<TelegramVfsFileEntity> {
        return vfsDao.listSubfolders(TelegramVfsIndexSerializer.normalizeFolderPath(folderPath))
    }

    suspend fun listFolderEntries(folderPath: String): List<TelegramVfsFileEntity> {
        return vfsDao.listFolderEntries(TelegramVfsIndexSerializer.normalizeFolderPath(folderPath))
    }

    suspend fun getAllFolders(): List<TelegramVfsFileEntity> {
        return vfsDao.getAllFolders()
    }

    suspend fun getFileWithChunks(fileId: String): Pair<TelegramVfsFileEntity, List<TelegramVfsChunkEntity>>? {
        val file = vfsDao.getFileById(fileId) ?: return null
        val chunks = vfsDao.getChunksForFile(fileId)
        return file to chunks
    }

    suspend fun getByFileId(fileId: String): TelegramVfsFileEntity? {
        return vfsDao.getFileById(fileId)
    }

    suspend fun updateChunkTdFileId(rowId: Long, tdFileId: Int) {
        if (rowId > 0L && tdFileId > 0) {
            vfsDao.updateChunkTdFileId(rowId, tdFileId)
        }
    }

    suspend fun resolveFolderIdByPath(folderPath: String): String {
        val norm = TelegramVfsIndexSerializer.normalizeFolderPath(folderPath)
        if (norm == "/") return "root"
        val folders = vfsDao.getAllFolders()
        return folders.firstOrNull {
            TelegramVfsIndexSerializer.childFolderPath(it.folderPath, it.fileName) == norm
        }?.fileId ?: "root"
    }

    suspend fun resolveFolderNameById(folderId: String): String? {
        if (folderId.isBlank() || folderId == "root") return null
        return vfsDao.getFileById(folderId)?.fileName
    }

    suspend fun saveCompletedFile(
        file: TelegramVfsFileEntity,
        chunks: List<TelegramVfsChunkEntity>,
        syncToCloud: Boolean = true
    ) {
        val sanitizedTotalSize = when {
            file.isFolder -> 0L
            file.totalSize > 0L -> file.totalSize
            else -> chunks.distinctBy { it.partIndex }.sumOf { it.partSize.coerceAtLeast(0L) }
        }
        val deduplicatedChunks = chunks.distinctBy { it.partIndex }.sortedBy { it.partIndex }
        vfsDao.saveFileWithChunks(file.copy(totalSize = sanitizedTotalSize), deduplicatedChunks)
        notifyIndexChanged()
        if (syncToCloud && TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
                .onFailure { err ->
                    logStore.add("TDLIB", "tgindex2 yedekleme uyarısı: ${err.message}")
                }
        }
    }

    suspend fun createFolder(parentPath: String, name: String): TelegramVfsFileEntity {
        val normParent = TelegramVfsIndexSerializer.normalizeFolderPath(parentPath)
        val cleanName = name.trim().replace("/", "_").ifBlank { "Yeni Klasör" }
        val now = System.currentTimeMillis()
        val folderUuid = UUID.randomUUID().toString()
        val parentFolderId = resolveFolderIdByPath(normParent)
        val parentName = resolveFolderNameById(parentFolderId)

        var channelId = settingsStore.current().telegramChannelId
        var msgId = 0L

        if (TdLibManager.isReady()) {
            val channelInfo = TdLibManager.ensureTelegriveChannel()
            channelId = channelInfo.channelId
            val formatted = TelegriveProtocol.buildFolderFormattedText(
                folderId = folderUuid,
                folderName = cleanName,
                parentFolderId = parentFolderId,
                parentFolderName = parentName,
                addedMs = now,
                changedMs = now,
                isStarred = false,
                isDeleted = false
            )
            val sent = TdLibManager.sendTextMessageAndWait(channelId, formatted)
            msgId = sent.id
        }

        val folder = TelegramVfsFileEntity(
            fileId = folderUuid,
            fileName = cleanName,
            totalSize = 0L,
            mimeType = "inode/directory",
            folderPath = normParent,
            parentFolderId = parentFolderId,
            channelId = channelId,
            isChunked = false,
            chunkSize = 0L,
            isFolder = true,
            isStarred = false,
            isDeleted = false,
            firstMessageId = msgId,
            createdAt = now,
            updatedAt = now
        )
        vfsDao.upsertFile(folder)
        notifyIndexChanged()
        if (TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
        }
        return folder
    }

    suspend fun renameEntry(fileId: String, newName: String) {
        val clean = newName.trim().ifBlank { return }
        val existing = vfsDao.getFileById(fileId) ?: return
        val now = System.currentTimeMillis()
        vfsDao.renameFile(fileId, clean, now)

        if (existing.isFolder) {
            val oldFullPath = TelegramVfsIndexSerializer.childFolderPath(existing.folderPath, existing.fileName)
            val newFullPath = TelegramVfsIndexSerializer.childFolderPath(existing.folderPath, clean)
            if (oldFullPath != newFullPath) {
                val allFiles = vfsDao.getAllFilesSnapshot()
                val updatedDescendants = allFiles.mapNotNull { entry ->
                    when {
                        entry.folderPath == oldFullPath -> entry.copy(folderPath = newFullPath)
                        entry.folderPath.startsWith("$oldFullPath/") -> {
                            entry.copy(folderPath = newFullPath + entry.folderPath.removePrefix(oldFullPath))
                        }
                        else -> null
                    }
                }
                if (updatedDescendants.isNotEmpty()) {
                    vfsDao.upsertFiles(updatedDescendants)
                }
            }
        }

        val updated = vfsDao.getFileById(fileId) ?: return
        notifyIndexChanged()
        editFirstPartMessageCaptionOnly(updated)
        if (TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
        }
    }

    suspend fun moveToFolder(fileId: String, targetFolderId: String, targetFolderPath: String) {
        val existing = vfsDao.getFileById(fileId) ?: return
        val normPath = TelegramVfsIndexSerializer.normalizeFolderPath(targetFolderPath)
        val normParentId = targetFolderId.ifBlank { "root" }
        vfsDao.moveEntry(fileId, normPath, normParentId, System.currentTimeMillis())

        val updated = vfsDao.getFileById(fileId) ?: return
        notifyIndexChanged()
        editFirstPartMessageCaptionOnly(updated)
        if (TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
        }
    }

    suspend fun toggleStar(fileId: String): Boolean {
        val existing = vfsDao.getFileById(fileId) ?: return false
        val nextStarred = !existing.isStarred
        vfsDao.setStarred(fileId, nextStarred, System.currentTimeMillis())
        val updated = vfsDao.getFileById(fileId) ?: return nextStarred
        notifyIndexChanged()
        editFirstPartMessageCaptionOnly(updated)
        if (TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
        }
        return nextStarred
    }

    suspend fun moveToTrash(fileId: String) {
        vfsDao.setDeleted(fileId, true)
        notifyIndexChanged()
        vfsDao.getFileById(fileId)?.let { updated ->
            editFirstPartMessageCaptionOnly(updated)
        }
        if (TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
        }
    }

    suspend fun restoreFromTrash(fileId: String) {
        vfsDao.setDeleted(fileId, false)
        notifyIndexChanged()
        vfsDao.getFileById(fileId)?.let { updated ->
            editFirstPartMessageCaptionOnly(updated)
        }
        if (TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
        }
    }

    suspend fun deletePermanently(fileId: String) {
        val existing = vfsDao.getFileById(fileId)
        val chunks = vfsDao.getChunksForFile(fileId)
        if (existing != null && TdLibManager.isReady()) {
            val channelId = existing.channelId.takeIf { it != 0L }
                ?: settingsStore.current().telegramChannelId
            if (channelId != 0L) {
                val msgIds = buildList {
                    if (existing.firstMessageId != 0L) add(existing.firstMessageId)
                    chunks.forEach { c ->
                        if (c.tdMessageId != 0L) add(c.tdMessageId)
                    }
                }
                if (msgIds.isNotEmpty()) {
                    runCatching { TdLibManager.deleteMessages(channelId, msgIds) }
                        .onFailure { err ->
                            logStore.add("TDLIB", "Kanal mesajları silinemedi: ${err.message}")
                        }
                }
            }
        }
        vfsDao.deleteFilePermanently(fileId)
        notifyIndexChanged()
        if (TdLibManager.isReady()) {
            runCatching { pushIndexToCloud() }
        }
    }

    /**
     * Edits ONLY the 1st part (`tgfile2` caption or `tgfolder2` text) on Telegram.
     * Never modifies subsequent `tgpart2` chunk messages.
     */
    private suspend fun editFirstPartMessageCaptionOnly(entry: TelegramVfsFileEntity) {
        if (!TdLibManager.isReady()) return
        val channelId = entry.channelId.takeIf { it != 0L }
            ?: settingsStore.current().telegramChannelId
        val targetMsgId = if (entry.firstMessageId != 0L) {
            entry.firstMessageId
        } else {
            vfsDao.getChunksForFile(entry.fileId).firstOrNull { it.partIndex == 0 }?.tdMessageId ?: 0L
        }
        if (channelId == 0L || targetMsgId == 0L) return

        val parentName = resolveFolderNameById(entry.parentFolderId)
        runCatching {
            if (entry.isFolder) {
                val text = TelegriveProtocol.buildFolderFormattedText(
                    folderId = entry.fileId,
                    folderName = entry.fileName,
                    parentFolderId = entry.parentFolderId,
                    parentFolderName = parentName,
                    addedMs = entry.createdAt,
                    changedMs = entry.updatedAt,
                    isStarred = entry.isStarred,
                    isDeleted = entry.isDeleted
                )
                TdLibManager.editMessageText(channelId, targetMsgId, text)
            } else {
                val chunks = vfsDao.getChunksForFile(entry.fileId)
                val totalParts = chunks.size.coerceAtLeast(1)
                val caption = TelegriveProtocol.buildFilePart1FormattedText(
                    fileId = entry.fileId,
                    fileName = entry.fileName,
                    folderId = entry.parentFolderId,
                    folderName = parentName,
                    mimeType = entry.mimeType,
                    totalSize = entry.totalSize,
                    totalParts = totalParts,
                    addedMs = entry.createdAt,
                    changedMs = entry.updatedAt,
                    isStarred = entry.isStarred,
                    isDeleted = entry.isDeleted
                )
                TdLibManager.editMessageCaption(channelId, targetMsgId, caption)
            }
        }.onFailure { err ->
            logStore.add("TDLIB", "1. parça meta verisi güncellenemedi (msg=$targetMsgId): ${err.message}")
        }
    }

    /**
     * Full history sync + tgindex2 reconciliation:
     * 1. Reads pinned `tgdrive2` message & downloads `telegrive-index.json.gz` (`tgindex2`) if present
     *    to preserve user renames/folder assignments/stars.
     * 2. Always paginates the entire "Telegrive" channel history via `TdApi.GetChatHistory`
     *    starting at `fromMessageId = 0` down to the oldest message.
     * 3. Parses all `tgfolder2`, `tgfile2`, `tgpart2` AND native `MessageVideo`, `MessageAudio`,
     *    `MessageDocument`, `MessageAnimation`, `MessageVoiceNote`, `MessagePhoto`, and caption/text
     *    folder hints (`#filmler`, `/filmler`, etc.) into Room while deduplicating by `messageId` and `tdFileId`.
     * 4. Updates total used bytes and pushes refreshed `tgindex2` snapshot when needed.
     */
    suspend fun syncIndexFromCloud(forceChannelRescan: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (!TdLibManager.isReady()) return@withContext 0
        syncMutex.withLock {
            _isSyncing.value = true
            try {
                val channelInfo = TdLibManager.ensureTelegriveChannel(forceRescan = forceChannelRescan)
                val channelId = channelInfo.channelId
                val allMessages = fetchAllChannelMessages(channelId, maxMessages = 50_000)

                val rootRecord = allMessages
                    .firstOrNull { it.id == channelInfo.rootMessageId }
                    ?.let { TelegriveProtocol.parseRecord(TdLibManager.extractFormattedText(it)) as? TelegriveRecord.DriveRoot }
                val targetIndexRef = rootRecord?.indexMessageId?.takeIf { it > 0L }
                    ?: channelInfo.indexMessageId

                var snapshotFiles = emptyList<TelegramVfsFileEntity>()
                var snapshotChunks = emptyList<TelegramVfsChunkEntity>()
                var hasRemoteSnapshot = false

                var indexMsgMatched: TdApi.Message? = if (targetIndexRef > 0L) {
                    allMessages.firstOrNull {
                        it.id == targetIndexRef || (it.id shr 20) == targetIndexRef
                    } ?: runCatching { TdLibManager.getMessage(channelId, targetIndexRef) }.getOrNull()
                } else {
                    null
                }

                if (indexMsgMatched == null) {
                    indexMsgMatched = allMessages.asReversed().firstOrNull { msg ->
                        val doc = (msg.content as? TdApi.MessageDocument)?.document
                        val formatted = TdLibManager.extractFormattedText(msg)
                        doc?.fileName.equals(VFS_INDEX_FILENAME, ignoreCase = true) ||
                            TelegriveProtocol.parseRecord(formatted) is TelegriveRecord.IndexBackup ||
                            TelegriveProtocol.containsIndexSignature(formatted?.text, doc?.fileName)
                    }
                }

                val resolvedIndexMsgId = indexMsgMatched?.id ?: targetIndexRef
                if (indexMsgMatched != null) {
                    val docFile = TdLibManager.extractMediaFile(indexMsgMatched)
                    if (docFile != null) {
                        val downloaded = runCatching {
                            TdLibManager.downloadWholeFile(docFile.id, priority = 32)
                        }.getOrNull()
                        val localPath = downloaded?.local?.path
                        if (!localPath.isNullOrBlank() && File(localPath).exists()) {
                            val gzBytes = File(localPath).readBytes()
                            val snapshot = runCatching {
                                TelegramVfsIndexSerializer.deserializeGzip(gzBytes)
                            }.getOrNull()
                            if (snapshot != null) {
                                snapshotFiles = snapshot.files.map {
                                    it.copy(channelId = channelId)
                                }
                                snapshotChunks = snapshot.chunks
                                hasRemoteSnapshot = true
                                logStore.add(
                                    "TDLIB",
                                    "${channelInfo.channelTitle} tgindex2 yedeği okundu (${snapshotFiles.size} ön kayıt), tam kanal geçmişiyle birleştiriliyor."
                                )
                            }
                        }
                    }
                    if (resolvedIndexMsgId != 0L && resolvedIndexMsgId != channelInfo.indexMessageId) {
                        settingsStore.setTelegramChannelInfo(
                            channelId = channelId,
                            rootMessageId = channelInfo.rootMessageId,
                            indexMessageId = resolvedIndexMsgId,
                            channelTitle = channelInfo.channelTitle
                        )
                    }
                }

                val existingRoomFiles = vfsDao.getAllFilesSnapshot()
                val existingRoomChunks = vfsDao.getAllChunksSnapshot()

                // Isolate Room seed to the currently active channel so a switch from an empty channel never pollutes TG+TV
                val sameChannelRoomFiles = existingRoomFiles.filter { it.channelId == channelId }
                val sameChannelFileIds = sameChannelRoomFiles.mapTo(HashSet()) { it.fileId }
                val sameChannelRoomChunks = existingRoomChunks.filter { it.fileId in sameChannelFileIds }

                // On manual channel rescan with remote data available, trust cloud snapshot + live messages first
                val roomFilesToMerge = if (forceChannelRescan && (hasRemoteSnapshot || allMessages.isNotEmpty())) {
                    emptyList()
                } else {
                    sameChannelRoomFiles
                }
                val roomChunksToMerge = if (forceChannelRescan && (hasRemoteSnapshot || allMessages.isNotEmpty())) {
                    emptyList()
                } else {
                    sameChannelRoomChunks
                }

                // Merge existing Room state and tgindex2 backup (keeping most recent metadata per fileId)
                val mergedSeedFiles = (roomFilesToMerge + snapshotFiles)
                    .filter { it.fileId.isNotBlank() && it.fileName != VFS_INDEX_FILENAME }
                    .groupBy { it.fileId }
                    .values
                    .mapNotNull { versions -> versions.maxByOrNull { it.updatedAt } }

                val mergedSeedChunks = (roomChunksToMerge + snapshotChunks)
                    .distinctBy { it.fileId to it.partIndex }

                val reconciled = TelegriveHistoryParser.reconcileChannelMessages(
                    channelId = channelId,
                    messages = allMessages,
                    seedFiles = mergedSeedFiles,
                    seedChunks = mergedSeedChunks
                )

                vfsDao.replaceEntireVfs(reconciled.files, reconciled.chunks)
                notifyIndexChanged()

                val mediaMessagesCount = allMessages.count { TdLibManager.extractMediaFile(it) != null }
                logStore.add(
                    "TDLIB",
                    "${channelInfo.channelTitle} geçmiş taraması tamamlandı: ${allMessages.size} mesaj ($mediaMessagesCount medya), " +
                        "${reconciled.activeItemCount} aktif öğe, toplam ${reconciled.totalStoredBytes} B"
                )

                val changedSinceSeed = reconciled.files.size != sameChannelRoomFiles.size ||
                    reconciled.totalStoredBytes != TelegriveQuotaCalculator.computeActiveStoredBytes(sameChannelRoomFiles)
                if (reconciled.files.isNotEmpty() && (!hasRemoteSnapshot || resolvedIndexMsgId == 0L || changedSinceSeed)) {
                    runCatching { pushIndexToCloud(channelInfo) }
                }

                reconciled.activeItemCount
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private suspend fun fetchAllChannelMessages(channelId: Long, maxMessages: Int): List<TdApi.Message> {
        val collected = LinkedHashMap<Long, TdApi.Message>()
        TdLibManager.openChat(channelId)
        try {
            val chat = TdLibManager.getChat(channelId)
            val chatLastMsgId = chat?.lastMessage?.id ?: 0L
            chat?.lastMessage?.let { collected[it.id] = it }

            var fromMsgId = 0L
            var warmupRetries = 0
            while (collected.size < maxMessages) {
                val batch = runCatching {
                    TdLibManager.getChatHistoryBatch(channelId, fromMessageId = fromMsgId, limit = 100)
                }.getOrDefault(emptyList())

                if (batch.isEmpty()) {
                    if (fromMsgId == 0L && warmupRetries < 2) {
                        warmupRetries++
                        delay(350L)
                        continue
                    }
                    if (fromMsgId == 0L && chatLastMsgId != 0L) {
                        fromMsgId = chatLastMsgId
                        continue
                    }
                    break
                }

                var addedAny = false
                for (msg in batch) {
                    if (collected.put(msg.id, msg) == null) {
                        addedAny = true
                    }
                }

                val oldestId = batch.minOf { it.id }
                if (oldestId == fromMsgId || (!addedAny && fromMsgId != 0L)) {
                    break
                }
                fromMsgId = oldestId
            }
        } finally {
            TdLibManager.closeChat(channelId)
        }
        return collected.values.sortedBy { it.id }
    }

    suspend fun pushIndexToCloud(channelInfoOverride: TelegriveChannelInfo? = null) = withContext(Dispatchers.IO) {
        if (!TdLibManager.isReady()) return@withContext
        indexPushMutex.withLock {
            val info = channelInfoOverride ?: TdLibManager.ensureTelegriveChannel()
            val files = vfsDao.getAllFilesSnapshot()
            val chunks = vfsDao.getAllChunksSnapshot()
            val gzBytes = TelegramVfsIndexSerializer.serializeGzip(info.channelId, files, chunks)

            val indexDir = File(context.cacheDir, "tg_index").apply { mkdirs() }
            val indexFile = File(indexDir, VFS_INDEX_FILENAME)
            try {
                indexFile.writeBytes(gzBytes)
                val now = System.currentTimeMillis()
                val caption = TelegriveProtocol.buildIndexFormattedText(
                    itemsCount = files.size,
                    updatedMs = now
                )
                val sentIndexMsg = TdLibManager.sendDocumentAndWaitUpload(
                    chatId = info.channelId,
                    localFilePath = indexFile.absolutePath,
                    caption = caption
                )
                val prevIndexMsgId = settingsStore.current().telegramIndexMessageId
                val updatedRootText = TelegriveProtocol.buildDriveRootFormattedText(
                    driveUuid = info.driveUuid,
                    indexMessageId = sentIndexMsg.id,
                    addedMs = now
                )
                TdLibManager.editMessageText(info.channelId, info.rootMessageId, updatedRootText)
                settingsStore.setTelegramChannelInfo(
                    channelId = info.channelId,
                    rootMessageId = info.rootMessageId,
                    indexMessageId = sentIndexMsg.id,
                    channelTitle = info.channelTitle
                )
                if (prevIndexMsgId != 0L && prevIndexMsgId != sentIndexMsg.id && prevIndexMsgId != info.rootMessageId) {
                    runCatching { TdLibManager.deleteMessages(info.channelId, listOf(prevIndexMsgId)) }
                }
                logStore.add(
                    "TDLIB",
                    "tgindex2 yedeklendi (${files.size} öğe, ${gzBytes.size} B, msg=${sentIndexMsg.id})"
                )
            } finally {
                runCatching { indexFile.delete() }
            }
        }
    }

    fun decodeFileReference(base64: String): ByteArray {
        return runCatching { Base64.decode(base64, Base64.NO_WRAP) }.getOrDefault(ByteArray(0))
    }
}
