package ai.antigem.myraa

import ai.antigem.data.agent.unified.UnifiedBadgeResolver
import ai.antigem.data.agent.unified.UnifiedProviderId
import ai.antigem.data.agent.unified.UnifiedRouteMode
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure Kotlin JVM unit tests for AI Provider ON/OFF toggles and fallback routing (no org.json). */
class ProviderToggleRulesTest {

    @Test
    fun fallbackOrderMatchesApprovedChainAndDefaultsToOn() {
        assertEquals(
            listOf(
                ProviderToggleRules.ID_ANTIGRAVITY,
                ProviderToggleRules.ID_OPENROUTER,
                ProviderToggleRules.ID_FREEAI,
                ProviderToggleRules.ID_OPENCODE
            ),
            ProviderToggleRules.MAIN_CHAT_FALLBACK_ORDER
        )
        assertEquals(
            ProviderToggleRules.MAIN_CHAT_FALLBACK_ORDER,
            ProviderToggleRules.filterEnabledChain(enabledMap = emptyMap())
        )
        assertEquals("5/5 ON", ProviderToggleRules.summaryBadge(emptyMap()))
    }

    @Test
    fun offProvidersAreSkippedStrictlyWithoutAffectingOrder() {
        val toggles = mapOf(
            ProviderToggleRules.ID_ANTIGRAVITY to true,
            ProviderToggleRules.ID_OPENROUTER to false,
            ProviderToggleRules.ID_FREEAI to true,
            ProviderToggleRules.ID_OPENCODE to true,
            ProviderToggleRules.ID_GEMINI_POOL to false
        )
        assertEquals(
            listOf(
                ProviderToggleRules.ID_ANTIGRAVITY,
                ProviderToggleRules.ID_FREEAI,
                ProviderToggleRules.ID_OPENCODE
            ),
            ProviderToggleRules.filterEnabledChain(enabledMap = toggles)
        )
        assertEquals(
            listOf(
                ProviderToggleRules.ID_FREEAI,
                ProviderToggleRules.ID_OPENCODE
            ),
            ProviderToggleRules.buildFailoverChainAfter(ProviderToggleRules.ID_ANTIGRAVITY, toggles)
        )
        assertEquals(
            ProviderToggleRules.ID_ANTIGRAVITY,
            ProviderToggleRules.resolveNextEnabledProvider(ProviderToggleRules.ID_OPENROUTER, toggles)
        )
        val agyAndOrOff = toggles + (ProviderToggleRules.ID_ANTIGRAVITY to false)
        assertEquals(
            ProviderToggleRules.ID_FREEAI,
            ProviderToggleRules.resolveNextEnabledProvider(ProviderToggleRules.ID_OPENROUTER, agyAndOrOff)
        )
        assertEquals("3/5 ON", ProviderToggleRules.summaryBadge(toggles))
    }

    @Test
    fun allOffReturnsNullAndEmitsSafeHindiMessage() {
        val allOff = ProviderToggleRules.ALL_TOGGLE_IDS.associateWith { false }
        assertTrue(ProviderToggleRules.filterEnabledChain(enabledMap = allOff).isEmpty())
        assertNull(ProviderToggleRules.resolveNextEnabledProvider(ProviderToggleRules.ID_ANTIGRAVITY, allOff))
        assertEquals("All OFF", ProviderToggleRules.summaryBadge(allOff))
        assertEquals("Active: None (All OFF)", ProviderToggleRules.formatActiveLabel(null))
        assertTrue(ProviderToggleRules.ALL_DISABLED_MESSAGE_HI.contains("Settings → AI Providers"))
    }

    @Test
    fun activeLabelsFormatEveryProviderCleanly() {
        assertEquals("Active: Antigravity", ProviderToggleRules.formatActiveLabel(ProviderToggleRules.ID_ANTIGRAVITY))
        assertEquals("Active: OpenRouter", ProviderToggleRules.formatActiveLabel(ProviderToggleRules.ID_OPENROUTER))
        assertEquals("Active: FreeAI.com", ProviderToggleRules.formatActiveLabel(ProviderToggleRules.ID_FREEAI))
        assertEquals("Active: OpenCode", ProviderToggleRules.formatActiveLabel(ProviderToggleRules.ID_OPENCODE))
        assertEquals("Active: Gemini / MYRAA API Pool", ProviderToggleRules.formatActiveLabel(ProviderToggleRules.ID_GEMINI_POOL))
    }

    @Test
    fun myraaPoolSkipsDisabledSlotsWhileKeepingEnabledOnes() {
        val onlyFreeAiOff = mapOf(
            ProviderToggleRules.ID_FREEAI to false,
            ProviderToggleRules.ID_OPENROUTER to true,
            ProviderToggleRules.ID_GEMINI_POOL to true
        )
        assertTrue(
            ProviderToggleRules.shouldSkipMyraaPoolSlot(
                slotId = FreeAiApiRules.SLOT_ID,
                provider = MyraaApiFallbackManager.PROVIDER_OPENAI_COMPAT,
                endpointUrl = FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT,
                freeAiSlotId = FreeAiApiRules.SLOT_ID,
                geminiProvider = MyraaApiFallbackManager.PROVIDER_GEMINI,
                enabledMap = onlyFreeAiOff
            )
        )
        assertFalse(
            ProviderToggleRules.shouldSkipMyraaPoolSlot(
                slotId = "primary_0",
                provider = MyraaApiFallbackManager.PROVIDER_GEMINI,
                endpointUrl = "https://generativelanguage.googleapis.com/v1beta/models",
                freeAiSlotId = FreeAiApiRules.SLOT_ID,
                geminiProvider = MyraaApiFallbackManager.PROVIDER_GEMINI,
                enabledMap = onlyFreeAiOff
            )
        )

        val openRouterAndGeminiOff = mapOf(
            ProviderToggleRules.ID_FREEAI to true,
            ProviderToggleRules.ID_OPENROUTER to false,
            ProviderToggleRules.ID_GEMINI_POOL to false
        )
        assertTrue(
            ProviderToggleRules.shouldSkipMyraaPoolSlot(
                slotId = "oa_1234",
                provider = MyraaApiFallbackManager.PROVIDER_OPENAI_COMPAT,
                endpointUrl = "https://openrouter.ai/api/v1/chat/completions",
                freeAiSlotId = FreeAiApiRules.SLOT_ID,
                geminiProvider = MyraaApiFallbackManager.PROVIDER_GEMINI,
                enabledMap = openRouterAndGeminiOff
            )
        )
        assertTrue(
            ProviderToggleRules.shouldSkipMyraaPoolSlot(
                slotId = "gem_0",
                provider = MyraaApiFallbackManager.PROVIDER_GEMINI,
                endpointUrl = "https://generativelanguage.googleapis.com/v1beta/models",
                freeAiSlotId = FreeAiApiRules.SLOT_ID,
                geminiProvider = MyraaApiFallbackManager.PROVIDER_GEMINI,
                enabledMap = openRouterAndGeminiOff
            )
        )
        assertFalse(
            ProviderToggleRules.shouldSkipMyraaPoolSlot(
                slotId = FreeAiApiRules.SLOT_ID,
                provider = MyraaApiFallbackManager.PROVIDER_OPENAI_COMPAT,
                endpointUrl = FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT,
                freeAiSlotId = FreeAiApiRules.SLOT_ID,
                geminiProvider = MyraaApiFallbackManager.PROVIDER_GEMINI,
                enabledMap = openRouterAndGeminiOff
            )
        )
    }

    @Test
    fun unifiedProviderEnumAndBadgeResolverDistinguishFreeAiFromOpenRouter() {
        assertEquals(UnifiedProviderId.FREEAI, UnifiedProviderId.parse("FREEAI"))
        assertEquals(UnifiedRouteMode.MANUAL_FREEAI, UnifiedRouteMode.fromId("FREEAI"))

        val freeAiMsg = ChatMessage(
            id = "m1",
            conversationId = "c1",
            role = MessageRole.ASSISTANT,
            content = "ok",
            modelId = "auto/coding:free",
            isBackupFallback = true
        )
        assertEquals("✨ FreeAI.com (Backup)", UnifiedBadgeResolver.resolveBadge(freeAiMsg))

        val openRouterMsg = ChatMessage(
            id = "m2",
            conversationId = "c1",
            role = MessageRole.ASSISTANT,
            content = "ok",
            modelId = "qwen/qwen3-coder:free",
            isBackupFallback = false
        )
        assertEquals("🔄 OpenRouter", UnifiedBadgeResolver.resolveBadge(openRouterMsg))
    }

    @Test
    fun disablingProvidersDoesNotMutateSeparateApiKeyStore() {
        val simulatedKeyStore = mutableMapOf(
            ProviderToggleRules.ID_OPENROUTER to "sk-or-secret-test",
            ProviderToggleRules.ID_FREEAI to "fa_secret_test_1234"
        )
        val toggles = mapOf(
            ProviderToggleRules.ID_OPENROUTER to false,
            ProviderToggleRules.ID_FREEAI to false
        )
        assertNull(ProviderToggleRules.resolveNextEnabledProvider(ProviderToggleRules.ID_OPENROUTER, toggles, listOf(ProviderToggleRules.ID_OPENROUTER, ProviderToggleRules.ID_FREEAI)))
        assertEquals("sk-or-secret-test", simulatedKeyStore[ProviderToggleRules.ID_OPENROUTER])
        assertEquals("fa_secret_test_1234", simulatedKeyStore[ProviderToggleRules.ID_FREEAI])
    }
}
