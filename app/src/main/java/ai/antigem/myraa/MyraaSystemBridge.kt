package ai.antigem.myraa

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import ai.antigem.data.automation.AutomationAccessibilityService
import ai.antigem.data.privatespace.PrivateSpace
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Module 3: Hands-Free System Control & App Bridge.
 *
 * Lightweight native Android Intent + optional AccessibilityService bridge for:
 * - Opening installed apps (including dynamic discovery + prompt handoff for **Shiv AI**)
 * - Drafting WhatsApp messages hands-free
 * - Opening/toggling device settings (Wi-Fi, Bluetooth, Internet panel, Display, DND, Volume, Flashlight)
 * - Safe, bounded screen context extraction (for [OverlayBubbleService] on 4GB RAM devices)
 */
object MyraaSystemBridge {
    private const val PREFS_NAME = "myraa_system_bridge_prefs"
    private const val PREF_SHIV_AI_PKG = "shiv_ai_package_override"
    private const val MAX_ACCESSIBILITY_NODES = 45
    private const val MAX_SCREEN_CHARS = 1600

    data class AppCandidate(val label: String, val packageName: String)

    private val APP_ALIASES = mapOf(
        "शिव" to listOf("shiv ai", "shiv", "shiva"),
        "शिव एआई" to listOf("shiv ai", "shiv", "shiva"),
        "shiv" to listOf("shiv ai", "shiv", "shiva ai"),
        "shiv ai" to listOf("shiv ai", "shiv", "shiva"),
        "व्हाट्सएप" to listOf("whatsapp", "wa"),
        "वाट्सऐप" to listOf("whatsapp", "wa"),
        "यूट्यूब" to listOf("youtube", "yt"),
        "क्रोम" to listOf("chrome", "google chrome"),
        "कैमरा" to listOf("camera"),
        "सेटिंग्स" to listOf("settings"),
        "सिनेकोड" to listOf("cinecode", "cinecode ai", "antigem")
    )

    fun saveShivAiPackageOverride(context: Context, packageName: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_SHIV_AI_PKG, packageName.trim())
            .apply()
    }

    fun getShivAiPackageOverride(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREF_SHIV_AI_PKG, "")
            .orEmpty()
            .trim()

    suspend fun handleToolJson(
        context: Context,
        action: String,
        target: String = "",
        message: String = "",
        settingKey: String = "",
        enable: Boolean? = null,
        levelPercent: Int? = null
    ): JSONObject {
        val act = action.trim().lowercase(Locale.ROOT)
        return when (act) {
            "open_app", "launch_app", "open_shiv_ai", "bridge_shiv_ai" -> {
                val query = if (act.contains("shiv") || target.isBlank()) {
                    target.ifBlank { "Shiv AI" }
                } else {
                    target
                }
                launchAppOrBridge(context, query, promptText = message)
            }
            "draft_whatsapp", "whatsapp" -> draftWhatsAppMessage(context, target, message)
            "toggle_setting", "open_setting", "device_setting" -> toggleOrOpenDeviceSetting(
                context = context,
                setting = settingKey.ifBlank { target },
                enable = enable,
                levelPercent = levelPercent
            )
            "read_screen", "screen_context" -> JSONObject(readForegroundScreenSummary(context))
            "list_apps" -> {
                val apps = queryInstalledLauncherApps(context)
                val arr = JSONArray()
                apps.take(40).forEach { arr.put(JSONObject().put("label", it.label).put("packageName", it.packageName)) }
                JSONObject().put("ok", true).put("count", apps.size).put("apps", arr)
            }
            else -> JSONObject().put("ok", false).put("error", "Unknown system bridge action: $action")
        }
    }

    /**
     * Launches any installed Android app or bridges a text prompt directly to **Shiv AI**
     * via launcher Intent + clipboard fallback (plus custom package override support).
     */
    fun launchAppOrBridge(
        context: Context,
        query: String,
        promptText: String = ""
    ): JSONObject {
        val cleanQuery = query.trim().ifBlank { "Shiv AI" }
        val installed = queryInstalledLauncherApps(context)

        val overridePkg = getShivAiPackageOverride(context)
        val isShivQuery = expandAppAliases(cleanQuery).any { it.contains("shiv") }
        val matched = if (isShivQuery && overridePkg.isNotBlank()) {
            installed.firstOrNull { it.packageName == overridePkg }
                ?: findBestAppMatches(cleanQuery, installed).firstOrNull()
        } else {
            findBestAppMatches(cleanQuery, installed).firstOrNull()
        }

        if (matched == null) {
            return JSONObject()
                .put("ok", false)
                .put("error", "फोन पर \"$cleanQuery\" ऐप इंस्टॉल नहीं मिला।")
                .put("hint", "यदि ऐप का पैकेज नाम अलग है तो सेटिंग से कस्टम पैकेज जोड़ें।")
        }

        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isNotEmpty()) {
            copyToClipboard(context, "MYRAA App Bridge", cleanPrompt)
            // Prefer ACTION_SEND directly into target app if it handles plain text sharing.
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                `package` = matched.packageName
                putExtra(Intent.EXTRA_TEXT, cleanPrompt)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (sendIntent.resolveActivity(context.packageManager) != null) {
                runCatching { context.startActivity(sendIntent) }
                return JSONObject()
                    .put("ok", true)
                    .put("appLabel", matched.label)
                    .put("packageName", matched.packageName)
                    .put("promptForwarded", true)
                    .put("message", "${matched.label} को कमांड भेजकर खोल दिया गया है।")
            }
        }

        val launch = context.packageManager.getLaunchIntentForPackage(matched.packageName)
            ?: return JSONObject().put("ok", false).put("error", "${matched.label} को खोला नहीं जा सका।")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (cleanPrompt.isNotEmpty()) {
            launch.putExtra(Intent.EXTRA_TEXT, cleanPrompt)
        }
        runCatching { context.startActivity(launch) }
        return JSONObject()
            .put("ok", true)
            .put("appLabel", matched.label)
            .put("packageName", matched.packageName)
            .put("promptCopied", cleanPrompt.isNotEmpty())
            .put("message", if (cleanPrompt.isNotEmpty()) "${matched.label} खोला गया और कमांड क्लिपबोर्ड पर कॉपी कर दी गई है।" else "${matched.label} खोल दिया गया है।")
    }

    fun draftWhatsAppMessage(context: Context, recipientQuery: String, message: String): JSONObject {
        val waPkg = when {
            isPkgInstalled(context, "com.whatsapp") -> "com.whatsapp"
            isPkgInstalled(context, "com.whatsapp.w4b") -> "com.whatsapp.w4b"
            else -> null
        } ?: return JSONObject().put("ok", false).put("error", "फोन में WhatsApp इंस्टॉल नहीं है।")

        val text = message.trim()
        if (recipientQuery.isBlank() && text.isBlank()) {
            val launch = context.packageManager.getLaunchIntentForPackage(waPkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: return JSONObject().put("ok", false).put("error", "WhatsApp खोला नहीं जा सका।")
            return try {
                context.startActivity(launch)
                JSONObject().put("ok", true).put("message", "WhatsApp खोल दिया गया है।")
            } catch (e: Exception) {
                JSONObject().put("ok", false).put("error", e.message ?: "WhatsApp नहीं खुल सका।")
            }
        }
        val rawDigits = recipientQuery.replace(Regex("[^0-9+]"), "")
        val phoneNumber = if (rawDigits.count { it.isDigit() } >= 7) {
            rawDigits.replace("+", "")
        } else {
            lookupContactNumber(context, recipientQuery)?.replace(Regex("[^0-9]"), "")
        }

        if (!phoneNumber.isNullOrBlank()) {
            val uri = Uri.parse("https://wa.me/$phoneNumber?text=${Uri.encode(text)}")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                `package` = waPkg
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(intent)
                JSONObject()
                    .put("ok", true)
                    .put("message", "WhatsApp पर संदेश ड्राफ्ट तैयार कर दिया गया है। जांचकर भेजें दबाएं।")
            } catch (e: Exception) {
                JSONObject().put("ok", false).put("error", e.message ?: "WhatsApp ड्राफ्ट नहीं खुल सका।")
            }
        }

        // Contact unavailable -> open WhatsApp share sheet with prepared message text.
        if (text.isNotBlank()) {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                `package` = waPkg
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(shareIntent)
                JSONObject()
                    .put("ok", true)
                    .put("message", "WhatsApp पर ड्राफ्ट खोल दिया गया है — अब कॉन्टैक्ट चुनें।")
            } catch (e: Exception) {
                JSONObject().put("ok", false).put("error", e.message ?: "WhatsApp शेयर असफल रहा।")
            }
        }
        return JSONObject().put("ok", false).put("error", "कॉन्टैक्ट या संदेश स्पष्ट नहीं मिला।")
    }

    fun toggleOrOpenDeviceSetting(
        context: Context,
        setting: String,
        enable: Boolean? = null,
        levelPercent: Int? = null
    ): JSONObject {
        val key = setting.trim().lowercase(Locale.ROOT)
        return when {
            key.contains("torch") || key.contains("flash") || key.contains("टॉर्च") || key.contains("फ्लैश") -> {
                toggleTorch(context, enable ?: true)
            }
            key.contains("volume") || key.contains("आवाज़") -> {
                val pct = (levelPercent ?: if (enable == false) 10 else 65).coerceIn(0, 100)
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val target = Math.round((pct * max) / 100f).coerceIn(0, max)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                JSONObject().put("ok", true).put("message", "मीडिया वॉल्यूम $pct प्रतिशत पर सेट कर दिया गया है।")
            }
            key.contains("wifi") || key.contains("वाई") -> {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_WIFI
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
                openSettingsIntent(context, action, "वाई फाई सेटिंग्स खोल दी गई हैं।")
            }
            key.contains("internet") || key.contains("data") || key.contains("डेटा") || key.contains("नेट") -> {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                } else {
                    Settings.ACTION_WIRELESS_SETTINGS
                }
                openSettingsIntent(context, action, "इंटरनेट और मोबाइल डेटा पैनल खोल दिया गया है।")
            }
            key.contains("bluetooth") || key.contains("ब्लूटूथ") ->
                openSettingsIntent(context, Settings.ACTION_BLUETOOTH_SETTINGS, "ब्लूटूथ सेटिंग्स खोल दी गई हैं।")
            key.contains("brightness") || key.contains("display") || key.contains("ब्राइटनेस") ->
                openSettingsIntent(context, Settings.ACTION_DISPLAY_SETTINGS, "डिस्प्ले और ब्राइटनेस सेटिंग्स खोल दी गई हैं।")
            key.contains("accessibility") || key.contains("एक्सेसिबिलिटी") ->
                openSettingsIntent(context, Settings.ACTION_ACCESSIBILITY_SETTINGS, "एक्सेसिबिलिटी सेटिंग्स खोल दी गई हैं।")
            key.contains("dnd") || key.contains("disturb") ->
                openSettingsIntent(context, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, "डू नॉट डिस्टर्ब सेटिंग्स खोल दी गई हैं।")
            key.contains("battery") || key.contains("बैटरी") ->
                openSettingsIntent(context, Settings.ACTION_BATTERY_SAVER_SETTINGS, "बैटरी सेटिंग्स खोल दी गई हैं।")
            else -> openSettingsIntent(context, Settings.ACTION_SETTINGS, "डिवाइस सेटिंग्स खोल दी गई हैं।")
        }
    }

    /**
     * Reads concise, redacted current foreground screen text & error hints via [OnDemandScreenReader]
     * without retaining heavy View bitmaps in RAM or leaking password/PIN/OTP fields.
     */
    fun readForegroundScreenSummary(context: Context): String {
        val svc = AutomationAccessibilityService.instance
        val fgPkg = svc?.foregroundPackage.orEmpty()
        val map = JSONObject()

        if (PrivateSpace.pageOpen) {
            map.put("ok", false)
            map.put("accessibilityActive", svc != null)
            map.put("foregroundPackage", fgPkg)
            map.put("summaryText", "")
            map.put("errorDetected", false)
            map.put("redacted", true)
            map.put("error", "Private Space खुला है — स्क्रीन रीडिंग सुरक्षा के लिए रोकी गई है।")
            return map.toString()
        }

        if (svc == null) {
            map.put("ok", false)
            map.put("accessibilityActive", false)
            map.put("foregroundPackage", fgPkg)
            map.put("summaryText", "")
            map.put("errorDetected", false)
            map.put("redacted", true)
            map.put("error", "Accessibility सर्विस चालू नहीं है — Settings → Android Automation में चालू करें।")
            return map.toString()
        }

        val snap = OnDemandScreenReader.readCurrentScreen(maxElements = MAX_ACCESSIBILITY_NODES)
        if (snap == null) {
            map.put("ok", false)
            map.put("accessibilityActive", true)
            map.put("foregroundPackage", fgPkg)
            map.put("summaryText", "")
            map.put("errorDetected", false)
            map.put("redacted", true)
            map.put(
                "error",
                "Accessibility सर्विस चालू है, पर अभी सक्रिय विंडो पढ़ने लायक नहीं है (स्क्रीन लॉक, ट्रांज़िशन या सुरक्षित/FLAG_SECURE ऐप हो सकता है)।"
            )
            return map.toString()
        }

        val lines = LinkedHashSet<String>()
        for (el in snap.elements) {
            if (el.password) continue
            val safe = el.safeLabel.trim()
            if (safe.isNotEmpty() && !safe.equals("[REDACTED_PASSWORD_FIELD]", ignoreCase = false)) {
                lines.add(safe.take(140))
            }
        }
        val rawJoined = lines.joinToString(" | ").take(MAX_SCREEN_CHARS)
        val hasError = Regex("(error|exception|failed|429|quota|crash|denied|blocked|त्रुटि|असफल)", RegexOption.IGNORE_CASE)
            .containsMatchIn(rawJoined)
        val safeSummary = SafetyFloorRules.sanitizeAndWrapUntrustedScreenText(
            rawJoined,
            snap.packageName.ifBlank { fgPkg.ifBlank { context.packageName } }
        )

        map.put("ok", true)
        map.put("accessibilityActive", true)
        map.put("redacted", true)
        map.put("redactedFields", snap.secureBounds.size)
        map.put("foregroundPackage", snap.packageName.ifBlank { fgPkg.ifBlank { context.packageName } })
        map.put("foregroundClass", svc.foregroundClass.orEmpty())
        map.put("lineCount", lines.size)
        map.put("errorDetected", hasError)
        map.put("summaryText", safeSummary)
        return map.toString()
    }

    // ---- Pure JVM-testable matching helpers ----

    fun expandAppAliases(rawQuery: String): List<String> {
        val lower = rawQuery.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        out.add(lower)
        for ((k, aliases) in APP_ALIASES) {
            if (lower == k || lower.contains(k)) {
                out.addAll(aliases)
            }
        }
        return out.toList()
    }

    fun findBestAppMatches(query: String, installed: List<AppCandidate>): List<AppCandidate> {
        val needles = expandAppAliases(query).map { normalizeAlphaNum(it) }.filter { it.isNotEmpty() }
        if (needles.isEmpty() || installed.isEmpty()) return emptyList()

        // 1) Exact package or exact label match
        val exact = installed.filter { app ->
            val nLabel = normalizeAlphaNum(app.label)
            val nPkg = normalizeAlphaNum(app.packageName)
            needles.any { n -> nLabel == n || nPkg == n }
        }
        if (exact.isNotEmpty()) return exact

        // 2) Substring / contains match
        val partial = installed.filter { app ->
            val nLabel = normalizeAlphaNum(app.label)
            val nPkg = normalizeAlphaNum(app.packageName)
            needles.any { n -> nLabel.contains(n) || n.contains(nLabel) || nPkg.contains(n) }
        }
        if (partial.isNotEmpty()) return partial

        // 3) Fuzzy Levenshtein fallback
        val primaryNeedle = needles.first()
        val scored = installed.map { it to levenshtein(primaryNeedle, normalizeAlphaNum(it.label)) }
            .minByOrNull { it.second }
        if (scored != null && scored.second <= maxOf(2, primaryNeedle.length / 3)) {
            return listOf(scored.first)
        }
        return emptyList()
    }

    private fun queryInstalledLauncherApps(context: Context): List<AppCandidate> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val infos = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(131072L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(intent, 131072)
        }
        val map = LinkedHashMap<String, AppCandidate>()
        for (ri in infos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            val lbl = ri.loadLabel(context.packageManager)?.toString()?.trim().orEmpty()
            if (lbl.isNotEmpty()) map[pkg] = AppCandidate(lbl, pkg)
        }
        return map.values.sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    private fun lookupContactNumber(context: Context, query: String): String? {
        val needle = normalizeAlphaNum(query)
        if (needle.isEmpty()) return null
        return runCatching {
            val proj = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                proj,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val phone = c.getString(1) ?: continue
                    val norm = normalizeAlphaNum(name)
                    if (norm == needle || norm.contains(needle) || needle.contains(norm)) {
                        return@runCatching phone
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun toggleTorch(context: Context, enable: Boolean): JSONObject = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camId = cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return JSONObject().put("ok", false).put("error", "डिवाइस में फ्लैशलाइट उपलब्ध नहीं है।")
        cm.setTorchMode(camId, enable)
        JSONObject().put("ok", true).put("message", if (enable) "फ्लैशलाइट चालू कर दी गई है।" else "फ्लैशलाइट बंद कर दी गई है।")
    }.getOrElse {
        JSONObject().put("ok", false).put("error", it.message ?: "टॉर्च चालू नहीं हो सकी।")
    }

    private fun openSettingsIntent(context: Context, action: String, msg: String): JSONObject = runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        JSONObject().put("ok", true).put("message", msg)
    }.getOrElse {
        JSONObject().put("ok", false).put("error", it.message ?: "सेटिंग्स खोलने में त्रुटि आई।")
    }

    private fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun isPkgInstalled(context: Context, pkg: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    }.getOrDefault(false)

    private fun normalizeAlphaNum(raw: String): String =
        raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")

    private fun levenshtein(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(minOf(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            cur.copyInto(prev)
        }
        return prev[b.length]
    }
}
