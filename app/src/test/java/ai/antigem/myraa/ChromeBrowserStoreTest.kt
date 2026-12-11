package ai.antigem.myraa

import ai.antigem.ui.browser.ChromeBrowserStore
import ai.antigem.ui.browser.ChromeSearchCategory
import ai.antigem.ui.browser.ChromeSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromeBrowserStoreTest {

    @Test
    fun formatInputSupportsAllSearchEnginesAndCategories() {
        assertEquals(
            "https://flow.google.com/project/1",
            ChromeBrowserStore.formatInputAsUrlOrSearch("https://flow.google.com/project/1")
        )
        assertEquals(
            "http://example.com",
            ChromeBrowserStore.formatInputAsUrlOrSearch("example.com")
        )
        assertEquals(
            "http://localhost:8080/app",
            ChromeBrowserStore.formatInputAsUrlOrSearch("localhost:8080/app")
        )
        assertEquals(
            "https://www.google.com/search?q=ai+video",
            ChromeBrowserStore.formatInputAsUrlOrSearch("ai video", ChromeSearchEngine.GOOGLE, ChromeSearchCategory.ALL)
        )
        assertEquals(
            "https://www.google.com/search?tbm=isch&q=cinematic+sky",
            ChromeBrowserStore.formatInputAsUrlOrSearch("cinematic sky", ChromeSearchEngine.GOOGLE, ChromeSearchCategory.IMAGES)
        )
        assertEquals(
            "https://www.google.com/search?udm=50&q=explain+rag",
            ChromeBrowserStore.formatInputAsUrlOrSearch("explain rag", ChromeSearchEngine.GOOGLE, ChromeSearchCategory.AI_MODE)
        )
        assertEquals(
            "https://duckduckgo.com/?q=kotlin",
            ChromeBrowserStore.formatInputAsUrlOrSearch("kotlin", ChromeSearchEngine.DUCKDUCKGO, ChromeSearchCategory.ALL)
        )
        assertEquals(
            "https://www.youtube.com/results?search_query=shriram+shorts",
            ChromeBrowserStore.formatInputAsUrlOrSearch("shriram shorts", ChromeSearchEngine.YOUTUBE, ChromeSearchCategory.ALL)
        )
    }

    @Test
    fun parseGoogleSuggestionsJsonHandlesValidAndInvalidPayloads() {
        val sample = """["kotlin",["kotlin coroutines","kotlin compose","kotlin flow"],[],{}]"""
        val parsed = ChromeBrowserStore.parseGoogleSuggestionsJson(sample)
        assertEquals(listOf("kotlin coroutines", "kotlin compose", "kotlin flow"), parsed)

        assertTrue(ChromeBrowserStore.parseGoogleSuggestionsJson("").isEmpty())
        assertTrue(ChromeBrowserStore.parseGoogleSuggestionsJson("not-json").isEmpty())
    }

    @Test
    fun talkingHeadMotionPresetParsesCorrectly() {
        val preset = MyraaMotionAutoEditor.MotionPreset.parse("talking_head")
        assertEquals(MyraaMotionAutoEditor.MotionPreset.TALKING_HEAD, preset)
        assertEquals("talking_head", preset.id)
        assertTrue(preset.trimSilence)
    }
}
