package ai.antigem.ui.browser

import android.content.Context
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class ChromeSearchCategory {
    ALL,
    IMAGES,
    AI_MODE
}

enum class ChromeSearchEngine(val label: String) {
    GOOGLE("Google"),
    BING("Bing"),
    DUCKDUCKGO("DuckDuckGo"),
    YOUTUBE("YouTube")
}

enum class ChromeThemeMode(val label: String) {
    SYSTEM("फ़ोन के अनुसार (System)"),
    LIGHT("सफ़ेद क्रोम (Light)"),
    DARK("डार्क क्रोम (Dark)")
}

enum class ChromeFeatureSection(val titleHi: String) {
    BOOKMARKS("बुकमार्क्स (Bookmarks)"),
    READING_LIST("रीडिंग लिस्ट (Reading List)"),
    RECENT_TABS("रीसेंट टैब्स (Recent Tabs)"),
    HISTORY("इतिहास (History)"),
    DOWNLOADS("डाउनलोड्स (Downloads)"),
    PASSWORDS("पासवर्ड और ऑटोफिल (Passwords)"),
    SETTINGS("ब्राउज़र सेटिंग्स (Settings)")
}

data class ChromeBrowserSettings(
    val searchEngine: ChromeSearchEngine = ChromeSearchEngine.GOOGLE,
    val themeMode: ChromeThemeMode = ChromeThemeMode.SYSTEM,
    val javaScriptEnabled: Boolean = true,
    val blockPopups: Boolean = false,
    val desktopDefault: Boolean = false,
    val autofillSavePrompts: Boolean = true,
    val homeUrl: String = ""
)

data class BrowserBookmarkItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val folder: String = "Mobile Bookmarks",
    val createdAt: Long = System.currentTimeMillis()
)

data class BrowserReadingListItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val isRead: Boolean = false,
    val addedAt: Long = System.currentTimeMillis()
)

data class BrowserVisitedHistoryItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class BrowserRecentTabItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val isDesktopMode: Boolean = false,
    val profileName: String = ChromeBrowserStore.DEFAULT_PROFILE_ID,
    val closedAt: Long = System.currentTimeMillis()
)

data class BrowserDownloadEntry(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val url: String,
    val mimeType: String = "",
    val systemDownloadId: Long = -1L,
    val localPath: String = "",
    val startedAt: Long = System.currentTimeMillis()
)

data class BrowserSavedCredential(
    val id: String = UUID.randomUUID().toString(),
    val host: String,
    val username: String,
    val password: String,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ChromeProfileMeta(
    val id: String,
    val displayName: String,
    val isGuest: Boolean = false
)

/**
 * Persistent Chrome-grade storage and live search engine helper for CineCode-AI browser.
 * Handles bookmarks, reading list, full visited history, recently closed tabs, downloads,
 * multi-profile metadata, saved autofill credentials, settings, and live Google suggestions.
 */
object ChromeBrowserStore {

    const val DEFAULT_PROFILE_ID = "Default"
    const val INCOGNITO_PROFILE_ID = "incognito"
    const val GUEST_PROFILE_ID = "guest"

    private const val PREFS_NAME = "cinecode_chrome_browser_store"
    private const val KEY_BOOKMARKS = "bookmarks_json"
    private const val KEY_READING_LIST = "reading_list_json"
    private const val KEY_VISITED_HISTORY = "visited_history_json"
    private const val KEY_RECENT_TABS = "recent_tabs_json"
    private const val KEY_DOWNLOADS = "downloads_json"
    private const val KEY_CREDENTIALS = "credentials_json"
    private const val KEY_PROFILES = "profiles_json"
    private const val KEY_ACTIVE_PROFILE = "active_profile_id"
    private const val KEY_SETTINGS = "settings_json"

    val bookmarks = mutableStateListOf<BrowserBookmarkItem>()
    val readingList = mutableStateListOf<BrowserReadingListItem>()
    val visitedHistory = mutableStateListOf<BrowserVisitedHistoryItem>()
    val recentClosedTabs = mutableStateListOf<BrowserRecentTabItem>()
    val downloads = mutableStateListOf<BrowserDownloadEntry>()
    val savedCredentials = mutableStateListOf<BrowserSavedCredential>()
    val profiles = mutableStateListOf<ChromeProfileMeta>().apply {
        add(ChromeProfileMeta(id = DEFAULT_PROFILE_ID, displayName = "मुख्य प्रोफ़ाइल (Person 1)"))
        add(ChromeProfileMeta(id = "profile_2", displayName = "दूसरा खाता (Person 2)"))
    }

    var activeProfileId by mutableStateOf(DEFAULT_PROFILE_ID)
        private set
    var settings by mutableStateOf(ChromeBrowserSettings())
        private set

    @Volatile
    private var loaded = false

    private val suggestClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    fun loadIfNeeded(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        runCatching {
            prefs.getString(KEY_SETTINGS, null)?.let { raw ->
                val obj = JSONObject(raw)
                settings = ChromeBrowserSettings(
                    searchEngine = ChromeSearchEngine.entries.firstOrNull { it.name == obj.optString("searchEngine") }
                        ?: ChromeSearchEngine.GOOGLE,
                    themeMode = ChromeThemeMode.entries.firstOrNull { it.name == obj.optString("themeMode") }
                        ?: ChromeThemeMode.SYSTEM,
                    javaScriptEnabled = obj.optBoolean("javaScriptEnabled", true),
                    blockPopups = obj.optBoolean("blockPopups", false),
                    desktopDefault = obj.optBoolean("desktopDefault", false),
                    autofillSavePrompts = obj.optBoolean("autofillSavePrompts", true),
                    homeUrl = obj.optString("homeUrl", "")
                )
            }
        }

        loadJsonList(prefs.getString(KEY_BOOKMARKS, null)) { obj ->
            BrowserBookmarkItem(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title"),
                url = obj.optString("url"),
                folder = obj.optString("folder", "Mobile Bookmarks"),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }.let { list ->
            bookmarks.clear()
            if (list.isNotEmpty()) {
                bookmarks.addAll(list)
            } else {
                bookmarks.addAll(
                    listOf(
                        BrowserBookmarkItem(title = "Google Flow", url = BrowserIdentity.DEFAULT_FLOW_URL),
                        BrowserBookmarkItem(title = "Google AI Studio", url = "https://aistudio.google.com"),
                        BrowserBookmarkItem(title = "KikiVoice AI", url = "https://kikivoice.ai")
                    )
                )
            }
        }

        loadJsonList(prefs.getString(KEY_READING_LIST, null)) { obj ->
            BrowserReadingListItem(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title"),
                url = obj.optString("url"),
                isRead = obj.optBoolean("isRead", false),
                addedAt = obj.optLong("addedAt", System.currentTimeMillis())
            )
        }.let {
            readingList.clear()
            readingList.addAll(it)
        }

        loadJsonList(prefs.getString(KEY_VISITED_HISTORY, null)) { obj ->
            BrowserVisitedHistoryItem(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title"),
                url = obj.optString("url"),
                visitedAt = obj.optLong("visitedAt", System.currentTimeMillis())
            )
        }.let {
            visitedHistory.clear()
            visitedHistory.addAll(it)
        }

        loadJsonList(prefs.getString(KEY_RECENT_TABS, null)) { obj ->
            BrowserRecentTabItem(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title"),
                url = obj.optString("url"),
                isDesktopMode = obj.optBoolean("isDesktopMode", false),
                profileName = obj.optString("profileName", DEFAULT_PROFILE_ID),
                closedAt = obj.optLong("closedAt", System.currentTimeMillis())
            )
        }.let {
            recentClosedTabs.clear()
            recentClosedTabs.addAll(it)
        }

        loadJsonList(prefs.getString(KEY_DOWNLOADS, null)) { obj ->
            BrowserDownloadEntry(
                id = obj.optString("id", UUID.randomUUID().toString()),
                fileName = obj.optString("fileName"),
                url = obj.optString("url"),
                mimeType = obj.optString("mimeType", ""),
                systemDownloadId = obj.optLong("systemDownloadId", -1L),
                localPath = obj.optString("localPath", ""),
                startedAt = obj.optLong("startedAt", System.currentTimeMillis())
            )
        }.let {
            downloads.clear()
            downloads.addAll(it)
        }

        loadJsonList(prefs.getString(KEY_CREDENTIALS, null)) { obj ->
            BrowserSavedCredential(
                id = obj.optString("id", UUID.randomUUID().toString()),
                host = obj.optString("host"),
                username = obj.optString("username"),
                password = obj.optString("password"),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }.let {
            savedCredentials.clear()
            savedCredentials.addAll(it)
        }

        loadJsonList(prefs.getString(KEY_PROFILES, null)) { obj ->
            ChromeProfileMeta(
                id = obj.optString("id", DEFAULT_PROFILE_ID),
                displayName = obj.optString("displayName", "Person"),
                isGuest = obj.optBoolean("isGuest", false)
            )
        }.let { saved ->
            if (saved.isNotEmpty()) {
                profiles.clear()
                profiles.addAll(saved)
            }
        }

        activeProfileId = prefs.getString(KEY_ACTIVE_PROFILE, DEFAULT_PROFILE_ID)?.takeIf { id ->
            profiles.any { it.id == id }
        } ?: DEFAULT_PROFILE_ID
    }

    private inline fun <T> loadJsonList(raw: String?, mapper: (JSONObject) -> T): List<T> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(mapper(obj))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveJsonList(context: Context, key: String, items: List<JSONObject>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    // ---- Settings ----
    fun updateSettings(context: Context, updated: ChromeBrowserSettings) {
        loadIfNeeded(context)
        settings = updated
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = JSONObject().apply {
            put("searchEngine", updated.searchEngine.name)
            put("themeMode", updated.themeMode.name)
            put("javaScriptEnabled", updated.javaScriptEnabled)
            put("blockPopups", updated.blockPopups)
            put("desktopDefault", updated.desktopDefault)
            put("autofillSavePrompts", updated.autofillSavePrompts)
            put("homeUrl", updated.homeUrl)
        }
        prefs.edit().putString(KEY_SETTINGS, obj.toString()).apply()
    }

    // ---- Bookmarks ----
    fun isBookmarked(url: String): Boolean {
        val target = url.trim().trimEnd('/')
        if (target.isBlank() || target == "about:blank") return false
        return bookmarks.any { it.url.trim().trimEnd('/').equals(target, ignoreCase = true) }
    }

    fun toggleBookmark(context: Context, title: String, url: String): Boolean {
        loadIfNeeded(context)
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl == "about:blank") return false
        val existingIdx = bookmarks.indexOfFirst { it.url.trim().trimEnd('/').equals(cleanUrl.trimEnd('/'), ignoreCase = true) }
        val added = if (existingIdx >= 0) {
            bookmarks.removeAt(existingIdx)
            false
        } else {
            bookmarks.add(
                0,
                BrowserBookmarkItem(
                    title = title.trim().ifBlank { cleanUrl },
                    url = cleanUrl
                )
            )
            true
        }
        persistBookmarks(context)
        return added
    }

    fun addBookmark(context: Context, title: String, url: String, folder: String = "Mobile Bookmarks") {
        loadIfNeeded(context)
        val cleanUrl = formatInputAsUrlOrSearch(url, ChromeSearchEngine.GOOGLE, ChromeSearchCategory.ALL)
        if (cleanUrl.isBlank()) return
        bookmarks.removeAll { it.url.equals(cleanUrl, ignoreCase = true) }
        bookmarks.add(0, BrowserBookmarkItem(title = title.trim().ifBlank { cleanUrl }, url = cleanUrl, folder = folder))
        persistBookmarks(context)
    }

    fun removeBookmark(context: Context, id: String) {
        loadIfNeeded(context)
        bookmarks.removeAll { it.id == id }
        persistBookmarks(context)
    }

    private fun persistBookmarks(context: Context) {
        saveJsonList(context, KEY_BOOKMARKS, bookmarks.map { b ->
            JSONObject().apply {
                put("id", b.id)
                put("title", b.title)
                put("url", b.url)
                put("folder", b.folder)
                put("createdAt", b.createdAt)
            }
        })
    }

    // ---- Reading List ----
    fun isInReadingList(url: String): Boolean {
        val clean = url.trim().trimEnd('/')
        return clean.isNotBlank() && readingList.any { it.url.trim().trimEnd('/').equals(clean, ignoreCase = true) }
    }

    fun addToReadingList(context: Context, title: String, url: String): Boolean {
        loadIfNeeded(context)
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl == "about:blank") return false
        readingList.removeAll { it.url.trim().trimEnd('/').equals(cleanUrl.trimEnd('/'), ignoreCase = true) }
        readingList.add(0, BrowserReadingListItem(title = title.trim().ifBlank { cleanUrl }, url = cleanUrl))
        persistReadingList(context)
        return true
    }

    fun toggleReadingItemRead(context: Context, id: String) {
        loadIfNeeded(context)
        val idx = readingList.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val cur = readingList[idx]
            readingList[idx] = cur.copy(isRead = !cur.isRead)
            persistReadingList(context)
        }
    }

    fun removeReadingItem(context: Context, id: String) {
        loadIfNeeded(context)
        readingList.removeAll { it.id == id }
        persistReadingList(context)
    }

    private fun persistReadingList(context: Context) {
        saveJsonList(context, KEY_READING_LIST, readingList.map { r ->
            JSONObject().apply {
                put("id", r.id)
                put("title", r.title)
                put("url", r.url)
                put("isRead", r.isRead)
                put("addedAt", r.addedAt)
            }
        })
    }

    // ---- Full Visited History ----
    fun recordVisit(context: Context, title: String, url: String, isIncognito: Boolean) {
        if (isIncognito) return
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl == "about:blank" || cleanUrl.startsWith("data:")) return
        loadIfNeeded(context)
        val top = visitedHistory.firstOrNull()
        val resolvedTitle = title.trim().ifBlank { cleanUrl }
        if (top != null && top.url.equals(cleanUrl, ignoreCase = true)) {
            if (resolvedTitle != cleanUrl && top.title != resolvedTitle) {
                visitedHistory[0] = top.copy(title = resolvedTitle, visitedAt = System.currentTimeMillis())
                persistVisitedHistory(context)
            }
            return
        }
        visitedHistory.removeAll { it.url.equals(cleanUrl, ignoreCase = true) }
        visitedHistory.add(0, BrowserVisitedHistoryItem(title = resolvedTitle, url = cleanUrl))
        while (visitedHistory.size > 200) visitedHistory.removeAt(visitedHistory.lastIndex)
        persistVisitedHistory(context)
    }

    fun removeVisitedHistory(context: Context, id: String) {
        loadIfNeeded(context)
        visitedHistory.removeAll { it.id == id }
        persistVisitedHistory(context)
    }

    fun clearVisitedHistory(context: Context) {
        loadIfNeeded(context)
        visitedHistory.clear()
        persistVisitedHistory(context)
    }

    private fun persistVisitedHistory(context: Context) {
        saveJsonList(context, KEY_VISITED_HISTORY, visitedHistory.map { h ->
            JSONObject().apply {
                put("id", h.id)
                put("title", h.title)
                put("url", h.url)
                put("visitedAt", h.visitedAt)
            }
        })
    }

    // ---- Recent Closed Tabs ----
    fun recordClosedTab(context: Context, tab: BrowserTabSession) {
        if (tab.isIncognito) return
        val cleanUrl = tab.url.trim()
        if (cleanUrl.isBlank() || cleanUrl == "about:blank") return
        loadIfNeeded(context)
        recentClosedTabs.removeAll { it.url.equals(cleanUrl, ignoreCase = true) }
        recentClosedTabs.add(
            0,
            BrowserRecentTabItem(
                title = tab.title.trim().ifBlank { cleanUrl },
                url = cleanUrl,
                isDesktopMode = tab.isDesktopMode,
                profileName = tab.profileName
            )
        )
        while (recentClosedTabs.size > 25) recentClosedTabs.removeAt(recentClosedTabs.lastIndex)
        persistRecentTabs(context)
    }

    fun removeRecentClosedTab(context: Context, id: String) {
        loadIfNeeded(context)
        recentClosedTabs.removeAll { it.id == id }
        persistRecentTabs(context)
    }

    fun clearRecentClosedTabs(context: Context) {
        loadIfNeeded(context)
        recentClosedTabs.clear()
        persistRecentTabs(context)
    }

    private fun persistRecentTabs(context: Context) {
        saveJsonList(context, KEY_RECENT_TABS, recentClosedTabs.map { t ->
            JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("url", t.url)
                put("isDesktopMode", t.isDesktopMode)
                put("profileName", t.profileName)
                put("closedAt", t.closedAt)
            }
        })
    }

    // ---- Downloads ----
    fun recordDownload(
        context: Context,
        fileName: String,
        url: String,
        mimeType: String = "",
        systemDownloadId: Long = -1L,
        localPath: String = ""
    ) {
        loadIfNeeded(context)
        downloads.add(
            0,
            BrowserDownloadEntry(
                fileName = fileName.ifBlank { "download" },
                url = url,
                mimeType = mimeType,
                systemDownloadId = systemDownloadId,
                localPath = localPath
            )
        )
        while (downloads.size > 100) downloads.removeAt(downloads.lastIndex)
        persistDownloads(context)
    }

    fun removeDownload(context: Context, id: String) {
        loadIfNeeded(context)
        downloads.removeAll { it.id == id }
        persistDownloads(context)
    }

    fun clearDownloads(context: Context) {
        loadIfNeeded(context)
        downloads.clear()
        persistDownloads(context)
    }

    private fun persistDownloads(context: Context) {
        saveJsonList(context, KEY_DOWNLOADS, downloads.map { d ->
            JSONObject().apply {
                put("id", d.id)
                put("fileName", d.fileName)
                put("url", d.url)
                put("mimeType", d.mimeType)
                put("systemDownloadId", d.systemDownloadId)
                put("localPath", d.localPath)
                put("startedAt", d.startedAt)
            }
        })
    }

    // ---- Saved Passwords & Autofill ----
    fun saveCredential(context: Context, rawHost: String, username: String, password: String): Boolean {
        val host = rawHost.trim().lowercase().removePrefix("www.")
        val user = username.trim()
        if (host.isBlank() || user.isBlank() || password.isEmpty()) return false
        loadIfNeeded(context)
        savedCredentials.removeAll { it.host.equals(host, ignoreCase = true) && it.username.equals(user, ignoreCase = true) }
        savedCredentials.add(0, BrowserSavedCredential(host = host, username = user, password = password))
        persistCredentials(context)
        return true
    }

    fun removeCredential(context: Context, id: String) {
        loadIfNeeded(context)
        savedCredentials.removeAll { it.id == id }
        persistCredentials(context)
    }

    fun matchingCredentialsForUrl(url: String): List<BrowserSavedCredential> {
        val host = runCatching { android.net.Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull().orEmpty()
        if (host.isBlank()) return emptyList()
        return savedCredentials.filter { host == it.host || host.endsWith(".${it.host}") || it.host.endsWith(".$host") }
    }

    private fun persistCredentials(context: Context) {
        saveJsonList(context, KEY_CREDENTIALS, savedCredentials.map { c ->
            JSONObject().apply {
                put("id", c.id)
                put("host", c.host)
                put("username", c.username)
                put("password", c.password)
                put("updatedAt", c.updatedAt)
            }
        })
    }

    // ---- Multi-Profile Container Management ----
    fun addProfile(context: Context, displayName: String): ChromeProfileMeta {
        loadIfNeeded(context)
        val clean = displayName.trim().ifBlank { "Person ${profiles.size + 1}" }
        val meta = ChromeProfileMeta(
            id = "profile_${System.currentTimeMillis() % 100000}",
            displayName = clean
        )
        profiles.add(meta)
        persistProfiles(context)
        return meta
    }

    fun setActiveProfile(context: Context, profileId: String) {
        loadIfNeeded(context)
        if (profiles.any { it.id == profileId } || profileId == GUEST_PROFILE_ID) {
            activeProfileId = profileId
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_ACTIVE_PROFILE, profileId).apply()
        }
    }

    fun getActiveProfile(): ChromeProfileMeta =
        profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()

    private fun persistProfiles(context: Context) {
        saveJsonList(context, KEY_PROFILES, profiles.map { p ->
            JSONObject().apply {
                put("id", p.id)
                put("displayName", p.displayName)
                put("isGuest", p.isGuest)
            }
        })
    }

    // ---- Search URL formatting & Live Autocomplete Suggestions ----
    fun formatInputAsUrlOrSearch(
        input: String,
        engine: ChromeSearchEngine = settings.searchEngine,
        category: ChromeSearchCategory = ChromeSearchCategory.ALL
    ): String {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("about:", ignoreCase = true)
        ) {
            return trimmed
        }
        if (trimmed.startsWith("localhost", ignoreCase = true) ||
            trimmed.startsWith("127.0.0.1") ||
            trimmed.startsWith("192.168.") ||
            trimmed.startsWith("10.0.") ||
            (!trimmed.contains(' ') && trimmed.matches(Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$"))) ||
            (!trimmed.contains(' ') && trimmed.contains(":") && trimmed.substringBefore(":").all { it.isLetterOrDigit() || it == '.' })
        ) {
            return "http://$trimmed"
        }
        val encoded = try {
            URLEncoder.encode(trimmed, "UTF-8")
        } catch (_: Exception) {
            trimmed
        }
        return when (category) {
            ChromeSearchCategory.IMAGES -> "https://www.google.com/search?tbm=isch&q=$encoded"
            ChromeSearchCategory.AI_MODE -> "https://www.google.com/search?udm=50&q=$encoded"
            ChromeSearchCategory.ALL -> when (engine) {
                ChromeSearchEngine.GOOGLE -> "https://www.google.com/search?q=$encoded"
                ChromeSearchEngine.BING -> "https://www.bing.com/search?q=$encoded"
                ChromeSearchEngine.DUCKDUCKGO -> "https://duckduckgo.com/?q=$encoded"
                ChromeSearchEngine.YOUTUBE -> "https://www.youtube.com/results?search_query=$encoded"
            }
        }
    }

    fun parseGoogleSuggestionsJson(rawJson: String): List<String> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val root = Json.parseToJsonElement(rawJson).jsonArray
            val arr = root.getOrNull(1)?.jsonArray ?: return emptyList()
            buildList {
                for (el in arr) {
                    val s = el.jsonPrimitive.contentOrNull?.trim().orEmpty()
                    if (s.isNotBlank()) add(s)
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchGoogleSuggestions(query: String): List<String> {
        val clean = query.trim()
        if (clean.length < 2 || clean.startsWith("http://") || clean.startsWith("https://")) {
            return emptyList()
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(clean, "UTF-8")
                val req = Request.Builder()
                    .url("https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile)")
                    .build()
                suggestClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    parseGoogleSuggestionsJson(body).take(6)
                }
            }.getOrDefault(emptyList())
        }
    }

    /** Injects Autofill username + password cleanly into login inputs on the active page. */
    fun autofillCredentialInWebView(webView: WebView?, credential: BrowserSavedCredential) {
        if (webView == null) return
        val uJson = JSONObject.quote(credential.username)
        val pJson = JSONObject.quote(credential.password)
        val script = """
            (function(userVal, passVal) {
              const setNative = (el, val) => {
                if (!el) return;
                const desc = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                if (desc && desc.set) desc.set.call(el, val); else el.value = val;
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
              };
              const inputs = Array.from(document.querySelectorAll('input'));
              const passInput = inputs.find(i => (i.type || '').toLowerCase() === 'password' && !i.disabled);
              const userInput = inputs.find(i => {
                const t = (i.type || 'text').toLowerCase();
                return (t === 'email' || t === 'text' || t === 'tel') && !i.disabled && i.offsetParent !== null;
              });
              if (userInput) setNative(userInput, userVal);
              if (passInput) setNative(passInput, passVal);
              return !!(userInput || passInput);
            })($uJson, $pJson);
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }
}
