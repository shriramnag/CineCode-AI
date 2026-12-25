package ai.antigem.myraa

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val StudioBg = Color(0xFF0B0E16)
private val StudioCard = Color(0xFF141926)
private val StudioCardRaised = Color(0xFF1B2233)
private val StudioBorder = Color(0xFF263044)
private val StudioGold = Color(0xFFF5A623)
private val StudioAmber = Color(0xFFD97706)
private val StudioCyan = Color(0xFF38BDF8)
private val StudioIndigo = Color(0xFF818CF8)
private val StudioCrimson = Color(0xFFF43F5E)
private val StudioText = Color(0xFFF4F6FB)
private val StudioMuted = Color(0xFF9AA4B8)
private val StudioDarkInk = Color(0xFF0B0E16)

private data class StyleCardMeta(
    val shortTitle: String,
    val badge: String,
    val accent: Color,
    val bannerTop: Color,
    val icon: ImageVector
)

private fun styleMetaFor(id: String): StyleCardMeta = when (id) {
    "desi_horror" -> StyleCardMeta("Desi Horror 2D", "Horror", Color(0xFF38BDF8), Color(0xFF0F3B46), Icons.Default.Contrast)
    "mahapauranik" -> StyleCardMeta("MahaPauranik 3D", "360p Flow", StudioGold, Color(0xFF4A3110), Icons.Default.AutoAwesome)
    "cinematic_director" -> StyleCardMeta("Shot Director", "22 Moves", StudioCyan, Color(0xFF132D47), Icons.Default.Movie)
    "still_to_film" -> StyleCardMeta("Still-to-Film", "Parallax", Color(0xFF22D3EE), Color(0xFF123645), Icons.Default.Image)
    "talking_head" -> StyleCardMeta("Talking Head", "Reels", Color(0xFF34D399), Color(0xFF10372A), Icons.Default.Person)
    "kinetic_shorts" -> StyleCardMeta("Kinetic Shorts", "9:16 Fast", StudioGold, Color(0xFF3E2912), Icons.Default.AutoFixHigh)
    "tech_demo" -> StyleCardMeta("Tech Demo", "16:9 Code", Color(0xFF60A5FA), Color(0xFF152946), Icons.Default.Code)
    "documentary_long" -> StyleCardMeta("Documentary", "5-Step", Color(0xFFA78BFA), Color(0xFF261C42), Icons.Default.Description)
    "horror_puppet_v10" -> StyleCardMeta("Horror Puppet", "DNA v10", StudioCrimson, Color(0xFF3D1622), Icons.Default.BugReport)
    "crime_doc" -> StyleCardMeta("Crime Dossier", "Noir", StudioCrimson, Color(0xFF3A1A1E), Icons.Default.Description)
    "business_doc" -> StyleCardMeta("Business Doc", "Finance", Color(0xFF34D399), Color(0xFF12352B), Icons.Default.DataObject)
    "horror_folklore_studio" -> StyleCardMeta("Folklore Horror", "Series", Color(0xFFFB7185), Color(0xFF361924), Icons.Default.Contrast)
    "animation_16_styles" -> StyleCardMeta("16 Anim Styles", "Studio", StudioIndigo, Color(0xFF22224A), Icons.Default.Extension)
    "indian_mythology_puppet" -> StyleCardMeta("Shadow Puppet", "Tholu 2D", StudioGold, Color(0xFF472D0D), Icons.Default.Language)
    "cinecode_animestudio" -> StyleCardMeta("AnimeStudio 2D", "IK Rig", StudioIndigo, Color(0xFF241F52), Icons.Default.Memory)
    else -> StyleCardMeta(id, "Style", StudioCyan, Color(0xFF18263C), Icons.Default.Edit)
}

private val DURATION_PRESETS = listOf(
    45 to "45s",
    60 to "60s",
    300 to "5m",
    600 to "10m",
    900 to "15m",
    1200 to "20m",
    1800 to "30m"
)

private fun shortModeLabel(mode: CineCodeVideoStylePicker.ExecutionMode): String = when (mode) {
    CineCodeVideoStylePicker.ExecutionMode.AUTO -> "Auto"
    CineCodeVideoStylePicker.ExecutionMode.ONLINE -> "Online Flow"
    CineCodeVideoStylePicker.ExecutionMode.OFFLINE -> "Offline Termux"
}

private fun shortAspectLabel(aspect: CineCodeVideoStylePicker.AspectChoice): String = when (aspect) {
    CineCodeVideoStylePicker.AspectChoice.SHORTS_9_16 -> "9:16 Shorts"
    CineCodeVideoStylePicker.AspectChoice.LONG_16_9 -> "16:9 Long"
}

private fun shortVoiceLabel(voice: CineCodeVideoStylePicker.VoiceChoice): String = when (voice) {
    CineCodeVideoStylePicker.VoiceChoice.SHRIRAM_CLONE -> "KikiVoice · Shriram"
    CineCodeVideoStylePicker.VoiceChoice.MULTI_CHARACTER -> "Multi-Char"
    CineCodeVideoStylePicker.VoiceChoice.NARRATOR_HINDI -> "Narrator · HI"
}

/**
 * Cinema Obsidian redesigned Jetpack Compose Video Studio & Multi-Skill Picker.
 * Preserves the exact public API (`initialTopic`, `onDismiss`, `onSubmitPlan`) and all 15
 * real `CineCodeVideoStylePicker.AVAILABLE_SKILLS` while delivering a lightweight 4GB-RAM-safe
 * 2-column dark-gold creative studio UI.
 */
@Composable
fun CineCodeVideoStylePickerDialog(
    initialTopic: String = "",
    onDismiss: () -> Unit,
    onSubmitPlan: (CineCodeVideoStylePicker.ProductionPlan) -> Unit
) {
    var selectedIds by remember { mutableStateOf(setOf("cinematic_director")) }
    var topicText by remember { mutableStateOf(initialTopic) }
    var mode by remember { mutableStateOf(CineCodeVideoStylePicker.ExecutionMode.AUTO) }
    var aspect by remember { mutableStateOf(CineCodeVideoStylePicker.AspectChoice.SHORTS_9_16) }
    var voice by remember { mutableStateOf(CineCodeVideoStylePicker.VoiceChoice.SHRIRAM_CLONE) }
    var durIndex by remember { mutableIntStateOf(0) }

    val skills = CineCodeVideoStylePicker.AVAILABLE_SKILLS
    val durationPair = DURATION_PRESETS[durIndex]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 18.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(StudioBg)
                .border(1.dp, StudioBorder, RoundedCornerShape(24.dp))
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E121D))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(StudioCard)
                        .border(1.dp, StudioBorder, CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = StudioText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Video Studio",
                    color = StudioText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${skills.size} Styles",
                    color = StudioMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(StudioCard)
                        .border(1.dp, StudioBorder, RoundedCornerShape(50))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = StudioMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Scrollable body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Segmented Mode Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CineCodeVideoStylePicker.ExecutionMode.entries.forEach { m ->
                        val active = mode == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .then(
                                    if (active) {
                                        Modifier.background(
                                            Brush.horizontalGradient(listOf(StudioGold, StudioAmber))
                                        )
                                    } else {
                                        Modifier.background(Color.Transparent)
                                    }
                                )
                                .clickable { mode = m }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = shortModeLabel(m),
                                color = if (active) StudioDarkInk else StudioMuted,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Format / Duration / Voice Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CineCodeVideoStylePicker.AspectChoice.entries.forEach { a ->
                        val active = aspect == a
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) StudioCyan.copy(alpha = 0.14f) else StudioCard)
                                .border(
                                    width = 1.dp,
                                    color = if (active) StudioCyan else StudioBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { aspect = a }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (active) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = StudioCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = shortAspectLabel(a),
                                color = if (active) StudioCyan else StudioMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Duration cycle chip
                    Text(
                        text = durationPair.second,
                        color = StudioText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioCard)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .clickable { durIndex = (durIndex + 1) % DURATION_PRESETS.size }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                    )

                    // Voice cycle chip
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioCard)
                            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                val entries = CineCodeVideoStylePicker.VoiceChoice.entries
                                voice = entries[(entries.indexOf(voice) + 1) % entries.size]
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Mic,
                            contentDescription = null,
                            tint = StudioGold,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = shortVoiceLabel(voice),
                            color = StudioText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Compact Topic Input
                OutlinedTextField(
                    value = topicText,
                    onValueChange = { topicText = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = {
                        Text(
                            text = "Topic or script...",
                            color = StudioMuted,
                            fontSize = 13.sp
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioCard,
                        unfocusedContainerColor = StudioCard,
                        focusedBorderColor = StudioGold,
                        unfocusedBorderColor = StudioBorder,
                        focusedTextColor = StudioText,
                        unfocusedTextColor = StudioText,
                        cursorColor = StudioGold
                    )
                )

                // 2-Column Visual Style Cards Grid (all 15 real styles)
                skills.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { skill ->
                            val meta = styleMetaFor(skill.id)
                            val checked = selectedIds.contains(skill.id)
                            StyleGridCard(
                                meta = meta,
                                checked = checked,
                                onToggle = {
                                    selectedIds = if (checked && selectedIds.size > 1) {
                                        selectedIds - skill.id
                                    } else {
                                        selectedIds + skill.id
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Sticky Bottom Gold CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E121D))
                    .border(1.dp, StudioBorder.copy(alpha = 0.6f), RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.horizontalGradient(listOf(StudioGold, StudioAmber)))
                        .clickable {
                            val plan = CineCodeVideoStylePicker.generateProductionPlan(
                                CineCodeVideoStylePicker.VideoStyleSelection(
                                    selectedSkillIds = selectedIds,
                                    topicOrScript = topicText,
                                    mode = mode,
                                    aspect = aspect,
                                    voice = voice,
                                    durationSec = durationPair.first,
                                    burnSubtitles = false
                                )
                            )
                            onSubmitPlan(plan)
                        }
                        .padding(vertical = 11.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Generate Clean-Frame Plan (${selectedIds.size} Selected)",
                        color = StudioDarkInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "No burned subtitles · -16 LUFS",
                        color = StudioDarkInk.copy(alpha = 0.78f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleGridCard(
    meta: StyleCardMeta,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (checked) meta.accent else StudioBorder
    val borderWidth = if (checked) 1.5.dp else 1.dp
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (checked) StudioCardRaised else StudioCard)
            .border(borderWidth, borderColor, RoundedCornerShape(18.dp))
            .clickable { onToggle() }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.verticalGradient(listOf(meta.bannerTop, StudioCard.copy(alpha = 0.6f)))
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = meta.icon,
                contentDescription = meta.shortTitle,
                tint = meta.accent,
                modifier = Modifier.size(30.dp)
            )
            if (checked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(meta.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = StudioDarkInk,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = meta.shortTitle,
            color = StudioText,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = meta.badge,
            color = meta.accent,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(meta.accent.copy(alpha = 0.14f))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
