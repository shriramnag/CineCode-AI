package ai.antigem.myraa

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import ai.antigem.data.jarvis.JarvisVoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Module 5: Turbo Streaming TTS & Hindi-Normalized Speech Pipeline.
 *
 * Streams Gemini SSE responses delta-by-delta, splits text cleanly on sentence boundaries,
 * normalizes Hindi/Hinglish numbers, symbols, and abbreviations, and immediately begins speaking
 * Sentence #1 through [JarvisVoice] while remaining sentences continue streaming in the background.
 */
object MyraaStreamingVoice {
    private const val TAG = "MyraaStreamingVoice"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeSpeakJob: Job? = null

    data class StreamTurnResult(
        val ok: Boolean,
        val fullReply: String,
        val streamedSentences: Int,
        val providerUsed: String = ""
    )

    /** Normalizes any plain response text and speaks it sentence-by-sentence via [JarvisVoice]. */
    suspend fun speakNormalized(text: String, wait: Boolean = false) {
        val clean = MyraaHindiNormalizer.normalizeForTts(text)
        if (clean.isBlank()) return
        JarvisVoice.speak(clean, wait = wait)
    }

    /** Stops ongoing TTS playback cleanly (barge-in or user stop command). */
    fun stopAll() {
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        JarvisVoice.stop()
    }

    /**
     * Arushi audio-output diagnostic: plays a smooth 440Hz reference tone (~450ms @ 24kHz PCM16)
     * directly through Android [AudioTrack] so output routing & speaker volume can be isolated cleanly.
     */
    suspend fun playTestSpeakerTone440Hz(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val sampleRate = 24_000
            val count = (sampleRate * 0.45).toInt()
            val pcm = ShortArray(count)
            val fadeSamples = (sampleRate * 0.03).toInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val env = when {
                    i < fadeSamples -> i.toDouble() / fadeSamples
                    i > count - fadeSamples -> (count - i).toDouble() / fadeSamples
                    else -> 1.0
                }
                val sample = kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / sampleRate) * 0.35 * env
                pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
            }
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(pcm.size * 2)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                track.write(pcm, 0, pcm.size)
                track.play()
                kotlinx.coroutines.delay(500L)
                track.stop()
            } finally {
                track.release()
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Runs a multi-round Gemini conversation with:
     * 1) [MyraaMemoryStore] lightweight persistent context injected automatically
     * 2) [MyraaApiFallbackManager] zero-downtime key/model rotation (SSE + OpenAI-compat fallback)
     * 3) Immediate sentence-by-sentence TTS playback via [MyraaHindiNormalizer] + [JarvisVoice]
     */
    suspend fun runStreamingTurnAndSpeak(
        context: Context,
        userText: String,
        extraScreenContext: String = ""
    ): StreamTurnResult = withContext(Dispatchers.IO) {
        JarvisVoice.init(context)
        MyraaMemoryStore.init(context)
        val cleanInput = MyraaHindiNormalizer.normalizeSttInput(userText)
        val memoryContext = MyraaMemoryStore.buildLightweightPromptContext(context, cleanInput)

        val activeBoss = MyraaMemoryStore.getActiveBossName(context)
        val sysPrompt = buildString {
            appendLine("You are MYRAA, created, coded, and owned by Shri Ram Nag (Shriram Nag / @shriramnag) after nearly 5 years of day-and-night development inside CineCode-AI.")
            appendLine("PERMANENT IDENTITY RULE: Always address the user strictly as \"$activeBoss\" (default: Shri Ram Nag Boss). Another user may customize their calling name, but Shri Ram Nag always remains your permanent 5-year creator and owner.")
            if (memoryContext.isNotBlank()) appendLine(memoryContext)
            if (extraScreenContext.isNotBlank()) appendLine("VISIBLE SCREEN CONTEXT:\n${extraScreenContext.take(900)}")
            appendLine(MyraaAgentMonitor.buildGeminiContextText())
            appendLine("Keep answers concise (1 to 3 clear spoken Hindi/Devanagari sentences unless detailed help is requested).")
        }

        val toolsArr = JSONArray().put(
            JSONObject().put("functionDeclarations", MyraaNativeBridge.buildCineCodeDeclarationsArray())
        )
        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", cleanInput.ifBlank { userText })))
        )

        val speechQueue = Channel<String>(Channel.UNLIMITED)
        var sentencesSpoken = 0
        val playerJob = scope.launch {
            for (sentence in speechQueue) {
                val normalized = MyraaHindiNormalizer.normalizeForTts(sentence)
                if (normalized.isNotBlank()) {
                    JarvisVoice.speak(normalized, wait = true)
                }
            }
        }
        activeSpeakJob = playerJob

        val fullReplyBuilder = StringBuilder()
        var usedProvider = ""

        try {
            for (round in 0 until 4) {
                val reqJson = JSONObject()
                    .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
                    .put("contents", contents)
                    .put("tools", toolsArr)

                val sseOpen = MyraaApiFallbackManager.openGeminiSseStream(context, reqJson)
                val fnCalls = ArrayList<JSONObject>()
                val roundModelParts = JSONArray()
                val roundText = StringBuilder()

                if (sseOpen.ok && sseOpen.response?.body != null) {
                    usedProvider = sseOpen.slot?.label ?: "Gemini SSE"
                    val splitter = MyraaHindiNormalizer.SentenceStreamBuffer()
                    sseOpen.response.use { resp ->
                        val source = resp.body!!.source()
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val dataPayload = line.removePrefix("data:").trim()
                            if (dataPayload.isEmpty() || dataPayload == "[DONE]") continue

                            val chunkObj = runCatching { JSONObject(dataPayload) }.getOrNull() ?: continue
                            val parts = chunkObj.optJSONArray("candidates")
                                ?.optJSONObject(0)
                                ?.optJSONObject("content")
                                ?.optJSONArray("parts")
                                ?: continue

                            for (i in 0 until parts.length()) {
                                val part = parts.optJSONObject(i) ?: continue
                                roundModelParts.put(part)
                                val fc = part.optJSONObject("functionCall")
                                if (fc != null) fnCalls.add(fc)
                                val textDelta = part.optString("text", "")
                                if (textDelta.isNotEmpty()) {
                                    roundText.append(textDelta)
                                    // Stream sentences immediately if no functionCall interrupted this turn.
                                    if (fnCalls.isEmpty()) {
                                        for (ready in splitter.append(textDelta)) {
                                            sentencesSpoken++
                                            speechQueue.trySend(ready)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (fnCalls.isEmpty()) {
                        for (tail in splitter.flush()) {
                            sentencesSpoken++
                            speechQueue.trySend(tail)
                        }
                    }
                } else {
                    // Fallback transparently to pooled REST (including backup keys or OpenAI-compatible slots).
                    val rest = MyraaApiFallbackManager.callGenerateContent(context, reqJson)
                    if (!rest.ok || rest.responseJson == null) break
                    usedProvider = rest.usedSlotLabel
                    val parts = rest.responseJson.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?: break
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        roundModelParts.put(part)
                        val fc = part.optJSONObject("functionCall")
                        if (fc != null) fnCalls.add(fc)
                        val txt = part.optString("text", "")
                        if (txt.isNotBlank()) roundText.append(txt).append(' ')
                    }
                    if (fnCalls.isEmpty() && roundText.isNotBlank()) {
                        val splitter = MyraaHindiNormalizer.SentenceStreamBuffer()
                        for (ready in splitter.append(roundText.toString())) {
                            sentencesSpoken++
                            speechQueue.trySend(ready)
                        }
                        for (tail in splitter.flush()) {
                            sentencesSpoken++
                            speechQueue.trySend(tail)
                        }
                    }
                }

                if (roundModelParts.length() > 0) {
                    contents.put(
                        JSONObject()
                            .put("role", "model")
                            .put("parts", roundModelParts)
                    )
                }

                if (fnCalls.isEmpty()) {
                    fullReplyBuilder.append(roundText.toString().trim())
                    break
                }

                val fnResponseParts = JSONArray()
                for (fc in fnCalls) {
                    val fnName = fc.optString("name")
                    val fnArgs = fc.optJSONObject("args") ?: JSONObject()
                    val out = MyraaNativeBridge.executeCineCodeTool(context, fnName, fnArgs)
                    fnResponseParts.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject()
                                .put("name", fnName)
                                .put("response", JSONObject().put("output", out))
                        )
                    )
                }
                contents.put(JSONObject().put("role", "user").put("parts", fnResponseParts))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Streaming voice turn exception: ${e.message}")
        } finally {
            speechQueue.close()
        }

        val reply = fullReplyBuilder.toString().trim()
        // Wait only lightly so background coroutine drains queue in order.
        if (reply.isNotBlank() && sentencesSpoken == 0) {
            sentencesSpoken = 1
            JarvisVoice.speak(MyraaHindiNormalizer.normalizeForTts(reply), wait = false)
        } else {
            runCatching { playerJob.join() }
        }
        StreamTurnResult(
            ok = reply.isNotBlank(),
            fullReply = reply,
            streamedSentences = sentencesSpoken,
            providerUsed = usedProvider
        )
    }

    /** Pure helper extracting spoken sentences from an arbitrary full response string. */
    fun splitSentencesForStreaming(fullText: String): List<String> {
        val buffer = MyraaHindiNormalizer.SentenceStreamBuffer()
        val out = ArrayList<String>()
        out.addAll(buffer.append(fullText))
        out.addAll(buffer.flush())
        return out
    }
}
