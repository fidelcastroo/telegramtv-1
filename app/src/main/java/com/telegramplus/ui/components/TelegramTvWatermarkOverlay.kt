package com.telegramplus.ui.components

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
import androidx.compose.runtime.remember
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
import java.util.Locale

private val WatermarkTelegramBlue = Color(0xFF29A9EA)
private val WatermarkTvBadgeGray = Color(0xFFDCDCDC)
private val WatermarkTvLetterDark = Color(0xFF14181F)

@Composable
fun TelegramTvVideoWatermarkOverlay(
    title: String,
    isInPipMode: Boolean,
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

        if (normalizedTitle.isNotBlank()) {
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
