package ai.antigem.myraa

import android.content.Context
import android.util.Base64
import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.ui.browser.BrowserSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Hybrid Free Multi-Character Voice Studio + Speech-to-Text + KikiVoice.ai Helper for CineCode-AI & MYRAA.
 *
 * Combines:
 * 1. Google AI Studio Gemini Free TTS (`gemini-2.5-flash-preview-tts`) for single and multi-speaker dialogues
 *    (boy, girl, elderly, child, narrator) using the encrypted Gemini API key already saved in [MyraaNativeBridge].
 * 2. Google AI Studio Gemini Audio Understanding / Speech-to-Text (`gemini-2.5-flash`) for scene-timed
 *    transcription of recorded/cloned voice clips (without ever burning subtitles onto video frames).
 * 3. Built-in CineCode Browser + Clipboard integration for `kikivoice.ai` plus automatic folder scanning for
 *    downloaded cloned/custom voices (`shriram_cloned_voice_sample.mp3`, Downloads, `user_voice/characters`).
 */
object MyraaVoiceStudio {

    const val TTS_MODEL = "gemini-2.5-flash-preview-tts"
    const val STT_MODEL = "gemini-2.5-flash"
    const val KIKIVOICE_URL = "https://kikivoice.ai"
    const val DEFAULT_PCM_RATE = 24_000

    enum class CharacterRole(
        val id: String,
        val label: String,
        val voiceName: String,
        val stylePrompt: String
    ) {
        HERO_SHRIRAM(
            id = "shriram",
            label = "श्रीराम / हीरो",
            voiceName = "Orus",
            stylePrompt = "Speak in a confident, warm, natural Indian Hindi narrator voice with realistic human pacing."
        ),
        GIRL(
            id = "girl",
            label = "लड़की",
            voiceName = "Aoede",
            stylePrompt = "Speak naturally as a young Indian woman in clear expressive Hindi."
        ),
        YOUNG_FEMALE(
            id = "young_girl",
            label = "युवती / बहन",
            voiceName = "Leda",
            stylePrompt = "Speak in a youthful, bright young female Hindi voice with smooth storytelling flow."
        ),
        BOY(
            id = "boy",
            label = "लड़का",
            voiceName = "Puck",
            stylePrompt = "Speak naturally as an upbeat, energetic young Indian man in Hindi."
        ),
        ELDERLY(
            id = "elderly",
            label = "बुजुर्ग",
            voiceName = "Charon",
            stylePrompt = "Speak in a calm, deep, wise 70-year-old grandfather Indian Hindi voice, slightly slower and warm."
        ),
        CHILD(
            id = "child",
            label = "बच्चा",
            voiceName = "Zephyr",
            stylePrompt = "Speak innocently and cheerfully in a bright young child's Hindi voice."
        ),
        WOMAN_FIRM(
            id = "woman_firm",
            label = "महिला / गंभीर",
            voiceName = "Kore",
            stylePrompt = "Speak in a composed, clear adult Indian woman Hindi voice."
        ),
        DRAMATIC_MALE(
            id = "dramatic_male",
            label = "दमदार पुरुष",
            voiceName = "Fenrir",
            stylePrompt = "Speak in an engaging, dramatic Indian Hindi storytelling voice."
        );

        companion object {
            fun fromInput(raw: String?): CharacterRole {
                val q = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return when {
                    q.contains("बच्च") || q.contains("child") || q.contains("kid") || q.contains("nanna") -> CHILD
                    q.contains("बुजुर्ग") || q.contains("दादा") || q.contains("बाबा") || q.contains("elder") || q.contains("old") || q.contains("charon") -> ELDERLY
                    q.contains("किशोर") || q.contains("युवती") || q.contains("बहन") || q.contains("leda") -> YOUNG_FEMALE
                    q.contains("लड़की") || q.contains("girl") || q.contains("female") || q.contains("woman") || q.contains("aoede") -> GIRL
                    q.contains("महिला") || q.contains("kore") -> WOMAN_FIRM
                    q.contains("दमदार") || q.contains("vill") || q.contains("fenrir") -> DRAMATIC_MALE
                    q.contains("लड़का") || q.contains("boy") || q.contains("man") || q.contains("male") || q.contains("puck") -> BOY
                    else -> HERO_SHRIRAM
                }
            }
        }
    }

    data class SpeakerLine(
        val speaker: String,
        val role: CharacterRole,
        val text: String
    )

    data class VoiceStudioState(
        val busy: Boolean = false,
        val latestAudioPath: String = "",
        val lastMessage: String = "",
        val isError: Boolean = false,
        val updatedAt: Long = 0L
    )

    private val AUDIO_EXTS = setOf("wav", "mp3", "m4a", "aac", "ogg", "opus")
    private val _state = MutableStateFlow(VoiceStudioState())
    val state: StateFlow<VoiceStudioState> = _state.asStateFlow()

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private fun appContext(): Context? =
        if (JarvisController.isAttached) JarvisController.app else null

    private fun voicesDir(): File {
        val ctx = appContext()
        val ws = MyraaAgentMonitor.activeWorkspacePath()
        val dir = when {
            ws != null -> File(ws, ".cinecode_video/voices")
            ctx != null -> File(LocalEnvironmentManager.getHomeDir(ctx), "projects/user_voice/generated")
            else -> File("/sdcard/Movies/CineCode/voices")
        }
        dir.mkdirs()
        return dir
    }

    /**
     * Converts raw signed 16-bit little-endian linear PCM bytes (24 kHz mono by default from Gemini TTS)
     * into a standard playable RIFF/WAVE `.wav` byte array with zero external dependencies.
     */
    fun pcmToWavBytes(
        pcmData: ByteArray,
        sampleRate: Int = DEFAULT_PCM_RATE,
        channels: Int = 1,
        bitsPerSample: Int = 16
    ): ByteArray {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()
        val totalAudioLen = pcmData.size
        val totalDataLen = totalAudioLen + 36

        val out = ByteArrayOutputStream(44 + totalAudioLen)
        val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put("RIFF".toByteArray(Charsets.US_ASCII))
        hdr.putInt(totalDataLen)
        hdr.put("WAVE".toByteArray(Charsets.US_ASCII))
        hdr.put("fmt ".toByteArray(Charsets.US_ASCII))
        hdr.putInt(16) // PCM subchunk size
        hdr.putShort(1.toShort()) // AudioFormat = 1 (PCM)
        hdr.putShort(channels.toShort())
        hdr.putInt(sampleRate)
        hdr.putInt(byteRate)
        hdr.putShort(blockAlign)
        hdr.putShort(bitsPerSample.toShort())
        hdr.put("data".toByteArray(Charsets.US_ASCII))
        hdr.putInt(totalAudioLen)
        out.write(hdr.array())
        out.write(pcmData)
        return out.toByteArray()
    }

    /**
     * Parses a multi-speaker dialogue script formatted like `"राहुल: नमस्ते!\nप्रिया: कैसे हो?"`
     * cleanly into structured speaker-role turns.
     */
    fun parseDialogueLines(
        scriptText: String,
        roleMap: Map<String, CharacterRole> = emptyMap(),
        defaultRole: CharacterRole = CharacterRole.HERO_SHRIRAM
    ): List<SpeakerLine> {
        val out = ArrayList<SpeakerLine>()
        for (rawLine in scriptText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val colonIdx = line.indexOf(':')
            if (colonIdx in 1..28) {
                val spk = line.substring(0, colonIdx).trim()
                val body = line.substring(colonIdx + 1).trim()
                if (body.isNotEmpty()) {
                    val role = roleMap[spk]
                        ?: roleMap.entries.firstOrNull { it.key.equals(spk, ignoreCase = true) }?.value
                        ?: CharacterRole.fromInput(spk)
                    out.add(SpeakerLine(speaker = spk, role = role, text = body))
                    continue
                }
            }
            out.add(SpeakerLine(speaker = "Narrator", role = defaultRole, text = line))
        }
        return out
    }

    /**
     * Pure request builder for Google AI Studio `gemini-2.5-flash-preview-tts`.
     * Uses `multiSpeakerVoiceConfig` automatically when 2+ distinct speakers exist in the script,
     * saving free-tier daily requests!
     */
    fun buildGeminiTtsRequestJson(
        scriptText: String,
        primaryRole: CharacterRole = CharacterRole.HERO_SHRIRAM,
        roleOverrides: Map<String, CharacterRole> = emptyMap(),
        styleDirective: String? = null
    ): JSONObject {
        val parsed = parseDialogueLines(scriptText, roleOverrides, primaryRole)
        val distinctSpeakers = parsed.distinctBy { it.speaker.lowercase(Locale.ROOT) }

        val speechConfig = JSONObject()
        val promptBody: String

        if (distinctSpeakers.size >= 2) {
            val spkConfigs = JSONArray()
            // Gemini multi-speaker supports mapping speakers clearly; reuse first two or unique voices cleanly
            distinctSpeakers.take(4).forEach { entry ->
                spkConfigs.put(
                    JSONObject()
                        .put("speaker", entry.speaker)
                        .put(
                            "voiceConfig",
                            JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", entry.role.voiceName))
                        )
                )
            }
            speechConfig.put("multiSpeakerVoiceConfig", JSONObject().put("speakerVoiceConfigs", spkConfigs))
            val hints = distinctSpeakers.joinToString("; ") { "${it.speaker}: ${it.role.stylePrompt}" }
            promptBody = buildString {
                append("Read the following realistic Hindi dialogue naturally with human emotion (")
                append(hints)
                if (!styleDirective.isNullOrBlank()) append("; ").append(styleDirective.trim())
                appendLine("):")
                parsed.forEach { appendLine("${it.speaker}: ${it.text}") }
            }.trim()
        } else {
            speechConfig.put(
                "voiceConfig",
                JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", primaryRole.voiceName))
            )
            promptBody = buildString {
                append(styleDirective?.takeIf { it.isNotBlank() } ?: primaryRole.stylePrompt)
                append(" Speak naturally in fluent Hindi without robotic tone:\n")
                append(scriptText.trim())
            }
        }

        return JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", promptBody)))
                )
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put("speechConfig", speechConfig)
            )
    }

    /**
     * Calls Google AI Studio Free TTS (`gemini-2.5-flash-preview-tts`) to synthesize realistic Hindi
     * voiceover audio (`.wav`), and optionally attaches it to a scene in `edit_plan.json`.
     */
    suspend fun generateCharacterVoiceJson(
        text: String,
        role: String? = null,
        speakersJson: String? = null,
        styleNote: String? = null,
        outputPath: String? = null,
        attachToScene: Int? = null,
        planPath: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext JSONObject().put("ok", false).put("error", "Provide Hindi dialogue/narration text to generate audio.")
        }
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App context is not attached.")
        val apiKey = MyraaNativeBridge.readSavedGeminiKey(ctx)
        if (apiKey.isBlank()) {
            return@withContext JSONObject().put("ok", false).put("error", "Gemini API key not configured. Open MYRAA API Setup or use KikiVoice.ai button.")
        }

        val primaryRole = CharacterRole.fromInput(role)
        val overrides = HashMap<String, CharacterRole>()
        if (!speakersJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(speakersJson)
                obj.keys().forEach { k -> overrides[k] = CharacterRole.fromInput(obj.optString(k)) }
            }
        }

        _state.value = _state.value.copy(
            busy = true,
            lastMessage = "Generating ${primaryRole.label} voice...",
            isError = false,
            updatedAt = System.currentTimeMillis()
        )

        val payload = buildGeminiTtsRequestJson(
            scriptText = cleanText,
            primaryRole = primaryRole,
            roleOverrides = overrides,
            styleDirective = styleNote
        )
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$TTS_MODEL:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val respResult = runCatching {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val hint = if (resp.code == 429) {
                        "Google AI Studio free TTS daily/minute limit reached (429). Use KikiVoice.ai in Browser or retry shortly."
                    } else {
                        "Gemini TTS HTTP ${resp.code}: ${raw.take(220)}"
                    }
                    return@use Result.failure<ByteArray>(IllegalStateException(hint))
                }
                val root = JSONObject(raw)
                val parts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return@use Result.failure<ByteArray>(IllegalStateException("Empty audio response from Gemini TTS."))

                val pcmBuf = ByteArrayOutputStream()
                var sampleRate = DEFAULT_PCM_RATE
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data") ?: continue
                    val mime = inline.optString("mimeType", "")
                    val b64 = inline.optString("data", "")
                    Regex("""rate=(\d+)""").find(mime)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                        sampleRate = it
                    }
                    if (b64.isNotBlank()) {
                        val decoded = Base64.decode(b64, Base64.DEFAULT)
                        pcmBuf.write(decoded)
                    }
                }
                val rawBytes = pcmBuf.toByteArray()
                if (rawBytes.isEmpty()) {
                    return@use Result.failure<ByteArray>(IllegalStateException("Gemini TTS returned no inline PCM audio data."))
                }
                // If already RIFF/WAVE keep as-is, else wrap raw Linear16 PCM with WAV header
                val wavBytes = if (rawBytes.size >= 4 && String(rawBytes, 0, 4, Charsets.US_ASCII) == "RIFF") {
                    rawBytes
                } else {
                    pcmToWavBytes(rawBytes, sampleRate = sampleRate)
                }
                Result.success(wavBytes)
            }
        }.getOrElse { Result.failure(it) }

        return@withContext respResult.fold(
            onSuccess = { wavBytes ->
                val outFile = outputPath?.trim()?.takeIf { it.isNotBlank() }?.let(::File)
                    ?: File(voicesDir(), "voice_${primaryRole.id}_${System.currentTimeMillis()}.wav")
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(wavBytes)

                if (attachToScene != null && attachToScene > 0) {
                    MyraaVideoTools.buildVideoEditPlanJson(
                        sources = emptyList(),
                        planPath = planPath,
                        action = "update_scene",
                        sceneIndex = attachToScene,
                        voiceoverPath = outFile.absolutePath
                    )
                }

                _state.value = VoiceStudioState(
                    busy = false,
                    latestAudioPath = outFile.absolutePath,
                    lastMessage = "Voice ready (${primaryRole.label}): ${outFile.name}",
                    isError = false,
                    updatedAt = System.currentTimeMillis()
                )
                JSONObject().apply {
                    put("ok", true)
                    put("audioPath", outFile.absolutePath)
                    put("role", primaryRole.id)
                    put("voiceName", primaryRole.voiceName)
                    put("bytes", wavBytes.size)
                    put("model", TTS_MODEL)
                    if (attachToScene != null && attachToScene > 0) put("attachedScene", attachToScene)
                }
            },
            onFailure = { e ->
                val msg = e.message ?: "Gemini TTS generation failed"
                _state.value = _state.value.copy(
                    busy = false,
                    lastMessage = msg.take(120),
                    isError = true,
                    updatedAt = System.currentTimeMillis()
                )
                JSONObject().put("ok", false).put("error", msg)
            }
        )
    }

    /**
     * Free Google AI Studio Speech-to-Text (`gemini-2.5-flash`) extracting timestamped spoken lines
     * from any recorded audio or video clip so scenes sync cleanly (never burning on-screen subtitles).
     */
    suspend fun transcribeAudioJson(
        audioPath: String,
        languageHint: String = "Hindi"
    ): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App context not attached.")
        val apiKey = MyraaNativeBridge.readSavedGeminiKey(ctx)
        if (apiKey.isBlank()) {
            return@withContext JSONObject().put("ok", false).put("error", "Gemini API key not configured.")
        }
        val f = File(audioPath.trim())
        if (!f.exists() || !f.isFile) {
            return@withContext JSONObject().put("ok", false).put("error", "Audio file not found: $audioPath")
        }
        if (f.length() > 14_000_000L) {
            return@withContext JSONObject().put("ok", false).put("error", "File too large (${f.length()} bytes > 14MB) for inline STT.")
        }

        val mime = when (f.extension.lowercase(Locale.ROOT)) {
            "wav" -> "audio/wav"
            "m4a", "aac" -> "audio/aac"
            "ogg", "opus" -> "audio/ogg"
            "mp4", "mkv", "webm" -> "video/mp4"
            else -> "audio/mpeg"
        }
        val b64 = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
        val prompt = "Transcribe all spoken dialogue faithfully in $languageHint (Devanagari script when Hindi). " +
            "Return concise JSON with `full_text` and `segments` array [{start_s, end_s, speaker, text}] for timing sync."

        val parts = JSONArray()
            .put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", b64)))
        val payload = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))

        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$STT_MODEL:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return@withContext runCatching {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@use JSONObject().put("ok", false).put("error", "Gemini STT HTTP ${resp.code}: ${raw.take(220)}")
                }
                val txt = JSONObject(raw)
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                val parsed = runCatching { JSONObject(txt) }.getOrNull()
                if (parsed != null) {
                    parsed.put("ok", true).put("source", f.absolutePath)
                } else {
                    JSONObject().put("ok", true).put("source", f.absolutePath).put("transcript", txt)
                }
            }
        }.getOrElse { e ->
            JSONObject().put("ok", false).put("error", e.message ?: "Audio transcription failed")
        }
    }

    /**
     * Copies optional Hindi script cleanly to clipboard and opens `https://kikivoice.ai`
     * right inside CineCode-AI's built-in Browser so the user can use free Voice Cloning / Voice Design.
     */
    suspend fun openKikiVoiceInBrowserJson(scriptToCopy: String? = null): JSONObject {
        val ctx = appContext()
            ?: return JSONObject().put("ok", false).put("error", "App context is not attached.")
        var copied = false
        val txt = scriptToCopy?.trim().orEmpty()
        if (txt.isNotEmpty()) {
            withContext(Dispatchers.Main.immediate) {
                copied = SafeClipboard.copy(ctx, "KikiVoice Hindi Script", txt)
            }
        }
        withContext(Dispatchers.Main.immediate) {
            BrowserSessionManager.instance.openUrl(KIKIVOICE_URL, newTab = true)
        }
        MyraaAgentMonitor.openScreen("BROWSER")
        return JSONObject().apply {
            put("ok", true)
            put("url", KIKIVOICE_URL)
            put("copiedScriptToClipboard", copied)
            put("sampleHint", MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE)
        }
    }

    /**
     * Lists user's cloned voice sample (`shriram_cloned_voice_sample.mp3`), downloaded KikiVoice audio files,
     * and Gemini TTS generated `.wav` files available to attach into `edit_plan.json`.
     */
    suspend fun scanUserVoiceClipsJson(limit: Int = 20): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
        val roots = LinkedHashSet<File>()
        roots.add(File(MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE))
        roots.add(voicesDir())
        ctx?.let { roots.add(File(LocalEnvironmentManager.getHomeDir(it), "projects/user_voice")) }
        listOf("/sdcard/Download", "/sdcard/Music", "/sdcard/Recordings").forEach { roots.add(File(it)) }

        val files = ArrayList<File>()
        roots.forEach { root ->
            if (!root.exists()) return@forEach
            if (root.isFile && root.extension.lowercase(Locale.ROOT) in AUDIO_EXTS) {
                files.add(root)
            } else if (root.isDirectory) {
                root.walkTopDown().maxDepth(2).forEach { f ->
                    if (f.isFile && f.extension.lowercase(Locale.ROOT) in AUDIO_EXTS) files.add(f)
                }
            }
        }

        val arr = JSONArray()
        files.distinctBy { it.absolutePath }
            .sortedByDescending { it.lastModified() }
            .take(limit.coerceIn(1, 40))
            .forEach { f ->
                arr.put(JSONObject().apply {
                    put("name", f.name)
                    put("path", f.absolutePath)
                    put("sizeBytes", f.length())
                    put("lastModified", f.lastModified())
                })
            }

        JSONObject().apply {
            put("ok", true)
            put("count", arr.length())
            put("latestGenerated", _state.value.latestAudioPath)
            put("shriramSampleExists", File(MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE).exists())
            put("clips", arr)
        }
    }
}
