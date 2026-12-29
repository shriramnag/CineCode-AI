package ai.antigem.data.agent.unified

import android.content.Context
import android.util.Log
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.myraa.MyraaApiFallbackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Unified Chat Update #1: Shared Common Local Storage (`unified_chats_v1.json`).
 *
 * Keeps a single conversation history and provider routing state in local app storage so messages
 * written by Google Antigravity, OpenRouter, and OpenCode live inside one unified timeline across
 * switches, failovers, and app restarts.
 */
object UnifiedChatStore {
    private const val TAG = "UnifiedChatStore"
    private const val PREFS_NAME = "cinecode_unified_chat_prefs"
    private const val KEY_AUTO_FALLBACK = "auto_fallback_enabled"
    private const val KEY_COMMON_CHAT_MODE = "common_chat_mode_enabled"
    private const val KEY_OPENROUTER_API_KEY = "unified_openrouter_api_key"
    private const val KEY_PREFERRED_OR_MODEL = "unified_preferred_or_model"
    private const val KEY_GLOBAL_ROUTE_MODE = "unified_global_route_mode"
    private const val STORE_FILE_NAME = "unified_chats_v1.json"
    private const val MAX_MESSAGES_PER_CHAT = 120
    private const val MAX_STORED_CHATS = 40

    @Serializable
    data class UnifiedConversationRecord(
        val conversationId: String,
        val routeModeId: String = UnifiedRouteMode.AUTO_GOOGLE_FIRST.id,
        val activeProviderId: String = UnifiedProviderId.ANTIGRAVITY.id,
        val activeModelId: String = "",
        val linkedOpenCodeSessionId: String? = null,
        val messages: List<ChatMessage> = emptyList(),
        val updatedAtMs: Long = System.currentTimeMillis()
    )

    @Serializable
    private data class UnifiedDiskSnapshot(
        val conversations: Map<String, UnifiedConversationRecord> = emptyMap()
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cache = ConcurrentHashMap<String, UnifiedConversationRecord>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var loadedFromDisk = false

    private val _timelineVersion = MutableStateFlow(0L)
    val timelineVersion: StateFlow<Long> = _timelineVersion.asStateFlow()

    private val _autoFallbackEnabled = MutableStateFlow(true)
    val autoFallbackEnabled: StateFlow<Boolean> = _autoFallbackEnabled.asStateFlow()

    private val _commonChatModeEnabled = MutableStateFlow(true)
    val commonChatModeEnabled: StateFlow<Boolean> = _commonChatModeEnabled.asStateFlow()

    private val _activeRouteMode = MutableStateFlow(UnifiedRouteMode.AUTO_GOOGLE_FIRST)
    val activeRouteMode: StateFlow<UnifiedRouteMode> = _activeRouteMode.asStateFlow()

    private val _preferredOpenRouterModel = MutableStateFlow("")
    val preferredOpenRouterModel: StateFlow<String> = _preferredOpenRouterModel.asStateFlow()

    private val _hasOpenRouterKey = MutableStateFlow(false)
    val hasOpenRouterKey: StateFlow<Boolean> = _hasOpenRouterKey.asStateFlow()

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _autoFallbackEnabled.value = prefs.getBoolean(KEY_AUTO_FALLBACK, true)
        _commonChatModeEnabled.value = prefs.getBoolean(KEY_COMMON_CHAT_MODE, true)
        _activeRouteMode.value = UnifiedRouteMode.fromId(prefs.getString(KEY_GLOBAL_ROUTE_MODE, UnifiedRouteMode.AUTO_GOOGLE_FIRST.id))
        _preferredOpenRouterModel.value = prefs.getString(KEY_PREFERRED_OR_MODEL, "").orEmpty()
        _hasOpenRouterKey.value = resolveOpenRouterApiKey(app).isNotBlank()

        if (!loadedFromDisk) {
            synchronized(this) {
                if (!loadedFromDisk) {
                    loadFromDiskInternal(app)
                    loadedFromDisk = true
                }
            }
        }
    }

    fun setAutoFallbackEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_FALLBACK, enabled).apply()
        _autoFallbackEnabled.value = enabled
    }

    fun setCommonChatModeEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_COMMON_CHAT_MODE, enabled).apply()
        _commonChatModeEnabled.value = enabled
    }

    fun setGlobalRouteMode(context: Context, mode: UnifiedRouteMode) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_GLOBAL_ROUTE_MODE, mode.id).apply()
        _activeRouteMode.value = mode
    }

    fun setOpenRouterApiKey(context: Context, apiKey: String): Boolean {
        val clean = apiKey.trim()
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().apply {
                if (clean.isBlank()) remove(KEY_OPENROUTER_API_KEY)
                else putString(KEY_OPENROUTER_API_KEY, clean)
            }.apply()
        if (clean.length >= 10) {
            runCatching {
                MyraaApiFallbackManager.addOpenAiCompatEndpoint(
                    context = app,
                    label = "OpenRouter (Unified Backup)",
                    endpointUrl = "https://openrouter.ai/api/v1/chat/completions",
                    apiKey = clean,
                    model = preferredOpenRouterModel.value.ifBlank { OpenRouterFreeModelCatalog.DEFAULT_FREE_TOOL_MODELS.first() }
                )
            }
        }
        _hasOpenRouterKey.value = resolveOpenRouterApiKey(app).isNotBlank()
        return _hasOpenRouterKey.value
    }

    fun setPreferredOpenRouterModel(context: Context, modelId: String) {
        val clean = modelId.trim()
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_PREFERRED_OR_MODEL, clean).apply()
        _preferredOpenRouterModel.value = clean
    }

    /**
     * Resolves an OpenRouter API key automatically from:
     * 1) Dedicated Unified Chat key
     * 2) Existing MYRAA API Fallback Pool (`openrouter.ai` slot)
     * 3) Saved OpenCode / bridge custom_providers.json on local storage if present
     */
    fun resolveOpenRouterApiKey(context: Context = appContext ?: error("UnifiedChatStore not initialized")): String {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val direct = prefs.getString(KEY_OPENROUTER_API_KEY, "").orEmpty().trim()
        if (direct.isNotBlank()) return direct

        val fromMyraa = runCatching {
            MyraaApiFallbackManager.loadCustomSlots(app)
                .firstOrNull {
                    it.endpointUrl.contains("openrouter.ai", ignoreCase = true) && it.apiKey.isNotBlank()
                }?.apiKey.orEmpty().trim()
        }.getOrDefault("")
        if (fromMyraa.isNotBlank()) return fromMyraa

        return discoverBridgeOpenRouterKey(app)
    }

    private fun discoverBridgeOpenRouterKey(context: Context): String {
        val candidates = listOfNotNull(
            File(context.filesDir, "home/.local/share/opencode/auth.json"),
            File(context.filesDir, "home/.config/opencode/custom_providers.json"),
            File(context.filesDir, "home/.antigem/opencode/custom_providers.json"),
            File(context.filesDir, "opencode/custom_providers.json")
        )
        for (file in candidates) {
            if (!file.exists() || !file.canRead()) continue
            runCatching {
                val raw = file.readText()
                val obj = JSONObject(raw)
                obj.optJSONObject("openrouter")?.optString("key")?.takeIf { it.isNotBlank() }?.let { return it }
                val arr = obj.optJSONArray("providers")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optJSONObject(i) ?: continue
                        val url = p.optString("base_url")
                        val key = p.optString("api_key").trim()
                        if (url.contains("openrouter.ai", ignoreCase = true) && key.isNotBlank() && key != "none") {
                            return key
                        }
                    }
                }
            }
        }
        return ""
    }

    fun getRecord(conversationId: String): UnifiedConversationRecord? {
        ensureLoaded()
        return cache[conversationId]
    }

    fun updateRouteState(
        conversationId: String,
        routeMode: UnifiedRouteMode? = null,
        activeProvider: UnifiedProviderId? = null,
        activeModelId: String? = null,
        linkedOpenCodeSessionId: String? = null
    ) {
        if (conversationId.isBlank()) return
        ensureLoaded()
        val prev = cache[conversationId] ?: UnifiedConversationRecord(conversationId)
        val next = prev.copy(
            routeModeId = routeMode?.id ?: prev.routeModeId,
            activeProviderId = activeProvider?.id ?: prev.activeProviderId,
            activeModelId = activeModelId ?: prev.activeModelId,
            linkedOpenCodeSessionId = linkedOpenCodeSessionId ?: prev.linkedOpenCodeSessionId,
            updatedAtMs = System.currentTimeMillis()
        )
        cache[conversationId] = next
        _timelineVersion.value++
        schedulePersist()
    }

    /** Upserts a message authored in the unified common chat timeline (keeps streaming & complete updates smooth). */
    fun upsertMessage(conversationId: String, message: ChatMessage, persistNow: Boolean = true) {
        if (conversationId.isBlank()) return
        ensureLoaded()
        val prev = cache[conversationId] ?: UnifiedConversationRecord(conversationId)
        val mutable = prev.messages.toMutableList()
        val idx = mutable.indexOfFirst { it.id == message.id }
        val normalized = if (message.conversationId == conversationId) message else message.copy(conversationId = conversationId)
        if (idx >= 0) {
            mutable[idx] = normalized
        } else {
            mutable.add(normalized)
        }
        val trimmed = mutable.sortedBy { it.createdAt }.takeLast(MAX_MESSAGES_PER_CHAT)
        cache[conversationId] = prev.copy(
            messages = trimmed,
            activeProviderId = normalized.providerId ?: prev.activeProviderId,
            activeModelId = normalized.modelId ?: prev.activeModelId,
            updatedAtMs = System.currentTimeMillis()
        )
        _timelineVersion.value++
        if (persistNow && !normalized.isStreaming) {
            schedulePersist()
        }
    }

    /** Removes a failed primary error card (e.g. AGY quota 429) once backup execution seamlessly replaces it. */
    fun removeMessage(conversationId: String, messageId: String) {
        if (conversationId.isBlank() || messageId.isBlank()) return
        ensureLoaded()
        val prev = cache[conversationId] ?: return
        val filtered = prev.messages.filterNot { it.id == messageId }
        if (filtered.size != prev.messages.size) {
            cache[conversationId] = prev.copy(messages = filtered, updatedAtMs = System.currentTimeMillis())
            _timelineVersion.value++
            schedulePersist()
        }
    }

    /**
     * Returns true when [stored] is a stale optimistic/ghost copy of the confirmed backend [USER] turn [confirmed]
     * (for example, AGY inserted an intermediate step so `user_<conv>_24` shifted to `user_<conv>_25`).
     */
    internal fun isSameOptimisticUserDuplicate(
        stored: ChatMessage,
        confirmed: ChatMessage,
        defaultProviderId: String
    ): Boolean {
        if (stored.id == confirmed.id) return false
        if (stored.role != MessageRole.USER || confirmed.role != MessageRole.USER) return false
        if (stored.providerId != null && stored.providerId != defaultProviderId) return false
        val sText = stored.content.trim()
        val cText = confirmed.content.trim()
        if (sText.isEmpty() || sText != cText) return false
        if (stored.isOptimistic) return true
        val timeGap = kotlin.math.abs(stored.createdAt - confirmed.createdAt)
        val stepClose = stored.stepIndex != null && confirmed.stepIndex != null &&
            kotlin.math.abs(stored.stepIndex - confirmed.stepIndex) <= 3
        if (stored.checkpointKey == null && confirmed.checkpointKey != null && (stepClose || timeGap <= 60_000L)) {
            return true
        }
        return timeGap <= 20_000L
    }

    /** Removes persisted optimistic ghosts and adjacent shifted duplicate USER messages on disk reload. */
    private fun cleanStoredDuplicates(messages: List<ChatMessage>): List<ChatMessage> {
        if (messages.isEmpty()) return messages
        val cleaned = mutableListOf<ChatMessage>()
        for (raw in messages) {
            if (raw.isOptimistic) continue
            val m = if (raw.isStreaming) raw.copy(isStreaming = false) else raw
            val prev = cleaned.lastOrNull()
            if (prev != null &&
                prev.role == MessageRole.USER &&
                m.role == MessageRole.USER &&
                prev.id != m.id &&
                (prev.providerId == null || prev.providerId == m.providerId || m.providerId == null) &&
                prev.content.trim().isNotEmpty() &&
                prev.content.trim() == m.content.trim() &&
                kotlin.math.abs(m.createdAt - prev.createdAt) <= 20_000L
            ) {
                // Keep the confirmed message (non-null checkpointKey), else replace with newer one.
                if (prev.checkpointKey == null && m.checkpointKey != null) {
                    cleaned[cleaned.lastIndex] = m
                }
                continue
            }
            cleaned.add(m)
        }
        return cleaned
    }

    /** Syncs completed backend messages into the common store so switching away/back preserves complete history. */
    fun mirrorBackendMessages(conversationId: String, agent: AgentKind, backendMessages: List<ChatMessage>) {
        if (conversationId.isBlank() || backendMessages.isEmpty()) return
        ensureLoaded()
        // Never persist local optimistic placeholders; wait for the backend-confirmed step.
        val finished = backendMessages.filter {
            !it.isOptimistic && !it.isStreaming && it.content.isNotBlank() && !isErrorMarker(it.content)
        }
        if (finished.isEmpty()) return
        val prev = cache[conversationId] ?: UnifiedConversationRecord(conversationId)
        val byId = prev.messages.associateBy { it.id }.toMutableMap()
        val backendIds = backendMessages.mapTo(HashSet()) { it.id }
        var changed = false
        val defaultProvider = UnifiedProviderId.fromAgentKind(agent)

        // Purge any previously-saved optimistic ghost duplicate once the confirmed USER turn arrives.
        val confirmedUsers = finished.filter { it.role == MessageRole.USER }
        if (confirmedUsers.isNotEmpty()) {
            val staleIds = byId.values.filter { s ->
                s.id !in backendIds && confirmedUsers.any { b -> isSameOptimisticUserDuplicate(s, b, defaultProvider.id) }
            }.map { it.id }
            for (sid in staleIds) {
                byId.remove(sid)
                changed = true
            }
        }

        for (m in finished) {
            val tagged = if (m.role == MessageRole.ASSISTANT && m.providerBadge.isNullOrBlank()) {
                m.copy(
                    providerId = m.providerId ?: defaultProvider.id,
                    providerBadge = UnifiedBadgeResolver.resolveBadge(m, agent)
                )
            } else m
            val cur = byId[tagged.id]
            if (cur == null || cur.content != tagged.content || cur.toolCalls != tagged.toolCalls || cur.checkpointKey != tagged.checkpointKey) {
                byId[tagged.id] = tagged
                changed = true
            }
        }
        if (changed) {
            cache[conversationId] = prev.copy(
                messages = byId.values.sortedBy { it.createdAt }.takeLast(MAX_MESSAGES_PER_CHAT),
                updatedAtMs = System.currentTimeMillis()
            )
            schedulePersist()
        }
    }

    /**
     * Merges native backend messages with cross-provider messages stored in `UnifiedChatStore`
     * into one ordered common timeline so all AI replies sit inside one unified chat feed.
     */
    fun mergeTimeline(
        conversationId: String?,
        agent: AgentKind?,
        backendMessages: List<ChatMessage>,
        suppressedErrorMessageIds: Set<String> = emptySet()
    ): List<ChatMessage> {
        if (conversationId.isNullOrBlank()) return backendMessages
        ensureLoaded()
        return mergeTimelineWithStored(
            stored = cache[conversationId]?.messages.orEmpty(),
            agent = agent,
            backendMessages = backendMessages,
            suppressedErrorMessageIds = suppressedErrorMessageIds
        )
    }

    /** Pure JVM-testable timeline merge that hides stale optimistic duplicates without touching real turns. */
    internal fun mergeTimelineWithStored(
        stored: List<ChatMessage>,
        agent: AgentKind?,
        backendMessages: List<ChatMessage>,
        suppressedErrorMessageIds: Set<String> = emptySet()
    ): List<ChatMessage> {
        val defaultProvider = UnifiedProviderId.fromAgentKind(agent)
        val backendIds = backendMessages.mapTo(HashSet()) { it.id }
        val backendUsers = backendMessages.filter { it.role == MessageRole.USER && !it.isOptimistic }
        val merged = LinkedHashMap<String, ChatMessage>(backendMessages.size + stored.size)

        for (m in stored) {
            if (m.id in suppressedErrorMessageIds) continue
            if (m.isOptimistic && m.id !in backendIds) continue
            if (m.role == MessageRole.USER && m.id !in backendIds &&
                backendUsers.any { b -> isSameOptimisticUserDuplicate(m, b, defaultProvider.id) }
            ) {
                continue
            }
            merged[m.id] = m
        }
        for (m in backendMessages) {
            if (m.id in suppressedErrorMessageIds) continue
            val existing = merged[m.id]
            // Prefer live unified entry if it came from a non-primary provider or is currently streaming
            if (existing != null && (existing.providerId == UnifiedProviderId.OPENROUTER.id || existing.providerId == UnifiedProviderId.FREEAI.id) && existing.isStreaming) {
                continue
            }
            val normalized = if (m.role == MessageRole.ASSISTANT && m.providerBadge.isNullOrBlank()) {
                m.copy(
                    providerId = m.providerId ?: defaultProvider.id,
                    providerBadge = UnifiedBadgeResolver.resolveBadge(m, agent ?: AgentKind.AGY)
                )
            } else m
            merged[m.id] = normalized
        }

        return merged.values.sortedWith(compareBy<ChatMessage> { it.createdAt }.thenBy {
            if (it.role == MessageRole.USER) 0 else 1
        })
    }

    fun deleteConversation(conversationId: String) {
        if (cache.remove(conversationId) != null) {
            _timelineVersion.value++
            schedulePersist()
        }
    }

    /** Pure JVM-testable serializer/deserializer helpers. */
    fun encodeRecordList(records: List<UnifiedConversationRecord>): String {
        val map = records.associateBy { it.conversationId }
        return json.encodeToString(UnifiedDiskSnapshot(map))
    }

    fun decodeRecordList(raw: String): List<UnifiedConversationRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<UnifiedDiskSnapshot>(raw).conversations.values.toList()
        }.getOrDefault(emptyList())
    }

    private fun isErrorMarker(content: String): Boolean =
        content.contains("<!-- error -->") || content.contains("<!-- error:")

    private fun ensureLoaded() {
        val ctx = appContext ?: return
        if (!loadedFromDisk) {
            synchronized(this) {
                if (!loadedFromDisk) {
                    loadFromDiskInternal(ctx)
                    loadedFromDisk = true
                }
            }
        }
    }

    private fun loadFromDiskInternal(context: Context) {
        val file = File(context.filesDir, STORE_FILE_NAME)
        if (!file.exists()) return
        runCatching {
            val raw = file.readText()
            val records = decodeRecordList(raw)
            for (r in records) {
                // Never leave stale isStreaming=true flags or ghost optimistic user duplicates after cold restart.
                val cleanMsgs = cleanStoredDuplicates(r.messages)
                cache[r.conversationId] = r.copy(messages = cleanMsgs)
            }
        }.onFailure {
            Log.w(TAG, "Failed to load unified chat store: ${it.message}")
        }
    }

    private fun schedulePersist() {
        val ctx = appContext ?: return
        ioScope.launch {
            runCatching {
                val sorted = cache.values.sortedByDescending { it.updatedAtMs }.take(MAX_STORED_CHATS)
                val encoded = encodeRecordList(sorted)
                val target = File(ctx.filesDir, STORE_FILE_NAME)
                val tmp = File(ctx.filesDir, "$STORE_FILE_NAME.tmp")
                tmp.writeText(encoded)
                if (!tmp.renameTo(target)) {
                    target.writeText(encoded)
                    tmp.delete()
                }
            }.onFailure {
                Log.w(TAG, "Failed to persist unified chat store: ${it.message}")
            }
        }
    }
}
