package com.handboardvr.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.handboardvr.app.diagnostics.DeviceDiagnostics

class DiagnosticsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = DeviceDiagnostics.buildReport(this)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1120"))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 40, 36, 40)
        }
        col.addView(TextView(this).apply {
            text = "Device Diagnostics"
            setTextColor(Color.WHITE)
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 16)
        })
        col.addView(TextView(this).apply {
            text = report
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setPadding(24, 24, 24, 24)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20f
                setColor(Color.parseColor("#111A2E"))
                setStroke(2, Color.parseColor("#263554"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        })
        col.addView(Button(this).apply {
            text = "Copy Markdown Report"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B1120"))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("HandBoard VR Diagnostics", report))
                Toast.makeText(this@DiagnosticsActivity, "Diagnostics copied!", Toast.LENGTH_SHORT).show()
            }
        })
        col.addView(Button(this).apply {
            text = "Close"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { finish() }
        })
        scroll.addView(col)
        setContentView(scroll)
    }
}
