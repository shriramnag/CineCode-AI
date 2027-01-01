package ai.antigem.myraa

/**
 * Pure JVM-testable rules for shared agent memory injection, tool-round loop protection,
 * and reliable browser click timing across Antigravity, OpenRouter, FreeAI, and MYRAA.
 *
 * ZERO Android or `org.json` dependencies so plain JUnit4 tests pass cleanly on JVM stubs.
 */
object AgentMemoryAndClickRules {
    const val MAX_TOOL_ROUNDS = 18
    const val CLICK_SETTLE_DELAY_MS = 120L
    const val MAX_DUPLICATE_TOOL_STREAK = 3
    const val MAX_INJECTED_MEMORY_CHARS = 1_800
    const val DEFAULT_MAX_HISTORY_CHARS = 24_000

    /**
     * Builds a bounded system prompt containing base instructions plus saved user/project memory
     * so 4 GB RAM phones and free-tier context windows never overflow.
     */
    fun buildMemorySystemBlock(
        baseInstructions: String,
        memoryContext: String,
        maxMemoryChars: Int = MAX_INJECTED_MEMORY_CHARS
    ): String {
        val base = baseInstructions.trim()
        val mem = memoryContext.trim()
        if (mem.isEmpty()) return base
        val capped = if (mem.length > maxMemoryChars) mem.take(maxMemoryChars).trimEnd() + "…" else mem
        return if (base.isEmpty()) {
            "=== SHARED MEMORY ===\n$capped"
        } else {
            "$base\n\n=== SHARED MEMORY (remembered facts & rules) ===\n$capped"
        }
    }

    /** Combines AntiGem bridge memory and local `MyraaMemoryStore` without duplicating blank blocks. */
    fun mergeSharedMemoryBlocks(
        agentMemoryText: String?,
        myraaMemoryText: String?,
        maxChars: Int = MAX_INJECTED_MEMORY_CHARS + 1_200
    ): String? {
        val parts = listOfNotNull(
            agentMemoryText?.trim()?.takeIf { it.isNotEmpty() },
            myraaMemoryText?.trim()?.takeIf { it.isNotEmpty() }
        )
        if (parts.isEmpty()) return null
        val joined = parts.joinToString("\n\n")
        return if (joined.length > maxChars) joined.take(maxChars).trimEnd() + "…" else joined
    }

    /** Guards against infinite identical tool retries while allowing up to 18 normal steps. */
    fun shouldBreakToolLoop(
        lastSignature: String,
        currentSignature: String,
        currentStreak: Int,
        maxStreak: Int = MAX_DUPLICATE_TOOL_STREAK
    ): Boolean {
        if (currentSignature.isBlank()) return false
        return currentSignature == lastSignature && currentStreak >= maxStreak
    }

    fun nextDuplicateStreak(
        lastSignature: String,
        currentSignature: String,
        previousStreak: Int
    ): Int {
        if (currentSignature.isBlank()) return 0
        return if (currentSignature == lastSignature) previousStreak + 1 else 1
    }

    fun formatToolSignature(toolName: String, rawArgs: String): String =
        "${toolName.trim().lowercase()}::${rawArgs.trim().take(240)}"
}
