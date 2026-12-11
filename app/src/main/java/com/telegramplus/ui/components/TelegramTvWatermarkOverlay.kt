package com.telegramplus.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

private val WatermarkTelegramBlue = Color(0xFF29A9EA)
private val WatermarkTvBadgeGray = Color(0xFFDCDCDC)
private val WatermarkTvLetterDark = Color(0xFF14181F)
private val LowerThirdCyanAccent = Color(0xFF38BDF8)

@Composable
fun TelegramTvVideoWatermarkOverlay(
    title: String,
    isInPipMode: Boolean,
    showBottomTitle: Boolean = true,
    modifier: Modifier = Modifier
) {
    val normalizedTitle = remember(title) {
        title.trim().uppercase(Locale("tr", "TR"))
    }

    val containerPaddingModifier = if (isInPipMode) {
        Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
    } else {
        Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusProperties { canFocus = false }
            .then(containerPaddingModifier)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .focusProperties { canFocus = false }
                .graphicsLayer { alpha = 0.70f },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isInPipMode) 3.dp else 5.dp)
        ) {
            Text(
                text = "Telegram",
                color = WatermarkTelegramBlue,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (isInPipMode) 10.sp else 16.sp,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.55f),
                        offset = Offset(0f, 1f),
                        blurRadius = 3f
                    )
                )
            )
            Box(
                modifier = Modifier
                    .background(
                        color = WatermarkTvBadgeGray,
                        shape = RoundedCornerShape(if (isInPipMode) 3.dp else 5.dp)
                    )
                    .padding(
                        horizontal = if (isInPipMode) 3.5.dp else 5.dp,
                        vertical = if (isInPipMode) 1.dp else 1.5.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "TV",
                    color = WatermarkTvLetterDark,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (isInPipMode) 7.sp else 11.sp,
                    lineHeight = if (isInPipMode) 8.sp else 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (showBottomTitle && normalizedTitle.isNotBlank()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .focusProperties { canFocus = false }
                    .widthIn(max = if (isInPipMode) 120.dp else 260.dp)
                    .width(IntrinsicSize.Max),
                horizontalAlignment = Alignment.End
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isInPipMode) 1.5.dp else 2.dp)
                        .background(WatermarkTelegramBlue)
                )
                Spacer(modifier = Modifier.height(if (isInPipMode) 2.dp else 4.dp))
                Text(
                    text = normalizedTitle,
                    color = Color.White,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (isInPipMode) 8.sp else 13.sp,
                    lineHeight = if (isInPipMode) 10.sp else 16.sp,
                    letterSpacing = if (isInPipMode) 0.5.sp else 1.0.sp,
                    textAlign = TextAlign.End,
                    maxLines = if (isInPipMode) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.85f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 5f
                        )
                    )
                )
            }
        }
    }
}

/**
 * TV Broadcast-style Lower-Third Episode / Lesson Transition Badge.
 * Touch-transparent, bottom-right anchored, fades/slides in for 3500ms on episode/lesson change.
 */
@Composable
fun EpisodeTransitionLowerThirdBadge(
    episodeKey: String?,
    episodeLabel: String?,
    title: String?,
    isInPipMode: Boolean,
    onVisibilityChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cleanTitle = remember(title) {
        title.orEmpty().trim().uppercase(Locale("tr", "TR"))
    }
    val cleanLabel = remember(episodeLabel) {
        episodeLabel.orEmpty().trim().uppercase(Locale("tr", "TR"))
    }
    var visible by remember(episodeKey) { mutableStateOf(false) }

    LaunchedEffect(episodeKey, isInPipMode) {
        if (!episodeKey.isNullOrBlank() && !isInPipMode && (cleanLabel.isNotEmpty() || cleanTitle.isNotEmpty())) {
            visible = true
            onVisibilityChanged(true)
            delay(3_500L)
            visible = false
            onVisibilityChanged(false)
        } else {
            visible = false
            onVisibilityChanged(false)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusProperties { canFocus = false }
            .navigationBarsPadding()
            .padding(end = 24.dp, bottom = 24.dp, start = 24.dp)
    ) {
        AnimatedVisibility(
            visible = visible && !isInPipMode,
            enter = fadeIn() + slideInHorizontally { it / 4 },
            exit = fadeOut() + slideOutHorizontally { it / 4 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .focusProperties { canFocus = false }
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .width(IntrinsicSize.Max)
                    .focusProperties { canFocus = false },
                horizontalAlignment = Alignment.End
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(LowerThirdCyanAccent)
                )
                Spacer(modifier = Modifier.height(5.dp))
                if (cleanLabel.isNotEmpty()) {
                    Text(
                        text = cleanLabel,
                        color = LowerThirdCyanAccent,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.8.sp,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color(0xCC000000),
                                offset = Offset(0f, 1.5f),
                                blurRadius = 6f
                            )
                        )
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }
                if (cleanTitle.isNotEmpty()) {
                    Text(
                        text = cleanTitle,
                        color = Color.White,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        letterSpacing = 2.0.sp,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color(0xCC000000),
                                offset = Offset(0f, 2f),
                                blurRadius = 7f
                            )
                        )
                    )
                }
            }
        }
    }
}
