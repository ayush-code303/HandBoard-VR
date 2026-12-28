package com.handboardvr.app.keyboard

/**
 * Pure Kotlin phonetic transliteration engine supporting:
 * - Romanized Bangla (e.g., "ami valo asi" -> "আমি ভালো আছি")
 * - Romanized Hindi (e.g., "namaste duniya" -> "नमस्ते दुनिया")
 * Runs 100% offline with zero external model dependencies.
 */
object PhoneticEngine {

    enum class PhoneticScript { OFF, BANGLA, HINDI }

    private val banglaPhrases = mapOf(
        "ami" to "আমি",
        "tumi" to "তুমি",
        "apni" to "আপনি",
        "amra" to "আমরা",
        "valo" to "ভালো",
        "bhalo" to "ভালো",
        "asi" to "আছি",
        "achi" to "আছি",
        "acho" to "আছো",
        "achen" to "আছেন",
        "kemon" to "কেমন",
        "dhonnobad" to "ধন্যবাদ",
        "bangla" to "বাংলা",
        "bhasha" to "ভাষা",
        "nomoshkar" to "নমস্কার",
        "assalamualaikum" to "আসসালামু আলাইকুম",
        "salam" to "সালাম",
        "bondhu" to "বন্ধু",
        "shokal" to "সকাল",
        "shuvo" to "শুভ",
        "rat" to "রাত",
        "din" to "দিন",
        "bari" to "বাড়ি",
        "desh" to "দেশ",
        "bangladesh" to "বাংলাদেশ",
        "boi" to "বই",
        "gaan" to "গান",
        "chobi" to "ছবি",
        "kotha" to "কথা",
        "shob" to "সব",
        "ekhon" to "এখন",
        "kobe" to "কবে",
        "kothay" to "কোথায়",
        "kintu" to "কিন্তু",
        "ar" to "আর",
        "ebong" to "এবং",
        "ha" to "হ্যাঁ",
        "haa" to "হ্যাঁ",
        "na" to "না",
        "korun" to "করুন",
        "koro" to "করো",
        "kori" to "করি",
        "dekhun" to "দেখুন",
        "sundor" to "সুন্দর",
        "shundor" to "সুন্দর",
        "oneek" to "অনেক",
        "onek" to "অনেক",
        "khub" to "খুব",
        "bhalobashi" to "ভালোবাসি",
        "valobashi" to "ভালোবাসি"
    )

    private val hindiPhrases = mapOf(
        "namaste" to "नमस्ते",
        "dhanyavad" to "धन्यवाद",
        "shukriya" to "शुक्रिया",
        "duniya" to "दुनिया",
        "aap" to "आप",
        "main" to "मैं",
        "tum" to "तुम",
        "kaise" to "कैसे",
        "ho" to "हो",
        "hain" to "हैं",
        "accha" to "अच्छा",
        "acha" to "अच्छा",
        "theek" to "ठीक",
        "hai" to "है",
        "pyaar" to "प्यार",
        "dost" to "दोस्त",
        "shubh" to "शुभ",
        "subah" to "सुबह",
        "raat" to "रात",
        "bharat" to "भारत",
        "hindi" to "हिन्दी",
        "haan" to "हाँ",
        "nahi" to "नहीं",
        "kyun" to "क्यों",
        "kya" to "क्या",
        "bahut" to "बहुत",
        "sundar" to "सुंदर",
        "स्वागत" to "स्वागत",
        "swagat" to "स्वागत"
    )

    private val banglaConsonants = linkedMapOf(
        "kh" to "খ", "gh" to "ঘ", "ch" to "চ", "jh" to "ঝ",
        "th" to "থ", "dh" to "ধ", "ph" to "ফ", "bh" to "ভ", "sh" to "শ",
        "ng" to "ং",
        "k" to "ক", "g" to "গ", "c" to "চ", "j" to "জ", "t" to "ত",
        "d" to "দ", "n" to "ন", "p" to "প", "f" to "ফ", "b" to "ব",
        "v" to "ভ", "m" to "ম", "z" to "য", "r" to "র", "l" to "ল",
        "s" to "স", "h" to "হ", "y" to "য়", "w" to "ও"
    )

    private val banglaVowels = linkedMapOf(
        "aa" to "আ", "ee" to "ঈ", "oo" to "উ", "oi" to "ঐ", "ou" to "ঔ",
        "a" to "আ", "e" to "এ", "i" to "ই", "o" to "ও", "u" to "উ"
    )

    private val banglaVowelSigns = linkedMapOf(
        "aa" to "া", "ee" to "ী", "oo" to "ু", "oi" to "ৈ", "ou" to "ৌ",
        "a" to "া", "e" to "ে", "i" to "ি", "o" to "ো", "u" to "ু"
    )

    fun transliterate(input: String, script: PhoneticScript): String {
        if (script == PhoneticScript.OFF || input.isEmpty()) return input
        return input.split(" ").joinToString(" ") { token ->
            if (token.isEmpty()) "" else transliterateWord(token, script)
        }
    }

    private fun transliterateWord(word: String, script: PhoneticScript): String {
        val leading = word.takeWhile { !it.isLetter() }
        val trailing = word.takeLastWhile { !it.isLetter() }
        val core = word.substring(leading.length, word.length - trailing.length)
        if (core.isEmpty()) return word
        val lower = core.lowercase()

        return when (script) {
            PhoneticScript.OFF -> word
            PhoneticScript.BANGLA -> {
                val dict = banglaPhrases[lower]
                leading + (dict ?: fallbackBanglaRule(lower)) + trailing
            }
            PhoneticScript.HINDI -> {
                val dict = hindiPhrases[lower]
                leading + (dict ?: core) + trailing
            }
        }
    }

    private fun fallbackBanglaRule(input: String): String {
        val out = StringBuilder()
        var i = 0
        var prevWasConsonant = false
        while (i < input.length) {
            val sub2 = if (i + 2 <= input.length) input.substring(i, i + 2) else ""
            val sub1 = input.substring(i, i + 1)

            val matchedCons = banglaConsonants.keys.firstOrNull { it == sub2 }
                ?: banglaConsonants.keys.firstOrNull { it == sub1 }
            if (matchedCons != null) {
                out.append(banglaConsonants[matchedCons])
                i += matchedCons.length
                prevWasConsonant = true
                continue
            }

            val vowelMap = if (prevWasConsonant) banglaVowelSigns else banglaVowels
            val matchedVowel = vowelMap.keys.firstOrNull { it == sub2 }
                ?: vowelMap.keys.firstOrNull { it == sub1 }
            if (matchedVowel != null) {
                // Skip explicit 'o' kar in simple middle positions for natural Bangla
                if (!(prevWasConsonant && matchedVowel == "o" && i < input.length - 1)) {
                    out.append(vowelMap[matchedVowel])
                }
                i += matchedVowel.length
                prevWasConsonant = false
                continue
            }

            out.append(sub1)
            i++
            prevWasConsonant = false
        }
        return out.toString()
    }
}
