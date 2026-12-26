package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.recording.VoiceRecordingStatus
import com.example.ui.theme.DarkOutline
import com.example.ui.theme.DarkSurfaceElevated
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.RecordRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@Composable
fun VoiceModeView(
    voiceStatus: VoiceRecordingStatus,
    voiceQualityHigh: Boolean,
    onToggleQuality: (Boolean) -> Unit,
    onActivateBlackScreen: () -> Unit,
    modifier: Modifier = Modifier,
    isLowConfig: Boolean = false
) {
    val isRecording = voiceStatus is VoiceRecordingStatus.Active || voiceStatus is VoiceRecordingStatus.Starting
    val amplitude = if (voiceStatus is VoiceRecordingStatus.Active) voiceStatus.amplitude else 0

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("voice_mode_view"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Info & Settings Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { if (!isRecording) onToggleQuality(true) },
                shape = RoundedCornerShape(20.dp),
                color = if (voiceQualityHigh) Color.White else DarkSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("voice_quality_high")
            ) {
                Text(
                    text = "HD AAC (192k)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (voiceQualityHigh) FontWeight.Bold else FontWeight.Medium,
                        color = if (voiceQualityHigh) Color.Black else TextSecondary
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Surface(
                onClick = { if (!isRecording) onToggleQuality(false) },
                shape = RoundedCornerShape(20.dp),
                color = if (!voiceQualityHigh) Color.White else DarkSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("voice_quality_std")
            ) {
                Text(
                    text = "Standard (96k)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (!voiceQualityHigh) FontWeight.Bold else FontWeight.Medium,
                        color = if (!voiceQualityHigh) Color.Black else TextSecondary
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Center Audio Visualizer Container
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(DarkSurfaceElevated)
                .border(
                    width = 1.dp,
                    color = if (isRecording) RecordRed.copy(alpha = 0.6f) else DarkOutline,
                    shape = RoundedCornerShape(24.dp)
                )
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            // Animated visualizer rings when recording (skip continuous Canvas loops if low config mode)
            if (isRecording) {
                if (isLowConfig) {
                    Box(
                        modifier = Modifier
                            .size(160.dp)
                            .border(2.dp, RecordRed.copy(alpha = 0.35f), CircleShape)
                    )
                } else {
                    PulsingVisualizerRings(amplitude = amplitude)
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isRecording) RecordRed else DarkSurfaceVariant,
                    modifier = Modifier.size(90.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = if (isRecording) Color.White else TextPrimary,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = if (isRecording) "BACKGROUND VOICE RECORDING" else "BACKGROUND VOICE RECORDER",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = if (isRecording) RecordRed else TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isRecording)
                        "Background recording active • Screen can be turned off"
                    else
                        "Records discreetly in background & locked screen\nDirectly saved to private encrypted vault",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextSecondary,
                        lineHeight = 18.sp
                    ),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Black Screen Button
                Surface(
                    onClick = onActivateBlackScreen,
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
                    modifier = Modifier.testTag("black_screen_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Black Screen Mode",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PulsingVisualizerRings(amplitude: Int) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulse1 by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse1"
    )
    val pulse2 by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse2"
    )

    val normAmp = (amplitude.toFloat() / 32768f).coerceIn(0f, 1f)

    Canvas(modifier = Modifier.size(240.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = 60.dp.toPx()

        drawCircle(
            color = RecordRed.copy(alpha = (0.15f + normAmp * 0.25f)),
            radius = baseRadius * pulse2 * (1f + normAmp * 0.4f),
            center = center
        )

        drawCircle(
            color = RecordRed.copy(alpha = (0.25f + normAmp * 0.35f)),
            radius = baseRadius * pulse1 * (1f + normAmp * 0.2f),
            center = center
        )
    }
}
