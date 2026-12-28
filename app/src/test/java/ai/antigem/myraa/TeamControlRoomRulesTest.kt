package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TeamControlRoomRulesTest {

    @Test
    fun defaultMembersMatchElevenContentRolesSixChannelsAndSecuritySlot() {
        val members = TeamControlRoomRules.defaultMembers()
        assertEquals(11, members.size)
        val expectedNames = setOf(
            "Arjun", "Meera", "Anaya", "Tara", "Naina", "Riya",
            "Isha", "Kavya", "Kabir", "Diya", "Zoya"
        )
        assertEquals(expectedNames, members.map { it.name }.toSet())
        assertEquals(1_125_000L, members.sumOf { it.baseSalary })
        assertEquals("CineCoins", TeamControlRoomRules.DEFAULT_CURRENCY_NAME)
        assertEquals("Shriram Nag (श्री राम नाग)", TeamControlRoomRules.DEFAULT_OWNER_NAME)

        val roster = TeamControlRoomRules.defaultRosterWithSecurity()
        assertEquals(12, roster.size)
        val raksha = roster.last()
        assertEquals(RakshaSecurityGuard.AGENT_ID, raksha.id)
        assertTrue(raksha.isReservedSlot)
        assertEquals(0L, raksha.baseSalary)

        val snap = TeamControlSnapshot()
        assertEquals(1_125_000L, snap.totalBudget)
        assertEquals(11, snap.contentMembers.size)

        val channelNames = TeamControlRoomRules.MANAGED_CHANNELS.map { it.name }.toSet()
        assertEquals(
            setOf("SRNDocs", "Maha Pauranik", "PAISA WALA", "Shriram Nag", "YT CREATOR LABIN", "AIRA TV"),
            channelNames
        )
        assertEquals(10, TeamControlRoomRules.CHAIN_STRIP_IDS.size)
        assertTrue(TeamControlRoomRules.CHAIN_STRIP_IDS.contains("you"))
    }

    @Test
    fun weeklySundayMeetingAndFirstOfMonthPaydayCalculateCorrectly() {
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        val mondayMorning = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 28, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val meetingCal = Calendar.getInstance(tz).apply {
            timeInMillis = TeamControlRoomRules.nextSundayMeetingMs(mondayMorning, tz)
        }
        assertEquals(Calendar.SUNDAY, meetingCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(20, meetingCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, meetingCal.get(Calendar.MINUTE))

        val paydayCal = Calendar.getInstance(tz).apply {
            timeInMillis = TeamControlRoomRules.nextPaydayMs(mondayMorning, tz)
        }
        assertEquals(1, paydayCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(Calendar.JANUARY, paydayCal.get(Calendar.MONTH))
        assertEquals(2027, paydayCal.get(Calendar.YEAR))
    }

    @Test
    fun trialPeriodBlocksDeductionsAndPostTrialCutsArjunFirst() {
        val start = 1_000_000L
        assertTrue(TeamControlRoomRules.isInTrialPeriod(start, start + 6 * TeamControlRoomRules.DAY_MS, 7))
        assertEquals(7, TeamControlRoomRules.trialDayNumber(start, start + 6 * TeamControlRoomRules.DAY_MS, 7))
        assertFalse(TeamControlRoomRules.isInTrialPeriod(start, start + 7 * TeamControlRoomRules.DAY_MS, 7))

        val roster = TeamControlRoomRules.defaultRosterWithSecurity()
        val trialCuts = TeamControlRoomRules.computeChainStopCut(roster, "anaya", 10_000L, isTrialActive = true)
        assertTrue(trialCuts.all { it.amountCut == 0L && it.trialLoggedOnly })

        val realCuts = TeamControlRoomRules.computeChainStopCut(roster, "anaya", 10_000L, isTrialActive = false)
        assertEquals("arjun", realCuts.first().memberId)
        assertEquals(15_000L, realCuts.first().amountCut)
        assertEquals("anaya", realCuts[1].memberId)
        assertEquals(10_000L, realCuts[1].amountCut)

        // Reserved security slot is never cut
        val secCuts = TeamControlRoomRules.computeChainStopCut(roster, RakshaSecurityGuard.AGENT_ID, 10_000L, isTrialActive = false)
        assertEquals(1, secCuts.size)
        assertEquals("arjun", secCuts.first().memberId)

        // Never drops below zero
        val broke = roster.map { if (it.id == "zoya") it.copy(currentSalary = 3_000L) else it }
        val clamped = TeamControlRoomRules.computeChainStopCut(broke, "zoya", 10_000L, isTrialActive = false)
        assertEquals(3_000L, clamped.last().amountCut)
        assertEquals(0L, clamped.last().remainingSalary)
    }

    @Test
    fun formattingAndSingleAiRepliesRouteContentAndSecurity() {
        assertEquals("11,25,000", TeamControlRoomRules.formatIndianNumber(1_125_000L))
        assertEquals("2,00,000", TeamControlRoomRules.formatIndianNumber(200_000L))
        assertEquals("40,000", TeamControlRoomRules.formatIndianNumber(40_000L))

        val (okClock, okLate) = TeamControlRoomRules.formatCountdown(2 * 3_600_000L + 14 * 60_000L + 30_000L)
        assertEquals("02:14:30", okClock)
        assertFalse(okLate)

        val (lateClock, isLate) = TeamControlRoomRules.formatCountdown(-65_000L)
        assertTrue(isLate)
        assertEquals("LATE · 00:01:05", lateClock)

        val roster = TeamControlRoomRules.defaultRosterWithSecurity()
        val scriptReplies = TeamControlRoomRules.buildTeamReplies(
            userText = "Aaj nahi, kal script karunga",
            members = roster,
            isTrialActive = true,
            trialDay = 1
        )
        assertEquals("arjun", scriptReplies.first().first.id)
        assertTrue(scriptReplies.any { it.first.id == "anaya" })

        val securityReplies = TeamControlRoomRules.buildTeamReplies(
            userText = "Plugin security scan check karo",
            members = roster,
            isTrialActive = true,
            trialDay = 1
        )
        assertEquals("arjun", securityReplies.first().first.id)
        assertTrue(securityReplies.any { it.first.id == RakshaSecurityGuard.AGENT_ID })
    }
}
