package ai.antigem.myraa

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * Pure JVM-testable rules for chat-driven `save_skill` / `update_skill` / `load_skill`,
 * `.bak` rollback safety, and `lessons_learned` memory capture.
 *
 * ZERO Android or `org.json` dependencies so plain JUnit4 tests pass reliably on JVM stubs.
 */
object SkillSelfUpdateRules {
    const val MAX_LOADED_SKILL_CHARS = 6_000
    const val MAX_SAVED_SKILL_CHARS = 24_000
    const val MAX_LESSON_CHARS = 240
    const val LESSON_CATEGORY = "LESSON_LEARNED"

    private val SAFE_SLUG_REGEX = Regex("[^a-z0-9-]+")
    private val MULTI_DASH_REGEX = Regex("-+")

    /** Normalizes a skill name to a safe lowercase folder slug; returns null if unsafe/empty. */
    fun sanitizeSkillSlug(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.contains("..") || trimmed.contains('/') || trimmed.contains('\\')) return null
        val slug = trimmed
            .lowercase(Locale.ROOT)
            .replace('_', '-')
            .replace(' ', '-')
            .replace(SAFE_SLUG_REGEX, "")
            .replace(MULTI_DASH_REGEX, "-")
            .trim('-')
            .take(64)
        return slug.takeIf { it.isNotEmpty() }
    }

    /** Ensures every saved SKILL.md carries lightweight YAML frontmatter when missing. */
    fun ensureFrontmatter(slug: String, rawContent: String, description: String = ""): String {
        val body = rawContent.trim()
        if (body.startsWith("---\n") || body.startsWith("---\r\n")) {
            return body + "\n"
        }
        val cleanDesc = description.trim()
            .replace("\"", "'")
            .ifBlank { "CineCode-AI custom skill: $slug" }
            .take(180)
        return buildString {
            appendLine("---")
            appendLine("name: \"$slug\"")
            appendLine("description: \"$cleanDesc\"")
            appendLine("version: \"1.0.0\"")
            appendLine("---")
            appendLine()
            appendLine(body)
        }
    }

    /** Caps loaded skill content so 4 GB RAM phones & free model windows stay light. */
    fun truncateForContext(content: String, maxChars: Int = MAX_LOADED_SKILL_CHARS): String {
        if (content.length <= maxChars) return content
        return content.take(maxChars).trimEnd() + "\n\n[...truncated to keep context lightweight]"
    }

    /** Builds a stable deduplicated key for `lessons_learned` inside `MyraaMemoryStore`. */
    fun buildLessonKey(toolName: String): String {
        val safeTool = toolName.trim().lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_]+"), "_")
            .trim('_')
            .take(40)
            .ifBlank { "general" }
        return "lesson_$safeTool"
    }

    fun formatLessonText(toolName: String, failedReason: String, recoveryHint: String): String {
        val err = failedReason.replace(Regex("\\s+"), " ").trim().take(90)
        val fix = recoveryHint.replace(Regex("\\s+"), " ").trim().take(100)
        return "[$toolName] पहले त्रुटि: $err → समाधान: $fix".take(MAX_LESSON_CHARS)
    }
}

/**
 * Lightweight local `skills/<slug>/SKILL.md` self-update helper with mandatory `.bak` backup
 * before any overwrite and compact `lessons_learned` persistence in [MyraaMemoryStore].
 */
object SkillSelfUpdateManager {
    private const val SKILLS_DIR_NAME = "skills"

    private fun skillsRoot(baseDir: File): File = File(baseDir, SKILLS_DIR_NAME)

    fun saveSkill(
        baseDir: File,
        rawName: String,
        rawContent: String,
        description: String = ""
    ): String {
        val slug = SkillSelfUpdateRules.sanitizeSkillSlug(rawName)
            ?: return "ERROR: Invalid skill name '$rawName' (use simple letters, digits, or dashes; no path traversal)."
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) return "ERROR: Skill content cannot be blank."
        if (trimmed.length > SkillSelfUpdateRules.MAX_SAVED_SKILL_CHARS) {
            return "ERROR: Skill content exceeds ${SkillSelfUpdateRules.MAX_SAVED_SKILL_CHARS} chars limit."
        }
        val target = File(File(skillsRoot(baseDir), slug), "SKILL.md")
        if (target.exists()) {
            return "ERROR: Skill '$slug' already exists at ${target.path}. Use `update_skill` so a `.bak` backup is created first."
        }
        return runCatching {
            target.parentFile?.mkdirs()
            val formatted = SkillSelfUpdateRules.ensureFrontmatter(slug, trimmed, description)
            val tmp = File(target.parentFile, "SKILL.md.part")
            tmp.writeText(formatted, Charsets.UTF_8)
            tmp.renameTo(target)
            "Saved new skill '$slug' at ${target.path} (${formatted.length} chars)."
        }.getOrElse { "ERROR: ${it.message}" }
    }

    /** Always creates `SKILL.md.bak` before atomically replacing an existing skill file. */
    fun updateSkill(
        baseDir: File,
        rawName: String,
        rawContent: String,
        description: String = ""
    ): String {
        val slug = SkillSelfUpdateRules.sanitizeSkillSlug(rawName)
            ?: return "ERROR: Invalid skill name '$rawName'."
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) return "ERROR: Updated skill content cannot be blank."
        if (trimmed.length > SkillSelfUpdateRules.MAX_SAVED_SKILL_CHARS) {
            return "ERROR: Skill content exceeds ${SkillSelfUpdateRules.MAX_SAVED_SKILL_CHARS} chars limit."
        }
        val dir = File(skillsRoot(baseDir), slug)
        val target = File(dir, "SKILL.md")
        if (!target.exists()) {
            return saveSkill(baseDir, slug, trimmed, description)
        }
        val backup = File(dir, "SKILL.md.bak")
        return runCatching {
            val oldBytes = target.readBytes()
            val bakTmp = File(dir, "SKILL.md.bak.part")
            bakTmp.writeBytes(oldBytes)
            bakTmp.renameTo(backup)
            if (!backup.exists() || backup.length() != oldBytes.size.toLong()) {
                return@runCatching "ERROR: Backup verification failed; SKILL.md was NOT overwritten."
            }
            val formatted = SkillSelfUpdateRules.ensureFrontmatter(slug, trimmed, description)
            val tmp = File(dir, "SKILL.md.part")
            tmp.writeText(formatted, Charsets.UTF_8)
            tmp.renameTo(target)
            "Updated skill '$slug' (${oldBytes.size}B → ${formatted.toByteArray(Charsets.UTF_8).size}B). Backup saved at ${backup.path}."
        }.getOrElse { "ERROR: ${it.message}" }
    }

    /** Lazy on-demand skill loader: lists skill names when blank, else returns only the requested SKILL.md. */
    fun loadSkill(baseDir: File, rawName: String): String {
        val root = skillsRoot(baseDir)
        val trimmedName = rawName.trim()
        if (trimmedName.isEmpty()) {
            val names = root.listFiles()
                ?.filter { it.isDirectory && File(it, "SKILL.md").isFile }
                ?.map { it.name }
                ?.sorted()
                .orEmpty()
            return if (names.isEmpty()) "No local skills found in ${root.path}."
            else "Available skills (call load_skill with name to load one): ${names.joinToString(", ")}"
        }
        val slug = SkillSelfUpdateRules.sanitizeSkillSlug(trimmedName)
            ?: return "ERROR: Invalid skill name '$trimmedName'."
        val target = File(File(root, slug), "SKILL.md")
        if (!target.isFile) {
            return "ERROR: Skill '$slug' not found in ${root.path}."
        }
        return runCatching {
            SkillSelfUpdateRules.truncateForContext(target.readText(Charsets.UTF_8))
        }.getOrElse { "ERROR: ${it.message}" }
    }

    /** Stores a concise tool/browser recovery lesson inside [MyraaMemoryStore]. */
    fun recordLesson(
        context: Context,
        toolName: String,
        failedReason: String,
        recoveryHint: String
    ): String {
        return runCatching {
            MyraaMemoryStore.init(context)
            val key = SkillSelfUpdateRules.buildLessonKey(toolName)
            val text = SkillSelfUpdateRules.formatLessonText(toolName, failedReason, recoveryHint)
            val saved = MyraaMemoryStore.remember(
                context = context,
                category = SkillSelfUpdateRules.LESSON_CATEGORY,
                key = key,
                content = text,
                importance = 4
            )
            if (saved != null) "Lesson saved ($key): $text" else "ERROR: Could not save lesson."
        }.getOrElse { "ERROR: ${it.message}" }
    }
}
