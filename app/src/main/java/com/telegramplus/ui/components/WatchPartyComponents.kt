package com.telegramplus.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.cloud.GoogleAuthUser
import com.telegramplus.cloud.WatchPartyMessage
import com.telegramplus.cloud.WatchPartyRoom
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.SignalCrimson
import com.telegramplus.ui.theme.SignalGreen
import com.telegramplus.ui.theme.TvBrandBlue
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random

val WATCH_PARTY_REACTIONS = listOf("🔥", "😂", "😮", "❤️", "👏")

data class WatchPartyDialogTarget(
    val mediaId: String,
    val mediaTitle: String,
    val streamUrl: String,
    val initialPositionMs: Long = 0L
)

@Composable
fun WatchPartyDialog(
    target: WatchPartyDialogTarget?,
    googleUser: GoogleAuthUser?,
    activeRoom: WatchPartyRoom?,
    isBusy: Boolean,
    errorText: String?,
    onRequestGoogleSignIn: () -> Unit,
    onCreateRoom: (WatchPartyDialogTarget) -> Unit,
    onJoinRoom: (String) -> Unit,
    onLeaveRoom: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var joinCodeDraft by remember { mutableStateOf("") }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1_800L)
            copiedFeedback = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Group, contentDescription = null, tint = TvBrandBlue)
                Text(
                    text = "Birlikte İzle",
                    color = scheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    googleUser == null -> {
                        Text(
                            text = "Birlikte İzle odası oluşturmak veya bir arkadaşının odasına katılmak için Google hesabınla giriş yapmalısın.",
                            color = scheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        Button(
                            onClick = onRequestGoogleSignIn,
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = TvBrandBlue, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("watch_party_google_signin_button")
                        ) {
                            Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Google ile Giriş Yap", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    activeRoom != null -> {
                        Surface(
                            color = scheme.surfaceContainerLow,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (activeRoom.isHost) "YÖNETİCİ ODASI AKTİF" else "ODAYA BAĞLANDIN",
                                    color = SignalGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = activeRoom.mediaTitle,
                                    color = scheme.onSurface,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        Text("Oda Kodu", color = scheme.onSurfaceVariant, fontSize = 11.sp)
                                        Text(
                                            text = activeRoom.roomCode,
                                            color = TvBrandBlue,
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 20.sp,
                                            letterSpacing = 1.4.sp
                                        )
                                    }
                                    Text(
                                        text = "${activeRoom.memberUids.size} izleyici",
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(activeRoom.roomCode))
                                            copiedFeedback = true
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .testTag("watch_party_copy_code")
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (copiedFeedback) "Kopyalandı" else "Kopyala", fontSize = 12.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(
                                                    Intent.EXTRA_TEXT,
                                                    "Telegram TV+ Birlikte İzle odama katıl! Kod: ${activeRoom.roomCode} (${activeRoom.mediaTitle})"
                                                )
                                            }
                                            runCatching {
                                                context.startActivity(Intent.createChooser(sendIntent, "Oda Kodunu Paylaş"))
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .testTag("watch_party_share_code")
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Paylaş", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onLeaveRoom,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("watch_party_leave_button")
                        ) {
                            Text(
                                text = if (activeRoom.isHost) "Odayı Kapat" else "Odadan Ayrıl",
                                color = SignalCrimson,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    else -> {
                        if (target != null) {
                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = target.mediaTitle,
                                        color = scheme.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Button(
                                        onClick = { onCreateRoom(target) },
                                        enabled = !isBusy,
                                        shape = RoundedCornerShape(18.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = TvBrandBlue,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("watch_party_create_button")
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Text("Oda Oluştur", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = "VEYA BİR ODAYA KATIL",
                            color = scheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )

                        OutlinedTextField(
                            value = joinCodeDraft,
                            onValueChange = { joinCodeDraft = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(12) },
                            placeholder = { Text("6 Haneli Oda Kodu (örn. 8K29QM)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("watch_party_code_input")
                        )

                        Button(
                            onClick = { onJoinRoom(joinCodeDraft) },
                            enabled = !isBusy && joinCodeDraft.length >= 4,
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.surfaceContainerHighest,
                                contentColor = scheme.onSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("watch_party_join_button")
                        ) {
                            Text("Odaya Katıl", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        color = SignalCrimson,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kapat") }
        }
    )
}

private data class FloatingReactionBubble(
    val uid: String,
    val emoji: String,
    val startXOffsetDp: Int
)

@Composable
fun WatchPartyPlayerHud(
    room: WatchPartyRoom,
    messages: List<WatchPartyMessage>,
    onSendChat: (String) -> Unit,
    onSendReaction: (String) -> Unit,
    onOpenRoomSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showChatDrawer by remember { mutableStateOf(false) }
    var chatDraft by remember { mutableStateOf("") }
    val seenReactionIds = remember(room.roomCode) { mutableSetOf<String>() }
    val floatingReactions = remember(room.roomCode) { mutableStateListOf<FloatingReactionBubble>() }

    LaunchedEffect(messages) {
        messages.filter { it.isReaction }.takeLast(6).forEach { msg ->
            if (seenReactionIds.add(msg.id)) {
                floatingReactions.add(
                    FloatingReactionBubble(
                        uid = msg.id,
                        emoji = msg.text,
                        startXOffsetDp = Random.nextInt(-36, 24)
                    )
                )
            }
        }
    }

    Box(modifier = modifier) {
        // Floating emoji reaction overlays
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 28.dp, bottom = 92.dp)
        ) {
            floatingReactions.forEach { bubble ->
                val yOffset = remember(bubble.uid) { Animatable(0f) }
                val alpha = remember(bubble.uid) { Animatable(1f) }
                LaunchedEffect(bubble.uid) {
                    yOffset.animateTo(-140f, animationSpec = tween(durationMillis = 1_500))
                    alpha.animateTo(0f, animationSpec = tween(durationMillis = 400))
                    floatingReactions.removeAll { it.uid == bubble.uid }
                }
                Text(
                    text = bubble.emoji,
                    fontSize = 30.sp,
                    modifier = Modifier
                        .offset { IntOffset(bubble.startXOffsetDp.dp.roundToPx(), yOffset.value.roundToInt()) }
                        .alpha(alpha.value)
                )
            }
        }

        // Top viewer badge + chat toggle pill
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xBB0D1117),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.65f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenRoomSheet)
                    .testTag("watch_party_viewer_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Group,
                        contentDescription = "İzleyiciler",
                        tint = TvBrandBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${room.memberUids.size} izleyici • ${room.roomCode}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Surface(
                color = if (showChatDrawer) TvBrandBlue else Color(0xBB0D1117),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, Color(0x44FFFFFF)),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { showChatDrawer = !showChatDrawer }
                    .testTag("watch_party_chat_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChatBubbleOutline,
                        contentDescription = "Sohbet",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    val chatCount = messages.count { !it.isReaction }
                    Text(
                        text = if (chatCount > 0) "Sohbet ($chatCount)" else "Sohbet",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Expandable Live Chat & Reaction Drawer
        AnimatedVisibility(
            visible = showChatDrawer,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp, top = 56.dp, bottom = 76.dp)
        ) {
            val textMessages = remember(messages) { messages.filter { !it.isReaction } }
            val listState = rememberLazyListState()
            LaunchedEffect(textMessages.size) {
                if (textMessages.isNotEmpty()) {
                    listState.animateScrollToItem(textMessages.lastIndex)
                }
            }

            Surface(
                color = Color(0xEE12141A),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                modifier = Modifier
                    .width(296.dp)
                    .heightIn(max = 360.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Canlı Sohbet",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { showChatDrawer = false },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }

                    // Quick emoji reaction bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        WATCH_PARTY_REACTIONS.forEach { emoji ->
                            Surface(
                                color = Color(0x22FFFFFF),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable { onSendReaction(emoji) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(emoji, fontSize = 18.sp)
                                }
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(min = 120.dp, max = 190.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        if (textMessages.isEmpty()) {
                            item {
                                Text(
                                    text = "Henüz mesaj yok. İlk mesajı gönder!",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            itemsIndexed(textMessages, key = { index, msg -> "wp_msg_${msg.id}_$index" }) { _, msg ->
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = msg.senderName,
                                        color = TvBrandBlue,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = msg.text,
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = chatDraft,
                            onValueChange = { chatDraft = it },
                            placeholder = { Text("Mesaj yaz...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("watch_party_chat_input")
                        )
                        IconButton(
                            onClick = {
                                if (chatDraft.isNotBlank()) {
                                    onSendChat(chatDraft)
                                    chatDraft = ""
                                }
                            },
                            enabled = chatDraft.isNotBlank(),
                            modifier = Modifier
                                .defaultMinSize(48.dp, 48.dp)
                                .clip(CircleShape)
                                .background(if (chatDraft.isNotBlank()) TvBrandBlue else Color(0x33FFFFFF))
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Gönder",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
