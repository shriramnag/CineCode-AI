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
