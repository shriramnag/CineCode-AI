package ai.antigem.myraa

/**
 * Pure JVM-testable rules for CineCode-AI MYRAA stability, Quiet Smart Narration,
 * and Hands-Free Voice-Only Clean Mode.
 *
 * ZERO Android or `org.json` dependencies so plain JUnit4 tests pass reliably on JVM stubs.
 */
object MyraaReconnectRules {
    const val MAX_RECONNECT_ATTEMPTS = 3
    const val KEEP_ALIVE_INTERVAL_MS = 27_000L
    const val KEEP_ALIVE_IDLE_THRESHOLD_MS = 25_000L
    const val CLOSE_NORMAL = 1000
    const val CLOSE_NO_STATUS_1005 = 1005
    const val CLOSE_ABNORMAL_1006 = 1006
    const val CLOSE_POLICY_INVALID_KEY = 1008
    const val CLOSE_SERVER_ERROR_1011 = 1011

    /** Strictly bounded backoff sequence: 2s -> 5s -> 10s (3 retries total). */
    val BACKOFF_MS: LongArray = longArrayOf(2_000L, 5_000L, 10_000L)

    fun shouldRetryCloseCode(
        code: Int,
        userStopped: Boolean,
        attemptSoFar: Int
    ): Boolean {
        if (userStopped) return false
        if (code == CLOSE_NORMAL || code == CLOSE_POLICY_INVALID_KEY) return false
        return attemptSoFar < MAX_RECONNECT_ATTEMPTS
    }

    fun shouldRetryFailure(
        userStopped: Boolean,
        isAuthError: Boolean,
        attemptSoFar: Int
    ): Boolean {
        if (userStopped || isAuthError) return false
        return attemptSoFar < MAX_RECONNECT_ATTEMPTS
    }

    fun delayMsForAttempt(attemptIndex: Int, immediate: Boolean = false): Long {
        if (immediate) return 400L
        val safeIdx = attemptIndex.coerceIn(0, BACKOFF_MS.lastIndex)
        return BACKOFF_MS[safeIdx]
    }

    /**
     * Keep the server `resumeHandle` for retries 1 and 2; on retry 3 after `1005`/`1006`/`1011`,
     * drop a potentially stale handle so a clean fresh session connects with local recap context.
     */
    fun shouldDropStaleResumeHandle(attemptIndex: Int, closeCode: Int): Boolean {
        if (attemptIndex < MAX_RECONNECT_ATTEMPTS - 1) return false
        return closeCode == CLOSE_NO_STATUS_1005 ||
            closeCode == CLOSE_ABNORMAL_1006 ||
            closeCode == CLOSE_SERVER_ERROR_1011
    }

    fun shouldSendKeepAlive(
        isReady: Boolean,
        userStopped: Boolean,
        isForeground: Boolean,
        nowMs: Long,
        lastOutboundMs: Long
    ): Boolean {
        if (!isReady || userStopped || !isForeground) return false
        return (nowMs - lastOutboundMs) >= KEEP_ALIVE_IDLE_THRESHOLD_MS
    }

    fun reconnectingMessageHi(attemptNumber: Int, closeCode: Int): String =
        if (closeCode == CLOSE_NO_STATUS_1005) {
            "कनेक्शन (1005) दोबारा जुड़ रहा है ($attemptNumber/$MAX_RECONNECT_ATTEMPTS)..."
        } else {
            "कनेक्शन दोबारा जुड़ रहा है ($attemptNumber/$MAX_RECONNECT_ATTEMPTS)..."
        }

    fun gaveUpMessageHi(closeCode: Int): String =
        "कनेक्शन $MAX_RECONNECT_ATTEMPTS प्रयासों के बाद टूट गया (कोड $closeCode)। इंटरनेट जाँचकर दोबारा कनेक्ट करें।"
}

/**
 * Quiet Smart Narration rules (new DEFAULT mode for MYRAA):
 * - Intermediate steps (`editing`, `status`, `tool`, `question`) stay completely SILENT.
 * - Speaks ONLY when a task starts ("मैं यह काम शुरू कर रही हूँ।") and when it finishes or fails.
 */
object QuietNarrationRules {
    const val MODE_QUIET = "quiet"
    const val MODE_IMPORTANT = "important"
    const val MODE_ALL = "all"
    const val MODE_OFF = "off"

    const val START_PHRASE_HI = "मैं यह काम शुरू कर रही हूँ।"
    const val DONE_PHRASE_HI = "काम पूरा हो गया।"
    const val ERROR_PHRASE_HI = "काम में त्रुटि आई है।"

    fun shouldSpeak(modeId: String, eventKind: String): Boolean {
        val kind = eventKind.trim().lowercase()
        return when (modeId.trim().lowercase()) {
            MODE_OFF -> false
            MODE_ALL -> true
            MODE_IMPORTANT -> kind == "started" || kind == "completed" || kind == "failed" || kind == "error" || kind == "question"
            // Default: QUIET Smart Narration
            else -> kind == "started" || kind == "completed" || kind == "failed" || kind == "error"
        }
    }

    /** Prevents noisy intermediate tool/edit spam from interrupting live Gemini Voice in Quiet mode. */
    fun shouldRelayToLiveModel(modeId: String, eventKind: String): Boolean {
        val kind = eventKind.trim().lowercase()
        return when (modeId.trim().lowercase()) {
            MODE_ALL -> true
            MODE_OFF -> false
            MODE_IMPORTANT -> kind == "started" || kind == "completed" || kind == "failed" || kind == "error" || kind == "question"
            else -> kind == "started" || kind == "completed" || kind == "failed" || kind == "error"
        }
    }

    fun formatQuietSpokenText(eventKind: String, errorDetail: String = ""): String {
        return when (eventKind.trim().lowercase()) {
            "started" -> START_PHRASE_HI
            "completed" -> DONE_PHRASE_HI
            "failed", "error" -> {
                val clean = errorDetail.trim().take(80)
                if (clean.isNotEmpty()) "$ERROR_PHRASE_HI $clean।" else ERROR_PHRASE_HI
            }
            else -> ""
        }
    }
}

/**
 * Hands-Free Voice Loop + Voice-Only Clean Mode rules:
 * - Listens on mic tap, auto-sends after ~2 seconds of silence, and speaks replies back automatically.
 * - Live auto-typing stays OFF by default (saves screen space, 4 GB RAM, and storage).
 */
object HandsFreeVoiceRules {
    const val DEFAULT_SILENCE_AUTO_SEND_MS = 2_000L
    const val MIN_SILENCE_AUTO_SEND_MS = 1_200L
    const val MAX_SILENCE_AUTO_SEND_MS = 4_000L

    fun clampSilenceMs(rawMs: Long): Long =
        rawMs.coerceIn(MIN_SILENCE_AUTO_SEND_MS, MAX_SILENCE_AUTO_SEND_MS)

    fun shouldPersistTranscript(saveTranscriptToChat: Boolean): Boolean = saveTranscriptToChat

    fun shouldDisplayLiveTyping(saveTranscriptToChat: Boolean): Boolean = saveTranscriptToChat

    fun isValidUtteranceToSend(rawText: String): Boolean = rawText.trim().length >= 2

    fun statusLabelHi(phase: String): String = when (phase.trim().lowercase()) {
        "listening" -> "सुन रही हूँ..."
        "thinking" -> "सोच रही हूँ..."
        "speaking" -> "बोल रही हूँ..."
        else -> "माइक तैयार"
    }
}
