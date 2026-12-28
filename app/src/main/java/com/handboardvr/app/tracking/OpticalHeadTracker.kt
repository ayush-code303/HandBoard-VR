package com.handboardvr.app.tracking

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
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
 * Dual-mode head tracker with proper landscape VR coordinate remapping:
 * 1) Hardware Rotation Vector / Gyroscope remapped for upright headset viewing
 *    (back camera facing forward, display facing user's eyes in ROTATION_90 or ROTATION_270).
 * 2) Gyroscope-free optical-flow block matching from camera luma frames with perimeter
 *    sampling and median outlier rejection.
 * 3) Touch/drag fallback for emulators or handheld testing.
 */
class OpticalHeadTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyroSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasHardwareGyro: Boolean = rotationSensor != null || gyroSensor != null

    @Volatile var mode: TrackingMode = TrackingMode.AUTO
    @Volatile var sensitivity: Float = 1.0f
    @Volatile var displayRotation: Int = Surface.ROTATION_90

    private var baseYaw = 0f
    private var basePitch = 0f
    private var yaw = 0f
    private var pitch = 0f
    private var roll = 0f
    private var rawSensorYaw = 0f
    private var rawSensorPitch = 0f
    private var lastDeltaYaw = 0f
    private var lastDeltaPitch = 0f
    private var sensorInitialized = false
    private var lastGyroTs = 0L

    private val gridW = 48
    private val gridH = 27
    private var prevLuma: ByteArray? = null
    private val currLuma = ByteArray(gridW * gridH)
    private val tempDx = FloatArray(32)
    private val tempDy = FloatArray(32)

    private val rawRotMatrix = FloatArray(9)
    private val remappedRotMatrix = FloatArray(9)
    private val orientAngles = FloatArray(3)
    private val lock = Any()

    fun start() {
        val useSensor = when (mode) {
            TrackingMode.GYROSCOPE, TrackingMode.AUTO -> hasHardwareGyro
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

    fun updateFromLumaFrame(yPlane: ByteArray, width: Int, height: Int, rowStride: Int) {
        if (mode == TrackingMode.TOUCH_ONLY) return
        if (mode == TrackingMode.GYROSCOPE && hasHardwareGyro) return
        if (mode == TrackingMode.AUTO && hasHardwareGyro && sensorInitialized) return
        if (width < gridW || height < gridH || yPlane.isEmpty()) return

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

        val scaleX = (1.08f / gridW) * sensitivity
        val scaleY = (0.64f / gridH) * sensitivity
        val dYaw = flowX * scaleX
        val dPitch = -flowY * scaleY
        val filteredYaw = if (abs(dYaw) > 0.0028f) dYaw else 0f
        val filteredPitch = if (abs(dPitch) > 0.0028f) dPitch else 0f

        synchronized(lock) {
            yaw = yaw * 0.9992f + filteredYaw * 0.85f
            pitch = (pitch * 0.9992f + filteredPitch * 0.85f).coerceIn(-1.2f, 1.2f)
            lastDeltaYaw = filteredYaw
            lastDeltaPitch = filteredPitch
        }
    }

    internal fun estimateMedianBlockFlow(
        prev: ByteArray,
        curr: ByteArray,
        w: Int,
        h: Int
    ): Pair<Float, Float> {
        val searchR = 3
        val blockHalf = 2
        var sampleCount = 0
        val cols = intArrayOf(6, 14, 24, 34, 42)
        val rows = intArrayOf(5, 13, 21)

        for (ry in rows) {
            for (rx in cols) {
                if (rx == 24 && ry == 13) continue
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
                Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rawRotMatrix, event.values)

                    // Remap sensor coordinate frame for upright landscape VR viewing
                    // (user holds screen vertically in front of eyes, looking out the back camera)
                    val (axisX, axisY) = remapAxesForVr(displayRotation)
                    SensorManager.remapCoordinateSystem(rawRotMatrix, axisX, axisY, remappedRotMatrix)
                    SensorManager.getOrientation(remappedRotMatrix, orientAngles)

                    // Negate azimuth so turning head right turns the camera view right (windows shift left)
                    val newYaw = -orientAngles[0]
                    val newPitch = -orientAngles[1]
                    val newRoll = orientAngles[2]

                    if (!sensorInitialized) {
                        baseYaw = newYaw
                        basePitch = newPitch
                        sensorInitialized = true
                    }
                    rawSensorYaw = newYaw
                    rawSensorPitch = newPitch

                    val targetYaw = wrapAngle(newYaw - baseYaw) * sensitivity
                    val targetPitch = ((newPitch - basePitch) * sensitivity).coerceIn(-1.25f, 1.25f)
                    lastDeltaYaw = wrapAngle(targetYaw - yaw)
                    lastDeltaPitch = targetPitch - pitch
                    yaw += lastDeltaYaw * 0.55f
                    pitch += lastDeltaPitch * 0.55f
                    roll = roll * 0.72f + newRoll * 0.28f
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
                    // In landscape VR, phone X axis points toward right/left/up depending on side
                    val sign = if (displayRotation == Surface.ROTATION_270) -1f else 1f
                    val dYaw = event.values[0] * sign * dt * sensitivity
                    val dPitch = event.values[1] * sign * dt * sensitivity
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

    companion object {
        /**
         * Returns the Android SensorManager axis remap pair for upright VR headset viewing.
         * - ROTATION_90 (standard landscape, top of phone left): world Y goes along device +X,
         *   forward gaze (-Z) looks through the back camera.
         * - ROTATION_270 (reverse landscape, top of phone right): invert X and Y axes.
         */
        fun remapAxesForVr(displayRotation: Int): Pair<Int, Int> = when (displayRotation) {
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Z
            Surface.ROTATION_0 -> SensorManager.AXIS_X to SensorManager.AXIS_Z
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_Z
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Z // ROTATION_90
        }

        fun wrapAngle(a: Float): Float {
            var r = a
            while (r > PI) r -= (2 * PI).toFloat()
            while (r < -PI) r += (2 * PI).toFloat()
            return r
        }
    }
}
