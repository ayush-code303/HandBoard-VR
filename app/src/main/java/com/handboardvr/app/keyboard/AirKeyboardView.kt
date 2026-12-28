package com.handboardvr.app.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.handboardvr.app.audio.SpatialAudioEngine

/**
 * Floating 3D-styled Air Keyboard overlay with:
 * - Raised keycap animations & oversized key preview popup
 * - Haptic vibration & synthesized mechanical click sound
 * - English QWERTY, Phonetic Bangla/Hindi modes, Symbols, and Voice Typing button
 */
class AirKeyboardView(
    context: Context,
    private val audioEngine: SpatialAudioEngine,
    private val onTextCommit: (String) -> Unit,
    private val onBackspace: () -> Unit,
    private val onEnter: () -> Unit,
    private val onVoiceClick: () -> Unit,
    private val onClose: () -> Unit
) : LinearLayout(context) {

    var phoneticScript: PhoneticEngine.PhoneticScript = PhoneticEngine.PhoneticScript.OFF
    var hapticsEnabled: Boolean = true
    private var wordBuffer = StringBuilder()
    private var shifted = false
    private var symbolsMode = false

    private val previewBanner: TextView
    private val rowsContainer: LinearLayout
    private val modeLabel: TextView

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    init {
        orientation = VERTICAL
        setPadding(18, 14, 18, 16)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 28f
            setColor(Color.argb(235, 11, 17, 32))
            setStroke(2, Color.argb(170, 56, 189, 248))
        }

        // Top bar: key preview + language mode switcher + close
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 0, 8, 10)
        }
        previewBanner = TextView(context).apply {
            text = "Air Keyboard"
            setTextColor(Color.rgb(56, 189, 248))
            textSize = 16f
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        modeLabel = TextView(context).apply {
            text = "EN"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(18, 8, 18, 8)
            background = pillBg(Color.argb(210, 99, 102, 241))
            setOnClickListener {
                phoneticScript = when (phoneticScript) {
                    PhoneticEngine.PhoneticScript.OFF -> PhoneticEngine.PhoneticScript.BANGLA
                    PhoneticEngine.PhoneticScript.BANGLA -> PhoneticEngine.PhoneticScript.HINDI
                    PhoneticEngine.PhoneticScript.HINDI -> PhoneticEngine.PhoneticScript.OFF
                }
                wordBuffer.clear()
                text = when (phoneticScript) {
                    PhoneticEngine.PhoneticScript.OFF -> "EN"
                    PhoneticEngine.PhoneticScript.BANGLA -> "BN Phonetic"
                    PhoneticEngine.PhoneticScript.HINDI -> "HI Phonetic"
                }
                previewBanner.text = "Mode: $text"
            }
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextColor(Color.rgb(248, 113, 113))
            textSize = 18f
            setPadding(22, 6, 12, 6)
            setOnClickListener { onClose() }
        }
        header.addView(previewBanner)
        header.addView(modeLabel)
        header.addView(closeBtn)
        addView(header)

        rowsContainer = LinearLayout(context).apply { orientation = VERTICAL }
        addView(rowsContainer)
        rebuildKeys()
    }

    private fun rebuildKeys() {
        rowsContainer.removeAllViews()
        val rows = if (symbolsMode) {
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
                listOf("ABC", "!", "\"", "'", ":", ";", ",", ".", "⌫")
            )
        } else {
            listOf(
                listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
                listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
                listOf("⇧", "z", "x", "c", "v", "b", "n", "m", "⌫")
            )
        }

        for (row in rows) {
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 8
                }
            }
            for (k in row) {
                val label = if (shifted && k.length == 1 && k[0].isLetter()) k.uppercase() else k
                val btn = createKeyButton(label, 1f) { handleKeyPress(label) }
                rowLayout.addView(btn)
            }
            rowsContainer.addView(rowLayout)
        }

        // Bottom control row
        val bottomRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        bottomRow.addView(createKeyButton(if (symbolsMode) "ABC" else "123", 1.2f) {
            symbolsMode = !symbolsMode
            rebuildKeys()
        })
        bottomRow.addView(createKeyButton("🎤 Voice", 1.4f) {
            triggerFeedback("Voice")
            onVoiceClick()
        })
        bottomRow.addView(createKeyButton("Space", 3.6f) {
            handleSpace()
        })
        bottomRow.addView(createKeyButton("↵ Enter", 1.6f) {
            flushPhoneticBuffer()
            triggerFeedback("Enter")
            onEnter()
        })
        rowsContainer.addView(bottomRow)
    }

    private fun createKeyButton(label: String, weight: Float, onClick: () -> Unit): Button {
        return Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 15f
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(4, 16, 4, 16)
            background = keyBg(false)
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
                marginStart = 4
                marginEnd = 4
            }
            setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.background = keyBg(true)
                        v.animate().scaleX(1.12f).scaleY(1.18f).translationY(-8f).setDuration(55).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.background = keyBg(false)
                        v.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(80).start()
                    }
                }
                false
            }
            setOnClickListener { onClick() }
        }
    }

    private fun handleKeyPress(label: String) {
        when (label) {
            "⇧" -> {
                shifted = !shifted
                rebuildKeys()
            }
            "ABC" -> {
                symbolsMode = false
                rebuildKeys()
            }
            "⌫" -> {
                if (wordBuffer.isNotEmpty()) wordBuffer.deleteCharAt(wordBuffer.length - 1)
                triggerFeedback("⌫")
                onBackspace()
            }
            else -> {
                triggerFeedback(label)
                if (phoneticScript == PhoneticEngine.PhoneticScript.OFF) {
                    onTextCommit(label)
                } else {
                    wordBuffer.append(label)
                    val preview = PhoneticEngine.transliterate(wordBuffer.toString(), phoneticScript)
                    previewBanner.text = "${wordBuffer}  →  $preview"
                }
                if (shifted) {
                    shifted = false
                    rebuildKeys()
                }
            }
        }
    }

    private fun handleSpace() {
        flushPhoneticBuffer()
        triggerFeedback("Space")
        onTextCommit(" ")
    }

    private fun flushPhoneticBuffer() {
        if (wordBuffer.isNotEmpty()) {
            val out = PhoneticEngine.transliterate(wordBuffer.toString(), phoneticScript)
            onTextCommit(out)
            wordBuffer.clear()
        }
    }

    private fun triggerFeedback(label: String) {
        previewBanner.text = label
        audioEngine.playKeyClick()
        if (hapticsEnabled) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(18)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun keyBg(pressed: Boolean): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 14f
        setColor(if (pressed) Color.rgb(56, 189, 248) else Color.rgb(26, 38, 64))
        setStroke(1, if (pressed) Color.WHITE else Color.argb(120, 148, 163, 184))
    }

    private fun pillBg(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 999f
        setColor(color)
    }
}
