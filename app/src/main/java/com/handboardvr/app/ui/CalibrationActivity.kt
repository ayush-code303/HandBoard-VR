package com.handboardvr.app.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.handboardvr.app.HandBoardApp
import kotlin.math.sin

/**
 * Interactive Auto-Align Lens Calibration wizard:
 * Two markers glide smoothly; tap when they merge comfortably in your VR headset,
 * or fine-tune IPD offset and Brown-Conrady barrel distortion manually.
 */
class CalibrationActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var autoPhase = 0f
    private var autoRunning = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = HandBoardApp.instance.prefs

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1120"))
            setPadding(40, 32, 40, 28)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        root.addView(TextView(this).apply {
            text = "Lens & IPD Auto-Calibration"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 24f
        })
        root.addView(TextView(this).apply {
            text = "Put your phone in your VR viewer. Tap \"Lock Alignment\" when the two glowing markers overlap cleanly."
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 20)
        })

        val previewRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f
                setColor(Color.parseColor("#111A2E"))
                setStroke(2, Color.parseColor("#263554"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 180
            ).apply { bottomMargin = 20 }
        }

        val leftDot = makeDot()
        val rightDot = makeDot()
        previewRow.addView(leftDot)
        previewRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(120, 1) })
        previewRow.addView(rightDot)
        root.addView(previewRow)

        val ipdLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            text = "IPD Offset: ${String.format("%.2f", prefs.ipdOffset)}"
        }
        val ipdBar = SeekBar(this).apply {
            max = 100
            progress = ((prefs.ipdOffset + 0.25f) / 0.50f * 100).toInt().coerceIn(0, 100)
            setOnSeekBarChangeListener(simpleSeek { p ->
                autoRunning = false
                prefs.ipdOffset = (p / 100f) * 0.50f - 0.25f
                ipdLabel.text = "IPD Offset: ${String.format("%.2f", prefs.ipdOffset)}"
                leftDot.translationX = prefs.ipdOffset * 280f
                rightDot.translationX = -prefs.ipdOffset * 280f
            })
        }

        val k1Label = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            text = "Barrel Distortion (k1): ${String.format("%.2f", prefs.distortionK1)}"
        }
        val k1Bar = SeekBar(this).apply {
            max = 65
            progress = (prefs.distortionK1 * 100).toInt().coerceIn(0, 65)
            setOnSeekBarChangeListener(simpleSeek { p ->
                prefs.distortionK1 = p / 100f
                k1Label.text = "Barrel Distortion (k1): ${String.format("%.2f", prefs.distortionK1)}"
            })
        }

        root.addView(ipdLabel)
        root.addView(ipdBar)
        root.addView(k1Label)
        root.addView(k1Bar)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 22, 0, 0)
        }
        val lockBtn = Button(this).apply {
            text = "Lock Alignment & Save"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B1120"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                autoRunning = false
                Toast.makeText(this@CalibrationActivity, "Lens profile saved!", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
        val resetBtn = Button(this).apply {
            text = "Reset Defaults"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                prefs.ipdOffset = 0f
                prefs.distortionK1 = 0.22f
                prefs.distortionK2 = 0.06f
                ipdBar.progress = 50
                k1Bar.progress = 22
                Toast.makeText(this@CalibrationActivity, "Reset to defaults", Toast.LENGTH_SHORT).show()
            }
        }
        btnRow.addView(lockBtn)
        btnRow.addView(resetBtn)
        root.addView(btnRow)

        val anim = object : Runnable {
            override fun run() {
                if (autoRunning) {
                    autoPhase += 0.04f
                    val shift = sin(autoPhase.toDouble()).toFloat() * 0.16f
                    leftDot.translationX = shift * 280f
                    rightDot.translationX = -shift * 280f
                    prefs.ipdOffset = shift
                    ipdLabel.text = "IPD Offset (Auto): ${String.format("%.2f", shift)}"
                    ipdBar.progress = ((shift + 0.25f) / 0.50f * 100).toInt().coerceIn(0, 100)
                }
                handler.postDelayed(this, 35L)
            }
        }
        handler.post(anim)

        setContentView(root)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun makeDot(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(42, 42)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#34D399"))
            setStroke(4, Color.WHITE)
        }
    }

    private fun simpleSeek(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) onChange(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
        override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
    }
}
