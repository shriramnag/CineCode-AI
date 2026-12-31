package ai.antigem.myraa

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalEnvironmentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Pure JVM-testable rules for CineCode-AI `Settings → Colab Voice Bridge` (`shriramnag/CineVoice-AI`).
 *
 * ZERO Android or `org.json` dependencies so plain JUnit4 tests pass reliably on JVM stubs.
 * No personal tunnel URLs or credentials are ever hardcoded here.
 */
object ColabVoiceBridgeRules {
    const val DEFAULT_GITHUB_REPO_URL = "https://github.com/shriramnag/CineVoice-AI"
    const val DEFAULT_COLAB_OPEN_URL =
        "https://colab.research.google.com/github/shriramnag/CineVoice-AI/blob/main/CineVoice_AI_Colab.ipynb"
    const val DEFAULT_VOICE_PROFILE = "Shiv AI human realistic"
    const val OUTPUT_FOLDER_NAME = "CineCode-Voices"

    private val TIMESTAMP_BRACKET_REGEX = Regex("\\[\\s*\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\.\\d{1,3})?\\s*]")
    private val TIMESTAMP_PAREN_REGEX = Regex("\\(\\s*\\d{1,2}:\\d{2}(?::\\d{2})?\\s*\\)")
    private val CODE_BLOCK_REGEX = Regex("```[\\s\\S]*?```")
    private val HEADING_EXTRACT_REGEX = Regex("^\\s*#+\\s+(.+?)\\s*$", RegexOption.MULTILINE)
    private val URL_EXTRACT_REGEX = Regex("https?://[^\\s\"'<>\\\\]+\\.(?:mp3|wav|srt)(?:\\?[^\\s\"'<>\\\\]*)?", RegexOption.IGNORE_CASE)
    private val FILE_PATH_EXTRACT_REGEX = Regex("\"path\"\\s*:\\s*\"([^\"]+\\.(?:mp3|wav|srt))\"", RegexOption.IGNORE_CASE)
    private val ILLEGAL_FILENAME_CHARS = Regex("[\\\\/:*?\"<>|\\r\\n\\t]+")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val MULTI_UNDERSCORE_REGEX = Regex("_+")

    /** Strict HTTPS validator for live Colab Gradio / Cloudflare tunnel URLs (zero hardcoded URLs). */
    fun isValidHttpsUrl(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty()) return false
        if (clean.any { it.isWhitespace() }) return false
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        val rest = clean.substring(8)
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || authority.contains('@')) return false
        val host = authority.substringBefore(':').lowercase(Locale.ROOT)
        if (host.isEmpty() || host == "localhost" || !host.contains('.')) return false
        if (host.startsWith('.') || host.endsWith('.') || host.contains("..")) return false
        return true
    }

    fun isValidHttpsUrlOrBlank(raw: String): Boolean = raw.trim().isEmpty() || isValidHttpsUrl(raw)

    fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

    fun extractScriptTitle(rawScript: String): String? {
        val match = HEADING_EXTRACT_REGEX.find(rawScript) ?: return null
        val candidate = match.groupValues[1]
            .replace(Regex("[*_`~#]"), "")
            .trim()
        return candidate.takeIf { it.isNotBlank() }?.take(60)
    }

    /**
     * Produces a safe output filename under `Download/CineCode-Voices/` from an explicit title,
     * the script's `# Heading`, or the configured voice profile (`Shiv AI human realistic`).
     */
    fun sanitizeOutputFileName(
        requestedName: String?,
        scriptText: String = "",
        fallbackVoice: String = DEFAULT_VOICE_PROFILE,
        extension: String = "mp3"
    ): String {
        val ext = extension.trim().trimStart('.').lowercase(Locale.ROOT).ifBlank { "mp3" }
        val chosen = requestedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: extractScriptTitle(scriptText)
            ?: fallbackVoice.trim().takeIf { it.isNotEmpty() }
            ?: DEFAULT_VOICE_PROFILE

        val withoutExt = chosen.replace(Regex("\\.(?:mp3|wav|srt|m4a|ogg)$", RegexOption.IGNORE_CASE), "")
        val safeBase = withoutExt
            .replace("..", "_")
            .replace(ILLEGAL_FILENAME_CHARS, " ")
            .trim()
            .replace(WHITESPACE_REGEX, "_")
            .replace(MULTI_UNDERSCORE_REGEX, "_")
            .trim('_', '.', '-')
            .take(64)
            .ifBlank { "Shiv_AI_human_realistic" }

        return "$safeBase.$ext"
    }

    /**
     * Cleans timestamps (`[00:00]`), markdown formatting (`**`, `#`, backticks), and noisy symbols
     * before sending scripts to Google Colab (`CineVoice-AI`).
     */
    fun cleanScriptForColab(rawScript: String): String {
        var text = rawScript.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (text.isEmpty()) return ""
        text = CODE_BLOCK_REGEX.replace(text, " ")
        text = TIMESTAMP_BRACKET_REGEX.replace(text, " ")
        text = TIMESTAMP_PAREN_REGEX.replace(text, " ")
        // Remove leading markdown heading/list markers while keeping spoken title/sentences intact.
        text = text.replace(Regex("(?m)^\\s*#{1,6}\\s+"), "")
        text = text.replace(Regex("(?m)^\\s*[-*•>+]+\\s+"), "")
        text = text.replace(Regex("[*_`~|<>{}\\[\\]]+"), " ")
        text = text.replace("—", ", ").replace("–", ", ")
        text = text.replace(Regex("[ \t]+"), " ")
        text = text.replace(Regex("\\n{3,}"), "\n\n")
        return text.trim()
    }

    fun escapeJsonString(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    /** Pure Kotlin JSON payload builder (zero `org.json`). */
    fun buildGradioPayloadJson(
        cleanedScript: String,
        voiceProfile: String,
        outputFileName: String,
        speed: Double = 1.0
    ): String {
        val safeSpeed = speed.coerceIn(0.5, 1.5)
        return buildString {
            append('{')
            append("\"script\":\"").append(escapeJsonString(cleanedScript)).append("\",")
            append("\"voice_profile\":\"").append(escapeJsonString(voiceProfile.ifBlank { DEFAULT_VOICE_PROFILE })).append("\",")
            append("\"output_filename\":\"").append(escapeJsonString(outputFileName)).append("\",")
            append("\"language\":\"hi\",")
            append("\"speed\":").append(String.format(Locale.ROOT, "%.2f", safeSpeed))
            append('}')
        }
    }

    /** Extracts `.mp3`, `.wav`, or `.srt` URLs/paths from Gradio SSE/JSON responses without `org.json`. */
    fun extractMediaRefsFromResponse(body: String, baseUrl: String): List<String> {
        val cleanBase = normalizeBaseUrl(baseUrl)
        val out = LinkedHashSet<String>()
        for (m in URL_EXTRACT_REGEX.findAll(body)) {
            out.add(m.value)
        }
        for (m in FILE_PATH_EXTRACT_REGEX.findAll(body)) {
            val rawPath = m.groupValues[1].trim()
            if (rawPath.startsWith("http://", true) || rawPath.startsWith("https://", true)) {
                out.add(rawPath)
            } else if (cleanBase.isNotEmpty()) {
                val safeRel = rawPath.trimStart('/')
                out.add("$cleanBase/gradio_api/file=$safeRel")
            }
        }
        return out.toList()
    }

    fun formatBadge(enabled: Boolean, url: String): String = when {
        !enabled -> "OFF"
        !isValidHttpsUrl(url) -> "ON · URL बाकी"
        else -> "ON · Ready"
    }

    fun formatDisabledMessageHi(): String =
        "Colab Voice Bridge अभी OFF है। कृपया Settings → Colab Voice Bridge खोलकर स्विच ON करें और अपना https://...gradio.live लिंक पेस्ट करें।"

    fun buildShutdownReminderHi(): String =
        "⚠️ अनिवार्य शटडाउन रिमाइंडर: ऑडियो डाउनलोड पूरा होते ही Google Colab में `Runtime → Disconnect and delete runtime` दबाकर T4 GPU सेशन बंद करें, और CineCode-AI में `Settings → Colab Voice Bridge` का ON / OFF स्विच वापस OFF कर दें।"
}

/**
 * Lightweight on-demand Google Colab Voice Cloning Bridge (`shriramnag/CineVoice-AI`).
 *
 * - ZERO heavy models stored or executed on the 4 GB RAM / 64 GB phone.
 * - ZERO background services or polling loops.
 * - Default state is `OFF`; switching `OFF` preserves saved URL and voice profile name untouched.
 * - Stores local-only `0600` config at `$HOME/.config/cinecode/colab_voice.env`.
 */
object ColabVoiceBridgeManager {
    private const val PREFS_NAME = "cinecode_colab_voice_bridge"
    private const val KEY_ENABLED = "colab_voice_enabled"
    private const val KEY_URL = "colab_voice_url"
    private const val KEY_VOICE_NAME = "colab_voice_profile_name"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val pingHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val genHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    data class Config(
        val enabled: Boolean = false,
        val colabUrl: String = "",
        val voiceProfileName: String = ColabVoiceBridgeRules.DEFAULT_VOICE_PROFILE
    ) {
        val badgeLabel: String get() = ColabVoiceBridgeRules.formatBadge(enabled, colabUrl)
    }

    data class ConnectionResult(
        val ok: Boolean,
        val messageHi: String,
        val hasApiInfo: Boolean = false
    )

    private val _badgeFlow = MutableStateFlow("OFF")
    val badgeFlow: StateFlow<String> = _badgeFlow.asStateFlow()

    private val _progressFlow = MutableStateFlow("")
    val progressFlow: StateFlow<String> = _progressFlow.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): Config {
        val sp = prefs(context)
        val cfg = Config(
            enabled = sp.getBoolean(KEY_ENABLED, false),
            colabUrl = sp.getString(KEY_URL, "").orEmpty().trim(),
            voiceProfileName = sp.getString(KEY_VOICE_NAME, ColabVoiceBridgeRules.DEFAULT_VOICE_PROFILE)
                .orEmpty().trim().ifBlank { ColabVoiceBridgeRules.DEFAULT_VOICE_PROFILE }
        )
        _badgeFlow.value = cfg.badgeLabel
        return cfg
    }

    fun isEnabled(context: Context): Boolean = load(context).enabled

    fun badge(context: Context): String = load(context).badgeLabel

    /** Toggles bridge ON / OFF without deleting the saved URL or voice profile name. */
    fun setEnabled(context: Context, enabled: Boolean): Config {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        val updated = load(context)
        syncEnv(context, updated)
        return updated
    }

    fun save(context: Context, enabled: Boolean, rawUrl: String, voiceProfile: String): Result<Config> {
        val cleanUrl = ColabVoiceBridgeRules.normalizeBaseUrl(rawUrl)
        if (!ColabVoiceBridgeRules.isValidHttpsUrlOrBlank(cleanUrl)) {
            return Result.failure(
                IllegalArgumentException("केवल सुरक्षित https:// लिंक (जैसे https://...gradio.live या trycloudflare.com) स्वीकार किए जाते हैं।")
            )
        }
        val cleanVoice = voiceProfile.trim().ifBlank { ColabVoiceBridgeRules.DEFAULT_VOICE_PROFILE }.take(64)
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_URL, cleanUrl)
            .putString(KEY_VOICE_NAME, cleanVoice)
            .apply()
        val cfg = Config(enabled = enabled, colabUrl = cleanUrl, voiceProfileName = cleanVoice)
        _badgeFlow.value = cfg.badgeLabel
        syncEnv(context, cfg)
        return Result.success(cfg)
    }

    private fun syncEnv(context: Context, cfg: Config) {
        val content = buildString {
            appendLine("# Local-only CineCode-AI Google Colab Voice Bridge config (never commit to git)")
            appendLine("COLAB_VOICE_ENABLED=${if (cfg.enabled) "1" else "0"}")
            appendLine("COLAB_VOICE_URL=${cfg.colabUrl}")
            appendLine("COLAB_VOICE_PROFILE=${cfg.voiceProfileName}")
            appendLine("COLAB_NOTEBOOK_REPO=${ColabVoiceBridgeRules.DEFAULT_GITHUB_REPO_URL}")
        }
        runCatching {
            val home = LocalEnvironmentManager.getHomeDir(context)
            val envFile = File(home, ".config/cinecode/colab_voice.env")
            envFile.parentFile?.mkdirs()
            val tmp = File(envFile.parentFile, "colab_voice.env.part")
            tmp.writeText(content, Charsets.UTF_8)
            runCatching {
                tmp.setReadable(false, false)
                tmp.setWritable(false, false)
                tmp.setReadable(true, true)
                tmp.setWritable(true, true)
            }
            tmp.renameTo(envFile)
        }
    }

    fun openColabNotebookInBrowser(context: Context): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ColabVoiceBridgeRules.DEFAULT_COLAB_OPEN_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    suspend fun testConnection(rawUrl: String): ConnectionResult = withContext(Dispatchers.IO) {
        val baseUrl = ColabVoiceBridgeRules.normalizeBaseUrl(rawUrl)
        if (!ColabVoiceBridgeRules.isValidHttpsUrl(baseUrl)) {
            _progressFlow.value = ""
            return@withContext ConnectionResult(
                ok = false,
                messageHi = "कृपया पहले सही https://...gradio.live लिंक पेस्ट करें।"
            )
        }
        _progressFlow.value = "Colab सर्वर से संपर्क किया जा रहा है..."
        val probes = listOf(
            "$baseUrl/gradio_api/info" to true,
            "$baseUrl/config" to true,
            baseUrl to false
        )
        var lastError = ""
        for ((probeUrl, isApiProbe) in probes) {
            val req = Request.Builder().url(probeUrl).get().build()
            val res = runCatching {
                pingHttp.newCall(req).execute().use { resp ->
                    val code = resp.code
                    val ok = resp.isSuccessful
                    if (ok) {
                        val msg = if (isApiProbe) {
                            "कनेक्शन सफल! Google Colab Gradio सर्वर चालू और तैयार है (HTTP $code)।"
                        } else {
                            "Colab लिंक सक्रिय है (HTTP $code)। अब आप ऑडियो जेनरेशन के लिए स्क्रिप्ट भेज सकते हैं।"
                        }
                        _progressFlow.value = "सक्रिय (HTTP $code)"
                        ConnectionResult(ok = true, messageHi = msg, hasApiInfo = isApiProbe)
                    } else {
                        lastError = "HTTP $code"
                        null
                    }
                }
            }.getOrElse { e ->
                lastError = e.message ?: "कनेक्शन विफल"
                null
            }
            if (res != null) return@withContext res
        }
        ConnectionResult(
            ok = false,
            messageHi = "Colab लिंक अभी पहुँच योग्य नहीं है ($lastError)। सुनिश्चित करें कि Colab रनटाइम चालू है और नया लिंक पेस्ट किया गया है।"
        )
    }

    private fun resolveOutputDirectory(context: Context): File {
        val pubDownloads = runCatching {
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()
        val preferred = pubDownloads?.let { File(it, ColabVoiceBridgeRules.OUTPUT_FOLDER_NAME) }
        if (preferred != null && (preferred.exists() || preferred.mkdirs()) && preferred.canWrite()) {
            return preferred
        }
        val fallbackBase = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(fallbackBase, ColabVoiceBridgeRules.OUTPUT_FOLDER_NAME).apply { mkdirs() }
    }

    private fun downloadMediaToFolder(mediaUrl: String, targetFile: File): Boolean = runCatching {
        if (!mediaUrl.startsWith("https://", ignoreCase = true)) return@runCatching false
        val req = Request.Builder().url(mediaUrl).get().build()
        genHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use false
            val body = resp.body ?: return@use false
            targetFile.parentFile?.mkdirs()
            val tmp = File(targetFile.parentFile, "${targetFile.name}.part")
            body.byteStream().use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            if (tmp.length() < 64L) {
                tmp.delete()
                return@use false
            }
            tmp.renameTo(targetFile)
        }
    }.getOrDefault(false)

    /**
     * On-demand voice cloning helper called by `OpenRouterToolClient` (`colab_generate_voice`).
     * Always enforces `ON / OFF` toggle, cleans timestamps/markdown, converts digits to Hindi words,
     * attempts direct REST/Gradio synthesis when exposed, and always returns the shutdown reminder.
     */
    suspend fun generateVoiceOnDemand(
        context: Context,
        rawScript: String,
        requestedTitle: String = "",
        speed: Double = 1.0
    ): String = withContext(Dispatchers.IO) {
        val cfg = load(context)
        if (!cfg.enabled) {
            return@withContext ColabVoiceBridgeRules.formatDisabledMessageHi()
        }
        val baseUrl = ColabVoiceBridgeRules.normalizeBaseUrl(cfg.colabUrl)
        if (!ColabVoiceBridgeRules.isValidHttpsUrl(baseUrl)) {
            return@withContext buildString {
                appendLine("COLAB_VOICE_URL अभी सेट नहीं है या गलत है।")
                appendLine("1. Google Colab में खोलें: ${ColabVoiceBridgeRules.DEFAULT_COLAB_OPEN_URL}")
                appendLine("2. Runtime → T4 GPU चुनकर सेल चलाएँ और `https://...gradio.live` लिंक कॉपी करें।")
                appendLine("3. CineCode-AI → Settings → Colab Voice Bridge में लिंक पेस्ट करके Test Connection दबाएँ।")
                appendLine()
                append(ColabVoiceBridgeRules.buildShutdownReminderHi())
            }
        }
        if (rawScript.isBlank()) {
            return@withContext "ऑडियो बनाने के लिए स्क्रिप्ट खाली है।\n\n${ColabVoiceBridgeRules.buildShutdownReminderHi()}"
        }

        _progressFlow.value = "स्क्रिप्ट साफ़ की जा रही है..."
        val cleaned = ColabVoiceBridgeRules.cleanScriptForColab(rawScript)
        val normalized = MyraaHindiNormalizer.normalizeForTts(cleaned).ifBlank { cleaned }
        _progressFlow.value = "Colab पर ऑडियो अनुरोध भेजा जा रहा है..."
        val fileNameMp3 = ColabVoiceBridgeRules.sanitizeOutputFileName(
            requestedName = requestedTitle.ifBlank { null },
            scriptText = rawScript,
            fallbackVoice = cfg.voiceProfileName,
            extension = "mp3"
        )
        val payloadJson = ColabVoiceBridgeRules.buildGradioPayloadJson(
            cleanedScript = normalized,
            voiceProfile = cfg.voiceProfileName,
            outputFileName = fileNameMp3,
            speed = speed
        )

        val outDir = resolveOutputDirectory(context)
        val directEndpoints = listOf("$baseUrl/api/generate", "$baseUrl/gradio_api/call/generate")
        for (endpoint in directEndpoints) {
            val req = Request.Builder()
                .url(endpoint)
                .post(payloadJson.toRequestBody(JSON_MEDIA))
                .build()
            val handled: String? = runCatching<String?> {
                genHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                    if (contentType.startsWith("audio/") || contentType == "application/octet-stream") {
                        val ext = if (contentType.contains("wav")) "wav" else "mp3"
                        val saveName = ColabVoiceBridgeRules.sanitizeOutputFileName(
                            requestedName = requestedTitle.ifBlank { null },
                            scriptText = rawScript,
                            fallbackVoice = cfg.voiceProfileName,
                            extension = ext
                        )
                        val outFile = File(outDir, saveName)
                        val body = resp.body ?: return@use null
                        body.byteStream().use { input ->
                            outFile.outputStream().use { output -> input.copyTo(output) }
                        }
                        if (outFile.exists() && outFile.length() > 128L) {
                            _progressFlow.value = "ऑडियो सेव पूरा · Colab GPU बंद करना न भूलें"
                            return@use buildString {
                                appendLine("✅ ऑडियो सेव हो गया: ${outFile.absolutePath} (${outFile.length()} bytes)")
                                appendLine("वॉइस प्रोफ़ाइल: ${cfg.voiceProfileName}")
                                appendLine()
                                append(ColabVoiceBridgeRules.buildShutdownReminderHi())
                            }
                        }
                    } else {
                        val bodyStr = resp.body?.string().orEmpty()
                        val mediaRefs = ColabVoiceBridgeRules.extractMediaRefsFromResponse(bodyStr, baseUrl)
                        if (mediaRefs.isNotEmpty()) {
                            val saved = ArrayList<String>()
                            for (ref in mediaRefs.take(3)) {
                                val refExt = when {
                                    ref.contains(".srt", true) -> "srt"
                                    ref.contains(".wav", true) -> "wav"
                                    else -> "mp3"
                                }
                                val saveFile = File(
                                    outDir,
                                    ColabVoiceBridgeRules.sanitizeOutputFileName(
                                        requestedName = requestedTitle.ifBlank { null },
                                        scriptText = rawScript,
                                        fallbackVoice = cfg.voiceProfileName,
                                        extension = refExt
                                    )
                                )
                                if (downloadMediaToFolder(ref, saveFile)) {
                                    saved.add(saveFile.absolutePath)
                                }
                            }
                            if (saved.isNotEmpty()) {
                                return@use buildString {
                                    appendLine("✅ Google Colab से फ़ाइलें सेव हुईं:")
                                    saved.forEach { appendLine("- $it") }
                                    appendLine()
                                    append(ColabVoiceBridgeRules.buildShutdownReminderHi())
                                }
                            }
                        }
                    }
                    null
                }
            }.getOrNull()
            if (handled != null) return@withContext handled
        }

        // Honest fallback for interactive Gradio studios (like CineVoice_AI_Colab.ipynb UI buttons).
        val ping = testConnection(baseUrl)
        buildString {
            appendLine(if (ping.ok) "ℹ️ Colab Gradio स्टूडियो लाइव है, लेकिन इसमें सीधा headless REST API एंडपॉइंट नहीं मिला।" else "ℹ️ ${ping.messageHi}")
            appendLine("स्क्रिप्ट को पूरी तरह साफ़ करके हिंदी उच्चारण (अंकों को शब्दों में बदलकर) के लिए तैयार कर दिया गया है:")
            appendLine("लक्ष्य फ़ाइल नाम: $fileNameMp3 (फ़ोल्डर: Download/${ColabVoiceBridgeRules.OUTPUT_FOLDER_NAME}/)")
            appendLine("वॉइस प्रोफ़ाइल: ${cfg.voiceProfileName}")
            appendLine("लाइव स्टूडियो लिंक: $baseUrl")
            appendLine("--- साफ़ स्क्रिप्ट ---")
            appendLine(normalized.take(2500))
            appendLine("-------------------")
            append(ColabVoiceBridgeRules.buildShutdownReminderHi())
        }
    }
}

/**
 * Compact static-glow capsule dialog for `Settings → Colab Voice Bridge`
 * (Battery Saver friendly — zero rotating animations, zero heavy local models).
 */
@Composable
fun ColabVoiceBridgeDialog(
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initial = remember { ColabVoiceBridgeManager.load(context) }

    var enabled by remember { mutableStateOf(initial.enabled) }
    var colabUrl by remember { mutableStateOf(initial.colabUrl) }
    var voiceProfile by remember { mutableStateOf(initial.voiceProfileName) }
    var testing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    val scroll = rememberScrollState()
    val liveProgress by ColabVoiceBridgeManager.progressFlow.collectAsState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        CinemaAnimatedDialogCard(
            modifier = Modifier.heightIn(max = 640.dp)
        ) {
            // Header
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CinemaUiPalette.Capsule)
                        .background(CinemaUiPalette.Cyan.copy(alpha = 0.14f))
                        .border(1.dp, CinemaUiPalette.Cyan.copy(alpha = 0.45f), CinemaUiPalette.Capsule),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.GraphicEq,
                        contentDescription = null,
                        tint = CinemaUiPalette.Cyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Colab Voice Bridge",
                        color = CinemaUiPalette.Text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "CineVoice-AI · केवल मुफ़्त T4 GPU",
                        color = CinemaUiPalette.Muted,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CinemaPulseBadge(label = if (enabled) "ON" else "OFF", active = enabled)
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CinemaUiPalette.Capsule)
                        .background(CinemaUiPalette.PillBg)
                        .border(1.dp, CinemaUiPalette.Border, CinemaUiPalette.Capsule)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "बंद करें",
                        tint = CinemaUiPalette.Muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // ON / OFF Toggle Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CinemaUiPalette.PillBg)
                        .border(1.dp, CinemaUiPalette.Border, RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (enabled) "ब्रिज चालू है (ON)" else "ब्रिज बंद है (OFF)",
                            color = CinemaUiPalette.Text,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "OFF करने पर लिंक व वॉइस नाम सुरक्षित रहेंगे",
                            color = CinemaUiPalette.Muted,
                            fontSize = 10.5.sp
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            ColabVoiceBridgeManager.setEnabled(context, checked)
                            onSaved()
                            statusText = if (checked) {
                                "Colab Voice Bridge ON हो गया। लिंक पेस्ट करके सेव करें।"
                            } else {
                                "Colab Voice Bridge OFF हो गया (आपका लिंक सुरक्षित है)।"
                            }
                            isError = false
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CinemaUiPalette.DarkInk,
                            checkedTrackColor = CinemaUiPalette.Gold,
                            uncheckedThumbColor = CinemaUiPalette.Muted,
                            uncheckedTrackColor = CinemaUiPalette.Card
                        )
                    )
                }

                // URL Input
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "COLAB_VOICE_URL (https://...gradio.live)",
                        color = CinemaUiPalette.Muted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    CinemaCapsuleInput(
                        value = colabUrl,
                        onValueChange = { colabUrl = it },
                        placeholder = "https://xxxx.gradio.live",
                        leadingIcon = Icons.Outlined.Link,
                        accent = CinemaUiPalette.Cyan
                    )
                }

                // Voice Profile Name Input
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "वॉइस प्रोफ़ाइल नाम (आउटपुट फ़ाइल हेतु)",
                        color = CinemaUiPalette.Muted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    CinemaCapsuleInput(
                        value = voiceProfile,
                        onValueChange = { voiceProfile = it },
                        placeholder = ColabVoiceBridgeRules.DEFAULT_VOICE_PROFILE,
                        leadingIcon = Icons.Outlined.RecordVoiceOver,
                        accent = CinemaUiPalette.Gold
                    )
                }

                // Open Colab & Test Connection
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CinemaCapsuleButton(
                        text = "Colab खोलें",
                        style = CapsuleStyle.CYAN,
                        icon = Icons.Outlined.OpenInNew,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val ok = ColabVoiceBridgeManager.openColabNotebookInBrowser(context)
                            isError = !ok
                            statusText = if (ok) {
                                "Google Colab नोटबुक (CineVoice-AI) ब्राउज़र में खोली जा रही है।"
                            } else {
                                "ब्राउज़र नहीं खुल सका — कृपया shriramnag/CineVoice-AI खोलें।"
                            }
                        }
                    )
                    CinemaCapsuleButton(
                        text = if (testing) "जाँच जारी..." else "Test Connection",
                        style = CapsuleStyle.GHOST,
                        enabled = !testing,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            testing = true
                            statusText = "Colab लिंक जाँचा जा रहा है..."
                            isError = false
                            scope.launch {
                                val res = ColabVoiceBridgeManager.testConnection(colabUrl)
                                testing = false
                                isError = !res.ok
                                statusText = res.messageHi
                            }
                        }
                    )
                }

                if (statusText.isNotBlank() || liveProgress.isNotBlank()) {
                    val shownText = statusText.ifBlank { liveProgress }
                    val tone = if (isError && statusText.isNotBlank()) CinemaUiPalette.Red else CinemaUiPalette.Green
                    Text(
                        text = shownText,
                        color = tone,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(tone.copy(alpha = 0.11f))
                            .border(1.dp, tone.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }

                // Mandatory Shutdown Reminder Card
                Text(
                    text = "⚠️ काम पूरा होने पर Colab में Runtime → Disconnect and delete runtime दबाएँ और ऊपर का स्विच वापस OFF कर दें। (आउटपुट: Download/CineCode-Voices/)",
                    color = CinemaUiPalette.Amber,
                    fontSize = 10.5.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CinemaUiPalette.Amber.copy(alpha = 0.10f))
                        .border(1.dp, CinemaUiPalette.Amber.copy(alpha = 0.32f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            // Footer actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CinemaCapsuleButton(
                    text = "बंद करें",
                    style = CapsuleStyle.GHOST,
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss
                )
                CinemaCapsuleButton(
                    text = "सेव करें",
                    style = CapsuleStyle.GOLD,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val saved = ColabVoiceBridgeManager.save(context, enabled, colabUrl, voiceProfile)
                        saved.onSuccess {
                            isError = false
                            statusText = "सेटिंग सुरक्षित सेव हो गई!"
                            onSaved()
                            onDismiss()
                        }.onFailure { err ->
                            isError = true
                            statusText = err.message ?: "सेव करने में त्रुटि।"
                        }
                    }
                )
            }
        }
    }
}
