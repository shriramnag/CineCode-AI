package ai.antigem.myraa

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Free Natural Hindi Voice Layer for MYRAA & CineCode-AI.
 *
 * Uses only official, documented, 100% free tiers (zero paid APIs, zero undocumented bypasses):
 * 1) Official Google AI Studio Gemini Free TTS (`gemini-2.5-flash-preview-tts`, voice `Aoede`)
 *    when the user has their own free Gemini key configured and is online.
 * 2) Automatic High-Quality / Neural Android `hi-IN` Voice Selector + natural Hindi prosody
 *    (`rate=0.94f`, `pitch=1.03f`, Devanagari `।` sentence pauses) — 100% offline & unlimited.
 */
object MyraaNaturalVoice {
    const val GEMINI_TTS_MODEL = "gemini-2.5-flash-preview-tts"
    const val DEFAULT_GEMINI_VOICE = "Zephyr"
    const val DEFAULT_NATURAL_RATE = 0.98f
    const val DEFAULT_NATURAL_PITCH = 1.02f

    /**
     * Maps each Antigravity voice picker personality (`Fola`, `Arlo`, `Cleo`, etc.) to the closest
     * official free Google AI Studio Gemini TTS prebuilt voice (100% free tier, zero paid billing).
     *
     * Note: Antigravity's `/voice/ws` protocol (`Voice.proto`) only supports live two-way mic calls,
     * not standalone text-to-speech synthesis.
     */
    fun mapAgyVoiceToGeminiVoice(agyVoiceName: String): String = when (agyVoiceName.trim().lowercase(Locale.ROOT)) {
        "fola" -> "Zephyr"   // clear & friendly
        "arlo" -> "Orus"     // confident & clear
        "cleo" -> "Aoede"    // warm & engaging
        "finn" -> "Puck"     // warm & approachable
        "gero" -> "Charon"   // clear & calm
        "lora" -> "Leda"     // clear & smooth
        "neno" -> "Fenrir"   // deep & velvety
        "olin" -> "Kore"     // light & precise
        "tari" -> "Despina"  // confident & clear
        else -> DEFAULT_GEMINI_VOICE
    }

    /** Computes a clean natural speech rate aligned with the user's Antigravity voice speed (`1.0x` default). */
    fun naturalRateForHindi(
        selectedAgySpeed: Double,
        configuredTtsRate: Float,
        isHindi: Boolean
    ): Float {
        val agy = selectedAgySpeed.toFloat().coerceIn(0.75f, 2.0f)
        // Honor non-default Antigravity speed immediately (e.g., 1.25x, 1.5x); default 1.0x stays crisp & smooth.
        val base = if (kotlin.math.abs(configuredTtsRate - 1.0f) >= 0.04f) configuredTtsRate else agy
        return if (isHindi && kotlin.math.abs(base - 1.0f) < 0.03f) DEFAULT_NATURAL_RATE else base.coerceIn(0.6f, 2.0f)
    }

    private const val GEMINI_TTS_COOLDOWN_MS = 90_000L
    @Volatile private var geminiTtsCooldownUntilMs = 0L
    @Volatile var lastActiveVoiceBadge: String = "HD Hindi · Free"
        private set

    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Returns true when [text] contains any Devanagari character (U+0900..U+097F). */
    fun containsDevanagari(text: String): Boolean = text.any { it in '\u0900'..'\u097F' }

    /**
     * Splits Hindi/English text on natural sentence stops including Devanagari danda (`।`)
     * so TTS pauses gently instead of rushing whole paragraphs.
     */
    fun splitNaturalHindiSentences(text: String, maxChunkChars: Int = 1200): List<String> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val raw = clean.split(Regex("(?<=[।.!?])\\s+")).filter { it.isNotBlank() }
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        for (part in raw) {
            if (part.length > maxChunkChars) {
                if (sb.isNotEmpty()) {
                    out += sb.toString().trim()
                    sb.clear()
                }
                val words = part.split(' ')
                for (w in words) {
                    if (sb.length + w.length + 1 > maxChunkChars && sb.isNotEmpty()) {
                        out += sb.toString().trim()
                        sb.clear()
                    }
                    sb.append(w.take(maxChunkChars)).append(' ')
                }
            } else {
                if (sb.length + part.length + 1 > maxChunkChars && sb.isNotEmpty()) {
                    out += sb.toString().trim()
                    sb.clear()
                }
                sb.append(part).append(' ')
            }
        }
        if (sb.isNotBlank()) out += sb.toString().trim()
        return out
    }

    /**
     * Scores an installed Android TTS voice for natural-sounding Hindi/Indian speech.
     * Higher score = warmer, clearer, less robotic voice.
     */
    fun scoreHindiVoiceCandidate(
        name: String,
        localeTag: String,
        quality: Int,
        isNetwork: Boolean
    ): Int {
        val n = name.lowercase(Locale.ROOT)
        val loc = localeTag.lowercase(Locale.ROOT)
        var score = 0
        when {
            loc == "hi-in" || loc.startsWith("hi-in") -> score += 100
            loc.startsWith("hi") -> score += 80
            loc == "en-in" -> score += 25
            else -> return -1
        }
        score += (quality.coerceIn(0, 600) / 10)
        if (isNetwork) score += 22
        if (n.contains("neural") || n.contains("wavenet") || n.contains("studio")) score += 35
        // Google TTS natural Hindi female voices (warmest conversational tone)
        if (n.contains("hie") || n.contains("hic") || n.contains("hid")) score += 14
        if (n.contains("compact") || n.contains("espeak") || n.contains("pico")) score -= 45
        return score
    }

    /** Wraps raw 16-bit PCM bytes (returned by Gemini TTS) into a valid playable RIFF/WAVE file. */
    fun buildWavBytes(
        pcm: ByteArray,
        sampleRate: Int = 24_000,
        channels: Int = 1,
        bitsPerSample: Int = 16
    ): ByteArray {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = channels * (bitsPerSample / 8)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + pcm.size)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1.toShort()) // PCM
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign.toShort())
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(pcm.size)
        return header.array() + pcm
    }

    /**
     * Picks and applies the most natural available Android `hi-IN` voice for Devanagari text,
     * falling back gracefully to user's saved voice or locale.
     */
    fun applyBestNaturalHindiVoice(
        engine: TextToSpeech,
        text: String,
        preferredVoiceName: String,
        configuredLangTag: String,
        configuredRate: Float,
        configuredPitch: Float,
        agyVoiceSpeed: Double = 1.0
    ) {
        val isHindi = containsDevanagari(text) || configuredLangTag.lowercase(Locale.ROOT).startsWith("hi")
        val voices = runCatching { engine.voices.orEmpty() }.getOrDefault(emptyList())
        val explicit = if (preferredVoiceName.isNotBlank()) voices.firstOrNull { it.name == preferredVoiceName } else null

        val chosen: Voice? = explicit ?: if (isHindi && voices.isNotEmpty()) {
            voices
                .map { v ->
                    v to scoreHindiVoiceCandidate(
                        name = v.name,
                        localeTag = v.locale?.toLanguageTag().orEmpty(),
                        quality = v.quality,
                        isNetwork = v.isNetworkConnectionRequired
                    )
                }
                .filter { it.second >= 0 }
                .maxByOrNull { it.second }
                ?.first
        } else {
            null
        }

        if (chosen != null) {
            runCatching { engine.voice = chosen }
            lastActiveVoiceBadge = if (chosen.isNetworkConnectionRequired) "Android HD Hindi (Online)" else "Android HD Hindi (Offline)"
        } else if (isHindi) {
            runCatching { engine.language = Locale.forLanguageTag("hi-IN") }
            lastActiveVoiceBadge = "Android Hindi (Offline)"
        } else if (configuredLangTag.isNotBlank()) {
            runCatching { engine.language = Locale.forLanguageTag(configuredLangTag) }
        }

        // Align speed with user's Antigravity voice preference (default 1.0x -> crisp natural Hindi cadence).
        val effRate = naturalRateForHindi(agyVoiceSpeed, configuredRate, isHindi)
        val effPitch = if (isHindi && kotlin.math.abs(configuredPitch - 1.0f) < 0.03f) DEFAULT_NATURAL_PITCH else configuredPitch
        runCatching {
            engine.setSpeechRate(effRate.coerceIn(0.6f, 2.2f))
            engine.setPitch(effPitch.coerceIn(0.7f, 1.5f))
        }
    }

    /**
     * Synthesizes warm natural Hindi audio via official free Google AI Studio Gemini TTS
     * when a user-supplied Gemini API key is healthy. Returns WAV bytes or null on offline/error/cooldown.
     */
    fun synthesizeGeminiFreeNaturalWav(context: Context, text: String): ByteArray? {
        val now = System.currentTimeMillis()
        if (now < geminiTtsCooldownUntilMs) return null
        val apiKey = runCatching { MyraaApiFallbackManager.resolveHealthyGeminiKey(context).trim() }.getOrDefault("")
        if (apiKey.isBlank()) return null
        val trimmed = text.trim().take(900)
        if (trimmed.isEmpty()) return null
        val agyVoiceName = runCatching {
            ai.antigem.data.voice.AgyVoicePreferences.voice.value.ifBlank { "Fola" }
        }.getOrDefault("Fola")
        val geminiVoice = mapAgyVoiceToGeminiVoice(agyVoiceName)
        val promptPrefix = if (containsDevanagari(trimmed)) {
            "कृपया इसे स्वाभाविक, साफ़ और दोस्ताना भारतीय हिंदी आवाज़ में बिना रुके सामान्य गति से बोलें: "
        } else {
            ""
        }

        return runCatching {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_TTS_MODEL:generateContent?key=$apiKey"
            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", promptPrefix + trimmed))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseModalities", JSONArray().put("AUDIO"))
                        put(
                            "speechConfig",
                            JSONObject().put(
                                "voiceConfig",
                                JSONObject().put(
                                    "prebuiltVoiceConfig",
                                    JSONObject().put("voiceName", geminiVoice)
                                )
                            )
                        )
                    }
                )
            }.toString()

            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.code == 429 || resp.code == 403 || resp.code == 404) {
                    geminiTtsCooldownUntilMs = System.currentTimeMillis() + GEMINI_TTS_COOLDOWN_MS
                    return null
                }
                if (!resp.isSuccessful) {
                    geminiTtsCooldownUntilMs = System.currentTimeMillis() + 30_000L
                    return null
                }
                val root = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                val parts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts") ?: return null
                for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    val mime = inline.optString("mimeType").lowercase(Locale.ROOT)
                    val b64 = inline.optString("data")
                    if (b64.isBlank()) continue
                    val raw = Base64.decode(b64, Base64.DEFAULT)
                    lastActiveVoiceBadge = "$agyVoiceName · Gemini Free ($geminiVoice)"
                    return if (mime.contains("wav")) raw else buildWavBytes(raw, sampleRate = 24_000)
                }
                null
            }
        }.getOrElse {
            geminiTtsCooldownUntilMs = System.currentTimeMillis() + 30_000L
            null
        }
    }

    fun activeVoiceBadge(context: Context): String {
        val hasKey = runCatching { MyraaApiFallbackManager.resolveHealthyGeminiKey(context).isNotBlank() }.getOrDefault(false)
        val agyVoiceName = runCatching {
            ai.antigem.data.voice.AgyVoicePreferences.voice.value.ifBlank { "Fola" }
        }.getOrDefault("Fola")
        val geminiVoice = mapAgyVoiceToGeminiVoice(agyVoiceName)
        return if (hasKey && System.currentTimeMillis() >= geminiTtsCooldownUntilMs) {
            "$agyVoiceName · Gemini Free ($geminiVoice)"
        } else {
            lastActiveVoiceBadge
        }
    }
}
