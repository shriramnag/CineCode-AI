package ai.antigem.myraa

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Rebranded MYRAA Mobile Skills Playbooks for CineCode-AI (by Shriram Nag).
 *
 * Ports all 8 Hinglish/Hindi mobile workflows (`daily-briefing`, `whatsapp-pro`,
 * `call-secretary`, `photo-share`, `music-dj`, `phone-care`, `study-focus`, `ai-image-gen`)
 * into a lightweight, zero-RAM-bloat Kotlin registry & one-shot briefing composer.
 */
object MyraaMobilePlaybooks {

    data class MobilePlaybook(
        val id: String,
        val title: String,
        val triggers: List<String>,
        val summary: String,
        val workflowSteps: String
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("title", title)
            put("summary", summary)
            put("brand", "MYRAA · CineCode-AI")
            put("steps", workflowSteps)
        }
    }

    val ALL_PLAYBOOKS: List<MobilePlaybook> = listOf(
        MobilePlaybook(
            id = "daily-briefing",
            title = "सुबह का दैनिक ब्रीफ़िंग (MYRAA Daily Briefing)",
            triggers = listOf("good morning", "सुप्रभात", "morning briefing", "दिन का अपडेट", "din ka update"),
            summary = "बैटरी %, पेंडिंग अलार्म/नोट्स, Git/बिल्ड अपडेट और एजेंट स्थिति एक ही संक्षिप्त हिंदी ब्रीफ़िंग में बोलें।",
            workflowSteps = "1) डिवाइस बैटरी व स्टोरेज जांचें 2) Git व GitHub Actions बिल्ड स्टेटस देखें 3) सेव किए गए नोट्स व सुबह की @MahaPauranik स्क्रिप्ट जोड़ें 4) एक साथ 3-5 वाक्यों की सरल हिंदी समरी बोलें।"
        ),
        MobilePlaybook(
            id = "whatsapp-pro",
            title = "WhatsApp प्रो संदेश (MYRAA WhatsApp Pro)",
            triggers = listOf("whatsapp", "व्हाट्सएप", "मैसेज भेजो", "message bhejo", "reply"),
            summary = "सही कॉन्टैक्ट या फ़ोन नंबर खोजकर एक ही बार में भरोसेमंद WhatsApp संदेश ड्राफ्ट करना।",
            workflowSteps = "1) नाम या सीधे फ़ोन नंबर से कॉन्टैक्ट चुनें 2) wa.me लिंक या ACTION_SEND से संदेश केवल एक बार ड्राफ्ट करें (कभी डुप्लीकेट स्पैम न भेजें) 3) उपयोगकर्ता की पुष्टि पर आगे बढ़ें।"
        ),
        MobilePlaybook(
            id = "call-secretary",
            title = "कॉल सेक्रेटरी नियम (MYRAA Call Secretary)",
            triggers = listOf("call", "कॉल", "घंटी", "missed call", "कॉल उठाओ"),
            summary = "इनकमिंग कॉल की सूचना संक्षेप में देना और कॉल के दौरान मायरा माइक म्यूट रखना।",
            workflowSteps = "1) कॉलर का नाम संक्षेप में बोलें 2) कॉल उठते ही बैकग्राउंड बोलना बंद करें ताकि कॉल में शोर न जाए 3) कॉल के बाद संक्षिप्त रीकैप दें।"
        ),
        MobilePlaybook(
            id = "photo-share",
            title = "फ़ोटो व क्लिप शेयर (MYRAA Photo Share)",
            triggers = listOf("photo", "फ़ोटो", "सेल्फी", "selfie", "gallery", "गैलरी"),
            summary = "कैमरा या गैलरी से हाल की फ़ोटो/वीडियो को WhatsApp या शेयर शीट द्वारा भेजना।",
            workflowSteps = "1) कैमरा/गैलरी अनुमति जांचें 2) सही क्लिप या हाल की फ़ोटो चुनें 3) एक बार में सुरक्षित शेयर करें।"
        ),
        MobilePlaybook(
            id = "music-dj",
            title = "म्यूज़िक व यूट्यूब डीजे (MYRAA Music DJ)",
            triggers = listOf("music", "गाना", "gaana", "song", "youtube", "वीडियो चलाओ"),
            summary = "CineCode-AI मीडिया या YouTube प्लेबैक चलाना, रोकना और आगे बढ़ाना।",
            workflowSteps = "1) मूड या गाने का नाम समझें 2) cinecodeMediaControl या YouTube सर्च Intent चलाएं 3) संक्षेप में पुष्टि करें।"
        ),
        MobilePlaybook(
            id = "phone-care",
            title = "फ़ोन केयर व ऑप्टिमाइज़र (MYRAA Phone Care)",
            triggers = listOf("battery", "बैटरी", "slow", "गर्म", "storage", "स्टोरेज", "4gb"),
            summary = "4GB RAM व 64GB स्टोरेज फोन पर बैटरी, फ्री स्टोरेज और ब्राइटनेस सेटिंग्स सही रखना।",
            workflowSteps = "1) बैटरी % व फ्री स्टोरेज जांचें 2) भारी बैकग्राउंड ओवरले जरूरत न होने पर बंद करने की सलाह दें 3) कभी Wi-Fi या मोबाइल डेटा स्वतः बंद न करें।"
        ),
        MobilePlaybook(
            id = "study-focus",
            title = "स्टडी व काम फोकस मोड (MYRAA Study Focus)",
            triggers = listOf("focus", "फोकस", "पढ़ाई", "dnd", "disturb", "timer"),
            summary = "DND सेटिंग्स खोलकर टाइमर लगाना और सत्र पूरा होने पर प्रगति सेव करना।",
            workflowSteps = "1) अवधि पूछें (डिफ़ॉल्ट 45 मिनट) 2) DND पैनल और अलार्म/टाइमर खोलें 3) सत्र समाप्त होने पर मुख्य तथ्य MyraaMemoryStore में सहेजें।"
        ),
        MobilePlaybook(
            id = "ai-image-gen",
            title = "AI इमेज जेनरेशन ब्रिज (CineCode-AI Image Studio)",
            triggers = listOf("image", "इमेज", "तस्वीर", "poster", "thumbnail", "थंबनेल"),
            summary = "विस्तृत इंग्लिश प्रॉम्प्ट बनाकर CineCode-AI ब्राउज़र (Google Flow / Imagen) में तैयार करना।",
            workflowSteps = "1) यूज़र के हिंदी विचार को साफ-सुथरे विस्तृत इमेज प्रॉम्प्ट में बदलें (बिना अनचाहे टेक्स्ट ओवरले के) 2) Google Flow / Image Studio में खोलें।"
        )
    )

    val SKILL_PLAYBOOKS: List<MobilePlaybook> = listOf(
        MobilePlaybook(
            id = "desi-horror-story",
            title = "देसी हॉरर कहानी व 2D वीडियो स्टूडियो (Desi Horror Studio)",
            triggers = listOf("horror", "bhoot", "darawni", "chudail", "हॉरर", "भूत", "डरावनी", "कहानी", "kahani"),
            summary = "जब भी हॉरर कहानी या हॉरर वीडियो बनाना हो तो हमेशा `desi-horror-kahani-video` स्किल और मास्टर प्रॉम्प्ट से साफ़ फ़्रेम व श्रीराम क्लोन्ड आवाज़ में बनाना।",
            workflowSteps = "1) पहले cinecodeMotionAutoEdit(action='get_skill', skillName='desi-horror-kahani-video/SKILL.md') पढ़ें 2) जरूरत हो तो horror-script-master-prompt.md से 1-एक करके सवाल (Q1-Q7) पूछें 3) डिफ़ॉल्ट रूप से बिना सबटाइटल साफ़ फ़्रेम (--no-captions) व श्रीराम क्लोन आवाज़ विकल्प रखें 4) render_horror_story या export_horror_kit चलाएं।"
        ),
        MobilePlaybook(
            id = "arushi-voice-live",
            title = "आरुषि लाइव वॉइस-टू-वॉइस असिस्टेंट नियमों (Arushi Gemini Live)",
            triggers = listOf("arushi", "आरुषि", "voice assistant", "speaker test", "audio pipeline", "gemini live"),
            summary = "रियल-टाइम Gemini Live PCM ऑडियो क्यू, तुरंत इंटरप्शन, 440Hz स्पीकर जांच और स्वतः बहुभाषी हिंदी/हिंग्लिश/अंग्रेज़ी संवाद नियम।",
            workflowSteps = "1) arushi-voice-assistant/SKILL.md पढ़ें 2) AudioContext / AudioTrack क्यू और इंटरप्शन गार्ड की जांच करें 3) ज़रूरत पर 440Hz स्पीकर डायग्नोस्टिक चलाएँ 4) केवल अनुमति प्राप्त WhatsApp/कॉल/ऐप/URL कार्य चलाएँ।"
        ),
        MobilePlaybook(
            id = "cinematic-shot-director",
            title = "सिनेमैटिक शॉट डायरेक्टर (Shot Director · 22 कैमरा मूव्स)",
            triggers = listOf("cinematic", "shot director", "shot list", "camera move", "camera angle", "dolly", "pan", "tilt", "सिनेमैटिक", "शॉट", "कैमरा एंगल", "फिल्म जैसा"),
            summary = "अधूरे शब्दों की जगह 6-लेयर सटीक कैमरा निर्देश, 22 कैमरा मूव्स, 9 जोड़ी अंतर (pan vs truck, zoom vs dolly), और BPM बीट-ग्रिड डायरेक्शन।",
            workflowSteps = "1) पहले cinecodeMotionAutoEdit(action='get_skill', skillName='cinematic-shot-director/SKILL.md') पढ़ें 2) भावना/सीन अनुसार moves.md और cheat-sheets.md से एक मुख्य कैमरा मूव चुनें 3) Google Flow / Veo / Sora के लिए सटीक स्टार्ट→एंड प्रॉम्प्ट लिखें 4) साफ़ 9:16 फ़्रेम (बिना सबटाइटल) व श्रीराम आवाज़ सिंक बनाए रखें।"
        ),
        MobilePlaybook(
            id = "cinematic-still-to-film",
            title = "स्टिल-टू-फिल्म 2.5D पैरालैक्स व फिल्म फिनिश (Still-to-Film)",
            triggers = listOf("still to film", "still-to-film", "parallax", "depth shot", "2.5d", "film finish", "color grade", "photo se video", "फोटो से वीडियो", "पैरालैक्स", "डेप्थ", "कलर ग्रेडिंग"),
            summary = "साधारण फ़ोटो को असली WebGL डेप्थ-पैरालैक्स (depthshot.js) और FFmpeg फिल्म-ग्रेड (finish.py, flash_check.py, contact_sheet.py) से फ़िल्मी लुक दें।",
            workflowSteps = "1) पहले cinecodeMotionAutoEdit(action='get_skill', skillName='cinematic-still-to-film/SKILL.md') पढ़ें 2) export_cinematic_kit चलाकर स्क्रिप्ट व टेम्पलेट निकालें 3) 4GB RAM फ़ोन पर हल्का FFmpeg finish.py + flash_check.py उपयोग करें (भारी PyTorch/Blender की आवश्यकता नहीं) 4) साफ़ फ़्रेम (बिना सबटाइटल) व संतुलित ऑडियो जांचें।"
        ),
        MobilePlaybook(
            id = "cinecode-horror-puppet-v10",
            title = "फुल-बॉडी 2D हॉरर पपेट व यूनीक DNA स्टूडियो (v10)",
            triggers = listOf("horror puppet", "full body horror", "character dna", "terahvi seedhi", "paanchvi roti", "तेरहवीं सीढ़ी", "पाँचवीं रोटी", "पपेट हॉरर", "फुल बॉडी हॉरर", "हॉरर पपेट"),
            summary = "कोड-आधारित 100% 2D फुल-बॉडी 3/4 कटआउट पपेट एनीमेशन (हाथ-पैर, देसी कमरे, हर कहानी में अलग Procedural Character DNA और 30fps लिप-सिंक)।",
            workflowSteps = "1) पहले cinecodeMotionAutoEdit(action='get_skill', skillName='cinecode-horror-puppet-v10/SKILL.md') पढ़ें 2) node scripts/helper.js --cast-dna से हर कहानी के लिए नए चेहरे बनाएं 3) बिना सबटाइटल साफ़ फ़्रेम व श्रीराम क्लोन्ड आवाज़ विकल्प रखें 4) export_horror_puppet_kit से पूरी किट निकालें।"
        ),
        MobilePlaybook(
            id = "crime-doc-dossier-studio",
            title = "क्राइम डॉक्यूमेंट्री व विंटेज डोज़ियर स्टूडियो",
            triggers = listOf("crime", "crime story", "crime documentary", "true crime", "dossier", "murder", "mystery", "investigation", "क्राइम", "अपराध", "जांच", "केस फाइल", "डोज़ियर", "रहस्य", "हत्या"),
            summary = "8-मिनट की शोध-आधारित क्राइम डॉक्यूमेंट्री स्क्रिप्ट (रिसर्च + सोर्स + फैक्ट-चेक) और Vintage Dossier एडिटिंग किट (Polaroid, 35mm, रेड-थ्रेड बोर्ड, क्राफ़्ट/पार्चमेंट PNG ओवरले)।",
            workflowSteps = "1) स्क्रिप्ट लिखने से पहले references/crime-story-script-master-prompt.md पढ़ें और यूज़र से समाचार लेख/लिंक मांगें 2) एडिटिंग शॉट लिस्ट के लिए crime-doc-dossier-studio/SKILL.md (charcoal #252525, red accent, 7-15s motion clock) पढ़ें 3) export_crime_doc_kit चलाकर सभी PNG/JPG तत्व निकालें।"
        ),
        MobilePlaybook(
            id = "mahapauranik-flow-studio",
            title = "@MahaPauranik 3D Google Flow स्टूडियो (360p क्रेडिट-सेवर)",
            triggers = listOf("mahapauranik", "mahapuran", "pauranik", "mythology", "mythological", "katha", "महापुराण", "महापौराणिक", "पौराणिक", "महादेव", "गणेश", "विष्णु", "भक्ति कथा", "360p flow"),
            summary = "5 मास्टर प्रॉम्प्ट, Omni 1.1 Flash 360p क्रेडिट-सेवर लॉक, हीरो-ओनली अवतार, हाइब्रिड KikiVoice नेरेशन + संवाद लिप-सिंक, ऑटो-रिट्राई (PG-13), चेकपॉइंट रिज़्यूम, अवधि प्रीसेट (Short/5m/10m/15m/20m/30m) और मिनिमल-कट FFmpeg एडिटिंग।",
            workflowSteps = "1) पहले mahapauranik-flow-studio/SKILL.md व references/01..05 मास्टर प्रॉम्प्ट पढ़ें 2) scripts/mahapauranik_flow_engine.py plan से हमेशा Omni 1.1 Flash 360p dry_run प्लान व क्रेडिट जांचें 3) नेरेशन में KikiVoice.ai और संवाद में native Flow या HF lip-sync चुनें 4) assemble से स्मूथ xfade, लोकल अपस्केल और मंत्र/BGM डकिंग जोड़ें (बिना सबटाइटल)।"
        ),
        MobilePlaybook(
            id = "indian-mythology-puppet-studio",
            title = "भारतीय पौराणिक शैडो-पपेट स्टूडियो (Tholu Bommalata · @MahaPauranik)",
            triggers = listOf("mythology puppet", "shadow puppet", "tholu bommalata", "hanuman puppet", "ramayana puppet", "mahabharata puppet", "पौराणिक पपेट", "शैडो पपेट", "हनुमान और सूरज", "तोलु बोम्मलाटा", "कठपुतली पौराणिक"),
            summary = "पारंपरिक आंध्र/कर्नाटक बैकलिट शैडो-पपेट एनीमेशन (Tholu Bommalata), 20 प्रोसीजरल पौराणिक SFX (शंख, डमरू, ढोलक, तानपूरा, घंटी, गदा, गरज), गोल्डन क्लॉथ टेक्सचर जनरेटर और हनुमान-सूरज उदाहरण।",
            workflowSteps = "1) पहले indian-mythology-puppet-studio/SKILL.md व CINECODE.md पढ़ें 2) 4GB RAM फ़ोन पर हल्के Python/NumPy/Pillow टूल (00-setup/tools/make_textures.py व make_sfx_puppet.py) और FFmpeg उपयोग करें 3) डिफ़ॉल्ट रूप से बिना सबटाइटल साफ़ फ़्रेम व श्रीराम क्लोन आवाज़ (KikiVoice.ai) रखें 4) उदाहरण देखने के लिए 02-videos/_example-hanuman-sun/ देखें।"
        ),
        MobilePlaybook(
            id = "cinecode-animestudio-studio",
            title = "AnimeStudio 2D/2.5D कार्टून व एनीमे इंजन (Android + Desktop)",
            triggers = listOf("animestudio", "anime studio", "toon.json", "scene.json", "ik rig", "svg cartoon", "एनीमे स्टूडियो", "कार्टून रिग", "डेस्कटॉप एनीमेशन", "toon rig"),
            summary = "MIT लाइसेंस प्राप्त animeStudio v0.6.2 (denerFernandes/animeStudio): IK व फ़िज़िक्स रिग वाले कार्टून/एनीमे पात्र, JSON सीन, लिप-सिंक, SVG/PSD/Lottie इम्पोर्ट और Android WebView + Desktop Tauri v2 समर्थन।",
            workflowSteps = "1) पहले cinecode-animestudio-studio/animestudio/SKILL.md व संबंधित सब-स्किल (characters/animation/sets/script) पढ़ें 2) Android पर बिना Rust के WebView memory-host + android_webview_bridge/web-svg-export.js उपयोग करें 3) Desktop इंस्टॉलर (.exe/.dmg/.AppImage) के लिए .github/workflows/animestudio-crossplatform.yml चलाएं 4) साफ़ फ़्रेम (बिना सबटाइटल) व श्रीराम क्लोन आवाज़ नियम बनाए रखें।"
        )
    )

    fun matchPlaybooksForQuery(query: String, limit: Int = 2): List<MobilePlaybook> {
        val lower = query.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return emptyList()
        return (SKILL_PLAYBOOKS + ALL_PLAYBOOKS)
            .map { pb ->
                val hits = pb.triggers.count { trig -> lower.contains(trig.lowercase(Locale.ROOT)) }
                pb to hits
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    suspend fun handleToolJson(
        context: Context,
        action: String,
        playbookId: String = "",
        query: String = ""
    ): JSONObject {
        val combined = ALL_PLAYBOOKS + SKILL_PLAYBOOKS
        return when (action.trim().lowercase(Locale.ROOT)) {
            "daily_briefing", "briefing" -> runDailyBriefingCompositeJson(context)
            "get", "open" -> {
                val found = combined.firstOrNull { it.id.equals(playbookId.trim(), ignoreCase = true) }
                    ?: matchPlaybooksForQuery(query.ifBlank { playbookId }, limit = 1).firstOrNull()
                if (found != null) {
                    JSONObject().put("ok", true).put("playbook", found.toJson())
                } else {
                    JSONObject().put("ok", false).put("error", "Playbook नहीं मिली।")
                }
            }
            "match" -> {
                val hits = matchPlaybooksForQuery(query, limit = 3)
                val arr = JSONArray().apply { hits.forEach { put(it.toJson()) } }
                JSONObject().put("ok", true).put("matches", arr)
            }
            else -> {
                val arr = JSONArray().apply { combined.forEach { put(it.toJson()) } }
                JSONObject().put("ok", true).put("count", combined.size).put("playbooks", arr)
            }
        }
    }

    /** Generates a clean single-turn spoken Hindi daily briefing matching MYRAA's daily-briefing workflow. */
    suspend fun runDailyBriefingCompositeJson(context: Context): JSONObject {
        val batteryPct = readBatteryPercent(context)
        val agentSummary = MyraaAgentMonitor.toSpokenSummary()
        val morningIdea = MyraaWorkScheduler.lastMorningIdea.value.take(180)
        val diag = runCatching { MyraaSuperTools.deviceDiagnosticsJson("status") }.getOrNull()
        val freeMb = diag?.optLong("homeFreeMb", -1L) ?: -1L
        val buildInfo = MyraaDevTools.latestBuildStatus.value
        val buildLine = if (buildInfo != null) {
            "नवीनतम बिल्ड ${buildInfo.latestReleaseTag.ifBlank { buildInfo.status }} (${buildInfo.conclusion.ifBlank { "चल रहा है" }})"
        } else {
            "अभी कोई सक्रिय बिल्ड त्रुटि नहीं है"
        }

        val batteryNote = when {
            batteryPct in 0..25 -> "बैटरी $batteryPct प्रतिशत है, कृपया चार्जर लगा लें।"
            batteryPct >= 0 -> "बैटरी $batteryPct प्रतिशत है।"
            else -> ""
        }
        val storageNote = if (freeMb > 0L) "फ़ोन में ${freeMb}MB स्पेस उपलब्ध है।" else ""
        val contentNote = if (morningIdea.isNotBlank()) "आज की @MahaPauranik स्क्रिप्ट तैयार है।" else ""

        val briefing = buildString {
            append("सुप्रभात श्रीराम जी! ")
            append(batteryNote).append(' ')
            append(storageNote).append(' ')
            append(buildLine).append("। ")
            append(agentSummary).append(' ')
            append(contentNote)
        }.replace(Regex("\\s+"), " ").trim()

        return JSONObject()
            .put("ok", true)
            .put("brand", "MYRAA Daily Briefing · CineCode-AI")
            .put("batteryPercent", batteryPct)
            .put("briefing", briefing)
    }

    private fun readBatteryPercent(context: Context): Int = runCatching {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return -1
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) (level * 100) / scale else -1
    }.getOrDefault(-1)
}
