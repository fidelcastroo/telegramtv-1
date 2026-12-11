package com.telegramplus.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.telegramplus.TelegramTvApplication
import com.telegramplus.data.local.AppSettings
import com.telegramplus.data.local.AppThemeMode
import com.telegramplus.data.local.AudioEnhancementMode
import com.telegramplus.data.local.DownloadMode
import com.telegramplus.data.local.MediaSortOrder
import com.telegramplus.data.local.OfflineVaultEntity
import com.telegramplus.data.local.PlaybackProgressEntity
import com.telegramplus.data.local.RecentFileEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.TransferTaskEntity
import com.telegramplus.data.model.CloudMediaItem
import com.telegramplus.data.repository.ResolvedLocalFile
import com.telegramplus.data.local.ProfileConstraints
import com.telegramplus.data.local.ProfileEntity
import com.telegramplus.cloud.GoogleAuthUser
import com.telegramplus.cloud.CloudSyncStatus
import com.telegramplus.cloud.WatchPartyRoom
import com.telegramplus.cloud.WatchPartyMessage
import com.telegramplus.engine.GlobalTransferTelemetry
import com.telegramplus.engine.NetworkStatus
import com.telegramplus.engine.TechLogEntry
import com.telegramplus.media.CoverImageHelper
import com.telegramplus.media.SubtitleConverter
import com.telegramplus.service.StreamProxyForegroundService
import com.telegramplus.service.TransferForegroundService
import com.telegramplus.telegram.TdLibManager
import com.telegramplus.telegram.TelegramSessionState
import com.telegramplus.telegram.TelegramVfsIndexSerializer
import com.telegramplus.util.DetectedMediaKind
import com.telegramplus.util.Formatters
import com.telegramplus.util.MediaTypeDetector
import com.telegramplus.util.MimeTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class FolderCrumb(
    val id: String,
    val name: String
)

enum class FileCategoryBadge(val label: String) {
    FOLDER("KLASÖR"),
    VIDEO("VİDEO"),
    AUDIO("SES"),
    IMAGE("FOTO"),
    APK("APK"),
    PDF("PDF"),
    ZIP("ZIP"),
    DOC("DOC"),
    FILE("DOSYA")
}

@Immutable
data class CloudFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val contentType: String,
    val category: FileCategoryBadge,
    val formattedSize: String,
    val formattedDuration: String?,
    val metaSummary: String,
    val highResThumbnailUrl: String?,
    val isFolder: Boolean,
    val isVideo: Boolean,
    val isAudio: Boolean,
    val isImage: Boolean,
    val isApk: Boolean,
    val watchProgressFraction: Float = 0f,
    val mediaItem: CloudMediaItem,
    val isChunked: Boolean = false,
    val telegramFile: TelegramVfsFileEntity? = null
)

@Immutable
data class PendingDownloadTarget(
    val fileName: String,
    val formattedSize: String,
    val item: CloudFileItem
)

@Immutable
data class BulkOperationProgress(
    val completed: Int,
    val total: Int,
    val label: String
)

@Immutable
data class ExplorerUiState(
    val breadcrumbs: List<FolderCrumb> = listOf(FolderCrumb("/", "TG TV+ Storage")),
    val files: List<CloudFileItem> = emptyList(),
    val recentFiles: List<RecentFileEntity> = emptyList(),
    val isLoading: Boolean = false,
    val isTrashMode: Boolean = false,
    val searchQuery: String = "",
    val errorMessage: String? = null,
    val pendingActionFileId: String? = null,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val bulkProgress: BulkOperationProgress? = null,
    val isSavingCover: Boolean = false
) {
    val currentFolder: FolderCrumb
        get() = breadcrumbs.lastOrNull() ?: FolderCrumb("/", "TG TV+ Storage")

    val currentFolderPath: String
        get() = currentFolder.id

    val selectedCount: Int
        get() = selectedIds.size

    val allSelected: Boolean
        get() = files.isNotEmpty() && selectedIds.size == files.size
}

@Immutable
data class ShareSheetState(
    val uris: List<Uri> = emptyList(),
    val resolvedFiles: List<ResolvedLocalFile> = emptyList(),
    val folderBreadcrumbs: List<FolderCrumb> = listOf(FolderCrumb("/", "TG TV+ Storage")),
    val subfolders: List<TelegramVfsFileEntity> = emptyList(),
    val isLoadingFolders: Boolean = false,
    val pendingCoverUri: Uri? = null
) {
    val isVisible: Boolean get() = uris.isNotEmpty()
    val totalBytes: Long get() = resolvedFiles.sumOf { it.sizeBytes }
    val currentFolder: FolderCrumb
        get() = folderBreadcrumbs.lastOrNull() ?: FolderCrumb("/", "TG TV+ Storage")
}

@Immutable
data class MediaViewerState(
    val activeVideo: CloudMediaItem? = null,
    val activeVideoCustomUrl: String? = null,
    val activeVideoIsTelegram: Boolean = true,
    val activeVideoInitialPositionMs: Long = 0L,
    val activeVideoSubtitleVtt: String? = null,
    val activeAudio: CloudMediaItem? = null,
    val activeAudioStreamUrl: String? = null,
    val activeAudioIsLocalVault: Boolean = false,
    val activeAudioInitialPositionMs: Long = 0L,
    val photoGallery: List<CloudMediaItem> = emptyList(),
    val photoStartIndex: Int = 0,
    val openingFileName: String? = null
)

sealed class TelegramTvUiEvent {
    data class ShowMessage(val text: String) : TelegramTvUiEvent()
    data class OpenLocalFile(val file: File, val mimeType: String) : TelegramTvUiEvent()
    data class OpenProxyExternalPlayer(
        val streamUrl: String,
        val mimeType: String,
        val fileName: String,
        val subtitleUrl: String? = null,
        val subtitleName: String? = null
    ) : TelegramTvUiEvent()
    data class SwitchRoute(val route: String) : TelegramTvUiEvent()
    data class OpenExternalUrl(val url: String) : TelegramTvUiEvent()
}

class TelegramTvViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TELEGRAM_ACCOUNT_KEY = "telegram"
    }

    private val app = application as TelegramTvApplication
    private val container = app.container

    val settings: StateFlow<AppSettings> = container.settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val telegramSession: StateFlow<TelegramSessionState> = combine(
        TdLibManager.authorizationState,
        settings
    ) { authState, appSettings ->
        TelegramSessionState.from(authState, appSettings)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TelegramSessionState())

    val telegramTotalStoredBytes: StateFlow<Long> = container.telegramVfsRepository.observeTotalStoredBytes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val allTelegramFiles: StateFlow<List<TelegramVfsFileEntity>> =
        container.telegramVfsRepository.observeAllByTrash(isTrash = false)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transfers: StateFlow<List<TransferTaskEntity>> = container.transferRepository.allTransfersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val telemetry: StateFlow<GlobalTransferTelemetry> = container.telemetryStore.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GlobalTransferTelemetry())

    val networkStatus: StateFlow<NetworkStatus> = container.networkMonitor.status
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NetworkStatus())

    val techLogs: StateFlow<List<TechLogEntry>> = container.logStore.logs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _explorer = MutableStateFlow(ExplorerUiState())
    val explorer: StateFlow<ExplorerUiState> = _explorer.asStateFlow()

    private val _shareSheet = MutableStateFlow(ShareSheetState())
    val shareSheet: StateFlow<ShareSheetState> = _shareSheet.asStateFlow()

    private val _mediaViewer = MutableStateFlow(MediaViewerState())
    val mediaViewer: StateFlow<MediaViewerState> = _mediaViewer.asStateFlow()

    val isTelegramBusy: StateFlow<Boolean> = TdLibManager.isBusy
    val isTelegramSyncing: StateFlow<Boolean> = container.telegramVfsRepository.isSyncing

    private val _telegramError = MutableStateFlow<String?>(null)
    val telegramError: StateFlow<String?> = _telegramError.asStateFlow()

    val offlineVaultItems: StateFlow<List<OfflineVaultEntity>> = container.offlineVaultManager.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val sessionSelectedProfileId = MutableStateFlow<String?>(null)
    private val userRequestedProfileSwitch = MutableStateFlow(false)

    val profiles: StateFlow<List<ProfileEntity>> = container.database.profileDao().observeAllProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProfile: StateFlow<ProfileEntity?> = combine(
        profiles,
        sessionSelectedProfileId
    ) { profs, selectedId ->
        if (selectedId.isNullOrBlank()) null
        else profs.firstOrNull { it.id == selectedId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val googleUser: StateFlow<GoogleAuthUser?> = container.firebaseCloudSyncManager.currentUser
    val cloudSyncStatus: StateFlow<CloudSyncStatus> = container.firebaseCloudSyncManager.syncStatus

    val activeWatchParty: StateFlow<WatchPartyRoom?> = container.watchPartyManager.activeRoom
    val watchPartyMessages: StateFlow<List<WatchPartyMessage>> = container.watchPartyManager.messages
    val watchPartyError: StateFlow<String?> = container.watchPartyManager.partyError

    private val _pendingDownloadTarget = MutableStateFlow<PendingDownloadTarget?>(null)
    val pendingDownloadTarget: StateFlow<PendingDownloadTarget?> = _pendingDownloadTarget.asStateFlow()

    private val _events = MutableSharedFlow<TelegramTvUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TelegramTvUiEvent> = _events.asSharedFlow()

    private var explorerObserverJob: Job? = null
    private var recentAndProgressJob: Job? = null
    private var latestTelegramEntries: List<TelegramVfsFileEntity> = emptyList()
    private var latestProgressMap: Map<String, PlaybackProgressEntity> = emptyMap()

    init {
        observeRecentAndPlayback()
        observeCurrentTelegramFolder()
        viewModelScope.launch {
            TdLibManager.lastError.collect { err ->
                _telegramError.value = err
            }
        }
        viewModelScope.launch {
            combine(
                googleUser,
                profiles,
                settings,
                sessionSelectedProfileId,
                userRequestedProfileSwitch
            ) { user, profList, appSettings, selectedId, explicitSwitch ->
                if (user == null || !selectedId.isNullOrBlank() || explicitSwitch || profList.isEmpty()) {
                    null
                } else {
                    val candidate = profList.firstOrNull { it.id == appSettings.activeProfileId }
                        ?: profList.singleOrNull()
                    if (candidate != null && candidate.pinHash.isNullOrBlank()) candidate.id else null
                }
            }.collect { autoProfileId ->
                if (!autoProfileId.isNullOrBlank() && sessionSelectedProfileId.value == null) {
                    sessionSelectedProfileId.value = autoProfileId
                }
            }
        }
    }

    private fun observeRecentAndPlayback() {
        recentAndProgressJob?.cancel()
        recentAndProgressJob = viewModelScope.launch {
            combine(
                container.database.recentAndPlaybackDao().observeRecentFiles(TELEGRAM_ACCOUNT_KEY),
                container.database.recentAndPlaybackDao().observePlaybackProgress(TELEGRAM_ACCOUNT_KEY)
            ) { recents, progress ->
                recents to progress.associateBy { it.fileId }
            }.collect { (recents, progressMap) ->
                latestProgressMap = progressMap
                _explorer.update { it.copy(recentFiles = recents) }
                recomputeDisplayedFiles()
            }
        }
    }

    private fun observeCurrentTelegramFolder() {
        explorerObserverJob?.cancel()
        val state = _explorer.value
        explorerObserverJob = viewModelScope.launch {
            val flow = when {
                state.searchQuery.isNotBlank() -> container.telegramVfsRepository.observeAllByTrash(isTrash = false)
                state.isTrashMode -> container.telegramVfsRepository.observeAllByTrash(isTrash = true)
                else -> container.telegramVfsRepository.observeFolder(state.currentFolderPath, isTrash = false)
            }
            flow.collect { entries ->
                val q = _explorer.value.searchQuery.trim()
                latestTelegramEntries = if (q.isNotBlank()) {
                    entries.filter { it.fileName.contains(q, ignoreCase = true) }
                } else {
                    entries
                }
                recomputeDisplayedFiles()
            }
        }
    }

    private fun recomputeDisplayedFiles() {
        viewModelScope.launch(Dispatchers.Default) {
            val sortOrder = settings.value.sortOrder
            val progressMap = latestProgressMap
            val items = latestTelegramEntries
                .map { entry ->
                    val progress = progressMap[entry.fileId]?.progressFraction ?: 0f
                    entry.toUiItem(progress)
                }
                .let { list -> sortCloudItems(list, sortOrder) }

            _explorer.update { state ->
                val existingIds = items.mapTo(HashSet()) { it.id }
                val prunedSel = state.selectedIds.intersect(existingIds)
                state.copy(
                    files = items,
                    isLoading = false,
                    selectedIds = prunedSel,
                    isSelectionMode = state.isSelectionMode && prunedSel.isNotEmpty()
                )
            }
        }
    }

    private fun sortCloudItems(items: List<CloudFileItem>, sortOrder: MediaSortOrder): List<CloudFileItem> {
        return items.sortedWith { a, b ->
            if (a.isFolder != b.isFolder) {
                return@sortedWith if (a.isFolder) -1 else 1
            }
            when (sortOrder) {
                MediaSortOrder.NAME_ASC -> a.name.compareTo(b.name, ignoreCase = true)
                MediaSortOrder.SIZE_DESC -> b.mediaItem.sizeLong.compareTo(a.mediaItem.sizeLong)
                MediaSortOrder.MODIFIED_DESC -> {
                    val aTime = a.telegramFile?.updatedAt ?: 0L
                    val bTime = b.telegramFile?.updatedAt ?: 0L
                    bTime.compareTo(aTime)
                }
            }
        }
    }

    // --- Explorer Navigation & Filtering ---

    fun refreshFiles() {
        viewModelScope.launch {
            _explorer.update { it.copy(isLoading = true, errorMessage = null) }
            if (telegramSession.value.isConnected) {
                syncTelegramVfsIndex()
            }
            observeCurrentTelegramFolder()
        }
    }

    fun updateSearchQuery(query: String) {
        _explorer.update { it.copy(searchQuery = query) }
        observeCurrentTelegramFolder()
    }

    fun setTrashMode(enabled: Boolean) {
        _explorer.update {
            it.copy(
                isTrashMode = enabled,
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
        observeCurrentTelegramFolder()
    }

    fun navigateToBreadcrumb(index: Int) {
        val crumbs = _explorer.value.breadcrumbs
        if (index !in crumbs.indices) return
        val next = crumbs.take(index + 1)
        _explorer.update {
            it.copy(
                breadcrumbs = next,
                isTrashMode = false,
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
        observeCurrentTelegramFolder()
    }

    fun navigateUpFolder(): Boolean {
        val state = _explorer.value
        if (state.isSelectionMode) {
            clearSelection()
            return true
        }
        if (state.searchQuery.isNotBlank()) {
            updateSearchQuery("")
            return true
        }
        if (state.isTrashMode) {
            setTrashMode(false)
            return true
        }
        if (state.breadcrumbs.size > 1) {
            navigateToBreadcrumb(state.breadcrumbs.size - 2)
            return true
        }
        return false
    }

    // --- Multi-Selection ---

    fun enterSelectionMode(item: CloudFileItem) {
        _explorer.update {
            it.copy(
                isSelectionMode = true,
                selectedIds = it.selectedIds + item.id
            )
        }
    }

    fun toggleSelection(itemId: String) {
        _explorer.update { state ->
            val next = if (itemId in state.selectedIds) {
                state.selectedIds - itemId
            } else {
                state.selectedIds + itemId
            }
            state.copy(
                selectedIds = next,
                isSelectionMode = next.isNotEmpty()
            )
        }
    }

    fun toggleSelectAll() {
        _explorer.update { state ->
            val allIds = state.files.map { it.id }.toSet()
            val next = if (state.selectedIds.size == allIds.size && allIds.isNotEmpty()) {
                emptySet()
            } else {
                allIds
            }
            state.copy(selectedIds = next, isSelectionMode = true)
        }
    }

    fun clearSelection() {
        _explorer.update { it.copy(isSelectionMode = false, selectedIds = emptySet()) }
    }

    fun bulkMoveToTrash() {
        val ids = _explorer.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            _explorer.update {
                it.copy(bulkProgress = BulkOperationProgress(0, ids.size, "Çöp kutusuna taşınıyor..."))
            }
            ids.forEachIndexed { idx, id ->
                runCatching { container.telegramVfsRepository.moveToTrash(id) }
                _explorer.update {
                    it.copy(bulkProgress = BulkOperationProgress(idx + 1, ids.size, "Çöp kutusuna taşınıyor..."))
                }
            }
            _explorer.update { it.copy(bulkProgress = null, isSelectionMode = false, selectedIds = emptySet()) }
            _events.emit(TelegramTvUiEvent.ShowMessage("${ids.size} öğe çöp kutusuna taşındı"))
        }
    }

    fun bulkRestoreFromTrash() {
        val ids = _explorer.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            _explorer.update {
                it.copy(bulkProgress = BulkOperationProgress(0, ids.size, "Geri yükleniyor..."))
            }
            ids.forEachIndexed { idx, id ->
                runCatching { container.telegramVfsRepository.restoreFromTrash(id) }
                _explorer.update {
                    it.copy(bulkProgress = BulkOperationProgress(idx + 1, ids.size, "Geri yükleniyor..."))
                }
            }
            _explorer.update { it.copy(bulkProgress = null, isSelectionMode = false, selectedIds = emptySet()) }
            _events.emit(TelegramTvUiEvent.ShowMessage("${ids.size} öğe geri yüklendi"))
        }
    }

    fun bulkDeletePermanently() {
        val ids = _explorer.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            _explorer.update {
                it.copy(bulkProgress = BulkOperationProgress(0, ids.size, "Kalıcı olarak siliniyor..."))
            }
            ids.forEachIndexed { idx, id ->
                runCatching { container.telegramVfsRepository.deletePermanently(id) }
                runCatching { container.directShareRepository.removeCloudFileDirectMeta(id) }
                _explorer.update {
                    it.copy(bulkProgress = BulkOperationProgress(idx + 1, ids.size, "Kalıcı olarak siliniyor..."))
                }
            }
            _explorer.update { it.copy(bulkProgress = null, isSelectionMode = false, selectedIds = emptySet()) }
            _events.emit(TelegramTvUiEvent.ShowMessage("${ids.size} öğe kalıcı olarak silindi"))
        }
    }

    // --- File Opening, Streaming & Playback ---

    fun openFileItem(item: CloudFileItem) {
        if (item.isFolder) {
            val tg = item.telegramFile
            val nextPath = if (tg != null) {
                TelegramVfsIndexSerializer.childFolderPath(tg.folderPath, tg.fileName)
            } else {
                TelegramVfsIndexSerializer.childFolderPath(_explorer.value.currentFolderPath, item.name)
            }
            _explorer.update { state ->
                state.copy(
                    breadcrumbs = state.breadcrumbs + FolderCrumb(nextPath, item.name),
                    isTrashMode = false,
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                    searchQuery = ""
                )
            }
            observeCurrentTelegramFolder()
            return
        }

        val tgFile = item.telegramFile ?: return
        recordRecentFile(tgFile, item.mediaItem.thumbnailLink)

        when {
            item.isVideo -> openTelegramVideo(item)
            item.isAudio -> openTelegramAudio(item)
            item.isImage -> openTelegramPhotoGallery(item)
            else -> requestDownloadItem(item)
        }
    }

    private fun openTelegramVideo(item: CloudFileItem) {
        val tgFile = item.telegramFile ?: return
        viewModelScope.launch {
            _mediaViewer.update { it.copy(openingFileName = item.name) }
            try {
                val cachedVault = container.offlineVaultManager.getExistingVaultForTelegramFile(tgFile.fileId)
                val ghMeta = if (tgFile.fileId.startsWith("gh_")) {
                    val snap = container.directShareRepository.store.readSnapshot()
                    snap.fileLinksByFileId[tgFile.fileId]?.takeIf { it.isLinkActive(snap.isRepoPrivate) }
                } else null
                val streamUrl: String
                val isTelegramStream: Boolean
                if (cachedVault != null) {
                    StreamProxyForegroundService.start(app, item.name)
                    streamUrl = container.streamProxyServer.registerVaultStreamAndBuildUrl(
                        vaultId = cachedVault.id,
                        fileName = cachedVault.fileName,
                        mimeType = cachedVault.mimeType,
                        fileSize = cachedVault.sizeBytes,
                        localFilePath = cachedVault.localFilePath,
                        keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
                    )
                    isTelegramStream = false
                } else if (ghMeta != null) {
                    streamUrl = ghMeta.directUrl
                    isTelegramStream = false
                } else {
                    if (tgFile.fileId.startsWith("gh_")) {
                        _mediaViewer.update { it.copy(openingFileName = null) }
                        _events.emit(TelegramTvUiEvent.ShowMessage("Bu direkt link dosyasının 24 saatlik süresi dolmuş."))
                        return@launch
                    }
                    StreamProxyForegroundService.start(app, item.name)
                    if (telegramSession.value.isConnected) {
                        TdLibManager.awaitReadyIfConfigured(8_000L)
                    }
                    streamUrl = container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                        vfsFileId = tgFile.fileId,
                        fileName = tgFile.fileName,
                        mimeType = item.mimeType,
                        fileSize = tgFile.totalSize
                    )
                    isTelegramStream = true
                }
                val progress = container.database.recentAndPlaybackDao().getPlaybackProgress(
                    PlaybackProgressEntity.buildKey(TELEGRAM_ACCOUNT_KEY, tgFile.fileId)
                )
                val resumePos = if (progress != null && progress.shouldResume) progress.positionMs else 0L
                val subVtt = loadSavedSubtitleVtt(tgFile.fileId)

                _mediaViewer.update {
                    it.copy(
                        activeVideo = item.mediaItem,
                        activeVideoCustomUrl = streamUrl,
                        activeVideoIsTelegram = isTelegramStream,
                        activeVideoInitialPositionMs = resumePos,
                        activeVideoSubtitleVtt = subVtt,
                        openingFileName = null
                    )
                }
            } catch (e: Exception) {
                _mediaViewer.update { it.copy(openingFileName = null) }
                _events.emit(TelegramTvUiEvent.ShowMessage("Video açılamadı: ${e.message}"))
            }
        }
    }

    private fun openTelegramAudio(item: CloudFileItem) {
        val tgFile = item.telegramFile ?: return
        viewModelScope.launch {
            _mediaViewer.update { it.copy(openingFileName = item.name) }
            try {
                val cachedVault = container.offlineVaultManager.getExistingVaultForTelegramFile(tgFile.fileId)
                val ghMeta = if (tgFile.fileId.startsWith("gh_")) {
                    val snap = container.directShareRepository.store.readSnapshot()
                    snap.fileLinksByFileId[tgFile.fileId]?.takeIf { it.isLinkActive(snap.isRepoPrivate) }
                } else null
                val streamUrl: String
                val isLocalVault: Boolean
                if (cachedVault != null) {
                    StreamProxyForegroundService.start(app, item.name)
                    streamUrl = container.streamProxyServer.registerVaultStreamAndBuildUrl(
                        vaultId = cachedVault.id,
                        fileName = cachedVault.fileName,
                        mimeType = cachedVault.mimeType,
                        fileSize = cachedVault.sizeBytes,
                        localFilePath = cachedVault.localFilePath,
                        keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
                    )
                    isLocalVault = true
                } else if (ghMeta != null) {
                    streamUrl = ghMeta.directUrl
                    isLocalVault = false
                } else {
                    if (tgFile.fileId.startsWith("gh_")) {
                        _mediaViewer.update { it.copy(openingFileName = null) }
                        _events.emit(TelegramTvUiEvent.ShowMessage("Bu direkt link dosyasının 24 saatlik süresi dolmuş."))
                        return@launch
                    }
                    StreamProxyForegroundService.start(app, item.name)
                    if (telegramSession.value.isConnected) {
                        TdLibManager.awaitReadyIfConfigured(8_000L)
                    }
                    streamUrl = container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                        vfsFileId = tgFile.fileId,
                        fileName = tgFile.fileName,
                        mimeType = item.mimeType,
                        fileSize = tgFile.totalSize
                    )
                    isLocalVault = false
                }
                val progress = container.database.recentAndPlaybackDao().getPlaybackProgress(
                    PlaybackProgressEntity.buildKey(TELEGRAM_ACCOUNT_KEY, tgFile.fileId)
                )
                val resumePos = if (progress != null && progress.shouldResume) progress.positionMs else 0L

                _mediaViewer.update {
                    it.copy(
                        activeAudio = item.mediaItem,
                        activeAudioStreamUrl = streamUrl,
                        activeAudioIsLocalVault = isLocalVault,
                        activeAudioInitialPositionMs = resumePos,
                        openingFileName = null
                    )
                }
            } catch (e: Exception) {
                _mediaViewer.update { it.copy(openingFileName = null) }
                _events.emit(TelegramTvUiEvent.ShowMessage("Ses dosyası açılamadı: ${e.message}"))
            }
        }
    }

    private fun openTelegramPhotoGallery(target: CloudFileItem) {
        val images = _explorer.value.files.filter { it.isImage }
        val snap = container.directShareRepository.store.readSnapshot()
        val galleryItems = images.mapNotNull { item ->
            val ghUrl = if (item.id.startsWith("gh_")) {
                snap.fileLinksByFileId[item.id]?.takeIf { it.isLinkActive(snap.isRepoPrivate) }?.directUrl
            } else null
            if (item.id.startsWith("gh_") && ghUrl.isNullOrBlank()) {
                null
            } else {
                val streamUrl = ghUrl
                    ?: item.mediaItem.thumbnailLink
                    ?: container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                        vfsFileId = item.id,
                        fileName = item.name,
                        mimeType = item.mimeType,
                        fileSize = item.mediaItem.sizeLong
                    )
                item.mediaItem.copy(thumbnailLink = streamUrl)
            }
        }
        if (galleryItems.isEmpty() && target.id.startsWith("gh_")) {
            viewModelScope.launch {
                _events.emit(TelegramTvUiEvent.ShowMessage("Bu direkt link dosyasının 24 saatlik süresi dolmuş."))
            }
            return
        }
        val startIdx = galleryItems.indexOfFirst { it.id == target.id }.coerceAtLeast(0)
        _mediaViewer.update {
            it.copy(
                photoGallery = galleryItems.ifEmpty { listOf(target.mediaItem) },
                photoStartIndex = startIdx
            )
        }
    }

    fun openRecentFile(recent: RecentFileEntity) {
        viewModelScope.launch {
            val tgFile = container.telegramVfsRepository.getByFileId(recent.fileId)
            if (tgFile != null) {
                openFileItem(tgFile.toUiItem())
            } else {
                _events.emit(TelegramTvUiEvent.ShowMessage("Dosya arşivde bulunamadı"))
            }
        }
    }

    fun clearRecentFiles() {
        viewModelScope.launch {
            container.database.recentAndPlaybackDao().clearRecentForAccount(TELEGRAM_ACCOUNT_KEY)
        }
    }

    private fun recordRecentFile(tgFile: TelegramVfsFileEntity, thumbUrl: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            container.database.recentAndPlaybackDao().upsertRecent(
                RecentFileEntity(
                    recordKey = RecentFileEntity.buildKey(TELEGRAM_ACCOUNT_KEY, tgFile.fileId),
                    accountEmail = TELEGRAM_ACCOUNT_KEY,
                    fileId = tgFile.fileId,
                    fileName = tgFile.fileName,
                    mimeType = MimeTypeResolver.resolve(tgFile.fileName, tgFile.mimeType),
                    sizeBytes = tgFile.totalSize,
                    thumbnailUrl = thumbUrl,
                    openedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun refreshActiveVideoStreamUrl(): String? {
        val active = _mediaViewer.value.activeVideo ?: return null
        val cachedVault = container.offlineVaultManager.getById(active.id)
            ?: container.offlineVaultManager.getExistingVaultForTelegramFile(active.id)
        if (cachedVault != null && File(cachedVault.localFilePath).exists()) {
            StreamProxyForegroundService.start(app, cachedVault.fileName)
            val refreshedVault = container.streamProxyServer.registerVaultStreamAndBuildUrl(
                vaultId = cachedVault.id,
                fileName = cachedVault.fileName,
                mimeType = cachedVault.mimeType,
                fileSize = cachedVault.sizeBytes,
                localFilePath = cachedVault.localFilePath,
                keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
            )
            _mediaViewer.update { it.copy(activeVideoCustomUrl = refreshedVault, activeVideoIsTelegram = false) }
            return refreshedVault
        }
        if (telegramSession.value.isConnected) {
            TdLibManager.awaitReadyIfConfigured(10_000L)
        }
        val tgFile = container.telegramVfsRepository.getByFileId(active.id) ?: return _mediaViewer.value.activeVideoCustomUrl
        StreamProxyForegroundService.start(app, tgFile.fileName)
        val refreshed = container.streamProxyServer.registerTelegramStreamAndBuildUrl(
            vfsFileId = tgFile.fileId,
            fileName = tgFile.fileName,
            mimeType = MimeTypeResolver.resolve(tgFile.fileName, tgFile.mimeType),
            fileSize = tgFile.totalSize
        )
        _mediaViewer.update { it.copy(activeVideoCustomUrl = refreshed) }
        return refreshed
    }

    fun savePlaybackProgress(fileId: String, positionMs: Long, durationMs: Long) {
        if (positionMs < 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            container.database.recentAndPlaybackDao().upsertPlaybackProgress(
                PlaybackProgressEntity(
                    recordKey = PlaybackProgressEntity.buildKey(TELEGRAM_ACCOUNT_KEY, fileId),
                    accountEmail = TELEGRAM_ACCOUNT_KEY,
                    fileId = fileId,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    updatedAt = System.currentTimeMillis()
                )
            )
            container.firebaseCloudSyncManager.scheduleAutoBackup()
        }
    }

    fun handleExplorerMediaAutoDelete(fileId: String) {
        if (fileId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            if (!container.settingsStore.current().autoDeleteCompletedDownloads) return@launch
            val deleted = container.offlineVaultManager.deleteCachedMediaBySourceIds(listOf(fileId))
            if (deleted.isNotEmpty()) {
                container.autoDeleteToastEvents.tryEmit("İzlenen indirilen içerik otomatik olarak silindi")
            }
        }
    }

    fun closeVideoPlayer() {
        _mediaViewer.update {
            it.copy(
                activeVideo = null,
                activeVideoCustomUrl = null,
                activeVideoInitialPositionMs = 0L,
                activeVideoSubtitleVtt = null
            )
        }
    }

    fun closeAudioPlayer() {
        _mediaViewer.update {
            it.copy(
                activeAudio = null,
                activeAudioStreamUrl = null,
                activeAudioIsLocalVault = false,
                activeAudioInitialPositionMs = 0L
            )
        }
    }

    fun handOffActiveVideoToAudio(file: CloudMediaItem, streamUrl: String, positionMs: Long) {
        val currentIsTelegram = _mediaViewer.value.activeVideoIsTelegram
        val isLocalVault = !currentIsTelegram &&
            (streamUrl.contains("vaultId=", ignoreCase = true) ||
                streamUrl.startsWith("file://") ||
                streamUrl.startsWith("/"))
        _mediaViewer.update {
            it.copy(
                activeVideo = null,
                activeVideoCustomUrl = null,
                activeVideoInitialPositionMs = 0L,
                activeVideoSubtitleVtt = null,
                activeAudio = file,
                activeAudioStreamUrl = streamUrl,
                activeAudioIsLocalVault = isLocalVault,
                activeAudioInitialPositionMs = positionMs.coerceAtLeast(0L)
            )
        }
    }

    fun closePhotoGallery() {
        _mediaViewer.update { it.copy(photoGallery = emptyList(), photoStartIndex = 0) }
    }

    fun openInExternalPlayer(item: CloudFileItem) {
        val tgFile = item.telegramFile ?: return
        viewModelScope.launch {
            if (tgFile.fileId.startsWith("gh_")) {
                val snap = container.directShareRepository.store.readSnapshot()
                val ghMeta = snap.fileLinksByFileId[tgFile.fileId]?.takeIf { it.isLinkActive(snap.isRepoPrivate) }
                if (ghMeta == null) {
                    _events.emit(TelegramTvUiEvent.ShowMessage("Bu direkt link dosyasının 24 saatlik süresi dolmuş."))
                    return@launch
                }
                _events.emit(
                    TelegramTvUiEvent.OpenProxyExternalPlayer(
                        streamUrl = ghMeta.directUrl,
                        mimeType = item.mimeType,
                        fileName = tgFile.fileName
                    )
                )
                return@launch
            }
            if (telegramSession.value.isConnected) {
                TdLibManager.awaitReadyIfConfigured(8_000L)
            }
            StreamProxyForegroundService.start(app, tgFile.fileName)
            val streamUrl = container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                vfsFileId = tgFile.fileId,
                fileName = tgFile.fileName,
                mimeType = item.mimeType,
                fileSize = tgFile.totalSize
            )
            _events.emit(
                TelegramTvUiEvent.OpenProxyExternalPlayer(
                    streamUrl = streamUrl,
                    mimeType = item.mimeType,
                    fileName = tgFile.fileName
                )
            )
        }
    }

    // --- Offline Vault ---

    fun openOfflineVaultItem(item: OfflineVaultEntity) {
        val file = File(item.localFilePath)
        if (!file.exists()) {
            viewModelScope.launch {
                _events.emit(TelegramTvUiEvent.ShowMessage("Çevrimdışı kasa dosyası diskte bulunamadı"))
            }
            return
        }
        viewModelScope.launch {
            val media = CloudMediaItem(
                id = item.id,
                name = item.fileName,
                mimeType = item.mimeType,
                size = item.sizeBytes.toString()
            )
            val isEncryptedVault = item.localFilePath.endsWith(".tgv", ignoreCase = true)
            val detectedKind = if (isEncryptedVault) {
                MediaTypeDetector.detect(fileName = item.fileName, mimeType = item.mimeType)
            } else {
                MediaTypeDetector.detectFromLocalUriOrMetadata(
                    context = app,
                    uriString = file.absolutePath,
                    fileName = item.fileName,
                    mimeType = item.mimeType
                )
            }
            when (detectedKind) {
                DetectedMediaKind.VIDEO -> {
                    StreamProxyForegroundService.start(app, item.fileName)
                    val streamUrl = if (isEncryptedVault) {
                        container.streamProxyServer.registerVaultStreamAndBuildUrl(
                            vaultId = item.id,
                            fileName = item.fileName,
                            mimeType = item.mimeType,
                            fileSize = item.sizeBytes,
                            localFilePath = item.localFilePath,
                            keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
                        )
                    } else {
                        Uri.fromFile(file).toString()
                    }
                    _mediaViewer.update {
                        it.copy(
                            activeVideo = media,
                            activeVideoCustomUrl = streamUrl,
                            activeVideoIsTelegram = false,
                            activeVideoInitialPositionMs = 0L,
                            activeVideoSubtitleVtt = loadSavedSubtitleVtt(item.sourceFileId)
                        )
                    }
                }
                DetectedMediaKind.AUDIO -> {
                    StreamProxyForegroundService.start(app, item.fileName)
                    val streamUrl = if (isEncryptedVault) {
                        container.streamProxyServer.registerVaultStreamAndBuildUrl(
                            vaultId = item.id,
                            fileName = item.fileName,
                            mimeType = item.mimeType,
                            fileSize = item.sizeBytes,
                            localFilePath = item.localFilePath,
                            keyBytes = container.offlineVaultManager.getOrCreateMasterKey()
                        )
                    } else {
                        Uri.fromFile(file).toString()
                    }
                    _mediaViewer.update {
                        it.copy(
                            activeAudio = media,
                            activeAudioStreamUrl = streamUrl,
                            activeAudioIsLocalVault = true,
                            activeAudioInitialPositionMs = 0L
                        )
                    }
                }
                DetectedMediaKind.IMAGE -> {
                    val uri = Uri.fromFile(file).toString()
                    _mediaViewer.update {
                        it.copy(
                            photoGallery = listOf(media.copy(thumbnailLink = uri)),
                            photoStartIndex = 0
                        )
                    }
                }
                DetectedMediaKind.OTHER -> {
                    _events.emit(TelegramTvUiEvent.OpenLocalFile(file, item.mimeType))
                }
            }
        }
    }

    fun deleteOfflineVaultItem(item: OfflineVaultEntity) {
        viewModelScope.launch {
            container.offlineVaultManager.deleteVaultItem(item)
            _events.emit(TelegramTvUiEvent.ShowMessage("\"${item.fileName}\" çevrimdışı kasadan silindi"))
        }
    }

    // --- Downloads (Uygulama İçi Şifreli .tgv Kasa) ---

    fun requestDownloadItem(item: CloudFileItem) {
        if (item.isFolder) return
        val tgFile = item.telegramFile ?: return
        if (tgFile.fileId.startsWith("gh_")) {
            viewModelScope.launch {
                val snap = container.directShareRepository.store.readSnapshot()
                val meta = snap.fileLinksByFileId[tgFile.fileId]
                if (meta != null && meta.isLinkActive(snap.isRepoPrivate)) {
                    _events.emit(TelegramTvUiEvent.OpenExternalUrl(meta.directUrl))
                } else {
                    _events.emit(
                        TelegramTvUiEvent.ShowMessage(
                            "Direkt link süresi dolmuş veya depo Private modda. Yeniden paylaşmak için dosyayı tekrar yükleyin."
                        )
                    )
                }
            }
            return
        }
        downloadTelegramFileIdToVault(tgFile.fileId)
    }

    fun requestDownloadMedia(media: CloudMediaItem) {
        downloadTelegramFileIdToVault(media.id)
    }

    fun downloadTelegramFileIdToVault(fileId: String) {
        if (fileId.isBlank()) return
        viewModelScope.launch {
            val tgFile = container.telegramVfsRepository.getByFileId(fileId)
            if (tgFile == null) {
                _events.emit(TelegramTvUiEvent.ShowMessage("İndirilecek Telegram dosyası bulunamadı"))
                return@launch
            }
            val alreadyCached = container.offlineVaultManager.getExistingVaultForTelegramFile(fileId)
            if (alreadyCached != null) {
                _events.emit(TelegramTvUiEvent.ShowMessage("\"${tgFile.fileName}\" zaten çevrimdışı kasada kayıtlı"))
                return@launch
            }
            val hasActiveTask = transfers.value.any { task ->
                task.directionEnum == com.telegramplus.data.local.TransferDirection.DOWNLOAD &&
                    (task.telegramFileId == fileId || task.driveFileId == fileId) &&
                    !task.statusEnum.isTerminal
            }
            if (hasActiveTask) {
                _events.emit(TelegramTvUiEvent.ShowMessage("\"${tgFile.fileName}\" zaten indiriliyor"))
                return@launch
            }
            val session = telegramSession.value
            val label = session.userDisplayName.ifBlank { session.phoneNumber.ifBlank { "Telegram" } }
            container.transferRepository.enqueueTelegramDownload(
                telegramLabel = label,
                file = tgFile,
                downloadMode = DownloadMode.APP_OFFLINE_VAULT
            )
            TransferForegroundService.startQueue(app)
            _events.emit(TelegramTvUiEvent.ShowMessage("\"${tgFile.fileName}\" şifreli çevrimdışı indirmeye alındı"))
        }
    }

    fun downloadTelegramFilesBatchToVault(fileIds: List<String>) {
        val uniqueIds = fileIds.filter { it.isNotBlank() }.distinct()
        if (uniqueIds.isEmpty()) return
        viewModelScope.launch {
            val session = telegramSession.value
            val label = session.userDisplayName.ifBlank { session.phoneNumber.ifBlank { "Telegram" } }
            var queuedCount = 0
            for (fileId in uniqueIds) {
                val cached = container.offlineVaultManager.getExistingVaultForTelegramFile(fileId)
                if (cached != null) continue
                val alreadyActive = transfers.value.any { task ->
                    task.directionEnum == com.telegramplus.data.local.TransferDirection.DOWNLOAD &&
                        (task.telegramFileId == fileId || task.driveFileId == fileId) &&
                        !task.statusEnum.isTerminal
                }
                if (alreadyActive) continue
                val tgFile = container.telegramVfsRepository.getByFileId(fileId) ?: continue
                container.transferRepository.enqueueTelegramDownload(
                    telegramLabel = label,
                    file = tgFile,
                    downloadMode = DownloadMode.APP_OFFLINE_VAULT
                )
                queuedCount++
            }
            if (queuedCount > 0) {
                TransferForegroundService.startQueue(app)
                _events.emit(TelegramTvUiEvent.ShowMessage("$queuedCount içerik şifreli kasaya indirilmeye başlandı"))
            } else {
                _events.emit(TelegramTvUiEvent.ShowMessage("Tüm seçili içerikler zaten çevrimdışı kasada veya kuyrukta"))
            }
        }
    }

    fun cancelActiveDownloadForFile(fileId: String) {
        if (fileId.isBlank()) return
        val activeTask = transfers.value.firstOrNull { task ->
            task.directionEnum == com.telegramplus.data.local.TransferDirection.DOWNLOAD &&
                (task.telegramFileId == fileId || task.driveFileId == fileId) &&
                !task.statusEnum.isTerminal
        } ?: return
        TransferForegroundService.cancelTask(app, activeTask.id)
    }

    fun confirmDownloadMode(@Suppress("UNUSED_PARAMETER") mode: DownloadMode) {
        val target = _pendingDownloadTarget.value ?: return
        _pendingDownloadTarget.value = null
        val tgFile = target.item.telegramFile ?: return
        downloadTelegramFileIdToVault(tgFile.fileId)
    }

    fun dismissDownloadChoice() {
        _pendingDownloadTarget.value = null
    }

    // --- Folder & File CRUD (Telegrive VFS) ---

    fun createFolder(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val parentPath = _explorer.value.currentFolderPath
        viewModelScope.launch {
            runCatching {
                container.telegramVfsRepository.createFolder(parentPath, clean)
            }.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Klasör oluşturuldu: $clean"))
            }.onFailure { e ->
                _events.emit(TelegramTvUiEvent.ShowMessage("Klasör oluşturulamadı: ${e.message}"))
            }
        }
    }

    fun renameFile(item: CloudFileItem, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _explorer.update { it.copy(pendingActionFileId = item.id) }
            runCatching {
                container.telegramVfsRepository.renameEntry(item.id, clean)
            }.onSuccess {
                _explorer.update { it.copy(pendingActionFileId = null) }
                _mediaViewer.update { mv ->
                    mv.copy(
                        activeVideo = mv.activeVideo?.let { v -> if (v.id == item.id) v.copy(name = clean) else v },
                        activeAudio = mv.activeAudio?.let { a -> if (a.id == item.id) a.copy(name = clean) else a }
                    )
                }
                _events.emit(TelegramTvUiEvent.ShowMessage("Yeniden adlandırıldı: $clean"))
            }.onFailure { e ->
                _explorer.update { it.copy(pendingActionFileId = null) }
                _events.emit(TelegramTvUiEvent.ShowMessage("Yeniden adlandırılamadı: ${e.message}"))
            }
        }
    }

    fun toggleTelegramStar(item: CloudFileItem) {
        viewModelScope.launch {
            _explorer.update { it.copy(pendingActionFileId = item.id) }
            runCatching { container.telegramVfsRepository.toggleStar(item.id) }
                .onSuccess { starred ->
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    val msg = if (starred) "\"${item.name}\" yıldızlandı" else "\"${item.name}\" yıldızı kaldırıldı"
                    _events.emit(TelegramTvUiEvent.ShowMessage(msg))
                }
                .onFailure { e ->
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    _events.emit(TelegramTvUiEvent.ShowMessage("Yıldız güncellenemedi: ${e.message}"))
                }
        }
    }

    fun moveTelegramEntry(item: CloudFileItem, targetFolderId: String, targetFolderPath: String) {
        viewModelScope.launch {
            _explorer.update { it.copy(pendingActionFileId = item.id) }
            runCatching {
                container.telegramVfsRepository.moveToFolder(item.id, targetFolderId, targetFolderPath)
            }.onSuccess {
                _explorer.update { it.copy(pendingActionFileId = null) }
                val destLabel = if (targetFolderPath == "/") "TG TV+ Storage" else targetFolderPath
                _events.emit(TelegramTvUiEvent.ShowMessage("\"${item.name}\" taşındı → $destLabel"))
            }.onFailure { e ->
                _explorer.update { it.copy(pendingActionFileId = null) }
                _events.emit(TelegramTvUiEvent.ShowMessage("Taşınamadı: ${e.message}"))
            }
        }
    }

    suspend fun listTelegramFoldersForMove(): List<TelegramVfsFileEntity> {
        return runCatching { container.telegramVfsRepository.getAllFolders() }.getOrDefault(emptyList())
    }

    fun moveToTrash(item: CloudFileItem) {
        viewModelScope.launch {
            _explorer.update { it.copy(pendingActionFileId = item.id) }
            runCatching { container.telegramVfsRepository.moveToTrash(item.id) }
                .onSuccess {
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    _events.emit(TelegramTvUiEvent.ShowMessage("\"${item.name}\" çöp kutusuna taşındı"))
                }
                .onFailure { e ->
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    _events.emit(TelegramTvUiEvent.ShowMessage("Taşınamadı: ${e.message}"))
                }
        }
    }

    fun restoreFromTrash(item: CloudFileItem) {
        viewModelScope.launch {
            _explorer.update { it.copy(pendingActionFileId = item.id) }
            runCatching { container.telegramVfsRepository.restoreFromTrash(item.id) }
                .onSuccess {
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    _events.emit(TelegramTvUiEvent.ShowMessage("\"${item.name}\" geri yüklendi"))
                }
                .onFailure { e ->
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    _events.emit(TelegramTvUiEvent.ShowMessage("Geri yüklenemedi: ${e.message}"))
                }
        }
    }

    suspend fun resolveCurrentParentFolderId(): String {
        return runCatching {
            container.telegramVfsRepository.resolveFolderIdByPath(_explorer.value.currentFolderPath)
        }.getOrDefault("root")
    }

    fun deletePermanently(item: CloudFileItem) {
        viewModelScope.launch {
            _explorer.update { it.copy(pendingActionFileId = item.id) }
            runCatching { container.telegramVfsRepository.deletePermanently(item.id) }
                .onSuccess {
                    runCatching { container.directShareRepository.removeCloudFileDirectMeta(item.id) }
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    _events.emit(TelegramTvUiEvent.ShowMessage("\"${item.name}\" kalıcı olarak silindi"))
                }
                .onFailure { e ->
                    _explorer.update { it.copy(pendingActionFileId = null) }
                    _events.emit(TelegramTvUiEvent.ShowMessage("Silinemedi: ${e.message}"))
                }
        }
    }

    fun deleteMediaPermanently(media: CloudMediaItem) {
        viewModelScope.launch {
            runCatching { container.telegramVfsRepository.deletePermanently(media.id) }
                .onSuccess { _events.emit(TelegramTvUiEvent.ShowMessage("\"${media.name}\" kalıcı olarak silindi")) }
                .onFailure { e -> _events.emit(TelegramTvUiEvent.ShowMessage("Silinemedi: ${e.message}")) }
        }
    }

    fun moveMediaToTrash(media: CloudMediaItem) {
        viewModelScope.launch {
            runCatching { container.telegramVfsRepository.moveToTrash(media.id) }
                .onSuccess { _events.emit(TelegramTvUiEvent.ShowMessage("\"${media.name}\" çöp kutusuna taşındı")) }
                .onFailure { e -> _events.emit(TelegramTvUiEvent.ShowMessage("Taşınamadı: ${e.message}")) }
        }
    }

    fun restoreMediaFromTrash(media: CloudMediaItem) {
        viewModelScope.launch {
            runCatching { container.telegramVfsRepository.restoreFromTrash(media.id) }
                .onSuccess { _events.emit(TelegramTvUiEvent.ShowMessage("\"${media.name}\" geri yüklendi")) }
                .onFailure { e -> _events.emit(TelegramTvUiEvent.ShowMessage("Geri yüklenemedi: ${e.message}")) }
        }
    }

    // --- Local Cover & Subtitle Sidecars for Telegrive Explorer Videos ---

    private fun customCoverFile(fileId: String): File {
        val dir = File(app.filesDir, "custom_covers").apply { mkdirs() }
        return File(dir, "tg_cover_$fileId.jpg")
    }

    private fun subtitleVttFile(fileId: String): File {
        val dir = File(app.filesDir, "subtitles").apply { mkdirs() }
        return File(dir, "$fileId.vtt")
    }

    private fun subtitleNameFile(fileId: String): File {
        val dir = File(app.filesDir, "subtitles").apply { mkdirs() }
        return File(dir, "$fileId.name")
    }

    private fun loadSavedSubtitleVtt(fileId: String): String? {
        val f = subtitleVttFile(fileId)
        return if (f.exists() && f.length() > 0L) runCatching { f.readText(Charsets.UTF_8) }.getOrNull() else null
    }

    private fun loadSavedSubtitleName(fileId: String): String? {
        val f = subtitleNameFile(fileId)
        return if (f.exists()) runCatching { f.readText(Charsets.UTF_8).trim() }.getOrNull()?.takeIf { it.isNotBlank() } else null
    }

    fun hasCustomCover(fileId: String): Boolean = customCoverFile(fileId).let { it.exists() && it.length() > 0L }

    fun saveVideoCoverFromUri(target: CloudMediaItem, imageUri: Uri, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _explorer.update { it.copy(isSavingCover = true) }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = app.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                        ?: error("Görsel okunamadı")
                    val prepared = CoverImageHelper.prepareCoverFromBytes(bytes)
                    customCoverFile(target.id).writeBytes(prepared.fullJpegBytes)
                }
            }
            _explorer.update { it.copy(isSavingCover = false) }
            res.onSuccess {
                recomputeDisplayedFiles()
                _events.emit(TelegramTvUiEvent.ShowMessage("Video kapağı kaydedildi"))
                onDone()
            }.onFailure { e ->
                _events.emit(TelegramTvUiEvent.ShowMessage("Kapak kaydedilemedi: ${e.message}"))
            }
        }
    }

    fun saveVideoCoverFromBitmap(target: CloudMediaItem, bitmap: Bitmap, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _explorer.update { it.copy(isSavingCover = true) }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val prepared = CoverImageHelper.prepareCoverFromBitmap(bitmap)
                    customCoverFile(target.id).writeBytes(prepared.fullJpegBytes)
                }
            }
            _explorer.update { it.copy(isSavingCover = false) }
            res.onSuccess {
                recomputeDisplayedFiles()
                _events.emit(TelegramTvUiEvent.ShowMessage("Sahneden yakalanan kapak kaydedildi"))
                onDone()
            }.onFailure { e ->
                _events.emit(TelegramTvUiEvent.ShowMessage("Kapak kaydedilemedi: ${e.message}"))
            }
        }
    }

    fun removeVideoCover(target: CloudMediaItem, onDone: () -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { customCoverFile(target.id).delete() }
            recomputeDisplayedFiles()
            _events.emit(TelegramTvUiEvent.ShowMessage("Video kapağı kaldırıldı"))
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun attachSubtitle(target: CloudMediaItem, uri: Uri, fileName: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Altyazı dosyası okunamadı")
                    val vtt = SubtitleConverter.convertToWebVtt(bytes, fileName)
                    subtitleVttFile(target.id).writeText(vtt, Charsets.UTF_8)
                    subtitleNameFile(target.id).writeText(fileName, Charsets.UTF_8)
                    vtt
                }
            }
            res.onSuccess { vtt ->
                _mediaViewer.update { viewer ->
                    if (viewer.activeVideo?.id == target.id) {
                        val updatedProps = (viewer.activeVideo.properties.orEmpty()) + ("linkedSubtitleName" to fileName)
                        viewer.copy(
                            activeVideo = viewer.activeVideo.copy(properties = updatedProps),
                            activeVideoSubtitleVtt = vtt
                        )
                    } else viewer
                }
                recomputeDisplayedFiles()
                _events.emit(TelegramTvUiEvent.ShowMessage("Altyazı bağlandı: $fileName"))
            }.onFailure { e ->
                _events.emit(TelegramTvUiEvent.ShowMessage("Altyazı yüklenemedi: ${e.message}"))
            }
        }
    }

    fun removeLinkedSubtitle(target: CloudMediaItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { subtitleVttFile(target.id).delete() }
                runCatching { subtitleNameFile(target.id).delete() }
            }
            _mediaViewer.update { viewer ->
                if (viewer.activeVideo?.id == target.id) {
                    val updatedProps = viewer.activeVideo.properties.orEmpty() - "linkedSubtitleName"
                    viewer.copy(
                        activeVideo = viewer.activeVideo.copy(properties = updatedProps),
                        activeVideoSubtitleVtt = null
                    )
                } else viewer
            }
            recomputeDisplayedFiles()
            _events.emit(TelegramTvUiEvent.ShowMessage("Altyazı bağlantısı kaldırıldı"))
        }
    }

    // --- Share & Upload Routing (Telegram Bulutu) ---

    fun handleIncomingShareUris(uris: List<Uri>) {
        requestUploadWithRouting(uris)
    }

    fun requestUploadWithRouting(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val resolved = container.transferRepository.resolveLocalFiles(uris)
            if (resolved.isEmpty()) {
                _events.emit(TelegramTvUiEvent.ShowMessage("Seçilen geçerli dosya bulunamadı"))
                return@launch
            }
            val currentCrumbs = _explorer.value.breadcrumbs
            _shareSheet.value = ShareSheetState(
                uris = uris,
                resolvedFiles = resolved,
                folderBreadcrumbs = currentCrumbs,
                isLoadingFolders = true
            )
            loadShareSubfolders(currentCrumbs.lastOrNull()?.id ?: "/")
        }
    }

    fun requestFolderUploadWithRouting(treeUri: Uri) {
        viewModelScope.launch {
            val uris = container.transferRepository.scanTreeForValidUploadUris(treeUri)
            if (uris.isEmpty()) {
                _events.emit(TelegramTvUiEvent.ShowMessage("Seçilen klasörde yüklenecek dosya bulunamadı"))
                return@launch
            }
            requestUploadWithRouting(uris)
        }
    }

    private fun loadShareSubfolders(folderPath: String) {
        viewModelScope.launch {
            _shareSheet.update { it.copy(isLoadingFolders = true) }
            val subfolders = runCatching {
                container.telegramVfsRepository.listSubfolders(folderPath)
            }.getOrDefault(emptyList())
            _shareSheet.update {
                it.copy(subfolders = subfolders, isLoadingFolders = false)
            }
        }
    }

    fun openShareTelegramFolder(folder: TelegramVfsFileEntity) {
        val nextPath = TelegramVfsIndexSerializer.childFolderPath(folder.folderPath, folder.fileName)
        _shareSheet.update {
            it.copy(folderBreadcrumbs = it.folderBreadcrumbs + FolderCrumb(nextPath, folder.fileName))
        }
        loadShareSubfolders(nextPath)
    }

    fun navigateShareBreadcrumb(index: Int) {
        val crumbs = _shareSheet.value.folderBreadcrumbs
        if (index !in crumbs.indices) return
        val next = crumbs.take(index + 1)
        _shareSheet.update { it.copy(folderBreadcrumbs = next) }
        loadShareSubfolders(next.last().id)
    }

    fun navigateShareUp() {
        val crumbs = _shareSheet.value.folderBreadcrumbs
        if (crumbs.size > 1) {
            navigateShareBreadcrumb(crumbs.size - 2)
        }
    }

    fun createFolderInShareSheet(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val parentPath = _shareSheet.value.currentFolder.id
        viewModelScope.launch {
            runCatching { container.telegramVfsRepository.createFolder(parentPath, clean) }
                .onSuccess { loadShareSubfolders(parentPath) }
                .onFailure { e -> _events.emit(TelegramTvUiEvent.ShowMessage("Klasör oluşturulamadı: ${e.message}")) }
        }
    }

    fun setSharePendingCover(uri: Uri?) {
        _shareSheet.update { it.copy(pendingCoverUri = uri) }
    }

    fun confirmShareSheetUpload() {
        val state = _shareSheet.value
        val uris = state.uris
        if (uris.isEmpty()) return
        val tg = telegramSession.value
        if (!tg.isConnected) {
            viewModelScope.launch {
                _events.emit(TelegramTvUiEvent.ShowMessage("Lütfen önce Ayarlar'dan Telegram bağlantısını kurun."))
            }
            return
        }
        val targetPath = state.currentFolder.id
        val targetName = state.currentFolder.name
        val tgLabel = tg.userDisplayName.ifBlank { tg.phoneNumber.ifBlank { "Telegram" } }
        _shareSheet.value = ShareSheetState()
        viewModelScope.launch {
            try {
                val channelId = tg.channelId.takeIf { it != 0L }
                    ?: TdLibManager.ensureTelegriveChannel().channelId
                val tasks = container.transferRepository.enqueueTelegramUploads(
                    telegramLabel = tgLabel,
                    channelId = channelId,
                    uris = uris,
                    folderPath = targetPath
                )
                if (tasks.isNotEmpty()) {
                    TransferForegroundService.startQueue(app, uris)
                    _events.emit(
                        TelegramTvUiEvent.ShowMessage("${tasks.size} dosya Telegram \"$targetName\" klasörüne sıraya alındı")
                    )
                }
            } catch (e: Exception) {
                _events.emit(TelegramTvUiEvent.ShowMessage("Telegram yüklemesi başlatılamadı: ${e.message}"))
            }
        }
    }

    fun dismissShareSheet() {
        _shareSheet.value = ShareSheetState()
    }

    // --- Telegram TDLib Authentication ---

    fun sendTelegramCode(apiIdRaw: String, apiHash: String, phoneNumber: String) {
        val sanitizedApiId = apiIdRaw.filter { it.isDigit() }
        val apiId = sanitizedApiId.toIntOrNull()
        if (apiId == null || apiId <= 0) {
            val err = "Geçersiz API ID: Lütfen my.telegram.org'dan aldığınız sayısal API ID değerini girin."
            _telegramError.value = err
            viewModelScope.launch { _events.emit(TelegramTvUiEvent.ShowMessage(err)) }
            return
        }
        val cleanHash = apiHash.trim()
        if (cleanHash.isBlank()) {
            val err = "Geçersiz API Hash: Lütfen API Hash değerini girin."
            _telegramError.value = err
            viewModelScope.launch { _events.emit(TelegramTvUiEvent.ShowMessage(err)) }
            return
        }
        val cleanPhone = phoneNumber.trim().replace(" ", "").replace("-", "")
        if (cleanPhone.isBlank()) {
            val err = "Geçersiz telefon: Lütfen telefon numaranızı girin (örn: +905xxxxxxxxx)."
            _telegramError.value = err
            viewModelScope.launch { _events.emit(TelegramTvUiEvent.ShowMessage(err)) }
            return
        }

        _telegramError.value = null
        TdLibManager.clearError()
        viewModelScope.launch {
            TdLibManager.submitPhoneLogin(apiId, cleanHash, cleanPhone)
        }
    }

    fun verifyTelegramCode(code: String) {
        val trimmed = code.trim().filter { it.isDigit() }
        if (trimmed.isEmpty()) {
            _telegramError.value = "Lütfen Telegram tarafından gönderilen 5 haneli doğrulama kodunu girin."
            return
        }
        _telegramError.value = null
        TdLibManager.clearError()
        viewModelScope.launch {
            TdLibManager.verifyAuthCode(trimmed)
        }
    }

    fun verifyTelegramPassword(password: String) {
        if (password.isBlank()) {
            _telegramError.value = "Lütfen 2FA bulut şifrenizi girin."
            return
        }
        _telegramError.value = null
        TdLibManager.clearError()
        viewModelScope.launch {
            TdLibManager.verifyAuthPassword(password)
        }
    }

    fun cancelTelegramCodeStep() {
        _telegramError.value = null
        TdLibManager.clearError()
        viewModelScope.launch {
            TdLibManager.cancelPendingAuthStep()
        }
    }

    fun syncTelegramVfsIndex() {
        if (!telegramSession.value.isConnected) return
        viewModelScope.launch {
            try {
                val count = container.telegramVfsRepository.syncIndexFromCloud(forceChannelRescan = false)
                val channelName = container.settingsStore.current().telegramChannelTitle
                    .ifBlank { telegramSession.value.channelTitle }
                    .ifBlank { "TG TV+" }
                _events.emit(TelegramTvUiEvent.ShowMessage("$channelName indeksi eşitlendi ($count öğe)"))
            } catch (e: Exception) {
                _events.emit(TelegramTvUiEvent.ShowMessage("Kanal eşitleme hatası: ${e.message}"))
            }
        }
    }

    fun rescanTelegramChannel() {
        if (!telegramSession.value.isConnected) return
        viewModelScope.launch {
            try {
                val count = container.telegramVfsRepository.syncIndexFromCloud(forceChannelRescan = true)
                val channelName = container.settingsStore.current().telegramChannelTitle
                    .ifBlank { telegramSession.value.channelTitle }
                    .ifBlank { "TG TV+" }
                _events.emit(
                    TelegramTvUiEvent.ShowMessage("$channelName kanalı yeniden tarandı ve eşitlendi ($count öğe)")
                )
            } catch (e: Exception) {
                _events.emit(TelegramTvUiEvent.ShowMessage("Kanal yeniden tarama hatası: ${e.message}"))
            }
        }
    }

    fun logoutTelegram() {
        _telegramError.value = null
        TdLibManager.clearError()
        viewModelScope.launch {
            TdLibManager.logOut()
            _events.emit(TelegramTvUiEvent.ShowMessage("Telegram oturumu kapatıldı"))
        }
    }

    // --- Transfer Queue Controls ---

    fun pauseTransfer(taskId: String) = TransferForegroundService.pauseTask(app, taskId)
    fun resumeTransfer(taskId: String) = TransferForegroundService.resumeTask(app, taskId)
    fun cancelTransfer(taskId: String) = TransferForegroundService.cancelTask(app, taskId)

    fun removeTransferRecord(taskId: String) {
        viewModelScope.launch { container.transferRepository.deleteTask(taskId) }
    }

    fun clearFinishedTransfers() {
        viewModelScope.launch { container.transferRepository.clearFinished() }
    }

    // --- Settings & JSON Backup ---

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { container.settingsStore.setThemeMode(mode) }
    }

    fun toggleGridView() {
        viewModelScope.launch { container.settingsStore.setGridView(!settings.value.isGridView) }
    }

    fun setSortOrder(order: MediaSortOrder) {
        viewModelScope.launch {
            container.settingsStore.setSortOrder(order)
            recomputeDisplayedFiles()
        }
    }

    fun setHttp1TurboMode(enabled: Boolean) {
        viewModelScope.launch { container.settingsStore.setHttp1TurboMode(enabled) }
    }

    fun setMaxConcurrentUploads(count: Int) {
        viewModelScope.launch { container.settingsStore.setMaxConcurrentUploads(count) }
    }

    fun setMaxConcurrentDownloads(count: Int) {
        viewModelScope.launch { container.settingsStore.setMaxConcurrentDownloads(count) }
    }

    fun setSubtitleFontSizeScale(scale: Float) {
        viewModelScope.launch { container.settingsStore.setSubtitleFontSizeScale(scale) }
    }

    fun clearTechLogs() {
        container.logStore.clear()
    }

    fun exportConfigJson(uri: Uri) {
        viewModelScope.launch {
            try {
                val json = container.configBackupManager.exportToJson()
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("Dosya yazılmak üzere açılamadı")
                }
                _events.emit(TelegramTvUiEvent.ShowMessage("Ayarlar JSON dosyasına dışa aktarıldı"))
            } catch (e: Exception) {
                _events.emit(TelegramTvUiEvent.ShowMessage("Dışa aktarma hatası: ${e.message}"))
            }
        }
    }

    fun importConfigJson(uri: Uri) {
        viewModelScope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    } ?: error("JSON dosyası okunamadı")
                }
                val result = container.configBackupManager.importFromJson(raw)
                result.onSuccess {
                    val current = container.settingsStore.current()
                    if (current.telegramApiId > 0 && current.telegramApiHash.isNotBlank()) {
                        TdLibManager.initialize(app.applicationContext, container.settingsStore, container.logStore)
                    }
                    _events.emit(TelegramTvUiEvent.ShowMessage("Ayarlar ve Telegram yapılandırması içe aktarıldı"))
                }.onFailure { e ->
                    _events.emit(TelegramTvUiEvent.ShowMessage("İçe aktarma hatası: ${e.message}"))
                }
            } catch (e: Exception) {
                _events.emit(TelegramTvUiEvent.ShowMessage("İçe aktarma hatası: ${e.message}"))
            }
        }
    }

    // --- Mapper ---

    private fun TelegramVfsFileEntity.toUiItem(watchProgressFraction: Float = 0f): CloudFileItem {
        val effectiveMime = if (isFolder) CloudMediaItem.FOLDER_MIME else MimeTypeResolver.resolve(fileName, mimeType)
        val localCover = customCoverFile(fileId).takeIf { it.exists() && it.length() > 0L }?.let { Uri.fromFile(it).toString() }
        val linkedSubName = loadSavedSubtitleName(fileId)
        val previewProps = buildMap {
            if (!isFolder && effectiveMime.startsWith("image/", ignoreCase = true) && totalSize in 1L..(25L * 1024L * 1024L)) {
                val url = container.streamProxyServer.registerTelegramStreamAndBuildUrl(
                    vfsFileId = fileId,
                    fileName = fileName,
                    mimeType = effectiveMime,
                    fileSize = totalSize
                )
                put(CloudMediaItem.PROP_TELEGRAM_STREAM_URL, url)
            }
            if (!linkedSubName.isNullOrBlank()) {
                put("linkedSubtitleName", linkedSubName)
            }
        }.ifEmpty { null }

        val thumbUrl = localCover ?: previewProps?.get(CloudMediaItem.PROP_TELEGRAM_STREAM_URL)
        val mediaItem = CloudMediaItem(
            id = fileId,
            name = fileName,
            mimeType = effectiveMime,
            size = if (isFolder) null else totalSize.toString(),
            modifiedTime = null,
            thumbnailLink = thumbUrl,
            trashed = isDeleted,
            properties = previewProps
        )
        val badge = when {
            mediaItem.isFolder -> FileCategoryBadge.FOLDER
            mediaItem.isVideo -> FileCategoryBadge.VIDEO
            mediaItem.isAudio -> FileCategoryBadge.AUDIO
            mediaItem.isImage -> FileCategoryBadge.IMAGE
            mediaItem.isApk -> FileCategoryBadge.APK
            mediaItem.isPdf -> FileCategoryBadge.PDF
            mediaItem.isZip -> FileCategoryBadge.ZIP
            else -> FileCategoryBadge.FILE
        }
        val formattedSize = when {
            isFolder -> "Klasör"
            isChunked -> "${Formatters.formatBytes(totalSize)} • Parçalı"
            else -> Formatters.formatBytes(totalSize)
        }
        val formattedDate = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("tr", "TR")).format(Date(updatedAt))
        val metaSummary = buildList {
            if (isStarred) add("★ Yıldızlı")
            if (!isFolder && totalSize > 0L) add(Formatters.formatBytes(totalSize))
            if (isChunked) add("Parçalı (512 MiB)")
            add(formattedDate)
        }.joinToString(" • ")

        return CloudFileItem(
            id = fileId,
            name = fileName,
            mimeType = effectiveMime,
            contentType = if (mediaItem.isFolder) "tg_folder" else "tg_${badge.name}",
            category = badge,
            formattedSize = formattedSize,
            formattedDuration = null,
            metaSummary = metaSummary,
            highResThumbnailUrl = mediaItem.highResThumbnailUrl,
            isFolder = mediaItem.isFolder,
            isVideo = mediaItem.isVideo,
            isAudio = mediaItem.isAudio,
            isImage = mediaItem.isImage,
            isApk = mediaItem.isApk,
            watchProgressFraction = watchProgressFraction,
            mediaItem = mediaItem,
            isChunked = isChunked,
            telegramFile = this
        )
    }

    // --- Profile & Google Auth & Watch Party Methods ---

    fun clearActiveSessionProfile() {
        userRequestedProfileSwitch.value = true
        sessionSelectedProfileId.value = null
    }

    fun selectProfile(profileId: String) {
        val clean = profileId.trim()
        if (clean.isBlank()) {
            sessionSelectedProfileId.value = null
            return
        }
        userRequestedProfileSwitch.value = false
        sessionSelectedProfileId.value = clean
        viewModelScope.launch {
            container.settingsStore.setActiveProfileId(clean)
            container.firebaseCloudSyncManager.scheduleAutoBackup()
        }
    }

    fun verifyProfilePin(profile: ProfileEntity, rawPin: String): Boolean {
        val ok = ProfileEntity.verifyPin(rawPin, profile.pinHash)
        if (ok) {
            selectProfile(profile.id)
        }
        return ok
    }

    fun saveProfile(
        existingId: String?,
        name: String,
        avatarColorIndex: Int,
        faceStyleIndex: Int,
        rawPin: String?,
        isChild: Boolean,
        clearPin: Boolean = false
    ) {
        val cleanName = name.trim().ifBlank { "Yeni Profil" }
        viewModelScope.launch {
            val profileDao = container.database.profileDao()
            val id = existingId ?: "profile_${System.currentTimeMillis()}"
            val existing = profileDao.getProfileById(id)
            val pinHash = when {
                clearPin -> null
                !rawPin.isNullOrBlank() -> ProfileEntity.hashPin(rawPin)
                else -> existing?.pinHash
            }
            val profile = ProfileEntity(
                id = id,
                name = cleanName,
                avatarColorIndex = avatarColorIndex,
                faceStyleIndex = faceStyleIndex,
                pinHash = pinHash,
                isChild = isChild,
                sortOrder = existing?.sortOrder ?: profileDao.countProfiles()
            )
            profileDao.upsertProfile(profile)
            if (existingId == null) {
                selectProfile(id)
            }
            container.firebaseCloudSyncManager.scheduleAutoBackup()
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            val profileDao = container.database.profileDao()
            profileDao.deleteProfileById(profileId)
            container.database.movieDao().deleteMoviesForProfile(profileId)
            container.database.movieDao().deleteWatchedArchiveForProfile(profileId)
            container.database.recentAndPlaybackDao().deleteRecentForProfile(profileId)
            container.database.recentAndPlaybackDao().deletePlaybackProgressForProfile(profileId)
            container.userInsightsRepository.deleteAllDataForProfile(profileId)

            if (sessionSelectedProfileId.value == profileId) {
                sessionSelectedProfileId.value = null
            }
            container.firebaseCloudSyncManager.scheduleAutoBackup()
            _events.emit(TelegramTvUiEvent.ShowMessage("Profil silindi"))
        }
    }

    fun setAutoDeleteCompletedDownloads(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsStore.setAutoDeleteCompletedDownloads(enabled)
        }
    }

    fun attemptSilentGoogleSignIn(activity: android.app.Activity) {
        viewModelScope.launch {
            container.firebaseCloudSyncManager.attemptSilentSignInIfNeeded(activity)
        }
    }

    fun clearAuthError() {
        container.firebaseCloudSyncManager.clearAuthError()
    }

    fun signInWithEmail(email: String, password: String) {
        viewModelScope.launch {
            val res = container.firebaseCloudSyncManager.signInWithEmail(email, password)
            res.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Giriş başarılı (${it.email})"))
            }
        }
    }

    fun registerWithEmail(email: String, password: String) {
        viewModelScope.launch {
            val res = container.firebaseCloudSyncManager.registerWithEmail(email, password)
            res.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Hesap oluşturuldu (${it.email})"))
            }
        }
    }

    val isFirebaseAvailable: Boolean
        get() = container.firebaseCloudSyncManager.isFirebaseReady()

    fun sendPasswordReset(email: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            val res = container.firebaseCloudSyncManager.sendPasswordResetEmail(email)
            res.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Şifre sıfırlama bağlantısı e-posta adresinize gönderildi"))
                onSuccess()
            }
        }
    }

    fun signInWithGoogle(activity: android.app.Activity) {
        viewModelScope.launch {
            val res = container.firebaseCloudSyncManager.signInWithGoogle(activity)
            res.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Google ile giriş başarılı (${it.email})"))
            }.onFailure { e ->
                if (e !is androidx.credentials.exceptions.GetCredentialCancellationException) {
                    _events.emit(TelegramTvUiEvent.ShowMessage("Google Giriş Hatası: ${e.localizedMessage ?: e.message}"))
                }
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            // Preserve all local Room profiles, playlists, watch history & settings;
            // only clear the active UI profile gate and Firebase auth session token.
            userRequestedProfileSwitch.value = false
            sessionSelectedProfileId.value = null
            container.firebaseCloudSyncManager.signOut()
            _events.emit(TelegramTvUiEvent.ShowMessage("Hesap çıkışı yapıldı"))
        }
    }

    fun syncCloudNow() {
        viewModelScope.launch {
            val res = container.firebaseCloudSyncManager.syncNowBidirectional()
            res.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Bulut verileri eşitlendi"))
            }.onFailure { e ->
                _events.emit(TelegramTvUiEvent.ShowMessage("Eşitleme hatası: ${e.message}"))
            }
        }
    }

    fun clearWatchPartyError() {
        container.watchPartyManager.clearError()
    }

    fun createWatchPartyRoom(
        mediaId: String,
        mediaTitle: String,
        streamUrl: String,
        initialPositionMs: Long = 0L,
        playbackSpeed: Float = 1.0f,
        isPlaying: Boolean = true
    ) {
        viewModelScope.launch {
            val res = container.watchPartyManager.createRoom(
                mediaId = mediaId,
                mediaTitle = mediaTitle,
                streamUrl = streamUrl,
                initialPositionMs = initialPositionMs,
                playbackSpeed = playbackSpeed,
                isPlaying = isPlaying
            )
            res.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Birlikte İzle odası açıldı: ${it.roomCode}"))
            }.onFailure { e ->
                _events.emit(TelegramTvUiEvent.ShowMessage(e.message ?: "Oda açılamadı"))
            }
        }
    }

    fun joinWatchPartyRoom(roomCode: String) {
        viewModelScope.launch {
            val res = container.watchPartyManager.joinRoom(roomCode)
            res.onSuccess {
                _events.emit(TelegramTvUiEvent.ShowMessage("Birlikte İzle odasına katılındı: ${it.roomCode}"))
            }.onFailure { e ->
                _events.emit(TelegramTvUiEvent.ShowMessage(e.message ?: "Odaya katılamadı"))
            }
        }
    }

    fun leaveWatchPartyRoom() {
        container.watchPartyManager.leaveRoom()
    }

    fun syncWatchPartyHost(
        positionMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float
    ) {
        container.watchPartyManager.syncHostState(isPlaying, positionMs, playbackSpeed)
    }

    fun sendWatchPartyChat(text: String) {
        val name = activeProfile.value?.name ?: "Kullanıcı"
        container.watchPartyManager.sendChatMessage(text, name)
    }

    fun sendWatchPartyReaction(emoji: String) {
        val name = activeProfile.value?.name ?: "Kullanıcı"
        container.watchPartyManager.sendReaction(emoji, name)
    }
}
