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
}
