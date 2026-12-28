package com.handboardvr.app.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import kotlin.math.abs

enum class ThermalLevel(val label: String, val analysisIntervalMs: Long, val idleSkipFactor: Int) {
    COOL("Cool", 33L, 1),
    WARM("Warm", 55L, 2),
    HOT("Hot", 90L, 3),
    CRITICAL("Critical", 150L, 4)
}

/**
 * Monitors device battery temperature and OS thermal status.
 * Uses smooth analysis-rate throttling rather than changing viewport resolution,
 * so image geometry stays rock-steady while keeping phones cooler.
 */
class ThermalGuardian(private val context: Context) {

    @Volatile
    var temperatureCelsius: Float = 32.0f
        private set

    @Volatile
    var batteryPercent: Int = 100
        private set

    @Volatile
    var isCharging: Boolean = false
        private set

    @Volatile
    var level: ThermalLevel = ThermalLevel.COOL
        private set

    @Volatile
    var shouldPauseVr: Boolean = false
        private set

    private var onLevelChanged: ((ThermalLevel) -> Unit)? = null
    private var started = false
    private var thermalListener: Any? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320)
            temperatureCelsius = tempTenths / 10.0f
            val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (lvl >= 0 && scale > 0) {
                batteryPercent = ((lvl * 100f) / scale).toInt().coerceIn(0, 100)
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            recalculateLevel()
        }
    }

    fun setListener(listener: ((ThermalLevel) -> Unit)?) {
        onLevelChanged = listener
    }

    fun start() {
        if (started) return
        started = true
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val initial = context.registerReceiver(batteryReceiver, filter)
        initial?.let { batteryReceiver.onReceive(context, it) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) {
                val listener = PowerManager.OnThermalStatusChangedListener { status ->
                    val mapped = when {
                        status >= PowerManager.THERMAL_STATUS_CRITICAL -> ThermalLevel.CRITICAL
                        status >= PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.HOT
                        status >= PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.WARM
                        else -> ThermalLevel.COOL
                    }
                    updateLevel(maxLevel(levelFromTemp(temperatureCelsius), mapped))
                }
                pm.addThermalStatusListener(listener)
                thermalListener = listener
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            context.unregisterReceiver(batteryReceiver)
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.removeThermalStatusListener(thermalListener as PowerManager.OnThermalStatusChangedListener)
            thermalListener = null
        }
    }

    private fun levelFromTemp(tempC: Float): ThermalLevel = when {
        tempC >= 46.5f -> ThermalLevel.CRITICAL
        tempC >= 42.5f -> ThermalLevel.HOT
        tempC >= 39.0f -> ThermalLevel.WARM
        else -> ThermalLevel.COOL
    }

    private fun maxLevel(a: ThermalLevel, b: ThermalLevel): ThermalLevel =
        if (a.ordinal >= b.ordinal) a else b

    private fun recalculateLevel() {
        updateLevel(levelFromTemp(temperatureCelsius))
    }

    private fun updateLevel(newLevel: ThermalLevel) {
        val prev = level
        level = newLevel
        shouldPauseVr = newLevel == ThermalLevel.CRITICAL
        if (prev != newLevel) {
            onLevelChanged?.invoke(newLevel)
        }
    }

    fun isHeadStill(deltaYaw: Float, deltaPitch: Float): Boolean =
        abs(deltaYaw) < 0.0012f && abs(deltaPitch) < 0.0012f
}
