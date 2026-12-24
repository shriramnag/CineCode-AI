package ai.antigem.myraa

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Interactive Multi-Skill Video Style Picker & Mood-Matched Production Plan Generator.
 *
 * Allows users (online or offline) to tick one or more bundled editing skills
 * (Horror, MahaPauranik, Cinematic Shot Director, Still-to-Film, Talking-Head,
 * Kinetic Shorts, Tech Demo, Documentary) and generate a cohesive, beat-locked,
 * clean-frame (no burned subtitles) production plan + 6-layer camera prompts +
 * FFmpeg film-finish parameters.
 */
object CineCodeVideoStylePicker {

    enum class ExecutionMode(val id: String, val labelHi: String) {
        AUTO("auto", "ऑटो (ऑनलाइन/ऑफ़लाइन)"),
        ONLINE("online", "ऑनलाइन (Google Flow / AI)"),
        OFFLINE("offline", "ऑफ़लाइन (Termux FFmpeg / Qwen)")
    }

    enum class AspectChoice(val id: String, val width: Int, val height: Int, val labelHi: String) {
        SHORTS_9_16("9:16", 1080, 1920, "9:16 Shorts (1080×1920)"),
        LONG_16_9("16:9", 1920, 1080, "16:9 Long (1920×1080)")
    }

    enum class VoiceChoice(val id: String, val labelHi: String) {
        SHRIRAM_CLONE("shriram_clone", "श्रीराम क्लोन्ड आवाज़ (Shriram original voice)"),
        MULTI_CHARACTER("multi_character", "बहु-पात्र हिंदी संवाद"),
        NARRATOR_HINDI("narrator_hindi", "गंभीर कथावाचक (Hindi)")
    }

    data class StyleSkillOption(
        val id: String,
        val labelHi: String,
        val descriptionHi: String,
        val assetSkillPath: String,
        val defaultBpm: Int,
        val defaultShotGrade: String,
        val recommendedMoves: List<String>,
        val invariants: String,
        val tags: List<String>
    )

    data class ShotSpec(
        val index: Int,
        val label: String,
        val startSec: Double,
        val durationSec: Double,
        val cameraMove: String,
        val prompt: String
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("index", index)
            .put("label", label)
            .put("startSec", startSec)
            .put("durationSec", durationSec)
            .put("cameraMove", cameraMove)
            .put("prompt", prompt)
    }

    data class VideoStyleSelection(
        val selectedSkillIds: Set<String>,
        val topicOrScript: String,
        val mode: ExecutionMode = ExecutionMode.AUTO,
        val aspect: AspectChoice = AspectChoice.SHORTS_9_16,
        val voice: VoiceChoice = VoiceChoice.SHRIRAM_CLONE,
        val durationSec: Int = 45,
        val bpmOverride: Int? = null,
        val burnSubtitles: Boolean = false
    )

    data class ProductionPlan(
        val topic: String,
        val mode: ExecutionMode,
        val aspect: AspectChoice,
        val voice: VoiceChoice,
        val moodTitleHi: String,
        val selectedSkillIds: List<String>,
        val skillsToLoad: List<String>,
        val bpm: Int,
        val beatSeconds: Double,
        val barSeconds: Double,
        val finishShotGradeArgs: String,
        val burnSubtitles: Boolean,
        val shots: List<ShotSpec>,
        val qaChecklistHi: List<String>
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("brand", "CineCode-AI Video Style Picker Studio")
            .put("topic", topic)
            .put("mode", mode.id)
            .put("aspect", aspect.id)
            .put("resolution", "${aspect.width}x${aspect.height}")
            .put("voice", voice.id)
            .put("moodTitleHi", moodTitleHi)
            .put("selectedSkills", JSONArray(selectedSkillIds))
            .put("skillsToLoad", JSONArray(skillsToLoad))
            .put("bpm", bpm)
            .put("beatSeconds", beatSeconds)
            .put("barSeconds", barSeconds)
            .put("finishShotGradeArgs", finishShotGradeArgs)
            .put("burnSubtitles", burnSubtitles)
            .put("shots", JSONArray().apply { shots.forEach { put(it.toJson()) } })
            .put("qaChecklistHi", JSONArray(qaChecklistHi))

        fun toHindiPromptSummary(): String = buildString {
            appendLine("🎬 माहौल: $moodTitleHi")
            appendLine("⚙️ मोड: ${mode.labelHi} | फ़ॉर्मेट: ${aspect.labelHi} | BPM: $bpm")
            appendLine("🎙️ आवाज़: ${voice.labelHi} | सबटाइटल: ${if (burnSubtitles) "चालू" else "बंद (साफ़ फ़्रेम)"}")
            appendLine("🎨 FFmpeg कलर ग्रेड: $finishShotGradeArgs")
            appendLine("📋 शॉट सूची (${shots.size} शॉट्स):")
            shots.forEach { s ->
                appendLine("  ${s.index}. [${String.format(Locale.ROOT, "%.2f", s.startSec)}s] ${s.label} — ${s.cameraMove}")
            }
        }.trim()
    }

    val AVAILABLE_SKILLS: List<StyleSkillOption> = listOf(
        StyleSkillOption(
            id = "desi_horror",
            labelHi = "देसी हॉरर कहानी व 2D एनिमेशन",
            descriptionHi = "डरावने देसी पात्र, कोहरा, धीमा सस्पेंस, और लाल/ठंडा शैडो लुक।",
            assetSkillPath = "desi-horror-kahani-video/SKILL.md",
            defaultBpm = 88,
            defaultShotGrade = "sat=0.78,contrast=1.18,rm=-0.04,bm=0.06",
            recommendedMoves = listOf(
                "Locked-off static frame holding tension",
                "Slow dolly push-in from medium to close-up eyes",
                "Creeping corridor track toward ajar wooden door",
                "Sudden tight reaction cut held steady, zero orbit"
            ),
            invariants = "Character face, clothes, and hand holding flashlight remain identical; cold cyan rim light, dark fog, no text overlays.",
            tags = listOf("horror", "suspense")
        ),
        StyleSkillOption(
            id = "mahapauranik",
            labelHi = "महापौराणिक 3D Flow Studio (@MahaPauranik)",
            descriptionHi = "360p क्रेडिट-सेवर Google Flow, कंसिस्टेंसी बाइबिल, हाइब्रिड KikiVoice लिप-सिंक, मंत्र/BGM व मिनिमल-कट एडिटिंग।",
            assetSkillPath = "mahapauranik-flow-studio/SKILL.md",
            defaultBpm = 96,
            defaultShotGrade = "sat=1.08,contrast=1.10,rh=0.05,gh=0.02,bs=-0.02",
            recommendedMoves = listOf(
                "Slow pedestal rise revealing divine architecture",
                "Steady majestic push-in across warm diya-lit hall",
                "Gentle low-angle tilt up following radiant silhouette",
                "Locked-off heroic tableau with drifting dust motes"
            ),
            invariants = "Sacred attire, golden oil-lamp lighting, respectful iconography, clean visual frame with zero burned-in captions.",
            tags = listOf("mythology", "devotional")
        ),
        StyleSkillOption(
            id = "cinematic_director",
            labelHi = "सिनेमैटिक शॉट डायरेक्टर (22 कैमरा मूव्स)",
            descriptionHi = "6-लेयर सटीक कैमरा प्रॉम्प्ट, Start→End निर्देश और BPM बीट-ग्रिड कट।",
            assetSkillPath = "cinematic-shot-director/SKILL.md",
            defaultBpm = 120,
            defaultShotGrade = "sat=0.95,contrast=1.12,rm=-0.02,rh=0.03,bm=0.02",
            recommendedMoves = listOf(
                "Eye-level medium shot, slow dolly push-in, steady speed",
                "Lateral truck left behind foreground depth layer",
                "Gentle crane drop settling on subject hands",
                "Locked-off establishing wide held for one full bar"
            ),
            invariants = "Single dominant camera move per shot, consistent screen direction, steady speed, no accidental zoom or orbit.",
            tags = listOf("cinematic", "director")
        ),
        StyleSkillOption(
            id = "still_to_film",
            labelHi = "स्टिल-टू-फ़िल्म 2.5D पैरालैक्स व फ़िल्म फ़िनिश",
            descriptionHi = "फ़ोटो से असली डेप्थ मूवमेंट, FFmpeg कलर मैच, हल्का ग्रेन, विग्नेट व फ्लैश-चेक।",
            assetSkillPath = "cinematic-still-to-film/SKILL.md",
            defaultBpm = 110,
            defaultShotGrade = "sat=0.92,contrast=1.14,rs=-0.02,bs=0.03,rh=0.04",
            recommendedMoves = listOf(
                "Depth-parallax slow push (1.0x -> 1.18x) keeping planar edges flat",
                "Subtle horizontal parallax drift across layered foreground",
                "Gentle pull-back revealing full atmospheric plate",
                "Locked-off living plate with drifting dust/fog particles"
            ),
            invariants = "Stay within plate parallax limits (<10% pan/tilt), subtle film grain and vignette, zero flicker/flashes.",
            tags = listOf("parallax", "finishing")
        ),
        StyleSkillOption(
            id = "talking_head",
            labelHi = "टॉकिंग-हेड रील व शॉर्ट्स",
            descriptionHi = "साफ़ फ़ेस फ्रेमिंग, स्पीच पॉज़ कट्स, और 1.03x हल्का पंच-इन।",
            assetSkillPath = "talking-head-motion-graphics/SKILL.md",
            defaultBpm = 116,
            defaultShotGrade = "sat=1.03,contrast=1.06,rh=0.02",
            recommendedMoves = listOf(
                "Locked-off eye-level talking-head frame",
                "Subtle 1.03x punch-in cut on key emphasis line",
                "Balanced medium close-up holding natural posture",
                "Clean locked-off ending frame for call-to-action"
            ),
            invariants = "Natural skin tones, centered eye-line, crisp voice priority, zero burned subtitles on video frame.",
            tags = listOf("talking_head", "shorts")
        ),
        StyleSkillOption(
            id = "kinetic_shorts",
            labelHi = "काइनेटिक टेक्स्ट / मोशन शॉर्ट्स",
            descriptionHi = "तेज़ यूट्यूब शॉर्ट्स (9:16), ऊर्जावान पेसिंग और क्लीन मोशन कट्स।",
            assetSkillPath = "cinecode-motion-best-practices/SKILL.md",
            defaultBpm = 128,
            defaultShotGrade = "sat=1.06,contrast=1.10",
            recommendedMoves = listOf(
                "Fast crisp push-in landing exactly on beat 1",
                "Clean rhythmic whip-free hard cut on downbeat",
                "Dynamic tight close-up reveal",
                "Steady payoff hold for final musical ring-out"
            ),
            invariants = "High contrast clarity, beat-locked cuts, clean visual frame free of unwanted clutter.",
            tags = listOf("kinetic", "shorts")
        ),
        StyleSkillOption(
            id = "tech_demo",
            labelHi = "टेक डेमो / कोडिंग ट्यूटोरियल",
            descriptionHi = "16:9 साफ़ स्क्रीन प्रेजेंटेशन, फुर्तीले कट्स और क्रिस्प वॉयसओवर।",
            assetSkillPath = "cinecode-motion-best-practices/SKILL.md",
            defaultBpm = 112,
            defaultShotGrade = "sat=1.00,contrast=1.05",
            recommendedMoves = listOf(
                "Locked-off crisp UI frame",
                "Smooth controlled zoom focus onto target code block",
                "Clean slide-free cut to output result screen",
                "Wide summary hold"
            ),
            invariants = "Sharp legible UI pixels, zero film grain over code, neutral balanced colors.",
            tags = listOf("tech", "tutorial")
        ),
        StyleSkillOption(
            id = "documentary_long",
            labelHi = "डॉक्यूमेंट्री / लंबी कहानी (5-चरण 16:9)",
            descriptionHi = "गंभीर नेरेशन, 135-145 wpm रिसर्च स्क्रिप्ट, 2-3s विज़ुअल पेसिंग व सिनेमाई ऑडियो।",
            assetSkillPath = "crime-doc-dossier-studio/references/documentary-5step-director-master.md",
            defaultBpm = 92,
            defaultShotGrade = "sat=0.90,contrast=1.12,rm=-0.01,bm=0.02,rh=0.02",
            recommendedMoves = listOf(
                "Wide establishing locked-off shot breathing for two bars",
                "Slow documentary dolly push revealing key detail",
                "Measured lateral reveal matching narrator cadence",
                "Quiet contemplative pull-back closing frame"
            ),
            invariants = "Natural realistic atmosphere, patient pacing, human narrative flow at -16 LUFS.",
            tags = listOf("documentary", "story")
        ),
        StyleSkillOption(
            id = "horror_puppet_v10",
            labelHi = "फुल-बॉडी 2D हॉरर पपेट व यूनीक DNA (v10)",
            descriptionHi = "हाथ-पैर हिलते कटआउट पपेट, भारतीय कमरे, हर कहानी में नए चेहरे और 30fps लिप-सिंक।",
            assetSkillPath = "cinecode-horror-puppet-v10/SKILL.md",
            defaultBpm = 86,
            defaultShotGrade = "sat=0.80,contrast=1.16,rm=-0.03,bm=0.05",
            recommendedMoves = listOf(
                "Full-body 3/4 cutout puppet walking slowly through textured Indian room",
                "Locked-off medium wide showing trembling hands holding prop",
                "Brief 2s dramatic close-up reaction cut on audio peak",
                "Steady creeping dolly reveal toward dark doorway"
            ),
            invariants = "Unique per-story Procedural Character DNA (never repeat faces), 100% pure 2D puppet animation, zero burned subtitles.",
            tags = listOf("horror", "puppet", "2d")
        ),
        StyleSkillOption(
            id = "crime_doc",
            labelHi = "क्राइम डॉक्यूमेंट्री व विंटेज डोज़ियर",
            descriptionHi = "8-मिनट जाँच स्क्रिप्ट + चारकोल डेस्क, Polaroid, 35mm, रेड-थ्रेड बोर्ड और तथ्य-जाँच।",
            assetSkillPath = "crime-doc-dossier-studio/SKILL.md",
            defaultBpm = 94,
            defaultShotGrade = "sat=0.72,contrast=1.18,rs=-0.03,rh=0.04,bm=0.02",
            recommendedMoves = listOf(
                "Slow detective-desk push-in onto pinned Polaroid case file",
                "Tactile lateral slide across red-thread evidence board",
                "Subtle typewriter-synced hold on newsprint clipping",
                "Locked-off noir wide framed with heavy black vignette"
            ),
            invariants = "Charcoal #252525 desk, red accent only, sepia archival look, factual research sources verified, clean frames without captions.",
            tags = listOf("crime", "documentary", "dossier")
        ),
        StyleSkillOption(
            id = "business_doc",
            labelHi = "बिज़नेस व फ़ाइनेंस डॉक्यूमेंट्री (PAISAWALA)",
            descriptionHi = "10 आइडिया, वेरिफ़ाइड रिसर्च, 110-130 wpm हिंदी स्क्रिप्ट व 2D इलस्ट्रेटेड बिज़नेस सीन (L001 ट्रैकर)।",
            assetSkillPath = "crime-doc-dossier-studio/references/business-documentary-master-prompt.md",
            defaultBpm = 104,
            defaultShotGrade = "sat=0.96,contrast=1.08,rh=0.03,gh=0.02,bs=-0.02",
            recommendedMoves = listOf(
                "Steady 2D illustrated push-in across Indian market or factory growth scene",
                "Clean lateral reveal linking founder decision to chart metric",
                "Measured medium shot in boardroom holding documentary pacing",
                "Warm vintage wide closing frame on brand legacy"
            ),
            invariants = "Consistent 2D illustrated business documentary style, zero skipped/repeated script lines (L001+), verified facts only, no watermarks.",
            tags = listOf("business", "finance", "documentary")
        ),
        StyleSkillOption(
            id = "horror_folklore_studio",
            labelHi = "भारतीय लोक-कथा व वायरल हॉरर स्टूडियो",
            descriptionHi = "25 देसी लोक-मान्यता टॉपिक, सीरीज़ रोडमैप, Quality Inspector (0-100), Character Bible व SEO।",
            assetSkillPath = "desi-horror-kahani-video/references/02-viral-horror-full-studio-master.md",
            defaultBpm = 84,
            defaultShotGrade = "sat=0.76,contrast=1.20,rm=-0.04,bm=0.06",
            recommendedMoves = listOf(
                "Atmosphere-first village night establishing shot holding dread",
                "Slow folklore taboo reveal near peepal tree or dark well",
                "Tense 2D painted close-up with sharp rim light",
                "Cliffhanger locked-off frame holding eerie silence"
            ),
            invariants = "Genuine Indian folklore only, bold character names in prompts, 2D Indian animated movie style, clean frames without captions.",
            tags = listOf("horror", "folklore", "seo")
        ),
        StyleSkillOption(
            id = "animation_16_styles",
            labelHi = "16 मुफ़्त 3D/2D एनीमेशन शैलियाँ व 6-फ़ेज़ स्टूडियो",
            descriptionHi = "16 वायरल एनीमेशन स्टाइल, ब्रांड डिज़ाइन सिस्टम, रेफरेंस स्टाइल क्लोनर और QA चेकलिस्ट।",
            assetSkillPath = "cinecode-motion-best-practices/references/cinecode-16-animation-styles-pack.md",
            defaultBpm = 114,
            defaultShotGrade = "sat=1.02,contrast=1.08",
            recommendedMoves = listOf(
                "Locked-off styled establishing shot matching selected animation bible",
                "Smooth deterministic camera push synced to narration beats",
                "Layered depth reveal across clean stylized environment",
                "Crisp payoff hold ready for film-finish check"
            ),
            invariants = "Follow selected CineCode-AI style bible strictly, zero stolen creator assets, free local tools only, -14 LUFS audio.",
            tags = listOf("3d", "2d", "styles")
        ),
        StyleSkillOption(
            id = "indian_mythology_puppet",
            labelHi = "भारतीय पौराणिक शैडो-पपेट स्टूडियो (Tholu Bommalata)",
            descriptionHi = "पारंपरिक बैकलिट शैडो-पपेट एनीमेशन, 20 पौराणिक SFX (शंख/डमरू/ढोलक/तानपूरा) और गोल्डन क्लॉथ टेक्सचर।",
            assetSkillPath = "indian-mythology-puppet-studio/SKILL.md",
            defaultBpm = 90,
            defaultShotGrade = "sat=1.14,contrast=1.16,rh=0.08,gh=0.04,bs=-0.05",
            recommendedMoves = listOf(
                "Warm backlit cloth wide tableau with articulated shadow-puppet silhouettes",
                "Measured sideways puppet walk synchronized to dholak and temple-bell beats",
                "Heroic leaping arc across glowing parchment sky toward radiant sun disc",
                "Sacred diya-lit locked-off closing frame holding devotional awe"
            ),
            invariants = "Authentic Tholu Bommalata pierced leather shadow-puppet silhouettes, warm saffron/gold backlit cloth glow, respectful Hindu iconography, clean frames with zero burned subtitles.",
            tags = listOf("mythology", "puppet", "shadow", "2d")
        ),
        StyleSkillOption(
            id = "cinecode_animestudio",
            labelHi = "AnimeStudio 2D/2.5D कार्टून व IK रिग इंजन (Android+Desktop)",
            descriptionHi = "विवरण से IK/फ़िज़िक्स रिग वाले कार्टून/एनीमे पात्र (`toon.json`), JSON सीन, SVG/PSD इम्पोर्ट और लिप-सिंक।",
            assetSkillPath = "cinecode-animestudio-studio/animestudio/SKILL.md",
            defaultBpm = 118,
            defaultShotGrade = "sat=1.06,contrast=1.08,rh=0.02,bm=0.01",
            recommendedMoves = listOf(
                "Clean 2D vector establishing shot with layered parallax background sets",
                "Deterministic IK walk-cycle pan tracking cartoon character smoothly",
                "Expressive close-up reaction cut synced to viseme lip-sync cues",
                "Crisp anime-style kinetic action hold with secondary hair/cloth physics"
            ),
            invariants = "Deterministic pure SVG rigs (pose = f(document, time)), consistent character DNA in toon.json, zero burned subtitles, MIT upstream attribution preserved.",
            tags = listOf("anime", "cartoon", "svg", "ik", "desktop")
        )
    )

    fun generateProductionPlan(selection: VideoStyleSelection): ProductionPlan {
        val pickedOptions = selection.selectedSkillIds
            .mapNotNull { id -> AVAILABLE_SKILLS.firstOrNull { it.id == id } }
            .ifEmpty { listOf(AVAILABLE_SKILLS.first { it.id == "cinematic_director" }) }

        val primary = pickedOptions.first()
        val hasHorror = pickedOptions.any { it.id == "desi_horror" || it.id == "horror_puppet_v10" }
        val hasCrime = pickedOptions.any { it.id == "crime_doc" }
        val hasPauranik = pickedOptions.any { it.id == "mahapauranik" }
        val hasCinematic = pickedOptions.any { it.id == "cinematic_director" }
        val hasStillToFilm = pickedOptions.any { it.id == "still_to_film" }

        val bpm = (selection.bpmOverride ?: primary.defaultBpm).coerceIn(60, 180)
        val beatSec = 60.0 / bpm
        val barSec = 240.0 / bpm
        val targetDur = selection.durationSec.coerceIn(10, 1800).toDouble()
        val shotCount = (targetDur / (barSec * 2.0)).toInt().coerceIn(3, 6)
        val perShotDur = targetDur / shotCount

        val combinedGrade = when {
            hasCrime ->
                "sat=0.72,contrast=1.18,rs=-0.03,rh=0.04,bm=0.02"
            hasHorror && (hasCinematic || hasStillToFilm) ->
                "sat=0.76,contrast=1.20,rm=-0.04,bm=0.07"
            hasPauranik && (hasCinematic || hasStillToFilm) ->
                "sat=1.08,contrast=1.12,rh=0.06,gh=0.03,bs=-0.02"
            else -> primary.defaultShotGrade
        }

        val topicClean = selection.topicOrScript.trim().ifBlank { "सिनेकोड एआई वीडियो प्रोजेक्ट" }
        val moodTitleHi = pickedOptions.joinToString(" + ") { it.labelHi }

        val movePool = buildList {
            pickedOptions.forEach { addAll(it.recommendedMoves) }
        }.distinct()
        val invariantNote = pickedOptions.joinToString(" ") { it.invariants }

        val beatLabels = listOf(
            "ओपनिंग हुक (Hook)",
            "माहौल स्थापना (Setup)",
            "मुख्य मोड़ (Rising Action)",
            "क्लाइमेक्स (Peak)",
            "अंतिम प्रभाव (Payoff)",
            "समापन (Closing Hold)"
        )

        val shots = (0 until shotCount).map { idx ->
            val start = idx * perShotDur
            val move = movePool[idx % movePool.size]
            val prompt = buildString {
                append("${selection.aspect.id} vertical-safe shot (${selection.aspect.width}x${selection.aspect.height}), ")
                append("beat ${idx + 1}/$shotCount for \"$topicClean\". ")
                append("Camera: $move. ")
                append("Duration: ${String.format(Locale.ROOT, "%.2f", perShotDur)}s (locked to $bpm BPM grid). ")
                append("Must never change: $invariantNote ")
                if (!selection.burnSubtitles) {
                    append("No subtitles, no text overlays, clean visual frame.")
                }
            }
            ShotSpec(
                index = idx + 1,
                label = beatLabels[idx % beatLabels.size],
                startSec = start,
                durationSec = perShotDur,
                cameraMove = move,
                prompt = prompt
            )
        }

        val skillsToLoad = pickedOptions.map { it.assetSkillPath }.distinct()
        val qaChecklist = buildList {
            add("फ़ॉर्मेट सत्यापन: ${selection.aspect.width}x${selection.aspect.height} (${selection.aspect.id})")
            add("साफ़ फ़्रेम जांच: ${if (selection.burnSubtitles) "यूज़र अनुरोध पर सबटाइटल चालू" else "बिना किसी स्क्रीन सबटाइटल के साफ़ वीडियो"}")
            if (hasStillToFilm || hasCinematic) {
                add("FFmpeg फ़िनिश और फ्लैश जांच: finish.py → flash_check.py → contact_sheet.py")
            }
            add("ऑडियो लाउडनेस लक्ष्य: -16 LUFS (${selection.voice.labelHi})")
            if (selection.mode == ExecutionMode.OFFLINE) {
                add("ऑफ़लाइन RAM नियम: FFmpeg से पहले स्थानीय llama.cpp रोकें")
            }
        }

        return ProductionPlan(
            topic = topicClean,
            mode = selection.mode,
            aspect = selection.aspect,
            voice = selection.voice,
            moodTitleHi = moodTitleHi,
            selectedSkillIds = pickedOptions.map { it.id },
            skillsToLoad = skillsToLoad,
            bpm = bpm,
            beatSeconds = beatSec,
            barSeconds = barSec,
            finishShotGradeArgs = combinedGrade,
            burnSubtitles = selection.burnSubtitles,
            shots = shots,
            qaChecklistHi = qaChecklist
        )
    }
}
