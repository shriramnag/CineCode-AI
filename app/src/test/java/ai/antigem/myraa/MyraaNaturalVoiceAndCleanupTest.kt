package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MyraaNaturalVoiceAndCleanupTest {

    @Test
    fun devanagariDetectionAndDandaSentenceSplitWorkNaturally() {
        assertTrue(MyraaNaturalVoice.containsDevanagari("नमस्ते श्री राम नाग जी।"))
        assertFalse(MyraaNaturalVoice.containsDevanagari("Hello world."))

        val pieces = MyraaNaturalVoice.splitNaturalHindiSentences(
            "आज रात का वीडियो तैयार है। सभी छह चैनल सुरक्षित हैं! क्या एक्सपोर्ट शुरू करें?",
            maxChunkChars = 35
        )
        assertEquals(3, pieces.size)
        assertTrue(pieces[0].endsWith("।"))
        assertTrue(pieces[1].endsWith("!"))
        assertTrue(pieces[2].endsWith("?"))

        val packed = MyraaNaturalVoice.splitNaturalHindiSentences(
            "आज रात का वीडियो तैयार है। सभी छह चैनल सुरक्षित हैं! क्या एक्सपोर्ट शुरू करें?",
            maxChunkChars = 1200
        )
        assertEquals(1, packed.size)
    }

    @Test
    fun hindiVoiceScoringPrefersNeuralOrHighQualityOverCompact() {
        val neural = MyraaNaturalVoice.scoreHindiVoiceCandidate("hi-in-x-hie-network", "hi-IN", 500, true)
        val localHd = MyraaNaturalVoice.scoreHindiVoiceCandidate("hi-in-x-hie-local", "hi-IN", 400, false)
        val compact = MyraaNaturalVoice.scoreHindiVoiceCandidate("hi-in-compact-espeak", "hi-IN", 200, false)
        val englishUs = MyraaNaturalVoice.scoreHindiVoiceCandidate("en-us-x-sfg-network", "en-US", 500, true)

        assertTrue(neural > localHd)
        assertTrue(localHd > compact)
        assertTrue(englishUs < 0)
    }

    @Test
    fun wavHeaderWrapsPcmBytesValidly() {
        val pcm = ByteArray(480) { 1 }
        val wav = MyraaNaturalVoice.buildWavBytes(pcm, sampleRate = 24_000)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
    }

    @Test
    fun storageCleanupFormatterHandlesAllUnits() {
        assertEquals("512 B", StorageCleanupManager.formatSize(512L))
        assertEquals("10 KB", StorageCleanupManager.formatSize(10L * 1024L))
        assertEquals("2.0 MB", StorageCleanupManager.formatSize(2L * 1024L * 1024L))
        assertEquals("1.00 GB", StorageCleanupManager.formatSize(1024L * 1024L * 1024L))
    }
}
