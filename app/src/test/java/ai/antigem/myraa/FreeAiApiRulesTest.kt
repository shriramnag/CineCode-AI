package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeAiApiRulesTest {

    @Test
    fun routeNormalizationAndEndpointsAreStrict() {
        assertEquals("https://www.freeai.com/api/v1/chat/completions", FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT)
        assertEquals("auto/coding:free", FreeAiApiRules.normalizeRoute("auto/coding:free"))
        assertEquals("auto/chat:free", FreeAiApiRules.normalizeRoute("  auto/chat:free  "))
        assertEquals("auto/reasoning:free", FreeAiApiRules.normalizeRoute("auto/reasoning:free"))
        assertEquals("auto/coding:free", FreeAiApiRules.normalizeRoute("unknown/paid-model"))
    }

    @Test
    fun tokenValidationAndMaskingWorkSafely() {
        assertFalse(FreeAiApiRules.isValidToken(""))
        assertFalse(FreeAiApiRules.isValidToken("short"))
        assertFalse(FreeAiApiRules.isValidToken("bad token with space"))
        assertTrue(FreeAiApiRules.isValidToken("fa_1234567890abcdef"))
        assertEquals("fa_1••••cdef", FreeAiApiRules.maskToken("fa_1234567890abcdef"))
        assertEquals("••••", FreeAiApiRules.maskToken("tiny"))
    }

    @Test
    fun chatPayloadUsesSelectedFreeRoute() {
        val raw = FreeAiApiRules.buildChatPayloadJsonString("auto/chat:free", "Hello \"FreeAI\"")
        assertTrue(raw.contains("\"model\":\"auto/chat:free\""))
        assertTrue(raw.contains("\"role\":\"user\""))
        assertTrue(raw.contains("\"content\":\"Hello \\\"FreeAI\\\"\""))
        assertTrue(raw.contains("\"max_tokens\":32"))
    }
}
