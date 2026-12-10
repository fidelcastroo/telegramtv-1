package com.telegramplus.directshare

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.telegramplus.TelegramTvApplication
import com.telegramplus.data.local.TelegramVfsFileEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DirectShareViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TelegramTvApplication
    private val repository = app.container.directShareRepository
    private val uploadManager = app.container.uploadManager

    private val _uiState = MutableStateFlow(DirectShareUiState())
    val uiState: StateFlow<DirectShareUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<DirectShareUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<DirectShareUiEvent> = _events.asSharedFlow()

    private var hasInitializedInputs = false

    init {
        viewModelScope.launch {
            repository.persistedState.collect { persisted ->
                val remaining = computeRemainingMillis(persisted)
                _uiState.update { current ->
                    current.copy(
                        githubTokenInput = if (!hasInitializedInputs) persisted.githubToken else current.githubTokenInput,
                        repoNameInput = if (!hasInitializedInputs) persisted.repoName else current.repoNameInput,
                        detectedOwner = persisted.githubOwner,
                        isRepoReady = persisted.githubToken.isNotBlank() && persisted.githubOwner.isNotBlank(),
                        isRepoPrivate = persisted.isRepoPrivate,
                        activeLink = persisted.activeLink,
                        remainingMillis = remaining,
                        history = persisted.history,
                        fileLinksByFileId = persisted.fileLinksByFileId
                    )
                }
                if (persisted.githubToken.isNotBlank() || !hasInitializedInputs) {
                    hasInitializedInputs = true
                }
            }
        }

        // Live binding to application-scoped UploadManager
        viewModelScope.launch {
            uploadManager.isUploading.collect { uploading ->
                _uiState.update { it.copy(isUploading = uploading) }
            }
        }
        viewModelScope.launch {
            uploadManager.activeUploadFileId.collect { fileId ->
                _uiState.update { it.copy(activeUploadFileId = fileId) }
            }
        }
        viewModelScope.launch {
            uploadManager.uploadProgress.collect { progress ->
                _uiState.update { it.copy(uploadProgress = progress) }
            }
        }
        viewModelScope.launch {
            uploadManager.errorMessage.collect { err ->
                if (err != null) {
                    _uiState.update { it.copy(errorMessage = err) }
                }
            }
        }
        viewModelScope.launch {
            uploadManager.statusMessage.collect { status ->
                if (status != null) {
                    _uiState.update { it.copy(statusMessage = status) }
                }
            }
        }
        viewModelScope.launch {
            uploadManager.events.collect { event ->
                _events.emit(event)
            }
        }

        refreshCloudSync()

        // Live 1-second ticker for 24-hour countdown and automatic expiry enforcement
        viewModelScope.launch {
            var expiryLockTriggeredForTimestamp = 0L
            while (isActive) {
                val snapshot = repository.store.readSnapshot()
                val remaining = computeRemainingMillis(snapshot)
                _uiState.update { it.copy(remainingMillis = remaining) }

                if (!snapshot.isRepoPrivate &&
                    snapshot.lastShareAtMs > 0L &&
                    remaining <= 0L &&
                    expiryLockTriggeredForTimestamp != snapshot.lastShareAtMs
                ) {
                    expiryLockTriggeredForTimestamp = snapshot.lastShareAtMs
                    repository.makeRepositoryPrivateNow()
                }
                delay(1_000L)
            }
        }
    }

    fun refreshCloudSync() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingCloud = true) }
            val result = repository.syncFromCloudAndCheckExpiry()
            val refreshed = repository.store.readSnapshot()
            _uiState.update { current ->
                current.copy(
                    githubTokenInput = current.githubTokenInput.ifBlank { refreshed.githubToken },
                    repoNameInput = if (current.repoNameInput == DEFAULT_DIRECT_SHARE_REPO && refreshed.repoName.isNotBlank()) {
                        refreshed.repoName
                    } else {
                        current.repoNameInput
                    },
                    isSyncingCloud = false,
                    errorMessage = result.exceptionOrNull()?.message
                )
            }
        }
    }

    private fun computeRemainingMillis(persisted: DirectSharePersistedState): Long {
        if (persisted.isRepoPrivate) return 0L
        val active = persisted.activeLink
        val expiryAt = active?.expiresAtMs
            ?: if (persisted.lastShareAtMs > 0L) persisted.lastShareAtMs + DIRECT_SHARE_EXPIRY_MILLIS else 0L
        return (expiryAt - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun updateTokenInput(token: String) {
        hasInitializedInputs = true
        _uiState.update { it.copy(githubTokenInput = token, errorMessage = null, statusMessage = null) }
    }

    fun updateRepoNameInput(repoName: String) {
        hasInitializedInputs = true
        _uiState.update { it.copy(repoNameInput = repoName, errorMessage = null, statusMessage = null) }
    }

    fun clearBannerMessages() {
        uploadManager.clearBannerMessages()
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun prepareRepository() {
        if (_uiState.value.isPreparingRepo || _uiState.value.isUploading) return
        val token = _uiState.value.githubTokenInput
        val repoName = _uiState.value.repoNameInput
        viewModelScope.launch {
            _uiState.update { it.copy(isPreparingRepo = true, errorMessage = null, statusMessage = null) }
            val result = repository.prepareRepository(token, repoName)
            result.fold(
                onSuccess = { saved ->
                    val msg = "Depo hazır: ${saved.githubOwner}/${saved.repoName} (24 saatlik otomatik temizlik eklendi)."
                    _uiState.update {
                        it.copy(
                            isPreparingRepo = false,
                            githubTokenInput = saved.githubToken,
                            repoNameInput = saved.repoName,
                            statusMessage = msg
                        )
                    }
                    _events.emit(DirectShareUiEvent.ShowMessage(msg))
                },
                onFailure = { err ->
                    val errMsg = err.message ?: "Depo hazırlanamadı."
                    _uiState.update {
                        it.copy(
                            isPreparingRepo = false,
                            errorMessage = errMsg
                        )
                    }
                    _events.emit(DirectShareUiEvent.ShowMessage(errMsg, isError = true))
                }
            )
        }
    }

    /**
     * Picks a local file, uploads it via streaming to GitHub Releases AND saves it directly inside
     * the current TG TV+ folder so it appears alongside all existing cloud files.
     */
    fun uploadLocalFileToFolder(
        uri: Uri,
        targetFolderPath: String,
        targetParentFolderId: String = ""
    ) {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
        uploadManager.startLocalFileUpload(
            fileUri = uri,
            targetFolderPath = targetFolderPath,
            targetParentFolderId = targetParentFolderId,
            tokenInput = _uiState.value.githubTokenInput,
            repoNameInput = _uiState.value.repoNameInput
        )
    }

    /**
     * Handles clicking "Direkt Link Kopyala" or "Paylaş" on ANY existing file/APK/media card in
     * TG TV+ Main Folder (`FilesScreen`). Reuses an active <24h link immediately or streams the
     * cloud file to GitHub Releases automatically and saves the resulting link to Firestore.
     */
    fun copyOrShareCloudFile(
        vfsFile: TelegramVfsFileEntity,
        openShareSheet: Boolean
    ) {
        if (vfsFile.isFolder) return
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
        uploadManager.startCloudFileDirectLink(
            vfsFile = vfsFile,
            tokenInput = _uiState.value.githubTokenInput,
            repoNameInput = _uiState.value.repoNameInput,
            openShareSheet = openShareSheet
        )
    }

    fun cancelActiveUpload() {
        uploadManager.cancelActiveUpload()
    }

    fun makePrivateNow() {
        if (_uiState.value.isTogglingPrivacy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTogglingPrivacy = true, errorMessage = null, statusMessage = null) }
            val result = repository.makeRepositoryPrivateNow()
            result.fold(
                onSuccess = {
                    val msg = "Depo hemen Private (Gizli) moduna alındı."
                    _uiState.update {
                        it.copy(
                            isTogglingPrivacy = false,
                            statusMessage = msg
                        )
                    }
                    _events.emit(DirectShareUiEvent.ShowMessage(msg))
                },
                onFailure = { err ->
                    val errMsg = err.message ?: "Depo Private moduna alınamadı."
                    _uiState.update {
                        it.copy(
                            isTogglingPrivacy = false,
                            errorMessage = errMsg
                        )
                    }
                    _events.emit(DirectShareUiEvent.ShowMessage(errMsg, isError = true))
                }
            )
        }
    }

    fun deleteHistoryItem(item: DirectShareHistoryItem) {
        if (_uiState.value.deletingReleaseId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(deletingReleaseId = item.releaseId, errorMessage = null, statusMessage = null) }
            val result = repository.deleteHistoryItem(item)
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            deletingReleaseId = null,
                            statusMessage = "${item.safeFileName} ve ilgili release silindi."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            deletingReleaseId = null,
                            errorMessage = err.message ?: "Paylaşım silinemedi."
                        )
                    }
                }
            )
        }
    }

    fun copyUrlToClipboard(url: String) {
        if (url.isBlank()) return
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Direkt İndirme Linki", url))
        _uiState.update { it.copy(statusMessage = "İndirme linki panoya kopyalandı.") }
    }
}
