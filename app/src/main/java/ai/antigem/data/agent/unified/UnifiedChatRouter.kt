package ai.antigem.data.agent.unified

import android.content.Context
import android.util.Log
import ai.antigem.data.agent.opencode.OpenCodeChatBackend
import ai.antigem.data.agent.opencode.OpenCodeTranscript
import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.domain.model.McpServerState
import ai.antigem.domain.model.MessageRole
import ai.antigem.myraa.FreeAiApiManager
import ai.antigem.myraa.FreeAiApiRules
import ai.antigem.myraa.ProviderToggleManager
import ai.antigem.myraa.ProviderToggleRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Unified Chat Update #3: Automatic Fallback Router & Common Session Orchestrator.
 *
 * - Default policy: Route every command to Google AI (Antigravity) first.
 * - On Google Antigravity token limit, credit exhaustion, HTTP 429, or HTTP 403 (synchronous OR
 *   async stream error), never halt: automatically switch inside the SAME chat session to a free
 *   Tool-Calling OpenRouter model (or OpenCode when OpenRouter has no key / fails) carrying all
 *   prior chat context via [UnifiedMessageAdapter] and synced MCPs via [UnifiedMcpPluginLayer].
 * - Emits a short Toast message when provider switching occurs.
 */
object UnifiedChatRouter {
    private const val TAG = "UnifiedChatRouter"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    data class PendingTurnContext(
        val conversationId: String,
        val userPrompt: String,
        val workspacePath: String,
        val historyBeforeTurn: List<ChatMessage>,
        val routeMode: UnifiedRouteMode,
        val startedAtMs: Long = System.currentTimeMillis(),
        @Volatile var fallbackAttempted: Boolean = false
    )

    private val activeTurns = ConcurrentHashMap<String, PendingTurnContext>()
    private val suppressedErrorIds = ConcurrentHashMap.newKeySet<String>()

    private val _isFailoverRunning = MutableStateFlow(false)
    val isFailoverRunning: StateFlow<Boolean> = _isFailoverRunning.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    /** Records an outgoing user turn so sync or async AGY errors know exact context to fail over with. */
    fun registerOutgoingTurn(
        conversationId: String,
        userPrompt: String,
        workspacePath: String,
        historyBeforeTurn: List<ChatMessage>,
        routeMode: UnifiedRouteMode
    ) {
        if (conversationId.isBlank()) return
        activeTurns[conversationId] = PendingTurnContext(
            conversationId = conversationId,
            userPrompt = userPrompt,
            workspacePath = workspacePath,
            historyBeforeTurn = historyBeforeTurn,
            routeMode = routeMode
        )
    }

    fun isErrorMessageSuppressed(messageId: String): Boolean = messageId in suppressedErrorIds

    /** Inspects an AGY stream message or send error and triggers auto-failover if needed. */
    fun inspectAgyMessagesForAutoFailover(
        context: Context,
        conversation: Conversation?,
        messages: List<ChatMessage>,
        openCodeBackend: OpenCodeChatBackend,
        liveMcpStates: List<McpServerState>,
        onBackupDone: () -> Unit = {}
    ) {
        val conv = conversation ?: return
        if (!UnifiedChatStore.autoFallbackEnabled.value) return
        val pending = activeTurns[conv.id] ?: return
        if (pending.routeMode != UnifiedRouteMode.AUTO_GOOGLE_FIRST || pending.fallbackAttempted) return

        // Inspect newest finalized assistant message emitted after turn started
        val errorMsg = messages.lastOrNull {
            it.role == MessageRole.ASSISTANT && !it.isStreaming && it.createdAt >= pending.startedAtMs - 3_000L
        } ?: return

        val extracted = extractErrorDetails(errorMsg.content) ?: return
        if (!FallbackErrorClassifier.isQuotaTokenOrAuthLimit(extracted.first, extracted.second)) return

        // Mark attempted immediately to guarantee zero failover loops on the same turn.
        pending.fallbackAttempted = true
        suppressedErrorIds.add(errorMsg.id)
        UnifiedChatStore.removeMessage(conv.id, errorMsg.id)

        executeAutomaticFailover(
            context = context,
            conv = conv,
            pending = pending,
            triggerReason = extracted.first.take(90),
            openCodeBackend = openCodeBackend,
            liveMcpStates = liveMcpStates,
            onBackupDone = onBackupDone
        )
    }

    /** Direct manual execution when user switches provider inside the common chat to OpenRouter. */
    fun executeOpenRouterTurnInSession(
        context: Context,
        conversation: Conversation,
        userPrompt: String,
        historyBeforeTurn: List<ChatMessage>,
        liveMcpStates: List<McpServerState>,
        isBackupFallback: Boolean = false,
        onDone: () -> Unit = {}
    ) {
        val app = context.applicationContext
        if (!ProviderToggleManager.isEnabled(app, ProviderToggleRules.ID_OPENROUTER)) {
            _toastEvents.tryEmit("OpenRouter अभी बंद (OFF) है — Settings → AI Providers में ON करें।")
            onDone()
            return
        }
        val key = UnifiedChatStore.resolveOpenRouterApiKey(app)
        if (key.isBlank()) {
            _toastEvents.tryEmit("OpenRouter API कुंजी नहीं मिली — Settings → Unified / OpenRouter में कुंजी जोड़ें।")
            onDone()
            return
        }

        // Persist the user's message inside the shared timeline right away.
        persistUserTurnIfNeeded(conversation.id, userPrompt, historyBeforeTurn)

        scope.launch {
            _isFailoverRunning.value = true
            try {
                val res = OpenRouterToolClient.runToolCallingTurn(
                    context = app,
                    conversationId = conversation.id,
                    history = historyBeforeTurn,
                    userPrompt = userPrompt,
                    workspacePath = conversation.workspaceUri.removePrefix("file://"),
                    apiKey = key,
                    preferredModelId = UnifiedChatStore.preferredOpenRouterModel.value,
                    isBackupFallback = isBackupFallback,
                    liveMcpStates = liveMcpStates,
                    onProgress = { msg ->
                        UnifiedChatStore.upsertMessage(conversation.id, msg, persistNow = !msg.isStreaming)
                    }
                )
                if (res.ok) {
                    UnifiedChatStore.updateRouteState(
                        conversationId = conversation.id,
                        activeProvider = UnifiedProviderId.OPENROUTER,
                        activeModelId = res.finalMessage.modelId
                    )
                    ProviderToggleManager.recordActiveProvider(
                        ProviderToggleRules.ID_OPENROUTER,
                        res.finalMessage.modelId.orEmpty()
                    )
                }
            } finally {
                _isFailoverRunning.value = false
                onDone()
            }
        }
    }

    /** Direct manual execution when user switches provider inside the common chat to FreeAI.com. */
    fun executeFreeAiTurnInSession(
        context: Context,
        conversation: Conversation,
        userPrompt: String,
        historyBeforeTurn: List<ChatMessage>,
        liveMcpStates: List<McpServerState>,
        isBackupFallback: Boolean = false,
        onDone: () -> Unit = {}
    ) {
        val app = context.applicationContext
        if (!ProviderToggleManager.isEnabled(app, ProviderToggleRules.ID_FREEAI)) {
            _toastEvents.tryEmit("FreeAI.com अभी बंद (OFF) है — Settings → AI Providers में ON करें।")
            onDone()
            return
        }
        val token = FreeAiApiManager.readToken(app)
        if (token.isBlank()) {
            _toastEvents.tryEmit("FreeAI.com टोकन नहीं मिला — Settings → FreeAI API में टोकन जोड़ें।")
            onDone()
            return
        }
        val route = FreeAiApiManager.readRoute(app)
        persistUserTurnIfNeeded(conversation.id, userPrompt, historyBeforeTurn)

        scope.launch {
            _isFailoverRunning.value = true
            try {
                val res = OpenRouterToolClient.runToolCallingTurn(
                    context = app,
                    conversationId = conversation.id,
                    history = historyBeforeTurn,
                    userPrompt = userPrompt,
                    workspacePath = conversation.workspaceUri.removePrefix("file://"),
                    apiKey = token,
                    preferredModelId = route,
                    isBackupFallback = isBackupFallback,
                    liveMcpStates = liveMcpStates,
                    endpointUrl = FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT,
                    targetProvider = UnifiedProviderId.FREEAI,
                    explicitCandidateModels = listOf(route),
                    onProgress = { msg ->
                        UnifiedChatStore.upsertMessage(conversation.id, msg, persistNow = !msg.isStreaming)
                    }
                )
                if (res.ok) {
                    UnifiedChatStore.updateRouteState(
                        conversationId = conversation.id,
                        activeProvider = UnifiedProviderId.FREEAI,
                        activeModelId = res.finalMessage.modelId
                    )
                    ProviderToggleManager.recordActiveProvider(
                        ProviderToggleRules.ID_FREEAI,
                        res.finalMessage.modelId.orEmpty()
                    )
                }
            } finally {
                _isFailoverRunning.value = false
                onDone()
            }
        }
    }

    /** Runs the first enabled & usable fallback provider in strict order: OpenRouter → FreeAI.com → OpenCode. */
    fun executeBackupChainTurn(
        context: Context,
        conversation: Conversation,
        userPrompt: String,
        historyBeforeTurn: List<ChatMessage>,
        openCodeBackend: OpenCodeChatBackend,
        liveMcpStates: List<McpServerState>,
        reasonLabel: String = "Antigravity बंद (OFF) है",
        failedProvider: String = ProviderToggleRules.ID_ANTIGRAVITY,
        onDone: () -> Unit = {}
    ) {
        val pending = PendingTurnContext(
            conversationId = conversation.id,
            userPrompt = userPrompt,
            workspacePath = conversation.workspaceUri,
            historyBeforeTurn = historyBeforeTurn,
            routeMode = UnifiedRouteMode.AUTO_GOOGLE_FIRST,
            fallbackAttempted = true
        )
        persistUserTurnIfNeeded(conversation.id, userPrompt, historyBeforeTurn)
        executeAutomaticFailover(
            context = context,
            conv = conversation,
            pending = pending,
            triggerReason = reasonLabel,
            openCodeBackend = openCodeBackend,
            liveMcpStates = liveMcpStates,
            failedProvider = failedProvider,
            onBackupDone = onDone
        )
    }

    private fun persistUserTurnIfNeeded(
        conversationId: String,
        userPrompt: String,
        historyBeforeTurn: List<ChatMessage>
    ) {
        val cleanDisplay = UnifiedMessageAdapter.stripInternalMarkers(userPrompt).ifBlank { userPrompt.trim() }
        val userMsgId = "u_${UUID.randomUUID()}"
        val now = System.currentTimeMillis()
        if (historyBeforeTurn.none {
                it.role == MessageRole.USER &&
                    UnifiedMessageAdapter.stripInternalMarkers(it.content) == cleanDisplay &&
                    (now - it.createdAt) < 5_000L
            }
        ) {
            UnifiedChatStore.upsertMessage(
                conversationId,
                ChatMessage(
                    id = userMsgId,
                    conversationId = conversationId,
                    role = MessageRole.USER,
                    content = cleanDisplay,
                    sentContent = userPrompt.takeIf { it != cleanDisplay },
                    createdAt = now - 1
                )
            )
        }
    }

    private fun executeAutomaticFailover(
        context: Context,
        conv: Conversation,
        pending: PendingTurnContext,
        triggerReason: String,
        openCodeBackend: OpenCodeChatBackend,
        liveMcpStates: List<McpServerState>,
        failedProvider: String = ProviderToggleRules.ID_ANTIGRAVITY,
        onBackupDone: () -> Unit
    ) {
        val app = context.applicationContext
        val toggles = ProviderToggleManager.snapshot(app)
        val chain = ProviderToggleRules.buildFailoverChainAfter(failedProvider, toggles)
        if (chain.isEmpty()) {
            _toastEvents.tryEmit(ProviderToggleRules.ALL_DISABLED_MESSAGE_HI)
            onBackupDone()
            return
        }

        val orKey = UnifiedChatStore.resolveOpenRouterApiKey(app)
        val freeAiToken = FreeAiApiManager.readToken(app)
        val freeAiRoute = FreeAiApiManager.readRoute(app)
        val openCodeOnline = !openCodeBackend.state.value.isBlocking

        scope.launch {
            _isFailoverRunning.value = true
            try {
                for (providerId in chain) {
                    when (providerId) {
                        ProviderToggleRules.ID_OPENROUTER -> {
                            if (orKey.isBlank()) continue
                            _toastEvents.tryEmit("⚡ $triggerReason → 🔄 OpenRouter (Backup) पर स्विच!")
                            val res = OpenRouterToolClient.runToolCallingTurn(
                                context = app,
                                conversationId = conv.id,
                                history = pending.historyBeforeTurn,
                                userPrompt = pending.userPrompt,
                                workspacePath = pending.workspacePath.removePrefix("file://"),
                                apiKey = orKey,
                                preferredModelId = UnifiedChatStore.preferredOpenRouterModel.value,
                                isBackupFallback = true,
                                liveMcpStates = liveMcpStates,
                                onProgress = { msg ->
                                    UnifiedChatStore.upsertMessage(conv.id, msg, persistNow = !msg.isStreaming)
                                }
                            )
                            if (res.ok) {
                                UnifiedChatStore.updateRouteState(
                                    conversationId = conv.id,
                                    activeProvider = UnifiedProviderId.OPENROUTER,
                                    activeModelId = res.finalMessage.modelId
                                )
                                ProviderToggleManager.recordActiveProvider(
                                    ProviderToggleRules.ID_OPENROUTER,
                                    res.finalMessage.modelId.orEmpty()
                                )
                                return@launch
                            }
                            Log.w(TAG, "OpenRouter backup failed (${res.errorMessage}); trying next enabled provider.")
                        }

                        ProviderToggleRules.ID_FREEAI -> {
                            if (freeAiToken.isBlank()) continue
                            _toastEvents.tryEmit("⚡ $triggerReason → ✨ FreeAI.com (Backup) पर स्विच!")
                            val res = OpenRouterToolClient.runToolCallingTurn(
                                context = app,
                                conversationId = conv.id,
                                history = pending.historyBeforeTurn,
                                userPrompt = pending.userPrompt,
                                workspacePath = pending.workspacePath.removePrefix("file://"),
                                apiKey = freeAiToken,
                                preferredModelId = freeAiRoute,
                                isBackupFallback = true,
                                liveMcpStates = liveMcpStates,
                                endpointUrl = FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT,
                                targetProvider = UnifiedProviderId.FREEAI,
                                explicitCandidateModels = listOf(freeAiRoute),
                                onProgress = { msg ->
                                    UnifiedChatStore.upsertMessage(conv.id, msg, persistNow = !msg.isStreaming)
                                }
                            )
                            if (res.ok) {
                                UnifiedChatStore.updateRouteState(
                                    conversationId = conv.id,
                                    activeProvider = UnifiedProviderId.FREEAI,
                                    activeModelId = res.finalMessage.modelId
                                )
                                ProviderToggleManager.recordActiveProvider(
                                    ProviderToggleRules.ID_FREEAI,
                                    res.finalMessage.modelId.orEmpty()
                                )
                                return@launch
                            }
                            Log.w(TAG, "FreeAI.com backup failed (${res.errorMessage}); trying next enabled provider.")
                        }

                        ProviderToggleRules.ID_OPENCODE -> {
                            if (!openCodeOnline) continue
                            _toastEvents.tryEmit("⚡ $triggerReason → 🛠️ OpenCode (Backup) पर स्विच!")
                            val ok = runOpenCodeInSessionSync(
                                context = app,
                                openCodeBackend = openCodeBackend,
                                sourceConv = conv,
                                historyBeforeTurn = pending.historyBeforeTurn,
                                userPrompt = pending.userPrompt,
                                liveMcpStates = liveMcpStates,
                                isBackupFallback = true
                            )
                            if (ok) {
                                ProviderToggleManager.recordActiveProvider(ProviderToggleRules.ID_OPENCODE)
                                return@launch
                            }
                            Log.w(TAG, "OpenCode backup failed; no further backup left in chain.")
                        }
                    }
                }
                val names = chain.joinToString(" / ") { ProviderToggleRules.displayName(it) }
                _toastEvents.tryEmit("⚡ $triggerReason — चालू बैकअप ($names) के लिए API कुंजी/सर्वर जाँचें।")
            } finally {
                _isFailoverRunning.value = false
                onBackupDone()
            }
        }
    }

    /** Runs a manual or backup OpenCode turn inside the CURRENT unified conversation (`conv.id`) via OpenCodeBridgeClient. */
    fun executeOpenCodeTurnInSession(
        context: Context,
        conversation: Conversation,
        userPrompt: String,
        historyBeforeTurn: List<ChatMessage>,
        openCodeBackend: OpenCodeChatBackend,
        liveMcpStates: List<McpServerState>,
        isBackupFallback: Boolean = false,
        onDone: () -> Unit = {}
    ) {
        val app = context.applicationContext
        if (!ProviderToggleManager.isEnabled(app, ProviderToggleRules.ID_OPENCODE)) {
            _toastEvents.tryEmit("OpenCode अभी बंद (OFF) है — Settings → AI Providers में ON करें।")
            onDone()
            return
        }
        persistUserTurnIfNeeded(conversation.id, userPrompt, historyBeforeTurn)
        scope.launch {
            _isFailoverRunning.value = true
            try {
                val ok = runOpenCodeInSessionSync(
                    context = app,
                    openCodeBackend = openCodeBackend,
                    sourceConv = conversation,
                    historyBeforeTurn = historyBeforeTurn,
                    userPrompt = userPrompt,
                    liveMcpStates = liveMcpStates,
                    isBackupFallback = isBackupFallback
                )
                if (ok) {
                    ProviderToggleManager.recordActiveProvider(ProviderToggleRules.ID_OPENCODE)
                }
            } finally {
                _isFailoverRunning.value = false
                onDone()
            }
        }
    }

    private suspend fun runOpenCodeInSessionSync(
        context: Context,
        openCodeBackend: OpenCodeChatBackend,
        sourceConv: Conversation,
        historyBeforeTurn: List<ChatMessage>,
        userPrompt: String,
        liveMcpStates: List<McpServerState>,
        isBackupFallback: Boolean
    ): Boolean {
        if (openCodeBackend.state.value.isBlocking) return false
        val client = openCodeBackend.client
        runCatching { UnifiedMcpPluginLayer.syncCommonMcpToOpenCode(context, client, liveMcpStates) }

        val badge = UnifiedBadgeResolver.badgeForProvider(UnifiedProviderId.OPENCODE, isBackup = isBackupFallback)
        val streamPlaceholderId = "oc_${UUID.randomUUID()}"
        val startedMs = System.currentTimeMillis()
        val chosenModel = openCodeBackend.selectedModelId.value.ifBlank { openCodeBackend.resolvedDefaultModel() }

        UnifiedChatStore.upsertMessage(
            sourceConv.id,
            ChatMessage(
                id = streamPlaceholderId,
                conversationId = sourceConv.id,
                role = MessageRole.ASSISTANT,
                content = "",
                isStreaming = true,
                modelId = chosenModel,
                providerId = UnifiedProviderId.OPENCODE.id,
                providerBadge = badge,
                isBackupFallback = isBackupFallback,
                createdAt = startedMs
            ),
            persistNow = false
        )

        var sessionId = UnifiedChatStore.getRecord(sourceConv.id)?.linkedOpenCodeSessionId.orEmpty()
        if (sessionId.isBlank()) {
            val newId = "ocu_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val wsPath = sourceConv.workspaceUri.removePrefix("file://").trim()
            val body = buildJsonObject {
                put("id", JsonPrimitive(newId))
                if (wsPath.isNotBlank()) {
                    put("location", buildJsonObject { put("directory", JsonPrimitive(wsPath)) })
                }
                if (chosenModel.contains('/')) {
                    put(
                        "model",
                        buildJsonObject {
                            put("providerID", JsonPrimitive(chosenModel.substringBefore('/')))
                            put("modelID", JsonPrimitive(chosenModel.substringAfter('/')))
                        }
                    )
                }
            }
            val createdRes = client.post("/session", body)
            if (createdRes.isFailure) {
                UnifiedChatStore.removeMessage(sourceConv.id, streamPlaceholderId)
                return false
            }
            sessionId = newId
            UnifiedChatStore.updateRouteState(
                conversationId = sourceConv.id,
                activeProvider = UnifiedProviderId.OPENCODE,
                activeModelId = chosenModel,
                linkedOpenCodeSessionId = sessionId
            )
        }

        val handoffPrompt = UnifiedMessageAdapter.toProviderHandoffPrompt(
            targetProvider = UnifiedProviderId.OPENCODE,
            history = historyBeforeTurn,
            pendingUserPrompt = userPrompt,
            workspacePath = sourceConv.workspaceUri,
            isFailoverContinuation = isBackupFallback
        )
        val promptRes = client.post(
            "/session/$sessionId/prompt",
            buildJsonObject {
                put("id", JsonPrimitive("msg_${UUID.randomUUID().toString().take(12)}"))
                put("text", JsonPrimitive(handoffPrompt))
            }
        )
        if (promptRes.isFailure) {
            UnifiedChatStore.removeMessage(sourceConv.id, streamPlaceholderId)
            return false
        }

        val transcript = OpenCodeTranscript().apply { reset(sessionId) }
        val maxWaitAt = System.currentTimeMillis() + 90_000L
        var lastAssistant: ChatMessage? = null
        while (System.currentTimeMillis() < maxWaitAt) {
            delay(900L)
            val msgRes = client.get("/session/$sessionId/message?limit=30&order=desc").getOrNull() ?: continue
            val items = msgRes.obj().a("data").orEmpty().mapNotNull { it.obj() }
            if (items.isEmpty()) continue
            val newestRole = items.firstOrNull()?.str("role")
            val completedAt = items.firstOrNull()?.o("time")?.get("completed")
            val stillRunning = newestRole != "assistant" || completedAt == null
            transcript.loadHistory(items, active = stillRunning)
            val parsed = transcript.toChatMessages(sourceConv.id)
            val newestAssistant = parsed.lastOrNull { it.role == MessageRole.ASSISTANT }
            if (newestAssistant != null) {
                lastAssistant = newestAssistant.copy(
                    id = streamPlaceholderId,
                    conversationId = sourceConv.id,
                    isStreaming = stillRunning,
                    providerId = UnifiedProviderId.OPENCODE.id,
                    providerBadge = badge,
                    isBackupFallback = isBackupFallback,
                    createdAt = startedMs
                )
                UnifiedChatStore.upsertMessage(sourceConv.id, lastAssistant, persistNow = !stillRunning)
            }
            if (!stillRunning && newestAssistant != null) {
                UnifiedChatStore.updateRouteState(
                    conversationId = sourceConv.id,
                    activeProvider = UnifiedProviderId.OPENCODE,
                    activeModelId = lastAssistant?.modelId ?: chosenModel
                )
                return true
            }
        }
        lastAssistant?.let {
            UnifiedChatStore.upsertMessage(sourceConv.id, it.copy(isStreaming = false), persistNow = true)
            return true
        }
        return false
    }

    private fun extractErrorDetails(content: String): Pair<String, Int?>? {
        if (!content.contains("<!-- error")) return null
        val jsonStr = Regex("<!--\\s*error\\s*-->\\s*([\\s\\S]*?)\\s*<!--\\s*/error\\s*-->")
            .find(content)?.groupValues?.get(1)?.trim() ?: return content to null
        return runCatching {
            val obj = JSONObject(jsonStr)
            val msg = listOf(
                obj.optString("shortError"),
                obj.optString("userMessage"),
                obj.optString("fullError"),
                obj.optString("title")
            ).filter { it.isNotBlank() }.joinToString(" | ")
            val code = if (obj.has("errorCode")) obj.optInt("errorCode") else null
            msg to code
        }.getOrNull() ?: (content to null)
    }
}
