package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.RecordingEntity
import com.example.data.RecordingStorageManager
import com.example.data.UnmaskedDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaybackState(
    val recording: RecordingEntity,
    val videoUri: Uri
)

class RecordingsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = UnmaskedDatabase.getInstance(application)
    private val storageManager = RecordingStorageManager(application)
    private val prefs = application.getSharedPreferences("bvr_ratings", Context.MODE_PRIVATE)

    val recordings = db.recordingDao().getAllRecordings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _playbackState = MutableStateFlow<PlaybackState?>(null)
    val playbackState: StateFlow<PlaybackState?> = _playbackState.asStateFlow()

    private val _renameTarget = MutableStateFlow<RecordingEntity?>(null)
    val renameTarget: StateFlow<RecordingEntity?> = _renameTarget.asStateFlow()

    private val _deleteTarget = MutableStateFlow<RecordingEntity?>(null)
    val deleteTarget: StateFlow<RecordingEntity?> = _deleteTarget.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Rating Banner State
    private val _userRating = MutableStateFlow(prefs.getInt("key_rating_stars", 0))
    val userRating: StateFlow<Int> = _userRating.asStateFlow()

    private val _isRatingBannerVisible = MutableStateFlow(
        !prefs.getBoolean("key_rating_dismissed", false) || prefs.getBoolean("key_show_rating_after_recording", true)
    )
    val isRatingBannerVisible: StateFlow<Boolean> = _isRatingBannerVisible.asStateFlow()

    private val _isRatingSubmitted = MutableStateFlow(prefs.getBoolean("key_rating_submitted", false))
    val isRatingSubmitted: StateFlow<Boolean> = _isRatingSubmitted.asStateFlow()

    fun setRating(stars: Int) {
        _userRating.value = stars
        prefs.edit().putInt("key_rating_stars", stars).apply()
    }

    fun submitRating(feedback: String? = null) {
        _isRatingSubmitted.value = true
        prefs.edit()
            .putBoolean("key_rating_submitted", true)
            .putBoolean("key_show_rating_after_recording", false)
            .putString("key_rating_feedback", feedback ?: "")
            .apply()
    }

    fun dismissRatingBanner() {
        _isRatingBannerVisible.value = false
        prefs.edit()
            .putBoolean("key_rating_dismissed", true)
            .putBoolean("key_show_rating_after_recording", false)
            .apply()
    }

    fun showRatingBanner() {
        _isRatingBannerVisible.value = true
    }

    fun playRecording(recording: RecordingEntity) {
        viewModelScope.launch {
            val uri = storageManager.getPlayableUri(recording)
            if (uri != null) {
                _playbackState.value = PlaybackState(recording, uri)
            } else {
                _errorMessage.value = "Recording file not found or could not be decrypted."
            }
        }
    }

    fun dismissPlayback() {
        _playbackState.value = null
        storageManager.cleanExportCache()
    }

    fun promptRename(recording: RecordingEntity) {
        _renameTarget.value = recording
    }

    fun dismissRename() {
        _renameTarget.value = null
    }

    fun commitRename(newTitle: String) {
        val target = _renameTarget.value ?: return
        if (newTitle.isNotBlank()) {
            viewModelScope.launch {
                db.recordingDao().updateTitle(target.id, newTitle.trim())
                _renameTarget.value = null
            }
        }
    }

    fun promptDelete(recording: RecordingEntity) {
        _deleteTarget.value = recording
    }

    fun dismissDelete() {
        _deleteTarget.value = null
    }

    fun commitDelete() {
        val target = _deleteTarget.value ?: return
        viewModelScope.launch {
            storageManager.deleteRecordingFiles(target)
            db.recordingDao().deleteRecording(target)
            _deleteTarget.value = null
        }
    }

    fun shareRecording(context: Context, recording: RecordingEntity) {
        viewModelScope.launch {
            val shareUri = storageManager.prepareExportUri(recording)
            if (shareUri != null) {
                val mime = if (recording.mediaType == "VOICE") "audio/mp4" else "video/mp4"
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Recording"))
            } else {
                _errorMessage.value = "Failed to export recording for sharing."
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        storageManager.cleanExportCache()
    }
}
