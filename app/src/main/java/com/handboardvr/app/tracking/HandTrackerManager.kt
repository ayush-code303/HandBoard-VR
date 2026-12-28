package com.handboardvr.app.tracking

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult

/**
 * Wraps Google MediaPipe HandLandmarker (Apache 2.0) running purely on-device.
 * Automatically degrades cleanly if the model asset is absent so the app remains usable
 * via gaze, touch, mouse, keyboard, or gamepad.
 */
class HandTrackerManager(
    private val context: Context,
    private val onHandState: (HandState) -> Unit
) {
    private val gestureEngine = HandGestureEngine()
    private var landmarker: HandLandmarker? = null

    @Volatile
    var isModelReady: Boolean = false
        private set

    @Volatile
    var isPaused: Boolean = false

    @Volatile
    var statusMessage: String = "Initializing hand tracker..."
        private set

    fun init() {
        try {
            val assets = context.assets.list("") ?: emptyArray()
            if (!assets.contains(MODEL_FILE)) {
                isModelReady = false
                statusMessage = "Hand model not bundled — gaze & touch active"
                return
            }
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_FILE)
                .build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.60f)
                .setMinHandPresenceConfidence(0.55f)
                .setMinTrackingConfidence(0.55f)
                .setResultListener { result, _ -> handleResult(result) }
                .setErrorListener { e ->
                    Log.w(TAG, "MediaPipe error: ${e.message}")
                }
                .build()
            landmarker = HandLandmarker.createFromOptions(context, options)
            isModelReady = true
            statusMessage = "Hand tracking ready"
        } catch (e: Exception) {
            isModelReady = false
            statusMessage = "Hand tracker fallback: ${e.javaClass.simpleName}"
            Log.w(TAG, "HandLandmarker init failed", e)
        }
    }

    fun detectAsync(bitmap: Bitmap, timestampMs: Long) {
        if (isPaused || !isModelReady) return
        val lm = landmarker ?: return
        try {
            val mpImage = BitmapImageBuilder(bitmap).build()
            lm.detectAsync(mpImage, timestampMs)
        } catch (e: Exception) {
            Log.w(TAG, "detectAsync skipped: ${e.message}")
        }
    }

    private fun handleResult(result: HandLandmarkerResult) {
        val rawHand = result.landmarks().firstOrNull()
        val mapped = rawHand?.map { HandLandmark(it.x(), it.y(), it.z()) }
        val state = gestureEngine.processLandmarks(mapped, System.currentTimeMillis())
        onHandState(state)
    }

    fun close() {
        try {
            landmarker?.close()
        } catch (_: Exception) {
        }
        landmarker = null
        isModelReady = false
    }

    companion object {
        private const val TAG = "HandTrackerManager"
        private const val MODEL_FILE = "hand_landmarker.task"
    }
}
