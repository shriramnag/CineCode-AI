package ai.antigem.myraa

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.math.round

/**
 * Rebranded built-in utility suite for MYRAA inside CineCode-AI (by Shriram Nag).
 *
 * Ports all 6 zero-dependency utility tools natively into Kotlin so MYRAA executes
 * EMI calculations, unit conversions, password generation, text transforms, dice/coin,
 * and jokes instantaneously without Python startup or 4GB RAM overhead.
 */
object MyraaUtilityTools {
    private val rng = SecureRandom()
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val LENGTH_METRES = mapOf(
        "mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0,
        "in" to 0.0254, "inch" to 0.0254, "ft" to 0.3048, "feet" to 0.3048,
        "yd" to 0.9144, "mi" to 1609.344, "mile" to 1609.344
    )

    private val WEIGHT_GRAMS = mapOf(
        "mg" to 0.001, "g" to 1.0, "kg" to 1000.0, "ton" to 1_000_000.0,
        "oz" to 28.349523125, "lb" to 453.59237, "lbs" to 453.59237
    )

    private val PASSPHRASE_WORDS = listOf(
        "apple", "river", "tiger", "cloud", "stone", "maple", "ember", "frost",
        "coral", "otter", "amber", "quartz", "willow", "harbor", "comet",
        "meadow", "pixel", "raven", "silver", "thunder", "saffron", "lotus"
    )

    private val OFFLINE_JOKES = listOf(
        "शिक्षक: बताओ इतिहास से हमें क्या सीख मिलती है? छात्र: यही सर, कि इतिहास में बहुत कुछ याद करना पड़ता है!",
        "बॉस: तुम ऑफिस देर से क्यों आए? कर्मचारी: सर, रास्ते में बोर्ड लगा था — 'आगे काम चल रहा है, धीरे चलें!'",
        "Why don't programmers like nature? Because it has too many bugs!"
    )

    fun executeJson(tool: String, args: JSONObject): JSONObject {
        val t = tool.trim().lowercase(Locale.ROOT)
        val out = when (t) {
            "loan_emi", "emi" -> loanEmi(
                principal = args.optDouble("principal", 500_000.0),
                annualRate = args.optDouble("annualRate", args.optDouble("annual_rate", 9.0)),
                months = args.optInt("months", 24)
            )
            "compound_interest", "interest" -> compoundInterest(
                principal = args.optDouble("principal", 100_000.0),
                annualRate = args.optDouble("annualRate", args.optDouble("annual_rate", 8.0)),
                years = args.optDouble("years", 5.0),
                timesPerYear = args.optInt("timesPerYear", args.optInt("times_per_year", 1))
            )
            "convert_length", "length" -> convertLength(
                value = args.optDouble("value", 1.0),
                fromUnit = args.optString("fromUnit", args.optString("from_unit", "km")),
                toUnit = args.optString("toUnit", args.optString("to_unit", "mi"))
            )
            "convert_weight", "weight" -> convertWeight(
                value = args.optDouble("value", 1.0),
                fromUnit = args.optString("fromUnit", args.optString("from_unit", "kg")),
                toUnit = args.optString("toUnit", args.optString("to_unit", "lb"))
            )
            "convert_temperature", "temperature", "temp" -> convertTemperature(
                value = args.optDouble("value", 37.0),
                fromUnit = args.optString("fromUnit", args.optString("from_unit", "C")),
                toUnit = args.optString("toUnit", args.optString("to_unit", "F"))
            )
            "generate_password", "password" -> generatePassword(
                length = args.optInt("length", 16),
                symbols = args.optBoolean("symbols", true)
            )
            "generate_passphrase", "passphrase" -> generatePassphrase(
                words = args.optInt("words", 4)
            )
            "text_stats" -> textStats(args.optString("text", ""))
            "change_case" -> changeCase(
                text = args.optString("text", ""),
                style = args.optString("style", "upper")
            )
            "base64_encode" -> base64Encode(args.optString("text", ""))
            "base64_decode" -> base64Decode(args.optString("text", ""))
            "roll_dice", "dice" -> rollDice(
                sides = args.optInt("sides", 6),
                count = args.optInt("count", 1)
            )
            "flip_coin", "coin" -> flipCoin()
            "random_dad_joke", "joke" -> randomDadJoke()
            else -> return JSONObject().put("ok", false).put("error", "Unknown utility tool: $tool")
        }
        return JSONObject()
            .put("ok", true)
            .put("tool", t)
            .put("brand", "CineCode-AI Utilities (MYRAA)")
            .put("result", out)
    }

    fun loanEmi(principal: Double, annualRate: Double, months: Int): String {
        val n = months.coerceAtLeast(1)
        val r = annualRate / 12.0 / 100.0
        val emi = if (r == 0.0) {
            principal / n
        } else {
            val factor = (1.0 + r).pow(n)
            principal * r * factor / (factor - 1.0)
        }
        val total = emi * n
        val interest = total - principal
        return "मासिक EMI: ₹${fmt2(emi)} ($n महीने), कुल भुगतान: ₹${fmt2(total)}, कुल ब्याज: ₹${fmt2(interest)}"
    }

    fun compoundInterest(principal: Double, annualRate: Double, years: Double, timesPerYear: Int = 1): String {
        val n = timesPerYear.coerceAtLeast(1)
        val r = annualRate / 100.0
        val amount = principal * (1.0 + r / n).pow(n * years)
        val interest = amount - principal
        return "$years वर्ष बाद कुल राशि: ₹${fmt2(amount)} (चक्रवृद्धि ब्याज: ₹${fmt2(interest)})"
    }

    fun convertLength(value: Double, fromUnit: String, toUnit: String): String {
        val f = fromUnit.trim().lowercase(Locale.ROOT)
        val t = toUnit.trim().lowercase(Locale.ROOT)
        val fScale = LENGTH_METRES[f] ?: return "अमान्य लंबाई इकाई (mm, cm, m, km, in, ft, yd, mi उपयोग करें)।"
        val tScale = LENGTH_METRES[t] ?: return "अमान्य लंबाई इकाई (mm, cm, m, km, in, ft, yd, mi उपयोग करें)।"
        val out = value * fScale / tScale
        return "$value $fromUnit = ${fmtMax6(out)} $toUnit"
    }

    fun convertWeight(value: Double, fromUnit: String, toUnit: String): String {
        val f = fromUnit.trim().lowercase(Locale.ROOT)
        val t = toUnit.trim().lowercase(Locale.ROOT)
        val fScale = WEIGHT_GRAMS[f] ?: return "अमान्य वजन इकाई (mg, g, kg, ton, oz, lb उपयोग करें)।"
        val tScale = WEIGHT_GRAMS[t] ?: return "अमान्य वजन इकाई (mg, g, kg, ton, oz, lb उपयोग करें)।"
        val out = value * fScale / tScale
        return "$value $fromUnit = ${fmtMax6(out)} $toUnit"
    }

    fun convertTemperature(value: Double, fromUnit: String, toUnit: String): String {
        val f = fromUnit.trim().lowercase(Locale.ROOT).firstOrNull() ?: return "C, F या K उपयोग करें।"
        val t = toUnit.trim().lowercase(Locale.ROOT).firstOrNull() ?: return "C, F या K उपयोग करें।"
        val c = when (f) {
            'c' -> value
            'f' -> (value - 32.0) * 5.0 / 9.0
            'k' -> value - 273.15
            else -> return "C, F या K उपयोग करें।"
        }
        val out = when (t) {
            'c' -> c
            'f' -> c * 9.0 / 5.0 + 32.0
            'k' -> c + 273.15
            else -> return "C, F या K उपयोग करें।"
        }
        return "$value°${f.uppercaseChar()} = ${fmt2(out)}°${t.uppercaseChar()}"
    }

    fun generatePassword(length: Int = 16, symbols: Boolean = true): String {
        val len = length.coerceIn(6, 128)
        val base = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val chars = if (symbols) "$base!@#\$%^&*()-_=+[]{}" else base
        val sb = StringBuilder(len)
        repeat(len) { sb.append(chars[rng.nextInt(chars.length)]) }
        return "सुरक्षित पासवर्ड ($len अक्षर): $sb"
    }

    fun generatePassphrase(words: Int = 4): String {
        val count = words.coerceIn(2, 10)
        val picked = List(count) {
            val w = PASSPHRASE_WORDS[rng.nextInt(PASSPHRASE_WORDS.size)]
            w.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
        val num = rng.nextInt(100)
        return "${picked.joinToString("-")}-$num"
    }

    fun textStats(text: String): String {
        val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
        val chars = text.length
        val lines = if (text.isEmpty()) 0 else text.lines().size
        return "$words शब्द, $chars अक्षर, $lines पंक्तियाँ"
    }

    fun changeCase(text: String, style: String = "upper"): String = when (style.trim().lowercase(Locale.ROOT)) {
        "upper" -> text.uppercase(Locale.ROOT)
        "lower" -> text.lowercase(Locale.ROOT)
        "title" -> text.split(' ').joinToString(" ") { w -> w.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) } }
        "swap" -> text.map { ch -> if (ch.isUpperCase()) ch.lowercaseChar() else if (ch.isLowerCase()) ch.uppercaseChar() else ch }.joinToString("")
        else -> "style के लिए upper, lower, title या swap चुनें।"
    }

    fun base64Encode(text: String): String {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i++].toInt() and 0xFF
            val has1 = i < bytes.size
            val b1 = if (has1) bytes[i++].toInt() and 0xFF else 0
            val has2 = i < bytes.size
            val b2 = if (has2) bytes[i++].toInt() and 0xFF else 0
            sb.append(alphabet[b0 ushr 2])
            sb.append(alphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            sb.append(if (has1) alphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
            sb.append(if (has2) alphabet[b2 and 0x3F] else '=')
        }
        return sb.toString()
    }

    fun base64Decode(encoded: String): String {
        val clean = encoded.trim().filterNot { it.isWhitespace() }
        if (clean.isEmpty() || clean.length % 4 != 0) return "अमान्य Base64 टेक्स्ट।"
        val inv = IntArray(128) { -1 }
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        for (i in alphabet.indices) inv[alphabet[i].code] = i
        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var i = 0
        while (i < clean.length) {
            val c0 = clean[i++].code
            val c1 = clean[i++].code
            val c2 = clean[i++]
            val c3 = clean[i++]
            if (c0 >= 128 || c1 >= 128 || inv[c0] < 0 || inv[c1] < 0) return "अमान्य Base64 टेक्स्ट।"
            val v0 = inv[c0]
            val v1 = inv[c1]
            out.add(((v0 shl 2) or (v1 ushr 4)).toByte())
            if (c2 != '=') {
                if (c2.code >= 128 || inv[c2.code] < 0) return "अमान्य Base64 टेक्स्ट।"
                val v2 = inv[c2.code]
                out.add((((v1 and 0x0F) shl 4) or (v2 ushr 2)).toByte())
                if (c3 != '=') {
                    if (c3.code >= 128 || inv[c3.code] < 0) return "अमान्य Base64 टेक्स्ट।"
                    val v3 = inv[c3.code]
                    out.add((((v2 and 0x03) shl 6) or v3).toByte())
                }
            }
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    fun rollDice(sides: Int = 6, count: Int = 1): String {
        val s = sides.coerceIn(2, 1000)
        val c = count.coerceIn(1, 20)
        val rolls = List(c) { 1 + rng.nextInt(s) }
        return if (c == 1) "पासा (d$s): ${rolls.first()}" else "$c x d$s: $rolls — योग ${rolls.sum()}"
    }

    fun flipCoin(): String = if (rng.nextBoolean()) "हेड्स (Heads)" else "टेल्स (Tails)"

    fun randomDadJoke(): String {
        val live = runCatching {
            val req = Request.Builder()
                .url("https://icanhazdadjoke.com/")
                .header("Accept", "application/json")
                .header("User-Agent", "CineCode-AI MYRAA Utilities (Shriram Nag)")
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful && resp.body != null) {
                    JSONObject(resp.body!!.string()).optString("joke").trim()
                } else ""
            }
        }.getOrDefault("")
        return live.ifBlank { OFFLINE_JOKES[rng.nextInt(OFFLINE_JOKES.size)] }
    }

    private fun fmt2(v: Double): String {
        val r = round(v * 100.0) / 100.0
        return String.format(Locale.US, "%.2f", r)
    }

    private fun fmtMax6(v: Double): String {
        val r = round(v * 1_000_000.0) / 1_000_000.0
        return r.toString().removeSuffix(".0")
    }
}
