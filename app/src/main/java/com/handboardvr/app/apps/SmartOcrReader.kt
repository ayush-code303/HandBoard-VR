package com.handboardvr.app.apps

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * On-device OCR powered by Google ML Kit Text Recognition + instant offline phrase/word
 * dictionary translation (English -> Bangla / Hindi / Spanish) with zero server calls!
 */
class SmartOcrReader {

    enum class TargetLang(val label: String) {
        BANGLA("বাংলা (Bangla)"),
        HINDI("हिन्दी (Hindi)"),
        SPANISH("Español (Spanish)")
    }

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val bnDict = mapOf(
        "hello" to "হ্যালো", "world" to "বিশ্ব", "welcome" to "স্বাগতম", "open" to "খুলুন",
        "close" to "বন্ধ করুন", "exit" to "প্রস্থান", "danger" to "বিপদ", "stop" to "থামুন",
        "water" to "পানি", "food" to "খাবার", "book" to "বই", "phone" to "ফোন",
        "light" to "আলো", "time" to "সময়", "good" to "ভালো", "morning" to "সকাল",
        "night" to "রাত", "thank" to "ধন্যবাদ", "you" to "আপনি", "please" to "দয়া করে",
        "help" to "সাহায্য", "home" to "বাড়ি", "settings" to "সেটিংস", "camera" to "ক্যামেরা",
        "read" to "পড়ুন", "save" to "সংরক্ষণ করুন", "video" to "ভিডিও", "music" to "গান",
        "hand" to "হাত", "left" to "বাম", "right" to "ডান", "start" to "শুরু করুন"
    )

    private val hiDict = mapOf(
        "hello" to "नमस्ते", "world" to "दुनिया", "welcome" to "स्वागत है", "open" to "खोलें",
        "close" to "बंद करें", "exit" to "बाहर", "danger" to "खतरा", "stop" to "रुकें",
        "water" to "पानी", "food" to "भोजन", "book" to "किताब", "phone" to "फ़ोन",
        "light" to "रोशनी", "time" to "समय", "good" to "अच्छा", "morning" to "सुबह",
        "night" to "रात", "thank" to "धन्यवाद", "you" to "आप", "please" to "कृपया",
        "help" to "मदद", "home" to "घर", "settings" to "सेटिंग्स", "camera" to "कैमरा",
        "read" to "पढ़ें", "save" to "सहेजें", "video" to "वीडियो", "music" to "संगीत",
        "hand" to "हाथ", "left" to "बाएँ", "right" to "दाएँ", "start" to "शुरू करें"
    )

    private val esDict = mapOf(
        "hello" to "hola", "world" to "mundo", "welcome" to "bienvenido", "open" to "abrir",
        "close" to "cerrar", "exit" to "salir", "danger" to "peligro", "stop" to "alto",
        "water" to "agua", "food" to "comida", "book" to "libro", "phone" to "teléfono",
        "light" to "luz", "time" to "tiempo", "good" to "bueno", "morning" to "mañana",
        "night" to "noche", "thank" to "gracias", "you" to "tú", "please" to "por favor",
        "help" to "ayuda", "home" to "inicio", "settings" to "ajustes", "camera" to "cámara",
        "read" to "leer", "save" to "guardar", "video" to "video", "music" to "música",
        "hand" to "mano", "left" to "izquierda", "right" to "derecha", "start" to "iniciar"
    )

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

    fun translateOffline(englishText: String, target: TargetLang): String {
        val dict = when (target) {
            TargetLang.BANGLA -> bnDict
            TargetLang.HINDI -> hiDict
            TargetLang.SPANISH -> esDict
        }
        return englishText.split(Regex("\\s+")).joinToString(" ") { raw ->
            val key = raw.lowercase().trim { !it.isLetter() }
            dict[key] ?: raw
        }
    }

    fun close() {
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
    }
}
