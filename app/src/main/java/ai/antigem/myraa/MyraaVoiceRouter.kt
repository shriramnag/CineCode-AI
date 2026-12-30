package ai.antigem.myraa

import android.content.Context
import ai.antigem.data.jarvis.JarvisVoice
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.voice.AgyVoicePreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Honest 3-tier free voice router for MYRAA & CineCode-AI:
 *   1. FOLA_HUB    — Active Antigravity (`agy`) local hub voice mode (`Fola` by default;
 *                    no separate fee, depends on active hub & Google/AGY quota).
 *   2. GEMINI_TTS  — Google AI Studio free Gemini Live / TTS when API key is configured.
 *   3. OFFLINE_TTS — 100% lifetime free, unlimited, offline Android TTS sanitized via
 *                    [MyraaHindiNormalizer.normalizeForTts].
 */
object MyraaVoiceRouter {

    enum class VoiceTier(val badge: String) {
        FOLA_HUB("Fola · Hub"),
        GEMINI_TTS("Gemini Free"),
        OFFLINE_TTS("Offline Free TTS")
    }

    private val _activeTier = MutableStateFlow(VoiceTier.OFFLINE_TTS)
    val activeTier: StateFlow<VoiceTier> = _activeTier.asStateFlow()

    /** Preferred Antigravity voice name (honors user's picker choice, defaults to Fola). */
    fun preferredAgyVoice(): String =
        AgyVoicePreferences.voice.value.takeIf { it.isNotBlank() } ?: "Fola"

    /** Refreshes the truthful active tier badge shown inside the MYRAA Live Bar. */
    fun refreshActiveTier(context: Context): VoiceTier {
        val hubUrl = runCatching { AuthPreferences.currentHubUrl.trim() }.getOrDefault("")
        val hasLocalHub = hubUrl.isNotBlank() && runCatching {
            AuthPreferences.isLoopbackHost(AuthPreferences.hostOf(hubUrl))
        }.getOrDefault(false)
        val hasGeminiKey = runCatching {
            MyraaApiFallbackManager.resolveHealthyGeminiKey(context).isNotBlank()
        }.getOrDefault(false)

        val tier = when {
            hasLocalHub && !MyraaAgentMonitor.isGeminiLiveConnected -> VoiceTier.FOLA_HUB
            hasGeminiKey -> VoiceTier.GEMINI_TTS
            else -> VoiceTier.OFFLINE_TTS
        }
        _activeTier.value = tier
        return tier
    }

    fun badgeForCurrentState(context: Context): String {
        val tier = refreshActiveTier(context)
        return when (tier) {
            VoiceTier.FOLA_HUB -> "${preferredAgyVoice()} · ${MyraaNaturalVoice.activeVoiceBadge(context)}"
            VoiceTier.GEMINI_TTS -> MyraaNaturalVoice.activeVoiceBadge(context)
            VoiceTier.OFFLINE_TTS -> MyraaNaturalVoice.lastActiveVoiceBadge
        }
    }

    /**
     * One-tap smart barge-in: if MYRAA is currently speaking, silence immediately so
     * the user can talk right away without waiting for playback to end.
     * Returns true if playback was interrupted.
     */
    fun oneTapBargeIn(): Boolean {
        return if (JarvisVoice.speaking.value) {
            JarvisVoice.stop()
            true
        } else {
            false
        }
    }

    /** True when an Antigravity live voice call (`Fola`, `Arlo`, `Cleo`...) is active right now. */
    fun isAgyLiveCallActive(): Boolean = runCatching {
        ai.antigem.data.voice.AgyVoiceCall.state.value.inCall
    }.getOrDefault(false)

    /**
     * Always succeeds free: normalizes Hindi/Hinglish numbers & symbols into smooth Devanagari,
     * skips overlapping playback during an active Antigravity live voice call, and routes through
     * [JarvisVoice] (which tries Fola-matched Gemini Free Natural TTS first, then HD Hindi offline).
     */
    suspend fun speakSmart(context: Context, rawText: String, wait: Boolean = false) {
        if (isAgyLiveCallActive()) return
        val tier = refreshActiveTier(context)
        val clean = MyraaHindiNormalizer.normalizeForTts(rawText)
        if (clean.isBlank()) return
        // Never open a live Antigravity /voice/ws mic call for status notifications (keeps quota & battery safe).
        if (tier == VoiceTier.OFFLINE_TTS || tier == VoiceTier.GEMINI_TTS || tier == VoiceTier.FOLA_HUB) {
            JarvisVoice.speak(clean, wait = wait)
        }
    }
}
