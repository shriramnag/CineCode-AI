package ai.antigem.myraa

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ai.antigem.MainActivity
import ai.antigem.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Module 4: Autonomous Background Task Scheduler (`WorkManager`).
 *
 * Schedules battery-friendly background routines using native Android WorkManager:
 * 1) Daily morning `@MahaPauranik` YouTube Shorts (9:16) & Long Video (16:9) script/content ideas.
 * 2) Periodic GitHub Actions CI build status check with change-only Hindi alerts.
 */
object MyraaWorkScheduler {
    private const val PREFS_NAME = "myraa_work_scheduler_prefs"
    private const val PREF_MORNING_ENABLED = "morning_content_enabled"
    private const val PREF_CI_WATCH_ENABLED = "ci_monitor_enabled"
    private const val PREF_LAST_SCRIPT_PREVIEW = "last_morning_script_preview"
    private const val PREF_LAST_CI_STATUS = "last_ci_status_key"

    const val WORK_MORNING_CONTENT = "myraa_daily_maha_pauranik_content"
    const val WORK_MORNING_NOW = "myraa_now_maha_pauranik_content"
    const val WORK_CI_MONITOR = "myraa_periodic_ci_monitor"
    const val NOTIF_CHANNEL_ID = "myraa_autonomous_routines"

    private val _morningScheduleEnabled = MutableStateFlow(false)
    val morningScheduleEnabled: StateFlow<Boolean> = _morningScheduleEnabled.asStateFlow()

    private val _ciScheduleEnabled = MutableStateFlow(false)
    val ciScheduleEnabled: StateFlow<Boolean> = _ciScheduleEnabled.asStateFlow()

    private val _lastMorningIdea = MutableStateFlow("")
    val lastMorningIdea: StateFlow<String> = _lastMorningIdea.asStateFlow()

    fun syncSchedules(context: Context) {
        val app = context.applicationContext
        val sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val morning = sp.getBoolean(PREF_MORNING_ENABLED, true)
        val ciWatch = sp.getBoolean(PREF_CI_WATCH_ENABLED, false)
        _morningScheduleEnabled.value = morning
        _ciScheduleEnabled.value = ciWatch
        _lastMorningIdea.value = sp.getString(PREF_LAST_SCRIPT_PREVIEW, "").orEmpty()

        ensureChannel(app)
        val wm = WorkManager.getInstance(app)
        if (morning) enqueueMorningPeriodic(wm)
        if (ciWatch) enqueueCiPeriodic(wm)
    }

    fun setMorningContentEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_MORNING_ENABLED, enabled).apply()
        _morningScheduleEnabled.value = enabled
        val wm = WorkManager.getInstance(app)
        if (enabled) enqueueMorningPeriodic(wm) else wm.cancelUniqueWork(WORK_MORNING_CONTENT)
    }

    fun setCiMonitorEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_CI_WATCH_ENABLED, enabled).apply()
        _ciScheduleEnabled.value = enabled
        val wm = WorkManager.getInstance(app)
        if (enabled) enqueueCiPeriodic(wm) else wm.cancelUniqueWork(WORK_CI_MONITOR)
    }

    fun runMorningContentNow(context: Context) {
        val app = context.applicationContext
        ensureChannel(app)
        val req = OneTimeWorkRequestBuilder<MyraaMorningContentWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(app)
            .enqueueUniqueWork(WORK_MORNING_NOW, ExistingWorkPolicy.REPLACE, req)
    }

    fun handleToolJson(context: Context, action: String, enable: Boolean? = null): JSONObject {
        return when (action.trim().lowercase(Locale.ROOT)) {
            "enable_morning", "schedule_morning" -> {
                val next = enable ?: true
                setMorningContentEnabled(context, next)
                JSONObject().put("ok", true).put("morningContentEnabled", next)
            }
            "run_morning_now", "generate_morning_script" -> {
                runMorningContentNow(context)
                JSONObject().put("ok", true).put("queued", true)
                    .put("message", "@MahaPauranik सुबह के कंटेंट स्क्रिप्ट बैकग्राउंड में तैयार की जा रही हैं।")
            }
            "enable_ci_monitor", "schedule_ci" -> {
                val next = enable ?: true
                setCiMonitorEnabled(context, next)
                JSONObject().put("ok", true).put("ciMonitorEnabled", next)
            }
            else -> JSONObject()
                .put("ok", true)
                .put("morningContentEnabled", _morningScheduleEnabled.value)
                .put("ciMonitorEnabled", _ciScheduleEnabled.value)
                .put("lastMorningIdea", _lastMorningIdea.value)
        }
    }

    /** Pure math helper: calculates battery-friendly delay until next target local hour (default 07:00 AM). */
    fun computeInitialDelayMillis(
        nowMillis: Long,
        targetHour: Int = 7,
        targetMinute: Int = 0
    ): Long {
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val next = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, targetHour.coerceIn(0, 23))
            set(Calendar.MINUTE, targetMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (next.timeInMillis <= now.timeInMillis) {
            next.add(Calendar.DAY_OF_YEAR, 1)
        }
        return (next.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
    }

    private fun enqueueMorningPeriodic(wm: WorkManager) {
        val delayMs = computeInitialDelayMillis(System.currentTimeMillis(), targetHour = 7, targetMinute = 0)
        val req = PeriodicWorkRequestBuilder<MyraaMorningContentWorker>(24, TimeUnit.HOURS, 2, TimeUnit.HOURS)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .build()
        wm.enqueueUniquePeriodicWork(WORK_MORNING_CONTENT, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    private fun enqueueCiPeriodic(wm: WorkManager) {
        val req = PeriodicWorkRequestBuilder<MyraaCiMonitorWorker>(30, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .build()
        wm.enqueueUniquePeriodicWork(WORK_CI_MONITOR, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    internal fun recordMorningIdea(context: Context, ideaText: String) {
        val preview = ideaText.trim().take(1200)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(PREF_LAST_SCRIPT_PREVIEW, preview).apply()
        _lastMorningIdea.value = preview
    }

    internal fun checkAndUpdateLastCiKey(context: Context, statusKey: String): Boolean {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prev = sp.getString(PREF_LAST_CI_STATUS, "").orEmpty()
        if (prev == statusKey) return false
        sp.edit().putString(PREF_LAST_CI_STATUS, statusKey).apply()
        return prev.isNotBlank()
    }

    internal fun postRoutineNotification(context: Context, notifId: Int, title: String, body: String) {
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MyraaBackgroundService.EXTRA_OPEN_MYRAA, true)
        }
        val pi = PendingIntent.getActivity(
            context, notifId, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = ai.antigem.data.service.CineCodeNotificationBrand.apply(
            NotificationCompat.Builder(context, NOTIF_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_antigem)
                .setContentTitle(title)
                .setContentText(body.take(120))
                .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(650)))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT),
            context,
        ).build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, notif)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                NOTIF_CHANNEL_ID,
                "MYRAA Background Routines",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily @MahaPauranik script ideas and GitHub build updates"
            }
            nm.createNotificationChannel(ch)
        }
    }

    fun buildOfflineFallbackIdeas(): String = buildString {
        appendLine("@MahaPauranik दैनिक वीडियो आइडिया:")
        appendLine("1) Shorts (9:16): महादेव के 12 ज्योतिर्लिंगों में छिपा 1 प्राचीन रहस्य — क्लीन विज़ुअल और श्रीराम नैरेशन (45 सेकंड)।")
        appendLine("2) Shorts (9:16): हनुमान जी को क्यों मिला अष्ट सिद्धि और नौ निधि का वरदान — तेज़ हुक और भक्ति भाव (50 सेकंड)।")
        appendLine("3) Long (16:9): समुद्र मंथन की अनसुनी कथा — 14 रत्न कैसे प्रकट हुए (6 मिनट स्क्रिप्ट फ्रेमवर्क, बिना स्क्रीन टेक्स्ट ओवरले)।")
    }
}

/** Daily WorkManager job generating fresh `@MahaPauranik` Hindi content scripts and saving to SQLite + Notes. */
class MyraaMorningContentWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        MyraaMemoryStore.init(ctx)
        MyraaAgentMonitor.ensureStarted(ctx)

        val memHint = MyraaMemoryStore.buildLightweightPromptContext(ctx, "MahaPauranik youtube script video")
        val prompt = buildString {
            appendLine("Create today's fresh devotional content plan in pure Hindi Devanagari for YouTube channel @MahaPauranik.")
            appendLine("Include:")
            appendLine("- Two viral YouTube Shorts (9:16 vertical, 45s hook + story + takeaway, clean frames without burned subtitles)")
            appendLine("- One 16:9 Long Video outline (5-8 minutes documentary style for Shriram's realistic Hindi narration)")
            if (memHint.isNotBlank()) appendLine(memHint)
        }

        val payload = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            )
        )
        val res = MyraaApiFallbackManager.callGenerateContent(ctx, payload)
        val aiText = res.responseJson
            ?.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text", "")
            ?.trim()
            .orEmpty()

        val finalScript = aiText.ifBlank { MyraaWorkScheduler.buildOfflineFallbackIdeas() }
        MyraaWorkScheduler.recordMorningIdea(ctx, finalScript)
        MyraaMemoryStore.remember(
            ctx,
            category = MyraaMemoryStore.CAT_CONTENT,
            key = "latest_mahapauranik_morning",
            content = finalScript.take(380),
            importance = 4
        )
        runCatching {
            MyraaSuperTools.manageNotesJson(
                action = "create",
                kind = "note",
                title = "@MahaPauranik दैनिक स्क्रिप्ट",
                text = finalScript,
                pinned = false
            )
        }
        MyraaWorkScheduler.postRoutineNotification(
            ctx,
            notifId = 4401,
            title = "@MahaPauranik: आज की स्क्रिप्ट तैयार है",
            body = finalScript
        )
        return Result.success()
    }
}

/** Battery-friendly WorkManager worker monitoring GitHub Actions build completions cleanly. */
class MyraaCiMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        MyraaAgentMonitor.ensureStarted(ctx)
        val res = runCatching { MyraaDevTools.checkBuildStatusJson() }.getOrNull()
            ?: return Result.success()
        if (!res.optBoolean("ok")) return Result.success()

        val runObj = res.optJSONObject("latestRun") ?: return Result.success()
        val id = runObj.optLong("id", 0L)
        val status = runObj.optString("status", "")
        val conclusion = runObj.optString("conclusion", "")
        val key = "$id|$status|$conclusion"

        if (status == "completed" && MyraaWorkScheduler.checkAndUpdateLastCiKey(ctx, key)) {
            val hindiConclusion = if (conclusion == "success") "सफलतापूर्वक पूरा हो गया है" else "त्रुटि ($conclusion) के साथ रुका है"
            val msg = "CineCode-AI गिटहब बिल्ड #$id $hindiConclusion।"
            MyraaWorkScheduler.postRoutineNotification(
                ctx,
                notifId = 4402,
                title = "CineCode-AI बिल्ड अपडेट",
                body = msg
            )
        }
        return Result.success()
    }
}
