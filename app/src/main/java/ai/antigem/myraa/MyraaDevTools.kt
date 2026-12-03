package ai.antigem.myraa

import android.content.Context
import ai.antigem.data.automation.AndroidAutomation
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.daemon.FileReadOutcome
import ai.antigem.data.daemon.FileSaveResult
import ai.antigem.data.daemon.GitApiClient
import ai.antigem.data.daemon.IdeApiClient
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalTerminalBridge
import ai.antigem.data.preferences.AuthPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Developer tooling backend for MYRAA: workspace file inspection, Git status/diff/log,
 * terminal transcript & safe Termux command execution, and live GitHub Actions / Release watch.
 */
object MyraaDevTools {

    enum class ShellRisk { READ_ONLY, MUTATING }

    data class GitHubRepoRef(val owner: String, val repo: String) {
        val fullName: String get() = "$owner/$repo"
    }

    data class BuildStatusSummary(
        val repo: String,
        val status: String,
        val conclusion: String,
        val title: String,
        val branch: String,
        val runId: Long,
        val htmlUrl: String,
        val latestReleaseTag: String,
        val latestReleaseUrl: String,
        val activeOrFailedStep: String,
        val checkedAt: Long = System.currentTimeMillis()
    )

    private const val DEFAULT_GITHUB_OWNER = "shriramnag"
    private const val DEFAULT_GITHUB_REPO = "CineCode-AI"
    private const val MAX_FILE_READ_LINES = 250
    private const val MAX_TEXT_CHARS = 3500

    private val _latestBuildStatus = MutableStateFlow<BuildStatusSummary?>(null)
    val latestBuildStatus: StateFlow<BuildStatusSummary?> = _latestBuildStatus.asStateFlow()

    private val _buildWatcherEnabled = MutableStateFlow(true)
    val buildWatcherEnabled: StateFlow<Boolean> = _buildWatcherEnabled.asStateFlow()

    private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var buildWatchJob: Job? = null

    @Volatile
    private var watchedRunId: Long = 0L

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val READ_ONLY_HEADS = setOf(
        "ls", "pwd", "cat", "head", "tail", "grep", "egrep", "fgrep", "rg", "find",
        "which", "type", "echo", "printf", "stat", "wc", "du", "df", "ps", "uname",
        "id", "whoami", "date", "env", "printenv", "sort", "uniq", "cut", "tr",
        "rea-mcp", "rea-video", "tree", "realpath", "basename", "dirname", "file"
    )

    private val MUTATING_FLAGS_OR_SUBCOMMANDS = mapOf(
        "git" to setOf("status", "log", "diff", "show", "branch", "tag", "remote", "rev-parse", "ls-files"),
        "gh" to setOf("status", "run", "release", "repo", "pr", "issue", "auth"),
        "find" to emptySet(), // checked separately for -delete / -exec / -ok
        "sed" to setOf("-n"),
        "python3" to setOf("--version", "-V"),
        "node" to setOf("--version", "-v"),
        "pnpm" to setOf("--version", "-v", "list", "ls"),
        "npm" to setOf("--version", "-v", "list", "ls")
    )

    private val UNSAFE_SHELL_OPERATORS = listOf(">", ">>", "<", "$(", "`", "\n", "\r", ";")

    private val UNSAFE_FLAGS = setOf(
        "-delete", "-exec", "-execdir", "-ok", "-fls", "-fprint", "-fprintf",
        "--force", "-rf", "-fr", "--hard", "-i", "--in-place"
    )

    private fun appContext(): Context? =
        if (JarvisController.isAttached) JarvisController.app else null

    /**
     * Parses a GitHub `owner/repo` pair from HTTPS, SSH, or `owner/repo` shorthand.
     */
    fun parseGitHubRepoFromRemote(remoteUrl: String): GitHubRepoRef? {
        val raw = remoteUrl.trim()
        if (raw.isBlank()) return null

        // Direct owner/repo shorthand
        if (!raw.contains("://") && !raw.contains('@') && raw.count { it == '/' } == 1) {
            val parts = raw.removeSuffix(".git").split('/')
            val o = parts.getOrNull(0)?.trim().orEmpty()
            val r = parts.getOrNull(1)?.trim().orEmpty()
            if (o.isNotBlank() && r.isNotBlank()) return GitHubRepoRef(o, r)
        }

        val regex = Regex("""github\.com[:/]([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\.git)?/?$""")
        val m = regex.find(raw) ?: return null
        val owner = m.groupValues[1]
        val repo = m.groupValues[2]
        return if (owner.isNotBlank() && repo.isNotBlank()) GitHubRepoRef(owner, repo) else null
    }

    /**
     * Classifies shell commands strictly: only explicitly allowlisted read-only segments
     * without redirects, subshells, or mutating flags qualify as [ShellRisk.READ_ONLY].
     */
    fun classifyShellCommand(command: String): ShellRisk {
        val clean = command.trim()
        if (clean.isEmpty()) return ShellRisk.MUTATING
        if (UNSAFE_SHELL_OPERATORS.any { clean.contains(it) }) return ShellRisk.MUTATING

        val segments = clean.split(Regex("""\s*(?:\|\||&&|\|)\s*"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (segments.isEmpty()) return ShellRisk.MUTATING

        for (seg in segments) {
            val tokens = seg.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            val lowerTokens = tokens.map { it.lowercase(Locale.ROOT) }
            if (lowerTokens.any { it in UNSAFE_FLAGS }) return ShellRisk.MUTATING
            val cmd = lowerTokens.firstOrNull()?.substringAfterLast('/') ?: return ShellRisk.MUTATING
            val sub = lowerTokens.getOrNull(1).orEmpty()

            val subAllow = MUTATING_FLAGS_OR_SUBCOMMANDS[cmd]
            if (subAllow != null) {
                when (cmd) {
                    "git" -> {
                        if (sub !in subAllow) return ShellRisk.MUTATING
                        if (lowerTokens.any { it == "-d" || it == "--delete" || it.startsWith("--output") }) {
                            return ShellRisk.MUTATING
                        }
                    }
                    "gh" -> {
                        if (sub !in subAllow) return ShellRisk.MUTATING
                        val third = lowerTokens.getOrNull(2).orEmpty()
                        if (sub in setOf("pr", "issue", "repo") && third in setOf("create", "merge", "close", "delete", "edit", "comment")) {
                            return ShellRisk.MUTATING
                        }
                        if (sub == "release" && third in setOf("create", "delete", "upload", "edit")) {
                            return ShellRisk.MUTATING
                        }
                        if (sub == "run" && third in setOf("rerun", "cancel", "delete")) {
                            return ShellRisk.MUTATING
                        }
                        if (sub == "auth" && third != "status") return ShellRisk.MUTATING
                    }
                    "find" -> {
                        // Allow plain find for listing; destructive flags already filtered in UNSAFE_FLAGS
                    }
                    else -> if (sub !in subAllow) return ShellRisk.MUTATING
                }
                continue
            }

            if (cmd !in READ_ONLY_HEADS) return ShellRisk.MUTATING
            if ((cmd == "rea-mcp" || cmd == "rea-video") && lowerTokens.any { it.contains("install") || it.contains("setup") || it.contains("remove") }) {
                return ShellRisk.MUTATING
            }
        }
        return ShellRisk.READ_ONLY
    }

    /**
     * Slices text by 1-based line numbers cleanly for LLM consumption.
     */
    fun sliceLines(text: String, startLine: Int, lineCount: Int): Triple<Int, Int, String> {
        val allLines = text.lines()
        val total = allLines.size
        if (total == 0) return Triple(0, 0, "")
        val safeStart = startLine.coerceIn(1, total)
        val safeCount = lineCount.coerceIn(1, MAX_FILE_READ_LINES)
        val endIdx = (safeStart - 1 + safeCount).coerceAtMost(total)
        val rendered = buildString {
            for (idx in (safeStart - 1) until endIdx) {
                append(idx + 1).append(": ").append(allLines[idx]).append('\n')
            }
        }.trimEnd()
        return Triple(total, endIdx, rendered)
    }

    private fun resolveWorkspace(): String? =
        MyraaAgentMonitor.activeWorkspacePath()
            ?: IdeDaemonManager.activeProject.value?.path?.removePrefix("file://")?.trimEnd('/')?.takeIf { it.isNotBlank() }

    private fun resolvePath(rawPath: String?): String? {
        val ctx = appContext()
        val homePath = ctx?.let { LocalEnvironmentManager.getHomeDir(it).absolutePath }
        val ws = resolveWorkspace()
        val trimmed = rawPath?.trim().orEmpty()

        if (trimmed.isEmpty() || trimmed.equals("active", ignoreCase = true) || trimmed.equals("current", ignoreCase = true)) {
            return IdeDaemonManager.activeTabPath.value?.takeIf { it.isNotBlank() }
                ?: IdeDaemonManager.openTabs.value.firstOrNull()?.path
        }

        val expanded = when {
            trimmed.startsWith("file://") -> trimmed.removePrefix("file://")
            trimmed == "~" && homePath != null -> homePath
            trimmed.startsWith("~/") && homePath != null -> "$homePath/${trimmed.removePrefix("~/")}"
            trimmed.startsWith("/") -> trimmed
            ws != null -> "$ws/$trimmed"
            homePath != null -> "$homePath/$trimmed"
            else -> trimmed
        }
        return runCatching { File(expanded).canonicalPath }.getOrDefault(expanded)
    }

    suspend fun readFileJson(path: String?, startLine: Int = 1, lineCount: Int = 120): JSONObject = withContext(Dispatchers.IO) {
        val resolved = resolvePath(path)
            ?: return@withContext JSONObject().put("ok", false).put("error", "No file path provided and no active IDE editor tab is open.")

        // 1. Check live unsaved IDE editor buffer first if open
        val openTab = IdeDaemonManager.openTabs.value.firstOrNull { it.path == resolved }
        var text: String? = openTab?.content
        var sourceLabel = if (openTab != null) (if (openTab.isModified) "ide_unsaved_buffer" else "ide_tab") else "disk"

        // 2. Try local disk read on phone
        if (text == null && GlobalContext.runsOnPhone && !AuthPreferences.currentRemoteMode) {
            val f = File(resolved)
            if (f.isDirectory) {
                val entries = f.listFiles()?.sortedBy { it.name }?.take(60)?.map {
                    if (it.isDirectory) "${it.name}/" else "${it.name} (${it.length()}B)"
                }.orEmpty()
                return@withContext JSONObject().apply {
                    put("ok", true)
                    put("path", resolved)
                    put("isDirectory", true)
                    put("entries", JSONArray(entries))
                }
            }
            if (f.exists() && f.isFile) {
                if (f.length() > 512_000L) {
                    return@withContext JSONObject().put("ok", false).put("path", resolved).put("error", "File is larger than 512KB (${f.length()} bytes). Use a terminal grep or narrower tool.")
                }
                val rawBytes = f.readBytes()
                if (rawBytes.any { it == 0.toByte() }) {
                    return@withContext JSONObject().put("ok", false).put("path", resolved).put("error", "Binary file cannot be read as text.")
                }
                text = String(rawBytes, Charsets.UTF_8)
            }
        }

        // 3. Fallback to IDE bridge daemon (works in server/remote mode too)
        if (text == null) {
            when (val outcome = IdeApiClient.readFileLimited(resolved, 512_000L)) {
                is FileReadOutcome.Ok -> {
                    if (outcome.result.category == "binary") {
                        return@withContext JSONObject().put("ok", false).put("path", resolved).put("error", "Binary file cannot be read as text.")
                    }
                    text = outcome.result.content
                    sourceLabel = "ide_bridge"
                }
                is FileReadOutcome.TooLarge -> {
                    return@withContext JSONObject().put("ok", false).put("path", resolved).put("error", "File too large (${outcome.size} bytes).")
                }
                is FileReadOutcome.Failed -> {
                    return@withContext JSONObject().put("ok", false).put("path", resolved).put("error", outcome.message)
                }
            }
        }

        val fileText = text ?: return@withContext JSONObject()
            .put("ok", false)
            .put("path", resolved)
            .put("error", "File not found or unreadable: $resolved")

        val (total, endLine, slice) = sliceLines(fileText, startLine, lineCount)
        JSONObject().apply {
            put("ok", true)
            put("path", resolved)
            put("source", sourceLabel)
            put("totalLines", total)
            put("startLine", startLine.coerceIn(1, total.coerceAtLeast(1)))
            put("endLine", endLine)
            put("content", slice.take(MAX_TEXT_CHARS))
            put("truncated", slice.length > MAX_TEXT_CHARS || endLine < total)
        }
    }

    suspend fun gitStatusDiffJson(filePath: String? = null, staged: Boolean = false): JSONObject = withContext(Dispatchers.IO) {
        val proj = resolveWorkspace()
            ?: return@withContext JSONObject().put("ok", false).put("error", "No active git workspace is selected.")

        // Try IDE daemon Git API first (works across local and remote modes)
        val status = runCatching { GitApiClient.getStatus(proj) }.getOrNull()
        if (status != null) {
            val commits = runCatching { GitApiClient.getLog(proj, limit = 5) }.getOrDefault(emptyList())
            val diffTarget = filePath?.trim()?.takeIf { it.isNotEmpty() }
                ?: if (staged) status.stagedFiles.firstOrNull()?.path else status.unstagedFiles.firstOrNull()?.path
            val diff = diffTarget?.let { runCatching { GitApiClient.getDiff(proj, it, staged) }.getOrNull() }

            return@withContext JSONObject().apply {
                put("ok", true)
                put("project", proj)
                put("isGitRepo", status.isGitRepo)
                put("branch", status.branch)
                put("ahead", status.ahead)
                put("behind", status.behind)
                put("stagedCount", status.stagedFiles.size)
                put("unstagedCount", status.unstagedFiles.size)
                put("untrackedCount", status.untrackedFiles.size)
                put("stagedFiles", JSONArray(status.stagedFiles.take(15).map { "${it.status} ${it.path}" }))
                put("unstagedFiles", JSONArray(status.unstagedFiles.take(15).map { "${it.status} ${it.path}" }))
                put("untrackedFiles", JSONArray(status.untrackedFiles.take(15).map { it.path }))
                put("recentCommits", JSONArray(commits.map { "${it.shortHash} ${it.message}" }))
                if (diff != null) {
                    put("diffFile", diff.path)
                    put("diff", diff.diff.take(MAX_TEXT_CHARS))
                }
            }
        }

        // Fallback directly on phone via Termux/system git
        val ctx = appContext()
        if (!GlobalContext.runsOnPhone || AuthPreferences.currentRemoteMode) {
            return@withContext JSONObject().put("ok", false).put("error", "Git bridge offline and remote mode active.")
        }
        val cleanFile = filePath?.trim()?.takeIf { it.isNotEmpty() && !it.contains('\'') && !it.contains(';') }
        val diffCmd = buildString {
            append("git status --short --branch && echo '---COMMITS---' && git log -n 5 --oneline 2>/dev/null || true")
            append(" && echo '---DIFF---' && git diff ")
            if (staged) append("--cached ")
            if (cleanFile != null) append("-- '").append(cleanFile).append("' ")
            append("| head -n 120")
        }
        val res = LocalEnvironmentManager.executeCommand(diffCmd, context = ctx, workingDir = proj, timeoutSeconds = 20)
        JSONObject().apply {
            put("ok", res.exitCode == 0)
            put("project", proj)
            put("source", "local_git")
            put("output", res.output.take(MAX_TEXT_CHARS))
        }
    }

    suspend fun readTerminalJson(sessionId: String? = null, lines: Int = 80): JSONObject {
        val safeLines = lines.coerceIn(10, 200)
        val sessionsArr = LocalTerminalBridge.instance.listSessionsJson()
        if (sessionsArr.length() == 0) {
            return JSONObject().apply {
                put("ok", true)
                put("sessions", sessionsArr)
                put("message", "No active terminal sessions open right now.")
            }
        }
        val lastExec = LocalTerminalBridge.instance.getLastExecution(sessionId, safeLines).getOrNull()
        val transcript = LocalTerminalBridge.instance.readTranscript(sessionId, safeLines).getOrNull().orEmpty()
        return JSONObject().apply {
            put("ok", true)
            put("sessions", sessionsArr)
            if (lastExec != null) {
                put("activeSession", lastExec.optString("session_title", ""))
                put("sessionId", lastExec.optString("session_id", ""))
                put("workingDirectory", lastExec.optString("working_directory", ""))
                put("lastCommand", lastExec.optString("last_command", ""))
                put("isRunning", lastExec.optBoolean("is_running", false))
                put("exitCode", lastExec.opt("exit_code") ?: JSONObject.NULL)
            }
            put("transcriptTail", transcript.take(MAX_TEXT_CHARS))
        }
    }

    suspend fun runTermuxCommandJson(command: String, cwd: String? = null, confirmed: Boolean = false): JSONObject {
        val cleanCmd = command.trim()
        if (cleanCmd.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "Command cannot be empty.")
        }
        if (AuthPreferences.currentRemoteMode && !GlobalContext.runsOnPhone) {
            return JSONObject().put("ok", false).put("error", "Remote server mode active; send command via cinecodeSendToTask instead.")
        }
        val risk = classifyShellCommand(cleanCmd)
        if (risk == ShellRisk.MUTATING && !confirmed) {
            return JSONObject().apply {
                put("ok", false)
                put("needsConfirmation", true)
                put("risk", risk.name)
                put("command", cleanCmd)
                put("error", "This command modifies files or installs packages. Ask the user for explicit confirmation, then call again with confirmed=true.")
            }
        }
        val ctx = appContext()
        val resolvedDir = cwd?.trim()?.takeIf { it.isNotBlank() }?.let(::resolvePath)
            ?: resolveWorkspace()
            ?: ctx?.let { LocalEnvironmentManager.getHomeDir(it).absolutePath }
        val res = LocalEnvironmentManager.executeCommand(
            command = cleanCmd,
            context = ctx,
            workingDir = resolvedDir,
            timeoutSeconds = 30
        )
        return JSONObject().apply {
            put("ok", res.exitCode == 0)
            put("exitCode", res.exitCode)
            put("durationMs", res.durationMs)
            put("cwd", resolvedDir.orEmpty())
            put("risk", risk.name)
            put("output", res.output.take(MAX_TEXT_CHARS))
        }
    }

    suspend fun checkBuildStatusJson(repo: String? = null, runId: Long? = null): JSONObject = withContext(Dispatchers.IO) {
        val ref = resolveTargetRepo(repo)
        val ctx = appContext()

        // Try GitHub public/REST API directly first
        var runsJson = fetchGitHubJson("https://api.github.com/repos/${ref.fullName}/actions/runs?per_page=5")
        var releasesJson = fetchGitHubJson("https://api.github.com/repos/${ref.fullName}/releases?per_page=2")

        // Fallback to local `gh` CLI for private repos when REST API cannot see runs
        if (runsJson == null && ctx != null && GlobalContext.runsOnPhone && !AuthPreferences.currentRemoteMode) {
            val ghRes = LocalEnvironmentManager.executeCommand(
                "gh run list --repo '${ref.fullName}' --limit 5 --json databaseId,displayTitle,status,conclusion,headBranch,url,createdAt",
                context = ctx,
                timeoutSeconds = 20
            )
            if (ghRes.exitCode == 0 && ghRes.output.trim().startsWith("[")) {
                runsJson = JSONObject().put("workflow_runs", JSONArray(ghRes.output.trim()))
            }
        }

        if (runsJson == null) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("repo", ref.fullName)
                put("error", "Could not fetch GitHub Actions status for ${ref.fullName}. Check network or sign in with `gh` in terminal.")
            }
        }

        val runsArr = runsJson.optJSONArray("workflow_runs") ?: JSONArray()
        val parsedRuns = ArrayList<JSONObject>()
        for (i in 0 until runsArr.length()) {
            val r = runsArr.optJSONObject(i) ?: continue
            val id = r.optLong("id", r.optLong("databaseId", 0L))
            val status = r.optString("status", "")
            val conclusion = r.optString("conclusion", "")
            val title = r.optString("display_title", r.optString("displayTitle", r.optString("name", "")))
            val branch = r.optString("head_branch", r.optString("headBranch", ""))
            val url = r.optString("html_url", r.optString("url", ""))
            parsedRuns.add(
                JSONObject().apply {
                    put("id", id)
                    put("title", title)
                    put("branch", branch)
                    put("status", status)
                    put("conclusion", conclusion)
                    put("url", url)
                    put("createdAt", r.optString("created_at", r.optString("createdAt", "")))
                }
            )
        }

        val targetId = runId?.takeIf { it > 0L } ?: parsedRuns.firstOrNull()?.optLong("id", 0L) ?: 0L
        var activeOrFailedStep = ""
        if (targetId > 0L) {
            val jobsJson = fetchGitHubJson("https://api.github.com/repos/${ref.fullName}/actions/runs/$targetId/jobs")
            val jobsArr = jobsJson?.optJSONArray("jobs")
            if (jobsArr != null && jobsArr.length() > 0) {
                val stepsArr = jobsArr.optJSONObject(0)?.optJSONArray("steps")
                if (stepsArr != null) {
                    for (j in 0 until stepsArr.length()) {
                        val st = stepsArr.optJSONObject(j) ?: continue
                        val stConc = st.optString("conclusion", "")
                        val stStatus = st.optString("status", "")
                        if (stConc == "failure" || stStatus == "in_progress") {
                            activeOrFailedStep = "${st.optString("name")} [$stStatus${if (stConc.isNotBlank()) "/$stConc" else ""}]"
                            if (stConc == "failure") break
                        }
                    }
                }
            }
        }

        // Latest release info
        val relArr = runCatching { JSONArray(releasesJson?.optString("_rawArray", "[]") ?: "[]") }.getOrNull()
        val firstRel = relArr?.optJSONObject(0)
        val relTag = firstRel?.optString("tag_name").orEmpty()
        val relUrl = firstRel?.optString("html_url").orEmpty()
        val relAssets = JSONArray().apply {
            val assets = firstRel?.optJSONArray("assets")
            if (assets != null) {
                for (k in 0 until assets.length()) {
                    val a = assets.optJSONObject(k) ?: continue
                    put(JSONObject().apply {
                        put("name", a.optString("name"))
                        put("downloadUrl", a.optString("browser_download_url"))
                    })
                }
            }
        }

        val head = parsedRuns.firstOrNull()
        if (head != null) {
            val headStatus = head.optString("status")
            val headRunId = head.optLong("id")
            _latestBuildStatus.value = BuildStatusSummary(
                repo = ref.fullName,
                status = headStatus,
                conclusion = head.optString("conclusion"),
                title = head.optString("title"),
                branch = head.optString("branch"),
                runId = headRunId,
                htmlUrl = head.optString("url"),
                latestReleaseTag = relTag,
                latestReleaseUrl = relUrl,
                activeOrFailedStep = activeOrFailedStep
            )
            if (_buildWatcherEnabled.value &&
                headRunId > 0L &&
                headStatus.lowercase(Locale.ROOT) in setOf("in_progress", "queued", "requested")
            ) {
                startBuildWatcher(ref, headRunId, head.optString("title"))
            }
        }

        JSONObject().apply {
            put("ok", true)
            put("repo", ref.fullName)
            put("latestRun", head ?: JSONObject.NULL)
            put("activeOrFailedStep", activeOrFailedStep)
            put("watchingBuild", buildWatchJob?.isActive == true)
            put("latestReleaseTag", relTag)
            put("latestReleaseUrl", relUrl)
            put("latestReleaseAssets", relAssets)
            put("runs", JSONArray(parsedRuns))
        }
    }

    fun setBuildWatcherEnabled(enabled: Boolean) {
        _buildWatcherEnabled.value = enabled
        if (!enabled) {
            buildWatchJob?.cancel()
            buildWatchJob = null
            watchedRunId = 0L
        }
    }

    private fun startBuildWatcher(ref: GitHubRepoRef, runId: Long, title: String) {
        if (runId <= 0L || (watchedRunId == runId && buildWatchJob?.isActive == true)) return
        watchedRunId = runId
        buildWatchJob?.cancel()
        buildWatchJob = watchScope.launch {
            for (attempt in 0 until 45) {
                if (!isActive || !_buildWatcherEnabled.value) return@launch
                delay(25_000L)
                val runJson = fetchGitHubJson("https://api.github.com/repos/${ref.fullName}/actions/runs/$runId") ?: continue
                val status = runJson.optString("status", "")
                val conclusion = runJson.optString("conclusion", "")
                if (status.equals("completed", ignoreCase = true) || conclusion.isNotBlank()) {
                    _latestBuildStatus.value = _latestBuildStatus.value?.copy(
                        status = status,
                        conclusion = conclusion,
                        checkedAt = System.currentTimeMillis()
                    )
                    val passed = conclusion.equals("success", ignoreCase = true)
                    MyraaAgentMonitor.publishLiveEvent(
                        kind = if (passed) "completed" else "failed",
                        title = "CI ${conclusion.ifBlank { status }} · ${ref.repo}",
                        spokenText = if (passed) {
                            "${ref.repo} ka GitHub build pass ho gaya aur release ready hai."
                        } else {
                            "${ref.repo} ka GitHub build ${conclusion.ifBlank { "fail" }} ho gaya."
                        },
                        liveContextNote = "GITHUB CI FINISHED: ${ref.fullName} run #$runId ($title) -> $status ($conclusion)."
                    )
                    watchedRunId = 0L
                    return@launch
                }
            }
            watchedRunId = 0L
        }
    }

    /**
     * Classifies Android Accessibility UI actions so inspection reads immediately while
     * taps, text entry, scrolling, or app launches require explicit confirmation.
     */
    fun classifyUiActionRisk(action: String?): ShellRisk {
        return when (action?.trim()?.lowercase(Locale.ROOT).orEmpty()) {
            "inspect", "read", "status", "get_ui_tree", "get_status", "screenshot" -> ShellRisk.READ_ONLY
            else -> ShellRisk.MUTATING
        }
    }

    suspend fun inspectScreenJson(filter: String? = null, maxElements: Int = 80): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App UI context is not attached.")
        if (!AndroidAutomation.isServiceRunning()) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("accessibilityEnabled", false)
                put("error", AndroidAutomation.notReadyMessage(ctx) ?: "Accessibility service is not running. Ask user to enable it in Android Settings.")
            }
        }
        val statusRes = AndroidAutomation.call(ctx, "android_get_status", JSONObject())
        val treeArgs = JSONObject().apply {
            if (!filter.isNullOrBlank()) put("filter", filter.trim())
            put("max_elements", maxElements.coerceIn(10, 200))
        }
        val treeRes = AndroidAutomation.call(ctx, "android_get_ui_tree", treeArgs)
        val statusText = statusRes.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
        val treeText = treeRes.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
        val isErr = treeRes.optBoolean("isError", false)
        JSONObject().apply {
            put("ok", !isErr)
            put("accessibilityEnabled", true)
            put("phoneState", statusText.take(600))
            put("uiTree", treeText.take(MAX_TEXT_CHARS))
        }
    }

    suspend fun controlPhoneUiJson(
        action: String,
        elementId: String? = null,
        x: Int? = null,
        y: Int? = null,
        text: String? = null,
        direction: String? = null,
        globalAction: String? = null,
        appName: String? = null,
        confirmed: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App UI context is not attached.")
        val norm = action.trim().lowercase(Locale.ROOT)
        if (classifyUiActionRisk(norm) == ShellRisk.MUTATING && !confirmed) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("needsConfirmation", true)
                put("action", norm)
                put("error", "Phone UI action '$norm' interacts with the screen. Ask the user to confirm, then call again with confirmed=true.")
            }
        }
        if (!AndroidAutomation.isServiceRunning()) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("accessibilityEnabled", false)
                put("error", AndroidAutomation.notReadyMessage(ctx) ?: "Accessibility service not running.")
            }
        }

        val (toolName, args) = when (norm) {
            "tap", "click", "long_press" -> "android_tap" to JSONObject().apply {
                if (!elementId.isNullOrBlank()) put("element_id", elementId.trim())
                if (x != null && y != null) {
                    put("x", x)
                    put("y", y)
                }
                if (norm == "long_press") put("long_press", true)
            }
            "type", "type_text", "input" -> "android_type_text" to JSONObject().apply {
                put("text", text.orEmpty())
                if (!elementId.isNullOrBlank()) put("element_id", elementId.trim())
            }
            "scroll" -> "android_scroll" to JSONObject().apply {
                put("direction", direction?.ifBlank { "down" } ?: "down")
                if (!elementId.isNullOrBlank()) put("element_id", elementId.trim())
            }
            "back", "home", "recents", "notifications", "quick_settings", "global_action" ->
                "android_global_action" to JSONObject().put("action", globalAction?.ifBlank { null } ?: if (norm == "global_action") "back" else norm)
            "launch_app", "open_app" -> "android_launch_app" to JSONObject().apply {
                if (!appName.isNullOrBlank()) put("name", appName.trim())
            }
            else -> return@withContext JSONObject().put("ok", false).put("error", "Unsupported phone UI action: $action")
        }

        val res = AndroidAutomation.call(ctx, toolName, args)
        val outText = res.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
        JSONObject().apply {
            put("ok", !res.optBoolean("isError", false))
            put("tool", toolName)
            put("result", outText.take(MAX_TEXT_CHARS))
        }
    }

    suspend fun writeFileJson(
        path: String?,
        content: String?,
        startLine: Int? = null,
        endLine: Int? = null,
        confirmed: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        if (!confirmed) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("needsConfirmation", true)
                put("path", path.orEmpty())
                put("error", "Modifying or creating files requires explicit confirmation. Ask the user, then call again with confirmed=true.")
            }
        }
        val resolved = resolvePath(path)
            ?: return@withContext JSONObject().put("ok", false).put("error", "No file path provided.")
        val newText = content
            ?: return@withContext JSONObject().put("ok", false).put("error", "Content cannot be null.")

        if (startLine != null && endLine != null && startLine >= 1 && endLine >= startLine) {
            if (GlobalContext.runsOnPhone && !AuthPreferences.currentRemoteMode && File(resolved).exists()) {
                val origLines = File(resolved).readText().lines().toMutableList()
                val sIdx = (startLine - 1).coerceIn(0, origLines.size)
                val eIdx = endLine.coerceIn(sIdx, origLines.size)
                val rebuilt = buildList {
                    addAll(origLines.subList(0, sIdx))
                    addAll(newText.lines())
                    addAll(origLines.subList(eIdx, origLines.size))
                }.joinToString("\n")
                File(resolved).writeText(rebuilt)
                return@withContext JSONObject().apply {
                    put("ok", true)
                    put("mode", "patch_local")
                    put("path", resolved)
                    put("bytes", rebuilt.length)
                }
            }
            val patched = IdeApiClient.patchFile(resolved, startLine, endLine, newText)
            return@withContext JSONObject().apply {
                put("ok", patched)
                put("mode", "patch_ide")
                put("path", resolved)
            }
        }

        if (GlobalContext.runsOnPhone && !AuthPreferences.currentRemoteMode) {
            val f = File(resolved)
            f.parentFile?.mkdirs()
            f.writeText(newText)
            return@withContext JSONObject().apply {
                put("ok", true)
                put("mode", "write_local")
                put("path", resolved)
                put("bytes", newText.length)
            }
        }

        when (val save = IdeApiClient.saveFileDetailed(resolved, newText, force = true)) {
            is FileSaveResult.Success -> JSONObject().put("ok", true).put("mode", "write_ide").put("path", save.path)
            is FileSaveResult.Conflict -> JSONObject().put("ok", false).put("error", save.message)
            is FileSaveResult.Error -> JSONObject().put("ok", false).put("error", save.message)
        }
    }

    suspend fun gitCommitPushJson(
        commitMessage: String,
        push: Boolean = true,
        files: String? = null,
        branch: String? = null,
        confirmed: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val msg = commitMessage.trim()
        if (msg.isEmpty()) {
            return@withContext JSONObject().put("ok", false).put("error", "Commit message cannot be empty.")
        }
        if (!confirmed) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("needsConfirmation", true)
                put("message", msg)
                put("push", push)
                put("error", "Git commit/push modifies repository history and triggers CI. Ask user first, then call with confirmed=true.")
            }
        }
        val proj = resolveWorkspace()
            ?: return@withContext JSONObject().put("ok", false).put("error", "No active git workspace selected.")
        val ctx = appContext()
        val safeStage = files?.trim()?.takeIf { it.isNotEmpty() && !it.contains(';') && !it.contains('&') } ?: "-A"
        val qMsg = "'" + msg.replace("'", "'\\''") + "'"
        val targetBranch = branch?.trim()?.takeIf { it.isNotEmpty() && it.matches(Regex("""[A-Za-z0-9._/\-]+""")) }
        val cmd = buildString {
            append("git add ").append(safeStage)
            append(" && git commit -m ").append(qMsg)
            if (push) {
                append(" && git push origin ").append(targetBranch ?: "HEAD")
            }
        }
        val res = LocalEnvironmentManager.executeCommand(cmd, context = ctx, workingDir = proj, timeoutSeconds = 60)
        JSONObject().apply {
            put("ok", res.exitCode == 0)
            put("project", proj)
            put("pushed", push && res.exitCode == 0)
            put("output", res.output.take(MAX_TEXT_CHARS))
        }
    }

    private suspend fun resolveTargetRepo(explicitRepo: String?): GitHubRepoRef {
        explicitRepo?.let(::parseGitHubRepoFromRemote)?.let { return it }
        val ws = resolveWorkspace()
        val ctx = appContext()
        if (ws != null && GlobalContext.runsOnPhone && !AuthPreferences.currentRemoteMode) {
            val remote = LocalEnvironmentManager.executeCommand(
                "git remote get-url origin",
                context = ctx,
                workingDir = ws,
                timeoutSeconds = 5
            )
            if (remote.exitCode == 0) {
                parseGitHubRepoFromRemote(remote.output)?.let { return it }
            }
        }
        return GitHubRepoRef(DEFAULT_GITHUB_OWNER, DEFAULT_GITHUB_REPO)
    }

    private fun fetchGitHubJson(url: String): JSONObject? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "CineCode-AI-MYRAA")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return null
                val raw = resp.body!!.string().trim()
                if (raw.startsWith("[")) JSONObject().put("_rawArray", raw) else JSONObject(raw)
            }
        }.getOrNull()
    }
}
