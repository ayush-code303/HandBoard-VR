package com.handboardvr.app.tracking

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.handboardvr.app.core.TrackingMode
import kotlin.math.PI
import kotlin.math.abs

data class HeadPose(
    val yawRad: Float = 0f,
    val pitchRad: Float = 0f,
    val rollRad: Float = 0f,
    val deltaYaw: Float = 0f,
    val deltaPitch: Float = 0f,
    val sourceLabel: String = "Optical Flow"
)

/**
 * Dual-mode head tracker supporting:
 * 1) Gyroscope-free optical-flow estimation from back-camera luma frames (grid block matching
 *    with median-like outlier rejection so moving hands don't yank your head view!).
 * 2) Hardware Rotation Vector / Gyroscope fusion when available.
 * 3) Touch/drag fallback for emulators or handheld testing.
 */
class OpticalHeadTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyroSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasHardwareGyro: Boolean = rotationSensor != null || gyroSensor != null

    @Volatile
    var mode: TrackingMode = TrackingMode.AUTO

    @Volatile
    var sensitivity: Float = 1.0f

    private var baseYaw = 0f
    private var basePitch = 0f
    private var yaw = 0f
    private var pitch = 0f
    private var roll = 0f
    private var rawSensorYaw = 0f
    private var rawSensorPitch = 0f
    private var rawSensorRoll = 0f
    private var lastDeltaYaw = 0f
    private var lastDeltaPitch = 0f
    private var sensorInitialized = false
    private var lastGyroTs = 0L

    // Downsampled luma buffer for fast zero-allocation optical flow
    private val gridW = 48
    private val gridH = 27
    private var prevLuma: ByteArray? = null
    private val currLuma = ByteArray(gridW * gridH)
    private val tempDx = FloatArray(32)
    private val tempDy = FloatArray(32)

    private val rotMatrix = FloatArray(9)
    private val orientAngles = FloatArray(3)
    private val lock = Any()

    fun start() {
        val useSensor = when (mode) {
            TrackingMode.GYROSCOPE -> hasHardwareGyro
            TrackingMode.AUTO -> hasHardwareGyro
            TrackingMode.OPTICAL_FLOW, TrackingMode.TOUCH_ONLY -> false
        }
        if (useSensor) {
            when {
                rotationSensor != null ->
                    sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
                gyroSensor != null ->
                    sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun recenter() {
        synchronized(lock) {
            baseYaw = rawSensorYaw
            basePitch = rawSensorPitch
            yaw = 0f
            pitch = 0f
            roll = 0f
            prevLuma = null
        }
    }

    fun applyTouchDelta(dxRad: Float, dyRad: Float) {
        synchronized(lock) {
            val s = sensitivity
            yaw += dxRad * s
            pitch = (pitch + dyRad * s).coerceIn(-1.25f, 1.25f)
            lastDeltaYaw = dxRad * s
            lastDeltaPitch = dyRad * s
        }
    }

    /**
     * Pure Kotlin optical-flow update from an NV21/YUV_420_888 Y-plane buffer.
     * Uses sparse perimeter patches (ignoring the center where the user's hand moves!)
     * and computes the median displacement so moving foreground objects cannot drift the scene.
     */
    fun updateFromLumaFrame(yPlane: ByteArray, width: Int, height: Int, rowStride: Int) {
        if (mode == TrackingMode.TOUCH_ONLY) return
        if (mode == TrackingMode.GYROSCOPE && hasHardwareGyro) return
        if (mode == TrackingMode.AUTO && hasHardwareGyro && sensorInitialized) return
        if (width < gridW || height < gridH || yPlane.isEmpty()) return

        // Downsample full luma frame to 48x27
        for (gy in 0 until gridH) {
            val sy = (gy * height) / gridH
            val rowOffset = sy * rowStride
            for (gx in 0 until gridW) {
                val sx = (gx * width) / gridW
                val idx = rowOffset + sx
                currLuma[gy * gridW + gx] = if (idx < yPlane.size) yPlane[idx] else 0
            }
        }

        val prev = prevLuma
        if (prev == null) {
            prevLuma = currLuma.copyOf()
            return
        }

        val (flowX, flowY) = estimateMedianBlockFlow(prev, currLuma, gridW, gridH)
        System.arraycopy(currLuma, 0, prev, 0, currLuma.size)

        // Convert pixel shift on the 48x27 grid to approximate angular delta (~62 deg horizontal FOV)
        val scaleX = (1.08f / gridW) * sensitivity
        val scaleY = (0.64f / gridH) * sensitivity
        val dYaw = flowX * scaleX
        val dPitch = -flowY * scaleY

        // Deadband suppresses camera noise jitter
        val filteredYaw = if (abs(dYaw) > 0.0028f) dYaw else 0f
        val filteredPitch = if (abs(dPitch) > 0.0028f) dPitch else 0f

        synchronized(lock) {
            // Smooth exponential blend keeps windows rock-steady
            yaw = yaw * 0.9992f + filteredYaw * 0.85f
            pitch = (pitch * 0.9992f + filteredPitch * 0.85f).coerceIn(-1.2f, 1.2f)
            lastDeltaYaw = filteredYaw
            lastDeltaPitch = filteredPitch
        }
    }

    /**
     * Computes robust block-matching displacement between two downsampled luma buffers.
     * Exposed internally for unit testing.
     */
    internal fun estimateMedianBlockFlow(
        prev: ByteArray,
        curr: ByteArray,
        w: Int,
        h: Int
    ): Pair<Float, Float> {
        val searchR = 3
        val blockHalf = 2
        var sampleCount = 0

        // Sample patches biased toward outer ring so foreground hands in center don't disturb head tracking
        val cols = intArrayOf(6, 14, 24, 34, 42)
        val rows = intArrayOf(5, 13, 21)

        for (ry in rows) {
            for (rx in cols) {
                if (rx == 24 && ry == 13) continue // skip center hand zone
                if (rx - blockHalf - searchR < 0 || rx + blockHalf + searchR >= w) continue
                if (ry - blockHalf - searchR < 0 || ry + blockHalf + searchR >= h) continue

                var bestSad = Int.MAX_VALUE
                var bestDx = 0
                var bestDy = 0
                var centerSad = 0

                for (dy in -searchR..searchR) {
                    for (dx in -searchR..searchR) {
                        var sad = 0
                        for (by in -blockHalf..blockHalf) {
                            val pRow = (ry + by) * w
                            val cRow = (ry + by + dy) * w
                            for (bx in -blockHalf..blockHalf) {
                                val pVal = prev[pRow + rx + bx].toInt() and 0xFF
                                val cVal = curr[cRow + rx + bx + dx].toInt() and 0xFF
                                sad += abs(pVal - cVal)
                            }
                        }
                        if (dx == 0 && dy == 0) centerSad = sad
                        if (sad < bestSad) {
                            bestSad = sad
                            bestDx = dx
                            bestDy = dy
                        }
                    }
                }

                // Only accept patches with real texture and meaningful improvement
                if (bestSad < 2800 && (bestDx == 0 && bestDy == 0 || bestSad < centerSad * 0.92)) {
                    if (sampleCount < tempDx.size) {
                        tempDx[sampleCount] = bestDx.toFloat()
                        tempDy[sampleCount] = bestDy.toFloat()
                        sampleCount++
                    }
                }
            }
        }

        if (sampleCount < 3) return 0f to 0f
        val dxSlice = tempDx.copyOf(sampleCount).apply { sort() }
        val dySlice = tempDy.copyOf(sampleCount).apply { sort() }
        return dxSlice[sampleCount / 2] to dySlice[sampleCount / 2]
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        if (mode == TrackingMode.OPTICAL_FLOW || mode == TrackingMode.TOUCH_ONLY) return

        synchronized(lock) {
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                    SensorManager.getOrientation(rotMatrix, orientAngles)
                    val newYaw = orientAngles[0]
                    val newPitch = -orientAngles[1]
                    val newRoll = orientAngles[2]
                    if (!sensorInitialized) {
                        baseYaw = newYaw
                        basePitch = newPitch
                        sensorInitialized = true
                    }
                    rawSensorYaw = newYaw
                    rawSensorPitch = newPitch
                    rawSensorRoll = newRoll

                    val targetYaw = wrapAngle(newYaw - baseYaw)
                    val targetPitch = (newPitch - basePitch).coerceIn(-1.25f, 1.25f)
                    lastDeltaYaw = wrapAngle(targetYaw - yaw)
                    lastDeltaPitch = targetPitch - pitch
                    // Smooth complementary filter eliminates micro-jitter
                    yaw += lastDeltaYaw * 0.45f
                    pitch += lastDeltaPitch * 0.45f
                    roll = roll * 0.7f + newRoll * 0.3f
                }

                Sensor.TYPE_GYROSCOPE -> {
                    if (rotationSensor != null) return
                    val now = event.timestamp
                    if (lastGyroTs == 0L) {
                        lastGyroTs = now
                        return
                    }
                    val dt = (now - lastGyroTs) / 1_000_000_000f
                    lastGyroTs = now
                    if (dt <= 0f || dt > 0.25f) return
                    val dYaw = -event.values[0] * dt * sensitivity
                    val dPitch = event.values[1] * dt * sensitivity
                    sensorInitialized = true
                    rawSensorYaw += dYaw
                    rawSensorPitch += dPitch
                    yaw += dYaw
                    pitch = (pitch + dPitch).coerceIn(-1.25f, 1.25f)
                    lastDeltaYaw = dYaw
                    lastDeltaPitch = dPitch
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    fun getCurrentPose(): HeadPose = synchronized(lock) {
        val label = when {
            mode == TrackingMode.TOUCH_ONLY -> "Touch / Drag"
            mode == TrackingMode.OPTICAL_FLOW -> "Optical Flow (No Gyro)"
            hasHardwareGyro && sensorInitialized -> "Gyro + Fusion"
            else -> "Optical Flow (No Gyro)"
        }
        HeadPose(yaw, pitch, roll, lastDeltaYaw, lastDeltaPitch, label)
    }

    private fun wrapAngle(a: Float): Float {
        var r = a
        while (r > PI) r -= (2 * PI).toFloat()
        while (r < -PI) r += (2 * PI).toFloat()
        return r
    }
}
