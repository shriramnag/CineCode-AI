package ai.antigem.data.agent.unified

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.util.Locale

/** Unified AI providers participating in CineCode-AI's shared chat architecture. */
enum class UnifiedProviderId(
    val id: String,
    val primaryBadge: String,
    val backupBadge: String,
    val shortName: String
) {
    ANTIGRAVITY(
        id = "ANTIGRAVITY",
        primaryBadge = "⚡ Antigravity",
        backupBadge = "⚡ Antigravity",
        shortName = "Antigravity"
    ),
    OPENROUTER(
        id = "OPENROUTER",
        primaryBadge = "🔄 OpenRouter",
        backupBadge = "🔄 OpenRouter (Backup)",
        shortName = "OpenRouter"
    ),
    FREEAI(
        id = "FREEAI",
        primaryBadge = "✨ FreeAI.com",
        backupBadge = "✨ FreeAI.com (Backup)",
        shortName = "FreeAI.com"
    ),
    OPENCODE(
        id = "OPENCODE",
        primaryBadge = "🛠️ OpenCode",
        backupBadge = "🛠️ OpenCode (Backup)",
        shortName = "OpenCode"
    );

    fun badge(isBackup: Boolean): String = if (isBackup) backupBadge else primaryBadge

    companion object {
        fun fromAgentKind(kind: AgentKind?): UnifiedProviderId = when (kind) {
            AgentKind.OPENCODE -> OPENCODE
            else -> ANTIGRAVITY
        }

        fun parse(raw: String?): UnifiedProviderId? {
            val clean = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.id == clean || it.name == clean }
        }
    }
}

/** Routing policy inside the unified common chat container. */
enum class UnifiedRouteMode(val id: String, val displayLabel: String) {
    AUTO_GOOGLE_FIRST("AUTO", "Auto (⚡ Antigravity → Free Backup)"),
    MANUAL_ANTIGRAVITY("AGY", "⚡ Antigravity"),
    MANUAL_OPENROUTER("OPENROUTER", "🔄 OpenRouter (Free)"),
    MANUAL_FREEAI("FREEAI", "✨ FreeAI.com (Free)"),
    MANUAL_OPENCODE("OPENCODE", "🛠️ OpenCode");

    companion object {
        fun fromId(raw: String?): UnifiedRouteMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: AUTO_GOOGLE_FIRST
    }
}

/** Parsed OpenRouter model entry filtered for free + tool-calling capability. */
data class OpenRouterModelInfo(
    val id: String,
    val name: String,
    val contextLength: Int,
    val isFree: Boolean,
    val supportsTools: Boolean
)

object UnifiedBadgeResolver {

    fun badgeForProvider(
        provider: UnifiedProviderId,
        isBackup: Boolean = false
    ): String = provider.badge(isBackup)

    /** Resolves clean display badge text for any ChatMessage (preserving existing historical messages cleanly). */
    fun resolveBadge(message: ChatMessage, fallbackAgent: AgentKind = AgentKind.AGY): String {
        val explicit = message.providerBadge?.trim()
        if (!explicit.isNullOrEmpty()) return explicit

        val provider = UnifiedProviderId.parse(message.providerId)
        if (provider != null) {
            return provider.badge(message.isBackupFallback)
        }

        val model = message.modelId?.trim().orEmpty().lowercase(Locale.ROOT)
        if (model == "auto/coding:free" || model == "auto/chat:free" || model == "auto/reasoning:free") {
            return UnifiedProviderId.FREEAI.badge(message.isBackupFallback)
        }
        if (model.startsWith("openrouter/") || model.contains(":free")) {
            return UnifiedProviderId.OPENROUTER.badge(message.isBackupFallback)
        }

        return when (fallbackAgent) {
            AgentKind.OPENCODE -> UnifiedProviderId.OPENCODE.badge(message.isBackupFallback)
            AgentKind.CLAUDE -> "Claude"
            AgentKind.CODEX -> "Codex"
            AgentKind.DSH -> "DeepSeek"
            AgentKind.LOCAL -> "Local AI"
            AgentKind.AGY -> UnifiedProviderId.ANTIGRAVITY.primaryBadge
        }
    }
}

object FallbackErrorClassifier {

    private val IGNORE_PATTERNS = listOf(
        "cancelled by user",
        "canceled by user",
        "user interrupted",
        "stopped by user"
    )

    private val FALLBACK_TRIGGERS = listOf(
        "429",
        "403",
        "quota",
        "credit",
        "credits",
        "token limit",
        "tokens exceeded",
        "maximum context",
        "context length",
        "context_length_exceeded",
        "rate limit",
        "rate_limit",
        "too many requests",
        "resource_exhausted",
        "insufficient_quota",
        "limit exceeded",
        "usage limit",
        "daily limit",
        "monthly limit",
        "billing",
        "overloaded",
        "capacity",
        "unauthorized",
        "forbidden"
    )

    /**
     * Returns true when an Antigravity failure indicates token limit, credit exhaustion,
     * quota cap, HTTP 429, or HTTP 403 so the router immediately fails over without halting.
     */
    fun isQuotaTokenOrAuthLimit(errorText: String?, errorCode: Int? = null): Boolean {
        val clean = errorText?.trim().orEmpty().lowercase(Locale.ROOT)
        if (IGNORE_PATTERNS.any { clean.contains(it) }) return false
        if (errorCode == 429 || errorCode == 403) return true
        if (clean.isBlank()) return false
        return FALLBACK_TRIGGERS.any { clean.contains(it) }
    }
}

object OpenRouterFreeModelCatalog {

    /**
     * Curated free tool-calling defaults on OpenRouter used before/alongside live `/models` refresh.
     * `openrouter/free` automatically selects a healthy `:free` model; explicit free coding models come first.
     */
    val DEFAULT_FREE_TOOL_MODELS: List<String> = listOf(
        "qwen/qwen3-coder:free",
        "meta-llama/llama-3.3-70b-instruct:free",
        "mistralai/mistral-small-3.1-24b-instruct:free",
        "deepseek/deepseek-chat-v3-0324:free",
        "google/gemini-2.0-flash-exp:free",
        "openrouter/free"
    )

    /** Parses OpenRouter `/api/v1/models` JSON and keeps ONLY zero-cost models supporting tool calling. */
    fun parseFreeToolCallingModels(rawJson: String): List<OpenRouterModelInfo> {
        val root = runCatching { Json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()
        val out = ArrayList<OpenRouterModelInfo>()
        for (item in data) {
            val m = item as? JsonObject ?: continue
            val id = (m["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (id.isBlank()) continue
            val pricing = m["pricing"] as? JsonObject
            val promptCost = (pricing?.get("prompt") as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() } ?: 1.0
            val compCost = (pricing?.get("completion") as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() } ?: 1.0
            val isFree = id.endsWith(":free", ignoreCase = true) ||
                id.equals("openrouter/free", ignoreCase = true) ||
                (promptCost == 0.0 && compCost == 0.0)
            if (!isFree) continue

            val params = m["supported_parameters"] as? JsonArray
            var supportsTools = id.equals("openrouter/free", ignoreCase = true)
            if (params != null) {
                for (pEl in params) {
                    val p = (pEl as? JsonPrimitive)?.contentOrNull.orEmpty()
                    if (p.equals("tools", ignoreCase = true) || p.equals("tool_choice", ignoreCase = true)) {
                        supportsTools = true
                        break
                    }
                }
            }
            if (!supportsTools) continue

            val ctxLen = (m["context_length"] as? JsonPrimitive)?.intOrNull ?: 32_768
            val name = (m["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: id
            out.add(
                OpenRouterModelInfo(
                    id = id,
                    name = name,
                    contextLength = ctxLen.coerceAtLeast(4096),
                    isFree = true,
                    supportsTools = true
                )
            )
        }
        return out.sortedByDescending { rankScore(it) }
    }

    private fun rankScore(m: OpenRouterModelInfo): Int {
        val lower = m.id.lowercase(Locale.ROOT)
        var score = (m.contextLength / 1000).coerceAtMost(200)
        if ("coder" in lower || "code" in lower) score += 120
        if ("qwen3" in lower || "deepseek" in lower) score += 90
        if ("llama-3.3" in lower || "70b" in lower) score += 70
        if ("gemini" in lower || "mistral" in lower) score += 50
        if (lower == "openrouter/free") score += 40
        return score
    }
}
