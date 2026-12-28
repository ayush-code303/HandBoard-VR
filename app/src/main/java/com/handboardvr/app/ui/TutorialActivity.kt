package com.handboardvr.app.ui

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.handboardvr.app.HandBoardApp

class TutorialActivity : AppCompatActivity() {

    private val steps = listOf(
        Triple("01", "Look to Aim", "Turn your head gently. Even without a gyroscope, HandBoard VR tracks room motion through your back camera so windows stay grounded."),
        Triple("02", "Pinch to Click", "Bring your thumb and index finger together until the reticle glows green. Half-visible hands near the screen edge are ignored automatically."),
        Triple("03", "Pinch & Scroll / Grab", "Hold your pinch and move up or down to scroll. Hold the bottom bar under any window to move it or push/pull it between 0.7 m and 30 m."),
        Triple("04", "Pin or Follow", "Toggle World-Locked to leave windows in one spot of your room, or Follow to carry a floating display with you as you move."),
        Triple("05", "Open-Palm Quick Menu", "Show an open palm briefly to summon or hide the spatial app menu. Try BladeFlow with a fist or pinch to slice blocks by the river sunrise!")
    )
    private var stepIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderStep()
    }

    private fun renderStep() {
        val (num, title, body) = steps[stepIndex]
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0B1120"))
            setPadding(48, 48, 48, 48)
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 36, 36, 36)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 28f
                setColor(Color.parseColor("#111A2E"))
                setStroke(2, Color.parseColor("#38BDF8"))
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        card.addView(TextView(this).apply {
            text = "STEP $num OF 0${steps.size}"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 12, 0, 14)
        })
        card.addView(TextView(this).apply {
            text = body
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 16f
            setLineSpacing(8f, 1f)
        })
        root.addView(card)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 0)
        }
        val backBtn = Button(this).apply {
            text = if (stepIndex == 0) "Close" else "Back"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                if (stepIndex == 0) finish() else { stepIndex--; renderStep() }
            }
        }
        val nextBtn = Button(this).apply {
            text = if (stepIndex == steps.lastIndex) "Done — Start VR" else "Next →"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B1120"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                if (stepIndex == steps.lastIndex) {
                    HandBoardApp.instance.prefs.tutorialCompleted = true
                    finish()
                } else {
                    stepIndex++
                    renderStep()
                }
            }
        }
        btnRow.addView(backBtn)
        btnRow.addView(nextBtn)
        root.addView(btnRow)
        setContentView(root)
    }
}
