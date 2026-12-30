package ai.antigem.myraa

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import ai.antigem.MainActivity
import ai.antigem.data.jarvis.JarvisVoice
import ai.antigem.data.security.AppIntentKey
import ai.antigem.data.voice.AgyVoiceCall
import ai.antigem.data.voice.VoiceCallLauncher
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

private val MyraaCyan = Color(0xFF22D3EE)
private val MyraaGreen = Color(0xFF22C55E)
private val MyraaAmber = Color(0xFFF59E0B)
private val MyraaRed = Color(0xFFEF4444)
private val MyraaGlass = Color(0xF009101E)

/**
 * Provides both:
 * 1) A system-wide draggable floating MYRAA bubble over other apps (`SYSTEM_ALERT_WINDOW`).
 * 2) [MyraaFloatingInAppBubble] Composable rendered over Chat/IDE/Terminal inside CineCode-AI
 *    with zero overlay permission needed.
 */
object MyraaFloatingOverlay : LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var app: Context? = null
    private var wm: WindowManager? = null
    private var attached = false

    private class OverlayWin(val view: View, val params: WindowManager.LayoutParams)
    private var orbWin: OverlayWin? = null
    private var cardWin: OverlayWin? = null
    private var targetWin: OverlayWin? = null
    private var orbSize = IntSize.Zero

    private val cardExpanded = MutableStateFlow(false)
    private val overDropTarget = MutableStateFlow(false)

    private data class OverlayVis(val showOrb: Boolean, val showCard: Boolean)

    fun attach(context: Context) {
        if (attached) return
        attached = true
        val a = context.applicationContext
        app = a
        wm = a.getSystemService(WindowManager::class.java)
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        scope.launch {
            combine(
                MyraaAgentMonitor.floatingBubbleEnabled,
                MyraaAgentMonitor.floatingTemporarilyHidden,
                VoiceCallLauncher.appVisible,
                AgyVoiceCall.state.map { it.active }.distinctUntilChanged(),
                combine(cardExpanded, MyraaBackgroundService.voiceState) { exp, vs ->
                    exp || vs != MyraaBackgroundService.VoiceState.IDLE
                }
            ) { enabled, hidden, appVisible, inCall, activeCard ->
                val base = enabled && !hidden && !appVisible && !inCall && Settings.canDrawOverlays(a)
                OverlayVis(showOrb = base, showCard = base && activeCard)
            }.distinctUntilChanged().collect { vis ->
                applyVisibility(vis)
            }
        }
    }

    private fun applyVisibility(vis: OverlayVis) {
        if (vis.showOrb || vis.showCard) {
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }
        if (vis.showOrb) {
            if (orbWin == null) {
                targetWin = removeWin(targetWin)
                targetWin = addTargetWin()
                orbWin = addOrbWin()
            }
        } else {
            orbWin = removeWin(orbWin)
            targetWin = removeWin(targetWin)
        }
        if (vis.showCard) {
            if (cardWin == null) cardWin = addCardWin()
        } else {
            cardWin = removeWin(cardWin)
        }
        if (orbWin == null && cardWin == null) {
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
        }
    }

    private fun openMainMyraa(ctx: Context) {
        cardExpanded.value = false
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MyraaBackgroundService.EXTRA_OPEN_MYRAA, true)
            AppIntentKey.sign(ctx, this, AppIntentKey.MYRAA_OPEN)
        }
        runCatching { ctx.startActivity(intent) }
    }

    private fun overlayParams(w: Int, h: Int, flags: Int): WindowManager.LayoutParams = WindowManager.LayoutParams(
        w,
        h,
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
        flags,
        PixelFormat.TRANSLUCENT
    )

    private fun addComposeWin(frame: FrameLayout, params: WindowManager.LayoutParams): OverlayWin? {
        val w = wm ?: return null
        return runCatching {
            frame.setViewTreeLifecycleOwner(this)
            frame.setViewTreeSavedStateRegistryOwner(this)
            w.addView(frame, params)
            OverlayWin(frame, params)
        }.getOrNull()
    }

    private fun removeWin(win: OverlayWin?): OverlayWin? {
        if (win != null) runCatching { wm?.removeView(win.view) }
        return null
    }

    private fun dp(v: Int): Int {
        val density = app?.resources?.displayMetrics?.density ?: 2.5f
        return (v * density).roundToInt()
    }

    @SuppressLint("RtlHardcoded")
    private fun addOrbWin(): OverlayWin? {
        val a = app ?: return null
        val dm = a.resources.displayMetrics
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val params = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, flags).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dm.widthPixels - dp(68)
            y = (dm.heightPixels * 0.42f).toInt()
        }
        val frame = OrbDragFrame(a).apply {
            onTap = { cardExpanded.value = !cardExpanded.value }
            onLongPress = { MyraaBackgroundService.talkNow(a) }
            onDragStart = { targetWin?.view?.visibility = View.VISIBLE }
            onDrag = { dx, dy, rawX, rawY ->
                orbWin?.let { win ->
                    win.params.x = (win.params.x + dx.roundToInt()).coerceIn(0, dm.widthPixels - orbSize.width.coerceAtLeast(dp(48)))
                    win.params.y = (win.params.y + dy.roundToInt()).coerceIn(dp(24), dm.heightPixels - orbSize.height.coerceAtLeast(dp(48)))
                    runCatching { wm?.updateViewLayout(win.view, win.params) }
                    val inDropZone = rawY > dm.heightPixels - dp(125) &&
                        kotlin.math.abs(rawX - dm.widthPixels / 2f) < dp(75)
                    overDropTarget.value = inDropZone
                }
            }
            onDragEnd = { rawX, rawY ->
                targetWin?.view?.visibility = View.GONE
                val droppedOnHide = overDropTarget.value ||
                    (rawY > dm.heightPixels - dp(125) && kotlin.math.abs(rawX - dm.widthPixels / 2f) < dp(75))
                overDropTarget.value = false
                if (droppedOnHide) {
                    MyraaAgentMonitor.setFloatingTemporarilyHidden(true)
                } else {
                    orbWin?.let { win ->
                        val snapX = if (win.params.x + orbSize.width / 2 < dm.widthPixels / 2) dp(8) else dm.widthPixels - orbSize.width.coerceAtLeast(dp(54)) - dp(8)
                        win.params.x = snapX
                        runCatching { wm?.updateViewLayout(win.view, win.params) }
                    }
                }
            }
            addView(
                ComposeView(a).apply {
                    setContent {
                        MyraaOrbBadge(
                            onSize = { orbSize = it }
                        )
                    }
                }
            )
        }
        return addComposeWin(frame, params)
    }

    private fun addTargetWin(): OverlayWin? {
        val a = app ?: return null
        val params = overlayParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(32)
        }
        val frame = FrameLayout(a).apply {
            visibility = View.GONE
            addView(
                ComposeView(a).apply {
                    setContent {
                        val over by overDropTarget.collectAsState()
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(if (over) MyraaRed.copy(alpha = 0.9f) else MyraaGlass)
                                .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Hide MYRAA bubble", tint = Color.White)
                        }
                    }
                }
            )
        }
        return addComposeWin(frame, params)
    }

    private fun addCardWin(): OverlayWin? {
        val a = app ?: return null
        val params = overlayParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(24)
        }
        val frame = FrameLayout(a).apply {
            addView(
                ComposeView(a).apply {
                    setContent {
                        MyraaQuickFloatingCard(
                            onDismiss = { cardExpanded.value = false },
                            onOpenFullMyraa = { openMainMyraa(a) },
                            allowTextInput = false
                        )
                    }
                }
            )
        }
        return addComposeWin(frame, params)
    }

    @SuppressLint("ViewConstructor")
    private class OrbDragFrame(context: Context) : FrameLayout(context) {
        var onTap: () -> Unit = {}
        var onLongPress: () -> Unit = {}
        var onDragStart: () -> Unit = {}
        var onDrag: (dx: Float, dy: Float, rawX: Float, rawY: Float) -> Unit = { _, _, _, _ -> }
        var onDragEnd: (rawX: Float, rawY: Float) -> Unit = { _, _ -> }

        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var dragging = false
        private var longFired = false
        private val longRun = Runnable {
            longFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onLongPress()
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; lastX = e.rawX; lastY = e.rawY
                    dragging = false; longFired = false
                    postDelayed(longRun, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && !longFired && hypot(e.rawX - downX, e.rawY - downY) > slop) {
                        dragging = true
                        removeCallbacks(longRun)
                        onDragStart()
                    }
                    if (dragging) {
                        onDrag(e.rawX - lastX, e.rawY - lastY, e.rawX, e.rawY)
                        lastX = e.rawX; lastY = e.rawY
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(longRun)
                    if (dragging) onDragEnd(e.rawX, e.rawY)
                    else if (!longFired && e.actionMasked == MotionEvent.ACTION_UP) onTap()
                }
            }
            return true
        }
    }
}

@Composable
private fun MyraaOrbBadge(
    onSize: (IntSize) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val snap by MyraaAgentMonitor.snapshot.collectAsState()
    val voiceState by MyraaBackgroundService.voiceState.collectAsState()

    val ringColor = when {
        voiceState == MyraaBackgroundService.VoiceState.LISTENING -> MyraaGreen
        voiceState == MyraaBackgroundService.VoiceState.THINKING -> MyraaAmber
        snap.attention.isNotEmpty() -> MyraaAmber
        snap.editingNow.isNotEmpty() || snap.running.isNotEmpty() -> MyraaGreen
        snap.waitingTimerLabel != null -> MyraaCyan
        snap.errors.isNotEmpty() -> MyraaRed
        else -> MyraaCyan
    }

    Box(
        modifier = modifier
            .onSizeChanged(onSize)
            .size(50.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(ringColor.copy(alpha = 0.38f), Color(0xEB070C17))
                )
            )
            .border(1.8.dp, ringColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (voiceState == MyraaBackgroundService.VoiceState.LISTENING) Icons.Default.Mic else Icons.Outlined.AutoAwesome,
                contentDescription = "MYRAA Floating Bubble",
                tint = ringColor,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = "MYRAA",
                color = Color.White,
                fontSize = 7.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun MyraaQuickFloatingCard(
    onDismiss: () -> Unit,
    onOpenFullMyraa: () -> Unit,
    allowTextInput: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by MyraaAgentMonitor.snapshot.collectAsState()
    val voiceState by MyraaBackgroundService.voiceState.collectAsState()
    val lastHeard by MyraaBackgroundService.lastHeard.collectAsState()
    val lastReply by MyraaBackgroundService.lastReply.collectAsState()
    var cmdInput by remember { mutableStateOf("") }

    val statusColor = when {
        snap.attention.isNotEmpty() -> MyraaAmber
        snap.waitingTimerLabel != null -> MyraaCyan
        snap.running.isNotEmpty() || snap.editingNow.isNotEmpty() -> MyraaGreen
        snap.errors.isNotEmpty() -> MyraaRed
        else -> MyraaCyan
    }

    val summaryLine = when {
        voiceState == MyraaBackgroundService.VoiceState.LISTENING -> "सुन रही हूँ... बोलिए"
        voiceState == MyraaBackgroundService.VoiceState.THINKING -> "जवाब तैयार कर रही हूँ..."
        snap.waitingTimerLabel != null -> snap.waitingTimerLabel!!
        snap.editingNow.isNotEmpty() -> "Editing ${snap.editingNow.joinToString(", ")}"
        snap.running.isNotEmpty() -> snap.running.first().detail
        snap.errors.isNotEmpty() -> "Error: ${snap.errors.first().detail}"
        else -> snap.latestAgentNote.ifBlank { "MYRAA तैयार है" }
    }

    Column(
        modifier = Modifier
            .widthIn(min = 250.dp, max = 330.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MyraaGlass)
            .border(1.dp, statusColor.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "MYRAA · ${snap.currentChatTitle.ifBlank { "Live" }}",
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Default.OpenInNew,
                contentDescription = "Open 3D MYRAA",
                tint = MyraaCyan,
                modifier = Modifier.size(18.dp).clickable { onOpenFullMyraa() }
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Default.Close,
                contentDescription = "Close",
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp).clickable { onDismiss() }
            )
        }

        Text(
            text = summaryLine,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (lastHeard.isNotBlank() || lastReply.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (lastHeard.isNotBlank()) {
                    Text("आप: $lastHeard", color = MyraaCyan, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (lastReply.isNotBlank()) {
                    Text("MYRAA: $lastReply", color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Quick 1-tap question/approval buttons directly inside floating card
        snap.attention.firstOrNull()?.let { att ->
            if (att.kind == "question" && att.toolCall?.questionnaire != null) {
                val opts = att.toolCall.questionnaire.questions.firstOrNull()?.options?.take(3).orEmpty()
                if (opts.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        opts.forEach { opt ->
                            Text(
                                text = opt.label,
                                color = Color.Black,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MyraaAmber)
                                    .clickable {
                                        scope.launch {
                                            MyraaAgentMonitor.answerPendingQuestion(att.chatId, opt.label)
                                        }
                                    }
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            } else if (att.kind == "approval" && att.toolCall != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MyraaGreen.copy(alpha = 0.22f))
                            .border(1.dp, MyraaGreen, RoundedCornerShape(8.dp))
                            .clickable {
                                scope.launch { MyraaAgentMonitor.resolveApproval(att.chatId, allow = true, reason = null) }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Check, null, tint = MyraaGreen, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Approve", color = Color.White, fontSize = 10.sp)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MyraaRed.copy(alpha = 0.22f))
                            .border(1.dp, MyraaRed, RoundedCornerShape(8.dp))
                            .clickable {
                                scope.launch { MyraaAgentMonitor.resolveApproval(att.chatId, allow = false, reason = "Denied") }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Close, null, tint = MyraaRed, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Deny", color = Color.White, fontSize = 10.sp)
                    }
                }
            }
        }

        // Quick 1-tap Presets across screens
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(
                "Status" to {
                    val txt = MyraaAgentMonitor.toSpokenSummary()
                    scope.launch { MyraaVoiceRouter.speakSmart(context, txt, wait = false) }
                },
                "Build" to {
                    scope.launch {
                        val res = MyraaDevTools.checkBuildStatusJson()
                        val run = res.optJSONObject("latestRun")
                        AppToastHelper.showToast(
                            if (res.optBoolean("ok")) "CI: ${run?.optString("status")} ${run?.optString("conclusion")}" else "CI check failed",
                            ChatToastType.INFO
                        )
                    }
                },
                "Screen" to {
                    scope.launch {
                        val res = MyraaDevTools.inspectScreenJson()
                        AppToastHelper.showToast(
                            if (res.optBoolean("ok")) res.optString("phoneState").take(90) else res.optString("error", "Accessibility off"),
                            ChatToastType.INFO
                        )
                    }
                },
                "See" to {
                    scope.launch {
                        val res = MyraaSuperTools.seeScreenJson()
                        val msg = res.optString("visionAnalysis")
                            .ifBlank { res.optString("screenMeta") }
                            .ifBlank { res.optString("error", "Screen off") }
                        AppToastHelper.showToast(msg.take(100), ChatToastType.INFO)
                        if (res.optBoolean("ok") && msg.isNotBlank()) {
                            MyraaVoiceRouter.speakSmart(context, msg.take(160), wait = false)
                        }
                    }
                },
                "Brief" to {
                    scope.launch {
                        val res = MyraaSuperTools.runSmartRoutineJson("morning_briefing")
                        val notesCount = res.optInt("notesCount", 0)
                        val msg = "${MyraaAgentMonitor.toSpokenSummary()} Notes: $notesCount."
                        MyraaVoiceRouter.speakSmart(context, msg, wait = false)
                        AppToastHelper.showToast(msg.take(90), ChatToastType.INFO)
                    }
                },
                "9:16" to {
                    MyraaAgentMonitor.setVideoFormatPref(context, MyraaVideoTools.VideoAspectFormat.SHORTS_9_16)
                    AppToastHelper.showToast("Video Preset: 9:16 Shorts", ChatToastType.INFO)
                },
                "16:9" to {
                    MyraaAgentMonitor.setVideoFormatPref(context, MyraaVideoTools.VideoAspectFormat.LONG_16_9)
                    AppToastHelper.showToast("Video Preset: 16:9 Long Video", ChatToastType.INFO)
                }
            ).forEach { (label, onTap) ->
                Text(
                    text = label,
                    color = MyraaCyan,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MyraaCyan.copy(alpha = 0.14f))
                        .border(1.dp, MyraaCyan.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .clickable { onTap() }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        if (allowTextInput) {
            val sendText = {
                val txt = cmdInput.trim()
                if (txt.isNotEmpty()) {
                    cmdInput = ""
                    MyraaBackgroundService.runVoiceQuery(context, txt)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = cmdInput,
                    onValueChange = { cmdInput = it },
                    placeholder = { Text("MYRAA से बोलें या लिखें...", color = Color.White.copy(alpha = 0.45f), fontSize = 10.5.sp) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendText() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = MyraaCyan,
                        focusedBorderColor = MyraaCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                    )
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MyraaCyan)
                        .clickable { sendText() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Send, null, tint = Color.Black, modifier = Modifier.size(15.dp))
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MyraaCyan.copy(alpha = 0.22f))
                    .border(1.dp, MyraaCyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .clickable { MyraaBackgroundService.talkNow(context) }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Mic, null, tint = MyraaCyan, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Talk", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable {
                        val txt = MyraaAgentMonitor.toSpokenSummary()
                        scope.launch { MyraaVoiceRouter.speakSmart(context, txt, wait = false) }
                        AppToastHelper.showToast("MYRAA Status Spoken", ChatToastType.INFO)
                    }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MyraaCyan, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Report", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * In-app draggable MYRAA floating bubble shown over Chat/IDE/Terminal screens
 * whenever floating bubble mode is enabled.
 */
@Composable
fun MyraaFloatingInAppBubble(
    onOpenMyraa: () -> Unit,
    modifier: Modifier = Modifier
) {
    val enabled by MyraaAgentMonitor.floatingBubbleEnabled.collectAsState()
    val hidden by MyraaAgentMonitor.floatingTemporarilyHidden.collectAsState()
    if (!enabled || hidden) return

    var parentSize by remember { mutableStateOf(IntSize.Zero) }
    var offsetX by remember { mutableFloatStateOf(24f) }
    var offsetY by remember { mutableFloatStateOf(480f) }
    var panelOpen by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { parentSize = it }
    ) {
        Column(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .pointerInput(parentSize) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val maxX = (parentSize.width - 140).coerceAtLeast(100).toFloat()
                        val maxY = (parentSize.height - 160).coerceAtLeast(160).toFloat()
                        offsetX = (offsetX + dragAmount.x).coerceIn(0f, maxX)
                        offsetY = (offsetY + dragAmount.y).coerceIn(60f, maxY)
                    }
                },
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MyraaOrbBadge(
                modifier = Modifier.clickable { panelOpen = !panelOpen }
            )

            AnimatedVisibility(
                visible = panelOpen,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                MyraaQuickFloatingCard(
                    onDismiss = { panelOpen = false },
                    onOpenFullMyraa = {
                        panelOpen = false
                        onOpenMyraa()
                    },
                    allowTextInput = true
                )
            }
        }
    }
}
