package com.handboardvr.app.ui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.handboardvr.app.HandBoardApp
import com.handboardvr.app.core.DisplayMode
import com.handboardvr.app.core.TrackingMode

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = HandBoardApp.instance.prefs

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1120"))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 40, 36, 40)
        }

        col.addView(TextView(this).apply {
            text = "Settings"
            setTextColor(Color.WHITE)
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 20)
        })

        fun addSwitch(title: String, desc: String, initial: Boolean, onToggle: (Boolean) -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(24, 18, 24, 18)
                background = cardBg()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 12 }
            }
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            })
            textCol.addView(TextView(this).apply {
                text = desc
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
            })
            val sw = Switch(this).apply {
                isChecked = initial
                setOnCheckedChangeListener { _, checked -> onToggle(checked) }
            }
            row.addView(textCol)
            row.addView(sw)
            col.addView(row)
        }

        addSwitch(
            "Stereoscopic VR Mode",
            "Off = Single-screen Handheld Mode (no headset required)",
            prefs.displayMode == DisplayMode.VR_STEREO
        ) { on -> prefs.displayMode = if (on) DisplayMode.VR_STEREO else DisplayMode.HANDHELD_MONO }

        addSwitch(
            "Bare-Hand Tracking",
            "Uses MediaPipe Hand Landmarker strictly on-device",
            prefs.handTrackingEnabled
        ) { prefs.handTrackingEnabled = it }

        addSwitch(
            "Auto-Pause Hand on Controller",
            "Saves battery when a Bluetooth/USB mouse or gamepad connects",
            prefs.pauseHandOnExternalInput
        ) { prefs.pauseHandOnExternalInput = it }

        addSwitch(
            "RCAS-Style Image Sharpening",
            "Crisper passthrough text and room edges",
            prefs.sharpeningEnabled
        ) { prefs.sharpeningEnabled = it }

        addSwitch(
            "9:16 Vertical Recording",
            "Crop saved VR recordings upright for Reels & Shorts",
            prefs.verticalRecording
        ) { prefs.verticalRecording = it }

        addSwitch(
            "Thermal Guardian Protection",
            "Adaptive sensor throttling when warm; auto-pause when critical",
            prefs.thermalProtectionEnabled
        ) { prefs.thermalProtectionEnabled = it }

        addSwitch(
            "Haptic Feedback",
            "Gentle vibration when typing or pinching",
            prefs.hapticsEnabled
        ) { prefs.hapticsEnabled = it }

        addSwitch(
            "Procedural Sound Effects",
            "Synthesized nature ambience, slice FX, and key clicks",
            prefs.soundEffectsEnabled
        ) { prefs.soundEffectsEnabled = it }

        addSwitch(
            "Gaze-Dwell Auto-Click",
            "Look at any 3D VR button to fill the ring and click hands-free",
            prefs.gazeDwellEnabled
        ) { prefs.gazeDwellEnabled = it }

        addSwitch(
            "Volume Key VR Controls",
            "Vol+ clicks hovered VR button • Vol- returns to VR Menu",
            prefs.volumeKeyControlsEnabled
        ) { prefs.volumeKeyControlsEnabled = it }

        // Camera rotation override cycler
        val rotLabel = { v: Int -> if (v < 0) "Auto" else "${v}°" }
        val camRotBtn = Button(this).apply {
            text = "Camera Rotation: ${rotLabel(prefs.cameraRotationOverrideDeg)}  (Tap to Cycle)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = cardBg("#38BDF8")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 8; bottomMargin = 10 }
            setOnClickListener {
                val seq = listOf(-1, 0, 90, 180, 270)
                val next = seq[(seq.indexOf(prefs.cameraRotationOverrideDeg) + 1) % seq.size]
                prefs.cameraRotationOverrideDeg = next
                text = "Camera Rotation: ${rotLabel(next)}  (Tap to Cycle)"
            }
        }
        col.addView(camRotBtn)

        // Headset viewer preset cycler
        val presetBtn = Button(this).apply {
            text = "VR Viewer Preset: ${prefs.viewerPreset}  (Tap to Cycle)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = cardBg("#818CF8")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
            setOnClickListener {
                val all = com.handboardvr.app.core.ViewerPresets.all
                val next = all[(all.indexOfFirst { it.name == prefs.viewerPreset } + 1) % all.size]
                prefs.viewerPreset = next.name
                prefs.ipdOffset = next.ipdOffset
                prefs.distortionK1 = next.distortionK1
                prefs.distortionK2 = next.distortionK2
                text = "VR Viewer Preset: ${next.name}  (Tap to Cycle)"
            }
        }
        col.addView(presetBtn)

        // Tracking mode cycler button
        val modeBtn = Button(this).apply {
            text = "Head Tracking Mode: ${prefs.trackingMode.name}  (Tap to Cycle)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = cardBg("#38BDF8")
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 4; bottomMargin = 16 }
            setOnClickListener {
                val modes = TrackingMode.entries
                val next = modes[(prefs.trackingMode.ordinal + 1) % modes.size]
                prefs.trackingMode = next
                text = "Head Tracking Mode: ${next.name}  (Tap to Cycle)"
            }
        }
        col.addView(modeBtn)

        // Head sensitivity slider
        val sensLabel = TextView(this).apply {
            text = "Head Tracking Sensitivity: ${String.format("%.1fx", prefs.headSensitivity)}"
            setTextColor(Color.WHITE)
            textSize = 14f
        }
        val sensSeek = SeekBar(this).apply {
            max = 22
            progress = ((prefs.headSensitivity - 0.3f) * 10).toInt().coerceIn(0, 22)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        prefs.headSensitivity = 0.3f + p / 10f
                        sensLabel.text = "Head Tracking Sensitivity: ${String.format("%.1fx", prefs.headSensitivity)}"
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        }
        col.addView(sensLabel)
        col.addView(sensSeek)

        val doneBtn = Button(this).apply {
            text = "Done"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B1120"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f
                setColor(Color.parseColor("#38BDF8"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 28 }
            setOnClickListener { finish() }
        }
        col.addView(doneBtn)

        scroll.addView(col)
        setContentView(scroll)
    }

    private fun cardBg(stroke: String = "#263554") = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 20f
        setColor(Color.parseColor("#111A2E"))
        setStroke(2, Color.parseColor(stroke))
    }
}
