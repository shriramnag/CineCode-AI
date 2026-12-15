package ai.antigem.myraa

import ai.antigem.data.local.LocalEnvironmentManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 108+ Verified Free Open-Source (SIL OFL / Apache-2.0) Google Fonts catalog & on-device downloader
 * for CineCode-AI Kinetic Text Studio.
 *
 * Resolves direct TrueType (`.ttf`) URLs from Google Fonts CSS2 (`fonts.gstatic.com`) using
 * `AndroidDownloadManager` User-Agent so FFmpeg `libass` + `HarfBuzz` render crisp Bold, Italic,
 * Condensed Display, Handwritten Script, and Hindi Devanagari styles offline on 4GB RAM devices.
 */
object CineCodeFontCatalog {

    enum class FontCategory(val id: String, val labelHi: String) {
        DISPLAY_BOLD("display_bold", "बोल्ड डिस्प्ले (RAISED)"),
        SERIF_GLOW_ITALIC("serif_italic", "इटैलिक सेरिफ़ (ग्लो)"),
        SCRIPT_HANDWRITTEN("script_hand", "स्क्रिप्ट / हैंडराइटिंग"),
        MODERN_SANS_GEOMETRIC("modern_sans", "मॉडर्न सैंस"),
        HINDI_DEVANAGARI("hindi_devanagari", "हिंदी देवनागरी")
    }

    data class FontStyleSpec(
        val family: String,
        val labelHi: String,
        val category: FontCategory,
        val supportsDevanagari: Boolean = false,
        val prefersItalic: Boolean = false,
        val prefersBold: Boolean = true
    )

    val ALL_FONTS: List<FontStyleSpec> = listOf(
        // 1. DISPLAY_BOLD (22 fonts — massive impact behind subject & punchy headers)
        FontStyleSpec("Anton", "अल्ट्रा-बोल्ड इम्पैक्ट (RAISED स्टाइल)", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Bebas Neue", "ऊँचा कंडेन्स्ड पोस्टर", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Oswald", "सॉलिड हेडलाइन कंडेन्स्ड", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Montserrat", "मॉडर्न पावर सैंस", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Archivo Black", "हेवी थिक ब्लॉक", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Syne", "फ़्यूचरिस्टिक वाइड", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Bungee", "रेट्रो 3D पॉप", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Rubik Mono One", "ब्लॉकी मोनो हेवी", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Black Ops One", "मिलिट्री स्टेंसिल", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Righteous", "स्मूथ रेट्रो डिस्प्ले", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Titan One", "राउंड थिक बबल", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Luckiest Guy", "कॉमिक बोल्ड पॉप", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Lilita One", "फ़न पंची टाइटल", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Bangers", "एक्शन कॉमिक स्लैंट", FontCategory.DISPLAY_BOLD, prefersItalic = true),
        FontStyleSpec("Russo One", "स्पोर्टी टेक हेवी", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Chakra Petch", "साइबरपंक शार्प", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Staatliches", "क्लीन ऑल-कैप्स शॉर्ट्स", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Fjalla One", "टॉल न्यूज़ टाइटल", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Barlow Condensed", "इंस्टा रील कंडेन्स्ड", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Teko", "हाई-एनर्जी हिंदी/अंग्रेज़ी", FontCategory.DISPLAY_BOLD, supportsDevanagari = true),
        FontStyleSpec("League Gothic", "सिनेमा ट्रेलर टॉल", FontCategory.DISPLAY_BOLD),
        FontStyleSpec("Graduate", "कॉलेजिएट बोल्ड", FontCategory.DISPLAY_BOLD),

        // 2. SERIF_GLOW_ITALIC (22 fonts — signature editorial italic glow like `AI moat?`, `companies`)
        FontStyleSpec("Playfair Display", "लक्ज़री इटैलिक सेरिफ़ (वायरल)", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Instrument Serif", "क्लासिक रील इटैलिक", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Cormorant Garamond", "एलिगेंट गोल्ड इटैलिक", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Lora", "सॉफ्ट एडिटोरियल इटैलिक", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Fraunces", "मॉडर्न सॉफ्ट सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("DM Serif Display", "हाई-कॉन्ट्रास्ट डिस्प्ले सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Cinzel", "रॉयल सिनेमा गोल्ड", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = false),
        FontStyleSpec("Bodoni Moda", "फ़ैशन मैगज़ीन सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Libre Baskerville", "स्टोरी बुक क्लासिक", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("EB Garamond", "पोएटिक इटैलिक सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Merriweather", "रीडेबल पॉडकास्ट सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Crimson Pro", "शार्प ड्रामा इटैलिक", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Spectral", "हल्का इटैलिक हाइलाइट", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Newsreader", "डॉक्यूमेंट्री सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Source Serif 4", "प्रो एनालिसिस सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Bitter", "स्लैब थिक सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Gelasio", "वॉर्म स्टोरी सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Cardo", "प्राचीन क्लासिक सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),
        FontStyleSpec("Prata", "हाई-एंड ब्रॉडकास्ट सेरिफ़", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = false),
        FontStyleSpec("Yeseva One", "स्टाइलिश गोल्ड हेडलाइन", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = false),
        FontStyleSpec("Abril Fatface", "मोटी विक्टोरियन स्टाइल", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = false),
        FontStyleSpec("Cormorant", "सिनेमैटिक पतला इटैलिक", FontCategory.SERIF_GLOW_ITALIC, prefersItalic = true),

        // 3. SCRIPT_HANDWRITTEN (20 fonts — organic contrast accents like `Counter`)
        FontStyleSpec("Caveat", "नेचुरल पेन नोट्स (वायरल)", FontCategory.SCRIPT_HANDWRITTEN, prefersItalic = false),
        FontStyleSpec("Kalam", "हिंदी/अंग्रेज़ी मार्कर लेखन", FontCategory.SCRIPT_HANDWRITTEN, supportsDevanagari = true, prefersItalic = false),
        FontStyleSpec("Pacifico", "स्मूथ ब्रश स्क्रिप्ट", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Dancing Script", "फ़्लोइंग कैलीग्राफ़ी", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Permanent Marker", "बोल्ड व्हाइटबोर्ड मार्कर", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Shadows Into Light", "हल्का स्केच पेन", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Indie Flower", "कैज़ुअल स्केचबुक", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Satisfy", "रेट्रो सिग्नेचर स्क्रिप्ट", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Great Vibes", "रॉयल वेडिंग स्क्रिप्ट", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Sacramento", "मिनिमल सिग्नेचर लाइन", FontCategory.SCRIPT_HANDWRITTEN, prefersBold = false),
        FontStyleSpec("Kaushan Script", "एनर्जी ब्रश फ़ॉन्ट", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Rock Salt", "ग्रंज रफ़ मार्कर", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Architects Daughter", "हस्तलिखित क्रिएटर", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Patrick Hand", "क्लीन पेन हैंडराइटिंग", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Amatic SC", "लम्बे स्केच अक्षर", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Courgette", "वॉर्म ब्रश कैप्शन", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Yellowtail", "फ़्लैट ब्रश स्क्रिप्ट", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Marck Script", "फास्ट नोट हैंडराइटिंग", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Gloria Hallelujah", "कॉमिक पेन स्टाइल", FontCategory.SCRIPT_HANDWRITTEN),
        FontStyleSpec("Cookie", "रेट्रो स्वीट स्क्रिप्ट", FontCategory.SCRIPT_HANDWRITTEN),

        // 4. MODERN_SANS_GEOMETRIC (20 fonts — crystal-clear spoken captions & UI badges)
        FontStyleSpec("Inter", "सबसे स्पष्ट रील्स टेक्स्ट", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Poppins", "लोकप्रिय गोल जियोमेट्रिक", FontCategory.MODERN_SANS_GEOMETRIC, supportsDevanagari = true),
        FontStyleSpec("Plus Jakarta Sans", "आधुनिक टेक क्रिएटर", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("DM Sans", "क्लीन पॉडकास्ट स्टाइल", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Space Grotesk", "फ़्यूचर जियोमेट्रिक", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Manrope", "स्मूथ मॉडर्न UI", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Outfit", "प्रीमियम राउंडेड सैंस", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Sora", "स्टार्टअप एक्सप्लेनर", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Urbanist", "स्लीक शॉर्ट्स कैप्शन", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Nunito", "फ़्रेंडली सॉफ्ट सैंस", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Raleway", "शार्प एलिगेंट सैंस", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Rubik", "मज़बूत गोल कोने", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Work Sans", "न्यूज़ीलैंड/बिज़नेस सैंस", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Quicksand", "हल्का मॉडर्न सैंस", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Karla", "साफ़ ग्रोटेस्क", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Mulish", "मिनिमल वीडियो टेक्स्ट", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Lexend", "सुपर-रीडेबल कैप्शन", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Figtree", "संतुलित सोशल मीडिया", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Onest", "क्रिस्प आधुनिक कैप्शन", FontCategory.MODERN_SANS_GEOMETRIC),
        FontStyleSpec("Albert Sans", "स्विस स्टूडियो स्टाइल", FontCategory.MODERN_SANS_GEOMETRIC),

        // 5. HINDI_DEVANAGARI (24 dedicated Hindi Devanagari fonts — Bold, Display, Serif, Calligraphic)
        FontStyleSpec("Noto Sans Devanagari", "मानक शुद्ध हिंदी बोल्ड", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Noto Serif Devanagari", "पौराणिक व साहित्यिक हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Hind", "शार्प न्यूज़ व शॉर्ट्स हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Mukta", "साफ़-सुथरी मॉडर्न हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Modak", "मोटा कार्टून/पॉप हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Yatra One", "ऐतिहासिक ब्रश हिंदी शीर्षक", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Rozha One", "रॉयल सिनेमा देवनागरी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Tiro Devanagari Hindi", "शास्त्रीय पुस्तक हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true, prefersItalic = true),
        FontStyleSpec("Anek Devanagari", "हेवी पोस्टर हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Gotu", "स्टाइलिश कलात्मक हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Laila", "सॉफ्ट राउंडेड हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Arya", "आकर्षक कॉलर देवनागरी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Halant", "क्लासिक सेरिफ़ हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Khand", "ऊँचा कंडेन्स्ड हिंदी टाइटल", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Rajdhani", "टेक व स्पोर्टी हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Vesper Libre", "संपादकीय गंभीर हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Eczar", "बोल्ड ड्रामेटिक हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Baloo 2", "सॉफ्ट और पंची रील्स हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Amita", "हस्तलिखित कैलीग्राफ़ी हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Sura", "मज़बूत कथा हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Palanquin", "सुस्पष्ट एक्सप्लेनर हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Ranga", "रंगमंच ब्रश हिंदी", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Asar", "क्लीन देवनागरी प्रिंट", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true),
        FontStyleSpec("Sarala", "तेज़ सरल हिंदी कैप्शन", FontCategory.HINDI_DEVANAGARI, supportsDevanagari = true)
    )

    val PRIORITY_CORE_FONTS: List<String> = listOf(
        "Anton", "Playfair Display", "Montserrat", "Caveat",
        "Instrument Serif", "Cormorant Garamond", "Bebas Neue", "Oswald",
        "Noto Sans Devanagari", "Noto Serif Devanagari", "Rozha One", "Kalam",
        "Modak", "Yatra One", "Poppins", "Hind", "Khand", "Amita"
    )

    fun fontsByCategory(category: FontCategory?): List<FontStyleSpec> =
        if (category == null) ALL_FONTS else ALL_FONTS.filter { it.category == category }

    fun searchFonts(query: String, category: FontCategory? = null): List<FontStyleSpec> {
        val base = fontsByCategory(category)
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return base
        return base.filter {
            it.family.lowercase(Locale.ROOT).contains(q) ||
                it.labelHi.lowercase(Locale.ROOT).contains(q) ||
                it.category.labelHi.lowercase(Locale.ROOT).contains(q)
        }
    }

    fun fontSpec(family: String): FontStyleSpec? =
        ALL_FONTS.firstOrNull { it.family.equals(family.trim(), ignoreCase = true) }

    fun safeFileStem(family: String): String =
        family.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')
}

object CineCodeFontPackManager {

    data class FontDownloadState(
        val downloading: Boolean = false,
        val downloadedCount: Int = 0,
        val totalCount: Int = CineCodeFontCatalog.ALL_FONTS.size,
        val currentFont: String = "",
        val installedFamilies: Set<String> = emptySet(),
        val lastMessage: String = ""
    )

    private val _state = MutableStateFlow(FontDownloadState())
    val state: StateFlow<FontDownloadState> = _state.asStateFlow()

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun fontsDir(context: Context?): File {
        val home = context?.let { LocalEnvironmentManager.getHomeDir(it) }
            ?: File("/data/user/0/ai.antigem/files/home")
        return File(home, "projects/cinecode_fonts").apply { mkdirs() }
    }

    fun installedFamilies(context: Context?): Set<String> {
        val dir = fontsDir(context)
        val indexFile = File(dir, "font_index.json")
        if (indexFile.exists()) {
            val fromIndex = runCatching {
                val obj = JSONObject(indexFile.readText(StandardCharsets.UTF_8))
                val out = LinkedHashSet<String>()
                for (spec in CineCodeFontCatalog.ALL_FONTS) {
                    val stem = CineCodeFontCatalog.safeFileStem(spec.family)
                    val arr = obj.optJSONArray(stem)
                    if (arr != null && arr.length() > 0 && File(dir, arr.optString(0)).exists()) {
                        out.add(spec.family)
                    }
                }
                out
            }.getOrNull()
            if (!fromIndex.isNullOrEmpty()) return fromIndex
        }
        val names = dir.listFiles()?.map { it.name.lowercase(Locale.ROOT) }.orEmpty()
        return CineCodeFontCatalog.ALL_FONTS
            .filter { spec ->
                val stem = CineCodeFontCatalog.safeFileStem(spec.family)
                names.any { it.startsWith("${stem}_") && it.endsWith(".ttf") }
            }
            .map { it.family }
            .toSet()
    }

    fun refreshState(context: Context?) {
        val installed = installedFamilies(context)
        _state.value = _state.value.copy(
            installedFamilies = installed,
            downloadedCount = installed.size,
            totalCount = CineCodeFontCatalog.ALL_FONTS.size
        )
    }

    suspend fun ensureFontInstalled(context: Context?, family: String): Boolean = withContext(Dispatchers.IO) {
        val installed = installedFamilies(context)
        if (installed.any { it.equals(family.trim(), ignoreCase = true) }) return@withContext true
        val ok = downloadSingleFontInternal(fontsDir(context), family.trim(), rebuildIndex = true)
        if (ok) refreshState(context)
        ok
    }

    suspend fun downloadCatalogFontsJson(
        context: Context?,
        categoryFilter: String? = null,
        limit: Int = CineCodeFontCatalog.ALL_FONTS.size
    ): JSONObject = withContext(Dispatchers.IO) {
        val dir = fontsDir(context)
        val cat = categoryFilter?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            CineCodeFontCatalog.FontCategory.entries.firstOrNull {
                it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            }
        }
        val targets = CineCodeFontCatalog.fontsByCategory(cat)
            .sortedBy { spec ->
                val idx = CineCodeFontCatalog.PRIORITY_CORE_FONTS.indexOf(spec.family)
                if (idx >= 0) idx else 1000
            }
            .take(limit.coerceIn(1, CineCodeFontCatalog.ALL_FONTS.size))

        val already = installedFamilies(context).toMutableSet()
        _state.value = FontDownloadState(
            downloading = true,
            downloadedCount = already.size,
            totalCount = targets.size,
            currentFont = targets.firstOrNull()?.family.orEmpty(),
            installedFamilies = already,
            lastMessage = "108 ओपन-सोर्स फ़ॉन्ट डाउनलोड शुरू हो रहा है…"
        )

        val semaphore = Semaphore(4)
        var newlyDownloaded = 0
        val failed = ArrayList<String>()

        coroutineScope {
            targets.map { spec ->
                async {
                    if (already.contains(spec.family)) return@async
                    semaphore.withPermit {
                        _state.value = _state.value.copy(currentFont = spec.family)
                        val ok = downloadSingleFontInternal(dir, spec.family, rebuildIndex = false)
                        synchronized(already) {
                            if (ok) {
                                already.add(spec.family)
                                newlyDownloaded += 1
                            } else {
                                failed.add(spec.family)
                            }
                            _state.value = _state.value.copy(
                                downloadedCount = already.size,
                                installedFamilies = already.toSet(),
                                lastMessage = "${already.size}/${targets.size} फ़ॉन्ट तैयार (${spec.family})"
                            )
                        }
                    }
                }
            }.awaitAll()
        }

        rebuildFontIndexAndConfig(dir)
        val finalInstalled = installedFamilies(context)
        val msg = "फ़ॉन्ट पैक तैयार: ${finalInstalled.size}/${CineCodeFontCatalog.ALL_FONTS.size} इंस्टॉल (नए: $newlyDownloaded)"
        _state.value = FontDownloadState(
            downloading = false,
            downloadedCount = finalInstalled.size,
            totalCount = CineCodeFontCatalog.ALL_FONTS.size,
            currentFont = "",
            installedFamilies = finalInstalled,
            lastMessage = msg
        )

        JSONObject()
            .put("ok", true)
            .put("fontsDir", dir.absolutePath)
            .put("installedCount", finalInstalled.size)
            .put("newlyDownloaded", newlyDownloaded)
            .put("failedCount", failed.size)
            .put("failedFonts", JSONArray(failed))
            .put("message", msg)
    }

    private fun downloadSingleFontInternal(dir: File, family: String, rebuildIndex: Boolean = true): Boolean {
        val stem = CineCodeFontCatalog.safeFileStem(family)
        val existing = dir.listFiles()?.filter {
            it.name.startsWith("${stem}_") && it.name.endsWith(".ttf") && it.length() > 4096L
        }.orEmpty()
        if (existing.isNotEmpty()) return true

        val encoded = URLEncoder.encode(family, "UTF-8").replace("+", "%20")
        val candidateUrls = listOf(
            "https://fonts.googleapis.com/css2?family=$encoded:ital,wght@0,400;0,700;1,400;1,700",
            "https://fonts.googleapis.com/css2?family=$encoded:wght@400;700",
            "https://fonts.googleapis.com/css2?family=$encoded"
        )

        var cssText: String? = null
        for (url in candidateUrls) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AndroidDownloadManager")
                .build()
            val body = runCatching {
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            }.getOrNull()
            if (!body.isNullOrBlank() && body.contains("src: url(")) {
                cssText = body
                break
            }
        }
        val css = cssText ?: return false

        val blockRegex = Regex("""@font-face\s*\{([^}]*)\}""")
        val styleRegex = Regex("""font-style:\s*([^;]+);""")
        val weightRegex = Regex("""font-weight:\s*([^;]+);""")
        val urlRegex = Regex("""url\((https://[^)]+\.ttf)\)""")

        var savedAny = false
        for (match in blockRegex.findAll(css)) {
            val block = match.groupValues[1]
            val ttfUrl = urlRegex.find(block)?.groupValues?.get(1) ?: continue
            val style = styleRegex.find(block)?.groupValues?.get(1)?.trim()?.lowercase(Locale.ROOT) ?: "normal"
            val weight = weightRegex.find(block)?.groupValues?.get(1)?.trim() ?: "400"
            val tag = when {
                style == "italic" && weight.startsWith("7") -> "bi700"
                style == "italic" -> "i$weight"
                weight.startsWith("7") || weight.startsWith("8") || weight.startsWith("9") -> "b$weight"
                else -> "r$weight"
            }
            val dest = File(dir, "${stem}_$tag.ttf")
            if (dest.exists() && dest.length() > 4096L) {
                savedAny = true
                continue
            }
            val ok = runCatching {
                http.newCall(Request.Builder().url(ttfUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val bytes = resp.body?.bytes() ?: return@use false
                    if (bytes.size < 4096) return@use false
                    val tmp = File(dir, "${dest.name}.tmp")
                    tmp.writeBytes(bytes)
                    tmp.renameTo(dest)
                    true
                }
            }.getOrDefault(false)
            if (ok) savedAny = true
        }
        if (savedAny && rebuildIndex) rebuildFontIndexAndConfig(dir)
        return savedAny
    }

    private fun rebuildFontIndexAndConfig(dir: File) {
        val index = JSONObject()
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".ttf") }.orEmpty()
        for (spec in CineCodeFontCatalog.ALL_FONTS) {
            val stem = CineCodeFontCatalog.safeFileStem(spec.family)
            val matched = files.filter { it.name.startsWith("${stem}_") }.map { it.name }.sorted()
            if (matched.isNotEmpty()) {
                index.put(stem, JSONArray(matched))
            }
        }
        runCatching {
            File(dir, "font_index.json").writeText(index.toString(2), StandardCharsets.UTF_8)
        }
    }

    fun statusJson(context: Context?, categoryFilter: String? = null): JSONObject {
        val installed = installedFamilies(context)
        val cat = categoryFilter?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            CineCodeFontCatalog.FontCategory.entries.firstOrNull {
                it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            }
        }
        val list = CineCodeFontCatalog.fontsByCategory(cat)
        val arr = JSONArray()
        for (f in list) {
            arr.put(
                JSONObject()
                    .put("family", f.family)
                    .put("labelHi", f.labelHi)
                    .put("category", f.category.id)
                    .put("hindi", f.supportsDevanagari)
                    .put("installed", installed.contains(f.family))
            )
        }
        return JSONObject()
            .put("ok", true)
            .put("fontsDir", fontsDir(context).absolutePath)
            .put("totalCatalog", CineCodeFontCatalog.ALL_FONTS.size)
            .put("installedCount", installed.size)
            .put("fonts", arr)
    }
}
