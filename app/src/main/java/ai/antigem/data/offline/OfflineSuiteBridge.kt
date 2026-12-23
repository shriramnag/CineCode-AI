package ai.antigem.data.offline

import android.content.Context
import android.system.Os
import ai.antigem.data.local.LocalEnvironmentManager
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class OfflineApiKeySpec(
    val envKey: String,
    val label: String,
    val providerName: String,
)

data class OfflineKeyStatus(
    val spec: OfflineApiKeySpec,
    val configured: Boolean,
    val masked: String,
)

data class OfflineSuiteStatus(
    val found: Boolean,
    val suiteDirPath: String,
    val forceOffline: Boolean,
    val badge: String,
    val localModelLabel: String,
    val activeProviderName: String,
    val keys: List<OfflineKeyStatus>,
    val message: String = "",
)

data class OfflineActionResult(
    val ok: Boolean,
    val status: OfflineSuiteStatus,
    val error: String = "",
)

/**
 * Isolated Android bridge for `cinecode_ai_fallback/` (`feature/offline-suite-v1-0-2`).
 * Does NOT touch `MyraaApiFallbackManager` or any locked agent backends.
 */
object OfflineSuiteBridge {
    val ALLOWED_KEYS: List<OfflineApiKeySpec> = listOf(
        OfflineApiKeySpec("GEMINI_API_KEY", "Google AI Studio (Gemini)", "Google AI Studio"),
        OfflineApiKeySpec("GROQ_API_KEY", "Groq", "Groq"),
        OfflineApiKeySpec("CEREBRAS_API_KEY", "Cerebras", "Cerebras"),
        OfflineApiKeySpec("OPENROUTER_API_KEY", "OpenRouter", "OpenRouter"),
        OfflineApiKeySpec("GITHUB_TOKEN", "GitHub Token", "GitHub Models"),
        OfflineApiKeySpec("MISTRAL_API_KEY", "Mistral", "Mistral"),
    )
    private val ALLOWED_KEY_SET = ALLOWED_KEYS.map { it.envKey }.toSet()

    private fun isoNowUtc(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

    fun findSuiteDir(context: Context): File? {
        val home = LocalEnvironmentManager.getHomeDir(context)
        val candidates = listOf(
            File(home, ".gemini/antigravity-cli/scratch/CineCode-AI/cinecode_ai_fallback"),
            File(home, "projects/CineCode-AI/cinecode_ai_fallback"),
            File(home, "CineCode-AI/cinecode_ai_fallback"),
        )
        return candidates.firstOrNull { File(it, "smart_ai_orchestrator.py").isFile }
    }

    fun maskSecret(value: String): String {
        val clean = value.trim()
        if (clean.isEmpty()) return ""
        if (clean.length <= 8) return "****"
        return "${clean.take(4)}...${clean.takeLast(4)}"
    }

    private fun unquoteEnvValue(raw: String): String {
        val v = raw.trim()
        return if (v.length >= 2 && v.first() == v.last() && (v.first() == '"' || v.first() == '\'')) {
            v.substring(1, v.length - 1)
        } else {
            v
        }
    }

    private fun formatEnvValue(value: String): String {
        if (value.isEmpty()) return ""
        val needsQuotes = value.any { it.isWhitespace() || it == '#' || it == '"' || it == '\'' }
        if (!needsQuotes) return value
        val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
        return "\"$escaped\""
    }

    private fun atomicWritePrivate(file: File, content: String) {
        val parent = file.parentFile ?: throw IllegalArgumentException("Invalid file path: $file")
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, ".${file.name}.tmp.${System.nanoTime()}")
        try {
            tmp.writeText(content, Charsets.UTF_8)
            runCatching { Os.chmod(tmp.absolutePath, 384) } // 0600 octal
            if (!tmp.renameTo(file)) {
                file.writeText(content, Charsets.UTF_8)
                runCatching { Os.chmod(file.absolutePath, 384) }
                tmp.delete()
            } else {
                runCatching { Os.chmod(file.absolutePath, 384) }
            }
        } catch (e: Throwable) {
            runCatching { tmp.delete() }
            throw e
        }
    }

    fun readAllowedKeys(envFile: File): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        ALLOWED_KEYS.forEach { out[it.envKey] = "" }
        if (!envFile.isFile) return out
        envFile.readLines(Charsets.UTF_8).forEach { line ->
            var s = line.trim()
            if (s.isEmpty() || s.startsWith("#")) return@forEach
            if (s.startsWith("export ")) s = s.removePrefix("export ").trim()
            val eq = s.indexOf('=')
            if (eq <= 0) return@forEach
            val k = s.substring(0, eq).trim()
            if (k in ALLOWED_KEY_SET) {
                out[k] = unquoteEnvValue(s.substring(eq + 1))
            }
        }
        return out
    }

    fun resolveLocalModelLabel(suiteDir: File): String {
        val active = File(suiteDir, "models/active.gguf")
        val name = runCatching {
            if (active.exists()) active.canonicalFile.name.lowercase(Locale.US) else ""
        }.getOrDefault("")
        return when {
            name.contains("0.5b") -> "Qwen 0.5B"
            name.contains("1.5b") -> "Qwen 1.5B"
            name.contains("3b") -> "Qwen 3B"
            else -> "Qwen 0.5B"
        }
    }

    fun readForceOffline(suiteDir: File): Boolean {
        val file = File(suiteDir, "config/mode_state.json")
        if (!file.isFile) return false
        return runCatching {
            JSONObject(file.readText(Charsets.UTF_8)).optBoolean("force_offline", false)
        }.getOrDefault(false)
    }

    fun readStatus(context: Context): OfflineSuiteStatus {
        val dir = findSuiteDir(context)
        if (dir == null) {
            val expected = File(
                LocalEnvironmentManager.getHomeDir(context),
                ".gemini/antigravity-cli/scratch/CineCode-AI/cinecode_ai_fallback",
            ).absolutePath
            return OfflineSuiteStatus(
                found = false,
                suiteDirPath = expected,
                forceOffline = false,
                badge = "● Offline: Not Found",
                localModelLabel = "Qwen 0.5B",
                activeProviderName = "",
                keys = ALLOWED_KEYS.map { OfflineKeyStatus(it, false, "") },
                message = "cinecode_ai_fallback folder not found yet.",
            )
        }
        val forceOffline = readForceOffline(dir)
        val localLabel = resolveLocalModelLabel(dir)
        val rawKeys = readAllowedKeys(File(dir, ".env"))
        val keyStatuses = ALLOWED_KEYS.map { spec ->
            val v = rawKeys[spec.envKey].orEmpty()
            OfflineKeyStatus(spec = spec, configured = v.isNotBlank(), masked = maskSecret(v))
        }
        val activeOnline = keyStatuses.firstOrNull { it.configured }?.spec?.providerName.orEmpty()
        val badge = when {
            forceOffline -> "● Offline: $localLabel"
            activeOnline.isNotEmpty() -> "● Online: $activeOnline"
            else -> "● Online: No API Key"
        }
        return OfflineSuiteStatus(
            found = true,
            suiteDirPath = dir.absolutePath,
            forceOffline = forceOffline,
            badge = badge,
            localModelLabel = localLabel,
            activeProviderName = activeOnline,
            keys = keyStatuses,
        )
    }

    private fun runScript(context: Context, suiteDir: File, scriptName: String): Pair<Boolean, String> {
        val script = File(suiteDir, scriptName)
        if (!script.isFile) return false to "Script not found: $scriptName"
        val bash = File(LocalEnvironmentManager.getPrefixDir(context), "bin/bash").takeIf { it.isFile }?.absolutePath
            ?: "bash"
        return runCatching {
            val proc = ProcessBuilder(bash, script.absolutePath)
                .directory(suiteDir)
                .redirectErrorStream(true)
                .start()
            val finished = proc.waitFor(25, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return false to "$scriptName timed out"
            }
            val output = proc.inputStream.bufferedReader().use { it.readText() }.takeLast(400)
            (proc.exitValue() == 0) to output
        }.getOrElse { e ->
            false to (e.message ?: "Failed to run $scriptName")
        }
    }

    fun setForceOffline(context: Context, forceOffline: Boolean): OfflineActionResult {
        val dir = findSuiteDir(context) ?: return OfflineActionResult(false, readStatus(context), "Suite directory missing")
        val stateFile = File(dir, "config/mode_state.json")
        val json = JSONObject()
            .put("force_offline", forceOffline)
            .put("updated_at", isoNowUtc())
            .toString(2) + "\n"
        runCatching { atomicWritePrivate(stateFile, json) }.onFailure { e ->
            return OfflineActionResult(false, readStatus(context), e.message ?: "Failed to save mode_state.json")
        }
        val scriptName = if (forceOffline) "start_ai.sh" else "stop_ai.sh"
        val (ok, out) = runScript(context, dir, scriptName)
        return OfflineActionResult(
            ok = ok,
            status = readStatus(context),
            error = if (ok) "" else out.ifBlank { "$scriptName failed" },
        )
    }

    fun saveApiKeys(context: Context, updates: Map<String, String>, keepExistingOnBlank: Boolean = true): OfflineActionResult {
        val dir = findSuiteDir(context) ?: return OfflineActionResult(false, readStatus(context), "Suite directory missing")
        val cleanUpdates = LinkedHashMap<String, String>()
        for ((k, raw) in updates) {
            val key = k.trim()
            if (key !in ALLOWED_KEY_SET) {
                return OfflineActionResult(false, readStatus(context), "Unsupported key: $key")
            }
            if (raw.contains('\n') || raw.contains('\r') || raw.contains('\u0000')) {
                return OfflineActionResult(false, readStatus(context), "Invalid characters in $key")
            }
            val value = raw.trim()
            if (keepExistingOnBlank && value.isEmpty()) continue
            cleanUpdates[key] = value
        }
        val envFile = File(dir, ".env")
        val existingLines = if (envFile.isFile) envFile.readLines(Charsets.UTF_8) else emptyList()
        val seen = HashSet<String>()
        val newLines = ArrayList<String>(existingLines.size + cleanUpdates.size)
        for (line in existingLines) {
            val trimmed = line.trim()
            val prefix = if (trimmed.startsWith("export ")) "export " else ""
            val body = if (prefix.isNotEmpty()) trimmed.removePrefix("export ").trim() else trimmed
            val eq = body.indexOf('=')
            if (body.isEmpty() || body.startsWith("#") || eq <= 0) {
                newLines.add(line)
                continue
            }
            val key = body.substring(0, eq).trim()
            val replacement = cleanUpdates[key]
            if (replacement != null) {
                newLines.add("$prefix$key=${formatEnvValue(replacement)}")
                seen.add(key)
            } else {
                newLines.add(line)
            }
        }
        for (spec in ALLOWED_KEYS) {
            val replacement = cleanUpdates[spec.envKey]
            if (replacement != null && spec.envKey !in seen) {
                newLines.add("${spec.envKey}=${formatEnvValue(replacement)}")
            }
        }
        val content = newLines.joinToString("\n").trimEnd('\n') + "\n"
        return runCatching {
            atomicWritePrivate(envFile, content)
            OfflineActionResult(true, readStatus(context))
        }.getOrElse { e ->
            OfflineActionResult(false, readStatus(context), e.message ?: "Failed to update .env")
        }
    }
}
