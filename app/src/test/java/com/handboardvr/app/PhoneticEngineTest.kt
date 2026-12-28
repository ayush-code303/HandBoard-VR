package com.handboardvr.app

import com.handboardvr.app.keyboard.PhoneticEngine
import com.handboardvr.app.keyboard.PhoneticEngine.PhoneticScript
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneticEngineTest {
    @Test
    fun transliteratesCommonBanglaSentence() {
        assertEquals("আমি ভালো আছি", PhoneticEngine.transliterate("ami valo asi", PhoneticScript.BANGLA))
    }

    @Test
    fun transliteratesBanglaGreetingAndPunctuation() {
        assertEquals("ধন্যবাদ, বন্ধু!", PhoneticEngine.transliterate("dhonnobad, bondhu!", PhoneticScript.BANGLA))
    }

    @Test
    fun transliteratesCommonHindiPhrase() {
        assertEquals("नमस्ते दुनिया", PhoneticEngine.transliterate("namaste duniya", PhoneticScript.HINDI))
    }

    @Test
    fun leavesTextUntouchedWhenOff() {
        assertEquals("Hello World", PhoneticEngine.transliterate("Hello World", PhoneticScript.OFF))
    }
}
