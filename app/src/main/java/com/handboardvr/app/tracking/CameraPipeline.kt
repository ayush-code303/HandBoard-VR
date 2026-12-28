package com.handboardvr.app.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.camera2.CaptureRequest
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Manages the back-camera CameraX pipeline feeding:
 * - OpenGL ES passthrough SurfaceTexture
 * - OpticalHeadTracker luma updates (gyro-free head tracking)
 * - HandTrackerManager RGB bitmaps
 * - On-demand OCR frame capture
 */
class CameraPipeline(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val onLumaFrame: (ByteArray, Int, Int, Int) -> Unit,
    private val onHandBitmap: (Bitmap, Long) -> Unit,
    private val minAnalysisIntervalMsProvider: () -> Long
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var yBuffer = ByteArray(0)
    private var lastAnalysisMs = 0L

    @Volatile
    var latestBitmap: Bitmap? = null
        private set

    @Volatile
    var captureOcrBitmap: Boolean = false

    @Volatile
    var onOcrBitmapReady: ((Bitmap) -> Unit)? = null

    @Volatile
    var activeResolutionLabel: String = "Unavailable"
        private set

    fun start(passthroughTexture: SurfaceTexture) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                bindUseCases(provider, passthroughTexture)
            } catch (e: Exception) {
                Log.w(TAG, "CameraX unavailable: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun bindUseCases(provider: ProcessCameraProvider, passthroughTexture: SurfaceTexture) {
        provider.unbindAll()

        val previewSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
            ).build()

        val preview = Preview.Builder()
            .setResolutionSelector(previewSelector)
            .build()

        preview.setSurfaceProvider { request ->
            val size = request.resolution
            activeResolutionLabel = "${size.width}×${size.height}"
            passthroughTexture.setDefaultBufferSize(size.width, size.height)
            val surface = Surface(passthroughTexture)
            request.provideSurface(surface, ContextCompat.getMainExecutor(context)) {
                surface.release()
            }
        }

        val analysisSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(Size(320, 240), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
            ).build()

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .build()

        analysis.setAnalyzer(analysisExecutor) { image ->
            processFrame(image)
        }

        try {
            camera = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to bind back camera: ${e.message}")
        }
    }

    private fun processFrame(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            val yPlane = image.planes[0]
            val buf = yPlane.buffer
            val len = buf.remaining()
            if (yBuffer.size != len) yBuffer = ByteArray(len)
            buf.get(yBuffer)
            onLumaFrame(yBuffer, image.width, image.height, yPlane.rowStride)

            // Throttle expensive ML hand detection adaptively via ThermalGuardian
            if (now - lastAnalysisMs >= minAnalysisIntervalMsProvider()) {
                lastAnalysisMs = now
                val bmp = image.toBitmap()
                latestBitmap = bmp
                if (captureOcrBitmap) {
                    captureOcrBitmap = false
                    val cb = onOcrBitmapReady
                    cb?.invoke(bmp.copy(Bitmap.Config.ARGB_8888, false))
                }
                onHandBitmap(bmp, now)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Frame analysis error: ${e.message}")
        } finally {
            image.close()
        }
    }

    /**
     * Locks or unlocks auto-exposure to prevent sudden brightness flashes
     * when transitioning between passthrough mode and virtual environments like BladeFlow.
     */
    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    fun setExposureLocked(locked: Boolean) {
        val cam = camera ?: return
        try {
            val ctrl = Camera2CameraControl.from(cam.cameraControl)
            val opts = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, locked)
                .build()
            ctrl.setCaptureRequestOptions(opts)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        analysisExecutor.shutdownNow()
    }

    companion object {
        private const val TAG = "CameraPipeline"
    }
}
