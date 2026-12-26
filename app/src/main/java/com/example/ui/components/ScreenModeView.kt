package com.example.ui.components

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
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.recording.ScreenRecordingStatus
import com.example.ui.theme.DarkOutline
import com.example.ui.theme.DarkSurfaceElevated
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.RecordRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ScreenModeView(
    screenStatus: ScreenRecordingStatus,
    recordAudio: Boolean,
    autoMinimize: Boolean,
    onToggleAudio: (Boolean) -> Unit,
    onToggleAutoMinimize: (Boolean) -> Unit,
    onActivateBlackScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRecording = screenStatus is ScreenRecordingStatus.Active || screenStatus is ScreenRecordingStatus.Starting

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("screen_mode_view"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Quick Toggles Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { if (!isRecording) onToggleAudio(!recordAudio) },
                shape = RoundedCornerShape(20.dp),
                color = if (recordAudio) Color.White else DarkSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("screen_audio_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (recordAudio) Icons.Default.Mic else Icons.Default.MicOff,
                        contentDescription = null,
                        tint = if (recordAudio) Color.Black else TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (recordAudio) "Mic Audio On" else "Muted Audio",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (recordAudio) FontWeight.Bold else FontWeight.Medium,
                            color = if (recordAudio) Color.Black else TextSecondary
                        )
                    )
                }
            }

            Surface(
                onClick = { if (!isRecording) onToggleAutoMinimize(!autoMinimize) },
                shape = RoundedCornerShape(20.dp),
                color = if (autoMinimize) Color.White else DarkSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("screen_autominimize_toggle")
            ) {
                Text(
                    text = if (autoMinimize) "Auto-Minimize On" else "Stay In App",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (autoMinimize) FontWeight.Bold else FontWeight.Medium,
                        color = if (autoMinimize) Color.Black else TextSecondary
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Center Card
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
                            imageVector = Icons.Default.StayCurrentPortrait,
                            contentDescription = null,
                            tint = if (isRecording) Color.White else TextPrimary,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = if (isRecording) "BACKGROUND SCREEN RECORDING" else "BACKGROUND SCREEN RECORDER",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = if (isRecording) RecordRed else TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isRecording)
                        "Screen capture active in background • Stored in private vault"
                    else
                        "Captures entire phone screen silently without visible watermarks\nMinimizes automatically to record other apps",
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
                    modifier = Modifier.testTag("black_screen_button_screen_mode")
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
                            text = "Black Screen Overlay",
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
