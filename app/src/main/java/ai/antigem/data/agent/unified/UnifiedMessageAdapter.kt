package ai.antigem.data.agent.unified

import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin chat role/content turn produced by [UnifiedMessageAdapter] so JVM tests & serializers
 * operate cleanly without Android `org.json` stub quirks.
 */
data class AdaptedChatTurn(
    val role: String,
    val content: String
)

/**
 * Unified Chat Update #1: Message Format Adapter.
 *
 * Translates shared chat history, edited files, recent tool outputs, and active workspace path
 * across Google Antigravity, OpenRouter (OpenAI JSON schema), and OpenCode cleanly so the user
 * never has to re-explain ongoing context when switching models or triggering automatic failover.
 */
object UnifiedMessageAdapter {

    private const val DEFAULT_MAX_HISTORY_CHARS = 18_000
    private const val PER_MESSAGE_CHAR_LIMIT = 2_800
    private const val HANDOFF_CHAR_LIMIT = 8_000

    /** Extracts a compact code & file modification digest from previous turns of any provider. */
    fun extractCodeAndToolDigest(history: List<ChatMessage>, workspacePath: String?): String {
        if (history.isEmpty() && workspacePath.isNullOrBlank()) return ""
        val touchedFiles = LinkedHashSet<String>()
        val toolSummaries = ArrayList<String>()

        for (msg in history) {
            for (tc in msg.toolCalls) {
                tc.filePath?.trim()?.takeIf { it.isNotEmpty() }?.let { touchedFiles.add(it) }
                if (tc.status != "RUNNING") {
                    val label = buildString {
                        append("[${tc.name}:${tc.status}] ")
                        append(tc.command.take(120))
                        if (!tc.filePath.isNullOrBlank()) append(" -> ${tc.filePath}")
                    }
                    toolSummaries.add(label)
                }
            }
        }

        return buildString {
            if (!workspacePath.isNullOrBlank()) {
                appendLine("Active Workspace: $workspacePath")
            }
            if (touchedFiles.isNotEmpty()) {
                appendLine("Files Recently Read/Edited: ${touchedFiles.toList().takeLast(16).joinToString(", ")}")
            }
            if (toolSummaries.isNotEmpty()) {
                appendLine("Recent Agent Actions:")
                toolSummaries.takeLast(10).forEach { appendLine("  - $it") }
            }
        }.trim()
    }

    /**
     * Converts the common conversation history into pure Kotlin `(role, content)` turns ready for
     * OpenRouter Chat Completions while capping older messages cleanly to fit free contexts.
     */
    fun toOpenRouterTurns(
        history: List<ChatMessage>,
        systemInstructions: String = "",
        workspacePath: String? = null,
        maxChars: Int = DEFAULT_MAX_HISTORY_CHARS
    ): List<AdaptedChatTurn> {
        val out = ArrayList<AdaptedChatTurn>()
        val digest = extractCodeAndToolDigest(history, workspacePath)
        val sysText = buildString {
            appendLine(
                systemInstructions.ifBlank {
                    "You are CineCode-AI's unified coding agent continuing an active engineering conversation seamlessly. " +
                        "Read prior turns and tool actions below, never ask the user to repeat themselves, and execute real tool calls when code/file/command changes are requested."
                }
            )
            if (digest.isNotBlank()) {
                appendLine("\n=== SHARED WORKSPACE & CODE CONTEXT ===")
                appendLine(digest)
            }
        }.trim()
        out.add(AdaptedChatTurn("system", sysText))

        val usable = history.filter {
            it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT
        }.filter {
            val clean = stripInternalMarkers(it.content)
            clean.isNotBlank() || it.toolCalls.isNotEmpty()
        }

        val selectedReversed = ArrayList<AdaptedChatTurn>()
        var usedChars = sysText.length
        for (i in usable.indices.reversed()) {
            val msg = usable[i]
            val role = if (msg.role == MessageRole.USER) "user" else "assistant"
            val textBody = formatMessageWithToolSummary(msg, PER_MESSAGE_CHAR_LIMIT)
            if (textBody.isBlank()) continue
            if (usedChars + textBody.length > maxChars && selectedReversed.isNotEmpty()) break
            usedChars += textBody.length
            selectedReversed.add(AdaptedChatTurn(role, textBody))
        }

        for (i in selectedReversed.indices.reversed()) {
            out.add(selectedReversed[i])
        }
        return out
    }

    /** Runtime `org.json.JSONArray` helper delegating to [toOpenRouterTurns]. */
    fun toOpenRouterMessagesJson(
        history: List<ChatMessage>,
        systemInstructions: String = "",
        workspacePath: String? = null,
        maxChars: Int = DEFAULT_MAX_HISTORY_CHARS
    ): JSONArray {
        val result = JSONArray()
        for (t in toOpenRouterTurns(history, systemInstructions, workspacePath, maxChars)) {
            result.put(JSONObject().put("role", t.role).put("content", t.content))
        }
        return result
    }

    /**
     * Wraps a new user prompt (or auto-fallback continuation prompt) with shared history + code context
     * when switching to OpenCode (`OpenCodeChatBackend`), or switching back to Google Antigravity (`AGY`).
     */
    fun toProviderHandoffPrompt(
        targetProvider: UnifiedProviderId,
        history: List<ChatMessage>,
        pendingUserPrompt: String,
        workspacePath: String? = null,
        isFailoverContinuation: Boolean = false
    ): String {
        val recentTurns = history
            .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
            .takeLast(10)
        val hasCrossProviderHistory = recentTurns.isNotEmpty()
        if (!hasCrossProviderHistory) return pendingUserPrompt

        val digest = extractCodeAndToolDigest(history, workspacePath)
        val contextBlock = buildString {
            appendLine("<unified_chat_context target=\"${targetProvider.id}\" failover=\"$isFailoverContinuation\">")
            if (digest.isNotBlank()) appendLine(digest)
            appendLine("Recent Shared Conversation Turns:")
            var used = 0
            for (msg in recentTurns) {
                val speaker = if (msg.role == MessageRole.USER) {
                    "User"
                } else {
                    val badge = UnifiedBadgeResolver.resolveBadge(msg)
                    "Assistant ($badge)"
                }
                val body = formatMessageWithToolSummary(msg, 900)
                if (body.isBlank()) continue
                val line = "$speaker: $body"
                if (used + line.length > HANDOFF_CHAR_LIMIT) break
                used += line.length
                appendLine(line)
            }
            append("</unified_chat_context>")
        }

        val continuationHeader = if (isFailoverContinuation) {
            "[Auto-switched seamlessly to ${targetProvider.shortName} mid-session because primary quota/rate limit was reached. Continue completing the user's request right where it left off without asking to repeat.]\n\n"
        } else {
            ""
        }

        return "$contextBlock\n\n$continuationHeader$pendingUserPrompt".trim()
    }

    fun formatMessageWithToolSummary(msg: ChatMessage, maxLen: Int): String {
        val cleanText = stripInternalMarkers(msg.content)
        val toolsNote = if (msg.toolCalls.isEmpty()) "" else {
            msg.toolCalls.takeLast(5).joinToString("\n") { tc ->
                val outSnippet = tc.output.trim().replace(Regex("\\s+"), " ").take(240)
                "[Tool ${tc.name} (${tc.status}) ${tc.filePath ?: tc.command.take(60)}]: $outSnippet".trim()
            }
        }
        val combined = listOf(cleanText, toolsNote).filter { it.isNotBlank() }.joinToString("\n")
        return if (combined.length <= maxLen) combined else combined.take(maxLen - 3) + "..."
    }

    fun stripInternalMarkers(raw: String): String {
        return raw
            .replace(Regex("<antigem-expansion command=\"([^\"]*)\">[\\s\\S]*?</antigem-expansion>"), "$1")
            .replace(Regex("<attached-files>[\\s\\S]*?</attached-files>"), "")
            .replace(Regex("<!--\\s*tool_call:[^>]*-->"), "")
            .replace(Regex("<!--\\s*thought[^>]*-->[\\s\\S]*?<!--\\s*/thought\\s*-->"), "")
            .replace(Regex("<!--\\s*error\\s*-->[\\s\\S]*?<!--\\s*/error\\s*-->"), "")
            .replace(Regex("<unified_chat_context[^>]*>[\\s\\S]*?</unified_chat_context>"), "")
            .replace(Regex("^\\[Auto-switched seamlessly to [^\\]]+\\]\\s*"), "")
            .substringBefore("<antigem-expansion")
            .substringBefore("<unified_chat_context")
            .trim()
    }
}
