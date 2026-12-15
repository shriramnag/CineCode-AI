package ai.antigem.myraa

import java.text.DecimalFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Reference-grade Kinetic Typography & Dual-Layer ASS Subtitle Engine for CineCode-AI.
 *
 * Designed from the analyzed Klickpin talking-head motion edit pattern:
 * - Behind-subject giant condensed typography (`RAISED`) & ease-out animated counters (`240 -> 550`)
 * - Foreground mixed-font phrases (Bold Sans/Display + Glowing Italic Serif + Handwritten Script)
 * - Word-by-word voiceover sync (`\kf` karaoke + timed word emphasis + overshoot pop `\t`)
 * - Animated horizontal glow underline sweep (`{\p1}` vector bar + `\clip` wipe + `\blur`)
 * - Full Hindi Devanagari (`HarfBuzz` / `libass` `\fsp0`) safety + 108 open-source fonts support.
 */
object CineCodeKineticTextEngine {

    enum class KineticStylePreset(
        val id: String,
        val labelHi: String,
        val primaryFont: String,
        val accentFont: String,
        val scriptFont: String,
        val behindFont: String,
        val defaultPrimaryHex: String,
        val defaultAccentHex: String,
        val defaultBehindHex: String
    ) {
        KLICKPIN_VIRAL_MIX(
            id = "klickpin_viral_mix",
            labelHi = "Klickpin वायरल मिक्स",
            primaryFont = "Montserrat",
            accentFont = "Playfair Display",
            scriptFont = "Caveat",
            behindFont = "Anton",
            defaultPrimaryHex = "#FFFFFF",
            defaultAccentHex = "#F5C451",
            defaultBehindHex = "#F5C451"
        ),
        BEHIND_SUBJECT_GIANT(
            id = "behind_subject_giant",
            labelHi = "आगे-पीछे जायंट",
            primaryFont = "Poppins",
            accentFont = "Instrument Serif",
            scriptFont = "Kalam",
            behindFont = "Anton",
            defaultPrimaryHex = "#FFFFFF",
            defaultAccentHex = "#F5C451",
            defaultBehindHex = "#FFFFFF"
        ),
        COUNTER_POP(
            id = "counter_pop",
            labelHi = "काउंटर (240→550)",
            primaryFont = "Plus Jakarta Sans",
            accentFont = "Cormorant Garamond",
            scriptFont = "Caveat",
            behindFont = "Bebas Neue",
            defaultPrimaryHex = "#FFFFFF",
            defaultAccentHex = "#00E5FF",
            defaultBehindHex = "#FFFFFF"
        ),
        NEON_UNDERLINE_SWEEP(
            id = "neon_underline_sweep",
            labelHi = "गोल्ड/नियॉन अंडरलाइन",
            primaryFont = "DM Sans",
            accentFont = "Playfair Display",
            scriptFont = "Pacifico",
            behindFont = "Oswald",
            defaultPrimaryHex = "#FFFFFF",
            defaultAccentHex = "#FFB020",
            defaultBehindHex = "#FFB020"
        ),
        HINDI_KAARAOKE_SHORTS(
            id = "hindi_karaoke_shorts",
            labelHi = "हिंदी देवनागरी रील्स",
            primaryFont = "Noto Sans Devanagari",
            accentFont = "Rozha One",
            scriptFont = "Kalam",
            behindFont = "Anek Devanagari",
            defaultPrimaryHex = "#FFFFFF",
            defaultAccentHex = "#FFD54F",
            defaultBehindHex = "#FFAB40"
        ),
        CUSTOM(
            id = "custom",
            labelHi = "कस्टम स्टाइल",
            primaryFont = "Montserrat",
            accentFont = "Playfair Display",
            scriptFont = "Caveat",
            behindFont = "Anton",
            defaultPrimaryHex = "#FFFFFF",
            defaultAccentHex = "#F5C451",
            defaultBehindHex = "#F5C451"
        );

        companion object {
            fun parse(raw: String?): KineticStylePreset {
                val key = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return entries.firstOrNull { it.id == key } ?: KLICKPIN_VIRAL_MIX
            }
        }
    }

    enum class KineticMotionType(val id: String, val labelHi: String) {
        SPRING_POP("spring_pop", "स्प्रिंग पॉप"),
        SLIDE_UP_BLUR("slide_up_blur", "स्लाइड व ब्लर"),
        SCALE_ZOOM("scale_zoom", "ज़ूम-इन"),
        KARAOKE_SWEEP("karaoke_sweep", "कैराओके रंग सिंक"),
        BEAT_BOUNCE("beat_bounce", "बीट बाउंस"),
        FADE_SMOOTH("fade_smooth", "स्मूथ फ़ेड");

        companion object {
            fun parse(raw: String?): KineticMotionType {
                val key = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return entries.firstOrNull { it.id == key } ?: SPRING_POP
            }
        }
    }

    enum class DepthLayerMode(val id: String, val labelHi: String) {
        FOREGROUND_ONLY("foreground_only", "केवल आगे (तेज़)"),
        BEHIND_AND_FRONT("behind_and_front", "आगे और पीछे दोनों (AI कटआउट)");

        companion object {
            fun parse(raw: String?): DepthLayerMode {
                val key = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return entries.firstOrNull { it.id == key } ?: BEHIND_AND_FRONT
            }
        }
    }

    enum class WordRole {
        AUTO,
        NORMAL_POP,
        ITALIC_GLOW,
        SCRIPT_ACCENT,
        HERO_BEHIND,
        COUNTER_BEHIND
    }

    data class TimedWord(
        val word: String,
        val startSec: Double,
        val endSec: Double,
        val role: WordRole = WordRole.AUTO,
        val counterFrom: Long? = null,
        val counterTo: Long? = null,
        val counterSuffix: String = ""
    )

    data class TimedSegment(
        val startSec: Double,
        val endSec: Double,
        val text: String
    )

    data class KineticTextConfig(
        val preset: KineticStylePreset = KineticStylePreset.KLICKPIN_VIRAL_MIX,
        val depthMode: DepthLayerMode = DepthLayerMode.BEHIND_AND_FRONT,
        val motion: KineticMotionType = KineticMotionType.SPRING_POP,
        val primaryFont: String = preset.primaryFont,
        val accentFont: String = preset.accentFont,
        val scriptFont: String = preset.scriptFont,
        val behindFont: String = preset.behindFont,
        val autoMixFonts: Boolean = true,
        val bold: Boolean = true,
        val italicAccent: Boolean = true,
        val forceAllItalic: Boolean = false,
        val fontSize: Int = 62,
        val behindFontSize: Int = 195,
        val edgeWidth: Float = 3.5f,
        val shadowBlur: Float = 5.0f,
        val textColorHex: String = preset.defaultPrimaryHex,
        val accentColorHex: String = preset.defaultAccentHex,
        val behindColorHex: String = preset.defaultBehindHex,
        val edgeColorHex: String = "#090D16",
        val drawUnderlineStreak: Boolean = true,
        val manualBehindWord: String = "",
        val counterFrom: Long? = null,
        val counterTo: Long? = null,
        val counterSuffix: String = ""
    )

    data class AssPairResult(
        val behindAss: String?,
        val frontAss: String,
        val behindCueCount: Int,
        val frontEventCount: Int
    )

    private val STOP_WORDS = setOf(
        "the", "a", "an", "and", "or", "but", "of", "in", "to", "for", "is", "are", "was",
        "were", "it", "this", "that", "there", "there's", "we", "you", "i", "on", "at", "with",
        "by", "what", "how", "have", "has", "do", "does", "so", "be", "can", "will", "my",
        "का", "के", "की", "को", "में", "से", "है", "हैं", "था", "थी", "और", "या", "पर", "एक", "यह", "वह", "जो", "तो", "ने"
    )

    private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
    private val NUMBER_TOKEN_REGEX = Regex("""^\$?(\d[\d,]*)(%?|[kKmMbB+]*)$""")

    fun containsDevanagari(text: String): Boolean = DEVANAGARI_REGEX.containsMatchIn(text)

    /**
     * Converts `#RRGGBB`, `#RGB`, or `#AARRGGBB` into ASS BGR color format `&HAABBGGRR&`.
     * Note: in ASS alpha `00` = opaque, `FF` = invisible.
     */
    fun rgbToAssBgr(hexColor: String, alphaByte: Int = 0): String {
        val clean = hexColor.trim().removePrefix("#").uppercase(Locale.ROOT)
        val expanded = when (clean.length) {
            3 -> "${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}"
            6 -> clean
            8 -> clean.substring(2, 8)
            else -> "FFFFFF"
        }
        val r = expanded.substring(0, 2)
        val g = expanded.substring(2, 4)
        val b = expanded.substring(4, 6)
        val a = String.format(Locale.US, "%02X", alphaByte.coerceIn(0, 255))
        return "&H$a$b$g$r&"
    }

    fun formatAssTime(seconds: Double): String {
        val safeMs = max(0L, (seconds * 1000.0).roundToInt().toLong())
        val h = safeMs / 3_600_000L
        val m = (safeMs % 3_600_000L) / 60_000L
        val s = (safeMs % 60_000L) / 1000L
        val cs = (safeMs % 1000L) / 10L
        return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, cs)
    }

    fun escapeAssText(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("{", "(")
            .replace("}", ")")
            .replace("\r\n", "\\N")
            .replace("\n", "\\N")

    fun escapeFfmpegFilterPath(path: String): String =
        path.replace("\\", "\\\\")
            .replace(":", "\\:")
            .replace("'", "\\'")
            .replace(",", "\\,")

    data class ParsedWordCue(
        val word: String,
        val role: WordRole,
        val counterFrom: Long? = null,
        val counterTo: Long? = null,
        val counterSuffix: String = ""
    )

    /**
     * Parses plain Hindi/English text and optional inline markers:
     * - `[behind:RAISED]` or `[पीछे:सफलता]`
     * - `[count:240->550]` or `[गिनती:0->100%]`
     * - `*word*` for forced glowing italic accent
     */
    fun parseScriptCues(script: String): List<ParsedWordCue> {
        val cueRegex = Regex("""\[(behind|पीछे):([^\]]+)]|\[(count|गिनती):(\d+)->(\d+)([^\]]*)]|\*([^*]+)\*|\S+""", RegexOption.IGNORE_CASE)
        val out = ArrayList<ParsedWordCue>()
        for (m in cueRegex.findAll(script.trim())) {
            val raw = m.value
            val behindText = m.groupValues[2].trim()
            val cntFrom = m.groupValues[4].toLongOrNull()
            val cntTo = m.groupValues[5].toLongOrNull()
            val cntSuffix = m.groupValues[6].trim()
            val italicInner = m.groupValues[7].trim()

            when {
                behindText.isNotEmpty() -> {
                    out.add(ParsedWordCue(behindText, WordRole.HERO_BEHIND))
                }
                cntFrom != null && cntTo != null -> {
                    out.add(
                        ParsedWordCue(
                            word = "$cntTo$cntSuffix",
                            role = WordRole.COUNTER_BEHIND,
                            counterFrom = cntFrom,
                            counterTo = cntTo,
                            counterSuffix = cntSuffix
                        )
                    )
                }
                italicInner.isNotEmpty() -> {
                    for (sub in italicInner.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                        out.add(ParsedWordCue(sub, WordRole.ITALIC_GLOW))
                    }
                }
                else -> {
                    out.add(ParsedWordCue(raw, WordRole.AUTO))
                }
            }
        }
        return out
    }

    /**
     * Distributes spoken words proportionally by spoken syllable/character weight across segments,
     * falling back cleanly to full video duration if segments are empty.
     */
    fun distributeWordsOverSegments(
        segments: List<TimedSegment>,
        scriptOverride: String = "",
        totalDurationSec: Double
    ): List<TimedWord> {
        val safeDur = totalDurationSec.coerceAtLeast(1.0)
        val cleanScript = scriptOverride.trim()

        if (cleanScript.isNotEmpty() && segments.isEmpty()) {
            val cues = parseScriptCues(cleanScript)
            return distributeCuesInWindow(cues, 0.15, max(0.8, safeDur - 0.15))
        }

        if (segments.isEmpty()) return emptyList()

        // If user provided an explicit script alongside transcribed audio segments, align script words across total active span
        if (cleanScript.isNotEmpty()) {
            val cues = parseScriptCues(cleanScript)
            if (cues.isEmpty()) return emptyList()
            val activeStart = segments.first().startSec.coerceIn(0.0, safeDur - 0.3)
            val activeEnd = segments.last().endSec.coerceIn(activeStart + 0.5, safeDur)
            return distributeCuesInWindow(cues, activeStart, activeEnd)
        }

        val all = ArrayList<TimedWord>()
        for (seg in segments) {
            val cues = parseScriptCues(seg.text)
            if (cues.isEmpty()) continue
            val s0 = seg.startSec.coerceIn(0.0, safeDur - 0.15)
            val s1 = seg.endSec.coerceIn(s0 + 0.25, safeDur)
            all += distributeCuesInWindow(cues, s0, s1)
        }
        return all
    }

    private fun distributeCuesInWindow(
        cues: List<ParsedWordCue>,
        startSec: Double,
        endSec: Double
    ): List<TimedWord> {
        if (cues.isEmpty()) return emptyList()
        val span = max(0.35, endSec - startSec)
        val weights = cues.map { cue ->
            max(2, cue.word.replace(Regex("[^\\p{L}\\p{N}]"), "").length).toDouble()
        }
        val totalWeight = weights.sum().coerceAtLeast(1.0)
        val result = ArrayList<TimedWord>(cues.size)
        var cursor = startSec
        for (i in cues.indices) {
            val cue = cues[i]
            val dur = if (i == cues.lastIndex) {
                max(0.14, endSec - cursor)
            } else {
                max(0.14, span * (weights[i] / totalWeight))
            }
            val next = min(endSec, cursor + dur)
            result.add(
                TimedWord(
                    word = cue.word,
                    startSec = cursor,
                    endSec = max(cursor + 0.14, next),
                    role = cue.role,
                    counterFrom = cue.counterFrom,
                    counterTo = cue.counterTo,
                    counterSuffix = cue.counterSuffix
                )
            )
            cursor = next
        }
        return result
    }

    /**
     * Groups sequential foreground words into punchy 2-4 word viral caption chunks while keeping
     * dedicated behind-subject hero/counter cues cleanly separated.
     */
    fun buildViralPhraseGroups(
        words: List<TimedWord>,
        maxWordsPerGroup: Int = 3,
        maxCharsPerGroup: Int = 22
    ): List<List<TimedWord>> {
        val fgWords = words.filter { it.role != WordRole.HERO_BEHIND && it.role != WordRole.COUNTER_BEHIND }
        if (fgWords.isEmpty()) return emptyList()

        val groups = ArrayList<List<TimedWord>>()
        var current = ArrayList<TimedWord>()
        var charSum = 0

        for (i in fgWords.indices) {
            val w = fgWords[i]
            val pauseGap = if (current.isNotEmpty()) w.startSec - current.last().endSec else 0.0
            val endsSentence = current.isNotEmpty() && current.last().word.lastOrNull() in setOf('.', '?', '!', '।')
            val wouldOverflow = current.size >= maxWordsPerGroup ||
                (current.isNotEmpty() && charSum + w.word.length + 1 > maxCharsPerGroup) ||
                pauseGap > 0.38 ||
                endsSentence

            if (wouldOverflow && current.isNotEmpty()) {
                groups.add(current)
                current = ArrayList()
                charSum = 0
            }
            current.add(w)
            charSum += w.word.length + 1
        }
        if (current.isNotEmpty()) groups.add(current)
        return groups
    }

    /**
     * Generates complete dual-layer ASS subtitle scripts (`behindAss` for Behind-Subject giant depth words & counters,
     * and `frontAss` for foreground mixed-font kinetic phrases & sweeping glow underlines).
     */
    fun generateAssPair(
        words: List<TimedWord>,
        config: KineticTextConfig,
        videoWidth: Int,
        videoHeight: Int,
        durationSec: Double
    ): AssPairResult {
        val isPortrait = videoHeight >= videoWidth
        val scaleFactor = min(videoWidth, videoHeight) / 720.0
        val baseFs = (config.fontSize * scaleFactor).roundToInt().coerceIn(26, 160)
        val behindFs = (config.behindFontSize * scaleFactor).roundToInt().coerceIn(90, 340)
        val edgePx = String.format(Locale.US, "%.1f", (config.edgeWidth * scaleFactor).coerceIn(0.0, 14.0))
        val shadowPx = String.format(Locale.US, "%.1f", (config.shadowBlur * 0.45 * scaleFactor).coerceIn(0.0, 8.0))

        val primaryColor = rgbToAssBgr(config.textColorHex)
        val accentColor = rgbToAssBgr(config.accentColorHex)
        val behindColor = rgbToAssBgr(config.behindColorHex, alphaByte = 16)
        val edgeColor = rgbToAssBgr(config.edgeColorHex)
        val glowBackColor = rgbToAssBgr(config.accentColorHex, alphaByte = 140)

        val anyDevanagari = words.any { containsDevanagari(it.word) } || containsDevanagari(config.manualBehindWord)
        val effectivePrimaryFont = if (anyDevanagari && !isDevanagariFont(config.primaryFont)) "Noto Sans Devanagari" else config.primaryFont
        val effectiveAccentFont = if (anyDevanagari && !isDevanagariFont(config.accentFont)) "Rozha One" else config.accentFont
        val effectiveScriptFont = if (anyDevanagari && !isDevanagariFont(config.scriptFont)) "Kalam" else config.scriptFont
        val effectiveBehindFont = if (anyDevanagari && !isDevanagariFont(config.behindFont)) "Anek Devanagari" else config.behindFont

        val header = buildAssHeader(
            width = videoWidth,
            height = videoHeight,
            primaryFont = effectivePrimaryFont,
            accentFont = effectiveAccentFont,
            scriptFont = effectiveScriptFont,
            behindFont = effectiveBehindFont,
            baseFs = baseFs,
            behindFs = behindFs,
            bold = config.bold,
            italicAccent = config.italicAccent || config.forceAllItalic,
            forceAllItalic = config.forceAllItalic,
            primaryColor = primaryColor,
            accentColor = accentColor,
            behindColor = behindColor,
            edgeColor = edgeColor,
            glowBackColor = glowBackColor,
            edgePx = edgePx,
            shadowPx = shadowPx
        )

        val behindLines = ArrayList<String>()
        val frontLines = ArrayList<String>()

        // 1. Behind-Subject Layer (Hero words & Animated Counters)
        if (config.depthMode == DepthLayerMode.BEHIND_AND_FRONT) {
            val behindCenterX = videoWidth / 2
            val behindCenterY = if (isPortrait) (videoHeight * 0.28).roundToInt() else (videoHeight * 0.26).roundToInt()

            // Explicit global counter if user requested in UI/Preset
            if (config.counterFrom != null && config.counterTo != null) {
                behindLines += buildBehindCounterEvents(
                    fromVal = config.counterFrom,
                    toVal = config.counterTo,
                    suffix = config.counterSuffix,
                    startSec = 0.25,
                    animDurationSec = min(1.35, durationSec * 0.45),
                    holdEndSec = min(durationSec - 0.1, 3.0),
                    centerX = behindCenterX,
                    centerY = behindCenterY,
                    fontFamily = effectiveBehindFont,
                    fontSize = behindFs,
                    colorAss = behindColor,
                    edgeColorAss = edgeColor
                )
            }

            // Explicit manual behind word
            if (config.manualBehindWord.isNotBlank()) {
                val endT = min(durationSec - 0.1, 3.5)
                behindLines += buildBehindHeroDialogue(
                    text = config.manualBehindWord.trim().uppercase(Locale.ROOT),
                    startSec = 0.15,
                    endSec = max(1.2, endT),
                    centerX = behindCenterX,
                    centerY = behindCenterY,
                    fontFamily = effectiveBehindFont,
                    fontSize = behindFs,
                    colorAss = behindColor,
                    edgeColorAss = edgeColor
                )
            }

            // Word cues marked [behind:...] or [count:...] or auto-picked big impact keywords/numbers
            val explicitBehindWords = words.filter { it.role == WordRole.HERO_BEHIND || it.role == WordRole.COUNTER_BEHIND }
            for (bw in explicitBehindWords) {
                if (bw.role == WordRole.COUNTER_BEHIND && bw.counterFrom != null && bw.counterTo != null) {
                    behindLines += buildBehindCounterEvents(
                        fromVal = bw.counterFrom,
                        toVal = bw.counterTo,
                        suffix = bw.counterSuffix,
                        startSec = bw.startSec,
                        animDurationSec = max(0.75, (bw.endSec - bw.startSec) * 0.7),
                        holdEndSec = min(durationSec, max(bw.endSec + 0.9, bw.startSec + 1.8)),
                        centerX = behindCenterX,
                        centerY = behindCenterY,
                        fontFamily = effectiveBehindFont,
                        fontSize = behindFs,
                        colorAss = behindColor,
                        edgeColorAss = edgeColor
                    )
                } else {
                    val label = if (containsDevanagari(bw.word)) bw.word else bw.word.uppercase(Locale.ROOT)
                    behindLines += buildBehindHeroDialogue(
                        text = label,
                        startSec = bw.startSec,
                        endSec = min(durationSec, max(bw.endSec + 0.7, bw.startSec + 1.4)),
                        centerX = behindCenterX,
                        centerY = behindCenterY,
                        fontFamily = effectiveBehindFont,
                        fontSize = behindFs,
                        colorAss = behindColor,
                        edgeColorAss = edgeColor
                    )
                }
            }

            // Auto-select behind-subject hero bursts if preset uses depth & user didn't pass manual cues
            if (behindLines.isEmpty() &&
                (config.preset == KineticStylePreset.KLICKPIN_VIRAL_MIX ||
                    config.preset == KineticStylePreset.BEHIND_SUBJECT_GIANT ||
                    config.preset == KineticStylePreset.COUNTER_POP)
            ) {
                var lastHeroEnd = -1.5
                for (w in words) {
                    if (w.startSec - lastHeroEnd < 2.6) continue
                    val cleanTok = w.word.trim().trimEnd('.', ',', '?', '!', '।')
                    val numMatch = NUMBER_TOKEN_REGEX.matchEntire(cleanTok)
                    if (numMatch != null) {
                        val rawNum = numMatch.groupValues[1].replace(",", "").toLongOrNull()
                        val suffix = numMatch.groupValues[2]
                        if (rawNum != null && rawNum >= 5L) {
                            val fromNum = max(0L, (rawNum * 0.38).roundToInt().toLong())
                            val holdEnd = min(durationSec, w.endSec + 1.1)
                            behindLines += buildBehindCounterEvents(
                                fromVal = fromNum,
                                toVal = rawNum,
                                suffix = suffix,
                                startSec = max(0.0, w.startSec - 0.15),
                                animDurationSec = 0.85,
                                holdEndSec = holdEnd,
                                centerX = behindCenterX,
                                centerY = behindCenterY,
                                fontFamily = effectiveBehindFont,
                                fontSize = behindFs,
                                colorAss = behindColor,
                                edgeColorAss = edgeColor
                            )
                            lastHeroEnd = holdEnd
                        }
                    } else if ((config.preset == KineticStylePreset.BEHIND_SUBJECT_GIANT ||
                            (config.preset == KineticStylePreset.KLICKPIN_VIRAL_MIX && (w.word.firstOrNull()?.isUpperCase() == true || containsDevanagari(w.word) || cleanTok.length >= 6))) &&
                        cleanTok.length >= 5 &&
                        cleanTok.lowercase(Locale.ROOT) !in STOP_WORDS
                    ) {
                        val heroLabel = if (containsDevanagari(cleanTok)) cleanTok else cleanTok.uppercase(Locale.ROOT)
                        val holdEnd = min(durationSec, w.endSec + 0.85)
                        behindLines += buildBehindHeroDialogue(
                            text = heroLabel,
                            startSec = max(0.0, w.startSec - 0.1),
                            endSec = max(w.startSec + 1.1, holdEnd),
                            centerX = behindCenterX,
                            centerY = behindCenterY,
                            fontFamily = effectiveBehindFont,
                            fontSize = behindFs,
                            colorAss = behindColor,
                            edgeColorAss = edgeColor
                        )
                        lastHeroEnd = holdEnd
                    }
                }
            }
        }

        // 2. Foreground Mixed-Font Kinetic Phrases + Glow + Sweep Underline
        val groups = buildViralPhraseGroups(words)
        val fgX = videoWidth / 2
        val fgY = if (isPortrait) (videoHeight * 0.72).roundToInt() else (videoHeight * 0.76).roundToInt()

        for ((gIdx, group) in groups.withIndex()) {
            if (group.isEmpty()) continue
            val gStart = group.first().startSec
            val gEnd = min(durationSec, max(gStart + 0.45, group.last().endSec + 0.08))
            val isHindiGroup = group.any { containsDevanagari(it.word) }

            val emphasisIndex = pickAccentWordIndex(group)
            val motionTag = buildMotionOverrideTag(config.motion, fgX, fgY, gStart, gEnd, isHindiGroup)

            val inlineText = buildString {
                append(motionTag)
                group.forEachIndexed { idx, tw ->
                    if (idx > 0) append(" ")
                    val isAccent = idx == emphasisIndex || tw.role == WordRole.ITALIC_GLOW
                    val isScript = config.autoMixFonts && idx == 0 && group.size >= 2 &&
                        !isAccent && (gIdx % 3 == 2) && !isHindiGroup

                    val kCs = max(12, ((tw.endSec - tw.startSec) * 100.0).roundToInt())
                    val wordText = escapeAssText(tw.word)
                    val safeTrack = if (isHindiGroup) "\\fsp0" else ""

                    when {
                        isAccent -> {
                            val italicBit = if (config.italicAccent || config.forceAllItalic) 1 else 0
                            val boldBit = 1
                            val accentWordFs = (baseFs * 1.24).roundToInt()
                            // Keep glyphs razor-sharp while letting outline/shadow softly glow
                            val blurAmt = String.format(Locale.US, "%.1f", max(0.8f, config.shadowBlur * 0.30f))
                            val kTag = if (config.motion == KineticMotionType.KARAOKE_SWEEP ||
                                config.preset == KineticStylePreset.HINDI_KAARAOKE_SHORTS
                            ) {
                                "\\kf$kCs"
                            } else ""
                            val chosenFont = if (config.autoMixFonts) effectiveAccentFont else effectivePrimaryFont
                            append("{\\fn$chosenFont\\b$boldBit\\i$italicBit\\fs$accentWordFs$safeTrack\\1c$accentColor\\2c$primaryColor\\3c$glowBackColor\\4c$glowBackColor\\bord$edgePx\\blur$blurAmt$kTag}$wordText")
                        }
                        isScript -> {
                            val scriptFs = (baseFs * 1.05).roundToInt()
                            append("{\\fn$effectiveScriptFont\\b0\\i0\\fs$scriptFs\\fsp0\\1c$primaryColor\\3c$edgeColor\\4c&H90000000&\\bord$edgePx\\blur0.5}$wordText")
                        }
                        else -> {
                            val boldBit = if (config.bold) 1 else 0
                            val italicBit = if (config.forceAllItalic) 1 else 0
                            val kTag = if (config.motion == KineticMotionType.KARAOKE_SWEEP ||
                                config.preset == KineticStylePreset.HINDI_KAARAOKE_SHORTS
                            ) {
                                "\\kf$kCs"
                            } else ""
                            append("{\\fn$effectivePrimaryFont\\b$boldBit\\i$italicBit\\fs$baseFs$safeTrack\\1c$primaryColor\\2c$accentColor\\3c$edgeColor\\4c&H90000000&\\bord$edgePx\\blur0.5$kTag}$wordText")
                        }
                    }
                }
            }

            frontLines += "Dialogue: 2,${formatAssTime(gStart)},${formatAssTime(gEnd)},FrontBase,,0,0,0,,$inlineText"

            // Animated sweeping underline streak below accent phrase (`AI moat?` / `raise` style)
            val shouldDrawUnderline = config.drawUnderlineStreak &&
                (config.preset == KineticStylePreset.KLICKPIN_VIRAL_MIX ||
                    config.preset == KineticStylePreset.NEON_UNDERLINE_SWEEP) &&
                emphasisIndex >= 0 && (gIdx % 2 == 0 || config.preset == KineticStylePreset.NEON_UNDERLINE_SWEEP)

            if (shouldDrawUnderline) {
                val totalChars = group.sumOf { it.word.length + 1 }.coerceAtLeast(6)
                val barW = (totalChars * baseFs * 0.42).roundToInt().coerceIn(140, (videoWidth * 0.68).roundToInt())
                val barH = max(4, (baseFs * 0.08).roundToInt())
                val x1 = fgX - barW / 2
                val x2 = fgX + barW / 2
                val y1 = fgY + (baseFs * 0.68).roundToInt()
                val y2 = y1 + barH + 8
                val wipeMs = min(340, max(160, ((gEnd - gStart) * 450.0).roundToInt()))
                val fadeOutMs = min(140, max(60, ((gEnd - gStart) * 180.0).roundToInt()))

                frontLines += buildString {
                    append("Dialogue: 1,${formatAssTime(gStart)},${formatAssTime(gEnd)},GlowBar,,0,0,0,,")
                    append("{\\an7\\pos($x1,$y1)\\bord0\\shad0\\blur6\\1c$accentColor")
                    append("\\fad(40,$fadeOutMs)")
                    append("\\clip($x1,$y1,$x1,$y2)\\t(0,$wipeMs,\\clip($x1,$y1,$x2,$y2))")
                    append("\\p1}m 0 0 l $barW 0 l $barW $barH l 0 $barH{\\p0}")
                }
            }
        }

        val behindAss = if (behindLines.isNotEmpty()) {
            (listOf(header) + behindLines).joinToString("\n") + "\n"
        } else {
            null
        }
        val frontAss = (listOf(header) + frontLines).joinToString("\n") + "\n"

        return AssPairResult(
            behindAss = behindAss,
            frontAss = frontAss,
            behindCueCount = behindLines.size,
            frontEventCount = frontLines.size
        )
    }

    private fun isDevanagariFont(family: String): Boolean =
        CineCodeFontCatalog.fontSpec(family)?.supportsDevanagari == true

    private fun pickAccentWordIndex(group: List<TimedWord>): Int {
        val forced = group.indexOfFirst { it.role == WordRole.ITALIC_GLOW }
        if (forced >= 0) return forced
        val candidates = group.indices.filter { idx ->
            val clean = group[idx].word.trim().trimEnd('.', ',', '?', '!', '।').lowercase(Locale.ROOT)
            clean.length >= 3 && clean !in STOP_WORDS
        }
        return candidates.lastOrNull() ?: group.lastIndex
    }

    private fun buildMotionOverrideTag(
        motion: KineticMotionType,
        cx: Int,
        cy: Int,
        startSec: Double,
        endSec: Double,
        isHindiGroup: Boolean
    ): String {
        val spanMs = max(180, ((endSec - startSec) * 1000.0).roundToInt())
        val fadeOut = min(90, spanMs / 4)
        return when (motion) {
            KineticMotionType.SPRING_POP -> {
                val t1 = min(95, spanMs / 3)
                val t2 = min(190, (spanMs * 2) / 3)
                "{\\an5\\pos($cx,$cy)\\fad(35,$fadeOut)\\fscx82\\fscy82\\t(0,$t1,\\fscx107\\fscy107)\\t($t1,$t2,\\fscx100\\fscy100)}"
            }
            KineticMotionType.SLIDE_UP_BLUR -> {
                val startY = cy + 36
                val slideMs = min(200, spanMs / 2)
                val blurStart = if (isHindiGroup) 3 else 5
                "{\\an5\\move($cx,$startY,$cx,$cy,0,$slideMs)\\fad(50,$fadeOut)\\blur$blurStart\\t(0,$slideMs,\\blur0.5)}"
            }
            KineticMotionType.SCALE_ZOOM -> {
                "{\\an5\\pos($cx,$cy)\\fad(40,$fadeOut)\\fscx88\\fscy88\\t(0,$spanMs,\\fscx104\\fscy104)}"
            }
            KineticMotionType.KARAOKE_SWEEP -> {
                "{\\an5\\pos($cx,$cy)\\fad(35,$fadeOut)}"
            }
            KineticMotionType.BEAT_BOUNCE -> {
                val t1 = min(70, spanMs / 4)
                val t2 = min(160, spanMs / 2)
                "{\\an5\\pos($cx,$cy)\\fscx114\\fscy114\\t(0,$t1,\\fscx96\\fscy96)\\t($t1,$t2,\\fscx100\\fscy100)}"
            }
            KineticMotionType.FADE_SMOOTH -> {
                "{\\an5\\pos($cx,$cy)\\fad(110,${min(140, spanMs / 3)})}"
            }
        }
    }

    private fun buildBehindHeroDialogue(
        text: String,
        startSec: Double,
        endSec: Double,
        centerX: Int,
        centerY: Int,
        fontFamily: String,
        fontSize: Int,
        colorAss: String,
        edgeColorAss: String
    ): String {
        val safeText = escapeAssText(text)
        val noTrack = if (containsDevanagari(text)) "\\fsp0" else "\\fsp2"
        val startY = centerY + 42
        return "Dialogue: 0,${formatAssTime(startSec)},${formatAssTime(endSec)},BehindBig,,0,0,0,," +
            "{\\an5\\move($centerX,$startY,$centerX,$centerY,0,220)\\fad(80,140)" +
            "\\fn$fontFamily\\b1\\i0\\fs$fontSize$noTrack\\1c$colorAss\\3c$edgeColorAss\\bord2\\blur3" +
            "\\fscx88\\fscy88\\t(0,180,\\fscx102\\fscy102)\\t(180,300,\\fscx100\\fscy100)}$safeText"
    }

    private fun buildBehindCounterEvents(
        fromVal: Long,
        toVal: Long,
        suffix: String,
        startSec: Double,
        animDurationSec: Double,
        holdEndSec: Double,
        centerX: Int,
        centerY: Int,
        fontFamily: String,
        fontSize: Int,
        colorAss: String,
        edgeColorAss: String
    ): List<String> {
        val steps = max(8, min(32, (animDurationSec * 22.0).roundToInt()))
        val dt = animDurationSec / steps
        val df = DecimalFormat("#,###")
        val events = ArrayList<String>(steps + 1)

        var lastRendered: Long? = null
        for (step in 0 until steps) {
            val t = step.toDouble() / steps.toDouble()
            // Ease-out quadratic curve for crisp deceleration
            val eased = 1.0 - (1.0 - t).pow(2.0)
            val currentVal = fromVal + ((toVal - fromVal) * eased).roundToInt().toLong()
            if (currentVal == lastRendered && step > 0) continue
            lastRendered = currentVal
            val s0 = startSec + step * dt
            val s1 = startSec + (step + 1) * dt
            val formatted = "${df.format(currentVal)}$suffix"
            events += "Dialogue: 0,${formatAssTime(s0)},${formatAssTime(s1)},BehindBig,,0,0,0,," +
                "{\\an5\\pos($centerX,$centerY)\\fn$fontFamily\\b1\\fs$fontSize\\1c$colorAss\\3c$edgeColorAss\\bord2\\blur2}" +
                escapeAssText(formatted)
        }
        val finalStart = startSec + animDurationSec
        val finalEnd = max(finalStart + 0.5, holdEndSec)
        val finalFormatted = "${df.format(toVal)}$suffix"
        events += "Dialogue: 0,${formatAssTime(finalStart)},${formatAssTime(finalEnd)},BehindBig,,0,0,0,," +
            "{\\an5\\pos($centerX,$centerY)\\fad(0,150)\\fscx104\\fscy104\\t(0,140,\\fscx100\\fscy100)" +
            "\\fn$fontFamily\\b1\\fs$fontSize\\1c$colorAss\\3c$edgeColorAss\\bord2\\blur2.5}" +
            escapeAssText(finalFormatted)
        return events
    }

    private fun buildAssHeader(
        width: Int,
        height: Int,
        primaryFont: String,
        accentFont: String,
        scriptFont: String,
        behindFont: String,
        baseFs: Int,
        behindFs: Int,
        bold: Boolean,
        italicAccent: Boolean,
        forceAllItalic: Boolean,
        primaryColor: String,
        accentColor: String,
        behindColor: String,
        edgeColor: String,
        glowBackColor: String,
        edgePx: String,
        shadowPx: String
    ): String {
        val bFlag = if (bold) -1 else 0
        val iFlagBase = if (forceAllItalic) -1 else 0
        val iFlagAccent = if (italicAccent) -1 else 0
        val accentFs = (baseFs * 1.24).roundToInt()
        return """
[Script Info]
ScriptType: v4.00+
Title: CineCode-AI Kinetic Text
PlayResX: $width
PlayResY: $height
WrapStyle: 2
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: FrontBase,$primaryFont,$baseFs,$primaryColor,$accentColor,$edgeColor,&H90000000&,$bFlag,$iFlagBase,0,0,100,100,0,0,1,$edgePx,$shadowPx,5,40,40,40,1
Style: FrontAccent,$accentFont,$accentFs,$accentColor,$primaryColor,$glowBackColor,&H90000000&,-1,$iFlagAccent,0,0,100,100,0,0,1,$edgePx,$shadowPx,5,40,40,40,1
Style: FrontScript,$scriptFont,$baseFs,$primaryColor,$accentColor,$edgeColor,&H90000000&,0,0,0,0,100,100,0,0,1,$edgePx,$shadowPx,5,40,40,40,1
Style: BehindBig,$behindFont,$behindFs,$behindColor,$accentColor,$edgeColor,&H60000000&,-1,0,0,0,100,100,0,0,1,2,$shadowPx,5,20,20,20,1
Style: GlowBar,$primaryFont,$baseFs,$accentColor,$accentColor,$accentColor,&H00000000&,0,0,0,0,100,100,0,0,1,0,0,7,0,0,0,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
""".trimStart()
    }
}
