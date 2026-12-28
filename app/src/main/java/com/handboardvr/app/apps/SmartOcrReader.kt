package com.handboardvr.app.apps

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * On-device English OCR powered by Google ML Kit Text Recognition.
 * Runs locally on-device with zero server calls.
 */
class SmartOcrReader {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    fun recognizeText(bitmap: Bitmap, onResult: (String) -> Unit, onError: (String) -> Unit) {
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val text = visionText.text.trim()
                    if (text.isEmpty()) onResult("No text detected in view.")
                    else onResult(text)
                }
                .addOnFailureListener { e ->
                    onError(e.message ?: "OCR recognition failed")
                }
        } catch (e: Exception) {
            onError(e.message ?: "OCR unavailable")
        }
    }

    fun close() {
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
    }
}
