package com.example.recording

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

sealed interface ScreenRecordingStatus {
    data object Idle : ScreenRecordingStatus
    data object Starting : ScreenRecordingStatus
    data class Active(val durationMs: Long, val formattedTime: String) : ScreenRecordingStatus
    data object Stopping : ScreenRecordingStatus
    data class Error(val message: String) : ScreenRecordingStatus
}

object ScreenRecorderManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _status = MutableStateFlow<ScreenRecordingStatus>(ScreenRecordingStatus.Idle)
    val status: StateFlow<ScreenRecordingStatus> = _status.asStateFlow()

    private var mediaRecorder: MediaRecorder? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var activeOutputFile: File? = null
    private var timerJob: Job? = null
    private var startTimeMs: Long = 0L
    private var onFinalizedCallback: ((file: File, durationMs: Long, success: Boolean, errorMsg: String?) -> Unit)? = null

    // Pending configuration waiting for ForegroundService to start
    private var pendingWidth: Int = 1080
    private var pendingHeight: Int = 1920
    private var pendingDpi: Int = 400
    private var pendingRecordAudio: Boolean = true
    private var pendingIsLowConfig: Boolean = false

    val isRecording: Boolean
        get() = _status.value is ScreenRecordingStatus.Active || _status.value is ScreenRecordingStatus.Starting

    fun startRecording(
        context: Context,
        resultCode: Int,
        data: Intent,
        outputFile: File,
        width: Int,
        height: Int,
        dpi: Int,
        recordAudio: Boolean,
        isLowConfig: Boolean = false,
        onFinalized: (file: File, durationMs: Long, success: Boolean, errorMsg: String?) -> Unit
    ) {
        if (isRecording) return

        _status.value = ScreenRecordingStatus.Starting
        activeOutputFile = outputFile
        onFinalizedCallback = onFinalized
        pendingWidth = width
        pendingHeight = height
        pendingDpi = dpi
        pendingRecordAudio = recordAudio
        pendingIsLowConfig = isLowConfig

        // 1. Start foreground service first with media projection type
        RecordingService.startScreenService(context, resultCode, data, recordAudio)
    }

    /**
     * Called by RecordingService once startForeground() with FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION has completed.
     */
    fun onForegroundServiceReady(
        serviceContext: Context,
        resultCode: Int,
        projectionData: Intent?
    ) {
        val file = activeOutputFile
        if (file == null || projectionData == null || resultCode != Activity.RESULT_OK) {
            val errorMsg = "Media projection authorization was not completed."
            _status.value = ScreenRecordingStatus.Error(errorMsg)
            cleanUp()
            RecordingService.stopService(serviceContext)
            if (file != null) {
                onFinalizedCallback?.invoke(file, 0L, false, errorMsg)
            }
            return
        }

        try {
            val projectionManager = serviceContext.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, projectionData)
            if (projection == null) {
                val errorMsg = "Media projection access denied."
                _status.value = ScreenRecordingStatus.Error(errorMsg)
                cleanUp()
                RecordingService.stopService(serviceContext)
                onFinalizedCallback?.invoke(file, 0L, false, errorMsg)
                return
            }
            mediaProjection = projection

            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopRecording(serviceContext)
                }
            }, Handler(Looper.getMainLooper()))

            // 2. Prepare MediaRecorder
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(serviceContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            if (pendingRecordAudio) {
                try {
                    recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
                } catch (_: Exception) {}
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)

            if (pendingRecordAudio) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioEncodingBitRate(if (pendingIsLowConfig) 96_000 else 128_000)
                recorder.setAudioSamplingRate(44100)
            }

            // Ensure dimensions are even numbers
            val validWidth = if (pendingWidth % 2 != 0) pendingWidth - 1 else pendingWidth
            val validHeight = if (pendingHeight % 2 != 0) pendingHeight - 1 else pendingHeight

            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            recorder.setVideoSize(validWidth, validHeight)
            recorder.setVideoEncodingBitRate(if (pendingIsLowConfig) 2_500_000 else 6_000_000)
            recorder.setVideoFrameRate(if (pendingIsLowConfig) 24 else 30)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()

            val surface = recorder.surface
            virtualDisplay = projection.createVirtualDisplay(
                "BVRScreenRecorder",
                validWidth,
                validHeight,
                pendingDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null
            )

            recorder.start()
            mediaRecorder = recorder
            startTimeMs = System.currentTimeMillis()
            _status.value = ScreenRecordingStatus.Active(0L, "00:00")

            // Timer loop with power-friendly interval
            timerJob?.cancel()
            timerJob = scope.launch(Dispatchers.IO) {
                val delayInterval = if (pendingIsLowConfig) 1000L else 500L
                while (isActive && isRecording) {
                    val duration = System.currentTimeMillis() - startTimeMs
                    val formatted = RecordingManager.formatDuration(duration)
                    _status.value = ScreenRecordingStatus.Active(duration, formatted)
                    RecordingService.updateTimer(serviceContext, formatted)
                    delay(delayInterval)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            val errorMsg = "Failed to start screen recording: ${e.localizedMessage}"
            _status.value = ScreenRecordingStatus.Error(errorMsg)
            cleanUp()
            RecordingService.stopService(serviceContext)
            onFinalizedCallback?.invoke(file, 0L, false, errorMsg)
        }
    }

    fun stopRecording(context: Context) {
        if (!isRecording) return
        _status.value = ScreenRecordingStatus.Stopping
        timerJob?.cancel()
        timerJob = null

        val duration = System.currentTimeMillis() - startTimeMs
        val file = activeOutputFile
        var success = false
        var errorMsg: String? = null

        try {
            mediaRecorder?.stop()
            success = true
        } catch (e: Exception) {
            e.printStackTrace()
            errorMsg = e.localizedMessage
        } finally {
            cleanUp()
            RecordingService.stopService(context)
            _status.value = ScreenRecordingStatus.Idle
        }

        if (file != null) {
            val fileValid = file.exists() && file.length() > 0
            onFinalizedCallback?.invoke(file, duration, success && fileValid, errorMsg)
        }
        activeOutputFile = null
        onFinalizedCallback = null
    }

    private fun cleanUp() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {}
        virtualDisplay = null

        try {
            mediaRecorder?.reset()
            mediaRecorder?.release()
        } catch (_: Exception) {}
        mediaRecorder = null

        try {
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null
    }
}
