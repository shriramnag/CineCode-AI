package ai.antigem.myraa

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private val BoardBg = Color(0xFF0A101D)
private val TrackLaneBg = Color(0xFF060A13)
private val BoardCyan = Color(0xFF22D3EE)
private val BoardGold = Color(0xFFF5C451)
private val BoardGreen = Color(0xFF22C55E)
private val BoardPurple = Color(0xFFC084FC)
private val BoardBlue = Color(0xFF38BDF8)
private val BoardRed = Color(0xFFEF4444)

/**
 * CapCut/VN-style Multi-Track Live Visual Timeline & Agent Action Inspector for CineCode-AI.
 *
 * Displays live frame preview thumbnails, real-time editing step feed, and interactive timeline
 * blocks (Video Cuts, Voiceover Sync, BGM Ducking, AI Depth Mask, Kinetic Text) in pure Hindi.
 */
@Composable
fun MyraaVisualEditorBoard(
    modifier: Modifier = Modifier,
    onPlayRendered: ((String) -> Unit)? = null
) {
    val session by MyraaVisualTimelineTracker.session.collectAsState()
    val selectedBlockState = remember { mutableStateOf<MyraaVisualTimelineTracker.TimelineBlock?>(null) }

    val thumbBitmap = remember(session.livePreviewThumbPath, session.livePreviewVersion) {
        val path = session.livePreviewThumbPath
        if (path.isNotBlank() && File(path).exists()) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        } else null
    }

    if (session.blocks.isEmpty() && session.actions.isEmpty() && !session.active) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BoardBg)
                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("लाइव विज़ुअल एडिटिंग टाइमलाइन", color = BoardCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Text(
                "जब आप Draft, 1080p Final या Text FX चलाएँगे, तब यहाँ हर कट, ज़ूम, वॉइसओवर और टेक्स्ट एनिमेशन की लाइव टाइमलाइन और प्रीव्यू दिखेगा।",
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 10.5.sp
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BoardBg)
            .border(1.dp, if (session.active) BoardGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header: Topic Badge + Percentage
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Movie, contentDescription = null, tint = BoardGold, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = "टाइमलाइन: ${session.topic}",
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${(session.progress * 100f).roundToInt()}% · ${session.format}",
                color = if (session.active) BoardGold else BoardGreen,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (session.active || session.progress > 0f) {
            LinearProgressIndicator(
                progress = { session.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                color = if (session.active) BoardGold else BoardGreen
            )
        }

        // Live Video Frame Preview + Live Agent Action Log
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .height(112.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                    .clickable(enabled = session.outputMp4Path.isNotBlank() && onPlayRendered != null) {
                        if (session.outputMp4Path.isNotBlank()) onPlayRendered?.invoke(session.outputMp4Path)
                    },
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap,
                        contentDescription = "लाइव प्रीव्यू फ़्रेम",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                } else {
                    Text(
                        text = if (session.active) "फ़्रेम\nतैयार…" else "प्रीव्यू",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 10.sp
                    )
                }
                if (session.outputMp4Path.isNotBlank() && !session.active && onPlayRendered != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "चलाएँ", tint = BoardGreen, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = session.currentActionLabel.ifBlank { "एजेंट कार्यरत…" },
                    color = BoardCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                session.actions.takeLast(4).forEach { entry ->
                    val prefixColor = when (entry.iconTag) {
                        "DONE" -> BoardGreen
                        "ERROR" -> BoardRed
                        "MATTE", "TEXT" -> BoardGold
                        "AUDIO" -> BoardBlue
                        else -> Color.White.copy(alpha = 0.72f)
                    }
                    Text(
                        text = "[${entry.timeLabel}] ${entry.message}",
                        color = prefixColor,
                        fontSize = 9.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Multi-Track Timeline Lanes (Video Cuts, Audio/Voiceover, BGM, AI Cutout, Text FX)
        val totalDur = max(1.0, session.totalDurationSec)
        val presentTracks = MyraaVisualTimelineTracker.TrackType.entries.filter { t ->
            session.blocks.any { it.track == t }
        }
        if (presentTracks.isNotEmpty()) {
            // Time Ruler Row
            val secStep = if (totalDur <= 12.0) 2 else if (totalDur <= 35.0) 5 else 10
            val pxPerSec = 26f
            val totalWidthDp = max(240f, (totalDur * pxPerSec).toFloat()).dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(TrackLaneBg)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Column(Modifier.width(totalWidthDp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        // Ruler ticks
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            var s = 0
                            while (s <= totalDur.roundToInt()) {
                                Text("${s}s", color = Color.White.copy(alpha = 0.42f), fontSize = 8.5.sp)
                                s += secStep
                            }
                        }

                        presentTracks.forEach { track ->
                            val trackColor = when (track) {
                                MyraaVisualTimelineTracker.TrackType.VIDEO_CUT -> BoardCyan
                                MyraaVisualTimelineTracker.TrackType.AUDIO_VOICE -> BoardGreen
                                MyraaVisualTimelineTracker.TrackType.BGM_DUCK -> BoardBlue
                                MyraaVisualTimelineTracker.TrackType.AI_MATTE -> BoardPurple
                                MyraaVisualTimelineTracker.TrackType.TEXT_LAYER -> BoardGold
                            }
                            val laneBlocks = session.blocks.filter { it.track == track }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(track.labelHi, color = trackColor.copy(alpha = 0.85f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    laneBlocks.forEach { blk ->
                                        val dur = max(0.6, blk.endSec - blk.startSec)
                                        val blkW = max(72f, (dur * pxPerSec).toFloat()).coerceAtMost(240f).dp
                                        val isActive = blk.status == MyraaVisualTimelineTracker.BlockStatus.ACTIVE
                                        val isDone = blk.status == MyraaVisualTimelineTracker.BlockStatus.DONE
                                        val isSelected = selectedBlockState.value?.id == blk.id
                                        Row(
                                            modifier = Modifier
                                                .width(blkW)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    when {
                                                        isActive -> trackColor.copy(alpha = 0.34f)
                                                        isDone -> trackColor.copy(alpha = 0.18f)
                                                        else -> Color.White.copy(alpha = 0.06f)
                                                    }
                                                )
                                                .border(
                                                    width = if (isActive || isSelected) 1.4.dp else 0.8.dp,
                                                    color = when {
                                                        isSelected -> Color.White
                                                        isActive -> BoardGold
                                                        isDone -> trackColor.copy(alpha = 0.6f)
                                                        else -> Color.White.copy(alpha = 0.15f)
                                                    },
                                                    shape = RoundedCornerShape(6.dp)
                                                )
                                                .clickable { selectedBlockState.value = blk }
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = blk.title,
                                                    color = Color.White,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = buildString {
                                                        append(String.format(Locale.US, "%.1f–%.1fs", blk.startSec, blk.endSec))
                                                        if (blk.badge.isNotBlank()) append(" · ${blk.badge}")
                                                    },
                                                    color = Color.White.copy(alpha = 0.65f),
                                                    fontSize = 8.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (isDone) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = BoardGreen, modifier = Modifier.size(11.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Inspector detail when user taps a timeline block
        val tapped = selectedBlockState.value
        if (tapped != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${tapped.track.labelHi} → ${tapped.title} (${String.format(Locale.US, "%.1f–%.1fs", tapped.startSec, tapped.endSec)}) ${if (tapped.detail.isNotBlank()) "• ${tapped.detail}" else ""}",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 10.sp
                )
            }
        }

        // Completed Topic Export Notice
        if (!session.active && session.outputMp4Path.isNotBlank()) {
            val fName = session.outputMp4Path.substringAfterLast('/')
            Text(
                text = "✓ तैयार फ़ाइल: $fName ${if (session.downloadsUri.isNotBlank()) "· Downloads/CineCode-AI में सेव" else ""}",
                color = BoardGreen,
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
