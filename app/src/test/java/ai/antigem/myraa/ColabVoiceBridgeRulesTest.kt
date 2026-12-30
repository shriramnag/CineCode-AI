package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM JUnit4 tests for [ColabVoiceBridgeRules] (zero Android or `org.json` dependency). */
class ColabVoiceBridgeRulesTest {

    @Test
    fun httpsUrlValidationAcceptsTunnelUrlsAndRejectsUnsafeInputs() {
        assertTrue(ColabVoiceBridgeRules.isValidHttpsUrl("https://abc123.gradio.live"))
        assertTrue(ColabVoiceBridgeRules.isValidHttpsUrl("https://voice-demo.trycloudflare.com/"))
        assertTrue(ColabVoiceBridgeRules.isValidHttpsUrlOrBlank(""))
        assertTrue(ColabVoiceBridgeRules.isValidHttpsUrlOrBlank("   "))

        assertFalse(ColabVoiceBridgeRules.isValidHttpsUrl(""))
        assertFalse(ColabVoiceBridgeRules.isValidHttpsUrl("http://abc123.gradio.live"))
        assertFalse(ColabVoiceBridgeRules.isValidHttpsUrl("javascript:alert(1)"))
        assertFalse(ColabVoiceBridgeRules.isValidHttpsUrl("https://user:pass@abc123.gradio.live"))
        assertFalse(ColabVoiceBridgeRules.isValidHttpsUrl("https://localhost:7860"))
        assertFalse(ColabVoiceBridgeRules.isValidHttpsUrl("https://abc 123.gradio.live"))
    }

    @Test
    fun normalizeBaseUrlTrimsSpacesAndTrailingSlashes() {
        assertEquals(
            "https://demo.gradio.live",
            ColabVoiceBridgeRules.normalizeBaseUrl("  https://demo.gradio.live/// ")
        )
    }

    @Test
    fun extractScriptTitleReadsFirstMarkdownHeading() {
        val script = "कुछ भूमिका\n# शिव तांडव कथा\nयहाँ से कहानी शुरू होती है।"
        assertEquals("शिव तांडव कथा", ColabVoiceBridgeRules.extractScriptTitle(script))
        assertNull(ColabVoiceBridgeRules.extractScriptTitle("बिना शीर्षक वाली सीधी स्क्रिप्ट।"))
    }

    @Test
    fun sanitizeOutputFileNameHandlesFallbackHeadingAndTraversal() {
        assertEquals(
            "Shiv_AI_human_realistic.mp3",
            ColabVoiceBridgeRules.sanitizeOutputFileName(null, "बिना हेडिंग", "Shiv AI human realistic", "mp3")
        )
        assertEquals(
            "मेरी_कहानी.wav",
            ColabVoiceBridgeRules.sanitizeOutputFileName(null, "# मेरी कहानी\nनमस्ते", "fallback", "wav")
        )
        val cleaned = ColabVoiceBridgeRules.sanitizeOutputFileName("../../evil:name*.mp3", "", "fallback", "mp3")
        assertFalse(cleaned.contains(".."))
        assertFalse(cleaned.contains("/"))
        assertFalse(cleaned.contains(":"))
        assertFalse(cleaned.contains("*"))
        assertTrue(cleaned.endsWith(".mp3"))
    }

    @Test
    fun cleanScriptForColabStripsTimestampsMarkdownAndPreservesHindi() {
        val raw = """
            # **महादेव की कथा**
            [00:00] नमस्ते दोस्तों! *आज हम* `एक खास` कहानी सुनेंगे।
            (01:25) - यह [गंभीर] हिस्सा है — ध्यान से सुनें।
            ```python
            print("ignore")
            ```
        """.trimIndent()
        val cleaned = ColabVoiceBridgeRules.cleanScriptForColab(raw)
        assertFalse(cleaned.contains("[00:00]"))
        assertFalse(cleaned.contains("(01:25)"))
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("```"))
        assertFalse(cleaned.contains("print("))
        assertTrue(cleaned.contains("महादेव की कथा"))
        assertTrue(cleaned.contains("नमस्ते दोस्तों!"))
        assertTrue(cleaned.contains("ध्यान से सुनें।"))
    }

    @Test
    fun buildGradioPayloadJsonEscapesSpecialCharacters() {
        val payload = ColabVoiceBridgeRules.buildGradioPayloadJson(
            cleanedScript = "पहली \"लाइन\"\nदूसरी \\ लाइन",
            voiceProfile = "Shiv AI human realistic",
            outputFileName = "Shiv_AI_human_realistic.mp3",
            speed = 1.0
        )
        assertTrue(payload.contains("\"script\":\"पहली \\\"लाइन\\\"\\nदूसरी \\\\ लाइन\""))
        assertTrue(payload.contains("\"voice_profile\":\"Shiv AI human realistic\""))
        assertTrue(payload.contains("\"output_filename\":\"Shiv_AI_human_realistic.mp3\""))
        assertTrue(payload.contains("\"language\":\"hi\""))
        assertTrue(payload.contains("\"speed\":1.00"))
    }

    @Test
    fun extractMediaRefsFromResponseFindsAbsoluteAndRelativeFiles() {
        val body = """data: [{"path":"/tmp/gradio/out.mp3"},{"url":"https://x.gradio.live/gradio_api/file=sub.srt"}]"""
        val refs = ColabVoiceBridgeRules.extractMediaRefsFromResponse(body, "https://x.gradio.live/")
        assertTrue(refs.contains("https://x.gradio.live/gradio_api/file=sub.srt"))
        assertTrue(refs.contains("https://x.gradio.live/gradio_api/file=tmp/gradio/out.mp3"))
    }

    @Test
    fun badgeAndShutdownReminderCoverMandatoryRules() {
        assertEquals("OFF", ColabVoiceBridgeRules.formatBadge(false, "https://x.gradio.live"))
        assertEquals("ON · URL बाकी", ColabVoiceBridgeRules.formatBadge(true, ""))
        assertEquals("ON · Ready", ColabVoiceBridgeRules.formatBadge(true, "https://x.gradio.live"))

        val reminder = ColabVoiceBridgeRules.buildShutdownReminderHi()
        assertTrue(reminder.contains("Disconnect and delete runtime"))
        assertTrue(reminder.contains("OFF"))
    }
}
