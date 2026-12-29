package ai.antigem.myraa

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalEnvironmentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Pure JVM-testable rules for the official OpenAI-compatible `freeai.com` API slot. */
object FreeAiApiRules {
    const val BASE_URL = "https://www.freeai.com/api/v1"
    const val CHAT_COMPLETIONS_ENDPOINT = "https://www.freeai.com/api/v1/chat/completions"
    const val DEFAULT_ROUTE = "auto/coding:free"
    const val SLOT_ID = "freeai_com_slot"
    const val SLOT_LABEL = "FreeAI (freeai.com)"

    val SUPPORTED_ROUTES: List<String> = listOf(
        "auto/coding:free",
        "auto/chat:free",
        "auto/reasoning:free"
    )

    fun normalizeRoute(raw: String): String {
        val clean = raw.trim()
        return if (clean in SUPPORTED_ROUTES) clean else DEFAULT_ROUTE
    }

    fun isValidToken(token: String): Boolean {
        val clean = token.trim()
        return clean.length >= 12 && !clean.contains('\n') && !clean.contains(' ')
    }

    fun maskToken(token: String): String {
        val clean = token.trim()
        return if (clean.length < 10) "••••" else "${clean.take(4)}••••${clean.takeLast(4)}"
    }

    private fun jsonEscape(value: String): String = buildString(value.length + 4) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    /** Pure JVM-safe JSON payload builder (works without Android `org.json` stubs). */
    fun buildChatPayloadJsonString(modelRoute: String, prompt: String): String {
        val model = jsonEscape(normalizeRoute(modelRoute))
        val content = jsonEscape(prompt)
        return """{"model":"$model","messages":[{"role":"user","content":"$content"}],"max_tokens":32}"""
    }

    fun buildChatPayloadJson(modelRoute: String, prompt: String): JSONObject = JSONObject()
        .put("model", normalizeRoute(modelRoute))
        .put(
            "messages",
            JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("content", prompt)
            )
        )
        .put("max_tokens", 32)
}

/**
 * Local-only Android Keystore (AES-256-GCM) manager for **FreeAI (`freeai.com`)**.
 *
 * - Zero hardcoded tokens or accounts: each user supplies their own FreeAI token.
 * - Syncs a `0600` private `.env` at `$HOME/.config/cinecode/freeai.env`.
 * - Registers/updates a single failover slot inside [MyraaApiFallbackManager] so HTTP 429/capacity
 *   errors seamlessly fall back to other providers.
 */
object FreeAiApiManager {
    private const val PREFS_NAME = "cinecode_freeai_secure"
    private const val KEY_ALIAS = "cinecode_freeai_aes_v1"
    private const val PREF_TOKEN_ENC = "enc_freeai_token"
    private const val PREF_ROUTE = "freeai_route"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val testHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()

    data class FreeAiStatus(
        val tokenSet: Boolean,
        val maskedToken: String,
        val route: String
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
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

    private fun encryptSafe(plain: String): String = try {
        encrypt(plain)
    } catch (_: Exception) {
        runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
        }
        encrypt(plain)
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val enc = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val iv = cipher.iv
        val joined = ByteArray(iv.size + 1 + enc.size)
        joined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, joined, 1, iv.size)
        System.arraycopy(enc, 0, joined, iv.size + 1, enc.size)
        return Base64.encodeToString(joined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        if (encoded.isBlank()) return ""
        return runCatching {
            val joined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = joined[0].toInt() and 0xFF
            val iv = joined.copyOfRange(1, 1 + ivLen)
            val body = joined.copyOfRange(1 + ivLen, joined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }

    fun readToken(context: Context): String =
        decrypt(prefs(context).getString(PREF_TOKEN_ENC, "").orEmpty())

    fun readRoute(context: Context): String =
        FreeAiApiRules.normalizeRoute(prefs(context).getString(PREF_ROUTE, FreeAiApiRules.DEFAULT_ROUTE).orEmpty())

    fun status(context: Context): FreeAiStatus {
        val tok = readToken(context)
        return FreeAiStatus(
            tokenSet = tok.isNotBlank(),
            maskedToken = if (tok.isNotBlank()) FreeAiApiRules.maskToken(tok) else "",
            route = readRoute(context)
        )
    }

    fun badge(context: Context): String {
        val st = runCatching { status(context) }.getOrNull() ?: return "Not set"
        return if (st.tokenSet) st.route.removePrefix("auto/").removeSuffix(":free") else "Not set"
    }

    fun save(context: Context, rawToken: String, rawRoute: String): Result<FreeAiStatus> {
        val route = FreeAiApiRules.normalizeRoute(rawRoute)
        val trimmed = rawToken.trim()
        val finalToken = if (trimmed.isNotEmpty()) {
            if (!FreeAiApiRules.isValidToken(trimmed)) {
                return Result.failure(IllegalArgumentException("कृपया वैध FreeAI टोकन पेस्ट करें (कम से कम 12 अक्षर, बिना स्पेस)।"))
            }
            trimmed
        } else {
            readToken(context)
        }

        val ed = prefs(context).edit().putString(PREF_ROUTE, route)
        if (trimmed.isNotEmpty()) ed.putString(PREF_TOKEN_ENC, encryptSafe(finalToken))
        ed.apply()

        syncEnvFile(context, finalToken, route)
        syncFallbackSlot(context, finalToken, route)
        return Result.success(status(context))
    }

    fun clear(context: Context) {
        prefs(context).edit()
            .remove(PREF_TOKEN_ENC)
            .putString(PREF_ROUTE, FreeAiApiRules.DEFAULT_ROUTE)
            .apply()
        syncEnvFile(context, "", FreeAiApiRules.DEFAULT_ROUTE)
        runCatching { MyraaApiFallbackManager.removeSlot(context, FreeAiApiRules.SLOT_ID) }
    }

    private fun syncFallbackSlot(context: Context, token: String, route: String) {
        runCatching {
            MyraaApiFallbackManager.removeSlot(context, FreeAiApiRules.SLOT_ID)
            if (token.isNotBlank()) {
                MyraaApiFallbackManager.addOpenAiCompatEndpoint(
                    context = context,
                    label = "${FreeAiApiRules.SLOT_LABEL} · $route",
                    endpointUrl = FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT,
                    apiKey = token,
                    model = route,
                    fixedId = FreeAiApiRules.SLOT_ID
                )
            }
        }
    }

    private fun syncEnvFile(context: Context, token: String, route: String) {
        val body = buildString {
            appendLine("# Local-only CineCode-AI FreeAI config (never commit to git)")
            appendLine("FREEAI_BASE_URL=${FreeAiApiRules.BASE_URL}")
            appendLine("FREEAI_MODEL=$route")
            appendLine("FREEAI_API_KEY=$token")
        }
        runCatching {
            val home = LocalEnvironmentManager.getHomeDir(context)
            val target = File(home, ".config/cinecode/freeai.env")
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.part")
            tmp.writeText(body, Charsets.UTF_8)
            runCatching {
                tmp.setReadable(false, false)
                tmp.setWritable(false, false)
                tmp.setReadable(true, true)
                tmp.setWritable(true, true)
            }
            tmp.renameTo(target)
        }
    }

    /** Lightweight live ping test against `freeai.com` OpenAI-compatible endpoint. */
    suspend fun testConnection(context: Context, routeOverride: String = ""): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val token = readToken(context)
            if (token.isBlank()) {
                return@withContext false to "पहले FreeAI टोकन सेव करें।"
            }
            val route = if (routeOverride.isNotBlank()) FreeAiApiRules.normalizeRoute(routeOverride) else readRoute(context)
            val req = Request.Builder()
                .url(FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .post(FreeAiApiRules.buildChatPayloadJsonString(route, "Reply OK").toRequestBody(JSON_MEDIA))
                .build()
            runCatching {
                testHttp.newCall(req).execute().use { resp ->
                    when {
                        resp.isSuccessful -> true to "कनेक्टेड ($route · HTTP ${resp.code})"
                        resp.code == 429 -> false to "ट्रैफ़िक अधिक (HTTP 429) — फ़ॉलबैक अपने-आप सक्रिय रहेगा।"
                        resp.code == 401 || resp.code == 403 -> false to "अमान्य टोकन (HTTP ${resp.code}) — कृपया दोबारा जाँचें।"
                        else -> false to "त्रुटि HTTP ${resp.code}"
                    }
                }
            }.getOrElse { e ->
                false to "कनेक्शन विफल: ${e.message ?: "नेटवर्क जाँचें"}"
            }
        }
}

@Composable
fun FreeAiApiDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = rememberGlowPalette()
    val scope = rememberCoroutineScope()
    val initial = remember { FreeAiApiManager.status(context) }

    var tokenInput by remember { mutableStateOf("") }
    var savedToken by remember { mutableStateOf(initial.tokenSet) }
    var masked by remember { mutableStateOf(initial.maskedToken) }
    var selectedRoute by remember { mutableStateOf(initial.route) }
    var testing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var feedbackOk by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CinemaAnimatedDialogCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CinemaUiPalette.Capsule)
                        .background(palette.cyan.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "FreeAI API (388 फ्री मॉडल)",
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                CinemaPulseBadge(label = if (savedToken) "Active" else "Not set", active = savedToken)
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = palette.muted,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { onDismiss() }
                )
            }

            // Free model route pills
            Text("मॉडल रूट चुनें", color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                FreeAiApiRules.SUPPORTED_ROUTES.forEach { route ->
                    val shortLabel = route.removePrefix("auto/").removeSuffix(":free")
                    GlowPillButton(
                        text = shortLabel,
                        selected = selectedRoute == route,
                        onClick = { selectedRoute = route },
                        height = 32.dp
                    )
                }
            }

            CinemaCapsuleInput(
                value = tokenInput,
                onValueChange = { tokenInput = it },
                placeholder = if (savedToken) "सेव टोकन: $masked (बदलने के लिए नया पेस्ट करें)" else "freeai.com टोकन पेस्ट करें...",
                leadingIcon = Icons.Default.Key,
                accent = palette.gold,
                visualTransformation = PasswordVisualTransformation()
            )

            // Honest privacy warning required for third-party free routes
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.gold.copy(alpha = 0.11f),
                border = BorderStroke(1.dp, palette.gold.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = palette.gold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "गोपनीयता: FreeAI के कुछ फ़्री मॉडल प्रॉम्प्ट पर ट्रेनिंग कर सकते हैं — यहाँ निजी API कुंजी, पासवर्ड या प्राइवेट कोड कभी न भेजें।",
                        color = palette.text,
                        fontSize = 10.sp,
                        lineHeight = 13.5.sp
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = palette.green, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "AES-256-GCM निजी · फ़ोन पर ही एन्क्रिप्टेड · फ़ॉलबैक से जुड़ा",
                    color = palette.muted,
                    fontSize = 10.sp
                )
            }

            if (feedback.isNotBlank()) {
                Text(
                    text = feedback,
                    color = if (feedbackOk) palette.green else palette.gold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            Spacer(Modifier.height(1.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CinemaCapsuleButton(
                    text = "Clear",
                    style = CapsuleStyle.GHOST,
                    onClick = {
                        FreeAiApiManager.clear(context)
                        tokenInput = ""
                        savedToken = false
                        masked = ""
                        selectedRoute = FreeAiApiRules.DEFAULT_ROUTE
                        feedbackOk = true
                        feedback = "FreeAI टोकन हटाया गया।"
                        onSaved()
                    }
                )
                CinemaCapsuleButton(
                    text = if (testing) "जाँच…" else "टेस्ट",
                    style = CapsuleStyle.CYAN,
                    enabled = !testing && savedToken,
                    onClick = {
                        testing = true
                        scope.launch {
                            val (ok, msg) = FreeAiApiManager.testConnection(context, selectedRoute)
                            testing = false
                            feedbackOk = ok
                            feedback = msg
                        }
                    }
                )
                CinemaCapsuleButton(
                    text = "सेव करें",
                    style = CapsuleStyle.GOLD,
                    icon = Icons.Default.Check,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val res = FreeAiApiManager.save(context, tokenInput, selectedRoute)
                        res.onSuccess { st ->
                            savedToken = st.tokenSet
                            masked = st.maskedToken
                            selectedRoute = st.route
                            tokenInput = ""
                            feedbackOk = true
                            feedback = if (st.tokenSet) "सुरक्षित सेव व फ़ॉलबैक सक्रिय!" else "रूट अपडेट हुआ (टोकन बाकी है)।"
                            onSaved()
                        }.onFailure { err ->
                            feedbackOk = false
                            feedback = err.message ?: "सेव नहीं हो सका।"
                        }
                    }
                )
            }
        }
    }
}
