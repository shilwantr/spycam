package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.security.KeystoreEncryption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecordingStorageManager(private val context: Context) {

    private val recordingsDir: File
        get() = File(context.filesDir, "recordings").apply { mkdirs() }

    private val thumbnailsDir: File
        get() = File(context.filesDir, "thumbnails").apply { mkdirs() }

    private val exportsDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    fun createNewRecordingFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(recordingsDir, "REC_CAM_$timeStamp.mp4")
    }

    fun createNewVoiceRecordingFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(recordingsDir, "REC_VOICE_$timeStamp.m4a")
    }

    fun createNewScreenRecordingFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(recordingsDir, "REC_SCREEN_$timeStamp.mp4")
    }

    suspend fun processFinishedRecording(
        rawVideoFile: File,
        durationMs: Long,
        resolutionLabel: String,
        cameraFacing: String,
        encryptAtRest: Boolean,
        mediaType: String = "VIDEO"
    ): RecordingEntity = withContext(Dispatchers.IO) {
        val timeStamp = System.currentTimeMillis()
        val prefix = when (mediaType) {
            "VOICE" -> "Voice Note • "
            "SCREEN" -> "Screen Rec • "
            else -> "Camera • "
        }
        val formattedTitle = prefix + SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timeStamp))

        // 1. Generate thumbnail if video/screen (voice has no video stream)
        val thumbnailFile = if (mediaType != "VOICE") {
            generateAndSaveThumbnail(rawVideoFile, "THUMB_${rawVideoFile.nameWithoutExtension}.jpg")
        } else null

        // 2. Encrypt if requested
        val finalFile: File
        val isEncrypted: Boolean
        if (encryptAtRest) {
            val encFile = File(recordingsDir, "${rawVideoFile.nameWithoutExtension}.enc")
            val encryptedSuccessfully = KeystoreEncryption.encryptFile(rawVideoFile, encFile)
            if (encryptedSuccessfully) {
                finalFile = encFile
                isEncrypted = true
            } else {
                finalFile = rawVideoFile
                isEncrypted = false
            }
        } else {
            finalFile = rawVideoFile
            isEncrypted = false
        }

        RecordingEntity(
            title = formattedTitle,
            filePath = finalFile.absolutePath,
            thumbnailPath = thumbnailFile?.absolutePath,
            durationMs = durationMs,
            fileSizeBytes = finalFile.length(),
            timestamp = timeStamp,
            resolutionLabel = resolutionLabel,
            cameraFacing = cameraFacing,
            isEncrypted = isEncrypted,
            mediaType = mediaType
        )
    }

    private fun generateAndSaveThumbnail(videoFile: File, fileName: String): File? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val bitmap = retriever.getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (bitmap != null) {
                val thumbFile = File(thumbnailsDir, fileName)
                FileOutputStream(thumbFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)
                }
                thumbFile
            } else null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    suspend fun getPlayableUri(recording: RecordingEntity): Uri? = withContext(Dispatchers.IO) {
        val file = File(recording.filePath)
        if (!file.exists()) return@withContext null

        val ext = if (recording.mediaType == "VOICE") ".m4a" else ".mp4"
        if (recording.isEncrypted) {
            val tempDecrypted = File(exportsDir, "play_${System.currentTimeMillis()}_${file.nameWithoutExtension}$ext")
            val success = KeystoreEncryption.decryptToTempFile(file, tempDecrypted)
            if (success) Uri.fromFile(tempDecrypted) else null
        } else {
            Uri.fromFile(file)
        }
    }

    suspend fun prepareExportUri(recording: RecordingEntity): Uri? = withContext(Dispatchers.IO) {
        val file = File(recording.filePath)
        if (!file.exists()) return@withContext null

        val ext = if (recording.mediaType == "VOICE") ".m4a" else ".mp4"
        val shareFile: File
        if (recording.isEncrypted) {
            val safeName = "${recording.title.replace("[^a-zA-Z0-9_.-]".toRegex(), "_")}$ext"
            shareFile = File(exportsDir, safeName)
            val success = KeystoreEncryption.decryptToTempFile(file, shareFile)
            if (!success) return@withContext null
        } else {
            val safeName = "${recording.title.replace("[^a-zA-Z0-9_.-]".toRegex(), "_")}$ext"
            shareFile = File(exportsDir, safeName)
            file.copyTo(shareFile, overwrite = true)
        }

        try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareFile
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun deleteRecordingFiles(recording: RecordingEntity): Boolean = withContext(Dispatchers.IO) {
        val videoDeleted = try {
            File(recording.filePath).delete()
        } catch (_: Exception) { false }

        recording.thumbnailPath?.let {
            try { File(it).delete() } catch (_: Exception) {}
        }
        videoDeleted
    }

    fun cleanExportCache() {
        try {
            exportsDir.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {}
    }
}
