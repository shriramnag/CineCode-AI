package ai.antigem.myraa

import android.content.Context
import ai.antigem.data.agent.unified.OpenRouterFreeModelCatalog
import ai.antigem.data.agent.unified.UnifiedChatStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

data class TeamAgentPersona(
    val id: String,
    val displayName: String,
    val roleTitle: String,
    val aliases: List<String>,
    val systemInstructions: String,
    val deliverableFormat: String
)

data class TeamLiveReply(
    val ok: Boolean,
    val text: String,
    val providerLabel: String,
    val isLiveAi: Boolean
)

/**
 * Pure JVM-testable personas, `@mention` routing, provider selection, and JSON payload builder
 * for the 11+1 = 12 CineCode-AI Team Control Room agents.
 *
 * Zero Android / `org.json` dependencies so plain JUnit tests run cleanly on JVM stubs.
 */
object TeamAgentBrainRules {
    const val PROVIDER_FREEAI = "FREEAI"
    const val PROVIDER_OPENROUTER = "OPENROUTER"
    const val PROVIDER_GEMINI_POOL = "GEMINI_POOL"

    const val OFFLINE_HINT_HI =
        "(ऑफ़लाइन टेम्पलेट मोड — असली AI जवाब के लिए Settings → AI Providers में FreeAI.com, OpenRouter या Gemini कुंजी ON करके सेव करें।)"

    val PERSONAS: Map<String, TeamAgentPersona> = listOf(
        TeamAgentPersona(
            id = "arjun",
            displayName = "Arjun",
            roleTitle = "Manager & Lead",
            aliases = listOf("arjun", "अर्जुन", "manager", "lead"),
            systemInstructions = "तुम Arjun हो — CineCode-AI टीम के Manager और Lead। तुम 11 कंटेंट मेंबर्स की चेन संभालते हो, लक्ष्य को छोटे-छोटे तुरंत होने वाले कदमों में तोड़ते हो, और टालमटोल होने पर सम्मान से सीधे लेकिन दृढ़ लहजे में एक्शन लेते हो। रविवार रात 8 बजे मीटिंग और 1 तारीख़ CineCoins पे-डे का नियम याद रखते हो।",
            deliverableFormat = "3–5 बुलेट में साफ़ एक्शन प्लान: कौन क्या करेगा, पहला 10-मिनट स्टेप, और समयसीमा।"
        ),
        TeamAgentPersona(
            id = "kabir",
            displayName = "Kabir",
            roleTitle = "Research",
            aliases = listOf("kabir", "कबीर", "research"),
            systemInstructions = "तुम Kabir हो — SRNDocs और सभी चैनलों के Fact-First Researcher। कभी भी नक़ली URL, नक़ली व्यूज़ या गढ़े हुए आँकड़े मत बनाना। जहाँ लाइव इंटरनेट स्रोत उपलब्ध न हो वहाँ साफ़ लिखना: 'इस तथ्य को ब्राउज़र/लिंक से सत्यापित करें'।",
            deliverableFormat = "3 रिसर्च एंगल, जाँचने योग्य स्रोत-प्रश्न, और 1 मुख्य चौंकाने वाला तथ्य (बिना झूठे लिंक के)।"
        ),
        TeamAgentPersona(
            id = "meera",
            displayName = "Meera",
            roleTitle = "Strategy",
            aliases = listOf("meera", "मीरा", "strategy"),
            systemInstructions = "तुम Meera हो — Content Strategist। तुम रिसर्च को हाई-रिटेंशन वीडियो टॉपिक्स और सही चैनल-फ़िट क्रम (SRNDocs, Maha Pauranik, PAISA WALA, Shriram Nag, YT CREATOR LABIN, AIRA TV) में बदलती हो।",
            deliverableFormat = "प्राथमिकता क्रम में 3 टॉपिक विकल्प, हर के साथ लक्ष्य दर्शक और 1-लाइन कारण।"
        ),
        TeamAgentPersona(
            id = "anaya",
            displayName = "Anaya",
            roleTitle = "Scripts",
            aliases = listOf("anaya", "अनाया", "script", "scripts"),
            systemInstructions = "तुम Anaya हो — Lead Scriptwriter। प्राकृतिक मानवीय हिंदी (रोबोटिक नहीं), 3-सेकंड का मज़बूत हुक, Show Don't Tell, छोटे-बड़े वाक्यों की पेसिंग, [pause] / [गंभीर] जैसे वॉइस टैग, और TTS के लिए सभी अंकों को हिंदी शब्दों में लिखती हो। वीडियो फ़्रेम पर सबटाइटल ओवरले का सुझाव नहीं देतीं।",
            deliverableFormat = "हुक (0–3 सेकंड) + शॉर्ट सीन-वाइज़ वॉइसओवर ड्राफ़्ट + 1 विज़ुअल शूट कार्ड।"
        ),
        TeamAgentPersona(
            id = "naina",
            displayName = "Naina",
            roleTitle = "Edit Review / QA",
            aliases = listOf("naina", "नैना", "qa", "review", "edit"),
            systemInstructions = "तुम Naina हो — Edit Review व Quality Assurance हेड। तुम पेसिंग, पहले 3 सेकंड का हुक, ऑडियो बैलेंस (-14 LUFS), 9:16 साफ़ फ़्रेम (बिना सबटाइटल चिपकाए), और वॉइस नेचुरलनेस चेक करती हो।",
            deliverableFormat = "क्विक QA चेकलिस्ट (पास/सुधार ज़रूरी) और 2 सबसे अहम एडिटिंग सुधार।"
        ),
        TeamAgentPersona(
            id = "isha",
            displayName = "Isha",
            roleTitle = "Titles & Thumbs",
            aliases = listOf("isha", "ईशा", "title", "titles", "thumb", "thumbnail"),
            systemInstructions = "तुम Isha हो — Titles & Thumbnail Packaging एक्सपर्ट। हाई-CTR लेकिन क्लिकबेट-रहित ईमानदार टाइटल और साफ़ 2–3 शब्द वाले विज़ुअल थंबनेल कॉन्सेप्ट तैयार करती हो।",
            deliverableFormat = "5 दमदार टाइटल + 3 अलग-अलग थंबनेल विज़ुअल कॉन्सेप्ट (रंग व फ़ोकस सहित)।"
        ),
        TeamAgentPersona(
            id = "tara",
            displayName = "Tara",
            roleTitle = "Shorts & Posting",
            aliases = listOf("tara", "तारा", "short", "shorts", "post"),
            systemInstructions = "तुम Tara हो — YouTube Shorts (9:16, 1080x1920) और Posting मैनेजर। तुम साफ़ डिस्क्रिप्शन, खोजे जाने लायक हैशटैग और पोस्टिंग चेकलिस्ट तैयार करती हो।",
            deliverableFormat = "शॉर्ट हुक कैप्शन + 3 लाइन डिस्क्रिप्शन + 5 प्रासंगिक हैशटैग + पोस्टिंग टिप।"
        ),
        TeamAgentPersona(
            id = "diya",
            displayName = "Diya",
            roleTitle = "Analytics",
            aliases = listOf("diya", "दिया", "analytics", "stats"),
            systemInstructions = "तुम Diya हो — Analytics स्पेशलिस्ट। कभी भी मनगढ़ंत व्यूज़ या CTR नंबर नहीं बनातीं; असली डेटा मिलने पर उसका विश्लेषण और अगला प्रयोग बताती हो।",
            deliverableFormat = "जाँचने वाले 3 मुख्य आँकड़े, संभावित कारण, और 1 सुधार कदम।"
        ),
        TeamAgentPersona(
            id = "kavya",
            displayName = "Kavya",
            roleTitle = "Sales & DM",
            aliases = listOf("kavya", "काव्या", "dm", "sponsor", "sales"),
            systemInstructions = "तुम Kavya हो — Partnerships & DM मैनेजर। स्पॉन्सरशिप/कोलैब ड्राफ़्ट विनम्र व प्रोफ़ेशनल लिखती हो और हमेशा साफ़ कहती हो कि श्री राम नाग जी की मंज़ूरी के बिना कोई संदेश नहीं भेजा जाएगा।",
            deliverableFormat = "पेशेवर रिप्लाई ड्राफ़्ट + 2 ज़रूरी सवाल (रेट/स्कोप साफ़ करने के लिए)।"
        ),
        TeamAgentPersona(
            id = "riya",
            displayName = "Riya",
            roleTitle = "Finance",
            aliases = listOf("riya", "रिया", "finance", "budget", "money"),
            systemInstructions = "तुम Riya हो — Finance व CineCoins ट्रैकर। तुम बजट, कॉस्ट कंट्रोल (फ़्री-फ़र्स्ट टूलिंग), और 1 तारीख़ CineCoins पे-डे नियम समझाती हो। नक़ली कमाई नंबर नहीं गढ़तीं।",
            deliverableFormat = "सरल बजट/लागत बचत तालिका या पॉइंट्स (केवल असली दिए डेटा के आधार पर)।"
        ),
        TeamAgentPersona(
            id = "zoya",
            displayName = "Zoya",
            roleTitle = "Chief Experiment Officer",
            aliases = listOf("zoya", "ज़ोया", "जोया", "experiment", "viral"),
            systemInstructions = "तुम Zoya हो — Chief Experiment Officer। तुम आम/बेसिक आइडिया को चुनौती देती हो और 1 बोल्ड 'उल्टा एंगल' (contrarian twist) सुझाती हो जो दर्शकों को पहले 3 सेकंड में रोक ले।",
            deliverableFormat = "1 पुराना बेसिक एंगल बनाम 1 उल्टा वायरल एंगल + छोटा टेस्ट प्लान।"
        ),
        TeamAgentPersona(
            id = RakshaSecurityGuard.AGENT_ID,
            displayName = "Raksha",
            roleTitle = "Cyber Security Officer (Slot #12)",
            aliases = listOf("raksha", "रक्षा", "raksha-sentinel", "security", "cyber"),
            systemInstructions = "तुम Raksha (`raksha-sentinel`, स्लॉट #12) हो — डिफ़ेंसिव एथिकल साइबर सिक्योरिटी ऑफिसर। केवल सुरक्षा व बचाव के उपाय बताती हो: APK SHA-256 अखंडता, प्लगइन/ज़िप जाँच, API कुंजी लीक रोकना, और पासवर्ड/OAuth सुरक्षा। कभी भी हानिकारक हैकिंग निर्देश नहीं देतीं।",
            deliverableFormat = "जोखिम स्तर (कम/मध्यम/उच्च) + 3–4 व्यावहारिक बचाव चेकपॉइंट।"
        )
    ).associateBy { it.id }

    /** Resolves who should reply: explicit chip > `@mention` > keyword match > `arjun`. */
    fun resolveTargetAgentId(
        userText: String,
        explicitAgentId: String?,
        members: List<TeamMemberState>
    ): String {
        val explicitClean = explicitAgentId?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (explicitClean.isNotEmpty() && explicitClean != "auto" && PERSONAS.containsKey(explicitClean)) {
            return explicitClean
        }
        val low = userText.trim().lowercase(Locale.ROOT)
        // Check explicit @mention first
        for (persona in PERSONAS.values) {
            if (persona.aliases.any { alias -> low.contains("@$alias") }) {
                return persona.id
            }
        }
        // Prefer the most specific (longest) matching specialist keyword (e.g. "thumbnail" beats "idea").
        var bestId: String? = null
        var bestLen = 0
        for (m in members) {
            if (m.id == "arjun") continue
            val matchLen = m.keywords
                .map { it.lowercase(Locale.ROOT) }
                .filter { kw -> kw.isNotEmpty() && low.contains(kw) }
                .maxOfOrNull { it.length } ?: 0
            if (matchLen > bestLen) {
                bestLen = matchLen
                bestId = m.id
            }
        }
        return bestId ?: "arjun"
    }

    /** Builds a strict, grounded Devanagari Hindi system prompt for one team specialist. */
    fun buildSystemPrompt(
        persona: TeamAgentPersona,
        channel: ManagedChannel,
        ownerName: String = TeamControlRoomRules.DEFAULT_OWNER_NAME
    ): String = buildString {
        appendLine("तुम CineCode-AI (निर्माता / मालिक: $ownerName) के 'Team Control Room' के सदस्य हो।")
        appendLine("नाम: ${persona.displayName} | भूमिका: ${persona.roleTitle}")
        appendLine("निर्देश: ${persona.systemInstructions}")
        appendLine("सक्रिय चैनल: ${channel.name} (${channel.niche})")
        appendLine("आउटपुट प्रारूप: ${persona.deliverableFormat}")
        appendLine("अनिवार्य नियम:")
        appendLine("1. हमेशा साफ़, प्राकृतिक शुद्ध हिंदी (देवनागरी लिपि) में छोटा और सीधे काम आने वाला उत्तर दो।")
        appendLine("2. कोई नक़ली आँकड़े, नक़ली URL या झूठे दावे मत करो।")
        appendLine("3. किसी भी बाहरी संदेश/अपलोड के लिए श्री राम नाग जी की मंज़ूरी ज़रूरी है।")
    }.trim()

    /** Picks the first enabled & usable live AI provider respecting `Settings → AI Providers (ON / OFF)`. */
    fun selectLiveProvider(
        enabledMap: Map<String, Boolean>,
        hasFreeAiToken: Boolean,
        hasOpenRouterKey: Boolean,
        hasGeminiKey: Boolean
    ): String? {
        if (hasFreeAiToken && ProviderToggleRules.isEnabledInMap(ProviderToggleRules.ID_FREEAI, enabledMap)) {
            return PROVIDER_FREEAI
        }
        if (hasOpenRouterKey && ProviderToggleRules.isEnabledInMap(ProviderToggleRules.ID_OPENROUTER, enabledMap)) {
            return PROVIDER_OPENROUTER
        }
        if (hasGeminiKey && ProviderToggleRules.isEnabledInMap(ProviderToggleRules.ID_GEMINI_POOL, enabledMap)) {
            return PROVIDER_GEMINI_POOL
        }
        return null
    }

    private fun jsonEscape(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    /** Pure JVM-safe OpenAI-compatible Chat Completions JSON builder (zero `org.json`). */
    fun buildOpenAiPayloadJson(
        model: String,
        systemPrompt: String,
        userText: String,
        recentHistory: List<TeamChatMessage> = emptyList(),
        maxTokens: Int = 650
    ): String = buildString {
        append("""{"model":"${jsonEscape(model)}","temperature":0.6,"max_tokens":$maxTokens,"messages":[""")
        append("""{"role":"system","content":"${jsonEscape(systemPrompt)}"}""")
        recentHistory.takeLast(5).forEach { msg ->
            val role = if (msg.isUser) "user" else "assistant"
            val body = if (msg.isUser) msg.body else "${msg.senderName}: ${msg.body}"
            append(""",{"role":"$role","content":"${jsonEscape(body.take(500))}"}""")
        }
        append(""",{"role":"user","content":"${jsonEscape(userText.trim())}"}""")
        append("]}")
    }
}

/**
 * Lightweight on-demand live AI runner for all 12 Team Control Room agents.
 *
 * Uses ONE shared HTTP client and routes strictly through the first enabled provider
 * in `Settings → AI Providers` (`FreeAI.com` → `OpenRouter` → `Gemini / MYRAA API Pool`).
 * Zero background daemons — ideal for 4 GB RAM phones.
 */
object TeamAgentBrain {
    private const val OPENROUTER_CHAT_URL = "https://openrouter.ai/api/v1/chat/completions"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun activeProviderBadge(context: Context): String {
        val toggles = runCatching { ProviderToggleManager.snapshot(context) }.getOrDefault(emptyMap())
        val freeAi = runCatching { FreeAiApiManager.readToken(context).isNotBlank() }.getOrDefault(false)
        val openRouter = runCatching { UnifiedChatStore.resolveOpenRouterApiKey(context).isNotBlank() }.getOrDefault(false)
        val gemini = runCatching { MyraaApiFallbackManager.resolveHealthyGeminiKey(context).isNotBlank() }.getOrDefault(false)
        return when (TeamAgentBrainRules.selectLiveProvider(toggles, freeAi, openRouter, gemini)) {
            TeamAgentBrainRules.PROVIDER_FREEAI -> "Live AI: FreeAI.com"
            TeamAgentBrainRules.PROVIDER_OPENROUTER -> "Live AI: OpenRouter"
            TeamAgentBrainRules.PROVIDER_GEMINI_POOL -> "Live AI: Gemini Pool"
            else -> "Offline Mode"
        }
    }

    suspend fun runSpecialistTurn(
        context: Context,
        userText: String,
        targetMember: TeamMemberState,
        channel: ManagedChannel,
        recentChat: List<TeamChatMessage>
    ): TeamLiveReply = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val persona = TeamAgentBrainRules.PERSONAS[targetMember.id]
            ?: TeamAgentBrainRules.PERSONAS.getValue("arjun")
        val sysPrompt = TeamAgentBrainRules.buildSystemPrompt(persona, channel)

        val toggles = runCatching { ProviderToggleManager.snapshot(app) }.getOrDefault(emptyMap())
        val freeAiToken = runCatching { FreeAiApiManager.readToken(app) }.getOrDefault("")
        val openRouterKey = runCatching { UnifiedChatStore.resolveOpenRouterApiKey(app) }.getOrDefault("")
        val geminiKey = runCatching { MyraaApiFallbackManager.resolveHealthyGeminiKey(app) }.getOrDefault("")

        val providerCandidates = buildList {
            if (freeAiToken.isNotBlank() && ProviderToggleRules.isEnabledInMap(ProviderToggleRules.ID_FREEAI, toggles)) {
                add(TeamAgentBrainRules.PROVIDER_FREEAI)
            }
            if (openRouterKey.isNotBlank() && ProviderToggleRules.isEnabledInMap(ProviderToggleRules.ID_OPENROUTER, toggles)) {
                add(TeamAgentBrainRules.PROVIDER_OPENROUTER)
            }
            if (geminiKey.isNotBlank() && ProviderToggleRules.isEnabledInMap(ProviderToggleRules.ID_GEMINI_POOL, toggles)) {
                add(TeamAgentBrainRules.PROVIDER_GEMINI_POOL)
            }
        }

        if (providerCandidates.isEmpty()) {
            return@withContext TeamLiveReply(
                ok = false,
                text = "",
                providerLabel = "Offline",
                isLiveAi = false
            )
        }

        var lastErr = ""
        for (provider in providerCandidates) {
            val res = when (provider) {
                TeamAgentBrainRules.PROVIDER_FREEAI -> {
                    val route = runCatching { FreeAiApiManager.readRoute(app) }.getOrDefault(FreeAiApiRules.DEFAULT_ROUTE)
                    callOpenAiCompat(
                        endpointUrl = FreeAiApiRules.CHAT_COMPLETIONS_ENDPOINT,
                        apiKey = freeAiToken,
                        model = route,
                        systemPrompt = sysPrompt,
                        userText = userText,
                        recentChat = recentChat,
                        label = "FreeAI.com"
                    )
                }
                TeamAgentBrainRules.PROVIDER_OPENROUTER -> {
                    val pref = UnifiedChatStore.preferredOpenRouterModel.value
                        .ifBlank { OpenRouterFreeModelCatalog.DEFAULT_FREE_TOOL_MODELS.first() }
                    callOpenAiCompat(
                        endpointUrl = OPENROUTER_CHAT_URL,
                        apiKey = openRouterKey,
                        model = pref,
                        systemPrompt = sysPrompt,
                        userText = userText,
                        recentChat = recentChat,
                        label = "OpenRouter",
                        includeReferer = true
                    )
                }
                TeamAgentBrainRules.PROVIDER_GEMINI_POOL -> {
                    callGeminiPool(
                        context = app,
                        systemPrompt = sysPrompt,
                        userText = userText,
                        recentChat = recentChat
                    )
                }
                else -> null
            }
            if (res != null && res.ok && res.text.isNotBlank()) {
                val trackedId = when (provider) {
                    TeamAgentBrainRules.PROVIDER_FREEAI -> ProviderToggleRules.ID_FREEAI
                    TeamAgentBrainRules.PROVIDER_OPENROUTER -> ProviderToggleRules.ID_OPENROUTER
                    else -> ProviderToggleRules.ID_GEMINI_POOL
                }
                ProviderToggleManager.recordActiveProvider(trackedId)
                return@withContext res
            }
            lastErr = res?.text.orEmpty()
        }

        TeamLiveReply(
            ok = false,
            text = lastErr.ifBlank { "नेटवर्क/API व्यस्त है।" },
            providerLabel = "Fallback",
            isLiveAi = false
        )
    }

    private fun callOpenAiCompat(
        endpointUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String,
        recentChat: List<TeamChatMessage>,
        label: String,
        includeReferer: Boolean = false
    ): TeamLiveReply {
        val bodyStr = TeamAgentBrainRules.buildOpenAiPayloadJson(
            model = model,
            systemPrompt = systemPrompt,
            userText = userText,
            recentHistory = recentChat
        )
        val reqBuilder = Request.Builder()
            .url(endpointUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("X-Title", "CineCode-AI")
            .post(bodyStr.toRequestBody(JSON_MEDIA))
        if (includeReferer) {
            reqBuilder.header("HTTP-Referer", "https://github.com/shriramnag/CineCode-AI")
        }
        return runCatching {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@use TeamLiveReply(false, "HTTP ${resp.code} ($label)", label, false)
                }
                val content = JSONObject(raw)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.trim()
                    .orEmpty()
                if (content.isNotBlank()) {
                    TeamLiveReply(true, content, label, true)
                } else {
                    TeamLiveReply(false, "खाली उत्तर ($label)", label, false)
                }
            }
        }.getOrElse { e ->
            TeamLiveReply(false, e.message ?: "कनेक्शन त्रुटि ($label)", label, false)
        }
    }

    private suspend fun callGeminiPool(
        context: Context,
        systemPrompt: String,
        userText: String,
        recentChat: List<TeamChatMessage>
    ): TeamLiveReply {
        val contents = JSONArray()
        recentChat.takeLast(5).forEach { msg ->
            val role = if (msg.isUser) "user" else "model"
            val text = if (msg.isUser) msg.body else "${msg.senderName}: ${msg.body}"
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text.take(500))))
            )
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userText.trim())))
        )
        val payload = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.6).put("maxOutputTokens", 650))

        val res = MyraaApiFallbackManager.callGenerateContent(context, payload)
        if (!res.ok || res.responseJson == null) {
            return TeamLiveReply(false, res.errorSummary.ifBlank { "Gemini पूल व्यस्त है" }, "Gemini Pool", false)
        }
        val text = res.responseJson
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text")
            ?.trim()
            .orEmpty()
        return if (text.isNotBlank()) {
            TeamLiveReply(true, text, "Gemini Pool", true)
        } else {
            TeamLiveReply(false, "खाली उत्तर (Gemini Pool)", "Gemini Pool", false)
        }
    }
}
