package com.handboardvr.app.tracking

import kotlin.math.abs
import kotlin.math.hypot

data class HandLandmark(val x: Float, val y: Float, val z: Float)

enum class GestureType {
    NONE,
    POINT,
    PINCH_DOWN,
    PINCH_HOLD,
    PINCH_UP,
    FIST_GRIP,
    OPEN_PALM_MENU
}

data class HandState(
    val detected: Boolean = false,
    val confidenceValid: Boolean = false,
    val landmarks: List<HandLandmark> = emptyList(),
    val pointerX: Float = 0.5f,
    val pointerY: Float = 0.5f,
    val pointerZ: Float = 0f,
    val pinchRatio: Float = 1.0f,
    val isPinching: Boolean = false,
    val isFist: Boolean = false,
    val gesture: GestureType = GestureType.NONE,
    val scrollDeltaY: Float = 0f,
    val handVelocityX: Float = 0f,
    val handVelocityY: Float = 0f,
    val depthDelta: Float = 0f
)

/**
 * Converts 21 normalized hand landmarks into rock-solid VR gestures with:
 * - Edge-clip & low-scale ghost-hand rejection (ignores half-visible hands entering frame edges)
 * - Hysteresis pinch detection (eliminates click bounce / flicker)
 * - Fist/blade grip detection for BladeFlow
 * - Open-palm menu hold detection
 * - Exponential pointer smoothing + velocity tracking for sword swings & scrolling
 */
class HandGestureEngine {

    private var wasPinching = false
    private var prevPointerX = 0.5f
    private var prevPointerY = 0.5f
    private var prevPalmScale = 0.15f
    private var smoothedX = 0.5f
    private var smoothedY = 0.5f
    private var lastValidTimestampMs = 0L
    private var openPalmFrames = 0
    private var missingFrames = 0

    // Normalized pinch threshold relative to wrist-to-middle-MCP palm span
    private val pinchEnterThreshold = 0.42f
    private val pinchExitThreshold = 0.58f
    private val edgeMargin = 0.035f
    private val minPalmScale = 0.045f

    fun reset() {
        wasPinching = false
        openPalmFrames = 0
        missingFrames = 0
        lastValidTimestampMs = 0L
    }

    fun processLandmarks(
        landmarks: List<HandLandmark>?,
        timestampMs: Long
    ): HandState {
        if (landmarks == null || landmarks.size < 21) {
            missingFrames++
            if (missingFrames > 2) {
                wasPinching = false
                openPalmFrames = 0
            }
            return HandState(detected = false, confidenceValid = false)
        }

        val wrist = landmarks[0]
        val thumbTip = landmarks[4]
        val indexMcp = landmarks[5]
        val indexPip = landmarks[6]
        val indexTip = landmarks[8]
        val middleMcp = landmarks[9]
        val middlePip = landmarks[10]
        val middleTip = landmarks[12]
        val ringPip = landmarks[14]
        val ringTip = landmarks[16]
        val pinkyMcp = landmarks[17]
        val pinkyPip = landmarks[18]
        val pinkyTip = landmarks[20]

        val palmScale = hypot(middleMcp.x - wrist.x, middleMcp.y - wrist.y).coerceAtLeast(1e-4f)

        // Ghost-hand / partial-hand rejection: reject hands clipped at border or implausibly tiny
        val coreVisible = listOf(wrist, indexMcp, middleMcp, pinkyMcp, thumbTip, indexTip).all { pt ->
            pt.x in edgeMargin..(1f - edgeMargin) && pt.y in edgeMargin..(1f - edgeMargin)
        }
        val plausibleScale = palmScale >= minPalmScale && palmScale <= 0.75f
        if (!coreVisible || !plausibleScale) {
            missingFrames++
            if (missingFrames >= 2) {
                wasPinching = false
                openPalmFrames = 0
            }
            return HandState(
                detected = true,
                confidenceValid = false,
                landmarks = landmarks,
                gesture = GestureType.NONE
            )
        }

        missingFrames = 0
        val pinchDist = hypot(thumbTip.x - indexTip.x, thumbTip.y - indexTip.y)
        val pinchRatio = pinchDist / palmScale

        // Hysteresis pinch detection
        val isPinching = if (wasPinching) {
            pinchRatio < pinchExitThreshold
        } else {
            pinchRatio < pinchEnterThreshold
        }

        // Smooth pointer placed slightly toward pinch midpoint when pinching, else index tip
        val rawX = if (isPinching) (thumbTip.x + indexTip.x) * 0.5f else indexTip.x
        val rawY = if (isPinching) (thumbTip.y + indexTip.y) * 0.5f else indexTip.y
        val alpha = 0.42f
        smoothedX += (rawX - smoothedX) * alpha
        smoothedY += (rawY - smoothedY) * alpha

        val dtSec = ((timestampMs - lastValidTimestampMs).coerceIn(8L, 200L)) / 1000f
        val vx = if (lastValidTimestampMs > 0L) (smoothedX - prevPointerX) / dtSec else 0f
        val vy = if (lastValidTimestampMs > 0L) (smoothedY - prevPointerY) / dtSec else 0f
        val scrollDeltaY = if (wasPinching && isPinching && lastValidTimestampMs > 0L) {
            smoothedY - prevPointerY
        } else {
            0f
        }
        val depthDelta = if (wasPinching && isPinching && lastValidTimestampMs > 0L) {
            (palmScale - prevPalmScale) * 14f
        } else {
            0f
        }

        // Finger extension checks relative to wrist distance
        val indexExtended = dist(wrist, indexTip) > dist(wrist, indexPip) * 1.12f
        val middleExtended = dist(wrist, middleTip) > dist(wrist, middlePip) * 1.12f
        val ringExtended = dist(wrist, ringTip) > dist(wrist, ringPip) * 1.10f
        val pinkyExtended = dist(wrist, pinkyTip) > dist(wrist, pinkyPip) * 1.10f
        val thumbExtended = dist(pinkyMcp, thumbTip) > dist(pinkyMcp, indexMcp) * 1.15f

        val curledCount = listOf(!indexExtended, !middleExtended, !ringExtended, !pinkyExtended).count { it }
        val isFist = curledCount >= 3 && !isPinching
        val isOpenPalm = indexExtended && middleExtended && ringExtended && pinkyExtended && thumbExtended

        if (isOpenPalm) openPalmFrames++ else openPalmFrames = 0

        val gesture = when {
            isPinching && !wasPinching -> GestureType.PINCH_DOWN
            isPinching && wasPinching -> GestureType.PINCH_HOLD
            !isPinching && wasPinching -> GestureType.PINCH_UP
            isFist -> GestureType.FIST_GRIP
            openPalmFrames == 18 -> GestureType.OPEN_PALM_MENU
            indexExtended && !middleExtended -> GestureType.POINT
            else -> GestureType.NONE
        }

        wasPinching = isPinching
        prevPointerX = smoothedX
        prevPointerY = smoothedY
        prevPalmScale = palmScale
        lastValidTimestampMs = timestampMs

        return HandState(
            detected = true,
            confidenceValid = true,
            landmarks = landmarks,
            pointerX = smoothedX.coerceIn(0f, 1f),
            pointerY = smoothedY.coerceIn(0f, 1f),
            pointerZ = indexTip.z,
            pinchRatio = pinchRatio,
            isPinching = isPinching,
            isFist = isFist,
            gesture = gesture,
            scrollDeltaY = if (abs(scrollDeltaY) > 0.002f) scrollDeltaY else 0f,
            handVelocityX = vx,
            handVelocityY = vy,
            depthDelta = if (abs(depthDelta) > 0.01f) depthDelta else 0f
        )
    }

    private fun dist(a: HandLandmark, b: HandLandmark): Float =
        hypot(a.x - b.x, a.y - b.y)
}
