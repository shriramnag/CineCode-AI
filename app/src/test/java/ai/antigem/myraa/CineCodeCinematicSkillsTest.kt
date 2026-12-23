package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CineCodeCinematicSkillsTest {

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
    fun cinematicQueriesRouteToCinematicFilmWithoutBreakingHorror() {
        assertEquals(
            MyraaMotionAutoEditor.MotionPreset.CINEMATIC_FILM,
            MyraaMotionAutoEditor.MotionPreset.parse("cinematic teaser shot")
        )
        assertEquals(
            MyraaMotionAutoEditor.MotionPreset.CINEMATIC_FILM,
            MyraaMotionAutoEditor.MotionPreset.parse("सिनेमैटिक पैरालैक्स वीडियो")
        )
        assertEquals(
            MyraaMotionAutoEditor.MotionPreset.CINEMATIC_FILM,
            MyraaMotionAutoEditor.MotionPreset.parse("फोटो से वीडियो 2.5d")
        )
        assertEquals(
            MyraaMotionAutoEditor.MotionPreset.DESI_HORROR,
            MyraaMotionAutoEditor.MotionPreset.parse("cinematic horror bhoot story")
        )
    }

    @Test
    fun playbooksMatchShotDirectorAndStillToFilm() {
        val dirMatches = MyraaMobilePlaybooks.matchPlaybooksForQuery("सिनेमैटिक शॉट और कैमरा एंगल")
        assertTrue(dirMatches.any { it.id == "cinematic-shot-director" })

        val filmMatches = MyraaMobilePlaybooks.matchPlaybooksForQuery("photo se video parallax film finish")
        assertTrue(filmMatches.any { it.id == "cinematic-still-to-film" })
    }

    @Test
    fun lightweightCinematicSkillsExistWithLicenseAndNoHeavyBloat() {
        val sdSkill = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-shot-director/SKILL.md").readText()
        assertTrue(sdSkill.contains("name: shot-director"))
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-shot-director/references/moves.md").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-shot-director/references/cheat-sheets.md").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-shot-director/LICENSE").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-shot-director/NOTICE.md").isFile)

        val stfSkill = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/SKILL.md").readText()
        assertTrue(stfSkill.contains("name: still-to-film"))
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/assets/depthshot.js").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/scripts/finish.py").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/scripts/flash_check.py").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/scripts/contact_sheet.py").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/LICENSE").isFile)
        assertTrue(resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/NOTICE.md").isFile)

        val stfDir = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/cinematic-still-to-film/SKILL.md").parentFile
        val heavyDemo = File(stfDir, "templates/depth-shot/assets/demo_hd.jpg")
        assertFalse("Heavy 704KB demo_hd.jpg should remain excluded from APK assets", heavyDemo.exists())
    }
}
