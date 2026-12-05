package ai.antigem.myraa

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.preferences.AuthPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Rebranded MYRAA Book & Document RAG for CineCode-AI (by Shriram Nag).
 *
 * Adapted cleanly for 4GB RAM / 64GB Android devices without heavy Electron HUD, ChromaDB,
 * or FastEmbed ONNX wheels:
 * - Splits uploaded PDF / Markdown / Text books into overlapping 500-word chunks with 50-word overlap
 * - Preserves exact 1-based page attribution (`[BookTitle, Page N]`)
 * - Indexes into native SQLite (`myraa_book_rag.db`) with BM25/keyword ranking
 */
object MyraaBookRagStore {
    private const val DB_NAME = "myraa_book_rag.db"
    private const val DB_VERSION = 1
    private const val TABLE_CHUNKS = "book_chunks"
    private const val MAX_STORED_CHUNKS = 2000

    private val _indexedChunksCount = MutableStateFlow(0)
    val indexedChunksCount: StateFlow<Int> = _indexedChunksCount.asStateFlow()

    data class BookChunk(
        val id: Long = 0L,
        val bookName: String,
        val pageNum: Int,
        val chunkIdx: Int,
        val content: String
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("book", bookName)
            put("page", pageNum)
            put("chunkIndex", chunkIdx)
            put("citation", "[$bookName, Page $pageNum]")
            put("content", content.take(900))
        }
    }

    @Volatile
    private var dbHelper: RagDbHelper? = null

    fun init(context: Context) {
        val app = context.applicationContext
        val helper = dbHelper ?: synchronized(this) {
            dbHelper ?: RagDbHelper(app).also { dbHelper = it }
        }
        runCatching { _indexedChunksCount.value = countChunks(helper) }
    }

    suspend fun handleToolJson(
        context: Context,
        action: String,
        bookName: String = "",
        filePath: String = "",
        text: String = "",
        query: String = "",
        limit: Int = 5
    ): JSONObject = withContext(Dispatchers.IO) {
        init(context)
        when (action.trim().lowercase(Locale.ROOT)) {
            "ingest_file", "add_file" -> ingestFile(context, filePath, bookName)
            "ingest_text", "add_text" -> ingestRawText(
                context,
                title = bookName.ifBlank { "cinecode_note_${System.currentTimeMillis() % 10000}" },
                pages = listOf(text)
            )
            "query", "search" -> queryBooks(context, query.ifBlank { text }, limit = limit, filterBook = bookName)
            "delete_book", "remove" -> {
                val deleted = deleteBook(context, bookName)
                JSONObject().put("ok", deleted).put("totalChunks", _indexedChunksCount.value)
            }
            else -> listBooksJson(context)
        }
    }

    fun ingestRawText(context: Context, title: String, pages: List<String>): JSONObject {
        val cleanTitle = title.trim().ifBlank { "Untitled Book" }.take(120)
        val chunks = buildChunksForPages(pages)
        if (chunks.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "दस्तावेज़ में पढ़ने योग्य टेक्स्ट नहीं मिला।")
        }
        val helper = dbHelper ?: RagDbHelper(context.applicationContext).also { dbHelper = it }
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            db.delete(TABLE_CHUNKS, "book_name = ?", arrayOf(cleanTitle))
            chunks.forEachIndexed { idx, (chunkText, pageNum) ->
                val cv = ContentValues().apply {
                    put("book_name", cleanTitle)
                    put("page_num", pageNum)
                    put("chunk_idx", idx)
                    put("content", chunkText)
                    put("updated_at_ms", now)
                }
                db.insert(TABLE_CHUNKS, null, cv)
            }
            pruneOldChunks(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        _indexedChunksCount.value = countChunks(helper)
        return JSONObject()
            .put("ok", true)
            .put("brand", "MYRAA Book RAG · CineCode-AI")
            .put("book", cleanTitle)
            .put("pages", pages.size)
            .put("chunksIndexed", chunks.size)
            .put("totalChunks", _indexedChunksCount.value)
    }

    suspend fun ingestFile(context: Context, rawPath: String, customTitle: String = ""): JSONObject {
        val file = File(rawPath.trim())
        if (!file.exists() || !file.isFile) {
            return JSONObject().put("ok", false).put("error", "फ़ाइल नहीं मिली: $rawPath")
        }
        val title = customTitle.trim().ifBlank { file.nameWithoutExtension }
        val ext = file.extension.lowercase(Locale.ROOT)
        val pages: List<String> = when (ext) {
            "pdf" -> extractPdfPages(context, file)
            "txt", "md", "markdown", "json", "csv", "log", "py", "kt", "ts", "tsx" -> {
                val txt = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrDefault("")
                if (txt.isBlank()) emptyList() else txt.chunked(3200)
            }
            else -> return JSONObject().put("ok", false).put("error", "केवल .pdf, .txt, .md, .csv, .json, या कोड फ़ाइलें समर्थित हैं।")
        }
        if (pages.isEmpty()) {
            return JSONObject()
                .put("ok", false)
                .put("error", "PDF से टेक्स्ट नहीं निकल सका। टेक्स्ट-आधारित PDF डालें या Termux में `pkg install poppler` से `pdftotext` उपलब्ध रखें।")
        }
        return ingestRawText(context, title, pages)
    }

    fun queryBooks(context: Context, query: String, limit: Int = 5, filterBook: String = ""): JSONObject {
        val cleanQ = query.trim()
        if (cleanQ.isBlank()) {
            return JSONObject().put("ok", false).put("error", "कृपया खोजने के लिए कोई प्रश्न लिखें।")
        }
        val helper = dbHelper ?: RagDbHelper(context.applicationContext).also { dbHelper = it }
        val db = helper.readableDatabase
        val all = ArrayList<BookChunk>()
        val sql = if (filterBook.isNotBlank()) {
            "SELECT id, book_name, page_num, chunk_idx, content FROM $TABLE_CHUNKS WHERE book_name = ? LIMIT 800"
        } else {
            "SELECT id, book_name, page_num, chunk_idx, content FROM $TABLE_CHUNKS LIMIT 800"
        }
        val args = if (filterBook.isNotBlank()) arrayOf(filterBook.trim()) else emptyArray()
        db.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                all.add(BookChunk(c.getLong(0), c.getString(1), c.getInt(2), c.getInt(3), c.getString(4)))
            }
        }
        val ranked = rankChunksForQuery(cleanQ, all, limit = limit.coerceIn(1, 10))
        val arr = JSONArray().apply { ranked.forEach { put(it.toJson()) } }
        return JSONObject()
            .put("ok", true)
            .put("brand", "MYRAA Book RAG · CineCode-AI")
            .put("query", cleanQ)
            .put("hitsCount", ranked.size)
            .put("results", arr)
    }

    fun listBooksJson(context: Context): JSONObject {
        val helper = dbHelper ?: RagDbHelper(context.applicationContext).also { dbHelper = it }
        val arr = JSONArray()
        helper.readableDatabase.rawQuery(
            "SELECT book_name, MAX(page_num) AS max_page, COUNT(*) AS chunk_count FROM $TABLE_CHUNKS GROUP BY book_name ORDER BY MAX(updated_at_ms) DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                arr.put(
                    JSONObject()
                        .put("book", c.getString(0))
                        .put("pages", c.getInt(1))
                        .put("chunks", c.getInt(2))
                )
            }
        }
        return JSONObject()
            .put("ok", true)
            .put("brand", "MYRAA Book RAG · CineCode-AI")
            .put("totalChunks", _indexedChunksCount.value)
            .put("books", arr)
    }

    fun deleteBook(context: Context, bookName: String): Boolean {
        val target = bookName.trim()
        if (target.isBlank()) return false
        val helper = dbHelper ?: RagDbHelper(context.applicationContext).also { dbHelper = it }
        val n = helper.writableDatabase.delete(TABLE_CHUNKS, "book_name = ?", arrayOf(target))
        _indexedChunksCount.value = countChunks(helper)
        return n > 0
    }

    // ---- Pure JVM-testable chunking & BM25/TF-IDF retrieval (ported from BoilerMind algorithm) ----

    fun buildChunksForPages(
        pageTexts: List<String>,
        targetWords: Int = 500,
        overlapWords: Int = 50
    ): List<Pair<String, Int>> {
        val perPageWords = pageTexts.map { txt ->
            txt.split(Regex("\\s+")).filter { it.isNotBlank() }
        }
        val cumBounds = ArrayList<Int>(perPageWords.size)
        var cum = 0
        for (pw in perPageWords) {
            cumBounds.add(cum)
            cum += pw.size
        }
        val flat = ArrayList<String>(cum)
        perPageWords.forEach { flat.addAll(it) }
        if (flat.isEmpty()) return emptyList()

        val safeTarget = targetWords.coerceAtLeast(50)
        val safeOverlap = overlapWords.coerceIn(0, safeTarget - 1)
        val spans = ArrayList<Pair<Int, Int>>()
        var i = 0
        while (i < flat.size) {
            val end = minOf(i + safeTarget, flat.size)
            spans.add(i to end)
            if (end >= flat.size) break
            val nextStart = (end - safeOverlap).coerceAtLeast(0)
            i = if (nextStart <= i) end else nextStart
        }

        val out = ArrayList<Pair<String, Int>>(spans.size)
        for ((start, end) in spans) {
            val slice = flat.subList(start, end)
            if (slice.isEmpty()) continue
            val middle = (start + end) / 2
            var pg = 1
            for (pIdx in cumBounds.size - 1 downTo 0) {
                if (cumBounds[pIdx] <= middle) {
                    pg = pIdx + 1
                    break
                }
            }
            out.add(slice.joinToString(" ") to pg)
        }
        return out
    }

    fun rankChunksForQuery(query: String, candidates: List<BookChunk>, limit: Int = 5): List<BookChunk> {
        val tokens = query.lowercase(Locale.ROOT)
            .split(Regex("[\\s,.;:!?()\\[\\]{}/\"'`]+"))
            .filter { it.length >= 2 }
            .distinct()
        if (tokens.isEmpty() || candidates.isEmpty()) return emptyList()

        val nDocs = candidates.size.toDouble()
        val avgLen = candidates.map { it.content.length.toDouble() }.average().coerceAtLeast(1.0)
        val docFreq = HashMap<String, Int>(tokens.size)
        for (tok in tokens) {
            docFreq[tok] = candidates.count { it.content.lowercase(Locale.ROOT).contains(tok) }
        }

        val k1 = 1.4
        val b = 0.75
        return candidates.mapNotNull { chunk ->
            val lower = chunk.content.lowercase(Locale.ROOT)
            var score = 0.0
            for (tok in tokens) {
                val tf = countOccurrences(lower, tok).toDouble()
                if (tf <= 0.0) continue
                val df = docFreq[tok] ?: 0
                val idf = kotlin.math.ln(1.0 + (nDocs - df + 0.5) / (df + 0.5))
                val norm = k1 * (1.0 - b + b * (chunk.content.length / avgLen))
                score += idf * ((tf * (k1 + 1.0)) / (tf + norm))
            }
            if (score > 0.0) chunk to score else null
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        var count = 0
        var idx = haystack.indexOf(needle)
        while (idx >= 0) {
            count++
            idx = haystack.indexOf(needle, idx + needle.length)
        }
        return count
    }

    private suspend fun extractPdfPages(context: Context, pdfFile: File): List<String> {
        // 1) Try `pdftotext` inside Termux environment if installed by user.
        if (GlobalContext.runsOnPhone && !AuthPreferences.currentRemoteMode) {
            val quoted = "'${pdfFile.absolutePath.replace("'", "'\\''")}'"
            val res = runCatching {
                LocalEnvironmentManager.executeCommand(
                    "if command -v pdftotext >/dev/null 2>&1; then pdftotext -layout $quoted -; fi",
                    context = context,
                    timeoutSeconds = 25
                )
            }.getOrNull()
            if (res != null && res.exitCode == 0 && res.output.isNotBlank()) {
                return res.output.split('\u000C').map { it.trim() }.filter { it.length >= 20 }
            }
        }
        // 2) Lightweight uncompressed UTF-8 text operator fallback (`Tj`/`TJ`) for simple text PDFs.
        return runCatching {
            val bytes = pdfFile.readBytes()
            if (bytes.size > 8 * 1024 * 1024) return emptyList()
            val latin = String(bytes, StandardCharsets.ISO_8859_1)
            val literals = Regex("""\(([^()\\]{4,240})\)\s*(?:Tj|'|")""")
                .findAll(latin)
                .map { it.groupValues[1].replace(Regex("\\s+"), " ").trim() }
                .filter { s -> s.count { it.isLetterOrDigit() } >= 4 }
                .toList()
            if (literals.isEmpty()) emptyList() else literals.chunked(45).map { it.joinToString(" ") }
        }.getOrDefault(emptyList())
    }

    private fun countChunks(helper: RagDbHelper): Int {
        helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_CHUNKS", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    private fun pruneOldChunks(db: SQLiteDatabase) {
        db.rawQuery("SELECT COUNT(*) FROM $TABLE_CHUNKS", null).use { c ->
            if (!c.moveToFirst()) return
            val count = c.getInt(0)
            if (count <= MAX_STORED_CHUNKS) return
            val drop = count - MAX_STORED_CHUNKS
            db.execSQL(
                "DELETE FROM $TABLE_CHUNKS WHERE id IN (" +
                    "SELECT id FROM $TABLE_CHUNKS ORDER BY updated_at_ms ASC, id ASC LIMIT $drop)"
            )
        }
    }

    private class RagDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_CHUNKS (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    book_name TEXT NOT NULL,
                    page_num INTEGER NOT NULL,
                    chunk_idx INTEGER NOT NULL,
                    content TEXT NOT NULL,
                    updated_at_ms INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_book_rag_name ON $TABLE_CHUNKS(book_name, page_num)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
}
