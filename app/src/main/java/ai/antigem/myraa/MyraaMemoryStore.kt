package ai.antigem.myraa

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Persistent lightweight SQLite entity storing cross-session MYRAA user preferences,
 * project rules, content preferences, and learned facts without bloating 4GB RAM.
 */
data class MyraaMemoryEntity(
    val id: Long = 0L,
    val category: String,
    val memoryKey: String,
    val content: String,
    val importance: Int = 3,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("category", category)
        put("key", memoryKey)
        put("content", content)
        put("importance", importance)
        put("updatedAtMs", updatedAtMs)
    }
}

/**
 * Module 1: Persistent Local Memory (Native SQLite).
 *
 * Zero external ORM/Room runtime overhead — ideal for 4GB RAM / 64GB storage Android devices.
 * Caps stored records cleanly, retrieves only relevant compact items, and injects bounded context
 * into LLM prompts before dispatch.
 */
object MyraaMemoryStore {
    const val CAT_PREFERENCE = "PREFERENCE"
    const val CAT_PROJECT_RULE = "PROJECT_RULE"
    const val CAT_FACT = "FACT"
    const val CAT_CONTENT = "CONTENT"

    private const val DB_NAME = "myraa_memory.db"
    private const val DB_VERSION = 1
    private const val TABLE_MEMORY = "myraa_memory"
    private const val MAX_STORED_RECORDS = 250
    private const val MAX_PROMPT_CHARS = 850

    private val _memoryCount = MutableStateFlow(0)
    val memoryCount: StateFlow<Int> = _memoryCount.asStateFlow()

    @Volatile
    private var dbHelper: MemoryDbHelper? = null

    fun init(context: Context) {
        val app = context.applicationContext
        val helper = dbHelper ?: synchronized(this) {
            dbHelper ?: MemoryDbHelper(app).also { dbHelper = it }
        }
        runCatching {
            seedDefaultsIfEmpty(helper)
            _memoryCount.value = countInternal(helper)
        }
    }

    private fun obtainHelper(context: Context): MemoryDbHelper {
        init(context)
        return dbHelper!!
    }

    fun remember(
        context: Context,
        category: String,
        key: String,
        content: String,
        importance: Int = 3
    ): MyraaMemoryEntity? {
        val cleanCat = normalizeCategory(category)
        val cleanKey = key.trim().ifBlank { "note_${System.currentTimeMillis() % 100000}" }.take(80)
        val cleanContent = content.trim().replace(Regex("\\s+"), " ").take(420)
        if (cleanContent.isBlank()) return null

        val helper = obtainHelper(context)
        val now = System.currentTimeMillis()
        val imp = importance.coerceIn(1, 5)
        val db = helper.writableDatabase
        val values = ContentValues().apply {
            put("category", cleanCat)
            put("memory_key", cleanKey)
            put("content", cleanContent)
            put("importance", imp)
            put("updated_at_ms", now)
        }
        val rowId = db.insertWithOnConflict(TABLE_MEMORY, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        pruneIfOverLimit(db)
        _memoryCount.value = countInternal(helper)
        return MyraaMemoryEntity(
            id = rowId,
            category = cleanCat,
            memoryKey = cleanKey,
            content = cleanContent,
            importance = imp,
            updatedAtMs = now
        )
    }

    fun forget(context: Context, keyOrId: String): Boolean {
        val target = keyOrId.trim()
        if (target.isBlank()) return false
        val helper = obtainHelper(context)
        val db = helper.writableDatabase
        val idNum = target.toLongOrNull()
        val deleted = if (idNum != null) {
            db.delete(TABLE_MEMORY, "id = ?", arrayOf(idNum.toString()))
        } else {
            db.delete(TABLE_MEMORY, "memory_key = ?", arrayOf(target))
        }
        _memoryCount.value = countInternal(helper)
        return deleted > 0
    }

    fun listRecent(context: Context, category: String? = null, limit: Int = 20): List<MyraaMemoryEntity> {
        val helper = obtainHelper(context)
        val bounded = limit.coerceIn(1, 80)
        val db = helper.readableDatabase
        val list = ArrayList<MyraaMemoryEntity>()
        val sql = if (!category.isNullOrBlank()) {
            "SELECT id, category, memory_key, content, importance, updated_at_ms FROM $TABLE_MEMORY " +
                "WHERE category = ? ORDER BY importance DESC, updated_at_ms DESC LIMIT $bounded"
        } else {
            "SELECT id, category, memory_key, content, importance, updated_at_ms FROM $TABLE_MEMORY " +
                "ORDER BY importance DESC, updated_at_ms DESC LIMIT $bounded"
        }
        val args = if (!category.isNullOrBlank()) arrayOf(normalizeCategory(category)) else emptyArray()
        db.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list.add(
                    MyraaMemoryEntity(
                        id = c.getLong(0),
                        category = c.getString(1),
                        memoryKey = c.getString(2),
                        content = c.getString(3),
                        importance = c.getInt(4),
                        updatedAtMs = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    fun recall(context: Context, query: String, limit: Int = 6): List<MyraaMemoryEntity> {
        val all = listRecent(context, category = null, limit = 60)
        return rankMemoriesForQuery(all, query, limit = limit)
    }

    fun buildLightweightPromptContext(context: Context, query: String): String {
        val picked = recall(context, query, limit = 6)
        return formatCompactContext(picked, MAX_PROMPT_CHARS)
    }

    fun handleToolActionJson(
        context: Context,
        action: String,
        category: String = CAT_FACT,
        key: String = "",
        content: String = "",
        query: String = "",
        importance: Int = 3,
        limit: Int = 10
    ): JSONObject {
        return when (action.trim().lowercase(Locale.ROOT)) {
            "remember", "save", "add" -> {
                val saved = remember(context, category, key, content, importance)
                if (saved != null) {
                    JSONObject().put("ok", true).put("saved", saved.toJson()).put("totalCount", _memoryCount.value)
                } else {
                    JSONObject().put("ok", false).put("error", "Content cannot be blank.")
                }
            }
            "forget", "delete" -> {
                val ok = forget(context, key.ifBlank { query })
                JSONObject().put("ok", ok).put("totalCount", _memoryCount.value)
            }
            "recall", "search" -> {
                val hits = recall(context, query.ifBlank { content }, limit = limit)
                val arr = JSONArray().apply { hits.forEach { put(it.toJson()) } }
                JSONObject().put("ok", true).put("memories", arr).put("count", hits.size)
            }
            else -> {
                val items = listRecent(context, category.takeIf { it.isNotBlank() && it != "ALL" }, limit = limit)
                val arr = JSONArray().apply { items.forEach { put(it.toJson()) } }
                JSONObject().put("ok", true).put("memories", arr).put("totalCount", _memoryCount.value)
            }
        }
    }

    // ---- Pure JVM-testable ranking & formatting helpers ----

    fun normalizeCategory(raw: String): String {
        val up = raw.trim().uppercase(Locale.ROOT)
        return when {
            up.contains("PREF") -> CAT_PREFERENCE
            up.contains("RULE") || up.contains("PROJECT") -> CAT_PROJECT_RULE
            up.contains("CONTENT") || up.contains("VIDEO") || up.contains("YT") -> CAT_CONTENT
            else -> CAT_FACT
        }
    }

    fun tokenize(text: String): Set<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[\\s,.;:!?()\\[\\]{}/\"'`~|\\\\]+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .toSet()

    fun scoreRelevance(
        queryTokens: Set<String>,
        entity: MyraaMemoryEntity,
        nowMs: Long
    ): Double {
        val memText = "${entity.category} ${entity.memoryKey} ${entity.content}".lowercase(Locale.ROOT)
        val memTokens = tokenize(memText)
        var overlap = 0.0
        for (qt in queryTokens) {
            if (qt in memTokens) {
                overlap += 3.0
            } else if (memText.contains(qt)) {
                overlap += 1.5
            }
        }
        val impBoost = entity.importance.coerceIn(1, 5) * 1.15
        val ageDays = ((nowMs - entity.updatedAtMs).coerceAtLeast(0L) / 86_400_000.0)
        val recencyBoost = 2.0 / (1.0 + ageDays * 0.25)
        return overlap + impBoost + recencyBoost
    }

    fun rankMemoriesForQuery(
        candidates: List<MyraaMemoryEntity>,
        query: String,
        limit: Int = 6,
        nowMs: Long = System.currentTimeMillis()
    ): List<MyraaMemoryEntity> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()
        val qTokens = tokenize(query)
        return candidates
            .sortedByDescending { scoreRelevance(qTokens, it, nowMs) }
            .take(limit)
    }

    fun formatCompactContext(
        memories: List<MyraaMemoryEntity>,
        maxChars: Int = MAX_PROMPT_CHARS
    ): String {
        if (memories.isEmpty()) return ""
        val sb = StringBuilder("=== MYRAA PERSISTENT LOCAL MEMORY ===\n")
        for (m in memories) {
            val line = "- [${m.category}] ${m.memoryKey}: ${m.content}\n"
            if (sb.length + line.length > maxChars) break
            sb.append(line)
        }
        return sb.toString().trim()
    }

    // ---- SQLite plumbing ----

    private fun countInternal(helper: MemoryDbHelper): Int {
        helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_MEMORY", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun pruneIfOverLimit(db: SQLiteDatabase) {
        db.rawQuery("SELECT COUNT(*) FROM $TABLE_MEMORY", null).use { c ->
            if (!c.moveToFirst()) return
            val count = c.getInt(0)
            if (count <= MAX_STORED_RECORDS) return
            val toDrop = count - MAX_STORED_RECORDS
            db.execSQL(
                "DELETE FROM $TABLE_MEMORY WHERE id IN (" +
                    "SELECT id FROM $TABLE_MEMORY ORDER BY importance ASC, updated_at_ms ASC LIMIT $toDrop)"
            )
        }
    }

    private fun seedDefaultsIfEmpty(helper: MemoryDbHelper) {
        if (countInternal(helper) > 0) return
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        val defaults = listOf(
            MyraaMemoryEntity(0, CAT_PREFERENCE, "user_language", "हमेशा सरल और शुद्ध हिंदी (देवनागरी लिपि) में बात करें।", 5, now),
            MyraaMemoryEntity(0, CAT_PREFERENCE, "video_defaults", "Shorts के लिए 9:16 और Long Video के लिए 16:9, बिना स्क्रीन सबटाइटल (clean frames), मानव-जैसी हिंदी आवाज़ (Shriram KikiVoice / Gemini Hindi TTS)।", 5, now),
            MyraaMemoryEntity(0, CAT_CONTENT, "youtube_channel", "मुख्य भक्ति और पौराणिक यूट्यूब चैनल: @MahaPauranik", 4, now),
            MyraaMemoryEntity(0, CAT_PROJECT_RULE, "code_locking", "मौजूदा वर्किंग कोड, लेआउट और लॉजिक को बिना कारण न बदलें; मॉड्यूलर और हल्के कोड जोड़ें।", 5, now),
            MyraaMemoryEntity(0, CAT_PROJECT_RULE, "custom_versioning", "मायरा पैच वर्ज़न vX.Y.100 तक बढ़ते हैं, फिर अगला बिल्ड vX.(Y+1).000 होता है।", 4, now)
        )
        for (m in defaults) {
            val cv = ContentValues().apply {
                put("category", m.category)
                put("memory_key", m.memoryKey)
                put("content", m.content)
                put("importance", m.importance)
                put("updated_at_ms", m.updatedAtMs)
            }
            db.insertWithOnConflict(TABLE_MEMORY, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    private class MemoryDbHelper(context: Context) :
        SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_MEMORY (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    category TEXT NOT NULL,
                    memory_key TEXT NOT NULL,
                    content TEXT NOT NULL,
                    importance INTEGER NOT NULL DEFAULT 3,
                    updated_at_ms INTEGER NOT NULL,
                    UNIQUE(category, memory_key)
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_myraa_memory_updated ON $TABLE_MEMORY(importance DESC, updated_at_ms DESC)"
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
}
