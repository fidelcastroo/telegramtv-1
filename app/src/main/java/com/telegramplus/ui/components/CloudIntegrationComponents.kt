package com.telegramplus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.telegramplus.data.local.DownloadMode
import com.telegramplus.data.local.OfflineVaultEntity
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferTaskEntity
import com.telegramplus.engine.GlobalTransferTelemetry
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.TvBrandBlue

@Composable
fun DownloadChoiceDialog(
    fileName: String,
    formattedSize: String,
    sourceCloudLabel: String = "TG TV+ Bulut",
    onSelectMode: (DownloadMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = { Text("İndirme Yöntemi Seçin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = fileName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (formattedSize.isNotBlank()) {
                            Text(
                                text = "$sourceCloudLabel • $formattedSize",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Button(
                    onClick = { onSelectMode(DownloadMode.DEVICE_PUBLIC) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("download_choice_device_public")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(DownloadMode.DEVICE_PUBLIC.title)
                }
                Text(
                    text = DownloadMode.DEVICE_PUBLIC.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = { onSelectMode(DownloadMode.APP_OFFLINE_VAULT) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("download_choice_offline_vault")
                ) {
                    Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(DownloadMode.APP_OFFLINE_VAULT.title)
                }
                Text(
                    text = DownloadMode.APP_OFFLINE_VAULT.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal") }
        }
    )
}

enum class VaultDownloadStage {
    NOT_CACHED,
    DOWNLOADING,
    FAILED,
    CACHED
}

data class TelegramVaultDownloadState(
    val stage: VaultDownloadStage,
    val progress: Float = 0f,
    val errorMessage: String? = null
)

fun resolveTelegramVaultDownloadState(
    fileId: String?,
    offlineVaultItems: List<OfflineVaultEntity>,
    transfers: List<TransferTaskEntity>,
    telemetry: GlobalTransferTelemetry
): TelegramVaultDownloadState {
    if (fileId.isNullOrBlank()) return TelegramVaultDownloadState(VaultDownloadStage.NOT_CACHED, 0f)
    val isCached = offlineVaultItems.any { it.sourceCloud == "TELEGRAM" && it.sourceFileId == fileId }
    if (isCached) return TelegramVaultDownloadState(VaultDownloadStage.CACHED, 1f)

    val activeTask = transfers.firstOrNull {
        it.directionEnum == TransferDirection.DOWNLOAD &&
            (it.telegramFileId == fileId || it.driveFileId == fileId) &&
            !it.statusEnum.isTerminal
    }
    if (activeTask != null) {
        val live = telemetry.activeTasks[activeTask.id]
        val tx = live?.transferredBytes ?: activeTask.transferredBytes
        val tot = live?.totalBytes?.takeIf { it > 0L } ?: activeTask.totalBytes
        val frac = if (tot > 0L) (tx.toFloat() / tot.toFloat()).coerceIn(0.06f, 0.99f) else activeTask.progressFraction.coerceIn(0.06f, 0.99f)
        return TelegramVaultDownloadState(VaultDownloadStage.DOWNLOADING, frac)
    }
    return TelegramVaultDownloadState(VaultDownloadStage.NOT_CACHED, 0f)
}

@Composable
fun OfflineVaultStatusButton(
    vaultState: TelegramVaultDownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    when (vaultState.stage) {
        VaultDownloadStage.CACHED -> {
            IconButton(
                onClick = onDelete,
                modifier = modifier
                    .size(48.dp)
                    .testTag("vault_status_cached")
            ) {
                Surface(
                    color = Color(0xFF10B981),
                    shape = CircleShape,
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "İndirildi (Silmek için dokunun)",
                            tint = Color(0xFF04130D),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        VaultDownloadStage.DOWNLOADING -> {
            IconButton(
                onClick = onCancel,
                modifier = modifier
                    .size(48.dp)
                    .testTag("vault_status_downloading")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { vaultState.progress },
                        color = TvBrandBlue,
                        trackColor = scheme.surfaceContainerHighest,
                        strokeWidth = 2.6.dp,
                        modifier = Modifier.size(24.dp)
                    )
                    Surface(
                        color = TvBrandBlue,
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.size(7.dp)
                    ) {}
                }
            }
        }
        VaultDownloadStage.FAILED -> {
            IconButton(
                onClick = onDownload,
                modifier = modifier
                    .size(48.dp)
                    .testTag("vault_status_failed")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = "İndirme başarısız, tekrar dene",
                    tint = scheme.error,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        VaultDownloadStage.NOT_CACHED -> {
            IconButton(
                onClick = onDownload,
                modifier = modifier
                    .size(48.dp)
                    .testTag("vault_status_download")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Bölümü İndir",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

