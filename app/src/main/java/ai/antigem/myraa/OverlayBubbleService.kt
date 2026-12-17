package ai.antigem.myraa

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import ai.antigem.MainActivity
import ai.antigem.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Module 6: Floating Vision & Screen Assistant (`OverlayBubbleService`).
 *
 * Ultra-lightweight toggleable `SYSTEM_ALERT_WINDOW` Service optimized for 4GB RAM devices
 * (pure Android Views, zero extra Compose runtime in background Service).
 * Stays accessible over other apps and in-app browsers; when tapped, lets the user scan the
 * visible screen or error message and delivers instant streamed Hindi voice/text fixes.
 */
class OverlayBubbleService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wm: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var actionPanel: LinearLayout? = null
    private var statusTextView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var scanJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        MyraaMemoryStore.init(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            setEnabledPref(this, false)
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            setEnabledPref(this, false)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureForeground()
        if (rootContainer == null) {
            attachFloatingBubble()
        }
        _isRunning.value = true
        setEnabledPref(this, true)

        if (intent?.action == ACTION_SCAN_NOW) {
            panelExpanded = true
            updatePanelVisibility()
            scanScreenAndGuide()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        removeFloatingBubble()
        _isRunning.value = false
        scope.cancel()
        super.onDestroy()
    }

    private var panelExpanded = false

    private fun attachFloatingBubble() {
        val wManager = wm ?: return
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        val orbSize = dp(48)
        val orb = TextView(this).apply {
            text = "मा"
            setTextColor(Color.parseColor("#22D3EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E60A101D"))
                setStroke(dp(2), Color.parseColor("#22D3EE"))
            }
            elevation = dp(6).toFloat()
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#EE0A101D"))
                setStroke(dp(1), Color.parseColor("#6622D3EE"))
            }
        }

        val status = TextView(this).apply {
            text = "मायरा विज़न असिस्टेंट तैयार है।"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, dp(6))
        }
        statusTextView = status

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btnRow.addView(makeChip("स्क्रीन पढ़ें", "#22D3EE") { scanScreenAndGuide() })
        btnRow.addView(makeSpacer(dp(6)))
        btnRow.addView(makeChip("बोलें", "#10B981") { MyraaBackgroundService.talkNow(this) })
        btnRow.addView(makeSpacer(dp(6)))
        btnRow.addView(makeChip("ऐप", "#F59E0B") { openFullMyraa() })
        btnRow.addView(makeSpacer(dp(6)))
        btnRow.addView(makeChip("✕", "#EF4444") {
            setEnabledPref(this, false)
            stopSelfCleanly()
        })

        panel.addView(status)
        panel.addView(btnRow)
        actionPanel = panel

        container.addView(orb, LinearLayout.LayoutParams(orbSize, orbSize))
        container.addView(panel, LinearLayout.LayoutParams(dp(250), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(180)
        }
        layoutParams = params

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false

        orb.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = params.x
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) dragged = true
                    if (dragged) {
                        params.x = (startX - dx).coerceAtLeast(0)
                        params.y = (startY + dy).coerceAtLeast(60)
                        runCatching { wManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        panelExpanded = !panelExpanded
                        updatePanelVisibility()
                    }
                    true
                }
                else -> false
            }
        }

        rootContainer = container
        runCatching { wManager.addView(container, params) }
    }

    private fun updatePanelVisibility() {
        actionPanel?.visibility = if (panelExpanded) View.VISIBLE else View.GONE
    }

    private fun scanScreenAndGuide() {
        scanJob?.cancel()
        statusTextView?.text = "स्क्रीन जाँची जा रही है..."
        scanJob = scope.launch(Dispatchers.IO) {
            val accJson = JSONObject(MyraaSystemBridge.readForegroundScreenSummary(this@OverlayBubbleService))
            var fgPkg = accJson.optString("foregroundPackage", "")
            var screenText = accJson.optString("summaryText", "")

            if (screenText.isBlank()) {
                val devRes = runCatching { MyraaDevTools.inspectScreenJson(maxElements = 40) }.getOrNull()
                if (devRes != null && devRes.optBoolean("ok")) {
                    fgPkg = devRes.optString("packageName", fgPkg)
                    screenText = devRes.optString("uiTree").ifBlank { devRes.optString("phoneState", "") }
                }
            }

            if (screenText.isBlank()) {
                val hint = "वर्तमान स्क्रीन पढ़ने के लिए फोन सेटिंग्स में AntiGem Accessibility सेवा चालू करें।"
                launch(Dispatchers.Main) { statusTextView?.text = hint }
                MyraaStreamingVoice.speakNormalized(hint, wait = false)
                return@launch
            }

            val memHint = MyraaMemoryStore.buildLightweightPromptContext(this@OverlayBubbleService, screenText)
            val prompt = buildString {
                appendLine("You are MYRAA floating assistant watching app package: ${fgPkg.ifBlank { "unknown" }}.")
                if (memHint.isNotBlank()) appendLine(memHint)
                appendLine("Visible screen text/elements: $screenText")
                appendLine("Summarize what is happening on screen or explain the exact quick fix if there is an error. Answer in 2 short pure Hindi Devanagari sentences.")
            }

            val payload = JSONObject().put(
                "contents",
                JSONArray().put(
                    JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            val ai = MyraaApiFallbackManager.callGenerateContent(this@OverlayBubbleService, payload)
            val reply = ai.responseJson
                ?.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?.trim()
                .orEmpty()
                .ifBlank {
                    "स्क्रीन का टेक्स्ट पढ़ा गया: ${screenText.take(140)}"
                }

            launch(Dispatchers.Main) {
                panelExpanded = true
                updatePanelVisibility()
                statusTextView?.text = reply
            }
            MyraaStreamingVoice.speakNormalized(reply, wait = false)
        }
    }

    private fun openFullMyraa() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MyraaBackgroundService.EXTRA_OPEN_MYRAA, true)
        }
        runCatching { startActivity(intent) }
    }

    private fun makeChip(label: String, colorHex: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor(colorHex).let { c ->
                    Color.argb(56, Color.red(c), Color.green(c), Color.blue(c))
                })
                setStroke(1, Color.parseColor(colorHex))
            }
            setOnClickListener { onClick() }
        }

    private fun makeSpacer(widthPx: Int): View =
        View(this).apply {
            layoutParams = LinearLayout.LayoutParams(widthPx, 1)
        }

    private fun removeFloatingBubble() {
        val view = rootContainer ?: return
        runCatching { wm?.removeView(view) }
        rootContainer = null
        actionPanel = null
        statusTextView = null
    }

    private fun stopSelfCleanly() {
        removeFloatingBubble()
        _isRunning.value = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun ensureForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(CHANNEL_ID, "MYRAA Floating Vision", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
        }
        val stopPi = PendingIntent.getService(
            this,
            91,
            Intent(this, OverlayBubbleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = ai.antigem.data.service.CineCodeNotificationBrand.apply(
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_antigem)
                .setContentTitle("MYRAA फ़्लोटिंग विज़न चालू है")
                .setContentText("स्क्रीन पढ़ने या मदद के लिए बबल पर टैप करें")
                .addAction(0, "बंद करें", stopPi)
                .setOngoing(true)
                .setSilent(true),
            this,
        ).build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
        private const val PREFS_NAME = "myraa_overlay_vision_prefs"
        private const val PREF_ENABLED = "vision_bubble_enabled"
        private const val CHANNEL_ID = "myraa_overlay_vision_channel"
        private const val NOTIF_ID = 4409
        const val ACTION_START = "ai.antigem.myraa.OVERLAY_START"
        const val ACTION_STOP = "ai.antigem.myraa.OVERLAY_STOP"
        const val ACTION_SCAN_NOW = "ai.antigem.myraa.OVERLAY_SCAN"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun isEnabledPref(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(PREF_ENABLED, false)

        private fun setEnabledPref(context: Context, enabled: Boolean) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(PREF_ENABLED, enabled).apply()
        }

        fun start(context: Context, scanImmediately: Boolean = false): Boolean {
            val app = context.applicationContext
            if (!Settings.canDrawOverlays(app)) return false
            setEnabledPref(app, true)
            val intent = Intent(app, OverlayBubbleService::class.java).apply {
                action = if (scanImmediately) ACTION_SCAN_NOW else ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
            return true
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            setEnabledPref(app, false)
            runCatching { app.stopService(Intent(app, OverlayBubbleService::class.java)) }
            _isRunning.value = false
        }

        fun syncWithPrefs(context: Context) {
            if (isEnabledPref(context) && Settings.canDrawOverlays(context)) {
                start(context, scanImmediately = false)
            }
        }
    }
}
