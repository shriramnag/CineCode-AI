package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Pure JVM JUnit4 tests for [SkillSelfUpdateRules] & `.bak` backup safety (zero `org.json`). */
class SkillSelfUpdateRulesTest {

    @Test
    fun sanitizeSkillSlugBlocksTraversalAndNormalizes() {
        assertEquals("my-video-rule", SkillSelfUpdateRules.sanitizeSkillSlug("My Video_Rule!"))
        assertEquals("hindi-voice", SkillSelfUpdateRules.sanitizeSkillSlug("  hindi---voice "))
        assertNull(SkillSelfUpdateRules.sanitizeSkillSlug("../../etc/passwd"))
        assertNull(SkillSelfUpdateRules.sanitizeSkillSlug("foo/bar"))
        assertNull(SkillSelfUpdateRules.sanitizeSkillSlug("   "))
    }

    @Test
    fun ensureFrontmatterAddsHeaderOnlyWhenMissing() {
        val wrapped = SkillSelfUpdateRules.ensureFrontmatter("demo", "Use pure Hindi.", "Demo desc")
        assertTrue(wrapped.startsWith("---\n"))
        assertTrue(wrapped.contains("name: \"demo\""))
        assertTrue(wrapped.contains("description: \"Demo desc\""))

        val existing = "---\nname: \"keep\"\n---\nBody"
        assertEquals("$existing\n", SkillSelfUpdateRules.ensureFrontmatter("demo", existing))
    }

    @Test
    fun truncateForContextCapsLargeSkills() {
        val small = "hello"
        assertEquals(small, SkillSelfUpdateRules.truncateForContext(small, 100))

        val huge = "अ".repeat(8_000)
        val capped = SkillSelfUpdateRules.truncateForContext(huge, 200)
        assertTrue(capped.length < 320)
        assertTrue(capped.contains("truncated"))
    }

    @Test
    fun lessonKeyAndTextAreCompactAndSafe() {
        assertEquals("lesson_browser_computer", SkillSelfUpdateRules.buildLessonKey("browser-computer!"))
        val txt = SkillSelfUpdateRules.formatLessonText("browser_computer", "stale ref_3", "call browser_find first")
        assertTrue(txt.contains("browser_computer"))
        assertTrue(txt.contains("stale ref_3"))
        assertTrue(txt.contains("browser_find"))
        assertTrue(txt.length <= SkillSelfUpdateRules.MAX_LESSON_CHARS)
    }

    @Test
    fun saveUpdateCreatesBakBackupAndLoadReadsOnDemand() {
        val tmpRoot = Files.createTempDirectory("cinecode_skills_test").toFile()
        try {
            val savedMsg = SkillSelfUpdateManager.saveSkill(tmpRoot, "Test Skill", "Rule v1")
            assertTrue(savedMsg.startsWith("Saved new skill"))

            val dupMsg = SkillSelfUpdateManager.saveSkill(tmpRoot, "Test Skill", "Rule v2")
            assertTrue(dupMsg.startsWith("ERROR:"))

            val updMsg = SkillSelfUpdateManager.updateSkill(tmpRoot, "Test Skill", "Rule v2")
            assertTrue(updMsg.startsWith("Updated skill"))

            val skillFile = File(tmpRoot, "skills/test-skill/SKILL.md")
            val bakFile = File(tmpRoot, "skills/test-skill/SKILL.md.bak")
            assertTrue(skillFile.exists())
            assertTrue(bakFile.exists())
            assertTrue(bakFile.readText(Charsets.UTF_8).contains("Rule v1"))
            assertTrue(skillFile.readText(Charsets.UTF_8).contains("Rule v2"))

            val listMsg = SkillSelfUpdateManager.loadSkill(tmpRoot, "")
            assertTrue(listMsg.contains("test-skill"))
            val loaded = SkillSelfUpdateManager.loadSkill(tmpRoot, "test-skill")
            assertNotNull(loaded)
            assertTrue(loaded.contains("Rule v2"))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
