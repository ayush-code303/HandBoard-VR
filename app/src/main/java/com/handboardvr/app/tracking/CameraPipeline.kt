package com.handboardvr.app.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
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
 * Manages the back-camera CameraX pipeline with exact landscape orientation handling:
 * - Explicitly sets targetRotation on Preview and ImageAnalysis
 * - Reports live camera relative rotation degrees & buffer dimensions for aspect-correct GL shaders
 * - Rotates analysis Bitmaps so MediaPipe hand tracking and OCR align upright in landscape
 * - Supports auto-exposure lock to prevent brightness flashes across mode transitions
 */
class CameraPipeline(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val onLumaFrame: (ByteArray, Int, Int, Int) -> Unit,
    private val onHandBitmap: (Bitmap, Long) -> Unit,
    private val minAnalysisIntervalMsProvider: () -> Long,
    private val onOrientationInfo: (rotationDeg: Int, bufferW: Int, bufferH: Int) -> Unit = { _, _, _ -> }
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var previewUseCase: Preview? = null
    private var analysisUseCase: ImageAnalysis? = null
    private var yBuffer = ByteArray(0)
    private var lastAnalysisMs = 0L

    @Volatile var displayRotation: Int = Surface.ROTATION_90
    @Volatile var currentRelativeRotationDeg: Int = 0
        private set
    @Volatile var bufferWidth: Int = 1280
        private set
    @Volatile var bufferHeight: Int = 720
        private set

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

    fun start(passthroughTexture: SurfaceTexture, initialDisplayRotation: Int = Surface.ROTATION_90) {
        displayRotation = initialDisplayRotation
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

    fun updateDisplayRotation(newRotation: Int) {
        displayRotation = newRotation
        try {
            previewUseCase?.targetRotation = newRotation
            analysisUseCase?.targetRotation = newRotation
            camera?.cameraInfo?.let { info ->
                currentRelativeRotationDeg = info.getSensorRotationDegrees(newRotation)
                onOrientationInfo(currentRelativeRotationDeg, bufferWidth, bufferHeight)
            }
        } catch (_: Exception) {
        }
    }

    private fun bindUseCases(provider: ProcessCameraProvider, passthroughTexture: SurfaceTexture) {
        provider.unbindAll()

        val previewSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
            ).build()

        val preview = Preview.Builder()
            .setResolutionSelector(previewSelector)
            .setTargetRotation(displayRotation)
            .build()
        previewUseCase = preview

        preview.setSurfaceProvider { request ->
            val size = request.resolution
            bufferWidth = size.width
            bufferHeight = size.height
            activeResolutionLabel = "${size.width}×${size.height}"
            passthroughTexture.setDefaultBufferSize(size.width, size.height)

            // Receive exact relative rotation needed to display buffer upright on this screen
            request.setTransformationInfoListener(ContextCompat.getMainExecutor(context)) { info ->
                currentRelativeRotationDeg = info.rotationDegrees
                onOrientationInfo(info.rotationDegrees, bufferWidth, bufferHeight)
            }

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
            .setTargetRotation(displayRotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .build()
        analysisUseCase = analysis

        analysis.setAnalyzer(analysisExecutor) { image ->
            processFrame(image)
        }

        try {
            val cam = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis
            )
            camera = cam
            currentRelativeRotationDeg = cam.cameraInfo.getSensorRotationDegrees(displayRotation)
            onOrientationInfo(currentRelativeRotationDeg, bufferWidth, bufferHeight)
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

            if (now - lastAnalysisMs >= minAnalysisIntervalMsProvider()) {
                lastAnalysisMs = now
                val rawBmp = image.toBitmap()
                val rotDeg = image.imageInfo.rotationDegrees
                val bmp = if (rotDeg != 0) rotateBitmap(rawBmp, rotDeg.toFloat()) else rawBmp
                latestBitmap = bmp
                if (captureOcrBitmap) {
                    captureOcrBitmap = false
                    onOcrBitmapReady?.invoke(bmp.copy(Bitmap.Config.ARGB_8888, false))
                }
                onHandBitmap(bmp, now)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Frame analysis error: ${e.message}")
        } finally {
            image.close()
        }
    }

    private fun rotateBitmap(source: Bitmap, angleDeg: Float): Bitmap {
        val m = Matrix().apply { postRotate(angleDeg) }
        return try {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
        } catch (_: Exception) {
            source
        }
    }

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
