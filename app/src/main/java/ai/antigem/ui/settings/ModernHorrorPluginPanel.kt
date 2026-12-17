package ai.antigem.ui.settings

import ai.antigem.myraa.ModernHorrorPlugin
import ai.antigem.myraa.MyraaMotionAutoEditor
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import android.annotation.SuppressLint
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Clean Material You plugin card embedded directly inside the app's Plugins menus
 * (`SkillsAndPluginsSubScreen` -> Plugins tab and `WebViewExtensionsScreen`).
 */
@Composable
fun ModernHorrorPluginCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val config by ModernHorrorPlugin.observeConfig(context).collectAsState()
    var showStudio by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Modern 2D Horror & Lip-Sync",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Cel-Shaded बोन रिग • ऑडियो लिप-सिंक • टॉर्च/कोहरा VFX • स्मार्ट कैमरा",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { enabled ->
                        ModernHorrorPlugin.setPluginEnabled(context, enabled)
                        AppToastHelper.showToast(
                            if (enabled) "Modern 2D Horror प्लगइन चालू हो गया" else "Modern 2D Horror प्लगइन बंद (क्लासिक मोड)",
                            if (enabled) ChatToastType.SUCCESS else ChatToastType.INFO
                        )
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (config.enabled) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = if (config.enabled) "ऑफ़लाइन सक्रिय (100% फ्री)" else "बंद (स्टैंडर्ड मोड)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (config.enabled) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Button(
                    onClick = { showStudio = true },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("कंट्रोल पैनल")
                }
            }
        }
    }

    if (showStudio) {
        ModernHorrorControlPanelDialog(onDismiss = { showStudio = false })
    }
}

/**
 * Full interactive Material You Control Panel + 60 FPS offline HTML5 Canvas & SVG-Mesh Preview
 * + One-tap offline MP4 Horror Render hook.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ModernHorrorControlPanelDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config by ModernHorrorPlugin.observeConfig(context).collectAsState()

    var studioWebView by remember { mutableStateOf<WebView?>(null) }
    var audioLabel by remember { mutableStateOf("डेमो / डिफ़ॉल्ट क्लोन वॉइस") }
    var selectedAudioPath by remember { mutableStateOf<String?>(null) }
    var topicTitle by remember { mutableStateOf("रात की पुरानी हवेली का रहस्य") }
    var rendering by remember { mutableStateOf(false) }
    var renderResultText by remember { mutableStateOf<String?>(null) }

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    fun updateCfg(transform: (ModernHorrorPlugin.ModernHorrorConfig) -> ModernHorrorPlugin.ModernHorrorConfig) {
        val updated = transform(config)
        ModernHorrorPlugin.saveConfig(context, updated)
    }

    // Push config updates instantly into the 60 FPS HTML5 Canvas + SVG-Mesh stage
    LaunchedEffect(config, studioWebView) {
        val wv = studioWebView ?: return@LaunchedEffect
        val escaped = config.toJsonString()
            .replace("\\", "\\\\")
            .replace("'", "\\'")
        wv.evaluateJavascript(
            "window.ModernHorrorStudio && window.ModernHorrorStudio.setConfig('$escaped');",
            null
        )
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
                    var displayName = "ऑडियो फ़ाइल"
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c ->
                            if (c.moveToFirst()) displayName = c.getString(0) ?: displayName
                        }
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@runCatching null
                    val cacheDir = File(context.cacheDir, "modern_horror_audio").apply { mkdirs() }
                    val outFile = File(cacheDir, displayName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                    outFile.writeBytes(bytes)
                    val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    Triple(displayName, outFile.absolutePath, "data:$mime;base64,$b64")
                }.getOrNull()
            }
            if (loaded != null) {
                audioLabel = loaded.first
                selectedAudioPath = loaded.second
                studioWebView?.evaluateJavascript(
                    "window.ModernHorrorStudio && window.ModernHorrorStudio.loadAudioDataUrl('${loaded.third}');",
                    null
                )
                AppToastHelper.showToast("लिप-सिंक ऑडियो लोड: ${loaded.first}", ChatToastType.SUCCESS)
            } else {
                AppToastHelper.showToast("ऑडियो फ़ाइल पढ़ी नहीं जा सकी", ChatToastType.ERROR)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Material You Header Bar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Modern 2D Horror & Lip-Sync",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "ऑफ़लाइन 60 FPS प्रिव्यू + MP4 एक्सपोर्ट",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = { enabled ->
                                updateCfg { it.copy(enabled = enabled) }
                            }
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "बंद करें")
                        }
                    }
                }

                // Live 60 FPS HTML5 Canvas + SVG-Mesh WebView Stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(236.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    mediaPlaybackRequiresUserGesture = false
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                }
                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun onStudioEvent(payload: String) {
                                            // Keep lightweight telemetry hook non-blocking
                                        }
                                    },
                                    "AndroidHorrorBridge"
                                )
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

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        val esc = config.toJsonString()
                                            .replace("\\", "\\\\")
                                            .replace("'", "\\'")
                                        view?.evaluateJavascript(
                                            "window.ModernHorrorStudio && window.ModernHorrorStudio.setConfig('$esc');",
                                            null
                                        )
                                    }
                                }
                                loadUrl("https://appassets.androidplatform.net/assets/modern_horror_plugin/index.html")
                                studioWebView = this
                            }
                        }
                    )
                }

                // Scrollable Material You Control Sections
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Modern 2D Character Upgrade & Rigging
                    SectionCard(title = "1. आधुनिक 2D कैरेक्टर व बोन रिगिंग") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ModernHorrorPlugin.CharacterKind.entries.forEach { kind ->
                                FilterChip(
                                    selected = config.characterKind == kind.id,
                                    onClick = { updateCfg { it.copy(characterKind = kind.id) } },
                                    label = { Text(kind.labelHi) }
                                )
                            }
                        }
                        PluginToggleRow("Cel-Shaded लेयर व रिम आउटलाइन", config.celShading) { v ->
                            updateCfg { it.copy(celShading = v) }
                        }
                        PluginToggleRow("सांस लेना (Breathing) व आंख झपकाना (Blink)", config.breathing && config.blinking) { v ->
                            updateCfg { it.copy(breathing = v, blinking = v) }
                        }
                        PluginToggleRow("डर से कांपना (Fear Tremble)", config.trembling) { v ->
                            updateCfg { it.copy(trembling = v) }
                        }
                        PluginToggleRow("चलना (Walk Cycle)", config.walking) { v ->
                            updateCfg { it.copy(walking = v) }
                        }
                        PluginToggleRow("बोलते समय हाथ हिलाना (Hand Gestures)", config.handGestures) { v ->
                            updateCfg { it.copy(handGestures = v) }
                        }
                        PluginToggleRow("SVG बोन स्केलेटन दिखाएं", config.showSkeletonMesh) { v ->
                            updateCfg { it.copy(showSkeletonMesh = v) }
                        }
                    }

                    // 2. Auto Lip-Sync Engine
                    SectionCard(title = "2. ऑटो लिप-सिंक इंजन (Zero Lag)") {
                        PluginToggleRow("ऑडियो वेवफॉर्म लिप-सिंक चालू", config.lipSyncEnabled) { v ->
                            updateCfg { it.copy(lipSyncEnabled = v) }
                        }
                        Text(
                            text = "लिप-सिंक संवेदनशीलता: ${((config.lipSyncSensitivity * 10f).roundToInt() / 10f)}x",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = config.lipSyncSensitivity,
                            onValueChange = { s -> updateCfg { it.copy(lipSyncSensitivity = s) } },
                            valueRange = 0.7f..2.2f
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = { audioPicker.launch(arrayOf("audio/*")) }
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("वॉइसओवर चुनें", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    studioWebView?.evaluateJavascript(
                                        "window.ModernHorrorStudio && window.ModernHorrorStudio.playDemo();",
                                        null
                                    )
                                }
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("टेस्ट")
                            }
                        }
                        Text(
                            text = "चयनित ऑडियो: $audioLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // 3. Horror Lighting & VFX Layer
                    SectionCard(title = "3. हॉरर लाइटिंग व VFX शेडर लेयर") {
                        PluginToggleRow("टॉर्च की रोशनी (Flashlight Beam)", config.flashlightEnabled) { v ->
                            updateCfg { it.copy(flashlightEnabled = v) }
                        }
                        if (config.flashlightEnabled) {
                            Text(
                                text = "टॉर्च तीव्रता: ${(config.flashlightIntensity * 100).roundToInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = config.flashlightIntensity,
                                onValueChange = { v -> updateCfg { it.copy(flashlightIntensity = v) } },
                                valueRange = 0.1f..1.3f
                            )
                        }
                        PluginToggleRow("किनारों पर रोशनी (Rim Light) व परछाई", config.rimLighting && config.castShadows) { v ->
                            updateCfg { it.copy(rimLighting = v, castShadows = v) }
                        }
                        Text(
                            text = "उड़ता कोहरा (Drifting Fog): ${(config.fogDensity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = config.fogDensity,
                            onValueChange = { v -> updateCfg { it.copy(fogDensity = v) } },
                            valueRange = 0.0f..1.0f
                        )
                        Text(
                            text = "चमकती आंखें (Glowing Eyes):",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ModernHorrorPlugin.GlowEyeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = config.glowEyesMode == mode.id,
                                    onClick = { updateCfg { it.copy(glowEyesMode = mode.id) } },
                                    label = { Text(mode.labelHi) }
                                )
                            }
                        }
                    }

                    // 4. Cinematic 2D Camera & Export
                    SectionCard(title = "4. सिनेमैटिक 2D कैमरा व MP4 एक्सपोर्ट") {
                        PluginToggleRow("स्पीकर पर ऑटो क्लोज़-अप ज़ूम", config.autoSpeakerZoom) { v ->
                            updateCfg { it.copy(autoSpeakerZoom = v) }
                        }
                        PluginToggleRow("स्मूथ पैन (Camera Pan)", config.cameraPan) { v ->
                            updateCfg { it.copy(cameraPan = v) }
                        }
                        PluginToggleRow("डरावने सीन पर कैमरा शेक", config.cameraShake) { v ->
                            updateCfg { it.copy(cameraShake = v) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = config.aspectRatio == "9:16",
                                onClick = { updateCfg { it.copy(aspectRatio = "9:16") } },
                                label = { Text("9:16 Shorts") }
                            )
                            FilterChip(
                                selected = config.aspectRatio == "16:9",
                                onClick = { updateCfg { it.copy(aspectRatio = "16:9") } },
                                label = { Text("16:9 Long Video") }
                            )
                            Spacer(Modifier.weight(1f))
                            OutlinedButton(
                                onClick = {
                                    studioWebView?.evaluateJavascript(
                                        "window.ModernHorrorStudio && window.ModernHorrorStudio.triggerScareBeat();",
                                        null
                                    )
                                }
                            ) {
                                Text("⚡ शेक टेस्ट")
                            }
                        }
                        OutlinedTextField(
                            value = topicTitle,
                            onValueChange = { topicTitle = it },
                            label = { Text("वीडियो टॉपिक / नाम") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (rendering) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Button(
                            enabled = !rendering,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                rendering = true
                                renderResultText = null
                                scope.launch {
                                    val res = MyraaMotionAutoEditor.renderDesiHorrorStoryJson(
                                        context = context,
                                        topic = topicTitle,
                                        voiceoverPath = selectedAudioPath,
                                        formatOverride = config.aspectRatio,
                                        burnCaptions = false,
                                        draft = false
                                    )
                                    rendering = false
                                    if (res.optBoolean("ok", false)) {
                                        val outPath = res.optString("outputPath", "")
                                        renderResultText = "MP4 तैयार और सेव हुआ: ${File(outPath).name}"
                                        AppToastHelper.showToast("आधुनिक हॉरर वीडियो तैयार!", ChatToastType.SUCCESS)
                                    } else {
                                        val err = res.optString("error", "रेंडर में त्रुटि")
                                        renderResultText = err
                                        AppToastHelper.showToast(err, ChatToastType.ERROR)
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (rendering) "रेंडर हो रहा है..." else "साफ़ फ़्रेम MP4 रेंडर करें")
                        }
                        renderResultText?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            content()
        }
    }
}

@Composable
private fun PluginToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
