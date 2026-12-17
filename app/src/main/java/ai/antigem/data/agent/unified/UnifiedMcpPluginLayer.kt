package ai.antigem.data.agent.unified

import android.content.Context
import android.util.Log
import ai.antigem.data.agent.opencode.OpenCodeBridgeClient
import ai.antigem.data.daemon.IdeApiClient
import ai.antigem.data.remote.LocalServerAuth
import ai.antigem.data.remote.McpDeviceId
import ai.antigem.data.remote.dto.AvailableCascadePluginDto
import ai.antigem.domain.model.McpServerSpec
import ai.antigem.domain.model.McpServerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray as KxJsonArray
import kotlinx.serialization.json.JsonObject as KxJsonObject
import kotlinx.serialization.json.JsonPrimitive as KxJsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Unified Chat Update #2: Unified MCP & Plugin Layer.
 *
 * Bridges all configured MCP servers (`mcp_config.json`, built-in `AndroidLocalBridgeServer`
 * endpoints, and installed CineCode/AGY plugins) through one common layer so switching between
 * Google Antigravity, OpenRouter, and OpenCode keeps every tool & plugin active automatically.
 */
object UnifiedMcpPluginLayer {
    private const val TAG = "UnifiedMcpPluginLayer"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val rpcId = AtomicInteger(100)

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    data class UnifiedMcpToolBinding(
        val functionName: String,
        val serverName: String,
        val toolName: String,
        val serverUrl: String,
        val headers: Map<String, String>,
        val description: String,
        val parametersSchema: JSONObject
    )

    private val syncMutex = Mutex()
    @Volatile
    private var cachedTools: List<UnifiedMcpToolBinding> = emptyList()
    @Volatile
    private var cachedAtMs: Long = 0L

    /** Parses `mcp_config.json` into unified specs using pure Kotlin JSON (JVM-test & runtime safe). */
    fun parseMcpSpecs(rawConfigJson: String?): List<McpServerSpec> {
        if (rawConfigJson.isNullOrBlank()) return emptyList()
        val root = runCatching { Json.parseToJsonElement(rawConfigJson) as? KxJsonObject }.getOrNull() ?: return emptyList()
        val serversObj = root["mcpServers"] as? KxJsonObject ?: return emptyList()
        val specs = ArrayList<McpServerSpec>()
        for ((name, valueEl) in serversObj) {
            val entry = valueEl as? KxJsonObject ?: continue
            val disabled = (entry["disabled"] as? KxJsonPrimitive)?.booleanOrNull ?: false
            val serverUrl = ((entry["serverUrl"] as? KxJsonPrimitive)?.contentOrNull
                ?: (entry["url"] as? KxJsonPrimitive)?.contentOrNull).orEmpty().trim()
            val command = (entry["command"] as? KxJsonPrimitive)?.contentOrNull.orEmpty().trim()
            val args = (entry["args"] as? KxJsonArray)
                ?.mapNotNull { (it as? KxJsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
                .orEmpty()
            val env = LinkedHashMap<String, String>()
            (entry["env"] as? KxJsonObject)?.forEach { (k, v) ->
                (v as? KxJsonPrimitive)?.contentOrNull?.let { env[k] = it }
            }
            val headers = LinkedHashMap<String, String>()
            (entry["headers"] as? KxJsonObject)?.forEach { (k, v) ->
                (v as? KxJsonPrimitive)?.contentOrNull?.let { headers[k] = it }
            }
            specs.add(
                McpServerSpec(
                    serverName = name,
                    command = command,
                    args = args,
                    env = env,
                    serverUrl = serverUrl,
                    headers = headers,
                    disabled = disabled
                )
            )
        }
        return specs
    }

    /** Discovers all enabled HTTP/JSON-RPC MCP tools across AGY's unified config + cached live states. */
    suspend fun discoverUnifiedTools(
        context: Context,
        liveMcpStates: List<McpServerState> = emptyList(),
        forceRefresh: Boolean = false
    ): List<UnifiedMcpToolBinding> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedTools.isNotEmpty() && (now - cachedAtMs) < 30_000L) {
            return@withContext cachedTools
        }

        val rawConfig = runCatching { IdeApiClient.getMcpConfig() }.getOrNull()
        val parsedSpecs = parseMcpSpecs(rawConfig)
        val mergedByName = LinkedHashMap<String, McpServerSpec>()
        for (spec in parsedSpecs) {
            if (!spec.disabled) mergedByName[spec.serverName] = spec
        }
        for (state in liveMcpStates) {
            val spec = state.spec ?: continue
            if (state.isEnabled && !spec.disabled && state.serverNameOrName() !in mergedByName) {
                mergedByName[state.serverNameOrName()] = spec
            } else if (!state.isEnabled) {
                mergedByName.remove(state.serverNameOrName())
            }
        }

        // Convert live already-listed tools AND probe remote HTTP MCP endpoints for any missing schemas.
        val deviceAuth = runCatching { LocalServerAuth.key(context) }.getOrDefault("")
        val deviceId = runCatching { McpDeviceId }.let {
            context.applicationContext.getSharedPreferences("mcp_device_id", Context.MODE_PRIVATE)
                .getString("device_id", "").orEmpty()
        }

        val remoteSpecs = mergedByName.values.filter { it.serverUrl.startsWith("http") }
        val discovered = coroutineScope {
            remoteSpecs.map { spec ->
                async {
                    val hdrs = buildResolvedHeaders(spec.serverUrl, spec.headers, deviceAuth, deviceId)
                    fetchToolsListJsonRpc(spec.serverName, spec.serverUrl, hdrs)
                }
            }.awaitAll().flatten()
        }

        val finalList = discovered.distinctBy { it.functionName }
        cachedTools = finalList
        cachedAtMs = System.currentTimeMillis()
        finalList
    }

    /** Executes an MCP tool directly via JSON-RPC 2.0 `tools/call` for OpenRouter tool-calling loops. */
    suspend fun executeUnifiedToolCall(
        binding: UnifiedMcpToolBinding,
        argumentsJson: String
    ): String = withContext(Dispatchers.IO) {
        val argsObj = runCatching { JSONObject(argumentsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", rpcId.incrementAndGet())
            put("method", "tools/call")
            put(
                "params",
                JSONObject()
                    .put("name", binding.toolName)
                    .put("arguments", argsObj)
            )
        }
        val reqBuilder = Request.Builder()
            .url(binding.serverUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
        binding.headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }
        runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@use "MCP ${binding.serverName}/${binding.toolName} HTTP ${resp.code}: ${raw.take(400)}"
                }
                val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@use raw.take(3000)
                root.optJSONObject("error")?.let { err ->
                    return@use "MCP Error: ${err.optString("message", err.toString())}"
                }
                val content = root.optJSONObject("result")?.optJSONArray("content")
                if (content != null && content.length() > 0) {
                    buildString {
                        for (i in 0 until content.length()) {
                            val item = content.optJSONObject(i) ?: continue
                            val txt = item.optString("text")
                            if (txt.isNotBlank()) appendLine(txt)
                        }
                    }.trim().ifBlank { raw.take(3000) }
                } else {
                    root.optJSONObject("result")?.toString()?.take(3000) ?: raw.take(3000)
                }
            }
        }.getOrElse { e ->
            "MCP call error (${binding.serverName}/${binding.toolName}): ${e.message}"
        }
    }

    /**
     * Automatically synchronizes enabled common MCP servers into OpenCode whenever switching
     * or falling back to OpenCode so the user never has to manually reconnect MCPs or plugins.
     */
    suspend fun syncCommonMcpToOpenCode(
        context: Context,
        openCodeClient: OpenCodeBridgeClient,
        liveAgyServers: List<McpServerState> = emptyList()
    ): Int = syncMutex.withLock {
        val rawConfig = runCatching { IdeApiClient.getMcpConfig() }.getOrNull()
        val parsedSpecs = parseMcpSpecs(rawConfig)
        val mergedSpecs = LinkedHashMap<String, McpServerSpec>()
        for (spec in parsedSpecs) mergedSpecs[spec.serverName] = spec
        for (st in liveAgyServers) {
            st.spec?.let { mergedSpecs[st.name] = it.copy(disabled = !st.isEnabled) }
        }
        if (mergedSpecs.isEmpty()) return@withLock 0

        val existingOpenCode = openCodeClient.mcpList(timeoutMs = 5_000L).getOrNull().orEmpty()
        val existingByName = existingOpenCode.associateBy { it.name }
        val deviceAuth = runCatching { LocalServerAuth.key(context) }.getOrDefault("")

        var syncedCount = 0
        for ((name, spec) in mergedSpecs) {
            if (spec.disabled) {
                val cur = existingByName[name]
                if (cur != null && cur.status != "disabled") {
                    openCodeClient.setMcpEnabled(name, enabled = false)
                }
                continue
            }
            val alreadyPresent = name in existingByName
            if (!alreadyPresent) {
                if (spec.serverUrl.startsWith("http")) {
                    val hdrs = buildResolvedHeaders(spec.serverUrl, spec.headers, deviceAuth, "")
                    if (openCodeClient.addRemoteMcp(name, spec.serverUrl, hdrs).isSuccess) {
                        syncedCount++
                    }
                } else if (spec.command.isNotBlank()) {
                    val cmd = listOf(spec.command) + spec.args
                    if (openCodeClient.addLocalMcp(name, cmd, spec.env).isSuccess) {
                        syncedCount++
                    }
                }
            } else if (existingByName[name]?.status == "disabled") {
                openCodeClient.setMcpEnabled(name, enabled = true)
                syncedCount++
            }
        }
        if (syncedCount > 0) {
            Log.i(TAG, "Synchronized $syncedCount MCP server(s) to OpenCode unified layer.")
        }
        syncedCount
    }

    /** Formats OpenAI/OpenRouter tool declarations for all discovered unified MCP tools (bounded cleanly). */
    fun toOpenAiToolDeclarations(bindings: List<UnifiedMcpToolBinding>, maxTools: Int = 24): JSONArray {
        val arr = JSONArray()
        for (b in bindings.take(maxTools)) {
            arr.put(
                JSONObject().apply {
                    put("type", "function")
                    put(
                        "function",
                        JSONObject().apply {
                            put("name", b.functionName)
                            put("description", "[MCP:${b.serverName}] ${b.description}".take(240))
                            put("parameters", b.parametersSchema)
                        }
                    )
                }
            )
        }
        return arr
    }

    fun sanitizeToolIdentifier(server: String, tool: String): String {
        val s = server.replace(Regex("[^A-Za-z0-9_]"), "_").take(22)
        val t = tool.replace(Regex("[^A-Za-z0-9_]"), "_").take(36)
        return "mcp__${s}__${t}"
    }

    private fun fetchToolsListJsonRpc(
        serverName: String,
        serverUrl: String,
        headers: Map<String, String>
    ): List<UnifiedMcpToolBinding> {
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", rpcId.incrementAndGet())
            put("method", "tools/list")
            put("params", JSONObject())
        }
        val reqBuilder = Request.Builder()
            .url(serverUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = resp.body?.string().orEmpty()
                val toolsArr = JSONObject(raw).optJSONObject("result")?.optJSONArray("tools")
                    ?: return@use emptyList()
                val list = ArrayList<UnifiedMcpToolBinding>()
                for (i in 0 until toolsArr.length()) {
                    val t = toolsArr.optJSONObject(i) ?: continue
                    val tName = t.optString("name").trim()
                    if (tName.isBlank()) continue
                    val schema = t.optJSONObject("inputSchema") ?: JSONObject().put("type", "object").put("properties", JSONObject())
                    list.add(
                        UnifiedMcpToolBinding(
                            functionName = sanitizeToolIdentifier(serverName, tName),
                            serverName = serverName,
                            toolName = tName,
                            serverUrl = serverUrl,
                            headers = headers,
                            description = t.optString("description", tName),
                            parametersSchema = schema
                        )
                    )
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun buildResolvedHeaders(
        serverUrl: String,
        baseHeaders: Map<String, String>,
        deviceAuth: String,
        deviceId: String
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>(baseHeaders)
        if (McpDeviceId.isAppEndpoint(serverUrl)) {
            if (deviceAuth.isNotBlank() && out.keys.none { it.equals("Authorization", ignoreCase = true) }) {
                out["Authorization"] = "Bearer $deviceAuth"
            }
            if (deviceId.isNotBlank() && out.keys.none { McpDeviceId.isHeader(it) }) {
                out[McpDeviceId.HEADER] = deviceId
            }
        }
        return out
    }

    private fun McpServerState.serverNameOrName(): String =
        spec?.serverName?.takeIf { it.isNotBlank() } ?: name
}
