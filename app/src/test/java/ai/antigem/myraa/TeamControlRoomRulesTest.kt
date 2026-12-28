package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamControlRoomRulesTest {

    @Test
    fun defaultMembersMatchAllElevenRolesAndTotalBudget() {
        val members = TeamControlRoomRules.defaultMembers()
        assertEquals(11, members.size)
        val expectedNames = setOf(
            "Arjun", "Meera", "Anaya", "Tara", "Naina", "Riya",
            "Isha", "Kavya", "Kabir", "Diya", "Zoya"
        )
        assertEquals(expectedNames, members.map { it.name }.toSet())
        assertEquals(1_125_000L, members.sumOf { it.baseSalary })
        assertEquals(10, TeamControlRoomRules.CHAIN_STRIP_IDS.size)
        assertTrue(TeamControlRoomRules.CHAIN_STRIP_IDS.contains("you"))
    }

    @Test
    fun trialPeriodBlocksDeductionsAndPostTrialCutsArjunFirst() {
        val start = 1_000_000L
        assertTrue(TeamControlRoomRules.isInTrialPeriod(start, start + 6 * TeamControlRoomRules.DAY_MS, 7))
        assertEquals(7, TeamControlRoomRules.trialDayNumber(start, start + 6 * TeamControlRoomRules.DAY_MS, 7))
        assertFalse(TeamControlRoomRules.isInTrialPeriod(start, start + 7 * TeamControlRoomRules.DAY_MS, 7))

        val members = TeamControlRoomRules.defaultMembers()
        val trialCuts = TeamControlRoomRules.computeChainStopCut(members, "anaya", 10_000L, isTrialActive = true)
        assertTrue(trialCuts.all { it.amountCut == 0L && it.trialLoggedOnly })

        val realCuts = TeamControlRoomRules.computeChainStopCut(members, "anaya", 10_000L, isTrialActive = false)
        assertEquals("arjun", realCuts.first().memberId)
        assertEquals(15_000L, realCuts.first().amountCut)
        assertEquals("anaya", realCuts[1].memberId)
        assertEquals(10_000L, realCuts[1].amountCut)

        // Never drops below zero
        val broke = members.map { if (it.id == "zoya") it.copy(currentSalary = 3_000L) else it }
        val clamped = TeamControlRoomRules.computeChainStopCut(broke, "zoya", 10_000L, isTrialActive = false)
        assertEquals(3_000L, clamped.last().amountCut)
        assertEquals(0L, clamped.last().remainingSalary)
    }

    @Test
    fun formattingAndSingleAiRepliesWorkCleanly() {
        assertEquals("11,25,000", TeamControlRoomRules.formatIndianNumber(1_125_000L))
        assertEquals("2,00,000", TeamControlRoomRules.formatIndianNumber(200_000L))
        assertEquals("40,000", TeamControlRoomRules.formatIndianNumber(40_000L))

        val (okClock, okLate) = TeamControlRoomRules.formatCountdown(2 * 3_600_000L + 14 * 60_000L + 30_000L)
        assertEquals("02:14:30", okClock)
        assertFalse(okLate)

        val (lateClock, isLate) = TeamControlRoomRules.formatCountdown(-65_000L)
        assertTrue(isLate)
        assertEquals("LATE · 00:01:05", lateClock)

        val replies = TeamControlRoomRules.buildTeamReplies(
            userText = "Aaj nahi, kal script karunga",
            members = TeamControlRoomRules.defaultMembers(),
            isTrialActive = true,
            trialDay = 1
        )
        assertEquals("arjun", replies.first().first.id)
        assertTrue(replies.any { it.first.id == "anaya" })
    }
}
