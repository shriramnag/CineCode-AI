package ai.antigem.myraa

import android.content.Context
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.jarvis.JarvisController
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.local.chroot.ChrootSetup
import ai.antigem.data.notes.NoteKind
import ai.antigem.data.notes.NotesRepository
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.ui.components.FullscreenVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Complete AI Video Editing & Preview backend for MYRAA inside CineCode-AI.
 *
 * Supports:
 * - YouTube Shorts Vertical `9:16` (`1080x1920`) AND Long-Form Landscape `16:9` (`1920x1080`),
 *   plus `1:1` square (`1080x1080`).
 * - Strictly clean visual frames (`clean_frames = true`, `burn_subtitles = false`).
 * - Shriram's cloned voice sample sync (`shriram_cloned_voice_sample.mp3`).
 * - Execution via `rea-video edit` when installed (Ubuntu chroot or Termux), or direct `ffmpeg`/`ffprobe`
 *   pipeline when standalone.
 * - Instant in-app video playback via [FullscreenVideo.play].
 */
object MyraaVideoTools {

    const val DEFAULT_CLONED_VOICE_SAMPLE =
        "/data/user/0/ai.antigem/files/home/projects/user_voice/shriram_cloned_voice_sample.mp3"

    enum class VideoAspectFormat(
        val id: String,
        val label: String,
        val width: Int,
        val height: Int,
        val draftWidth: Int,
        val draftHeight: Int
    ) {
        SHORTS_9_16("9:16", "Shorts 9:16", 1080, 1920, 480, 854),
        LONG_16_9("16:9", "Long Video 16:9", 1920, 1080, 854, 480),
        SQUARE_1_1("1:1", "Square 1:1", 1080, 1080, 540, 540);

        companion object {
            fun parse(raw: String?): VideoAspectFormat {
                val key = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return when (key) {
                    "16:9", "long", "landscape", "youtube", "16/9", "widescreen" -> LONG_16_9
                    "1:1", "square", "1/1" -> SQUARE_1_1
                    else -> SHORTS_9_16
                }
            }
        }
    }

    data class RenderProgress(
        val active: Boolean = false,
        val stage: String = "",
        val format: String = "9:16",
        val planPath: String = "",
        val outputPath: String = "",
        val message: String = "",
        val isError: Boolean = false,
        val updatedAt: Long = 0L
    )

    private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "mkv", "webm", "m4v")

    private val _renderState = MutableStateFlow(RenderProgress())
    val renderState: StateFlow<RenderProgress> = _renderState.asStateFlow()

    private fun appContext(): Context? =
        if (JarvisController.isAttached) JarvisController.app else null

    /**
     * Builds a clean FFmpeg filter graph without burning subtitles or watermarks.
     */
    fun buildDirectFfmpegFilter(
        format: VideoAspectFormat,
        cropMode: String = "auto",
        draft: Boolean = false,
        speed: Float = 1.0f,
        srcWidth: Int = 0,
        srcHeight: Int = 0
    ): String {
        val w = if (draft) format.draftWidth else format.width
        val h = if (draft) format.draftHeight else format.height
        val fps = if (draft) 24 else 30

        val normalizedCrop = cropMode.trim().lowercase(Locale.ROOT)
        val useBlurPad = when (normalizedCrop) {
            "blur_pad", "blur" -> true
            "crop" -> false
            else -> srcWidth > 0 && srcHeight > 0 && (srcHeight > srcWidth) != (h > w)
        }

        val ptsPart = if (kotlin.math.abs(speed - 1.0f) > 0.01f) {
            val pts = 1.0f / speed.coerceIn(0.25f, 4.0f)
            String.format(Locale.US, "setpts=%.4f*PTS,", pts)
        } else {
            ""
        }

        return if (useBlurPad) {
            "${ptsPart}split=2[_bg][_fg];" +
                "[_bg]scale=$w:$h:force_original_aspect_ratio=increase,crop=$w:$h,boxblur=20:5[_b];" +
                "[_fg]scale=$w:$h:force_original_aspect_ratio=decrease[_f];" +
                "[_b][_f]overlay=(W-w)/2:(H-h)/2,fps=$fps,format=yuv420p"
        } else {
            "${ptsPart}scale=$w:$h:force_original_aspect_ratio=increase,crop=$w:$h,fps=$fps,format=yuv420p"
        }
    }

    /**
     * Builds deterministic FFmpeg arguments for clean single-clip or voice-synced editing.
     */
    fun buildDirectFfmpegCommand(
        inputPath: String,
        outputPath: String,
        format: VideoAspectFormat,
        draft: Boolean = false,
        cropMode: String = "auto",
        trimStart: Double? = null,
        trimEnd: Double? = null,
        speed: Float = 1.0f,
        muteOriginal: Boolean = false,
        voiceoverPath: String? = null,
        bgmPath: String? = null,
        bgmVolume: Double = 0.18,
        srcWidth: Int = 0,
        srcHeight: Int = 0,
        metadataTitle: String? = null
    ): List<String> {
        val args = mutableListOf("ffmpeg", "-y", "-hide_banner", "-loglevel", "error")
        val safeStart = trimStart?.takeIf { it > 0.0 }
        if (safeStart != null) {
            args += listOf("-ss", String.format(Locale.US, "%.3f", safeStart))
        }
        args += listOf("-i", inputPath)
        if (trimEnd != null && trimEnd > (safeStart ?: 0.0)) {
            val dur = (trimEnd - (safeStart ?: 0.0)).coerceAtLeast(0.1)
            args += listOf("-t", String.format(Locale.US, "%.3f", dur))
        }

        val hasVo = !voiceoverPath.isNullOrBlank()
        val hasBgm = !bgmPath.isNullOrBlank()
        if (hasVo) args += listOf("-i", voiceoverPath!!)
        if (hasBgm) args += listOf("-i", bgmPath!!)

        val vf = buildDirectFfmpegFilter(format, cropMode, draft, speed, srcWidth, srcHeight)
        val filterParts = mutableListOf("[0:v]$vf[vout]")

        val clampedSpeed = speed.coerceIn(0.5f, 2.0f)
        val tempo = if (kotlin.math.abs(clampedSpeed - 1.0f) > 0.01f) {
            String.format(Locale.US, "atempo=%.4f,", clampedSpeed)
        } else {
            ""
        }

        val speechLabel: String
        if (hasVo && muteOriginal) {
            filterParts += "[1:a]aresample=48000,aformat=channel_layouts=stereo[speech]"
            speechLabel = "[speech]"
        } else if (hasVo) {
            filterParts += "[0:a]${tempo}volume=0.22,aresample=48000,aformat=channel_layouts=stereo[aorig]"
            filterParts += "[1:a]aresample=48000,aformat=channel_layouts=stereo[avo]"
            filterParts += "[aorig][avo]amix=inputs=2:duration=longest:dropout_transition=2[speech]"
            speechLabel = "[speech]"
        } else if (muteOriginal) {
            filterParts += "[0:a]volume=0.0,aresample=48000,aformat=channel_layouts=stereo[speech]"
            speechLabel = "[speech]"
        } else {
            filterParts += "[0:a]${tempo}aresample=48000,aformat=channel_layouts=stereo[speech]"
            speechLabel = "[speech]"
        }

        if (hasBgm) {
            val bgmIdx = if (hasVo) 2 else 1
            filterParts += String.format(
                Locale.US,
                "[%d:a]aloop=loop=-1:size=2e+09,volume=%.2f,aresample=48000[bgm];" +
                    "[bgm]%ssidechaincompress=threshold=0.03:ratio=6:attack=40:release=250[bgmd];" +
                    "%s[bgmd]amix=inputs=2:duration=first:dropout_transition=2,loudnorm=I=-14:TP=-1.5:LRA=11[aout]",
                bgmIdx, bgmVolume.coerceIn(0.02, 0.8), speechLabel, speechLabel
            )
        } else {
            filterParts += "${speechLabel}loudnorm=I=-14:TP=-1.5:LRA=11[aout]"
        }

        args += listOf(
            "-filter_complex", filterParts.joinToString(";"),
            "-map", "[vout]", "-map", "[aout]",
            "-c:v", "libx264",
            "-preset", if (draft) "ultrafast" else "medium",
            "-crf", if (draft) "28" else "19",
            "-pix_fmt", "yuv420p",
            "-c:a", "aac",
            "-b:a", if (draft) "128k" else "192k",
            "-shortest",
            "-movflags", "+faststart"
        )
        if (!metadataTitle.isNullOrBlank()) {
            args += CineCodeTopicNaming.buildFfmpegMetadataArgs(metadataTitle)
        }
        args += outputPath
        return args
    }

    private fun shellQuote(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"

    private fun resolveVideoPath(rawPath: String?): String? {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isEmpty()) return _renderState.value.outputPath.takeIf { it.isNotBlank() }
        val ctx = appContext()
        val home = ctx?.let { LocalEnvironmentManager.getHomeDir(it).absolutePath }
        val ws = MyraaAgentMonitor.activeWorkspacePath()
        val expanded = when {
            trimmed.startsWith("file://") -> trimmed.removePrefix("file://")
            trimmed.startsWith("~/") && home != null -> "$home/${trimmed.removePrefix("~/")}"
            trimmed.startsWith("/") -> trimmed
            ws != null -> "$ws/$trimmed"
            home != null -> "$home/$trimmed"
            else -> trimmed
        }
        return runCatching { File(expanded).canonicalPath }.getOrDefault(expanded)
    }

    private suspend fun executeVideoShell(
        command: String,
        workingDir: String? = null,
        timeoutSeconds: Long = 300L
    ): Pair<Int, String> {
        val ctx = appContext()
        if (AuthPreferences.currentRemoteMode && !GlobalContext.runsOnPhone) {
            return -1 to "Remote mode active without local video access."
        }
        val chroot = ChrootSetup.install()
        if (chroot != null && ctx != null) {
            val wrapped = buildString {
                if (!workingDir.isNullOrBlank()) {
                    append("cd ").append(shellQuote(workingDir)).append(" 2>/dev/null || true; ")
                }
                append("export PATH=\"/usr/local/bin:/opt/antigem/bin:\$PATH\"; ")
                append(command)
            }
            val args = listOf(
                "exec", "--root", chroot.path,
                "--user", chroot.user,
                "--term", "dumb",
                "--cmd", ChrootManager.b64(wrapped)
            )
            val res = ChrootManager.runCtl(ctx, args, timeoutMs = timeoutSeconds * 1000L)
            val output = (res.out + listOfNotNull(res.err.takeIf { it.isNotBlank() })).joinToString("\n")
            return res.exitCode to output
        }

        val res = LocalEnvironmentManager.executeCommand(
            command = command,
            context = ctx,
            workingDir = workingDir,
            timeoutSeconds = timeoutSeconds
        )
        return res.exitCode to res.output
    }

    private fun defaultEditWorkDir(): File {
        val ctx = appContext()
        val ws = MyraaAgentMonitor.activeWorkspacePath()
        val base = when {
            ws != null -> File(ws, ".cinecode_video")
            ctx != null -> File(LocalEnvironmentManager.getHomeDir(ctx), "projects/video_edits")
            else -> File("/sdcard/Movies/CineCode")
        }
        base.mkdirs()
        return base
    }

    suspend fun listVideosJson(dir: String? = null, limit: Int = 20): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appContext()
        val roots = LinkedHashSet<File>()
        resolveVideoPath(dir)?.takeIf { dir?.isNotBlank() == true }?.let { roots.add(File(it)) }
        MyraaAgentMonitor.activeWorkspacePath()?.let { roots.add(File(it)) }
        ctx?.let { roots.add(File(LocalEnvironmentManager.getHomeDir(it), "projects")) }
        listOf("/sdcard/Movies", "/sdcard/DCIM/Camera", "/sdcard/Download").forEach { roots.add(File(it)) }

        val found = ArrayList<File>()
        val maxItems = limit.coerceIn(1, 50)
        for (root in roots) {
            if (!root.exists()) continue
            if (root.isFile && root.extension.lowercase(Locale.ROOT) in VIDEO_EXTENSIONS) {
                found.add(root)
                continue
            }
            root.walkTopDown().maxDepth(3).forEach { f ->
                if (f.isFile && f.extension.lowercase(Locale.ROOT) in VIDEO_EXTENSIONS &&
                    !f.path.contains("/.rea_cache/")
                ) {
                    found.add(f)
                }
            }
        }
        val distinctSorted = found.distinctBy { it.absolutePath }
            .sortedByDescending { it.lastModified() }
            .take(maxItems)

        val arr = JSONArray()
        for (f in distinctSorted) {
            arr.put(JSONObject().apply {
                put("name", f.name)
                put("path", f.absolutePath)
                put("sizeBytes", f.length())
                put("lastModified", f.lastModified())
            })
        }
        JSONObject().apply {
            put("ok", true)
            put("count", arr.length())
            put("latestRendered", _renderState.value.outputPath)
            put("videos", arr)
        }
    }

    suspend fun inspectVideoJson(videoPath: String): JSONObject = withContext(Dispatchers.IO) {
        val resolved = resolveVideoPath(videoPath)
            ?: return@withContext JSONObject().put("ok", false).put("error", "No video path supplied.")

        val cmd = "if command -v rea-video >/dev/null 2>&1; then " +
            "rea-video edit inspect ${shellQuote(resolved)}; " +
            "else ffprobe -v error -print_format json -show_format -show_streams ${shellQuote(resolved)}; fi"
        val (code, out) = executeVideoShell(cmd, timeoutSeconds = 30L)
        if (code != 0) {
            return@withContext JSONObject()
                .put("ok", false)
                .put("path", resolved)
                .put("error", out.ifBlank { "ffprobe / rea-video inspect failed (exit $code)." })
        }

        val parsed = runCatching { JSONObject(out.trim()) }.getOrNull()
        if (parsed != null && parsed.has("duration_s")) {
            return@withContext parsed.put("ok", true)
        }
        if (parsed != null) {
            val streams = parsed.optJSONArray("streams") ?: JSONArray()
            var width = 0
            var height = 0
            var vCodec = ""
            var hasAudio = false
            for (i in 0 until streams.length()) {
                val st = streams.optJSONObject(i) ?: continue
                when (st.optString("codec_type")) {
                    "video" -> if (width == 0) {
                        width = st.optInt("width", 0)
                        height = st.optInt("height", 0)
                        vCodec = st.optString("codec_name", "")
                    }
                    "audio" -> hasAudio = true
                }
            }
            val dur = parsed.optJSONObject("format")?.optString("duration")?.toDoubleOrNull() ?: 0.0
            val size = parsed.optJSONObject("format")?.optString("size")?.toLongOrNull() ?: 0L
            return@withContext JSONObject().apply {
                put("ok", true)
                put("path", resolved)
                put("width", width)
                put("height", height)
                put("duration_s", dur)
                put("video_codec", vCodec)
                put("has_audio", hasAudio)
                put("size_bytes", size)
            }
        }
        JSONObject().put("ok", false).put("path", resolved).put("error", out.take(500))
    }

    suspend fun buildVideoEditPlanJson(
        sources: List<String>,
        planPath: String? = null,
        format: String? = null,
        title: String? = null,
        goal: String? = null,
        trimSilence: Boolean = true,
        cropMode: String? = null,
        bgmPath: String? = null,
        action: String? = null,
        sceneIndex: Int? = null,
        trimStart: Double? = null,
        trimEnd: Double? = null,
        speed: Double? = null,
        zoom: Double? = null,
        muteOriginal: Boolean? = null,
        voiceoverPath: String? = null,
        appendSource: String? = null,
        order: List<Int>? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val workDir = defaultEditWorkDir()
        val targetPlan = planPath?.trim()?.takeIf { it.isNotBlank() }?.let(::resolveVideoPath)
            ?: File(workDir, "edit_plan.json").absolutePath
        val planFile = File(targetPlan)

        val fmtSpec = VideoAspectFormat.parse(format ?: MyraaAgentMonitor.videoFormatPref.value.id)
        val hasPlan = planFile.exists() && planFile.length() > 0 && sources.isEmpty()

        if (!hasPlan && sources.isNotEmpty()) {
            val resolvedSources = sources.mapNotNull(::resolveVideoPath)
            // Prefer `rea-video edit plan` when CLI is installed for silence-detect multi-scene plans
            val reaCmd = buildString {
                append("if command -v rea-video >/dev/null 2>&1; then rea-video edit plan ")
                append(resolvedSources.joinToString(" ") { shellQuote(it) })
                append(" --format ").append(shellQuote(fmtSpec.id))
                if (!title.isNullOrBlank()) append(" --title ").append(shellQuote(title))
                if (!goal.isNullOrBlank()) append(" --goal ").append(shellQuote(goal))
                if (trimSilence) append(" --trim-silence")
                if (!cropMode.isNullOrBlank()) append(" --crop-mode ").append(shellQuote(cropMode))
                resolveVideoPath(bgmPath)?.takeIf { !bgmPath.isNullOrBlank() }?.let {
                    append(" --bgm ").append(shellQuote(it))
                }
                append(" --out-dir ").append(shellQuote(workDir.absolutePath))
                append(" -o ").append(shellQuote(targetPlan))
                append("; else echo '__NO_REA_VIDEO__'; fi")
            }
            val (code, out) = executeVideoShell(reaCmd, workDir.absolutePath, timeoutSeconds = 90L)
            if (code == 0 && !out.contains("__NO_REA_VIDEO__") && planFile.exists()) {
                _renderState.value = _renderState.value.copy(
                    format = fmtSpec.id,
                    planPath = targetPlan,
                    stage = "plan_ready",
                    message = "Edit plan created (${fmtSpec.label})"
                )
                return@withContext (runCatching { JSONObject(out.trim().lines().last()) }.getOrNull()
                    ?: JSONObject().put("ok", true))
                    .put("planPath", targetPlan)
                    .put("format", fmtSpec.id)
                    .put("cleanFrames", true)
            }

            // Direct Kotlin/FFprobe fallback plan builder (always works locally!)
            val scenesArr = JSONArray()
            resolvedSources.forEachIndexed { idx, src ->
                val meta = inspectVideoJson(src)
                val dur = meta.optDouble("duration_s", 5.0).coerceAtLeast(0.2)
                val sw = meta.optInt("width", 0)
                val sh = meta.optInt("height", 0)
                val crossOrient = sw > 0 && sh > 0 && (sh > sw) != (fmtSpec.height > fmtSpec.width)
                val chosenCrop = cropMode ?: if (crossOrient) "blur_pad" else "crop"
                scenesArr.put(JSONObject().apply {
                    put("id", String.format(Locale.US, "scene_%03d", idx + 1))
                    put("source", src)
                    put("trim_start", 0.0)
                    put("trim_end", dur)
                    put("source_duration_s", dur)
                    put("has_source_audio", meta.optBoolean("has_audio", true))
                    put("crop_mode", chosenCrop)
                    put("speed", speed ?: 1.0)
                    put("zoom", zoom ?: 1.0)
                    put("mute_original", muteOriginal ?: false)
                    put("volume", 1.0)
                    put("voiceover", resolveVideoPath(voiceoverPath)?.takeIf { !voiceoverPath.isNullOrBlank() }.orEmpty())
                    put("sync_to_voiceover", true)
                    put("transition", "cut")
                    put("transition_duration_s", 0.35)
                })
            }

            val planObj = JSONObject().apply {
                put("schema_version", 1)
                put("title", title?.ifBlank { "CineCode Video Edit" } ?: "CineCode Video Edit")
                put("goal", goal.orEmpty())
                put("format", fmtSpec.id)
                put("width", fmtSpec.width)
                put("height", fmtSpec.height)
                put("fps", 30)
                put("clean_frames", true)
                put("burn_subtitles", false)
                put("voiceover_profile", "Shriram original voice (KikiVoice.ai)")
                put("voiceover_sample_path", DEFAULT_CLONED_VOICE_SAMPLE)
                put("audio_ducking", true)
                put("loudness_lufs", -14)
                put("bgm", resolveVideoPath(bgmPath)?.takeIf { !bgmPath.isNullOrBlank() }.orEmpty())
                put("bgm_volume", 0.18)
                put("output_dir", workDir.absolutePath)
                put("scenes", scenesArr)
            }
            planFile.parentFile?.mkdirs()
            planFile.writeText(planObj.toString(2))
            _renderState.value = _renderState.value.copy(
                format = fmtSpec.id,
                planPath = targetPlan,
                stage = "plan_ready",
                message = "Plan ready (${fmtSpec.label}, ${scenesArr.length()} scenes)"
            )
            return@withContext JSONObject().apply {
                put("ok", true)
                put("planPath", targetPlan)
                put("format", fmtSpec.id)
                put("width", fmtSpec.width)
                put("height", fmtSpec.height)
                put("scenes", scenesArr.length())
                put("cleanFrames", true)
            }
        }

        if (!planFile.exists()) {
            return@withContext JSONObject().put("ok", false).put("error", "Provide video source path(s) to create an edit plan, or pass an existing planPath.")
        }

        // Update existing plan
        val plan = JSONObject(planFile.readText())
        if (!format.isNullOrBlank()) {
            val f = VideoAspectFormat.parse(format)
            plan.put("format", f.id)
            plan.put("width", f.width)
            plan.put("height", f.height)
        }
        if (!bgmPath.isNullOrBlank()) plan.put("bgm", resolveVideoPath(bgmPath).orEmpty())

        val scenes = plan.optJSONArray("scenes") ?: JSONArray().also { plan.put("scenes", it) }
        val act = (action ?: "update_scene").lowercase(Locale.ROOT)
        when (act) {
            "delete_scene" -> {
                val idx = (sceneIndex ?: 0) - 1
                if (idx in 0 until scenes.length()) {
                    val rebuilt = JSONArray()
                    for (i in 0 until scenes.length()) if (i != idx) rebuilt.put(scenes.getJSONObject(i))
                    plan.put("scenes", rebuilt)
                }
            }
            "reorder_scenes" -> {
                if (order != null && order.size == scenes.length()) {
                    val rebuilt = JSONArray()
                    order.forEach { oneBased ->
                        val i = oneBased - 1
                        if (i in 0 until scenes.length()) rebuilt.put(scenes.getJSONObject(i))
                    }
                    if (rebuilt.length() == scenes.length()) plan.put("scenes", rebuilt)
                }
            }
            "append_scene" -> {
                val src = resolveVideoPath(appendSource)?.takeIf { !appendSource.isNullOrBlank() }
                if (src != null) {
                    val meta = inspectVideoJson(src)
                    scenes.put(JSONObject().apply {
                        put("id", String.format(Locale.US, "scene_%03d", scenes.length() + 1))
                        put("source", src)
                        put("trim_start", trimStart ?: 0.0)
                        put("trim_end", trimEnd ?: meta.optDouble("duration_s", 5.0))
                        put("crop_mode", cropMode ?: "crop")
                        put("speed", speed ?: 1.0)
                        put("zoom", zoom ?: 1.0)
                        put("mute_original", muteOriginal ?: false)
                        put("voiceover", resolveVideoPath(voiceoverPath)?.takeIf { !voiceoverPath.isNullOrBlank() }.orEmpty())
                    })
                }
            }
            else -> {
                val idx = ((sceneIndex ?: 1) - 1).coerceIn(0, (scenes.length() - 1).coerceAtLeast(0))
                if (idx in 0 until scenes.length()) {
                    val sc = scenes.getJSONObject(idx)
                    trimStart?.let { sc.put("trim_start", it) }
                    trimEnd?.let { sc.put("trim_end", it) }
                    speed?.let { sc.put("speed", it) }
                    zoom?.let { sc.put("zoom", it) }
                    cropMode?.let { sc.put("crop_mode", it) }
                    muteOriginal?.let { sc.put("mute_original", it) }
                    voiceoverPath?.takeIf { it.isNotBlank() }?.let {
                        sc.put("voiceover", resolveVideoPath(it).orEmpty())
                    }
                }
            }
        }
        planFile.writeText(plan.toString(2))
        val curFmt = plan.optString("format", "9:16")
        _renderState.value = _renderState.value.copy(
            format = curFmt,
            planPath = targetPlan,
            stage = "plan_updated",
            message = "Updated edit plan ($curFmt)"
        )
        JSONObject().apply {
            put("ok", true)
            put("planPath", targetPlan)
            put("format", curFmt)
            put("scenes", plan.optJSONArray("scenes")?.length() ?: 0)
            put("cleanFrames", plan.optBoolean("clean_frames", true))
        }
    }

    suspend fun renderVideoJson(
        planPath: String? = null,
        videoPath: String? = null,
        outputPath: String? = null,
        format: String? = null,
        draft: Boolean = false,
        topic: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val workDir = defaultEditWorkDir()
        var targetPlan = planPath?.trim()?.takeIf { it.isNotBlank() }?.let(::resolveVideoPath)
            ?: _renderState.value.planPath.takeIf { it.isNotBlank() }
            ?: File(workDir, "edit_plan.json").absolutePath

        if ((!File(targetPlan).exists() || File(targetPlan).length() == 0L) && !videoPath.isNullOrBlank()) {
            val built = buildVideoEditPlanJson(
                sources = listOf(videoPath),
                planPath = targetPlan,
                format = format,
                title = topic?.trim()?.takeIf { it.isNotEmpty() },
                trimSilence = false
            )
            if (!built.optBoolean("ok")) return@withContext built
            targetPlan = built.optString("planPath", targetPlan)
        }

        val planFile = File(targetPlan)
        if (!planFile.exists()) {
            return@withContext JSONObject().put("ok", false).put("error", "No edit_plan.json or video source found. Call cinecodeBuildVideoEditPlan first.")
        }

        val plan = JSONObject(planFile.readText())
        val fmtSpec = VideoAspectFormat.parse(format ?: plan.optString("format", MyraaAgentMonitor.videoFormatPref.value.id))
        if (!format.isNullOrBlank()) {
            plan.put("format", fmtSpec.id)
            plan.put("width", fmtSpec.width)
            plan.put("height", fmtSpec.height)
            planFile.writeText(plan.toString(2))
        }

        val firstSrc = plan.optJSONArray("scenes")?.optJSONObject(0)?.optString("source").takeUnless { it.isNullOrBlank() } ?: videoPath
        val resolvedTopic = CineCodeTopicNaming.resolveTopicTitle(
            explicitTopic = topic,
            planTitle = plan.optString("title", ""),
            scriptHint = plan.optString("goal", ""),
            sourcePath = firstSrc
        )
        val topicDir = CineCodeTopicNaming.topicWorkDir(workDir, resolvedTopic)
        val tsTag = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(java.util.Date())
        val outFile = outputPath?.trim()?.takeIf { it.isNotBlank() }?.let(::resolveVideoPath)?.let(::File)
            ?: File(topicDir, CineCodeTopicNaming.buildTopicVideoFileName(resolvedTopic, draft = draft, kinetic = false, timestampTag = tsTag))
        outFile.parentFile?.mkdirs()

        _renderState.value = RenderProgress(
            active = true,
            stage = if (draft) "rendering_draft" else "rendering_final",
            format = fmtSpec.id,
            planPath = targetPlan,
            outputPath = outFile.absolutePath,
            message = "Rendering \"$resolvedTopic\" (${fmtSpec.label})...",
            updatedAt = System.currentTimeMillis()
        )

        val scenes = plan.optJSONArray("scenes") ?: JSONArray()
        val bgmPath = plan.optString("bgm", "").takeIf { it.isNotBlank() && File(it).exists() }
        val bgmVol = plan.optDouble("bgm_volume", 0.18)

        // Build live multi-track timeline blocks before rendering
        val timelineBlocks = ArrayList<MyraaVisualTimelineTracker.TimelineBlock>()
        var cursorSec = 0.0
        val sourceList = ArrayList<String>()
        var primaryVoiceover: String? = null
        for (i in 0 until scenes.length()) {
            val sc = scenes.optJSONObject(i) ?: continue
            val src = sc.optString("source")
            if (src.isNotBlank()) sourceList.add(src)
            val s0 = sc.optDouble("trim_start", 0.0)
            val s1 = sc.optDouble("trim_end", sc.optDouble("source_duration_s", 5.0)).coerceAtLeast(s0 + 0.5)
            val dur = (s1 - s0).coerceAtLeast(0.5)
            val spd = sc.optDouble("speed", 1.0)
            val zm = sc.optDouble("zoom", 1.0)
            val badgeParts = mutableListOf<String>()
            if (s0 > 0.05) badgeParts += "Cut"
            if (kotlin.math.abs(spd - 1.0) > 0.02) badgeParts += "${String.format(Locale.US, "%.2f", spd)}x"
            if (zm > 1.01) badgeParts += "Zoom"
            val clipLabel = src.substringAfterLast('/').ifBlank { "सीन ${i + 1}" }
            timelineBlocks += MyraaVisualTimelineTracker.TimelineBlock(
                id = "vid_${i + 1}",
                track = MyraaVisualTimelineTracker.TrackType.VIDEO_CUT,
                title = clipLabel,
                detail = "ट्रिम ${String.format(Locale.US, "%.1f–%.1fs", s0, s1)} · ${sc.optString("crop_mode", "auto")}",
                startSec = cursorSec,
                endSec = cursorSec + dur,
                badge = badgeParts.joinToString("·").ifBlank { fmtSpec.id },
                status = MyraaVisualTimelineTracker.BlockStatus.PENDING
            )
            val vo = sc.optString("voiceover", "").takeIf { it.isNotBlank() && File(it).exists() }
            if (vo != null) {
                if (primaryVoiceover == null) primaryVoiceover = vo
                timelineBlocks += MyraaVisualTimelineTracker.TimelineBlock(
                    id = "vo_${i + 1}",
                    track = MyraaVisualTimelineTracker.TrackType.AUDIO_VOICE,
                    title = vo.substringAfterLast('/'),
                    detail = "वॉइसओवर सिंक + -14 LUFS",
                    startSec = cursorSec,
                    endSec = cursorSec + dur,
                    badge = "वॉइस",
                    status = MyraaVisualTimelineTracker.BlockStatus.PENDING
                )
            }
            cursorSec += dur
        }
        val totalTimelineDur = cursorSec.coerceAtLeast(1.0)
        if (bgmPath != null) {
            timelineBlocks += MyraaVisualTimelineTracker.TimelineBlock(
                id = "bgm_1",
                track = MyraaVisualTimelineTracker.TrackType.BGM_DUCK,
                title = bgmPath.substringAfterLast('/'),
                detail = "ऑटो डकिंग (${(bgmVol * 100).toInt()}%)",
                startSec = 0.0,
                endSec = totalTimelineDur,
                badge = "BGM",
                status = MyraaVisualTimelineTracker.BlockStatus.PENDING
            )
        }
        MyraaVisualTimelineTracker.startSession(resolvedTopic, fmtSpec.id, totalTimelineDur, timelineBlocks)
        MyraaVisualTimelineTracker.pushStep(0.12f, "विषय \"$resolvedTopic\" की टाइमलाइन तैयार (${scenes.length()} सीन)", "CUT", "टाइमलाइन व कट योजना तैयार (${scenes.length()} सीन)")

        // Try `rea-video edit render` first (supports multi-scene caching & -14 LUFS loudnorm)
        val reaCmd = "if command -v rea-video >/dev/null 2>&1; then " +
            "rea-video edit render ${shellQuote(targetPlan)} ${if (draft) "--draft " else ""}-o ${shellQuote(outFile.absolutePath)}; " +
            "else echo '__NO_REA_VIDEO__'; fi"
        val (reaCode, reaOut) = executeVideoShell(reaCmd, workDir.absolutePath, timeoutSeconds = 600L)
        if (reaCode == 0 && !reaOut.contains("__NO_REA_VIDEO__") && outFile.exists() && outFile.length() > 0L) {
            val previewThumb = MyraaVisualTimelineTracker.captureFrameThumbnail(
                outFile.absolutePath, 0.5, File(topicDir, "live_final_thumb.jpg"),
                runShell = { cmd, cwd -> executeVideoShell(cmd, cwd, 60L) }
            )
            val dlUri = appContext()?.let {
                ai.antigem.ui.components.ImageDownloadHelper.saveVideoToDownloads(it, outFile.absolutePath, resolvedTopic)?.toString()
            }.orEmpty()
            CineCodeTopicNaming.writeProjectBundleManifest(
                projectDir = topicDir, topic = resolvedTopic, format = fmtSpec.id,
                outputMp4Path = outFile.absolutePath, downloadsUri = dlUri,
                sources = sourceList, voiceoverPath = primaryVoiceover, planPath = targetPlan
            )
            MyraaVisualTimelineTracker.finishSession(
                ok = true, outputMp4Path = outFile.absolutePath, downloadsUri = dlUri,
                summaryMessage = "तैयार: ${outFile.name}", thumbPath = previewThumb
            )
            return@withContext finishRenderSuccess(fmtSpec, targetPlan, outFile, draft, reaOut)
                .put("topic", resolvedTopic)
                .put("downloadsUri", dlUri)
        }

        // Direct FFmpeg multi-scene fallback so editing works standalone without Python venv
        if (scenes.length() == 0) {
            MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = "Edit plan में कोई सीन नहीं मिला।")
            return@withContext finishRenderFailure(fmtSpec, targetPlan, "Edit plan has no scenes.")
        }

        val cacheDir = File(topicDir, ".rea_cache").apply { mkdirs() }
        val segFiles = ArrayList<File>(scenes.length())

        for (i in 0 until scenes.length()) {
            val sc = scenes.getJSONObject(i)
            val src = sc.optString("source")
            if (src.isBlank() || !File(src).exists()) {
                MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = "फ़ाइल नहीं मिली: $src")
                return@withContext finishRenderFailure(fmtSpec, targetPlan, "Missing source file: $src")
            }
            val meta = inspectVideoJson(src)
            val sw = meta.optInt("width", 0)
            val sh = meta.optInt("height", 0)
            val segOut = if (scenes.length() == 1) outFile else File(cacheDir, "seg_${i + 1}.mp4")

            val stepProgress = 0.20f + 0.60f * (i.toFloat() / scenes.length().coerceAtLeast(1))
            MyraaVisualTimelineTracker.updateBlockStatus("vid_${i + 1}", MyraaVisualTimelineTracker.BlockStatus.ACTIVE)
            MyraaVisualTimelineTracker.updateBlockStatus("vo_${i + 1}", MyraaVisualTimelineTracker.BlockStatus.ACTIVE)
            val preThumb = MyraaVisualTimelineTracker.captureFrameThumbnail(
                src, sc.optDouble("trim_start", 0.0) + 0.25, File(cacheDir, "scene_${i + 1}_pre.jpg"),
                runShell = { cmd, cwd -> executeVideoShell(cmd, cwd, 60L) }
            )
            MyraaVisualTimelineTracker.pushStep(
                progress = stepProgress,
                currentActionLabel = "सीन ${i + 1}/${scenes.length()} (${src.substringAfterLast('/')}) रेंडर व कट लागू…",
                iconTag = "CUT",
                logMessage = "सीन ${i + 1}: ${sc.optString("crop_mode", "auto")} + ${String.format(Locale.US, "%.2f", sc.optDouble("speed", 1.0))}x",
                thumbPath = preThumb
            )

            val cmdList = buildDirectFfmpegCommand(
                inputPath = src,
                outputPath = segOut.absolutePath,
                format = fmtSpec,
                draft = draft,
                cropMode = sc.optString("crop_mode", "auto"),
                trimStart = if (sc.has("trim_start")) sc.optDouble("trim_start") else null,
                trimEnd = if (sc.has("trim_end")) sc.optDouble("trim_end") else null,
                speed = sc.optDouble("speed", 1.0).toFloat(),
                muteOriginal = sc.optBoolean("mute_original", false),
                voiceoverPath = sc.optString("voiceover", "").takeIf { it.isNotBlank() && File(it).exists() },
                bgmPath = if (scenes.length() == 1) bgmPath else null,
                bgmVolume = bgmVol,
                srcWidth = sw,
                srcHeight = sh,
                metadataTitle = if (scenes.length() == 1) resolvedTopic else null
            )
            val (code, errOut) = executeVideoShell(cmdList.joinToString(" ") { shellQuote(it) }, topicDir.absolutePath, timeoutSeconds = 600L)
            if (code != 0) {
                MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = "सीन ${i + 1} पर FFmpeg त्रुटि")
                return@withContext finishRenderFailure(fmtSpec, targetPlan, errOut.ifBlank { "ffmpeg failed on scene ${i + 1}" })
            }
            val doneThumb = MyraaVisualTimelineTracker.captureFrameThumbnail(
                segOut.absolutePath, 0.3, File(cacheDir, "scene_${i + 1}_done.jpg"),
                runShell = { cmd, cwd -> executeVideoShell(cmd, cwd, 60L) }
            )
            MyraaVisualTimelineTracker.updateBlockStatus("vid_${i + 1}", MyraaVisualTimelineTracker.BlockStatus.DONE, thumbPath = doneThumb)
            MyraaVisualTimelineTracker.updateBlockStatus("vo_${i + 1}", MyraaVisualTimelineTracker.BlockStatus.DONE)
            MyraaVisualTimelineTracker.updateLiveThumbOnly(doneThumb.orEmpty(), "सीन ${i + 1} तैयार")
            segFiles.add(segOut)
        }

        if (segFiles.size > 1) {
            MyraaVisualTimelineTracker.pushStep(0.85f, "सभी सीन जोड़े जा रहे हैं + MP4 टाइटल लिखा जा रहा है…", "AUDIO", "मल्टी-सीन मर्ज व मेटाडेटा सिंक")
            val concatFile = File(cacheDir, "concat_list.txt")
            concatFile.writeText(segFiles.joinToString("\n") { "file '${it.absolutePath.replace("'", "'\\''")}'" })
            val concatCmd = mutableListOf(
                "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
                "-f", "concat", "-safe", "0", "-i", concatFile.absolutePath,
                "-c", "copy", "-movflags", "+faststart"
            )
            concatCmd += CineCodeTopicNaming.buildFfmpegMetadataArgs(resolvedTopic)
            concatCmd += outFile.absolutePath
            val (cCode, cErr) = executeVideoShell(concatCmd.joinToString(" ") { shellQuote(it) }, topicDir.absolutePath, timeoutSeconds = 300L)
            if (cCode != 0) {
                MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = "सीन जोड़ने में त्रुटि")
                return@withContext finishRenderFailure(fmtSpec, targetPlan, cErr.ifBlank { "ffmpeg concat failed" })
            }
        }

        val finalThumb = MyraaVisualTimelineTracker.captureFrameThumbnail(
            outFile.absolutePath, 0.4, File(topicDir, "live_final_thumb.jpg"),
            runShell = { cmd, cwd -> executeVideoShell(cmd, cwd, 60L) }
        )
        val dlUri = appContext()?.let {
            ai.antigem.ui.components.ImageDownloadHelper.saveVideoToDownloads(it, outFile.absolutePath, resolvedTopic)?.toString()
        }.orEmpty()
        CineCodeTopicNaming.writeProjectBundleManifest(
            projectDir = topicDir,
            topic = resolvedTopic,
            format = fmtSpec.id,
            outputMp4Path = outFile.absolutePath,
            downloadsUri = dlUri,
            sources = sourceList,
            voiceoverPath = primaryVoiceover,
            planPath = targetPlan
        )
        MyraaVisualTimelineTracker.finishSession(
            ok = true,
            outputMp4Path = outFile.absolutePath,
            downloadsUri = dlUri,
            summaryMessage = "तैयार: ${outFile.name}",
            thumbPath = finalThumb
        )

        return@withContext finishRenderSuccess(fmtSpec, targetPlan, outFile, draft, "")
            .put("topic", resolvedTopic)
            .put("downloadsUri", dlUri)
    }

    private fun finishRenderSuccess(
        fmtSpec: VideoAspectFormat,
        planPath: String,
        outFile: File,
        draft: Boolean,
        cliJsonOut: String
    ): JSONObject {
        val label = if (draft) "Draft ready" else "Final video ready"
        _renderState.value = RenderProgress(
            active = false,
            stage = if (draft) "draft_ready" else "completed",
            format = fmtSpec.id,
            planPath = planPath,
            outputPath = outFile.absolutePath,
            message = "$label: ${outFile.name} (${fmtSpec.label})",
            isError = false,
            updatedAt = System.currentTimeMillis()
        )
        MyraaAgentMonitor.publishLiveEvent(
            kind = "completed",
            title = "${fmtSpec.label} Ready",
            spokenText = "Aapka ${fmtSpec.label} video render complete ho gaya hai: ${outFile.name}.",
            liveContextNote = "VIDEO RENDER COMPLETE: ${outFile.absolutePath} (${fmtSpec.width}x${fmtSpec.height}, clean frames without subtitles)."
        )
        val parsed = runCatching { JSONObject(cliJsonOut.trim().lines().last()) }.getOrNull()
        return (parsed ?: JSONObject()).apply {
            put("ok", true)
            put("output", outFile.absolutePath)
            put("format", fmtSpec.id)
            put("draft", draft)
            put("cleanFrames", true)
            put("sizeBytes", outFile.length())
        }
    }

    private fun finishRenderFailure(fmtSpec: VideoAspectFormat, planPath: String, error: String): JSONObject {
        val shortErr = error.trim().take(280)
        _renderState.value = RenderProgress(
            active = false,
            stage = "failed",
            format = fmtSpec.id,
            planPath = planPath,
            message = shortErr,
            isError = true,
            updatedAt = System.currentTimeMillis()
        )
        MyraaAgentMonitor.publishLiveEvent(
            kind = "failed",
            title = "Video Render Failed",
            spokenText = "Video render fail ho gaya: ${shortErr.take(90)}",
            liveContextNote = "VIDEO RENDER FAILED: $shortErr"
        )
        return JSONObject().put("ok", false).put("error", shortErr)
    }

    suspend fun previewVideoJson(path: String? = null, title: String? = null): JSONObject {
        val ctx = appContext()
            ?: return JSONObject().put("ok", false).put("error", "App UI context is not attached.")
        val target = resolveVideoPath(path)?.takeIf { it.isNotBlank() }
            ?: return JSONObject().put("ok", false).put("error", "No rendered video available to preview yet.")
        val f = File(target)
        if (!f.exists()) {
            return JSONObject().put("ok", false).put("error", "Video file not found: $target")
        }
        val activeTopic = title?.takeIf { it.isNotBlank() }
            ?: MyraaVisualTimelineTracker.session.value.takeIf { it.outputMp4Path == f.absolutePath }?.topic?.takeIf { it.isNotBlank() }
            ?: f.name
        withContext(Dispatchers.Main.immediate) {
            FullscreenVideo.play(ctx, f.absolutePath, activeTopic)
        }
        return JSONObject().apply {
            put("ok", true)
            put("playing", f.absolutePath)
            put("title", activeTopic)
        }
    }

    data class NarrationScene(
        val sceneNumber: Int,
        val section: String,
        val startSec: Double,
        val endSec: Double,
        val targetWords: Int,
        val guidance: String
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("sceneNumber", sceneNumber)
            put("section", section)
            put("startSec", startSec)
            put("endSec", endSec)
            put("targetWords", targetWords)
            put("guidance", guidance)
        }
    }

    data class NarrationBlueprint(
        val topic: String,
        val format: VideoAspectFormat,
        val durationSec: Int,
        val targetWordCount: Int,
        val cleanFrames: Boolean = true,
        val burnSubtitles: Boolean = false,
        val voiceProfile: String = "Shriram original voice (KikiVoice.ai)",
        val voiceSamplePath: String = DEFAULT_CLONED_VOICE_SAMPLE,
        val scenes: List<NarrationScene>
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("topic", topic)
            put("format", format.id)
            put("width", format.width)
            put("height", format.height)
            put("durationSec", durationSec)
            put("targetWordCount", targetWordCount)
            put("cleanFrames", cleanFrames)
            put("burnSubtitles", burnSubtitles)
            put("voiceProfile", voiceProfile)
            put("voiceSamplePath", voiceSamplePath)
            put("scenes", JSONArray().apply { scenes.forEach { put(it.toJson()) } })
        }
    }

    /**
     * Pure deterministic script blueprint builder tailored for Shriram's cloned voice
     * (natural Hindi cadence ~2.3 words/sec) across 9:16 Shorts and 16:9 Long Videos.
     */
    fun buildNarrationBlueprint(
        topic: String,
        durationSec: Int = 45,
        format: VideoAspectFormat = VideoAspectFormat.SHORTS_9_16
    ): NarrationBlueprint {
        val safeSec = durationSec.coerceIn(15, 1800)
        val totalWords = (safeSec * 2.3).toInt().coerceAtLeast(30)
        val isHorror = topic.lowercase(Locale.ROOT).let { t ->
            t.contains("horror") || t.contains("bhoot") || t.contains("darawni") ||
                t.contains("हॉरर") || t.contains("भूत") || t.contains("डरावनी") || t.contains("चुड़ैल")
        }
        val sections = if (isHorror && format != VideoAspectFormat.LONG_16_9) {
            listOf(
                Triple("0–3 सेकंड खौफ़नाक Hook", 0.16, "रात का नियम या रहस्यमय वस्तु दिखाकर सीधा डर जगाएँ।"),
                Triple("बढ़ता तनाव व अंधेरा मोड़", 0.44, "2D कमरा, फुसफुसाहट व आवाज़ सिंक के साथ घटना आगे बढ़ाएँ।"),
                Triple("ईविल-स्वैप शॉक व समापन", 0.40, "अचानक लाल फ्लैश / ट्विस्ट लाइन के साथ अगला भाग आमंत्रित करें।")
            )
        } else if (format == VideoAspectFormat.LONG_16_9) {
            listOf(
                Triple("Hook & मुख्य विषय", 0.08, "दर्शक का ध्यान खींचने वाली सीधी शुरुआत।"),
                Triple("परिचय व समस्या", 0.14, "विषय क्यों ज़रूरी है और मुख्य सवाल क्या है।"),
                Triple("अध्याय १: मुख्य विश्लेषण", 0.28, "उदाहरण के साथ गहराई से आसान हिंदी में समझाएँ।"),
                Triple("अध्याय २: प्रमाण व टिप्स", 0.30, "व्यावहारिक चरण और असली निष्कर्ष साझा करें।"),
                Triple("समापन व संदेश", 0.20, "मुख्य निष्कर्ष और अगली कार्रवाई के लिए आमंत्रण।")
            )
        } else {
            listOf(
                Triple("०–३ सेकंड Hook", 0.15, "तुरंत रुकने वाला प्रश्न या बड़ा तथ्य बोलें।"),
                Triple("मुख्य कहानी / रहस्य", 0.45, "साफ़, बिना रुके प्राकृतिक प्रवाह में समझाएँ।"),
                Triple("अंतिम मोड़ व निष्कर्ष", 0.40, "असरदार अंत ताकि दर्शक पूरा वीडियो देखें।")
            )
        }

        val slots = ArrayList<NarrationScene>(sections.size)
        var cursorSec = 0.0
        sections.forEachIndexed { idx, (label, weight, hint) ->
            val segSec = if (idx == sections.lastIndex) (safeSec - cursorSec).coerceAtLeast(1.0)
            else ((safeSec * weight) * 10.0).toInt() / 10.0
            val endSec = (cursorSec + segSec).coerceAtMost(safeSec.toDouble())
            slots.add(
                NarrationScene(
                    sceneNumber = idx + 1,
                    section = label,
                    startSec = cursorSec,
                    endSec = endSec,
                    targetWords = (totalWords * weight).toInt().coerceAtLeast(8),
                    guidance = hint
                )
            )
            cursorSec = endSec
        }

        return NarrationBlueprint(
            topic = topic.trim(),
            format = format,
            durationSec = safeSec,
            targetWordCount = totalWords,
            scenes = slots
        )
    }

    /**
     * Reverse-engineers a reference video via `rea-video decompose` / `summary` (or FFmpeg scene detection)
     * and turns its shot structure directly into an editable `edit_plan.json` for remake.
     */
    suspend fun reverseEngineerVideoJson(
        videoPath: String?,
        outDir: String? = null,
        format: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val resolved = resolveVideoPath(videoPath)
            ?: return@withContext JSONObject().put("ok", false).put("error", "Provide a video file path to reverse-engineer.")
        if (!File(resolved).exists()) {
            return@withContext JSONObject().put("ok", false).put("error", "Video not found: $resolved")
        }

        val workDir = outDir?.trim()?.takeIf { it.isNotBlank() }?.let(::resolveVideoPath)?.let(::File)
            ?: File(defaultEditWorkDir(), "ref_${File(resolved).nameWithoutExtension}")
        workDir.mkdirs()

        val fmtSpec = VideoAspectFormat.parse(format ?: MyraaAgentMonitor.videoFormatPref.value.id)
        val cmd = "if command -v rea-video >/dev/null 2>&1; then " +
            "rea-video decompose ${shellQuote(resolved)} -o ${shellQuote(workDir.absolutePath)} --lang en && " +
            "(rea-video summary ${shellQuote(File(workDir, "breakdown.json").absolutePath)} || true); " +
            "else echo '__NO_REA_VIDEO__'; fi"
        val (code, out) = executeVideoShell(cmd, workDir.absolutePath, timeoutSeconds = 240L)
        val breakdownFile = File(workDir, "breakdown.json")
        val planOut = File(workDir, "remake_edit_plan.json")

        val sceneTimes = ArrayList<Pair<Double, Double>>()
        var summaryText = ""

        if (code == 0 && !out.contains("__NO_REA_VIDEO__") && breakdownFile.exists()) {
            summaryText = out.take(1800)
            runCatching {
                val bd = JSONObject(breakdownFile.readText())
                val shots = bd.optJSONArray("shots")
                if (shots != null) {
                    for (i in 0 until shots.length()) {
                        val s = shots.optJSONObject(i) ?: continue
                        val st = s.optDouble("start_s", s.optDouble("start", 0.0))
                        val en = s.optDouble("end_s", s.optDouble("end", st + 3.0))
                        if (en > st + 0.2) sceneTimes.add(st to en)
                    }
                }
            }
        } else {
            // Standalone FFmpeg scene-cut detection fallback
            val meta = inspectVideoJson(resolved)
            val totalDur = meta.optDouble("duration_s", 10.0).coerceAtLeast(0.5)
            val sceneCmd = "ffmpeg -hide_banner -i ${shellQuote(resolved)} -filter:v \"select='gt(scene,0.3)',showinfo\" -f null - 2>&1 | grep pts_time | head -n 40"
            val (_, scOut) = executeVideoShell(sceneCmd, workDir.absolutePath, timeoutSeconds = 90L)
            val ptsRegex = Regex("""pts_time:([0-9]+(?:\.[0-9]+)?)""")
            val cuts = ptsRegex.findAll(scOut)
                .mapNotNull { it.groupValues[1].toDoubleOrNull() }
                .filter { it > 0.3 && it < totalDur - 0.3 }
                .distinct()
                .sorted()
                .toList()
            var prev = 0.0
            for (c in cuts) {
                if (c - prev >= 0.4) sceneTimes.add(prev to c)
                prev = c
            }
            if (totalDur - prev >= 0.4 || sceneTimes.isEmpty()) {
                sceneTimes.add(prev to totalDur)
            }
        }

        val scenesArr = JSONArray()
        val srcMeta = inspectVideoJson(resolved)
        val crossOrient = srcMeta.optInt("height", 0) > srcMeta.optInt("width", 0) != (fmtSpec.height > fmtSpec.width)
        sceneTimes.forEachIndexed { idx, (st, en) ->
            scenesArr.put(JSONObject().apply {
                put("id", String.format(Locale.US, "scene_%03d", idx + 1))
                put("source", resolved)
                put("trim_start", st)
                put("trim_end", en)
                put("source_duration_s", (en - st).coerceAtLeast(0.2))
                put("crop_mode", if (crossOrient) "blur_pad" else "crop")
                put("speed", 1.0)
                put("zoom", 1.0)
                put("mute_original", false)
                put("voiceover", "")
            })
        }

        val remakePlan = JSONObject().apply {
            put("schema_version", 1)
            put("title", "Remake · ${File(resolved).nameWithoutExtension}")
            put("format", fmtSpec.id)
            put("width", fmtSpec.width)
            put("height", fmtSpec.height)
            put("fps", 30)
            put("clean_frames", true)
            put("burn_subtitles", false)
            put("voiceover_profile", "Shriram original voice (KikiVoice.ai)")
            put("voiceover_sample_path", DEFAULT_CLONED_VOICE_SAMPLE)
            put("audio_ducking", true)
            put("loudness_lufs", -14)
            put("output_dir", workDir.absolutePath)
            put("scenes", scenesArr)
        }
        planOut.writeText(remakePlan.toString(2))
        _renderState.value = _renderState.value.copy(
            format = fmtSpec.id,
            planPath = planOut.absolutePath,
            stage = "remake_plan_ready",
            message = "Decomposed ${scenesArr.length()} shots -> ${fmtSpec.label} remake plan"
        )

        JSONObject().apply {
            put("ok", true)
            put("sourceVideo", resolved)
            put("format", fmtSpec.id)
            put("detectedShots", scenesArr.length())
            put("remakePlanPath", planOut.absolutePath)
            put("workDir", workDir.absolutePath)
            put("cleanFrames", true)
            if (summaryText.isNotBlank()) put("breakdownSummary", summaryText)
        }
    }

    suspend fun prepareVoiceoverScriptJson(
        topic: String,
        durationSec: Int = 45,
        format: String? = null,
        saveToNotes: Boolean = true
    ): JSONObject = withContext(Dispatchers.IO) {
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty()) {
            return@withContext JSONObject().put("ok", false).put("error", "Provide a video topic to prepare script.")
        }
        val fmtSpec = VideoAspectFormat.parse(format ?: MyraaAgentMonitor.videoFormatPref.value.id)
        val blueprint = buildNarrationBlueprint(cleanTopic, durationSec, fmtSpec)

        var noteId = ""
        if (saveToNotes) {
            appContext()?.let { ctx ->
                NotesRepository.init(ctx)
                val body = buildString {
                    appendLine("विषय: $cleanTopic (${fmtSpec.label}, ${blueprint.durationSec}s)")
                    appendLine("आवाज़: ${blueprint.voiceProfile}")
                    appendLine("नियम: क्लीन विज़ुअल फ्रेम (बिना ऑन-स्क्रीन सबटाइटल)")
                    appendLine()
                    blueprint.scenes.forEach { s ->
                        appendLine("सीन ${s.sceneNumber} (${s.startSec}s-${s.endSec}s | ~${s.targetWords} शब्द) [${s.section}]: ${s.guidance}")
                    }
                }.trim()
                val created = NotesRepository.create(
                    kind = NoteKind.NOTE,
                    title = "Video Script: ${cleanTopic.take(40)}",
                    text = body
                )
                noteId = created.id
            }
        }

        val jsonOut = blueprint.toJson().put("ok", true)
        if (noteId.isNotBlank()) jsonOut.put("savedNoteId", noteId)
        jsonOut
    }

    internal fun currentAppContext(): Context? = appContext()

    internal fun resolveInputVideoPath(rawPath: String?): String? = resolveVideoPath(rawPath)

    internal fun videoWorkDir(): File = defaultEditWorkDir()

    internal suspend fun runVideoShell(
        command: String,
        workingDir: String? = null,
        timeoutSeconds: Long = 300L
    ): Pair<Int, String> = executeVideoShell(command, workingDir, timeoutSeconds)

    internal fun updateKineticProgress(
        fmtSpec: VideoAspectFormat,
        message: String,
        stage: String = "rendering"
    ) {
        _renderState.value = RenderProgress(
            active = true,
            stage = stage,
            format = fmtSpec.id,
            planPath = "",
            outputPath = _renderState.value.outputPath,
            message = message,
            isError = false,
            updatedAt = System.currentTimeMillis()
        )
    }

    internal fun finishKineticRenderSuccess(
        fmtSpec: VideoAspectFormat,
        outFile: File,
        draft: Boolean,
        extraJson: JSONObject? = null
    ): JSONObject {
        val res = finishRenderSuccess(fmtSpec, "", outFile, draft, extraJson?.toString() ?: "")
        res.put("cleanFrames", false).put("kineticText", true)
        return res
    }

    internal fun finishKineticRenderFailure(fmtSpec: VideoAspectFormat, error: String): JSONObject =
        finishRenderFailure(fmtSpec, "", error)
}
