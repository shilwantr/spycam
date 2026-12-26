package com.example.recording

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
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

sealed interface VoiceRecordingStatus {
    data object Idle : VoiceRecordingStatus
    data object Starting : VoiceRecordingStatus
    data class Active(
        val durationMs: Long,
        val formattedTime: String,
        val amplitude: Int = 0
    ) : VoiceRecordingStatus
    data object Stopping : VoiceRecordingStatus
    data class Error(val message: String) : VoiceRecordingStatus
}

object VoiceRecorderManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _status = MutableStateFlow<VoiceRecordingStatus>(VoiceRecordingStatus.Idle)
    val status: StateFlow<VoiceRecordingStatus> = _status.asStateFlow()

    private var mediaRecorder: MediaRecorder? = null
    private var activeOutputFile: File? = null
    private var timerJob: Job? = null
    private var startTimeMs: Long = 0L
    private var onFinalizedCallback: ((file: File, durationMs: Long, success: Boolean, errorMsg: String?) -> Unit)? = null

    val isRecording: Boolean
        get() = _status.value is VoiceRecordingStatus.Active || _status.value is VoiceRecordingStatus.Starting

    fun startRecording(
        context: Context,
        outputFile: File,
        highQuality: Boolean = true,
        onFinalized: (file: File, durationMs: Long, success: Boolean, errorMsg: String?) -> Unit
    ) {
        if (isRecording) return

        _status.value = VoiceRecordingStatus.Starting
        activeOutputFile = outputFile
        onFinalizedCallback = onFinalized

        try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)

            if (highQuality) {
                recorder.setAudioEncodingBitRate(192_000)
                recorder.setAudioSamplingRate(48_000)
            } else {
                recorder.setAudioEncodingBitRate(96_000)
                recorder.setAudioSamplingRate(44_100)
            }

            recorder.setOutputFile(outputFile.absolutePath)
            recorder.prepare()
            recorder.start()

            mediaRecorder = recorder
            startTimeMs = System.currentTimeMillis()
            _status.value = VoiceRecordingStatus.Active(0L, "00:00", 0)

            RecordingService.startVoiceService(context)

            // Amplitude and duration loop
            timerJob?.cancel()
            timerJob = scope.launch(Dispatchers.IO) {
                while (isActive && isRecording) {
                    val duration = System.currentTimeMillis() - startTimeMs
                    val formatted = RecordingManager.formatDuration(duration)
                    val amp = try {
                        mediaRecorder?.maxAmplitude ?: 0
                    } catch (_: Exception) {
                        0
                    }

                    _status.value = VoiceRecordingStatus.Active(duration, formatted, amp)
                    RecordingService.updateTimer(context, formatted)
                    delay(100)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            _status.value = VoiceRecordingStatus.Error("Failed to start voice recording: ${e.localizedMessage}")
            cleanUp()
            onFinalized(outputFile, 0L, false, e.localizedMessage)
        }
    }

    fun stopRecording(context: Context) {
        if (!isRecording) return
        _status.value = VoiceRecordingStatus.Stopping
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
            _status.value = VoiceRecordingStatus.Idle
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
            mediaRecorder?.reset()
            mediaRecorder?.release()
        } catch (_: Exception) {}
        mediaRecorder = null
    }
}
