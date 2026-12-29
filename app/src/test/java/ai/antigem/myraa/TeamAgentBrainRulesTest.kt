package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure Kotlin JVM unit tests for all 12 Team Control Room AI agent personas & routing (zero org.json). */
class TeamAgentBrainRulesTest {

    @Test
    fun allTwelveTeamMembersHaveDedicatedPersonasAndOwnerLock() {
        val roster = TeamControlRoomRules.defaultRosterWithSecurity()
        assertEquals(12, roster.size)
        val channel = TeamControlRoomRules.MANAGED_CHANNELS.first()
        for (member in roster) {
            val persona = TeamAgentBrainRules.PERSONAS[member.id]
            assertTrue("Missing persona for ${member.id}", persona != null)
            val prompt = TeamAgentBrainRules.buildSystemPrompt(persona!!, channel)
            assertTrue(prompt.contains("Shriram Nag"))
            assertTrue(prompt.contains(channel.name))
            assertTrue(prompt.contains(persona.displayName))
        }
    }

    @Test
    fun mentionAndKeywordRoutingPickCorrectSpecialist() {
        val roster = TeamControlRoomRules.defaultRosterWithSecurity()
        assertEquals("kabir", TeamAgentBrainRules.resolveTargetAgentId("@kabir SRNDocs topic दो", null, roster))
        assertEquals("anaya", TeamAgentBrainRules.resolveTargetAgentId("@अनाया 60s हुक लिखो", null, roster))
        assertEquals(RakshaSecurityGuard.AGENT_ID, TeamAgentBrainRules.resolveTargetAgentId("@raksha apk चेक करो", null, roster))
        assertEquals("isha", TeamAgentBrainRules.resolveTargetAgentId("video ka thumbnail idea do", null, roster))
        assertEquals("zoya", TeamAgentBrainRules.resolveTargetAgentId("manual", "zoya", roster))
        assertEquals("arjun", TeamAgentBrainRules.resolveTargetAgentId("चलो आज प्लान करते हैं", "auto", roster))
    }

    @Test
    fun liveProviderSelectionStrictlyRespectsOnOffToggles() {
        val allOn = ProviderToggleRules.ALL_TOGGLE_IDS.associateWith { true }
        assertEquals(TeamAgentBrainRules.PROVIDER_FREEAI, TeamAgentBrainRules.selectLiveProvider(allOn, true, true, true))
        assertEquals(TeamAgentBrainRules.PROVIDER_OPENROUTER, TeamAgentBrainRules.selectLiveProvider(allOn, false, true, true))
        assertEquals(TeamAgentBrainRules.PROVIDER_GEMINI_POOL, TeamAgentBrainRules.selectLiveProvider(allOn, false, false, true))

        val freeAiOff = mapOf(
            ProviderToggleRules.ID_FREEAI to false,
            ProviderToggleRules.ID_OPENROUTER to true,
            ProviderToggleRules.ID_GEMINI_POOL to true
        )
        assertEquals(TeamAgentBrainRules.PROVIDER_OPENROUTER, TeamAgentBrainRules.selectLiveProvider(freeAiOff, true, true, true))

        val allOff = ProviderToggleRules.ALL_TOGGLE_IDS.associateWith { false }
        assertNull(TeamAgentBrainRules.selectLiveProvider(allOff, true, true, true))
    }

    @Test
    fun openAiPayloadEscapesQuotesAndDevanagariCleanly() {
        val raw = TeamAgentBrainRules.buildOpenAiPayloadJson(
            model = "auto/chat:free",
            systemPrompt = "तुम \"Kabir\" हो\nRule 1",
            userText = "SRNDocs \"केस\" बताओ",
            recentHistory = listOf(
                TeamChatMessage(1, "you", "Shriram", "👑", "नमस्ते", 1L, isUser = true),
                TeamChatMessage(2, "arjun", "Arjun", "👨‍💼", "तैयार!", 2L, isUser = false)
            )
        )
        assertTrue(raw.contains("\"model\":\"auto/chat:free\""))
        assertTrue(raw.contains("\\\"Kabir\\\""))
        assertTrue(raw.contains("\\\"केस\\\""))
        assertTrue(raw.contains("\"role\":\"assistant\""))
        assertFalse(raw.contains("\n"))
    }
}
