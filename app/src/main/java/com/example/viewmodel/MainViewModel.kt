package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.camera.core.CameraInfo
import androidx.camera.video.Quality
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera.CameraDetector
import com.example.camera.CameraType
import com.example.camera.ResolutionOption
import com.example.data.RecordingStorageManager
import com.example.data.UnmaskedDatabase
import com.example.recording.RecordingManager
import com.example.recording.RecordingStatus
import com.example.recording.ScreenRecorderManager
import com.example.recording.ScreenRecordingStatus
import com.example.recording.VoiceRecorderManager
import com.example.recording.VoiceRecordingStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class RecordingMode(val label: String) {
    VIDEO("Video"),
    VOICE("Voice"),
    SCREEN("Screen")
}

enum class AppLayoutStyle(val title: String, val description: String) {
    TOP_TABS("Top Tabs", "Segmented pills at the top, clear bottom controls"),
    BOTTOM_NAV("Bottom Bar", "Modern thumb-friendly bottom navigation"),
    DYNAMIC_ISLAND("Floating Pill", "Futuristic compact floating switcher")
}

data class MainUiState(
    val currentMode: RecordingMode = RecordingMode.VIDEO,
    val layoutStyle: AppLayoutStyle = AppLayoutStyle.TOP_TABS,
    val availableCameras: List<CameraType> = listOf(CameraType.REAR, CameraType.FRONT),
    val selectedCamera: CameraType = CameraType.REAR,
    val availableResolutions: List<ResolutionOption> = listOf(
        ResolutionOption(Quality.HD, "720p"),
        ResolutionOption(Quality.FHD, "1080p")
    ),
    val selectedResolution: ResolutionOption = ResolutionOption(Quality.HD, "720p"),
    val recordingStatus: RecordingStatus = RecordingStatus.Idle,
    val voiceRecordingStatus: VoiceRecordingStatus = VoiceRecordingStatus.Idle,
    val screenRecordingStatus: ScreenRecordingStatus = ScreenRecordingStatus.Idle,
    val isFirstLaunch: Boolean = false,
    val encryptAtRest: Boolean = false,
    val isDiscreetNotification: Boolean = false,
    val isBlackScreenOverlayActive: Boolean = false,
    val isCameraPreviewHidden: Boolean = false,
    val recordScreenAudio: Boolean = true,
    val autoMinimizeOnScreenRecord: Boolean = true,
    val voiceQualityHigh: Boolean = true,
    val isLowConfigMode: Boolean = false,
    val errorMessage: String? = null,
    val successToast: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = UnmaskedDatabase.getInstance(application)
    private val storageManager = RecordingStorageManager(application)
    private val prefs = application.getSharedPreferences("unmasked_prefs", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val recordings = db.recordingDao().getAllRecordings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // Clean any temp/export caches to free storage on low-spec phones
        storageManager.cleanExportCache()

        val isFirst = prefs.getBoolean("key_first_launch", true)
        val encryptSetting = prefs.getBoolean("key_encrypt_at_rest", false)
        val discreetSetting = prefs.getBoolean("key_discreet_notification", false)
        val autoMinSetting = prefs.getBoolean("key_auto_minimize_screen", true)
        val lowConfigSetting = prefs.getBoolean("key_low_config_mode", false)
        val savedLayoutName = prefs.getString("key_layout_style", AppLayoutStyle.TOP_TABS.name)
        val layoutStyle = try {
            AppLayoutStyle.valueOf(savedLayoutName ?: AppLayoutStyle.TOP_TABS.name)
        } catch (_: Exception) {
            AppLayoutStyle.TOP_TABS
        }

        val detectedCameras = CameraDetector.detectAvailableCameras(application)
        val defaultCamera = if (detectedCameras.contains(CameraType.REAR)) {
            CameraType.REAR
        } else {
            detectedCameras.firstOrNull() ?: CameraType.FRONT
        }

        _uiState.value = _uiState.value.copy(
            isFirstLaunch = isFirst,
            encryptAtRest = encryptSetting,
            isDiscreetNotification = discreetSetting,
            autoMinimizeOnScreenRecord = autoMinSetting,
            isLowConfigMode = lowConfigSetting,
            voiceQualityHigh = if (lowConfigSetting) false else true,
            layoutStyle = layoutStyle,
            availableCameras = detectedCameras,
            selectedCamera = defaultCamera
        )

        // Observe Camera Video Recording status
        viewModelScope.launch {
            RecordingManager.recordingStatus.collect { status ->
                _uiState.value = _uiState.value.copy(recordingStatus = status)
            }
        }

        // Observe Voice Recording status
        viewModelScope.launch {
            VoiceRecorderManager.status.collect { status ->
                _uiState.value = _uiState.value.copy(voiceRecordingStatus = status)
            }
        }

        // Observe Screen Recording status
        viewModelScope.launch {
            ScreenRecorderManager.status.collect { status ->
                _uiState.value = _uiState.value.copy(screenRecordingStatus = status)
            }
        }

        // Observe CameraSessionManager camera info for supported resolutions
        viewModelScope.launch {
            com.example.camera.CameraSessionManager.cameraInfoFlow.collect { cameraInfo ->
                if (cameraInfo != null) {
                    updateCameraCapabilities(cameraInfo)
                }
            }
        }
    }

    fun setRecordingMode(mode: RecordingMode) {
        // Block mode switch while actively recording
        if (isAnyRecordingActive()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please stop the current recording before switching modes.")
            return
        }
        _uiState.value = _uiState.value.copy(currentMode = mode)
    }

    fun setLayoutStyle(style: AppLayoutStyle) {
        prefs.edit().putString("key_layout_style", style.name).apply()
        _uiState.value = _uiState.value.copy(layoutStyle = style)
    }

    fun setBlackScreenOverlay(active: Boolean) {
        _uiState.value = _uiState.value.copy(isBlackScreenOverlayActive = active)
    }

    fun toggleCameraPreviewHidden() {
        _uiState.value = _uiState.value.copy(isCameraPreviewHidden = !_uiState.value.isCameraPreviewHidden)
    }

    fun completeFirstLaunch() {
        prefs.edit().putBoolean("key_first_launch", false).apply()
        _uiState.value = _uiState.value.copy(isFirstLaunch = false)
    }

    fun setEncryptAtRest(enabled: Boolean) {
        prefs.edit().putBoolean("key_encrypt_at_rest", enabled).apply()
        _uiState.value = _uiState.value.copy(encryptAtRest = enabled)
    }

    fun setDiscreetNotification(enabled: Boolean) {
        prefs.edit().putBoolean("key_discreet_notification", enabled).apply()
        _uiState.value = _uiState.value.copy(isDiscreetNotification = enabled)
    }

    fun setRecordScreenAudio(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(recordScreenAudio = enabled)
    }

    fun setAutoMinimizeOnScreenRecord(enabled: Boolean) {
        prefs.edit().putBoolean("key_auto_minimize_screen", enabled).apply()
        _uiState.value = _uiState.value.copy(autoMinimizeOnScreenRecord = enabled)
    }

    fun setVoiceQualityHigh(high: Boolean) {
        _uiState.value = _uiState.value.copy(voiceQualityHigh = high)
    }

    fun setLowConfigMode(enabled: Boolean) {
        prefs.edit().putBoolean("key_low_config_mode", enabled).apply()
        _uiState.value = _uiState.value.copy(
            isLowConfigMode = enabled,
            voiceQualityHigh = if (enabled) false else _uiState.value.voiceQualityHigh
        )
    }

    fun selectCamera(type: CameraType) {
        if (RecordingManager.isRecording) return
        if (_uiState.value.selectedCamera != type && _uiState.value.availableCameras.contains(type)) {
            _uiState.value = _uiState.value.copy(selectedCamera = type)
        }
    }

    fun selectResolution(option: ResolutionOption) {
        if (RecordingManager.isRecording) return
        _uiState.value = _uiState.value.copy(selectedResolution = option)
    }

    fun updateCameraCapabilities(cameraInfo: CameraInfo) {
        val supportedResolutions = CameraDetector.getSupportedResolutions(cameraInfo)
        val currentSelected = _uiState.value.selectedResolution
        val newSelected = if (supportedResolutions.any { it.label == currentSelected.label }) {
            supportedResolutions.first { it.label == currentSelected.label }
        } else {
            supportedResolutions.firstOrNull() ?: ResolutionOption(Quality.HD, "720p")
        }

        _uiState.value = _uiState.value.copy(
            availableResolutions = supportedResolutions,
            selectedResolution = newSelected
        )
    }

    fun isAnyRecordingActive(): Boolean {
        return RecordingManager.isRecording || VoiceRecorderManager.isRecording || ScreenRecorderManager.isRecording
    }

    // Toggle Camera Video Recording
    fun toggleRecording(context: Context, hasAudioPermission: Boolean) {
        if (VoiceRecorderManager.isRecording || ScreenRecorderManager.isRecording) {
            _uiState.value = _uiState.value.copy(errorMessage = "Another recording is currently in progress.")
            return
        }

        if (RecordingManager.isRecording) {
            RecordingManager.stopRecording()
        } else {
            val videoCapture = com.example.camera.CameraSessionManager.activeVideoCapture
            if (videoCapture == null) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Camera recorder is initializing, please wait a moment."
                )
                return
            }

            val outputFile = storageManager.createNewRecordingFile()
            val resolutionLabel = _uiState.value.selectedResolution.label
            val cameraFacing = _uiState.value.selectedCamera.name
            val encrypt = _uiState.value.encryptAtRest

            RecordingManager.startRecording(
                context = context,
                videoCapture = videoCapture,
                outputFile = outputFile,
                enableAudio = hasAudioPermission
            ) { file, durationMs, success, errorMsg ->
                if (success && file.exists() && file.length() > 0) {
                    viewModelScope.launch {
                        try {
                            val entity = storageManager.processFinishedRecording(
                                rawVideoFile = file,
                                durationMs = durationMs,
                                resolutionLabel = resolutionLabel,
                                cameraFacing = cameraFacing,
                                encryptAtRest = encrypt,
                                mediaType = "VIDEO"
                            )
                            db.recordingDao().insertRecording(entity)
                            markRecordingFinishedForRating()
                            _uiState.value = _uiState.value.copy(
                                successToast = "Video saved to Private Vault"
                            )
                        } catch (e: Exception) {
                            e.printStackTrace()
                            _uiState.value = _uiState.value.copy(
                                errorMessage = "Failed to save video: ${e.localizedMessage}"
                            )
                        }
                    }
                } else if (errorMsg != null) {
                    _uiState.value = _uiState.value.copy(errorMessage = errorMsg)
                }
            }
        }
    }

    // Toggle Voice Recording
    fun toggleVoiceRecording(context: Context) {
        if (RecordingManager.isRecording || ScreenRecorderManager.isRecording) {
            _uiState.value = _uiState.value.copy(errorMessage = "Another recording is currently in progress.")
            return
        }

        if (VoiceRecorderManager.isRecording) {
            VoiceRecorderManager.stopRecording(context)
        } else {
            val outputFile = storageManager.createNewVoiceRecordingFile()
            val encrypt = _uiState.value.encryptAtRest
            val highQuality = _uiState.value.voiceQualityHigh

            VoiceRecorderManager.startRecording(
                context = context,
                outputFile = outputFile,
                highQuality = highQuality
            ) { file, durationMs, success, errorMsg ->
                if (success && file.exists() && file.length() > 0) {
                    viewModelScope.launch {
                        try {
                            val entity = storageManager.processFinishedRecording(
                                rawVideoFile = file,
                                durationMs = durationMs,
                                resolutionLabel = if (highQuality) "192kbps AAC" else "96kbps AAC",
                                cameraFacing = "MIC",
                                encryptAtRest = encrypt,
                                mediaType = "VOICE"
                            )
                            db.recordingDao().insertRecording(entity)
                            markRecordingFinishedForRating()
                            _uiState.value = _uiState.value.copy(
                                successToast = "Voice note saved to Private Vault"
                            )
                        } catch (e: Exception) {
                            e.printStackTrace()
                            _uiState.value = _uiState.value.copy(
                                errorMessage = "Failed to save voice note: ${e.localizedMessage}"
                            )
                        }
                    }
                } else if (errorMsg != null) {
                    _uiState.value = _uiState.value.copy(errorMessage = errorMsg)
                }
            }
        }
    }

    // Screen Recording
    fun startScreenRecording(
        context: Context,
        resultCode: Int,
        data: Intent,
        width: Int,
        height: Int,
        dpi: Int
    ) {
        if (RecordingManager.isRecording || VoiceRecorderManager.isRecording) {
            _uiState.value = _uiState.value.copy(errorMessage = "Another recording is currently in progress.")
            return
        }

        val outputFile = storageManager.createNewScreenRecordingFile()
        val encrypt = _uiState.value.encryptAtRest
        val recordAudio = _uiState.value.recordScreenAudio
        val isLowConfig = _uiState.value.isLowConfigMode

        // On low config devices, scale resolution to max 720p to prevent frame drops
        val targetWidth = if (isLowConfig && width > 720) 720 else width
        val targetHeight = if (isLowConfig && height > 1280) {
            (height * 720 / width).let { if (it % 2 != 0) it - 1 else it }
        } else height
        val resolutionLabel = "${targetWidth}x${targetHeight}"

        ScreenRecorderManager.startRecording(
            context = context,
            resultCode = resultCode,
            data = data,
            outputFile = outputFile,
            width = targetWidth,
            height = targetHeight,
            dpi = dpi,
            recordAudio = recordAudio,
            isLowConfig = isLowConfig
        ) { file, durationMs, success, errorMsg ->
            if (success && file.exists() && file.length() > 0) {
                viewModelScope.launch {
                    try {
                        val entity = storageManager.processFinishedRecording(
                            rawVideoFile = file,
                            durationMs = durationMs,
                            resolutionLabel = resolutionLabel,
                            cameraFacing = "SCREEN",
                            encryptAtRest = encrypt,
                            mediaType = "SCREEN"
                        )
                        db.recordingDao().insertRecording(entity)
                        markRecordingFinishedForRating()
                        _uiState.value = _uiState.value.copy(
                            successToast = "Screen recording saved to Private Vault"
                        )
                    } catch (e: Exception) {
                        e.printStackTrace()
                        _uiState.value = _uiState.value.copy(
                            errorMessage = "Failed to save screen recording: ${e.localizedMessage}"
                        )
                    }
                }
            } else if (errorMsg != null) {
                _uiState.value = _uiState.value.copy(errorMessage = errorMsg)
            }
        }
    }

    private fun markRecordingFinishedForRating() {
        val prefs = getApplication<Application>().getSharedPreferences("bvr_ratings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("key_rating_submitted", false)) {
            prefs.edit()
                .putBoolean("key_show_rating_after_recording", true)
                .putBoolean("key_rating_dismissed", false)
                .apply()
        }
    }

    fun stopScreenRecording(context: Context) {
        ScreenRecorderManager.stopRecording(context)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun clearToast() {
        _uiState.value = _uiState.value.copy(successToast = null)
    }
}
