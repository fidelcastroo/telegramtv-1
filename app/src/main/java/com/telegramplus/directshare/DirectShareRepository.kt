package com.telegramplus.directshare

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.provider.OpenableColumns
import com.telegramplus.data.local.OfflineVaultManager
import com.telegramplus.data.local.TelegramVfsChunkEntity
import com.telegramplus.data.local.TelegramVfsDao
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.VaultCipherHelper
import com.telegramplus.engine.TechLogStore
import com.telegramplus.telegram.TdLibManager
import com.telegramplus.telegram.TelegramVfsIndexSerializer
import com.telegramplus.telegram.TelegramVfsRepository
import com.telegramplus.telegram.TelegriveProtocol
import com.telegramplus.util.MimeTypeResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class DirectShareRepository(
    private val context: Context,
    private val logStore: TechLogStore,
    private val vfsDao: TelegramVfsDao,
    val vfsRepository: TelegramVfsRepository,
    private val offlineVaultManager: OfflineVaultManager
) {
    val store = DirectShareLocalStore(context)
    val apiClient = GitHubReleaseApiClient()

    val persistedState: StateFlow<DirectSharePersistedState> = store.state

    @Volatile
    var onCloudFilesMutated: (() -> Unit)? = null

    fun cancelActiveUpload() {
        apiClient.cancelActiveUpload()
    }

    fun isUploadCancelled(): Boolean = apiClient.isUploadCancelled()

    suspend fun saveDraftCredentials(token: String, repoName: String): DirectSharePersistedState {
        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val updated = store.updateLocal { current ->
            current.copy(
                githubToken = token.trim(),
                repoName = cleanRepo
            )
        }
        store.syncToCloudIfSignedIn(updated)
        return updated
    }

    suspend fun syncFromCloudAndCheckExpiry(): Result<Unit> = withContext(Dispatchers.IO) {
        val pullResult = store.pullFromCloudIfSignedIn(vfsDao)
        val state = store.readSnapshot()
        if (!state.isRepoPrivate && DirectShareUtils.isExpired(state.lastShareAtMs)) {
            if (state.githubToken.isNotBlank() && state.githubOwner.isNotBlank()) {
                val lockResult = makeRepositoryPrivateNow()
                if (lockResult.isFailure) {
                    return@withContext lockResult
                }
            } else {
                store.updateLocal { it.copy(isRepoPrivate = true, activeLink = null) }
            }
        }
        pullResult.map { }
    }

    suspend fun prepareRepository(
        tokenInput: String,
        repoNameInput: String
    ): Result<DirectSharePersistedState> = withContext(Dispatchers.IO) {
        val cleanToken = tokenInput.trim()
        val cleanRepo = repoNameInput.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        if (cleanToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Lütfen GitHub Token (ghp_...) girin."))
        }
        try {
            val owner = apiClient.fetchAuthenticatedUsername(cleanToken)
            val isPrivate = apiClient.ensurePrivateRepoExists(
                token = cleanToken,
                owner = owner,
                repoName = cleanRepo
            )
            apiClient.installOrUpdateAutoExpireWorkflow(
                token = cleanToken,
                owner = owner,
                repoName = cleanRepo
            )

            val updated = store.updateLocal { current ->
                current.copy(
                    githubToken = cleanToken,
                    githubOwner = owner,
                    repoName = cleanRepo,
                    isRepoPrivate = isPrivate
                )
            }
            store.syncToCloudIfSignedIn(updated)
            logStore.add("DIRECT_SHARE", "GitHub deposu hazırlandı: $owner/$cleanRepo (auto-expire.yml yüklendi)")
            Result.success(updated)
        } catch (e: Exception) {
            logStore.add("DIRECT_SHARE", "Depo hazırlama hatası: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Uploads a local Android file directly via streaming to GitHub Releases AND inserts the file
     * into the user's TG TV+ Main Folder (Room `telegram_vfs_files` + Firestore `users/{uid}/files/{fileId}`).
     */
    suspend fun uploadLocalFileToCloudAndLink(
        fileUri: Uri,
        targetFolderPath: String,
        targetParentFolderId: String,
        tokenInput: String,
        repoNameInput: String,
        onProgress: (DirectShareUploadProgress) -> Unit
    ): Result<CloudFileDirectLinkMeta> = withContext(Dispatchers.IO) {
        val snapshot = store.readSnapshot()
        val cleanToken = tokenInput.trim().ifBlank { snapshot.githubToken.trim() }
        val cleanRepo = repoNameInput.trim().ifBlank { snapshot.repoName.ifBlank { DEFAULT_DIRECT_SHARE_REPO } }

        if (cleanToken.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Önce GitHub Direkt Link Ayarları kartından Token girip depoyu hazırlayın.")
            )
        }

        val (rawFileName, expectedSize, resolvedMime) = resolveUriMetadata(fileUri)
        val safeFileName = DirectShareUtils.sanitizeFileNameForGithub(rawFileName)

        val tempFile = File(context.cacheDir, "tgtv_upload_${System.currentTimeMillis()}_$safeFileName")
        context.contentResolver.openInputStream(fileUri)?.let { rawInput ->
            BufferedInputStream(rawInput, 262_144).use { input ->
                BufferedOutputStream(tempFile.outputStream(), 262_144).use { output ->
                    val buf = ByteArray(262_144)
                    var copied = 0L
                    var lastCopyPct = -1
                    while (true) {
                        if (isUploadCancelled()) {
                            throw CancellationException("Yükleme kullanıcı tarafından iptal edildi.")
                        }
                        val n = input.read(buf)
                        if (n == -1) break
                        if (n > 0) {
                            output.write(buf, 0, n)
                            copied += n
                            if (expectedSize > 0L) {
                                val pct = ((copied * 100L) / expectedSize).toInt().coerceIn(0, 100)
                                if (pct != lastCopyPct) {
                                    lastCopyPct = pct
                                    onProgress(
                                        DirectShareUploadProgress(
                                            fileId = "",
                                            fileName = rawFileName,
                                            safeFileName = safeFileName,
                                            bytesSent = copied,
                                            totalBytes = expectedSize,
                                            percent = pct,
                                            stageLabel = "Dosya hazırlanıyor... %$pct"
                                        )
                                    )
                                }
                            }
                        }
                    }
                    output.flush()
                }
            }
        } ?: throw IOException("Seçilen dosya akışı okunamadı (openInputStream null döndürdü).")

        require(tempFile.exists() && tempFile.length() > 0L) {
            "Önbellek dosyası oluşturulamadı veya boş (0 byte): ${tempFile.name}"
        }
        val actualFileSize = tempFile.length()

        if (actualFileSize > 2_147_483_648L) {
            runCatching { tempFile.delete() }
            return@withContext Result.failure(
                IllegalArgumentException("GitHub Releases tek dosya sınırı 2 GB'dır ($actualFileSize byte).")
            )
        }

        val normFolderPath = TelegramVfsIndexSerializer.normalizeFolderPath(targetFolderPath)
        val normParentId = targetParentFolderId.ifBlank { "root" }

        var createdRelease: GitHubCreatedRelease? = null
        var flippedPublicDuringThisUpload = false
        var detectedOwner = snapshot.githubOwner.trim()

        try {
            runWithUploadWakeLock {
                try {
                    onProgress(
                        DirectShareUploadProgress(
                            fileId = "",
                            fileName = rawFileName,
                            safeFileName = safeFileName,
                            bytesSent = 0L,
                            totalBytes = actualFileSize.coerceAtLeast(0L),
                            percent = 0,
                            stageLabel = "GitHub hesabı ve depo doğrulanıyor..."
                        )
                    )

                    if (detectedOwner.isBlank()) {
                        detectedOwner = apiClient.fetchAuthenticatedUsername(cleanToken)
                        apiClient.ensurePrivateRepoExists(cleanToken, detectedOwner, cleanRepo)
                    }

                    // 1. Switch repo to Public and verify via GET /repos/{owner}/{repo}
                    apiClient.setRepoVisibility(
                        token = cleanToken,
                        owner = detectedOwner,
                        repoName = cleanRepo,
                        isPrivate = false
                    )
                    flippedPublicDuringThisUpload = true

                    // 2. Create release (with 3-attempt 404/422 retry)
                    val nowMs = System.currentTimeMillis()
                    val tagName = "dl-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(nowMs))
                    onProgress(
                        DirectShareUploadProgress(
                            fileId = "",
                            fileName = rawFileName,
                            safeFileName = safeFileName,
                            bytesSent = 0L,
                            totalBytes = actualFileSize.coerceAtLeast(0L),
                            percent = 1,
                            stageLabel = "Release oluşturuluyor ($tagName)..."
                        )
                    )
                    val release = apiClient.createRelease(
                        token = cleanToken,
                        owner = detectedOwner,
                        repoName = cleanRepo,
                        tagName = tagName,
                        releaseName = rawFileName
                    )
                    createdRelease = release

                    // 3. Stream upload directly from tempFile
                    val lastUploadPct = AtomicInteger(-1)
                    val uploaded = apiClient.uploadReleaseAssetFromFile(
                        token = cleanToken,
                        owner = detectedOwner,
                        repoName = cleanRepo,
                        releaseId = release.releaseId,
                        safeFileName = safeFileName,
                        file = tempFile,
                        onProgress = { sent, total ->
                            val resolvedTotal = if (total > 0L) total else actualFileSize.coerceAtLeast(sent)
                            val pct = if (resolvedTotal > 0L) {
                                ((sent * 100L) / resolvedTotal).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            if (lastUploadPct.getAndSet(pct) != pct) {
                                onProgress(
                                    DirectShareUploadProgress(
                                        fileId = "",
                                        fileName = rawFileName,
                                        safeFileName = safeFileName,
                                        bytesSent = sent,
                                        totalBytes = resolvedTotal,
                                        percent = pct,
                                        stageLabel = "Doğrudan akışla yükleniyor... %$pct"
                                    )
                                )
                            }
                        }
                    )

                    val shareTimestamp = System.currentTimeMillis()
                    val expiresAt = shareTimestamp + DIRECT_SHARE_EXPIRY_MILLIS
                    val finalSize = uploaded.sizeBytes.takeIf { it > 0L } ?: actualFileSize.coerceAtLeast(0L)
                    val vfsFileId = "gh_${release.releaseId}"

                    // 4. Insert directly into TG TV+ Main Folder (Room VFS) so it sits beside Telegram files
                    val vfsEntity = TelegramVfsFileEntity(
                        fileId = vfsFileId,
                        fileName = rawFileName,
                        totalSize = finalSize,
                        mimeType = resolvedMime,
                        folderPath = normFolderPath,
                        parentFolderId = normParentId,
                        channelId = 0L,
                        isChunked = false,
                        chunkSize = 0L,
                        isFolder = false,
                        isStarred = false,
                        isDeleted = false,
                        firstMessageId = 0L,
                        createdAt = shareTimestamp,
                        updatedAt = shareTimestamp
                    )
                    vfsDao.upsertFile(vfsEntity)
                    onCloudFilesMutated?.invoke()

                    val fileMeta = CloudFileDirectLinkMeta(
                        fileId = vfsFileId,
                        fileName = rawFileName,
                        safeFileName = uploaded.name,
                        mimeType = resolvedMime,
                        folderPath = normFolderPath,
                        parentFolderId = normParentId,
                        totalSize = finalSize,
                        sourceType = SOURCE_GITHUB_DIRECT,
                        directUrl = uploaded.downloadUrl,
                        releaseId = release.releaseId,
                        tagName = release.tagName,
                        directCreatedAtMs = shareTimestamp,
                        directExpiresAtMs = expiresAt,
                        updatedAtMs = shareTimestamp
                    )

                    val activeLink = DirectShareActiveLink(
                        releaseId = release.releaseId,
                        tagName = release.tagName,
                        fileName = rawFileName,
                        safeFileName = uploaded.name,
                        fileSizeBytes = finalSize,
                        downloadUrl = uploaded.downloadUrl,
                        createdAtMs = shareTimestamp,
                        expiresAtMs = expiresAt
                    )
                    val historyItem = DirectShareHistoryItem(
                        releaseId = activeLink.releaseId,
                        tagName = activeLink.tagName,
                        fileName = activeLink.fileName,
                        safeFileName = activeLink.safeFileName,
                        fileSizeBytes = activeLink.fileSizeBytes,
                        downloadUrl = activeLink.downloadUrl,
                        createdAtMs = activeLink.createdAtMs
                    )

                    val updated = store.updateLocal { current ->
                        val nextHistory = (listOf(historyItem) + current.history)
                            .distinctBy { it.releaseId }
                            .take(50)
                        val nextMap = current.fileLinksByFileId.toMutableMap().apply {
                            put(vfsFileId, fileMeta)
                        }
                        current.copy(
                            githubToken = cleanToken,
                            githubOwner = detectedOwner,
                            repoName = cleanRepo,
                            isRepoPrivate = false,
                            lastShareAtMs = shareTimestamp,
                            activeLink = activeLink,
                            history = nextHistory,
                            fileLinksByFileId = nextMap
                        )
                    }
                    store.saveCloudFileMetaToFirestore(fileMeta)
                    store.syncToCloudIfSignedIn(updated)
                    AutoPrivateWorker.schedule(context, DIRECT_SHARE_EXPIRY_MILLIS)
                    logStore.add("DIRECT_SHARE", "Ana klasöre eklendi & 24s direkt link üretildi: $rawFileName")
                    Result.success(fileMeta)
                } catch (ce: CancellationException) {
                    withContext(NonCancellable) {
                        cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, snapshot.isRepoPrivate)
                    }
                    throw ce
                } catch (e: Exception) {
                    withContext(NonCancellable) {
                        cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, snapshot.isRepoPrivate)
                    }
                    logStore.add("DIRECT_SHARE", "Yükleme hatası: ${e.message}")
                    Result.failure(e)
                }
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /**
     * Resolves an existing TG TV+ cloud file's active 24h GitHub Direct Link or automatically
     * streams that file on Dispatchers.IO (from Encrypted Vault or TDLib chunks) to GitHub Releases,
     * saves the resulting browser_download_url into `users/{uid}/files/{fileId}`, and activates 24h lock.
     */
    suspend fun getOrCreateDirectLinkForCloudFile(
        vfsFile: TelegramVfsFileEntity,
        tokenInput: String,
        repoNameInput: String,
        onProgress: (DirectShareUploadProgress) -> Unit
    ): Result<CloudFileDirectLinkMeta> = withContext(Dispatchers.IO) {
        val snapshot = store.readSnapshot()
        val cleanToken = tokenInput.trim().ifBlank { snapshot.githubToken.trim() }
        val cleanRepo = repoNameInput.trim().ifBlank { snapshot.repoName.ifBlank { DEFAULT_DIRECT_SHARE_REPO } }

        if (cleanToken.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Önce GitHub Direkt Link Ayarları kartından Token girip depoyu hazırlayın.")
            )
        }

        val nowMs = System.currentTimeMillis()
        val existingMeta = snapshot.fileLinksByFileId[vfsFile.fileId]
        var detectedOwner = snapshot.githubOwner.trim()

        // Reuse unexpired link if present and ensure repo is verified Public
        if (existingMeta != null && existingMeta.directUrl.isNotBlank() && existingMeta.directExpiresAtMs > nowMs) {
            try {
                if (detectedOwner.isBlank()) {
                    detectedOwner = apiClient.fetchAuthenticatedUsername(cleanToken)
                }
                val currentlyPrivate = runCatching {
                    apiClient.verifyRepoVisibility(cleanToken, detectedOwner, cleanRepo, expectedPrivate = null)
                }.getOrDefault(snapshot.isRepoPrivate)

                if (currentlyPrivate) {
                    apiClient.setRepoVisibility(cleanToken, detectedOwner, cleanRepo, isPrivate = false)
                }

                val remaining = (existingMeta.directExpiresAtMs - nowMs).coerceAtLeast(60_000L)
                val refreshedLink = DirectShareActiveLink(
                    releaseId = existingMeta.releaseId,
                    tagName = existingMeta.tagName,
                    fileName = vfsFile.fileName,
                    safeFileName = existingMeta.safeFileName,
                    fileSizeBytes = existingMeta.totalSize.takeIf { it > 0L } ?: vfsFile.totalSize,
                    downloadUrl = existingMeta.directUrl,
                    createdAtMs = existingMeta.directCreatedAtMs,
                    expiresAtMs = existingMeta.directExpiresAtMs
                )
                val updated = store.updateLocal { current ->
                    current.copy(
                        githubToken = cleanToken,
                        githubOwner = detectedOwner,
                        repoName = cleanRepo,
                        isRepoPrivate = false,
                        lastShareAtMs = maxOf(current.lastShareAtMs, existingMeta.directCreatedAtMs),
                        activeLink = refreshedLink
                    )
                }
                store.syncToCloudIfSignedIn(updated)
                AutoPrivateWorker.schedule(context, remaining)
                return@withContext Result.success(existingMeta)
            } catch (e: Exception) {
                logStore.add("DIRECT_SHARE", "Mevcut link doğrulama hatası, yeniden oluşturuluyor: ${e.message}")
            }
        }

        if (vfsFile.totalSize > 2_147_483_648L) {
            return@withContext Result.failure(
                IllegalArgumentException("GitHub Releases tek dosya sınırı 2 GB'dır. Bu dosya 2 GB'dan büyük.")
            )
        }

        val safeFileName = DirectShareUtils.sanitizeFileNameForGithub(vfsFile.fileName)
        var createdRelease: GitHubCreatedRelease? = null
        var flippedPublicDuringThisUpload = false

        runWithUploadWakeLock {
            try {
                onProgress(
                    DirectShareUploadProgress(
                        fileId = vfsFile.fileId,
                        fileName = vfsFile.fileName,
                        safeFileName = safeFileName,
                        bytesSent = 0L,
                        totalBytes = vfsFile.totalSize.coerceAtLeast(0L),
                        percent = 0,
                        stageLabel = "Bulut dosyası akış için hazırlanıyor..."
                    )
                )

                val (streamSize, openStream) = prepareCloudFileStreamSource(vfsFile)

                if (detectedOwner.isBlank()) {
                    detectedOwner = apiClient.fetchAuthenticatedUsername(cleanToken)
                    apiClient.ensurePrivateRepoExists(cleanToken, detectedOwner, cleanRepo)
                }

                apiClient.setRepoVisibility(
                    token = cleanToken,
                    owner = detectedOwner,
                    repoName = cleanRepo,
                    isPrivate = false
                )
                flippedPublicDuringThisUpload = true

                val tagTs = System.currentTimeMillis()
                val tagName = "dl-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(tagTs))
                onProgress(
                    DirectShareUploadProgress(
                        fileId = vfsFile.fileId,
                        fileName = vfsFile.fileName,
                        safeFileName = safeFileName,
                        bytesSent = 0L,
                        totalBytes = streamSize.coerceAtLeast(0L),
                        percent = 1,
                        stageLabel = "Release oluşturuluyor ($tagName)..."
                    )
                )
                val release = apiClient.createRelease(
                    token = cleanToken,
                    owner = detectedOwner,
                    repoName = cleanRepo,
                    tagName = tagName,
                    releaseName = vfsFile.fileName
                )
                createdRelease = release

                val lastCloudPct = AtomicInteger(-1)
                val uploaded = apiClient.uploadReleaseAssetFromSource(
                    token = cleanToken,
                    owner = detectedOwner,
                    repoName = cleanRepo,
                    releaseId = release.releaseId,
                    safeFileName = safeFileName,
                    knownFileSize = streamSize,
                    openInputStream = openStream,
                    onProgress = { sent, total ->
                        val resolvedTotal = if (total > 0L) total else streamSize.coerceAtLeast(sent)
                        val pct = if (resolvedTotal > 0L) {
                            ((sent * 100L) / resolvedTotal).toInt().coerceIn(0, 100)
                        } else {
                            0
                        }
                        if (lastCloudPct.getAndSet(pct) != pct) {
                            onProgress(
                                DirectShareUploadProgress(
                                    fileId = vfsFile.fileId,
                                    fileName = vfsFile.fileName,
                                    safeFileName = safeFileName,
                                    bytesSent = sent,
                                    totalBytes = resolvedTotal,
                                    percent = pct,
                                    stageLabel = "Buluttan GitHub'a aktarılıyor... %$pct"
                                )
                            )
                        }
                    }
                )

                val shareTimestamp = System.currentTimeMillis()
                val expiresAt = shareTimestamp + DIRECT_SHARE_EXPIRY_MILLIS
                val finalSize = uploaded.sizeBytes.takeIf { it > 0L } ?: streamSize.coerceAtLeast(0L)
                val sourceType = if (vfsFile.fileId.startsWith("gh_")) SOURCE_GITHUB_DIRECT else SOURCE_TELEGRAM_CLOUD

                val fileMeta = CloudFileDirectLinkMeta(
                    fileId = vfsFile.fileId,
                    fileName = vfsFile.fileName,
                    safeFileName = uploaded.name,
                    mimeType = MimeTypeResolver.resolve(vfsFile.fileName, vfsFile.mimeType),
                    folderPath = vfsFile.folderPath,
                    parentFolderId = vfsFile.parentFolderId,
                    totalSize = finalSize,
                    sourceType = sourceType,
                    directUrl = uploaded.downloadUrl,
                    releaseId = release.releaseId,
                    tagName = release.tagName,
                    directCreatedAtMs = shareTimestamp,
                    directExpiresAtMs = expiresAt,
                    updatedAtMs = shareTimestamp
                )

                val activeLink = DirectShareActiveLink(
                    releaseId = release.releaseId,
                    tagName = release.tagName,
                    fileName = vfsFile.fileName,
                    safeFileName = uploaded.name,
                    fileSizeBytes = finalSize,
                    downloadUrl = uploaded.downloadUrl,
                    createdAtMs = shareTimestamp,
                    expiresAtMs = expiresAt
                )
                val historyItem = DirectShareHistoryItem(
                    releaseId = activeLink.releaseId,
                    tagName = activeLink.tagName,
                    fileName = activeLink.fileName,
                    safeFileName = activeLink.safeFileName,
                    fileSizeBytes = activeLink.fileSizeBytes,
                    downloadUrl = activeLink.downloadUrl,
                    createdAtMs = activeLink.createdAtMs
                )

                val updated = store.updateLocal { current ->
                    val nextHistory = (listOf(historyItem) + current.history)
                        .distinctBy { it.releaseId }
                        .take(50)
                    val nextMap = current.fileLinksByFileId.toMutableMap().apply {
                        put(vfsFile.fileId, fileMeta)
                    }
                    current.copy(
                        githubToken = cleanToken,
                        githubOwner = detectedOwner,
                        repoName = cleanRepo,
                        isRepoPrivate = false,
                        lastShareAtMs = shareTimestamp,
                        activeLink = activeLink,
                        history = nextHistory,
                        fileLinksByFileId = nextMap
                    )
                }
                store.saveCloudFileMetaToFirestore(fileMeta)
                store.syncToCloudIfSignedIn(updated)
                AutoPrivateWorker.schedule(context, DIRECT_SHARE_EXPIRY_MILLIS)
                logStore.add("DIRECT_SHARE", "Bulut dosyası için 24s direkt link üretildi: ${vfsFile.fileName}")
                Result.success(fileMeta)
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, snapshot.isRepoPrivate)
                }
                throw ce
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, snapshot.isRepoPrivate)
                }
                logStore.add("DIRECT_SHARE", "Bulut dosyası link hatası: ${e.message}")
                Result.failure(e)
            }
        }
    }

    private suspend fun prepareCloudFileStreamSource(
        vfsFile: TelegramVfsFileEntity
    ): Pair<Long, () -> InputStream> {
        val vaultItem = offlineVaultManager.getExistingVaultForTelegramFile(vfsFile.fileId)
        if (vaultItem != null) {
            val vaultFile = File(vaultItem.localFilePath)
            if (vaultFile.exists() && vaultFile.length() > 0L) {
                val keyBytes = offlineVaultManager.getOrCreateMasterKey()
                val size = vaultItem.sizeBytes.takeIf { it > 0L } ?: vaultFile.length()
                return size to { VaultCipherInputStream(vaultFile, keyBytes, vaultItem.id) }
            }
        }

        val pair = vfsRepository.getFileWithChunks(vfsFile.fileId)
        val chunks = pair?.second?.sortedBy { it.partIndex }.orEmpty()
        if (chunks.isEmpty()) {
            throw IllegalStateException(
                "Bu dosya Telegram parça kaydına veya yerel kopyaya sahip değil; cihazdan yeniden yükleyin."
            )
        }

        if (!TdLibManager.isReady() && !TdLibManager.awaitReadyIfConfigured(10_000L)) {
            throw IllegalStateException(
                "Telegram oturumu bağlı değil. Bu bulut dosyasına direkt link üretmek için Telegram'a bağlanın veya çevrimdışı kasaya indirin."
            )
        }

        val totalSize = vfsFile.totalSize.takeIf { it > 0L }
            ?: chunks.sumOf { it.partSize }.takeIf { it > 0L }
            ?: -1L
        val logicalChunkSize = vfsFile.chunkSize.takeIf { it > 0L } ?: TelegriveProtocol.CHUNK_SIZE_BYTES

        return totalSize to {
            TelegramVfsChunkInputStream(
                chunks = chunks,
                channelId = vfsFile.channelId,
                logicalChunkSize = logicalChunkSize,
                vfsRepository = vfsRepository,
                isCancelled = { apiClient.isUploadCancelled() }
            )
        }
    }

    suspend fun removeCloudFileDirectMeta(fileId: String) = withContext(Dispatchers.IO) {
        val snapshot = store.readSnapshot()
        val meta = snapshot.fileLinksByFileId[fileId]
        if (meta != null) {
            val token = snapshot.githubToken.trim()
            val owner = snapshot.githubOwner.trim()
            val repo = snapshot.repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
            if (meta.releaseId > 0L && token.isNotBlank() && owner.isNotBlank()) {
                runCatching {
                    apiClient.deleteReleaseAndTag(token, owner, repo, meta.releaseId, meta.tagName)
                }
            }
            val updated = store.updateLocal { current ->
                val nextMap = current.fileLinksByFileId.toMutableMap().apply { remove(fileId) }
                val nextHistory = current.history.filterNot { it.releaseId == meta.releaseId }
                val nextActive = if (current.activeLink?.releaseId == meta.releaseId) null else current.activeLink
                current.copy(
                    activeLink = nextActive,
                    history = nextHistory,
                    fileLinksByFileId = nextMap
                )
            }
            store.deleteCloudFileMetaFromFirestore(fileId)
            store.syncToCloudIfSignedIn(updated)
        }
    }

    suspend fun makeRepositoryPrivateNow(): Result<Unit> = withContext(Dispatchers.IO) {
        val snapshot = store.readSnapshot()
        val token = snapshot.githubToken.trim()
        val owner = snapshot.githubOwner.trim()
        val repo = snapshot.repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        if (token.isBlank() || owner.isBlank()) {
            return@withContext Result.failure(IllegalStateException("GitHub token veya kullanıcı adı bulunamadı."))
        }
        try {
            apiClient.setRepoVisibility(
                token = token,
                owner = owner,
                repoName = repo,
                isPrivate = true
            )
            AutoPrivateWorker.cancel(context)
            val updated = store.updateLocal { current ->
                current.copy(
                    isRepoPrivate = true,
                    activeLink = null
                )
            }
            store.syncToCloudIfSignedIn(updated)
            logStore.add("DIRECT_SHARE", "Depo manuel olarak Private moduna alındı ($owner/$repo)")
            Result.success(Unit)
        } catch (e: Exception) {
            logStore.add("DIRECT_SHARE", "Private yapma hatası: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun deleteHistoryItem(item: DirectShareHistoryItem): Result<Unit> = withContext(Dispatchers.IO) {
        val snapshot = store.readSnapshot()
        val token = snapshot.githubToken.trim()
        val owner = snapshot.githubOwner.trim()
        val repo = snapshot.repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }

        try {
            if (token.isNotBlank() && owner.isNotBlank()) {
                apiClient.deleteReleaseAndTag(
                    token = token,
                    owner = owner,
                    repoName = repo,
                    releaseId = item.releaseId,
                    tagName = item.tagName
                )
            }
            val matchingFileId = snapshot.fileLinksByFileId.entries
                .firstOrNull { it.value.releaseId == item.releaseId }?.key
            val updated = store.updateLocal { current ->
                val remainingHistory = current.history.filterNot { it.releaseId == item.releaseId }
                val nextActive = if (current.activeLink?.releaseId == item.releaseId) null else current.activeLink
                val nextMap = if (matchingFileId != null) {
                    current.fileLinksByFileId.toMutableMap().apply { remove(matchingFileId) }
                } else {
                    current.fileLinksByFileId
                }
                current.copy(
                    activeLink = nextActive,
                    history = remainingHistory,
                    fileLinksByFileId = nextMap
                )
            }
            if (matchingFileId != null) {
                store.deleteCloudFileMetaFromFirestore(matchingFileId)
            }
            store.syncToCloudIfSignedIn(updated)
            logStore.add("DIRECT_SHARE", "Paylaşım silindi: ${item.safeFileName}")
            Result.success(Unit)
        } catch (e: Exception) {
            logStore.add("DIRECT_SHARE", "Silme hatası: ${e.message}")
            Result.failure(e)
        }
    }

    internal suspend fun cleanupAbortedRelease(
        createdRelease: GitHubCreatedRelease?,
        token: String,
        owner: String,
        repoName: String,
        flippedPublicDuringUpload: Boolean,
        wasInitiallyPrivate: Boolean
    ) {
        if (createdRelease != null && owner.isNotBlank() && token.isNotBlank()) {
            runCatching {
                apiClient.deleteReleaseAndTag(
                    token = token,
                    owner = owner,
                    repoName = repoName,
                    releaseId = createdRelease.releaseId,
                    tagName = createdRelease.tagName
                )
            }
        }
        if (flippedPublicDuringUpload && wasInitiallyPrivate && owner.isNotBlank() && token.isNotBlank()) {
            runCatching {
                apiClient.setRepoVisibility(token, owner, repoName, isPrivate = true)
            }
        }
    }

    private inline fun <T> runWithUploadWakeLock(block: () -> T): T {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TelegramTVPlus:GitHubDirectUpload")?.apply {
                setReferenceCounted(false)
                acquire(15L * 60L * 1000L)
            }
        }.getOrNull()
        return try {
            block()
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) {
                    wakeLock.release()
                }
            }
        }
    }

    fun resolveUriMetadata(uri: Uri): Triple<String, Long, String> {
        val cr = context.contentResolver
        runCatching {
            cr.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        var displayName = ""
        var sizeBytes = -1L
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            displayName = cursor.getString(nameIdx).orEmpty()
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
        }

        if (displayName.isBlank()) {
            displayName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "dosya"
        }

        val mime = MimeTypeResolver.resolve(displayName, runCatching { cr.getType(uri) }.getOrNull())
        if (!displayName.contains('.')) {
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (!ext.isNullOrBlank()) {
                displayName = "$displayName.$ext"
            }
        }

        if (sizeBytes <= 0L) {
            runCatching {
                cr.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length >= 0L) sizeBytes = afd.length
                }
            }
        }

        return Triple(displayName, sizeBytes, mime)
    }

    private class VaultCipherInputStream(
        vaultFile: File,
        keyBytes: ByteArray,
        vaultId: String
    ) : InputStream() {
        private val fileStream = BufferedInputStream(FileInputStream(vaultFile), 262_144)
        private val cipher = VaultCipherHelper.createCipherAtOffset(keyBytes, vaultId, 0L)
        private var scratchBuf = ByteArray(262_144)
        private var finished = false

        override fun read(): Int {
            val single = ByteArray(1)
            val n = read(single, 0, 1)
            return if (n <= 0) -1 else (single[0].toInt() and 0xFF)
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len <= 0) return 0
            if (finished) return -1
            if (scratchBuf.size < len) {
                scratchBuf = ByteArray(len)
            }
            val n = fileStream.read(scratchBuf, 0, len)
            if (n == -1) {
                finished = true
                val tail = runCatching { cipher.doFinal() }.getOrNull()
                if (tail != null && tail.isNotEmpty() && tail.size <= len) {
                    System.arraycopy(tail, 0, b, off, tail.size)
                    return tail.size
                }
                return -1
            }
            val plain = cipher.update(scratchBuf, 0, n) ?: return 0
            if (plain.isNotEmpty()) {
                System.arraycopy(plain, 0, b, off, plain.size)
            }
            return plain.size
        }

        override fun close() {
            runCatching { fileStream.close() }
        }
    }

    private class TelegramVfsChunkInputStream(
        private val chunks: List<TelegramVfsChunkEntity>,
        private val channelId: Long,
        private val logicalChunkSize: Long,
        private val vfsRepository: TelegramVfsRepository,
        private val isCancelled: () -> Boolean
    ) : InputStream() {

        private var chunkIdx = 0
        private var currentTdFileId = 0
        private var currentChunkOffset = 0L
        private var currentChunkTotalSize = 0L
        private var currentAvailEnd = 0L
        private var currentChunkCompleted = false
        private var currentDiskFile: File? = null
        private var currentRaf: RandomAccessFile? = null
        private val acquiredTdFileIds = LinkedHashSet<Int>()

        private fun resetActiveChunk() {
            runCatching { currentRaf?.close() }
            currentRaf = null
            currentDiskFile = null
            currentTdFileId = 0
            currentChunkOffset = 0L
            currentChunkTotalSize = 0L
            currentAvailEnd = 0L
            currentChunkCompleted = false
        }

        override fun read(): Int {
            val single = ByteArray(1)
            val n = read(single, 0, 1)
            return if (n <= 0) -1 else (single[0].toInt() and 0xFF)
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len <= 0) return 0
            while (chunkIdx < chunks.size) {
                if (isCancelled()) throw IOException("Yükleme iptal edildi.")
                val chunk = chunks[chunkIdx]
                if (currentTdFileId <= 0) {
                    val resolved = runBlocking {
                        val tdFile = TdLibManager.resolveDocumentFile(
                            chatId = channelId,
                            tdMessageId = chunk.tdMessageId,
                            remoteFileId = chunk.telegramFileId,
                            cachedTdFileId = chunk.tdFileId
                        )
                        if (tdFile.id != chunk.tdFileId && chunk.rowId > 0L) {
                            vfsRepository.updateChunkTdFileId(chunk.rowId, tdFile.id)
                        }
                        tdFile
                    }
                    currentTdFileId = resolved.id
                    if (acquiredTdFileIds.add(resolved.id)) {
                        TdLibManager.acquireStreamReader(resolved.id)
                    }
                    currentChunkTotalSize = chunk.partSize.takeIf { it > 0L }
                        ?: resolved.size.takeIf { it > 0L }
                        ?: logicalChunkSize
                    currentChunkOffset = 0L
                    currentAvailEnd = 0L
                    currentChunkCompleted = false
                    currentDiskFile = null
                }

                val remainingInChunk = (currentChunkTotalSize - currentChunkOffset).coerceAtLeast(0L)
                if (remainingInChunk <= 0L) {
                    chunkIdx++
                    resetActiveChunk()
                    continue
                }

                val desiredRead = minOf(len.toLong(), remainingInChunk)
                if (!currentChunkCompleted && (currentDiskFile == null || currentChunkOffset >= currentAvailEnd)) {
                    val readyStep = minOf(512L * 1024L, remainingInChunk)
                    val windowLimit = minOf(16L * 1024L * 1024L, remainingInChunk.coerceAtLeast(readyStep))
                    val fileState = runBlocking {
                        TdLibManager.ensureSliceAvailable(
                            fileId = currentTdFileId,
                            offset = currentChunkOffset,
                            minBytes = readyStep,
                            windowLimit = windowLimit,
                            priority = 32,
                            abortCheck = isCancelled
                        )
                    }
                    val local = fileState.local
                    val localPath = local?.path
                    if (localPath.isNullOrBlank()) {
                        throw IOException("TDLib yerel akış dosyası hazırlanamadı.")
                    }
                    val diskFile = File(localPath)
                    if (currentDiskFile?.absolutePath != diskFile.absolutePath) {
                        runCatching { currentRaf?.close() }
                        currentRaf = null
                        currentDiskFile = diskFile
                    }
                    currentChunkCompleted = local.isDownloadingCompleted
                    currentAvailEnd = if (local.isDownloadingCompleted) {
                        currentChunkTotalSize
                    } else {
                        local.downloadOffset + local.downloadedPrefixSize
                    }
                }

                val diskFile = currentDiskFile
                val availInWindow = if (currentChunkCompleted) {
                    desiredRead
                } else {
                    (currentAvailEnd - currentChunkOffset).coerceAtMost(desiredRead)
                }
                if (availInWindow <= 0L || diskFile == null || !diskFile.exists() || diskFile.length() <= currentChunkOffset) {
                    currentChunkCompleted = false
                    currentAvailEnd = 0L
                    runBlocking { delay(80L) }
                    continue
                }

                val raf = currentRaf ?: RandomAccessFile(diskFile, "r").also { currentRaf = it }
                val toReadInt = minOf(len.toLong(), availInWindow).toInt()
                raf.seek(currentChunkOffset)
                val readBytes = raf.read(b, off, toReadInt)
                if (readBytes <= 0) {
                    currentChunkCompleted = false
                    currentAvailEnd = 0L
                    runBlocking { delay(80L) }
                    continue
                }
                currentChunkOffset += readBytes.toLong()
                if (currentChunkOffset >= currentChunkTotalSize) {
                    chunkIdx++
                    resetActiveChunk()
                }
                return readBytes
            }
            return -1
        }

        override fun close() {
            resetActiveChunk()
            acquiredTdFileIds.forEach { fid ->
                runCatching { TdLibManager.releaseStreamReader(fid) }
            }
            acquiredTdFileIds.clear()
        }
    }
}
