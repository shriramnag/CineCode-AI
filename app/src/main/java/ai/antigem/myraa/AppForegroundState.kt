package ai.antigem.myraa

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * Pure JVM-testable rules for CineCode-AI Battery & Thermal Saver mode (4 GB RAM / low-heat UI).
 *
 * - Keeps the exact visual Gold/Cyan glass design using a calm **Static Subtle Glow** (`0f`).
 * - Disables infinite rotating/pulsing border loops to save GPU/CPU cycles and battery.
 * - Pauses polling timers & UI tickers whenever the app enters `ON_STOP` (background / screen off).
 */
object BatterySaverRules {
    const val ENABLE_INFINITE_GLOW_SWEEP = false
    const val STATIC_GLOW_PHASE = 0f
    const val STATIC_ACTIVE_DOT_ALPHA = 0.92f
    const val STATIC_IDLE_DOT_ALPHA = 0.58f
    const val STATIC_GLOW_BORDER_ALPHA = 0.72f
    const val IDLE_SERVICE_POLL_MS = 750L
    const val ACTIVE_MONITOR_POLL_MS = 1_800L
    const val IDLE_MONITOR_POLL_MS = 6_000L
    const val ACTIVE_GIT_CHECK_INTERVAL_MS = 10_000L
    const val IDLE_GIT_CHECK_INTERVAL_MS = 30_000L
    const val STALE_BACKGROUND_IDLE_MS = 60_000L
    const val STALE_OTHER_TASK_IDLE_MS = 5L * 60L * 1000L
    const val WAKE_LOCK_TIMEOUT_MS = 10L * 60L * 1000L

    /**
     * Single-Active Chat Focus guard:
     * - When the open chat is actively generating, hide/skip background entries from other chats
     *   so only ONE chat drives live monitoring and UI updates (reduces heat & battery drain).
     * - When the open chat is idle, automatically ignore forgotten tasks stale for >= 5 minutes.
     */
    fun shouldIncludeOtherTaskAsRunning(
        openChatId: String,
        openChatActivelyRunning: Boolean,
        taskId: String,
        taskUpdatedAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (openChatId.isNotEmpty() && openChatId == taskId) return true
        if (openChatActivelyRunning) return false
        return (nowMs - taskUpdatedAtMs) < STALE_OTHER_TASK_IDLE_MS
    }

    /**
     * Optional Auto-Stop Others toggle: when ON and the open chat is actively generating,
     * stops other running background chat tasks once so only ONE chat consumes CPU/battery.
     */
    fun shouldAutoStopOtherTasks(
        autoStopEnabled: Boolean,
        openChatId: String,
        openChatActivelyRunning: Boolean,
        otherRunningTaskCount: Int
    ): Boolean = autoStopEnabled &&
        openChatId.isNotEmpty() &&
        openChatActivelyRunning &&
        otherRunningTaskCount > 0

    /** Adaptive monitor polling interval: calmer 6s when idle to cut CPU heat & battery drain. */
    fun monitorPollIntervalMs(isActiveWork: Boolean): Long =
        if (isActiveWork) ACTIVE_MONITOR_POLL_MS else IDLE_MONITOR_POLL_MS

    /** Adaptive `git status` subprocess interval: avoids spawning git every 3s when idle. */
    fun gitCheckIntervalMs(isActiveWork: Boolean): Long =
        if (isActiveWork) ACTIVE_GIT_CHECK_INTERVAL_MS else IDLE_GIT_CHECK_INTERVAL_MS

    /** Hold CPU WakeLock ONLY while wake-word listening or an active voice turn requires it. */
    fun shouldHoldWakeLock(wakeWordEnabled: Boolean, voiceActive: Boolean): Boolean =
        wakeWordEnabled || voiceActive

    /**
     * Suppresses stuck `AGY: Background...` / `Active` status when a chat already ended with a
     * finished assistant reply (or an orphan stale tool flag older than 60s).
     */
    fun isStaleBackgroundState(
        curActive: Boolean,
        lastMsgIsFinishedAssistantReply: Boolean,
        lastMsgHasRunningTool: Boolean,
        hasActiveTimerCountdown: Boolean,
        ageMs: Long
    ): Boolean {
        if (curActive || hasActiveTimerCountdown) return false
        if (lastMsgIsFinishedAssistantReply && !lastMsgHasRunningTool) return true
        return ageMs >= STALE_BACKGROUND_IDLE_MS
    }

    /** Returns `0f` (calm static subtle glow) whenever infinite sweep animations are disabled. */
    fun glowPhaseFor(
        requestedEnabled: Boolean,
        sweepAllowed: Boolean = ENABLE_INFINITE_GLOW_SWEEP
    ): Float = if (requestedEnabled && sweepAllowed) 0.5f else STATIC_GLOW_PHASE

    /** Returns static alpha value instead of infinite pulse animations. */
    fun dotAlphaFor(active: Boolean): Float =
        if (active) STATIC_ACTIVE_DOT_ALPHA else STATIC_IDLE_DOT_ALPHA

    /** UI countdowns, status pollers, and typing tickers run ONLY while app is visible (`ON_START`). */
    fun shouldRunUiTimer(isAppInForeground: Boolean): Boolean = isAppInForeground

    /**
     * Background service monitor runs while the app is visible, while wake-word mode is explicitly
     * enabled, or while an active voice turn is in progress. Otherwise pauses completely at 0% CPU.
     */
    fun shouldPollBackgroundService(
        isAppInForeground: Boolean,
        wakeWordEnabled: Boolean,
        voiceActive: Boolean
    ): Boolean = isAppInForeground || wakeWordEnabled || voiceActive

    /** Deduplicates notification updates so `NotificationManager.notify` is never spammed when unchanged. */
    fun shouldPostNotification(previousText: String, nextText: String): Boolean =
        nextText.isNotBlank() && nextText != previousText
}

/**
 * Process-wide lifecycle visibility flag updated by `MainActivity`'s `ON_START` / `ON_STOP` observer.
 *
 * Polling coroutines suspend on [awaitForeground] (zero busy-wait, 0% CPU) while backgrounded
 * or when the screen is off, and resume instantaneously when the user returns to the app.
 */
object AppForegroundState {
    private val _isForeground = MutableStateFlow(true)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    fun setForeground(visible: Boolean) {
        _isForeground.value = visible
    }

    /** Suspends cleanly until the app is back in the foreground (`ON_START`). */
    suspend fun awaitForeground() {
        if (!_isForeground.value) {
            _isForeground.first { it }
        }
    }
}
