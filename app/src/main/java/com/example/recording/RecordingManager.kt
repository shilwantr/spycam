package com.example.recording

import android.content.Context
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.PendingRecording
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface RecordingStatus {
    data object Idle : RecordingStatus
    data object Starting : RecordingStatus
    data class Active(val durationMs: Long, val formattedTime: String) : RecordingStatus
    data object Stopping : RecordingStatus
    data class Error(val message: String) : RecordingStatus
}

object RecordingManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _recordingStatus = MutableStateFlow<RecordingStatus>(RecordingStatus.Idle)
    val recordingStatus: StateFlow<RecordingStatus> = _recordingStatus.asStateFlow()

    private var currentRecording: Recording? = null
    private var activeOutputFile: File? = null
    private var onFinalizedCallback: ((file: File, durationMs: Long, success: Boolean, errorMsg: String?) -> Unit)? = null

    val isRecording: Boolean
        get() = _recordingStatus.value is RecordingStatus.Active || _recordingStatus.value is RecordingStatus.Starting

    fun startRecording(
        context: Context,
        videoCapture: VideoCapture<Recorder>,
        outputFile: File,
        enableAudio: Boolean,
        onFinalized: (file: File, durationMs: Long, success: Boolean, errorMsg: String?) -> Unit
    ) {
        if (currentRecording != null) {
            return
        }

        activeOutputFile = outputFile
        onFinalizedCallback = onFinalized
        _recordingStatus.value = RecordingStatus.Starting

        val outputOptions = FileOutputOptions.Builder(outputFile).build()
        val pendingRecording: PendingRecording = videoCapture.output
            .prepareRecording(context, outputOptions)

        val preparedWithAudio = if (enableAudio) {
            try {
                pendingRecording.withAudioEnabled()
            } catch (e: SecurityException) {
                // If audio permission is missing, proceed with silent recording
                pendingRecording
            }
        } else {
            pendingRecording
        }

        currentRecording = preparedWithAudio.start(ContextCompat.getMainExecutor(context)) { event ->
            handleRecordEvent(context, event)
        }

        // Start foreground service for privacy notice and background persistence
        RecordingService.startService(context)
    }

    private fun handleRecordEvent(context: Context, event: VideoRecordEvent) {
        when (event) {
            is VideoRecordEvent.Start -> {
                _recordingStatus.value = RecordingStatus.Active(0L, "00:00")
            }
            is VideoRecordEvent.Status -> {
                val durationNanos = event.recordingStats.recordedDurationNanos
                val durationMs = durationNanos / 1_000_000
                val formatted = formatDuration(durationMs)
                _recordingStatus.value = RecordingStatus.Active(durationMs, formatted)
                RecordingService.updateTimer(context, formatted)
            }
            is VideoRecordEvent.Finalize -> {
                val hasError = event.hasError()
                val durationMs = event.recordingStats.recordedDurationNanos / 1_000_000
                val file = activeOutputFile

                currentRecording = null
                _recordingStatus.value = RecordingStatus.Idle
                RecordingService.stopService(context)

                if (file != null) {
                    val errorMsg = if (hasError) {
                        mapErrorCodeToMessage(event.error)
                    } else null

                    onFinalizedCallback?.invoke(file, durationMs, !hasError || (file.exists() && file.length() > 0), errorMsg)
                }
                activeOutputFile = null
                onFinalizedCallback = null
            }
            is VideoRecordEvent.Pause -> {}
            is VideoRecordEvent.Resume -> {}
        }
    }

    fun stopRecording() {
        val recording = currentRecording ?: return
        _recordingStatus.value = RecordingStatus.Stopping
        try {
            recording.stop()
        } catch (e: Exception) {
            e.printStackTrace()
            currentRecording = null
            _recordingStatus.value = RecordingStatus.Idle
        }
    }

    private fun mapErrorCodeToMessage(errorCode: Int): String {
        return when (errorCode) {
            VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED -> "Storage limit reached while recording"
            VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> "Insufficient storage space"
            VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE -> "Camera or microphone became unavailable (background policy or hardware interruption)"
            VideoRecordEvent.Finalize.ERROR_INVALID_OUTPUT_OPTIONS -> "Invalid recording output options"
            VideoRecordEvent.Finalize.ERROR_ENCODING_FAILED -> "Video encoding error occurred"
            VideoRecordEvent.Finalize.ERROR_RECORDER_ERROR -> "Camera recorder error occurred"
            VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> "No video data was recorded"
            else -> "Recording stopped with error code: $errorCode"
        }
    }

    fun formatDuration(durationMs: Long): String {
        val totalSeconds = durationMs / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val hours = minutes / 60

        return if (hours > 0) {
            val remMinutes = minutes % 60
            String.format("%02d:%02d:%02d", hours, remMinutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}
