package ai.antigem.myraa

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.jarvis.JarvisVoice
import kotlinx.coroutines.launch

private val BarCyan = Color(0xFF38BDF8)
private val BarGold = Color(0xFFF5A623)
private val BarGreen = Color(0xFF34D399)
private val BarAmber = Color(0xFFF59E0B)
private val BarRed = Color(0xFFF43F5E)
private val BarBgTop = Color(0xF2141926)
private val BarBgBottom = Color(0xEC0E121D)
private val BarDarkInk = Color(0xFF0B0E16)

/**
 * Compact collapsible MYRAA Live bar shown at the top of the Chat screen while
 * agents are editing files, hitting errors, or finishing a project/task.
 */
@Composable
fun MyraaChatLiveBar(
    onOpenMyraa: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by MyraaAgentMonitor.snapshot.collectAsState()
    val autoAnnounce by MyraaAgentMonitor.autoAnnounceEnabled.collectAsState()
    val isSpeaking by JarvisVoice.speaking.collectAsState()
    val voiceBadge = remember(snap.running.size, snap.attention.size) {
        MyraaVoiceRouter.badgeForCurrentState(context)
    }
    var expanded by remember { mutableStateOf(false) }

    val hasContent = snap.running.isNotEmpty() ||
        snap.editingNow.isNotEmpty() ||
        snap.waitingTimerLabel != null ||
        snap.isBackgroundWaiting ||
        snap.errors.isNotEmpty() ||
        snap.attention.isNotEmpty() ||
        snap.lastCompletion != null

    if (!hasContent || snap.bannerDismissed) return

    val completion = snap.lastCompletion
    val accent = when {
        snap.attention.isNotEmpty() -> BarAmber
        snap.editingNow.isNotEmpty() -> BarGreen
        snap.waitingTimerLabel != null || snap.isBackgroundWaiting -> BarCyan
        snap.running.isNotEmpty() -> BarGreen
        snap.errors.isNotEmpty() || completion?.errorSummary != null -> BarRed
        else -> BarCyan
    }

    val headline = when {
        snap.attention.isNotEmpty() -> "MYRAA · Needs ${snap.attention.first().kind}: ${snap.attention.first().title}"
        snap.editingNow.isNotEmpty() -> {
            val pct = snap.progressPercent?.let { " · $it%" }.orEmpty()
            "MYRAA · Editing ${snap.editingNow.joinToString(", ")}$pct"
        }
        snap.waitingTimerLabel != null -> {
            val pct = snap.progressPercent?.let { " ($it%)" }.orEmpty()
            "MYRAA · ${snap.currentChatAgent}: ${snap.waitingTimerLabel}$pct"
        }
        snap.running.isNotEmpty() -> {
            val r = snap.running.first()
            val pct = snap.progressPercent?.let { " ($it%)" }.orEmpty()
            "MYRAA · ${r.agent}: ${r.detail}$pct"
        }
        snap.errors.isNotEmpty() -> "MYRAA · Error: ${snap.errors.first().detail}"
        completion != null -> {
            val fCount = completion.mainFiles.size
            "MYRAA · Finished ${completion.title} (${if (fCount > 0) "$fCount main files" else completion.state})"
        }
        else -> "MYRAA Live"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(BarBgTop, BarBgBottom)))
            .border(1.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(18.dp))
            .padding(horizontal = 11.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Lightweight Cinema Obsidian glowing orb (pure Compose gradient, zero blur shader)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(BarGold, accent, BarCyan.copy(alpha = 0.35f))
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            )
            Spacer(Modifier.width(9.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { expanded = !expanded }
            ) {
                Text(
                    text = headline,
                    color = Color(0xFFF4F6FB),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    // Micro waveform accent (static low-RAM bars matching Cinema Obsidian mockup)
                    listOf(5, 10, 7, 11, 6).forEachIndexed { idx, h ->
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(h.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (idx % 2 == 0) BarGold else BarCyan)
                        )
                    }
                    val sub = buildList {
                        if (snap.changedFiles.isNotEmpty()) add("${snap.changedFiles.size} files")
                        if (snap.totalSteps > 0) add("${snap.doneSteps}/${snap.totalSteps} steps")
                        if (snap.errors.isNotEmpty()) add("${snap.errors.size} err")
                        if (snap.remainingItems.isNotEmpty()) add("${snap.remainingItems.size} left")
                    }.joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = sub,
                            color = Color(0xFF9AA4B8),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = "Details",
                tint = Color(0xFF9AA4B8),
                modifier = Modifier
                    .size(20.dp)
                    .clickable { expanded = !expanded }
            )
            Spacer(Modifier.width(6.dp))

            Icon(
                imageVector = if (autoAnnounce) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = "Speak status / One-tap stop speaking",
                tint = when {
                    isSpeaking -> BarGold
                    autoAnnounce -> BarCyan
                    else -> Color(0xFF9AA4B8).copy(alpha = 0.6f)
                },
                modifier = Modifier
                    .size(18.dp)
                    .clickable {
                        // One-tap smart barge-in: stop immediately if speaking, else read Hindi-normalized status free
                        if (!MyraaVoiceRouter.oneTapBargeIn()) {
                            val txt = MyraaAgentMonitor.toSpokenSummary()
                            scope.launch { MyraaVoiceRouter.speakSmart(context, txt, wait = false) }
                        }
                    }
            )
            Spacer(Modifier.width(7.dp))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(BarGold, BarCyan)))
                    .clickable { onOpenMyraa() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = BarDarkInk, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("MYRAA", color = BarDarkInk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }

            if (snap.running.isEmpty()) {
                Spacer(Modifier.width(5.dp))
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = Color(0xFF9AA4B8),
                    modifier = Modifier
                        .size(17.dp)
                        .clickable { MyraaAgentMonitor.dismissBanner() }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (snap.totalSteps > 0 && snap.progressPercent != null) {
                    LinearProgressIndicator(
                        progress = { (snap.progressPercent ?: 0) / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.12f)
                    )
                }

                if (snap.waitingTimerLabel != null) {
                    Text(
                        text = "Wait / Timer: ${snap.waitingTimerLabel}",
                        color = BarCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (snap.latestAgentNote.isNotBlank()) {
                    Text(
                        text = "Latest: ${snap.latestAgentNote}",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (snap.changedFiles.isNotEmpty()) {
                    Text("Main Files Changing / Changed:", color = BarCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        snap.changedFiles.take(10).forEach { f ->
                            val chipColor = when (f.status) {
                                "editing" -> BarGreen
                                "failed" -> BarRed
                                else -> BarCyan
                            }
                            Text(
                                text = "${f.name} (${f.status})",
                                color = Color.White,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(chipColor.copy(alpha = 0.16f))
                                    .border(1.dp, chipColor.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (snap.errors.isNotEmpty()) {
                    val err = snap.errors.first()
                    Text(
                        text = "Error: ${err.title} — ${err.detail}",
                        color = BarRed,
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (snap.remainingItems.isNotEmpty()) {
                    Text(
                        text = "Next / Remaining: ${snap.remainingItems.take(2).joinToString(" • ")}",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (autoAnnounce) "Auto-Speak: ON" else "Auto-Speak: OFF",
                        color = if (autoAnnounce) BarCyan else Color.White.copy(alpha = 0.5f),
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { MyraaAgentMonitor.setAutoAnnounce(context, !autoAnnounce) }
                            .padding(vertical = 2.dp)
                    )
                    Text(
                        text = voiceBadge,
                        color = BarGold,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(BarGold.copy(alpha = 0.14f))
                            .border(1.dp, BarGold.copy(alpha = 0.4f), RoundedCornerShape(50))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "CineCode-AI · Shriram Nag",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                        fontSize = 9.5.sp
                    )
                }
            }
        }
    }
}
