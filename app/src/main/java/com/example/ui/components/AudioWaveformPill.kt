package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.media.AudioPlaybackState
import com.example.model.ChatMessage
import com.example.ui.theme.WdAccentBlue
import com.example.ui.theme.WdDarkTextMuted

private val barHeights = listOf(
    28, 55, 30, 85, 45, 95, 60, 100, 35, 75,
    40, 80, 50, 90, 95, 30, 70, 85, 40, 60,
    90, 50, 75, 35, 65
)

@Composable
fun AudioWaveformPill(
    message: ChatMessage,
    playbackState: AudioPlaybackState,
    isCurrentUser: Boolean,
    onPlayToggle: () -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val isThisPlaying = playbackState.currentMsgId == message.id && playbackState.isPlaying
    val isThisActive = playbackState.currentMsgId == message.id
    val currentProgress = if (isThisActive) playbackState.progressPct else 0f
    val isUnread = !isCurrentUser && !message.listenedBy.contains(if (isCurrentUser) message.username else "")

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Play / Pause Circle Button
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(WdAccentBlue)
                .clickable { onPlayToggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isThisPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isThisPlaying) "Pausar" else "Reproducir",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        // Waveform Bars Container
        Box(
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pct = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeek(pct)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val totalBars = barHeights.size
                barHeights.forEachIndexed { index, heightPct ->
                    val barThreshold = index.toFloat() / totalBars
                    val isActive = isThisActive && currentProgress >= barThreshold
                    val color = if (isActive) WdAccentBlue else WdAccentBlue.copy(alpha = 0.35f)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(heightPct / 100f)
                            .clip(RoundedCornerShape(2.dp))
                            .background(color)
                    )
                }
            }
        }

        // Duration / Time Label
        val timeLabel = if (isThisActive) {
            playbackState.currentTimeStr
        } else {
            val sec = message.media?.duration ?: 0
            if (sec > 0) {
                String.format("%02d:%02d", sec / 60, sec % 60)
            } else "00:00"
        }

        Text(
            text = timeLabel,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
        )

        // Unread dot indicator
        if (isUnread && !isThisActive) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(WdAccentBlue)
            )
        }
    }
}
