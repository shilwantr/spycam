package com.example.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.util.Range
import androidx.camera.core.CameraInfo
import androidx.camera.core.DynamicRange
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
import kotlin.math.atan

object CameraDetector {

    /**
     * Inspects physical and logical cameras via CameraManager to determine
     * if front, rear, and an ultrawide camera are available.
     */
    fun detectAvailableCameras(context: Context): List<CameraType> {
        val result = mutableListOf<CameraType>()
        var hasFront = false
        var hasRear = false
        var hasUltrawide = false

        try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            if (cameraManager != null) {
                val cameraIds = cameraManager.cameraIdList
                for (id in cameraIds) {
                    val characteristics = cameraManager.getCameraCharacteristics(id)
                    val facing = characteristics.get(CameraCharacteristics.LENS_FACING)

                    if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                        hasFront = true
                    } else if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                        hasRear = true

                        // Check 1: Zoom ratio range supports wide zoom (< 1.0f)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val zoomRange = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) as? Range<Float>
                            if (zoomRange != null && zoomRange.lower < 0.95f) {
                                hasUltrawide = true
                            }
                        }

                        // Check 2: Available focal lengths (ultra-wide typically <= 2.6mm)
                        val focalLengths = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                        val sensorSize = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                        if (focalLengths != null && sensorSize != null) {
                            for (fl in focalLengths) {
                                if (fl <= 2.6f) {
                                    hasUltrawide = true
                                    break
                                }
                                // Field of view calculation: 2 * atan(sensor_width / (2 * focal_length))
                                val fovDegrees = 2.0 * atan((sensorSize.width / (2.0 * fl)).toDouble()) * (180.0 / Math.PI)
                                if (fovDegrees >= 85.0) {
                                    hasUltrawide = true
                                    break
                                }
                            }
                        }

                        // Check 3: Multi-camera physical sub-cameras on Android 9+
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            val physicalIds = characteristics.physicalCameraIds
                            for (pId in physicalIds) {
                                val pCharacteristics = cameraManager.getCameraCharacteristics(pId)
                                val pFocals = pCharacteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                                if (pFocals != null && pFocals.any { it <= 2.6f }) {
                                    hasUltrawide = true
                                    break
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback safe defaults if CameraManager cannot be accessed
            hasRear = true
            hasFront = true
        }

        // Ordered options
        if (hasFront) result.add(CameraType.FRONT)
        if (hasRear) result.add(CameraType.REAR)
        if (hasUltrawide) result.add(CameraType.ULTRAWIDE)

        // Ensure at least one camera exists
        if (result.isEmpty()) {
            result.add(CameraType.REAR)
        }

        return result
    }

    /**
     * Queries supported recording qualities for the current camera.
     * Only displays resolutions actually supported by the selected camera.
     */
    fun getSupportedResolutions(cameraInfo: CameraInfo): List<ResolutionOption> {
        val supportedQualities = try {
            val capabilities = Recorder.getVideoCapabilities(cameraInfo)
            capabilities.getSupportedQualities(DynamicRange.SDR)
        } catch (_: Exception) {
            emptyList<Quality>()
        }

        val available = ResolutionOption.ALL_OPTIONS.filter { option ->
            supportedQualities.contains(option.quality)
        }

        return if (available.isNotEmpty()) {
            available
        } else {
            // Fallback standard HD / 720p or highest if query returned empty
            listOf(
                ResolutionOption(Quality.HD, "720p"),
                ResolutionOption(Quality.HIGHEST, "Default")
            )
        }
    }
}
