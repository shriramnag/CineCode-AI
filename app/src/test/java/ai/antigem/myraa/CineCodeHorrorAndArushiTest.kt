package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CineCodeHorrorAndArushiTest {

    private fun resolveRepoFile(relativePath: String): File {
        val stripped = relativePath.removePrefix("app/")
        val candidates = listOf(
            File(relativePath),
            File(stripped),
            File("..", relativePath),
            File("app", stripped),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Missing $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun horrorQueriesRouteToDesiHorrorPresetBeforeGenericStory() {
        assertEquals(MyraaMotionAutoEditor.MotionPreset.DESI_HORROR, MyraaMotionAutoEditor.MotionPreset.parse("horror story"))
        assertEquals(MyraaMotionAutoEditor.MotionPreset.DESI_HORROR, MyraaMotionAutoEditor.MotionPreset.parse("bhoot ki darawni kahani"))
        assertEquals(MyraaMotionAutoEditor.MotionPreset.DESI_HORROR, MyraaMotionAutoEditor.MotionPreset.parse("हॉरर कहानी वीडियो"))
        assertEquals(MyraaMotionAutoEditor.MotionPreset.DESI_HORROR, MyraaMotionAutoEditor.MotionPreset.parse("चुडैल कहानी"))
        assertEquals(MyraaMotionAutoEditor.MotionPreset.PAURANIK_STORY, MyraaMotionAutoEditor.MotionPreset.parse("pauranik story"))
    }

    @Test
    fun playbooksMatchBothHorrorStudioAndArushiVoice() {
        val horrorMatches = MyraaMobilePlaybooks.matchPlaybooksForQuery("horror bhoot kahani video banao")
        assertTrue(horrorMatches.any { it.id == "desi-horror-story" })

        val arushiMatches = MyraaMobilePlaybooks.matchPlaybooksForQuery("Arushi live voice speaker test")
        assertTrue(arushiMatches.any { it.id == "arushi-voice-live" })
    }

    @Test
    fun bundledSkillsExistCleanlyWithCleanFramesSupport() {
        val horrorSkill = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/SKILL.md").readText()
        assertTrue(horrorSkill.contains("--no-captions"))
        assertFalse(horrorSkill.contains("@techunlockedai"))

        val masterPrompt = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/references/horror-script-master-prompt.md").readText()
        assertTrue(masterPrompt.contains("MASTER PROMPT: Animated Horror Story Script"))
        assertFalse(masterPrompt.contains("@techunlockedai"))

        val renderPy = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/scripts/hk_render.py").readText()
        assertTrue(renderPy.contains("--no-captions"))
        assertTrue(renderPy.contains("--aspect"))
        assertTrue(renderPy.contains("artist=Shriram Nag"))

        val arushiSkill = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/arushi-voice-assistant/SKILL.md").readText()
        assertTrue(arushiSkill.contains("440Hz"))
        assertTrue(arushiSkill.contains("AudioContext"))

        val arushiPrompt = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/arushi-voice-assistant/references/arushi-master-prompt.md").readText()
        assertTrue(arushiPrompt.contains("ARUSHI AI VOICE ASSISTANT"))
    }
}
