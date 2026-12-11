package com.telegramplus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.cloud.CloudSyncStatus
import com.telegramplus.cloud.GoogleAuthUser
import com.telegramplus.data.local.AppSettings
import com.telegramplus.data.local.ProfileEntity
import com.telegramplus.directshare.DirectShareUiState
import com.telegramplus.engine.GlobalTransferTelemetry
import com.telegramplus.engine.TechLogEntry
import com.telegramplus.telegram.TelegramSessionState
import com.telegramplus.ui.components.GitHubDirectLinkSettingsCard
import com.telegramplus.ui.components.TelegramTvLogo
import com.telegramplus.ui.theme.DisplayFontFamily
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.SignalGreen
import com.telegramplus.ui.theme.TvBrandBlue
import com.telegramplus.util.Formatters
import org.drinkless.tdlib.TdApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: AppSettings,
    telemetry: GlobalTransferTelemetry,
    techLogs: List<TechLogEntry>,
    telegramSession: TelegramSessionState,
    telegramTotalStoredBytes: Long,
    isTelegramBusy: Boolean,
    isTelegramSyncing: Boolean,
    telegramError: String?,
    onOpenTransfers: () -> Unit,
    directShareState: DirectShareUiState = DirectShareUiState(),
    onDirectShareTokenChange: (String) -> Unit = {},
    onDirectShareRepoNameChange: (String) -> Unit = {},
    onPrepareDirectShareRepo: () -> Unit = {},
    onMakeDirectShareRepoPrivateNow: () -> Unit = {},
    onDismissDirectShareBanner: () -> Unit = {},
    onOpenSetupGuide: () -> Unit,
    onSendTelegramCode: (apiId: String, apiHash: String, phone: String) -> Unit,
    onVerifyTelegramCode: (String) -> Unit,
    onVerifyTelegramPassword: (String) -> Unit,
    onCancelTelegramCodeStep: () -> Unit,
    onSyncTelegramIndex: () -> Unit,
    onRescanTelegramChannel: () -> Unit = {},
    onLogoutTelegram: () -> Unit,
    onToggleHttp1Turbo: (Boolean) -> Unit,
    onSetConcurrentUploads: (Int) -> Unit,
    onSetConcurrentDownloads: (Int) -> Unit,
    onExportConfigJson: () -> Unit,
    onImportConfigJson: () -> Unit,
    onClearLogs: () -> Unit,
    activeProfile: ProfileEntity? = null,
    googleUser: GoogleAuthUser? = null,
    cloudSyncStatus: CloudSyncStatus = CloudSyncStatus(),
    onSwitchProfile: () -> Unit = {},
    onSignInGoogle: () -> Unit = {},
    onSignOutGoogle: () -> Unit = {},
    onSyncCloudNow: () -> Unit = {},
    onToggleAutoDeleteCompleted: (Boolean) -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    var showAdvancedSheet by remember { mutableStateOf(false) }

    // Telegram login input drafts
    var tgApiIdDraft by remember(settings.telegramApiId) {
        mutableStateOf(if (settings.telegramApiId > 0) settings.telegramApiId.toString() else "94575")
    }
    var tgApiHashDraft by remember(settings.telegramApiHash) {
        mutableStateOf(settings.telegramApiHash.ifBlank { "a3406de8d171bb422bb6ddf3bbd800e2" })
    }
    var tgPhoneDraft by remember(settings.telegramPhoneNumber) {
        mutableStateOf(settings.telegramPhoneNumber)
    }
    var tgCodeDraft by remember { mutableStateOf("") }
    var tgPasswordDraft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Top Bar: Telegram TV Logo
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TelegramTvLogo(fontSize = 18.sp)
        }

        // Title: Ayarlar
        Text(
            text = "Ayarlar",
            color = scheme.onBackground,
            fontFamily = DisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
            letterSpacing = (-0.5).sp
        )

        // 1. Hesap ve Bulut Eşitleme Kartı
        Surface(
            color = scheme.surfaceContainer,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_account_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hesap",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(Modifier.height(3.dp))
                        val accountEmail = googleUser?.email?.takeIf { it.isNotBlank() } ?: "Oturum kapalı"
                        Text(
                            text = accountEmail,
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            modifier = Modifier.testTag("settings_account_email")
                        )
                        val syncTs = cloudSyncStatus.lastSyncedAtMs ?: settings.lastCloudSyncAtMs.takeIf { it > 0L }
                        val syncLabel = remember(syncTs) {
                            if (syncTs != null && syncTs > 0L) {
                                val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
                                "Son eşitleme: ${fmt.format(Date(syncTs))}"
                            } else {
                                "Son eşitleme: Henüz eşitlenmedi"
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = syncLabel,
                            color = scheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            modifier = Modifier.testTag("settings_cloud_sync_timestamp")
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = onSignOutGoogle,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.surfaceContainerHighest,
                            contentColor = Color(0xFFF87171)
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("settings_google_signout_button")
                    ) {
                        Text("Çıkış Yap", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }

                if (!cloudSyncStatus.error.isNullOrBlank()) {
                    Surface(
                        color = scheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = cloudSyncStatus.error,
                            color = scheme.onErrorContainer,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                OutlinedButton(
                    onClick = onSyncCloudNow,
                    enabled = !cloudSyncStatus.isSyncing && googleUser != null,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("settings_cloud_sync_button")
                ) {
                    if (cloudSyncStatus.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = TvBrandBlue,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Buluta Eşitleniyor...", color = TvBrandBlue, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    } else {
                        Text("Buluta Eşitle", color = TvBrandBlue, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }

        // 2. Aktarımlar, Otomatik Silme & Kurulum Rehberi
        Surface(
            color = scheme.surfaceContainer,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Tamamlanan İndirmeleri Otomatik Sil",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "İzleme veya dinleme %100 bittiğinde çevrimdışı kopyayı cihazdan kaldırır",
                            color = scheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.autoDeleteCompletedDownloads,
                        onCheckedChange = onToggleAutoDeleteCompleted,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = TvBrandBlue),
                        modifier = Modifier.testTag("settings_auto_delete_switch")
                    )
                }
                HorizontalDivider(color = scheme.outline, thickness = 1.dp)
                NavigationRowItem(
                    title = "Aktarımlar",
                    testTag = "settings_row_transfers",
                    onClick = onOpenTransfers
                )
                HorizontalDivider(color = scheme.outline, thickness = 1.dp)
                NavigationRowItem(
                    title = "Kurulum Rehberi",
                    testTag = "settings_row_setup_guide",
                    onClick = onOpenSetupGuide
                )
            }
        }

        // 3. Gelişmiş Ayarlar (Aktif Profil, Telegram Bağlantısı, GitHub Direkt Link, Yedekleme, Motor ve Günlük)
        Surface(
            color = scheme.surfaceContainer,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_advanced_section")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvancedSheet = !showAdvancedSheet }
                        .padding(16.dp)
                        .testTag("settings_advanced_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gelişmiş Ayarlar",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "Profil, Telegram, GitHub, yedekleme, motor ve günlük",
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Icon(
                        imageVector = if (showAdvancedSheet) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (showAdvancedSheet) "Daralt" else "Genişlet",
                        tint = scheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(visible = showAdvancedSheet) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        HorizontalDivider(color = scheme.outline)

                        // Aktif Profil Kartı
                        Surface(
                            color = scheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, scheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(TvBrandBlue),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "Aktif Profil",
                                            color = scheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Text(
                                            text = activeProfile?.name ?: "Profil Seçilmedi",
                                            color = scheme.onSurface,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                                Button(
                                    onClick = onSwitchProfile,
                                    shape = RoundedCornerShape(18.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scheme.surfaceContainerHighest,
                                        contentColor = scheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_switch_profile_button")
                                ) {
                                    Text("Değiştir", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Telegram Bağlantısı Kartı
                        Surface(
                            color = scheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, scheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(scheme.surfaceContainerHighest),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = scheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Telegram Bağlantısı",
                                            color = scheme.onSurface,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        val phoneDisplay = if (telegramSession.phoneNumber.isNotBlank()) {
                                            formatMaskedPhone(telegramSession.phoneNumber)
                                        } else if (settings.telegramPhoneNumber.isNotBlank()) {
                                            formatMaskedPhone(settings.telegramPhoneNumber)
                                        } else {
                                            "+90 5•• ••• •• ••"
                                        }
                                        Text(
                                            text = phoneDisplay,
                                            color = scheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }

                                    if (telegramSession.isConnected) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(SignalGreen)
                                            )
                                            Text(
                                                text = "Bağlı",
                                                color = SignalGreen,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
                                            )
                                        }
                                    } else if (isTelegramBusy) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                color = TvBrandBlue,
                                                strokeWidth = 2.dp
                                            )
                                            Text(
                                                text = "Bağlanıyor",
                                                color = TvBrandBlue,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Bağlı Değil",
                                            color = scheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }

                                // Info lines
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = if (telegramSession.isConnected) {
                                            "TDLib oturumu aktif • Çevrimdışı gizlilik açık"
                                        } else {
                                            "TDLib bulut oturumu • Çevrimdışı gizlilik modu"
                                        },
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                    val usedStr = Formatters.formatBytes(telegramTotalStoredBytes)
                                    val activeChannelName = telegramSession.channelTitle.ifBlank {
                                        settings.telegramChannelTitle.ifBlank { "TG TV+" }
                                    }
                                    Text(
                                        text = "Kanal: $activeChannelName • $usedStr kullanıldı",
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = "Yükleme hedefi: Telegram Bulut",
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                }

                                if (!telegramError.isNullOrBlank() && !isTelegramBusy && !telegramSession.isConnected) {
                                    Surface(
                                        color = scheme.errorContainer,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = telegramError,
                                            color = scheme.onErrorContainer,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                }

                                if (telegramSession.isConnected) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = onSyncTelegramIndex,
                                                enabled = !isTelegramSyncing && !isTelegramBusy,
                                                shape = RoundedCornerShape(22.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = TvBrandBlue,
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("settings_sync_index_button")
                                            ) {
                                                if (isTelegramSyncing) {
                                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                                } else {
                                                    Text("İndeksi Eşitle", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                                }
                                            }

                                            Button(
                                                onClick = onLogoutTelegram,
                                                enabled = !isTelegramBusy,
                                                shape = RoundedCornerShape(22.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = scheme.surfaceContainerHighest,
                                                    contentColor = Color(0xFFF87171)
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("settings_logout_button")
                                            ) {
                                                Text("Çıkış Yap", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = onRescanTelegramChannel,
                                            enabled = !isTelegramSyncing && !isTelegramBusy,
                                            shape = RoundedCornerShape(22.dp),
                                            border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.55f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("settings_rescan_channel_button")
                                        ) {
                                            Text(
                                                text = if (isTelegramSyncing) {
                                                    "Kanal Taranıyor..."
                                                } else {
                                                    "Telegram Kanalını Yeniden Eşitle"
                                                },
                                                color = TvBrandBlue,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        when (telegramSession.authState) {
                                            is TdApi.AuthorizationStateWaitCode -> {
                                                OutlinedTextField(
                                                    value = tgCodeDraft,
                                                    onValueChange = { tgCodeDraft = it },
                                                    label = { Text("Telegram Onay Kodu") },
                                                    singleLine = true,
                                                    enabled = !isTelegramBusy,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { onVerifyTelegramCode(tgCodeDraft) },
                                                        enabled = !isTelegramBusy,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .defaultMinSize(minHeight = 48.dp)
                                                    ) {
                                                        if (isTelegramBusy) {
                                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                                        } else {
                                                            Text("Kodu Doğrula")
                                                        }
                                                    }
                                                    OutlinedButton(
                                                        onClick = onCancelTelegramCodeStep,
                                                        enabled = !isTelegramBusy,
                                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                    ) { Text("İptal") }
                                                }
                                            }
                                            is TdApi.AuthorizationStateWaitPassword -> {
                                                OutlinedTextField(
                                                    value = tgPasswordDraft,
                                                    onValueChange = { tgPasswordDraft = it },
                                                    label = { Text("2FA Şifresi") },
                                                    singleLine = true,
                                                    enabled = !isTelegramBusy,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { onVerifyTelegramPassword(tgPasswordDraft) },
                                                        enabled = !isTelegramBusy,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .defaultMinSize(minHeight = 48.dp)
                                                    ) {
                                                        if (isTelegramBusy) {
                                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                                        } else {
                                                            Text("Şifreyi Doğrula")
                                                        }
                                                    }
                                                    OutlinedButton(
                                                        onClick = onCancelTelegramCodeStep,
                                                        enabled = !isTelegramBusy,
                                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                    ) { Text("İptal") }
                                                }
                                            }
                                            else -> {
                                                OutlinedTextField(
                                                    value = tgPhoneDraft,
                                                    onValueChange = { tgPhoneDraft = it },
                                                    label = { Text("Telefon (+90...)") },
                                                    singleLine = true,
                                                    enabled = !isTelegramBusy,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                Button(
                                                    onClick = {
                                                        onSendTelegramCode(tgApiIdDraft, tgApiHashDraft, tgPhoneDraft)
                                                    },
                                                    enabled = !isTelegramBusy,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .defaultMinSize(minHeight = 48.dp),
                                                    colors = ButtonDefaults.buttonColors(containerColor = TvBrandBlue, contentColor = Color.White)
                                                ) {
                                                    if (isTelegramBusy) {
                                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                                        Spacer(Modifier.width(8.dp))
                                                        Text("Bağlanılıyor...")
                                                    } else {
                                                        Text("Telegram İle Giriş Yap")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // GitHub Direkt Link Ayarları Kartı
                        GitHubDirectLinkSettingsCard(
                            directShareState = directShareState,
                            onTokenChange = onDirectShareTokenChange,
                            onRepoNameChange = onDirectShareRepoNameChange,
                            onPrepareRepo = onPrepareDirectShareRepo,
                            onMakePrivateNow = onMakeDirectShareRepoPrivateNow,
                            onDismissBanner = onDismissDirectShareBanner
                        )

                        // AYAR YEDEKLEME (JSON)
                        SectionHeader("AYAR YEDEKLEME (JSON)")
                        Surface(
                            color = scheme.surfaceContainerLow,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, scheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "Telegram yapılandırması güncellemelere karşı otomatik yedeklenir.",
                                    color = scheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = onExportConfigJson,
                                        shape = RoundedCornerShape(22.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = scheme.surfaceContainerHighest,
                                            contentColor = scheme.onSurface
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("settings_export_backup_button")
                                    ) {
                                        Text("Dışa Aktar", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    }

                                    Button(
                                        onClick = onImportConfigJson,
                                        shape = RoundedCornerShape(22.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = scheme.surfaceContainerHighest,
                                            contentColor = scheme.onSurface
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("settings_import_backup_button")
                                    ) {
                                        Text("İçe Aktar", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = scheme.outline)

                        // HTTP/1 Turbo Mode
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("HTTP/1.1 Turbo Akış Modu", color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text("Doğrudan soket üzerinden yüksek hızlı indirme", color = scheme.onSurfaceVariant, fontSize = 11.sp)
                            }
                            Switch(
                                checked = settings.http1TurboMode,
                                onCheckedChange = onToggleHttp1Turbo,
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = TvBrandBlue)
                            )
                        }

                        // Concurrent Transfers
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Eşzamanlı Yüklemeler: ${settings.maxConcurrentUploads}", color = scheme.onSurface, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (1..3).forEach { n ->
                                    FilterChip(
                                        selected = settings.maxConcurrentUploads == n,
                                        onClick = { onSetConcurrentUploads(n) },
                                        label = { Text("$n") }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Eşzamanlı İndirmeler: ${settings.maxConcurrentDownloads}", color = scheme.onSurface, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (1..3).forEach { n ->
                                    FilterChip(
                                        selected = settings.maxConcurrentDownloads == n,
                                        onClick = { onSetConcurrentDownloads(n) },
                                        label = { Text("$n") }
                                    )
                                }
                            }
                        }

                        // Tech Logs
                        HorizontalDivider(color = scheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Teknik Günlük (${techLogs.size} kayıt)", color = scheme.onSurface, fontSize = 13.sp)
                            if (techLogs.isNotEmpty()) {
                                TextButton(onClick = onClearLogs) {
                                    Text("Temizle", color = Color(0xFFF87171), fontSize = 12.sp)
                                }
                            }
                        }

                        if (techLogs.isNotEmpty()) {
                            Surface(
                                color = scheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    techLogs.takeLast(30).forEach { log ->
                                        Text(
                                            text = "[${log.timestamp}] ${log.tag}: ${log.message}",
                                            color = scheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun NavigationRowItem(
    title: String,
    testTag: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = scheme.onSurface,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant
        )
    }
}

private fun formatMaskedPhone(phone: String): String {
    val clean = phone.filter { it.isDigit() }
    if (clean.length < 10) return phone
    val country = if (clean.startsWith("90")) "+90" else "+${clean.take(2)}"
    val rest = if (clean.startsWith("90")) clean.drop(2) else clean.drop(2)
    val part1 = rest.take(1)
    return "$country $part1•• ••• •• ••"
}
