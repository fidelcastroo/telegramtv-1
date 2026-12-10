@file:OptIn(ExperimentalFoundationApi::class)

package com.telegramplus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.data.local.AppSettings
import com.telegramplus.data.local.MediaSortOrder
import com.telegramplus.data.local.OfflineVaultEntity
import com.telegramplus.data.local.RecentFileEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.directshare.DirectShareUiState
import com.telegramplus.directshare.DirectShareUtils
import com.telegramplus.telegram.TelegramSessionState
import com.telegramplus.ui.components.GitHubDirectLinkSettingsCard
import com.telegramplus.ui.theme.SignalAmber
import com.telegramplus.ui.theme.SignalCrimson
import com.telegramplus.ui.theme.SignalGreen
import com.telegramplus.ui.theme.TvBrandBlue
import com.telegramplus.ui.viewmodel.CloudFileItem
import com.telegramplus.ui.viewmodel.ExplorerUiState
import com.telegramplus.ui.viewmodel.FileCategoryBadge
import com.telegramplus.util.Formatters
import kotlinx.coroutines.launch

@Composable
fun FilesScreen(
    activeAccount: TelegramVfsFileEntity?,
    telegramSession: TelegramSessionState,
    telegramTotalStoredBytes: Long,
    explorer: ExplorerUiState,
    settings: AppSettings,
    isAuthBusy: Boolean,
    openingFileName: String?,
    onBack: () -> Unit = {},
    onOpenTelegramSettings: () -> Unit,
    onOpenSetupGuide: () -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleTrashMode: (Boolean) -> Unit,
    onToggleGridView: () -> Unit,
    onSelectSortOrder: (MediaSortOrder) -> Unit,
    onRefresh: () -> Unit,
    onBreadcrumbClick: (Int) -> Unit,
    onFileClick: (CloudFileItem) -> Unit,
    onEnterSelectionMode: (CloudFileItem) -> Unit,
    onToggleSelection: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onBulkMoveToTrash: () -> Unit,
    onBulkRestoreFromTrash: () -> Unit,
    onBulkDeletePermanently: () -> Unit,
    onDownloadFile: (CloudFileItem) -> Unit,
    onShareDirectLink: (TelegramVfsFileEntity) -> Unit = {},
    onOpenCoverPhoto: (TelegramVfsFileEntity) -> Unit = {},
    onOpenSubtitleManager: (TelegramVfsFileEntity) -> Unit = {},
    onOpenInExternalPlayer: (CloudFileItem) -> Unit = {},
    onOpenExternally: (TelegramVfsFileEntity) -> Unit = {},
    onOpenRecentFile: (RecentFileEntity) -> Unit = {},
    onClearRecentFiles: () -> Unit = {},
    onCreateFolder: (String) -> Unit,
    onRenameFile: (CloudFileItem, String) -> Unit,
    onToggleTelegramStar: (CloudFileItem) -> Unit,
    onMoveTelegramEntry: (CloudFileItem, String, String) -> Unit,
    onLoadTelegramFolders: suspend () -> List<TelegramVfsFileEntity>,
    onMoveToTrash: (CloudFileItem) -> Unit,
    onRestoreFromTrash: (CloudFileItem) -> Unit,
    onDeletePermanently: (CloudFileItem) -> Unit,
    onPickFilesToUpload: () -> Unit,
    onPickFolderToUpload: () -> Unit = {},
    offlineVaultItems: List<OfflineVaultEntity> = emptyList(),
    onOpenOfflineVaultItem: (OfflineVaultEntity) -> Unit = {},
    onDeleteOfflineVaultItem: (OfflineVaultEntity) -> Unit = {},
    directShareState: DirectShareUiState = DirectShareUiState(),
    onOpenDirectSharePickFile: () -> Unit = {},
    onDirectShareTokenChange: (String) -> Unit = {},
    onDirectShareRepoNameChange: (String) -> Unit = {},
    onPrepareDirectShareRepo: () -> Unit = {},
    onCancelDirectUpload: () -> Unit = {},
    onCopyCloudFileDirectLink: (TelegramVfsFileEntity) -> Unit = {},
    onShareCloudFileDirectLink: (TelegramVfsFileEntity) -> Unit = {},
    onCopyDirectUrl: (String) -> Unit = {},
    onMakeDirectRepoPrivateNow: () -> Unit = {},
    onDismissDirectShareBanner: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val coroutineScope = rememberCoroutineScope()
    var isSearchVisible by remember { mutableStateOf(explorer.searchQuery.isNotBlank()) }
    var showDirectLinkSettings by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<CloudFileItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var moveTarget by remember { mutableStateOf<CloudFileItem?>(null) }
    var moveFolders by remember { mutableStateOf<List<TelegramVfsFileEntity>>(emptyList()) }
    var deleteTarget by remember { mutableStateOf<CloudFileItem?>(null) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(bottom = 80.dp)
    ) {
        // Top App Bar
        Surface(
            color = scheme.background,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainer)
                            .testTag("files_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Geri",
                            tint = scheme.onSurface
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (explorer.isTrashMode) "Çöp Kutusu" else "Dosya & İçerik Yöneticisi",
                            color = scheme.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = "TG TV+ Bulut Arşivi",
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }

                    // Actions
                    IconButton(onClick = { isSearchVisible = !isSearchVisible }) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Ara",
                            tint = if (isSearchVisible) TvBrandBlue else scheme.onSurface
                        )
                    }

                    IconButton(onClick = onToggleGridView) {
                        Icon(
                            imageVector = if (settings.isGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                            contentDescription = "Görünüm Değiştir",
                            tint = scheme.onSurface
                        )
                    }

                    IconButton(onClick = { onToggleTrashMode(!explorer.isTrashMode) }) {
                        Icon(
                            imageVector = if (explorer.isTrashMode) Icons.Rounded.Folder else Icons.Rounded.Delete,
                            contentDescription = "Çöp Kutusu",
                            tint = if (explorer.isTrashMode) SignalCrimson else scheme.onSurface
                        )
                    }

                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Yenile",
                            tint = scheme.onSurface
                        )
                    }
                }

                // Search field (animated)
                AnimatedVisibility(visible = isSearchVisible) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        OutlinedTextField(
                            value = explorer.searchQuery,
                            onValueChange = onSearchChange,
                            placeholder = { Text("Dosyalarda ara...", color = scheme.onSurfaceVariant) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TvBrandBlue,
                                unfocusedBorderColor = scheme.outline,
                                focusedContainerColor = scheme.surfaceContainer,
                                unfocusedContainerColor = scheme.surfaceContainer,
                                focusedTextColor = scheme.onSurface,
                                unfocusedTextColor = scheme.onSurface
                            ),
                            trailingIcon = {
                                if (explorer.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchChange("") }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Temizle", tint = scheme.onSurfaceVariant)
                                    }
                                }
                            }
                        )
                    }
                }

                // Storage bar + Compact GitHub Direkt Link Ayarları toggle chip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (telegramSession.isConnected) SignalGreen else SignalCrimson)
                        )
                        Text(
                            text = "${Formatters.formatBytes(telegramTotalStoredBytes)} Bulutta Kayıtlı",
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val settingsChipTint = if (directShareState.isRepoReady) TvBrandBlue else scheme.onSurfaceVariant
                    Surface(
                        color = if (showDirectLinkSettings) TvBrandBlue.copy(alpha = 0.16f) else scheme.surfaceContainer,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            1.dp,
                            if (showDirectLinkSettings || directShareState.isRepoReady) TvBrandBlue.copy(alpha = 0.45f) else scheme.outline
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { showDirectLinkSettings = !showDirectLinkSettings }
                            .testTag("files_github_settings_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (directShareState.isRepoPrivate) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = if (!directShareState.isRepoPrivate) SignalAmber else settingsChipTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "GitHub Direkt Link Ayarları",
                                color = scheme.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = if (showDirectLinkSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // Quick action strip: Klasör / Yükle (TG) / Direkt Link Yükle (GitHub -> TG Klasörü)
                if (!explorer.isTrashMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                newFolderName = ""
                                showNewFolderDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Klasör", fontSize = 12.sp)
                        }

                        Button(
                            onClick = onPickFilesToUpload,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TvBrandBlue,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Yükle", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onOpenDirectSharePickFile,
                            enabled = !directShareState.isUploading && !directShareState.isPreparingRepo,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.55f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("files_direct_link_upload_button")
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = null, tint = TvBrandBlue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Direkt Link Yükle", color = scheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Collapsible compact GitHub Direkt Link Ayarları card right in the cloud top bar
                AnimatedVisibility(visible = showDirectLinkSettings) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        GitHubDirectLinkSettingsCard(
                            directShareState = directShareState,
                            onTokenChange = onDirectShareTokenChange,
                            onRepoNameChange = onDirectShareRepoNameChange,
                            onPrepareRepo = onPrepareDirectShareRepo,
                            onMakePrivateNow = onMakeDirectRepoPrivateNow,
                            onDismissBanner = onDismissDirectShareBanner,
                            compactMode = true
                        )
                    }
                }

                // Active streaming upload progress + real cancel button
                val uploadProgress = directShareState.uploadProgress
                if (directShareState.isUploading && uploadProgress != null) {
                    Surface(
                        color = scheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("files_direct_upload_progress_banner")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = uploadProgress.stageLabel.ifBlank { "GitHub'a yükleniyor..." },
                                        color = TvBrandBlue,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (uploadProgress.fileName.isNotBlank()) {
                                        Text(
                                            text = uploadProgress.fileName,
                                            color = scheme.onSurface,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = "${uploadProgress.percent}%",
                                    color = scheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (uploadProgress.totalBytes > 0L) {
                                val fraction = (uploadProgress.bytesSent.toFloat() / uploadProgress.totalBytes.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    color = TvBrandBlue,
                                    trackColor = scheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                                Text(
                                    text = "${Formatters.formatBytes(uploadProgress.bytesSent)} / ${Formatters.formatBytes(uploadProgress.totalBytes)}",
                                    color = scheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = TvBrandBlue,
                                    trackColor = scheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }

                            OutlinedButton(
                                onClick = onCancelDirectUpload,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("files_direct_upload_cancel_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, tint = SignalCrimson, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Yüklemeyi İptal Et", color = SignalCrimson, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (!showDirectLinkSettings && (!directShareState.errorMessage.isNullOrBlank() || !directShareState.statusMessage.isNullOrBlank())) {
                    val isError = !directShareState.errorMessage.isNullOrBlank()
                    val bannerColor = if (isError) SignalCrimson else SignalGreen
                    Surface(
                        color = bannerColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("files_direct_share_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isError) Icons.Rounded.Close else Icons.Rounded.Check,
                                contentDescription = null,
                                tint = bannerColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = directShareState.errorMessage ?: directShareState.statusMessage.orEmpty(),
                                color = scheme.onSurface,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissDirectShareBanner,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Mesajı Kapat",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (!showDirectLinkSettings && !directShareState.isRepoPrivate && directShareState.remainingMillis > 0L) {
                    // Compact live 24h Public countdown bar when settings card is collapsed
                    Surface(
                        color = SignalAmber.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = SignalAmber, modifier = Modifier.size(16.dp))
                            Text(
                                text = DirectShareUtils.formatRemainingCountdown(directShareState.remainingMillis),
                                color = scheme.onSurface,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            directShareState.activeLink?.let { active ->
                                IconButton(
                                    onClick = { onCopyDirectUrl(active.downloadUrl) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Aktif Linki Kopyala", tint = TvBrandBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                            TextButton(
                                onClick = onMakeDirectRepoPrivateNow,
                                enabled = !directShareState.isTogglingPrivacy,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Private Yap", color = SignalAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Breadcrumbs bar
                if (!explorer.isTrashMode && explorer.breadcrumbs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        explorer.breadcrumbs.forEachIndexed { index, crumb ->
                            val isLast = index == explorer.breadcrumbs.lastIndex
                            Text(
                                text = if (crumb.id == "/") "Ana Dizin" else crumb.name,
                                color = if (isLast) scheme.onSurface else TvBrandBlue,
                                fontSize = 13.sp,
                                fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .clickable { onBreadcrumbClick(index) }
                                    .padding(vertical = 4.dp)
                            )
                            if (!isLast) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp).padding(horizontal = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Selection toolbar
                if (explorer.isSelectionMode) {
                    Surface(
                        color = scheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${explorer.selectedCount} seçildi",
                                color = scheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = onToggleSelectAll) {
                                    Text(if (explorer.allSelected) "Bırak" else "Tümü", color = TvBrandBlue)
                                }
                                if (explorer.isTrashMode) {
                                    IconButton(onClick = onBulkRestoreFromTrash) {
                                        Icon(Icons.Rounded.Restore, contentDescription = "Geri Yükle", tint = SignalGreen)
                                    }
                                    IconButton(onClick = { showBulkDeleteDialog = true }) {
                                        Icon(Icons.Rounded.DeleteForever, contentDescription = "Kalıcı Sil", tint = SignalCrimson)
                                    }
                                } else {
                                    IconButton(onClick = onBulkMoveToTrash) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Çöpe Taşı", tint = SignalCrimson)
                                    }
                                }
                                IconButton(onClick = onClearSelection) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "İptal", tint = scheme.onSurface)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = scheme.outline)
            }
        }

        // File Content List / Grid
        if (explorer.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = TvBrandBlue)
            }
        } else if (explorer.files.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (explorer.isTrashMode) Icons.Rounded.Delete else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = if (explorer.isTrashMode) "Çöp kutusu boş" else "Bu klasör boş",
                        color = scheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!explorer.isTrashMode) {
                        Text(
                            text = "TG TV+ kanalınıza içerik yüklemek için Yükle butonunu kullanın.",
                            color = scheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onPickFilesToUpload,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TvBrandBlue)
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Dosya Yükle")
                        }
                    }
                }
            }
        } else if (settings.isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItemsIndexed(explorer.files, key = { index, item -> "file_grid_${item.id}_$index" }) { _, item ->
                    val linkMeta = directShareState.fileLinksByFileId[item.id]
                    val hasActiveDirectLink = linkMeta?.isLinkActive(directShareState.isRepoPrivate) == true
                    val isUploadingThis = directShareState.isUploading && directShareState.activeUploadFileId == item.id
                    FileGridCard(
                        item = item,
                        isSelected = explorer.selectedIds.contains(item.id),
                        isSelectionMode = explorer.isSelectionMode,
                        isTrashMode = explorer.isTrashMode,
                        hasActiveDirectLink = hasActiveDirectLink,
                        isUploadingDirectLink = isUploadingThis,
                        isAnyDirectUploadBusy = directShareState.isUploading,
                        onClick = {
                            if (explorer.isSelectionMode) onToggleSelection(item.id)
                            else onFileClick(item)
                        },
                        onLongClick = { onEnterSelectionMode(item) },
                        onDownload = { onDownloadFile(item) },
                        onCopyDirectLink = {
                            item.telegramFile?.let(onCopyCloudFileDirectLink)
                        },
                        onShareDirectLink = {
                            item.telegramFile?.let(onShareCloudFileDirectLink)
                        },
                        onRename = {
                            renameTarget = item
                            renameText = item.name
                        },
                        onMove = {
                            moveTarget = item
                            coroutineScope.launch {
                                moveFolders = onLoadTelegramFolders()
                            }
                        },
                        onTrash = { onMoveToTrash(item) },
                        onRestore = { onRestoreFromTrash(item) },
                        onDeletePermanent = { deleteTarget = item }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(explorer.files, key = { index, item -> "file_list_${item.id}_$index" }) { _, item ->
                    val linkMeta = directShareState.fileLinksByFileId[item.id]
                    val hasActiveDirectLink = linkMeta?.isLinkActive(directShareState.isRepoPrivate) == true
                    val isUploadingThis = directShareState.isUploading && directShareState.activeUploadFileId == item.id
                    FileRowItem(
                        item = item,
                        isSelected = explorer.selectedIds.contains(item.id),
                        isSelectionMode = explorer.isSelectionMode,
                        isTrashMode = explorer.isTrashMode,
                        hasActiveDirectLink = hasActiveDirectLink,
                        isUploadingDirectLink = isUploadingThis,
                        isAnyDirectUploadBusy = directShareState.isUploading,
                        onClick = {
                            if (explorer.isSelectionMode) onToggleSelection(item.id)
                            else onFileClick(item)
                        },
                        onLongClick = { onEnterSelectionMode(item) },
                        onDownload = { onDownloadFile(item) },
                        onCopyDirectLink = {
                            item.telegramFile?.let(onCopyCloudFileDirectLink)
                        },
                        onShareDirectLink = {
                            item.telegramFile?.let(onShareCloudFileDirectLink)
                        },
                        onRename = {
                            renameTarget = item
                            renameText = item.name
                        },
                        onMove = {
                            moveTarget = item
                            coroutineScope.launch {
                                moveFolders = onLoadTelegramFolders()
                            }
                        },
                        onTrash = { onMoveToTrash(item) },
                        onRestore = { onRestoreFromTrash(item) },
                        onDeletePermanent = { deleteTarget = item }
                    )
                }
            }
        }
    }

    // New Folder Dialog
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Yeni Klasör Oluştur", color = scheme.onSurface) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Klasör Adı") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = scheme.onSurface,
                        unfocusedTextColor = scheme.onSurface
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newFolderName.trim()
                        if (name.isNotEmpty()) {
                            onCreateFolder(name)
                            showNewFolderDialog = false
                        }
                    }
                ) { Text("Oluştur") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("İptal") }
            },
            containerColor = scheme.surfaceContainer
        )
    }

    // Rename Dialog
    renameTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Yeniden Adlandır", color = scheme.onSurface) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Yeni Ad") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = scheme.onSurface,
                        unfocusedTextColor = scheme.onSurface
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = renameText.trim()
                        if (clean.isNotEmpty() && clean != item.name) {
                            onRenameFile(item, clean)
                        }
                        renameTarget = null
                    }
                ) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("İptal") }
            },
            containerColor = scheme.surfaceContainer
        )
    }

    // Move to Folder Dialog
    moveTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("Klasöre Taşı: ${item.name}", color = scheme.onSurface) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Hedef Klasörü Seçin:",
                        color = scheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    Surface(
                        color = scheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onMoveTelegramEntry(item, "/", "/")
                                moveTarget = null
                            }
                            .padding(12.dp)
                    ) {
                        Text("📁 / (Ana Dizin)", color = scheme.onSurface, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))

                    moveFolders.forEach { folder ->
                        val folderPath = if (folder.folderPath == "/") "/${folder.fileName}"
                        else "${folder.folderPath}/${folder.fileName}"
                        Surface(
                            color = scheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onMoveTelegramEntry(item, folder.fileId, folderPath)
                                    moveTarget = null
                                }
                                .padding(12.dp)
                        ) {
                            Text("📁 $folderPath", color = scheme.onSurface)
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { moveTarget = null }) { Text("İptal") }
            },
            containerColor = scheme.surfaceContainer
        )
    }

    // Permanent Delete Confirmation Dialog
    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Kalıcı Olarak Silinsin mi?", color = scheme.onSurface) },
            text = {
                Text(
                    text = "\"${item.name}\" dosyası TG TV+ bulutundan ve yerel veritabanından kalıcı olarak silinecektir. Bu işlem geri alınamaz.",
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePermanently(item)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson)
                ) { Text("Kalıcı Sil") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("İptal") }
            },
            containerColor = scheme.surfaceContainer
        )
    }

    // Bulk Delete Dialog
    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            title = { Text("Seçili ${explorer.selectedCount} Dosya Kalıcı Silinsin mi?", color = scheme.onSurface) },
            text = {
                Text("Seçilen tüm dosyalar kalıcı olarak silinecektir. Bu işlem geri alınamaz.", color = scheme.onSurfaceVariant)
            },
            confirmButton = {
                Button(
                    onClick = {
                        onBulkDeletePermanently()
                        showBulkDeleteDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson)
                ) { Text("Tümünü Sil") }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) { Text("İptal") }
            },
            containerColor = scheme.surfaceContainer
        )
    }
}

@Composable
private fun FileRowItem(
    item: CloudFileItem,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isTrashMode: Boolean,
    hasActiveDirectLink: Boolean,
    isUploadingDirectLink: Boolean,
    isAnyDirectUploadBusy: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownload: () -> Unit,
    onCopyDirectLink: () -> Unit,
    onShareDirectLink: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanent: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = if (isSelected) scheme.surfaceContainerHighest else scheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isSelected) TvBrandBlue else scheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val icon = when {
                    item.isFolder -> Icons.Rounded.Folder
                    item.isVideo -> Icons.Rounded.Movie
                    item.isAudio -> Icons.Rounded.AudioFile
                    item.isImage -> Icons.Rounded.Image
                    item.category == FileCategoryBadge.PDF -> Icons.Rounded.PictureAsPdf
                    else -> Icons.Rounded.InsertDriveFile
                }
                val iconTint = when {
                    item.isFolder -> TvBrandBlue
                    item.isVideo -> TvBrandBlue
                    item.isAudio -> Color(0xFFC084FC)
                    item.isImage -> SignalGreen
                    else -> scheme.onSurfaceVariant
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(iconTint.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.name,
                            color = scheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (hasActiveDirectLink) {
                            Surface(
                                color = SignalGreen.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, SignalGreen.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "24s Link",
                                    color = SignalGreen,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    val sourceLabel = if (item.id.startsWith("gh_")) " · GitHub Direkt" else ""
                    val subText = if (item.isFolder) "Klasör" else "${item.formattedSize} · ${item.metaSummary}$sourceLabel"
                    Text(
                        text = subText,
                        color = scheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!isSelectionMode) {
                    if (!item.isFolder && !isTrashMode) {
                        IconButton(onClick = onDownload, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = "İndir", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }

                    Box {
                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Seçenekler", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier.background(scheme.surfaceContainerHighest)
                        ) {
                            if (isTrashMode) {
                                DropdownMenuItem(
                                    text = { Text("Geri Yükle", color = scheme.onSurface) },
                                    onClick = {
                                        menuExpanded = false
                                        onRestore()
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Restore, contentDescription = null, tint = SignalGreen) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Kalıcı Sil", color = SignalCrimson) },
                                    onClick = {
                                        menuExpanded = false
                                        onDeletePermanent()
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = SignalCrimson) }
                                )
                            } else {
                                if (!item.isFolder) {
                                    DropdownMenuItem(
                                        text = { Text("Direkt Link Kopyala", color = TvBrandBlue) },
                                        enabled = !isAnyDirectUploadBusy,
                                        onClick = {
                                            menuExpanded = false
                                            onCopyDirectLink()
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = TvBrandBlue) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Paylaş", color = scheme.onSurface) },
                                        enabled = !isAnyDirectUploadBusy,
                                        onClick = {
                                            menuExpanded = false
                                            onShareDirectLink()
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = scheme.onSurface) }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Yeniden Adlandır", color = scheme.onSurface) },
                                    onClick = {
                                        menuExpanded = false
                                        onRename()
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = scheme.onSurface) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Klasöre Taşı", color = scheme.onSurface) },
                                    onClick = {
                                        menuExpanded = false
                                        onMove()
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null, tint = scheme.onSurface) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Çöpe Taşı", color = SignalCrimson) },
                                    onClick = {
                                        menuExpanded = false
                                        onTrash()
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = SignalCrimson) }
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) TvBrandBlue else scheme.surfaceContainerHighest)
                            .border(1.dp, if (isSelected) TvBrandBlue else scheme.outline, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Direct link actions directly on every non-folder file card
            if (!item.isFolder && !isSelectionMode && !isTrashMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onCopyDirectLink,
                        enabled = !isAnyDirectUploadBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (hasActiveDirectLink) SignalGreen.copy(alpha = 0.5f) else TvBrandBlue.copy(alpha = 0.45f)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("file_copy_direct_link_${item.id}")
                    ) {
                        if (isUploadingDirectLink) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), color = TvBrandBlue, strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Hazırlanıyor...", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        } else {
                            Icon(
                                imageVector = if (hasActiveDirectLink) Icons.Rounded.ContentCopy else Icons.Rounded.Link,
                                contentDescription = null,
                                tint = if (hasActiveDirectLink) SignalGreen else TvBrandBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Direkt Link Kopyala",
                                color = scheme.onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onShareDirectLink,
                        enabled = !isAnyDirectUploadBusy,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("file_share_direct_link_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = scheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Paylaş",
                            color = scheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileGridCard(
    item: CloudFileItem,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isTrashMode: Boolean,
    hasActiveDirectLink: Boolean,
    isUploadingDirectLink: Boolean,
    isAnyDirectUploadBusy: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownload: () -> Unit,
    onCopyDirectLink: () -> Unit,
    onShareDirectLink: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanent: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (isSelected) scheme.surfaceContainerHighest else scheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isSelected) TvBrandBlue else scheme.outline
        ),
        modifier = Modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val icon = when {
                item.isFolder -> Icons.Rounded.Folder
                item.isVideo -> Icons.Rounded.Movie
                item.isAudio -> Icons.Rounded.AudioFile
                item.isImage -> Icons.Rounded.Image
                else -> Icons.Rounded.InsertDriveFile
            }
            val iconTint = when {
                item.isFolder -> TvBrandBlue
                item.isVideo -> TvBrandBlue
                item.isAudio -> Color(0xFFC084FC)
                else -> scheme.onSurfaceVariant
            }

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(28.dp))
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = item.name,
                color = scheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            if (!item.isFolder) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (hasActiveDirectLink) "${item.formattedSize} · 24s Link" else item.formattedSize,
                    color = if (hasActiveDirectLink) SignalGreen else scheme.onSurfaceVariant,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (!isSelectionMode && !isTrashMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onCopyDirectLink,
                            enabled = !isAnyDirectUploadBusy,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("grid_copy_direct_link_${item.id}")
                        ) {
                            if (isUploadingDirectLink) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = TvBrandBlue, strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = if (hasActiveDirectLink) Icons.Rounded.ContentCopy else Icons.Rounded.Link,
                                    contentDescription = "Direkt Link Kopyala",
                                    tint = if (hasActiveDirectLink) SignalGreen else TvBrandBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onShareDirectLink,
                            enabled = !isAnyDirectUploadBusy,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("grid_share_direct_link_${item.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Paylaş",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
