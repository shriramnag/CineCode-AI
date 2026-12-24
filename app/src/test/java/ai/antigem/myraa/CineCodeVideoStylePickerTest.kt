package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CineCodeVideoStylePickerTest {

    @Test
    fun listsAllFifteenSelectableSkills() {
        val ids = CineCodeVideoStylePicker.AVAILABLE_SKILLS.map { it.id }.toSet()
        assertEquals(15, ids.size)
        assertTrue(ids.contains("desi_horror"))
        assertTrue(ids.contains("mahapauranik"))
        assertTrue(ids.contains("cinematic_director"))
        assertTrue(ids.contains("still_to_film"))
        assertTrue(ids.contains("talking_head"))
        assertTrue(ids.contains("kinetic_shorts"))
        assertTrue(ids.contains("tech_demo"))
        assertTrue(ids.contains("documentary_long"))
        assertTrue(ids.contains("horror_puppet_v10"))
        assertTrue(ids.contains("crime_doc"))
        assertTrue(ids.contains("business_doc"))
        assertTrue(ids.contains("horror_folklore_studio"))
        assertTrue(ids.contains("animation_16_styles"))
        assertTrue(ids.contains("indian_mythology_puppet"))
        assertTrue(ids.contains("cinecode_animestudio"))
    }

    @Test
    fun combinesHorrorCinematicAndStillToFilmMoodCleanly() {
        val plan = CineCodeVideoStylePicker.generateProductionPlan(
            CineCodeVideoStylePicker.VideoStyleSelection(
                selectedSkillIds = setOf("desi_horror", "cinematic_director", "still_to_film"),
                topicOrScript = "रात 3 बजे की हवेली",
                mode = CineCodeVideoStylePicker.ExecutionMode.OFFLINE,
                aspect = CineCodeVideoStylePicker.AspectChoice.SHORTS_9_16,
                voice = CineCodeVideoStylePicker.VoiceChoice.SHRIRAM_CLONE,
                durationSec = 45
            )
        )
        assertFalse(plan.burnSubtitles)
        assertEquals(CineCodeVideoStylePicker.ExecutionMode.OFFLINE, plan.mode)
        assertEquals("sat=0.76,contrast=1.20,rm=-0.04,bm=0.07", plan.finishShotGradeArgs)
        assertTrue(plan.skillsToLoad.contains("desi-horror-kahani-video/SKILL.md"))
        assertTrue(plan.skillsToLoad.contains("cinematic-shot-director/SKILL.md"))
        assertTrue(plan.skillsToLoad.contains("cinematic-still-to-film/SKILL.md"))
        assertTrue(plan.shots.isNotEmpty())
        assertTrue(plan.shots.first().prompt.contains("No subtitles"))
        assertTrue(plan.toHindiPromptSummary().contains("साफ़ फ़्रेम"))
    }

    @Test
    fun mahapauranikBeatGridCalculatesCorrectly() {
        val plan = CineCodeVideoStylePicker.generateProductionPlan(
            CineCodeVideoStylePicker.VideoStyleSelection(
                selectedSkillIds = setOf("mahapauranik", "cinematic_director"),
                topicOrScript = "शिव तांडव रहस्य",
                bpmOverride = 120
            )
        )
        assertEquals(120, plan.bpm)
        assertEquals(0.5, plan.beatSeconds, 0.001)
        assertEquals(2.0, plan.barSeconds, 0.001)
        assertTrue(plan.finishShotGradeArgs.contains("rh=0.06"))
    }
}
