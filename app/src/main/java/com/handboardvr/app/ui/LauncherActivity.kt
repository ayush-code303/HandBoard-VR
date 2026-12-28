package com.handboardvr.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.handboardvr.app.BuildConfig
import com.handboardvr.app.HandBoardApp
import com.handboardvr.app.core.AppLanguage
import com.handboardvr.app.core.DisplayMode
import com.handboardvr.app.i18n.AppStrings

/**
 * Primary launch hub styled in Midnight Glass (#0B1120) with cyan/indigo accents.
 */
class LauncherActivity : AppCompatActivity() {

    private var pendingMode: DisplayMode? = null
    private var pendingBladeFlow = false

    private val camPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val camGranted = results[Manifest.permission.CAMERA] == true || hasCameraPermission()
        if (!camGranted) {
            Toast.makeText(
                this,
                "Running in touch/gyro mode without camera passthrough.",
                Toast.LENGTH_LONG
            ).show()
        }
        pendingMode?.let { mode ->
            launchSpatial(mode, pendingBladeFlow)
            pendingMode = null
            pendingBladeFlow = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderHub()
    }

    override fun onResume() {
        super.onResume()
        renderHub()
    }

    private fun renderHub() {
        val prefs = HandBoardApp.instance.prefs
        val s = AppStrings.get(prefs.language)
        val thermal = HandBoardApp.instance.thermalGuardian
        val sm = getSystemService(SENSOR_SERVICE) as SensorManager
        val hasGyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1120"))
            isFillViewport = true
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 48, 44, 48)
        }

        // Header brand bar
        val badge = TextView(this).apply {
            text = "OPEN-SOURCE • v${BuildConfig.VERSION_NAME} • ${Build.SUPPORTED_ABIS.firstOrNull() ?: "ARM"}"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setPadding(22, 8, 22, 8)
            background = pillDrawable("#1A38BDF8", "#5538BDF8")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        col.addView(badge)

        val title = TextView(this).apply {
            text = "HandBoard VR"
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 36f
            setTypeface(null, Typeface.BOLD)
        }
        col.addView(title)

        val subtitle = TextView(this).apply {
            text = "Hand-controlled spatial VR for ordinary Android phones.\nNo controller required. Works with or without a gyroscope."
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 14f
            setPadding(0, 6, 0, 24)
        }
        col.addView(subtitle)

        // Language switcher row (EN / Banglish / বাংলা)
        val langRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }
        val langItems = listOf(
            AppLanguage.ENGLISH to "English",
            AppLanguage.BANGLISH to "Banglish",
            AppLanguage.BANGLA to "বাংলা"
        )
        for ((lang, label) in langItems) {
            val selected = prefs.language == lang
            val chip = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(if (selected) Color.parseColor("#0B1120") else Color.parseColor("#CBD5E1"))
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setPadding(24, 14, 24, 14)
                background = pillDrawable(
                    if (selected) "#38BDF8" else "#152038",
                    if (selected) "#38BDF8" else "#263554"
                )
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 10
                }
                setOnClickListener {
                    prefs.language = lang
                    renderHub()
                }
            }
            langRow.addView(chip)
        }
        col.addView(langRow)

        // Live hardware status card
        val statusCard = cardLayout().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 22 }
        }
        val statusTitle = TextView(this).apply {
            text = "Device Readiness"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 8)
        }
        val trackingLabel = if (hasGyro) "Gyroscope + Fusion Ready" else "Optical Flow (No-Gyro) Ready"
        val camLabel = if (hasCameraPermission()) "Camera Granted" else "Camera Permission Needed"
        val statusBody = TextView(this).apply {
            text = "• Tracking: $trackingLabel\n• Camera: $camLabel\n• Thermal: ${String.format("%.1f", thermal.temperatureCelsius)}°C (${thermal.level.label}) • Battery ${thermal.batteryPercent}%"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setLineSpacing(6f, 1f)
        }
        statusCard.addView(statusTitle)
        statusCard.addView(statusBody)
        col.addView(statusCard)

        // Primary launch buttons
        val enterVrBtn = primaryButton(s.enterVr, "#0284C7", "#6366F1") {
            requestAndLaunch(DisplayMode.VR_STEREO, false)
        }
        col.addView(enterVrBtn)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
        }
        val handheldBtn = outlineButton(s.handheldMode) {
            requestAndLaunch(DisplayMode.HANDHELD_MONO, false)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 10
            }
        }
        val bladeBtn = outlineButton("⚔ ${s.playBladeFlow}", "#34D399") {
            requestAndLaunch(prefs.displayMode, true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 10
            }
        }
        row2.addView(handheldBtn)
        row2.addView(bladeBtn)
        col.addView(row2)

        // Secondary feature tools grid
        val toolsTitle = TextView(this).apply {
            text = "SETUP & TOOLS"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(4, 28, 0, 12)
        }
        col.addView(toolsTitle)

        col.addView(navRow(s.calibration, "Auto-align IPD & lens distortion") {
            startActivity(Intent(this, CalibrationActivity::class.java))
        })
        col.addView(navRow(s.tutorial, "Learn gaze, pinch, scroll, grab & spaces") {
            startActivity(Intent(this, TutorialActivity::class.java))
        })
        col.addView(navRow(s.settings, "Tracking, display, thermal & 9:16 recording") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        col.addView(navRow(s.diagnostics, "Copy phone compatibility report for issues") {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        })

        // Feature summary footer
        val footer = TextView(this).apply {
            text = "Includes Browser • 360°/3D Cinema • Notes • Phonetic Typing • Calculator • Photos • Clock/Pomodoro • Teleprompter • On-Device OCR • BladeFlow • 7 Spaces"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 8)
        }
        col.addView(footer)

        root.addView(col)
        setContentView(root)
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun requestAndLaunch(mode: DisplayMode, bladeFlow: Boolean) {
        if (hasCameraPermission()) {
            launchSpatial(mode, bladeFlow)
        } else {
            pendingMode = mode
            pendingBladeFlow = bladeFlow
            camPermLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    private fun launchSpatial(mode: DisplayMode, bladeFlow: Boolean) {
        HandBoardApp.instance.prefs.displayMode = mode
        startActivity(
            Intent(this, SpatialActivity::class.java).apply {
                putExtra("start_bladeflow", bladeFlow)
            }
        )
    }

    private fun cardLayout(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(28, 22, 28, 22)
        background = pillDrawable("#111A2E", "#263554", 24f)
    }

    private fun primaryButton(label: String, c1: String, c2: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(24, 24, 24, 24)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
            ).apply { cornerRadius = 24f }
            setOnClickListener { onClick() }
        }

    private fun outlineButton(label: String, strokeHex: String = "#38BDF8", onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(16, 22, 16, 22)
            background = pillDrawable("#15223B", strokeHex, 22f)
            setOnClickListener { onClick() }
        }

    private fun navRow(title: String, desc: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 18, 24, 18)
            background = pillDrawable("#111A2E", "#1F2D4A", 20f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(context).apply {
                text = title
                setTextColor(Color.parseColor("#F1F5F9"))
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            })
            textCol.addView(TextView(context).apply {
                text = desc
                setTextColor(Color.parseColor("#64748B"))
                textSize = 12f
            })
            addView(textCol)
            addView(TextView(context).apply {
                text = "›"
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 24f
            })
            setOnClickListener { onClick() }
        }

    private fun pillDrawable(fill: String, stroke: String, radius: Float = 999f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(Color.parseColor(fill))
            setStroke(2, Color.parseColor(stroke))
        }
}
