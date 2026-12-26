package com.example.ui

import android.content.Context
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.camera.CameraSessionManager
import com.example.camera.CameraType
import com.example.camera.ResolutionOption
import com.example.recording.RecordingManager
import com.example.recording.RecordingStatus
import com.example.recording.ScreenRecorderManager
import com.example.recording.ScreenRecordingStatus
import com.example.recording.VoiceRecorderManager
import com.example.recording.VoiceRecordingStatus
import com.example.ui.components.LayoutSuggestionsDialog
import com.example.ui.components.ScreenModeView
import com.example.ui.components.BlackScreenOverlay
import com.example.ui.components.VoiceModeView
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkOutline
import com.example.ui.theme.DarkSurfaceElevated
import com.example.ui.theme.DarkSurfaceVariant
import com.example.ui.theme.RecordRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.viewmodel.AppLayoutStyle
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.RecordingMode

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    hasAudioPermission: Boolean,
    onOpenRecordings: () -> Unit,
    onRequestScreenCapture: () -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val recordings by viewModel.recordings.collectAsState()

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showLayoutSuggestionsDialog by remember { mutableStateOf(false) }
    var resolutionMenuExpanded by remember { mutableStateOf(false) }
    var previewView: PreviewView? by remember { mutableStateOf(null) }

    val isVideoRecording = uiState.recordingStatus is RecordingStatus.Active || uiState.recordingStatus is RecordingStatus.Starting
    val isVoiceRecording = uiState.voiceRecordingStatus is VoiceRecordingStatus.Active || uiState.voiceRecordingStatus is VoiceRecordingStatus.Starting
    val isScreenRecording = uiState.screenRecordingStatus is ScreenRecordingStatus.Active || uiState.screenRecordingStatus is ScreenRecordingStatus.Starting
    val isAnyRecording = isVideoRecording || isVoiceRecording || isScreenRecording

    // Toast message handling
    LaunchedEffect(uiState.successToast) {
        uiState.successToast?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearToast()
        }
    }

    // Camera preview lifecycle
    DisposableEffect(context) {
        onDispose {
            CameraSessionManager.detachPreviewView(context)
        }
    }

    LaunchedEffect(previewView, uiState.selectedCamera, uiState.selectedResolution, uiState.currentMode) {
        val pv = previewView
        if (pv != null && uiState.currentMode == RecordingMode.VIDEO) {
            if (!isVideoRecording) {
                CameraSessionManager.initialize(context) {
                    CameraSessionManager.bindSession(
                        context = context,
                        cameraType = uiState.selectedCamera,
                        quality = uiState.selectedResolution.quality,
                        previewView = pv
                    )
                }
            } else {
                CameraSessionManager.attachPreviewView(pv)
            }
        }
    }

    // Determine duration text for active mode
    val currentDurationText = when (uiState.currentMode) {
        RecordingMode.VIDEO -> when (val st = uiState.recordingStatus) {
            is RecordingStatus.Active -> st.formattedTime
            else -> "00:00"
        }
        RecordingMode.VOICE -> when (val st = uiState.voiceRecordingStatus) {
            is VoiceRecordingStatus.Active -> st.formattedTime
            else -> "00:00"
        }
        RecordingMode.SCREEN -> when (val st = uiState.screenRecordingStatus) {
            is ScreenRecordingStatus.Active -> st.formattedTime
            else -> "00:00"
        }
    }

    val isCurrentModeRecording = when (uiState.currentMode) {
        RecordingMode.VIDEO -> isVideoRecording
        RecordingMode.VOICE -> isVoiceRecording
        RecordingMode.SCREEN -> isScreenRecording
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("main_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "BACKGROUND VIDEO RECORDER",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp,
                            color = TextPrimary
                        ),
                        modifier = Modifier.testTag("app_title")
                    )

                    if (uiState.encryptAtRest) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Encrypted Vault",
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Quick Black Screen Mode Button
                    IconButton(
                        onClick = { viewModel.setBlackScreenOverlay(true) },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("black_screen_mode_header_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = "Black Screen Display Mode",
                            tint = if (isAnyRecording) RecordRed else TextSecondary
                        )
                    }

                    // Layout Suggestions Picker
                    IconButton(
                        onClick = { showLayoutSuggestionsDialog = true },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("layout_suggestions_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.GridView,
                            contentDescription = "Choose Layout",
                            tint = TextSecondary
                        )
                    }

                    // Settings Dialog Button
                    IconButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = TextSecondary
                        )
                    }
                }
            }

            // Top Tabs Layout (Option 1)
            if (uiState.layoutStyle == AppLayoutStyle.TOP_TABS) {
                TopSegmentedTabs(
                    selectedMode = uiState.currentMode,
                    isAnyRecording = isAnyRecording,
                    onSelectMode = { viewModel.setRecordingMode(it) }
                )
                Spacer(modifier = Modifier.height(8.dp))
            } else if (uiState.layoutStyle == AppLayoutStyle.DYNAMIC_ISLAND) {
                // Floating Dynamic Island Pill
                DynamicIslandPills(
                    selectedMode = uiState.currentMode,
                    isAnyRecording = isAnyRecording,
                    onSelectMode = { viewModel.setRecordingMode(it) }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Center Content: Swapped by Mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                when (uiState.currentMode) {
                    RecordingMode.VIDEO -> {
                        VideoModeView(
                            uiState = uiState,
                            isRecording = isVideoRecording,
                            onPreviewReady = { previewView = it },
                            onSelectCamera = { viewModel.selectCamera(it) },
                            onSelectResolution = { viewModel.selectResolution(it) },
                            onToggleCameraPreview = { viewModel.toggleCameraPreviewHidden() },
                            onOpenResolutionMenu = { resolutionMenuExpanded = true },
                            resolutionMenuExpanded = resolutionMenuExpanded,
                            onDismissResolutionMenu = { resolutionMenuExpanded = false }
                        )
                    }
                    RecordingMode.VOICE -> {
                        VoiceModeView(
                            voiceStatus = uiState.voiceRecordingStatus,
                            voiceQualityHigh = uiState.voiceQualityHigh,
                            onToggleQuality = { viewModel.setVoiceQualityHigh(it) },
                            onActivateBlackScreen = { viewModel.setBlackScreenOverlay(true) },
                            modifier = Modifier.fillMaxSize(),
                            isLowConfig = uiState.isLowConfigMode
                        )
                    }
                    RecordingMode.SCREEN -> {
                        ScreenModeView(
                            screenStatus = uiState.screenRecordingStatus,
                            recordAudio = uiState.recordScreenAudio,
                            autoMinimize = uiState.autoMinimizeOnScreenRecord,
                            onToggleAudio = { viewModel.setRecordScreenAudio(it) },
                            onToggleAutoMinimize = { viewModel.setAutoMinimizeOnScreenRecord(it) },
                            onActivateBlackScreen = { viewModel.setBlackScreenOverlay(true) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Recording Duration Timer (00:00) with glowing pulse
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isCurrentModeRecording) {
                    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                    val pulseAlpha by infiniteTransition.animateFloat(
                        initialValue = 0.3f,
                        targetValue = 1.0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(600, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "pulseAlpha"
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(RecordRed.copy(alpha = pulseAlpha))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }

                Text(
                    text = currentDurationText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (isCurrentModeRecording) RecordRed else TextTertiary,
                        letterSpacing = 2.sp
                    ),
                    modifier = Modifier.testTag("record_duration_timer")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Primary Tactile Record Button
            RecordButton(
                isRecording = isCurrentModeRecording,
                onClick = {
                    when (uiState.currentMode) {
                        RecordingMode.VIDEO -> viewModel.toggleRecording(context, hasAudioPermission)
                        RecordingMode.VOICE -> viewModel.toggleVoiceRecording(context)
                        RecordingMode.SCREEN -> {
                            if (isScreenRecording) {
                                viewModel.stopScreenRecording(context)
                            } else {
                                onRequestScreenCapture()
                            }
                        }
                    }
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Bottom Navigation or Private Vault Button based on Layout Style
            if (uiState.layoutStyle == AppLayoutStyle.BOTTOM_NAV) {
                // Sleek Frosted Bottom Navigation Bar
                FrostedBottomNav(
                    currentMode = uiState.currentMode,
                    recordingsCount = recordings.size,
                    isAnyRecording = isAnyRecording,
                    onSelectMode = { viewModel.setRecordingMode(it) },
                    onOpenRecordings = onOpenRecordings
                )
            } else {
                // Private Vault Button (for Top Tabs & Dynamic Island layouts)
                Surface(
                    onClick = onOpenRecordings,
                    shape = RoundedCornerShape(16.dp),
                    color = DarkSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .height(50.dp)
                        .testTag("private_recordings_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderSpecial,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Private Vault",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        if (recordings.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = Color.White.copy(alpha = 0.15f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "${recordings.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Full Black Screen Overlay
    BlackScreenOverlay(
        isActive = uiState.isBlackScreenOverlayActive,
        isRecording = isAnyRecording,
        durationText = currentDurationText,
        onDismiss = { viewModel.setBlackScreenOverlay(false) }
    )

    // Layout Suggestions Dialog
    if (showLayoutSuggestionsDialog) {
        LayoutSuggestionsDialog(
            currentStyle = uiState.layoutStyle,
            onSelectStyle = { viewModel.setLayoutStyle(it) },
            onDismiss = { showLayoutSuggestionsDialog = false }
        )
    }

    // Settings Dialog
    if (showSettingsDialog) {
        EnhancedSettingsDialog(
            encryptAtRest = uiState.encryptAtRest,
            discreetNotification = uiState.isDiscreetNotification,
            autoMinimizeScreen = uiState.autoMinimizeOnScreenRecord,
            lowConfigMode = uiState.isLowConfigMode,
            onToggleEncrypt = { viewModel.setEncryptAtRest(it) },
            onToggleDiscreet = { viewModel.setDiscreetNotification(it) },
            onToggleAutoMinimize = { viewModel.setAutoMinimizeOnScreenRecord(it) },
            onToggleLowConfig = { viewModel.setLowConfigMode(it) },
            onDismiss = { showSettingsDialog = false }
        )
    }

    // General Error Dialog
    uiState.errorMessage?.let { error ->
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            containerColor = DarkSurfaceElevated,
            title = {
                Text("Notice", color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(error, color = TextSecondary)
            },
            confirmButton = {
                TextButton(onClick = { viewModel.clearError() }) {
                    Text("OK", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun TopSegmentedTabs(
    selectedMode: RecordingMode,
    isAnyRecording: Boolean,
    onSelectMode: (RecordingMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DarkSurfaceVariant,
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .height(46.dp)
            .testTag("top_segmented_tabs")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RecordingMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(15.dp),
                    color = if (isSelected) Color.White else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .testTag("tab_${mode.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (mode) {
                                RecordingMode.VIDEO -> Icons.Default.Videocam
                                RecordingMode.VOICE -> Icons.Default.Mic
                                RecordingMode.SCREEN -> Icons.Default.StayCurrentPortrait
                            },
                            contentDescription = null,
                            tint = if (isSelected) Color.Black else TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.Black else TextSecondary
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DynamicIslandPills(
    selectedMode: RecordingMode,
    isAnyRecording: Boolean,
    onSelectMode: (RecordingMode) -> Unit
) {
    Surface(
        shape = CircleShape,
        color = DarkSurfaceElevated,
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
        modifier = Modifier
            .padding(vertical = 4.dp)
            .testTag("dynamic_island_pills")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RecordingMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = CircleShape,
                    color = if (isSelected) Color.White else Color.Transparent,
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (mode) {
                                RecordingMode.VIDEO -> Icons.Default.Videocam
                                RecordingMode.VOICE -> Icons.Default.Mic
                                RecordingMode.SCREEN -> Icons.Default.StayCurrentPortrait
                            },
                            contentDescription = null,
                            tint = if (isSelected) Color.Black else TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Black
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedBottomNav(
    currentMode: RecordingMode,
    recordingsCount: Int,
    isAnyRecording: Boolean,
    onSelectMode: (RecordingMode) -> Unit,
    onOpenRecordings: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = DarkSurfaceElevated,
        border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 440.dp)
            .height(58.dp)
            .testTag("bottom_nav_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Video Tab
            BottomNavItem(
                icon = Icons.Default.Videocam,
                label = "Video",
                isSelected = currentMode == RecordingMode.VIDEO,
                tag = "bottom_tab_video",
                onClick = { onSelectMode(RecordingMode.VIDEO) }
            )

            // Voice Tab
            BottomNavItem(
                icon = Icons.Default.Mic,
                label = "Voice",
                isSelected = currentMode == RecordingMode.VOICE,
                tag = "bottom_tab_voice",
                onClick = { onSelectMode(RecordingMode.VOICE) }
            )

            // Screen Tab
            BottomNavItem(
                icon = Icons.Default.StayCurrentPortrait,
                label = "Screen",
                isSelected = currentMode == RecordingMode.SCREEN,
                tag = "bottom_tab_screen",
                onClick = { onSelectMode(RecordingMode.SCREEN) }
            )

            // Vault Tab
            Surface(
                onClick = onOpenRecordings,
                shape = RoundedCornerShape(14.dp),
                color = Color.Transparent,
                modifier = Modifier.testTag("bottom_tab_vault")
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    BadgedBox(
                        badge = {
                            if (recordingsCount > 0) {
                                Badge(
                                    containerColor = Color.White,
                                    contentColor = Color.Black
                                ) {
                                    Text(text = "$recordingsCount")
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderSpecial,
                            contentDescription = "Vault",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = "Vault",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isSelected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) Color.White.copy(alpha = 0.15f) else Color.Transparent,
        modifier = Modifier.testTag(tag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isSelected) Color.White else TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) Color.White else TextSecondary,
                    fontSize = 11.sp
                )
            )
        }
    }
}

@Composable
private fun VideoModeView(
    uiState: com.example.viewmodel.MainUiState,
    isRecording: Boolean,
    onPreviewReady: (PreviewView) -> Unit,
    onSelectCamera: (CameraType) -> Unit,
    onSelectResolution: (ResolutionOption) -> Unit,
    onToggleCameraPreview: () -> Unit,
    onOpenResolutionMenu: () -> Unit,
    resolutionMenuExpanded: Boolean,
    onDismissResolutionMenu: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Camera Viewfinder Preview
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 500.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .border(
                    width = 1.dp,
                    color = if (isRecording) RecordRed else DarkOutline,
                    shape = RoundedCornerShape(20.dp)
                )
                .testTag("camera_preview_container"),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        onPreviewReady(this)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Blank Overlay (when viewfinder is hidden)
            if (uiState.isCameraPreviewHidden) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "VIEWFINDER HIDDEN",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.5f),
                                letterSpacing = 2.sp
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Camera sensors active • Viewfinder obscured",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color.White.copy(alpha = 0.35f)
                            )
                        )
                    }
                }
            }

            // Quick viewfinder toggle button on top-right of viewfinder
            IconButton(
                onClick = onToggleCameraPreview,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .size(36.dp)
                    .testTag("camera_viewfinder_toggle")
            ) {
                Icon(
                    imageVector = if (uiState.isCameraPreviewHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = "Toggle Viewfinder Blank",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Camera Switcher Pills (REAR / FRONT / ULTRAWIDE)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (isRecording) 0.4f else 1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            uiState.availableCameras.forEach { camType ->
                val isSelected = uiState.selectedCamera == camType
                Surface(
                    onClick = { if (!isRecording) onSelectCamera(camType) },
                    shape = RoundedCornerShape(24.dp),
                    color = if (isSelected) Color.White else Color.Transparent,
                    border = if (!isSelected) androidx.compose.foundation.BorderStroke(1.dp, DarkOutline) else null,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .testTag("camera_select_${camType.name.lowercase()}")
                ) {
                    Text(
                        text = camType.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 1.sp,
                            color = if (isSelected) Color.Black else TextSecondary
                        ),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Resolution Dropdown
        Box(modifier = Modifier.alpha(if (isRecording) 0.4f else 1f)) {
            Surface(
                onClick = { if (!isRecording) onOpenResolutionMenu() },
                shape = RoundedCornerShape(12.dp),
                color = DarkSurfaceVariant,
                modifier = Modifier.testTag("resolution_selector")
            ) {
                Text(
                    text = uiState.selectedResolution.label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            DropdownMenu(
                expanded = resolutionMenuExpanded,
                onDismissRequest = onDismissResolutionMenu,
                modifier = Modifier.background(DarkSurfaceElevated)
            ) {
                uiState.availableResolutions.forEach { resOption ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = resOption.label,
                                color = if (resOption.label == uiState.selectedResolution.label) RecordRed else TextPrimary
                            )
                        },
                        onClick = {
                            onDismissResolutionMenu()
                            onSelectResolution(resOption)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordButton(
    isRecording: Boolean,
    onClick: () -> Unit
) {
    val outerRingColor by animateColorAsState(
        targetValue = if (isRecording) RecordRed else Color.White,
        animationSpec = tween(200),
        label = "outerRingColor"
    )

    val innerShapeSize by animateDpAsState(
        targetValue = if (isRecording) 28.dp else 56.dp,
        animationSpec = tween(200),
        label = "innerShapeSize"
    )

    val innerCornerRadius by animateDpAsState(
        targetValue = if (isRecording) 8.dp else 28.dp,
        animationSpec = tween(200),
        label = "innerCornerRadius"
    )

    Box(
        modifier = Modifier
            .size(76.dp)
            .border(width = 3.dp, color = outerRingColor, shape = CircleShape)
            .clickable(onClick = onClick)
            .testTag("record_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(innerShapeSize)
                .clip(RoundedCornerShape(innerCornerRadius))
                .background(RecordRed)
        )
    }
}

@Composable
private fun EnhancedSettingsDialog(
    encryptAtRest: Boolean,
    discreetNotification: Boolean,
    autoMinimizeScreen: Boolean,
    lowConfigMode: Boolean,
    onToggleEncrypt: (Boolean) -> Unit,
    onToggleDiscreet: (Boolean) -> Unit,
    onToggleAutoMinimize: (Boolean) -> Unit,
    onToggleLowConfig: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurfaceElevated,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Privacy & Performance",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Encryption at Rest
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AES-GCM Encryption",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "Encrypt captures on disk using Android hardware Keystore",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                    Switch(
                        checked = encryptAtRest,
                        onCheckedChange = onToggleEncrypt,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = Color.White
                        ),
                        modifier = Modifier.testTag("encrypt_at_rest_switch")
                    )
                }

                // Discreet Notification Mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Discreet Notification",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "Masks ongoing recording as 'System Performance Monitor'",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                    Switch(
                        checked = discreetNotification,
                        onCheckedChange = onToggleDiscreet,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = Color.White
                        ),
                        modifier = Modifier.testTag("discreet_notification_switch")
                    )
                }

                // Auto-minimize on screen recording
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Minimize on Screen Rec",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "Hides app to background immediately when screen capture starts",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                    Switch(
                        checked = autoMinimizeScreen,
                        onCheckedChange = onToggleAutoMinimize,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = Color.White
                        ),
                        modifier = Modifier.testTag("auto_minimize_switch")
                    )
                }

                // Low-Config & Battery Saver Mode
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Low-Config / Battery Saver",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "Optimizes bitrates (2.5 Mbps 24fps) and reduces animation loops for entry-level devices",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                    Switch(
                        checked = lowConfigMode,
                        onCheckedChange = onToggleLowConfig,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = Color.White
                        ),
                        modifier = Modifier.testTag("low_config_switch")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_settings_button")
            ) {
                Text("Done", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    )
}
