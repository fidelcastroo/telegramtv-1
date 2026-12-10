package com.telegramplus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferStatus
import com.telegramplus.data.local.TransferTaskEntity
import com.telegramplus.engine.TaskTelemetry
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.SignalAmber
import com.telegramplus.util.Formatters

@Composable
fun TransferCard(
    task: TransferTaskEntity,
    telemetry: TaskTelemetry?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val direction = task.directionEnum
    val isUpload = direction == TransferDirection.UPLOAD
    val accentColor = if (isUpload) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    val transferred = telemetry?.transferredBytes ?: task.transferredBytes
    val total = (telemetry?.totalBytes ?: task.totalBytes).coerceAtLeast(transferred)
    val progress = if (total > 0L) (transferred.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
    val status = task.statusEnum
    val liveSpeed = telemetry?.emaSpeedBytesPerSec ?: 0.0
    val history = telemetry?.speedHistoryMBps.orEmpty()

    val borderColor = when (status) {
        TransferStatus.RUNNING -> accentColor.copy(alpha = 0.65f)
        TransferStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_card_${task.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isUpload) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDownload,
                        contentDescription = direction.displayLabel,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("transfer_cloud_badge_${task.id}")
                        ) {
                            Text(
                                text = "Telegram",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = if (isUpload) {
                                "→ TG TV+ (${task.targetFolderName})"
                            } else {
                                "→ Downloads/TelegramTV"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }

                when (status) {
                    TransferStatus.RUNNING, TransferStatus.RETRYING, TransferStatus.WAITING_NETWORK, TransferStatus.PENDING -> {
                        if (status == TransferStatus.WAITING_NETWORK || status == TransferStatus.RETRYING) {
                            IconButton(onClick = onResume, modifier = Modifier.testTag("retry_waiting_transfer_${task.id}")) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Yeniden Dene", tint = accentColor)
                            }
                        }
                        IconButton(onClick = onPause, modifier = Modifier.testTag("pause_transfer_${task.id}")) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Duraklat")
                        }
                        IconButton(onClick = onCancel, modifier = Modifier.testTag("cancel_transfer_${task.id}")) {
                            Icon(Icons.Rounded.Close, contentDescription = "İptal Et")
                        }
                    }
                    TransferStatus.PAUSED -> {
                        IconButton(onClick = onResume, modifier = Modifier.testTag("resume_transfer_${task.id}")) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Devam Et", tint = accentColor)
                        }
                        IconButton(onClick = onCancel, modifier = Modifier.testTag("cancel_transfer_${task.id}")) {
                            Icon(Icons.Rounded.Close, contentDescription = "İptal Et")
                        }
                    }
                    TransferStatus.FAILED -> {
                        IconButton(onClick = onResume, modifier = Modifier.testTag("retry_transfer_${task.id}")) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Tekrar Dene", tint = accentColor)
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_transfer_${task.id}")) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Kaydı Sil")
                        }
                    }
                    TransferStatus.COMPLETED, TransferStatus.CANCELLED -> {
                        if (status == TransferStatus.COMPLETED) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Tamamlandı",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_transfer_${task.id}")) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Temizle",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { if (status == TransferStatus.COMPLETED) 1f else progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(6.dp)),
                color = when (status) {
                    TransferStatus.FAILED -> MaterialTheme.colorScheme.error
                    TransferStatus.WAITING_NETWORK, TransferStatus.RETRYING -> SignalAmber
                    else -> accentColor
                },
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${Formatters.formatBytes(transferred)} / ${Formatters.formatBytes(total)} (${Formatters.formatPercent(transferred, total)})",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (status == TransferStatus.RUNNING && liveSpeed > 0.0) {
                    Text(
                        text = Formatters.formatSpeedPair(liveSpeed),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = accentColor
                    )
                } else if (status == TransferStatus.COMPLETED && !task.verifiedMd5.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("md5_verified_badge_${task.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = "MD5 Doğrulandı",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Doğrulandı ✓",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                } else {
                    Text(
                        text = statusBadgeText(status),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = when (status) {
                            TransferStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
                            TransferStatus.FAILED -> MaterialTheme.colorScheme.error
                            TransferStatus.WAITING_NETWORK, TransferStatus.RETRYING -> SignalAmber
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            if (status == TransferStatus.RUNNING) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = telemetry?.statusDetail?.ifBlank { task.statusDetail.orEmpty() } ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Kalan: ${Formatters.formatEta((total - transferred).coerceAtLeast(0L), liveSpeed)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (history.size >= 2) {
                    Spacer(Modifier.height(8.dp))
                    SpeedSparkline(
                        points = history,
                        lineColor = accentColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                    )
                }
            } else if (!task.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = task.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (!task.statusDetail.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = task.statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SpeedSparkline(
    points: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val maxVal = (points.maxOrNull() ?: 1f).coerceAtLeast(0.5f)
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val path = Path()
        val fillPath = Path()

        points.forEachIndexed { idx, value ->
            val x = idx * stepX
            val y = size.height - ((value / maxVal) * (size.height - 6f)) - 3f
            if (idx == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val lastY = size.height - ((points.last() / maxVal) * (size.height - 6f)) - 3f
        drawCircle(color = lineColor, radius = 4.5f, center = Offset(size.width, lastY))
    }
}

private fun statusBadgeText(status: TransferStatus): String = when (status) {
    TransferStatus.PENDING -> "Sırada"
    TransferStatus.RUNNING -> "Aktarılıyor"
    TransferStatus.PAUSED -> "Duraklatıldı"
    TransferStatus.WAITING_NETWORK -> "Ağ Bekleniyor"
    TransferStatus.RETRYING -> "Yeniden Deneniyor"
    TransferStatus.COMPLETED -> "Tamamlandı"
    TransferStatus.FAILED -> "Hata"
    TransferStatus.CANCELLED -> "İptal Edildi"
}
