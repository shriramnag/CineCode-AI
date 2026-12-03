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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.jarvis.JarvisVoice
import kotlinx.coroutines.launch

private val BarCyan = Color(0xFF22D3EE)
private val BarGreen = Color(0xFF22C55E)
private val BarAmber = Color(0xFFF59E0B)
private val BarRed = Color(0xFFEF4444)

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
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xE60B111E))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(Modifier.width(7.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { expanded = !expanded }
            ) {
                Text(
                    text = headline,
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = buildList {
                    if (snap.changedFiles.isNotEmpty()) add("${snap.changedFiles.size} files")
                    if (snap.totalSteps > 0) add("${snap.doneSteps}/${snap.totalSteps} steps")
                    if (snap.errors.isNotEmpty()) add("${snap.errors.size} err")
                    if (snap.remainingItems.isNotEmpty()) add("${snap.remainingItems.size} left")
                }.joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = "Details",
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier
                    .size(20.dp)
                    .clickable { expanded = !expanded }
            )
            Spacer(Modifier.width(6.dp))

            Icon(
                imageVector = if (autoAnnounce) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = "Speak status / Toggle Auto-Speak",
                tint = if (autoAnnounce) BarCyan else Color.White.copy(alpha = 0.45f),
                modifier = Modifier
                    .size(18.dp)
                    .clickable {
                        val txt = MyraaAgentMonitor.toSpokenSummary()
                        scope.launch { JarvisVoice.speak(txt, wait = false) }
                    }
            )
            Spacer(Modifier.width(6.dp))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(BarCyan.copy(alpha = 0.16f))
                    .border(1.dp, BarCyan.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .clickable { onOpenMyraa() }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = BarCyan, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("MYRAA", color = BarCyan, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }

            if (snap.running.isEmpty()) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = Color.White.copy(alpha = 0.55f),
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
                        text = if (autoAnnounce) "Auto-Speak Completions: ON" else "Auto-Speak Completions: OFF",
                        color = if (autoAnnounce) BarCyan else Color.White.copy(alpha = 0.5f),
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { MyraaAgentMonitor.setAutoAnnounce(context, !autoAnnounce) }
                            .padding(vertical = 2.dp)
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
