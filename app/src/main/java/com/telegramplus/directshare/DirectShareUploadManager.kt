package com.telegramplus.directshare

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import com.telegramplus.data.local.TelegramVfsDao
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.engine.TechLogStore
import com.telegramplus.telegram.TelegramVfsIndexSerializer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class DirectShareUploadManager(
    private val context: Context,
    private val repository: DirectShareRepository,
    private val vfsDao: TelegramVfsDao,
    private val logStore: TechLogStore
) {
    // Application-wide CoroutineScope that survives Compose recomposition, screen dismissals, and backgrounding
    val uploadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isUploading = MutableStateFlow(false)
    val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

    private val _activeUploadFileId = MutableStateFlow<String?>(null)
    val activeUploadFileId: StateFlow<String?> = _activeUploadFileId.asStateFlow()

    private val _uploadProgress = MutableStateFlow<DirectShareUploadProgress?>(null)
    val uploadProgress: StateFlow<DirectShareUploadProgress?> = _uploadProgress.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _events = MutableSharedFlow<DirectShareUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<DirectShareUiEvent> = _events.asSharedFlow()

    private val isUserCancelled = AtomicBoolean(false)
    private val lastEmittedPercent = AtomicInteger(-1)
    private val lastEmittedStage = AtomicReference("")
    private var activeJob: Job? = null

    private fun resetProgressTracker() {
        lastEmittedPercent.set(-1)
        lastEmittedStage.set("")
    }

    private fun emitProgressIfChanged(progress: DirectShareUploadProgress) {
        val current = _uploadProgress.value
        if (current == null ||
            current.percent != progress.percent ||
            current.stageLabel != progress.stageLabel ||
            current.fileId != progress.fileId
        ) {
            lastEmittedPercent.set(progress.percent)
            lastEmittedStage.set(progress.stageLabel)
            _uploadProgress.value = progress
        }
    }

    fun cancelActiveUpload() {
        isUserCancelled.set(true)
        repository.cancelActiveUpload()
        activeJob?.cancel()
        activeJob = null
        resetProgressTracker()
        _isUploading.value = false
        _uploadProgress.value = null
        _activeUploadFileId.value = null
        val msg = "Yükleme kullanıcı tarafından iptal edildi."
        _statusMessage.value = msg
        _errorMessage.value = null
        _events.tryEmit(DirectShareUiEvent.ShowMessage(msg))
        logStore.add("DIRECT_SHARE", "Kullanıcı yüklemeyi iptal etti.")
    }

    fun clearBannerMessages() {
        _errorMessage.value = null
        _statusMessage.value = null
    }

    fun startLocalFileUpload(
        fileUri: Uri,
        targetFolderPath: String,
        targetParentFolderId: String,
        tokenInput: String,
        repoNameInput: String
    ) {
        if (_isUploading.value) {
            _events.tryEmit(DirectShareUiEvent.ShowMessage("Devam eden bir GitHub yüklemesi var, lütfen bekleyin."))
            return
        }

        isUserCancelled.set(false)
        resetProgressTracker()
        _isUploading.value = true
        _activeUploadFileId.value = null
        _errorMessage.value = null
        _statusMessage.value = null
        emitProgressIfChanged(DirectShareUploadProgress(stageLabel = "Ayarlar doğrulanıyor..."))

        activeJob = uploadScope.launch(Dispatchers.IO) {
            var tempFile: File? = null
            var createdRelease: GitHubCreatedRelease? = null
            var flippedPublicDuringThisUpload = false
            var detectedOwner = ""
            var cleanToken = ""
            var cleanRepo = ""

            try {
                runWithUploadWakeLock {
                    val snapshot = repository.store.readSnapshot()
                    cleanToken = tokenInput.trim().ifBlank { snapshot.githubToken.trim() }
                    cleanRepo = repoNameInput.trim().ifBlank { snapshot.repoName.ifBlank { DEFAULT_DIRECT_SHARE_REPO } }

                    if (cleanToken.isBlank()) {
                        throw IllegalArgumentException("Lütfen önce GitHub Direkt Link Ayarları kartından Token (ghp_...) girin.")
                    }

                    // 1. Immediately write tokenInput and repoName into EncryptedSharedPreferences
                    repository.store.updateLocal { current ->
                        current.copy(
                            githubToken = cleanToken,
                            repoName = cleanRepo
                        )
                    }

                    // 2. Fetch authenticated username and verify repo via GET /user
                    _uploadProgress.value = DirectShareUploadProgress(stageLabel = "GitHub hesabı doğrulanıyor...")
                    detectedOwner = repository.apiClient.fetchAuthenticatedUsername(cleanToken)
                    val isPrivate = repository.apiClient.ensurePrivateRepoExists(cleanToken, detectedOwner, cleanRepo)
                    repository.store.updateLocal { current ->
                        current.copy(
                            githubToken = cleanToken,
                            githubOwner = detectedOwner,
                            repoName = cleanRepo,
                            isRepoPrivate = isPrivate
                        )
                    }

                    // 3. Resolve URI metadata and copy to cacheDir with 256 KB buffered IO
                    emitProgressIfChanged(DirectShareUploadProgress(stageLabel = "Dosya hazırlanıyor..."))
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            fileUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    val (rawFileName, expectedSize, resolvedMime) = repository.resolveUriMetadata(fileUri)
                    val safeFileName = DirectShareUtils.sanitizeFileNameForGithub(rawFileName)

                    tempFile = File(context.cacheDir, "tgtv_upload_${System.currentTimeMillis()}_$safeFileName")
                    emitProgressIfChanged(
                        DirectShareUploadProgress(
                            fileName = rawFileName,
                            safeFileName = safeFileName,
                            totalBytes = expectedSize.coerceAtLeast(0L),
                            stageLabel = "Dosya geçici belleğe kopyalanıyor..."
                        )
                    )
                    context.contentResolver.openInputStream(fileUri)?.let { rawInput ->
                        BufferedInputStream(rawInput, StreamingSourceRequestBody.CHUNK_SIZE_BYTES).use { input ->
                            BufferedOutputStream(tempFile.outputStream(), StreamingSourceRequestBody.CHUNK_SIZE_BYTES).use { output ->
                                val buf = ByteArray(StreamingSourceRequestBody.CHUNK_SIZE_BYTES)
                                var copied = 0L
                                var lastCopyPct = -1
                                while (true) {
                                    if (isUserCancelled.get()) {
                                        throw CancellationException("Yükleme kullanıcı tarafından iptal edildi.")
                                    }
                                    val n = input.read(buf)
                                    if (n == -1) break
                                    if (n > 0) {
                                        output.write(buf, 0, n)
                                        copied += n
                                        if (expectedSize > 0L) {
                                            val copyPct = ((copied * 100L) / expectedSize).toInt().coerceIn(0, 100)
                                            if (copyPct != lastCopyPct) {
                                                lastCopyPct = copyPct
                                                emitProgressIfChanged(
                                                    DirectShareUploadProgress(
                                                        fileName = rawFileName,
                                                        safeFileName = safeFileName,
                                                        bytesSent = copied,
                                                        totalBytes = expectedSize,
                                                        percent = copyPct,
                                                        stageLabel = "Dosya hazırlanıyor... %$copyPct"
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
                        throw IllegalArgumentException("GitHub Releases tek dosya sınırı 2 GB'dır ($actualFileSize byte).")
                    }

                    // 4. Set repo to Public
                    resetProgressTracker()
                    emitProgressIfChanged(
                        DirectShareUploadProgress(
                            fileName = rawFileName,
                            safeFileName = safeFileName,
                            totalBytes = actualFileSize,
                            percent = 0,
                            stageLabel = "Depo genel erişime açılıyor..."
                        )
                    )
                    repository.apiClient.setRepoVisibility(cleanToken, detectedOwner, cleanRepo, isPrivate = false)
                    flippedPublicDuringThisUpload = true

                    // 5. Create Release
                    val nowMs = System.currentTimeMillis()
                    val tagName = "dl-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(nowMs))
                    emitProgressIfChanged(
                        DirectShareUploadProgress(
                            fileName = rawFileName,
                            safeFileName = safeFileName,
                            totalBytes = actualFileSize,
                            percent = 1,
                            stageLabel = "Release oluşturuluyor ($tagName)..."
                        )
                    )
                    val release = repository.apiClient.createRelease(
                        token = cleanToken,
                        owner = detectedOwner,
                        repoName = cleanRepo,
                        tagName = tagName,
                        releaseName = rawFileName
                    )
                    createdRelease = release

                    // 6. Stream upload asset from tempFile
                    val uploaded = repository.apiClient.uploadReleaseAssetFromFile(
                        token = cleanToken,
                        owner = detectedOwner,
                        repoName = cleanRepo,
                        releaseId = release.releaseId,
                        safeFileName = safeFileName,
                        file = tempFile,
                        onProgress = { sent, total ->
                            val resolvedTotal = if (total > 0L) total else actualFileSize
                            val pct = if (resolvedTotal > 0L) {
                                ((sent * 100L) / resolvedTotal).toInt().coerceIn(0, 100)
                            } else 0
                            emitProgressIfChanged(
                                DirectShareUploadProgress(
                                    fileName = rawFileName,
                                    safeFileName = safeFileName,
                                    bytesSent = sent,
                                    totalBytes = resolvedTotal,
                                    percent = pct,
                                    stageLabel = "Doğrudan akışla yükleniyor... %$pct"
                                )
                            )
                        }
                    )

                    // 7. Persist to Room VFS, Firestore, history, active link
                    val shareTimestamp = System.currentTimeMillis()
                    val expiresAt = shareTimestamp + DIRECT_SHARE_EXPIRY_MILLIS
                    val finalSize = uploaded.sizeBytes.takeIf { it > 0L } ?: actualFileSize
                    val vfsFileId = "gh_${release.releaseId}"
                    val normFolderPath = TelegramVfsIndexSerializer.normalizeFolderPath(targetFolderPath)
                    val normParentId = if (targetParentFolderId.isNotBlank() && targetParentFolderId != "root") {
                        targetParentFolderId
                    } else {
                        runCatching { repository.vfsRepository.resolveFolderIdByPath(normFolderPath) }.getOrDefault("root")
                    }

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
                    repository.onCloudFilesMutated?.invoke()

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

                    val updated = repository.store.updateLocal { current ->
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
                    repository.store.saveCloudFileMetaToFirestore(fileMeta)
                    repository.store.syncToCloudIfSignedIn(updated)
                    AutoPrivateWorker.schedule(context, DIRECT_SHARE_EXPIRY_MILLIS)

                    copyUrlToClipboard(uploaded.downloadUrl)
                    val successMsg = "\"$rawFileName\" ana klasöre kaydedildi ve direkt link kopyalandı!"
                    _isUploading.value = false
                    _uploadProgress.value = null
                    _statusMessage.value = successMsg
                    _events.emit(DirectShareUiEvent.CopyAndNotify(uploaded.downloadUrl, successMsg))
                    logStore.add("DIRECT_SHARE", "Yükleme tamamlandı: $rawFileName -> ${uploaded.downloadUrl}")
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    repository.cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, true)
                }
                if (isUserCancelled.get()) {
                    _isUploading.value = false
                    _uploadProgress.value = null
                    val msg = "Yükleme kullanıcı tarafından iptal edildi."
                    _statusMessage.value = msg
                    _events.emit(DirectShareUiEvent.ShowMessage(msg))
                } else {
                    val errMsg = "Yükleme kesintiye uğradı (${ce.javaClass.simpleName}): ${ce.message ?: "İşlem sonlandırıldı."}"
                    setUploadError(errMsg)
                }
            } catch (gha: GitHubApiException) {
                withContext(NonCancellable) {
                    repository.cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, true)
                }
                val errMsg = "HTTP ${gha.statusCode}: ${gha.message}"
                setUploadError(errMsg)
            } catch (ioe: IOException) {
                withContext(NonCancellable) {
                    repository.cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, true)
                }
                val errMsg = "IOException: ${ioe.message ?: "Ağ veya dosya okuma hatası."}"
                setUploadError(errMsg)
            } catch (t: Throwable) {
                withContext(NonCancellable) {
                    repository.cleanupAbortedRelease(createdRelease, cleanToken, detectedOwner, cleanRepo, flippedPublicDuringThisUpload, true)
                }
                val errMsg = "${t.javaClass.simpleName}: ${t.message ?: "Beklenmeyen hata oluştu."}"
                setUploadError(errMsg)
            } finally {
                runCatching { tempFile?.delete() }
            }
        }
    }

    fun startCloudFileDirectLink(
        vfsFile: TelegramVfsFileEntity,
        tokenInput: String,
        repoNameInput: String,
        openShareSheet: Boolean
    ) {
        if (_isUploading.value) {
            _events.tryEmit(DirectShareUiEvent.ShowMessage("Devam eden bir GitHub yüklemesi var, lütfen bekleyin veya iptal edin."))
            return
        }

        isUserCancelled.set(false)
        resetProgressTracker()
        _isUploading.value = true
        _activeUploadFileId.value = vfsFile.fileId
        _errorMessage.value = null
        _statusMessage.value = null
        emitProgressIfChanged(
            DirectShareUploadProgress(
                fileId = vfsFile.fileId,
                fileName = vfsFile.fileName,
                safeFileName = DirectShareUtils.sanitizeFileNameForGithub(vfsFile.fileName),
                totalBytes = vfsFile.totalSize.coerceAtLeast(0L),
                stageLabel = "Direkt link kontrol ediliyor..."
            )
        )

        activeJob = uploadScope.launch(Dispatchers.IO) {
            try {
                val result = repository.getOrCreateDirectLinkForCloudFile(
                    vfsFile = vfsFile,
                    tokenInput = tokenInput,
                    repoNameInput = repoNameInput,
                    onProgress = { progress ->
                        emitProgressIfChanged(progress)
                    }
                )
                result.fold(
                    onSuccess = { meta ->
                        copyUrlToClipboard(meta.directUrl)
                        val msg = if (openShareSheet) {
                            "\"${meta.fileName}\" için direkt indirme linki paylaşıma hazır."
                        } else {
                            "\"${meta.fileName}\" direkt indirme linki panoya kopyalandı!"
                        }
                        _isUploading.value = false
                        _activeUploadFileId.value = null
                        _uploadProgress.value = null
                        _statusMessage.value = msg
                        if (openShareSheet) {
                            _events.emit(DirectShareUiEvent.OpenSystemShare(meta.fileName, meta.directUrl))
                        } else {
                            _events.emit(DirectShareUiEvent.CopyAndNotify(meta.directUrl, msg))
                        }
                    },
                    onFailure = { err ->
                        val errMsg = when (err) {
                            is GitHubApiException -> "HTTP ${err.statusCode}: ${err.message}"
                            is IOException -> "IOException: ${err.message ?: "Bağlantı hatası"}"
                            else -> "${err.javaClass.simpleName}: ${err.message ?: "Direkt link oluşturulamadı."}"
                        }
                        setUploadError(errMsg)
                    }
                )
            } catch (ce: CancellationException) {
                if (isUserCancelled.get()) {
                    _isUploading.value = false
                    _activeUploadFileId.value = null
                    _uploadProgress.value = null
                    val msg = "Yükleme kullanıcı tarafından iptal edildi."
                    _statusMessage.value = msg
                    _events.emit(DirectShareUiEvent.ShowMessage(msg))
                } else {
                    val errMsg = "Yükleme kesintiye uğradı (${ce.javaClass.simpleName}): ${ce.message ?: "İşlem sonlandırıldı."}"
                    setUploadError(errMsg)
                }
            } catch (gha: GitHubApiException) {
                val errMsg = "HTTP ${gha.statusCode}: ${gha.message}"
                setUploadError(errMsg)
            } catch (ioe: IOException) {
                val errMsg = "IOException: ${ioe.message ?: "Ağ veya dosya okuma hatası."}"
                setUploadError(errMsg)
            } catch (t: Throwable) {
                val errMsg = "${t.javaClass.simpleName}: ${t.message ?: "Beklenmeyen hata oluştu."}"
                setUploadError(errMsg)
            }
        }
    }

    private fun setUploadError(errMsg: String) {
        _isUploading.value = false
        _activeUploadFileId.value = null
        _uploadProgress.value = null
        _errorMessage.value = errMsg
        _events.tryEmit(DirectShareUiEvent.ShowMessage(errMsg, isError = true))
        logStore.add("DIRECT_SHARE", "Hata: $errMsg")
    }

    fun copyUrlToClipboard(url: String) {
        if (url.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Direkt İndirme Linki", url))
    }

    private inline fun <T> runWithUploadWakeLock(block: () -> T): T {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TelegramTVPlus:GitHubDirectUpload")?.apply {
                setReferenceCounted(false)
                acquire(20L * 60L * 1000L)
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
}
