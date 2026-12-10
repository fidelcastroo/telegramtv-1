package com.telegramplus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferTaskEntity
import com.telegramplus.engine.GlobalTransferTelemetry
import com.telegramplus.engine.NetworkStatus
import com.telegramplus.ui.components.TransferCard
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.util.Formatters

@Composable
fun TransfersScreen(
    transfers: List<TransferTaskEntity>,
    telemetry: GlobalTransferTelemetry,
    networkStatus: NetworkStatus,
    onBack: (() -> Unit)? = null,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClearFinished: () -> Unit,
    onPickFilesToUpload: () -> Unit
) {
    var selectedFilter by remember { mutableIntStateOf(0) } // 0: Tümü, 1: Yüklemeler, 2: İndirmeler

    val filtered = remember(transfers, selectedFilter) {
        when (selectedFilter) {
            1 -> transfers.filter { it.directionEnum == TransferDirection.UPLOAD }
            2 -> transfers.filter { it.directionEnum == TransferDirection.DOWNLOAD }
            else -> transfers
        }
    }

    val hasFinished = remember(transfers) {
        transfers.any { it.statusEnum.isTerminal }
    }

    val uploadCount = remember(transfers) { transfers.count { it.directionEnum == TransferDirection.UPLOAD } }
    val downloadCount = remember(transfers) { transfers.count { it.directionEnum == TransferDirection.DOWNLOAD } }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri")
                        }
                    }
                    Column {
                        Text(
                            text = "Aktarımlar",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "${networkStatus.transportLabel} • Yükleme ve indirme izole akışta çalışır",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (hasFinished) {
                    IconButton(
                        onClick = onClearFinished,
                        modifier = Modifier.testTag("clear_finished_transfers_button")
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = "Tamamlananları Temizle")
                    }
                }
            }

            // Live Dual-Channel Speed Banner (Upload vs Download isolated)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpeedSummaryCard(
                    title = "Yükleme",
                    speedBytesPerSec = telemetry.totalUploadBytesPerSec,
                    activeCount = telemetry.activeUploadCount,
                    icon = Icons.Rounded.CloudUpload,
                    accent = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                SpeedSummaryCard(
                    title = "İndirme",
                    speedBytesPerSec = telemetry.totalDownloadBytesPerSec,
                    activeCount = telemetry.activeDownloadCount,
                    icon = Icons.Rounded.CloudDownload,
                    accent = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))

            // Filter Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == 0,
                    onClick = { selectedFilter = 0 },
                    label = { Text("Tümü (${transfers.size})") },
                    modifier = Modifier.testTag("transfers_filter_all")
                )
                FilterChip(
                    selected = selectedFilter == 1,
                    onClick = { selectedFilter = 1 },
                    label = { Text("Yükleme ($uploadCount)") },
                    modifier = Modifier.testTag("transfers_filter_uploads")
                )
                FilterChip(
                    selected = selectedFilter == 2,
                    onClick = { selectedFilter = 2 },
                    label = { Text("İndirme ($downloadCount)") },
                    modifier = Modifier.testTag("transfers_filter_downloads")
                )
            }

            Spacer(Modifier.height(8.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Aktif veya kuyrukta aktarım yok",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Dosyalar sekmesinden veya telefonun Paylaş menüsünden sınırsız dosya gönderebilirsiniz.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = filtered,
                        key = { index, task -> "transfer_${task.id}_$index" },
                        contentType = { _, task -> task.direction }
                    ) { _, task ->
                        TransferCard(
                            task = task,
                            telemetry = telemetry.activeTasks[task.id],
                            onPause = { onPause(task.id) },
                            onResume = { onResume(task.id) },
                            onCancel = { onCancel(task.id) },
                            onDelete = { onDelete(task.id) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onPickFilesToUpload,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("transfers_add_upload_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Dosya Yükle")
        }
    }
}

@Composable
private fun SpeedSummaryCard(
    title: String,
    speedBytesPerSec: Double,
    activeCount: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (activeCount > 0) accent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "$title${if (activeCount > 0) " ($activeCount)" else ""}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = Formatters.formatSpeedMBps(speedBytesPerSec),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = if (activeCount > 0) accent else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = Formatters.formatSpeedMbps(speedBytesPerSec),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
