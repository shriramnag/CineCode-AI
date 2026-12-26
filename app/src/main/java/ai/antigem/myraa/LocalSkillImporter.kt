package ai.antigem.myraa

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalEnvironmentManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Local Skill Importer & Backup Manager for CineCode-AI.
 *
 * Supports importing `.zip`, `SKILL.md`, `.md`, `.txt`, and `.json` files straight from the
 * phone (Settings -> Skills & Plugins, Chat [+] menu, or attachment chips).
 *
 * Safety & lightweight rules:
 *   - Strict 25 MB limit on BOTH raw input and total extracted ZIP bytes (zip-bomb safe).
 *   - Zip-Slip protection rejecting `..`, absolute paths, drive letters, backslashes, null bytes.
 *   - Maximum 500 entries per archive.
 *   - Master registry stored in `$HOME/.config/cinecode/local_skills/<id>/` with `meta.json`.
 *   - Active skills mirrored to Antigravity (`$HOME/.gemini/antigravity/skills/<id>/`) and
 *     OpenCode (`$HOME/.config/opencode/skills/<id>/`) so switching providers keeps every skill.
 *   - One-click `.zip` backup export to `Download/CineCode-Skills/`.
 */
object LocalSkillImporter {
    const val MAX_FILE_BYTES: Long = 25L * 1024L * 1024L
    const val MAX_ZIP_ENTRIES: Int = 500
    private const val MAX_EMBEDDED_PROMPT_CHARS = 60_000
    private const val META_FILE = "meta.json"
    private const val BACKUP_SUBDIR = "CineCode-Skills"

    val SUPPORTED_EXTENSIONS: Set<String> = setOf("zip", "md", "txt", "json", "ipynb")
    val CATEGORY_OPTIONS: List<Pair<String, String>> = listOf(
        "general" to "सामान्य",
        "horror" to "हॉरर",
        "mythology" to "महापौराणिक",
        "crime" to "क्राइम",
        "editing" to "एडिटिंग",
        "voice" to "वॉइस",
        "documentary" to "डॉक्यूमेंट्री",
        "coding" to "कोडिंग"
    )

    data class SkillPreview(
        val stagingId: String,
        val stagingDir: File,
        val suggestedId: String,
        val name: String,
        val description: String,
        val category: String,
        val sourceFileName: String,
        val fileCount: Int,
        val totalBytes: Long,
        val hasExistingLocal: Boolean,
        val generatedSkillMd: Boolean
    )

    data class InstalledLocalSkill(
        val id: String,
        val name: String,
        val description: String,
        val category: String,
        val sourceFileName: String,
        val fileCount: Int,
        val sizeBytes: Long,
        val enabled: Boolean,
        val createdAt: String
    )

    fun isSupportedFileName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in SUPPORTED_EXTENSIONS
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    private fun homeDir(context: Context): File = LocalEnvironmentManager.getHomeDir(context)

    private fun registryRoot(context: Context): File =
        File(homeDir(context), ".config/cinecode/local_skills")

    private fun stagingParent(context: Context): File =
        File(context.cacheDir, "cinecode_skill_import_tmp")

    private fun mirrorRoots(context: Context): List<File> {
        val home = homeDir(context)
        return listOf(
            File(home, ".gemini/antigravity/skills"),
            File(home, ".config/opencode/skills")
        )
    }

    fun slugify(raw: String): String {
        val base = raw.lowercase(Locale.ROOT)
            .replace(Regex("\\.(zip|md|txt|json|ipynb)$"), "")
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
            .trim('-')
        return if (base.length >= 2) base else "skill-${UUID.randomUUID().toString().take(8)}"
    }

    private fun categoryLabel(code: String): String =
        CATEGORY_OPTIONS.firstOrNull { it.first == code }?.second ?: "सामान्य"

    private fun guessCategory(text: String): String {
        val low = text.lowercase(Locale.ROOT)
        return when {
            listOf("horror", "bhoot", "ghost", "haunted", "scary", "हॉरर", "भूत").any { it in low } -> "horror"
            listOf("myth", "mahapauranik", "puran", "shiv", "shiva", "ram", "krishna", "mahabharat", "पौराणिक", "महापुराण").any { it in low } -> "mythology"
            listOf("crime", "dossier", "murder", "mystery", "investigation", "क्राइम").any { it in low } -> "crime"
            listOf("voice", "tts", "arushi", "kiki", "clone", "narration", "वॉइस").any { it in low } -> "voice"
            listOf("doc", "documentary", "history", "इतिहास").any { it in low } -> "documentary"
            listOf("video", "edit", "ffmpeg", "motion", "caption", "puppet", "anime", "एडिट").any { it in low } -> "editing"
            listOf("code", "kotlin", "python", "debug", "git", "android", "कोड").any { it in low } -> "coding"
            else -> "general"
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri, fallback: String = "skill.md"): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = c.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            }
        }
        val seg = uri.lastPathSegment?.substringAfterLast('/')
        return if (!seg.isNullOrBlank()) seg else fallback
    }

    private fun sanitizeFileName(name: String): String {
        val clean = name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F]"), "")
            .trim()
        return if (clean.isBlank() || clean == "." || clean == "..") "skill_file.txt" else clean
    }

    /**
     * Copies [input] to [dest] while strictly enforcing [MAX_FILE_BYTES].
     */
    private fun copyStreamWithLimit(input: InputStream, dest: File, maxBytes: Long): Long {
        var total = 0L
        val buf = ByteArray(16 * 1024)
        BufferedOutputStream(FileOutputStream(dest)).use { out ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException("फ़ाइल 25 MB सीमा से बड़ी है। कृपया छोटी फ़ाइल चुनें।")
                }
                out.write(buf, 0, read)
            }
        }
        return total
    }

    /**
     * Validates a ZIP entry path and returns a safe destination [File] under [destRoot],
     * or null if the entry is malicious or ignorable OS metadata.
     */
    private fun safeZipTarget(destRoot: File, rawEntryName: String): File? {
        if (rawEntryName.contains('\u0000') || rawEntryName.contains('\\')) {
            throw SecurityException("असुरक्षित ZIP पाथ मिला (invalid character)।")
        }
        val normalized = rawEntryName.trimStart()
        if (normalized.isEmpty()) return null
        if (normalized.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(normalized)) {
            throw SecurityException("असुरक्षित ZIP पाथ मिला (absolute path)।")
        }
        val parts = normalized.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        if (parts.any { it == ".." }) {
            throw SecurityException("असुरक्षित ZIP पाथ मिला (Zip-Slip रोका गया)।")
        }
        if (parts[0] == "__MACOSX" || parts.last() == ".DS_Store") return null

        val target = File(destRoot, parts.joinToString(File.separator))
        val rootCanonical = destRoot.canonicalPath
        val targetCanonical = target.canonicalPath
        if (targetCanonical != rootCanonical && !targetCanonical.startsWith(rootCanonical + File.separator)) {
            throw SecurityException("असुरक्षित ZIP पाथ मिला (root से बाहर)।")
        }
        return target
    }

    private fun extractZipSafely(zipFile: File, destDir: File): Pair<Int, Long> {
        destDir.mkdirs()
        var entryCount = 0
        var fileCount = 0
        var totalExtracted = 0L
        val buf = ByteArray(16 * 1024)

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            while (true) {
                val entry: ZipEntry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw IllegalArgumentException("ZIP में $MAX_ZIP_ENTRIES से अधिक फ़ाइलें हैं।")
                }
                val target = safeZipTarget(destDir, entry.name)
                if (target == null) {
                    zis.closeEntry()
                    continue
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    BufferedOutputStream(FileOutputStream(target)).use { out ->
                        while (true) {
                            val read = zis.read(buf)
                            if (read <= 0) break
                            totalExtracted += read
                            if (totalExtracted > MAX_FILE_BYTES) {
                                throw IllegalArgumentException("ZIP खोलने पर साइज़ 25 MB सीमा पार कर रहा है (सुरक्षा कारण से रोका गया)।")
                            }
                            out.write(buf, 0, read)
                        }
                    }
                    fileCount++
                }
                zis.closeEntry()
            }
        }
        if (fileCount == 0) {
            throw IllegalArgumentException("ZIP फ़ाइल के अंदर कोई वैध स्किल फ़ाइल नहीं मिली।")
        }
        return fileCount to totalExtracted
    }

    /** If a ZIP wrapped everything inside a single top directory, unwrap it into [dir]. */
    private fun unwrapSingleRootFolder(dir: File): File {
        val children = dir.listFiles()?.filter { it.name != "__MACOSX" && it.name != ".DS_Store" }.orEmpty()
        if (children.size == 1 && children[0].isDirectory) {
            return children[0]
        }
        return dir
    }

    private fun parseFrontmatter(text: String): Triple<String?, String?, String?> {
        val lines = text.replace("\r\n", "\n").split('\n')
        if (lines.firstOrNull()?.trim() != "---") return Triple(null, null, null)
        val end = lines.drop(1).indexOfFirst { it.trim() == "---" }
        if (end < 0) return Triple(null, null, null)
        var name: String? = null
        var desc: String? = null
        var cat: String? = null
        for (line in lines.subList(1, 1 + end)) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val k = line.substring(0, idx).trim().lowercase(Locale.ROOT)
            val v = line.substring(idx + 1).trim().trim('"', '\'')
            if (v.isEmpty()) continue
            when (k) {
                "name", "title" -> if (name == null) name = v
                "description", "desc", "summary" -> if (desc == null) desc = v
                "category", "tag" -> if (cat == null) cat = v.lowercase(Locale.ROOT)
            }
        }
        return Triple(name, desc, cat)
    }

    private fun buildSkillMd(name: String, description: String, category: String, sourceFile: String, body: String): String {
        val safeName = name.replace("\"", "'").replace('\n', ' ').trim()
        val safeDesc = description.replace("\"", "'").replace('\n', ' ').trim()
        val clippedBody = if (body.length > MAX_EMBEDDED_PROMPT_CHARS) {
            body.take(MAX_EMBEDDED_PROMPT_CHARS) + "\n\n... (पूर्ण सामग्री इसी फ़ोल्डर में `$sourceFile` फ़ाइल में सुरक्षित है।)\n"
        } else {
            body
        }
        return buildString {
            appendLine("---")
            appendLine("name: \"$safeName\"")
            appendLine("description: \"$safeDesc\"")
            appendLine("category: \"$category\"")
            appendLine("source: \"$sourceFile\"")
            appendLine("---")
            appendLine()
            appendLine("# $safeName")
            appendLine()
            appendLine(safeDesc)
            appendLine()
            if (clippedBody.isNotBlank()) {
                appendLine(clippedBody)
            }
        }
    }

    private fun countFilesAndBytes(root: File): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        root.walkTopDown().forEach { f ->
            if (f.isFile && f.name != META_FILE) {
                count++
                bytes += f.length()
            }
        }
        return count to bytes
    }

    private fun findSkillMdFile(root: File): File? {
        val direct = File(root, "SKILL.md")
        if (direct.isFile) return direct
        return root.walkTopDown()
            .maxDepth(3)
            .firstOrNull { it.isFile && it.name.equals("SKILL.md", ignoreCase = true) }
    }

    suspend fun preparePreviewFromUri(context: Context, uri: Uri, fallbackName: String = ""): Result<SkillPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawName = sanitizeFileName(
                    if (fallbackName.isNotBlank()) fallbackName else resolveDisplayName(context, uri)
                )
                val stagingId = UUID.randomUUID().toString().take(12)
                val stagingBase = File(stagingParent(context), stagingId).apply { mkdirs() }
                val tempInput = File(stagingBase, rawName)
                try {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalArgumentException("चुनी गई फ़ाइल खोली नहीं जा सकी।")
                    stream.use { copyStreamWithLimit(it, tempInput, MAX_FILE_BYTES) }
                    buildPreviewFromLocalFile(context, stagingBase, tempInput, rawName)
                } catch (e: Throwable) {
                    stagingBase.deleteRecursively()
                    throw e
                }
            }
        }

    suspend fun preparePreviewFromAttachment(
        context: Context,
        path: String,
        localUri: String?,
        fallbackName: String
    ): Result<SkillPreview> = withContext(Dispatchers.IO) {
        val cleanName = sanitizeFileName(
            fallbackName.ifBlank { path.substringAfterLast('/') }
        )
        if (path.isNotBlank()) {
            val f = File(path)
            if (f.isFile && f.canRead()) {
                return@withContext runCatching {
                    if (f.length() > MAX_FILE_BYTES) {
                        throw IllegalArgumentException("फ़ाइल 25 MB सीमा से बड़ी है।")
                    }
                    val stagingId = UUID.randomUUID().toString().take(12)
                    val stagingBase = File(stagingParent(context), stagingId).apply { mkdirs() }
                    val tempInput = File(stagingBase, cleanName)
                    try {
                        FileInputStream(f).use { copyStreamWithLimit(it, tempInput, MAX_FILE_BYTES) }
                        buildPreviewFromLocalFile(context, stagingBase, tempInput, cleanName)
                    } catch (e: Throwable) {
                        stagingBase.deleteRecursively()
                        throw e
                    }
                }
            }
        }
        if (!localUri.isNullOrBlank()) {
            return@withContext preparePreviewFromUri(context, Uri.parse(localUri), cleanName)
        }
        Result.failure(IllegalArgumentException("अटैच की गई फ़ाइल का स्थान नहीं मिला।"))
    }

    private fun buildPreviewFromLocalFile(
        context: Context,
        stagingBase: File,
        tempInput: File,
        displayName: String
    ): SkillPreview {
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext !in SUPPORTED_EXTENSIONS) {
            throw IllegalArgumentException("केवल .zip, SKILL.md, .md, .txt, .json और .ipynb फ़ाइलें समर्थित हैं।")
        }

        val contentDir = File(stagingBase, "content").apply { mkdirs() }
        var generated = false
        var name = displayName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
            .ifBlank { "New Skill" }
        var desc = "लोकल फ़ाइल ($displayName) से इम्पोर्ट की गई CineCode-AI स्किल।"
        var category = guessCategory(displayName)

        if (ext == "zip") {
            val extractDir = File(stagingBase, "extract")
            extractZipSafely(tempInput, extractDir)
            val unwrapped = unwrapSingleRootFolder(extractDir)
            unwrapped.copyRecursively(contentDir, overwrite = true)
            extractDir.deleteRecursively()

            val skillMd = findSkillMdFile(contentDir)
            if (skillMd != null) {
                val mdText = runCatching { skillMd.readText(StandardCharsets.UTF_8) }.getOrDefault("")
                val (fmName, fmDesc, fmCat) = parseFrontmatter(mdText)
                if (!fmName.isNullOrBlank()) name = fmName
                if (!fmDesc.isNullOrBlank()) desc = fmDesc
                category = fmCat?.takeIf { c -> CATEGORY_OPTIONS.any { it.first == c } }
                    ?: guessCategory("$displayName $name $desc ${mdText.take(600)}")
                if (skillMd.parentFile != contentDir) {
                    val destRootMd = File(contentDir, "SKILL.md")
                    if (!destRootMd.exists()) skillMd.copyTo(destRootMd)
                }
            } else {
                generated = true
                val firstText = contentDir.walkTopDown()
                    .firstOrNull { it.isFile && it.extension.lowercase(Locale.ROOT) in setOf("md", "txt", "json") }
                val sample = firstText?.let { runCatching { it.readText(StandardCharsets.UTF_8).take(1500) }.getOrDefault("") }.orEmpty()
                category = guessCategory("$displayName $name $sample")
                desc = "ZIP पैक ($displayName) से तैयार स्किल।"
            }
        } else {
            val rawText = runCatching { tempInput.readText(StandardCharsets.UTF_8) }.getOrDefault("")
            val destOriginal = File(contentDir, displayName)
            tempInput.copyTo(destOriginal, overwrite = true)

            if (ext == "ipynb") {
                val nbObj = runCatching { JSONObject(rawText) }.getOrNull()
                    ?: throw IllegalArgumentException("नोटबुक (.ipynb) का JSON फ़ॉर्मैट सही नहीं है।")
                val cells = nbObj.optJSONArray("cells")
                    ?: throw IllegalArgumentException("यह वैध Jupyter/Kaggle नोटबुक नहीं है (`cells` नहीं मिला)।")
                category = "editing"
                desc = "Kaggle/Colab नोटबुक टेम्पलेट ($displayName) · ${cells.length()} सेल्स।"
                generated = true
            } else if (ext == "json") {
                val parsedObj = runCatching { JSONObject(rawText) }.getOrNull()
                if (parsedObj != null) {
                    parsedObj.optString("name").takeIf { it.isNotBlank() }?.let { name = it }
                    parsedObj.optString("title").takeIf { it.isNotBlank() }?.let { if (name.isBlank()) name = it }
                    parsedObj.optString("description").takeIf { it.isNotBlank() }?.let { desc = it }
                    parsedObj.optString("category").takeIf { it.isNotBlank() }?.let { c ->
                        val low = c.lowercase(Locale.ROOT)
                        if (CATEGORY_OPTIONS.any { it.first == low }) category = low
                    }
                } else {
                    // Validate JSON array syntax softly without crashing
                    runCatching { org.json.JSONArray(rawText) }.onFailure {
                        throw IllegalArgumentException("JSON फ़ाइल का फ़ॉर्मैट सही नहीं है।")
                    }
                }
                generated = true
                category = if (category == "general") guessCategory("$displayName $name $desc ${rawText.take(600)}") else category
            } else {
                // .md or .txt
                val (fmName, fmDesc, fmCat) = parseFrontmatter(rawText)
                if (!fmName.isNullOrBlank()) name = fmName
                if (!fmDesc.isNullOrBlank()) desc = fmDesc
                val firstHeading = rawText.lineSequence().firstOrNull { it.trimStart().startsWith("# ") }
                    ?.trimStart()?.removePrefix("# ")?.trim()
                if (fmName.isNullOrBlank() && !firstHeading.isNullOrBlank()) {
                    name = firstHeading.take(60)
                }
                category = fmCat?.takeIf { c -> CATEGORY_OPTIONS.any { it.first == c } }
                    ?: guessCategory("$displayName $name $desc ${rawText.take(800)}")

                if (ext == "md" && fmName != null && fmDesc != null) {
                    File(contentDir, "SKILL.md").writeText(rawText, StandardCharsets.UTF_8)
                    if (displayName.equals("SKILL.md", ignoreCase = true)) {
                        generated = false
                    }
                } else {
                    generated = true
                    desc = desc.ifBlank { "मास्टर प्रॉम्प्ट फ़ाइल ($displayName)।" }
                }
            }
        }

        tempInput.delete()
        val (files, totalBytes) = countFilesAndBytes(contentDir)
        val suggestedId = slugify(name)
        val hasExisting = File(registryRoot(context), suggestedId).isDirectory
        return SkillPreview(
            stagingId = stagingBase.name,
            stagingDir = contentDir,
            suggestedId = suggestedId,
            name = name.take(80),
            description = desc.take(260),
            category = category,
            sourceFileName = displayName,
            fileCount = files,
            totalBytes = totalBytes,
            hasExistingLocal = hasExisting,
            generatedSkillMd = generated
        )
    }

    suspend fun installPreparedSkill(
        context: Context,
        preview: SkillPreview,
        customName: String,
        customDescription: String,
        category: String
    ): Result<InstalledLocalSkill> = withContext(Dispatchers.IO) {
        runCatching {
            val finalName = customName.trim().ifBlank { preview.name }.take(80)
            val finalDesc = customDescription.trim().ifBlank { preview.description }.take(300)
            val finalCat = category.takeIf { c -> CATEGORY_OPTIONS.any { it.first == c } } ?: "general"
            val id = slugify(finalName)

            val masterRoot = registryRoot(context).apply { mkdirs() }
            val dest = File(masterRoot, id)
            if (dest.exists()) dest.deleteRecursively()
            dest.mkdirs()

            preview.stagingDir.copyRecursively(dest, overwrite = true)

            // Also store uploaded Kaggle/Colab `.ipynb` templates cleanly in `$HOME/.config/cinecode/kaggle_notebooks/`
            val srcExt = preview.sourceFileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (srcExt == "ipynb") {
                val srcNb = File(dest, preview.sourceFileName)
                if (srcNb.isFile) {
                    val nbDir = File(homeDir(context), ".config/cinecode/kaggle_notebooks").apply { mkdirs() }
                    srcNb.copyTo(File(nbDir, "$id.ipynb"), overwrite = true)
                }
            }

            // Guarantee SKILL.md exists at root
            val skillMd = File(dest, "SKILL.md")
            if (!skillMd.isFile) {
                val srcFile = File(dest, preview.sourceFileName)
                val body = if (srcFile.isFile && srcFile.extension.lowercase(Locale.ROOT) in setOf("md", "txt", "json")) {
                    val raw = runCatching { srcFile.readText(StandardCharsets.UTF_8) }.getOrDefault("")
                    if (srcFile.extension.lowercase(Locale.ROOT) == "json") "```json\n$raw\n```" else raw
                } else {
                    val listText = dest.walkTopDown()
                        .filter { it.isFile && it.name != META_FILE }
                        .take(30)
                        .joinToString("\n") { "- `${it.relativeTo(dest).path}`" }
                    "यह स्किल `${preview.sourceFileName}` से जोड़ी गई है।\n\n### शामिल फ़ाइलें\n$listText"
                }
                skillMd.writeText(buildSkillMd(finalName, finalDesc, finalCat, preview.sourceFileName, body), StandardCharsets.UTF_8)
            }

            val (fileCount, sizeBytes) = countFilesAndBytes(dest)
            val createdAt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            val installed = InstalledLocalSkill(
                id = id,
                name = finalName,
                description = finalDesc,
                category = finalCat,
                sourceFileName = preview.sourceFileName,
                fileCount = fileCount,
                sizeBytes = sizeBytes,
                enabled = true,
                createdAt = createdAt
            )
            writeMeta(dest, installed)
            syncToAgents(context, installed)
            discardPreview(preview)
            installed
        }
    }

    fun discardPreview(preview: SkillPreview?) {
        if (preview == null) return
        runCatching { preview.stagingDir.parentFile?.deleteRecursively() }
    }

    private fun writeMeta(skillDir: File, skill: InstalledLocalSkill) {
        val obj = JSONObject()
            .put("id", skill.id)
            .put("name", skill.name)
            .put("description", skill.description)
            .put("category", skill.category)
            .put("sourceFileName", skill.sourceFileName)
            .put("fileCount", skill.fileCount)
            .put("sizeBytes", skill.sizeBytes)
            .put("enabled", skill.enabled)
            .put("createdAt", skill.createdAt)
        File(skillDir, META_FILE).writeText(obj.toString(2), StandardCharsets.UTF_8)
    }

    private fun readMeta(skillDir: File): InstalledLocalSkill? {
        val f = File(skillDir, META_FILE)
        if (!f.isFile) return null
        return runCatching {
            val obj = JSONObject(f.readText(StandardCharsets.UTF_8))
            InstalledLocalSkill(
                id = obj.optString("id", skillDir.name),
                name = obj.optString("name", skillDir.name),
                description = obj.optString("description", ""),
                category = obj.optString("category", "general"),
                sourceFileName = obj.optString("sourceFileName", ""),
                fileCount = obj.optInt("fileCount", 1),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                enabled = obj.optBoolean("enabled", true),
                createdAt = obj.optString("createdAt", "")
            )
        }.getOrNull()
    }

    private fun syncToAgents(context: Context, skill: InstalledLocalSkill) {
        val master = File(registryRoot(context), skill.id)
        for (root in mirrorRoots(context)) {
            val mirror = File(root, skill.id)
            if (skill.enabled && master.isDirectory) {
                root.mkdirs()
                if (mirror.exists()) mirror.deleteRecursively()
                master.copyRecursively(mirror, overwrite = true)
                File(mirror, META_FILE).delete()
            } else {
                if (mirror.exists()) mirror.deleteRecursively()
            }
        }
    }

    fun listLocalSkills(context: Context): List<InstalledLocalSkill> {
        val root = registryRoot(context)
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { readMeta(it) }
            ?.sortedByDescending { it.createdAt }
            .orEmpty()
    }

    suspend fun setSkillEnabled(context: Context, id: String, enabled: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeId = slugify(id)
                val dir = File(registryRoot(context), safeId)
                val cur = readMeta(dir) ?: throw IllegalArgumentException("स्किल नहीं मिली: $id")
                val updated = cur.copy(enabled = enabled)
                writeMeta(dir, updated)
                syncToAgents(context, updated)
            }
        }

    suspend fun deleteLocalSkill(context: Context, id: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeId = slugify(id)
                val dir = File(registryRoot(context), safeId)
                if (dir.canonicalPath.startsWith(registryRoot(context).canonicalPath + File.separator)) {
                    dir.deleteRecursively()
                }
                for (root in mirrorRoots(context)) {
                    val mirror = File(root, safeId)
                    if (mirror.canonicalPath.startsWith(root.canonicalPath + File.separator) && mirror.exists()) {
                        mirror.deleteRecursively()
                    }
                }
            }
        }

    /**
     * Exports all locally imported skills as one `.zip` archive into `Download/CineCode-Skills/`.
     */
    suspend fun exportBackupZip(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val root = registryRoot(context)
            val skills = listLocalSkills(context)
            if (skills.isEmpty() || !root.isDirectory) {
                throw IllegalStateException("बैकअप लेने के लिए अभी कोई लोकल स्किल जोड़ी नहीं गई है।")
            }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val zipName = "cinecode-skills-backup-$stamp.zip"
            val tmpZip = File(context.cacheDir, zipName)
            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpZip))).use { zos ->
                    root.walkTopDown().filter { it.isFile }.forEach { f ->
                        val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
                        zos.putNextEntry(ZipEntry(rel))
                        BufferedInputStream(FileInputStream(f)).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, zipName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_SUBDIR")
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("Download/CineCode-Skills में फ़ाइल नहीं बन सकी।")
                    resolver.openOutputStream(uri)?.use { out ->
                        BufferedInputStream(FileInputStream(tmpZip)).use { it.copyTo(out) }
                    } ?: throw IllegalStateException("बैकअप फ़ाइल में लिखना विफल रहा।")
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        BACKUP_SUBDIR
                    ).apply { mkdirs() }
                    tmpZip.copyTo(File(dir, zipName), overwrite = true)
                }
                "Download/$BACKUP_SUBDIR/$zipName (${skills.size} स्किल्स)"
            } finally {
                tmpZip.delete()
            }
        }
    }
}

private val SkillBg = Color(0xFF0B0E16)
private val SkillCard = Color(0xFF141926)
private val SkillBorder = Color(0xFF263044)
private val SkillGold = Color(0xFFF5A623)
private val SkillAmber = Color(0xFFD97706)
private val SkillCyan = Color(0xFF38BDF8)
private val SkillGreen = Color(0xFF34D399)
private val SkillRed = Color(0xFFF87171)
private val SkillText = Color(0xFFF4F6FB)
private val SkillMuted = Color(0xFF9AA4B8)
private val SkillDarkInk = Color(0xFF0B0E16)

/**
 * Compact Settings card shown at the top of Settings -> Skills & Plugins -> Skills tab.
 */
@Composable
fun LocalSkillsManagerCard(onSkillsChanged: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var skills by remember { mutableStateOf(LocalSkillImporter.listLocalSkills(context)) }
    var showImportDialog by remember { mutableStateOf(false) }
    var isBackingUp by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    fun reload() {
        skills = LocalSkillImporter.listLocalSkills(context)
        onSkillsChanged()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SkillCard)
            .border(1.dp, SkillBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = SkillGold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "फ़ोन की लोकल स्किल्स (${skills.size})",
                    color = SkillText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = ".zip · SKILL.md · .ipynb · .md · .txt · .json (25 MB सीमा)",
                    color = SkillMuted,
                    fontSize = 11.sp
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(listOf(SkillGold, SkillAmber)))
                    .clickable { showImportDialog = true }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.UploadFile, null, tint = SkillDarkInk, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "फ़ोन से स्किल जोड़ें",
                    color = SkillDarkInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(SkillBg)
                    .border(1.dp, SkillCyan.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBackingUp) {
                        isBackingUp = true
                        feedback = ""
                        isError = false
                        scope.launch {
                            LocalSkillImporter.exportBackupZip(context)
                                .onSuccess { dest ->
                                    feedback = "बैकअप सेव: $dest"
                                    isError = false
                                }
                                .onFailure { err ->
                                    feedback = err.message ?: "बैकअप विफल रहा।"
                                    isError = true
                                }
                            isBackingUp = false
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isBackingUp) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = SkillCyan)
                } else {
                    Icon(Icons.Outlined.Backup, null, tint = SkillCyan, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "बैकअप (.zip)",
                    color = SkillCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        if (feedback.isNotBlank()) {
            Text(
                text = feedback,
                color = if (isError) SkillRed else SkillGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }

        skills.take(6).forEach { sk ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SkillBg)
                    .border(1.dp, SkillBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sk.name,
                        color = SkillText,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${sk.category} · ${sk.fileCount} फ़ाइलें · ${LocalSkillImporter.formatBytes(sk.sizeBytes)}",
                        color = SkillMuted,
                        fontSize = 10.5.sp,
                        maxLines = 1
                    )
                }
                Switch(
                    checked = sk.enabled,
                    onCheckedChange = { on ->
                        scope.launch {
                            LocalSkillImporter.setSkillEnabled(context, sk.id, on)
                            reload()
                        }
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = SkillDarkInk, checkedTrackColor = SkillGold)
                )
                IconButton(
                    onClick = {
                        scope.launch {
                            LocalSkillImporter.deleteLocalSkill(context, sk.id)
                            feedback = "हटाई गई: ${sk.name}"
                            isError = false
                            reload()
                        }
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = "हटाएँ", tint = SkillRed, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (skills.size > 6) {
            Text(
                text = "+ ${skills.size - 6} और लोकल स्किल्स सुरक्षित हैं (बैकअप में सभी शामिल होंगी)",
                color = SkillMuted,
                fontSize = 10.5.sp
            )
        }
    }

    if (showImportDialog) {
        LocalSkillImportDialog(
            onDismiss = { showImportDialog = false },
            onImported = { sk ->
                showImportDialog = false
                feedback = "जोड़ी गई: ${sk.name}"
                isError = false
                reload()
            }
        )
    }
}

/**
 * Self-contained Cinema Obsidian dialog to pick/preview/validate/install a local skill file.
 */
@Composable
fun LocalSkillImportDialog(
    initialUri: Uri? = null,
    initialPath: String? = null,
    initialName: String = "",
    onDismiss: () -> Unit,
    onImported: (LocalSkillImporter.InstalledLocalSkill) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<LocalSkillImporter.SkillPreview?>(null) }
    var nameInput by remember { mutableStateOf("") }
    var descInput by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("general") }
    var isBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }

    fun applyPreview(p: LocalSkillImporter.SkillPreview) {
        LocalSkillImporter.discardPreview(preview)
        preview = p
        nameInput = p.name
        descInput = p.description
        category = p.category
        errorMsg = ""
    }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            isBusy = true
            errorMsg = ""
            scope.launch {
                LocalSkillImporter.preparePreviewFromUri(context, uri)
                    .onSuccess { applyPreview(it) }
                    .onFailure { errorMsg = it.message ?: "फ़ाइल पढ़ने में समस्या आई।" }
                isBusy = false
            }
        }
    }

    LaunchedEffect(initialUri, initialPath) {
        if (!initialPath.isNullOrBlank() || initialUri != null) {
            isBusy = true
            errorMsg = ""
            val res = if (!initialPath.isNullOrBlank()) {
                LocalSkillImporter.preparePreviewFromAttachment(context, initialPath, initialUri?.toString(), initialName)
            } else {
                LocalSkillImporter.preparePreviewFromUri(context, initialUri!!, initialName)
            }
            res.onSuccess { applyPreview(it) }
                .onFailure { errorMsg = it.message ?: "अटैचमेंट पढ़ने में समस्या आई।" }
            isBusy = false
        }
    }

    Dialog(
        onDismissRequest = {
            LocalSkillImporter.discardPreview(preview)
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(SkillBg)
                .border(1.dp, SkillBorder, RoundedCornerShape(22.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, null, tint = SkillGold, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "लोकल स्किल जोड़ें",
                    color = SkillText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        LocalSkillImporter.discardPreview(preview)
                        onDismiss()
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "बंद करें", tint = SkillMuted, modifier = Modifier.size(18.dp))
                }
            }

            // Security badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SkillCard)
                    .border(1.dp, SkillBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Security, null, tint = SkillGreen, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "सुरक्षित जाँच: .zip / SKILL.md / .ipynb / .md / .txt / .json · अधिकतम 25 MB · Zip-Slip सुरक्षा चालू",
                    color = SkillMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            // Pick file button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SkillCard)
                    .border(1.dp, SkillGold.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .clickable(enabled = !isBusy) { docPicker.launch(arrayOf("*/*")) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.UploadFile, null, tint = SkillGold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (preview == null) "फ़ोन से स्किल फ़ाइल चुनें" else "दूसरी फ़ाइल चुनें (${preview!!.sourceFileName})",
                    color = SkillGold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isBusy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SkillGold)
                    Spacer(Modifier.width(8.dp))
                    Text("फ़ाइल की सुरक्षा जाँच चल रही है...", color = SkillMuted, fontSize = 12.sp)
                }
            }

            if (errorMsg.isNotBlank()) {
                Text(errorMsg, color = SkillRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            preview?.let { p ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SkillCard)
                        .border(1.dp, SkillBorder, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "प्रीव्यू: ${p.fileCount} फ़ाइलें · ${LocalSkillImporter.formatBytes(p.totalBytes)}",
                        color = SkillCyan,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (p.generatedSkillMd) {
                        Text(
                            text = "SKILL.md अपने आप सही फ़ॉर्मैट में तैयार किया जाएगा।",
                            color = SkillGreen,
                            fontSize = 11.sp
                        )
                    }
                    if (p.hasExistingLocal) {
                        Text(
                            text = "इस नाम की लोकल स्किल पहले से है — सेव करने पर वह अपडेट हो जाएगी।",
                            color = SkillGold,
                            fontSize = 11.sp
                        )
                    }
                }

                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("स्किल का नाम", color = SkillMuted, fontSize = 11.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SkillCard,
                        unfocusedContainerColor = SkillCard,
                        focusedBorderColor = SkillGold,
                        unfocusedBorderColor = SkillBorder,
                        focusedTextColor = SkillText,
                        unfocusedTextColor = SkillText,
                        cursorColor = SkillGold
                    )
                )

                OutlinedTextField(
                    value = descInput,
                    onValueChange = { descInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("संक्षिप्त विवरण", color = SkillMuted, fontSize = 11.5.sp) },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SkillCard,
                        unfocusedContainerColor = SkillCard,
                        focusedBorderColor = SkillGold,
                        unfocusedBorderColor = SkillBorder,
                        focusedTextColor = SkillText,
                        unfocusedTextColor = SkillText,
                        cursorColor = SkillGold
                    )
                )

                Text("कैटेगरी चुनें", color = SkillMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LocalSkillImporter.CATEGORY_OPTIONS.forEach { (code, label) ->
                        val active = category == code
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) SkillGold else SkillCard)
                                .border(1.dp, if (active) SkillGold else SkillBorder, RoundedCornerShape(10.dp))
                                .clickable { category = code }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (active) SkillDarkInk else SkillText,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(SkillCard)
                            .border(1.dp, SkillBorder, RoundedCornerShape(12.dp))
                            .clickable(enabled = !isBusy) {
                                LocalSkillImporter.discardPreview(preview)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("रद्द करें", color = SkillMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.horizontalGradient(listOf(SkillGold, SkillAmber)))
                            .clickable(enabled = !isBusy) {
                                isBusy = true
                                errorMsg = ""
                                scope.launch {
                                    LocalSkillImporter.installPreparedSkill(
                                        context = context,
                                        preview = p,
                                        customName = nameInput,
                                        customDescription = descInput,
                                        category = category
                                    ).onSuccess { installed ->
                                        preview = null
                                        onImported(installed)
                                    }.onFailure { err ->
                                        errorMsg = err.message ?: "स्किल सेव करने में त्रुटि आई।"
                                    }
                                    isBusy = false
                                }
                            }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Check, null, tint = SkillDarkInk, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("स्किल इंस्टॉल करें", color = SkillDarkInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
