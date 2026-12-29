package ai.antigem.myraa

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Module 2: Zero-Downtime Multi-API Auto-Fallback (`ApiFallbackManager`).
 *
 * Maintains an encrypted pool of free Gemini API keys + free model fallbacks + optional
 * free OpenAI-compatible endpoints (e.g., Groq, OpenRouter `:free`).
 * Automatically rotates past HTTP 429 rate limits, quota errors, or timeouts without
 * exposing transient API errors to the user.
 */
object MyraaApiFallbackManager {
    const val PROVIDER_GEMINI = "GEMINI"
    const val PROVIDER_OPENAI_COMPAT = "OPENAI_COMPAT"

    private const val KEY_ALIAS = "cinecode_myraa_fallback_aes_v1"
    private const val PREFS_NAME = "cinecode_myraa_api_pool_secure"
    private const val PREF_SLOTS_ENC = "pool_slots_v1_enc"

    private const val COOLDOWN_RATE_LIMIT_MS = 65_000L
    private const val COOLDOWN_TIMEOUT_MS = 25_000L
    private const val COOLDOWN_AUTH_MS = 600_000L

    private val GEMINI_MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash"
    )

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val sseClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    data class ApiSlot(
        val id: String,
        val label: String,
        val provider: String,
        val apiKey: String,
        val endpointUrl: String,
        val model: String
    ) {
        fun maskedKey(): String =
            if (apiKey.length < 8) "••••" else "${apiKey.take(4)}••••${apiKey.takeLast(3)}"
    }

    enum class FailureKind { NONE, RATE_LIMIT_OR_QUOTA, TIMEOUT_OR_NETWORK, AUTH_OR_INVALID, OTHER_SERVER }

    data class GeminiCallResult(
        val ok: Boolean,
        val responseJson: JSONObject? = null,
        val usedSlotLabel: String = "",
        val errorSummary: String = ""
    )

    data class SseOpenResult(
        val ok: Boolean,
        val response: Response? = null,
        val slot: ApiSlot? = null,
        val errorSummary: String = ""
    )

    private val cooldownUntilMs = ConcurrentHashMap<String, Long>()

    private val _activeProviderLabel = MutableStateFlow("Primary Gemini")
    val activeProviderLabel: StateFlow<String> = _activeProviderLabel.asStateFlow()

    private val _poolSize = MutableStateFlow(0)
    val poolSize: StateFlow<Int> = _poolSize.asStateFlow()

    /** Adds an extra free Gemini API key encrypted at rest inside AndroidKeyStore. */
    fun addBackupGeminiKey(context: Context, apiKey: String, label: String = "Backup Gemini"): Boolean {
        val cleanKey = apiKey.trim()
        if (cleanKey.length < 16) return false
        val slots = loadCustomSlots(context).toMutableList()
        if (slots.any { it.provider == PROVIDER_GEMINI && it.apiKey == cleanKey }) return true
        val id = "gem_${System.currentTimeMillis() % 100000}"
        slots.add(
            ApiSlot(
                id = id,
                label = label.trim().ifBlank { "Backup Gemini ${slots.size + 1}" },
                provider = PROVIDER_GEMINI,
                apiKey = cleanKey,
                endpointUrl = "https://generativelanguage.googleapis.com/v1beta/models",
                model = "gemini-2.5-flash"
            )
        )
        saveCustomSlots(context, slots)
        refreshPoolCount(context)
        return true
    }

    /** Registers a free OpenAI-compatible endpoint (e.g. Groq / OpenRouter `:free`) in the failover pool. */
    fun addOpenAiCompatEndpoint(
        context: Context,
        label: String,
        endpointUrl: String,
        apiKey: String,
        model: String,
        fixedId: String = ""
    ): Boolean {
        val cleanUrl = endpointUrl.trim()
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim()
        if (!cleanUrl.startsWith("https://") || cleanKey.length < 8 || cleanModel.isBlank()) return false
        val slots = loadCustomSlots(context).toMutableList()
        val id = fixedId.trim().ifBlank { "oa_${System.currentTimeMillis() % 100000}" }
        if (fixedId.isNotBlank()) slots.removeAll { it.id == id }
        slots.add(
            ApiSlot(
                id = id,
                label = label.trim().ifBlank { cleanModel },
                provider = PROVIDER_OPENAI_COMPAT,
                apiKey = cleanKey,
                endpointUrl = cleanUrl,
                model = cleanModel
            )
        )
        saveCustomSlots(context, slots)
        refreshPoolCount(context)
        return true
    }

    fun removeSlot(context: Context, id: String): Boolean {
        val slots = loadCustomSlots(context).filterNot { it.id == id }
        saveCustomSlots(context, slots)
        refreshPoolCount(context)
        return true
    }

    fun clearBackupSlots(context: Context) {
        saveCustomSlots(context, emptyList())
        cooldownUntilMs.clear()
        refreshPoolCount(context)
    }

    fun refreshPoolCount(context: Context): Int {
        val count = buildOrderedPool(context).size
        _poolSize.value = count
        return count
    }

    fun listPoolSlotsMasked(context: Context): JSONArray {
        val now = System.currentTimeMillis()
        val arr = JSONArray()
        for (slot in buildOrderedPool(context)) {
            val coolingMs = ((cooldownUntilMs[slotKey(slot)] ?: 0L) - now).coerceAtLeast(0L)
            arr.put(
                JSONObject()
                    .put("id", slot.id)
                    .put("label", slot.label)
                    .put("provider", slot.provider)
                    .put("model", slot.model)
                    .put("maskedKey", slot.maskedKey())
                    .put("cooldownSec", coolingMs / 1000L)
            )
        }
        return arr
    }

    /** Picks a healthy Gemini API key (primary if healthy, else first non-cooling backup Gemini key). */
    fun resolveHealthyGeminiKey(context: Context): String {
        val now = System.currentTimeMillis()
        val geminiSlots = buildOrderedPool(context).filter { it.provider == PROVIDER_GEMINI }
        val healthy = selectHealthyCandidates(geminiSlots, cooldownUntilMs, now).firstOrNull()
        return healthy?.apiKey ?: geminiSlots.firstOrNull()?.apiKey.orEmpty()
    }

    /** Builds full candidate pool: primary Gemini models + backup Gemini keys + OpenAI-compatible slots (respecting ON/OFF toggles without deleting keys). */
    fun buildOrderedPool(context: Context): List<ApiSlot> {
        val pool = ArrayList<ApiSlot>()
        val toggleMap = runCatching { ProviderToggleManager.snapshot(context) }.getOrDefault(emptyMap())
        val geminiOn = ProviderToggleRules.isEnabledInMap(ProviderToggleRules.ID_GEMINI_POOL, toggleMap)
        if (geminiOn) {
            val primaryKey = runCatching { MyraaNativeBridge.readSavedGeminiKey(context) }.getOrDefault("").trim()
            if (primaryKey.isNotEmpty()) {
                GEMINI_MODELS.forEachIndexed { idx, model ->
                    pool.add(
                        ApiSlot(
                            id = "primary_$idx",
                            label = if (idx == 0) "Primary ($model)" else "Primary Fallback ($model)",
                            provider = PROVIDER_GEMINI,
                            apiKey = primaryKey,
                            endpointUrl = "https://generativelanguage.googleapis.com/v1beta/models",
                            model = model
                        )
                    )
                }
            }
        }
        for (custom in loadCustomSlots(context)) {
            if (ProviderToggleRules.shouldSkipMyraaPoolSlot(
                    slotId = custom.id,
                    provider = custom.provider,
                    endpointUrl = custom.endpointUrl,
                    freeAiSlotId = FreeAiApiRules.SLOT_ID,
                    geminiProvider = PROVIDER_GEMINI,
                    enabledMap = toggleMap
                )
            ) {
                continue
            }
            if (custom.provider == PROVIDER_GEMINI) {
                GEMINI_MODELS.forEachIndexed { idx, model ->
                    pool.add(
                        custom.copy(
                            id = "${custom.id}_$idx",
                            label = "${custom.label} ($model)",
                            model = model
                        )
                    )
                }
            } else {
                pool.add(custom)
            }
        }
        return pool
    }

    suspend fun callGenerateContent(
        context: Context,
        geminiPayload: JSONObject
    ): GeminiCallResult = withContext(Dispatchers.IO) {
        val pool = buildOrderedPool(context)
        _poolSize.value = pool.size
        if (pool.isEmpty()) {
            return@withContext GeminiCallResult(ok = false, errorSummary = "No API key configured.")
        }

        val now = System.currentTimeMillis()
        val ordered = selectHealthyCandidates(pool, cooldownUntilMs, now)
        var lastErr = ""

        for (slot in ordered) {
            val res = executeSingleSlot(slot, geminiPayload)
            if (res.ok && res.responseJson != null) {
                cooldownUntilMs.remove(slotKey(slot))
                _activeProviderLabel.value = slot.label
                val trackedId = when {
                    slot.id == FreeAiApiRules.SLOT_ID -> ProviderToggleRules.ID_FREEAI
                    slot.endpointUrl.contains("openrouter.ai", ignoreCase = true) -> ProviderToggleRules.ID_OPENROUTER
                    else -> ProviderToggleRules.ID_GEMINI_POOL
                }
                ProviderToggleManager.recordActiveProvider(trackedId, slot.model)
                return@withContext res
            }
            lastErr = res.errorSummary
        }
        GeminiCallResult(ok = false, errorSummary = lastErr.ifBlank { "All API endpoints exhausted." })
    }

    /**
     * Opens a Gemini SSE stream cleanly across healthy Gemini slots, seamlessly failing over past
     * HTTP 429, quota errors, or connect timeouts before yielding an active streaming Response.
     */
    suspend fun openGeminiSseStream(
        context: Context,
        geminiPayload: JSONObject
    ): SseOpenResult = withContext(Dispatchers.IO) {
        val geminiPool = buildOrderedPool(context).filter { it.provider == PROVIDER_GEMINI }
        if (geminiPool.isEmpty()) {
            return@withContext SseOpenResult(ok = false, errorSummary = "No Gemini key configured.")
        }
        val ordered = selectHealthyCandidates(geminiPool, cooldownUntilMs, System.currentTimeMillis())
        var lastErr = ""

        for (slot in ordered) {
            val req = Request.Builder()
                .url("${slot.endpointUrl}/${slot.model}:streamGenerateContent?alt=sse")
                .header("x-goog-api-key", slot.apiKey)
                .header("Accept", "text/event-stream")
                .post(geminiPayload.toString().toRequestBody(JSON_MEDIA))
                .build()
            try {
                val resp = sseClient.newCall(req).execute()
                if (resp.isSuccessful && resp.body != null) {
                    cooldownUntilMs.remove(slotKey(slot))
                    _activeProviderLabel.value = "${slot.label} SSE"
                    ProviderToggleManager.recordActiveProvider(ProviderToggleRules.ID_GEMINI_POOL, slot.model)
                    return@withContext SseOpenResult(ok = true, response = resp, slot = slot)
                }
                val errBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                val code = resp.code
                resp.close()
                val failure = classifyHttpFailure(code, errBody)
                markCooldown(slot, failure, System.currentTimeMillis())
                lastErr = "HTTP $code (${slot.label})"
            } catch (t: IOException) {
                val kind = if (t is SocketTimeoutException) FailureKind.TIMEOUT_OR_NETWORK else FailureKind.TIMEOUT_OR_NETWORK
                markCooldown(slot, kind, System.currentTimeMillis())
                lastErr = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            }
        }
        SseOpenResult(ok = false, errorSummary = lastErr.ifBlank { "SSE fallback pool exhausted." })
    }

    private fun executeSingleSlot(slot: ApiSlot, geminiPayload: JSONObject): GeminiCallResult {
        return when (slot.provider) {
            PROVIDER_GEMINI -> executeGeminiRestSlot(slot, geminiPayload)
            PROVIDER_OPENAI_COMPAT -> executeOpenAiCompatSlot(slot, geminiPayload)
            else -> GeminiCallResult(ok = false, errorSummary = "Unknown provider ${slot.provider}")
        }
    }

    private fun executeGeminiRestSlot(slot: ApiSlot, payload: JSONObject): GeminiCallResult {
        val req = Request.Builder()
            .url("${slot.endpointUrl}/${slot.model}:generateContent")
            .header("x-goog-api-key", slot.apiKey)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful && raw.isNotBlank()) {
                    val json = JSONObject(raw)
                    return GeminiCallResult(ok = true, responseJson = json, usedSlotLabel = slot.label)
                }
                val kind = classifyHttpFailure(resp.code, raw)
                markCooldown(slot, kind, System.currentTimeMillis())
                GeminiCallResult(ok = false, errorSummary = "HTTP ${resp.code} on ${slot.label}")
            }
        } catch (e: Exception) {
            markCooldown(slot, FailureKind.TIMEOUT_OR_NETWORK, System.currentTimeMillis())
            GeminiCallResult(ok = false, errorSummary = e.message ?: "Network timeout")
        }
    }

    private fun executeOpenAiCompatSlot(slot: ApiSlot, geminiPayload: JSONObject): GeminiCallResult {
        val openAiBody = convertGeminiPayloadToOpenAiRequest(slot.model, geminiPayload)
        val req = Request.Builder()
            .url(slot.endpointUrl)
            .header("Authorization", "Bearer ${slot.apiKey}")
            .header("Content-Type", "application/json")
            .post(openAiBody.toString().toRequestBody(JSON_MEDIA))
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful && raw.isNotBlank()) {
                    val wrapped = convertOpenAiResponseToGeminiJson(JSONObject(raw))
                    return GeminiCallResult(ok = true, responseJson = wrapped, usedSlotLabel = slot.label)
                }
                val kind = classifyHttpFailure(resp.code, raw)
                markCooldown(slot, kind, System.currentTimeMillis())
                GeminiCallResult(ok = false, errorSummary = "HTTP ${resp.code} on ${slot.label}")
            }
        } catch (e: Exception) {
            markCooldown(slot, FailureKind.TIMEOUT_OR_NETWORK, System.currentTimeMillis())
            GeminiCallResult(ok = false, errorSummary = e.message ?: "Timeout")
        }
    }

    // ---- Pure JVM-testable pool selection & protocol translation ----

    fun slotKey(slot: ApiSlot): String = "${slot.provider}|${slot.model}|${slot.apiKey.takeLast(8)}|${slot.endpointUrl}"

    fun selectHealthyCandidates(
        slots: List<ApiSlot>,
        cooldownMap: Map<String, Long>,
        nowMs: Long
    ): List<ApiSlot> {
        if (slots.isEmpty()) return emptyList()
        val healthy = ArrayList<ApiSlot>()
        val cooling = ArrayList<Pair<Long, ApiSlot>>()
        for (slot in slots) {
            val until = cooldownMap[slotKey(slot)] ?: 0L
            if (until <= nowMs) {
                healthy.add(slot)
            } else {
                cooling.add(until to slot)
            }
        }
        // Try healthy endpoints first; keep cooling endpoints ordered by earliest expiry as last resort.
        return healthy + cooling.sortedBy { it.first }.map { it.second }
    }

    fun classifyHttpFailure(statusCode: Int, responseBody: String): FailureKind {
        if (statusCode in 200..299) return FailureKind.NONE
        val lower = responseBody.lowercase(Locale.ROOT)
        return when {
            statusCode == 429 ||
                lower.contains("resource_exhausted") ||
                lower.contains("rate limit") ||
                lower.contains("quota") -> FailureKind.RATE_LIMIT_OR_QUOTA
            statusCode == 401 || statusCode == 403 -> FailureKind.AUTH_OR_INVALID
            statusCode == 408 || statusCode == 504 -> FailureKind.TIMEOUT_OR_NETWORK
            statusCode in 500..599 -> FailureKind.OTHER_SERVER
            else -> FailureKind.OTHER_SERVER
        }
    }

    fun cooldownDurationFor(kind: FailureKind): Long = when (kind) {
        FailureKind.RATE_LIMIT_OR_QUOTA -> COOLDOWN_RATE_LIMIT_MS
        FailureKind.TIMEOUT_OR_NETWORK -> COOLDOWN_TIMEOUT_MS
        FailureKind.AUTH_OR_INVALID -> COOLDOWN_AUTH_MS
        FailureKind.OTHER_SERVER -> COOLDOWN_TIMEOUT_MS
        FailureKind.NONE -> 0L
    }

    fun convertGeminiPayloadToOpenAiRequest(model: String, geminiPayload: JSONObject): JSONObject {
        val messages = JSONArray()
        val sysText = geminiPayload.optJSONObject("system_instruction")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text", "")
            .orEmpty()
        if (sysText.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", sysText))
        }
        val contents = geminiPayload.optJSONArray("contents") ?: JSONArray()
        for (i in 0 until contents.length()) {
            val item = contents.optJSONObject(i) ?: continue
            val gRole = item.optString("role", "user")
            val role = if (gRole == "model") "assistant" else "user"
            val parts = item.optJSONArray("parts") ?: continue
            val sb = StringBuilder()
            for (j in 0 until parts.length()) {
                val t = parts.optJSONObject(j)?.optString("text", "").orEmpty()
                if (t.isNotBlank()) sb.append(t).append(' ')
            }
            val joined = sb.toString().trim()
            if (joined.isNotBlank()) {
                messages.put(JSONObject().put("role", role).put("content", joined))
            }
        }
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", 0.5)
    }

    fun convertOpenAiResponseToGeminiJson(openAiResp: JSONObject): JSONObject {
        val text = openAiResp.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content", "")
            .orEmpty()
            .trim()
        val candidate = JSONObject().put(
            "content",
            JSONObject()
                .put("role", "model")
                .put("parts", JSONArray().put(JSONObject().put("text", text)))
        )
        return JSONObject().put("candidates", JSONArray().put(candidate))
    }

    private fun markCooldown(slot: ApiSlot, kind: FailureKind, nowMs: Long) {
        val ms = cooldownDurationFor(kind)
        if (ms > 0L) cooldownUntilMs[slotKey(slot)] = nowMs + ms
    }

    // ---- AndroidKeyStore AES-GCM encryption for backup API pool ----

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(KEY_ALIAS)) {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            gen.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return gen.generateKey()
        }
        return store.getKey(KEY_ALIAS, null) as SecretKey
    }

    private fun saveCustomSlots(context: Context, slots: List<ApiSlot>) {
        val arr = JSONArray()
        for (s in slots) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("label", s.label)
                    .put("provider", s.provider)
                    .put("apiKey", s.apiKey)
                    .put("endpointUrl", s.endpointUrl)
                    .put("model", s.model)
            )
        }
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val enc = cipher.doFinal(arr.toString().toByteArray(StandardCharsets.UTF_8))
            val joined = ByteArray(1 + iv.size + enc.size)
            joined[0] = iv.size.toByte()
            iv.copyInto(joined, destinationOffset = 1)
            enc.copyInto(joined, destinationOffset = 1 + iv.size)
            val b64 = Base64.encodeToString(joined, Base64.NO_WRAP)
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_SLOTS_ENC, b64)
                .apply()
        }
    }

    internal fun loadCustomSlots(context: Context): List<ApiSlot> = runCatching {
        val b64 = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREF_SLOTS_ENC, "")
            .orEmpty()
        if (b64.isBlank()) return emptyList()
        val joined = Base64.decode(b64, Base64.NO_WRAP)
        val ivLen = joined[0].toInt() and 0xFF
        val iv = joined.copyOfRange(1, ivLen + 1)
        val enc = joined.copyOfRange(ivLen + 1, joined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val raw = String(cipher.doFinal(enc), StandardCharsets.UTF_8)
        val arr = JSONArray(raw)
        val list = ArrayList<ApiSlot>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                ApiSlot(
                    id = o.optString("id"),
                    label = o.optString("label"),
                    provider = o.optString("provider", PROVIDER_GEMINI),
                    apiKey = o.optString("apiKey"),
                    endpointUrl = o.optString("endpointUrl"),
                    model = o.optString("model")
                )
            )
        }
        list
    }.getOrDefault(emptyList())
}
