package ai.antigem.myraa

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Rebranded CineCode Motion Studio & Automatic Video Editor (by Shriram Nag).
 *
 * Bridges the lightweight (~255 KB compressed / 72 Markdown docs) motion-graphics skill library
 * (`assets/cinecode_motion_skills/`) directly with CineCode-AI's lightweight 4GB-RAM-friendly
 * FFmpeg & `rea-video` pipeline ([MyraaVideoTools]) so automatic 9:16 Shorts and 16:9 Long Video
 * editing executes cleanly on the phone without bundling 600 MB headless Chrome binaries.
 * Also supports exporting a clean React Motion Studio starter template for desktop/Node renders.
 */
object MyraaMotionAutoEditor {
    private const val ASSET_DIR = "cinecode_motion_skills"

    enum class MotionPreset(
        val id: String,
        val defaultFormat: MyraaVideoTools.VideoAspectFormat,
        val speed: Double,
        val zoomFactor: Double,
        val trimSilence: Boolean,
        val bgmVolume: Double,
        val description: String
    ) {
        KINETIC_SHORTS(
            id = "kinetic_shorts",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.SHORTS_9_16,
            speed = 1.06,
            zoomFactor = 1.04,
            trimSilence = true,
            bgmVolume = 0.16,
            description = "तेज़ 9:16 YouTube Shorts (1080x1920), मौन कट, हल्का ज़ूम मोशन, बिना स्क्रीन सबटाइटल।"
        ),
        PAURANIK_STORY(
            id = "pauranik_story",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.SHORTS_9_16,
            speed = 1.00,
            zoomFactor = 1.06,
            trimSilence = false,
            bgmVolume = 0.14,
            description = "@MahaPauranik भक्ति व पौराणिक कथा के लिए शांत गति, श्रीराम क्लोन्ड वॉयस सिंक व साफ़ विज़ुअल फ्रेम।"
        ),
        DOCUMENTARY_LONG(
            id = "documentary_long",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.LONG_16_9,
            speed = 1.00,
            zoomFactor = 1.04,
            trimSilence = false,
            bgmVolume = 0.15,
            description = "16:9 वाइडस्क्रीन (1920x1080) डॉक्यूमेंट्री स्टाइल, स्मूथ ज़ूम और -14 LUFS ऑडियो डकिंग।"
        ),
        TECH_DEMO(
            id = "tech_demo",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.LONG_16_9,
            speed = 1.12,
            zoomFactor = 1.02,
            trimSilence = true,
            bgmVolume = 0.12,
            description = "कोडिंग और ऐप ट्यूटोरियल (16:9) के लिए फुर्तीला कट व क्रिस्प वॉयसओवर।"
        ),
        TALKING_HEAD(
            id = "talking_head",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.SHORTS_9_16,
            speed = 1.00,
            zoomFactor = 1.03,
            trimSilence = true,
            bgmVolume = 0.12,
            description = "टॉकिंग-हेड रील व शॉर्ट्स (9:16 1080x1920): स्पीच कट प्वाइंट, हल्का 1.03x पंच-इन ज़ूम, शब्दानुसार मोशन कार्ड व साफ़ फ़्रेम (बिना स्क्रीन सबटाइटल)।"
        ),
        DESI_HORROR(
            id = "desi_horror",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.SHORTS_9_16,
            speed = 1.00,
            zoomFactor = 1.08,
            trimSilence = false,
            bgmVolume = 0.14,
            description = "देसी हॉरर कहानी 2D एनिमेशन व स्क्रिप्ट: डरावने देसी पात्र, ईविल स्वैप, लाल फ्लैश, ड्रोन व साफ़ फ़्रेम (बिना सबटाइटल विकल्प व श्रीराम आवाज़ सिंक)।"
        ),
        CINEMATIC_FILM(
            id = "cinematic_film",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.SHORTS_9_16,
            speed = 1.00,
            zoomFactor = 1.06,
            trimSilence = false,
            bgmVolume = 0.16,
            description = "सिनेमैटिक फ़िल्म शॉट (Shot Director + Still-to-Film): सटीक कैमरा मूवमेंट, कूल-शैडो/वॉर्म-हाइलाइट कलर ग्रेड, हल्का ग्रेन/विग्नेट व साफ़ फ़्रेम (बिना सबटाइटल)।"
        ),
        HORROR_PUPPET_V10(
            id = "horror_puppet_v10",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.SHORTS_9_16,
            speed = 1.00,
            zoomFactor = 1.05,
            trimSilence = false,
            bgmVolume = 0.14,
            description = "फुल-बॉडी 2D हॉरर पपेट व यूनीक Character DNA (v10): PyCairo हाथ-पैर कटआउट पपेट, भारतीय कमरे, 30fps लिप-सिंक व साफ़ फ़्रेम।"
        ),
        CRIME_DOC(
            id = "crime_doc",
            defaultFormat = MyraaVideoTools.VideoAspectFormat.LONG_16_9,
            speed = 1.00,
            zoomFactor = 1.04,
            trimSilence = false,
            bgmVolume = 0.12,
            description = "क्राइम डॉक्यूमेंट्री व विंटेज डोज़ियर (16:9 / 9:16): 8-मिनट जाँच स्क्रिप्ट, चारकोल डेस्क, Polaroid/35mm/रेड-थ्रेड तत्व व तथ्य-जाँच।"
        );

        companion object {
            fun parse(raw: String?): MotionPreset {
                val k = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return when {
                    k.contains("crime") || k.contains("dossier") || k.contains("true crime") ||
                        k.contains("murder") || k.contains("investigation") ||
                        k.contains("क्राइम") || k.contains("अपराध") || k.contains("डोज़ियर") || k.contains("केस फाइल") -> CRIME_DOC
                    k.contains("puppet") || k.contains("character dna") || k.contains("terahvi") ||
                        k.contains("पपेट") || k.contains("फुल बॉडी हॉरर") -> HORROR_PUPPET_V10
                    k.contains("horror") || k.contains("bhoot") || k.contains("darawni") ||
                        k.contains("chudail") || k.contains("munjya") || k.contains("brahmarakshas") ||
                        k.contains("हॉरर") || k.contains("भूत") || k.contains("डरावनी") || k.contains("चुड़ैल") || k.contains("चुडैल") -> DESI_HORROR
                    k.contains("cinematic") || k.contains("shot") || k.contains("parallax") ||
                        k.contains("depth") || k.contains("2.5d") || k.contains("still-to-film") ||
                        k.contains("still to film") || k.contains("film finish") ||
                        k.contains("सिनेमैटिक") || k.contains("पैरालैक्स") || k.contains("फोटो से वीडियो") -> CINEMATIC_FILM
                    k.contains("talking") || k.contains("head") || k.contains("reel") -> TALKING_HEAD
                    k.contains("pauranik") || k.contains("bhakti") || k.contains("story") -> PAURANIK_STORY
                    k.contains("doc") || k.contains("long") || k.contains("16:9") -> DOCUMENTARY_LONG
                    k.contains("tech") || k.contains("demo") || k.contains("tutorial") -> TECH_DEMO
                    else -> KINETIC_SHORTS
                }
            }
        }
    }

    suspend fun handleToolJson(
        context: Context,
        action: String,
        topic: String = "",
        sourcesCsv: String = "",
        preset: String = "kinetic_shorts",
        format: String? = null,
        voiceoverPath: String? = null,
        bgmPath: String? = null,
        autoRender: Boolean = true,
        draft: Boolean = false,
        skillName: String = "",
        outputDir: String = ""
    ): JSONObject = withContext(Dispatchers.IO) {
        when (action.trim().lowercase(Locale.ROOT)) {
            "auto_edit", "edit", "render" -> autoEditVideoJson(
                context = context,
                topic = topic,
                sourcesCsv = sourcesCsv,
                presetRaw = preset,
                formatOverride = format,
                voiceoverPath = voiceoverPath,
                bgmPath = bgmPath,
                autoRender = autoRender,
                draft = draft
            )
            "export_react_template", "export_template", "scaffold" -> exportMotionReactTemplateJson(
                topic = topic.ifBlank { "CineCode Motion Video" },
                presetRaw = preset,
                formatOverride = format,
                targetDir = outputDir
            )
            "export_talking_head", "talking_head_kit" -> exportTalkingHeadKitJson(
                context = context,
                topic = topic.ifBlank { "talking-head-edit" },
                targetDir = outputDir
            )
            "export_horror", "export_horror_kit", "desi_horror_kit" -> exportDesiHorrorKitJson(
                context = context,
                topic = topic.ifBlank { "desi-horror-kahani" },
                targetDir = outputDir
            )
            "export_cinematic", "export_cinematic_kit", "cinematic_kit" -> exportCinematicKitJson(
                context = context,
                topic = topic.ifBlank { "cinematic-film" },
                targetDir = outputDir
            )
            "export_horror_puppet", "export_horror_puppet_kit", "horror_puppet_kit" -> exportHorrorPuppetKitJson(
                context = context,
                topic = topic.ifBlank { "horror-puppet-v10" },
                targetDir = outputDir
            )
            "export_crime_doc", "export_crime_doc_kit", "crime_doc_kit" -> exportCrimeDocKitJson(
                context = context,
                topic = topic.ifBlank { "crime-doc-case" },
                targetDir = outputDir
            )
            "render_horror", "render_horror_story", "horror_video" -> renderDesiHorrorStoryJson(
                context = context,
                topic = topic,
                voiceoverPath = voiceoverPath,
                formatOverride = format,
                burnCaptions = false,
                draft = draft,
                targetDir = outputDir
            )
            "list_skills", "skills" -> listBundledSkillsJson(context)
            "get_skill", "read_skill" -> readBundledSkillJson(context, resolveDefaultSkillPath(skillName))
            else -> listPresetsJson()
        }
    }

    /**
     * Complete 1-step automatic editing flow:
     * 1) Resolves clips automatically from phone/project if not explicitly passed
     * 2) Generates clean `edit_plan.json` (no burned subtitles) with motion zoom & speed curve
     * 3) Attaches voiceover (explicit or Shriram cloned sample if present)
     * 4) Renders automatically to MP4 via lightweight FFmpeg / `rea-video`
     */
    suspend fun autoEditVideoJson(
        context: Context,
        topic: String = "",
        sourcesCsv: String = "",
        presetRaw: String = "kinetic_shorts",
        formatOverride: String? = null,
        voiceoverPath: String? = null,
        bgmPath: String? = null,
        autoRender: Boolean = true,
        draft: Boolean = false
    ): JSONObject {
        val preset = MotionPreset.parse(presetRaw)
        val fmtSpec = if (!formatOverride.isNullOrBlank()) {
            MyraaVideoTools.VideoAspectFormat.parse(formatOverride)
        } else {
            preset.defaultFormat
        }

        val explicitSources = sourcesCsv.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val resolvedSources = if (explicitSources.isNotEmpty()) {
            explicitSources
        } else {
            val scan = MyraaVideoTools.listVideosJson(limit = 5)
            val vids = scan.optJSONArray("videos") ?: JSONArray()
            val picked = ArrayList<String>()
            for (i in 0 until minOf(3, vids.length())) {
                val p = vids.optJSONObject(i)?.optString("path", "").orEmpty()
                if (p.isNotBlank()) picked.add(p)
            }
            picked
        }

        val resolvedVoice = voiceoverPath?.trim()?.takeIf { it.isNotBlank() }
            ?: File(MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE).takeIf { it.exists() }?.absolutePath

        if (resolvedSources.isEmpty()) {
            // No raw clips found -> create clean narration blueprint & skill pointers cleanly!
            val blueprint = MyraaVideoTools.buildNarrationBlueprint(
                topic = topic.ifBlank { if (preset == MotionPreset.DESI_HORROR) "देसी हॉरर कहानी" else "@MahaPauranik ऑटो वीडियो" },
                durationSec = if (fmtSpec == MyraaVideoTools.VideoAspectFormat.LONG_16_9) 240 else 45,
                format = fmtSpec
            )
            val res = JSONObject()
                .put("ok", true)
                .put("needsSourceVideo", preset != MotionPreset.DESI_HORROR)
                .put("brand", "CineCode Motion Studio · MYRAA")
                .put("preset", preset.id)
                .put("format", fmtSpec.id)
                .put("blueprint", blueprint.toJson())
            if (preset == MotionPreset.DESI_HORROR) {
                res.put("recommendedSkill", "desi-horror-kahani-video/SKILL.md")
                res.put("masterPromptSkill", "desi-horror-kahani-video/references/horror-script-master-prompt.md")
                res.put("message", "देसी हॉरर कहानी स्किल सक्रिय है: बिना बाहरी वीडियो क्लिप के भी 'render_horror_story' या 'export_horror_kit' से 2D एनिमेटेड हॉरर वीडियो (बिना सबटाइटल साफ़ फ़्रेम व श्रीराम क्लोन्ड आवाज़ विकल्प सहित) बनाया जा सकता है।")
            } else {
                res.put("message", "फोन या प्रोजेक्ट फ़ोल्डर में कोई वीडियो क्लिप नहीं मिला। कृपया क्लिप जोड़ें या Google Flow से बनाकर बोलें — मोशन ब्लूप्रिंट तैयार है।")
            }
            return res
        }

        val builtPlan = MyraaVideoTools.buildVideoEditPlanJson(
            sources = resolvedSources,
            format = fmtSpec.id,
            title = topic.ifBlank { "CineCode Auto Motion Edit" },
            goal = preset.description,
            trimSilence = preset.trimSilence,
            cropMode = "auto",
            bgmPath = bgmPath,
            speed = preset.speed,
            zoom = preset.zoomFactor,
            voiceoverPath = resolvedVoice
        )
        if (!builtPlan.optBoolean("ok")) return builtPlan
        val planPath = builtPlan.optString("planPath")

        // Ensure voiceover/zoom curve gets applied to scene 1 if edit_plan already existed
        if (resolvedVoice != null) {
            MyraaVideoTools.buildVideoEditPlanJson(
                sources = emptyList(),
                planPath = planPath,
                action = "update_scene",
                sceneIndex = 1,
                speed = preset.speed,
                zoom = preset.zoomFactor,
                voiceoverPath = resolvedVoice
            )
        }

        if (!autoRender) {
            return JSONObject()
                .put("ok", true)
                .put("brand", "CineCode Motion Studio · MYRAA")
                .put("preset", preset.id)
                .put("format", fmtSpec.id)
                .put("planPath", planPath)
                .put("rendered", false)
                .put("message", "ऑटो एडिटिंग प्लान (${fmtSpec.label}) तैयार हो गया है। रेंडर शुरू करने के लिए रेंडर बोलें।")
        }

        val rendered = MyraaVideoTools.renderVideoJson(
            planPath = planPath,
            format = fmtSpec.id,
            draft = draft,
            topic = topic.takeIf { it.isNotBlank() }
        )
        rendered.put("brand", "CineCode Motion Studio · MYRAA")
        rendered.put("preset", preset.id)
        rendered.put("cleanFrames", true)
        return rendered
    }

    fun exportMotionReactTemplateJson(
        topic: String,
        presetRaw: String = "kinetic_shorts",
        formatOverride: String? = null,
        targetDir: String = ""
    ): JSONObject {
        val preset = MotionPreset.parse(presetRaw)
        val fmt = if (!formatOverride.isNullOrBlank()) {
            MyraaVideoTools.VideoAspectFormat.parse(formatOverride)
        } else {
            preset.defaultFormat
        }
        val slug = topic.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "cinecode-video" }
        val baseDir = File(
            targetDir.trim().ifBlank { "/sdcard/CineCode-AI/motion_projects/$slug" }
        )
        val srcDir = File(baseDir, "src").apply { mkdirs() }
        File(baseDir, "package.json").writeText(buildPackageJson(slug))
        File(srcDir, "Root.tsx").writeText(buildRootTsx(fmt))
        File(srcDir, "CineCodeScene.tsx").writeText(buildReactCompositionTsx(topic, fmt, preset))

        return JSONObject()
            .put("ok", true)
            .put("brand", "CineCode Motion Studio · Shriram Nag")
            .put("projectDir", baseDir.absolutePath)
            .put("format", fmt.id)
            .put("files", JSONArray().put("package.json").put("src/Root.tsx").put("src/CineCodeScene.tsx"))
    }

    /**
     * Shared helper that copies a bundled skill directory from `assets/cinecode_motion_skills/` into [destDir].
     */
    private fun exportBundledSkillTree(context: Context, assetSubdir: String, destDir: File): List<String> {
        destDir.mkdirs()
        val copiedFiles = ArrayList<String>()
        fun walkCopy(assetPath: String, target: File) {
            val children = context.assets.list(assetPath).orEmpty()
            if (children.isEmpty()) {
                target.parentFile?.mkdirs()
                context.assets.open(assetPath).use { input ->
                    target.outputStream().use { out -> input.copyTo(out) }
                }
                copiedFiles.add(target.relativeTo(destDir).path)
            } else {
                target.mkdirs()
                for (child in children) {
                    walkCopy("$assetPath/$child", File(target, child))
                }
            }
        }
        walkCopy("$ASSET_DIR/$assetSubdir", destDir)
        return copiedFiles
    }

    /**
     * Copies the lightweight `talking-head-motion-graphics` skill bundle (`SKILL.md`, `references/`,
     * `scripts/`, `assets/remotion-template/`) out of app assets into [targetDir] so agents or Node/FFmpeg
     * pipelines can edit talking-head footage directly on device.
     */
    fun exportTalkingHeadKitJson(
        context: Context,
        topic: String = "talking-head-edit",
        targetDir: String = ""
    ): JSONObject {
        val slug = topic.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "talking-head-edit" }
        val baseDir = File(
            targetDir.trim().ifBlank { "/sdcard/CineCode-AI/talking_head_projects/$slug" }
        )
        return runCatching {
            val copiedFiles = exportBundledSkillTree(context, "talking-head-motion-graphics", baseDir)
            JSONObject()
                .put("ok", true)
                .put("brand", "CineCode-AI Talking-Head Motion Studio (Shriram Nag)")
                .put("projectDir", baseDir.absolutePath)
                .put("filesCount", copiedFiles.size)
                .put("files", JSONArray(copiedFiles))
                .put("message", "टॉकिंग-हेड वीडियो एडिटिंग स्किल व टेम्पलेट तैयार है (${copiedFiles.size} फ़ाइलें): ${baseDir.absolutePath}")
        }.getOrElse { err ->
            JSONObject()
                .put("ok", false)
                .put("error", "टॉकिंग-हेड स्किल निर्यात विफल: ${err.message}")
        }
    }

    /**
     * Exports the bundled `desi-horror-kahani-video` skill kit (`SKILL.md`, `horror-script-master-prompt.md`,
     * 2D engine scripts, and bundled fonts) into [targetDir] for immediate offline horror story video creation.
     */
    fun exportDesiHorrorKitJson(
        context: Context,
        topic: String = "desi-horror-kahani",
        targetDir: String = ""
    ): JSONObject {
        val safeName = CineCodeTopicNaming.sanitizeFileStem(topic.ifBlank { "desi-horror-kahani" }, 48)
        val baseDir = File(
            targetDir.trim().ifBlank { "/sdcard/CineCode-AI/horror_projects/$safeName" }
        )
        return runCatching {
            val copiedFiles = exportBundledSkillTree(context, "desi-horror-kahani-video", baseDir)
            JSONObject()
                .put("ok", true)
                .put("brand", "CineCode Desi Horror Studio (Shriram Nag)")
                .put("projectDir", baseDir.absolutePath)
                .put("skillPath", File(baseDir, "SKILL.md").absolutePath)
                .put("masterPromptPath", File(baseDir, "references/horror-script-master-prompt.md").absolutePath)
                .put("filesCount", copiedFiles.size)
                .put("files", JSONArray(copiedFiles))
                .put("message", "देसी हॉरर कहानी स्किल व 2D एनिमेशन इंजन तैयार है (${copiedFiles.size} फ़ाइलें): ${baseDir.absolutePath}")
        }.getOrElse { err ->
            JSONObject()
                .put("ok", false)
                .put("error", "हॉरर स्किल निर्यात विफल: ${err.message}")
        }
    }

    /**
     * Exports both lightweight cinematic skills (`cinematic-shot-director` and `cinematic-still-to-film`)
     * into [targetDir] for immediate camera prompt planning, WebGL parallax preview, and FFmpeg film finishing.
     */
    fun exportCinematicKitJson(
        context: Context,
        topic: String = "cinematic-film",
        targetDir: String = ""
    ): JSONObject {
        val safeName = CineCodeTopicNaming.sanitizeFileStem(topic.ifBlank { "cinematic-film" }, 48)
        val baseDir = File(
            targetDir.trim().ifBlank { "/sdcard/CineCode-AI/cinematic_projects/$safeName" }
        )
        return runCatching {
            val directorDir = File(baseDir, "shot-director")
            val filmDir = File(baseDir, "still-to-film")
            val directorFiles = exportBundledSkillTree(context, "cinematic-shot-director", directorDir)
            val filmFiles = exportBundledSkillTree(context, "cinematic-still-to-film", filmDir)
            val allFiles = directorFiles + filmFiles
            JSONObject()
                .put("ok", true)
                .put("brand", "CineCode Cinematic Studio (Shriram Nag)")
                .put("projectDir", baseDir.absolutePath)
                .put("shotDirectorSkillPath", File(directorDir, "SKILL.md").absolutePath)
                .put("stillToFilmSkillPath", File(filmDir, "SKILL.md").absolutePath)
                .put("finishScriptPath", File(filmDir, "scripts/finish.py").absolutePath)
                .put("flashCheckScriptPath", File(filmDir, "scripts/flash_check.py").absolutePath)
                .put("depthShotJsPath", File(filmDir, "assets/depthshot.js").absolutePath)
                .put("filesCount", allFiles.size)
                .put("files", JSONArray(allFiles))
                .put("message", "सिनेमैटिक डायरेक्टर व स्टिल-टू-फिल्म स्किल किट तैयार है (${allFiles.size} फ़ाइलें): ${baseDir.absolutePath}")
        }.getOrElse { err ->
            JSONObject()
                .put("ok", false)
                .put("error", "सिनेमैटिक स्किल निर्यात विफल: ${err.message}")
        }
    }

    /**
     * Exports the full-body 2D horror puppet & unique Character DNA engine (`cinecode-horror-puppet-v10`).
     */
    fun exportHorrorPuppetKitJson(
        context: Context,
        topic: String = "horror-puppet-v10",
        targetDir: String = ""
    ): JSONObject {
        val safeName = CineCodeTopicNaming.sanitizeFileStem(topic.ifBlank { "horror-puppet-v10" }, 48)
        val baseDir = File(
            targetDir.trim().ifBlank { "/sdcard/CineCode-AI/horror_puppet_projects/$safeName" }
        )
        return runCatching {
            val copiedFiles = exportBundledSkillTree(context, "cinecode-horror-puppet-v10", baseDir)
            JSONObject()
                .put("ok", true)
                .put("brand", "CineCode-AI 2D Horror Puppet Studio (v10)")
                .put("projectDir", baseDir.absolutePath)
                .put("skillPath", File(baseDir, "SKILL.md").absolutePath)
                .put("engineScriptPath", File(baseDir, "scripts/horror_engine.py").absolutePath)
                .put("helperJsPath", File(baseDir, "scripts/helper.js").absolutePath)
                .put("filesCount", copiedFiles.size)
                .put("files", JSONArray(copiedFiles))
                .put("message", "फुल-बॉडी 2D हॉरर पपेट व Character DNA किट तैयार है (${copiedFiles.size} फ़ाइलें): ${baseDir.absolutePath}")
        }.getOrElse { err ->
            JSONObject()
                .put("ok", false)
                .put("error", "हॉरर पपेट किट निर्यात विफल: ${err.message}")
        }
    }

    /**
     * Exports the Vintage Dossier Crime Documentary studio kit (`elements/`, `overlays/`, `textures/`,
     * `SKILL.md`, and 8-minute investigative script master prompt).
     */
    fun exportCrimeDocKitJson(
        context: Context,
        topic: String = "crime-doc-case",
        targetDir: String = ""
    ): JSONObject {
        val safeName = CineCodeTopicNaming.sanitizeFileStem(topic.ifBlank { "crime-doc-case" }, 48)
        val baseDir = File(
            targetDir.trim().ifBlank { "/sdcard/CineCode-AI/crime_doc_projects/$safeName" }
        )
        return runCatching {
            val copiedFiles = exportBundledSkillTree(context, "crime-doc-dossier-studio", baseDir)
            JSONObject()
                .put("ok", true)
                .put("brand", "CineCode-AI Crime Doc Dossier Studio")
                .put("projectDir", baseDir.absolutePath)
                .put("skillPath", File(baseDir, "SKILL.md").absolutePath)
                .put("scriptPromptPath", File(baseDir, "references/crime-story-script-master-prompt.md").absolutePath)
                .put("filesCount", copiedFiles.size)
                .put("files", JSONArray(copiedFiles))
                .put("message", "क्राइम डॉक्यूमेंट्री विंटेज डोज़ियर किट तैयार है (${copiedFiles.size} फ़ाइलें): ${baseDir.absolutePath}")
        }.getOrElse { err ->
            JSONObject()
                .put("ok", false)
                .put("error", "क्राइम डॉक्यूमेंट्री किट निर्यात विफल: ${err.message}")
        }
    }

    /**
     * Renders a 2D animated Desi Horror Kahani video inside a Topic-named workspace using `hk_render.py`
     * with live updates in [MyraaVisualTimelineTracker], clean visual frames (`burnCaptions=false` default),
     * MP4 `-metadata title=<Topic>`, and auto-save to `Downloads/CineCode-AI/`.
     */
    suspend fun renderDesiHorrorStoryJson(
        context: Context,
        topic: String = "",
        voiceoverPath: String? = null,
        formatOverride: String? = null,
        burnCaptions: Boolean = false,
        draft: Boolean = false,
        targetDir: String = ""
    ): JSONObject = withContext(Dispatchers.IO) {
        val resolvedTopic = CineCodeTopicNaming.resolveTopicTitle(
            explicitTopic = topic,
            planTitle = "देसी हॉरर कहानी"
        )
        val fmtSpec = if (!formatOverride.isNullOrBlank()) {
            MyraaVideoTools.VideoAspectFormat.parse(formatOverride)
        } else {
            MyraaVideoTools.VideoAspectFormat.SHORTS_9_16
        }
        val workRoot = targetDir.trim().takeIf { it.isNotEmpty() }?.let { File(it).apply { mkdirs() } }
            ?: CineCodeTopicNaming.topicWorkDir(File("/sdcard/CineCode-AI/horror_projects"), resolvedTopic)
        val skillDir = File(workRoot, "horror_engine")
        val voiceFile = (voiceoverPath?.trim()?.takeIf { it.isNotBlank() } ?: MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE)
            .let { File(it) }

        if (!voiceFile.exists()) {
            exportBundledSkillTree(context, "desi-horror-kahani-video", skillDir)
            return@withContext JSONObject()
                .put("ok", false)
                .put("needsVoiceover", true)
                .put("skillDir", skillDir.absolutePath)
                .put("error", "वॉयसओवर फ़ाइल नहीं मिली: ${voiceFile.absolutePath}। कृपया अपनी आवाज़/KikiVoice ऑडियो जोड़ें।")
        }

        val totalEstSec = if (draft) 15.0 else 45.0
        MyraaVisualTimelineTracker.startSession(
            topic = resolvedTopic,
            format = fmtSpec.id,
            totalDurationSec = totalEstSec,
            initialBlocks = listOf(
                MyraaVisualTimelineTracker.TimelineBlock(
                    id = "horror_vid",
                    track = MyraaVisualTimelineTracker.TrackType.VIDEO_CUT,
                    title = "2D हॉरर दृश्य",
                    detail = "पात्र व कमरा एनिमेशन",
                    startSec = 0.0,
                    endSec = totalEstSec,
                    badge = fmtSpec.id,
                    status = MyraaVisualTimelineTracker.BlockStatus.ACTIVE
                ),
                MyraaVisualTimelineTracker.TimelineBlock(
                    id = "horror_vo",
                    track = MyraaVisualTimelineTracker.TrackType.AUDIO_VOICE,
                    title = "वॉयसओवर सिंक",
                    detail = voiceFile.name,
                    startSec = 0.0,
                    endSec = totalEstSec,
                    badge = "VO",
                    status = MyraaVisualTimelineTracker.BlockStatus.PENDING
                ),
                MyraaVisualTimelineTracker.TimelineBlock(
                    id = "horror_bgm",
                    track = MyraaVisualTimelineTracker.TrackType.BGM_DUCK,
                    title = "हॉरर ड्रोन + SFX",
                    detail = "स्केयर स्टिंगर व साउंड",
                    startSec = 0.0,
                    endSec = totalEstSec,
                    badge = "-14 LUFS",
                    status = MyraaVisualTimelineTracker.BlockStatus.PENDING
                )
            )
        )

        return@withContext try {
            MyraaVisualTimelineTracker.pushStep(
                progress = 0.14f,
                currentActionLabel = "2D देसी हॉरर इंजन व फ़ॉन्ट सेटअप",
                iconTag = "CUT",
                logMessage = "2D देसी हॉरर इंजन व फ़ॉन्ट तैयार किए जा रहे हैं"
            )
            exportBundledSkillTree(context, "desi-horror-kahani-video", skillDir)

            val storyFile = File(workRoot, "story.json")
            val modernCfg = ModernHorrorPlugin.getConfig(context)
            if (!storyFile.exists()) {
                val starterJson = File(skillDir, "examples/sample_story.json").takeIf { it.exists() }?.readText()
                val storyObj = if (starterJson != null) JSONObject(starterJson) else JSONObject()
                storyObj.put("voiceover", voiceFile.absolutePath)
                storyObj.put("captions", burnCaptions)
                storyObj.put("aspect", fmtSpec.id)
                storyObj.put("title", resolvedTopic)
                ModernHorrorPlugin.applyToStoryJson(storyObj, modernCfg)
                storyFile.writeText(storyObj.toString(2))
            } else {
                runCatching {
                    val existingObj = JSONObject(storyFile.readText())
                    ModernHorrorPlugin.applyToStoryJson(existingObj, modernCfg)
                    storyFile.writeText(existingObj.toString(2))
                }
            }

            val previewOut = File(workRoot, "preview.jpg")
            val pyBin = resolveTermuxPython()
            val renderPy = File(skillDir, "scripts/hk_render.py")
            val hfTokenEnv = HybridHorrorAiEngine.loadHfToken(context)
                ?.takeIf { it.isNotBlank() }
                ?.let { mapOf("HF_TOKEN" to it) }
                ?: emptyMap()

            MyraaVisualTimelineTracker.pushStep(
                progress = 0.35f,
                currentActionLabel = "2D दृश्य व ईविल-स्वैप प्रीव्यू (${fmtSpec.id})",
                iconTag = "ZOOM",
                logMessage = "पात्र व कमरा प्रीव्यू तैयार किया जा रहा है"
            )
            runProcessLines(
                listOf(pyBin, renderPy.absolutePath, storyFile.absolutePath, "--preview") +
                    (if (burnCaptions) listOf("--captions") else listOf("--no-captions")) +
                    listOf("--out", previewOut.absolutePath),
                workRoot
            )

            val thumbPath = if (previewOut.exists()) {
                val dstThumb = File(workRoot, "live_horror_thumb.jpg")
                runCatching { previewOut.copyTo(dstThumb, overwrite = true); dstThumb.absolutePath }.getOrNull()
            } else null

            MyraaVisualTimelineTracker.updateBlockStatus("horror_vid", MyraaVisualTimelineTracker.BlockStatus.DONE, thumbPath = thumbPath)
            MyraaVisualTimelineTracker.updateBlockStatus("horror_vo", MyraaVisualTimelineTracker.BlockStatus.ACTIVE)
            MyraaVisualTimelineTracker.updateBlockStatus("horror_bgm", MyraaVisualTimelineTracker.BlockStatus.ACTIVE)
            MyraaVisualTimelineTracker.pushStep(
                progress = 0.62f,
                currentActionLabel = when {
                    modernCfg.aiMotionVideoEnabled && !modernCfg.offlineFallbackOnly && burnCaptions ->
                        "रेंडर: AI फुल-बॉडी एनीमेशन + लिप-सिंक + वॉयस मर्ज (कैप्शन)"
                    modernCfg.aiMotionVideoEnabled && !modernCfg.offlineFallbackOnly ->
                        "रेंडर: AI फुल-बॉडी एनीमेशन + लिप-सिंक व स्मार्ट मर्ज"
                    burnCaptions -> "रेंडर: हॉरर ड्रोन + वॉयस (कैप्शन चालू)"
                    else -> "रेंडर: हॉरर ड्रोन + वॉयस (साफ़ फ़्रेम)"
                },
                iconTag = "AUDIO",
                logMessage = "48kHz वॉयस-सिंक, ड्रोन व साउंड इफ़ेक्ट रेंडर जारी",
                thumbPath = thumbPath
            )

            val safeStem = CineCodeTopicNaming.sanitizeFileStem(resolvedTopic)
            val draftTag = if (draft) "_Draft" else ""
            val outFile = File(workRoot, "${safeStem}_Horror${draftTag}_CineCode-AI.mp4")
            val cmd = mutableListOf(
                pyBin, renderPy.absolutePath, storyFile.absolutePath,
                "--workers", "2",
                "--aspect", fmtSpec.id,
                "--title", resolvedTopic,
                if (burnCaptions) "--captions" else "--no-captions",
                "--out", outFile.absolutePath
            )
            if (draft) cmd += listOf("--max-seconds", "120")

            val (exitCode, logs) = runProcessLines(cmd, workRoot, extraEnv = hfTokenEnv)
            if (exitCode != 0 || !outFile.exists()) {
                val errLine = logs.lastOrNull { it.isNotBlank() } ?: "Python Pillow/NumPy या FFmpeg त्रुटि (exit=$exitCode)"
                MyraaVisualTimelineTracker.finishSession(
                    ok = false,
                    summaryMessage = "हॉरर वीडियो रेंडर असफल: $errLine",
                    thumbPath = thumbPath
                )
                return@withContext JSONObject()
                    .put("ok", false)
                    .put("error", "हॉरर 2D वीडियो रेंडर नहीं हो सका: $errLine")
                    .put("hint", "सुनिश्चित करें कि Termux में python-pillow, python-numpy और ffmpeg इंस्टॉल हैं।")
            }

            val savedUri = ai.antigem.ui.components.ImageDownloadHelper.saveVideoToDownloads(
                context = context,
                source = outFile.absolutePath,
                title = resolvedTopic
            )?.toString().orEmpty()

            CineCodeTopicNaming.writeProjectBundleManifest(
                projectDir = workRoot,
                topic = resolvedTopic,
                format = fmtSpec.id,
                outputMp4Path = outFile.absolutePath,
                downloadsUri = savedUri,
                sources = listOf(storyFile.absolutePath),
                voiceoverPath = voiceFile.absolutePath,
                planPath = storyFile.absolutePath,
                notes = "desi_horror_2d | cleanFrames=${!burnCaptions}"
            )

            MyraaVisualTimelineTracker.finishSession(
                ok = true,
                outputMp4Path = outFile.absolutePath,
                downloadsUri = savedUri,
                summaryMessage = "हॉरर वीडियो तैयार: ${outFile.name}",
                thumbPath = thumbPath
            )

            JSONObject()
                .put("ok", true)
                .put("brand", "CineCode Desi Horror Studio · Shriram Nag")
                .put("topic", resolvedTopic)
                .put("format", fmtSpec.id)
                .put("cleanFrames", !burnCaptions)
                .put("outputPath", outFile.absolutePath)
                .put("downloadsUri", savedUri)
                .put("storyJsonPath", storyFile.absolutePath)
                .put("message", "हॉरर कहानी वीडियो तैयार! Downloads/CineCode-AI में '${outFile.name}' के नाम से सेव।")
        } catch (e: Exception) {
            MyraaVisualTimelineTracker.finishSession(
                ok = false,
                summaryMessage = "हॉरर रेंडर त्रुटि: ${e.message}"
            )
            JSONObject().put("ok", false).put("error", e.message ?: "Horror render failed")
        }
    }

    private fun resolveTermuxPython(): String {
        val termuxPy = File("/data/data/ai.antigem/files/usr/bin/python3")
        return if (termuxPy.canExecute()) termuxPy.absolutePath else "python3"
    }

    private fun runProcessLines(
        cmd: List<String>,
        cwd: File,
        extraEnv: Map<String, String> = emptyMap()
    ): Pair<Int, List<String>> {
        val pb = ProcessBuilder(cmd).directory(cwd).redirectErrorStream(true)
        pb.environment().putIfAbsent("PATH", "/data/data/ai.antigem/files/usr/bin:/system/bin")
        extraEnv.forEach { (k, v) -> if (v.isNotBlank()) pb.environment()[k] = v }
        val proc = pb.start()
        val lines = proc.inputStream.bufferedReader().readLines()
        val code = proc.waitFor()
        return code to lines
    }

    private fun resolveDefaultSkillPath(raw: String): String {
        val q = raw.trim().lowercase(Locale.ROOT)
        return when {
            q.isBlank() -> "cinecode-motion-best-practices/SKILL.md"
            q.contains("crime") || q.contains("dossier") || q.contains("क्राइम") || q.contains("अपराध") || q.contains("डोज़ियर") ->
                if (q.contains("script") || q.contains("prompt") || q.contains("स्क्रिप्ट")) {
                    "crime-doc-dossier-studio/references/crime-story-script-master-prompt.md"
                } else {
                    "crime-doc-dossier-studio/SKILL.md"
                }
            q.contains("puppet") || q.contains("character dna") || q.contains("पपेट") ->
                "cinecode-horror-puppet-v10/SKILL.md"
            q.contains("horror") || q.contains("bhoot") || q.contains("darawni") ||
                q.contains("हॉरर") || q.contains("भूत") || q.contains("डरावनी") ->
                if (q.contains("prompt") || q.contains("script")) {
                    "desi-horror-kahani-video/references/horror-script-master-prompt.md"
                } else {
                    "desi-horror-kahani-video/SKILL.md"
                }
            q.contains("arushi") || q.contains("voice") || q.contains("आरुषि") ->
                "arushi-voice-assistant/SKILL.md"
            q.contains("still-to-film") || q.contains("still to film") || q.contains("parallax") ||
                q.contains("depth") || q.contains("पैरालैक्स") || q.contains("फोटो से वीडियो") ->
                when {
                    q.contains("finish") || q.contains("grade") -> "cinematic-still-to-film/references/finishing.md"
                    q.contains("pipeline") -> "cinematic-still-to-film/references/pipeline.md"
                    else -> "cinematic-still-to-film/SKILL.md"
                }
            q.contains("cinematic") || q.contains("shot") || q.contains("camera") ||
                q.contains("सिनेमैटिक") || q.contains("शॉट") ->
                when {
                    q.contains("move") -> "cinematic-shot-director/references/moves.md"
                    q.contains("cheat") -> "cinematic-shot-director/references/cheat-sheets.md"
                    q.contains("time") || q.contains("space") || q.contains("beat") -> "cinematic-shot-director/references/time-and-space.md"
                    q.contains("template") -> "cinematic-shot-director/references/templates.md"
                    else -> "cinematic-shot-director/SKILL.md"
                }
            else -> raw.trim()
        }
    }

    fun listBundledSkillsJson(context: Context): JSONObject {
        val items = JSONArray()
        runCatching {
            val top = context.assets.list(ASSET_DIR).orEmpty().sorted()
            for (name in top) items.put(name)
        }
        return JSONObject()
            .put("ok", true)
            .put("brand", "CineCode Motion Studio Skills")
            .put("count", items.length())
            .put("skills", items)
    }

    fun readBundledSkillJson(context: Context, relativePath: String): JSONObject {
        val clean = relativePath.trim().trimStart('/').replace("..", "")
        return runCatching {
            val text = context.assets.open("$ASSET_DIR/$clean").use {
                it.readBytes().toString(StandardCharsets.UTF_8)
            }
            JSONObject()
                .put("ok", true)
                .put("path", clean)
                .put("content", text.take(4500))
        }.getOrElse {
            JSONObject().put("ok", false).put("error", "मोशन स्किल नहीं मिली: $clean")
        }
    }

    fun listPresetsJson(): JSONObject {
        val arr = JSONArray()
        for (p in MotionPreset.entries) {
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("format", p.defaultFormat.id)
                    .put("speed", p.speed)
                    .put("zoom", p.zoomFactor)
                    .put("description", p.description)
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("brand", "CineCode Motion Studio · MYRAA")
            .put("presets", arr)
    }

    // ---- Pure JVM-testable template generators ----

    fun buildPackageJson(slug: String): String = """
        {
          "name": "$slug",
          "version": "1.0.0",
          "description": "Auto-generated CineCode Motion Studio project (by Shriram Nag)",
          "scripts": {
            "render": "remotion render src/index.ts MainVideo out/final.mp4"
          },
          "dependencies": {
            "react": "^18.3.1",
            "react-dom": "^18.3.1",
            "remotion": "^4.0.0"
          }
        }
    """.trimIndent()

    fun buildRootTsx(format: MyraaVideoTools.VideoAspectFormat): String = """
        import React from 'react';
        import {Composition} from 'remotion';
        import {CineCodeScene} from './CineCodeScene';

        export const RemotionRoot: React.FC = () => {
          return (
            <Composition
              id="MainVideo"
              component={CineCodeScene}
              durationInFrames={1350}
              fps={30}
              width={${format.width}}
              height={${format.height}}
            />
          );
        };
    """.trimIndent()

    fun buildReactCompositionTsx(
        topic: String,
        format: MyraaVideoTools.VideoAspectFormat,
        preset: MotionPreset
    ): String = """
        import React from 'react';
        import {AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig} from 'remotion';

        // Clean visual frame (no burned-in subtitles) — CineCode Motion Studio (Shriram Nag)
        export const CineCodeScene: React.FC = () => {
          const frame = useCurrentFrame();
          const {fps} = useVideoConfig();
          const scale = spring({frame, fps, config: {damping: 16}, from: 1.0, to: ${preset.zoomFactor}});
          const opacity = interpolate(frame, [0, 15], [0, 1], {extrapolateRight: 'clamp'});
          return (
            <AbsoluteFill style={{backgroundColor: '#0B1120', opacity, transform: `scale(${'$'}{scale})`}}>
              {/* Topic: $topic · ${format.width}x${format.height} · Clean Visual Layer */}
            </AbsoluteFill>
          );
        };
    """.trimIndent()
}
