package ai.antigem.myraa

import ai.antigem.domain.model.ChoiceOption
import ai.antigem.domain.model.ChoiceQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyraaEnhancementsTest {

    @Test
    fun shellRiskAllowsPureReadOnlyAndBlocksMutations() {
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyShellCommand("ls -la"))
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyShellCommand("git status --short && git log -n 5 --oneline"))
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyShellCommand("gh run list --limit 5"))
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyShellCommand("rea-mcp --doctor"))
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyShellCommand("cat build.gradle.kts | head -n 20"))

        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand(""))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand("rm -rf output"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand("pkg install ffmpeg"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand("git push origin main"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand("ls > files.txt"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand("ls; pwd"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand("git branch -D feature"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyShellCommand("rea-video --install"))
    }

    @Test
    fun parseGitHubRemoteExtractsOwnerAndRepo() {
        val https = MyraaDevTools.parseGitHubRepoFromRemote("https://github.com/shriramnag/CineCode-AI.git")
        assertEquals("shriramnag", https?.owner)
        assertEquals("CineCode-AI", https?.repo)

        val ssh = MyraaDevTools.parseGitHubRepoFromRemote("git@github.com:shriramnag/cinecode_plugins.git")
        assertEquals("shriramnag/cinecode_plugins", ssh?.fullName)

        val short = MyraaDevTools.parseGitHubRepoFromRemote("shriramnag/CineCode-AI")
        assertEquals("shriramnag/CineCode-AI", short?.fullName)

        assertNull(MyraaDevTools.parseGitHubRepoFromRemote("https://example.com/foo"))
    }

    @Test
    fun sliceLinesReturnsRequestedLineWindow() {
        val text = (1..10).joinToString("\n") { "line-$it" }
        val (total, end, slice) = MyraaDevTools.sliceLines(text, startLine = 3, lineCount = 3)
        assertEquals(10, total)
        assertEquals(5, end)
        assertEquals("3: line-3\n4: line-4\n5: line-5", slice)
    }

    @Test
    fun choiceOptionMatcherHandlesHindiAndEnglish() {
        val q = ChoiceQuestion(
            prompt = "Choose theme",
            isMultiSelect = false,
            options = listOf(
                ChoiceOption(id = "opt1", label = "Dark Mode Theme"),
                ChoiceOption(id = "opt2", label = "Light Mode Theme"),
                ChoiceOption(id = "opt3", label = "System Default")
            ),
            allowCustomAnswer = true
        )

        val (p1, w1) = MyraaAgentMonitor.matchChoiceOptions("पहला", q)
        assertEquals(listOf("opt1"), p1.map { it.id })
        assertNull(w1)

        val (p2, _) = MyraaAgentMonitor.matchChoiceOptions("second option", q)
        assertEquals(listOf("opt2"), p2.map { it.id })

        val (p3, _) = MyraaAgentMonitor.matchChoiceOptions("system default", q)
        assertEquals(listOf("opt3"), p3.map { it.id })

        val (pCustom, wCustom) = MyraaAgentMonitor.matchChoiceOptions("High contrast orange", q)
        assertTrue(pCustom.isEmpty())
        assertEquals("High contrast orange", wCustom)

        assertTrue(MyraaAgentMonitor.isSkipAnswer("छोड़ो"))
        assertTrue(MyraaAgentMonitor.isSkipAnswer("skip this"))
        assertFalse(MyraaAgentMonitor.isSkipAnswer("पहला वाला"))
    }

    @Test
    fun wakePhraseMatchesHindiAndEnglishVariants() {
        val (hit1, cmd1) = MyraaBackgroundService.matchMyraaWakePhrase("हे मायरा, एजेंट का स्टेटस बताओ")
        assertTrue(hit1)
        assertEquals("एजेंट का स्टेटस बताओ", cmd1)

        val (hit2, cmd2) = MyraaBackgroundService.matchMyraaWakePhrase("Hey Myraa check build")
        assertTrue(hit2)
        assertEquals("check build", cmd2)

        val (hit3, cmd3) = MyraaBackgroundService.matchMyraaWakePhrase("mayra")
        assertTrue(hit3)
        assertEquals("", cmd3)

        val (miss, _) = MyraaBackgroundService.matchMyraaWakePhrase("open terminal now please")
        assertFalse(miss)
    }

    @Test
    fun videoAspectFormatAndFilterSupportShortsAndLongCleanFrames() {
        val shorts = MyraaVideoTools.VideoAspectFormat.parse("shorts")
        assertEquals(MyraaVideoTools.VideoAspectFormat.SHORTS_9_16, shorts)
        assertEquals(1080, shorts.width)
        assertEquals(1920, shorts.height)

        val longVid = MyraaVideoTools.VideoAspectFormat.parse("16:9")
        assertEquals(MyraaVideoTools.VideoAspectFormat.LONG_16_9, longVid)
        assertEquals(1920, longVid.width)
        assertEquals(1080, longVid.height)
        assertEquals(854, longVid.draftWidth)
        assertEquals(480, longVid.draftHeight)

        // Portrait source into 16:9 Long Video should auto-use blur_pad without subtitles
        val filterBlur = MyraaVideoTools.buildDirectFfmpegFilter(
            format = longVid,
            cropMode = "auto",
            draft = false,
            speed = 1.0f,
            srcWidth = 1080,
            srcHeight = 1920
        )
        assertTrue(filterBlur.contains("boxblur=20:5"))
        assertTrue(filterBlur.contains("scale=1920:1080"))
        assertFalse(filterBlur.contains("subtitles"))
        assertFalse(filterBlur.contains("drawtext"))

        val cmd = MyraaVideoTools.buildDirectFfmpegCommand(
            inputPath = "/sdcard/raw.mp4",
            outputPath = "/sdcard/final.mp4",
            format = longVid,
            draft = true,
            trimStart = 1.5,
            trimEnd = 8.0,
            speed = 1.15f,
            voiceoverPath = "/sdcard/vo.mp3",
            bgmPath = "/sdcard/bgm.mp3",
            srcWidth = 1920,
            srcHeight = 1080
        )
        val joined = cmd.joinToString(" ")
        assertTrue(joined.contains("-ss 1.500"))
        assertTrue(joined.contains("-t 6.500"))
        assertTrue(joined.contains("sidechaincompress"))
        assertTrue(joined.contains("loudnorm=I=-14"))
        assertTrue(joined.contains("-preset ultrafast"))
    }

    @Test
    fun uiActionRiskClassifiesInspectionAsReadOnlyAndControlAsMutating() {
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyUiActionRisk("inspect"))
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyUiActionRisk("get_ui_tree"))
        assertEquals(MyraaDevTools.ShellRisk.READ_ONLY, MyraaDevTools.classifyUiActionRisk("screenshot"))

        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyUiActionRisk("tap"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyUiActionRisk("type_text"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyUiActionRisk("scroll"))
        assertEquals(MyraaDevTools.ShellRisk.MUTATING, MyraaDevTools.classifyUiActionRisk("launch_app"))
    }

    @Test
    fun voiceOptionsTtsRateAndTranscriptHistoryAreBoundedAndClean() {
        assertEquals(MyraaAgentMonitor.VoiceOption.PUCK, MyraaAgentMonitor.VoiceOption.fromApiName("puck"))
        assertEquals(MyraaAgentMonitor.VoiceOption.AOEDE, MyraaAgentMonitor.VoiceOption.fromApiName("unknown"))

        assertEquals(0.65f, MyraaAgentMonitor.clampTtsRate(0.1f), 0.001f)
        assertEquals(1.6f, MyraaAgentMonitor.clampTtsRate(3.0f), 0.001f)
        assertEquals(1.1f, MyraaAgentMonitor.clampTtsRate(1.1f), 0.001f)

        MyraaAgentMonitor.clearTranscript()
        MyraaAgentMonitor.appendTranscript("user", "  Check   build status  ", nowMs = 1000L, force = true)
        MyraaAgentMonitor.appendTranscript("model", "Build pass ho gaya!", nowMs = 1500L, force = true)
        val entries = MyraaAgentMonitor.transcriptHistory.value
        assertEquals(2, entries.size)
        assertEquals("Check build status", entries[0].text)
        assertEquals("Build pass ho gaya!", entries[1].text)
        MyraaAgentMonitor.clearTranscript()
        assertTrue(MyraaAgentMonitor.transcriptHistory.value.isEmpty())
    }

    @Test
    fun smartRoutineAndNoteMutationGuardrailsBehavePredictably() {
        assertEquals(MyraaSuperTools.RoutinePreset.MORNING_BRIEFING, MyraaSuperTools.RoutinePreset.fromInput("सुबह की रिपोर्ट"))
        assertEquals(MyraaSuperTools.RoutinePreset.BUILD_AND_HEALTH, MyraaSuperTools.RoutinePreset.fromInput("बिल्ड और हेल्थ चेक"))
        assertEquals(MyraaSuperTools.RoutinePreset.PROJECT_SNAPSHOT, MyraaSuperTools.RoutinePreset.fromInput("project checkpoint"))

        assertTrue(MyraaSuperTools.isNoteActionMutating("delete"))
        assertTrue(MyraaSuperTools.isNoteActionMutating("REMOVE"))
        assertFalse(MyraaSuperTools.isNoteActionMutating("create"))
        assertFalse(MyraaSuperTools.isNoteActionMutating("list"))
    }

    @Test
    fun narrationBlueprintProducesCleanTimedScenesForShortsAndLongVideo() {
        val shorts = MyraaVideoTools.buildNarrationBlueprint(
            topic = "AI कोडिंग मोबाइल पर",
            durationSec = 45,
            format = MyraaVideoTools.VideoAspectFormat.SHORTS_9_16
        )
        assertEquals(MyraaVideoTools.VideoAspectFormat.SHORTS_9_16, shorts.format)
        assertTrue(shorts.cleanFrames)
        assertFalse(shorts.burnSubtitles)
        assertEquals(MyraaVideoTools.DEFAULT_CLONED_VOICE_SAMPLE, shorts.voiceSamplePath)
        assertEquals(3, shorts.scenes.size)

        val longVideo = MyraaVideoTools.buildNarrationBlueprint(
            topic = "पूर्ण AI ऐप निर्माण",
            durationSec = 300,
            format = MyraaVideoTools.VideoAspectFormat.LONG_16_9
        )
        assertEquals(MyraaVideoTools.VideoAspectFormat.LONG_16_9, longVideo.format)
        assertEquals(1920, longVideo.format.width)
        assertEquals(1080, longVideo.format.height)
        assertEquals(5, longVideo.scenes.size)
    }

    @Test
    fun voiceStudioMapsHindiCharacterRolesBuildsMultiSpeakerAndCreatesValidWav() {
        assertEquals(MyraaVoiceStudio.CharacterRole.GIRL, MyraaVoiceStudio.CharacterRole.fromInput("लड़की"))
        assertEquals(MyraaVoiceStudio.CharacterRole.BOY, MyraaVoiceStudio.CharacterRole.fromInput("लड़का"))
        assertEquals(MyraaVoiceStudio.CharacterRole.ELDERLY, MyraaVoiceStudio.CharacterRole.fromInput("बुजुर्ग दादाजी"))
        assertEquals(MyraaVoiceStudio.CharacterRole.CHILD, MyraaVoiceStudio.CharacterRole.fromInput("बच्चा"))
        assertEquals(MyraaVoiceStudio.CharacterRole.HERO_SHRIRAM, MyraaVoiceStudio.CharacterRole.fromInput("श्रीराम"))

        val dialogue = MyraaVoiceStudio.parseDialogueLines("राहुल: नमस्ते!\nप्रिया: कैसे हो?", defaultRole = MyraaVoiceStudio.CharacterRole.BOY)
        assertEquals(2, dialogue.size)
        assertEquals("राहुल", dialogue[0].speaker)
        assertEquals("प्रिया", dialogue[1].speaker)

        val pcm = ByteArray(100) { it.toByte() }
        val wav = MyraaVoiceStudio.pcmToWavBytes(pcm, sampleRate = 24_000, channels = 1, bitsPerSample = 16)
        assertEquals(144, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
    }
}
