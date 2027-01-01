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
import androidx.compose.foundation.layout.PaddingValues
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

private val BarAmber = Color(0xFFF59E0B)
private val BarRed = Color(0xFFF43F5E)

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
    val autoStopOthers by MyraaAgentMonitor.autoStopOtherTasks.collectAsState()
    val isSpeaking by JarvisVoice.speaking.collectAsState()
    val activeProviderLabel by ProviderToggleManager.activeProviderLabel.collectAsState()
    val providerToggles by ProviderToggleManager.toggleStates.collectAsState()
    val anyMainProviderOn = ProviderToggleRules.filterEnabledChain(enabledMap = providerToggles).isNotEmpty()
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

    val palette = rememberGlowPalette()
    val hasLiveWork = snap.running.isNotEmpty() ||
        snap.editingNow.isNotEmpty() ||
        snap.waitingTimerLabel != null ||
        snap.isBackgroundWaiting
    val completion = snap.lastCompletion
    val accent = when {
        snap.attention.isNotEmpty() -> BarAmber
        snap.editingNow.isNotEmpty() -> palette.green
        snap.waitingTimerLabel != null || snap.isBackgroundWaiting -> palette.cyan
        snap.running.isNotEmpty() -> palette.green
        snap.errors.isNotEmpty() || completion?.errorSummary != null -> BarRed
        else -> palette.cyan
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

    GlowCapsuleBox(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp),
        cornerRadius = 22.dp,
        active = hasLiveWork,
        animateSweep = false,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
        // Row 1: Full-width readable headline (no more cramped "MYRAA ...")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Lightweight Cinema glowing orb (pure Compose gradient, zero blur shader)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(palette.gold, accent, palette.cyan.copy(alpha = 0.35f))
                        )
                    )
                    .border(1.dp, palette.goldRim.copy(alpha = 0.45f), CircleShape)
            )
            Spacer(Modifier.width(9.dp))
            Text(
                text = headline,
                color = palette.text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable { expanded = !expanded }
            )
            Spacer(Modifier.width(7.dp))
            GlowActivePill(
                label = if (hasLiveWork) "Active" else "Idle",
                active = hasLiveWork
            )
            if (snap.running.isEmpty()) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = palette.muted,
                    modifier = Modifier
                        .size(17.dp)
                        .clickable { MyraaAgentMonitor.dismissBanner() }
                )
            }
        }

        // Row 2: Waveform + readable step summary + details / voice / MYRAA button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .weight(1f)
                    .clickable { expanded = !expanded }
            ) {
                // Micro waveform accent (static low-RAM bars)
                listOf(5, 10, 7, 11, 6).forEachIndexed { idx, h ->
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(h.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (idx % 2 == 0) palette.gold else palette.cyan)
                    )
                }
                val sub = buildList {
                    if (snap.changedFiles.isNotEmpty()) add("${snap.changedFiles.size} files")
                    if (snap.totalSteps > 0) add("${snap.doneSteps}/${snap.totalSteps} steps")
                    if (snap.errors.isNotEmpty()) add("${snap.errors.size} err")
                    if (snap.remainingItems.isNotEmpty()) add("${snap.remainingItems.size} left")
                }.joinToString(" · ")
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (sub.isNotBlank()) sub else voiceBadge,
                    color = palette.muted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = activeProviderLabel,
                    color = if (anyMainProviderOn) palette.cyan else palette.red,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background((if (anyMainProviderOn) palette.cyan else palette.red).copy(alpha = 0.12f))
                        .border(0.8.dp, (if (anyMainProviderOn) palette.cyan else palette.red).copy(alpha = 0.42f), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                )
            }

            if (snap.running.size > 1) {
                Text(
                    text = "अन्य बंद",
                    color = palette.amber,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.amber.copy(alpha = 0.14f))
                        .border(0.8.dp, palette.amber.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .clickable {
                            scope.launch {
                                MyraaAgentMonitor.stopOtherBackgroundTasks(snap.currentChatId)
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Spacer(Modifier.width(6.dp))
            }

            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = "Details",
                tint = palette.muted,
                modifier = Modifier
                    .size(20.dp)
                    .clickable { expanded = !expanded }
            )
            Spacer(Modifier.width(8.dp))

            Icon(
                imageVector = if (autoAnnounce) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = "Speak status / One-tap stop speaking",
                tint = when {
                    isSpeaking -> palette.gold
                    autoAnnounce -> palette.cyan
                    else -> palette.muted.copy(alpha = 0.6f)
                },
                modifier = Modifier
                    .size(19.dp)
                    .clickable {
                        // One-tap smart barge-in: stop immediately if speaking, else read Hindi-normalized status free
                        if (!MyraaVoiceRouter.oneTapBargeIn()) {
                            val txt = MyraaAgentMonitor.toSpokenSummary()
                            scope.launch { MyraaVoiceRouter.speakSmart(context, txt, wait = false) }
                        }
                    }
            )
            Spacer(Modifier.width(9.dp))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.goldFillBrush())
                    .border(1.dp, palette.goldRim.copy(alpha = 0.65f), RoundedCornerShape(50))
                    .clickable { onOpenMyraa() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text("MYRAA", color = palette.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (snap.totalSteps > 0 && snap.progressPercent != null) {
            GlowProgressBar(progress = (snap.progressPercent ?: 0) / 100f, height = 5.dp)
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (snap.waitingTimerLabel != null) {
                    Text(
                        text = "Wait / Timer: ${snap.waitingTimerLabel}",
                        color = palette.cyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (snap.latestAgentNote.isNotBlank()) {
                    Text(
                        text = "Latest: ${snap.latestAgentNote}",
                        color = palette.text.copy(alpha = 0.88f),
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (snap.changedFiles.isNotEmpty()) {
                    Text("Main Files Changing / Changed:", color = palette.cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        snap.changedFiles.take(10).forEach { f ->
                            val chipColor = when (f.status) {
                                "editing" -> palette.green
                                "failed" -> BarRed
                                else -> palette.cyan
                            }
                            Text(
                                text = "${f.name} (${f.status})",
                                color = palette.text,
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
                        color = palette.text.copy(alpha = 0.8f),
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
                        color = if (autoAnnounce) palette.cyan else palette.muted,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { MyraaAgentMonitor.setAutoAnnounce(context, !autoAnnounce) }
                            .padding(vertical = 2.dp)
                    )
                    Text(
                        text = if (autoStopOthers) "Auto-Stop: ON" else "Auto-Stop: OFF",
                        color = if (autoStopOthers) palette.green else palette.muted,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background((if (autoStopOthers) palette.green else palette.muted).copy(alpha = 0.12f))
                            .border(0.8.dp, (if (autoStopOthers) palette.green else palette.muted).copy(alpha = 0.4f), RoundedCornerShape(50))
                            .clickable { MyraaAgentMonitor.setAutoStopOtherTasks(context, !autoStopOthers) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Text(
                        text = voiceBadge,
                        color = palette.gold,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.gold.copy(alpha = 0.14f))
                            .border(1.dp, palette.gold.copy(alpha = 0.4f), RoundedCornerShape(50))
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
}

/**
 * Slim standalone `Active: <Provider>` pill shown in chat when [MyraaChatLiveBar] is collapsed/hidden,
 * so the user can always see which AI provider is active without adding clutter.
 */
@Composable
fun MyraaActiveProviderStrip(
    onOpenSettingsHint: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val snap by MyraaAgentMonitor.snapshot.collectAsState()
    val liveBarVisible = (
        snap.running.isNotEmpty() ||
            snap.editingNow.isNotEmpty() ||
            snap.waitingTimerLabel != null ||
            snap.isBackgroundWaiting ||
            snap.errors.isNotEmpty() ||
            snap.attention.isNotEmpty() ||
            snap.lastCompletion != null
        ) && !snap.bannerDismissed
    if (liveBarVisible) return

    val activeLabel by ProviderToggleManager.activeProviderLabel.collectAsState()
    val toggles by ProviderToggleManager.toggleStates.collectAsState()
    val anyOn = ProviderToggleRules.filterEnabledChain(enabledMap = toggles).isNotEmpty()
    val palette = rememberGlowPalette()
    val accent = if (anyOn) palette.cyan else palette.red

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(accent.copy(alpha = 0.10f))
                .border(0.8.dp, accent.copy(alpha = 0.36f), RoundedCornerShape(50))
                .then(if (onOpenSettingsHint != null) Modifier.clickable { onOpenSettingsHint() } else Modifier)
                .padding(horizontal = 9.dp, vertical = 2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.5.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = activeLabel,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
