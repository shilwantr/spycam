package com.example.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.util.Size
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A dedicated LifecycleOwner that remains RESUMED independently of the Activity lifecycle.
 * This guarantees that CameraX does not suspend or unbind the camera pipeline when the app
 * is minimized, the activity is closed, or the phone screen is locked.
 */
object PersistentCameraLifecycleOwner : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    init {
        registry.currentState = Lifecycle.State.CREATED
        registry.currentState = Lifecycle.State.STARTED
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun ensureResumed() {
        if (registry.currentState != Lifecycle.State.RESUMED) {
            registry.currentState = Lifecycle.State.STARTED
            registry.currentState = Lifecycle.State.RESUMED
        }
    }
}

object CameraSessionManager {
    private var cameraProvider: ProcessCameraProvider? = null
    var activeCamera: Camera? = null
        private set

    var activeVideoCapture: VideoCapture<Recorder>? = null
        private set

    private var activePreview: Preview? = null
    private var dummySurfaceTexture: SurfaceTexture? = null
    private var dummySurface: Surface? = null

    private val _cameraInfoFlow = MutableStateFlow<CameraInfo?>(null)
    val cameraInfoFlow: StateFlow<CameraInfo?> = _cameraInfoFlow.asStateFlow()

    private var currentCameraType: CameraType = CameraType.REAR
    private var currentQuality: Quality = Quality.HD

    fun initialize(context: Context, onReady: () -> Unit) {
        try {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                try {
                    cameraProvider = future.get()
                    onReady()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun bindSession(
        context: Context,
        cameraType: CameraType,
        quality: Quality,
        previewView: PreviewView?
    ) {
        val provider = cameraProvider ?: return
        PersistentCameraLifecycleOwner.ensureResumed()

        currentCameraType = cameraType
        currentQuality = quality

        try {
            provider.unbindAll()

            val preferredSelector = when (cameraType) {
                CameraType.FRONT -> CameraSelector.DEFAULT_FRONT_CAMERA
                CameraType.REAR, CameraType.ULTRAWIDE -> CameraSelector.DEFAULT_BACK_CAMERA
            }

            val selector = if (provider.hasCamera(preferredSelector)) {
                preferredSelector
            } else if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                CameraSelector.DEFAULT_BACK_CAMERA
            } else if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                null
            } ?: return

            // 1. Preview use case
            val preview = Preview.Builder().build()
            activePreview = preview

            if (previewView != null) {
                preview.surfaceProvider = previewView.surfaceProvider
            } else {
                attachDummySurface(context, preview)
            }

            // 2. VideoCapture use case with safe capabilities negotiation
            val cameraInfo = try {
                if (provider.hasCamera(selector)) provider.getCameraInfo(selector) else null
            } catch (_: Exception) {
                null
            }

            val qualitySelector = if (cameraInfo != null) {
                val videoCapabilities = Recorder.getVideoCapabilities(cameraInfo)
                val supported = videoCapabilities.getSupportedQualities(DynamicRange.SDR)
                if (supported.isNotEmpty()) {
                    val targetQuality = if (videoCapabilities.isQualitySupported(quality, DynamicRange.SDR)) {
                        quality
                    } else {
                        supported.first()
                    }
                    QualitySelector.fromOrderedList(
                        listOf(targetQuality) + supported,
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST)
                    )
                } else {
                    QualitySelector.from(Quality.HIGHEST, FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST))
                }
            } else {
                QualitySelector.from(Quality.HIGHEST, FallbackStrategy.lowerQualityOrHigherThan(Quality.LOWEST))
            }

            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()
            val videoCapture = VideoCapture.withOutput(recorder)
            activeVideoCapture = videoCapture

            // Bind to persistent lifecycle owner so it survives backgrounding/locking/closing!
            val camera = provider.bindToLifecycle(
                PersistentCameraLifecycleOwner,
                selector,
                preview,
                videoCapture
            )
            activeCamera = camera
            _cameraInfoFlow.value = camera.cameraInfo

            // Handle ultrawide zoom
            if (cameraType == CameraType.ULTRAWIDE) {
                val minZoom = camera.cameraInfo.zoomState.value?.minZoomRatio ?: 1.0f
                if (minZoom < 1.0f) {
                    camera.cameraControl.setZoomRatio(minZoom)
                }
            } else {
                camera.cameraControl.setZoomRatio(1.0f)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun attachPreviewView(previewView: PreviewView) {
        activePreview?.surfaceProvider = previewView.surfaceProvider
    }

    fun detachPreviewView(context: Context) {
        // When PreviewView is destroyed (e.g. app minimized or screen locked),
        // supply a persistent dummy offscreen surface so CameraX never drops frames or fails.
        activePreview?.let { attachDummySurface(context, it) }
    }

    private fun attachDummySurface(context: Context, preview: Preview) {
        val executor = ContextCompat.getMainExecutor(context)
        preview.setSurfaceProvider(executor) { request ->
            val res = request.resolution
            val texture = dummySurfaceTexture?.apply {
                setDefaultBufferSize(res.width, res.height)
            } ?: SurfaceTexture(0).apply {
                setDefaultBufferSize(res.width, res.height)
                dummySurfaceTexture = this
            }

            val surface = dummySurface ?: Surface(texture).also { dummySurface = it }

            request.provideSurface(surface, executor) {
                // Surface release callback
            }
        }
    }

    fun release() {
        dummySurface?.release()
        dummySurface = null
        dummySurfaceTexture?.release()
        dummySurfaceTexture = null
        cameraProvider?.unbindAll()
        activeCamera = null
        activeVideoCapture = null
        activePreview = null
    }
}
