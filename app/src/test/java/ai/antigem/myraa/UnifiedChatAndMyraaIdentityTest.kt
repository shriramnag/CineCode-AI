package ai.antigem.myraa

import ai.antigem.data.agent.unified.FallbackErrorClassifier
import ai.antigem.data.agent.unified.OpenRouterFreeModelCatalog
import ai.antigem.data.agent.unified.UnifiedBadgeResolver
import ai.antigem.data.agent.unified.UnifiedChatStore
import ai.antigem.data.agent.unified.UnifiedMcpPluginLayer
import ai.antigem.data.agent.unified.UnifiedMessageAdapter
import ai.antigem.data.agent.unified.UnifiedProviderId
import ai.antigem.data.agent.unified.UnifiedRouteMode
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedChatAndMyraaIdentityTest {

    // ---- PART A: MYRAA Immutable 5-Year Creator/Owner Lock & Boss Identity ----

    @Test
    fun immutableIdentityHeaderContainsFiveYearsCreatorAndDefaultBoss() {
        val header = MyraaMemoryStore.buildImmutableIdentityHeader()
        assertTrue(header.contains("Shri Ram Nag"))
        assertTrue(header.contains("Shriram Nag"))
        assertTrue(header.contains("5 years"))
        assertTrue(header.contains("Shri Ram Nag Boss"))
        assertFalse(header.contains("TECH"))
    }

    @Test
    fun customUserNameRejectsTechAndPreservesCustomNamesSafely() {
        assertNull(MyraaMemoryStore.sanitizeBossNameInput("TECH"))
        assertNull(MyraaMemoryStore.sanitizeBossNameInput("take"))
        assertNull(MyraaMemoryStore.sanitizeBossNameInput("टेक"))
        assertNull(MyraaMemoryStore.sanitizeBossNameInput("   "))

        assertEquals("Arjun Ji", MyraaMemoryStore.sanitizeBossNameInput("  Arjun   Ji "))
        val customHeader = MyraaMemoryStore.buildImmutableIdentityHeader("Arjun Ji")
        assertTrue(customHeader.contains("Arjun Ji"))
        assertTrue(customHeader.contains("Shri Ram Nag"))
        assertTrue(customHeader.contains("5 years"))
    }

    @Test
    fun scrubTechAndBlockCreatorContradictionWorks() {
        val scrubbed = MyraaMemoryStore.scrubForbiddenTechReferences("Hi TECH! Let me check TECH's project.")
        assertFalse(scrubbed.contains("TECH"))
        assertTrue(scrubbed.contains("Shri Ram Nag Boss"))

        assertTrue(MyraaMemoryStore.isLockedMemoryKey("core_creator_shriram_nag"))
        assertTrue(MyraaMemoryStore.isLockedMemoryKey("core_owner_5years"))
        assertTrue(MyraaMemoryStore.isLockedMemoryKey("core_boss_default"))

        assertTrue(MyraaMemoryStore.isCreatorContradiction("Rahul created MYRAA in 2026"))
        assertTrue(MyraaMemoryStore.isCreatorContradiction("Someone else owns CineCode-AI"))
        assertFalse(MyraaMemoryStore.isCreatorContradiction("Shri Ram Nag built MYRAA in 5 years"))
        assertFalse(MyraaMemoryStore.isCreatorContradiction("User prefers dark mode for videos"))
    }

    // ---- PART B: Unified Chat, MCP Layer, Fallback Router & Per-Message Badges ----

    @Test
    fun fallbackClassifierTriggersOnlyOnQuotaCreditToken429And403() {
        assertTrue(FallbackErrorClassifier.isQuotaTokenOrAuthLimit("HTTP 429 Too Many Requests"))
        assertTrue(FallbackErrorClassifier.isQuotaTokenOrAuthLimit("Forbidden", errorCode = 403))
        assertTrue(FallbackErrorClassifier.isQuotaTokenOrAuthLimit("RESOURCE_EXHAUSTED: credit exhausted"))
        assertTrue(FallbackErrorClassifier.isQuotaTokenOrAuthLimit("maximum context length / token limit reached"))
        assertTrue(FallbackErrorClassifier.isQuotaTokenOrAuthLimit("Your quota limit exceeded for today"))

        assertFalse(FallbackErrorClassifier.isQuotaTokenOrAuthLimit("Request cancelled by user"))
        assertFalse(FallbackErrorClassifier.isQuotaTokenOrAuthLimit("Syntax error in Main.kt"))
        assertFalse(FallbackErrorClassifier.isQuotaTokenOrAuthLimit(""))
    }

    @Test
    fun openRouterFreeModelParserSelectsZeroCostToolCallingModelsOnly() {
        val payload = """
            {
              "data": [
                {
                  "id": "paid/gpt-4o",
                  "name": "GPT-4o Paid",
                  "context_length": 128000,
                  "pricing": {"prompt": "0.000005", "completion": "0.000015"},
                  "supported_parameters": ["tools", "tool_choice"]
                },
                {
                  "id": "free/no-tools:free",
                  "name": "No Tools Free",
                  "context_length": 32768,
                  "pricing": {"prompt": "0", "completion": "0"},
                  "supported_parameters": ["temperature", "max_tokens"]
                },
                {
                  "id": "qwen/qwen3-coder:free",
                  "name": "Qwen3 Coder Free",
                  "context_length": 262144,
                  "pricing": {"prompt": "0", "completion": "0"},
                  "supported_parameters": ["tools", "tool_choice", "temperature"]
                },
                {
                  "id": "openrouter/free",
                  "name": "OpenRouter Free Auto",
                  "context_length": 65536,
                  "pricing": {"prompt": "0", "completion": "0"},
                  "supported_parameters": ["temperature"]
                }
              ]
            }
        """.trimIndent()

        val parsed = OpenRouterFreeModelCatalog.parseFreeToolCallingModels(payload)
        val ids = parsed.map { it.id }
        assertTrue("qwen/qwen3-coder:free" in ids)
        assertTrue("openrouter/free" in ids)
        assertFalse("paid/gpt-4o" in ids)
        assertFalse("free/no-tools:free" in ids)
        assertEquals("qwen/qwen3-coder:free", ids.first())
    }

    @Test
    fun messageFormatAdapterPreservesSharedCodeContextAcrossProviders() {
        val history = listOf(
            ChatMessage(
                id = "m1",
                conversationId = "c1",
                role = MessageRole.USER,
                content = "Add retry helper in Network.kt",
                createdAt = 100L
            ),
            ChatMessage(
                id = "m2",
                conversationId = "c1",
                role = MessageRole.ASSISTANT,
                content = "Updated Network.kt with exponential backoff.\n<!-- tool_call:t1 -->",
                toolCalls = listOf(
                    ToolCall(
                        id = "t1",
                        name = "edit_file",
                        toolType = ToolType.EDIT_FILE,
                        command = "edit_file Network.kt",
                        status = "SUCCESS",
                        output = "Replaced 12 lines",
                        filePath = "/proj/Network.kt"
                    )
                ),
                modelId = "gemini-2.5-pro",
                providerId = UnifiedProviderId.ANTIGRAVITY.id,
                providerBadge = "⚡ Antigravity",
                createdAt = 200L
            )
        )

        val openAiTurns = UnifiedMessageAdapter.toOpenRouterTurns(
            history = history,
            workspacePath = "/proj"
        )
        assertEquals(3, openAiTurns.size)
        assertEquals("system", openAiTurns[0].role)
        assertTrue(openAiTurns[0].content.contains("/proj/Network.kt"))
        assertEquals("user", openAiTurns[1].role)
        assertEquals("assistant", openAiTurns[2].role)
        assertFalse(openAiTurns[2].content.contains("<!-- tool_call"))

        val handoff = UnifiedMessageAdapter.toProviderHandoffPrompt(
            targetProvider = UnifiedProviderId.OPENCODE,
            history = history,
            pendingUserPrompt = "Now write unit tests for it",
            workspacePath = "/proj",
            isFailoverContinuation = true
        )
        assertTrue(handoff.contains("<unified_chat_context target=\"OPENCODE\" failover=\"true\">"))
        assertTrue(handoff.contains("/proj/Network.kt"))
        assertTrue(handoff.contains("Now write unit tests for it"))
    }

    @Test
    fun providerBadgesResolveCorrectlyForPrimaryAndBackupReplies() {
        val agyMsg = ChatMessage(conversationId = "c", role = MessageRole.ASSISTANT, content = "ok")
        assertEquals("⚡ Antigravity", UnifiedBadgeResolver.resolveBadge(agyMsg, AgentKind.AGY))

        val backupOrMsg = ChatMessage(
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "ok",
            providerId = UnifiedProviderId.OPENROUTER.id,
            providerBadge = UnifiedBadgeResolver.badgeForProvider(UnifiedProviderId.OPENROUTER, isBackup = true),
            isBackupFallback = true
        )
        assertEquals("🔄 OpenRouter (Backup)", UnifiedBadgeResolver.resolveBadge(backupOrMsg, AgentKind.AGY))

        val ocMsg = ChatMessage(
            conversationId = "c",
            role = MessageRole.ASSISTANT,
            content = "ok",
            modelId = "opencode/free-coder"
        )
        assertEquals("🛠️ OpenCode", UnifiedBadgeResolver.resolveBadge(ocMsg, AgentKind.OPENCODE))
    }

    @Test
    fun unifiedMcpParserAndStoreRoundTripCleanly() {
        val rawMcp = """
            {
              "mcpServers": {
                "browser_mcp": {
                  "serverUrl": "http://127.0.0.1:19888/browser",
                  "disabled": false
                },
                "disabled_mcp": {
                  "serverUrl": "http://127.0.0.1:19888/other",
                  "disabled": true
                }
              }
            }
        """.trimIndent()

        val specs = UnifiedMcpPluginLayer.parseMcpSpecs(rawMcp)
        assertEquals(2, specs.size)
        assertFalse(specs.first { it.serverName == "browser_mcp" }.disabled)
        assertTrue(specs.first { it.serverName == "disabled_mcp" }.disabled)
        assertEquals("mcp__browser_mcp__open_url", UnifiedMcpPluginLayer.sanitizeToolIdentifier("browser_mcp", "open-url"))

        val rec = UnifiedChatStore.UnifiedConversationRecord(
            conversationId = "conv_1",
            routeModeId = UnifiedRouteMode.AUTO_GOOGLE_FIRST.id,
            activeProviderId = UnifiedProviderId.OPENROUTER.id,
            activeModelId = "qwen/qwen3-coder:free",
            messages = listOf(
                ChatMessage(
                    id = "r1",
                    conversationId = "conv_1",
                    role = MessageRole.ASSISTANT,
                    content = "Done",
                    providerId = UnifiedProviderId.OPENROUTER.id,
                    providerBadge = "🔄 OpenRouter (Backup)",
                    isBackupFallback = true
                )
            )
        )
        val encoded = UnifiedChatStore.encodeRecordList(listOf(rec))
        val decoded = UnifiedChatStore.decodeRecordList(encoded)
        assertEquals(1, decoded.size)
        assertEquals("🔄 OpenRouter (Backup)", decoded.first().messages.first().providerBadge)
    }

    @Test
    fun mergeTimelineDeduplicatesOptimisticUserDuplicateButPreservesDistinctRealTurns() {
        val ghostOptimistic = ChatMessage(
            id = "user_c1_24",
            conversationId = "c1",
            role = MessageRole.USER,
            content = "done",
            stepIndex = 24,
            createdAt = 10_000L,
            checkpointKey = null,
            isOptimistic = false // even legacy ghost saved in unified_chats_v1.json before fix
        )
        val confirmedBackend = ChatMessage(
            id = "user_c1_25",
            conversationId = "c1",
            role = MessageRole.USER,
            content = "done",
            stepIndex = 25,
            createdAt = 10_900L,
            checkpointKey = "client-uuid-1"
        )
        val mergedOnce = UnifiedChatStore.mergeTimelineWithStored(
            stored = listOf(ghostOptimistic),
            agent = AgentKind.AGY,
            backendMessages = listOf(confirmedBackend)
        )
        assertEquals(1, mergedOnce.size)
        assertEquals("user_c1_25", mergedOnce.single().id)

        // Two genuinely separate confirmed backend turns with same text must BOTH be preserved.
        val confirmedSecond = ChatMessage(
            id = "user_c1_27",
            conversationId = "c1",
            role = MessageRole.USER,
            content = "done",
            stepIndex = 27,
            createdAt = 14_000L,
            checkpointKey = "client-uuid-2"
        )
        val mergedTwoReal = UnifiedChatStore.mergeTimelineWithStored(
            stored = listOf(confirmedBackend, confirmedSecond),
            agent = AgentKind.AGY,
            backendMessages = listOf(confirmedBackend, confirmedSecond)
        )
        assertEquals(2, mergedTwoReal.size)

        // Cross-provider OpenRouter user turn with same text must NOT be dropped as an AGY ghost.
        val openRouterTurn = ChatMessage(
            id = "u_or_1",
            conversationId = "c1",
            role = MessageRole.USER,
            content = "done",
            createdAt = 11_000L,
            providerId = UnifiedProviderId.OPENROUTER.id
        )
        val mergedCrossProvider = UnifiedChatStore.mergeTimelineWithStored(
            stored = listOf(openRouterTurn),
            agent = AgentKind.AGY,
            backendMessages = listOf(confirmedBackend)
        )
        assertEquals(2, mergedCrossProvider.size)
    }

    @Test
    fun chatScreenKeepsScaffoldStateCapturesUnderDalvik255Limit() {
        val candidates = listOf(
            java.io.File("app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt"),
            java.io.File("src/main/java/ai/antigem/ui/chat/ChatScreen.kt"),
            java.io.File("../app/src/main/java/ai/antigem/ui/chat/ChatScreen.kt")
        )
        val src = candidates.first { it.exists() }.readText()
        // Prevent unified/bottom-dock states from inflating Scaffold lambda captures past Dalvik 255 arg limit
        assertTrue(src.contains("private fun rememberChatInputLiveExtras("))
        assertTrue(src.contains("private fun ChatApprovalPanelHost("))
        assertTrue(src.contains("private fun isCompactingOnScreen("))
        assertFalse(src.contains("    val unifiedRouteMode by viewModel.unifiedRouteMode.collectAsState()\n    val commonChatMode by viewModel.commonChatMode.collectAsState()\n    val autoFallbackEnabled by viewModel.autoFallbackEnabled.collectAsState()"))
    }
}
