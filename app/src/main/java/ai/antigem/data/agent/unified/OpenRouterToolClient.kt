package ai.antigem.data.agent.unified

import android.content.Context
import android.util.Log
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.McpServerState
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.TokenUsage
import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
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
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Turbo-speed OpenRouter Free Tool-Calling Client.
 *
 * Uses zero-cost `:free` tool-calling models from OpenRouter (dynamically refreshed & rotated on 429)
 * with workspace coding tools (`read_file`, `write_file`, `edit_file`, `list_dir`, `grep_search`,
 * `run_bash`) PLUS every active MCP server tool from [UnifiedMcpPluginLayer].
 */
object OpenRouterToolClient {
    private const val TAG = "OpenRouterToolClient"
    private const val MODELS_URL = "https://openrouter.ai/api/v1/models"
    private const val CHAT_URL = "https://openrouter.ai/api/v1/chat/completions"
    private const val MAX_TOOL_ROUNDS = ai.antigem.myraa.AgentMemoryAndClickRules.MAX_TOOL_ROUNDS
    private const val MODEL_COOLDOWN_MS = 90_000L
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val cooldownUntil = ConcurrentHashMap<String, Long>()
    private val _freeToolModels = MutableStateFlow<List<OpenRouterModelInfo>>(emptyList())
    val freeToolModels: StateFlow<List<OpenRouterModelInfo>> = _freeToolModels.asStateFlow()

    @Volatile
    private var lastModelsFetchMs: Long = 0L

    data class ExecutionResult(
        val ok: Boolean,
        val finalMessage: ChatMessage,
        val errorMessage: String = ""
    )

    /** Refreshes free tool-calling models from OpenRouter `/models` API (cached for 10 min). */
    suspend fun refreshFreeToolModels(force: Boolean = false): List<OpenRouterModelInfo> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && _freeToolModels.value.isNotEmpty() && (now - lastModelsFetchMs) < 600_000L) {
            return@withContext _freeToolModels.value
        }
        val req = Request.Builder()
            .url(MODELS_URL)
            .get()
            .header("Accept", "application/json")
            .build()
        val parsed = runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = resp.body?.string().orEmpty()
                OpenRouterFreeModelCatalog.parseFreeToolCallingModels(raw)
            }
        }.getOrDefault(emptyList())

        if (parsed.isNotEmpty()) {
            _freeToolModels.value = parsed
            lastModelsFetchMs = System.currentTimeMillis()
        }
        _freeToolModels.value
    }

    /** Returns prioritized candidate `:free` models that support tool calling and are not on cooldown. */
    suspend fun candidateModelIds(preferredModel: String = ""): List<String> {
        val fetched = refreshFreeToolModels(force = false).map { it.id }
        val pool = LinkedHashSet<String>()
        if (preferredModel.isNotBlank()) pool.add(preferredModel.trim())
        pool.addAll(fetched)
        pool.addAll(OpenRouterFreeModelCatalog.DEFAULT_FREE_TOOL_MODELS)
        val now = System.currentTimeMillis()
        val ready = pool.filter { (cooldownUntil[it] ?: 0L) <= now }
        return ready.ifEmpty { pool.toList() }.take(6)
    }

    suspend fun runToolCallingTurn(
        context: Context,
        conversationId: String,
        history: List<ChatMessage>,
        userPrompt: String,
        workspacePath: String,
        apiKey: String,
        preferredModelId: String = "",
        isBackupFallback: Boolean = true,
        liveMcpStates: List<McpServerState> = emptyList(),
        endpointUrl: String = CHAT_URL,
        targetProvider: UnifiedProviderId = UnifiedProviderId.OPENROUTER,
        explicitCandidateModels: List<String>? = null,
        onProgress: suspend (ChatMessage) -> Unit
    ): ExecutionResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val providerLabel = targetProvider.shortName
        val badge = UnifiedBadgeResolver.badgeForProvider(targetProvider, isBackup = isBackupFallback)
        val msgPrefix = if (targetProvider == UnifiedProviderId.FREEAI) "fa" else "or"
        val msgId = "${msgPrefix}_${UUID.randomUUID()}"
        val startedMs = System.currentTimeMillis()

        if (cleanKey.isBlank()) {
            val failMsg = ChatMessage(
                id = msgId,
                conversationId = conversationId,
                role = MessageRole.ASSISTANT,
                content = "",
                isStreaming = false,
                providerId = targetProvider.id,
                providerBadge = badge,
                isBackupFallback = isBackupFallback
            )
            return@withContext ExecutionResult(false, failMsg, "$providerLabel API key not configured.")
        }

        val mcpBindings = runCatching {
            UnifiedMcpPluginLayer.discoverUnifiedTools(context, liveMcpStates = liveMcpStates)
        }.getOrDefault(emptyList())
        val mcpByFunc = mcpBindings.associateBy { it.functionName }
        val toolsArray = buildAllToolsSchema(mcpBindings)

        val baseSys = "You are CineCode-AI running via $providerLabel Free Tool-Calling (${if (isBackupFallback) "Automatic Backup Router" else "Direct Mode"}). " +
            "All active workspace tools and ${mcpBindings.size} unified MCP tools are connected and ready. " +
            "Use `remember_note` whenever the user asks you to remember a preference/rule/fact, and `recall_notes` whenever checking saved context. " +
            "Use `save_skill` / `update_skill` (auto-creates `.bak` backup) to store new rules under `skills/<name>/SKILL.md`, and `load_skill` to read only the needed skill on demand. " +
            "When using browser tools, ALWAYS prefer element `ref` from `browser_find` / `browser_read_page` over raw `[x, y]` coordinates. " +
            "You can read the foreground screen on-demand with `android_read_screen_safe` (passwords/OTP are redacted, zero live streaming) " +
            "and send voice cloning scripts to Google Colab via `colab_generate_voice` when enabled in Settings → Colab Voice Bridge (never run heavy voice models on the phone). " +
            "Respond helpfully, execute real tool calls when editing/inspecting files or running checks, and never ask the user to repeat previous context."
        val savedMem = runCatching {
            ai.antigem.myraa.MyraaMemoryStore.init(context)
            ai.antigem.myraa.MyraaMemoryStore.buildLightweightPromptContext(context, userPrompt)
        }.getOrDefault("")
        val sysPrompt = ai.antigem.myraa.AgentMemoryAndClickRules.buildMemorySystemBlock(baseSys, savedMem)

        val messagesJson = UnifiedMessageAdapter.toOpenRouterMessagesJson(
            history = history,
            workspacePath = workspacePath,
            systemInstructions = sysPrompt,
            maxChars = ai.antigem.myraa.AgentMemoryAndClickRules.DEFAULT_MAX_HISTORY_CHARS
        )
        // Ensure latest user prompt is the final user message if not already in history
        val lastUserInHistory = history.lastOrNull { it.role == MessageRole.USER }?.content?.trim()
        if (userPrompt.isNotBlank() && lastUserInHistory != userPrompt.trim()) {
            messagesJson.put(JSONObject().put("role", "user").put("content", userPrompt))
        }

        val toolCallsDone = ArrayList<ToolCall>()
        val contentBuilder = StringBuilder()
        var totalPromptTokens = 0
        var totalCompletionTokens = 0
        var usedModel = preferredModelId.ifBlank {
            explicitCandidateModels?.firstOrNull().orEmpty().ifBlank {
                OpenRouterFreeModelCatalog.DEFAULT_FREE_TOOL_MODELS.first()
            }
        }
        var lastError = ""

        // Initial streaming placeholder
        var workingMsg = ChatMessage(
            id = msgId,
            conversationId = conversationId,
            role = MessageRole.ASSISTANT,
            content = "",
            isStreaming = true,
            modelId = usedModel,
            providerId = targetProvider.id,
            providerBadge = badge,
            isBackupFallback = isBackupFallback,
            createdAt = startedMs
        )
        onProgress(workingMsg)

        val candidates = explicitCandidateModels?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }
            ?: candidateModelIds(preferredModelId)
        var lastToolSig = ""
        var duplicateStreak = 0
        val recentToolFailures = HashMap<String, String>()
        for (round in 0 until MAX_TOOL_ROUNDS) {
            var roundChoice: JSONObject? = null
            var roundErr = ""

            for (candidate in candidates) {
                val respPair = callChatCompletions(
                    apiKey = cleanKey,
                    modelId = candidate,
                    messages = messagesJson,
                    tools = toolsArray,
                    endpointUrl = endpointUrl,
                    isOpenRouter = targetProvider == UnifiedProviderId.OPENROUTER
                )
                if (respPair.first != null) {
                    usedModel = respPair.third?.takeIf { it.isNotBlank() } ?: candidate
                    roundChoice = respPair.first
                    respPair.second?.let { usage ->
                        totalPromptTokens += usage.optInt("prompt_tokens", 0)
                        totalCompletionTokens += usage.optInt("completion_tokens", 0)
                    }
                    break
                } else {
                    roundErr = respPair.third.orEmpty()
                    if (FallbackErrorClassifier.isQuotaTokenOrAuthLimit(roundErr) || roundErr.contains("50")) {
                        cooldownUntil[candidate] = System.currentTimeMillis() + MODEL_COOLDOWN_MS
                    }
                    // If model rejects `tools` parameter specifically, continue trying next free tool model
                    Log.w(TAG, "$providerLabel candidate $candidate failed: $roundErr")
                }
            }

            if (roundChoice == null) {
                lastError = roundErr.ifBlank { "All $providerLabel free models are currently busy." }
                break
            }

            val assistantMessage = roundChoice.optJSONObject("message") ?: JSONObject()
            val textDelta = assistantMessage.optString("content").orEmpty()
            val assistantToolCalls = assistantMessage.optJSONArray("tool_calls")

            // Append raw assistant message back to conversation array for OpenAI multi-turn tool loop
            messagesJson.put(assistantMessage)

            if (textDelta.isNotBlank()) {
                if (contentBuilder.isNotEmpty()) contentBuilder.append("\n\n")
                contentBuilder.append(textDelta.trim())
            }

            if (assistantToolCalls == null || assistantToolCalls.length() == 0) {
                val finalMsg = workingMsg.copy(
                    content = contentBuilder.toString().ifBlank { "(Completed via $usedModel)" },
                    toolCalls = toolCallsDone.toList(),
                    isStreaming = false,
                    modelId = usedModel,
                    tokenUsage = TokenUsage(
                        promptTokens = totalPromptTokens,
                        outputTokens = totalCompletionTokens,
                        totalTokens = totalPromptTokens + totalCompletionTokens,
                        durationMs = System.currentTimeMillis() - startedMs,
                        model = usedModel
                    )
                )
                onProgress(finalMsg)
                return@withContext ExecutionResult(true, finalMsg)
            }

            // Execute each requested tool call cleanly inside workspace / MCP layer
            for (i in 0 until assistantToolCalls.length()) {
                val callObj = assistantToolCalls.optJSONObject(i) ?: continue
                val callId = callObj.optString("id", "call_${UUID.randomUUID().toString().take(8)}")
                val fn = callObj.optJSONObject("function") ?: continue
                val fnName = fn.optString("name").trim()
                val fnArgs = fn.optString("arguments", "{}")

                val pendingTc = ToolCall(
                    id = callId,
                    name = fnName,
                    toolType = mapToolType(fnName),
                    command = formatToolSummary(fnName, fnArgs),
                    status = "RUNNING",
                    filePath = extractFilePathArg(fnArgs)
                )
                toolCallsDone.add(pendingTc)
                contentBuilder.append("\n<!-- tool_call:$callId -->\n")

                workingMsg = workingMsg.copy(
                    content = contentBuilder.toString(),
                    toolCalls = toolCallsDone.toList(),
                    modelId = usedModel
                )
                onProgress(workingMsg)

                val callSig = ai.antigem.myraa.AgentMemoryAndClickRules.formatToolSignature(fnName, fnArgs)
                val prevSig = lastToolSig
                duplicateStreak = ai.antigem.myraa.AgentMemoryAndClickRules.nextDuplicateStreak(prevSig, callSig, duplicateStreak)
                lastToolSig = callSig
                val toolOutput = if (ai.antigem.myraa.AgentMemoryAndClickRules.shouldBreakToolLoop(prevSig, callSig, duplicateStreak)) {
                    "ERROR: Repeated identical tool call '$fnName' $duplicateStreak times — stopped to prevent an infinite loop. Read fresh state or pick a different ref/action."
                } else {
                    executeSingleTool(context, workspacePath, fnName, fnArgs, mcpByFunc)
                }
                // Automatic lessons_learned: capture recovery note when a previously failing tool succeeds.
                if (toolOutput.startsWith("ERROR:")) {
                    recentToolFailures[fnName] = toolOutput.removePrefix("ERROR:").trim().take(120)
                } else {
                    val prevErr = recentToolFailures.remove(fnName)
                    if (!prevErr.isNullOrBlank()) {
                        ai.antigem.myraa.SkillSelfUpdateManager.recordLesson(
                            context = context,
                            toolName = fnName,
                            failedReason = prevErr,
                            recoveryHint = formatToolSummary(fnName, fnArgs)
                        )
                    }
                }
                val updatedTc = pendingTc.copy(
                    status = if (toolOutput.startsWith("ERROR:")) "FAILED" else "SUCCESS",
                    output = toolOutput.take(3200),
                    durationMs = System.currentTimeMillis() - startedMs
                )
                val idx = toolCallsDone.indexOfFirst { it.id == callId }
                if (idx >= 0) toolCallsDone[idx] = updatedTc

                workingMsg = workingMsg.copy(toolCalls = toolCallsDone.toList())
                onProgress(workingMsg)

                messagesJson.put(
                    JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", callId)
                        .put("content", toolOutput.take(6000))
                )
            }
        }

        val failedMsg = workingMsg.copy(
            content = contentBuilder.toString().ifBlank { "⚠️ $providerLabel fallback error: $lastError" },
            toolCalls = toolCallsDone.toList(),
            isStreaming = false,
            modelId = usedModel,
            tokenUsage = TokenUsage(
                promptTokens = totalPromptTokens,
                outputTokens = totalCompletionTokens,
                totalTokens = totalPromptTokens + totalCompletionTokens,
                durationMs = System.currentTimeMillis() - startedMs,
                model = usedModel
            )
        )
        onProgress(failedMsg)
        ExecutionResult(false, failedMsg, lastError)
    }

    private fun callChatCompletions(
        apiKey: String,
        modelId: String,
        messages: JSONArray,
        tools: JSONArray,
        endpointUrl: String = CHAT_URL,
        isOpenRouter: Boolean = true
    ): Triple<JSONObject?, JSONObject?, String?> {
        val body = JSONObject().apply {
            put("model", modelId)
            put("messages", messages)
            if (tools.length() > 0) {
                put("tools", tools)
                put("tool_choice", "auto")
            }
            put("temperature", 0.3)
        }
        val reqBuilder = Request.Builder()
            .url(endpointUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("X-Title", "CineCode-AI")
            .post(body.toString().toRequestBody(JSON_MEDIA))
        if (isOpenRouter) {
            reqBuilder.header("HTTP-Referer", "https://github.com/shriramnag/CineCode-AI")
        }
        val req = reqBuilder.build()

        return runCatching {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errDetail = runCatching {
                        JSONObject(raw).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { raw.take(240) }
                    return@use Triple<JSONObject?, JSONObject?, String?>(null, null, "HTTP ${resp.code}: $errDetail")
                }
                val root = JSONObject(raw)
                val choice = root.optJSONArray("choices")?.optJSONObject(0)
                    ?: return@use Triple<JSONObject?, JSONObject?, String?>(null, null, "Empty choices from $modelId")
                val usage = root.optJSONObject("usage")
                val actualModel = root.optString("model", modelId)
                Triple(choice, usage, actualModel)
            }
        }.getOrElse { e ->
            Triple(null, null, e.message ?: "OpenRouter request failed")
        }
    }

    private suspend fun executeSingleTool(
        context: Context,
        workspacePath: String,
        name: String,
        rawArgs: String,
        mcpByFunc: Map<String, UnifiedMcpPluginLayer.UnifiedMcpToolBinding>
    ): String {
        mcpByFunc[name]?.let { binding ->
            return UnifiedMcpPluginLayer.executeUnifiedToolCall(binding, rawArgs)
        }
        val args = runCatching { JSONObject(rawArgs.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val baseDir = resolveWorkspaceDir(context, workspacePath)

        return when (name) {
            "read_file" -> execReadFile(baseDir, args)
            "write_file" -> execWriteFile(baseDir, args)
            "edit_file" -> execEditFile(baseDir, args)
            "list_dir" -> execListDir(baseDir, args)
            "grep_search" -> execGrep(baseDir, args)
            "run_bash" -> execBash(context, baseDir, args)
            "android_read_screen_safe" -> ai.antigem.myraa.OnDemandScreenReader.readSanitizedScreenText(
                args.optInt("max_elements", 60).coerceIn(10, 150)
            )
            "colab_generate_voice" -> ai.antigem.myraa.ColabVoiceBridgeManager.generateVoiceOnDemand(
                context = context,
                rawScript = args.optString("script"),
                requestedTitle = args.optString("title"),
                speed = args.optDouble("speed", 1.0)
            )
            "remember_note" -> runCatching {
                ai.antigem.myraa.MyraaMemoryStore.init(context)
                ai.antigem.myraa.MyraaMemoryStore.handleToolActionJson(
                    context = context,
                    action = "remember",
                    category = args.optString("category", ai.antigem.myraa.MyraaMemoryStore.CAT_FACT),
                    key = args.optString("key"),
                    content = args.optString("content"),
                    importance = args.optInt("importance", 4).coerceIn(1, 5)
                ).toString()
            }.getOrElse { "ERROR: ${it.message}" }
            "recall_notes" -> runCatching {
                ai.antigem.myraa.MyraaMemoryStore.init(context)
                ai.antigem.myraa.MyraaMemoryStore.handleToolActionJson(
                    context = context,
                    action = "recall",
                    query = args.optString("query"),
                    limit = args.optInt("limit", 8).coerceIn(1, 20)
                ).toString()
            }.getOrElse { "ERROR: ${it.message}" }
            "save_skill" -> ai.antigem.myraa.SkillSelfUpdateManager.saveSkill(
                baseDir = baseDir,
                rawName = args.optString("name"),
                rawContent = args.optString("content"),
                description = args.optString("description")
            )
            "update_skill" -> ai.antigem.myraa.SkillSelfUpdateManager.updateSkill(
                baseDir = baseDir,
                rawName = args.optString("name"),
                rawContent = args.optString("content"),
                description = args.optString("description")
            )
            "load_skill" -> ai.antigem.myraa.SkillSelfUpdateManager.loadSkill(
                baseDir = baseDir,
                rawName = args.optString("name")
            )
            "record_lesson" -> ai.antigem.myraa.SkillSelfUpdateManager.recordLesson(
                context = context,
                toolName = args.optString("tool_name", "general"),
                failedReason = args.optString("failed_reason"),
                recoveryHint = args.optString("solution")
            )
            else -> "ERROR: Unknown tool '$name'"
        }
    }

    private fun resolveWorkspaceDir(context: Context, workspacePath: String): File {
        val clean = workspacePath.removePrefix("file://").trim()
        if (clean.isNotBlank()) {
            val f = File(clean)
            if (f.exists() && f.isDirectory) return f
        }
        val projects = LocalEnvironmentManager.getProjectsDir(context)
        if (!projects.exists()) projects.mkdirs()
        return projects
    }

    private fun resolveSafePath(baseDir: File, pathArg: String): File {
        val raw = pathArg.removePrefix("file://").trim()
        if (raw.isBlank() || raw == ".") return baseDir
        val f = File(raw)
        return if (f.isAbsolute) f else File(baseDir, raw)
    }

    private fun execReadFile(baseDir: File, args: JSONObject): String {
        val file = resolveSafePath(baseDir, args.optString("path"))
        if (!file.exists() || !file.isFile) return "ERROR: File not found: ${file.absolutePath}"
        val start = args.optInt("start_line", 1).coerceAtLeast(1)
        val end = args.optInt("end_line", start + 240).coerceAtLeast(start)
        val lines = runCatching { file.readLines() }.getOrElse { return "ERROR: ${it.message}" }
        val slice = lines.subList((start - 1).coerceAtMost(lines.size), end.coerceAtMost(lines.size))
        return slice.mapIndexed { idx, line -> "${start + idx}: $line" }.joinToString("\n").take(6000)
    }

    private fun execWriteFile(baseDir: File, args: JSONObject): String {
        val file = resolveSafePath(baseDir, args.optString("path"))
        val content = args.optString("content")
        return runCatching {
            file.parentFile?.mkdirs()
            file.writeText(content)
            "Wrote ${content.length} chars to ${file.absolutePath}"
        }.getOrElse { "ERROR: ${it.message}" }
    }

    private fun execEditFile(baseDir: File, args: JSONObject): String {
        val file = resolveSafePath(baseDir, args.optString("path"))
        if (!file.exists() || !file.isFile) return "ERROR: File not found: ${file.absolutePath}"
        val oldText = args.optString("old_text")
        val newText = args.optString("new_text")
        if (oldText.isEmpty()) return "ERROR: old_text must not be empty"
        val current = runCatching { file.readText() }.getOrElse { return "ERROR: ${it.message}" }
        if (!current.contains(oldText)) return "ERROR: Target text not found in ${file.name}"
        file.writeText(current.replaceFirst(oldText, newText))
        return "Edited ${file.absolutePath} successfully."
    }

    private fun execListDir(baseDir: File, args: JSONObject): String {
        val dir = resolveSafePath(baseDir, args.optString("path", "."))
        if (!dir.exists() || !dir.isDirectory) return "ERROR: Not a directory: ${dir.absolutePath}"
        val children = dir.listFiles().orEmpty()
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            .take(80)
        return children.joinToString("\n") { if (it.isDirectory) "[DIR] ${it.name}/" else "${it.name} (${it.length()}B)" }
            .ifBlank { "(empty directory)" }
    }

    private fun execGrep(baseDir: File, args: JSONObject): String {
        val pattern = args.optString("pattern").trim()
        if (pattern.isBlank()) return "ERROR: pattern is required"
        val root = resolveSafePath(baseDir, args.optString("path", "."))
        val hits = ArrayList<String>()
        val maxHits = 40
        fun walk(f: File) {
            if (hits.size >= maxHits) return
            if (f.name == ".git" || f.name == "build" || f.name == ".gradle") return
            if (f.isDirectory) {
                f.listFiles()?.forEach(::walk)
            } else if (f.isFile && f.length() < 512_000L) {
                runCatching {
                    f.useLines { seq ->
                        seq.forEachIndexed { idx, line ->
                            if (hits.size < maxHits && line.contains(pattern, ignoreCase = true)) {
                                hits.add("${f.name}:${idx + 1}: ${line.trim().take(160)}")
                            }
                        }
                    }
                }
            }
        }
        walk(root)
        return if (hits.isEmpty()) "No matches for '$pattern'." else hits.joinToString("\n")
    }

    private fun execBash(context: Context, baseDir: File, args: JSONObject): String {
        val cmd = args.optString("command").trim()
        if (cmd.isBlank()) return "ERROR: command cannot be blank"
        val binDir = LocalEnvironmentManager.getBinDir(context)
        val termuxSh = listOf("bash", "sh", "dash").map { File(binDir, it) }.firstOrNull { it.exists() && it.canExecute() }
        val shell = termuxSh?.absolutePath ?: "/system/bin/sh"

        return runCatching {
            val pb = ProcessBuilder(shell, "-c", cmd).directory(baseDir).redirectErrorStream(true)
            pb.environment()["HOME"] = LocalEnvironmentManager.getHomeDir(context).absolutePath
            pb.environment()["TMPDIR"] = LocalEnvironmentManager.getTmpDir(context).absolutePath
            val pathPrefix = "${binDir.absolutePath}:${pb.environment()["PATH"] ?: "/system/bin"}"
            pb.environment()["PATH"] = pathPrefix
            val proc = pb.start()
            val finished = proc.waitFor(25, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@runCatching "ERROR: Command timed out after 25s"
            }
            val output = proc.inputStream.bufferedReader().readText().take(3500)
            "exit=${proc.exitValue()}\n$output".trim()
        }.getOrElse { "ERROR: ${it.message}" }
    }

    private fun buildAllToolsSchema(mcpBindings: List<UnifiedMcpPluginLayer.UnifiedMcpToolBinding>): JSONArray {
        val arr = JSONArray()
        fun tool(name: String, desc: String, required: List<String>, vararg props: Pair<String, JSONObject>) {
            arr.put(
                JSONObject().apply {
                    put("type", "function")
                    put("function", JSONObject().apply {
                        put("name", name)
                        put("description", desc)
                        put("parameters", JSONObject().apply {
                            put("type", "object")
                            put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
                            if (required.isNotEmpty()) put("required", JSONArray(required))
                        })
                    })
                }
            )
        }
        fun prop(type: String, desc: String) = JSONObject().put("type", type).put("description", desc)

        tool("read_file", "Read lines of a file in the project workspace.", listOf("path"),
            "path" to prop("string", "Relative or absolute path"),
            "start_line" to prop("integer", "Optional 1-based start line"),
            "end_line" to prop("integer", "Optional end line"))
        tool("write_file", "Create or overwrite a file in the workspace.", listOf("path", "content"),
            "path" to prop("string", "File path"),
            "content" to prop("string", "Full file contents"))
        tool("edit_file", "Replace an exact substring inside a workspace file.", listOf("path", "old_text", "new_text"),
            "path" to prop("string", "File path"),
            "old_text" to prop("string", "Exact existing text"),
            "new_text" to prop("string", "Replacement text"))
        tool("list_dir", "List files and folders inside a directory.", emptyList(),
            "path" to prop("string", "Directory path (default '.')"))
        tool("grep_search", "Search text pattern inside workspace files.", listOf("pattern"),
            "pattern" to prop("string", "Search query"),
            "path" to prop("string", "Subpath (default '.')"))
        tool("run_bash", "Execute a shell command in the workspace.", listOf("command"),
            "command" to prop("string", "Shell command"))
        tool("android_read_screen_safe",
            "On-demand redacted snapshot of the visible foreground screen with password/PIN/OTP fields stripped (respects Private Space, zero live streaming).",
            emptyList(),
            "max_elements" to prop("integer", "Maximum visible elements to include (default 60, range 10-150)"))
        tool("colab_generate_voice",
            "Send a cleaned Hindi script (timestamps/markdown stripped, numbers converted to Hindi words) to the user's Google Colab CineVoice-AI T4 GPU bridge when enabled in Settings → Colab Voice Bridge. Always reminds user to shut down Colab T4 GPU and toggle OFF afterwards.",
            listOf("script"),
            "script" to prop("string", "Script text to synthesize in natural Hindi voice"),
            "title" to prop("string", "Optional output filename/title (defaults to script heading or configured voice profile)"),
            "speed" to prop("number", "Optional speaking speed 0.5-1.5 (default 1.0)"))
        tool("remember_note",
            "Save a persistent user preference, rule, or project fact into local MyraaMemoryStore so Antigravity, OpenRouter, FreeAI, and MYRAA remember it across chats.",
            listOf("key", "content"),
            "key" to prop("string", "Short unique key (e.g. 'video_format')"),
            "content" to prop("string", "Concise fact or preference to remember"),
            "category" to prop("string", "Optional category: PREFERENCE, PROJECT_RULE, FACT, or CONTENT"),
            "importance" to prop("integer", "Priority 1-5 (default 4)"))
        tool("recall_notes",
            "Search saved persistent user preferences, rules, and facts from local MyraaMemoryStore.",
            emptyList(),
            "query" to prop("string", "Optional search query (leave blank for top important memories)"),
            "limit" to prop("integer", "Maximum items to return (default 8, max 20)"))
        tool("save_skill",
            "Create a new skill file at skills/<name>/SKILL.md from rules taught in chat (refuses overwrite; use update_skill for existing skills).",
            listOf("name", "content"),
            "name" to prop("string", "Short skill name/slug (e.g. 'my-hindi-style')"),
            "content" to prop("string", "Markdown rules for this skill"),
            "description" to prop("string", "Optional one-line summary"))
        tool("update_skill",
            "Update an existing skills/<name>/SKILL.md after automatically saving a SKILL.md.bak rollback backup copy.",
            listOf("name", "content"),
            "name" to prop("string", "Existing skill name/slug"),
            "content" to prop("string", "Updated markdown rules"),
            "description" to prop("string", "Optional one-line summary"))
        tool("load_skill",
            "Lazy-load ONLY the needed skills/<name>/SKILL.md on demand (or pass blank name to list available skills) to save RAM and context tokens.",
            emptyList(),
            "name" to prop("string", "Skill name to load, or blank to list skills"))
        tool("record_lesson",
            "Save a concise lessons_learned note in MyraaMemoryStore after resolving a tool or browser click error.",
            listOf("tool_name", "failed_reason", "solution"),
            "tool_name" to prop("string", "Tool or area name (e.g. browser_computer)"),
            "failed_reason" to prop("string", "What failed"),
            "solution" to prop("string", "How it was fixed"))

        val mcpDecls = UnifiedMcpPluginLayer.toOpenAiToolDeclarations(mcpBindings)
        for (i in 0 until mcpDecls.length()) {
            arr.put(mcpDecls.getJSONObject(i))
        }
        return arr
    }

    private fun mapToolType(name: String): ToolType = when {
        name.startsWith("mcp__") -> ToolType.MCP
        name == "read_file" -> ToolType.VIEW_FILE
        name == "edit_file" || name == "write_file" -> ToolType.EDIT_FILE
        name == "list_dir" -> ToolType.LIST_DIR
        name == "grep_search" -> ToolType.GREP_SEARCH
        name == "run_bash" -> ToolType.BASH
        else -> ToolType.UNKNOWN
    }

    private fun formatToolSummary(name: String, argsJson: String): String {
        val obj = runCatching { JSONObject(argsJson) }.getOrNull() ?: return name
        return when (name) {
            "read_file", "write_file", "edit_file", "list_dir" -> obj.optString("path", name)
            "grep_search" -> obj.optString("pattern", name)
            "run_bash" -> obj.optString("command", name)
            "android_read_screen_safe" -> "read screen (safe)"
            "colab_generate_voice" -> obj.optString("title").ifBlank { "Colab voice" }
            "remember_note" -> obj.optString("key", "remember")
            "recall_notes" -> obj.optString("query").ifBlank { "recall notes" }
            "save_skill", "update_skill", "load_skill" -> obj.optString("name", name)
            "record_lesson" -> obj.optString("tool_name", "lesson")
            else -> "$name(${argsJson.take(60)})"
        }
    }

    private fun extractFilePathArg(argsJson: String): String? =
        runCatching { JSONObject(argsJson).optString("path").takeIf { it.isNotBlank() } }.getOrNull()
}
