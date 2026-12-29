package ai.antigem.myraa

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * Full-screen lightweight 11+1 AI Team Dashboard ("Team Control Room").
 * Features:
 * - 11 content members (`11,25,000` `CineCoins`) + reserved Slot #12 (`raksha-sentinel`)
 * - 6 YouTube channels board (`SRNDocs`, `Maha Pauranik`, `PAISA WALA`, `Shriram Nag`, `YT CREATOR LABIN`, `AIRA TV`)
 * - Sunday 8:00 PM weekly meeting & 1st-of-month `CineCoins` payday schedule
 * - Live `🛡️ Security: Active` pill opening Raksha Sentinel integrity report
 * - Zero background daemons — countdown ticks ONLY while this dialog is open on screen.
 */
@Composable
fun TeamControlRoomDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = rememberGlowPalette()
    val snap by TeamControlRoomStore.snapshot.collectAsState()
    val securityReport by RakshaSecurityGuard.report.collectAsState()

    LaunchedEffect(Unit) {
        TeamControlRoomStore.init(context)
        RakshaSecurityGuard.verifyAppIntegrity(context)
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    var selectedChainId by remember { mutableStateOf("you") }
    var selectedChannelName by remember { mutableStateOf(TeamControlRoomRules.MANAGED_CHANNELS.first().name) }
    var showAllMembers by remember { mutableStateOf(false) }
    var expandedMemberId by remember { mutableStateOf<String?>(null) }
    var chatDraft by remember { mutableStateOf("") }
    var activeTodoIdx by remember { mutableIntStateOf(0) }
    var showAddTask by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var newTaskTitle by remember { mutableStateOf("") }
    var newTaskAssignee by remember { mutableStateOf("arjun") }
    var selectedChatAgentId by remember { mutableStateOf("auto") }
    var isTeamAiBusy by remember { mutableStateOf(false) }
    val aiScope = rememberCoroutineScope()
    val providerToggles by ProviderToggleManager.toggleStates.collectAsState()
    val teamAiBadge = remember(context, providerToggles) {
        TeamAgentBrain.activeProviderBadge(context)
    }

    val memberById = remember(snap.members) { snap.members.associateBy { it.id } }
    val arjun = memberById["arjun"] ?: snap.members.first()
    val pendingTodos = remember(snap.todos) { snap.todos.filter { it.status == "PENDING" } }
    val activeTodo = pendingTodos.getOrNull(activeTodoIdx.coerceIn(0, (pendingTodos.size - 1).coerceAtLeast(0)))
        ?: snap.todos.firstOrNull()
    val selectedChannel = remember(selectedChannelName) {
        TeamControlRoomRules.MANAGED_CHANNELS.firstOrNull { it.name == selectedChannelName }
            ?: TeamControlRoomRules.MANAGED_CHANNELS.first()
    }
    val nextMeetingLabel = remember(nowMs / 60_000L) {
        TeamControlRoomRules.formatDaysHours(TeamControlRoomRules.nextSundayMeetingMs(nowMs) - nowMs)
    }
    val nextPaydayLabel = remember(nowMs / 60_000L) {
        TeamControlRoomRules.formatDaysHours(TeamControlRoomRules.nextPaydayMs(nowMs) - nowMs)
    }
    val securityColor = when (securityReport.overallState) {
        "ALERT" -> palette.red
        "WARNING" -> palette.gold
        else -> palette.green
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.text
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CineCode-AI · Team Control Room",
                            color = palette.text,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Owner: ${snap.ownerName} · ${snap.currencyName}",
                            color = palette.muted,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    GlowActivePill(
                        label = if (snap.isTrialActive) "Trial ${snap.trialDayNumber}/${snap.trialDays}" else "11+1",
                        active = true
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Chain Strip header + `🛡️ Security: Active` Pill (Slot #12: raksha-sentinel)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chain Strip (11-AI टीम)",
                            color = palette.muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = securityColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, securityColor.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { showSecurityDialog = true }
                        ) {
                            Text(
                                text = "🛡️ ${securityReport.badgeLabel}",
                                color = securityColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TeamControlRoomRules.CHAIN_STRIP_IDS.forEachIndexed { idx, cid ->
                            val isYou = cid == "you"
                            val member = memberById[cid]
                            val label = if (isYou) "YOU" else (member?.name ?: cid.replaceFirstChar { it.uppercase() })
                            val selected = selectedChainId == cid
                            val nodeBorder = when {
                                isYou -> BorderStroke(1.3.dp, palette.cyan)
                                selected -> BorderStroke(1.2.dp, palette.gold)
                                else -> BorderStroke(1.dp, palette.border.copy(alpha = 0.85f))
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = when {
                                    isYou -> palette.cyan.copy(alpha = 0.16f)
                                    selected -> palette.gold.copy(alpha = 0.18f)
                                    else -> palette.pillBg
                                },
                                border = nodeBorder,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { selectedChainId = cid }
                            ) {
                                Text(
                                    text = label,
                                    color = when {
                                        isYou -> palette.cyan
                                        selected -> palette.gold
                                        else -> palette.text
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = if (isYou || selected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            if (idx < TeamControlRoomRules.CHAIN_STRIP_IDS.lastIndex) {
                                Text(
                                    text = " → ",
                                    color = palette.gold.copy(alpha = 0.8f),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    val selectedNodeNote = if (selectedChainId == "you") {
                        "YOU · ${snap.ownerName} — आपकी मंज़ूरी के बिना कोई वीडियो पोस्ट या बाहरी एक्शन नहीं होगा।"
                    } else {
                        val m = memberById[selectedChainId]
                        if (m != null) "${m.avatarEmoji} ${m.name} (${m.role}): ${m.chainRule}" else ""
                    }
                    if (selectedNodeNote.isNotBlank()) {
                        Text(
                            text = selectedNodeNote,
                            color = palette.muted,
                            fontSize = 10.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    // 2. Arjun (Manager) Target Card + Weekly Meeting & Pay-Day pills
                    GlowCapsuleBox(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        active = true,
                        animateSweep = true,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(palette.gold.copy(alpha = 0.16f))
                                        .border(1.3.dp, palette.gold, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(arjun.avatarEmoji, fontSize = 22.sp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Arjun (Manager)",
                                        color = palette.text,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (snap.isTrialActive) {
                                            "ट्रायल दिन ${snap.trialDayNumber}/${snap.trialDays} — हिसाब चालू, कटौती बंद"
                                        } else {
                                            "असली कटौती सक्रिय — चेन रुकी तो पहले अर्जुन पर कट"
                                        },
                                        color = if (snap.isTrialActive) palette.cyan else palette.gold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Target: ${snap.monthlyLongDone}/${snap.monthlyLongTarget} Long · ${snap.monthlyShortDone}/${snap.monthlyShortTarget} Shorts · ${snap.monthlyLiveDone}/${snap.monthlyLiveTarget} Live",
                                    color = palette.text.copy(alpha = 0.9f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${snap.overallProgressPercent}% Done",
                                    color = palette.green,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            GlowProgressBar(progress = snap.overallProgressPercent / 100f, height = 6.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = palette.pillBg,
                                    border = BorderStroke(1.dp, palette.gold.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "📅 रविवार 8 PM ($nextMeetingLabel)",
                                        color = palette.gold,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = palette.pillBg,
                                    border = BorderStroke(1.dp, palette.cyan.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "🪙 1 तारीख़ पे-डे ($nextPaydayLabel)",
                                        color = palette.cyan,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.pillBg,
                                border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
                            ) {
                                Text(
                                    text = "🎯 Next: ${activeTodo?.title ?: "आज का टास्क जोड़ें"}",
                                    color = palette.text,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // 3. 6 Managed YouTube Channels Board
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📺 6 YouTube चैनल बोर्ड",
                            color = palette.text,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val lead = memberById[selectedChannel.leadId]
                        Text(
                            text = "${selectedChannel.niche} · लीड: ${lead?.name ?: selectedChannel.leadId}",
                            color = palette.cyan,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        TeamControlRoomRules.MANAGED_CHANNELS.forEach { ch ->
                            GlowPillButton(
                                text = ch.name,
                                selected = ch.name == selectedChannelName,
                                onClick = { selectedChannelName = ch.name },
                                height = 30.dp
                            )
                        }
                    }

                    // 4. Salary Board (`CineCoins`)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "💰 Salary Board (${snap.currencyName})",
                            color = palette.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = palette.pillBg,
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Text(
                                text = "Budget: ${TeamControlRoomRules.formatIndianNumber(snap.totalBudget)}",
                                color = palette.gold,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }

                    val shownMembers = if (showAllMembers) snap.members else snap.members.take(5)
                    shownMembers.forEach { m ->
                        val isExpanded = expandedMemberId == m.id
                        val hasCut = !m.isReservedSlot && m.deductedAmount > 0L
                        GlowCapsuleBox(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 20.dp,
                            active = hasCut || m.isAtRisk || m.isReservedSlot,
                            animateSweep = false,
                            onClick = {
                                if (m.isReservedSlot) showSecurityDialog = true
                                else expandedMemberId = if (isExpanded) null else m.id
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(m.accentHex).copy(alpha = 0.16f))
                                            .border(1.dp, Color(m.accentHex).copy(alpha = 0.6f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(m.avatarEmoji, fontSize = 16.sp)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${m.name} · ${m.role}",
                                            color = palette.text,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = m.monthlyTarget,
                                            color = palette.muted,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (m.isReservedSlot) "Slot #12" else TeamControlRoomRules.formatIndianNumber(m.currentSalary),
                                        color = when {
                                            m.isReservedSlot -> palette.cyan
                                            m.isAtRisk -> palette.red
                                            else -> palette.gold
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    val pillColor = when {
                                        m.isReservedSlot -> securityColor
                                        hasCut -> palette.red
                                        m.status == "Paid" -> palette.green
                                        m.status == "Trial" -> palette.cyan
                                        else -> palette.muted
                                    }
                                    val pillLabel = when {
                                        m.isReservedSlot -> securityReport.overallState
                                        hasCut -> "-${TeamControlRoomRules.formatIndianNumber(m.deductedAmount)}"
                                        m.status == "Paid" -> "Paid ✓"
                                        m.status == "Trial" -> "Trial"
                                        else -> m.status
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = pillColor.copy(alpha = 0.15f),
                                        border = BorderStroke(1.dp, pillColor.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = pillLabel,
                                            color = pillColor,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = if (hasCut) FontFamily.Monospace else FontFamily.Default,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                AnimatedVisibility(
                                    visible = isExpanded,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(top = 6.dp, start = 44.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(text = "चेन नियम: ${m.chainRule}", color = palette.cyan, fontSize = 10.5.sp)
                                        Text(text = "अपडेट: ${m.lastUpdate}", color = palette.muted, fontSize = 10.5.sp)
                                    }
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        GlowPillButton(
                            text = if (showAllMembers) "कम दिखाएँ (Top 5)" else "+ See All ${snap.members.size} (11 + Security)",
                            selected = showAllMembers,
                            onClick = { showAllMembers = !showAllMembers },
                            height = 34.dp
                        )
                    }

                    // 5. Team Group Chat Card (Single lightweight LIVE AI brain for all 12 specialists)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (teamAiBadge.startsWith("Live")) palette.green else palette.gold)
                            )
                            Text(
                                text = "Team Group Chat",
                                color = palette.text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = (if (teamAiBadge.startsWith("Live")) palette.cyan else palette.gold).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, (if (teamAiBadge.startsWith("Live")) palette.cyan else palette.gold).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = if (isTeamAiBusy) "🤖 सोच रहा है..." else "🤖 $teamAiBadge",
                                color = if (teamAiBadge.startsWith("Live")) palette.cyan else palette.gold,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GlowPillButton(
                            text = "Auto",
                            selected = selectedChatAgentId == "auto",
                            onClick = { selectedChatAgentId = "auto" },
                            height = 28.dp
                        )
                        snap.members.forEach { m ->
                            GlowPillButton(
                                text = "${m.avatarEmoji} ${m.name}",
                                selected = selectedChatAgentId == m.id,
                                onClick = { selectedChatAgentId = m.id },
                                height = 28.dp
                            )
                        }
                    }

                    GlowCapsuleBox(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp,
                        active = isTeamAiBusy,
                        animateSweep = isTeamAiBusy,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val recentChat = snap.chat.takeLast(8)
                            recentChat.forEach { msg ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (!msg.isUser) {
                                        Text(msg.senderEmoji, fontSize = 14.sp, modifier = Modifier.padding(end = 6.dp, top = 4.dp))
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (msg.isUser) palette.gold.copy(alpha = 0.16f) else palette.pillBg,
                                        border = if (msg.isUser) {
                                            BorderStroke(1.dp, palette.gold.copy(alpha = 0.55f))
                                        } else {
                                            BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
                                        }
                                    ) {
                                        Text(
                                            text = if (msg.isUser) msg.body else "${msg.senderName}: ${msg.body}",
                                            color = palette.text,
                                            fontSize = 11.5.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CinemaCapsuleInput(
                                    value = chatDraft,
                                    onValueChange = { chatDraft = it },
                                    placeholder = if (selectedChatAgentId == "auto") "टीम को काम दें (@kabir, @anaya...)" else "${memberById[selectedChatAgentId]?.name ?: "AI"} से पूछें...",
                                    accent = palette.gold,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (isTeamAiBusy) Modifier.background(palette.pillBg)
                                            else Modifier.background(palette.goldFillBrush())
                                        )
                                        .clickable(enabled = !isTeamAiBusy) {
                                            val text = chatDraft.trim()
                                            if (text.isNotEmpty()) {
                                                chatDraft = ""
                                                val chosen = selectedChatAgentId
                                                isTeamAiBusy = true
                                                aiScope.launch {
                                                    try {
                                                        TeamControlRoomStore.runLiveTeamMessage(
                                                            context = context,
                                                            text = text,
                                                            channelName = selectedChannelName,
                                                            explicitMemberId = chosen
                                                        )
                                                    } finally {
                                                        isTeamAiBusy = false
                                                    }
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send",
                                        tint = if (isTeamAiBusy) palette.muted else palette.onAccent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 6. Timer & To-Do Task Card (Live countdown while dialog is open)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "⏱️ Timer & To-Do Task (आज का लक्ष्य)",
                            color = palette.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        GlowPillButton(
                            text = "Task जोड़ें",
                            icon = Icons.Default.Add,
                            selected = false,
                            onClick = { showAddTask = true },
                            height = 30.dp
                        )
                    }

                    if (pendingTodos.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pendingTodos.forEachIndexed { idx, t ->
                                GlowPillButton(
                                    text = "${idx + 1}. ${t.assigneeName}",
                                    selected = idx == activeTodoIdx.coerceIn(0, pendingTodos.lastIndex),
                                    onClick = { activeTodoIdx = idx },
                                    height = 28.dp
                                )
                            }
                        }
                    }

                    GlowCapsuleBox(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        active = activeTodo != null && activeTodo.status == "PENDING",
                        animateSweep = activeTodo != null && activeTodo.status == "PENDING",
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        if (activeTodo == null) {
                            Text(
                                text = "सभी टास्क पूरे! नया टास्क जोड़ने के लिए ऊपर टैप करें।",
                                color = palette.green,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            val (clockLabel, isLate) = TeamControlRoomRules.formatCountdown(activeTodo.deadlineMs - nowMs)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (activeTodo.status == "PENDING") clockLabel else activeTodo.status,
                                    color = when {
                                        activeTodo.status == "DONE" -> palette.green
                                        activeTodo.status == "MISSED" || isLate -> palette.red
                                        else -> palette.gold
                                    },
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = "${activeTodo.title} · ${activeTodo.assigneeName}",
                                    color = palette.text,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (activeTodo.status == "PENDING") {
                                    GlowPillButton(
                                        text = if (isTeamAiBusy) "🤖 काम चल रहा है..." else "🚀 ${activeTodo.assigneeName} से AI काम करवाएँ",
                                        selected = false,
                                        onClick = {
                                            if (!isTeamAiBusy) {
                                                isTeamAiBusy = true
                                                aiScope.launch {
                                                    try {
                                                        TeamControlRoomStore.runTodoWithAi(
                                                            context = context,
                                                            todo = activeTodo,
                                                            channelName = selectedChannelName
                                                        )
                                                    } finally {
                                                        isTeamAiBusy = false
                                                    }
                                                }
                                            }
                                        },
                                        height = 34.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        GlowPillButton(
                                            text = "Ho gaya",
                                            icon = Icons.Default.Check,
                                            selected = true,
                                            onClick = {
                                                TeamControlRoomStore.resolveTodo(context, activeTodo.id, done = true)
                                                activeTodoIdx = 0
                                            },
                                            height = 40.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        GlowPillButton(
                                            text = "Nahi hua",
                                            icon = Icons.Default.Close,
                                            selected = false,
                                            onClick = {
                                                TeamControlRoomStore.resolveTodo(context, activeTodo.id, done = false)
                                                activeTodoIdx = 0
                                            },
                                            height = 40.dp,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                }
            }
        }
    }

    if (showSecurityDialog) {
        AlertDialog(
            onDismissRequest = { showSecurityDialog = false },
            containerColor = palette.card,
            title = {
                Text(
                    text = "🛡️ raksha-sentinel (स्लॉट #12)",
                    color = palette.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (securityReport.attributionOk && securityReport.crossLayerOk) {
                            "✅ निर्माता पहचान लॉक (SHA-256): सुरक्षित"
                        } else {
                            "⚠️ निर्माता पहचान जाँच में गड़बड़ी मिली!"
                        },
                        color = if (securityReport.attributionOk && securityReport.crossLayerOk) palette.green else palette.red,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (securityReport.apkRepackDetected) {
                            "⚠️ APK सिग्नेचर बदला हुआ मिला (संभावित री-पैक)!"
                        } else {
                            "✅ APK सिग्नेचर फ़िंगरप्रिंट: ${securityReport.apkCertSha256Prefix}…"
                        },
                        color = if (securityReport.apkRepackDetected) palette.red else palette.cyan,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "प्लगइन जाँच: ${securityReport.lastPluginScanSummary}",
                        color = palette.text,
                        fontSize = 11.5.sp
                    )
                    if (securityReport.alerts.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("हाल के अलर्ट:", color = palette.gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            securityReport.alerts.take(4).forEach { a ->
                                Text("• $a", color = palette.red, fontSize = 10.5.sp)
                            }
                        }
                    }
                    Text(
                        text = RakshaSecurityGuard.CANONICAL_ATTRIBUTION_HI,
                        color = palette.muted,
                        fontSize = 10.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { RakshaSecurityGuard.verifyAppIntegrity(context) }) {
                    Text("अभी जाँचें", color = palette.gold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSecurityDialog = false }) {
                    Text("बंद करें", color = palette.muted)
                }
            }
        )
    }

    if (showAddTask) {
        AlertDialog(
            onDismissRequest = { showAddTask = false },
            containerColor = palette.card,
            title = { Text("नया टीम टास्क जोड़ें", color = palette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CinemaCapsuleInput(
                        value = newTaskTitle,
                        onValueChange = { newTaskTitle = it },
                        placeholder = "टास्क का नाम (जैसे: SRNDocs Hook)",
                        accent = palette.gold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        snap.contentMembers.forEach { m ->
                            GlowPillButton(
                                text = m.name,
                                selected = newTaskAssignee == m.id,
                                onClick = { newTaskAssignee = m.id },
                                height = 30.dp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newTaskTitle.isNotBlank()) {
                            TeamControlRoomStore.addTodo(context, newTaskTitle, newTaskAssignee, hoursAhead = 2)
                            newTaskTitle = ""
                            showAddTask = false
                        }
                    }
                ) {
                    Text("जोड़ें", color = palette.gold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddTask = false }) {
                    Text("रद्द करें", color = palette.muted)
                }
            }
        )
    }
}
