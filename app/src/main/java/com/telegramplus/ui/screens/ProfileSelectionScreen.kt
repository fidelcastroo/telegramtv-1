package com.telegramplus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.data.local.ProfileEntity
import com.telegramplus.data.local.ProfileConstraints
import com.telegramplus.ui.components.TelegramTvLogo
import com.telegramplus.ui.theme.DisplayFontFamily
import com.telegramplus.ui.theme.SignalCrimson
import com.telegramplus.ui.theme.TvBrandBlue

@Composable
fun ProfileSelectionScreen(
    profiles: List<ProfileEntity>,
    onSelectProfile: (ProfileEntity) -> Unit,
    onVerifyPinAndSelect: (ProfileEntity, String) -> Boolean,
    onCreateOrUpdateProfile: (existingId: String?, name: String, avatarColorIndex: Int, faceStyleIndex: Int, pin: String?, isChild: Boolean, clearPin: Boolean) -> Unit,
    onDeleteProfile: (String) -> Unit,
    googleUserDisplayName: String?,
    onOpenGoogleSignIn: () -> Unit = {}
) {
    var isManageMode by remember { mutableStateOf(false) }
    var pinDialogProfile by remember { mutableStateOf<ProfileEntity?>(null) }
    var editDialogProfile by remember { mutableStateOf<ProfileEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    Surface(
        color = Color(0xFF05080E),
        modifier = Modifier
            .fillMaxSize()
            .testTag("profile_selection_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF0B1A2E), Color(0xFF05080E)),
                        radius = 1200f
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top bar: Logo left, Manage pill right + Google account chip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelegramTvLogo(fontSize = 22.sp)

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!googleUserDisplayName.isNullOrBlank()) {
                            Surface(
                                color = Color(0x222997FF),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, TvBrandBlue),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("profile_google_auth_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = TvBrandBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = googleUserDisplayName,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Surface(
                            color = if (isManageMode) TvBrandBlue else Color(0xFF121A24),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, Color(0xFF243244)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { isManageMode = !isManageMode }
                                .testTag("profile_manage_toggle_button")
                        ) {
                            Text(
                                text = if (isManageMode) "Tamamlandı" else "Profilleri yönet",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(32.dp))

                Text(
                    text = "Kim izliyor?",
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 32.sp,
                    color = Color.White
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "İzlemek için bir profil seç.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF8492A6)
                )

                Spacer(Modifier.height(28.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    itemsIndexed(profiles, key = { index, profile -> "profile_${profile.id}_$index" }) { _, profile ->
                        ProfileCard(
                            profile = profile,
                            isManageMode = isManageMode,
                            onClick = {
                                if (isManageMode) {
                                    editDialogProfile = profile
                                } else if (profile.hasPin) {
                                    pinDialogProfile = profile
                                } else {
                                    onSelectProfile(profile)
                                }
                            }
                        )
                    }

                    if (profiles.size < ProfileConstraints.MAX_PROFILES) {
                        item(key = "add_profile_card") {
                            AddProfileCard(
                                onClick = { showCreateDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }

    // PIN Verification Dialog
    pinDialogProfile?.let { prof ->
        PinVerificationDialog(
            profileName = prof.name,
            onVerify = { pin ->
                val ok = onVerifyPinAndSelect(prof, pin)
                if (ok) {
                    pinDialogProfile = null
                }
                ok
            },
            onDismiss = { pinDialogProfile = null }
        )
    }

    // Create / Edit Profile Dialog
    if (showCreateDialog || editDialogProfile != null) {
        val target = editDialogProfile
        ProfileEditorDialog(
            existingProfile = target,
            onSave = { name, colorIdx, faceIdx, pin, isChild, clearPin ->
                onCreateOrUpdateProfile(target?.id, name, colorIdx, faceIdx, pin, isChild, clearPin)
                showCreateDialog = false
                editDialogProfile = null
            },
            onDelete = target?.let { p ->
                {
                    onDeleteProfile(p.id)
                    editDialogProfile = null
                }
            },
            onDismiss = {
                showCreateDialog = false
                editDialogProfile = null
            }
        )
    }
}

@Composable
private fun ProfileCard(
    profile: ProfileEntity,
    isManageMode: Boolean,
    onClick: () -> Unit
) {
    val themeColors = ProfileAvatarTheme.fromIndex(profile.avatarColorIndex)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("profile_card_${profile.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(themeColors))
                .border(2.dp, if (isManageMode) Color.White.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            ProfileFaceCanvas(faceStyleIndex = profile.faceStyleIndex)

            if (profile.isChild) {
                Surface(
                    color = Color(0xCC111827),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Çocuk",
                        color = Color(0xFFFBBF24),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (profile.hasPin) {
                Surface(
                    color = Color(0xCC111827),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(32.dp),
                    shadowElevation = 6.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "PIN Korumalı",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (isManageMode) {
                Surface(
                    color = Color(0xDD000000),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = "Düzenle",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = profile.name,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AddProfileCard(onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("add_profile_button")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF0F172A))
                .border(BorderStroke(2.dp, Color(0xFF334155)), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Profil ekle",
                tint = Color(0xFF94A3B8),
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Profil ekle",
            color = Color(0xFF94A3B8),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ProfileFaceCanvas(faceStyleIndex: Int) {
    Canvas(modifier = Modifier.size(64.dp)) {
        val w = size.width
        val h = size.height
        val eyeColor = Color(0xFF1E293B)
        when (faceStyleIndex % 6) {
            0 -> { // Smile
                drawCircle(eyeColor, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(w * 0.35f, h * 0.4f))
                drawCircle(eyeColor, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(w * 0.65f, h * 0.4f))
                // Smile arc
                drawArc(
                    color = eyeColor,
                    startAngle = 10f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.28f, h * 0.5f),
                    size = androidx.compose.ui.geometry.Size(w * 0.44f, h * 0.3f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx())
                )
            }
            1 -> { // Wink
                drawCircle(eyeColor, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(w * 0.35f, h * 0.4f))
                // Wink line
                drawLine(
                    color = eyeColor,
                    start = androidx.compose.ui.geometry.Offset(w * 0.58f, h * 0.4f),
                    end = androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.42f),
                    strokeWidth = 4.dp.toPx()
                )
                drawArc(
                    color = eyeColor,
                    startAngle = 10f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.28f, h * 0.5f),
                    size = androidx.compose.ui.geometry.Size(w * 0.44f, h * 0.3f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx())
                )
            }
            2 -> { // Chill / Neutral
                drawRect(
                    color = eyeColor,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.28f, h * 0.38f),
                    size = androidx.compose.ui.geometry.Size(14.dp.toPx(), 5.dp.toPx())
                )
                drawRect(
                    color = eyeColor,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.58f, h * 0.38f),
                    size = androidx.compose.ui.geometry.Size(14.dp.toPx(), 5.dp.toPx())
                )
                drawLine(
                    color = eyeColor,
                    start = androidx.compose.ui.geometry.Offset(w * 0.35f, h * 0.65f),
                    end = androidx.compose.ui.geometry.Offset(w * 0.65f, h * 0.65f),
                    strokeWidth = 4.dp.toPx()
                )
            }
            3 -> { // Big Happy Laugh
                drawCircle(eyeColor, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(w * 0.35f, h * 0.38f))
                drawCircle(eyeColor, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(w * 0.65f, h * 0.38f))
                drawArc(
                    color = eyeColor,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.3f, h * 0.48f),
                    size = androidx.compose.ui.geometry.Size(w * 0.4f, h * 0.32f)
                )
            }
            4 -> { // Cool shades
                drawRect(
                    color = eyeColor,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.35f),
                    size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.16f)
                )
                drawArc(
                    color = eyeColor,
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.52f),
                    size = androidx.compose.ui.geometry.Size(w * 0.36f, h * 0.25f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx())
                )
            }
            else -> { // Spark / Star eyes
                drawCircle(eyeColor, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(w * 0.35f, h * 0.4f))
                drawCircle(eyeColor, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(w * 0.65f, h * 0.4f))
                drawArc(
                    color = eyeColor,
                    startAngle = 10f,
                    sweepAngle = 160f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.28f, h * 0.5f),
                    size = androidx.compose.ui.geometry.Size(w * 0.44f, h * 0.3f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx())
                )
            }
        }
    }
}

object ProfileAvatarTheme {
    val themes = listOf(
        listOf(Color(0xFF2563EB), Color(0xFF1D4ED8)), // Blue
        listOf(Color(0xFFF97316), Color(0xFFEF4444)), // Coral Orange
        listOf(Color(0xFF10B981), Color(0xFF059669)), // Green
        listOf(Color(0xFFF59E0B), Color(0xFFD97706)), // Gold Yellow
        listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9)), // Purple
        listOf(Color(0xFFEC4899), Color(0xFFBE185D))  // Pink
    )

    fun fromIndex(idx: Int): List<Color> {
        return themes[idx % themes.size]
    }
}

@Composable
private fun PinVerificationDialog(
    profileName: String,
    onVerify: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    var pinDraft by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF111827),
        title = {
            Text(
                text = "$profileName • PIN Koruması",
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Bu profili açmak için 4 haneli PIN kodunu girin.",
                    color = Color(0xFF9CA3AF),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )

                OutlinedTextField(
                    value = pinDraft,
                    onValueChange = {
                        if (it.length <= 4 && it.all { ch -> ch.isDigit() }) {
                            pinDraft = it
                            errorMessage = null
                            if (it.length == 4) {
                                if (!onVerify(it)) {
                                    errorMessage = "Hatalı PIN, tekrar deneyin."
                                    pinDraft = ""
                                }
                            }
                        }
                    },
                    label = { Text("4 Haneli PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.width(180.dp)
                )

                errorMessage?.let {
                    Text(text = it, color = SignalCrimson, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pinDraft.length == 4) {
                        if (!onVerify(pinDraft)) {
                            errorMessage = "Hatalı PIN, tekrar deneyin."
                            pinDraft = ""
                        }
                    } else {
                        errorMessage = "Lütfen 4 haneli PIN girin"
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = TvBrandBlue)
            ) {
                Text("Doğrula")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal", color = Color(0xFF9CA3AF))
            }
        }
    )
}

@Composable
private fun ProfileEditorDialog(
    existingProfile: ProfileEntity?,
    onSave: (name: String, colorIdx: Int, faceIdx: Int, pin: String?, isChild: Boolean, clearPin: Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var nameDraft by remember(existingProfile) { mutableStateOf(existingProfile?.name ?: "") }
    var colorIdx by remember(existingProfile) { mutableStateOf(existingProfile?.avatarColorIndex ?: 0) }
    var faceIdx by remember(existingProfile) { mutableStateOf(existingProfile?.faceStyleIndex ?: 0) }
    var pinDraft by remember(existingProfile) { mutableStateOf("") }
    var clearExistingPin by remember(existingProfile) { mutableStateOf(false) }
    var isChild by remember(existingProfile) { mutableStateOf(existingProfile?.isChild == true) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF111827),
        title = {
            Text(
                text = if (existingProfile != null) "Profili Düzenle" else "Yeni Profil Ekle",
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it; errorText = null },
                    label = { Text("Profil Adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(text = "Renk Teması", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ProfileAvatarTheme.themes.indices.forEach { idx ->
                        val colors = ProfileAvatarTheme.fromIndex(idx)
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(colors))
                                .border(2.dp, if (colorIdx == idx) Color.White else Color.Transparent, CircleShape)
                                .clickable { colorIdx = idx }
                        )
                    }
                }

                Text(text = "Yüz İfadesi", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    (0..5).forEach { fIdx ->
                        Surface(
                            color = if (faceIdx == fIdx) TvBrandBlue else Color(0xFF1F2937),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .size(36.dp)
                                .clickable { faceIdx = fIdx }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(text = "${fIdx + 1}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = pinDraft,
                    onValueChange = {
                        if (it.length <= 4 && it.all { ch -> ch.isDigit() }) {
                            pinDraft = it
                            if (it.isNotEmpty()) clearExistingPin = false
                        }
                    },
                    label = {
                        Text(
                            if (existingProfile?.hasPin == true && !clearExistingPin) "Yeni 4 Haneli PIN (Değiştirmek için)"
                            else "4 Haneli PIN (İsteğe bağlı)"
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (existingProfile?.hasPin == true && pinDraft.isEmpty()) {
                    FilterChip(
                        selected = clearExistingPin,
                        onClick = { clearExistingPin = !clearExistingPin },
                        label = {
                            Text(if (clearExistingPin) "Mevcut PIN kaldırılacak" else "Mevcut PIN'i Kaldır")
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Çocuk Profili", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Text(text = "Yetişkin içerikler ve 18+ öğeler gizlenir", color = Color(0xFF9CA3AF), fontSize = 11.sp)
                    }
                    Switch(
                        checked = isChild,
                        onCheckedChange = { isChild = it }
                    )
                }

                errorText?.let {
                    Text(text = it, color = SignalCrimson, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = nameDraft.trim()
                    if (clean.isBlank()) {
                        errorText = "Lütfen profil adı girin"
                        return@Button
                    }
                    onSave(clean, colorIdx, faceIdx, pinDraft.takeIf { it.length == 4 }, isChild, clearExistingPin && pinDraft.length < 4)
                },
                colors = ButtonDefaults.buttonColors(containerColor = TvBrandBlue)
            ) {
                Text("Kaydet")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Sil", color = SignalCrimson)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("İptal", color = Color(0xFF9CA3AF))
                }
            }
        }
    )
}
