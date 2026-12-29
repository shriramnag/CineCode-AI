package ai.antigem.myraa

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Lightweight 11+1 AI Team ("Team Control Room") backed by one single AI brain
 * and one local Android SQLite database (`cinecode_team_control_room.db`).
 *
 * Includes 11 content members (`11,25,000` `CineCoins`), 6 managed YouTube channels,
 * Sunday 8 PM weekly meeting + 1st-of-month payday schedule, and reserved Slot #12
 * (`raksha-sentinel` — Cyber Security Officer).
 * Zero background daemons/services — optimized strictly for 4 GB RAM phones.
 */
data class ManagedChannel(
    val name: String,
    val niche: String,
    val leadId: String
)

data class TeamMemberState(
    val id: String,
    val name: String,
    val role: String,
    val avatarEmoji: String,
    val accentHex: Long,
    val baseSalary: Long,
    val currentSalary: Long,
    val deductedAmount: Long,
    val bonusAmount: Long,
    val monthlyTarget: String,
    val chainOrder: Int,
    val chainRule: String,
    val status: String, // "Paid", "Trial", "Pending", "Cut", "Active"
    val lastUpdate: String,
    val keywords: List<String> = emptyList(),
    val isReservedSlot: Boolean = false
) {
    val isAtRisk: Boolean get() = !isReservedSlot && currentSalary < (baseSalary / 2L)
}

data class TeamChatMessage(
    val id: Long,
    val senderId: String,
    val senderName: String,
    val senderEmoji: String,
    val body: String,
    val createdAtMs: Long,
    val isUser: Boolean
)

data class TeamTodoItem(
    val id: Long,
    val title: String,
    val assigneeId: String,
    val assigneeName: String,
    val deadlineMs: Long,
    val status: String, // "PENDING", "DONE", "MISSED"
    val createdAtMs: Long
)

data class TeamChainCut(
    val memberId: String,
    val memberName: String,
    val amountCut: Long,
    val remainingSalary: Long,
    val trialLoggedOnly: Boolean,
    val reason: String
)

data class TeamControlSnapshot(
    val teamName: String = "CineCode Creator Squad",
    val ownerName: String = TeamControlRoomRules.DEFAULT_OWNER_NAME,
    val currencyName: String = TeamControlRoomRules.DEFAULT_CURRENCY_NAME,
    val trialStartedMs: Long = 0L,
    val trialDays: Int = 7,
    val isTrialActive: Boolean = true,
    val trialDayNumber: Int = 1,
    val monthlyLongTarget: Int = 8,
    val monthlyLongDone: Int = 3,
    val monthlyShortTarget: Int = 30,
    val monthlyShortDone: Int = 13,
    val monthlyLiveTarget: Int = 1,
    val monthlyLiveDone: Int = 0,
    val members: List<TeamMemberState> = TeamControlRoomRules.defaultRosterWithSecurity(),
    val chat: List<TeamChatMessage> = emptyList(),
    val todos: List<TeamTodoItem> = emptyList()
) {
    val contentMembers: List<TeamMemberState> get() = members.filterNot { it.isReservedSlot }
    val securityMember: TeamMemberState? get() = members.firstOrNull { it.id == RakshaSecurityGuard.AGENT_ID }
    val totalBudget: Long get() = contentMembers.sumOf { it.baseSalary }
    val totalRemaining: Long get() = contentMembers.sumOf { it.currentSalary }
    val totalCut: Long get() = contentMembers.sumOf { it.deductedAmount }
    val overallProgressPercent: Int
        get() {
            val total = (monthlyLongTarget + monthlyShortTarget + monthlyLiveTarget).coerceAtLeast(1)
            val done = (monthlyLongDone + monthlyShortDone + monthlyLiveDone).coerceIn(0, total)
            return ((done * 100f) / total).toInt()
        }
}

/** Pure JVM-testable rules for the 11+1 AI Team, `CineCoins`, 6 channels, schedule & replies. */
object TeamControlRoomRules {
    const val DEFAULT_OWNER_NAME = "Shriram Nag (श्री राम नाग)"
    const val DEFAULT_CURRENCY_NAME = "CineCoins"
    const val DEFAULT_TRIAL_DAYS = 7
    const val DAY_MS = 24L * 60L * 60L * 1000L
    const val DEFAULT_MISS_PENALTY = 10_000L
    const val DEFAULT_ARJUN_CHAIN_PENALTY = 15_000L

    /** The 6 YouTube channels managed on the Team Control Room board. */
    val MANAGED_CHANNELS: List<ManagedChannel> = listOf(
        ManagedChannel("SRNDocs", "डॉक्यूमेंट्री / क्राइम रिसर्च", "kabir"),
        ManagedChannel("Maha Pauranik", "महापौराणिक कहानियाँ", "anaya"),
        ManagedChannel("PAISA WALA", "फ़ाइनेंस व बिजनेस", "riya"),
        ManagedChannel("Shriram Nag", "मुख्य क्रिएटर व ब्रांड", "arjun"),
        ManagedChannel("YT CREATOR LABIN", "YouTube ग्रोथ व लैब", "diya"),
        ManagedChannel("AIRA TV", "AI शो व स्टोरीटेलिंग", "zoya")
    )

    /** Visual chain sequence shown in the top Chain Strip (`Arjun` commands, `Zoya` challenges, `Raksha` protects). */
    val CHAIN_STRIP_IDS: List<String> = listOf(
        "kabir", "meera", "anaya", "you", "naina", "isha", "tara", "diya", "kavya", "riya"
    )

    /** Exact 11 content team members summing to `11,25,000` `CineCoins`. */
    fun defaultMembers(): List<TeamMemberState> = listOf(
        TeamMemberState(
            id = "arjun", name = "Arjun", role = "Manager & Lead",
            avatarEmoji = "👨‍💼", accentHex = 0xFFF5A623,
            baseSalary = 200_000L, currentSalary = 200_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "8 Long + 30 Shorts + 1 Live · रविवार रात 8 PM मीटिंग",
            chainOrder = 0,
            chainRule = "पूरी चेन कमांड करता है; चेन रुकी तो सबसे पहले अर्जुन की सैलरी कटती है।",
            status = "Trial",
            lastUpdate = "रोल-कॉल तैयार — रविवार रात 8:00 बजे मीटिंग तय है।",
            keywords = listOf("arjun", "manager", "plan", "deadline", "target", "report", "salary", "shoot", "meeting", "sunday")
        ),
        TeamMemberState(
            id = "meera", name = "Meera", role = "Strategy",
            avatarEmoji = "🧠", accentHex = 0xFF38BDF8,
            baseSalary = 150_000L, currentSalary = 150_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "हफ़्ते में 6 टॉपिक (2 वीडियो तय)",
            chainOrder = 2,
            chainRule = "Kabir की रिसर्च को टॉपिक में बदलकर Anaya को सौंपती है।",
            status = "Trial",
            lastUpdate = "इस हफ़्ते के 6 टॉपिक क्रम में तैयार हैं।",
            keywords = listOf("meera", "topic", "strategy", "plan", "idea", "order")
        ),
        TeamMemberState(
            id = "anaya", name = "Anaya", role = "Scripts",
            avatarEmoji = "✍️", accentHex = 0xFFA855F7,
            baseSalary = 150_000L, currentSalary = 150_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "हफ़्ते में 2 Long + रोज़ 3 Clip स्क्रिप्ट",
            chainOrder = 3,
            chainRule = "हुक और शूट-कार्ड बनाकर सीधे शूट के लिए भेजती है।",
            status = "Trial",
            lastUpdate = "आज की स्क्रिप्ट तैयार — बस आपकी हाँ चाहिए।",
            keywords = listOf("anaya", "script", "hook", "story", "dialogue", "card", "pauranik")
        ),
        TeamMemberState(
            id = "tara", name = "Tara", role = "Shorts & Posting",
            avatarEmoji = "🎬", accentHex = 0xFFEC4899,
            baseSalary = 120_000L, currentSalary = 120_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "रोज़ 1 Clip पोस्ट + कैप्शन",
            chainOrder = 7,
            chainRule = "Isha के टाइटल/थंबनेल के बाद सही समय पर क्लिप पोस्ट करती है।",
            status = "Trial",
            lastUpdate = "शाम की शॉर्ट क्लिप और कैप्शन ड्राफ़्ट में हैं।",
            keywords = listOf("tara", "short", "reel", "clip", "post", "caption", "upload")
        ),
        TeamMemberState(
            id = "naina", name = "Naina", role = "Edit Review / QA",
            avatarEmoji = "🔍", accentHex = 0xFF34D399,
            baseSalary = 100_000L, currentSalary = 100_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "100% एडिट्स पब्लिश से पहले चेक",
            chainOrder = 5,
            chainRule = "पेस, हुक और गलतियाँ चेक करती है; बिना चेक कोई वीडियो आगे नहीं जाता।",
            status = "Trial",
            lastUpdate = "अगले रेंडर का QA करने को तैयार हूँ।",
            keywords = listOf("naina", "edit", "qa", "review", "render", "quality", "pace")
        ),
        TeamMemberState(
            id = "riya", name = "Riya", role = "Finance",
            avatarEmoji = "💰", accentHex = 0xFFFBBF24,
            baseSalary = 100_000L, currentSalary = 100_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "मासिक आय + 1 तारीख़ CineCoins पे-डे",
            chainOrder = 10,
            chainRule = "शनिवार की असली पेमेंट रिपोर्ट — कोई अंदाज़ा नहीं।",
            status = "Trial",
            lastUpdate = "1 तारीख़ को CineCoins पे-डे और शनिवार को असली रिपोर्ट।",
            keywords = listOf("riya", "finance", "money", "paisa", "revenue", "budget", "sale", "cinecoins", "payday")
        ),
        TeamMemberState(
            id = "isha", name = "Isha", role = "Titles & Thumbs",
            avatarEmoji = "🎨", accentHex = 0xFF60A5FA,
            baseSalary = 80_000L, currentSalary = 80_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "हर वीडियो पर 5 टाइटल + 3 थंबनेल",
            chainOrder = 6,
            chainRule = "प्रतिस्पर्धी पैटर्न देखकर पैकेजिंग सेट फाइनल करती है।",
            status = "Trial",
            lastUpdate = "थंबनेल के 3 अलग एंगल ड्राफ़्ट कर रही हूँ।",
            keywords = listOf("isha", "title", "thumbnail", "thumb", "seo", "click", "ctr")
        ),
        TeamMemberState(
            id = "kavya", name = "Kavya", role = "Sales & DM",
            avatarEmoji = "💬", accentHex = 0xFF2DD4BF,
            baseSalary = 75_000L, currentSalary = 75_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "हर Long में लिंक + 24 घंटे DM चेक",
            chainOrder = 9,
            chainRule = "स्पॉन्सरशिप DM तुरंत बताती है; बिना आपकी हाँ के कभी रिप्लाई नहीं भेजती।",
            status = "Trial",
            lastUpdate = "DM बॉक्स क्लियर — नया सवाल Kabir को भेजूँगी।",
            keywords = listOf("kavya", "dm", "comment", "sponsor", "collab", "client", "link")
        ),
        TeamMemberState(
            id = "kabir", name = "Kabir", role = "Research",
            avatarEmoji = "🕵️", accentHex = 0xFF06B6D4,
            baseSalary = 60_000L, currentSalary = 60_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "रोज़ 3 क्लिप टॉपिक + 6 Long रेफ़रेंस (प्रूफ़ सहित)",
            chainOrder = 1,
            chainRule = "चेन की पहली कड़ी — बिना असली लिंक/व्यूज़/डेट के नंबर नहीं चलते।",
            status = "Trial",
            lastUpdate = "SRNDocs और सभी चैनलों की हुक रिसर्च जारी है।",
            keywords = listOf("kabir", "research", "proof", "source", "link", "competitor", "news", "srndocs")
        ),
        TeamMemberState(
            id = "diya", name = "Diya", role = "Analytics",
            avatarEmoji = "📊", accentHex = 0xFF818CF8,
            baseSalary = 50_000L, currentSalary = 50_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "रोज़ 1 लाइन नंबर + सोमवार टॉप/कमज़ोर 3",
            chainOrder = 8,
            chainRule = "कल क्या चला और क्या गिरा — केवल असली डेटा।",
            status = "Trial",
            lastUpdate = "सुबह 10:30 पर सभी 6 चैनलों के असली आँकड़े दूँगी।",
            keywords = listOf("diya", "analytics", "views", "number", "stats", "growth", "data", "labin")
        ),
        TeamMemberState(
            id = "zoya", name = "Zoya", role = "Chief Experiment Officer",
            avatarEmoji = "⚡", accentHex = 0xFFFB7185,
            baseSalary = 40_000L, currentSalary = 40_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "1 उल्टा एंगल/Long + 1 एक्सपेरिमेंट/हफ़्ता",
            chainOrder = 11,
            chainRule = "बेसिक प्लान रोक सकती है; 5x मीडियन व्यूज़ पर बोनस!",
            status = "Trial",
            lastUpdate = "AIRA TV के लिए एक उल्टा एंगल सोच लिया है!",
            keywords = listOf("zoya", "experiment", "ulta", "viral", "bet", "risk", "angle", "basic", "aira")
        )
    )

    /** Reserved Slot #12: lightweight Cyber Security Officer (`raksha-sentinel`). */
    fun reservedSecurityMember(): TeamMemberState = TeamMemberState(
        id = RakshaSecurityGuard.AGENT_ID,
        name = "Raksha",
        role = "Cyber Security Officer (Slot #12)",
        avatarEmoji = "🛡️",
        accentHex = 0xFF06B6D4,
        baseSalary = 0L,
        currentSalary = 0L,
        deductedAmount = 0L,
        bonusAmount = 0L,
        monthlyTarget = "APK SHA-256 + प्लगइन स्कैन + API लीक गार्ड",
        chainOrder = 12,
        chainRule = "लॉन्च, प्लगइन इम्पोर्ट और ज़रूरी बदलाव पर हल्की सुरक्षा जाँच (कोई भारी बैकग्राउंड स्कैनर नहीं)।",
        status = "Active",
        lastUpdate = "रिज़र्व सुरक्षा स्लॉट #12 सक्रिय — पहचान व प्लगइन गार्ड तैयार।",
        keywords = listOf("raksha", "security", "cyber", "apk", "hack", "plugin", "malware", "leak", "virus", "sha", "सुरक्षा", "स्कैन", "लीक", "हैकर"),
        isReservedSlot = true
    )

    /** Full roster (`11` content members + reserved `#12` `raksha-sentinel`). */
    fun defaultRosterWithSecurity(): List<TeamMemberState> = defaultMembers() + reservedSecurityMember()

    /** Computes the next Sunday 8:00 PM (20:00) local time for Arjun's weekly task meeting. */
    fun nextSundayMeetingMs(nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        val daysUntilSunday = (Calendar.SUNDAY - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7
        cal.add(Calendar.DAY_OF_YEAR, daysUntilSunday)
        cal.set(Calendar.HOUR_OF_DAY, 20)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= nowMs) {
            cal.add(Calendar.DAY_OF_YEAR, 7)
        }
        return cal.timeInMillis
    }

    /** Computes the next 1st-of-month `00:00` local time for the fake `CineCoins` payday. */
    fun nextPaydayMs(nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = nowMs
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, 1)
        }
        return cal.timeInMillis
    }

    fun formatDaysHours(remainingMs: Long): String {
        val safeMs = remainingMs.coerceAtLeast(0L)
        val totalHours = safeMs / 3_600_000L
        val days = totalHours / 24L
        val hours = totalHours % 24L
        return if (days > 0L) "${days} दिन ${hours} घंटे" else "${hours} घंटे"
    }

    fun isInTrialPeriod(trialStartMs: Long, nowMs: Long, trialDays: Int = DEFAULT_TRIAL_DAYS): Boolean {
        if (trialStartMs <= 0L) return true
        val elapsed = (nowMs - trialStartMs).coerceAtLeast(0L)
        return elapsed < trialDays.coerceAtLeast(1) * DAY_MS
    }

    fun trialDayNumber(trialStartMs: Long, nowMs: Long, trialDays: Int = DEFAULT_TRIAL_DAYS): Int {
        if (trialStartMs <= 0L) return 1
        val days = ((nowMs - trialStartMs).coerceAtLeast(0L) / DAY_MS).toInt() + 1
        return days.coerceIn(1, trialDays.coerceAtLeast(1))
    }

    /**
     * Applies chain-stop salary cuts to content team members:
     * - During the 7-day trial period, records `amountCut = 0` (`trialLoggedOnly = true`).
     * - After the trial ends, **Arjun (Manager)** is ALWAYS cut first, then the responsible member.
     * - `raksha-sentinel` (Slot #12) is never cut; salary never drops below `0L`.
     */
    fun computeChainStopCut(
        members: List<TeamMemberState>,
        failedMemberId: String,
        penalty: Long = DEFAULT_MISS_PENALTY,
        isTrialActive: Boolean
    ): List<TeamChainCut> {
        val cuts = mutableListOf<TeamChainCut>()
        val arjun = members.firstOrNull { it.id == "arjun" }
        val target = members.firstOrNull { it.id == failedMemberId && !it.isReservedSlot }
        val arjunPenalty = DEFAULT_ARJUN_CHAIN_PENALTY.coerceAtLeast(0L)
        val memberPenalty = penalty.coerceAtLeast(0L)

        if (arjun != null) {
            val actual = if (isTrialActive) 0L else minOf(arjun.currentSalary, arjunPenalty)
            cuts += TeamChainCut(
                memberId = arjun.id,
                memberName = arjun.name,
                amountCut = actual,
                remainingSalary = (arjun.currentSalary - actual).coerceAtLeast(0L),
                trialLoggedOnly = isTrialActive,
                reason = if (isTrialActive) "ट्रायल मोड — चेन रुकी (हिसाब दर्ज, कटौती बंद)" else "चेन रुकी — मैनेजर की पहली कटौती"
            )
        }
        if (target != null && target.id != "arjun") {
            val actual = if (isTrialActive) 0L else minOf(target.currentSalary, memberPenalty)
            cuts += TeamChainCut(
                memberId = target.id,
                memberName = target.name,
                amountCut = actual,
                remainingSalary = (target.currentSalary - actual).coerceAtLeast(0L),
                trialLoggedOnly = isTrialActive,
                reason = if (isTrialActive) "ट्रायल मोड — टास्क मिस (हिसाब दर्ज)" else "टास्क समय पर पूरा नहीं हुआ"
            )
        }
        return cuts
    }

    /** Formats numbers using Indian lakh/crore grouping (e.g. `11,25,000`, `2,00,000`). */
    fun formatIndianNumber(amount: Long): String {
        val neg = amount < 0L
        val s = kotlin.math.abs(amount).toString()
        val formatted = if (s.length <= 3) {
            s
        } else {
            val last3 = s.takeLast(3)
            var rest = s.dropLast(3)
            val groups = mutableListOf<String>()
            while (rest.length > 2) {
                groups.add(0, rest.takeLast(2))
                rest = rest.dropLast(2)
            }
            if (rest.isNotEmpty()) groups.add(0, rest)
            groups.joinToString(",") + "," + last3
        }
        return if (neg) "-$formatted" else formatted
    }

    /** Formats a live task countdown string (`HH:MM:SS` or `LATE · HH:MM:SS`). */
    fun formatCountdown(remainingMs: Long): Pair<String, Boolean> {
        val late = remainingMs < 0L
        val absSec = kotlin.math.abs(remainingMs) / 1000L
        val h = absSec / 3600L
        val m = (absSec % 3600L) / 60L
        val s = absSec % 60L
        val clock = String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        return (if (late) "LATE · $clock" else clock) to late
    }

    /**
     * Single lightweight deterministic responder (Arjun replies first, then matching specialist
     * including `raksha-sentinel` for security questions). Runs instantaneously offline on 4 GB RAM phones.
     */
    fun buildTeamReplies(
        userText: String,
        members: List<TeamMemberState>,
        isTrialActive: Boolean,
        trialDay: Int
    ): List<Pair<TeamMemberState, String>> {
        val low = userText.trim().lowercase(Locale.ROOT)
        val arjun = members.firstOrNull { it.id == "arjun" } ?: members.firstOrNull() ?: return emptyList()
        val replies = mutableListOf<Pair<TeamMemberState, String>>()

        val trialTag = if (isTrialActive) " (ट्रायल दिन $trialDay/7)" else ""
        val procrastination = listOf("kal", "aaj nahi", "baad me", "mood", "tired", "skip", "कल", "आज नहीं", "बाद में").any { low.contains(it) }
        val arjunReply = if (procrastination) {
            "बॉस, सम्मान के साथ — आज टाला तो चेन रुक जाएगी$trialTag! सिर्फ़ 10 मिनट का पहला स्टेप अभी निपटा लो, रविवार रात 8 बजे मीटिंग में हिसाब होगा और मेरे CineCoins दाँव पर हैं!"
        } else {
            "समझ गया बॉस! मैंने टीम को आदेश दे दिया है$trialTag — डेडलाइन लॉक है, कोई ढिलाई नहीं चलेगी।"
        }
        replies += arjun to arjunReply

        val specialist = members
            .filter { it.id != "arjun" }
            .firstOrNull { m -> m.keywords.any { kw -> low.contains(kw) } }
            ?: members.firstOrNull { it.id == "anaya" }

        if (specialist != null) {
            val specMsg = when (specialist.id) {
                "kabir" -> "बॉस, मैं असली लिंक और व्यूज़ प्रूफ़ के साथ रिसर्च ला रहा हूँ — बिना डेटा कुछ नहीं भेजूँगा!"
                "meera" -> "मैं इसे क्रम में लगाकर 6 चैनलों के लिए बेस्ट वीडियो ऑप्शन तय कर रही हूँ।"
                "anaya" -> "अरे यार, मेरे CineCoins कट जाएँगे — स्क्रिप्ट कार्ड तैयार रख रही हूँ, बस हाँ बोलो!"
                "naina" -> "बेसिक एडिट पास नहीं होगा! फ़ाइनल कट भेजते ही पेस और हुक चेक करूँगी।"
                "isha" -> "5 दमदार टाइटल और 3 थंबनेल आइडिया अभी तैयार हो रहे हैं!"
                "tara" -> "कैप्शन और पोस्टिंग टाइम सेट है, रेंडर मिलते ही ड्राफ़्ट कर दूँगी!"
                "diya" -> "केवल असली आँकड़े दर्ज कर रही हूँ — सुबह 10:30 पर एक लाइन में सच!"
                "kavya" -> "DM और कमेंट्स पर नज़र है — स्पॉन्सरशिप आए तो बिना आपकी हाँ के रिप्लाई नहीं भेजूँगी।"
                "riya" -> "1 तारीख़ के CineCoins पे-डे और शनिवार की असली रिपोर्ट का पूरा हिसाब अपडेटेड है।"
                "zoya" -> "रुकिए! पहले इसमें 1 उल्टा एंगल जोड़ते हैं वरना वीडियो बेसिक लगेगा!"
                RakshaSecurityGuard.AGENT_ID -> "🛡️ सुरक्षा जाँच सक्रिय है — SHA-256 पहचान लॉक, प्लगइन स्कैन और API लीक गार्ड चालू हैं।"
                else -> "जी बॉस, अपने हिस्से का काम समय पर पूरा करूँगी!"
            }
            replies += specialist to specMsg
        }
        return replies
    }
}

/** Local SQLite repository for CineCode-AI Team Control Room (`cinecode_team_control_room.db`). */
object TeamControlRoomStore {
    private const val DB_NAME = "cinecode_team_control_room.db"
    private const val DB_VERSION = 2
    private const val TABLE_META = "team_meta"
    private const val TABLE_MEMBERS = "team_members"
    private const val TABLE_CHAT = "team_chat"
    private const val TABLE_TODOS = "team_todos"

    private var helper: TeamDbHelper? = null
    private val _snapshot = MutableStateFlow(TeamControlSnapshot())
    val snapshot: StateFlow<TeamControlSnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun init(context: Context): TeamControlSnapshot {
        val dbHelper = helper ?: TeamDbHelper(context.applicationContext).also { helper = it }
        val db = dbHelper.writableDatabase
        seedIfNeeded(db)
        return reload(db)
    }

    fun badge(context: Context): String {
        val snap = runCatching { init(context) }.getOrNull() ?: return "11+1 AI"
        return if (snap.isTrialActive) "Trial ${snap.trialDayNumber}/${snap.trialDays}" else "11+1 Active"
    }

    @Synchronized
    fun postUserMessage(context: Context, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val db = ensureDb(context)
        val now = System.currentTimeMillis()
        insertChat(db, "you", TeamControlRoomRules.DEFAULT_OWNER_NAME, "👑", clean, now, isUser = true)

        val current = reload(db)
        val replies = TeamControlRoomRules.buildTeamReplies(
            userText = clean,
            members = current.members,
            isTrialActive = current.isTrialActive,
            trialDay = current.trialDayNumber
        )
        replies.forEachIndexed { idx, (member, msg) ->
            insertChat(db, member.id, member.name, member.avatarEmoji, msg, now + 100L + idx * 120L, isUser = false)
        }
        reload(db)
    }

    /**
     * Live AI team turn: persists user message right away, routes to the chosen / `@mentioned`
     * specialist using [TeamAgentBrain] (respecting `Settings → AI Providers`), and updates the
     * specialist's `last_update` in SQLite. Falls back transparently to offline reply if no key is ON.
     */
    suspend fun runLiveTeamMessage(
        context: Context,
        text: String,
        channelName: String,
        explicitMemberId: String? = null
    ): TeamLiveReply {
        val clean = text.trim()
        if (clean.isEmpty()) return TeamLiveReply(false, "", "Empty", false)
        val snapBefore = synchronized(this) {
            val db = ensureDb(context)
            insertChat(db, "you", TeamControlRoomRules.DEFAULT_OWNER_NAME, "👑", clean, System.currentTimeMillis(), isUser = true)
            reload(db)
        }
        val targetId = TeamAgentBrainRules.resolveTargetAgentId(clean, explicitMemberId, snapBefore.members)
        val targetMember = snapBefore.members.firstOrNull { it.id == targetId }
            ?: snapBefore.members.firstOrNull { it.id == "arjun" }
            ?: snapBefore.members.first()
        val channel = TeamControlRoomRules.MANAGED_CHANNELS.firstOrNull { it.name == channelName }
            ?: TeamControlRoomRules.MANAGED_CHANNELS.first()

        val liveReply = TeamAgentBrain.runSpecialistTurn(
            context = context,
            userText = clean,
            targetMember = targetMember,
            channel = channel,
            recentChat = snapBefore.chat
        )

        synchronized(this) {
            val db = ensureDb(context)
            val now = System.currentTimeMillis()
            if (liveReply.isLiveAi && liveReply.text.isNotBlank()) {
                val formatted = "${liveReply.text}\n[${liveReply.providerLabel} · Live AI]"
                insertChat(db, targetMember.id, targetMember.name, targetMember.avatarEmoji, formatted, now, isUser = false)
                db.update(
                    TABLE_MEMBERS,
                    ContentValues().apply { put("last_update", liveReply.text.take(120)) },
                    "id = ?",
                    arrayOf(targetMember.id)
                )
            } else {
                val fallback = TeamControlRoomRules.buildTeamReplies(
                    userText = clean,
                    members = snapBefore.members,
                    isTrialActive = snapBefore.isTrialActive,
                    trialDay = snapBefore.trialDayNumber
                )
                val first = fallback.firstOrNull { it.first.id == targetMember.id } ?: fallback.lastOrNull()
                val body = if (first != null) {
                    "${first.second}\n${TeamAgentBrainRules.OFFLINE_HINT_HI}"
                } else {
                    TeamAgentBrainRules.OFFLINE_HINT_HI
                }
                insertChat(db, targetMember.id, targetMember.name, targetMember.avatarEmoji, body, now, isUser = false)
            }
            reload(db)
        }
        return liveReply
    }

    /** Executes an assigned To-Do card using that specialist's real AI brain inside Team Group Chat. */
    suspend fun runTodoWithAi(
        context: Context,
        todo: TeamTodoItem,
        channelName: String
    ): TeamLiveReply {
        val taskPrompt = "टास्क पूरा करो (चैनल: $channelName): ${todo.title}"
        return runLiveTeamMessage(
            context = context,
            text = taskPrompt,
            channelName = channelName,
            explicitMemberId = todo.assigneeId
        )
    }

    @Synchronized
    fun addTodo(context: Context, title: String, assigneeId: String, hoursAhead: Int = 2) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val db = ensureDb(context)
        val snap = reload(db)
        val member = snap.members.firstOrNull { it.id == assigneeId } ?: snap.members.first()
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("title", clean)
            put("assignee_id", member.id)
            put("assignee_name", member.name)
            put("deadline_ms", now + hoursAhead.coerceIn(1, 72) * 3_600_000L)
            put("status", "PENDING")
            put("created_at_ms", now)
        }
        db.insert(TABLE_TODOS, null, cv)
        insertChat(
            db, "arjun", "Arjun", "👨‍💼",
            "नया टास्क लॉक: \"$clean\" (${member.name}) — डेडलाइन ${hoursAhead} घंटे!",
            now + 50L, isUser = false
        )
        reload(db)
    }

    @Synchronized
    fun resolveTodo(context: Context, todoId: Long, done: Boolean) {
        val db = ensureDb(context)
        val snap = reload(db)
        val todo = snap.todos.firstOrNull { it.id == todoId } ?: return
        if (todo.status != "PENDING") return
        val now = System.currentTimeMillis()

        val statusVal = if (done) "DONE" else "MISSED"
        db.update(TABLE_TODOS, ContentValues().apply { put("status", statusVal) }, "id = ?", arrayOf(todoId.toString()))

        if (done) {
            val updatedShorts = (snap.monthlyShortDone + 1).coerceAtMost(snap.monthlyShortTarget)
            putMeta(db, "monthly_short_done", updatedShorts.toString())
            val member = snap.members.firstOrNull { it.id == todo.assigneeId }
            if (member != null && !member.isReservedSlot) {
                db.update(
                    TABLE_MEMBERS,
                    ContentValues().apply {
                        put("status", "Paid")
                        put("last_update", "पूरा हुआ: ${todo.title}")
                    },
                    "id = ?",
                    arrayOf(member.id)
                )
            }
            insertChat(
                db, "arjun", "Arjun", "👨‍💼",
                "शाबाश! \"${todo.title}\" हो गया — चेन चालू है, सभी के CineCoins सुरक्षित हैं!",
                now, isUser = false
            )
        } else {
            val cuts = TeamControlRoomRules.computeChainStopCut(
                members = snap.members,
                failedMemberId = todo.assigneeId,
                penalty = TeamControlRoomRules.DEFAULT_MISS_PENALTY,
                isTrialActive = snap.isTrialActive
            )
            for (cut in cuts) {
                val orig = snap.members.firstOrNull { it.id == cut.memberId } ?: continue
                val cv = ContentValues().apply {
                    put("current_salary", cut.remainingSalary)
                    put("deducted_amount", orig.deductedAmount + cut.amountCut)
                    put("status", if (cut.trialLoggedOnly) "Trial" else "Cut")
                    put("last_update", cut.reason)
                }
                db.update(TABLE_MEMBERS, cv, "id = ?", arrayOf(cut.memberId))
            }
            val msg = if (snap.isTrialActive) {
                "\"${todo.title}\" मिस हुआ! अभी ट्रायल दिन ${snap.trialDayNumber}/${snap.trialDays} है, इसलिए 0 CineCoins कटौती — सिर्फ़ हिसाब दर्ज किया है।"
            } else {
                val cutLine = cuts.joinToString(", ") { "${it.memberName}: -${TeamControlRoomRules.formatIndianNumber(it.amountCut)}" }
                "चेन रुकी! \"${todo.title}\" मिस होने पर CineCoins कटौती लागू: $cutLine।"
            }
            insertChat(db, "arjun", "Arjun", "👨‍💼", msg, now, isUser = false)
        }
        reload(db)
    }

    private fun ensureDb(context: Context): SQLiteDatabase {
        val dbHelper = helper ?: TeamDbHelper(context.applicationContext).also { helper = it }
        return dbHelper.writableDatabase.also { seedIfNeeded(it) }
    }

    private fun seedIfNeeded(db: SQLiteDatabase) {
        val memberCount = db.rawQuery("SELECT COUNT(*) FROM $TABLE_MEMBERS", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val now = System.currentTimeMillis()
        if (memberCount == 0) {
            putMeta(db, "team_name", "CineCode Creator Squad")
            putMeta(db, "owner_name", TeamControlRoomRules.DEFAULT_OWNER_NAME)
            putMeta(db, "currency_name", TeamControlRoomRules.DEFAULT_CURRENCY_NAME)
            putMeta(db, "trial_started_ms", now.toString())
            putMeta(db, "trial_days", TeamControlRoomRules.DEFAULT_TRIAL_DAYS.toString())
            putMeta(db, "monthly_long_target", "8")
            putMeta(db, "monthly_long_done", "3")
            putMeta(db, "monthly_short_target", "30")
            putMeta(db, "monthly_short_done", "13")
            putMeta(db, "monthly_live_target", "1")
            putMeta(db, "monthly_live_done", "0")

            for (m in TeamControlRoomRules.defaultRosterWithSecurity()) {
                insertMemberIgnore(db, m)
            }
        } else {
            // Ensure upgrades from v1 migrate currency, owner name, and reserved Slot #12 safely.
            putMeta(db, "owner_name", TeamControlRoomRules.DEFAULT_OWNER_NAME)
            val curCurrency = db.rawQuery("SELECT meta_value FROM $TABLE_META WHERE meta_key = 'currency_name'", null).use { c ->
                if (c.moveToFirst()) c.getString(0) else ""
            }
            if (curCurrency.isBlank() || curCurrency == "CineCode Gems") {
                putMeta(db, "currency_name", TeamControlRoomRules.DEFAULT_CURRENCY_NAME)
            }
            insertMemberIgnore(db, TeamControlRoomRules.reservedSecurityMember())
        }

        val chatCount = db.rawQuery("SELECT COUNT(*) FROM $TABLE_CHAT", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        if (chatCount == 0) {
            insertChat(db, "arjun", "Arjun", "👨‍💼", "बॉस, आज का शूट होना ही है! रविवार रात 8:00 बजे मीटिंग और 1 तारीख़ को CineCoins पे-डे तय है (7 दिन ट्रायल चालू)।", now - 240_000L, false)
            insertChat(db, "anaya", "Anaya", "✍️", "अरे मेरे CineCoins कट जाएँगे यार, स्क्रिप्ट कार्ड तैयार हैं — बस शुरू करो!", now - 160_000L, false)
            insertChat(db, RakshaSecurityGuard.AGENT_ID, "Raksha", "🛡️", "सुरक्षा स्लॉट #12 सक्रिय — SHA-256 पहचान लॉक व प्लगइन स्कैन तैयार हैं।", now - 90_000L, false)
        }

        val todoCount = db.rawQuery("SELECT COUNT(*) FROM $TABLE_TODOS", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        if (todoCount == 0) {
            val defaults = listOf(
                Triple("आज की क्लिप रेंडर और QA डेडलाइन", "naina", 2L * 3_600_000L + 14L * 60_000L),
                Triple("SRNDocs के लिए प्रूफ़ सहित 3 नए टॉपिक", "kabir", 4L * 3_600_000L),
                Triple("Maha Pauranik अगली स्क्रिप्ट हुक फाइनल", "anaya", 6L * 3_600_000L)
            )
            defaults.forEachIndexed { idx, (title, aid, offset) ->
                val memberName = TeamControlRoomRules.defaultMembers().firstOrNull { it.id == aid }?.name ?: "Arjun"
                db.insert(TABLE_TODOS, null, ContentValues().apply {
                    put("title", title)
                    put("assignee_id", aid)
                    put("assignee_name", memberName)
                    put("deadline_ms", now + offset)
                    put("status", "PENDING")
                    put("created_at_ms", now + idx)
                })
            }
        }
    }

    private fun insertMemberIgnore(db: SQLiteDatabase, m: TeamMemberState) {
        val cv = ContentValues().apply {
            put("id", m.id)
            put("name", m.name)
            put("role", m.role)
            put("avatar_emoji", m.avatarEmoji)
            put("accent_hex", m.accentHex)
            put("base_salary", m.baseSalary)
            put("current_salary", m.currentSalary)
            put("deducted_amount", m.deductedAmount)
            put("bonus_amount", m.bonusAmount)
            put("monthly_target", m.monthlyTarget)
            put("chain_order", m.chainOrder)
            put("chain_rule", m.chainRule)
            put("status", m.status)
            put("last_update", m.lastUpdate)
            put("is_reserved_slot", if (m.isReservedSlot) 1 else 0)
        }
        db.insertWithOnConflict(TABLE_MEMBERS, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun putMeta(db: SQLiteDatabase, key: String, value: String) {
        val cv = ContentValues().apply {
            put("meta_key", key)
            put("meta_value", value)
        }
        db.insertWithOnConflict(TABLE_META, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun insertChat(
        db: SQLiteDatabase,
        senderId: String,
        senderName: String,
        senderEmoji: String,
        body: String,
        createdAtMs: Long,
        isUser: Boolean
    ) {
        val cv = ContentValues().apply {
            put("sender_id", senderId)
            put("sender_name", senderName)
            put("sender_emoji", senderEmoji)
            put("body", body)
            put("created_at_ms", createdAtMs)
            put("is_user", if (isUser) 1 else 0)
        }
        db.insert(TABLE_CHAT, null, cv)
    }

    private fun reload(db: SQLiteDatabase): TeamControlSnapshot {
        val meta = mutableMapOf<String, String>()
        db.rawQuery("SELECT meta_key, meta_value FROM $TABLE_META", null).use { c ->
            while (c.moveToNext()) meta[c.getString(0)] = c.getString(1)
        }
        val keywordMap = TeamControlRoomRules.defaultRosterWithSecurity().associate { it.id to it.keywords }
        val members = mutableListOf<TeamMemberState>()
        db.rawQuery("SELECT * FROM $TABLE_MEMBERS ORDER BY is_reserved_slot ASC, base_salary DESC", null).use { c ->
            val reservedIdx = c.getColumnIndex("is_reserved_slot")
            while (c.moveToNext()) {
                val id = c.getString(c.getColumnIndexOrThrow("id"))
                val isReserved = if (reservedIdx >= 0) c.getInt(reservedIdx) == 1 else id == RakshaSecurityGuard.AGENT_ID
                members += TeamMemberState(
                    id = id,
                    name = c.getString(c.getColumnIndexOrThrow("name")),
                    role = c.getString(c.getColumnIndexOrThrow("role")),
                    avatarEmoji = c.getString(c.getColumnIndexOrThrow("avatar_emoji")),
                    accentHex = c.getLong(c.getColumnIndexOrThrow("accent_hex")),
                    baseSalary = c.getLong(c.getColumnIndexOrThrow("base_salary")),
                    currentSalary = c.getLong(c.getColumnIndexOrThrow("current_salary")),
                    deductedAmount = c.getLong(c.getColumnIndexOrThrow("deducted_amount")),
                    bonusAmount = c.getLong(c.getColumnIndexOrThrow("bonus_amount")),
                    monthlyTarget = c.getString(c.getColumnIndexOrThrow("monthly_target")),
                    chainOrder = c.getInt(c.getColumnIndexOrThrow("chain_order")),
                    chainRule = c.getString(c.getColumnIndexOrThrow("chain_rule")),
                    status = c.getString(c.getColumnIndexOrThrow("status")),
                    lastUpdate = c.getString(c.getColumnIndexOrThrow("last_update")),
                    keywords = keywordMap[id].orEmpty(),
                    isReservedSlot = isReserved
                )
            }
        }
        val chats = mutableListOf<TeamChatMessage>()
        db.rawQuery("SELECT * FROM $TABLE_CHAT ORDER BY created_at_ms DESC LIMIT 40", null).use { c ->
            while (c.moveToNext()) {
                chats += TeamChatMessage(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    senderId = c.getString(c.getColumnIndexOrThrow("sender_id")),
                    senderName = c.getString(c.getColumnIndexOrThrow("sender_name")),
                    senderEmoji = c.getString(c.getColumnIndexOrThrow("sender_emoji")),
                    body = c.getString(c.getColumnIndexOrThrow("body")),
                    createdAtMs = c.getLong(c.getColumnIndexOrThrow("created_at_ms")),
                    isUser = c.getInt(c.getColumnIndexOrThrow("is_user")) == 1
                )
            }
        }
        val todos = mutableListOf<TeamTodoItem>()
        db.rawQuery("SELECT * FROM $TABLE_TODOS ORDER BY CASE status WHEN 'PENDING' THEN 0 ELSE 1 END, deadline_ms ASC LIMIT 25", null).use { c ->
            while (c.moveToNext()) {
                todos += TeamTodoItem(
                    id = c.getLong(c.getColumnIndexOrThrow("id")),
                    title = c.getString(c.getColumnIndexOrThrow("title")),
                    assigneeId = c.getString(c.getColumnIndexOrThrow("assignee_id")),
                    assigneeName = c.getString(c.getColumnIndexOrThrow("assignee_name")),
                    deadlineMs = c.getLong(c.getColumnIndexOrThrow("deadline_ms")),
                    status = c.getString(c.getColumnIndexOrThrow("status")),
                    createdAtMs = c.getLong(c.getColumnIndexOrThrow("created_at_ms"))
                )
            }
        }
        val now = System.currentTimeMillis()
        val trialStart = meta["trial_started_ms"]?.toLongOrNull() ?: now
        val trialDays = meta["trial_days"]?.toIntOrNull() ?: TeamControlRoomRules.DEFAULT_TRIAL_DAYS
        val snap = TeamControlSnapshot(
            teamName = meta["team_name"] ?: "CineCode Creator Squad",
            ownerName = meta["owner_name"] ?: TeamControlRoomRules.DEFAULT_OWNER_NAME,
            currencyName = meta["currency_name"] ?: TeamControlRoomRules.DEFAULT_CURRENCY_NAME,
            trialStartedMs = trialStart,
            trialDays = trialDays,
            isTrialActive = TeamControlRoomRules.isInTrialPeriod(trialStart, now, trialDays),
            trialDayNumber = TeamControlRoomRules.trialDayNumber(trialStart, now, trialDays),
            monthlyLongTarget = meta["monthly_long_target"]?.toIntOrNull() ?: 8,
            monthlyLongDone = meta["monthly_long_done"]?.toIntOrNull() ?: 3,
            monthlyShortTarget = meta["monthly_short_target"]?.toIntOrNull() ?: 30,
            monthlyShortDone = meta["monthly_short_done"]?.toIntOrNull() ?: 13,
            monthlyLiveTarget = meta["monthly_live_target"]?.toIntOrNull() ?: 1,
            monthlyLiveDone = meta["monthly_live_done"]?.toIntOrNull() ?: 0,
            members = members.ifEmpty { TeamControlRoomRules.defaultRosterWithSecurity() },
            chat = chats.reversed(),
            todos = todos
        )
        _snapshot.value = snap
        return snap
    }

    private class TeamDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_META (meta_key TEXT PRIMARY KEY, meta_value TEXT NOT NULL)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_MEMBERS (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    role TEXT NOT NULL,
                    avatar_emoji TEXT NOT NULL,
                    accent_hex INTEGER NOT NULL,
                    base_salary INTEGER NOT NULL,
                    current_salary INTEGER NOT NULL,
                    deducted_amount INTEGER NOT NULL DEFAULT 0,
                    bonus_amount INTEGER NOT NULL DEFAULT 0,
                    monthly_target TEXT NOT NULL,
                    chain_order INTEGER NOT NULL,
                    chain_rule TEXT NOT NULL,
                    status TEXT NOT NULL,
                    last_update TEXT NOT NULL,
                    is_reserved_slot INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_CHAT (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    sender_id TEXT NOT NULL,
                    sender_name TEXT NOT NULL,
                    sender_emoji TEXT NOT NULL,
                    body TEXT NOT NULL,
                    created_at_ms INTEGER NOT NULL,
                    is_user INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_TODOS (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    assignee_id TEXT NOT NULL,
                    assignee_name TEXT NOT NULL,
                    deadline_ms INTEGER NOT NULL,
                    status TEXT NOT NULL,
                    created_at_ms INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                runCatching {
                    db.execSQL("ALTER TABLE $TABLE_MEMBERS ADD COLUMN is_reserved_slot INTEGER NOT NULL DEFAULT 0")
                }
            }
        }
    }
}
