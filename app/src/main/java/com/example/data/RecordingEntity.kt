package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "recordings",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["mediaType"])
    ]
)
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val filePath: String,
    val thumbnailPath: String? = null,
    val durationMs: Long = 0,
    val fileSizeBytes: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val resolutionLabel: String = "1080p",
    val cameraFacing: String = "REAR",
    val isEncrypted: Boolean = false,
    val mediaType: String = "VIDEO" // "VIDEO", "VOICE", "SCREEN"
)
