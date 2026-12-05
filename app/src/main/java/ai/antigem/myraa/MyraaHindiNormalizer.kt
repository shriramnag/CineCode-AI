package ai.antigem.myraa

import java.util.Locale

/**
 * Pure Hindi & Hinglish Text Normalization + Sentence Streaming Splitter.
 *
 * Ensures numbers, currency, percentages, version numbers, ratios, symbols, and English
 * abbreviations are converted into clean spoken Hindi/Hinglish words BEFORE passing chunks
 * to Android TextToSpeech, preventing robotic stutters.
 */
object MyraaHindiNormalizer {

    private val ONES_AND_TENS = arrayOf(
        "शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ",
        "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस",
        "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस",
        "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस",
        "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास",
        "पचास", "इक्यावन", "बावन", "तिरेपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ",
        "साठ", "इकसठ", "बासठ", "तिरसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर",
        "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छियत्तर", "सतहत्तर", "अठहत्तर", "उनासी",
        "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सतासी", "अठासी", "नवासी",
        "नब्बे", "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे"
    )

    private val ABBREVIATIONS = mapOf(
        "AI" to "ए आई",
        "API" to "ए पी आई",
        "APIS" to "ए पी आई",
        "APK" to "ए पी के",
        "APKS" to "ए पी के",
        "UI" to "यू आई",
        "UX" to "यू एक्स",
        "CI" to "सी आई",
        "CD" to "सी डी",
        "TTS" to "टी टी एस",
        "STT" to "एस टी टी",
        "LLM" to "एल एल एम",
        "RAM" to "रैम",
        "ROM" to "रोम",
        "CPU" to "सी पी यू",
        "GPU" to "जी पी यू",
        "GB" to "जी बी",
        "MB" to "एम बी",
        "KB" to "के बी",
        "TB" to "टी बी",
        "FPS" to "एफ पी एस",
        "URL" to "यू आर एल",
        "HTTP" to "एच टी टी पी",
        "HTTPS" to "एच टी टी पी एस",
        "SQL" to "एस क्यू एल",
        "SQLITE" to "एस क्यू लाइट",
        "JSON" to "जेसन",
        "XML" to "एक्स एम एल",
        "ADB" to "ए डी बी",
        "SSH" to "एस एस एच",
        "USB" to "यू एस बी",
        "WIFI" to "वाई फाई",
        "PRO" to "प्रो",
        "HD" to "एच डी",
        "FHD" to "फुल एच डी",
        "YT" to "यूट्यूब",
        "IDE" to "आई डी ई",
        "SDK" to "एस डी के",
        "JDK" to "जे डी के",
        "OTA" to "ओ टी ए",
        "OK" to "ओके",
        "SMS" to "एस एम एस",
        "PDF" to "पी डी एफ",
        "VS" to "बनाम",
        "MYRAA" to "मायरा"
    )

    /** Converts an integer into natural spoken Hindi words using the Indian numbering system. */
    fun numberToHindiWords(value: Long): String {
        if (value == Long.MIN_VALUE) return "माइनस बहुत बड़ी संख्या"
        if (value < 0L) return "माइनस ${numberToHindiWords(-value)}"
        if (value < 100L) return ONES_AND_TENS[value.toInt()]
        // Very long numbers (10+ digits such as phone numbers or IDs) sound much cleaner digit-by-digit.
        if (value >= 1_000_000_000L) {
            return value.toString().map { ONES_AND_TENS[it - '0'] }.joinToString(" ")
        }

        val parts = ArrayList<String>()
        var n = value
        val crore = n / 10_000_000L
        if (crore > 0L) {
            parts.add("${numberToHindiWords(crore)} करोड़")
            n %= 10_000_000L
        }
        val lakh = n / 100_000L
        if (lakh > 0L) {
            parts.add("${numberToHindiWords(lakh)} लाख")
            n %= 100_000L
        }
        val thousand = n / 1_000L
        if (thousand > 0L) {
            parts.add("${numberToHindiWords(thousand)} हज़ार")
            n %= 1_000L
        }
        val hundred = n / 100L
        if (hundred > 0L) {
            parts.add("${ONES_AND_TENS[hundred.toInt()]} सौ")
            n %= 100L
        }
        if (n > 0L) {
            parts.add(ONES_AND_TENS[n.toInt()])
        }
        return parts.joinToString(" ")
    }

    /** Converts decimals such as `"4.05"` -> `"चार दशमलव शून्य पाँच"`. */
    fun decimalStringToHindi(raw: String): String {
        val clean = raw.replace(",", "")
        val dotIdx = clean.indexOf('.')
        if (dotIdx < 0) {
            val whole = clean.toLongOrNull() ?: return raw
            return numberToHindiWords(whole)
        }
        val leftStr = clean.substring(0, dotIdx)
        val rightStr = clean.substring(dotIdx + 1)
        val leftWords = leftStr.toLongOrNull()?.let { numberToHindiWords(it) } ?: leftStr
        val rightWords = rightStr.map { ch ->
            if (ch in '0'..'9') ONES_AND_TENS[ch - '0'] else ch.toString()
        }.joinToString(" ")
        return "$leftWords दशमलव $rightWords".trim()
    }

    /**
     * Full Hindi/Hinglish sanitizer run before queuing text into [ai.antigem.data.jarvis.JarvisVoice].
     */
    fun normalizeForTts(raw: String): String {
        var text = raw.trim()
        if (text.isBlank()) return ""

        // Strip markdown code blocks, URLs, decorative symbols, and noisy punctuation.
        text = text.replace(Regex("```[\\s\\S]*?```"), " कोड हिस्सा ")
        text = text.replace(Regex("https?://\\S+"), " वेब लिंक ")
        text = text.replace(Regex("[*_`~#<>\\[\\]{}|]+"), " ")

        // Devanagari digits -> ASCII first so numeric normalizer handles everything uniformly.
        text = convertDevanagariDigitsToAscii(text)

        // Handles @handles like @MahaPauranik nicely.
        text = text.replace(Regex("@([A-Za-z0-9_]+)")) { m ->
            val handle = m.groupValues[1]
            " एट ${splitCamelOrAcronym(handle)} "
        }

        // Aspect ratios such as 9:16 or 16:9 (do BEFORE generic ratios/times).
        text = text.replace(Regex("\\b(9|16):(16|9)\\b")) { m ->
            val a = m.groupValues[1].toLongOrNull()?.let(::numberToHindiWords) ?: m.groupValues[1]
            val b = m.groupValues[2].toLongOrNull()?.let(::numberToHindiWords) ?: m.groupValues[2]
            "$a अनुपात $b"
        }

        // Clock times like 07:30 or 14:05.
        text = text.replace(Regex("\\b(\\d{1,2}):(\\d{2})\\b")) { m ->
            val hh = m.groupValues[1].toLongOrNull()?.let(::numberToHindiWords) ?: m.groupValues[1]
            val mmVal = m.groupValues[2].toLongOrNull() ?: 0L
            if (mmVal == 0L) "$hh बजे" else "$hh बजकर ${numberToHindiWords(mmVal)} मिनट"
        }

        // Versions like v2.0.100 or 2.0.6-beta.16.
        text = text.replace(Regex("\\bv?(\\d+)\\.(\\d+)\\.(\\d+)(?:-beta\\.(\\d+))?\\b", RegexOption.IGNORE_CASE)) { m ->
            val p1 = m.groupValues[1].toLongOrNull()?.let(::numberToHindiWords) ?: m.groupValues[1]
            val p2 = m.groupValues[2].toLongOrNull()?.let(::numberToHindiWords) ?: m.groupValues[2]
            val p3 = m.groupValues[3].toLongOrNull()?.let(::numberToHindiWords) ?: m.groupValues[3]
            val beta = m.groupValues.getOrNull(4).orEmpty()
            val betaPart = if (beta.isNotBlank()) " बीटा ${beta.toLongOrNull()?.let(::numberToHindiWords) ?: beta}" else ""
            "वर्ज़न $p1 दशमलव $p2 दशमलव $p3$betaPart"
        }

        // Common unit suffixes attached to numbers (e.g., 1080p, 4GB, 38°C, 250ms, 60s).
        text = text.replace(Regex("(\\d+(?:\\.\\d+)?)\\s*°\\s*[cC]")) { m ->
            "${decimalStringToHindi(m.groupValues[1])} डिग्री सेल्सियस"
        }
        text = text.replace(Regex("(\\d+(?:[.,]\\d+)?)\\s*%")) { m ->
            "${decimalStringToHindi(m.groupValues[1].replace(",", ""))} प्रतिशत"
        }
        text = text.replace(Regex("\\b(\\d+)\\s*[pP]\\b")) { m ->
            "${numberToHindiWords(m.groupValues[1].toLongOrNull() ?: 0L)} पी"
        }
        text = text.replace(Regex("\\b(\\d+(?:\\.\\d+)?)\\s*(GB|MB|KB|TB|FPS|ms|sec|min|hr)\\b", RegexOption.IGNORE_CASE)) { m ->
            val num = decimalStringToHindi(m.groupValues[1])
            val unit = when (m.groupValues[2].uppercase(Locale.ROOT)) {
                "GB" -> "जी बी"
                "MB" -> "एम बी"
                "KB" -> "के बी"
                "TB" -> "टी बी"
                "FPS" -> "एफ पी एस"
                "MS" -> "मिली सेकंड"
                "SEC" -> "सेकंड"
                "MIN" -> "मिनट"
                "HR" -> "घंटे"
                else -> m.groupValues[2]
            }
            "$num $unit"
        }

        // Currency symbols ₹ and $.
        text = text.replace(Regex("(?:₹|Rs\\.?)\\s*(\\d+(?:,\\d+)*(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)) { m ->
            "${decimalStringToHindi(m.groupValues[1])} रुपये"
        }
        text = text.replace(Regex("\\$\\s*(\\d+(?:,\\d+)*(?:\\.\\d+)?)")) { m ->
            "${decimalStringToHindi(m.groupValues[1])} डॉलर"
        }

        // Special composite tokens like CI/CD, AI/ML, HTTP 429.
        text = text.replace(Regex("\\bCI/CD\\b", RegexOption.IGNORE_CASE), "सी आई सी डी")
        text = text.replace(Regex("\\bAI/ML\\b", RegexOption.IGNORE_CASE), "ए आई एम एल")
        text = text.replace(Regex("\\bWi-Fi\\b", RegexOption.IGNORE_CASE), "वाई फाई")

        // General symbols.
        text = text.replace("&", " और ")
        text = text.replace("+", " प्लस ")
        text = text.replace("=", " बराबर ")
        text = text.replace("/", " ")

        // Replace standalone uppercase/known abbreviations BEFORE generic number replacement.
        text = text.replace(Regex("\\b([A-Za-z]{2,10})\\b")) { m ->
            val token = m.groupValues[1]
            val mapped = ABBREVIATIONS[token.uppercase(Locale.ROOT)]
            when {
                mapped != null -> mapped
                token.length in 2..5 && token.all { it in 'A'..'Z' } -> spellLettersInHindi(token)
                else -> token
            }
        }

        // Remaining commas in formatted numbers like 1,050 -> 1050.
        text = text.replace(Regex("(\\d),(\\d{2,3})"), "$1$2")
        text = text.replace(Regex("(\\d),(\\d{2,3})"), "$1$2")

        // Remaining numbers / decimals -> Hindi words.
        text = text.replace(Regex("-?\\d+(?:\\.\\d+)?")) { m ->
            val token = m.value
            if (token.startsWith("-")) {
                "माइनस ${decimalStringToHindi(token.substring(1))}"
            } else {
                decimalStringToHindi(token)
            }
        }

        return text.replace(Regex("\\s+"), " ").trim()
    }

    /** Cleans raw STT transcript fragments for reliable command matching and memory queries. */
    fun normalizeSttInput(raw: String): String {
        return convertDevanagariDigitsToAscii(raw)
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun convertDevanagariDigitsToAscii(input: String): String {
        val out = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '\u0966'..'\u096F') {
                out.append(('0'.code + (ch.code - 0x0966)).toChar())
            } else {
                out.append(ch)
            }
        }
        return out.toString()
    }

    private fun spellLettersInHindi(token: String): String {
        val map = mapOf(
            'A' to "ए", 'B' to "बी", 'C' to "सी", 'D' to "डी", 'E' to "ई",
            'F' to "एफ", 'G' to "जी", 'H' to "एच", 'I' to "आई", 'J' to "जे",
            'K' to "के", 'L' to "एल", 'M' to "एम", 'N' to "एन", 'O' to "ओ",
            'P' to "पी", 'Q' to "क्यू", 'R' to "आर", 'S' to "एस", 'T' to "टी",
            'U' to "यू", 'V' to "वी", 'W' to "डब्ल्यू", 'X' to "एक्स", 'Y' to "वाई",
            'Z' to "ज़ेड"
        )
        return token.uppercase(Locale.ROOT).mapNotNull { map[it] }.joinToString(" ")
    }

    private fun splitCamelOrAcronym(text: String): String {
        return text.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace('_', ' ')
    }

    /**
     * Stateful low-RAM sentence splitter for SSE streaming responses.
     * Emits each complete spoken chunk immediately while avoiding false splits inside
     * numbers (`2.5`), versions (`v2.0.100`), or short numbered prefixes (`1.`).
     */
    class SentenceStreamBuffer(
        private val minChunkChars: Int = 14,
        private val softMaxChars: Int = 220
    ) {
        private val buffer = StringBuilder()

        fun append(delta: String): List<String> {
            if (delta.isEmpty()) return emptyList()
            buffer.append(delta)
            return drainComplete(force = false)
        }

        fun flush(): List<String> = drainComplete(force = true)

        fun fullAccumulatedRemainder(): String = buffer.toString().trim()

        private fun drainComplete(force: Boolean): List<String> {
            val ready = ArrayList<String>()
            while (buffer.isNotEmpty()) {
                val splitIdx = findNextSplitIndex(buffer, force)
                if (splitIdx < 0) break
                val piece = buffer.substring(0, splitIdx + 1).trim()
                buffer.delete(0, splitIdx + 1)
                if (piece.isNotBlank()) ready.add(piece)
            }
            if (force && buffer.isNotEmpty()) {
                val tail = buffer.toString().trim()
                buffer.setLength(0)
                if (tail.isNotBlank()) ready.add(tail)
            }
            return ready
        }

        private fun findNextSplitIndex(sb: CharSequence, force: Boolean): Int {
            for (i in 0 until sb.length) {
                val ch = sb[i]
                val next = if (i + 1 < sb.length) sb[i + 1] else null
                val prev = if (i > 0) sb[i - 1] else null

                val isHardBreak = ch == '।' || ch == '\u0965' || ch == '?' || ch == '!' || ch == '\n'
                val isDotBreak = ch == '.' && !isNumericOrVersionDot(sb, i, prev, next)

                if (isHardBreak || (isDotBreak && (next == null && force || next == ' ' || next == '\n'))) {
                    val candidateLen = i + 1
                    // Do not emit tiny fragments like "1." or "हाँ।" on their own before more context arrives.
                    if (candidateLen >= minChunkChars || ch == '।' || ch == '?' || ch == '!') {
                        if (!(ch == '.' && candidateLen <= 4 && prev?.isDigit() == true)) {
                            return i
                        }
                    }
                }

                if (i + 1 >= softMaxChars && (ch == ',' || ch == ';' || ch == ' ')) {
                    return i
                }
            }
            return -1
        }

        private fun isNumericOrVersionDot(sb: CharSequence, idx: Int, prev: Char?, next: Char?): Boolean {
            if (prev != null && next != null && prev.isDigit() && next.isDigit()) return true
            if (prev == '.' || next == '.') return true
            val lookbackStart = (idx - 4).coerceAtLeast(0)
            val prefix = sb.subSequence(lookbackStart, idx).toString()
            if (Regex("""v?\d+$""").containsMatchIn(prefix) && next?.isDigit() == true) return true
            return false
        }
    }
}
