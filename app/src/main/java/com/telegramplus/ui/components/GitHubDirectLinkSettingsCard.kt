package com.telegramplus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.directshare.DEFAULT_DIRECT_SHARE_REPO
import com.telegramplus.directshare.DirectShareUiState
import com.telegramplus.directshare.DirectShareUtils
import com.telegramplus.ui.theme.SignalAmber
import com.telegramplus.ui.theme.SignalCrimson
import com.telegramplus.ui.theme.SignalGreen
import com.telegramplus.ui.theme.TvBrandBlue

@Composable
fun GitHubDirectLinkSettingsCard(
    directShareState: DirectShareUiState,
    onTokenChange: (String) -> Unit,
    onRepoNameChange: (String) -> Unit,
    onPrepareRepo: () -> Unit,
    onMakePrivateNow: () -> Unit,
    onDismissBanner: () -> Unit,
    compactMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var showTokenPlainText by remember { mutableStateOf(false) }

    val privacyColor = if (directShareState.isRepoPrivate) SignalGreen else SignalAmber
    val repoDisplay = if (directShareState.detectedOwner.isNotBlank()) {
        "${directShareState.detectedOwner}/${directShareState.repoNameInput.ifBlank { DEFAULT_DIRECT_SHARE_REPO }}"
    } else {
        "24 saat geçerli indirme linki deposu"
    }

    Surface(
        color = scheme.surfaceContainer,
        shape = RoundedCornerShape(if (compactMode) 18.dp else 24.dp),
        border = BorderStroke(1.dp, scheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("github_direct_link_settings_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (compactMode) 14.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(TvBrandBlue.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = "GitHub Direkt Link Ayarları",
                            tint = TvBrandBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GitHub Direkt Link Ayarları",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = if (compactMode) 14.sp else 16.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = repoDisplay,
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    color = privacyColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, privacyColor.copy(alpha = 0.4f)),
                    modifier = Modifier.testTag("github_direct_link_privacy_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (directShareState.isRepoPrivate) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            tint = privacyColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (directShareState.isRepoPrivate) "Private" else "24s Public",
                            color = privacyColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (!directShareState.errorMessage.isNullOrBlank() || !directShareState.statusMessage.isNullOrBlank()) {
                val isError = !directShareState.errorMessage.isNullOrBlank()
                val bannerColor = if (isError) SignalCrimson else SignalGreen
                Surface(
                    color = bannerColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isError) Icons.Rounded.Close else Icons.Rounded.CheckCircle,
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
                            onClick = onDismissBanner,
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

            if (!directShareState.isRepoPrivate && directShareState.remainingMillis > 0L) {
                Surface(
                    color = SignalAmber.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = DirectShareUtils.formatRemainingCountdown(directShareState.remainingMillis),
                            color = scheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onMakePrivateNow,
                            enabled = !directShareState.isTogglingPrivacy && !directShareState.isUploading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("github_direct_link_make_private_button")
                        ) {
                            Text("Şimdi Private Yap", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = directShareState.githubTokenInput,
                onValueChange = onTokenChange,
                label = { Text("GitHub Token (ghp_...)") },
                placeholder = { Text("ghp_xxxxxxxxxxxxxxxxxxxx") },
                singleLine = true,
                enabled = !directShareState.isPreparingRepo && !directShareState.isUploading,
                visualTransformation = if (showTokenPlainText) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = TvBrandBlue
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showTokenPlainText = !showTokenPlainText },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (showTokenPlainText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showTokenPlainText) "Tokeni Gizle" else "Tokeni Göster",
                            tint = scheme.onSurfaceVariant
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvBrandBlue,
                    unfocusedBorderColor = scheme.outline,
                    focusedTextColor = scheme.onSurface,
                    unfocusedTextColor = scheme.onSurface
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_direct_link_token_input")
            )

            OutlinedTextField(
                value = directShareState.repoNameInput,
                onValueChange = onRepoNameChange,
                label = { Text("Depolama Deposu Adı") },
                placeholder = { Text(DEFAULT_DIRECT_SHARE_REPO) },
                singleLine = true,
                enabled = !directShareState.isPreparingRepo && !directShareState.isUploading,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvBrandBlue,
                    unfocusedBorderColor = scheme.outline,
                    focusedTextColor = scheme.onSurface,
                    unfocusedTextColor = scheme.onSurface
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_direct_link_repo_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPrepareRepo,
                    enabled = !directShareState.isPreparingRepo && !directShareState.isUploading,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TvBrandBlue,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("github_direct_link_prepare_button")
                ) {
                    if (directShareState.isPreparingRepo) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Hazırlanıyor...", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("Depoyu Otomatik Hazırla", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (!directShareState.isRepoPrivate) {
                    OutlinedButton(
                        onClick = onMakePrivateNow,
                        enabled = !directShareState.isTogglingPrivacy && !directShareState.isUploading,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("github_direct_link_lock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Depoyu Private Yap",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Private Yap", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
