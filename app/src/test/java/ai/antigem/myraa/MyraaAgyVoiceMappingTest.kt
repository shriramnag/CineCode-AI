package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure Kotlin JVM tests for Antigravity voice personality mapping, 1x Hindi speed, and normalization. */
class MyraaAgyVoiceMappingTest {

    @Test
    fun allAntigravityVoicesMapToDistinctNaturalGeminiVoices() {
        assertEquals("Zephyr", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Fola"))
        assertEquals("Orus", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Arlo"))
        assertEquals("Aoede", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Cleo"))
        assertEquals("Puck", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Finn"))
        assertEquals("Charon", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Gero"))
        assertEquals("Leda", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Lora"))
        assertEquals("Fenrir", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Neno"))
        assertEquals("Kore", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Olin"))
        assertEquals("Despina", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("Tari"))
        assertEquals("Zephyr", MyraaNaturalVoice.mapAgyVoiceToGeminiVoice("UnknownVoice"))
    }

    @Test
    fun naturalRateFollowsOneXAndCustomAgySpeedsCleanly() {
        assertEquals(MyraaNaturalVoice.DEFAULT_NATURAL_RATE, MyraaNaturalVoice.naturalRateForHindi(1.0, 1.0f, true), 0.001f)
        assertEquals(1.0f, MyraaNaturalVoice.naturalRateForHindi(1.0, 1.0f, false), 0.001f)
        assertEquals(1.25f, MyraaNaturalVoice.naturalRateForHindi(1.25, 1.0f, true), 0.001f)
        assertEquals(1.5f, MyraaNaturalVoice.naturalRateForHindi(1.0, 1.5f, true), 0.001f)
        assertEquals(0.75f, MyraaNaturalVoice.naturalRateForHindi(0.5, 1.0f, false), 0.001f)
    }

    @Test
    fun hindiStatusNumbersAndAcronymsNormalizeCleanlyWithoutRawDigits() {
        val raw = "प्रगति 50% है, 24 में से 12 स्टेप पूरे हो चुके हैं। APK व UI तैयार।"
        val normalized = MyraaHindiNormalizer.normalizeForTts(raw)
        assertFalse(normalized.contains("50%"))
        assertTrue(normalized.contains("पचास") || normalized.contains("प्रतिशत"))
        assertTrue(normalized.contains("ए पी के"))
    }
}
