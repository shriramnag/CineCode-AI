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
        );

        companion object {
            fun parse(raw: String?): MotionPreset {
                val k = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return when {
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
            "list_skills", "skills" -> listBundledSkillsJson(context)
            "get_skill", "read_skill" -> readBundledSkillJson(context, skillName.ifBlank { "cinecode-motion-best-practices/SKILL.md" })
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
            // No raw clips found -> create clean narration blueprint & React Motion template guide cleanly!
            val blueprint = MyraaVideoTools.buildNarrationBlueprint(
                topic = topic.ifBlank { "@MahaPauranik ऑटो वीडियो" },
                durationSec = if (fmtSpec == MyraaVideoTools.VideoAspectFormat.LONG_16_9) 240 else 45,
                format = fmtSpec
            )
            return JSONObject()
                .put("ok", true)
                .put("needsSourceVideo", true)
                .put("brand", "CineCode Motion Studio · MYRAA")
                .put("preset", preset.id)
                .put("format", fmtSpec.id)
                .put("blueprint", blueprint.toJson())
                .put("message", "फोन या प्रोजेक्ट फ़ोल्डर में कोई वीडियो क्लिप नहीं मिला। कृपया क्लिप जोड़ें या Google Flow से बनाकर बोलें — मोशन ब्लूप्रिंट तैयार है।")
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
        ).apply { mkdirs() }

        val copiedFiles = ArrayList<String>()
        fun copyAssetTree(assetPath: String, destDir: File) {
            val children = context.assets.list(assetPath).orEmpty()
            if (children.isEmpty()) {
                // Leaf file
                destDir.parentFile?.mkdirs()
                context.assets.open(assetPath).use { input ->
                    destDir.outputStream().use { out -> input.copyTo(out) }
                }
                copiedFiles.add(destDir.relativeTo(baseDir).path)
            } else {
                destDir.mkdirs()
                for (child in children) {
                    copyAssetTree("$assetPath/$child", File(destDir, child))
                }
            }
        }

        return runCatching {
            copyAssetTree("$ASSET_DIR/talking-head-motion-graphics", baseDir)
            val arr = JSONArray()
            copiedFiles.forEach { arr.put(it) }
            JSONObject()
                .put("ok", true)
                .put("brand", "CineCode-AI Talking-Head Motion Studio (Shriram Nag)")
                .put("projectDir", baseDir.absolutePath)
                .put("filesCount", copiedFiles.size)
                .put("files", arr)
                .put("message", "टॉकिंग-हेड वीडियो एडिटिंग स्किल व टेम्पलेट तैयार है (${copiedFiles.size} फ़ाइलें): ${baseDir.absolutePath}")
        }.getOrElse { err ->
            JSONObject()
                .put("ok", false)
                .put("error", "टॉकिंग-हेड स्किल निर्यात विफल: ${err.message}")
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
