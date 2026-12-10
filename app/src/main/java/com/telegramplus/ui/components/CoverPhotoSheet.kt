package com.telegramplus.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.telegramplus.media.CoverImageHelper
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.util.Formatters
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoverPhotoSheet(
    videoName: String,
    durationHintMs: Long?,
    hasExistingCustomCover: Boolean,
    localVideoUri: Uri? = null,
    remoteStreamUrl: String? = null,
    remoteAuthToken: String? = null,
    isSaving: Boolean = false,
    onSaveFromImageUri: (Uri) -> Unit,
    onSaveFromCapturedBitmap: (Bitmap) -> Unit,
    onRemoveCover: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTab by remember { mutableStateOf(0) } // 0 = Galeri, 1 = Videodan Sahne Yakala
    var pickedImageUri by remember { mutableStateOf<Uri?>(null) }
    var capturedFrame by remember { mutableStateOf<Bitmap?>(null) }
    var isGrabbingFrame by remember { mutableStateOf(false) }
    var detectedDurationMs by remember(durationHintMs) {
        mutableLongStateOf((durationHintMs ?: 60_000L).coerceAtLeast(1000L))
    }
    var sliderFraction by remember { mutableFloatStateOf(0.15f) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedImageUri = uri
            selectedTab = 0
        }
    }

    // Debounced video frame grab whenever user enters Frame Capture tab or scrubs timeline slider
    LaunchedEffect(selectedTab, sliderFraction, localVideoUri, remoteStreamUrl) {
        if (selectedTab != 1) return@LaunchedEffect
        delay(260L)
        isGrabbingFrame = true
        val targetMs = (sliderFraction * detectedDurationMs.toFloat()).toLong()
        val headers = if (!remoteAuthToken.isNullOrBlank()) {
            mapOf("Authorization" to "Bearer $remoteAuthToken")
        } else {
            emptyMap()
        }
        val (bmp, dur) = CoverImageHelper.grabVideoFrame(
            context = context,
            localUri = localVideoUri,
            remoteUrl = remoteStreamUrl,
            headers = headers,
            positionMs = targetMs
        )
        if (dur > 0L) detectedDurationMs = dur
        if (bmp != null) {
            capturedFrame = bmp
        }
        isGrabbingFrame = false
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kapak Fotoğrafı Ayarla",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = videoName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Mode Chips: Gallery Picker vs Video Frame Capture
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text("Galeriden Seç") },
                    modifier = Modifier.weight(1f).testTag("cover_tab_gallery")
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    leadingIcon = { Icon(Icons.Rounded.MovieFilter, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text("Sahneden Yakala") },
                    modifier = Modifier.weight(1f).testTag("cover_tab_frame")
                )
            }

            // Aspect-ratio-preserving Preview Surface (NO CROPPING)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (selectedTab == 0) {
                        if (pickedImageUri != null) {
                            AsyncImage(
                                model = pickedImageUri,
                                contentDescription = "Seçilen kapak önizlemesi",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "En-boy oranı korunarak kırpmadan kaydedilir",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        if (capturedFrame != null) {
                            Image(
                                bitmap = capturedFrame!!.asImageBitmap(),
                                contentDescription = "Yakalanan video karesi",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (isGrabbingFrame) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            }
                        } else if (capturedFrame == null) {
                            Text(
                                text = "Zaman çizelgesini kaydırarak bir sahne yakalayın",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pick_cover_gallery_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (pickedImageUri != null) "Başka Görsel Seç" else "Galeriden / Depolamadan Seç")
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val currentPosMs = (sliderFraction * detectedDurationMs.toFloat()).toLong()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Sahne Zamanı",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${Formatters.formatDurationMillis(currentPosMs) ?: "00:00"} / ${Formatters.formatDurationMillis(detectedDurationMs) ?: "--:--"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = sliderFraction,
                        onValueChange = { sliderFraction = it },
                        enabled = !isSaving,
                        modifier = Modifier.testTag("cover_frame_slider")
                    )
                }
            }

            // Primary Save Button
            val canSave = !isSaving && ((selectedTab == 0 && pickedImageUri != null) || (selectedTab == 1 && capturedFrame != null))
            Button(
                onClick = {
                    scope.launch {
                        if (selectedTab == 0 && pickedImageUri != null) {
                            onSaveFromImageUri(pickedImageUri!!)
                        } else if (selectedTab == 1 && capturedFrame != null) {
                            onSaveFromCapturedBitmap(capturedFrame!!)
                        }
                    }
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_cover_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Kapak Kaydediliyor...")
                } else {
                    Text("Kapağı Kaydet")
                }
            }

            if (hasExistingCustomCover && onRemoveCover != null) {
                TextButton(
                    onClick = onRemoveCover,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remove_cover_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Mevcut Özel Kapağı Kaldır", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
