package ai.antigem.myraa

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ai.antigem.MainActivity
import ai.antigem.R
import ai.antigem.data.jarvis.AndroidSpeechTranscriber
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.jarvis.JarvisPreferences
import ai.antigem.data.jarvis.JarvisVoice
import ai.antigem.data.security.AppIntentKey
import ai.antigem.data.voice.VoiceCallLauncher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Real foreground microphone + Gemini tool-calling service for MYRAA.
 *
 * Keeps MYRAA reachable while the user is in another screen of CineCode-AI or in another Android app:
 * - Listens continuously for configurable Hindi/English wake phrases (`"Hey Myraa"`, `"हे मायरा"`).
 * - Handles multi-turn Gemini REST function calling using CineCode-AI & DevTools directly in background.
 * - Speaks concise replies through [JarvisVoice] without depending on WebView staying foregrounded.
 */
class MyraaBackgroundService : Service() {

    enum class VoiceState { IDLE, LISTENING, THINKING }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var monitorJob: Job? = null
    private var queryJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var foreground = false

    private var wakeTranscriber: AndroidSpeechTranscriber? = null
    @Volatile private var wakeRunning = false
    @Volatile private var wakeHit = false
    @Volatile private var wakeHeardText = ""
    @Volatile private var wakeLastChangedAt = 0L

    private var activeCapture: AndroidSpeechTranscriber? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foreground && !enterForeground()) {
            synchronized(lock) { pending = false; stopWhenStarted = false }
            MyraaAgentMonitor.setBackgroundConfig(applicationContext, backgroundEnabled = false)
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                MyraaAgentMonitor.setBackgroundConfig(applicationContext, backgroundEnabled = false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TALK -> {
                startOneShotVoiceTurn()
                return START_STICKY
            }
        }

        val stopNow = synchronized(lock) { pending = false; stopWhenStarted.also { stopWhenStarted = false } }
        if (stopNow) {
            stopSelf()
            return START_NOT_STICKY
        }

        acquireWakeLock()
        JarvisVoice.init(applicationContext)
        MyraaAgentMonitor.ensureStarted(applicationContext)

        if (monitorJob == null) {
            monitorJob = scope.launch {
                while (isActive) {
                    pumpWakeAndNotification()
                    delay(350)
                }
            }
        }
        return START_STICKY
    }

    private fun enterForeground(): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        ensureChannel()
        val notif = buildNotification("MYRAA सुन रही है · कहें \"Hey Myraa\" / \"हे मायरा\"")
        return try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            foreground = true
            synchronized(lock) { running = true }
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "enterForeground failed: ${e.message}")
            false
        }
    }

    private fun pumpWakeAndNotification() {
        val st = _voiceState.value
        val jarvisUsingMic = JarvisController.isAttached &&
            JarvisController.phase.value == JarvisController.Phase.LISTENING
        val speakingNow = JarvisVoice.speaking.value
        val liveWsTakingMic = MyraaAgentMonitor.isGeminiLiveConnected && VoiceCallLauncher.appVisible.value
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        val jarvisHoldingWake = JarvisPreferences.enabled.value &&
            JarvisPreferences.voiceAssistant.value &&
            JarvisPreferences.handsFree.value &&
            JarvisPreferences.hotword.value == "phrase"

        val shouldWake = MyraaAgentMonitor.backgroundModeEnabled.value &&
            st == VoiceState.IDLE &&
            hasMic &&
            !jarvisUsingMic &&
            !speakingNow &&
            !liveWsTakingMic &&
            !jarvisHoldingWake

        if (shouldWake && !wakeRunning) {
            startWakeListener()
        } else if (!shouldWake && wakeRunning) {
            stopWakeListener()
        }

        if (wakeHit && System.currentTimeMillis() - wakeLastChangedAt >= 1200L) {
            val captured = wakeHeardText
            wakeHit = false
            wakeHeardText = ""
            stopWakeListener()
            val (_, command) = matchMyraaWakePhrase(captured, MyraaAgentMonitor.wakePhrase.value)
            if (command.length >= 3) {
                runVoiceQuery(applicationContext, command)
            } else {
                startOneShotVoiceTurn()
            }
        }

        val notifText = when (st) {
            VoiceState.LISTENING -> "MYRAA आपकी बात सुन रही है..."
            VoiceState.THINKING -> "MYRAA उत्तर तैयार कर रही है..."
            VoiceState.IDLE -> {
                val snap = MyraaAgentMonitor.snapshot.value
                when {
                    snap.waitingTimerLabel != null -> snap.waitingTimerLabel
                    snap.running.isNotEmpty() -> "${snap.running.first().agent}: ${snap.running.first().detail.take(60)}"
                    else -> "MYRAA बैकग्राउंड में सक्रिय है (\"हे मायरा\" कहें)"
                }
            }
        }
        runCatching {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(notifText))
        }
    }

    private fun startWakeListener() {
        if (wakeRunning) return
        wakeRunning = true
        wakeHit = false
        wakeHeardText = ""
        val transcriber = AndroidSpeechTranscriber(applicationContext) {
            MyraaAgentMonitor.languageMode.value.sttLocale
        }
        wakeTranscriber = transcriber
        val handleText: (String) -> Unit = { txt ->
            val (matched, _) = matchMyraaWakePhrase(txt, MyraaAgentMonitor.wakePhrase.value)
            if (matched) {
                wakeHit = true
                wakeHeardText = txt
                wakeLastChangedAt = System.currentTimeMillis()
            }
        }
        transcriber.startTranscriptionSession(
            scope = scope,
            onPartialText = handleText,
            onFinalText = handleText,
            onError = {
                wakeRunning = false
                wakeTranscriber = null
            }
        )
    }

    private fun stopWakeListener() {
        if (!wakeRunning) return
        wakeRunning = false
        runCatching { wakeTranscriber?.cancelTranscriptionSession() }
        wakeTranscriber = null
    }

    private fun startOneShotVoiceTurn() {
        if (_voiceState.value != VoiceState.IDLE) return
        stopWakeListener()
        queryJob?.cancel()
        queryJob = scope.launch {
            _voiceState.value = VoiceState.LISTENING
            _lastHeard.value = ""
            val greeting = if (MyraaAgentMonitor.languageMode.value == MyraaAgentMonitor.LanguageMode.ENGLISH) {
                "Yes, I'm listening."
            } else {
                "जी बोलिए"
            }
            JarvisVoice.speak(greeting, wait = true)

            val captured = captureSingleUtterance(applicationContext, scope)
            if (captured.isBlank()) {
                _voiceState.value = VoiceState.IDLE
                return@launch
            }
            _lastHeard.value = captured
            executeGeminiRestTurn(applicationContext, captured)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cinecode:myraa_bg").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "MYRAA Background Voice",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps MYRAA wake-word and background agent assistant active."
                    setShowBadge(false)
                }
            )
        }
    }

    private fun buildNotification(text: String): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)

        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_OPEN_MYRAA, true)
            AppIntentKey.sign(this@MyraaBackgroundService, this, AppIntentKey.MYRAA_OPEN)
        }
        val openPi = PendingIntent.getActivity(this, 10, openIntent, flags)

        val talkPi = PendingIntent.getService(
            this,
            11,
            Intent(this, MyraaBackgroundService::class.java).setAction(ACTION_TALK),
            flags
        )
        val stopPi = PendingIntent.getService(
            this,
            12,
            Intent(this, MyraaBackgroundService::class.java).setAction(ACTION_STOP),
            flags
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_jarvis_mic)
            .setContentTitle("MYRAA · CineCode-AI")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)

        val talkAction = if (Build.VERSION.SDK_INT >= 31) {
            NotificationCompat.Action.Builder(0, "Talk", talkPi).setAuthenticationRequired(true).build()
        } else {
            NotificationCompat.Action.Builder(0, "Talk", talkPi).build()
        }
        builder.addAction(talkAction)
        return builder.build()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        queryJob?.cancel()
        stopWakeListener()
        runCatching { activeCapture?.cancelTranscriptionSession() }
        activeCapture = null
        scope.cancel()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        if (foreground) synchronized(lock) { running = false }
        _voiceState.value = VoiceState.IDLE
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MyraaBackgroundService"
        private const val CHANNEL_ID = "myraa_background_voice"
        private const val NOTIF_ID = 7741
        const val EXTRA_OPEN_MYRAA = "ai.antigem.extra.OPEN_MYRAA"
        const val ACTION_TALK = "ai.antigem.myraa.BG_TALK"
        const val ACTION_STOP = "ai.antigem.myraa.BG_STOP"

        private val lock = Any()
        private var pending = false
        private var stopWhenStarted = false
        private var running = false

        private val _voiceState = MutableStateFlow(VoiceState.IDLE)
        val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

        private val _lastHeard = MutableStateFlow("")
        val lastHeard: StateFlow<String> = _lastHeard.asStateFlow()

        private val _lastReply = MutableStateFlow("")
        val lastReply: StateFlow<String> = _lastReply.asStateFlow()

        private val restClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(35, TimeUnit.SECONDS)
                .build()
        }
        private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val WAKE_NAME_ALIASES = mapOf(
            "myraa" to listOf("myraa", "mayra", "myra", "maira", "mira", "मायरा", "माइरा", "मेरा"),
            "मायरा" to listOf("मायरा", "माइरा", "मेरा", "myraa", "mayra", "myra", "maira")
        )

        val isRunning: Boolean get() = synchronized(lock) { running }

        fun start(context: Context) {
            synchronized(lock) { pending = true; stopWhenStarted = false }
            try {
                ContextCompat.startForegroundService(context, Intent(context, MyraaBackgroundService::class.java))
            } catch (e: RuntimeException) {
                synchronized(lock) { pending = false }
                Log.w(TAG, "Failed to start MYRAA background service: ${e.message}")
            }
        }

        fun talkNow(context: Context) {
            if (isRunning) {
                runCatching {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, MyraaBackgroundService::class.java).setAction(ACTION_TALK)
                    )
                }
            } else {
                bgScope.launch {
                    _voiceState.value = VoiceState.LISTENING
                    val captured = captureSingleUtterance(context.applicationContext, bgScope)
                    if (captured.isNotBlank()) {
                        _lastHeard.value = captured
                        executeGeminiRestTurn(context.applicationContext, captured)
                    } else {
                        _voiceState.value = VoiceState.IDLE
                    }
                }
            }
        }

        fun runVoiceQuery(context: Context, text: String) {
            val clean = text.trim()
            if (clean.isEmpty()) return
            _lastHeard.value = clean
            bgScope.launch {
                executeGeminiRestTurn(context.applicationContext, clean)
            }
        }

        fun stop(context: Context) {
            synchronized(lock) {
                if (pending) { stopWhenStarted = true; return }
                if (!running) return
            }
            context.stopService(Intent(context, MyraaBackgroundService::class.java))
        }

        /**
         * Matches user speech against configurable Hindi/English wake phrases and extracts trailing command text.
         */
        fun matchMyraaWakePhrase(heard: String, configuredPhrases: String = MyraaAgentMonitor.DEFAULT_WAKE_PHRASES): Pair<Boolean, String> {
            val cleanHeard = heard.replace(Regex("\\s+"), " ").trim()
            if (cleanHeard.isEmpty()) return false to ""

            val basePhrases = configuredPhrases.split(',', '|')
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotBlank() }
                .ifEmpty { listOf("hey myraa", "हे मायरा", "myraa") }

            val expanded = LinkedHashSet<String>()
            for (phrase in basePhrases) {
                expanded += phrase
                WAKE_NAME_ALIASES.forEach { (key, aliases) ->
                    if (phrase.contains(key)) {
                        aliases.forEach { alias -> expanded += phrase.replace(key, alias) }
                    }
                }
            }

            val ordered = expanded.sortedByDescending { it.length }
            for (cand in ordered) {
                val pattern = cand.split(Regex("\\s+")).joinToString("[\\s,.!?]+") { Regex.escape(it) }
                val regex = Regex("(?<![\\p{L}\\p{M}0-9])(?:$pattern)(?![\\p{L}\\p{M}0-9])", RegexOption.IGNORE_CASE)
                val match = regex.find(cleanHeard)
                if (match != null) {
                    val tail = cleanHeard.substring(match.range.last + 1).trim(' ', ',', '.', '!', '?', ':', '।')
                    return true to tail
                }
            }
            return false to ""
        }

        suspend fun captureSingleUtterance(context: Context, captureScope: CoroutineScope): String {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                return ""
            }
            val result = CompletableDeferred<String>()
            val transcriber = AndroidSpeechTranscriber(context) {
                MyraaAgentMonitor.languageMode.value.sttLocale
            }
            var latest = ""
            var silenceWatcher: Job? = null
            fun bumpSilenceTimer() {
                silenceWatcher?.cancel()
                silenceWatcher = captureScope.launch {
                    delay(1700L)
                    if (!result.isCompleted) {
                        transcriber.stopTranscriptionSession { tail ->
                            result.complete(tail.ifBlank { latest }.trim())
                        }
                    }
                }
            }

            transcriber.startTranscriptionSession(
                scope = captureScope,
                onPartialText = { t ->
                    if (t.isNotBlank()) {
                        latest = t
                        bumpSilenceTimer()
                    }
                },
                onFinalText = { t ->
                    val finalTxt = t.ifBlank { latest }.trim()
                    if (finalTxt.isNotBlank() && !result.isCompleted) {
                        silenceWatcher?.cancel()
                        result.complete(finalTxt)
                    }
                },
                onError = {
                    if (!result.isCompleted) result.complete(latest.trim())
                }
            )

            val captured = withTimeoutOrNull(14_000L) { result.await() }.orEmpty().trim()
            silenceWatcher?.cancel()
            runCatching { transcriber.cancelTranscriptionSession() }
            return captured
        }

        private suspend fun executeGeminiRestTurn(context: Context, userText: String) = withContext(Dispatchers.IO) {
            _voiceState.value = VoiceState.THINKING
            JarvisVoice.init(context)
            MyraaAgentMonitor.ensureStarted(context)
            MyraaAgentMonitor.appendTranscript("user", userText)

            try {
                val apiKey = MyraaNativeBridge.readSavedGeminiKey(context)
                if (apiKey.isBlank()) {
                    val fallback = MyraaAgentMonitor.toSpokenSummary()
                    _lastReply.value = fallback
                    JarvisVoice.speak(fallback, wait = false)
                    return@withContext
                }

                val sysPrompt = buildString {
                    appendLine("You are MYRAA, the voice assistant integrated inside CineCode-AI (created by Shriram Nag).")
                    appendLine(MyraaAgentMonitor.buildGeminiContextText())
                    appendLine("Keep answers concise (1 to 3 spoken sentences) because they will be spoken aloud.")
                }

                val toolsArr = JSONArray().put(
                    JSONObject().put("functionDeclarations", MyraaNativeBridge.buildCineCodeDeclarationsArray())
                )
                val contents = JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", userText)))
                )

                var finalReply = ""
                var model = "gemini-2.5-flash"

                for (round in 0 until 4) {
                    val reqJson = JSONObject()
                        .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
                        .put("contents", contents)
                        .put("tools", toolsArr)

                    var respJson = callGenerateContent(model, apiKey, reqJson)
                    if (respJson == null && model == "gemini-2.5-flash") {
                        model = "gemini-3.5-flash"
                        respJson = callGenerateContent(model, apiKey, reqJson)
                    }
                    if (respJson == null) break

                    val candidate = respJson.optJSONArray("candidates")?.optJSONObject(0) ?: break
                    val modelContent = candidate.optJSONObject("content") ?: break
                    val parts = modelContent.optJSONArray("parts") ?: break

                    contents.put(modelContent)

                    val fnCalls = ArrayList<JSONObject>()
                    val textBuilder = StringBuilder()
                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        val fc = p.optJSONObject("functionCall")
                        if (fc != null) fnCalls.add(fc)
                        val t = p.optString("text", "")
                        if (t.isNotBlank()) textBuilder.append(t).append(' ')
                    }

                    if (fnCalls.isEmpty()) {
                        finalReply = textBuilder.toString().trim()
                        break
                    }

                    val fnResponseParts = JSONArray()
                    for (fc in fnCalls) {
                        val name = fc.optString("name")
                        val args = fc.optJSONObject("args") ?: JSONObject()
                        val out = MyraaNativeBridge.executeCineCodeTool(context, name, args)
                        fnResponseParts.put(
                            JSONObject().put(
                                "functionResponse",
                                JSONObject()
                                    .put("name", name)
                                    .put("response", JSONObject().put("output", out))
                            )
                        )
                    }
                    contents.put(JSONObject().put("role", "user").put("parts", fnResponseParts))
                }

                val spoken = finalReply.ifBlank { MyraaAgentMonitor.toSpokenSummary() }
                _lastReply.value = spoken
                MyraaAgentMonitor.appendTranscript("model", spoken)
                JarvisVoice.speak(spoken, wait = false)
            } catch (e: Exception) {
                Log.w(TAG, "Background Gemini turn failed: ${e.message}")
                val fallback = MyraaAgentMonitor.toSpokenSummary()
                _lastReply.value = fallback
                MyraaAgentMonitor.appendTranscript("model", fallback)
                JarvisVoice.speak(fallback, wait = false)
            } finally {
                _voiceState.value = VoiceState.IDLE
            }
        }

        private fun callGenerateContent(model: String, apiKey: String, payload: JSONObject): JSONObject? {
            return runCatching {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                    .header("x-goog-api-key", apiKey)
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                restClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return null
                    JSONObject(resp.body!!.string())
                }
            }.getOrNull()
        }
    }
}
