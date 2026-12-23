package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CineCodeHorrorV10AndCrimeDocTest {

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
    fun presetsAndPlaybooksRouteHorrorPuppetAndCrimeDocCleanly() {
        assertEquals(
            MyraaMotionAutoEditor.MotionPreset.HORROR_PUPPET_V10,
            MyraaMotionAutoEditor.MotionPreset.parse("full body horror puppet dna")
        )
        assertEquals(
            MyraaMotionAutoEditor.MotionPreset.CRIME_DOC,
            MyraaMotionAutoEditor.MotionPreset.parse("true crime documentary dossier")
        )
        assertEquals(
            MyraaMotionAutoEditor.MotionPreset.CRIME_DOC,
            MyraaMotionAutoEditor.MotionPreset.parse("क्राइम डॉक्यूमेंट्री केस फाइल")
        )

        val puppetHits = MyraaMobilePlaybooks.matchPlaybooksForQuery("पपेट हॉरर character dna")
        assertTrue(puppetHits.any { it.id == "cinecode-horror-puppet-v10" })

        val crimeHits = MyraaMobilePlaybooks.matchPlaybooksForQuery("crime story dossier investigation")
        assertTrue(crimeHits.any { it.id == "crime-doc-dossier-studio" })
    }

    @Test
    fun horrorPuppetV10IsRebrandedAndCrimeDocIncludesElementsWithoutHeavyPdf() {
        val hpSkill = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/SKILL.md").readText()
        assertTrue(hpSkill.contains("name: cinecode-horror-puppet-v10"))
        assertFalse(hpSkill.contains("Manish The Tech"))
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/scripts/horror_engine.py").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/scripts/helper.js").isFile)

        val cdSkillFile = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/crime-doc-dossier-studio/SKILL.md")
        assertTrue(cdSkillFile.readText().contains("name: crime-doc-dossier-studio"))
        val scriptPrompt = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/crime-doc-dossier-studio/references/crime-story-script-master-prompt.md").readText()
        assertTrue(scriptPrompt.contains("CINEMATIC CRIME DOCUMENTARY SCRIPT WRITER"))
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/crime-doc-dossier-studio/elements/polaroid_frame_cream_aged.png").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/crime-doc-dossier-studio/textures/charcoal_desk_bg.jpg").isFile)

        val pdfPath = File(cdSkillFile.parentFile, "reference/Vintage_Dossier_Master_Editing_Sheet_v3.pdf")
        assertFalse("Heavy 33.6MB PDF must stay excluded from APK assets", pdfPath.exists())
    }
}
