package ai.antigem.myraa

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Live Multi-Track Video Editing Visual State Tracker for CineCode-AI & MYRAA.
 *
 * Streams every Cut/Trim, Zoom, Speed, Voiceover Sync, BGM Ducking, AI Depth Mask frame,
 * Behind/Front Text block, and lightweight frame thumbnail preview (`320px` JPEG) to
 * [MyraaVisualEditorBoard] so the user visually watches the AI agent edit like a real video editor.
 */
object MyraaVisualTimelineTracker {

    enum class TrackType(val labelHi: String) {
        VIDEO_CUT("वीडियो व कट"),
        AUDIO_VOICE("आवाज़ / वॉइसओवर"),
        BGM_DUCK("संगीत (BGM)"),
        AI_MATTE("AI कटआउट"),
        TEXT_LAYER("टेक्स्ट एनिमेशन")
    }

    enum class BlockStatus {
        PENDING,
        ACTIVE,
        DONE,
        ERROR
    }

    data class TimelineBlock(
        val id: String,
        val track: TrackType,
        val title: String,
        val detail: String = "",
        val startSec: Double = 0.0,
        val endSec: Double = 5.0,
        val badge: String = "",
        val status: BlockStatus = BlockStatus.PENDING,
        val thumbPath: String = ""
    )

    data class TimelineActionEntry(
        val timeLabel: String,
        val iconTag: String, // CUT, ZOOM, AUDIO, TEXT, MATTE, SAVE, DONE, ERROR
        val message: String
    )

    data class TimelineSession(
        val active: Boolean = false,
        val topic: String = "",
        val format: String = "9:16",
        val totalDurationSec: Double = 0.0,
        val progress: Float = 0f,
        val currentActionLabel: String = "",
        val livePreviewThumbPath: String = "",
        val livePreviewVersion: Long = 0L,
        val outputMp4Path: String = "",
        val downloadsUri: String = "",
        val blocks: List<TimelineBlock> = emptyList(),
        val actions: List<TimelineActionEntry> = emptyList(),
        val updatedAtMs: Long = 0L
    )

    private val _session = MutableStateFlow(TimelineSession())
    val session: StateFlow<TimelineSession> = _session.asStateFlow()

    private fun nowTimeStr(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    fun startSession(
        topic: String,
        format: String,
        totalDurationSec: Double = 0.0,
        initialBlocks: List<TimelineBlock> = emptyList()
    ) {
        _session.value = TimelineSession(
            active = true,
            topic = topic.ifBlank { "CineCode-AI Video" },
            format = format,
            totalDurationSec = totalDurationSec.coerceAtLeast(1.0),
            progress = 0.05f,
            currentActionLabel = "प्रोजेक्ट शुरू: $topic ($format)",
            blocks = initialBlocks,
            actions = listOf(TimelineActionEntry(nowTimeStr(), "CUT", "विषय तय किया गया: \"$topic\"")),
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun setBlocks(blocks: List<TimelineBlock>, totalDurationSec: Double? = null) {
        val cur = _session.value
        _session.value = cur.copy(
            blocks = blocks,
            totalDurationSec = totalDurationSec?.coerceAtLeast(1.0) ?: cur.totalDurationSec,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun appendOrUpdateBlock(block: TimelineBlock) {
        val cur = _session.value
        val next = cur.blocks.toMutableList()
        val idx = next.indexOfFirst { it.id == block.id }
        if (idx >= 0) next[idx] = block else next.add(block)
        _session.value = cur.copy(blocks = next, updatedAtMs = System.currentTimeMillis())
    }

    fun updateBlockStatus(
        blockId: String,
        status: BlockStatus,
        detail: String? = null,
        thumbPath: String? = null
    ) {
        val cur = _session.value
        val next = cur.blocks.map { b ->
            if (b.id == blockId) {
                b.copy(
                    status = status,
                    detail = detail ?: b.detail,
                    thumbPath = thumbPath ?: b.thumbPath
                )
            } else b
        }
        _session.value = cur.copy(blocks = next, updatedAtMs = System.currentTimeMillis())
    }

    fun pushStep(
        progress: Float,
        currentActionLabel: String,
        iconTag: String,
        logMessage: String,
        thumbPath: String? = null
    ) {
        val cur = _session.value
        val logs = (cur.actions + TimelineActionEntry(nowTimeStr(), iconTag, logMessage)).takeLast(24)
        val hasThumb = !thumbPath.isNullOrBlank() && File(thumbPath).exists()
        _session.value = cur.copy(
            progress = progress.coerceIn(0f, 0.99f),
            currentActionLabel = currentActionLabel,
            livePreviewThumbPath = if (hasThumb) thumbPath!! else cur.livePreviewThumbPath,
            livePreviewVersion = if (hasThumb) cur.livePreviewVersion + 1L else cur.livePreviewVersion,
            actions = logs,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun updateLiveThumbOnly(thumbPath: String, caption: String? = null) {
        if (thumbPath.isBlank() || !File(thumbPath).exists()) return
        val cur = _session.value
        _session.value = cur.copy(
            livePreviewThumbPath = thumbPath,
            livePreviewVersion = cur.livePreviewVersion + 1L,
            currentActionLabel = caption ?: cur.currentActionLabel,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun finishSession(
        ok: Boolean,
        outputMp4Path: String = "",
        downloadsUri: String = "",
        summaryMessage: String,
        thumbPath: String? = null
    ) {
        val cur = _session.value
        val finalBlocks = cur.blocks.map { b ->
            if (ok && (b.status == BlockStatus.ACTIVE || b.status == BlockStatus.PENDING)) {
                b.copy(status = BlockStatus.DONE)
            } else if (!ok && b.status == BlockStatus.ACTIVE) {
                b.copy(status = BlockStatus.ERROR)
            } else b
        }
        val logs = (cur.actions + TimelineActionEntry(nowTimeStr(), if (ok) "DONE" else "ERROR", summaryMessage)).takeLast(24)
        val hasThumb = !thumbPath.isNullOrBlank() && File(thumbPath).exists()
        _session.value = cur.copy(
            active = false,
            progress = if (ok) 1f else cur.progress,
            currentActionLabel = summaryMessage,
            outputMp4Path = if (ok) outputMp4Path else cur.outputMp4Path,
            downloadsUri = if (ok) downloadsUri else cur.downloadsUri,
            livePreviewThumbPath = if (hasThumb) thumbPath!! else cur.livePreviewThumbPath,
            livePreviewVersion = if (hasThumb) cur.livePreviewVersion + 1L else cur.livePreviewVersion,
            blocks = finalBlocks,
            actions = logs,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Captures a compact `320px`-wide JPEG frame thumbnail (`< 30 KB`) at [atSec] for live visual UI
     * without allocating large bitmaps on 4GB RAM devices.
     */
    suspend fun captureFrameThumbnail(
        mediaPath: String,
        atSec: Double,
        outFile: File,
        runShell: suspend (String, String?) -> Pair<Int, String>
    ): String? {
        if (mediaPath.isBlank() || !File(mediaPath).exists()) return null
        outFile.parentFile?.mkdirs()
        val ss = String.format(Locale.US, "%.2f", atSec.coerceAtLeast(0.0))
        val cmd = "ffmpeg -y -hide_banner -loglevel error -ss $ss -i ${q(mediaPath)} -frames:v 1 -vf \"scale=320:-2\" -q:v 6 ${q(outFile.absolutePath)}"
        val (code, _) = runShell(cmd, outFile.parentFile?.absolutePath)
        return if (code == 0 && outFile.exists() && outFile.length() > 512L) outFile.absolutePath else null
    }

    private fun q(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"
}
