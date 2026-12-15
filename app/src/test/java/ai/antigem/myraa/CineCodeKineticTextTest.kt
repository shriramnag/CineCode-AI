package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CineCodeKineticTextTest {

    @Test
    fun catalogHasAtLeast100UniqueVerifiedOpenSourceFontsIncludingHindi() {
        val all = CineCodeFontCatalog.ALL_FONTS
        assertTrue("Expected >= 100 fonts, got ${all.size}", all.size >= 100)
        val uniqueFamilies = all.map { it.family }.toSet()
        assertEquals("Font families must be unique", all.size, uniqueFamilies.size)

        val hindiFonts = all.filter { it.supportsDevanagari }
        assertTrue("Expected >= 20 Devanagari Hindi fonts, got ${hindiFonts.size}", hindiFonts.size >= 20)

        assertTrue(CineCodeFontCatalog.searchFonts("Playfair").any { it.family == "Playfair Display" })
        assertTrue(CineCodeFontCatalog.searchFonts("Rozha").any { it.family == "Rozha One" })
    }

    @Test
    fun rgbHexConvertsToExactAssBgrFormat() {
        assertEquals("&H0051C4F5&", CineCodeKineticTextEngine.rgbToAssBgr("#F5C451"))
        assertEquals("&H00FFFFFF&", CineCodeKineticTextEngine.rgbToAssBgr("#FFFFFF"))
        assertEquals("&H000000FF&", CineCodeKineticTextEngine.rgbToAssBgr("#FF0000"))
        assertEquals("&H1051C4F5&", CineCodeKineticTextEngine.rgbToAssBgr("#F5C451", alphaByte = 16))
    }

    @Test
    fun parsesCuesForBehindWordsCountersAndItalicsInEnglishAndHindi() {
        val parsed = CineCodeKineticTextEngine.parseScriptCues(
            "We [behind:RAISED] [count:240->550] *companies* और [पीछे:सफलता] पाएँ"
        )
        assertEquals(7, parsed.size)
        assertEquals(CineCodeKineticTextEngine.WordRole.AUTO, parsed[0].role)
        assertEquals("RAISED", parsed[1].word)
        assertEquals(CineCodeKineticTextEngine.WordRole.HERO_BEHIND, parsed[1].role)
        assertEquals(CineCodeKineticTextEngine.WordRole.COUNTER_BEHIND, parsed[2].role)
        assertEquals(240L, parsed[2].counterFrom)
        assertEquals(550L, parsed[2].counterTo)
        assertEquals(CineCodeKineticTextEngine.WordRole.ITALIC_GLOW, parsed[3].role)
        assertEquals("companies", parsed[3].word)
        assertEquals("और", parsed[4].word)
        assertEquals(CineCodeKineticTextEngine.WordRole.HERO_BEHIND, parsed[5].role)
        assertEquals("सफलता", parsed[5].word)
        assertEquals("पाएँ", parsed[6].word)
    }

    @Test
    fun generatesDualLayerBehindAndFrontAssWithHindiHarfbuzzSafetyAndUnderline() {
        val script = "Today [behind:RAISED] [count:240->550] we mapped *companies* and हिंदी कहानी"
        val words = CineCodeKineticTextEngine.distributeWordsOverSegments(
            segments = listOf(CineCodeKineticTextEngine.TimedSegment(0.2, 4.8, script)),
            scriptOverride = script,
            totalDurationSec = 5.0
        )
        assertTrue(words.isNotEmpty())

        val cfg = CineCodeKineticTextEngine.KineticTextConfig(
            preset = CineCodeKineticTextEngine.KineticStylePreset.KLICKPIN_VIRAL_MIX,
            depthMode = CineCodeKineticTextEngine.DepthLayerMode.BEHIND_AND_FRONT,
            motion = CineCodeKineticTextEngine.KineticMotionType.SPRING_POP,
            drawUnderlineStreak = true
        )

        val res = CineCodeKineticTextEngine.generateAssPair(
            words = words,
            config = cfg,
            videoWidth = 1080,
            videoHeight = 1920,
            durationSec = 5.0
        )

        val behind = res.behindAss
        assertNotNull(behind)
        requireNotNull(behind)
        assertTrue(res.behindCueCount >= 5)
        assertTrue(behind.contains("RAISED"))
        assertTrue(behind.contains("550"))
        assertTrue(res.frontEventCount >= 2)
        // Ensures Devanagari ligature safety (\fsp0) and vector underline drawing ({\p1})
        assertTrue(res.frontAss.contains("\\fsp0"))
        assertTrue(res.frontAss.contains("\\p1}"))
        assertTrue(res.frontAss.contains("\\i1"))
    }

    @Test
    fun foregroundOnlyModeOmitsBehindAssWhenNoBehindRenderWanted() {
        val words = CineCodeKineticTextEngine.distributeWordsOverSegments(
            segments = listOf(CineCodeKineticTextEngine.TimedSegment(0.0, 2.5, "Simple clean reel")),
            totalDurationSec = 3.0
        )
        val res = CineCodeKineticTextEngine.generateAssPair(
            words = words,
            config = CineCodeKineticTextEngine.KineticTextConfig(
                depthMode = CineCodeKineticTextEngine.DepthLayerMode.FOREGROUND_ONLY,
                preset = CineCodeKineticTextEngine.KineticStylePreset.HINDI_KAARAOKE_SHORTS
            ),
            videoWidth = 1080,
            videoHeight = 1920,
            durationSec = 3.0
        )
        assertNull(res.behindAss)
        assertEquals(0, res.behindCueCount)
        assertFalse(res.frontAss.isBlank())
    }
}
