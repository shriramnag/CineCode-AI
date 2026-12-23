package ai.antigem.myraa

import android.content.Context
import ai.antigem.data.adb.DeviceAccess
import ai.antigem.data.automation.AndroidAutomation
import ai.antigem.data.checkpoint.ProjectCheckpoints
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.ide.RunConfigManager
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.media.YouTubeMediaSessionManager
import ai.antigem.data.notes.NoteKind
import ai.antigem.data.notes.NotesRepository
import ai.antigem.data.pc.PcConnect
import ai.antigem.data.run.RunManager
import ai.antigem.data.ssh.SshSessionManager
import ai.antigem.data.web.WebSearchManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Extended super-power tools for MYRAA:
 * 1. Visual Phone Screen Sight (screenshot capture + Gemini Live video frame stream + REST vision).
 * 2. Free Live Web Search & Webpage Reader ([WebSearchManager]).
 * 3. Notes, Project Checkpoints (rollback/diff), & Run Panel execution control.
 * 4. Smart Multi-Step Routines + ADB/Shizuku/Root diagnostics.
 * 5. YouTube Media Session & PC Connect / SSH control.
 */
object MyraaSuperTools {

    enum class RoutinePreset(val id: String, val label: String, val description: String) {
        MORNING_BRIEFING(
            id = "morning_briefing",
            label = "सुबह ब्रीफिंग",
            description = "Agent status, Git changes, CI build status, and pinned notes in one report."
        ),
        BUILD_AND_HEALTH(
            id = "build_health",
            label = "बिल्ड और हेल्थ",
            description = "Checks GitHub Actions CI + releases, storage space, Accessibility, and Device Access."
        ),
        PROJECT_SNAPSHOT(
            id = "project_snapshot",
            label = "प्रोजेक्ट सारांश",
            description = "Lists recent Checkpoints, Run configs, and open workspace edits."
        );

        companion object {
            fun fromInput(raw: String?): RoutinePreset {
                val q = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return when {
                    q.contains("build") || q.contains("health") || q.contains("ci") || q.contains("बिल्ड") || q.contains("हेल्थ") -> BUILD_AND_HEALTH
                    q.contains("project") || q.contains("checkpoint") || q.contains("run") || q.contains("प्रोजेक्ट") -> PROJECT_SNAPSHOT
                    else -> MORNING_BRIEFING
                }
            }
        }
    }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private fun appContext(): Context? =
        if (JarvisController.isAttached) JarvisController.app else null

    private fun activeProjectPath(): String? =
        MyraaAgentMonitor.activeWorkspacePath()
            ?: IdeDaemonManager.activeProject.value?.path?.removePrefix("file://")?.trimEnd('/')?.takeIf { it.isNotBlank() }

    /**
     * Captures a real screenshot of the phone screen, streams the image into Gemini Live if connected,
     * and optionally runs Gemini multimodal vision analysis for background/REST turns.
     */
    suspend fun seeScreenJson(
        question: String? = null,
        maxWidth: Int = 960,
        quality: Int = 72
    ): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App UI context is not attached.")
        if (!AndroidAutomation.isServiceRunning()) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("accessibilityEnabled", false)
                put("error", AndroidAutomation.notReadyMessage(ctx) ?: "Accessibility service not enabled.")
            }
        }
        val shotRes = AndroidAutomation.call(
            ctx,
            "android_screenshot",
            JSONObject().put("max_width", maxWidth.coerceIn(360, 1280)).put("quality", quality.coerceIn(30, 90))
        )
        if (shotRes.optBoolean("isError", false)) {
            val err = shotRes.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
            return@withContext JSONObject().put("ok", false).put("error", err.ifBlank { "Screenshot capture failed." })
        }

        val contentArr = shotRes.optJSONArray("content") ?: JSONArray()
        var b64Image = ""
        var mime = "image/jpeg"
        var screenNote = ""
        for (i in 0 until contentArr.length()) {
            val item = contentArr.optJSONObject(i) ?: continue
            when (item.optString("type")) {
                "image" -> {
                    b64Image = item.optString("data")
                    mime = item.optString("mimeType", "image/jpeg")
                }
                "text" -> screenNote = item.optString("text")
            }
        }

        val streamedToLive = if (b64Image.isNotBlank()) {
            MyraaNativeBridge.sendLiveImageFrame(mime, b64Image)
        } else {
            false
        }

        var visionSummary = ""
        val apiKey = MyraaNativeBridge.readSavedGeminiKey(ctx)
        if (b64Image.isNotBlank() && (!streamedToLive || !question.isNullOrBlank()) && apiKey.isNotBlank()) {
            visionSummary = analyzeScreenshotMultimodal(
                apiKey = apiKey,
                mime = mime,
                b64Data = b64Image,
                prompt = question?.takeIf { it.isNotBlank() }
                    ?: "Describe clearly what is on this phone screen, any visible errors, buttons, or key status details."
            )
        }

        JSONObject().apply {
            put("ok", b64Image.isNotBlank())
            put("screenMeta", screenNote)
            put("streamedToGeminiLive", streamedToLive)
            put("imageBytesApprox", (b64Image.length * 3) / 4)
            if (visionSummary.isNotBlank()) put("visionAnalysis", visionSummary)
        }
    }

    private fun analyzeScreenshotMultimodal(apiKey: String, mime: String, b64Data: String, prompt: String): String {
        return runCatching {
            val parts = JSONArray()
                .put(JSONObject().put("text", prompt))
                .put(JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", b64Data)))
            val payload = JSONObject().put(
                "contents",
                JSONArray().put(JSONObject().put("role", "user").put("parts", parts))
            )
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent")
                .header("x-goog-api-key", apiKey)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@runCatching ""
                val root = JSONObject(resp.body!!.string())
                val respParts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                buildString {
                    if (respParts != null) {
                        for (i in 0 until respParts.length()) {
                            append(respParts.optJSONObject(i)?.optString("text", "").orEmpty()).append(' ')
                        }
                    }
                }.trim()
            }
        }.getOrDefault("")
    }

    suspend fun webSearchJson(query: String, maxResults: Int = 5): JSONObject {
        val clean = query.trim()
        if (clean.isEmpty()) return JSONObject().put("ok", false).put("error", "Search query cannot be empty.")
        val res = WebSearchManager.search(clean, maxResults.coerceIn(1, 8))
        return res.fold(
            onSuccess = { list ->
                val arr = JSONArray()
                list.forEach { r ->
                    arr.put(JSONObject().put("title", r.title).put("url", r.url).put("snippet", r.snippet))
                }
                JSONObject().put("ok", true).put("query", clean).put("count", arr.length()).put("results", arr)
            },
            onFailure = { e ->
                JSONObject().put("ok", false).put("query", clean).put("error", e.message ?: "Search failed")
            }
        )
    }

    suspend fun readWebpageJson(url: String, maxLength: Int = 3500): JSONObject {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            return JSONObject().put("ok", false).put("error", "URL must start with http:// or https://")
        }
        val res = WebSearchManager.readUrl(cleanUrl, maxLength.coerceIn(500, 8000))
        return res.fold(
            onSuccess = { page ->
                JSONObject().apply {
                    put("ok", true)
                    put("title", page.title)
                    put("url", page.url)
                    put("charCount", page.charCount)
                    put("content", page.text.take(3500))
                }
            },
            onFailure = { e ->
                JSONObject().put("ok", false).put("url", cleanUrl).put("error", e.message ?: "Failed to read URL")
            }
        )
    }

    fun isNoteActionMutating(action: String?): Boolean =
        when (action?.trim()?.lowercase(Locale.ROOT).orEmpty()) {
            "delete", "remove" -> true
            else -> false
        }

    suspend fun manageNotesJson(
        action: String = "list",
        kind: String = "note",
        title: String = "",
        text: String = "",
        itemsCsv: String? = null,
        noteId: String? = null,
        pinned: Boolean = false,
        confirmed: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App context not attached.")
        NotesRepository.init(ctx)
        val act = action.trim().lowercase(Locale.ROOT)
        if (isNoteActionMutating(act) && !confirmed) {
            return@withContext JSONObject().apply {
                put("ok", false)
                put("needsConfirmation", true)
                put("noteId", noteId.orEmpty())
                put("error", "Deleting a note removes it from Notes. Ask user first, then call with confirmed=true.")
            }
        }

        when (act) {
            "create", "add" -> {
                val k = NoteKind.from(kind) ?: NoteKind.NOTE
                val items = itemsCsv?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                if (title.isBlank() && text.isBlank() && items.isEmpty()) {
                    return@withContext JSONObject().put("ok", false).put("error", "Provide title, text, or items to create a note.")
                }
                val created = NotesRepository.create(k, title.trim(), text.trim(), items, pinned)
                JSONObject().put("ok", true).put("created", NotesRepository.toJson(created))
            }
            "append", "update" -> {
                val id = noteId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@withContext JSONObject().put("ok", false).put("error", "Provide noteId to update.")
                val updated = NotesRepository.update(id) { existing ->
                    val nextTitle = if (title.isNotBlank()) title.trim() else existing.title
                    val nextText = if (text.isNotBlank()) {
                        if (existing.text.isBlank()) text.trim() else "${existing.text}\n${text.trim()}"
                    } else existing.text
                    existing.copy(title = nextTitle, text = nextText, pinned = pinned || existing.pinned)
                } ?: return@withContext JSONObject().put("ok", false).put("error", "Note not found: $id")
                JSONObject().put("ok", true).put("updated", NotesRepository.toJson(updated))
            }
            "delete", "remove" -> {
                val id = noteId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@withContext JSONObject().put("ok", false).put("error", "Provide noteId to delete.")
                val removed = NotesRepository.delete(id)
                    ?: return@withContext JSONObject().put("ok", false).put("error", "Note not found: $id")
                JSONObject().put("ok", true).put("deletedId", removed.id).put("title", removed.title)
            }
            else -> {
                val arr = JSONArray()
                NotesRepository.notes.value.take(20).forEach { arr.put(NotesRepository.toJson(it, includeBody = true)) }
                JSONObject().put("ok", true).put("count", arr.length()).put("notes", arr)
            }
        }
    }

    suspend fun manageCheckpointsJson(
        action: String = "list",
        checkpointId: String? = null,
        filePath: String? = null,
        limit: Int = 10,
        confirmed: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val rawPath = activeProjectPath()
        val path = ProjectCheckpoints.pathOf(rawPath)
            ?: return@withContext JSONObject().put("ok", false).put("error", "No active workspace path for checkpoints.")

        return@withContext when (action.trim().lowercase(Locale.ROOT)) {
            "restore" -> {
                val id = checkpointId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@withContext JSONObject().put("ok", false).put("error", "Provide checkpointId to restore.")
                if (!confirmed) {
                    return@withContext JSONObject().apply {
                        put("ok", false)
                        put("needsConfirmation", true)
                        put("checkpointId", id)
                        put("error", "Restoring a checkpoint reverts project files. Ask user for confirmation, then call with confirmed=true.")
                    }
                }
                ProjectCheckpoints.restore(path, id).fold(
                    onSuccess = { prev ->
                        JSONObject().apply {
                            put("ok", true)
                            put("restoredId", id)
                            put("modified", prev.modified)
                            put("deleted", prev.deleted)
                            put("undoId", prev.undoId ?: "")
                            put("errors", JSONArray(prev.errors))
                        }
                    },
                    onFailure = { e -> JSONObject().put("ok", false).put("error", e.message ?: "Restore failed") }
                )
            }
            "diff" -> {
                val id = checkpointId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@withContext JSONObject().put("ok", false).put("error", "Provide checkpointId.")
                val fp = filePath?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@withContext JSONObject().put("ok", false).put("error", "Provide filePath for diff.")
                ProjectCheckpoints.diff(path, id, fp).fold(
                    onSuccess = { diffText -> JSONObject().put("ok", true).put("checkpointId", id).put("file", fp).put("diff", diffText.take(3200)) },
                    onFailure = { e -> JSONObject().put("ok", false).put("error", e.message ?: "Diff failed") }
                )
            }
            else -> {
                ProjectCheckpoints.history(path, limit.coerceIn(1, 25)).fold(
                    onSuccess = { list ->
                        val arr = JSONArray()
                        list.forEach { cp ->
                            arr.put(JSONObject().apply {
                                put("id", cp.id)
                                put("kind", cp.kind)
                                put("agent", cp.agent ?: "")
                                put("title", cp.title ?: "")
                                put("time", cp.time)
                            })
                        }
                        JSONObject().put("ok", true).put("project", path).put("count", arr.length()).put("checkpoints", arr)
                    },
                    onFailure = { e -> JSONObject().put("ok", false).put("project", path).put("error", e.message ?: "Checkpoint history unavailable") }
                )
            }
        }
    }

    suspend fun manageRunPanelJson(
        action: String = "list",
        runId: String? = null,
        configName: String? = null,
        command: String? = null,
        maxLines: Int = 60,
        confirmed: Boolean = false
    ): JSONObject {
        val ctx = appContext()
            ?: return JSONObject().put("ok", false).put("error", "App UI context is not attached.")
        val proj = activeProjectPath() ?: LocalEnvironmentManager.getHomeDir(ctx).absolutePath
        val act = action.trim().lowercase(Locale.ROOT)

        return when (act) {
            "configs" -> {
                val cfgs = RunConfigManager.loadConfigurations(proj)
                val arr = JSONArray()
                cfgs.forEach { c ->
                    arr.put(JSONObject().put("name", c.name).put("type", c.type).put("command", c.command ?: "").put("cwd", c.cwd ?: proj))
                }
                JSONObject().put("ok", true).put("project", proj).put("configurations", arr)
            }
            "start" -> {
                val pickedCfg = configName?.trim()?.takeIf { it.isNotEmpty() }?.let { n ->
                    RunConfigManager.loadConfigurations(proj).firstOrNull { it.name.equals(n, ignoreCase = true) }
                }
                val finalCmd = pickedCfg?.command?.takeIf { it.isNotBlank() } ?: command?.trim().orEmpty()
                if (finalCmd.isEmpty()) {
                    return JSONObject().put("ok", false).put("error", "Provide configName or command to start a Run.")
                }
                val risk = MyraaDevTools.classifyShellCommand(finalCmd)
                if (pickedCfg == null && risk == MyraaDevTools.ShellRisk.MUTATING && !confirmed) {
                    return JSONObject().apply {
                        put("ok", false)
                        put("needsConfirmation", true)
                        put("command", finalCmd)
                        put("error", "Starting an unconfigured shell command in Run Panel needs explicit user confirmation (confirmed=true).")
                    }
                }
                val entry = withContext(Dispatchers.Main.immediate) {
                    RunManager.start(ctx, pickedCfg?.name ?: finalCmd.take(24), finalCmd, pickedCfg?.cwd ?: proj, origin = "myraa")
                }
                JSONObject().put("ok", true).put("runId", entry.id).put("name", entry.name).put("status", entry.status.name)
            }
            "stop" -> {
                val targetId = runId?.trim()?.takeIf { it.isNotEmpty() } ?: RunManager.runs.value.firstOrNull()?.id
                    ?: return JSONObject().put("ok", false).put("error", "No run found to stop.")
                if (!confirmed) {
                    return JSONObject().put("ok", false).put("needsConfirmation", true).put("runId", targetId).put("error", "Confirm stopping run $targetId with confirmed=true.")
                }
                RunManager.stop(targetId)
                JSONObject().put("ok", true).put("stoppedRunId", targetId)
            }
            "output" -> {
                val targetId = runId?.trim()?.takeIf { it.isNotEmpty() } ?: RunManager.runs.value.lastOrNull()?.id
                    ?: return JSONObject().put("ok", false).put("error", "No active or finished runs in Run Panel.")
                val txt = withContext(Dispatchers.Main.immediate) {
                    RunManager.recentOutput(targetId, maxLines.coerceIn(10, 150))
                }
                JSONObject().put("ok", true).put("runId", targetId).put("output", txt.take(3200))
            }
            else -> {
                val arr = JSONArray()
                RunManager.runs.value.forEach { r ->
                    arr.put(JSONObject().apply {
                        put("id", r.id)
                        put("name", r.name)
                        put("status", r.status.name)
                        put("exitCode", r.exitCode ?: JSONObject.NULL)
                        put("command", r.command)
                    })
                }
                JSONObject().put("ok", true).put("count", arr.length()).put("runs", arr)
            }
        }
    }

    suspend fun runSmartRoutineJson(routine: String? = "morning_briefing"): JSONObject = withContext(Dispatchers.IO) {
        val preset = RoutinePreset.fromInput(routine)
        return@withContext when (preset) {
            RoutinePreset.MORNING_BRIEFING -> {
                val agentStatus = MyraaAgentMonitor.toStatusJson()
                val git = MyraaDevTools.gitStatusDiffJson()
                val build = MyraaDevTools.checkBuildStatusJson()
                val notes = manageNotesJson(action = "list")
                JSONObject().apply {
                    put("ok", true)
                    put("routine", preset.id)
                    put("label", preset.label)
                    put("agentStatus", agentStatus)
                    put("gitSummary", git)
                    put("buildSummary", build.optJSONObject("latestRun") ?: JSONObject.NULL)
                    put("notesCount", notes.optInt("count", 0))
                }
            }
            RoutinePreset.BUILD_AND_HEALTH -> {
                val build = MyraaDevTools.checkBuildStatusJson()
                val device = deviceDiagnosticsJson(action = "status")
                JSONObject().apply {
                    put("ok", true)
                    put("routine", preset.id)
                    put("label", preset.label)
                    put("build", build)
                    put("deviceHealth", device)
                }
            }
            RoutinePreset.PROJECT_SNAPSHOT -> {
                val cps = manageCheckpointsJson(action = "list", limit = 6)
                val runs = manageRunPanelJson(action = "list")
                val git = MyraaDevTools.gitStatusDiffJson()
                JSONObject().apply {
                    put("ok", true)
                    put("routine", preset.id)
                    put("label", preset.label)
                    put("checkpoints", cps)
                    put("runs", runs)
                    put("git", git)
                }
            }
        }
    }

    suspend fun deviceDiagnosticsJson(
        action: String = "status",
        command: String? = null,
        packageFilter: String? = null,
        lines: Int = 50,
        confirmed: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App UI context is not attached.")
        DeviceAccess.init(ctx)
        val act = action.trim().lowercase(Locale.ROOT)
        when (act) {
            "logcat" -> {
                val notReady = DeviceAccess.notReadyMessage()
                if (notReady != null) return@withContext JSONObject().put("ok", false).put("error", notReady)
                val n = lines.coerceIn(10, 120)
                val safeTag = packageFilter?.trim()?.takeIf { it.matches(Regex("""[A-Za-z0-9_.:-]+""")) }
                val cmd = if (safeTag != null) "logcat -d -t $n | grep -i '$safeTag' | tail -n $n" else "logcat -d -t $n"
                val res = DeviceAccess.shell(cmd, seconds = 15)
                JSONObject().put("ok", res.exitCode == 0).put("access", DeviceAccess.describe()).put("output", res.output.take(3200))
            }
            "enable_accessibility" -> {
                if (!confirmed) {
                    return@withContext JSONObject().put("ok", false).put("needsConfirmation", true).put("error", "Confirm enabling Accessibility via ADB/Shizuku/Root with confirmed=true.")
                }
                AndroidAutomation.enableViaShell(ctx).fold(
                    onSuccess = { JSONObject().put("ok", true).put("accessibilityEnabled", true) },
                    onFailure = { e -> JSONObject().put("ok", false).put("error", e.message ?: "Could not enable Accessibility") }
                )
            }
            "adb_shell" -> {
                val cmd = command?.trim().orEmpty()
                if (cmd.isEmpty()) return@withContext JSONObject().put("ok", false).put("error", "Provide shell command.")
                val guardDecision = MyraaActionSafetyGuard.evaluateStep(
                    MyraaActionSafetyGuard.PlannedStep(action = "adb_shell", textOrCommand = cmd),
                    confirmed = confirmed
                )
                if ((MyraaDevTools.classifyShellCommand(cmd) == MyraaDevTools.ShellRisk.MUTATING || !guardDecision.allowed) && !confirmed) {
                    return@withContext JSONObject()
                        .put("ok", false)
                        .put("needsConfirmation", true)
                        .put("command", cmd)
                        .put("safetyCost", guardDecision.cost.key)
                        .put("hindiPrompt", guardDecision.hindiPrompt)
                        .put("error", "Device shell command requires confirmation (confirmed=true).")
                }
                val res = DeviceAccess.shell(cmd, seconds = 20)
                JSONObject().put("ok", res.exitCode == 0).put("exitCode", res.exitCode).put("output", res.output.take(3200))
            }
            else -> {
                val deviceDetails = if (AndroidAutomation.isServiceRunning()) {
                    val info = AndroidAutomation.call(ctx, "android_get_device_info", JSONObject().put("sections", "battery,memory,storage,network"))
                    info.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
                } else ""
                val freeMb = File(LocalEnvironmentManager.getHomeDir(ctx).absolutePath).usableSpace / (1024L * 1024L)
                JSONObject().apply {
                    put("ok", true)
                    put("deviceAccess", DeviceAccess.describe())
                    put("accessibilityRunning", AndroidAutomation.isServiceRunning())
                    put("homeFreeMb", freeMb)
                    if (deviceDetails.isNotBlank()) put("deviceInfo", deviceDetails.take(1600))
                }
            }
        }
    }

    suspend fun mediaControlJson(action: String = "status", positionSec: Long? = null): JSONObject {
        val act = action.trim().lowercase(Locale.ROOT)
        when (act) {
            "play" -> YouTubeMediaSessionManager.play()
            "pause" -> YouTubeMediaSessionManager.pause()
            "seek" -> positionSec?.let { YouTubeMediaSessionManager.seekTo((it * 1000L).coerceAtLeast(0L)) }
        }
        val st = YouTubeMediaSessionManager.playbackState.value
        return JSONObject().apply {
            put("ok", true)
            put("action", act)
            if (st == null) {
                put("activeMedia", JSONObject.NULL)
                put("message", "No active YouTube media playback session right now.")
            } else {
                put("videoId", st.videoId)
                put("title", st.title)
                put("isPlaying", st.isPlaying)
                put("positionSec", st.positionMs / 1000L)
                put("durationSec", st.durationMs / 1000L)
            }
        }
    }

    suspend fun pcAndSshControlJson(
        action: String = "status",
        pcId: String? = null,
        command: String? = null,
        host: String? = null,
        port: Int = 22,
        user: String? = null,
        password: String? = null,
        confirmed: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
            ?: return@withContext JSONObject().put("ok", false).put("error", "App context not attached.")
        PcConnect.init(ctx)
        val act = action.trim().lowercase(Locale.ROOT)

        when (act) {
            "switch_pc" -> {
                if (!confirmed) {
                    return@withContext JSONObject().put("ok", false).put("needsConfirmation", true).put("error", "Switching active PC reloads IDE connection. Ask user first (confirmed=true).")
                }
                PcConnect.switchTo(ctx, pcId?.takeIf { it.isNotBlank() })
                JSONObject().put("ok", true).put("activePcId", pcId ?: "phone")
            }
            "run_ssh" -> {
                val cmd = command?.trim().orEmpty()
                val h = host?.trim().orEmpty()
                val u = user?.trim().orEmpty()
                if (cmd.isEmpty() || h.isEmpty() || u.isEmpty()) {
                    return@withContext JSONObject().put("ok", false).put("error", "Provide host, user, and command for SSH execution.")
                }
                val guardDecision = MyraaActionSafetyGuard.evaluateStep(
                    MyraaActionSafetyGuard.PlannedStep(action = "run_ssh", textOrCommand = cmd),
                    confirmed = confirmed
                )
                if ((MyraaDevTools.classifyShellCommand(cmd) == MyraaDevTools.ShellRisk.MUTATING || !guardDecision.allowed) && !confirmed) {
                    return@withContext JSONObject()
                        .put("ok", false)
                        .put("needsConfirmation", true)
                        .put("command", cmd)
                        .put("safetyCost", guardDecision.cost.key)
                        .put("hindiPrompt", guardDecision.hindiPrompt)
                        .put("error", "Remote SSH command requires confirmation (confirmed=true).")
                }
                val res = SshSessionManager.executeCommand(cmd, h, port, u, password.orEmpty())
                JSONObject().apply {
                    put("ok", res.exitCode == 0)
                    put("exitCode", res.exitCode ?: -1)
                    put("output", res.output.take(3200))
                    res.error?.let { put("error", it) }
                }
            }
            else -> {
                val pcs = JSONArray()
                PcConnect.list().forEach { pc ->
                    pcs.put(JSONObject().apply {
                        put("id", pc.id)
                        put("name", pc.name)
                        put("os", pc.os)
                        put("address", pc.lastAddress)
                        put("shellAllowed", pc.shellAllowed)
                    })
                }
                val tabs = JSONArray()
                SshSessionManager.tabs.value.forEach { t ->
                    tabs.put(JSONObject().put("id", t.id).put("name", t.name).put("status", t.status.name).put("cwd", t.workingDirectory))
                }
                JSONObject().apply {
                    put("ok", true)
                    put("pcConnectEnabled", PcConnect.isEnabled())
                    put("activePcName", PcConnect.active()?.name ?: "Phone Local")
                    put("pairedPcs", pcs)
                    put("sshStatus", SshSessionManager.connectionStatus.value.name)
                    put("sshTabs", tabs)
                }
            }
        }
    }

    /** Evaluates UI clicks, messages, payments, or commands under Ask-First safety rules before execution. */
    fun checkActionSafetyJson(
        action: String,
        targetLabel: String? = null,
        textOrCommand: String? = null,
        declaredEffect: String? = null,
        confirmed: Boolean = false
    ): JSONObject {
        val declared = MyraaActionSafetyGuard.ActionCost.fromKey(declaredEffect)
            ?: MyraaActionSafetyGuard.ActionCost.NONE
        val decision = MyraaActionSafetyGuard.evaluateStep(
            MyraaActionSafetyGuard.PlannedStep(
                action = action,
                targetLabel = targetLabel,
                textOrCommand = textOrCommand,
                declaredCost = declared
            ),
            confirmed = confirmed
        )
        return JSONObject().apply {
            put("ok", decision.allowed)
            put("allowed", decision.allowed)
            put("cost", decision.cost.key)
            put("needsConfirmation", decision.needsConfirmation)
            put("promptInjectionSuspected", decision.promptInjectionSuspected)
            put("reason", decision.reason)
            put("hindiPrompt", decision.hindiPrompt)
        }
    }
}
