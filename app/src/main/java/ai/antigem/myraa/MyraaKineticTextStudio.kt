package ai.antigem.myraa

import ai.antigem.ui.components.ImageDownloadHelper
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Orchestrates end-to-end viral Kinetic Text + Depth Layering ("आगे-पीछे") video rendering inside
 * CineCode-AI & MYRAA using:
 * - Free on-device FFmpeg `libass` + `HarfBuzz` + 108 Open-Source Fonts ([CineCodeFontCatalog])
 * - Free Google ML Kit Subject Segmentation ([MyraaSubjectMatteGenerator]) for text behind speaker
 * - Free Gemini STT ([MyraaVoiceStudio.transcribeAudioJson]) + offline `silencedetect` speech alignment
 * - Auto-save to `Downloads/CineCode-AI/` via [ImageDownloadHelper.saveVideoToDownloads].
 */
object MyraaKineticTextStudio {

    suspend fun handleToolJson(
        context: Context,
        action: String,
        videoPath: String? = null,
        script: String = "",
        topic: String = "",
        preset: String = CineCodeKineticTextEngine.KineticStylePreset.KLICKPIN_VIRAL_MIX.id,
        depthMode: String = CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT.id,
        motion: String = CineCodeKineticTextEngine.KineticMotionType.SPRING_POP.id,
        primaryFont: String = "",
        accentFont: String = "",
        behindFont: String = "",
        fontSize: Int = 62,
        edgeWidth: Float = 3.5f,
        textColorHex: String = "",
        accentColorHex: String = "",
        behindWord: String = "",
        counterFrom: Long? = null,
        counterTo: Long? = null,
        voiceoverPath: String? = null,
        format: String? = null,
        draft: Boolean = false,
        categoryFilter: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        when (action.trim().lowercase(Locale.ROOT)) {
            "download_fonts", "install_fonts" -> CineCodeFontPackManager.downloadCatalogFontsJson(
                context = context,
                categoryFilter = categoryFilter
            )
            "list_fonts", "fonts" -> CineCodeFontPackManager.statusJson(
                context = context,
                categoryFilter = categoryFilter
            )
            "list_presets", "presets" -> listPresetsAndAnimationsJson()
            "transcribe_align", "align", "extract_script" -> extractSpokenSegmentsJson(
                videoPath = videoPath,
                voiceoverPath = voiceoverPath
            )
            else -> {
                val presetEnum = CineCodeKineticTextEngine.KineticStylePreset.parse(preset)
                val cfg = CineCodeKineticTextEngine.KineticTextConfig(
                    preset = presetEnum,
                    depthMode = CineCodeKineticTextEngine.DepthLayerMode.parse(depthMode),
                    motion = CineCodeKineticTextEngine.KineticMotionType.parse(motion),
                    primaryFont = primaryFont.trim().ifBlank { presetEnum.primaryFont },
                    accentFont = accentFont.trim().ifBlank { presetEnum.accentFont },
                    scriptFont = presetEnum.scriptFont,
                    behindFont = behindFont.trim().ifBlank { presetEnum.behindFont },
                    fontSize = fontSize.coerceIn(28, 180),
                    edgeWidth = edgeWidth.coerceIn(0f, 12f),
                    textColorHex = textColorHex.trim().ifBlank { presetEnum.defaultPrimaryHex },
                    accentColorHex = accentColorHex.trim().ifBlank { presetEnum.defaultAccentHex },
                    behindColorHex = presetEnum.defaultBehindHex,
                    manualBehindWord = behindWord.trim(),
                    counterFrom = counterFrom,
                    counterTo = counterTo
                )
                renderKineticVideoJson(
                    context = context,
                    videoPath = videoPath,
                    script = script,
                    config = cfg,
                    topic = topic,
                    formatOverride = format,
                    voiceoverPath = voiceoverPath,
                    draft = draft
                )
            }
        }
    }

    fun listPresetsAndAnimationsJson(): JSONObject {
        val presetsArr = JSONArray()
        for (p in CineCodeKineticTextEngine.KineticStylePreset.entries) {
            presetsArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("labelHi", p.labelHi)
                    .put("primaryFont", p.primaryFont)
                    .put("accentFont", p.accentFont)
                    .put("behindFont", p.behindFont)
            )
        }
        val motionsArr = JSONArray()
        for (m in CineCodeKineticTextEngine.KineticMotionType.entries) {
            motionsArr.put(JSONObject().put("id", m.id).put("labelHi", m.labelHi))
        }
        return JSONObject()
            .put("ok", true)
            .put("totalCatalogFonts", CineCodeFontCatalog.ALL_FONTS.size)
            .put("presets", presetsArr)
            .put("motions", motionsArr)
    }

    suspend fun extractSpokenSegmentsJson(
        videoPath: String?,
        voiceoverPath: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val resolvedSrc = resolveSourceOrLatestVideo(videoPath)
            ?: return@withContext JSONObject().put("ok", false).put("error", "कोई वीडियो क्लिप नहीं मिला।")
        val workDir = File(MyraaVideoTools.videoWorkDir(), "kinetic_probe_${System.currentTimeMillis()}").apply { mkdirs() }
        val audioSource = voiceoverPath?.trim()?.takeIf { it.isNotBlank() && File(it).exists() } ?: resolvedSrc
        val probeMp3 = File(workDir, "speech_probe.mp3")
        return@withContext try {
            val extractCmd = "ffmpeg -y -hide_banner -loglevel error -i ${q(audioSource)} -vn -ac 1 -ar 16000 -b:a 32k ${q(probeMp3.absolutePath)}"
            val (ec, eOut) = MyraaVideoTools.runVideoShell(extractCmd, workDir.absolutePath, 120L)
            if (ec != 0 || !probeMp3.exists()) {
                return@withContext JSONObject().put("ok", false).put("error", "ऑडियो निकालने में त्रुटि: ${eOut.take(160)}")
            }
            val stt = MyraaVoiceStudio.transcribeAudioJson(probeMp3.absolutePath, "Hindi and English")
            stt.put("sourceVideo", resolvedSrc)
            stt
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    suspend fun renderKineticVideoJson(
        context: Context,
        videoPath: String?,
        script: String,
        config: CineCodeKineticTextEngine.KineticTextConfig,
        topic: String = "",
        formatOverride: String? = null,
        voiceoverPath: String? = null,
        draft: Boolean = false,
        saveToDownloads: Boolean = true
    ): JSONObject = withContext(Dispatchers.IO) {
        val fmtSpec = MyraaVideoTools.VideoAspectFormat.parse(
            formatOverride ?: MyraaAgentMonitor.videoFormatPref.value.id
        )
        val resolvedSrc = resolveSourceOrLatestVideo(videoPath)
            ?: return@withContext MyraaVideoTools.finishKineticRenderFailure(fmtSpec, "कोई वीडियो क्लिप नहीं मिला। पहले वीडियो चुनें।")

        val resolvedTopic = CineCodeTopicNaming.resolveTopicTitle(
            explicitTopic = topic,
            scriptHint = script.ifBlank { config.manualBehindWord },
            sourcePath = resolvedSrc
        )
        val srcInfo = MyraaVideoTools.inspectVideoJson(resolvedSrc)
        val srcW = srcInfo.optInt("width", 0)
        val srcH = srcInfo.optInt("height", 0)
        val srcDur = srcInfo.optDouble("durationSec", 10.0).coerceAtLeast(1.0)
        val outW = if (draft) fmtSpec.draftWidth else fmtSpec.width
        val outH = if (draft) fmtSpec.draftHeight else fmtSpec.height
        val targetFps = if (draft) 24.0 else 30.0

        val jobDir = CineCodeTopicNaming.topicWorkDir(MyraaVideoTools.videoWorkDir(), resolvedTopic)
        val tsTag = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(java.util.Date())
        val preparedMp4 = File(jobDir, "base_prepared.mp4")
        val speechProbeMp3 = File(jobDir, "speech_probe.mp3")
        val behindAssFile = File(jobDir, "behind.ass")
        val frontAssFile = File(jobDir, "front.ass")
        val finalFile = File(
            jobDir,
            CineCodeTopicNaming.buildTopicVideoFileName(
                topic = resolvedTopic,
                draft = draft,
                kinetic = true,
                timestampTag = tsTag
            )
        )

        val voResolved = voiceoverPath?.trim()?.takeIf { it.isNotBlank() && File(it).exists() }
        val initBlocks = mutableListOf(
            MyraaVisualTimelineTracker.TimelineBlock(
                id = "k_vid",
                track = MyraaVisualTimelineTracker.TrackType.VIDEO_CUT,
                title = resolvedSrc.substringAfterLast('/'),
                detail = "स्केल ${outW}x${outH} · $resolvedTopic",
                startSec = 0.0,
                endSec = srcDur,
                badge = fmtSpec.id,
                status = MyraaVisualTimelineTracker.BlockStatus.ACTIVE
            )
        )
        if (voResolved != null) {
            initBlocks += MyraaVisualTimelineTracker.TimelineBlock(
                id = "k_vo",
                track = MyraaVisualTimelineTracker.TrackType.AUDIO_VOICE,
                title = voResolved.substringAfterLast('/'),
                detail = "वॉइसओवर सिंक + लाउडनेस",
                startSec = 0.0,
                endSec = srcDur,
                badge = "वॉइस",
                status = MyraaVisualTimelineTracker.BlockStatus.PENDING
            )
        }
        MyraaVisualTimelineTracker.startSession(resolvedTopic, fmtSpec.id, srcDur, initBlocks)

        try {
            // 1. Ensure chosen fonts (plus Devanagari defaults if needed) are installed on device
            MyraaVideoTools.updateKineticProgress(fmtSpec, "चुने गए ओपन-सोर्स फ़ॉन्ट तैयार किए जा रहे हैं…", "fonts")
            MyraaVisualTimelineTracker.pushStep(0.08f, "फ़ॉन्ट तैयार: ${config.primaryFont}, ${config.accentFont}", "TEXT", "ओपन-सोर्स फ़ॉन्ट सत्यापित")
            val fontsToEnsure = linkedSetOf(
                config.primaryFont,
                config.accentFont,
                config.scriptFont,
                config.behindFont
            )
            if (CineCodeKineticTextEngine.containsDevanagari(script) ||
                CineCodeKineticTextEngine.containsDevanagari(config.manualBehindWord)
            ) {
                fontsToEnsure += listOf("Noto Sans Devanagari", "Rozha One", "Kalam", "Anek Devanagari")
            }
            for (f in fontsToEnsure) {
                CineCodeFontPackManager.ensureFontInstalled(context, f)
            }
            val fontsDir = CineCodeFontPackManager.fontsDir(context)

            // 2. Prepare clean base video scaled/cropped to exact output canvas & mixed voiceover if given
            MyraaVideoTools.updateKineticProgress(fmtSpec, "वीडियो आकार व ऑडियो तैयार हो रहा है…", "prepare")
            MyraaVisualTimelineTracker.pushStep(0.18f, "बेस वीडियो स्केल (${outW}x${outH}) व वॉइस सिंक…", "ZOOM", "क्लिप आकार व ऑडियो सिंक तैयार हो रहा है")
            val prepArgs = MyraaVideoTools.buildDirectFfmpegCommand(
                inputPath = resolvedSrc,
                outputPath = preparedMp4.absolutePath,
                format = fmtSpec,
                draft = draft,
                cropMode = "auto",
                voiceoverPath = voResolved,
                srcWidth = srcW,
                srcHeight = srcH
            )
            val (prepCode, prepOut) = MyraaVideoTools.runVideoShell(prepArgs.joinToString(" ") { q(it) }, jobDir.absolutePath, 240L)
            if (prepCode != 0 || !preparedMp4.exists() || preparedMp4.length() == 0L) {
                MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = "बेस वीडियो तैयारी विफल")
                return@withContext MyraaVideoTools.finishKineticRenderFailure(fmtSpec, "बेस वीडियो तैयारी विफल: ${prepOut.take(180)}")
            }

            val prepInfo = MyraaVideoTools.inspectVideoJson(preparedMp4.absolutePath)
            val durationSec = prepInfo.optDouble("durationSec", srcDur).coerceAtLeast(1.0)
            val prepFps = prepInfo.optDouble("fps", targetFps).coerceIn(12.0, 60.0)
            val baseThumb = MyraaVisualTimelineTracker.captureFrameThumbnail(
                preparedMp4.absolutePath, min(0.5, durationSec * 0.2), File(jobDir, "live_base_thumb.jpg"),
                runShell = { cmd, cwd -> MyraaVideoTools.runVideoShell(cmd, cwd, 60L) }
            )
            MyraaVisualTimelineTracker.updateBlockStatus("k_vid", MyraaVisualTimelineTracker.BlockStatus.DONE, thumbPath = baseThumb)
            if (voResolved != null) MyraaVisualTimelineTracker.updateBlockStatus("k_vo", MyraaVisualTimelineTracker.BlockStatus.DONE)

            // 3. Extract speech probe + align words via Gemini STT or offline FFmpeg silencedetect
            MyraaVideoTools.updateKineticProgress(fmtSpec, "आवाज़ से शब्दों का टाइमस्टैम्प मिलाया जा रहा है…", "align")
            MyraaVisualTimelineTracker.pushStep(0.32f, "बोलने की टाइमिंग और शब्दों का मिलान…", "AUDIO", "बोलने पर शब्द टाइमस्टैम्प निकाले जा रहे हैं", thumbPath = baseThumb)
            val words = alignWordsForPreparedVideo(
                preparedVideoPath = preparedMp4.absolutePath,
                speechProbeMp3 = speechProbeMp3,
                script = script,
                durationSec = durationSec,
                workDir = jobDir
            )
            if (words.isEmpty()) {
                MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = "वीडियो में कोई शब्द नहीं मिले।")
                return@withContext MyraaVideoTools.finishKineticRenderFailure(
                    fmtSpec,
                    "वीडियो में कोई शब्द नहीं मिले। कृपया स्क्रिप्ट बॉक्स में बोलने वाला टेक्स्ट लिखें या बोलती हुई क्लिप चुनें।"
                )
            }
            if (words.any { CineCodeKineticTextEngine.containsDevanagari(it.word) }) {
                for (df in listOf("Noto Sans Devanagari", "Rozha One", "Kalam", "Anek Devanagari")) {
                    if (fontsToEnsure.add(df)) {
                        CineCodeFontPackManager.ensureFontInstalled(context, df)
                    }
                }
            }

            // Populate Visual Timeline with phrase & behind-subject text blocks
            val phraseGroups = CineCodeKineticTextEngine.buildViralPhraseGroups(words)
            val updatedBlocks = MyraaVisualTimelineTracker.session.value.blocks.toMutableList()
            if (config.depthMode == CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT) {
                updatedBlocks += MyraaVisualTimelineTracker.TimelineBlock(
                    id = "k_matte",
                    track = MyraaVisualTimelineTracker.TrackType.AI_MATTE,
                    title = "AI आगे-पीछे कटआउट",
                    detail = "व्यक्ति अलग कर पीछे टेक्स्ट लगाना",
                    startSec = 0.0,
                    endSec = durationSec,
                    badge = "Depth AI",
                    status = MyraaVisualTimelineTracker.BlockStatus.PENDING
                )
            }
            phraseGroups.take(16).forEachIndexed { idx, grp ->
                val label = grp.joinToString(" ") { it.word }
                updatedBlocks += MyraaVisualTimelineTracker.TimelineBlock(
                    id = "txt_${idx + 1}",
                    track = MyraaVisualTimelineTracker.TrackType.TEXT_LAYER,
                    title = label,
                    detail = "${config.preset.labelHi} · ${config.motion.labelHi}",
                    startSec = grp.first().startSec,
                    endSec = grp.last().endSec,
                    badge = "आगे",
                    status = MyraaVisualTimelineTracker.BlockStatus.ACTIVE
                )
            }
            MyraaVisualTimelineTracker.setBlocks(updatedBlocks, durationSec)

            // 4. Generate Dual-Layer ASS Scripts (Behind Subject + Front Kinetic Mixed Fonts)
            val assPair = CineCodeKineticTextEngine.generateAssPair(
                words = words,
                config = config,
                videoWidth = outW,
                videoHeight = outH,
                durationSec = durationSec
            )
            frontAssFile.writeText(assPair.frontAss, StandardCharsets.UTF_8)
            if (assPair.behindAss != null) {
                behindAssFile.writeText(assPair.behindAss, StandardCharsets.UTF_8)
            }

            // 5. Generate AI Subject Alpha Matte if "आगे और पीछे दोनों" enabled and behind cues exist
            var depthUsed = false
            var depthFallbackReason: String? = null
            var maskVideoPath: String? = null

            if (config.depthMode == CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT && assPair.behindAss != null) {
                MyraaVideoTools.updateKineticProgress(fmtSpec, "AI व्यक्ति कटआउट (आगे-पीछे लेयर) बन रही है…", "matte")
                MyraaVisualTimelineTracker.updateBlockStatus("k_matte", MyraaVisualTimelineTracker.BlockStatus.ACTIVE)
                val matteRes = MyraaSubjectMatteGenerator.generateSubjectMatteVideo(
                    context = context,
                    preparedVideoPath = preparedMp4.absolutePath,
                    workDir = jobDir,
                    outWidth = outW,
                    outHeight = outH,
                    fps = prepFps,
                    runShell = { cmd, cwd -> MyraaVideoTools.runVideoShell(cmd, cwd, 300L) }
                )
                if (matteRes.ok && matteRes.maskVideoPath != null) {
                    depthUsed = true
                    maskVideoPath = matteRes.maskVideoPath
                    MyraaVisualTimelineTracker.updateBlockStatus("k_matte", MyraaVisualTimelineTracker.BlockStatus.DONE)
                } else {
                    depthFallbackReason = matteRes.fallbackReason
                    MyraaVisualTimelineTracker.updateBlockStatus("k_matte", MyraaVisualTimelineTracker.BlockStatus.ERROR, detail = matteRes.fallbackReason)
                }
            }

            // 6. Composite Final Video via FFmpeg libass + HarfBuzz (+ alphamerge depth when mask ready) + Topic Metadata
            MyraaVideoTools.updateKineticProgress(fmtSpec, "काइनेटिक टेक्स्ट एनिमेशन रेंडर हो रहा है…", "composite")
            MyraaVisualTimelineTracker.pushStep(0.86f, "टेक्स्ट एनिमेशन व MP4 टाइटल \"$resolvedTopic\" रेंडर…", "TEXT", "ASS लेयर व मेटाडेटा जोड़ा जा रहा है")
            val fontsArg = CineCodeKineticTextEngine.escapeFfmpegFilterPath(fontsDir.absolutePath)
            val frontArg = CineCodeKineticTextEngine.escapeFfmpegFilterPath(frontAssFile.absolutePath)
            val behindArg = CineCodeKineticTextEngine.escapeFfmpegFilterPath(behindAssFile.absolutePath)

            val presetStr = if (draft) "ultrafast" else "medium"
            val crfStr = if (draft) "27" else "19"
            val metaFlags = CineCodeTopicNaming.buildFfmpegMetadataArgs(
                topic = resolvedTopic,
                comment = "CineCode-AI Kinetic Text Studio (${config.preset.labelHi})"
            ).joinToString(" ") { q(it) }

            val compositeCmd = if (depthUsed && maskVideoPath != null) {
                val filter = "[0:v]format=yuv420p,ass='$behindArg':fontsdir='$fontsArg'[bg];" +
                    "[0:v]format=rgba[fg_rgba];" +
                    "[1:v]format=gray[mask_clean];" +
                    "[fg_rgba][mask_clean]alphamerge[person];" +
                    "[bg][person]overlay=shortest=1:format=auto[mid];" +
                    "[mid]ass='$frontArg':fontsdir='$fontsArg',format=yuv420p[vout]"
                "ffmpeg -y -hide_banner -loglevel error " +
                    "-i ${q(preparedMp4.absolutePath)} -i ${q(maskVideoPath)} " +
                    "-filter_complex ${q(filter)} -map \"[vout]\" -map \"0:a?\" " +
                    "-c:v libx264 -preset $presetStr -crf $crfStr -pix_fmt yuv420p -c:a copy -movflags +faststart $metaFlags ${q(finalFile.absolutePath)}"
            } else {
                val vf = if (assPair.behindAss != null) {
                    "ass='$behindArg':fontsdir='$fontsArg',ass='$frontArg':fontsdir='$fontsArg',format=yuv420p"
                } else {
                    "ass='$frontArg':fontsdir='$fontsArg',format=yuv420p"
                }
                "ffmpeg -y -hide_banner -loglevel error " +
                    "-i ${q(preparedMp4.absolutePath)} " +
                    "-vf ${q(vf)} -c:v libx264 -preset $presetStr -crf $crfStr -pix_fmt yuv420p -c:a copy -movflags +faststart $metaFlags ${q(finalFile.absolutePath)}"
            }

            val (compCode, compOut) = MyraaVideoTools.runVideoShell(compositeCmd, jobDir.absolutePath, 300L)
            if (compCode != 0 || !finalFile.exists() || finalFile.length() == 0L) {
                MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = "काइनेटिक रेंडर विफल")
                return@withContext MyraaVideoTools.finishKineticRenderFailure(
                    fmtSpec,
                    "रेंडर विफल: ${compOut.take(220)}"
                )
            }

            val finalThumb = MyraaVisualTimelineTracker.captureFrameThumbnail(
                finalFile.absolutePath, min(0.8, durationSec * 0.35), File(jobDir, "live_final_thumb.jpg"),
                runShell = { cmd, cwd -> MyraaVideoTools.runVideoShell(cmd, cwd, 60L) }
            )
            val savedUri = if (saveToDownloads) {
                ImageDownloadHelper.saveVideoToDownloads(context, finalFile.absolutePath, resolvedTopic)?.toString()
            } else null

            CineCodeTopicNaming.writeProjectBundleManifest(
                projectDir = jobDir,
                topic = resolvedTopic,
                format = fmtSpec.id,
                outputMp4Path = finalFile.absolutePath,
                downloadsUri = savedUri ?: "",
                sources = listOf(resolvedSrc),
                voiceoverPath = voResolved,
                notes = "preset=${config.preset.id}, depthUsed=$depthUsed, words=${words.size}"
            )
            MyraaVisualTimelineTracker.finishSession(
                ok = true,
                outputMp4Path = finalFile.absolutePath,
                downloadsUri = savedUri ?: "",
                summaryMessage = "तैयार: ${finalFile.name}",
                thumbPath = finalThumb
            )

            val extra = JSONObject()
                .put("topic", resolvedTopic)
                .put("depthUsed", depthUsed)
                .put("behindCueCount", assPair.behindCueCount)
                .put("frontEventCount", assPair.frontEventCount)
                .put("wordCount", words.size)
                .put("preset", config.preset.id)
                .put("fontsUsed", JSONArray(fontsToEnsure.toList()))
                .put("downloadsUri", savedUri ?: "")
                .put("message", if (depthUsed) "आगे-पीछे AI कटआउट व काइनेटिक टेक्स्ट के साथ \"$resolvedTopic\" तैयार!" else "\"$resolvedTopic\" काइनेटिक टेक्स्ट वीडियो तैयार!")
            if (!depthFallbackReason.isNullOrBlank()) {
                extra.put("depthFallbackReason", depthFallbackReason)
            }

            // Clean up bulky intermediate videos while keeping final MP4 intact
            runCatching { preparedMp4.delete() }
            runCatching { speechProbeMp3.delete() }
            if (maskVideoPath != null) runCatching { File(maskVideoPath).delete() }

            MyraaVideoTools.finishKineticRenderSuccess(fmtSpec, finalFile, draft, extra)
        } catch (t: Throwable) {
            MyraaVisualTimelineTracker.finishSession(ok = false, summaryMessage = t.message ?: "त्रुटि")
            MyraaVideoTools.finishKineticRenderFailure(fmtSpec, t.message ?: "Kinetic text render error")
        }
    }

    private suspend fun alignWordsForPreparedVideo(
        preparedVideoPath: String,
        speechProbeMp3: File,
        script: String,
        durationSec: Double,
        workDir: File
    ): List<CineCodeKineticTextEngine.TimedWord> {
        val probeCmd = "ffmpeg -y -hide_banner -loglevel error -i ${q(preparedVideoPath)} -vn -ac 1 -ar 16000 -b:a 32k ${q(speechProbeMp3.absolutePath)}"
        val (pCode, _) = MyraaVideoTools.runVideoShell(probeCmd, workDir.absolutePath, 90L)
        val hasAudioProbe = pCode == 0 && speechProbeMp3.exists() && speechProbeMp3.length() > 1024L

        val segments = ArrayList<CineCodeKineticTextEngine.TimedSegment>()
        if (hasAudioProbe) {
            if (script.isBlank()) {
                val stt = MyraaVoiceStudio.transcribeAudioJson(speechProbeMp3.absolutePath, "Hindi and English")
                if (stt.optBoolean("ok")) {
                    val arr = stt.optJSONArray("segments")
                    if (arr != null && arr.length() > 0) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val txt = obj.optString("text", "").trim()
                            val s0 = parseFlexibleSec(obj.opt("start_s"), 0.0)
                            val s1 = parseFlexibleSec(obj.opt("end_s"), s0 + 1.2)
                            if (txt.isNotEmpty()) {
                                segments += CineCodeKineticTextEngine.TimedSegment(s0, max(s0 + 0.3, s1), txt)
                            }
                        }
                    } else {
                        val fullText = stt.optString("full_text").ifBlank { stt.optString("transcript") }.trim()
                        if (fullText.isNotBlank()) {
                            return CineCodeKineticTextEngine.distributeWordsOverSegments(
                                segments = detectActiveSpeechWindows(speechProbeMp3.absolutePath, durationSec, workDir),
                                scriptOverride = fullText,
                                totalDurationSec = durationSec
                            )
                        }
                    }
                }
            }

            if (segments.isEmpty() && script.isNotBlank()) {
                segments += detectActiveSpeechWindows(speechProbeMp3.absolutePath, durationSec, workDir)
            }
        }

        return CineCodeKineticTextEngine.distributeWordsOverSegments(
            segments = segments,
            scriptOverride = script,
            totalDurationSec = durationSec
        )
    }

    /**
     * Uses FFmpeg `silencedetect` to find active spoken windows completely offline, so user scripts
     * sync cleanly around breaths/pauses even without Gemini API access.
     */
    private suspend fun detectActiveSpeechWindows(
        audioPath: String,
        durationSec: Double,
        workDir: File
    ): List<CineCodeKineticTextEngine.TimedSegment> {
        val silCmd = "ffmpeg -hide_banner -i ${q(audioPath)} -af silencedetect=noise=-32dB:d=0.22 -f null - 2>&1"
        val (_, raw) = MyraaVideoTools.runVideoShell(silCmd, workDir.absolutePath, 60L)
        val startRe = Regex("""silence_start:\s*([0-9.]+)""")
        val endRe = Regex("""silence_end:\s*([0-9.]+)""")

        val silenceStarts = startRe.findAll(raw).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
        val silenceEnds = endRe.findAll(raw).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
        if (silenceStarts.isEmpty() && silenceEnds.isEmpty()) {
            return listOf(CineCodeKineticTextEngine.TimedSegment(0.1, max(0.8, durationSec - 0.1), "speech"))
        }

        val windows = ArrayList<CineCodeKineticTextEngine.TimedSegment>()
        var cursor = 0.0
        val count = max(silenceStarts.size, silenceEnds.size)
        for (i in 0 until count) {
            val sStart = silenceStarts.getOrNull(i)
            val sEnd = silenceEnds.getOrNull(i)
            if (sStart != null && sStart - cursor >= 0.25) {
                windows += CineCodeKineticTextEngine.TimedSegment(cursor, min(durationSec, sStart), "speech")
            }
            if (sEnd != null) cursor = sEnd
        }
        if (durationSec - cursor >= 0.25) {
            windows += CineCodeKineticTextEngine.TimedSegment(cursor, durationSec - 0.05, "speech")
        }
        return if (windows.isNotEmpty()) windows else listOf(CineCodeKineticTextEngine.TimedSegment(0.1, max(0.8, durationSec - 0.1), "speech"))
    }

    private fun parseFlexibleSec(raw: Any?, fallback: Double): Double {
        if (raw == null) return fallback
        if (raw is Number) return raw.toDouble()
        val s = raw.toString().trim()
        s.toDoubleOrNull()?.let { return it }
        val parts = s.split(":").mapNotNull { it.toDoubleOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60.0 + parts[1]
            3 -> parts[0] * 3600.0 + parts[1] * 60.0 + parts[2]
            else -> fallback
        }
    }

    private suspend fun resolveSourceOrLatestVideo(videoPath: String?): String? {
        val explicit = MyraaVideoTools.resolveInputVideoPath(videoPath)
        if (!explicit.isNullOrBlank() && File(explicit).exists()) return explicit
        val listed = MyraaVideoTools.listVideosJson(limit = 5)
        val arr = listed.optJSONArray("videos") ?: return null
        return arr.optJSONObject(0)?.optString("path", "")?.takeIf { it.isNotBlank() && File(it).exists() }
    }

    private fun q(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"
}
