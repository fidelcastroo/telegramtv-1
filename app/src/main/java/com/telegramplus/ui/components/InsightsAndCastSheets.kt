package com.telegramplus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telegramplus.cast.CastDeviceKind
import com.telegramplus.cast.CastSessionState
import com.telegramplus.cast.DiscoveredCastDevice
import com.telegramplus.data.local.CustomPlaylistEntity
import com.telegramplus.data.local.CustomPlaylistItemEntity
import com.telegramplus.insights.PlaylistTargetItem
import com.telegramplus.insights.PlaylistWithItems
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.SignalCrimson
import com.telegramplus.ui.theme.SignalGreen
import com.telegramplus.ui.theme.TvBrandBlue

@Composable
fun HomePlaylistsSection(
    playlists: List<PlaylistWithItems>,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onOpenPlaylistItem: (CustomPlaylistItemEntity) -> Unit,
    onMovePlaylistItem: (CustomPlaylistItemEntity, String) -> Unit = { _, _ -> },
    onRemovePlaylistItem: (CustomPlaylistItemEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var showCreateDialog by remember { mutableStateOf(false) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<CustomPlaylistEntity?>(null) }
    var moveItemTarget by remember { mutableStateOf<CustomPlaylistItemEntity?>(null) }

    val selectedPlaylist = remember(playlists, selectedPlaylistId) {
        playlists.firstOrNull { it.playlist.id == selectedPlaylistId }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Oynatma Listelerim",
                color = scheme.onBackground,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("home_playlists_title")
            )
            Surface(
                color = TvBrandBlue.copy(alpha = 0.14f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.45f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { showCreateDialog = true }
                    .testTag("home_create_playlist_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Yeni Liste", tint = TvBrandBlue, modifier = Modifier.size(16.dp))
                    Text("Yeni Liste", color = TvBrandBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(playlists, key = { index, pwi -> "home_pl_${pwi.playlist.id}_$index" }) { _, pwi ->
                val pl = pwi.playlist
                val icon = when (pl.presetType) {
                    "FAVORITES" -> Icons.Rounded.Favorite
                    "WATCHLIST" -> Icons.Rounded.WatchLater
                    else -> Icons.Rounded.PlaylistPlay
                }
                Surface(
                    color = scheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, scheme.outline),
                    modifier = Modifier
                        .width(178.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { selectedPlaylistId = pl.id }
                        .testTag("home_playlist_card_${pl.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = pl.name,
                                tint = if (pl.presetType == "FAVORITES") SignalCrimson else TvBrandBlue,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "${pwi.items.size} içerik",
                                color = scheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontFamily = MonoFontFamily
                            )
                        }
                        Text(
                            text = pl.name,
                            color = scheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var nameDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = scheme.surfaceContainer,
            title = { Text("Yeni Oynatma Listesi", color = scheme.onSurface, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Liste Adı") },
                    placeholder = { Text("Örn: Hafta Sonu Bilim Kurgu") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_playlist_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = nameDraft.trim()
                        if (clean.isNotBlank()) {
                            onCreatePlaylist(clean)
                            showCreateDialog = false
                        }
                    },
                    enabled = nameDraft.trim().isNotBlank(),
                    modifier = Modifier.testTag("confirm_create_playlist_button")
                ) {
                    Text("Oluştur")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("İptal") }
            }
        )
    }

    renameTarget?.let { targetPl ->
        var editDraft by remember(targetPl.id) { mutableStateOf(targetPl.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = scheme.surfaceContainer,
            title = { Text("Listeyi Yeniden Adlandır", color = scheme.onSurface, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    label = { Text("Yeni Ad") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = editDraft.trim()
                        if (clean.isNotBlank()) {
                            onRenamePlaylist(targetPl.id, clean)
                            renameTarget = null
                        }
                    },
                    enabled = editDraft.trim().isNotBlank()
                ) {
                    Text("Kaydet")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("İptal") }
            }
        )
    }

    selectedPlaylist?.let { pwi ->
        AlertDialog(
            onDismissRequest = { selectedPlaylistId = null },
            containerColor = scheme.surfaceContainer,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pwi.playlist.name,
                        color = scheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!pwi.playlist.isPreset) {
                        Row {
                            IconButton(
                                onClick = { renameTarget = pwi.playlist },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Adı Düzenle", tint = scheme.onSurface)
                            }
                            IconButton(
                                onClick = {
                                    onDeletePlaylist(pwi.playlist.id)
                                    selectedPlaylistId = null
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Listeyi Sil", tint = SignalCrimson)
                            }
                        }
                    }
                }
            },
            text = {
                if (pwi.items.isEmpty()) {
                    Text(
                        text = "Bu oynatma listesinde henüz içerik yok. Detay veya oynatıcı ekranından 'Listeye Ekle' ile ekleyebilirsiniz.",
                        color = scheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(pwi.items, key = { index, item -> "pl_item_${item.recordKey}_$index" }) { _, item ->
                            var itemMenuExpanded by remember { mutableStateOf(false) }
                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        selectedPlaylistId = null
                                        onOpenPlaylistItem(item)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (!item.posterUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = item.posterUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(width = 44.dp, height = 62.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            color = scheme.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sourceLabel = when (item.sourceType) {
                                            "TELEGRAM" -> "TG TV+"
                                            "LOCAL" -> "CİHAZ"
                                            else -> item.mediaType.uppercase()
                                        }
                                        val metaLine = listOfNotNull(
                                            sourceLabel,
                                            item.releaseInfo,
                                            item.imdbRating?.let { "★ $it" }
                                        ).joinToString(" • ")
                                        if (metaLine.isNotBlank()) {
                                            Text(
                                                text = metaLine,
                                                color = scheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { itemMenuExpanded = true },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = "Liste İşlemleri",
                                                tint = scheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = itemMenuExpanded,
                                            onDismissRequest = { itemMenuExpanded = false }
                                        ) {
                                            if (playlists.size > 1) {
                                                DropdownMenuItem(
                                                    text = { Text("Başka Listeye Taşı") },
                                                    onClick = {
                                                        itemMenuExpanded = false
                                                        moveItemTarget = item
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = { Text("Listeden Çıkar", color = SignalCrimson) },
                                                onClick = {
                                                    itemMenuExpanded = false
                                                    onRemovePlaylistItem(item)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedPlaylistId = null }) { Text("Kapat") }
            }
        )
    }

    moveItemTarget?.let { movingItem ->
        val otherPlaylists = playlists.filter { it.playlist.id != movingItem.playlistId }
        AlertDialog(
            onDismissRequest = { moveItemTarget = null },
            containerColor = scheme.surfaceContainer,
            title = { Text("Başka Listeye Taşı", color = scheme.onSurface, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(otherPlaylists, key = { idx, p -> "move_pl_${p.playlist.id}_$idx" }) { _, pwi ->
                        Surface(
                            color = scheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, scheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onMovePlaylistItem(movingItem, pwi.playlist.id)
                                    moveItemTarget = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pwi.playlist.name, color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text("${pwi.items.size} içerik", color = scheme.onSurfaceVariant, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moveItemTarget = null }) { Text("İptal") }
            }
        )
    }
}

@Composable
fun AddToPlaylistDialog(
    target: PlaylistTargetItem,
    playlists: List<PlaylistWithItems>,
    onToggleItemInPlaylist: (playlistId: String, target: PlaylistTargetItem) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var newListName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Oynatma Listesine Ekle",
                    color = scheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = target.title,
                    color = scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(playlists, key = { index, pwi -> "picker_pl_${pwi.playlist.id}_$index" }) { _, pwi ->
                        val isMember = pwi.items.any { it.itemKey == target.itemKey }
                        Surface(
                            color = if (isMember) TvBrandBlue.copy(alpha = 0.14f) else scheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (isMember) TvBrandBlue else scheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onToggleItemInPlaylist(pwi.playlist.id, target) }
                                .testTag("playlist_picker_row_${pwi.playlist.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (isMember) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = if (isMember) "Listede" else "Listeye Ekle",
                                        tint = if (isMember) TvBrandBlue else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = pwi.playlist.name,
                                            color = scheme.onSurface,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pwi.items.size} içerik",
                                            color = scheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = scheme.outline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newListName,
                        onValueChange = { newListName = it },
                        placeholder = { Text("Yeni liste adı...", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("playlist_picker_new_input")
                    )
                    Button(
                        onClick = {
                            val clean = newListName.trim()
                            if (clean.isNotBlank()) {
                                onCreatePlaylist(clean)
                                newListName = ""
                            }
                        },
                        enabled = newListName.trim().isNotBlank(),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("playlist_picker_create_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Oluştur")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tamam") }
        }
    )
}

@Composable
fun CastToTvDialog(
    mediaTitle: String,
    streamUrl: String,
    castState: CastSessionState,
    onStartScan: () -> Unit,
    onCastToDevice: (DiscoveredCastDevice) -> Unit,
    onStopCasting: () -> Unit,
    onOpenSystemCastSettings: () -> Unit,
    onOpenExternalTvPlayer: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(Unit) {
        onStartScan()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (castState.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                        contentDescription = "TV'ye Yansıt",
                        tint = if (castState.isCasting) SignalGreen else TvBrandBlue
                    )
                    Column {
                        Text("TV'ye Yansıt", color = scheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            text = mediaTitle,
                            color = scheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onStartScan, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Yeniden Tara", tint = scheme.onSurface)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (castState.isScanning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TvBrandBlue)
                        Text(
                            text = "Ağdaki DLNA / Cast cihazları taranıyor...",
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                } else if (!castState.statusMessage.isNullOrBlank()) {
                    Text(
                        text = castState.statusMessage,
                        color = if (castState.isCasting) SignalGreen else scheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }

                if (!castState.error.isNullOrBlank()) {
                    Text(
                        text = castState.error,
                        color = SignalCrimson,
                        fontSize = 12.sp
                    )
                }

                if (castState.isCasting && castState.activeDevice != null) {
                    Button(
                        onClick = onStopCasting,
                        colors = ButtonDefaults.buttonColors(containerColor = SignalCrimson, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Yansıtmayı Durdur (${castState.activeDevice.name})")
                    }
                }

                if (castState.devices.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(castState.devices, key = { index, dev -> "cast_dev_${dev.id}_$index" }) { _, dev ->
                            val isActive = castState.isCasting && castState.activeDevice?.id == dev.id
                            Surface(
                                color = if (isActive) SignalGreen.copy(alpha = 0.14f) else scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, if (isActive) SignalGreen else scheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onCastToDevice(dev) }
                                    .testTag("cast_device_${dev.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = when (dev.kind) {
                                            CastDeviceKind.DLNA_RENDERER -> Icons.Rounded.Tv
                                            else -> Icons.Rounded.Cast
                                        },
                                        contentDescription = dev.name,
                                        tint = if (isActive) SignalGreen else TvBrandBlue
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dev.name, color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(dev.subtitle, color = scheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = scheme.outline)
                OutlinedButton(
                    onClick = onOpenSystemCastSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cast_open_system_settings_button")
                ) {
                    Icon(Icons.Rounded.SettingsRemote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sistem Ekran Yansıtma (Miracast / Cast)", fontSize = 12.sp)
                }

                if (streamUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenExternalTvPlayer()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("cast_open_external_tv_player_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Harici TV Oynatıcıda Aç", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kapat") }
        }
    )
}
