package com.handboardvr.app.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import com.handboardvr.app.BuildConfig
import com.handboardvr.app.HandBoardApp

/**
 * Generates a structured Markdown compatibility & diagnostics report
 * that users can copy in 1 tap when filing device compatibility issues.
 */
object DeviceDiagnostics {

    fun buildReport(context: Context, lastFps: Float = 0f, cameraRes: String = "Auto"): String {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val hasGyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
        val hasRotVec = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
        val hasCamera = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        val thermal = HandBoardApp.instance.thermalGuardian
        val abis = Build.SUPPORTED_ABIS.joinToString(", ")

        return buildString {
            appendLine("## HandBoard VR Device Report")
            appendLine("- **App Version:** ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("- **Device:** ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("- **Android:** ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("- **CPU ABIs:** $abis")
            appendLine("- **Back Camera:** ${if (hasCamera) "Yes ($cameraRes)" else "No"}")
            appendLine("- **Hardware Gyroscope:** ${if (hasGyro) "Yes" else "No (Optical Flow mode)"}")
            appendLine("- **Rotation Vector Sensor:** ${if (hasRotVec) "Yes" else "No"}")
            appendLine("- **Battery:** ${thermal.batteryPercent}% (${if (thermal.isCharging) "Charging" else "Discharging"})")
            appendLine("- **Device Temp:** ${String.format("%.1f", thermal.temperatureCelsius)} °C (${thermal.level.label})")
            if (lastFps > 0f) {
                appendLine("- **Measured FPS:** ${String.format("%.1f", lastFps)} fps")
            }
            appendLine("- **Tracking Mode:** ${HandBoardApp.instance.prefs.trackingMode.name}")
            appendLine("- **Display Mode:** ${HandBoardApp.instance.prefs.displayMode.name}")
        }
    }
}
