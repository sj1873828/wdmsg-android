package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.WdAccentBlue
import com.example.ui.theme.WdDangerRed
import com.example.ui.theme.WdOnlineGreen

@Composable
fun VoiceRecordingBar(
    amplitudes: List<Float>,
    durationSeconds: Int,
    onCancel: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Blinking red record dot + timer
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(WdDangerRed)
        )

        val min = durationSeconds / 60
        val sec = durationSeconds % 60
        Text(
            text = String.format("%02d:%02d", min, sec),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )

        // Live amplitude waveform bars
        Box(
            modifier = Modifier
                .weight(1f)
                .height(30.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val displayAmps = if (amplitudes.isEmpty()) {
                    List(20) { 0.15f }
                } else {
                    amplitudes.takeLast(28)
                }

                displayAmps.forEach { amp ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(amp.coerceIn(0.1f, 1f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(WdAccentBlue)
                    )
                }
            }
        }

        // Cancel Button (Red X)
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(WdDangerRed)
                .clickable { onCancel() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Cancelar grabación",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        // Send Button (Green Check)
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(WdOnlineGreen)
                .clickable { onSend() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Enviar nota de voz",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
