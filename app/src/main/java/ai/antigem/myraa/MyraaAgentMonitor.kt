package ai.antigem.myraa

import android.content.Context
import android.content.SharedPreferences
import ai.antigem.data.agent.ChatCompletionMonitor
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.jarvis.JarvisManagers
import ai.antigem.data.jarvis.JarvisTasks
import ai.antigem.data.memory.ProjectBrain
import ai.antigem.domain.model.AgentKind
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
        val kind: String, // "editing" | "error" | "completed" | "failed" | "status"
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
    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    private val _liveEvents = MutableSharedFlow<LiveEvent>(extraBufferCapacity = 24)
    val liveEvents: SharedFlow<LiveEvent> = _liveEvents.asSharedFlow()

    private val _autoAnnounceEnabled = MutableStateFlow(true)
    val autoAnnounceEnabled: StateFlow<Boolean> = _autoAnnounceEnabled.asStateFlow()

    @Volatile
    var isGeminiLiveConnected: Boolean = false

    private val _bannerDismissed = MutableStateFlow(false)

    private var prefs: SharedPreferences? = null

    @Volatile
    private var started = false

    @Volatile
    private var cachedGitFiles: List<FileChangeItem> = emptyList()

    @Volatile
    private var lastGitCheckMs: Long = 0L

    private val gitCheckInFlight = AtomicBoolean(false)
    private val seenEditingFiles = ConcurrentHashMap<String, Long>()
    private val seenErrorIds = ConcurrentHashMap<String, Boolean>()
    private val lastTaskStates = ConcurrentHashMap<String, JarvisTasks.State>()
    private val seenCompletionKeys = ConcurrentHashMap<String, Boolean>()

    @Volatile
    private var lastCompletionReport: CompletionReport? = null

    @Volatile
    private var lastObservedStatusKey: String = ""

    private val timerDurationRegex = Regex("""(\d+)\s*(second|sec|seconds|s|minute|min|minutes|सेकंड|मिनट)\b""", RegexOption.IGNORE_CASE)

    fun ensureStarted(context: Context? = null) {
        if (context != null && prefs == null) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _autoAnnounceEnabled.value = sp.getBoolean(PREF_AUTO_ANNOUNCE, true)
        }
        if (started) return
        started = true
        ProjectBrain.refreshCacheAsync(activeWorkspacePath())
        scope.launch {
            while (isActive) {
                runCatching { maybeRefreshGitChanges() }
                runCatching { refreshNow() }
                delay(1200)
            }
        }
        scope.launch {
            ChatCompletionMonitor.events.collect { conv ->
                runCatching { onChatCompleted(conv) }
            }
        }
    }

    fun setAutoAnnounce(context: Context, enabled: Boolean) {
        val sp = prefs ?: context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { prefs = it }
        sp.edit().putBoolean(PREF_AUTO_ANNOUNCE, enabled).apply()
        _autoAnnounceEnabled.value = enabled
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

    private fun maybeRefreshGitChanges() {
        val now = System.currentTimeMillis()
        if (now - lastGitCheckMs < 3000L) return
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
        val latestAgentNote = latestAssistantWithText?.content?.let(::cleanAgentSnippet).orEmpty()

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
        val isBackgroundWaiting = !curActive && (curBgActive || activeRunningTool != null)
        val timerRefTime = when {
            activeRunningToolMsgTime > 0L -> activeRunningToolMsgTime
            lastToolWasSchedule && lastToolCallMsgTime > 0L -> lastToolCallMsgTime
            latestAssistantWithText != null -> latestAssistantWithText.createdAt
            else -> now
        }
        val elapsedTimerSecs = ((now - timerRefTime) / 1000L).coerceAtLeast(0L)
        val noteMentionsWait = latestAgentNote.contains("timer", ignoreCase = true) ||
            latestAgentNote.contains("schedule", ignoreCase = true) ||
            latestAgentNote.contains("wait", ignoreCase = true) ||
            latestAgentNote.contains("baad", ignoreCase = true)
        val waitingTimerLabel: String? = when {
            runningIsTimer && parsedTimerSecs != null -> {
                val left = (parsedTimerSecs - elapsedTimerSecs).coerceAtLeast(0L)
                if (left > 0L) "Timer ${parsedTimerSecs}s (${left}s left)" else "Timer ${parsedTimerSecs}s finishing..."
            }
            runningIsTimer -> "Waiting on schedule (${elapsedTimerSecs}s)"
            (curBgActive || curActive) && parsedTimerSecs != null && (noteMentionsWait || lastToolWasSchedule) && elapsedTimerSecs <= parsedTimerSecs + 60L -> {
                val left = (parsedTimerSecs - elapsedTimerSecs).coerceAtLeast(0L)
                if (left > 0L) "Timer ${parsedTimerSecs}s (${left}s left)" else "Background task verifying..."
            }
            activeRunningTool != null && !curActive -> "Background: ${activeRunningTool.name} (${elapsedTimerSecs}s)"
            curBgActive -> "Background wait (${elapsedTimerSecs}s)"
            else -> null
        }

        // 1. Foreground chat currently open in ChatScreen (active OR running background timer/tool)
        if (curConv != null && (curActive || curBgActive || activeRunningTool != null || waitingTimerLabel != null)) {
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
        for (t in tasks) {
            val label = agentLabel(t.agent)
            val prevState = lastTaskStates.put(t.id, t.state)
            when (t.state) {
                JarvisTasks.State.STARTING,
                JarvisTasks.State.RUNNING -> {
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
                    attention.add(
                        AttentionItem(
                            chatId = t.id,
                            agent = label,
                            title = t.title,
                            kind = "question",
                            detail = t.note.ifBlank { "Waiting for your answer" }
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
        msgs.lastOrNull { it.role == MessageRole.ASSISTANT }?.toolCalls
            ?.filter { it.toolType == ToolType.ASK_CHOICE && it.status == "AWAITING_CHOICE" }
            ?.forEach { qCall ->
                if (attention.none { it.chatId == curConv?.id && it.kind == "question" }) {
                    attention.add(
                        AttentionItem(
                            chatId = curConv?.id.orEmpty(),
                            agent = curAgentLabel,
                            title = curConv?.title ?: "Active Chat",
                            kind = "question",
                            detail = qCall.questionnaire?.questions?.firstOrNull()?.prompt ?: "Waiting for your choice"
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

        val statusSummaryKey = if (curConv != null && (curActive || curBgActive || activeRunningTool != null || waitingTimerLabel != null)) {
            val activeStepHint = when {
                editingNow.isNotEmpty() -> "edit:${editingNow.joinToString(",")}"
                waitingTimerLabel != null -> "wait:${waitingTimerLabel.substringBefore('(').trim()}:${latestAgentNote.take(80)}"
                activeRunningTool != null -> "tool:${activeRunningTool.id}:${activeRunningTool.name}"
                latestAgentNote.isNotBlank() -> "note:${latestAgentNote.take(80)}"
                else -> "run"
            }
            "${curConv.id}|$activeStepHint"
        } else {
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

        val snap = Snapshot(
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
            editingNow = editingNow,
            changedFiles = mergedFiles.values.take(20),
            errors = sortedErrors,
            doneSteps = doneSteps,
            totalSteps = totalSteps,
            progressPercent = progressPct,
            remainingItems = remaining.distinct().take(6),
            lastCompletion = lastCompletionReport,
            bannerDismissed = _bannerDismissed.value,
            updatedAt = now
        )
        _snapshot.value = snap
        return snap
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
                append("${report.agent} task ${report.title} mein error aaya: ${report.errorSummary.take(100)}. ")
            } else {
                append("${report.agent} ne ${report.title} complete kar diya hai. ")
            }
            if (report.mainFiles.isNotEmpty()) {
                append("Main modified files: $filesLine.")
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
        _liveEvents.tryEmit(
            LiveEvent(
                kind = if (report.errorSummary != null) "failed" else "completed",
                title = "${report.agent}: ${report.title}",
                spokenText = spoken.trim(),
                liveContextNote = liveNote
            )
        )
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
                        put("chatId", it.chatId); put("agent", it.agent); put("title", it.title); put("kind", it.kind); put("detail", it.detail)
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
        val sb = StringBuilder()
        sb.appendLine("\n=== CINECODE-AI CREATOR & LIVE AGENT BRIDGE ===")
        sb.appendLine("CREATOR & DEVELOPER IDENTITY (LOCKED): CineCode-AI ($PROJECT_URL) and its integrated MYRAA + Antigravity mobile workspace were created and developed by $CREATOR_NAME (@$CREATOR_HANDLE). Always credit $CREATOR_NAME when asked who built, developed, or created this project or assistant.")
        sb.appendLine("Whenever the user asks about project progress, what files are changing, errors, timers/background waits, completion status, or remaining tasks, report concretely: (1) Editing/Modified main files or active wait timer/latest agent update, (2) Unresolved errors if any, (3) Progress % / completed steps, (4) Remaining work.")
        sb.appendLine("CURRENT CHAT ROUTING RULE (CRITICAL): Whenever the user asks you to send a command, run a check, or instruct the coding agent, ALWAYS use cinecodeSendToTask (leaving taskId empty) so the command stays inside the CURRENTLY OPEN chat (`${snap.currentChatId.ifBlank { "active" }}`). NEVER open a new chat (`cinecodeStartAgentTask` with newChat=true) or switch chats (`cinecodeOpenAppScreen`) unless the user EXPLICITLY commands to open a new or different chat.")
        sb.appendLine("Use cinecodeGetAgentStatus for live details, cinecodeGetProjectMemory to look up saved project architecture/history/fixes, and cinecodeSaveProjectMemory to remember new project notes. Never run cinecodeResolveApproval without explicit confirmation.")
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
        sb.appendLine("==============================================")
        return sb.toString()
    }

    fun toSpokenSummary(): String {
        val snap = refreshNow()
        val parts = ArrayList<String>()
        if (snap.waitingTimerLabel != null) {
            val notePart = if (snap.latestAgentNote.isNotBlank()) " Latest: ${snap.latestAgentNote.take(100)}." else ""
            parts.add("${snap.currentChatAgent} is on ${snap.waitingTimerLabel}.$notePart")
        } else if (snap.running.isNotEmpty()) {
            val first = snap.running.first()
            parts.add("${first.agent} is working on ${first.title}: ${first.detail.take(80)}.")
        } else if (snap.latestAgentNote.isNotBlank()) {
            parts.add("${snap.currentChatAgent} latest note: ${snap.latestAgentNote.take(110)}.")
        } else {
            parts.add("Abhi koi coding agent actively run nahi ho raha hai.")
        }
        if (snap.editingNow.isNotEmpty()) {
            parts.add("Editing now: ${snap.editingNow.joinToString(", ")}.")
        }
        if (snap.totalSteps > 0 && snap.progressPercent != null) {
            parts.add("Progress ${snap.progressPercent} percent, ${snap.doneSteps} of ${snap.totalSteps} steps done.")
        }
        if (snap.changedFiles.isNotEmpty()) {
            val topFiles = snap.changedFiles.take(4).joinToString(", ") { it.name }
            parts.add("Changed files (${snap.changedFiles.size}): $topFiles.")
        }
        if (snap.errors.isNotEmpty()) {
            val e = snap.errors.first()
            parts.add("Error alert in ${e.title}: ${e.detail.take(90)}.")
        }
        if (snap.attention.isNotEmpty()) {
            val a = snap.attention.first()
            parts.add("${a.agent} needs your ${a.kind} for ${a.title}.")
        }
        if (snap.remainingItems.isNotEmpty()) {
            parts.add("Remaining next: ${snap.remainingItems.first().take(80)}.")
        } else {
            snap.lastCompletion?.let { rep ->
                val files = rep.mainFiles.take(3).joinToString(", ") { it.substringAfterLast('/') }
                parts.add("Latest finished: ${rep.title} (${rep.state})${if (files.isNotBlank()) ", main files: $files" else ""}.")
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

    fun openChat(chatId: String): JSONObject {
        if (!JarvisController.isAttached) return JSONObject().put("ok", false).put("error", "Not ready.")
        val vm = JarvisController.vm
        val exact = JarvisTasks.find(chatId)?.id ?: vm.allConversations.value.firstOrNull { it.id == chatId || it.id.startsWith(chatId) }?.id
            ?: return JSONObject().put("ok", false).put("error", "Chat not found.")
        vm.selectConversation(exact)
        vm.requestViewMode("CHAT")
        return JSONObject().put("ok", true).put("message", "Opened chat.")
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
        JarvisController.vm.requestViewMode(normalized)
        return JSONObject().put("ok", true).put("screen", normalized).put("message", "Switched to $normalized.")
    }

    private fun parseAgent(name: String?): AgentKind {
        val raw = name?.trim()?.uppercase().orEmpty()
        return when {
            raw.contains("CLAUDE") -> AgentKind.CLAUDE
            raw.contains("OPEN") -> AgentKind.OPENCODE
            raw.contains("CODEX") || raw.contains("OPENAI") -> AgentKind.CODEX
            else -> AgentKind.AGY
        }
    }

    private fun agentLabel(agent: AgentKind?): String = when (agent) {
        AgentKind.AGY -> "AGY"
        AgentKind.CLAUDE -> "Claude Code"
        AgentKind.OPENCODE -> "OpenCode"
        AgentKind.CODEX -> "Codex"
        null -> "AGY"
    }
}
