package com.example.camera

import androidx.camera.video.Quality

enum class CameraType(val label: String) {
    FRONT("FRONT"),
    REAR("REAR"),
    ULTRAWIDE("ULTRAWIDE")
}

data class ResolutionOption(
    val quality: Quality,
    val label: String
) {
    companion object {
        val ALL_OPTIONS = listOf(
            ResolutionOption(Quality.UHD, "4K"),
            ResolutionOption(Quality.FHD, "1080p"),
            ResolutionOption(Quality.HD, "720p"),
            ResolutionOption(Quality.SD, "480p")
        )
    }
}
