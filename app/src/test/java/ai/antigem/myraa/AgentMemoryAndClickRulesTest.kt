package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM JUnit4 tests for [AgentMemoryAndClickRules] (zero Android or `org.json`). */
class AgentMemoryAndClickRulesTest {

    @Test
    fun constantsMatchApprovedLimits() {
        assertEquals(18, AgentMemoryAndClickRules.MAX_TOOL_ROUNDS)
        assertEquals(120L, AgentMemoryAndClickRules.CLICK_SETTLE_DELAY_MS)
        assertEquals(3, AgentMemoryAndClickRules.MAX_DUPLICATE_TOOL_STREAK)
    }

    @Test
    fun buildMemorySystemBlockInjectsAndCapsSafely() {
        val base = "You are CineCode-AI."
        assertEquals(base, AgentMemoryAndClickRules.buildMemorySystemBlock(base, "   "))

        val merged = AgentMemoryAndClickRules.buildMemorySystemBlock(base, "Use pure Hindi Devanagari.")
        assertTrue(merged.contains("SHARED MEMORY"))
        assertTrue(merged.contains("Use pure Hindi Devanagari."))

        val huge = "अ".repeat(3_000)
        val capped = AgentMemoryAndClickRules.buildMemorySystemBlock(base, huge, maxMemoryChars = 100)
        assertTrue(capped.length < 220)
        assertTrue(capped.endsWith("…"))
    }

    @Test
    fun mergeSharedMemoryBlocksCombinesCleanly() {
        assertNull(AgentMemoryAndClickRules.mergeSharedMemoryBlocks(null, "  "))
        assertEquals("A", AgentMemoryAndClickRules.mergeSharedMemoryBlocks("A", ""))
        assertEquals("B", AgentMemoryAndClickRules.mergeSharedMemoryBlocks(null, "B"))
        assertEquals("A\n\nB", AgentMemoryAndClickRules.mergeSharedMemoryBlocks("A", "B"))
    }

    @Test
    fun duplicateToolLoopGuardBreaksOnlyAfterRepeatedIdenticalCalls() {
        val s1 = AgentMemoryAndClickRules.formatToolSignature("browser_computer", """{"ref":"ref_5"}""")
        val s2 = AgentMemoryAndClickRules.formatToolSignature("browser_computer", """{"ref":"ref_6"}""")

        assertEquals(1, AgentMemoryAndClickRules.nextDuplicateStreak("", s1, 0))
        assertEquals(2, AgentMemoryAndClickRules.nextDuplicateStreak(s1, s1, 1))
        assertEquals(3, AgentMemoryAndClickRules.nextDuplicateStreak(s1, s1, 2))
        assertEquals(1, AgentMemoryAndClickRules.nextDuplicateStreak(s1, s2, 2))

        assertFalse(AgentMemoryAndClickRules.shouldBreakToolLoop(s1, s1, 2))
        assertTrue(AgentMemoryAndClickRules.shouldBreakToolLoop(s1, s1, 3))
        assertFalse(AgentMemoryAndClickRules.shouldBreakToolLoop(s1, s2, 3))
    }
}
