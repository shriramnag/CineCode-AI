package ai.antigem.myraa

import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

private val StudioBg = Color(0xFF070C17)
private val StudioCard = Color(0xFF101829)
private val StudioCyan = Color(0xFF22D3EE)
private val StudioGold = Color(0xFFF5C451)
private val StudioGreen = Color(0xFF22C55E)
private val StudioRed = Color(0xFFEF4444)

private val COLOR_SWATCHES: List<Pair<String, String>> = listOf(
    "गोल्ड" to "#F5C451",
    "सफ़ेद" to "#FFFFFF",
    "सियान" to "#00E5FF",
    "नारंगी" to "#FF7A18",
    "लाल" to "#FF3B5C",
    "हरा" to "#22C55E",
    "बैंगनी" to "#C084FC",
    "नीला" to "#38BDF8"
)

/**
 * Full-featured HUD studio modal for Reference-Video Kinetic Text & Depth Layering ("आगे-पीछे")
 * with 108 Open-Source Fonts (Hindi Devanagari + English Bold/Italic/Display/Script),
 * ML Kit Subject Segmentation depth cutout, animated counters, and glow underline sweeps.
 */
@Composable
fun MyraaKineticTextStudioDialog(
    initialVideoPath: String,
    initialFormat: MyraaVideoTools.VideoAspectFormat,
    initialTopic: String = "",
    onSelectVideoPath: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val fontState by CineCodeFontPackManager.state.collectAsState()
    val matteProgress by MyraaSubjectMatteGenerator.progress.collectAsState()
    val renderState by MyraaVideoTools.renderState.collectAsState()

    var videoPath by remember { mutableStateOf(initialVideoPath) }
    var videoTopic by remember { mutableStateOf(initialTopic) }
    var availableVideos by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var showVideoPicker by remember { mutableStateOf(false) }

    var voiceoverPath by remember { mutableStateOf("") }
    var scriptText by remember { mutableStateOf("") }
    var transcribing by remember { mutableStateOf(false) }

    var formatSpec by remember { mutableStateOf(initialFormat) }
    var selectedPreset by remember { mutableStateOf(CineCodeKineticTextEngine.KineticStylePreset.KLICKPIN_VIRAL_MIX) }
    var depthMode by remember { mutableStateOf(CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT) }
    var motionType by remember { mutableStateOf(CineCodeKineticTextEngine.KineticMotionType.SPRING_POP) }

    var primaryFont by remember { mutableStateOf(selectedPreset.primaryFont) }
    var accentFont by remember { mutableStateOf(selectedPreset.accentFont) }
    var scriptFont by remember { mutableStateOf(selectedPreset.scriptFont) }
    var behindFont by remember { mutableStateOf(selectedPreset.behindFont) }

    var autoMixFonts by remember { mutableStateOf(true) }
    var boldEnabled by remember { mutableStateOf(true) }
    var italicAccentEnabled by remember { mutableStateOf(true) }
    var forceAllItalic by remember { mutableStateOf(false) }
    var drawUnderlineStreak by remember { mutableStateOf(true) }

    var fontSizePx by remember { mutableFloatStateOf(62f) }
    var behindFontSizePx by remember { mutableFloatStateOf(195f) }
    var edgeWidthPx by remember { mutableFloatStateOf(3.5f) }
    var glowBlurPx by remember { mutableFloatStateOf(5.0f) }

    var textColorHex by remember { mutableStateOf(selectedPreset.defaultPrimaryHex) }
    var accentColorHex by remember { mutableStateOf(selectedPreset.defaultAccentHex) }
    var behindColorHex by remember { mutableStateOf(selectedPreset.defaultBehindHex) }

    var manualBehindWord by remember { mutableStateOf("") }
    var counterFromText by remember { mutableStateOf("") }
    var counterToText by remember { mutableStateOf("") }

    var selectedFontTarget by remember { mutableIntStateOf(0) } // 0=मुख्य, 1=इटैलिक ग्लो, 2=पीछे बड़ा
    var selectedCategory by remember { mutableStateOf<CineCodeFontCatalog.FontCategory?>(null) }
    var fontSearch by remember { mutableStateOf("") }
    var lastRenderedOutput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        CineCodeFontPackManager.refreshState(context)
        val listed = MyraaVideoTools.listVideosJson(limit = 15)
        val arr = listed.optJSONArray("videos")
        val items = ArrayList<Pair<String, String>>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val p = obj.optString("path", "")
                val name = obj.optString("name", p.substringAfterLast('/'))
                if (p.isNotBlank()) items.add(name to p)
            }
        }
        availableVideos = items
        if (videoPath.isBlank() && items.isNotEmpty()) {
            videoPath = items.first().second
        }
    }

    val filteredFonts = remember(fontSearch, selectedCategory) {
        CineCodeFontCatalog.searchFonts(fontSearch, selectedCategory)
    }

    Dialog(
        onDismissRequest = { if (!renderState.active && !matteProgress.active) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBg)
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = StudioBg
        ) {
            Column(Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Movie, contentDescription = null, tint = StudioGold, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "काइनेटिक टेक्स्ट स्टूडियो (108 फ़ॉन्ट्स)",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "आगे-पीछे AI कटआउट · बोल्ड/इटैलिक/ग्लो · वॉइस सिंक",
                            color = StudioCyan.copy(alpha = 0.85f),
                            fontSize = 10.5.sp
                        )
                    }
                    IconButton(onClick = { if (!renderState.active) onDismiss() }) {
                        Icon(Icons.Default.Close, contentDescription = "बंद करें", tint = Color.White)
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                // Scrollable Controls Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Source Video & Voiceover Card
                    StudioSectionCard("1. वीडियो, विषय (Topic) और आवाज़") {
                        OutlinedTextField(
                            value = videoTopic,
                            onValueChange = { videoTopic = it },
                            placeholder = {
                                Text(
                                    "वीडियो का विषय / टाइटल (फ़ाइल व YouTube नाम इसी पर बनेगा)…",
                                    color = Color.White.copy(alpha = 0.42f),
                                    fontSize = 11.sp
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = StudioGold,
                                focusedBorderColor = StudioGold,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.16f)
                            )
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (videoPath.isBlank()) "कोई वीडियो नहीं चुना गया" else videoPath.substringAfterLast('/'),
                                color = if (videoPath.isBlank()) Color.White.copy(alpha = 0.5f) else Color.White,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            SmallStudioChip(
                                label = "क्लिप बदलें (${availableVideos.size})",
                                active = showVideoPicker,
                                accent = StudioCyan
                            ) {
                                showVideoPicker = !showVideoPicker
                            }
                        }
                        if (showVideoPicker && availableVideos.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                availableVideos.take(8).forEach { (name, path) ->
                                    val isCur = path == videoPath
                                    Text(
                                        text = if (isCur) "✓ $name" else name,
                                        color = if (isCur) StudioGold else Color.White.copy(alpha = 0.82f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isCur) StudioGold.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.04f))
                                            .clickable {
                                                videoPath = path
                                                onSelectVideoPath(path)
                                                showVideoPicker = false
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        // Aspect format & audio source
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                MyraaVideoTools.VideoAspectFormat.SHORTS_9_16 to "9:16 रील्स",
                                MyraaVideoTools.VideoAspectFormat.LONG_16_9 to "16:9 यूट्यूब",
                                MyraaVideoTools.VideoAspectFormat.SQUARE_1_1 to "1:1 स्क्वायर"
                            ).forEach { (fmt, lbl) ->
                                SmallStudioChip(lbl, formatSpec == fmt, StudioCyan) { formatSpec = fmt }
                            }
                            val hasShriramVoice = remember { File(MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE).exists() }
                            if (hasShriramVoice) {
                                SmallStudioChip(
                                    label = if (voiceoverPath == MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE) "✓ श्रीराम वॉइस" else "+ श्रीराम वॉइस",
                                    active = voiceoverPath.isNotBlank(),
                                    accent = StudioGreen
                                ) {
                                    voiceoverPath = if (voiceoverPath.isBlank()) MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE else ""
                                }
                            }
                        }
                    }

                    // 2. Spoken Script & Cues Card
                    StudioSectionCard("2. बोलने वाले शब्द व टाइमिंग") {
                        OutlinedTextField(
                            value = scriptText,
                            onValueChange = { scriptText = it },
                            placeholder = {
                                Text(
                                    "खाली छोड़ें तो वीडियो की आवाज़ से अपने आप लिखा जाएगा, या यहाँ हिंदी/अंग्रेज़ी लिखें…",
                                    color = Color.White.copy(alpha = 0.42f),
                                    fontSize = 11.5.sp
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 84.dp, max = 140.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = StudioGold,
                                focusedBorderColor = StudioGold,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.18f)
                            )
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallStudioChip(
                                label = if (transcribing) "बोल पढ़े जा रहे हैं…" else "वीडियो से बोल निकालें",
                                active = transcribing,
                                accent = StudioCyan,
                                icon = Icons.Default.Mic
                            ) {
                                if (!transcribing && videoPath.isNotBlank()) {
                                    transcribing = true
                                    scope.launch {
                                        val res = MyraaKineticTextStudio.extractSpokenSegmentsJson(
                                            videoPath = videoPath,
                                            voiceoverPath = voiceoverPath.takeIf { it.isNotBlank() }
                                        )
                                        transcribing = false
                                        val full = res.optString("full_text").ifBlank { res.optString("transcript") }.trim()
                                        if (res.optBoolean("ok") && full.isNotBlank()) {
                                            scriptText = full
                                            AppToastHelper.showToast("वीडियो से बोल सफलतापूर्वक निकल आए!", ChatToastType.SUCCESS)
                                        } else {
                                            AppToastHelper.showToast(
                                                res.optString("error", "बोल निकालने में समस्या — कृपया टेक्स्ट टाइप करें"),
                                                ChatToastType.INFO
                                            )
                                        }
                                    }
                                }
                            }
                            SmallStudioChip("+ [पीछे:RAISED]", false, StudioGold, Icons.Default.Add) {
                                scriptText = (scriptText.trimEnd() + " [behind:RAISED]").trim()
                            }
                            SmallStudioChip("+ [गिनती:240→550]", false, StudioGold, Icons.Default.Add) {
                                scriptText = (scriptText.trimEnd() + " [count:240->550]").trim()
                            }
                            SmallStudioChip("+ *इटैलिक शब्द*", false, StudioGold, Icons.Default.Add) {
                                scriptText = (scriptText.trimEnd() + " *चमकता*").trim()
                            }
                        }
                    }

                    // 3. Depth Mode & Presets
                    StudioSectionCard("3. आगे-पीछे लेयर व स्टाइल प्रीसेट") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CineCodeKineticTextEngine.DepthLayerMode.entries.forEach { dm ->
                                SmallStudioChip(dm.labelHi, depthMode == dm, StudioGold) { depthMode = dm }
                            }
                        }
                        if (depthMode == CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = manualBehindWord,
                                    onValueChange = { manualBehindWord = it },
                                    placeholder = { Text("पीछे बड़ा शब्द (जैसे RAISED)", color = Color.White.copy(alpha = 0.4f), fontSize = 10.5.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.3f),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = StudioGold,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f)
                                    )
                                )
                                OutlinedTextField(
                                    value = counterFromText,
                                    onValueChange = { counterFromText = it.filter { ch -> ch.isDigit() } },
                                    placeholder = { Text("240", color = Color.White.copy(alpha = 0.4f), fontSize = 10.5.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.6f),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = StudioCyan,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f)
                                    )
                                )
                                OutlinedTextField(
                                    value = counterToText,
                                    onValueChange = { counterToText = it.filter { ch -> ch.isDigit() } },
                                    placeholder = { Text("550", color = Color.White.copy(alpha = 0.4f), fontSize = 10.5.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.6f),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = StudioCyan,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f)
                                    )
                                )
                            }
                        }

                        Text("वीडियो स्टाइल प्रीसेट:", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CineCodeKineticTextEngine.KineticStylePreset.entries.forEach { preset ->
                                SmallStudioChip(preset.labelHi, selectedPreset == preset, StudioCyan) {
                                    selectedPreset = preset
                                    primaryFont = preset.primaryFont
                                    accentFont = preset.accentFont
                                    scriptFont = preset.scriptFont
                                    behindFont = preset.behindFont
                                    textColorHex = preset.defaultPrimaryHex
                                    accentColorHex = preset.defaultAccentHex
                                    behindColorHex = preset.defaultBehindHex
                                }
                            }
                        }

                        Text("एनिमेशन प्रकार:", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CineCodeKineticTextEngine.KineticMotionType.entries.forEach { m ->
                                SmallStudioChip(m.labelHi, motionType == m, StudioGreen) { motionType = m }
                            }
                        }
                    }

                    // 4. 108 Open-Source Font Browser & Pack Downloader
                    StudioSectionCard("4. ओपन-सोर्स फ़ॉन्ट स्टूडियो (${fontState.installedFamilies.size}/${CineCodeFontCatalog.ALL_FONTS.size} तैयार)") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SmallStudioChip(
                                label = if (fontState.downloading) {
                                    "डाउनलोड ${fontState.downloadedCount}/${fontState.totalCount}…"
                                } else {
                                    "सभी ${CineCodeFontCatalog.ALL_FONTS.size} फ़ॉन्ट डाउनलोड करें (~25 MB)"
                                },
                                active = fontState.downloading,
                                accent = StudioGreen,
                                icon = if (fontState.downloading) Icons.Default.Refresh else Icons.Default.Check
                            ) {
                                if (!fontState.downloading) {
                                    scope.launch {
                                        val res = CineCodeFontPackManager.downloadCatalogFontsJson(context)
                                        AppToastHelper.showToast(
                                            res.optString("message", "फ़ॉन्ट पैक तैयार!"),
                                            ChatToastType.SUCCESS
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Text("ऑटो मिक्स", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = autoMixFonts,
                                onCheckedChange = { autoMixFonts = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = StudioGold, checkedTrackColor = StudioGold.copy(alpha = 0.35f))
                            )
                        }

                        if (fontState.downloading || fontState.lastMessage.isNotBlank()) {
                            if (fontState.downloading) {
                                LinearProgressIndicator(
                                    progress = { (fontState.downloadedCount.toFloat() / fontState.totalCount.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                    color = StudioGreen
                                )
                            }
                            if (fontState.lastMessage.isNotBlank()) {
                                Text(fontState.lastMessage, color = StudioGreen, fontSize = 10.5.sp)
                            }
                        }

                        // Select which slot we are assigning a font to
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallStudioChip("मुख्य: $primaryFont", selectedFontTarget == 0, StudioCyan) { selectedFontTarget = 0 }
                            SmallStudioChip("इटैलिक: $accentFont", selectedFontTarget == 1, StudioGold) { selectedFontTarget = 1 }
                            SmallStudioChip("पीछे बड़ा: $behindFont", selectedFontTarget == 2, StudioGreen) { selectedFontTarget = 2 }
                        }

                        // Category Filter + Search
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallStudioChip("सभी (108)", selectedCategory == null, StudioCyan) { selectedCategory = null }
                            CineCodeFontCatalog.FontCategory.entries.forEach { cat ->
                                SmallStudioChip(cat.labelHi, selectedCategory == cat, StudioCyan) { selectedCategory = cat }
                            }
                        }

                        OutlinedTextField(
                            value = fontSearch,
                            onValueChange = { fontSearch = it },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp)) },
                            placeholder = { Text("फ़ॉन्ट खोजें (जैसे Playfair, Anton, Noto, Rozha)…", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = StudioCyan,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.16f)
                            )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            filteredFonts.forEach { spec ->
                                val isSelected = when (selectedFontTarget) {
                                    1 -> accentFont == spec.family
                                    2 -> behindFont == spec.family
                                    else -> primaryFont == spec.family
                                }
                                val installed = fontState.installedFamilies.contains(spec.family)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) StudioGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                                        .border(
                                            1.dp,
                                            if (isSelected) StudioGold else Color.Transparent,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            when (selectedFontTarget) {
                                                1 -> accentFont = spec.family
                                                2 -> behindFont = spec.family
                                                else -> primaryFont = spec.family
                                            }
                                            selectedPreset = CineCodeKineticTextEngine.KineticStylePreset.CUSTOM
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(spec.family, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(spec.labelHi, color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (installed) {
                                        Text("✓ तैयार", color = StudioGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    } else {
                                        Text("क्लाउड से लेगा", color = StudioCyan.copy(alpha = 0.7f), fontSize = 9.5.sp)
                                    }
                                }
                            }
                        }
                    }

                    // 5. Typography Size, Bold/Italic, Edge/Outline, Glow, and Colors
                    StudioSectionCard("5. बोल्ड / इटैलिक / साइज / किनारे (Edge) व रंग") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallStudioChip("बोल्ड (Bold)", boldEnabled, StudioCyan) { boldEnabled = !boldEnabled }
                            SmallStudioChip("इटैलिक हाइलाइट", italicAccentEnabled, StudioGold) { italicAccentEnabled = !italicAccentEnabled }
                            SmallStudioChip("सभी शब्द इटैलिक", forceAllItalic, StudioGold) { forceAllItalic = !forceAllItalic }
                            SmallStudioChip("अंडरलाइन चमक", drawUnderlineStreak, StudioGreen) { drawUnderlineStreak = !drawUnderlineStreak }
                        }

                        LabeledSlider("आगे टेक्स्ट साइज: ${fontSizePx.roundToInt()} px", fontSizePx, 36f..110f, StudioCyan) { fontSizePx = it }
                        if (depthMode == CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT) {
                            LabeledSlider("पीछे बड़ा साइज: ${behindFontSizePx.roundToInt()} px", behindFontSizePx, 110f..300f, StudioGold) { behindFontSizePx = it }
                        }
                        LabeledSlider("किनारा / आउटलाइन (Edge): ${"%.1f".format(edgeWidthPx)}", edgeWidthPx, 0f..10f, StudioCyan) { edgeWidthPx = it }
                        LabeledSlider("ग्लो व परछाई (Glow): ${"%.1f".format(glowBlurPx)}", glowBlurPx, 0f..10f, StudioGold) { glowBlurPx = it }

                        Text("मुख्य टेक्स्ट रंग:", color = Color.White.copy(alpha = 0.75f), fontSize = 10.5.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            COLOR_SWATCHES.forEach { (name, hex) ->
                                ColorDotChip(name, hex, textColorHex.equals(hex, ignoreCase = true)) { textColorHex = hex }
                            }
                        }
                        Text("हाइलाइट व ग्लो रंग (Itallic / Behind / Underline):", color = Color.White.copy(alpha = 0.75f), fontSize = 10.5.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            COLOR_SWATCHES.forEach { (name, hex) ->
                                ColorDotChip(name, hex, accentColorHex.equals(hex, ignoreCase = true)) {
                                    accentColorHex = hex
                                    behindColorHex = hex
                                }
                            }
                        }
                    }

                    // Live Multi-Track Visual Timeline & Frame Preview
                    MyraaVisualEditorBoard(
                        onPlayRendered = { path ->
                            scope.launch {
                                val t = videoTopic.trim().ifBlank { "CineCode Kinetic Text" }
                                MyraaVideoTools.previewVideoJson(path, t)
                            }
                        }
                    )

                    // Render status banner
                    if (matteProgress.active || renderState.message.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (renderState.isError) StudioRed.copy(alpha = 0.16f) else StudioCyan.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val msg = if (matteProgress.active && matteProgress.message.isNotBlank()) matteProgress.message else renderState.message
                                Text(
                                    text = msg,
                                    color = if (renderState.isError) StudioRed else Color.White,
                                    fontSize = 11.5.sp
                                )
                                if (matteProgress.active && matteProgress.totalFrames > 0) {
                                    LinearProgressIndicator(
                                        progress = { (matteProgress.frameIndex.toFloat() / matteProgress.totalFrames).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                        color = StudioGold
                                    )
                                } else if (renderState.active) {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                                        color = StudioCyan
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Action Bar
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isBusy = renderState.active || matteProgress.active
                    val buildConfigNow = {
                        CineCodeKineticTextEngine.KineticTextConfig(
                            preset = selectedPreset,
                            depthMode = depthMode,
                            motion = motionType,
                            primaryFont = primaryFont,
                            accentFont = accentFont,
                            scriptFont = scriptFont,
                            behindFont = behindFont,
                            autoMixFonts = autoMixFonts,
                            bold = boldEnabled,
                            italicAccent = italicAccentEnabled,
                            forceAllItalic = forceAllItalic,
                            fontSize = fontSizePx.roundToInt(),
                            behindFontSize = behindFontSizePx.roundToInt(),
                            edgeWidth = edgeWidthPx,
                            shadowBlur = glowBlurPx,
                            textColorHex = textColorHex,
                            accentColorHex = accentColorHex,
                            behindColorHex = behindColorHex,
                            drawUnderlineStreak = drawUnderlineStreak,
                            manualBehindWord = manualBehindWord.trim(),
                            counterFrom = counterFromText.toLongOrNull(),
                            counterTo = counterToText.toLongOrNull()
                        )
                    }

                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                val res = MyraaKineticTextStudio.renderKineticVideoJson(
                                    context = context,
                                    videoPath = videoPath,
                                    script = scriptText,
                                    config = buildConfigNow(),
                                    topic = videoTopic.trim(),
                                    formatOverride = formatSpec.id,
                                    voiceoverPath = voiceoverPath.takeIf { it.isNotBlank() },
                                    draft = true
                                )
                                if (res.optBoolean("ok")) {
                                    lastRenderedOutput = res.optString("output", "")
                                    AppToastHelper.showToast("ड्राफ्ट तैयार और Downloads/CineCode-AI में सेव!", ChatToastType.SUCCESS)
                                } else {
                                    AppToastHelper.showToast(res.optString("error", "रेंडर विफल"), ChatToastType.ERROR)
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isBusy) "प्रतीक्षा…" else "ड्राफ्ट (तेज़)", color = StudioCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        enabled = !isBusy,
                        onClick = {
                            scope.launch {
                                val res = MyraaKineticTextStudio.renderKineticVideoJson(
                                    context = context,
                                    videoPath = videoPath,
                                    script = scriptText,
                                    config = buildConfigNow(),
                                    topic = videoTopic.trim(),
                                    formatOverride = formatSpec.id,
                                    voiceoverPath = voiceoverPath.takeIf { it.isNotBlank() },
                                    draft = false
                                )
                                if (res.optBoolean("ok")) {
                                    lastRenderedOutput = res.optString("output", "")
                                    AppToastHelper.showToast("1080p वीडियो तैयार! Downloads/CineCode-AI में सेव किया गया।", ChatToastType.SUCCESS)
                                } else {
                                    AppToastHelper.showToast(res.optString("error", "रेंडर विफल"), ChatToastType.ERROR)
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioGold, contentColor = Color(0xFF0A0D14)),
                        modifier = Modifier.weight(1.35f)
                    ) {
                        Text(if (isBusy) "बन रहा है…" else "1080p फाइनल बनाएँ", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }

                    val playable = lastRenderedOutput.ifBlank { renderState.outputPath }
                    if (playable.isNotBlank()) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    MyraaVideoTools.previewVideoJson(
                                        path = playable,
                                        title = videoTopic.trim().ifBlank { null }
                                    )
                                }
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(StudioGreen.copy(alpha = 0.22f))
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "चलाएँ", tint = StudioGreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioCard)
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = StudioCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun SmallStudioChip(
    label: String,
    active: Boolean,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) accent else Color.White.copy(alpha = 0.08f))
            .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.15f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) Color(0xFF070C17) else accent,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = label,
            color = if (active) Color(0xFF070C17) else Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, color: Color, onChange: (Float) -> Unit) {
    Column {
        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 10.5.sp)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
            )
        )
    }
}

@Composable
private fun ColorDotChip(name: String, hex: String, selected: Boolean, onClick: () -> Unit) {
    val parsed = remember(hex) {
        runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.White)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) parsed.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(1.5.dp, if (selected) parsed else Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(parsed)
                .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape)
        )
        Spacer(Modifier.width(5.dp))
        Text(name, color = Color.White, fontSize = 10.sp)
    }
}
