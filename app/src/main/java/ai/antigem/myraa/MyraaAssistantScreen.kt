package ai.antigem.myraa

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import ai.antigem.data.jarvis.AndroidSpeechTranscriber
import ai.antigem.data.jarvis.JarvisVoice
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val HudBg = Color(0xEB070C17)
private val HudBorder = Color(0x6622D3EE)
private val HudCyan = Color(0xFF22D3EE)
private val HudGreen = Color(0xFF22C55E)
private val HudAmber = Color(0xFFF59E0B)
private val HudRed = Color(0xFFEF4444)
private val HudPurple = Color(0xFFA855F7)

/**
 * Full-screen MYRAA 3D Assistant integrated inside CineCode-AI (created by Shriram Nag).
 *
 * Hosts the cleaned MYRAA WebView (`assets/myraa/index.html`) backed by [MyraaNativeBridge],
 * plus a live AGY & coding agent monitor showing currently editing files, main modified files,
 * errors, completion %, remaining steps, and project completion reports.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MyraaAssistantScreen(
    isVisible: Boolean,
    onClose: () -> Unit,
    onOpenJarvisSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by MyraaAgentMonitor.snapshot.collectAsState()
    val speakFilter by MyraaAgentMonitor.speakFilterMode.collectAsState()
    val languageMode by MyraaAgentMonitor.languageMode.collectAsState()
    val backgroundEnabled by MyraaAgentMonitor.backgroundModeEnabled.collectAsState()
    val floatingEnabled by MyraaAgentMonitor.floatingBubbleEnabled.collectAsState()
    val voiceOption by MyraaAgentMonitor.voiceOption.collectAsState()
    val ttsRate by MyraaAgentMonitor.ttsRate.collectAsState()
    val videoFormatPref by MyraaAgentMonitor.videoFormatPref.collectAsState()
    val buildWatcherEnabled by MyraaDevTools.buildWatcherEnabled.collectAsState()
    val videoRenderState by MyraaVideoTools.renderState.collectAsState()
    val visualTimelineSession by MyraaVisualTimelineTracker.session.collectAsState()
    val voiceStudioState by MyraaVoiceStudio.state.collectAsState()
    val transcriptHistory by MyraaAgentMonitor.transcriptHistory.collectAsState()
    val saveVoiceTranscript by MyraaAgentMonitor.saveVoiceTranscript.collectAsState()
    val appInForeground by AppForegroundState.isForeground.collectAsState()
    val buildSummary by MyraaDevTools.latestBuildStatus.collectAsState()
    val localMemCount by MyraaMemoryStore.memoryCount.collectAsState()
    val apiPoolSize by MyraaApiFallbackManager.poolSize.collectAsState()
    val activeProviderLabel by MyraaApiFallbackManager.activeProviderLabel.collectAsState()
    val morningEnabled by MyraaWorkScheduler.morningScheduleEnabled.collectAsState()
    val ciWatchEnabled by MyraaWorkScheduler.ciScheduleEnabled.collectAsState()
    val overlayVisionRunning by OverlayBubbleService.isRunning.collectAsState()
    val bookRagChunks by MyraaBookRagStore.indexedChunksCount.collectAsState()

    var boardExpanded by remember { mutableStateOf(false) }
    var selectedAgent by remember { mutableStateOf("AGY") }
    var quickGoal by remember { mutableStateOf("") }
    var quickMemoryNote by remember { mutableStateOf("") }
    var backupKeyDraft by remember { mutableStateOf("") }
    var localFactDraft by remember { mutableStateOf("") }
    var customBossDraft by remember { mutableStateOf(MyraaMemoryStore.getCustomUserName(context)) }
    val activeBossName by MyraaMemoryStore.activeBossName.collectAsState()
    var ragQueryDraft by remember { mutableStateOf("") }
    var shivPkgDraft by remember { mutableStateOf(MyraaSystemBridge.getShivAiPackageOverride(context)) }
    val customVersionText = remember { MyraaVersioning.getCurrentVersion(context) }
    var checkingBuild by remember { mutableStateOf(false) }
    var selectedVideoSource by remember { mutableStateOf("") }
    var videoTopicDraft by remember { mutableStateOf("") }
    var showVisualTimeline by remember { mutableStateOf(false) }
    var showKineticTextDialog by remember { mutableStateOf(false) }
    var selectedCastRole by remember { mutableStateOf(MyraaVoiceStudio.CharacterRole.HERO_SHRIRAM) }
    var pendingPermCallback by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var pendingWebPermRequest by remember { mutableStateOf<PermissionRequest?>(null) }

    // Hands-Free Voice Loop + Voice-Only Clean Mode (zero live auto-typing by default)
    var handsFreeActive by remember { mutableStateOf(false) }
    var handsFreePhase by remember { mutableStateOf("idle") } // idle | listening | thinking | speaking
    val handsFreeTranscriber = remember {
        AndroidSpeechTranscriber(context.applicationContext) {
            MyraaAgentMonitor.languageMode.value.sttLocale
        }
    }
    var handsFreeJob by remember { mutableStateOf<Job?>(null) }
    var handsFreeSilenceJob by remember { mutableStateOf<Job?>(null) }
    var handsFreeLatestPartial by remember { mutableStateOf("") }

    fun stopHandsFreeLoop() {
        handsFreeActive = false
        handsFreePhase = "idle"
        handsFreeLatestPartial = ""
        handsFreeSilenceJob?.cancel()
        handsFreeSilenceJob = null
        handsFreeJob?.cancel()
        handsFreeJob = null
        runCatching { handsFreeTranscriber.cancelTranscriptionSession() }
    }

    fun startHandsFreeListening() {
        if (!handsFreeActive || !isVisible || !AppForegroundState.isForeground.value) return
        handsFreePhase = "listening"
        handsFreeLatestPartial = ""
        handsFreeSilenceJob?.cancel()
        var dispatched = false

        fun sendUtterance(rawUtterance: String) {
            val clean = rawUtterance.trim()
            if (dispatched || !handsFreeActive || !HandsFreeVoiceRules.isValidUtteranceToSend(clean)) return
            dispatched = true
            handsFreeSilenceJob?.cancel()
            runCatching { handsFreeTranscriber.cancelTranscriptionSession() }
            handsFreeJob?.cancel()
            handsFreeJob = scope.launch {
                handsFreePhase = "thinking"
                if (HandsFreeVoiceRules.shouldPersistTranscript(MyraaAgentMonitor.saveVoiceTranscript.value)) {
                    MyraaAgentMonitor.appendTranscript("user", clean)
                }
                val hasKey = MyraaApiFallbackManager.refreshPoolCount(context) > 0 ||
                    MyraaNativeBridge.readSavedGeminiKey(context).isNotBlank()
                handsFreePhase = "speaking"
                val replyText = if (hasKey) {
                    val res = MyraaStreamingVoice.runStreamingTurnAndSpeak(context, clean)
                    val out = res.fullReply.ifBlank { MyraaAgentMonitor.toSpokenSummary() }
                    if (!res.ok || res.streamedSentences == 0) {
                        MyraaVoiceRouter.speakSmart(context, out, wait = true)
                    }
                    out
                } else {
                    val fallback = MyraaAgentMonitor.toSpokenSummary()
                    MyraaVoiceRouter.speakSmart(context, fallback, wait = true)
                    fallback
                }
                if (HandsFreeVoiceRules.shouldPersistTranscript(MyraaAgentMonitor.saveVoiceTranscript.value)) {
                    MyraaAgentMonitor.appendTranscript("model", replyText)
                }
                if (handsFreeActive && isVisible && AppForegroundState.isForeground.value && isActive) {
                    delay(350L)
                    startHandsFreeListening()
                } else {
                    handsFreePhase = "idle"
                }
            }
        }

        handsFreeTranscriber.startTranscriptionSession(
            scope = scope,
            onPartialText = { partial ->
                if (partial.isNotBlank() && handsFreeActive && !dispatched) {
                    handsFreeLatestPartial = partial
                    handsFreeSilenceJob?.cancel()
                    handsFreeSilenceJob = scope.launch {
                        delay(HandsFreeVoiceRules.DEFAULT_SILENCE_AUTO_SEND_MS)
                        if (!dispatched && handsFreeActive) {
                            sendUtterance(handsFreeLatestPartial)
                        }
                    }
                }
            },
            onFinalText = { finalTxt ->
                val picked = finalTxt.ifBlank { handsFreeLatestPartial }
                if (picked.isNotBlank()) sendUtterance(picked)
            },
            onError = { errMsg ->
                if (handsFreeActive && !dispatched) {
                    if (errMsg.contains("permission", ignoreCase = true)) {
                        stopHandsFreeLoop()
                        AppToastHelper.showToast("माइक अनुमति ज़रूरी है।", ChatToastType.ERROR)
                    }
                }
            }
        )
    }

    LaunchedEffect(isVisible, appInForeground) {
        if ((!isVisible || !appInForeground) && handsFreeActive) {
            stopHandsFreeLoop()
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopHandsFreeLoop() }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingPermCallback?.invoke(granted)
        pendingPermCallback = null
        pendingWebPermRequest?.let { req ->
            if (granted) req.grant(req.resources) else req.deny()
            pendingWebPermRequest = null
        }
    }

    LaunchedEffect(Unit) {
        MyraaAgentMonitor.ensureStarted(context.applicationContext)
        JarvisVoice.init(context.applicationContext)
    }

    LaunchedEffect(isVisible) {
        if (isVisible) MyraaAgentMonitor.refreshNow()
    }

    BackHandler(enabled = isVisible) {
        if (boardExpanded) boardExpanded = false else onClose()
    }

    val bridge = remember {
        MyraaNativeBridge(
            context = context.applicationContext,
            activityRef = { context as? Activity },
            onRequestPermission = { permission, cb ->
                if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
                    cb(true)
                } else {
                    pendingPermCallback = cb
                    permLauncher.launch(permission)
                }
            },
            onCloseAssistant = onClose
        )
    }

    DisposableEffect(bridge) {
        onDispose { bridge.destroy() }
    }

    val assetLoader = remember {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF020205))
            .navigationBarsPadding()
            .imePadding()
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(AndroidColor.parseColor("#020205"))
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        allowFileAccess = false
                        allowContentAccess = false
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }
                    addJavascriptInterface(bridge, "_CineCodeMyraa")
                    bridge.attachWebView(this)
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest
                        ): WebResourceResponse? {
                            if (request.url.host == "appassets.androidplatform.net") {
                                return assetLoader.shouldInterceptRequest(request.url)
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean {
                            val url = request.url.toString()
                            if (request.url.host == "appassets.androidplatform.net") return false
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                if (ctx !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ctx.startActivity(intent)
                            }
                            return true
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            if (request == null) return
                            val wantsAudio = PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources
                            val wantsVideo = PermissionRequest.RESOURCE_VIDEO_CAPTURE in request.resources
                            if (wantsAudio && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                pendingWebPermRequest = request
                                permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else if (wantsVideo && ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                                pendingWebPermRequest = request
                                permLauncher.launch(Manifest.permission.CAMERA)
                            } else if (wantsAudio || wantsVideo) {
                                request.grant(request.resources)
                            } else {
                                request.deny()
                            }
                        }

                        override fun onConsoleMessage(msg: ConsoleMessage?): Boolean = true
                    }
                    loadUrl("https://appassets.androidplatform.net/assets/myraa/index.html")
                }
            },
            onRelease = { wv ->
                bridge.attachWebView(null)
                wv.destroy()
            }
        )

        // Top Live AGY & Agents Status Pill + Expandable Monitor Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .align(Alignment.TopCenter)
        ) {
            val statusColor = when {
                snap.attention.isNotEmpty() -> HudAmber
                snap.editingNow.isNotEmpty() -> HudGreen
                snap.waitingTimerLabel != null || snap.isBackgroundWaiting -> HudCyan
                snap.running.isNotEmpty() -> HudGreen
                snap.errors.isNotEmpty() || snap.lastCompletion?.errorSummary != null -> HudRed
                else -> HudCyan
            }
            val pctTag = snap.progressPercent?.let { " · $it%" }.orEmpty()
            val pillHeadline = when {
                snap.attention.isNotEmpty() -> {
                    val a = snap.attention.first()
                    "${a.agent} needs ${a.kind}: ${a.title}"
                }
                snap.editingNow.isNotEmpty() -> "Editing ${snap.editingNow.joinToString(", ")}$pctTag"
                snap.waitingTimerLabel != null -> "${snap.currentChatAgent}: ${snap.waitingTimerLabel}$pctTag"
                snap.running.isNotEmpty() -> {
                    val r = snap.running.first()
                    "${r.agent} working: ${r.detail}$pctTag"
                }
                snap.errors.isNotEmpty() -> "Error: ${snap.errors.first().title}"
                snap.lastCompletion != null -> {
                    val rep = snap.lastCompletion!!
                    "Done: ${rep.title} (${rep.mainFiles.size} main files)"
                }
                snap.upcoming.isNotEmpty() -> "Next: ${snap.upcoming.first().label}"
                else -> "MYRAA Live · CineCode-AI Ready"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(HudBg)
                    .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(17.dp))
                }

                Spacer(Modifier.width(8.dp))

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { boardExpanded = !boardExpanded }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = pillHeadline,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subStats = buildList {
                            add("Files ${snap.changedFiles.size}")
                            if (snap.errors.isNotEmpty()) add("Errors ${snap.errors.size}")
                            if (snap.totalSteps > 0) add("Steps ${snap.doneSteps}/${snap.totalSteps}")
                            add("Run ${snap.running.size}")
                        }.joinToString(" · ")
                        Text(
                            text = subStats,
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = if (boardExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Toggle Agent Board",
                        tint = HudCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(Modifier.width(5.dp))

                // Speak filter cycle button: Quiet -> Imp -> All -> Off
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (speakFilter != MyraaAgentMonitor.SpeakFilterMode.OFF) HudCyan.copy(alpha = 0.16f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .clickable {
                            val next = MyraaAgentMonitor.cycleSpeakFilterMode(context)
                            AppToastHelper.showToast("MYRAA Speak: ${next.label}", ChatToastType.INFO)
                        }
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (speakFilter != MyraaAgentMonitor.SpeakFilterMode.OFF) Icons.AutoMirrored.Filled.VolumeUp
                        else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = "Auto-Speak Filter",
                        tint = if (speakFilter != MyraaAgentMonitor.SpeakFilterMode.OFF) HudCyan else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = speakFilter.label,
                        color = if (speakFilter != MyraaAgentMonitor.SpeakFilterMode.OFF) HudCyan else Color.White.copy(alpha = 0.45f),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(Modifier.width(4.dp))

                // Toggle Floating Bubble + Background Wake Voice
                val bgOn = backgroundEnabled || floatingEnabled
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (bgOn) HudGreen.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                        .border(
                            1.dp,
                            if (bgOn) HudGreen.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                            CircleShape
                        )
                        .clickable {
                            if (bgOn) {
                                MyraaAgentMonitor.setBackgroundConfig(context, backgroundEnabled = false, floatingEnabled = false)
                                MyraaBackgroundService.stop(context)
                                AppToastHelper.showToast("MYRAA Background & Bubble OFF", ChatToastType.INFO)
                            } else {
                                val startBg = {
                                    MyraaAgentMonitor.setBackgroundConfig(context, backgroundEnabled = true, floatingEnabled = true)
                                    MyraaBackgroundService.start(context)
                                    AppToastHelper.showToast("MYRAA Background & Floating Bubble ON", ChatToastType.SUCCESS)
                                }
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    startBg()
                                } else {
                                    pendingPermCallback = { granted ->
                                        if (granted) startBg()
                                        else AppToastHelper.showToast("Mic permission required for background voice.", ChatToastType.ERROR)
                                    }
                                    permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = "Toggle MYRAA Background & Floating Bubble",
                        tint = if (bgOn) HudGreen else Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(Modifier.width(4.dp))

                // Manual speak status summary
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(HudCyan.copy(alpha = 0.16f))
                        .border(1.dp, HudCyan.copy(alpha = 0.4f), RoundedCornerShape(50))
                        .clickable {
                            val summary = MyraaAgentMonitor.toSpokenSummary()
                            scope.launch { MyraaVoiceRouter.speakSmart(context, summary, wait = false) }
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Report", color = HudCyan, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            AnimatedVisibility(
                visible = boardExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .heightIn(max = 500.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(HudBg)
                        .border(1.dp, HudBorder, RoundedCornerShape(18.dp))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("AGY & AGENTS LIVE BOARD", color = HudCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            if (snap.activeProjectName.isNotBlank()) {
                                Text("Project: ${snap.activeProjectName}", color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp)
                            }
                        }
                        Text(
                            text = "Jarvis Settings",
                            color = HudCyan,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenJarvisSettings() }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    // Language Personality & Background Controls
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MyraaAgentMonitor.LanguageMode.entries.forEach { lm ->
                            val activeLang = languageMode == lm
                            Text(
                                text = lm.label,
                                color = if (activeLang) Color(0xFF020205) else Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (activeLang) HudCyan else Color.White.copy(alpha = 0.08f))
                                    .clickable {
                                        MyraaAgentMonitor.setLanguageMode(context, lm)
                                        AppToastHelper.showToast("MYRAA Language: ${lm.label}", ChatToastType.INFO)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        if (!Settings.canDrawOverlays(context)) {
                            Text(
                                text = "Allow Cross-App Overlay",
                                color = HudAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(HudAmber.copy(alpha = 0.14f))
                                    .border(1.dp, HudAmber.copy(alpha = 0.45f), RoundedCornerShape(50))
                                    .clickable {
                                        runCatching {
                                            val ov = Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                            context.startActivity(ov)
                                        }
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Voice Personality & Speech Rate Controls
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("VOICE:", color = Color.White.copy(alpha = 0.55f), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                        MyraaAgentMonitor.VoiceOption.entries.forEach { vo ->
                            val picked = voiceOption == vo
                            Text(
                                text = vo.label,
                                color = if (picked) Color(0xFF020205) else Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (picked) HudCyan else Color.White.copy(alpha = 0.08f))
                                    .clickable {
                                        MyraaAgentMonitor.setVoiceOption(context, vo)
                                        AppToastHelper.showToast("MYRAA Voice: ${vo.label} (next Live connect)", ChatToastType.INFO)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        listOf(0.9f to "0.9x", 1.0f to "1.0x", 1.2f to "1.2x").forEach { (r, lbl) ->
                            val picked = kotlin.math.abs(ttsRate - r) < 0.04f
                            Text(
                                text = lbl,
                                color = if (picked) Color(0xFF020205) else HudCyan,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (picked) HudGreen else HudCyan.copy(alpha = 0.12f))
                                    .clickable {
                                        MyraaAgentMonitor.setTtsRate(context, r)
                                        AppToastHelper.showToast("Speech Speed: $lbl", ChatToastType.INFO)
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    // Quick Action Preset Chips
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniActionButton("Status", HudCyan, Icons.AutoMirrored.Filled.VolumeUp) {
                            val summary = MyraaAgentMonitor.toSpokenSummary()
                            scope.launch { MyraaVoiceRouter.speakSmart(context, summary, wait = false) }
                        }
                        MiniActionButton("Git Diff", HudGreen, Icons.Default.Refresh) {
                            scope.launch {
                                val res = MyraaDevTools.gitStatusDiffJson()
                                val msg = if (res.optBoolean("ok")) {
                                    "Branch ${res.optString("branch")} · ${res.optInt("unstagedCount")} changed"
                                } else {
                                    res.optString("error", "Git check failed")
                                }
                                AppToastHelper.showToast(msg, ChatToastType.INFO)
                            }
                        }
                        MiniActionButton(
                            label = if (buildWatcherEnabled) "CI Watch: ON" else "CI Watch: OFF",
                            color = if (buildWatcherEnabled) HudGreen else HudAmber,
                            icon = Icons.Default.Refresh
                        ) {
                            val next = !buildWatcherEnabled
                            MyraaDevTools.setBuildWatcherEnabled(next)
                            if (next) {
                                scope.launch { MyraaDevTools.checkBuildStatusJson() }
                            }
                            AppToastHelper.showToast("Auto CI Watcher ${if (next) "ON" else "OFF"}", ChatToastType.INFO)
                        }
                        MiniActionButton("Read Screen", HudAmber, Icons.Default.Visibility) {
                            scope.launch {
                                val res = MyraaDevTools.inspectScreenJson()
                                val msg = if (res.optBoolean("ok")) {
                                    res.optString("phoneState").ifBlank { "Screen UI captured" }
                                } else {
                                    res.optString("error", "Accessibility unavailable")
                                }
                                AppToastHelper.showToast(msg.take(120), ChatToastType.INFO)
                            }
                        }
                        MiniActionButton("See Screen", HudCyan, Icons.Default.Visibility) {
                            scope.launch {
                                val res = MyraaSuperTools.seeScreenJson()
                                val summary = res.optString("visionAnalysis")
                                    .ifBlank { res.optString("screenMeta") }
                                    .ifBlank { res.optString("error", "Screen capture unavailable") }
                                AppToastHelper.showToast(summary.take(120), ChatToastType.INFO)
                                if (res.optBoolean("ok") && summary.isNotBlank()) {
                                    MyraaVoiceRouter.speakSmart(context, summary.take(200), wait = false)
                                }
                            }
                        }
                        MiniActionButton("Briefing", HudGreen, Icons.AutoMirrored.Filled.VolumeUp) {
                            scope.launch {
                                val res = MyraaSuperTools.runSmartRoutineJson("morning_briefing")
                                val gitCount = res.optJSONObject("gitSummary")?.optInt("unstagedCount", 0) ?: 0
                                val bRun = res.optJSONObject("buildSummary")
                                val buildStr = if (bRun != null) "${bRun.optString("status")} ${bRun.optString("conclusion")}" else "no run"
                                val spoken = "${MyraaAgentMonitor.toSpokenSummary()} Git: $gitCount changed. Build: $buildStr. Notes: ${res.optInt("notesCount", 0)}."
                                AppToastHelper.showToast(spoken.take(120), ChatToastType.INFO)
                                MyraaVoiceRouter.speakSmart(context, spoken, wait = false)
                            }
                        }
                        MiniActionButton("Health", HudAmber, Icons.Default.Refresh) {
                            scope.launch {
                                val res = MyraaSuperTools.deviceDiagnosticsJson("status")
                                val msg = if (res.optBoolean("ok")) {
                                    "${res.optString("deviceAccess")} · Free ${res.optLong("homeFreeMb")}MB"
                                } else {
                                    res.optString("error", "Diagnostics failed")
                                }
                                AppToastHelper.showToast(msg, ChatToastType.INFO)
                            }
                        }
                    }

                    // Timer / Waiting Update
                    if (snap.waitingTimerLabel != null || snap.latestAgentNote.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(HudCyan.copy(alpha = 0.09f))
                                .border(1.dp, HudCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            snap.waitingTimerLabel?.let { lbl ->
                                Text("WAIT / TIMER: $lbl", color = HudCyan, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            if (snap.latestAgentNote.isNotBlank()) {
                                Text(snap.latestAgentNote, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    // Progress Bar
                    if (snap.totalSteps > 0 && snap.progressPercent != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("TASK PROGRESS", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text("${snap.doneSteps}/${snap.totalSteps} (${snap.progressPercent}%)", color = HudCyan, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            LinearProgressIndicator(
                                progress = { (snap.progressPercent ?: 0) / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(6.dp)),
                                color = statusColor,
                                trackColor = Color.White.copy(alpha = 0.1f)
                            )
                        }
                    }

                    // Latest Completion Report
                    snap.lastCompletion?.let { rep ->
                        val repColor = if (rep.errorSummary != null) HudRed else HudGreen
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(repColor.copy(alpha = 0.10f))
                                .border(1.dp, repColor.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "PROJECT / TASK ${rep.state.uppercase()} · ${rep.agent}",
                                    color = repColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Clear",
                                    tint = Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(16.dp).clickable { MyraaAgentMonitor.clearCompletionBanner() }
                                )
                            }
                            Text(rep.title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            if (rep.mainFiles.isNotEmpty()) {
                                Text(
                                    text = "Main files: ${rep.mainFiles.joinToString(", ") { it.substringAfterLast('/') }}",
                                    color = HudCyan,
                                    fontSize = 11.sp
                                )
                            }
                            if (rep.errorSummary != null) {
                                Text("Error: ${rep.errorSummary}", color = HudRed, fontSize = 11.sp)
                            }
                            Text(rep.summary, color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // Errors
                    if (snap.errors.isNotEmpty()) {
                        Text("ERRORS DETECTED", color = HudRed, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        snap.errors.forEach { err ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(HudRed.copy(alpha = 0.12f))
                                    .border(1.dp, HudRed.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                    .padding(9.dp)
                            ) {
                                Text("${err.source} · ${err.title}", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(err.detail, color = HudRed, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    // Live Changed / Editing Files
                    if (snap.changedFiles.isNotEmpty()) {
                        Text("FILES CHANGING & MODIFIED (${snap.changedFiles.size})", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            snap.changedFiles.forEach { f ->
                                val chipColor = when (f.status) {
                                    "editing" -> HudGreen
                                    "failed" -> HudRed
                                    else -> HudCyan
                                }
                                Text(
                                    text = "${f.name} · ${f.status}",
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(chipColor.copy(alpha = 0.16f))
                                        .border(1.dp, chipColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Attention / Approvals
                    if (snap.attention.isNotEmpty()) {
                        Text("NEEDS ATTENTION", color = HudAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        snap.attention.forEach { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(HudAmber.copy(alpha = 0.10f))
                                    .border(1.dp, HudAmber.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("${item.agent} · ${item.title}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(item.detail, color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (item.kind == "approval" && item.toolCall != null) {
                                        MiniActionButton("Approve", HudGreen, Icons.Default.Check) {
                                            scope.launch {
                                                val res = MyraaAgentMonitor.resolveApproval(item.chatId, allow = true, reason = null)
                                                AppToastHelper.showToast(res.optString("message", res.optString("error")), ChatToastType.INFO)
                                            }
                                        }
                                        MiniActionButton("Deny", HudRed, Icons.Default.Close) {
                                            scope.launch {
                                                val res = MyraaAgentMonitor.resolveApproval(item.chatId, allow = false, reason = "Denied from MYRAA")
                                                AppToastHelper.showToast(res.optString("message", res.optString("error")), ChatToastType.INFO)
                                            }
                                        }
                                    } else if (item.kind == "question" && item.toolCall?.questionnaire != null) {
                                        val qOpts = item.toolCall.questionnaire.questions.firstOrNull()?.options?.take(3).orEmpty()
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            qOpts.forEachIndexed { idx, opt ->
                                                MiniActionButton("${idx + 1}. ${opt.label.take(18)}", HudAmber, Icons.Default.Check) {
                                                    scope.launch {
                                                        val res = MyraaAgentMonitor.answerPendingQuestion(item.chatId, opt.label)
                                                        AppToastHelper.showToast(res.optString("message", res.optString("error")), ChatToastType.INFO)
                                                    }
                                                }
                                            }
                                            MiniActionButton("Skip", Color.White.copy(alpha = 0.7f), Icons.Default.Close) {
                                                scope.launch {
                                                    val res = MyraaAgentMonitor.answerPendingQuestion(item.chatId, "skip", skip = true)
                                                    AppToastHelper.showToast(res.optString("message", res.optString("error")), ChatToastType.INFO)
                                                }
                                            }
                                        }
                                    }
                                    if (item.chatId.isNotBlank()) {
                                        MiniActionButton("Open Chat", HudCyan, Icons.Default.OpenInNew) {
                                            boardExpanded = false
                                            MyraaAgentMonitor.openChat(item.chatId)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Currently Working
                    Text("WORKING NOW", color = HudGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    if (snap.running.isEmpty()) {
                        Text("No agent is actively generating right now.", color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp)
                    } else {
                        snap.running.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("${item.agent} · ${item.title}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.detail, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Default.OpenInNew,
                                    contentDescription = "Open chat",
                                    tint = HudCyan,
                                    modifier = Modifier.size(20.dp).clickable {
                                        boardExpanded = false
                                        MyraaAgentMonitor.openChat(item.id)
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.Default.Stop,
                                    contentDescription = "Stop",
                                    tint = HudRed,
                                    modifier = Modifier.size(20.dp).clickable {
                                        scope.launch { MyraaAgentMonitor.stopTask(item.id) }
                                    }
                                )
                            }
                        }
                    }

                    // Remaining / Next
                    if (snap.remainingItems.isNotEmpty() || snap.upcoming.isNotEmpty()) {
                        Text("REMAINING / NEXT", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        val rows = if (snap.remainingItems.isNotEmpty()) snap.remainingItems else snap.upcoming.map { "[${it.source} · ${it.status}] ${it.label}" }
                        rows.take(5).forEach { r ->
                            Text("• $r", color = Color.White.copy(alpha = 0.82f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // GitHub Actions CI & Release Watch Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("GITHUB CI & APK BUILD", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            MiniActionButton(
                                label = if (checkingBuild) "Checking..." else "Check Build",
                                color = HudCyan,
                                icon = Icons.Default.Refresh
                            ) {
                                if (!checkingBuild) {
                                    checkingBuild = true
                                    scope.launch {
                                        val res = MyraaDevTools.checkBuildStatusJson()
                                        checkingBuild = false
                                        val msg = if (res.optBoolean("ok")) {
                                            val run = res.optJSONObject("latestRun")
                                            "Build: ${run?.optString("status")} ${run?.optString("conclusion")}"
                                        } else {
                                            res.optString("error", "Build check failed")
                                        }
                                        AppToastHelper.showToast(msg, ChatToastType.INFO)
                                    }
                                }
                            }
                        }
                        val b = buildSummary
                        if (b == null) {
                            Text("Tap 'Check Build' or ask MYRAA about GitHub Actions status.", color = Color.White.copy(alpha = 0.6f), fontSize = 10.5.sp)
                        } else {
                            val bColor = when (b.conclusion.lowercase()) {
                                "success" -> HudGreen
                                "failure", "cancelled" -> HudRed
                                else -> HudAmber
                            }
                            Text(
                                text = "${b.repo} [${b.branch}] · ${b.status}${if (b.conclusion.isNotBlank()) " (${b.conclusion})" else ""}",
                                color = bColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (b.activeOrFailedStep.isNotBlank()) {
                                Text("Step: ${b.activeOrFailedStep}", color = Color.White.copy(alpha = 0.8f), fontSize = 10.5.sp)
                            }
                            if (b.latestReleaseTag.isNotBlank()) {
                                Text("Latest Release: ${b.latestReleaseTag}", color = HudCyan, fontSize = 10.5.sp)
                            }
                        }
                    }

                    // Complete AI Video Editing Studio Card (9:16 Shorts & 16:9 Long Video, clean frames)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Movie, contentDescription = null, tint = HudCyan, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("AI VIDEO STUDIO (CLEAN FRAMES)", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("Shriram Voice", color = HudGreen, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                MyraaVideoTools.VideoAspectFormat.SHORTS_9_16 to "9:16 Shorts (1080x1920)",
                                MyraaVideoTools.VideoAspectFormat.LONG_16_9 to "16:9 Long Video (1920x1080)"
                            ).forEach { (fmt, label) ->
                                val picked = videoFormatPref == fmt
                                Text(
                                    text = label,
                                    color = if (picked) Color(0xFF020205) else Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (picked) HudCyan else Color.White.copy(alpha = 0.08f))
                                        .clickable {
                                            MyraaAgentMonitor.setVideoFormatPref(context, fmt)
                                            AppToastHelper.showToast("Video Format: ${fmt.label}", ChatToastType.INFO)
                                        }
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = videoTopicDraft,
                            onValueChange = { videoTopicDraft = it },
                            placeholder = {
                                Text(
                                    "वीडियो का विषय / टाइटल (फ़ाइल व YouTube नाम इसी पर बनेगा)…",
                                    color = Color.White.copy(alpha = 0.42f),
                                    fontSize = 10.5.sp
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = HudCyan,
                                focusedBorderColor = HudCyan,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.16f)
                            )
                        )
                        if (selectedVideoSource.isNotBlank() || videoRenderState.message.isNotBlank()) {
                            val infoLine = buildString {
                                if (selectedVideoSource.isNotBlank()) append("Source: ${selectedVideoSource.substringAfterLast('/')}")
                                if (videoRenderState.message.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(videoRenderState.message)
                                }
                            }
                            Text(
                                text = infoLine,
                                color = if (videoRenderState.isError) HudRed else Color.White.copy(alpha = 0.8f),
                                fontSize = 10.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniActionButton("Find Clip", HudCyan, Icons.Default.Refresh) {
                                scope.launch {
                                    val listed = MyraaVideoTools.listVideosJson(limit = 5)
                                    val firstPath = listed.optJSONArray("videos")?.optJSONObject(0)?.optString("path").orEmpty()
                                    if (firstPath.isNotBlank()) {
                                        selectedVideoSource = firstPath
                                        AppToastHelper.showToast("Picked: ${firstPath.substringAfterLast('/')}", ChatToastType.SUCCESS)
                                    } else {
                                        AppToastHelper.showToast("No MP4 clips found yet", ChatToastType.INFO)
                                    }
                                }
                            }
                            MiniActionButton(
                                label = if (videoRenderState.active) "Rendering..." else "Draft ${videoFormatPref.id}",
                                color = HudAmber,
                                icon = Icons.Default.Movie
                            ) {
                                if (!videoRenderState.active) {
                                    scope.launch {
                                        showVisualTimeline = true
                                        val res = MyraaVideoTools.renderVideoJson(
                                            videoPath = selectedVideoSource.takeIf { it.isNotBlank() },
                                            format = videoFormatPref.id,
                                            draft = true,
                                            topic = videoTopicDraft.trim().ifBlank { quickGoal.trim() }.takeIf { it.isNotBlank() }
                                        )
                                        AppToastHelper.showToast(
                                            if (res.optBoolean("ok")) "Draft ready!" else res.optString("error", "Render failed"),
                                            if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.ERROR
                                        )
                                    }
                                }
                            }
                            MiniActionButton("1080p Final", HudGreen, Icons.Default.Check) {
                                if (!videoRenderState.active) {
                                    scope.launch {
                                        showVisualTimeline = true
                                        val res = MyraaVideoTools.renderVideoJson(
                                            videoPath = selectedVideoSource.takeIf { it.isNotBlank() },
                                            format = videoFormatPref.id,
                                            draft = false,
                                            topic = videoTopicDraft.trim().ifBlank { quickGoal.trim() }.takeIf { it.isNotBlank() }
                                        )
                                        AppToastHelper.showToast(
                                            if (res.optBoolean("ok")) "Final 1080p ready!" else res.optString("error", "Render failed"),
                                            if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.ERROR
                                        )
                                    }
                                }
                            }
                            if (videoRenderState.outputPath.isNotBlank()) {
                                MiniActionButton("Play", HudCyan, Icons.Default.PlayArrow) {
                                    scope.launch {
                                        val res = MyraaVideoTools.previewVideoJson()
                                        if (!res.optBoolean("ok")) {
                                            AppToastHelper.showToast(res.optString("error", "Cannot play video"), ChatToastType.ERROR)
                                        }
                                    }
                                }
                            }
                            MiniActionButton("Decompose", HudCyan, Icons.Default.Refresh) {
                                if (selectedVideoSource.isBlank()) {
                                    AppToastHelper.showToast("Tap 'Find Clip' first to select a video.", ChatToastType.INFO)
                                } else {
                                    scope.launch {
                                        val res = MyraaVideoTools.reverseEngineerVideoJson(
                                            videoPath = selectedVideoSource,
                                            format = videoFormatPref.id
                                        )
                                        AppToastHelper.showToast(
                                            if (res.optBoolean("ok")) "Decomposed ${res.optInt("detectedShots")} shots -> Plan ready!"
                                            else res.optString("error", "Decompose failed"),
                                            if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.ERROR
                                        )
                                    }
                                }
                            }
                            MiniActionButton("Script", HudGreen, Icons.Default.Check) {
                                scope.launch {
                                    val topic = videoTopicDraft.trim().ifBlank { quickGoal.trim() }.ifBlank { snap.activeProjectName.ifBlank { "CineCode Video" } }
                                    val sec = if (videoFormatPref.id == "16:9") 180 else 45
                                    val res = MyraaVideoTools.prepareVoiceoverScriptJson(
                                        topic = topic,
                                        durationSec = sec,
                                        format = videoFormatPref.id,
                                        saveToNotes = true
                                    )
                                    AppToastHelper.showToast(
                                        if (res.optBoolean("ok")) "Hindi Script (${res.optInt("targetWordCount")} words) saved to Notes!"
                                        else res.optString("error", "Script failed"),
                                        if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.ERROR
                                    )
                                }
                            }
                            MiniActionButton("Text FX (108 Fonts)", HudAmber, Icons.Default.Movie) {
                                showKineticTextDialog = true
                            }
                            MiniActionButton(
                                label = if (showVisualTimeline || visualTimelineSession.active) "Timeline ✓" else "Timeline",
                                color = HudCyan,
                                icon = Icons.Default.Visibility
                            ) {
                                showVisualTimeline = !showVisualTimeline
                            }
                        }
                        if (showVisualTimeline || visualTimelineSession.active || visualTimelineSession.blocks.isNotEmpty()) {
                            MyraaVisualEditorBoard(
                                onPlayRendered = { path ->
                                    scope.launch {
                                        MyraaVideoTools.previewVideoJson(path, videoTopicDraft.trim().takeIf { it.isNotBlank() })
                                    }
                                }
                            )
                        }
                        // Free Multi-Character Voice Studio (Google AI Studio TTS + KikiVoice Browser)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("CAST:", color = Color.White.copy(alpha = 0.55f), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                            listOf(
                                MyraaVoiceStudio.CharacterRole.HERO_SHRIRAM,
                                MyraaVoiceStudio.CharacterRole.GIRL,
                                MyraaVoiceStudio.CharacterRole.BOY,
                                MyraaVoiceStudio.CharacterRole.ELDERLY,
                                MyraaVoiceStudio.CharacterRole.CHILD
                            ).forEach { cr ->
                                val picked = selectedCastRole == cr
                                Text(
                                    text = cr.label,
                                    color = if (picked) Color(0xFF020205) else Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (picked) HudGreen else Color.White.copy(alpha = 0.08f))
                                        .clickable { selectedCastRole = cr }
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (voiceStudioState.lastMessage.isNotBlank()) {
                            Text(
                                text = voiceStudioState.lastMessage,
                                color = if (voiceStudioState.isError) HudRed else HudGreen,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniActionButton(
                                label = if (voiceStudioState.busy) "Generating..." else "AI Voice",
                                color = HudGreen,
                                icon = Icons.Default.Mic
                            ) {
                                if (!voiceStudioState.busy) {
                                    val txt = quickGoal.trim().ifBlank {
                                        "नमस्ते! यह ${selectedCastRole.label} की आवाज़ का वीडियो डायलॉग सैंपल है।"
                                    }
                                    scope.launch {
                                        val res = MyraaVoiceStudio.generateCharacterVoiceJson(
                                            text = txt,
                                            role = selectedCastRole.id,
                                            attachToScene = 1
                                        )
                                        AppToastHelper.showToast(
                                            if (res.optBoolean("ok")) "${selectedCastRole.label} आवाज तैयार है!"
                                            else res.optString("error", "TTS failed"),
                                            if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.ERROR
                                        )
                                    }
                                }
                            }
                            MiniActionButton("KikiVoice.ai", HudCyan, Icons.Default.OpenInNew) {
                                scope.launch {
                                    boardExpanded = false
                                    MyraaVoiceStudio.openKikiVoiceInBrowserJson(
                                        scriptToCopy = quickGoal.trim().takeIf { it.isNotBlank() }
                                    )
                                }
                            }
                            MiniActionButton("Sync Clip", HudAmber, Icons.Default.Check) {
                                scope.launch {
                                    val scanned = MyraaVoiceStudio.scanUserVoiceClipsJson(limit = 5)
                                    val firstVoice = voiceStudioState.latestAudioPath.takeIf { it.isNotBlank() }
                                        ?: scanned.optJSONArray("clips")?.optJSONObject(0)?.optString("path").orEmpty()
                                    if (firstVoice.isBlank()) {
                                        AppToastHelper.showToast("No voice clip found yet", ChatToastType.INFO)
                                    } else {
                                        val upd = MyraaVideoTools.buildVideoEditPlanJson(
                                            sources = emptyList(),
                                            action = "update_scene",
                                            sceneIndex = 1,
                                            voiceoverPath = firstVoice
                                        )
                                        AppToastHelper.showToast(
                                            if (upd.optBoolean("ok")) "Voice synced: ${firstVoice.substringAfterLast('/')}"
                                            else upd.optString("error", "Create a video plan first"),
                                            if (upd.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.INFO
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Live Conversation Transcript Log (hidden in Voice-Only Clean Mode to save RAM/storage)
                    if (!saveVoiceTranscript) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Voice-Only Clean Mode · लाइव ऑटो-टाइपिंग बंद है",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 10.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "टेक्स्ट सेव करें",
                                color = HudCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(HudCyan.copy(alpha = 0.14f))
                                    .clickable {
                                        MyraaAgentMonitor.setSaveVoiceTranscript(context, true)
                                        AppToastHelper.showToast("चैट में वॉइस टेक्स्ट सेव ON", ChatToastType.INFO)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else if (transcriptHistory.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("LIVE TRANSCRIPT LOG (${transcriptHistory.size})", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text(
                                    text = "बंद करें",
                                    color = HudAmber,
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .clickable {
                                            MyraaAgentMonitor.setSaveVoiceTranscript(context, false)
                                            AppToastHelper.showToast("Voice-Only Clean Mode ON", ChatToastType.INFO)
                                        }
                                )
                                Text(
                                    text = "Clear",
                                    color = HudRed,
                                    fontSize = 10.sp,
                                    modifier = Modifier.clickable { MyraaAgentMonitor.clearTranscript() }
                                )
                            }
                            transcriptHistory.takeLast(6).forEach { entry ->
                                val isUser = entry.role == "user"
                                Text(
                                    text = "${if (isUser) "आप" else "MYRAA"}: ${entry.text}",
                                    color = if (isUser) HudCyan else Color.White.copy(alpha = 0.88f),
                                    fontSize = 10.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Project Memory Card (Shared with AGY & Coding Agents)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("PROJECT MEMORY SNAPSHOT", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Refresh Memory",
                                tint = HudCyan,
                                modifier = Modifier.size(16.dp).clickable {
                                    MyraaAgentMonitor.refreshProjectBrainAsync()
                                    AppToastHelper.showToast("Refreshing Project Memory...", ChatToastType.INFO)
                                }
                            )
                        }
                        if (snap.projectBrainHint.isNotBlank()) {
                            Text(snap.projectBrainHint, color = Color.White.copy(alpha = 0.8f), fontSize = 10.5.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text("No project memory note cached yet for this workspace.", color = Color.White.copy(alpha = 0.55f), fontSize = 10.5.sp)
                        }
                        val submitMemory: () -> Unit = {
                            val note = quickMemoryNote.trim()
                            if (note.isNotEmpty()) {
                                quickMemoryNote = ""
                                scope.launch {
                                    val res = MyraaAgentMonitor.saveProjectMemoryJson(
                                        title = "myraa-note-${System.currentTimeMillis() % 10000}",
                                        content = note,
                                        scope = "project",
                                        always = true
                                    )
                                    AppToastHelper.showToast(
                                        if (res.optBoolean("ok")) "Saved to Agent Memory" else res.optString("error", "Save failed"),
                                        if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.ERROR
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = quickMemoryNote,
                                onValueChange = { quickMemoryNote = it },
                                placeholder = { Text("Save rule/note in shared Agent Memory...", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submitMemory() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = HudCyan,
                                    focusedBorderColor = HudCyan,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(HudCyan.copy(alpha = 0.2f))
                                    .border(1.dp, HudCyan, CircleShape)
                                    .clickable { submitMemory() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Check, contentDescription = "Save memory", tint = HudCyan, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Assign Quick Task to AGY / Agents
                    Text("ASSIGN / SEND COMMAND TO CURRENT CHAT", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("AGY" to "Antigravity", "CLAUDE" to "Claude Code", "OPENCODE" to "OpenCode", "CODEX" to "Codex").forEach { (id, label) ->
                            val picked = selectedAgent == id
                            Text(
                                text = label,
                                color = if (picked) Color(0xFF020205) else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (picked) HudCyan else Color.White.copy(alpha = 0.08f))
                                    .clickable { selectedAgent = id }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    val submitQuickTask: () -> Unit = {
                        val goal = quickGoal.trim()
                        if (goal.isNotEmpty()) {
                            quickGoal = ""
                            scope.launch {
                                val res = MyraaAgentMonitor.startTask(selectedAgent, goal, null)
                                val msg = res.optString("message", res.optString("error", "Task sent"))
                                AppToastHelper.showToast(msg, if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.ERROR)
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = quickGoal,
                            onValueChange = { quickGoal = it },
                            placeholder = { Text("Tell $selectedAgent what to build or check...", color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp) },
                            modifier = Modifier.weight(1f),
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { submitQuickTask() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = HudCyan,
                                focusedBorderColor = HudCyan,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(HudCyan)
                                .clickable { submitQuickTask() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Send task", tint = Color(0xFF020205), modifier = Modifier.size(18.dp))
                        }
                    }

                    // MYRAA 6 Core Power-Up Modules (Low-RAM SQLite, Fallback API Pool, WorkManager, Shiv AI Bridge, Vision Bubble)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, HudCyan.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("MYRAA POWER-UPS (6 MODULES)", color = HudCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                text = customVersionText,
                                color = HudGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(HudGreen.copy(alpha = 0.16f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }

                        Text(
                            text = "SQLite Memory: $localMemCount | RAG Chunks: $bookRagChunks | API Pool: $apiPoolSize ($activeProviderLabel)",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniActionButton(
                                label = if (overlayVisionRunning) "विज़न बबल ON" else "विज़न बबल OFF",
                                color = if (overlayVisionRunning) HudGreen else HudAmber,
                                icon = Icons.Default.Visibility
                            ) {
                                if (overlayVisionRunning) {
                                    OverlayBubbleService.stop(context)
                                    AppToastHelper.showToast("फ़्लोटिंग विज़न बबल बंद किया गया", ChatToastType.INFO)
                                } else if (Settings.canDrawOverlays(context)) {
                                    OverlayBubbleService.start(context)
                                    AppToastHelper.showToast("फ़्लोटिंग विज़न बबल चालू हो गया", ChatToastType.SUCCESS)
                                } else {
                                    context.startActivity(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                    )
                                    AppToastHelper.showToast("Display over other apps अनुमति दें", ChatToastType.INFO)
                                }
                            }
                            MiniActionButton(
                                label = "सुबह @MahaPauranik: ${if (morningEnabled) "ON" else "OFF"}",
                                color = if (morningEnabled) HudGreen else Color.Gray,
                                icon = Icons.Default.PlayArrow
                            ) {
                                val next = !morningEnabled
                                MyraaWorkScheduler.setMorningContentEnabled(context, next)
                                AppToastHelper.showToast(
                                    if (next) "सुबह 7 बजे @MahaPauranik स्क्रिप्ट शेड्यूल चालू" else "सुबह स्क्रिप्ट शेड्यूल रोका गया",
                                    ChatToastType.INFO
                                )
                            }
                            MiniActionButton(
                                label = "अभी स्क्रिप्ट बनाएं",
                                color = HudCyan,
                                icon = Icons.Default.Refresh
                            ) {
                                MyraaWorkScheduler.runMorningContentNow(context)
                                AppToastHelper.showToast("@MahaPauranik स्क्रिप्ट बैकग्राउंड में तैयार हो रही है", ChatToastType.INFO)
                            }
                            MiniActionButton(
                                label = "CI वॉचर: ${if (ciWatchEnabled) "ON" else "OFF"}",
                                color = if (ciWatchEnabled) HudGreen else Color.Gray,
                                icon = Icons.Default.Check
                            ) {
                                val next = !ciWatchEnabled
                                MyraaWorkScheduler.setCiMonitorEnabled(context, next)
                                AppToastHelper.showToast("WorkManager CI वॉचर ${if (next) "ON" else "OFF"}", ChatToastType.INFO)
                            }
                            MiniActionButton(
                                label = "Shiv AI खोलें",
                                color = HudAmber,
                                icon = Icons.Default.OpenInNew
                            ) {
                                val res = MyraaSystemBridge.launchAppOrBridge(context, "Shiv AI")
                                AppToastHelper.showToast(
                                    res.optString("message", res.optString("error", "Shiv AI")),
                                    if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.INFO
                                )
                            }
                            MiniActionButton(
                                label = "ऑटो वीडियो 9:16",
                                color = HudGreen,
                                icon = Icons.Default.Movie
                            ) {
                                scope.launch {
                                    AppToastHelper.showToast("CineCode Motion Auto Edit (9:16) शुरू...", ChatToastType.INFO)
                                    val res = MyraaMotionAutoEditor.autoEditVideoJson(
                                        context = context,
                                        topic = "CineCode Shorts Auto Edit",
                                        presetRaw = "kinetic_shorts",
                                        formatOverride = "9:16",
                                        autoRender = true
                                    )
                                    val msg = res.optString("outputPath").takeIf { it.isNotBlank() }?.let { "तैयार: $it" }
                                        ?: res.optString("message", res.optString("error", "एडिट पूरा"))
                                    AppToastHelper.showToast(msg.take(120), if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.INFO)
                                }
                            }
                            MiniActionButton(
                                label = "टॉकिंग हेड एडिट",
                                color = HudAmber,
                                icon = Icons.Default.Movie
                            ) {
                                scope.launch {
                                    AppToastHelper.showToast("CineCode टॉकिंग-हेड एडिटिंग शुरू...", ChatToastType.INFO)
                                    val res = MyraaMotionAutoEditor.autoEditVideoJson(
                                        context = context,
                                        topic = "CineCode Talking Head Reel",
                                        presetRaw = "talking_head",
                                        formatOverride = "9:16",
                                        autoRender = true
                                    )
                                    val msg = res.optString("outputPath").takeIf { it.isNotBlank() }?.let { "तैयार: $it" }
                                        ?: res.optString("message", res.optString("error", "टॉकिंग-हेड एडिट तैयार"))
                                    AppToastHelper.showToast(msg.take(120), if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.INFO)
                                }
                            }
                            MiniActionButton(
                                label = "ऑटो वीडियो 16:9",
                                color = HudCyan,
                                icon = Icons.Default.Movie
                            ) {
                                scope.launch {
                                    AppToastHelper.showToast("CineCode Motion Auto Edit (16:9) शुरू...", ChatToastType.INFO)
                                    val res = MyraaMotionAutoEditor.autoEditVideoJson(
                                        context = context,
                                        topic = videoTopicDraft.trim().ifBlank { "CineCode Long Video Auto Edit" },
                                        presetRaw = "documentary_long",
                                        formatOverride = "16:9",
                                        autoRender = true
                                    )
                                    val msg = res.optString("outputPath").takeIf { it.isNotBlank() }?.let { "तैयार: $it" }
                                        ?: res.optString("message", res.optString("error", "एडिट पूरा"))
                                    AppToastHelper.showToast(msg.take(120), if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.INFO)
                                }
                            }
                            MiniActionButton(
                                label = "हॉरर कहानी 2D",
                                color = HudRed,
                                icon = Icons.Default.Movie
                            ) {
                                scope.launch {
                                    val activeTopic = videoTopicDraft.trim().ifBlank { "देसी हॉरर कहानी" }
                                    AppToastHelper.showToast("देसी हॉरर 2D स्टूडियो शुरू: $activeTopic", ChatToastType.INFO)
                                    val res = MyraaMotionAutoEditor.renderDesiHorrorStoryJson(
                                        context = context,
                                        topic = activeTopic,
                                        formatOverride = videoFormatPref.id,
                                        burnCaptions = false,
                                        draft = false
                                    )
                                    val msg = res.optString("outputPath").takeIf { it.isNotBlank() }?.let { "हॉरर वीडियो तैयार: $it" }
                                        ?: res.optString("message", res.optString("error", "हॉरर इंजन तैयार"))
                                    AppToastHelper.showToast(msg.take(130), if (res.optBoolean("ok")) ChatToastType.SUCCESS else ChatToastType.INFO)
                                }
                            }
                            MiniActionButton(
                                label = "स्पीकर टेस्ट",
                                color = HudCyan,
                                icon = Icons.AutoMirrored.Filled.VolumeUp
                            ) {
                                scope.launch {
                                    val ok = MyraaStreamingVoice.playTestSpeakerTone440Hz()
                                    AppToastHelper.showToast(
                                        if (ok) "440Hz स्पीकर टेस्ट ध्वनि बजाई गई ✔" else "स्पीकर टेस्ट नहीं चल सका",
                                        if (ok) ChatToastType.SUCCESS else ChatToastType.ERROR
                                    )
                                }
                            }
                            MiniActionButton(
                                label = "दैनिक ब्रीफ़िंग",
                                color = HudGreen,
                                icon = Icons.AutoMirrored.Filled.VolumeUp
                            ) {
                                scope.launch {
                                    val res = MyraaMobilePlaybooks.runDailyBriefingCompositeJson(context)
                                    val txt = res.optString("briefing", MyraaAgentMonitor.toSpokenSummary())
                                    AppToastHelper.showToast(txt.take(120), ChatToastType.INFO)
                                    MyraaStreamingVoice.speakNormalized(txt, wait = false)
                                }
                            }
                        }

                        // Query or Save note into MYRAA Book RAG (SQLite)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = ragQueryDraft,
                                onValueChange = { ragQueryDraft = it },
                                placeholder = { Text("Book RAG में सहेजें या प्रश्न पूछें...", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = HudAmber,
                                    focusedBorderColor = HudAmber,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            MiniActionButton("Ask RAG", HudAmber, Icons.Default.Refresh) {
                                val q = ragQueryDraft.trim()
                                if (q.isNotEmpty()) {
                                    scope.launch {
                                        val res = MyraaBookRagStore.queryBooks(context, q, limit = 2)
                                        val arr = res.optJSONArray("results")
                                        val top = arr?.optJSONObject(0)
                                        val msg = if (top != null) {
                                            "${top.optString("citation")}: ${top.optString("content").take(110)}"
                                        } else {
                                            "Book RAG में कोई मेल खाता पेज नहीं मिला — पहले नोट/किताब सहेजें।"
                                        }
                                        AppToastHelper.showToast(msg, ChatToastType.INFO)
                                    }
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            MiniActionButton("Index", HudCyan, Icons.Default.Check) {
                                val txt = ragQueryDraft.trim()
                                if (txt.isNotEmpty()) {
                                    scope.launch {
                                        val r = MyraaBookRagStore.ingestRawText(context, "Quick Note", listOf(txt))
                                        ragQueryDraft = ""
                                        AppToastHelper.showToast("Book RAG में इंडेक्स हुआ (${r.optInt("totalChunks")} कुल भाग)", ChatToastType.SUCCESS)
                                    }
                                }
                            }
                        }

                        // Immutable Creator / 5-Year Owner Lock + Optional Custom User Calling Name
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(HudPurple.copy(alpha = 0.14f))
                                .border(1.dp, HudPurple.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "🔒 स्थायी मालिक व निर्माता: Shri Ram Nag (5 वर्ष दिन-रात कोडिंग · अपरिवर्तनीय)",
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "वर्तमान कॉलिंग नाम: $activeBossName",
                                    color = HudCyan,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = customBossDraft,
                                onValueChange = { customBossDraft = it },
                                placeholder = { Text("अपना नाम जोड़ें (डिफ़ॉल्ट: Shri Ram Nag Boss)...", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = HudPurple,
                                    focusedBorderColor = HudPurple,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            MiniActionButton("Save", HudPurple, Icons.Default.Check) {
                                val (ok, msg) = MyraaMemoryStore.setCustomUserName(context, customBossDraft)
                                AppToastHelper.showToast(
                                    if (ok) "MYRAA अब आपको '$msg' कहेगी (मालिक: Shri Ram Nag लॉक)" else msg,
                                    if (ok) ChatToastType.SUCCESS else ChatToastType.ERROR
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            MiniActionButton("Reset", HudCyan, Icons.Default.Refresh) {
                                val reset = MyraaMemoryStore.resetCustomUserName(context)
                                customBossDraft = ""
                                AppToastHelper.showToast("डिफ़ॉल्ट बॉस नाम बहाल: $reset", ChatToastType.INFO)
                            }
                        }

                        // Save SQLite Local Memory Fact
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = localFactDraft,
                                onValueChange = { localFactDraft = it },
                                placeholder = { Text("SQLite लोकल मेमोरी में नियम/पसंद जोड़ें...", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = HudCyan,
                                    focusedBorderColor = HudCyan,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            MiniActionButton("Save", HudGreen, Icons.Default.Check) {
                                val txt = localFactDraft.trim()
                                if (txt.isNotEmpty()) {
                                    MyraaMemoryStore.remember(
                                        context,
                                        category = MyraaMemoryStore.CAT_PREFERENCE,
                                        key = "pref_${System.currentTimeMillis() % 10000}",
                                        content = txt,
                                        importance = 4
                                    )
                                    localFactDraft = ""
                                    AppToastHelper.showToast("SQLite लोकल मेमोरी में सहेजा गया", ChatToastType.SUCCESS)
                                }
                            }
                        }

                        // Add Encrypted Backup Gemini API Key
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = backupKeyDraft,
                                onValueChange = { backupKeyDraft = it },
                                placeholder = { Text("Backup Gemini Key (429 ऑटो-रोटेशन के लिए)...", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = HudCyan,
                                    focusedBorderColor = HudCyan,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            MiniActionButton("Add Key", HudCyan, Icons.Default.Check) {
                                val ok = MyraaApiFallbackManager.addBackupGeminiKey(context, backupKeyDraft)
                                if (ok) {
                                    backupKeyDraft = ""
                                    AppToastHelper.showToast("बैकअप API कुंजी एन्क्रिप्ट करके जोड़ी गई", ChatToastType.SUCCESS)
                                } else {
                                    AppToastHelper.showToast("कृपया मान्य Gemini API कुंजी डालें", ChatToastType.ERROR)
                                }
                            }
                        }

                        // Optional Custom Shiv AI Package Override
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = shivPkgDraft,
                                onValueChange = { shivPkgDraft = it },
                                placeholder = { Text("वैकल्पिक Shiv AI पैकेज नाम (जैसे com.shiv.ai)", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = HudAmber,
                                    focusedBorderColor = HudAmber,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                                )
                            )
                            Spacer(Modifier.width(6.dp))
                            MiniActionButton("Link", HudAmber, Icons.Default.OpenInNew) {
                                MyraaSystemBridge.saveShivAiPackageOverride(context, shivPkgDraft)
                                AppToastHelper.showToast("Shiv AI पैकेज सेट किया गया", ChatToastType.SUCCESS)
                            }
                        }
                    }

                    Text(
                        text = "CineCode-AI · Created & Owned by Shri Ram Nag (@shriramnag · 5 Years Dev)",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 10.sp
                    )
                }
            }
        }

        // Compact Bottom Hands-Free Voice-Only Clean Bar (static glow, zero live auto-typing text)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(50))
                .background(HudBg)
                .border(
                    1.dp,
                    if (handsFreeActive) HudGreen.copy(alpha = 0.72f) else HudBorder,
                    RoundedCornerShape(50)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (handsFreeActive) HudGreen.copy(alpha = 0.24f) else HudCyan.copy(alpha = 0.16f))
                    .border(
                        1.dp,
                        if (handsFreeActive) HudGreen.copy(alpha = 0.8f) else HudCyan.copy(alpha = 0.6f),
                        CircleShape
                    )
                    .clickable {
                        if (handsFreeActive) {
                            MyraaVoiceRouter.oneTapBargeIn()
                            stopHandsFreeLoop()
                            AppToastHelper.showToast("Hands-Free Voice बंद", ChatToastType.INFO)
                        } else {
                            MyraaVoiceRouter.oneTapBargeIn()
                            val begin = {
                                handsFreeActive = true
                                startHandsFreeListening()
                            }
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                begin()
                            } else {
                                pendingPermCallback = { granted ->
                                    if (granted) begin()
                                    else AppToastHelper.showToast("माइक अनुमति ज़रूरी है।", ChatToastType.ERROR)
                                }
                                permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (handsFreeActive) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = "Hands-Free Voice Loop",
                    tint = if (handsFreeActive) HudGreen else HudCyan,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column {
                Text(
                    text = HandsFreeVoiceRules.statusLabelHi(handsFreePhase),
                    color = if (handsFreeActive) HudGreen else Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = "2s चुप्पी → ऑटो-सेंड",
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (saveVoiceTranscript) HudCyan.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
                    .border(
                        1.dp,
                        if (saveVoiceTranscript) HudCyan.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f),
                        RoundedCornerShape(50)
                    )
                    .clickable {
                        val next = !saveVoiceTranscript
                        MyraaAgentMonitor.setSaveVoiceTranscript(context, next)
                        AppToastHelper.showToast(
                            if (next) "चैट में टेक्स्ट सेव ON" else "Voice-Only Clean Mode ON",
                            ChatToastType.INFO
                        )
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (saveVoiceTranscript) "सेव: ON" else "सेव: OFF",
                    color = if (saveVoiceTranscript) HudCyan else Color.White.copy(alpha = 0.72f),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (showKineticTextDialog) {
            MyraaKineticTextStudioDialog(
                initialVideoPath = selectedVideoSource,
                initialFormat = videoFormatPref,
                initialTopic = videoTopicDraft.trim().ifBlank { quickGoal.trim() },
                onSelectVideoPath = { selectedVideoSource = it },
                onDismiss = { showKineticTextDialog = false }
            )
        }
    }
}

@Composable
private fun MiniActionButton(
    label: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.18f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
