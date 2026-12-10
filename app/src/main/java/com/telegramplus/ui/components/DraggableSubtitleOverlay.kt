package com.telegramplus.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telegramplus.media.SubtitleConverter
import kotlin.math.roundToInt

// Interactive draggable & scalable Compose SubtitleOverlay.
// Each subtitle slot (1st or 2nd) renders as an independent overlay instance with its own Y offset
// and font scale so both tracks display simultaneously without merging or colliding.
@Composable
fun DraggableSubtitleOverlay(
    vttContent: String?,
    currentPositionMs: Long,
    syncOffsetMs: Long,
    enabled: Boolean,
    offsetYFractionFromBottom: Float,
    fontScale: Float,
    showDragHint: Boolean,
    onOffsetYCommitted: (Float) -> Unit,
    modifier: Modifier = Modifier,
    slotTag: String = "sub1",
    dragHintText: String = "1. Altyazı konumu • Yukarı/aşağı sürükleyin",
    activeTextColor: Color = Color.White
) {
    if (!enabled || vttContent.isNullOrBlank()) return

    val cues = remember(vttContent) {
        SubtitleConverter.parseToCues(vttContent, "active_$slotTag.vtt")
    }
    if (cues.isEmpty()) return

    val effectiveTimeMs = (currentPositionMs - syncOffsetMs).coerceAtLeast(0L)
    val activeCue = remember(cues, effectiveTimeMs / 120L) {
        cues.firstOrNull { effectiveTimeMs in it.startMs..it.endMs }
    }

    // Show preview placeholder when subtitle panel is open so user can drag position anytime
    val displayText = activeCue?.text ?: if (showDragHint) dragHintText else null
    if (displayText.isNullOrBlank()) return

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val density = LocalDensity.current
        val containerHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        var liveFraction by remember(offsetYFractionFromBottom, slotTag) {
            mutableFloatStateOf(offsetYFractionFromBottom.coerceIn(0.03f, 0.85f))
        }

        val bottomOffsetPx = -(liveFraction * containerHeightPx).roundToInt()

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .offset { IntOffset(0, bottomOffsetPx) }
                .padding(horizontal = 24.dp)
                .pointerInput(containerHeightPx, slotTag) {
                    detectDragGestures(
                        onDragEnd = { onOffsetYCommitted(liveFraction) },
                        onDragCancel = { onOffsetYCommitted(liveFraction) }
                    ) { change, dragAmount ->
                        change.consume()
                        val deltaFraction = -dragAmount.y / containerHeightPx
                        liveFraction = (liveFraction + deltaFraction).coerceIn(0.03f, 0.85f)
                    }
                }
                .testTag("draggable_subtitle_box_$slotTag")
        ) {
            Text(
                text = displayText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = (17.5f * fontScale.coerceIn(0.75f, 1.85f)).sp,
                    lineHeight = (23f * fontScale.coerceIn(0.75f, 1.85f)).sp,
                    fontWeight = FontWeight.SemiBold,
                    shadow = Shadow(
                        color = Color.Black,
                        offset = Offset(1.5f, 1.5f),
                        blurRadius = 6f
                    )
                ),
                color = if (activeCue != null) activeTextColor else Color(0xCCFFE082),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(
                        color = Color(0x99000000),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}
