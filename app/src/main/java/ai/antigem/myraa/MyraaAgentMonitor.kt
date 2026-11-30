package ai.antigem.myraa

import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.jarvis.JarvisManagers
import ai.antigem.data.jarvis.JarvisTasks
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Live observer and action bridge connecting MYRAA with CineCode-AI's existing
 * Antigravity (AGY), Claude Code, OpenCode, Codex, and Jarvis task engines.
 *
 * Reads live state without altering agent backends so all existing agent workflows remain intact.
 */
object MyraaAgentMonitor {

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
        val updatedAt: Long
    )

    data class UpcomingItem(
        val source: String,
        val label: String,
        val status: String
    )

    data class Snapshot(
        val running: List<RunningItem> = emptyList(),
        val attention: List<AttentionItem> = emptyList(),
        val completed: List<CompletedItem> = emptyList(),
        val upcoming: List<UpcomingItem> = emptyList(),
        val currentChatTitle: String = "",
        val currentChatAgent: String = "AGY",
        val updatedAt: Long = System.currentTimeMillis()
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    @Volatile
    private var started = false

    fun ensureStarted() {
        if (started) return
        started = true
        scope.launch {
            while (isActive) {
                runCatching { refreshNow() }
                delay(1200)
            }
        }
    }

    fun refreshNow(): Snapshot {
        val vm = if (JarvisController.isAttached) JarvisController.vm else null
        val curConv = vm?.currentConversation?.value
        val curActive = vm?.isCurrentChatActivelyRunning?.value == true
        val msgs = vm?.messages?.value.orEmpty()
        val tasks = JarvisTasks.tasks.value
        val managers = JarvisManagers.managers.value
        val managerStatuses = JarvisManagers.status.value
        val jarvisSteps = JarvisController.steps.value

        val running = ArrayList<RunningItem>()
        val attention = ArrayList<AttentionItem>()
        val completed = ArrayList<CompletedItem>()
        val upcoming = ArrayList<UpcomingItem>()

        // 1. Foreground chat currently open in ChatScreen
        if (curConv != null && curActive) {
            val lastAssistant = msgs.lastOrNull { it.role == MessageRole.ASSISTANT }
            val activeTool = lastAssistant?.toolCalls?.lastOrNull {
                it.status.equals("RUNNING", ignoreCase = true)
            }
            val detail = when {
                activeTool != null -> "Running tool: ${activeTool.name}"
                !lastAssistant?.thoughtText.isNullOrBlank() && lastAssistant?.content.isNullOrBlank() -> "Thinking..."
                !lastAssistant?.content.isNullOrBlank() -> lastAssistant?.content?.takeLast(140)?.replace('\n', ' ')?.trim().orEmpty()
                else -> "Generating response..."
            }
            running.add(
                RunningItem(
                    id = curConv.id,
                    agent = agentLabel(curConv.agent),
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
                    agent = agentLabel(curConv?.agent),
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
            upcoming.add(
                UpcomingItem(
                    source = agentLabel(curConv?.agent),
                    label = queued.trim().take(120),
                    status = "Queued next"
                )
            )
        }

        // 2. Background tasks watched by JarvisTasks (AGY, Claude Code, OpenCode, Codex)
        for (t in tasks) {
            val label = agentLabel(t.agent)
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
                }
                JarvisTasks.State.DONE,
                JarvisTasks.State.FAILED,
                JarvisTasks.State.STOPPED -> {
                    completed.add(
                        CompletedItem(
                            id = t.id,
                            agent = label,
                            title = t.title.ifBlank { t.goal.take(48) },
                            state = t.state.label,
                            summary = t.result.ifBlank { t.note }.take(240).replace('\n', ' ').trim(),
                            updatedAt = t.updatedAt
                        )
                    )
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
                            agent = agentLabel(curConv?.agent),
                            title = curConv?.title ?: "Active Chat",
                            kind = "question",
                            detail = qCall.questionnaire?.questions?.firstOrNull()?.question ?: "Waiting for your choice"
                        )
                    )
                }
            }

        // 3. Jarvis mission / upcoming steps & live Jarvis steps
        managers.values.forEach { mgr ->
            if (!mgr.mission.isEmpty && mgr.mission.status == "active") {
                val pendingSteps = mgr.mission.steps.filter { it.status != "done" }
                if (pendingSteps.isEmpty()) {
                    upcoming.add(UpcomingItem("Mission", mgr.mission.goal.take(100), if (mgr.mission.autopilot) "Autopilot" else "Active"))
                } else {
                    pendingSteps.take(4).forEach { st ->
                        upcoming.add(UpcomingItem("Mission #${st.n}", st.text.take(100), st.status))
                    }
                }
            }
        }
        managerStatuses.values.forEach { st ->
            if (st.isNotBlank() && upcoming.none { it.label == st }) {
                upcoming.add(UpcomingItem("Coordinator", st.take(100), "active"))
            }
        }
        jarvisSteps.filter { !it.done }.takeLast(2).forEach { st ->
            upcoming.add(UpcomingItem("Voice Step", st.text.take(100), "in progress"))
        }

        // Also include recent non-task AGY/other conversations if nothing else in completed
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

        val snap = Snapshot(
            running = running,
            attention = attention,
            completed = completed.take(8),
            upcoming = upcoming.take(8),
            currentChatTitle = curConv?.title.orEmpty(),
            currentChatAgent = agentLabel(curConv?.agent),
            updatedAt = System.currentTimeMillis()
        )
        _snapshot.value = snap
        return snap
    }

    fun toStatusJson(): JSONObject {
        val snap = refreshNow()
        return JSONObject().apply {
            put("currentChatTitle", snap.currentChatTitle)
            put("currentChatAgent", snap.currentChatAgent)
            put("runningCount", snap.running.size)
            put("attentionCount", snap.attention.size)
            put("completedCount", snap.completed.size)
            put("upcomingCount", snap.upcoming.size)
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
                        put("id", it.id); put("agent", it.agent); put("title", it.title); put("state", it.state); put("summary", it.summary)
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
        }
    }

    fun buildGeminiContextText(): String {
        val snap = refreshNow()
        val sb = StringBuilder()
        sb.appendLine("\n=== CINECODE-AI LIVE AGENT BRIDGE (AGY, CLAUDE, OPENCODE, CODEX) ===")
        sb.appendLine("You are integrated inside CineCode-AI as the user's assistant connecting phone actions and coding agents.")
        sb.appendLine("Always tell the user clearly what Antigravity (AGY) or other agents are doing right now, what completed, what waits for approval, and what is queued next.")
        sb.appendLine("Use cinecodeGetAgentStatus whenever the user asks about current coding work, progress, errors, or next steps.")
        sb.appendLine("Use cinecodeStartAgentTask to launch new work (default agent 'AGY' unless user specifies Claude Code, OpenCode, or Codex).")
        sb.appendLine("Only call cinecodeResolveApproval after the user clearly confirms Approve or Deny.")
        sb.appendLine("Current open chat: ${snap.currentChatAgent} — ${snap.currentChatTitle.ifBlank { "None" }}")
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
        if (snap.completed.isNotEmpty()) {
            sb.appendLine("RECENTLY COMPLETED / RECENT CHATS:")
            snap.completed.take(4).forEach { sb.appendLine("  - [${it.agent}] ${it.title} (${it.state}): ${it.summary.take(120)}") }
        }
        if (snap.upcoming.isNotEmpty()) {
            sb.appendLine("NEXT / QUEUED STEPS:")
            snap.upcoming.forEach { sb.appendLine("  - [${it.source} | ${it.status}] ${it.label}") }
        }
        sb.appendLine("======================================================================")
        return sb.toString()
    }

    fun toSpokenSummary(): String {
        val snap = refreshNow()
        val parts = ArrayList<String>()
        if (snap.running.isNotEmpty()) {
            val first = snap.running.first()
            parts.add("${first.agent} is working on ${first.title}: ${first.detail.take(80)}.")
            if (snap.running.size > 1) parts.add("Plus ${snap.running.size - 1} more active task.")
        } else {
            parts.add("No coding agent is actively running right now.")
        }
        if (snap.attention.isNotEmpty()) {
            val a = snap.attention.first()
            parts.add("${a.agent} needs your ${a.kind} for ${a.title}: ${a.detail.take(80)}.")
        }
        if (snap.upcoming.isNotEmpty()) {
            parts.add("Up next: ${snap.upcoming.first().label.take(80)}.")
        }
        snap.completed.firstOrNull { it.state == "done" || it.state == "failed" }?.let { c ->
            parts.add("Latest finished task by ${c.agent} is ${c.title}: ${c.state}.")
        }
        return parts.joinToString(" ")
    }

    suspend fun startTask(agentName: String?, goal: String, title: String?): JSONObject {
        if (!JarvisController.isAttached) {
            return JSONObject().put("ok", false).put("error", "CineCode-AI engine is still initializing.")
        }
        val cleanGoal = goal.trim()
        if (cleanGoal.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "Task goal is required.")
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
        val targetId = taskId?.trim().orEmpty()
        return runCatching {
            if (targetId.isNotEmpty() && JarvisTasks.find(targetId) != null) {
                val res = JarvisTasks.reply(targetId, text, interrupt)
                refreshNow()
                JSONObject().put("ok", res == "Sent to the task.").put("message", res)
            } else {
                val vm = JarvisController.vm
                if (targetId.isNotEmpty() && vm.currentConversation.value?.id != targetId) {
                    vm.selectConversation(targetId)
                }
                vm.sendMessage(text)
                refreshNow()
                JSONObject().put("ok", true).put("message", "Message sent to active chat.")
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
