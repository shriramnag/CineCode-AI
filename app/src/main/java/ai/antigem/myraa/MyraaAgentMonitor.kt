package ai.antigem.myraa

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import ai.antigem.data.agent.ChatCompletionMonitor
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.jarvis.JarvisManagers
import ai.antigem.data.jarvis.JarvisPreferences
import ai.antigem.data.jarvis.JarvisTasks
import ai.antigem.data.memory.ProjectBrain
import ai.antigem.data.remote.dto.AskQuestionOptionDto
import ai.antigem.data.remote.dto.AskQuestionResponseItemDto
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChoiceOption
import ai.antigem.domain.model.ChoiceQuestion
import ai.antigem.domain.model.Conversation
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Live observer and action bridge connecting MYRAA with CineCode-AI's existing
 * Antigravity (AGY), Claude Code, OpenCode, Codex, and Jarvis task engines.
 *
 * Tracks file edits in real time, build/tool errors, completion percentage, remaining steps,
 * and project completion summaries without altering underlying agent execution.
 */
object MyraaAgentMonitor {

    const val CREATOR_NAME = "Shriram Nag"
    const val CREATOR_HANDLE = "shriramnag"
    const val PROJECT_URL = "https://github.com/shriramnag/CineCode-AI"
    private const val PREFS_NAME = "cinecode_myraa_prefs"
    private const val PREF_AUTO_ANNOUNCE = "auto_announce_enabled"
    private const val PREF_SPEAK_FILTER = "speak_filter_mode"
    private const val PREF_QUIET_DEFAULT_APPLIED = "quiet_default_applied_v1"
    private const val PREF_SAVE_VOICE_TRANSCRIPT = "save_voice_transcript"
    private const val PREF_AUTO_STOP_OTHERS = "auto_stop_other_tasks"
    private const val PREF_LANGUAGE_MODE = "language_mode"
    private const val PREF_BACKGROUND_MODE = "background_mode_enabled"
    private const val PREF_FLOATING_BUBBLE = "floating_bubble_enabled"
    private const val PREF_WAKE_PHRASE = "wake_phrase"
    private const val PREF_VOICE_NAME = "voice_name"
    private const val PREF_TTS_RATE = "tts_rate"
    private const val PREF_VIDEO_FORMAT = "video_format"
    private const val MAX_TRANSCRIPT_ENTRIES = 60
    const val DEFAULT_WAKE_PHRASES = "hey myraa, हे मायरा, myraa"

    enum class VoiceOption(val apiName: String, val label: String) {
        AOEDE("Aoede", "Aoede"),
        PUCK("Puck", "Puck"),
        CHARON("Charon", "Charon"),
        KORE("Kore", "Kore"),
        FENRIR("Fenrir", "Fenrir");

        companion object {
            fun fromApiName(raw: String?): VoiceOption =
                entries.firstOrNull { it.apiName.equals(raw, ignoreCase = true) } ?: AOEDE
        }
    }

    data class TranscriptEntry(
        val role: String, // "user" | "model" | "system"
        val text: String,
        val timestamp: Long = System.currentTimeMillis()
    )

    enum class SpeakFilterMode(val id: String, val label: String) {
        QUIET("quiet", "Quiet"),
        IMPORTANT("important", "Imp"),
        ALL("all", "All"),
        OFF("off", "Off");

        companion object {
            fun fromId(raw: String?): SpeakFilterMode =
                entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: QUIET
        }
    }

    enum class LanguageMode(val id: String, val label: String, val sttLocale: String) {
        PURE_HINDI("PURE_HINDI", "शुद्ध हिंदी", "hi-IN"),
        HINGLISH("HINGLISH", "Hinglish", "en-IN"),
        ENGLISH("ENGLISH", "English", "en-US");

        companion object {
            fun fromId(raw: String?): LanguageMode =
                entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: PURE_HINDI
        }
    }

    data class RunningItem(
        val id: String,
        val agent: String,
        val title: String,
        val detail: String,
        val isTask: Boolean
    )

    data class AttentionItem(
        val chatId: String,
        val agent: String,
        val title: String,
        val kind: String, // "approval" | "question" | "stalled"
        val detail: String,
        val toolCall: ToolCall? = null,
        val messageId: String = ""
    )

    data class CompletedItem(
        val id: String,
        val agent: String,
        val title: String,
        val state: String,
        val summary: String,
        val mainFiles: List<String> = emptyList(),
        val errorSummary: String? = null,
        val updatedAt: Long
    )

    data class UpcomingItem(
        val source: String,
        val label: String,
        val status: String
    )

    data class FileChangeItem(
        val path: String,
        val name: String,
        val agent: String,
        val status: String, // "editing" | "modified" | "added" | "deleted" | "failed"
        val source: String // "chat" | "git"
    )

    data class ErrorItem(
        val id: String,
        val source: String,
        val title: String,
        val detail: String,
        val timestamp: Long
    )

    data class CompletionReport(
        val id: String,
        val agent: String,
        val title: String,
        val state: String, // "done" | "failed" | "stopped"
        val mainFiles: List<String>,
        val errorSummary: String?,
        val summary: String,
        val progressLabel: String,
        val completedAt: Long
    )

    data class LiveEvent(
        val kind: String, // "editing" | "error" | "completed" | "failed" | "status" | "question"
        val title: String,
        val spokenText: String,
        val liveContextNote: String,
        val timestamp: Long = System.currentTimeMillis()
    )

    data class Snapshot(
        val running: List<RunningItem> = emptyList(),
        val attention: List<AttentionItem> = emptyList(),
        val completed: List<CompletedItem> = emptyList(),
        val upcoming: List<UpcomingItem> = emptyList(),
        val currentChatId: String = "",
        val currentChatTitle: String = "",
        val currentChatAgent: String = "AGY",
        val activeProjectName: String = "",
        val latestAgentNote: String = "",
        val waitingTimerLabel: String? = null,
        val isBackgroundWaiting: Boolean = false,
        val pendingQuestionCount: Int = 0,
        val pendingQuestionPreview: String? = null,
        val projectBrainHint: String = "",
        val editingNow: List<String> = emptyList(),
        val changedFiles: List<FileChangeItem> = emptyList(),
        val errors: List<ErrorItem> = emptyList(),
        val doneSteps: Int = 0,
        val totalSteps: Int = 0,
        val progressPercent: Int? = null,
        val remainingItems: List<String> = emptyList(),
        val lastCompletion: CompletionReport? = null,
        val bannerDismissed: Boolean = false,
        val updatedAt: Long = System.currentTimeMillis()
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private val _liveEvents = MutableSharedFlow<LiveEvent>(extraBufferCapacity = 24)
    val liveEvents: SharedFlow<LiveEvent> = _liveEvents.asSharedFlow()

    private val _speakFilterMode = MutableStateFlow(SpeakFilterMode.QUIET)
    val speakFilterMode: StateFlow<SpeakFilterMode> = _speakFilterMode.asStateFlow()

    /** Voice-Only Clean Mode: OFF by default so live auto-typing does not bloat RAM/storage. */
    private val _saveVoiceTranscript = MutableStateFlow(false)
    val saveVoiceTranscript: StateFlow<Boolean> = _saveVoiceTranscript.asStateFlow()

    /** Auto-Stop Others toggle: stops other background chat tasks when a new open chat starts. */
    private val _autoStopOtherTasks = MutableStateFlow(true)
    val autoStopOtherTasks: StateFlow<Boolean> = _autoStopOtherTasks.asStateFlow()

    private val _autoAnnounceEnabled = MutableStateFlow(true)
    val autoAnnounceEnabled: StateFlow<Boolean> = _autoAnnounceEnabled.asStateFlow()

    private val _languageMode = MutableStateFlow(LanguageMode.PURE_HINDI)
    val languageMode: StateFlow<LanguageMode> = _languageMode.asStateFlow()

    private val _backgroundModeEnabled = MutableStateFlow(false)
    val backgroundModeEnabled: StateFlow<Boolean> = _backgroundModeEnabled.asStateFlow()

    private val _floatingBubbleEnabled = MutableStateFlow(false)
    val floatingBubbleEnabled: StateFlow<Boolean> = _floatingBubbleEnabled.asStateFlow()

    private val _floatingTemporarilyHidden = MutableStateFlow(false)
    val floatingTemporarilyHidden: StateFlow<Boolean> = _floatingTemporarilyHidden.asStateFlow()

    private val _wakePhrase = MutableStateFlow(DEFAULT_WAKE_PHRASES)
    val wakePhrase: StateFlow<String> = _wakePhrase.asStateFlow()

    private val _voiceOption = MutableStateFlow(VoiceOption.AOEDE)
    val voiceOption: StateFlow<VoiceOption> = _voiceOption.asStateFlow()

    private val _ttsRate = MutableStateFlow(1.0f)
    val ttsRate: StateFlow<Float> = _ttsRate.asStateFlow()

    private val _videoFormatPref = MutableStateFlow(MyraaVideoTools.VideoAspectFormat.SHORTS_9_16)
    val videoFormatPref: StateFlow<MyraaVideoTools.VideoAspectFormat> = _videoFormatPref.asStateFlow()

    private val _transcriptHistory = MutableStateFlow<List<TranscriptEntry>>(emptyList())
    val transcriptHistory: StateFlow<List<TranscriptEntry>> = _transcriptHistory.asStateFlow()

    @Volatile
    var isGeminiLiveConnected: Boolean = false

    private val _bannerDismissed = MutableStateFlow(false)

    private var prefs: SharedPreferences? = null

    @Volatile
    private var appCtx: Context? = null

    @Volatile
    private var started = false

    @Volatile
    private var cachedGitFiles: List<FileChangeItem> = emptyList()

    @Volatile
    private var lastGitCheckMs: Long = 0L

    private val gitCheckInFlight = AtomicBoolean(false)
    private val seenEditingFiles = ConcurrentHashMap<String, Long>()
    private val seenErrorIds = ConcurrentHashMap<String, Boolean>()
    private val seenQuestionIds = ConcurrentHashMap<String, Boolean>()
    private val lastTaskStates = ConcurrentHashMap<String, JarvisTasks.State>()
    private val seenCompletionKeys = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var lastCompletionReport: CompletionReport? = null

    @Volatile
    private var lastObservedStatusKey: String = ""

    @Volatile
    private var lastStartedTaskKey: String = ""

    @Volatile
    private var lastAutoStopForChatId: String = ""

    private val autoStopInFlight = AtomicBoolean(false)

    private val timerDurationRegex = Regex("""(\d+)\s*(second|sec|seconds|s|minute|min|minutes|सेकंड|मिनट)\b""", RegexOption.IGNORE_CASE)

    fun ensureStarted(context: Context? = null) {
        if (context != null) {
            appCtx = context.applicationContext
        }
        if (context != null && prefs == null) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            val legacyAuto = sp.getBoolean(PREF_AUTO_ANNOUNCE, true)
            val quietMigrated = sp.getBoolean(PREF_QUIET_DEFAULT_APPLIED, false)
            val savedFilter = sp.getString(PREF_SPEAK_FILTER, null)
            val resolvedFilter = if (!quietMigrated) {
                sp.edit()
                    .putBoolean(PREF_QUIET_DEFAULT_APPLIED, true)
                    .putString(PREF_SPEAK_FILTER, if (legacyAuto) SpeakFilterMode.QUIET.id else SpeakFilterMode.OFF.id)
                    .apply()
                if (legacyAuto) SpeakFilterMode.QUIET else SpeakFilterMode.OFF
            } else if (savedFilter != null) {
                SpeakFilterMode.fromId(savedFilter)
            } else if (legacyAuto) {
                SpeakFilterMode.QUIET
            } else {
                SpeakFilterMode.OFF
            }
            _speakFilterMode.value = resolvedFilter
            _autoAnnounceEnabled.value = resolvedFilter != SpeakFilterMode.OFF
            _saveVoiceTranscript.value = sp.getBoolean(PREF_SAVE_VOICE_TRANSCRIPT, false)
            _autoStopOtherTasks.value = sp.getBoolean(PREF_AUTO_STOP_OTHERS, true)
            _languageMode.value = LanguageMode.fromId(sp.getString(PREF_LANGUAGE_MODE, LanguageMode.PURE_HINDI.id))
            _backgroundModeEnabled.value = sp.getBoolean(PREF_BACKGROUND_MODE, false)
            _floatingBubbleEnabled.value = sp.getBoolean(PREF_FLOATING_BUBBLE, false)
            _wakePhrase.value = sp.getString(PREF_WAKE_PHRASE, DEFAULT_WAKE_PHRASES)
                ?.takeIf { it.isNotBlank() } ?: DEFAULT_WAKE_PHRASES
            _voiceOption.value = VoiceOption.fromApiName(sp.getString(PREF_VOICE_NAME, VoiceOption.AOEDE.apiName))
            val savedRate = clampTtsRate(sp.getFloat(PREF_TTS_RATE, 1.0f))
            _ttsRate.value = savedRate
            JarvisPreferences.init(context.applicationContext)
            if (sp.contains(PREF_TTS_RATE)) JarvisPreferences.ttsRate.set(savedRate)
            _videoFormatPref.value = MyraaVideoTools.VideoAspectFormat.parse(
                sp.getString(PREF_VIDEO_FORMAT, MyraaVideoTools.VideoAspectFormat.SHORTS_9_16.id)
            )
        }
        if (started) return
        started = true
        (context?.applicationContext ?: appCtx)?.let { ctx ->
            MyraaMemoryStore.init(ctx)
            MyraaBookRagStore.init(ctx)
            MyraaApiFallbackManager.refreshPoolCount(ctx)
            MyraaWorkScheduler.syncSchedules(ctx)
            OverlayBubbleService.syncWithPrefs(ctx)
        }
        ProjectBrain.refreshCacheAsync(activeWorkspacePath())
        scope.launch {
            while (isActive) {
                AppForegroundState.awaitForeground()
                val prevBusy = _snapshot.value.running.isNotEmpty() || _snapshot.value.editingNow.isNotEmpty()
                runCatching { maybeRefreshGitChanges(prevBusy) }
                runCatching { refreshNow() }
                val nextBusy = _snapshot.value.running.isNotEmpty() || _snapshot.value.editingNow.isNotEmpty()
                delay(BatterySaverRules.monitorPollIntervalMs(nextBusy))
            }
        }
        scope.launch {
            ChatCompletionMonitor.events.collect { conv ->
                runCatching { onChatCompleted(conv) }
            }
        }
    }

    private fun obtainPrefs(context: Context): SharedPreferences =
        prefs ?: context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { prefs = it }

    fun setAutoAnnounce(context: Context, enabled: Boolean) {
        setSpeakFilterMode(context, if (enabled) SpeakFilterMode.IMPORTANT else SpeakFilterMode.OFF)
    }

    fun setSpeakFilterMode(context: Context, mode: SpeakFilterMode) {
        obtainPrefs(context).edit()
            .putBoolean(PREF_QUIET_DEFAULT_APPLIED, true)
            .putString(PREF_SPEAK_FILTER, mode.id)
            .putBoolean(PREF_AUTO_ANNOUNCE, mode != SpeakFilterMode.OFF)
            .apply()
        _speakFilterMode.value = mode
        _autoAnnounceEnabled.value = mode != SpeakFilterMode.OFF
    }

    fun setSaveVoiceTranscript(context: Context, enabled: Boolean) {
        obtainPrefs(context).edit().putBoolean(PREF_SAVE_VOICE_TRANSCRIPT, enabled).apply()
        _saveVoiceTranscript.value = enabled
        if (!enabled) clearTranscript()
    }

    fun setAutoStopOtherTasks(context: Context, enabled: Boolean) {
        obtainPrefs(context).edit().putBoolean(PREF_AUTO_STOP_OTHERS, enabled).apply()
        _autoStopOtherTasks.value = enabled
        if (!enabled) lastAutoStopForChatId = ""
    }

    fun cycleSpeakFilterMode(context: Context): SpeakFilterMode {
        val next = when (_speakFilterMode.value) {
            SpeakFilterMode.QUIET -> SpeakFilterMode.IMPORTANT
            SpeakFilterMode.IMPORTANT -> SpeakFilterMode.ALL
            SpeakFilterMode.ALL -> SpeakFilterMode.OFF
            SpeakFilterMode.OFF -> SpeakFilterMode.QUIET
        }
        setSpeakFilterMode(context, next)
        return next
    }

    fun setLanguageMode(context: Context, mode: LanguageMode) {
        obtainPrefs(context).edit().putString(PREF_LANGUAGE_MODE, mode.id).apply()
        _languageMode.value = mode
    }

    fun setBackgroundConfig(
        context: Context,
        backgroundEnabled: Boolean,
        floatingEnabled: Boolean = _floatingBubbleEnabled.value,
        customWakePhrase: String? = null
    ) {
        val edit = obtainPrefs(context).edit()
            .putBoolean(PREF_BACKGROUND_MODE, backgroundEnabled)
            .putBoolean(PREF_FLOATING_BUBBLE, floatingEnabled)
        if (!customWakePhrase.isNullOrBlank()) {
            val clean = customWakePhrase.trim()
            edit.putString(PREF_WAKE_PHRASE, clean)
            _wakePhrase.value = clean
        }
        edit.apply()
        _backgroundModeEnabled.value = backgroundEnabled
        _floatingBubbleEnabled.value = floatingEnabled
        if (floatingEnabled) _floatingTemporarilyHidden.value = false
    }

    fun setFloatingTemporarilyHidden(hidden: Boolean) {
        _floatingTemporarilyHidden.value = hidden
    }

    fun clampTtsRate(rate: Float): Float = rate.coerceIn(0.65f, 1.6f)

    fun setVoiceOption(context: Context, option: VoiceOption) {
        obtainPrefs(context).edit().putString(PREF_VOICE_NAME, option.apiName).apply()
        _voiceOption.value = option
    }

    fun setTtsRate(context: Context, rate: Float) {
        val clamped = clampTtsRate(rate)
        obtainPrefs(context).edit().putFloat(PREF_TTS_RATE, clamped).apply()
        _ttsRate.value = clamped
        JarvisPreferences.init(context.applicationContext)
        JarvisPreferences.ttsRate.set(clamped)
    }

    fun setVideoFormatPref(context: Context, format: MyraaVideoTools.VideoAspectFormat) {
        obtainPrefs(context).edit().putString(PREF_VIDEO_FORMAT, format.id).apply()
        _videoFormatPref.value = format
    }

    fun appendTranscript(role: String, rawText: String, nowMs: Long = System.currentTimeMillis(), force: Boolean = false) {
        if (!force && !HandsFreeVoiceRules.shouldPersistTranscript(_saveVoiceTranscript.value)) return
        val clean = rawText.replace(Regex("""\s+"""), " ").trim()
        if (clean.isEmpty()) return
        synchronized(this) {
            val cur = _transcriptHistory.value.toMutableList()
            val last = cur.lastOrNull()
            if (last != null && last.role == role && (nowMs - last.timestamp) <= 2200L && last.text.length < 400) {
                val merged = if (clean.startsWith(last.text)) clean else "${last.text} $clean"
                cur[cur.lastIndex] = last.copy(text = merged.take(600), timestamp = nowMs)
            } else {
                cur.add(TranscriptEntry(role = role, text = clean.take(600), timestamp = nowMs))
            }
            _transcriptHistory.value = if (cur.size > MAX_TRANSCRIPT_ENTRIES) {
                cur.takeLast(MAX_TRANSCRIPT_ENTRIES)
            } else {
                cur
            }
        }
    }

    fun clearTranscript() {
        _transcriptHistory.value = emptyList()
    }

    fun publishLiveEvent(kind: String, title: String, spokenText: String, liveContextNote: String) {
        _liveEvents.tryEmit(
            LiveEvent(
                kind = kind,
                title = title,
                spokenText = spokenText,
                liveContextNote = liveContextNote
            )
        )
    }

    fun shouldAutoSpeakEvent(kind: String): Boolean =
        QuietNarrationRules.shouldSpeak(_speakFilterMode.value.id, kind)

    fun shouldRelayLiveEvent(kind: String): Boolean =
        QuietNarrationRules.shouldRelayToLiveModel(_speakFilterMode.value.id, kind)

    /** Announces task start once in Quiet Smart Narration mode (zero overlap during live calls). */
    fun announceTaskStarted(taskKey: String, title: String) {
        if (taskKey.isBlank() || taskKey == lastStartedTaskKey) return
        lastStartedTaskKey = taskKey
        val phrase = QuietNarrationRules.START_PHRASE_HI
        _liveEvents.tryEmit(
            LiveEvent(
                kind = "started",
                title = title.ifBlank { "Task" },
                spokenText = phrase,
                liveContextNote = "Task started: ${title.take(80)}. Speak concisely: $phrase"
            )
        )
        if (!isGeminiLiveConnected && !MyraaVoiceRouter.isAgyLiveCallActive() && shouldAutoSpeakEvent("started")) {
            appCtx?.let { ctx ->
                scope.launch {
                    MyraaVoiceRouter.speakSmart(ctx, phrase, wait = false)
                }
            }
        }
    }

    fun refreshProjectBrainAsync() {
        ProjectBrain.refreshCacheAsync(activeWorkspacePath())
    }

    fun dismissBanner() {
        _bannerDismissed.value = true
        _snapshot.value = _snapshot.value.copy(bannerDismissed = true)
    }

    fun clearCompletionBanner() {
        lastCompletionReport = null
        _bannerDismissed.value = true
        refreshNow()
    }

    fun activeWorkspacePath(): String? {
        val vm = if (JarvisController.isAttached) JarvisController.vm else null
        val convPath = vm?.currentConversation?.value?.workspaceUri
            ?.takeIf { it.isNotBlank() }
            ?.removePrefix("file://")
            ?.trimEnd('/')
        val activePath = IdeDaemonManager.activeProject.value?.path?.removePrefix("file://")?.trimEnd('/')?.takeIf { it.isNotBlank() }
        return convPath ?: activePath
    }

    private fun resolveWorkspaceDir(): File? {
        if (!GlobalContext.runsOnPhone) return null
        val chosen = activeWorkspacePath() ?: return null
        val dir = File(chosen)
        return if (dir.isDirectory && File(dir, ".git").exists()) dir else null
    }

    private fun maybeRefreshGitChanges(isActiveWork: Boolean = false) {
        val now = System.currentTimeMillis()
        if (now - lastGitCheckMs < BatterySaverRules.gitCheckIntervalMs(isActiveWork)) return
        val dir = resolveWorkspaceDir() ?: run {
            cachedGitFiles = emptyList()
            return
        }
        if (!gitCheckInFlight.compareAndSet(false, true)) return
        lastGitCheckMs = now
        scope.launch(Dispatchers.IO) {
            try {
                val parsed = withTimeoutOrNull(1200L) {
                    runInterruptible {
                        val proc = ProcessBuilder("git", "status", "--porcelain")
                            .directory(dir)
                            .redirectErrorStream(true)
                            .start()
                        try {
                            val out = proc.inputStream.bufferedReader().use { it.readText() }
                            val code = proc.waitFor()
                            if (code != 0) emptyList() else parseGitPorcelain(out)
                        } finally {
                            runCatching { proc.destroy() }
                        }
                    }
                } ?: emptyList()
                cachedGitFiles = parsed
            } catch (_: Exception) {
            } finally {
                gitCheckInFlight.set(false)
            }
        }
    }

    private fun parseGitPorcelain(output: String): List<FileChangeItem> {
        if (output.isBlank()) return emptyList()
        val list = ArrayList<FileChangeItem>()
        for (rawLine in output.lineSequence()) {
            if (rawLine.length < 4) continue
            val code = rawLine.substring(0, 2)
            val rawPath = rawLine.substring(3).trim().removeSurrounding("\"")
            val finalPath = if (rawPath.contains(" -> ")) rawPath.substringAfterLast(" -> ") else rawPath
            if (finalPath.isBlank()) continue
            val st = when {
                code.contains("D") -> "deleted"
                code.contains("A") || code == "??" -> "added"
                else -> "modified"
            }
            list.add(
                FileChangeItem(
                    path = finalPath,
                    name = finalPath.substringAfterLast('/').ifBlank { finalPath },
                    agent = "Workspace",
                    status = st,
                    source = "git"
                )
            )
            if (list.size >= 25) break
        }
        return list
    }

    private fun cleanEditedFileName(command: String): String {
        val firstPart = command.lineSequence().firstOrNull()?.trim().orEmpty()
        if (firstPart.isBlank()) return ""
        return firstPart
            .replace(Regex("""\s*\(lines [^)]*\)\s*$"""), "")
            .replace(Regex("""\s*\(multi-replace\)\s*$"""), "")
            .removePrefix("file://")
            .trim()
    }

    private fun extractShortError(output: String, command: String): String {
        val lines = output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        val match = lines.lastOrNull { line ->
            val lower = line.lowercase()
            lower.startsWith("e:") || lower.contains("error:") || lower.contains("exception") ||
                lower.contains("failed") || lower.contains("unresolved") || lower.contains("cannot")
        } ?: lines.lastOrNull()
        return if (!match.isNullOrBlank()) match.take(160) else "Failed: ${command.take(100)}"
    }

    private fun cleanAgentSnippet(raw: String): String =
        raw.replace(Regex("""<!--[\s\S]*?-->"""), " ")
            .replace(Regex("""```[\s\S]*?```"""), " ")
            .replace("`", "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(180)

    private fun extractTimerDurationSeconds(text: String): Long? {
        val m = timerDurationRegex.find(text) ?: return null
        val n = m.groupValues[1].toLongOrNull() ?: return null
        val unit = m.groupValues[2].lowercase()
        val sec = if (unit.startsWith("min") || unit == "मिनट") n * 60L else n
        return sec.takeIf { it in 1L..7200L }
    }

    fun refreshNow(): Snapshot {
        val now = System.currentTimeMillis()
        val vm = if (JarvisController.isAttached) JarvisController.vm else null
        val curConv = vm?.currentConversation?.value
        val curActive = vm?.isCurrentChatActivelyRunning?.value == true
        val curBgActive = vm?.isCurrentChatBackgroundActive?.value == true
        val msgs = vm?.messages?.value.orEmpty()
        val tasks = JarvisTasks.tasks.value
        val managers = JarvisManagers.managers.value
        val managerStatuses = JarvisManagers.status.value
        val jarvisSteps = JarvisController.steps.value
        val curAgentLabel = agentLabel(curConv?.agent)

        val running = ArrayList<RunningItem>()
        val attention = ArrayList<AttentionItem>()
        val completed = ArrayList<CompletedItem>()
        val upcoming = ArrayList<UpcomingItem>()
        val editingNow = ArrayList<String>()
        val chatFilesMap = LinkedHashMap<String, FileChangeItem>()
        val chatErrors = ArrayList<ErrorItem>()
        val errors = ArrayList<ErrorItem>()
        val remaining = ArrayList<String>()

        var toolDoneCount = 0
        var toolTotalCount = 0
        var activeRunningTool: ToolCall? = null
        var activeRunningToolMsgTime = 0L
        var lastToolCall: ToolCall? = null
        var lastToolCallMsgTime = 0L

        // Inspect tool calls in the active conversation; resolve old probe errors once newer tools succeed/run
        val recentMsgs = msgs.takeLast(14)
        for (m in recentMsgs) {
            if (m.role != MessageRole.ASSISTANT) continue
            var msgHadFailure = false
            var msgHadProgress = false
            for (tc in m.toolCalls) {
                toolTotalCount++
                lastToolCall = tc
                lastToolCallMsgTime = m.createdAt
                val upperStatus = tc.status.uppercase()
                val isRunning = upperStatus == "RUNNING"
                val isTerminated = upperStatus == "TERMINATED" || upperStatus == "REJECTED"
                val isFailed = (upperStatus == "FAILED" || (tc.exitCode != null && tc.exitCode != 0)) && !isTerminated
                val isSuccess = !isRunning && !isFailed && !isTerminated &&
                    upperStatus != "AWAITING_APPROVAL" && upperStatus != "AWAITING_CHOICE" && upperStatus != "PENDING_APPROVAL"
                if (isSuccess) {
                    toolDoneCount++
                    msgHadProgress = true
                }
                if (isRunning) {
                    msgHadProgress = true
                    activeRunningTool = tc
                    activeRunningToolMsgTime = m.createdAt
                }

                if (tc.toolType == ToolType.EDIT_FILE) {
                    val cleaned = cleanEditedFileName(tc.command)
                    val targets = cleaned.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    for (tPath in targets) {
                        val shortName = tPath.substringAfterLast('/').ifBlank { tPath }
                        val fileStatus = when {
                            isRunning -> "editing"
                            isFailed -> "failed"
                            tc.name.contains("write", ignoreCase = true) -> "added"
                            else -> "modified"
                        }
                        if (isRunning && shortName !in editingNow) {
                            editingNow.add(shortName)
                        }
                        chatFilesMap[shortName] = FileChangeItem(
                            path = tPath,
                            name = shortName,
                            agent = curAgentLabel,
                            status = fileStatus,
                            source = "chat"
                        )
                    }
                }

                if (isFailed) {
                    msgHadFailure = true
                    val errId = "${m.id}:${tc.id}:${tc.exitCode ?: -1}"
                    val errDetail = extractShortError(tc.output, tc.command)
                    chatErrors.add(
                        ErrorItem(
                            id = errId,
                            source = curAgentLabel,
                            title = "${tc.name} (${tc.command.substringAfterLast('/').take(40)})",
                            detail = errDetail,
                            timestamp = m.createdAt
                        )
                    )
                } else if (isRunning || isSuccess) {
                    // Chronological recovery within multi-tool turns: newer running or successful step resolves earlier probe failures
                    chatErrors.clear()
                }
            }
            // If this turn progressed without failure (or ran newer running/successful tools), older errors are resolved
            if (msgHadProgress && !msgHadFailure) {
                chatErrors.clear()
            } else if (!msgHadFailure && m.toolCalls.isEmpty() && m.content.isNotBlank() &&
                !m.content.contains("error", ignoreCase = true) && !m.content.contains("failed", ignoreCase = true)
            ) {
                chatErrors.clear()
            }
        }
        errors.addAll(chatErrors)

        val latestAssistantWithText = recentMsgs.lastOrNull { it.role == MessageRole.ASSISTANT && it.content.isNotBlank() }
        val latestAssistantAny = recentMsgs.lastOrNull { it.role == MessageRole.ASSISTANT }
        val latestAgentNote = latestAssistantWithText?.content?.let(::cleanAgentSnippet).orEmpty()
        val lastMsgIsFinishedAssistantReply = latestAssistantAny != null &&
            !latestAssistantAny.isStreaming &&
            latestAssistantAny.content.isNotBlank() &&
            recentMsgs.lastOrNull()?.role == MessageRole.ASSISTANT
        val lastMsgHasRunningTool = latestAssistantAny?.toolCalls?.any {
            it.status.equals("RUNNING", ignoreCase = true)
        } == true

        // Clear stale earlier "RUNNING" tool markers once a newer finished assistant reply arrived
        // or the chat has been idle for >60s (fixes stuck `MYRAA · AGY: Background... | Active`).
        if (!curActive && activeRunningTool != null) {
            val toolAgeMs = if (activeRunningToolMsgTime > 0L) (now - activeRunningToolMsgTime).coerceAtLeast(0L) else 0L
            val tcLower = activeRunningTool.name.lowercase()
            val isExplicitSchedule = tcLower.contains("schedule") || tcLower.contains("timer")
            if ((lastMsgIsFinishedAssistantReply && !lastMsgHasRunningTool && !isExplicitSchedule) ||
                (!isExplicitSchedule && toolAgeMs >= BatterySaverRules.STALE_BACKGROUND_IDLE_MS)
            ) {
                activeRunningTool = null
                activeRunningToolMsgTime = 0L
            }
        }

        // Detect active wait / schedule timer (e.g. `schedule` 90s countdown or background command)
        val runningIsTimer = activeRunningTool?.let { tc ->
            val n = tc.name.lowercase()
            val c = tc.command.lowercase()
            n.contains("schedule") || c.contains("schedule") || c.contains("timer") || n.contains("sleep") || n == "wait"
        } == true
        val lastToolWasSchedule = lastToolCall?.let { tc ->
            val n = tc.name.lowercase()
            val c = tc.command.lowercase()
            n.contains("schedule") || c.contains("schedule")
        } == true
        val parsedTimerSecs = listOfNotNull(
            activeRunningTool?.command?.let(::extractTimerDurationSeconds),
            activeRunningTool?.output?.let(::extractTimerDurationSeconds),
            lastToolCall?.command?.let(::extractTimerDurationSeconds),
            lastToolCall?.output?.let(::extractTimerDurationSeconds),
            latestAssistantWithText?.content?.let(::extractTimerDurationSeconds)
        ).firstOrNull()
        val timerRefTime = when {
            activeRunningToolMsgTime > 0L -> activeRunningToolMsgTime
            lastToolWasSchedule && lastToolCallMsgTime > 0L -> lastToolCallMsgTime
            latestAssistantWithText != null -> latestAssistantWithText.createdAt
            else -> now
        }
        val elapsedTimerSecs = ((now - timerRefTime) / 1000L).coerceAtLeast(0L)
        val convAgeMs = curConv?.updatedAt?.let { (now - it).coerceAtLeast(0L) } ?: elapsedTimerSecs * 1000L
        val noteMentionsWait = latestAgentNote.contains("timer", ignoreCase = true) ||
            latestAgentNote.contains("schedule", ignoreCase = true) ||
            latestAgentNote.contains("wait", ignoreCase = true) ||
            latestAgentNote.contains("baad", ignoreCase = true)
        val hasActiveTimerCountdown = (runningIsTimer && (parsedTimerSecs == null || elapsedTimerSecs <= parsedTimerSecs + 30L)) ||
            ((curBgActive || curActive) && parsedTimerSecs != null && (noteMentionsWait || lastToolWasSchedule) && elapsedTimerSecs <= parsedTimerSecs + 30L)
        val bgIsStale = BatterySaverRules.isStaleBackgroundState(
            curActive = curActive,
            lastMsgIsFinishedAssistantReply = lastMsgIsFinishedAssistantReply,
            lastMsgHasRunningTool = lastMsgHasRunningTool,
            hasActiveTimerCountdown = hasActiveTimerCountdown,
            ageMs = convAgeMs
        )
        val effectiveBgActive = curBgActive && !bgIsStale
        val isBackgroundWaiting = !curActive && (effectiveBgActive || activeRunningTool != null)
        val waitingTimerLabel: String? = when {
            runningIsTimer && parsedTimerSecs != null -> {
                val left = (parsedTimerSecs - elapsedTimerSecs).coerceAtLeast(0L)
                if (left > 0L) "Timer ${parsedTimerSecs}s (${left}s left)" else "Timer ${parsedTimerSecs}s finishing..."
            }
            runningIsTimer -> "Waiting on schedule (${elapsedTimerSecs}s)"
            (effectiveBgActive || curActive) && parsedTimerSecs != null && (noteMentionsWait || lastToolWasSchedule) && elapsedTimerSecs <= parsedTimerSecs + 30L -> {
                val left = (parsedTimerSecs - elapsedTimerSecs).coerceAtLeast(0L)
                if (left > 0L) "Timer ${parsedTimerSecs}s (${left}s left)" else "Background task verifying..."
            }
            activeRunningTool != null && !curActive -> "Background: ${activeRunningTool.name} (${elapsedTimerSecs}s)"
            effectiveBgActive -> "Background wait (${elapsedTimerSecs}s)"
            else -> null
        }

        // 1. Foreground chat currently open in ChatScreen (active OR genuine background timer/tool)
        if (curConv != null && (curActive || effectiveBgActive || activeRunningTool != null || waitingTimerLabel != null)) {
            val lastAssistant = msgs.lastOrNull { it.role == MessageRole.ASSISTANT }
            val detail = when {
                editingNow.isNotEmpty() -> "Editing ${editingNow.joinToString(", ")}"
                waitingTimerLabel != null -> if (latestAgentNote.isNotBlank()) "$waitingTimerLabel · ${latestAgentNote.take(80)}" else waitingTimerLabel
                activeRunningTool != null -> "Running ${activeRunningTool.name}: ${activeRunningTool.command.take(70)}"
                !lastAssistant?.thoughtText.isNullOrBlank() && lastAssistant?.content.isNullOrBlank() -> "Thinking..."
                latestAgentNote.isNotBlank() -> latestAgentNote.take(140)
                else -> "Generating response..."
            }
            running.add(
                RunningItem(
                    id = curConv.id,
                    agent = curAgentLabel,
                    title = curConv.title.ifBlank { "Active Chat" },
                    detail = detail,
                    isTask = JarvisTasks.isTask(curConv.id)
                )
            )
        }

        // Foreground pending approvals on the open chat
        vm?.pendingApprovals?.value.orEmpty().forEach { pending ->
            attention.add(
                AttentionItem(
                    chatId = curConv?.id.orEmpty(),
                    agent = curAgentLabel,
                    title = curConv?.title ?: "Active Chat",
                    kind = "approval",
                    detail = "${pending.toolCall.name}: ${pending.toolCall.command.take(120)}",
                    toolCall = pending.toolCall,
                    messageId = pending.messageId
                )
            )
        }

        // Foreground queued user message
        vm?.pendingQueuedUserMessage?.value?.takeIf { it.isNotBlank() }?.let { queued ->
            val label = queued.trim().take(120)
            upcoming.add(UpcomingItem(source = curAgentLabel, label = label, status = "Queued next"))
            remaining.add(label)
        }

        // 2. Background tasks watched by JarvisTasks (AGY, Claude Code, OpenCode, Codex)
        val openChatId = curConv?.id.orEmpty()
        val otherRunningCount = tasks.count {
            (it.state == JarvisTasks.State.STARTING || it.state == JarvisTasks.State.RUNNING) &&
                it.id != openChatId
        }
        if (curActive && openChatId.isNotEmpty() && lastAutoStopForChatId != openChatId &&
            BatterySaverRules.shouldAutoStopOtherTasks(
                autoStopEnabled = _autoStopOtherTasks.value,
                openChatId = openChatId,
                openChatActivelyRunning = true,
                otherRunningTaskCount = otherRunningCount
            )
        ) {
            lastAutoStopForChatId = openChatId
            if (autoStopInFlight.compareAndSet(false, true)) {
                scope.launch {
                    try {
                        val stopped = stopOtherBackgroundTasks(openChatId)
                        if (stopped > 0) {
                            publishLiveEvent(
                                kind = "status",
                                title = "फ़ोकस मोड",
                                spokenText = "",
                                liveContextNote = "Single-Active Chat Focus stopped $stopped background task(s)."
                            )
                        }
                    } finally {
                        autoStopInFlight.set(false)
                    }
                }
            }
        } else if (!curActive) {
            lastAutoStopForChatId = ""
        }

        for (t in tasks) {
            val label = agentLabel(t.agent)
            val prevState = lastTaskStates.put(t.id, t.state)
            when (t.state) {
                JarvisTasks.State.STARTING,
                JarvisTasks.State.RUNNING -> {
                    val includeAsActive = BatterySaverRules.shouldIncludeOtherTaskAsRunning(
                        openChatId = curConv?.id.orEmpty(),
                        openChatActivelyRunning = curActive,
                        taskId = t.id,
                        taskUpdatedAtMs = t.updatedAt,
                        nowMs = now
                    )
                    if (includeAsActive) {
                        if (running.none { it.id == t.id }) {
                            running.add(
                                RunningItem(
                                    id = t.id,
                                    agent = label,
                                    title = t.title.ifBlank { t.goal.take(48) },
                                    detail = t.note.ifBlank { t.goal.take(100) },
                                    isTask = true
                                )
                            )
                        }
                        remaining.add("${t.title.ifBlank { t.goal.take(45) }} (${t.state.label})")
                    }
                }
                JarvisTasks.State.NEEDS_APPROVAL -> {
                    val pendingAgy = JarvisTasks.agyPendingOf(t.id).firstOrNull()
                    val detail = pendingAgy?.first?.let { "${it.name}: ${it.command.take(110)}" } ?: t.note
                    attention.add(
                        AttentionItem(
                            chatId = t.id,
                            agent = label,
                            title = t.title,
                            kind = "approval",
                            detail = detail,
                            toolCall = pendingAgy?.first,
                            messageId = pendingAgy?.second.orEmpty()
                        )
                    )
                }
                JarvisTasks.State.NEEDS_ANSWER -> {
                    val qPair = JarvisTasks.pendingQuestion(t.id)
                    val qCall = qPair?.second
                    val qPrompt = qCall?.questionnaire?.questions?.firstOrNull()?.prompt
                    attention.add(
                        AttentionItem(
                            chatId = t.id,
                            agent = label,
                            title = t.title,
                            kind = "question",
                            detail = qPrompt ?: t.note.ifBlank { "Waiting for your answer" },
                            toolCall = qCall
                        )
                    )
                }
                JarvisTasks.State.STALLED -> {
                    attention.add(
                        AttentionItem(
                            chatId = t.id,
                            agent = label,
                            title = t.title,
                            kind = "stalled",
                            detail = t.note.ifBlank { "No progress recently" }
                        )
                    )
                    errors.add(
                        ErrorItem(
                            id = "stalled:${t.id}:${t.updatedAt}",
                            source = label,
                            title = "${t.title} stalled",
                            detail = t.note.ifBlank { "No progress recently" },
                            timestamp = t.updatedAt
                        )
                    )
                }
                JarvisTasks.State.DONE,
                JarvisTasks.State.FAILED,
                JarvisTasks.State.STOPPED -> {
                    val summaryText = t.result.ifBlank { t.note }.take(240).replace('\n', ' ').trim()
                    val errText = if (t.state == JarvisTasks.State.FAILED) summaryText.ifBlank { "Task failed" } else null
                    if (t.state == JarvisTasks.State.FAILED) {
                        errors.add(
                            ErrorItem(
                                id = "taskerr:${t.id}:${t.updatedAt}",
                                source = label,
                                title = "${t.title} failed",
                                detail = errText ?: "Task failed",
                                timestamp = t.updatedAt
                            )
                        )
                    }
                    val mainFileList = collectCurrentMainFiles(chatFilesMap)
                    completed.add(
                        CompletedItem(
                            id = t.id,
                            agent = label,
                            title = t.title.ifBlank { t.goal.take(48) },
                            state = t.state.label,
                            summary = summaryText,
                            mainFiles = mainFileList,
                            errorSummary = errText,
                            updatedAt = t.updatedAt
                        )
                    )
                    if (prevState == JarvisTasks.State.STARTING || prevState == JarvisTasks.State.RUNNING ||
                        prevState == JarvisTasks.State.NEEDS_APPROVAL || prevState == JarvisTasks.State.NEEDS_ANSWER
                    ) {
                        emitTaskTransitionReport(t, mainFileList, errText, summaryText)
                    }
                }
            }
        }

        // Foreground non-task waiting questions
        val lastAssistMsg = msgs.lastOrNull { it.role == MessageRole.ASSISTANT }
        lastAssistMsg?.toolCalls
            ?.filter { it.toolType == ToolType.ASK_CHOICE && it.status == "AWAITING_CHOICE" }
            ?.forEach { qCall ->
                if (attention.none { it.chatId == curConv?.id && it.kind == "question" }) {
                    attention.add(
                        AttentionItem(
                            chatId = curConv?.id.orEmpty(),
                            agent = curAgentLabel,
                            title = curConv?.title ?: "Active Chat",
                            kind = "question",
                            detail = qCall.questionnaire?.questions?.firstOrNull()?.prompt ?: "Waiting for your choice",
                            toolCall = qCall,
                            messageId = lastAssistMsg.id
                        )
                    )
                }
            }

        // 3. Jarvis mission / upcoming steps & completion %
        var missionDone = 0
        var missionTotal = 0
        managers.values.forEach { mgr ->
            if (!mgr.mission.isEmpty && mgr.mission.status == "active") {
                missionDone += mgr.mission.doneCount
                missionTotal += mgr.mission.steps.size
                val pendingSteps = mgr.mission.steps.filter { it.status != "done" }
                if (pendingSteps.isEmpty()) {
                    upcoming.add(UpcomingItem("Mission", mgr.mission.goal.take(100), if (mgr.mission.autopilot) "Autopilot" else "Active"))
                } else {
                    pendingSteps.take(6).forEach { st ->
                        upcoming.add(UpcomingItem("Mission #${st.n}", st.text.take(100), st.status))
                        remaining.add(st.text.take(90))
                    }
                }
            }
        }
        managerStatuses.values.forEach { st ->
            if (st.isNotBlank() && upcoming.none { it.label == st }) {
                upcoming.add(UpcomingItem("Coordinator", st.take(100), "active"))
            }
        }
        jarvisSteps.filter { !it.done }.takeLast(3).forEach { st ->
            upcoming.add(UpcomingItem("Voice Step", st.text.take(100), "in progress"))
            if (remaining.none { it == st.text }) remaining.add(st.text.take(90))
        }

        if (completed.isEmpty() && vm != null) {
            vm.allConversations.value
                .filter { !it.isRunning && !it.archived }
                .sortedByDescending { it.updatedAt }
                .take(4)
                .forEach { conv ->
                    completed.add(
                        CompletedItem(
                            id = conv.id,
                            agent = agentLabel(conv.agent),
                            title = conv.title.ifBlank { "Chat" },
                            state = "idle",
                            summary = conv.summary?.take(180)?.trim().orEmpty(),
                            updatedAt = conv.updatedAt
                        )
                    )
                }
        }

        // Merge chat file edits + git workspace changes cleanly
        val mergedFiles = LinkedHashMap<String, FileChangeItem>(chatFilesMap)
        for (gf in cachedGitFiles) {
            val existing = mergedFiles[gf.name]
            if (existing == null) {
                mergedFiles[gf.name] = gf
            } else if (existing.status != "editing" && existing.status != "failed") {
                mergedFiles[gf.name] = existing.copy(path = gf.path, source = "${existing.source}+git")
            }
        }

        // Compute aggregate progress % (prefer Mission steps when available, else active chat tool ratio)
        val (doneSteps, totalSteps) = when {
            missionTotal > 0 -> missionDone to missionTotal
            toolTotalCount > 0 && curActive -> toolDoneCount to toolTotalCount
            toolTotalCount > 0 -> toolDoneCount to toolTotalCount
            else -> 0 to 0
        }
        val progressPct = if (totalSteps > 0) ((doneSteps * 100) / totalSteps).coerceIn(0, 100) else null

        // Emit live delta events for newly editing files, newly discovered errors, or timer/step transitions
        for (fileName in editingNow) {
            val lastSeen = seenEditingFiles[fileName] ?: 0L
            if (now - lastSeen > 12_000L) {
                seenEditingFiles[fileName] = now
                _bannerDismissed.value = false
                val pctPart = progressPct?.let { " ($it%)" }.orEmpty()
                _liveEvents.tryEmit(
                    LiveEvent(
                        kind = "editing",
                        title = "Editing $fileName",
                        spokenText = "$curAgentLabel abhi $fileName edit kar raha hai$pctPart.",
                        liveContextNote = "LIVE FILE EDIT: $curAgentLabel is currently editing `$fileName`. Progress: ${if (totalSteps > 0) "$doneSteps/$totalSteps ($progressPct%)" else "in progress"}. Modified so far: ${mergedFiles.keys.take(6).joinToString(", ").ifBlank { fileName }}."
                    )
                )
            }
        }
        val sortedErrors = errors.sortedByDescending { it.timestamp }.take(6)
        for (err in sortedErrors) {
            if (seenErrorIds.putIfAbsent(err.id, true) == null) {
                _bannerDismissed.value = false
                _liveEvents.tryEmit(
                    LiveEvent(
                        kind = "error",
                        title = err.title,
                        spokenText = "${err.source} mein error aaya: ${err.detail.take(100)}.",
                        liveContextNote = "LIVE ERROR DETECTED (${err.source}): ${err.title} — ${err.detail}"
                    )
                )
            }
        }

        val pendingQuestions = attention.filter { it.kind == "question" }
        for (pq in pendingQuestions) {
            val qId = "${pq.chatId}:${pq.toolCall?.id ?: pq.detail.take(40)}"
            if (seenQuestionIds.putIfAbsent(qId, true) == null) {
                _bannerDismissed.value = false
                val optsText = pq.toolCall?.questionnaire?.questions?.firstOrNull()?.options
                    ?.filter { !it.isCustomInput }
                    ?.take(4)
                    ?.mapIndexed { idx, opt -> "${idx + 1}) ${opt.label}" }
                    ?.joinToString(", ")
                    .orEmpty()
                val spoken = "${pq.agent} aapke uttar ka intezar kar raha hai: ${pq.detail.take(90)}."
                val ctxNote = "LIVE QUESTION (${pq.agent} in '${pq.title}'): ${pq.detail}" +
                    if (optsText.isNotBlank()) " Options: $optsText. Use cinecodeAnswerQuestion to submit user's choice." else ""
                _liveEvents.tryEmit(
                    LiveEvent(
                        kind = "question",
                        title = pq.title,
                        spokenText = spoken,
                        liveContextNote = ctxNote
                    )
                )
            }
        }

        val statusSummaryKey = if (curConv != null && (curActive || effectiveBgActive || activeRunningTool != null || waitingTimerLabel != null)) {
            if (curActive || effectiveBgActive) {
                announceTaskStarted("chat:${curConv.id}", curConv.title.ifBlank { "Task" })
            }
            val activeStepHint = when {
                editingNow.isNotEmpty() -> "edit:${editingNow.joinToString(",")}"
                waitingTimerLabel != null -> "wait:${waitingTimerLabel.substringBefore('(').trim()}:${latestAgentNote.take(80)}"
                activeRunningTool != null -> "tool:${activeRunningTool.id}:${activeRunningTool.name}"
                latestAgentNote.isNotBlank() -> "note:${latestAgentNote.take(80)}"
                else -> "run"
            }
            "${curConv.id}|$activeStepHint"
        } else {
            lastStartedTaskKey = ""
            ""
        }
        if (statusSummaryKey.isNotEmpty() && statusSummaryKey != lastObservedStatusKey) {
            lastObservedStatusKey = statusSummaryKey
            val chatTitle = curConv?.title?.ifBlank { "Active Chat" } ?: "Active Chat"
            val stepContext = when {
                waitingTimerLabel != null ->
                    "LIVE AGENT WAIT/TIMER ($curAgentLabel in '$chatTitle'): $waitingTimerLabel. Latest agent update: ${latestAgentNote.ifBlank { "Waiting for background task or timer." }}"
                activeRunningTool != null ->
                    "LIVE AGENT STEP ($curAgentLabel in '$chatTitle'): Running ${activeRunningTool.name} (${activeRunningTool.command.take(90)}).${if (latestAgentNote.isNotBlank()) " Note: ${latestAgentNote.take(120)}" else ""}"
                else ->
                    "LIVE AGENT UPDATE ($curAgentLabel in '$chatTitle'): ${latestAgentNote.take(160)}"
            }
            _liveEvents.tryEmit(
                LiveEvent(
                    kind = "status",
                    title = waitingTimerLabel ?: activeRunningTool?.name ?: "Agent Update",
                    spokenText = waitingTimerLabel ?: latestAgentNote.take(100),
                    liveContextNote = stepContext
                )
            )
        } else if (statusSummaryKey.isEmpty()) {
            lastObservedStatusKey = ""
        }

        val projName = IdeDaemonManager.activeProject.value?.name?.takeIf { it.isNotBlank() }
            ?: curConv?.workspaceUri?.removePrefix("file://")?.trimEnd('/')?.substringAfterLast('/').orEmpty()
        val cachedBrain = ProjectBrain.cachedHintFor(activeWorkspacePath())

        val prev = _snapshot.value
        val candidate = Snapshot(
            running = running,
            attention = attention,
            completed = completed.take(8),
            upcoming = upcoming.take(8),
            currentChatId = curConv?.id.orEmpty(),
            currentChatTitle = curConv?.title.orEmpty(),
            currentChatAgent = curAgentLabel,
            activeProjectName = projName,
            latestAgentNote = latestAgentNote,
            waitingTimerLabel = waitingTimerLabel,
            isBackgroundWaiting = isBackgroundWaiting,
            pendingQuestionCount = pendingQuestions.size,
            pendingQuestionPreview = pendingQuestions.firstOrNull()?.detail,
            projectBrainHint = cachedBrain,
            editingNow = editingNow,
            changedFiles = mergedFiles.values.take(20),
            errors = sortedErrors,
            doneSteps = doneSteps,
            totalSteps = totalSteps,
            progressPercent = progressPct,
            remainingItems = remaining.distinct().take(6),
            lastCompletion = lastCompletionReport,
            bannerDismissed = _bannerDismissed.value,
            updatedAt = prev.updatedAt
        )
        // Only emit when real state changed (prevents nonstop Compose recompositions & heat when idle).
        if (candidate != prev) {
            val emitted = candidate.copy(updatedAt = now)
            _snapshot.value = emitted
            return emitted
        }
        return prev
    }

    private fun collectCurrentMainFiles(chatFiles: Map<String, FileChangeItem>): List<String> {
        val out = LinkedHashSet<String>()
        chatFiles.values.forEach { out.add(it.path.ifBlank { it.name }) }
        cachedGitFiles.forEach { out.add(it.path.ifBlank { it.name }) }
        return out.take(8)
    }

    private fun emitTaskTransitionReport(
        t: JarvisTasks.Task,
        mainFiles: List<String>,
        errorSummary: String?,
        summaryText: String
    ) {
        val key = "${t.id}:${t.state.name}:${t.updatedAt}"
        if (seenCompletionKeys.putIfAbsent(key, true) != null) return
        val label = agentLabel(t.agent)
        val snap = _snapshot.value
        val progLabel = if (snap.totalSteps > 0) "${snap.doneSteps}/${snap.totalSteps} (${snap.progressPercent ?: 0}%)" else t.state.label
        val report = CompletionReport(
            id = t.id,
            agent = label,
            title = t.title.ifBlank { t.goal.take(48) },
            state = t.state.label,
            mainFiles = mainFiles,
            errorSummary = errorSummary,
            summary = summaryText.ifBlank { "Task finished (${t.state.label})" },
            progressLabel = progLabel,
            completedAt = System.currentTimeMillis()
        )
        publishCompletion(report)
    }

    private fun onChatCompleted(conv: Conversation) {
        val task = JarvisTasks.find(conv.id)
        val snap = refreshNow()
        val key = "chat:${conv.id}:${conv.updatedAt}"
        if (seenCompletionKeys.putIfAbsent(key, true) != null) return

        val mainFiles = snap.changedFiles.map { it.path.ifBlank { it.name } }.distinct().take(8)
        val latestErr = snap.errors.firstOrNull { System.currentTimeMillis() - it.timestamp < 120_000L }
        val state = when {
            task?.state == JarvisTasks.State.FAILED || latestErr != null -> "failed"
            task?.state == JarvisTasks.State.STOPPED -> "stopped"
            else -> "done"
        }
        val summaryText = task?.result?.ifBlank { task.note }?.take(220)
            ?: conv.summary?.take(220)
            ?: if (state == "failed") (latestErr?.detail ?: "Finished with errors") else "Completed"
        val progLabel = if (snap.totalSteps > 0) "${snap.doneSteps}/${snap.totalSteps} (${snap.progressPercent ?: 100}%)" else state

        val report = CompletionReport(
            id = conv.id,
            agent = agentLabel(conv.agent),
            title = conv.title.ifBlank { "Chat Task" },
            state = state,
            mainFiles = mainFiles,
            errorSummary = latestErr?.detail,
            summary = summaryText,
            progressLabel = progLabel,
            completedAt = System.currentTimeMillis()
        )
        publishCompletion(report)
    }

    private fun publishCompletion(report: CompletionReport) {
        lastCompletionReport = report
        _bannerDismissed.value = false
        val filesLine = if (report.mainFiles.isNotEmpty()) {
            report.mainFiles.take(4).joinToString(", ") { it.substringAfterLast('/') }
        } else {
            "none recorded"
        }
        val spoken = buildString {
            if (report.errorSummary != null) {
                append("${report.agent} के कार्य ${report.title} में त्रुटि आई है। ${report.errorSummary.take(100)}। ")
            } else {
                append("${report.agent} ने ${report.title} पूरा कर दिया है। ")
            }
            if (report.mainFiles.isNotEmpty()) {
                append("मुख्य बदली फ़ाइलें: $filesLine।")
            }
        }
        val liveNote = buildString {
            append("CINECODE-AI COMPLETION REPORT (${report.state.uppercase()}): ")
            append("Agent=${report.agent}, Task='${report.title}', Progress=${report.progressLabel}. ")
            append("Main changed files: $filesLine. ")
            if (report.errorSummary != null) append("ERROR: ${report.errorSummary}. ")
            append("Summary: ${report.summary}. ")
            append("Tell the user clearly which main files changed, whether any error occurred, and how much is completed or remaining.")
        }
        _snapshot.value = _snapshot.value.copy(lastCompletion = report, bannerDismissed = false)
        ProjectBrain.recordCompletion(
            workspaceUriOrPath = activeWorkspacePath(),
            agent = report.agent,
            title = report.title,
            state = report.state,
            mainFiles = report.mainFiles,
            errorSummary = report.errorSummary,
            summary = report.summary,
            remainingSteps = _snapshot.value.remainingItems
        )
        val eventKind = if (report.errorSummary != null) "failed" else "completed"
        val finalSpoken = if (_speakFilterMode.value == SpeakFilterMode.QUIET) {
            QuietNarrationRules.formatQuietSpokenText(eventKind, report.errorSummary.orEmpty())
        } else {
            spoken.trim()
        }
        _liveEvents.tryEmit(
            LiveEvent(
                kind = eventKind,
                title = "${report.agent}: ${report.title}",
                spokenText = finalSpoken,
                liveContextNote = if (_speakFilterMode.value == SpeakFilterMode.QUIET) finalSpoken else liveNote
            )
        )
        // Auto-speak completion cleanly via Fola-matched free voice (never during an active live call).
        if (!isGeminiLiveConnected && !MyraaVoiceRouter.isAgyLiveCallActive() && shouldAutoSpeakEvent(eventKind)) {
            appCtx?.let { ctx ->
                scope.launch {
                    MyraaVoiceRouter.speakSmart(ctx, finalSpoken, wait = false)
                }
            }
        }
    }

    fun toStatusJson(): JSONObject {
        val snap = refreshNow()
        return JSONObject().apply {
            put("creator", CREATOR_NAME)
            put("creatorHandle", CREATOR_HANDLE)
            put("projectUrl", PROJECT_URL)
            put("currentChatId", snap.currentChatId)
            put("currentChatTitle", snap.currentChatTitle)
            put("currentChatAgent", snap.currentChatAgent)
            put("activeProject", snap.activeProjectName)
            put("latestAgentNote", snap.latestAgentNote)
            put("waitingTimerLabel", snap.waitingTimerLabel ?: JSONObject.NULL)
            put("isBackgroundWaiting", snap.isBackgroundWaiting)
            put("languageMode", _languageMode.value.id)
            put("speakFilterMode", _speakFilterMode.value.id)
            put("saveVoiceTranscript", _saveVoiceTranscript.value)
            put("backgroundModeEnabled", _backgroundModeEnabled.value)
            put("floatingBubbleEnabled", _floatingBubbleEnabled.value)
            put("progressPercent", snap.progressPercent ?: JSONObject.NULL)
            put("doneSteps", snap.doneSteps)
            put("totalSteps", snap.totalSteps)
            put("runningCount", snap.running.size)
            put("attentionCount", snap.attention.size)
            put("completedCount", snap.completed.size)
            put("errorCount", snap.errors.size)
            put("editingNow", JSONArray(snap.editingNow))
            put("changedFiles", JSONArray().apply {
                snap.changedFiles.forEach {
                    put(JSONObject().apply {
                        put("path", it.path)
                        put("name", it.name)
                        put("status", it.status)
                        put("source", it.source)
                    })
                }
            })
            put("errors", JSONArray().apply {
                snap.errors.forEach {
                    put(JSONObject().apply {
                        put("source", it.source)
                        put("title", it.title)
                        put("detail", it.detail)
                    })
                }
            })
            put("remaining", JSONArray(snap.remainingItems))
            put("running", JSONArray().apply {
                snap.running.forEach {
                    put(JSONObject().apply {
                        put("id", it.id); put("agent", it.agent); put("title", it.title); put("detail", it.detail)
                    })
                }
            })
            put("needsAttention", JSONArray().apply {
                snap.attention.forEach {
                    put(JSONObject().apply {
                        put("chatId", it.chatId)
                        put("agent", it.agent)
                        put("title", it.title)
                        put("kind", it.kind)
                        put("detail", it.detail)
                        val qn = it.toolCall?.questionnaire
                        if (qn != null) {
                            put("questions", JSONArray().apply {
                                qn.questions.forEach { q ->
                                    put(JSONObject().apply {
                                        put("prompt", q.prompt)
                                        put("isMultiSelect", q.isMultiSelect)
                                        put("allowCustomAnswer", q.allowCustomAnswer)
                                        put("options", JSONArray().apply {
                                            q.options.forEachIndexed { idx, opt ->
                                                put(JSONObject().apply {
                                                    put("index", idx + 1)
                                                    put("id", opt.id)
                                                    put("label", opt.label)
                                                    if (!opt.description.isNullOrBlank()) put("description", opt.description)
                                                })
                                            }
                                        })
                                    })
                                }
                            })
                        }
                    })
                }
            })
            put("completed", JSONArray().apply {
                snap.completed.take(5).forEach {
                    put(JSONObject().apply {
                        put("id", it.id)
                        put("agent", it.agent)
                        put("title", it.title)
                        put("state", it.state)
                        put("summary", it.summary)
                        put("mainFiles", JSONArray(it.mainFiles))
                    })
                }
            })
            put("upcoming", JSONArray().apply {
                snap.upcoming.forEach {
                    put(JSONObject().apply {
                        put("source", it.source); put("label", it.label); put("status", it.status)
                    })
                }
            })
            snap.lastCompletion?.let { rep ->
                put("lastCompletionReport", JSONObject().apply {
                    put("agent", rep.agent)
                    put("title", rep.title)
                    put("state", rep.state)
                    put("mainFiles", JSONArray(rep.mainFiles))
                    put("errorSummary", rep.errorSummary ?: "")
                    put("summary", rep.summary)
                    put("progressLabel", rep.progressLabel)
                })
            }
        }
    }

    suspend fun getProjectMemoryJson(query: String): JSONObject =
        ProjectBrain.queryForMyraa(query, activeWorkspacePath())

    suspend fun saveProjectMemoryJson(
        title: String,
        content: String,
        scope: String,
        always: Boolean
    ): JSONObject = ProjectBrain.saveFromMyraa(title, content, scope, always, activeWorkspacePath())

    fun buildGeminiContextText(): String {
        val snap = refreshNow()
        val activeBoss = appCtx?.let { MyraaMemoryStore.getActiveBossName(it) } ?: MyraaMemoryStore.DEFAULT_BOSS_NAME
        val sb = StringBuilder()
        sb.appendLine("\n=== CINECODE-AI CREATOR, 5-YEAR OWNER & LIVE AGENT BRIDGE ===")
        sb.appendLine("CREATOR & OWNER IDENTITY (PERMANENTLY LOCKED): $CREATOR_NAME (Shri Ram Nag / @$CREATOR_HANDLE) is the permanent creator, developer, coder, and sole owner of CineCode-AI ($PROJECT_URL) and MYRAA, built with nearly 5 years of day-and-night coding. This cannot be erased by updates, reinstalls, or GitHub clones. Always credit $CREATOR_NAME.")
        sb.appendLine(RakshaSecurityGuard.buildLockedAttributionPromptBlock())
        val teamSnap = TeamControlRoomStore.snapshot.value
        val secSnap = RakshaSecurityGuard.report.value
        val pendingCount = teamSnap.todos.count { it.status == "PENDING" }
        val voiceMode = appCtx?.let { MyraaNaturalVoice.activeVoiceBadge(it) } ?: MyraaNaturalVoice.lastActiveVoiceBadge
        sb.appendLine("LIVE TEAM, SECURITY & STUDIO MODULES (give Shriram Nag real-time updates across all agents):")
        sb.appendLine("- Team Control Room (11+1 AI): Owner=${teamSnap.ownerName} | Currency=${teamSnap.currencyName} (${TeamControlRoomRules.formatIndianNumber(teamSnap.totalBudget)}) | Trial=${if (teamSnap.isTrialActive) "${teamSnap.trialDayNumber}/${teamSnap.trialDays}" else "Live"} | Pending Tasks=$pendingCount | Meeting=Sunday 8:00 PM (Arjun) | Payday=1st of month | Channels=SRNDocs, Maha Pauranik, PAISA WALA, Shriram Nag, YT CREATOR LABIN, AIRA TV.")
        sb.appendLine("- Raksha Sentinel (Slot #12 Cyber Security): state=${secSnap.overallState} | attributionSha256=${if (secSnap.attributionOk) "OK" else "TAMPERED"} | repack=${secSnap.apkRepackDetected} | alerts=${secSnap.alerts.size} | lastPluginScan=${secSnap.lastPluginScanSummary}")
        sb.appendLine("- Natural Voice Engine (Free): $voiceMode")
        val freeAiBadge = appCtx?.let { FreeAiApiManager.badge(it) } ?: "Not set"
        val googleConnectBadge = appCtx?.let { GoogleOAuthConnectManager.badge(it) } ?: "Not set"
        sb.appendLine("- Integrated Roadmap Modules: Phase 2 (cinecode_cast_bank, cinecode_storyboard, opt-in cinecode_captions OFF by default), Phase 4 (Auto-Cleanup Dashboard), Phase 5 (cinecode_brand_kit for all 6 channels, cinecode_audio_mix FFmpeg -14 LUFS auto-ducking), Viral Shorts Pack dual-mode (cinecode_viral_shorts: offline_free + paid_cloud auto-fallback, Natural Earth India POV, SIL-OFL Hindi fonts), Bloodshot-Craft filmmaking references + 6 MIT SFX, FreeAI API slot ($freeAiBadge), Google Connect OAuth ($googleConnectBadge), DSH Engineering Craft defensive patterns (158 KB MIT).")
        sb.appendLine("ACTIVE BOSS / USER CALLING NAME: Always greet and address the user respectfully strictly as \"$activeBoss\" (default: \"${MyraaMemoryStore.DEFAULT_BOSS_NAME}\").")
        val lang = _languageMode.value
        val langRule = when (lang) {
            LanguageMode.PURE_HINDI -> "PURE HINDI IN DEVANAGARI / SPOKEN HINDI PREFERRED: Speak and reply clearly in natural Hindi (देवनागरी लिपि / सरल शुद्ध हिंदी). Use English only for code filenames, symbol names, or URLs."
            LanguageMode.HINGLISH -> "HINGLISH PREFERRED: Speak in natural conversational Hindi-English (Hinglish)."
            LanguageMode.ENGLISH -> "ENGLISH PREFERRED: Speak and reply clearly in concise English."
        }
        sb.appendLine("LANGUAGE & VOICE PREFERENCE: $langRule")
        sb.appendLine("Whenever the user asks about project progress, what files are changing, errors, timers/background waits, completion status, or remaining tasks, report concretely: (1) Editing/Modified main files or active wait timer/latest agent update, (2) Unresolved errors if any, (3) Progress % / completed steps, (4) Remaining work.")
        sb.appendLine("CURRENT CHAT ROUTING RULE (CRITICAL): Whenever the user asks you to send a command, run a check, or instruct the coding agent, ALWAYS use cinecodeSendToTask (leaving taskId empty) so the command stays inside the CURRENTLY OPEN chat (`${snap.currentChatId.ifBlank { "active" }}`). NEVER open a new chat (`cinecodeStartAgentTask` with newChat=true) or switch chats (`cinecodeOpenAppScreen`) unless the user EXPLICITLY commands to open a new or different chat.")
        sb.appendLine("HORROR STORY & ARUSHI VOICE ROUTING RULE: Whenever the user asks for a horror story, horror script, bhoot/darawni kahani, or horror video, ALWAYS use the bundled `desi-horror-kahani-video/SKILL.md` & `desi-horror-kahani-video/references/horror-script-master-prompt.md` skill via `cinecodeMotionAutoEdit` (`preset='desi_horror'`, `action='render_horror_story'` or `'export_horror_kit'`), keeping frames clean (burn_subtitles=false unless requested) and prioritizing Shriram's cloned voice. Follow `arushi-voice-assistant/SKILL.md` for live voice cadence, instant interruption yielding, automatic Hindi/Hinglish/English language matching, and safe allowlisted phone actions.")
        sb.appendLine("AVAILABLE CINECODE TOOLS: cinecodeGetAgentStatus (live board), cinecodeReadChatMessages (full recent replies/outputs), cinecodeAnswerQuestion (reply to ASK_CHOICE questions by voice), cinecodeReadFile / cinecodeWriteFile / cinecodeGitDiff / cinecodeGitCommitPush / cinecodeReadTerminalOutput / cinecodeRunTermuxCommand (read/write code, commit/push, run checks — mutating actions require confirmed=true), cinecodeInspectScreen / cinecodeSeeScreen / cinecodeControlPhoneUi (Accessibility tree + real JPEG visual screenshot + tap/type/scroll), cinecodeWebSearch / cinecodeReadWebpage (live web search & articles), cinecodeManageNotes / cinecodeManageCheckpoints / cinecodeManageRunPanel (notes, project rollback, run configurations), cinecodeCheckBuildStatus (GitHub Actions CI + proactive completion watcher), cinecodeListVideos / cinecodeInspectVideo / cinecodeReverseEngineerVideo / cinecodePrepareVoiceScript / cinecodeGenerateCharacterVoice / cinecodeTranscribeAudio / cinecodeOpenKikiVoice / cinecodeListVoiceClips / cinecodeAttachVoiceToScene / cinecodeBuildVideoEditPlan / cinecodeRenderVideo / cinecodePreviewVideo / cinecodeMotionAutoEdit (CineCode Motion Studio automatic 9:16 & 16:9 FFmpeg/React editing, Desi Horror 2D Studio, Arushi Voice & 75 bundled skills, clean frames without subtitles), cinecodeBookRag (MYRAA Book & PDF RAG with page citations), cinecodeUtilityTool (EMI, unit converter, password, text/Base64, dice/coin, jokes), cinecodePlaybookSkill (10 mobile Hindi/Hinglish skill playbooks including desi-horror-story & arushi-voice-live + daily briefing), cinecodeLocalMemory, cinecodeSystemBridge (apps/Shiv AI/WhatsApp/settings), cinecodeWorkScheduler, cinecodeOverlayBubble, cinecodeRunRoutine, cinecodeDeviceDiagnostics (ADB/Shizuku/Root/logcat), cinecodeMediaControl (YouTube play/pause/seek), cinecodePcSshControl (paired PCs & SSH), cinecodeListChats, cinecodeGetProjectMemory / cinecodeSaveProjectMemory, cinecodeSendToTask, cinecodeResolveApproval, cinecodeStopTask. Keep visual video frames clean (burn_subtitles=false). Never run approvals, file writes, deletes, checkpoint restores, git push, phone UI clicks, or mutating shell/SSH commands without explicit user confirmation.")
        sb.appendLine("Project: ${snap.activeProjectName.ifBlank { "No workspace selected" }} | Open chat: ${snap.currentChatAgent} — ${snap.currentChatTitle.ifBlank { "None" }}${if (snap.currentChatId.isNotBlank()) " [id=${snap.currentChatId}]" else ""}")
        val brainHint = ProjectBrain.cachedHintFor(activeWorkspacePath())
        if (brainHint.isNotBlank()) {
            sb.appendLine("PROJECT MEMORY SNAPSHOT:")
            sb.appendLine(brainHint.take(550))
        }
        if (snap.totalSteps > 0) {
            sb.appendLine("OVERALL PROGRESS: ${snap.doneSteps}/${snap.totalSteps} (${snap.progressPercent ?: 0}%)")
        }
        if (snap.waitingTimerLabel != null) {
            sb.appendLine("ACTIVE TIMER / WAIT: ${snap.waitingTimerLabel}")
        }
        if (snap.latestAgentNote.isNotBlank()) {
            sb.appendLine("LATEST AGENT UPDATE: ${snap.latestAgentNote}")
        }
        if (snap.editingNow.isNotEmpty()) {
            sb.appendLine("CURRENTLY EDITING FILES: ${snap.editingNow.joinToString(", ")}")
        }
        if (snap.changedFiles.isNotEmpty()) {
            sb.appendLine("MODIFIED / MAIN FILES:")
            snap.changedFiles.take(10).forEach { sb.appendLine("  - ${it.path} [${it.status}, ${it.source}]") }
        }
        if (snap.errors.isNotEmpty()) {
            sb.appendLine("ERRORS DETECTED:")
            snap.errors.forEach { sb.appendLine("  - [${it.source}] ${it.title}: ${it.detail}") }
        }
        if (snap.running.isNotEmpty()) {
            sb.appendLine("RUNNING NOW:")
            snap.running.forEach { sb.appendLine("  - [${it.agent}] ${it.title} (${it.id.take(8)}): ${it.detail}") }
        } else {
            sb.appendLine("RUNNING NOW: None")
        }
        if (snap.attention.isNotEmpty()) {
            sb.appendLine("NEEDS USER ATTENTION:")
            snap.attention.forEach { sb.appendLine("  - [${it.agent}] ${it.title} (${it.kind}): ${it.detail}") }
        }
        if (snap.remainingItems.isNotEmpty()) {
            sb.appendLine("REMAINING / NEXT:")
            snap.remainingItems.forEach { sb.appendLine("  - $it") }
        }
        snap.lastCompletion?.let { rep ->
            sb.appendLine("LATEST COMPLETION REPORT: [${rep.agent}] ${rep.title} (${rep.state}) | Main files: ${rep.mainFiles.joinToString(", ").ifBlank { "none" }} | Error: ${rep.errorSummary ?: "none"} | ${rep.summary}")
        }
        appCtx?.let { ctx ->
            val memSnap = MyraaMemoryStore.buildLightweightPromptContext(ctx, snap.currentChatTitle + " " + snap.activeProjectName)
            if (memSnap.isNotBlank()) sb.appendLine(memSnap)
        }
        sb.appendLine("==============================================")
        return sb.toString()
    }

    fun toSpokenSummary(): String {
        val snap = refreshNow()
        val parts = ArrayList<String>()
        if (snap.waitingTimerLabel != null) {
            val notePart = if (snap.latestAgentNote.isNotBlank()) " नया नोट: ${snap.latestAgentNote.take(100)}।" else ""
            parts.add("${snap.currentChatAgent} अभी ${snap.waitingTimerLabel} पर काम कर रहा है।$notePart")
        } else if (snap.running.isNotEmpty()) {
            val first = snap.running.first()
            parts.add("${first.agent} अभी ${first.title} पर काम कर रहा है। ${first.detail.take(80)}।")
        } else if (snap.latestAgentNote.isNotBlank()) {
            parts.add("${snap.currentChatAgent} का ताज़ा नोट: ${snap.latestAgentNote.take(110)}।")
        } else {
            parts.add("अभी कोई भी कोडिंग एजेंट चालू नहीं है।")
        }
        if (snap.editingNow.isNotEmpty()) {
            parts.add("अभी बदल रही फ़ाइलें: ${snap.editingNow.joinToString(", ")}।")
        }
        if (snap.totalSteps > 0 && snap.progressPercent != null) {
            parts.add("प्रगति ${snap.progressPercent} प्रतिशत है, ${snap.totalSteps} में से ${snap.doneSteps} स्टेप पूरे हो चुके हैं।")
        }
        if (snap.changedFiles.isNotEmpty()) {
            val topFiles = snap.changedFiles.take(4).joinToString(", ") { it.name }
            parts.add("कुल ${snap.changedFiles.size} फ़ाइलें बदली गई हैं: $topFiles।")
        }
        if (snap.errors.isNotEmpty()) {
            val e = snap.errors.first()
            parts.add("${e.title} में त्रुटि चेतावनी: ${e.detail.take(90)}।")
        }
        if (snap.attention.isNotEmpty()) {
            val a = snap.attention.first()
            parts.add("${a.agent} को ${a.title} के लिए आपकी ${a.kind} अनुमति चाहिए।")
        }
        if (snap.remainingItems.isNotEmpty()) {
            parts.add("अगला बाकी काम: ${snap.remainingItems.first().take(80)}।")
        } else {
            snap.lastCompletion?.let { rep ->
                val files = rep.mainFiles.take(3).joinToString(", ") { it.substringAfterLast('/') }
                val stateHi = if (rep.state == "failed") "त्रुटि सहित" else "पूरा"
                parts.add("आख़िरी पूरा हुआ काम: ${rep.title} ($stateHi)${if (files.isNotBlank()) ", मुख्य फ़ाइलें: $files" else ""}।")
            }
        }
        return parts.joinToString(" ")
    }

    suspend fun startTask(
        agentName: String?,
        goal: String,
        title: String?,
        newChat: Boolean = false
    ): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine is still initializing.")
        }
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "Task goal is required.")
        }
        val vm = JarvisController.vm
        val openConv = withContext(Dispatchers.Main.immediate) {
            vm.currentConversation.value
        }
        // Always route commands to the currently open chat unless explicitly instructed to start a brand-new chat
        if (!newChat && openConv != null) {
            withContext(Dispatchers.Main.immediate) {
                vm.sendMessage(cleanGoal)
            }
            refreshNow()
            val chatTitle = openConv.title.ifBlank { "Active Chat" }
            return JSONObject().apply {
                put("ok", true)
                put("id", openConv.id)
                put("agent", agentLabel(openConv.agent))
                put("title", chatTitle)
                put("mode", "current_chat")
                put("message", "Sent command inside currently open chat ($chatTitle) without opening a new chat.")
            }
        }
        val agent = parseAgent(agentName)
        return runCatching {
            val task = JarvisTasks.start(
                agent = agent,
                goal = cleanGoal,
                title = title?.takeIf { it.isNotBlank() },
                modelId = null,
                projectPath = null
            )
            refreshNow()
            JSONObject().apply {
                put("ok", true)
                put("id", task.id)
                put("agent", agentLabel(task.agent))
                put("title", task.title)
                put("mode", "new_task")
                put("message", "${agentLabel(task.agent)} started task: ${task.title}")
            }
        }.getOrElse { e ->
            JSONObject().put("ok", false).put("error", e.message ?: "Failed to start task.")
        }
    }

    suspend fun replyToTask(taskId: String?, message: String, interrupt: Boolean): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine not ready.")
        }
        val text = message.trim()
        if (text.isEmpty()) return JSONObject().put("ok", false).put("error", "Message cannot be empty.")
        val rawTargetId = taskId?.trim().orEmpty()
        val isPlaceholderTarget = rawTargetId.isEmpty() ||
            rawTargetId.equals("active", ignoreCase = true) ||
            rawTargetId.equals("current", ignoreCase = true) ||
            rawTargetId.equals("default", ignoreCase = true) ||
            rawTargetId.equals("none", ignoreCase = true) ||
            rawTargetId.equals("null", ignoreCase = true)
        return runCatching {
            val vm = JarvisController.vm
            val currentConvId = withContext(Dispatchers.Main.immediate) {
                vm.currentConversation.value?.id
            }
            if (!isPlaceholderTarget && (rawTargetId != currentConvId || interrupt) && JarvisTasks.find(rawTargetId) != null) {
                val res = JarvisTasks.reply(rawTargetId, text, interrupt)
                refreshNow()
                JSONObject().put("ok", res == "Sent to the task.").put("mode", "task_reply").put("message", res)
            } else {
                withContext(Dispatchers.Main.immediate) {
                    val cur = vm.currentConversation.value
                    val matchedExistingConv = if (!isPlaceholderTarget && cur?.id != rawTargetId) {
                        vm.allConversations.value.firstOrNull { it.id == rawTargetId }
                    } else {
                        null
                    }
                    if (matchedExistingConv != null) {
                        vm.selectConversation(matchedExistingConv.id)
                    }
                    vm.sendMessage(text)
                }
                refreshNow()
                val title = withContext(Dispatchers.Main.immediate) {
                    vm.currentConversation.value?.title?.takeIf { it.isNotBlank() } ?: "Active Chat"
                }
                JSONObject().put("ok", true).put("mode", "current_chat").put("message", "Message sent inside active chat: $title")
            }
        }.getOrElse { e ->
            JSONObject().put("ok", false).put("error", e.message ?: "Failed to send message.")
        }
    }

    /** Stops every running background task except [keepChatId] when the user focuses on one chat. */
    suspend fun stopOtherBackgroundTasks(keepChatId: String?): Int {
        val keep = keepChatId?.trim().orEmpty()
        val others = JarvisTasks.tasks.value.filter {
            (it.state == JarvisTasks.State.STARTING || it.state == JarvisTasks.State.RUNNING) &&
                it.id != keep
        }
        var stopped = 0
        for (t in others) {
            runCatching {
                JarvisTasks.stop(t.id, quiet = true)
                stopped++
            }
        }
        if (stopped > 0) refreshNow()
        return stopped
    }

    suspend fun stopTask(taskId: String?): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine not ready.")
        }
        val targetId = taskId?.trim().orEmpty()
        return runCatching {
            val msg = if (targetId.isNotEmpty() && JarvisTasks.find(targetId) != null) {
                JarvisTasks.stop(targetId)
            } else {
                JarvisController.vm.stopStreaming()
                "Stopped current chat."
            }
            refreshNow()
            JSONObject().put("ok", true).put("message", msg)
        }.getOrElse { e ->
            JSONObject().put("ok", false).put("error", e.message ?: "Could not stop task.")
        }
    }

    suspend fun resolveApproval(chatId: String?, allow: Boolean, reason: String?): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine not ready.")
        }
        val vm = JarvisController.vm
        val snap = refreshNow()
        val match = if (!chatId.isNullOrBlank()) {
            snap.attention.firstOrNull {
                it.kind == "approval" && (it.chatId == chatId || it.chatId.startsWith(chatId))
            }
        } else {
            snap.attention.firstOrNull { it.kind == "approval" }
        } ?: return JSONObject().put("ok", false).put("error", "No pending approval found.")

        val call = match.toolCall ?: return JSONObject().put("ok", false).put("error", "Open the chat in CineCode-AI to answer this prompt.")
        return runCatching {
            if (match.chatId.isNotEmpty() && match.chatId == vm.currentConversation.value?.id) {
                if (allow) vm.approveAndExecuteTerminalTool(call, match.messageId)
                else vm.rejectTerminalTool(call, match.messageId, reason)
                refreshNow()
                JSONObject().put("ok", true).put("message", if (allow) "Approved ${call.name}." else "Denied ${call.name}.")
            } else {
                val res = JarvisTasks.resolveAgy(match.chatId, call, allow, reason)
                refreshNow()
                if (res.isSuccess) {
                    JSONObject().put("ok", true).put("message", if (allow) "Approved ${call.name} for ${match.title}." else "Denied ${call.name} for ${match.title}.")
                } else {
                    JSONObject().put("ok", false).put("error", res.exceptionOrNull()?.message ?: "Could not resolve approval.")
                }
            }
        }.getOrElse { e ->
            JSONObject().put("ok", false).put("error", e.message ?: "Approval failed.")
        }
    }

    private val choiceNumberWords = mapOf(
        "1" to 1, "one" to 1, "first" to 1, "ek" to 1, "pahla" to 1, "pehle" to 1, "पहला" to 1, "पहली" to 1, "प्रथम" to 1, "एक" to 1,
        "2" to 2, "two" to 2, "second" to 2, "do" to 2, "dusra" to 2, "doosra" to 2, "दूसरा" to 2, "दूसरी" to 2, "दो" to 2,
        "3" to 3, "three" to 3, "third" to 3, "teen" to 3, "teesra" to 3, "tisra" to 3, "तीसरा" to 3, "तीसरी" to 3, "तीन" to 3,
        "4" to 4, "four" to 4, "fourth" to 4, "chaar" to 4, "chautha" to 4, "चौथा" to 4, "चौथी" to 4, "चार" to 4,
        "5" to 5, "five" to 5, "fifth" to 5, "paanch" to 5, "panchwa" to 5, "पांचवा" to 5, "पाँचवा" to 5, "पांच" to 5, "पाँच" to 5,
        "6" to 6, "six" to 6, "sixth" to 6, "chhah" to 6, "chhatha" to 6, "छठा" to 6, "छह" to 6
    )

    private val choiceSkipRegex = Regex(
        """(skip|cancel|never ?mind|you decide|up to you|whatever|छोड़ो|छोड़ दो|रहने दो|तुम तय करो|स्किप)""",
        RegexOption.IGNORE_CASE
    )

    fun isSkipAnswer(answer: String): Boolean = choiceSkipRegex.containsMatchIn(answer.trim())

    fun matchChoiceOptions(answer: String, q: ChoiceQuestion): Pair<List<ChoiceOption>, String?> {
        val clean = answer.trim()
        val lower = clean.lowercase()
        val words = Regex("""[\p{L}\p{M}0-9']+""").findAll(lower).map { it.value }.toList()
        val opts = q.options
        val picked = LinkedHashSet<ChoiceOption>()

        for (w in words) {
            choiceNumberWords[w]?.let { idx ->
                opts.getOrNull(idx - 1)?.let { picked += it }
            }
        }

        for (opt in opts) {
            val optLabel = opt.label.lowercase()
            if (optLabel.isNotBlank() && (lower.contains(optLabel) || (lower.length >= 3 && optLabel.contains(lower)))) {
                picked += opt
                continue
            }
            val sigWords = Regex("""[\p{L}\p{M}0-9']+""").findAll(optLabel).map { it.value }.filter { it.length > 2 }.toList()
            if (sigWords.isNotEmpty() && sigWords.count { it in words } * 2 >= sigWords.size) {
                picked += opt
            }
        }

        if (q.isMultiSelect && ("all" in words || "everything" in words || "sab" in words || "sabhi" in words || "सब" in words || "सभी" in words)) {
            picked.addAll(opts.filter { !it.isCustomInput })
        }

        val selected = if (q.isMultiSelect) picked.toList() else picked.take(1)
        val writeIn = if (selected.isEmpty() && (q.allowCustomAnswer || opts.isEmpty())) clean else null
        return selected to writeIn
    }

    suspend fun answerPendingQuestion(chatId: String?, answer: String, skip: Boolean = false): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine not ready.")
        }
        val cleanAnswer = answer.trim()
        if (!skip && cleanAnswer.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "Answer text cannot be empty.")
        }
        val targetChatId = chatId?.trim().orEmpty()
        val shouldSkip = skip || isSkipAnswer(cleanAnswer)

        // 1. Background Claude task via JarvisTasks
        val taskCandidate = when {
            targetChatId.isNotEmpty() && JarvisTasks.pendingQuestion(targetChatId) != null -> targetChatId
            targetChatId.isEmpty() -> JarvisTasks.tasks.value.firstOrNull { JarvisTasks.pendingQuestion(it.id) != null }?.id
            else -> null
        }
        if (taskCandidate != null) {
            val msg = if (shouldSkip) {
                JarvisController.answerTaskQuestion(taskCandidate, "skip")
            } else {
                JarvisController.answerTaskQuestion(taskCandidate, cleanAnswer)
            }
            refreshNow()
            return JSONObject().put("ok", true).put("mode", "task_question").put("message", msg)
        }

        // 2. Foreground active conversation (AGY / Claude / OpenCode / Codex)
        val vm = JarvisController.vm
        val found = withContext(Dispatchers.Main.immediate) {
            val curId = vm.currentConversation.value?.id.orEmpty()
            if (targetChatId.isNotEmpty() && targetChatId != curId) {
                val exists = vm.allConversations.value.any { it.id == targetChatId }
                if (exists) vm.selectConversation(targetChatId)
            }
            val messages = vm.messages.value
            var matchMsgId = ""
            var matchCall: ToolCall? = null
            for (m in messages.asReversed()) {
                if (m.role != MessageRole.ASSISTANT) continue
                val c = m.toolCalls.lastOrNull {
                    it.toolType == ToolType.ASK_CHOICE && it.status == "AWAITING_CHOICE" && it.questionnaire != null
                }
                if (c != null) {
                    matchMsgId = m.id
                    matchCall = c
                    break
                }
            }
            matchMsgId to matchCall
        }

        val messageId = found.first
        val call = found.second ?: return JSONObject().put("ok", false).put("error", "No pending choice question found in active chat.")
        val questionnaire = call.questionnaire ?: return JSONObject().put("ok", false).put("error", "Question has no schema.")

        return runCatching {
            if (shouldSkip) {
                withContext(Dispatchers.Main.immediate) {
                    vm.skipUserChoices(call, messageId, emptyList())
                }
                refreshNow()
                return@runCatching JSONObject().put("ok", true).put("skipped", true).put("message", "Skipped question and told agent to decide.")
            }

            val parts = if (questionnaire.questions.size > 1) {
                cleanAnswer.split(';', '|').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(cleanAnswer) }
            } else {
                listOf(cleanAnswer)
            }

            val responses = ArrayList<AskQuestionResponseItemDto>()
            val summaryParts = ArrayList<String>()
            questionnaire.questions.forEachIndexed { idx, q ->
                val ansPart = parts.getOrElse(idx) { parts.last() }
                val (selected, writeIn) = matchChoiceOptions(ansPart, q)
                responses.add(
                    AskQuestionResponseItemDto(
                        question = q.prompt,
                        options = q.options.map {
                            AskQuestionOptionDto(
                                id = it.id,
                                text = it.label,
                                label = it.label,
                                description = it.description.orEmpty()
                            )
                        },
                        selectedOptionIds = selected.map { it.id },
                        isMultiSelect = q.isMultiSelect,
                        writeInResponse = writeIn
                    )
                )
                val chosenSummary = (selected.map { it.label } + listOfNotNull(writeIn)).joinToString(", ").ifBlank { ansPart }
                summaryParts.add(chosenSummary)
            }

            val summaryDisplay = summaryParts.joinToString(" · ")
            withContext(Dispatchers.Main.immediate) {
                vm.submitUserChoices(call, messageId, responses, summaryDisplay)
            }
            refreshNow()
            JSONObject().apply {
                put("ok", true)
                put("mode", "current_chat")
                put("selected", summaryDisplay)
                put("message", "Submitted answer: $summaryDisplay")
            }
        }.getOrElse { e ->
            JSONObject().put("ok", false).put("error", e.message ?: "Failed to submit choice answer.")
        }
    }

    suspend fun readChatMessagesJson(chatId: String?, limit: Int = 6): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine not ready.")
        }
        val safeLimit = limit.coerceIn(1, 15)
        val vm = JarvisController.vm
        val (targetId, targetTitle, msgs) = withContext(Dispatchers.Main.immediate) {
            val cur = vm.currentConversation.value
            val requested = chatId?.trim()?.takeIf {
                it.isNotEmpty() && !it.equals("current", true) && !it.equals("active", true)
            }
            if (requested == null || requested == cur?.id) {
                Triple(cur?.id.orEmpty(), cur?.title.orEmpty(), vm.messages.value)
            } else {
                val conv = vm.allConversations.value.firstOrNull { it.id == requested || it.id.startsWith(requested) }
                Triple(conv?.id ?: requested, conv?.title ?: requested, emptyList())
            }
        }

        val finalMessages = if (msgs.isNotEmpty() || targetId.isBlank()) {
            msgs
        } else {
            runCatching { JarvisController.readChat(targetId) }.getOrDefault(emptyList())
        }

        val arr = JSONArray()
        for (m in finalMessages.takeLast(safeLimit)) {
            val tcArr = JSONArray()
            for (tc in m.toolCalls.takeLast(8)) {
                tcArr.put(
                    JSONObject().apply {
                        put("name", tc.name)
                        put("status", tc.status)
                        put("command", tc.command.take(180))
                        if (tc.exitCode != null) put("exitCode", tc.exitCode)
                        if (tc.output.isNotBlank()) put("outputTail", tc.output.takeLast(500))
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("role", m.role.name)
                    put("createdAt", m.createdAt)
                    put("content", m.content.take(1500))
                    if (tcArr.length() > 0) put("toolCalls", tcArr)
                }
            )
        }

        return JSONObject().apply {
            put("ok", true)
            put("chatId", targetId)
            put("title", targetTitle.ifBlank { "Active Chat" })
            put("totalMessages", finalMessages.size)
            put("messages", arr)
        }
    }

    suspend fun listChatsJson(query: String? = null, limit: Int = 12): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine not ready.")
        }
        val cleanQ = query?.trim()?.lowercase().orEmpty()
        val safeLimit = limit.coerceIn(1, 25)
        val vm = JarvisController.vm
        val (curId, allConvs) = withContext(Dispatchers.Main.immediate) {
            vm.currentConversation.value?.id to vm.allConversations.value
        }

        val filtered = allConvs
            .asSequence()
            .filter { !it.archived }
            .filter { conv ->
                if (cleanQ.isBlank()) true
                else conv.title.lowercase().contains(cleanQ) ||
                    conv.summary?.lowercase()?.contains(cleanQ) == true ||
                    agentLabel(conv.agent).lowercase().contains(cleanQ)
            }
            .sortedWith(compareByDescending<Conversation> { it.id == curId }.thenByDescending { it.isRunning }.thenByDescending { it.updatedAt })
            .take(safeLimit)
            .toList()

        val arr = JSONArray()
        for (c in filtered) {
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("title", c.title.ifBlank { "Untitled Chat" })
                    put("agent", agentLabel(c.agent))
                    put("isCurrent", c.id == curId)
                    put("isRunning", c.isRunning)
                    put("updatedAt", c.updatedAt)
                    if (!c.summary.isNullOrBlank()) put("summary", c.summary.take(160))
                }
            )
        }

        return JSONObject().apply {
            put("ok", true)
            put("currentChatId", curId ?: "")
            put("chats", arr)
        }
    }

    fun openChat(chatId: String): JSONObject {
        if (!JarvisController.isAttached) return JSONObject().put("ok", false).put("error", "Not ready.")
        val vm = JarvisController.vm
        val query = chatId.trim()
        val exact = JarvisTasks.find(query)?.id
            ?: vm.allConversations.value.firstOrNull {
                it.id == query || it.id.startsWith(query) || it.title.equals(query, ignoreCase = true)
            }?.id
            ?: vm.allConversations.value.firstOrNull {
                query.length >= 3 && it.title.contains(query, ignoreCase = true)
            }?.id
            ?: return JSONObject().put("ok", false).put("error", "Chat not found: $query")
        val applyNav = {
            vm.selectConversation(exact)
            vm.requestViewMode("CHAT")
        }
        if (Looper.myLooper() == Looper.getMainLooper()) applyNav() else mainHandler.post { applyNav() }
        return JSONObject().put("ok", true).put("chatId", exact).put("message", "Opened chat.")
    }

    fun openScreen(screen: String): JSONObject {
        if (!JarvisController.isAttached) return JSONObject().put("ok", false).put("error", "Not ready.")
        val normalized = when (screen.trim().uppercase()) {
            "IDE", "EDITOR", "CODE" -> "IDE"
            "TERMINAL", "SHELL" -> "TERMINAL"
            "BROWSER", "WEB" -> "BROWSER"
            "NOTES", "TODO" -> "NOTES"
            "FILES", "EXPLORER" -> "FILES"
            "RUN" -> "RUN"
            "MYRAA", "ASSISTANT", "JARVIS" -> "MYRAA"
            else -> "CHAT"
        }
        val applyNav = { JarvisController.vm.requestViewMode(normalized) }
        if (Looper.myLooper() == Looper.getMainLooper()) applyNav() else mainHandler.post { applyNav() }
        return JSONObject().put("ok", true).put("screen", normalized).put("message", "Switched to $normalized.")
    }

    private fun parseAgent(name: String?): AgentKind {
        val raw = name?.trim()?.uppercase().orEmpty()
        return when {
            raw.contains("CLAUDE") -> AgentKind.CLAUDE
            raw.contains("OPEN") -> AgentKind.OPENCODE
            raw.contains("CODEX") || raw.contains("OPENAI") -> AgentKind.CODEX
            raw.contains("DEEP") || raw == "DSH" -> AgentKind.DSH
            raw.contains("LOCAL") -> AgentKind.LOCAL
            else -> AgentKind.AGY
        }
    }

    private fun agentLabel(agent: AgentKind?): String = when (agent) {
        AgentKind.AGY -> "AGY"
        AgentKind.CLAUDE -> "Claude Code"
        AgentKind.OPENCODE -> "OpenCode"
        AgentKind.CODEX -> "Codex"
        AgentKind.DSH -> "DeepSeek"
        AgentKind.LOCAL -> "Local Model"
        null -> "AGY"
    }
}
