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
}
