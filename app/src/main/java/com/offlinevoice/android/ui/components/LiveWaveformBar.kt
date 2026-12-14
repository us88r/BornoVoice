package com.offlinevoice.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.offlinevoice.core.VoiceMode
import com.offlinevoice.core.VoiceSessionState

@Composable
fun VoiceMeterStrip(
    sessionState: VoiceSessionState,
    lastInferenceInfo: String?,
    translationStatus: String? = null,
    modifier: Modifier = Modifier
) {
    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val mutedBarColor = MaterialTheme.colorScheme.outline

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(surfaceColor)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        when (sessionState) {
            is VoiceSessionState.Listening -> {
                val activeColor = when (sessionState.mode) {
                    VoiceMode.ENGLISH_TRANSLATE -> secondaryColor
                    VoiceMode.BANGLA_TRANSCRIBE, VoiceMode.AUTO_DETECT -> primaryColor
                }
                val secondsText = String.format("%.1fs", sessionState.elapsedMs / 1000.0)
                val label = translationStatus ?: when (sessionState.mode) {
                    VoiceMode.BANGLA_TRANSCRIBE -> stringResource(R.string.status_listening_bangla)
                    VoiceMode.ENGLISH_TRANSLATE -> stringResource(R.string.status_listening_english)
                    VoiceMode.AUTO_DETECT -> stringResource(R.string.status_listening_auto)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = activeColor,
                    maxLines = 1
                )
                Spacer(Modifier.width(10.dp))
                LiveWaveformCanvas(
                    bars = sessionState.waveformBars,
                    barColor = activeColor,
                    modifier = Modifier
                        .weight(1f)
                        .height(26.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = secondsText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            is VoiceSessionState.Processing -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.2.dp,
                        color = if (sessionState.mode == VoiceMode.ENGLISH_TRANSLATE) {
                            secondaryColor
                        } else {
                            primaryColor
                        }
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = translationStatus ?: stringResource(R.string.status_processing),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            is VoiceSessionState.Error -> {
                Text(
                    text = sessionState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2
                )
            }

            VoiceSessionState.Idle -> {
                Text(
                    text = lastInferenceInfo ?: stringResource(R.string.status_idle),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.width(12.dp))
                LiveWaveformCanvas(
                    bars = List(16) { 0.14f },
                    barColor = mutedBarColor,
                    modifier = Modifier
                        .width(72.dp)
                        .height(20.dp)
                )
            }
        }
    }
}

@Composable
fun LiveWaveformCanvas(
    bars: List<Float>,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (bars.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas
        val slotWidth = size.width / bars.size
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(2.5f)
        val radius = barWidth / 2f
        val centerY = size.height / 2f
        val minBarH = (size.height * 0.16f).coerceAtLeast(3f)
        val maxBarH = (size.height * 0.92f).coerceAtLeast(minBarH)

        bars.forEachIndexed { index, rawLevel ->
            val level = rawLevel.coerceIn(0.05f, 1f)
            val barHeight = minBarH + (maxBarH - minBarH) * level
            val left = index * slotWidth + (slotWidth - barWidth) / 2f
            val top = centerY - barHeight / 2f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(radius, radius)
            )
        }
    }
}
