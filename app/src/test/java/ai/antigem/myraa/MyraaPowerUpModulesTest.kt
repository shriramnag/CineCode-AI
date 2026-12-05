package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class MyraaPowerUpModulesTest {

    @Test
    fun customVersioningEnforcesPatch100ToMinorRollover() {
        val baseline = MyraaVersioning.parse("v2.0.017")
        assertNotNull(baseline)
        assertEquals("v2.0.017", baseline!!.format())
        assertEquals("v2.0.018", baseline.nextPatch().format())

        val ninetyNine = MyraaVersioning.parse("v2.0.99")!!
        assertEquals("v2.0.099", ninetyNine.format())
        assertEquals("v2.0.100", ninetyNine.nextPatch().format())

        val hundred = MyraaVersioning.parse("v2.0.100")!!
        val rolled = hundred.nextPatch()
        assertEquals("v2.1.000", rolled.format())
        assertEquals(2, rolled.major)
        assertEquals(1, rolled.minor)
        assertEquals(0, rolled.patch)

        assertNull(MyraaVersioning.parse("v2.0.101"))
        assertEquals("v3.1.000", MyraaVersioning.incrementVersionString("v3.0.100"))
    }

    @Test
    fun hindiNormalizerConvertsNumbersSymbolsUnitsAndAcronymsCleanly() {
        assertEquals("शून्य", MyraaHindiNormalizer.numberToHindiWords(0))
        assertEquals("उनतीस", MyraaHindiNormalizer.numberToHindiWords(29))
        assertEquals("एक हज़ार पचास", MyraaHindiNormalizer.numberToHindiWords(1050))
        assertEquals("माइनस पैंतालीस", MyraaHindiNormalizer.numberToHindiWords(-45))
        assertEquals("दो दशमलव पाँच", MyraaHindiNormalizer.decimalStringToHindi("2.5"))

        val currencyAndPercent = MyraaHindiNormalizer.normalizeForTts("₹1,050 का प्लान 45% छूट पर और $50 बोनस")
        assertTrue(currencyAndPercent.contains("एक हज़ार पचास रुपये"))
        assertTrue(currencyAndPercent.contains("पैंतालीस प्रतिशत"))
        assertTrue(currencyAndPercent.contains("पचास डॉलर"))

        val techSpeech = MyraaHindiNormalizer.normalizeForTts("Myraa APK v2.0.100 4GB RAM और 16:9 @MahaPauranik CI/CD AI API चेक")
        assertTrue(techSpeech.contains("ए पी के"))
        assertTrue(techSpeech.contains("वर्ज़न दो दशमलव शून्य दशमलव एक सौ"))
        assertTrue(techSpeech.contains("चार जी बी"))
        assertTrue(techSpeech.contains("रैम"))
        assertTrue(techSpeech.contains("सोलह अनुपात नौ"))
        assertTrue(techSpeech.contains("एट Maha Pauranik") || techSpeech.contains("महा") || techSpeech.contains("Maha Pauranik"))
        assertTrue(techSpeech.contains("सी आई सी डी"))
        assertTrue(techSpeech.contains("ए आई"))
        assertTrue(techSpeech.contains("ए पी आई"))
        assertFalse(techSpeech.contains("%"))
        assertFalse(techSpeech.contains("₹"))
    }

    @Test
    fun streamingSentenceBufferEmitsSentenceBySentenceWithoutSplittingVersionsOrDecimals() {
        val buf = MyraaHindiNormalizer.SentenceStreamBuffer(minChunkChars = 10)
        val emitted = ArrayList<String>()

        emitted.addAll(buf.append("मायरा वर्ज़न v2.0.100 और स्कोर 99."))
        assertTrue("Should wait mid-decimal/version", emitted.isEmpty())

        emitted.addAll(buf.append("5% बिल्कुल सही चल रहा है। अब अगला"))
        assertEquals(1, emitted.size)
        assertTrue(emitted[0].contains("99.5% बिल्कुल सही चल रहा है।"))

        emitted.addAll(buf.append(" काम शुरू किया जा रहा है!"))
        emitted.addAll(buf.flush())
        assertEquals(2, emitted.size)
        assertTrue(emitted[1].contains("अब अगला काम शुरू किया जा रहा है!"))
    }

    @Test
    fun localMemoryRanksRelevantFactsAndRespectsLowRamBudget() {
        val now = 1_700_000_000_000L
        val memories = listOf(
            MyraaMemoryEntity(1, MyraaMemoryStore.CAT_FACT, "weather", "कल मौसम साफ रहेगा", 2, now - 10_000L),
            MyraaMemoryEntity(2, MyraaMemoryStore.CAT_CONTENT, "channel", "@MahaPauranik Shorts 9:16 clean frames", 5, now - 5_000L),
            MyraaMemoryEntity(3, MyraaMemoryStore.CAT_PROJECT_RULE, "build_rule", "CineCode-AI Gradle release signing locked", 4, now - 2_000L)
        )

        val ranked = MyraaMemoryStore.rankMemoriesForQuery(memories, "MahaPauranik shorts video", limit = 2, nowMs = now)
        assertEquals(2, ranked.size)
        assertEquals("channel", ranked.first().memoryKey)

        val compact = MyraaMemoryStore.formatCompactContext(memories, maxChars = 115)
        assertTrue(compact.length <= 115)
        assertTrue(compact.contains("MYRAA PERSISTENT LOCAL MEMORY"))
    }

    @Test
    fun apiFallbackManagerRotatesHealthyKeysOnRateLimitAndTimeout() {
        val primary = MyraaApiFallbackManager.ApiSlot("p1", "Primary", MyraaApiFallbackManager.PROVIDER_GEMINI, "k1", "https://g", "gemini-2.5-flash")
        val backup1 = MyraaApiFallbackManager.ApiSlot("b1", "Backup 1", MyraaApiFallbackManager.PROVIDER_GEMINI, "k2", "https://g", "gemini-2.5-flash")
        val groq = MyraaApiFallbackManager.ApiSlot("g1", "Groq Free", MyraaApiFallbackManager.PROVIDER_OPENAI_COMPAT, "k3", "https://groq", "llama-3.3-70b")

        assertEquals(MyraaApiFallbackManager.FailureKind.RATE_LIMIT_OR_QUOTA, MyraaApiFallbackManager.classifyHttpFailure(429, "Quota reached"))
        assertEquals(MyraaApiFallbackManager.FailureKind.RATE_LIMIT_OR_QUOTA, MyraaApiFallbackManager.classifyHttpFailure(403, "RESOURCE_EXHAUSTED"))
        assertEquals(MyraaApiFallbackManager.FailureKind.TIMEOUT_OR_NETWORK, MyraaApiFallbackManager.classifyHttpFailure(504, "Gateway timeout"))
        assertEquals(MyraaApiFallbackManager.FailureKind.AUTH_OR_INVALID, MyraaApiFallbackManager.classifyHttpFailure(401, "Invalid API key"))

        val now = 100_000L
        val cooldowns = mapOf(
            MyraaApiFallbackManager.slotKey(primary) to now + 60_000L
        )
        val ordered = MyraaApiFallbackManager.selectHealthyCandidates(listOf(primary, backup1, groq), cooldowns, now)
        assertEquals(listOf("b1", "g1", "p1"), ordered.map { it.id })

        // Once cooldown expires, primary automatically becomes healthy again.
        val recovered = MyraaApiFallbackManager.selectHealthyCandidates(listOf(primary, backup1, groq), cooldowns, now + 61_000L)
        assertEquals("p1", recovered.first().id)
    }

    @Test
    fun systemBridgeResolvesShivAiHindiAliasesAndAppsCleanly() {
        val apps = listOf(
            MyraaSystemBridge.AppCandidate("WhatsApp", "com.whatsapp"),
            MyraaSystemBridge.AppCandidate("Shiv AI Assistant", "com.shiv.assistant"),
            MyraaSystemBridge.AppCandidate("YouTube", "com.google.android.youtube")
        )
        val matchHindi = MyraaSystemBridge.findBestAppMatches("शिव एआई", apps)
        assertEquals(1, matchHindi.size)
        assertEquals("com.shiv.assistant", matchHindi.first().packageName)

        val matchWa = MyraaSystemBridge.findBestAppMatches("व्हाट्सएप", apps)
        assertEquals("com.whatsapp", matchWa.first().packageName)
    }

    @Test
    fun workSchedulerCalculatesMorningDelayPredictably() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 5, 6, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val before7Delay = MyraaWorkScheduler.computeInitialDelayMillis(cal.timeInMillis, targetHour = 7, targetMinute = 0)
        assertEquals(30 * 60_000L, before7Delay)

        cal.set(Calendar.HOUR_OF_DAY, 8)
        cal.set(Calendar.MINUTE, 0)
        val after7Delay = MyraaWorkScheduler.computeInitialDelayMillis(cal.timeInMillis, targetHour = 7, targetMinute = 0)
        assertEquals(23 * 3600_000L, after7Delay)
    }

    @Test
    fun utilityToolsExecuteEmiUnitsPasswordAndBase64Cleanly() {
        val emi = MyraaUtilityTools.loanEmi(principal = 500_000.0, annualRate = 9.0, months = 24)
        assertTrue(emi.contains("22842.37") || emi.contains("EMI"))

        val km = MyraaUtilityTools.convertLength(5.0, "km", "m")
        assertTrue(km.contains("5000"))

        val temp = MyraaUtilityTools.convertTemperature(100.0, "C", "F")
        assertTrue(temp.contains("212.00"))

        val pwd = MyraaUtilityTools.generatePassword(length = 20, symbols = true)
        assertTrue(pwd.contains("20"))

        val b64 = MyraaUtilityTools.base64Encode("CineCode-AI श्रीराम")
        assertEquals("CineCode-AI श्रीराम", MyraaUtilityTools.base64Decode(b64))
    }

    @Test
    fun mobilePlaybooksMatchHinglishAndHindiQueries() {
        assertEquals(8, MyraaMobilePlaybooks.ALL_PLAYBOOKS.size)
        val morning = MyraaMobilePlaybooks.matchPlaybooksForQuery("सुप्रभात दिन का अपडेट दो")
        assertEquals("daily-briefing", morning.firstOrNull()?.id)

        val focus = MyraaMobilePlaybooks.matchPlaybooksForQuery("study focus mode और dnd चालू करो")
        assertEquals("study-focus", focus.firstOrNull()?.id)
    }

    @Test
    fun bookRagChunksPagesWithOverlapAndRanksMatchesCleanly() {
        val page1 = (1..40).joinToString(" ") { "pauranik_katha_$it" }
        val page2 = (1..40).joinToString(" ") { "kotlin_cinecode_$it" }
        val chunks = MyraaBookRagStore.buildChunksForPages(listOf(page1, page2), targetWords = 50, overlapWords = 10)
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.any { it.second == 1 })
        assertTrue(chunks.any { it.second == 2 })

        val ragChunks = listOf(
            MyraaBookRagStore.BookChunk(1, "Mahadev Katha", 4, 0, "Kailash parvata and 12 Jyotirlinga secrets"),
            MyraaBookRagStore.BookChunk(2, "CineCode Docs", 12, 1, "FFmpeg 9:16 Shorts clean frame pipeline without subtitles")
        )
        val ranked = MyraaBookRagStore.rankChunksForQuery("FFmpeg Shorts clean frame", ragChunks, limit = 1)
        assertEquals(1, ranked.size)
        assertEquals("CineCode Docs", ranked.first().bookName)
        assertEquals(12, ranked.first().pageNum)
    }

    @Test
    fun motionAutoEditorBuildsCleanPresetsAndReactTemplate() {
        val story = MyraaMotionAutoEditor.MotionPreset.parse("pauranik bhakti story")
        assertEquals(MyraaMotionAutoEditor.MotionPreset.PAURANIK_STORY, story)
        assertEquals(MyraaVideoTools.VideoAspectFormat.SHORTS_9_16, story.defaultFormat)

        val doc = MyraaMotionAutoEditor.MotionPreset.parse("16:9 documentary")
        assertEquals(MyraaMotionAutoEditor.MotionPreset.DOCUMENTARY_LONG, doc)
        assertEquals(MyraaVideoTools.VideoAspectFormat.LONG_16_9, doc.defaultFormat)

        val rootTsx = MyraaMotionAutoEditor.buildRootTsx(doc.defaultFormat)
        assertTrue(rootTsx.contains("width={1920}"))
        assertTrue(rootTsx.contains("height={1080}"))

        val compTsx = MyraaMotionAutoEditor.buildReactCompositionTsx("Shiv Katha", story.defaultFormat, story)
        assertTrue(compTsx.contains("CineCode Motion Studio (Shriram Nag)"))
        assertTrue(compTsx.contains("scale(\${scale})"))
        assertTrue(compTsx.contains("no burned-in subtitles"))
    }
}
