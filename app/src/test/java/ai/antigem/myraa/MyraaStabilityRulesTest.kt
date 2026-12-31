package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM JUnit4 tests for [MyraaReconnectRules], [QuietNarrationRules], and [HandsFreeVoiceRules]. */
class MyraaStabilityRulesTest {

    @Test
    fun reconnectRulesHandle1005WithBounded3AttemptsAndStaleHandleDrop() {
        assertEquals(3, MyraaReconnectRules.MAX_RECONNECT_ATTEMPTS)
        assertEquals(27_000L, MyraaReconnectRules.KEEP_ALIVE_INTERVAL_MS)

        assertTrue(MyraaReconnectRules.shouldRetryCloseCode(1005, userStopped = false, attemptSoFar = 0))
        assertTrue(MyraaReconnectRules.shouldRetryCloseCode(1005, userStopped = false, attemptSoFar = 2))
        assertFalse(MyraaReconnectRules.shouldRetryCloseCode(1005, userStopped = false, attemptSoFar = 3))

        assertFalse(MyraaReconnectRules.shouldRetryCloseCode(1000, userStopped = false, attemptSoFar = 0))
        assertFalse(MyraaReconnectRules.shouldRetryCloseCode(1008, userStopped = false, attemptSoFar = 0))
        assertFalse(MyraaReconnectRules.shouldRetryCloseCode(1005, userStopped = true, attemptSoFar = 0))

        assertEquals(2_000L, MyraaReconnectRules.delayMsForAttempt(0))
        assertEquals(5_000L, MyraaReconnectRules.delayMsForAttempt(1))
        assertEquals(10_000L, MyraaReconnectRules.delayMsForAttempt(2))

        assertFalse(MyraaReconnectRules.shouldDropStaleResumeHandle(0, 1005))
        assertFalse(MyraaReconnectRules.shouldDropStaleResumeHandle(1, 1005))
        assertTrue(MyraaReconnectRules.shouldDropStaleResumeHandle(2, 1005))

        assertTrue(MyraaReconnectRules.shouldSendKeepAlive(true, false, true, 60_000L, 30_000L))
        assertFalse(MyraaReconnectRules.shouldSendKeepAlive(true, false, false, 60_000L, 30_000L))
        assertFalse(MyraaReconnectRules.shouldSendKeepAlive(true, false, true, 40_000L, 30_000L))
        assertTrue(MyraaReconnectRules.reconnectingMessageHi(2, 1005).contains("1005"))
    }

    @Test
    fun quietNarrationSilencesIntermediateStepsAndSpeaksStartDoneErrorOnly() {
        assertTrue(QuietNarrationRules.shouldSpeak("quiet", "started"))
        assertTrue(QuietNarrationRules.shouldSpeak("quiet", "completed"))
        assertTrue(QuietNarrationRules.shouldSpeak("quiet", "failed"))
        assertTrue(QuietNarrationRules.shouldSpeak("quiet", "error"))

        assertFalse(QuietNarrationRules.shouldSpeak("quiet", "editing"))
        assertFalse(QuietNarrationRules.shouldSpeak("quiet", "status"))
        assertFalse(QuietNarrationRules.shouldSpeak("quiet", "tool"))
        assertFalse(QuietNarrationRules.shouldSpeak("quiet", "question"))

        assertFalse(QuietNarrationRules.shouldRelayToLiveModel("quiet", "editing"))
        assertFalse(QuietNarrationRules.shouldRelayToLiveModel("quiet", "status"))
        assertTrue(QuietNarrationRules.shouldRelayToLiveModel("quiet", "started"))
        assertTrue(QuietNarrationRules.shouldRelayToLiveModel("quiet", "completed"))

        assertTrue(QuietNarrationRules.shouldSpeak("important", "question"))
        assertTrue(QuietNarrationRules.shouldSpeak("all", "editing"))
        assertFalse(QuietNarrationRules.shouldSpeak("off", "completed"))

        assertEquals("मैं यह काम शुरू कर रही हूँ।", QuietNarrationRules.formatQuietSpokenText("started"))
        assertEquals("काम पूरा हो गया।", QuietNarrationRules.formatQuietSpokenText("completed"))
        assertTrue(QuietNarrationRules.formatQuietSpokenText("error", "timeout").contains("काम में त्रुटि आई है।"))
    }

    @Test
    fun handsFreeVoiceRulesEnforceTwoSecondSilenceAndCleanModeDefault() {
        assertEquals(2_000L, HandsFreeVoiceRules.DEFAULT_SILENCE_AUTO_SEND_MS)
        assertEquals(1_200L, HandsFreeVoiceRules.clampSilenceMs(500L))
        assertEquals(4_000L, HandsFreeVoiceRules.clampSilenceMs(9_000L))

        assertFalse(HandsFreeVoiceRules.shouldPersistTranscript(false))
        assertFalse(HandsFreeVoiceRules.shouldDisplayLiveTyping(false))
        assertTrue(HandsFreeVoiceRules.shouldPersistTranscript(true))
        assertTrue(HandsFreeVoiceRules.shouldDisplayLiveTyping(true))

        assertFalse(HandsFreeVoiceRules.isValidUtteranceToSend(" "))
        assertFalse(HandsFreeVoiceRules.isValidUtteranceToSend("अ"))
        assertTrue(HandsFreeVoiceRules.isValidUtteranceToSend("नमस्ते"))
        assertEquals("सुन रही हूँ...", HandsFreeVoiceRules.statusLabelHi("listening"))
        assertEquals("बोल रही हूँ...", HandsFreeVoiceRules.statusLabelHi("speaking"))
    }
}
