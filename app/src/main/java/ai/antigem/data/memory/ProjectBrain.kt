package ai.antigem.data.memory

import ai.antigem.data.checkpoint.ProjectCheckpoints
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Maintains an automatic per-project knowledge snapshot (`project-brain.md` and `known-fixes.md`)
 * in the bridge's Agent memory (~/.antigem/memory/projects/<proj>/), so Antigravity and other
 * coding agents immediately understand recent files, errors, and next steps in new chats, and
 * MYRAA can query or update project memory by voice.
 */
object ProjectBrain {

    private const val BRAIN_FILE = "project-brain.md"
    private const val FIXES_FILE = "known-fixes.md"
    private const val MAX_BRAIN_CHARS = 1500
    private const val MAX_FIX_ENTRIES = 8

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastFingerprints = ConcurrentHashMap<String, Int>()
    private val cachedHints = ConcurrentHashMap<String, String>()

    fun resolveProjectPath(workspaceUriOrPath: String?): String? {
        val fromCheckpoint = ProjectCheckpoints.pathOf(workspaceUriOrPath)?.trimEnd('/')
        if (!fromCheckpoint.isNullOrBlank()) return fromCheckpoint
        val cleaned = workspaceUriOrPath?.removePrefix("file://")?.trim()?.trimEnd('/')
        return cleaned?.takeIf { it.isNotBlank() && it.startsWith("/") }
    }

    fun cachedHintFor(workspaceUriOrPath: String?): String {
        val project = resolveProjectPath(workspaceUriOrPath) ?: return ""
        return cachedHints[project].orEmpty()
    }

    fun refreshCacheAsync(workspaceUriOrPath: String?) {
        val project = resolveProjectPath(workspaceUriOrPath) ?: return
        scope.launch { refreshCache(project) }
    }

    suspend fun refreshCache(projectPath: String) {
        val list = MemoryBridgeClient.list().getOrNull()?.second ?: return
        val projMatches = list.filter { it.isProject && it.project.trimEnd('/') == projectPath.trimEnd('/') }
        val brain = projMatches.firstOrNull { it.file == BRAIN_FILE }
        val fixes = projMatches.firstOrNull { it.file == FIXES_FILE }
        val built = buildString {
            brain?.let { append(it.text.take(700)).append("\n") }
            fixes?.let {
                val topLines = it.text.lines().filter { l -> l.startsWith("- ") }.take(3)
                if (topLines.isNotEmpty()) {
                    append("Known Errors/Fixes:\n")
                    topLines.forEach { line -> append(line.take(140)).append("\n") }
                }
            }
        }.trim()
        if (built.isNotBlank()) cachedHints[projectPath.trimEnd('/')] = built
    }

    fun recordCompletion(
        workspaceUriOrPath: String?,
        agent: String,
        title: String,
        state: String,
        mainFiles: List<String>,
        errorSummary: String?,
        summary: String,
        remainingSteps: List<String>
    ) {
        if (!AgentMemory.enabled.value) return
        val project = resolveProjectPath(workspaceUriOrPath) ?: return
        val cleanErr = errorSummary?.trim()?.takeIf { it.isNotBlank() }
        if (mainFiles.isEmpty() && cleanErr == null && remainingSteps.isEmpty()) return

        val fp = listOf(project, agent, title, state, mainFiles, cleanErr.orEmpty(), remainingSteps).hashCode()
        if (lastFingerprints[project] == fp) return
        lastFingerprints[project] = fp

        scope.launch {
            val all = MemoryBridgeClient.list().getOrNull()?.second.orEmpty()
            val projMemories = all.filter { it.isProject && it.project.trimEnd('/') == project }
            val existingBrain = projMemories.firstOrNull { it.file == BRAIN_FILE }
            val notesSection = extractNotesSection(existingBrain?.text.orEmpty())

            val nowStamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            val projName = project.substringAfterLast('/').ifBlank { project }
            val brainText = buildString {
                appendLine("# Project Brain: $projName")
                appendLine("Updated: $nowStamp | Last Agent: $agent ($state)")
                appendLine("Last Task: ${title.take(100)}")
                if (summary.isNotBlank()) appendLine("Outcome: ${summary.replace('\n', ' ').take(200)}")
                if (mainFiles.isNotEmpty()) {
                    appendLine("Recent Files:")
                    mainFiles.take(8).forEach { f -> appendLine("- $f") }
                }
                if (cleanErr != null) {
                    appendLine("Latest Error: ${cleanErr.replace('\n', ' ').take(220)}")
                }
                if (remainingSteps.isNotEmpty()) {
                    appendLine("Pending / Next Steps:")
                    remainingSteps.take(6).forEach { s -> appendLine("- $s") }
                }
                if (notesSection.isNotBlank()) {
                    appendLine()
                    appendLine(notesSection)
                }
            }.trim().take(MAX_BRAIN_CHARS)

            val desc = buildString {
                append("Project Brain ($agent, $state): ${title.take(48)}")
                if (cleanErr != null) append(" [err]")
            }.take(120)

            MemoryBridgeClient.save(
                id = existingBrain?.id,
                file = BRAIN_FILE,
                scope = "project",
                project = project,
                mode = "always",
                description = desc,
                text = brainText,
                upsert = true
            ).onSuccess {
                AgentMemory.changed()
            }

            if (cleanErr != null) {
                val existingFixes = projMemories.firstOrNull { it.file == FIXES_FILE }
                val oldLines = existingFixes?.text.orEmpty()
                    .lineSequence()
                    .filter { it.startsWith("- ") }
                    .filterNot { it.contains(cleanErr.take(50)) }
                    .take(MAX_FIX_ENTRIES - 1)
                    .toList()
                val newEntry = "- [$nowStamp · $agent] ${cleanErr.replace('\n', ' ').take(220)} (Task: ${title.take(40)})"
                val fixesText = buildString {
                    appendLine("# Known Errors & Fixes ($projName)")
                    appendLine(newEntry)
                    oldLines.forEach { appendLine(it) }
                }.trim()
                MemoryBridgeClient.save(
                    id = existingFixes?.id,
                    file = FIXES_FILE,
                    scope = "project",
                    project = project,
                    mode = "passive",
                    description = "Recent build/tool errors and fixes for $projName",
                    text = fixesText,
                    upsert = true
                ).onSuccess {
                    AgentMemory.changed()
                }
            }
            refreshCache(project)
        }
    }

    private fun extractNotesSection(existingText: String): String {
        val marker = "## Notes"
        val idx = existingText.indexOf(marker)
        if (idx < 0) return ""
        return existingText.substring(idx).trim().take(400)
    }

    suspend fun queryForMyraa(query: String, workspacePath: String?): JSONObject {
        val project = resolveProjectPath(workspacePath)
        val cleanQ = query.trim()
        val (memories, history) = if (cleanQ.isNotBlank()) {
            MemoryBridgeClient.search(cleanQ, project)
                .map { it.memories to it.history }
                .getOrElse { emptyList<MemoryBridgeClient.Memory>() to emptyList() }
        } else {
            val all = MemoryBridgeClient.list().getOrNull()?.second.orEmpty()
            val relevant = all.filter { !it.isProject || project == null || it.project.trimEnd('/') == project }
                .sortedWith(compareByDescending<MemoryBridgeClient.Memory> { it.isProject }.thenByDescending { it.updated })
                .take(12)
            val recentChats = MemoryBridgeClient.historyList().getOrNull().orEmpty()
                .filter { project == null || it.project.trimEnd('/') == project || it.project.isBlank() }
                .take(5)
                .map {
                    MemoryBridgeClient.HistoryHit(
                        chatId = it.chatId,
                        title = it.title,
                        agent = it.agent,
                        project = it.project,
                        updated = it.updated,
                        snippet = ""
                    )
                }
            relevant to recentChats
        }

        return JSONObject().apply {
            put("ok", true)
            put("project", project ?: "")
            put("memoryEnabled", AgentMemory.enabled.value)
            put("memories", JSONArray().apply {
                memories.take(12).forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id)
                        put("file", m.file)
                        put("scope", m.scope)
                        put("mode", m.mode)
                        put("description", m.description)
                        put("text", m.text.take(600))
                    })
                }
            })
            put("recentChats", JSONArray().apply {
                history.take(6).forEach { h ->
                    put(JSONObject().apply {
                        put("title", h.title)
                        put("agent", h.agent)
                        put("snippet", h.snippet.take(260))
                    })
                }
            })
        }
    }

    suspend fun saveFromMyraa(
        title: String,
        content: String,
        requestedScope: String,
        always: Boolean,
        workspacePath: String?
    ): JSONObject {
        val text = content.trim()
        if (text.isBlank()) {
            return JSONObject().put("ok", false).put("error", "Memory content cannot be empty.")
        }
        val project = resolveProjectPath(workspacePath)
        val scope = if (requestedScope.equals("project", ignoreCase = true) && !project.isNullOrBlank()) {
            "project"
        } else {
            "global"
        }
        val slug = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9._-]+"), "-")
            .trim('-')
            .ifBlank { "note-${System.currentTimeMillis() % 10000}" }
            .take(48)
        val fileName = if (slug.endsWith(".md")) slug else "$slug.md"
        val res = MemoryBridgeClient.save(
            id = null,
            file = fileName,
            scope = scope,
            project = if (scope == "project") project else null,
            mode = if (always) "always" else "passive",
            description = title.ifBlank { text.lineSequence().firstOrNull().orEmpty() }.take(120),
            text = text,
            upsert = true
        )
        return res.fold(
            onSuccess = { saved ->
                AgentMemory.changed()
                if (project != null) refreshCache(project)
                JSONObject().apply {
                    put("ok", true)
                    put("id", saved.id)
                    put("file", saved.file)
                    put("scope", saved.scope)
                    put("mode", saved.mode)
                }
            },
            onFailure = { e ->
                JSONObject().put("ok", false).put("error", e.message ?: "Could not save memory.")
            }
        )
    }
}
