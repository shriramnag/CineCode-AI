package ai.antigem.myraa

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Lightweight 11-Member AI Team ("Team Control Room") backed by one single AI brain
 * and one local Android SQLite database (`cinecode_team_control_room.db`).
 *
 * Zero background daemons/services — optimized strictly for 4 GB RAM phones.
 */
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
    val status: String, // "Paid", "Trial", "Pending", "Cut"
    val lastUpdate: String,
    val keywords: List<String> = emptyList()
) {
    val isAtRisk: Boolean get() = currentSalary < (baseSalary / 2L)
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
    val currencyName: String = "CineCode Gems",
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
    val members: List<TeamMemberState> = TeamControlRoomRules.defaultMembers(),
    val chat: List<TeamChatMessage> = emptyList(),
    val todos: List<TeamTodoItem> = emptyList()
) {
    val totalBudget: Long get() = members.sumOf { it.baseSalary }
    val totalRemaining: Long get() = members.sumOf { it.currentSalary }
    val totalCut: Long get() = members.sumOf { it.deductedAmount }
    val overallProgressPercent: Int
        get() {
            val total = (monthlyLongTarget + monthlyShortTarget + monthlyLiveTarget).coerceAtLeast(1)
            val done = (monthlyLongDone + monthlyShortDone + monthlyLiveDone).coerceIn(0, total)
            return ((done * 100f) / total).toInt()
        }
}

/** Pure JVM-testable rules for the 11-member AI Team, 7-day trial period, chain cuts & single-AI replies. */
object TeamControlRoomRules {
    const val DEFAULT_TRIAL_DAYS = 7
    const val DAY_MS = 24L * 60L * 60L * 1000L
    const val DEFAULT_MISS_PENALTY = 10_000L
    const val DEFAULT_ARJUN_CHAIN_PENALTY = 15_000L

    /** Visual chain sequence shown in the top Chain Strip (`Arjun` commands all, `Zoya` challenges). */
    val CHAIN_STRIP_IDS: List<String> = listOf(
        "kabir", "meera", "anaya", "you", "naina", "isha", "tara", "diya", "kavya", "riya"
    )

    fun defaultMembers(): List<TeamMemberState> = listOf(
        TeamMemberState(
            id = "arjun", name = "Arjun", role = "Manager & Lead",
            avatarEmoji = "👨‍💼", accentHex = 0xFFF5A623,
            baseSalary = 200_000L, currentSalary = 200_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "8 Long + 30 Shorts + 1 Live",
            chainOrder = 0,
            chainRule = "पूरी चेन कमांड करता है; चेन रुकी तो सबसे पहले अर्जुन की सैलरी कटती है।",
            status = "Trial",
            lastUpdate = "रोल-कॉल तैयार — आज का लक्ष्य लॉक करो।",
            keywords = listOf("arjun", "manager", "plan", "deadline", "target", "report", "salary", "shoot")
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
            keywords = listOf("anaya", "script", "hook", "story", "dialogue", "card")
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
            monthlyTarget = "मासिक आय लक्ष्य + 1 बिक्री कदम/हफ़्ता",
            chainOrder = 10,
            chainRule = "शनिवार की असली पेमेंट रिपोर्ट — कोई अंदाज़ा नहीं।",
            status = "Trial",
            lastUpdate = "शनिवार को असली रिकॉर्ड के साथ रिपोर्ट दूँगी।",
            keywords = listOf("riya", "finance", "money", "paisa", "revenue", "budget", "sale")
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
            lastUpdate = "प्रतिस्पर्धी हुक रिसर्च चल रही है।",
            keywords = listOf("kabir", "research", "proof", "source", "link", "competitor", "news")
        ),
        TeamMemberState(
            id = "diya", name = "Diya", role = "Analytics",
            avatarEmoji = "📊", accentHex = 0xFF818CF8,
            baseSalary = 50_000L, currentSalary = 50_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "रोज़ 1 लाइन नंबर + सोमवार टॉप/कमज़ोर 3",
            chainOrder = 8,
            chainRule = "कल क्या चला और क्या गिरा — केवल असली डेटा।",
            status = "Trial",
            lastUpdate = "सुबह 10:30 पर असली आँकड़े दूँगी।",
            keywords = listOf("diya", "analytics", "views", "number", "stats", "growth", "data")
        ),
        TeamMemberState(
            id = "zoya", name = "Zoya", role = "Chief Experiment Officer",
            avatarEmoji = "⚡", accentHex = 0xFFFB7185,
            baseSalary = 40_000L, currentSalary = 40_000L, deductedAmount = 0L, bonusAmount = 0L,
            monthlyTarget = "1 उल्टा एंगल/Long + 1 एक्सपेरिमेंट/हफ़्ता",
            chainOrder = 11,
            chainRule = "बेसिक प्लान रोक सकती है; 5x मीडियन व्यूज़ पर बोनस!",
            status = "Trial",
            lastUpdate = "इस वीडियो का उल्टा एंगल सोच लिया है!",
            keywords = listOf("zoya", "experiment", "ulta", "viral", "bet", "risk", "angle", "basic")
        )
    )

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
     * Applies chain-stop salary cuts:
     * - During the 7-day trial period, records `amountCut = 0` (`trialLoggedOnly = true`).
     * - After the trial ends, **Arjun (Manager)** is ALWAYS cut first, then the responsible member.
     * - Salary never drops below `0L`.
     */
    fun computeChainStopCut(
        members: List<TeamMemberState>,
        failedMemberId: String,
        penalty: Long = DEFAULT_MISS_PENALTY,
        isTrialActive: Boolean
    ): List<TeamChainCut> {
        val cuts = mutableListOf<TeamChainCut>()
        val arjun = members.firstOrNull { it.id == "arjun" }
        val target = members.firstOrNull { it.id == failedMemberId }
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
     * Single lightweight deterministic responder (Arjun replies first, then the matching specialist).
     * Runs instantaneously offline on 4 GB RAM phones with zero extra LLM calls or background daemons.
     */
    fun buildTeamReplies(
        userText: String,
        members: List<TeamMemberState>,
        isTrialActive: Boolean,
        trialDay: Int
    ): List<Pair<TeamMemberState, String>> {
        val low = userText.trim().lowercase(Locale.ROOT)
        val arjun = members.first { it.id == "arjun" }
        val replies = mutableListOf<Pair<TeamMemberState, String>>()

        val trialTag = if (isTrialActive) " (ट्रायल दिन $trialDay/7)" else ""
        val procrastination = listOf("kal", "aaj nahi", "baad me", "mood", "tired", "skip", "कल", "आज नहीं", "बाद में").any { low.contains(it) }
        val arjunReply = if (procrastination) {
            "बॉस, सम्मान के साथ — आज टाला तो चेन रुक जाएगी$trialTag! सिर्फ़ 10 मिनट का पहला स्टेप अभी निपटा लो, मेरी सैलरी दाँव पर है!"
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
                "meera" -> "मैं इसे क्रम में लगाकर 2 बेस्ट वीडियो ऑप्शन तय कर रही हूँ।"
                "anaya" -> "अरे यार, मेरी सैलरी कट जाएगी — स्क्रिप्ट कार्ड तैयार रख रही हूँ, बस हाँ बोलो!"
                "naina" -> "बेसिक एडिट पास नहीं होगा! फ़ाइनल कट भेजते ही पेस और हुक चेक करूँगी।"
                "isha" -> "5 दमदार टाइटल और 3 थंबनेल आइडिया अभी तैयार हो रहे हैं!"
                "tara" -> "कैप्शन और पोस्टिंग टाइम सेट है, रेंडर मिलते ही ड्राफ़्ट कर दूँगी!"
                "diya" -> "केवल असली आँकड़े दर्ज कर रही हूँ — सुबह 10:30 पर एक लाइन में सच!"
                "kavya" -> "DM और कमेंट्स पर नज़र है — स्पॉन्सरशिप आए तो बिना आपकी हाँ के रिप्लाई नहीं भेजूँगी।"
                "riya" -> "बजट और असली रिकॉर्ड अपडेटेड है — शनिवार की रिपोर्ट में पक्का हिसाब मिलेगा।"
                "zoya" -> "रुकिए! पहले इसमें 1 उल्टा एंगल जोड़ते हैं वरना वीडियो बेसिक लगेगा!"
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
    private const val DB_VERSION = 1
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
        val snap = runCatching { init(context) }.getOrNull() ?: return "11 AI"
        return if (snap.isTrialActive) "Trial ${snap.trialDayNumber}/${snap.trialDays}" else "11 Active"
    }

    @Synchronized
    fun postUserMessage(context: Context, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val db = ensureDb(context)
        val now = System.currentTimeMillis()
        insertChat(db, "you", "YOU (Boss)", "👑", clean, now, isUser = true)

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
            if (member != null) {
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
                "शाबाश! \"${todo.title}\" हो गया — चेन चालू है, सभी की सैलरी सुरक्षित है!",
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
                "\"${todo.title}\" मिस हुआ! अभी ट्रायल दिन ${snap.trialDayNumber}/${snap.trialDays} है, इसलिए ₹0 कटौती — सिर्फ़ हिसाब दर्ज किया है।"
            } else {
                val cutLine = cuts.joinToString(", ") { "${it.memberName}: -${TeamControlRoomRules.formatIndianNumber(it.amountCut)}" }
                "चेन रुकी! \"${todo.title}\" मिस होने पर कटौती लागू: $cutLine।"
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
            putMeta(db, "currency_name", "CineCode Gems")
            putMeta(db, "trial_started_ms", now.toString())
            putMeta(db, "trial_days", TeamControlRoomRules.DEFAULT_TRIAL_DAYS.toString())
            putMeta(db, "monthly_long_target", "8")
            putMeta(db, "monthly_long_done", "3")
            putMeta(db, "monthly_short_target", "30")
            putMeta(db, "monthly_short_done", "13")
            putMeta(db, "monthly_live_target", "1")
            putMeta(db, "monthly_live_done", "0")

            for (m in TeamControlRoomRules.defaultMembers()) {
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
                }
                db.insertWithOnConflict(TABLE_MEMBERS, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }

        val chatCount = db.rawQuery("SELECT COUNT(*) FROM $TABLE_CHAT", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        if (chatCount == 0) {
            insertChat(db, "arjun", "Arjun", "👨‍💼", "बॉस, आज का शूट होना ही है! 7 दिन का ट्रायल चालू है — अभी सिर्फ़ हिसाब दर्ज होगा।", now - 240_000L, false)
            insertChat(db, "anaya", "Anaya", "✍️", "अरे मेरी सैलरी कट जाएगी यार, स्क्रिप्ट कार्ड तैयार हैं — बस शुरू करो!", now - 160_000L, false)
            insertChat(db, "zoya", "Zoya", "⚡", "पहले मेरा उल्टा एंगल सुन लेना, बेसिक वीडियो नहीं बनने दूँगी!", now - 90_000L, false)
        }

        val todoCount = db.rawQuery("SELECT COUNT(*) FROM $TABLE_TODOS", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        if (todoCount == 0) {
            val defaults = listOf(
                Triple("आज की क्लिप रेंडर और QA डेडलाइन", "naina", 2L * 3_600_000L + 14L * 60_000L),
                Triple("प्रूफ़ लिंक के साथ 3 नए क्लिप टॉपिक", "kabir", 4L * 3_600_000L),
                Triple("अगली स्क्रिप्ट हुक और शूट-कार्ड फाइनल", "anaya", 6L * 3_600_000L)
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
        val keywordMap = TeamControlRoomRules.defaultMembers().associate { it.id to it.keywords }
        val members = mutableListOf<TeamMemberState>()
        db.rawQuery("SELECT * FROM $TABLE_MEMBERS ORDER BY base_salary DESC", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(c.getColumnIndexOrThrow("id"))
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
                    keywords = keywordMap[id].orEmpty()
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
            currencyName = meta["currency_name"] ?: "CineCode Gems",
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
            members = members.ifEmpty { TeamControlRoomRules.defaultMembers() },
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
                    last_update TEXT NOT NULL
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

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
}
