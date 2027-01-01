package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure Kotlin JVM tests for Battery & Thermal Saver static glow + ON_STOP pause rules. */
class BatterySaverRulesTest {

    @Test
    fun infiniteGlowSweepIsDisabledByDefaultAndReturnsStaticZeroPhase() {
        assertFalse(BatterySaverRules.ENABLE_INFINITE_GLOW_SWEEP)
        assertEquals(0f, BatterySaverRules.glowPhaseFor(requestedEnabled = true), 0f)
        assertEquals(0f, BatterySaverRules.glowPhaseFor(requestedEnabled = false), 0f)
        assertEquals(0.5f, BatterySaverRules.glowPhaseFor(requestedEnabled = true, sweepAllowed = true), 0f)
    }

    @Test
    fun staticDotAlphasStayReadableWithoutPulsing() {
        assertTrue(BatterySaverRules.dotAlphaFor(active = true) in 0.8f..1.0f)
        assertTrue(BatterySaverRules.dotAlphaFor(active = false) in 0.4f..0.75f)
        assertTrue(BatterySaverRules.dotAlphaFor(true) > BatterySaverRules.dotAlphaFor(false))
    }

    @Test
    fun uiTimersAndBackgroundPollerPauseOnStopUnlessVoiceWakeActive() {
        assertTrue(BatterySaverRules.shouldRunUiTimer(isAppInForeground = true))
        assertFalse(BatterySaverRules.shouldRunUiTimer(isAppInForeground = false))

        assertTrue(BatterySaverRules.shouldPollBackgroundService(true, false, false))
        assertFalse(BatterySaverRules.shouldPollBackgroundService(false, false, false))
        assertTrue(BatterySaverRules.shouldPollBackgroundService(false, true, false))
        assertTrue(BatterySaverRules.shouldPollBackgroundService(false, false, true))
    }

    @Test
    fun notificationUpdatesAreDeduplicatedToPreventBatterySpam() {
        assertTrue(BatterySaverRules.shouldPostNotification("", "MYRAA ready"))
        assertFalse(BatterySaverRules.shouldPostNotification("MYRAA ready", "MYRAA ready"))
        assertTrue(BatterySaverRules.shouldPostNotification("MYRAA ready", "MYRAA listening"))
        assertFalse(BatterySaverRules.shouldPostNotification("MYRAA ready", ""))
    }

    @Test
    fun adaptivePollingWakeLockAndStaleBackgroundGuardPreventHeat() {
        assertEquals(1_800L, BatterySaverRules.monitorPollIntervalMs(isActiveWork = true))
        assertEquals(6_000L, BatterySaverRules.monitorPollIntervalMs(isActiveWork = false))
        assertEquals(10_000L, BatterySaverRules.gitCheckIntervalMs(isActiveWork = true))
        assertEquals(30_000L, BatterySaverRules.gitCheckIntervalMs(isActiveWork = false))

        assertFalse(BatterySaverRules.shouldHoldWakeLock(wakeWordEnabled = false, voiceActive = false))
        assertTrue(BatterySaverRules.shouldHoldWakeLock(wakeWordEnabled = true, voiceActive = false))
        assertTrue(BatterySaverRules.shouldHoldWakeLock(wakeWordEnabled = false, voiceActive = true))

        // Finished reply with no running tool immediately clears stuck "Background" active state.
        assertTrue(
            BatterySaverRules.isStaleBackgroundState(
                curActive = false,
                lastMsgIsFinishedAssistantReply = true,
                lastMsgHasRunningTool = false,
                hasActiveTimerCountdown = false,
                ageMs = 1_000L
            )
        )
        // Active streaming or real timer countdown must never be suppressed.
        assertFalse(
            BatterySaverRules.isStaleBackgroundState(
                curActive = true,
                lastMsgIsFinishedAssistantReply = true,
                lastMsgHasRunningTool = false,
                hasActiveTimerCountdown = false,
                ageMs = 120_000L
            )
        )
        assertFalse(
            BatterySaverRules.isStaleBackgroundState(
                curActive = false,
                lastMsgIsFinishedAssistantReply = false,
                lastMsgHasRunningTool = true,
                hasActiveTimerCountdown = true,
                ageMs = 120_000L
            )
        )
        // Orphan stale RUNNING flag clears after 60s.
        assertTrue(
            BatterySaverRules.isStaleBackgroundState(
                curActive = false,
                lastMsgIsFinishedAssistantReply = false,
                lastMsgHasRunningTool = true,
                hasActiveTimerCountdown = false,
                ageMs = 65_000L
            )
        )

        // Single-Active Chat Focus: when open chat is running, skip other chats' background entries.
        assertTrue(BatterySaverRules.shouldIncludeOtherTaskAsRunning("c1", true, "c1", 0L, 10_000L))
        assertFalse(BatterySaverRules.shouldIncludeOtherTaskAsRunning("c1", true, "c2", 9_000L, 10_000L))
        // When open chat is idle, recent task (<5m) shows; stale forgotten task (>=5m) auto-hides.
        assertTrue(BatterySaverRules.shouldIncludeOtherTaskAsRunning("c1", false, "c2", 100_000L, 200_000L))
        assertFalse(BatterySaverRules.shouldIncludeOtherTaskAsRunning("c1", false, "c2", 100_000L, 500_000L))

        // Auto-Stop Others fires only when toggle ON, open chat active, and another task is running.
        assertTrue(BatterySaverRules.shouldAutoStopOtherTasks(true, "c1", true, 1))
        assertFalse(BatterySaverRules.shouldAutoStopOtherTasks(false, "c1", true, 2))
        assertFalse(BatterySaverRules.shouldAutoStopOtherTasks(true, "c1", false, 2))
        assertFalse(BatterySaverRules.shouldAutoStopOtherTasks(true, "c1", true, 0))
        assertFalse(BatterySaverRules.shouldAutoStopOtherTasks(true, "", true, 1))
    }
}
