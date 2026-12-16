package ai.antigem.myraa

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Topic-aware naming, MP4 metadata tagging (`-metadata title=...`), and re-editable project bundle helper
 * for CineCode-AI & MYRAA Video Studio.
 *
 * Ensures every rendered video, voiceover export, and `Downloads/CineCode-AI/` save carries the exact
 * user topic both in the filename (Topic first) and inside MP4 container metadata so external editors
 * and YouTube uploads automatically pick up the video's topic title.
 */
object CineCodeTopicNaming {

    private val GENERIC_TITLES = setOf(
        "cinecode video edit",
        "cinecode auto motion edit",
        "cinecode-ai",
        "cinecode video",
        "kinetic"
    )

    private val STRIP_INLINE_TAGS = Regex("""\[(?:behind|पीछे|count|गिनती):[^\]]+]|\*""", RegexOption.IGNORE_CASE)

    /**
     * Resolves a human-readable topic title from explicit input, edit plan title, script cue text, or clip filename.
     */
    fun resolveTopicTitle(
        explicitTopic: String? = null,
        planTitle: String? = null,
        scriptHint: String? = null,
        sourcePath: String? = null
    ): String {
        val t1 = explicitTopic?.trim().orEmpty()
        if (t1.isNotEmpty() && t1.lowercase(Locale.ROOT) !in GENERIC_TITLES) return t1

        val t2 = planTitle?.trim().orEmpty()
        if (t2.isNotEmpty() && t2.lowercase(Locale.ROOT) !in GENERIC_TITLES) return t2

        val cleanedScript = scriptHint?.replace(STRIP_INLINE_TAGS, " ")?.trim().orEmpty()
        if (cleanedScript.isNotEmpty()) {
            val words = cleanedScript.split(Regex("\\s+")).filter { it.isNotBlank() }.take(5)
            if (words.isNotEmpty()) return words.joinToString(" ").take(64).trimEnd('.', ',', ':', ';', '!', '?', '।')
        }

        val stem = sourcePath?.substringAfterLast('/')?.substringBeforeLast('.')?.trim().orEmpty()
        if (stem.isNotEmpty() && !stem.startsWith("final_") && !stem.startsWith("preview_")) {
            return stem.replace('_', ' ').trim().take(64)
        }

        return "CineCode-AI Video"
    }

    /**
     * Sanitizes a Unicode (Hindi Devanagari + English) topic for safe filenames while preserving combining matras (`\p{M}`).
     */
    fun sanitizeFileStem(rawTopic: String, maxLen: Int = 48): String {
        val cleaned = rawTopic.trim()
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}_-]+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '-', '.')
        val trimmed = cleaned.take(maxLen).trimEnd('_', '-', '.')
        return trimmed.ifBlank { "CineCode-AI_Video" }
    }

    /**
     * Builds the render filename putting Topic FIRST so file pickers, external video editors, and YouTube
     * immediately show the video topic.
     */
    fun buildTopicVideoFileName(
        topic: String,
        draft: Boolean = false,
        kinetic: Boolean = false,
        timestampTag: String? = null,
        extension: String = "mp4"
    ): String {
        val safeTopic = sanitizeFileStem(topic)
        val ext = extension.trim().trimStart('.').lowercase(Locale.ROOT).ifBlank { "mp4" }
        val modeTag = when {
            kinetic && draft -> "_Kinetic_Draft"
            kinetic -> "_Kinetic"
            draft -> "_Draft"
            else -> ""
        }
        val tsPart = timestampTag?.trim()?.takeIf { it.isNotEmpty() }?.let { "_$it" }.orEmpty()
        return "${safeTopic}${modeTag}_CineCode-AI$tsPart.$ext"
    }

    /**
     * Builds the Downloads/CineCode-AI DISPLAY_NAME with Topic first (preserving Hindi Devanagari letters & matras).
     */
    fun buildDownloadDisplayName(
        rawTitle: String,
        timestamp: String,
        extension: String = "mp4"
    ): String {
        val ext = extension.trim().trimStart('.').lowercase(Locale.ROOT).ifBlank { "mp4" }
        val cleanTitle = rawTitle.trim()
        val hasRealTopic = cleanTitle.isNotBlank() &&
            cleanTitle.lowercase(Locale.ROOT) !in GENERIC_TITLES &&
            !cleanTitle.startsWith("kinetic_", ignoreCase = true)
        return if (hasRealTopic) {
            val safe = sanitizeFileStem(cleanTitle, maxLen = 42)
            "${safe}_CineCode-AI_$timestamp.$ext"
        } else {
            val safe = sanitizeFileStem(cleanTitle, maxLen = 30)
            if (cleanTitle.isNotBlank()) "CineCode-AI_${safe}_$timestamp.$ext" else "CineCode-AI_$timestamp.$ext"
        }
    }

    /**
     * Standard MP4 metadata flags so external video editors and YouTube uploads receive the exact topic as Title.
     */
    fun buildFfmpegMetadataArgs(
        topic: String,
        comment: String = "Edited in CineCode-AI Video Studio (Voiceover + Footage)"
    ): List<String> {
        val cleanTopic = topic.trim().ifBlank { "CineCode-AI Video" }
        return listOf(
            "-metadata", "title=$cleanTopic",
            "-metadata", "artist=Shriram Nag",
            "-metadata", "album=CineCode-AI",
            "-metadata", "comment=$comment"
        )
    }

    fun topicWorkDir(baseWorkDir: File, topic: String): File {
        val safe = sanitizeFileStem(topic, maxLen = 40)
        return File(baseWorkDir, safe).apply { mkdirs() }
    }

    fun writeProjectBundleManifest(
        projectDir: File,
        topic: String,
        format: String,
        outputMp4Path: String,
        downloadsUri: String,
        sources: List<String>,
        voiceoverPath: String?,
        planPath: String? = null,
        notes: String = ""
    ): File {
        val obj = JSONObject().apply {
            put("topic", topic)
            put("format", format)
            put("outputMp4", outputMp4Path)
            put("downloadsUri", downloadsUri)
            put("sources", JSONArray(sources))
            put("voiceover", voiceoverPath.orEmpty())
            put("planPath", planPath.orEmpty())
            put("notes", notes)
            put("updatedAtMs", System.currentTimeMillis())
        }
        val out = File(projectDir, "topic_project.json")
        out.writeText(obj.toString(2))
        return out
    }
}
