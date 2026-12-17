package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class ModernHorrorPluginTest {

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
    fun offlineHtml5CanvasAndSvgMeshStudioIsSelfContained() {
        val html = resolveRepoFile("app/src/main/assets/modern_horror_plugin/index.html").readText()
        // Zero external CDN script/stylesheet links -> 100% free & offline
        assertFalse(html.contains("https://"))
        assertFalse(html.contains("http://"))
        assertTrue(html.contains("<canvas id=\"stage\">"))
        assertTrue(html.contains("<svg id=\"rig-mesh\""))
        assertTrue(html.contains("window.ModernHorrorStudio"))
        assertTrue(html.contains("closed"))
        assertTrue(html.contains("slightly_open"))
        assertTrue(html.contains("wide_open"))
        assertTrue(html.contains("round_o"))
    }

    @Test
    fun pythonRigAndRenderOptInHookExistCleanly() {
        val modernPy = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/scripts/hk_modern_rig.py").readText()
        assertTrue(modernPy.contains("class RiggedCharAssets"))
        assertTrue(modernPy.contains("def extract_lipsync_timeline"))
        assertTrue(modernPy.contains("def build_flashlight_sprite"))
        assertTrue(modernPy.contains("def build_fog_strip"))
        assertTrue(modernPy.contains("def render_modern_shot"))

        val renderPy = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/scripts/hk_render.py").readText()
        assertTrue(renderPy.contains("import hk_modern_rig as MR"))
        assertTrue(renderPy.contains("MR.is_modern_enabled(st, sh)"))
        // Legacy fallback path preserved verbatim
        assertTrue(renderPy.contains("build_still(st, sh, swap=bool(sh.get(\"swap\")))"))
    }

    @Test
    fun configJsonRoundTripPreservesAndClampsValues() {
        val custom = ModernHorrorPlugin.ModernHorrorConfig(
            enabled = true,
            characterKind = ModernHorrorPlugin.CharacterKind.CHUDAIL.id,
            celShading = true,
            breathing = true,
            blinking = false,
            trembling = true,
            walking = true,
            handGestures = true,
            lipSyncEnabled = true,
            lipSyncSensitivity = 1.85f,
            flashlightEnabled = true,
            flashlightIntensity = 0.92f,
            rimLighting = true,
            castShadows = true,
            glowEyesMode = ModernHorrorPlugin.GlowEyeMode.BLUE.id,
            fogDensity = 0.74f,
            autoSpeakerZoom = true,
            cameraPan = false,
            cameraShake = true,
            showSkeletonMesh = false,
            aspectRatio = "9:16"
        )
        val restored = ModernHorrorPlugin.ModernHorrorConfig.fromJsonString(custom.toJsonString())
        assertEquals(custom.enabled, restored.enabled)
        assertEquals("chudail", restored.characterKind)
        assertFalse(restored.blinking)
        assertTrue(restored.walking)
        assertEquals("blue", restored.glowEyesMode)
        assertEquals("9:16", restored.aspectRatio)
        assertEquals(1.85f, restored.lipSyncSensitivity, 0.02f)
        assertEquals(0.74f, restored.fogDensity, 0.02f)
        assertFalse(restored.showSkeletonMesh)
    }

    @Test
    fun lipSyncVisemeAndPcmEnvelopeMapSilenceAndSpeechProperly() {
        assertEquals(
            ModernHorrorPlugin.MouthViseme.CLOSED,
            ModernHorrorPlugin.classifyViseme(0.02f, 0.1f, 0.1f, lipSyncEnabled = true)
        )
        assertEquals(
            ModernHorrorPlugin.MouthViseme.ROUND_O,
            ModernHorrorPlugin.classifyViseme(0.52f, 0.8f, 0.3f, lipSyncEnabled = true)
        )
        assertEquals(
            ModernHorrorPlugin.MouthViseme.WIDE_OPEN,
            ModernHorrorPlugin.classifyViseme(0.78f, 0.2f, 0.8f, lipSyncEnabled = true)
        )
        assertEquals(
            ModernHorrorPlugin.MouthViseme.CLOSED,
            ModernHorrorPlugin.classifyViseme(0.85f, 0.4f, 0.6f, lipSyncEnabled = false)
        )

        val sr = 15000
        // 0.2s silent + 0.2s loud vocal wave -> exact 12 frames (hop = 500) at 30 fps
        val pcm = ShortArray(sr * 4 / 10)
        val split = pcm.size / 2
        for (i in split until pcm.size) {
            val t = (i - split).toDouble() / sr
            pcm[i] = (sin(2.0 * PI * 420.0 * t) * 18000.0).toInt().toShort()
        }
        val env = ModernHorrorPlugin.computeLipSyncEnvelope(pcm, sr, fps = 30, sensitivity = 1.4f)
        assertEquals(12, env.size)
        assertEquals(ModernHorrorPlugin.MouthViseme.CLOSED, env[1].second)
        assertNotEquals(ModernHorrorPlugin.MouthViseme.CLOSED, env.last().second)
        assertTrue(env.last().first > 0.35f)
    }

    @Test
    fun rigKinematicsAndCinematicCameraRespondToSpeechAndScareTrauma() {
        val cfg = ModernHorrorPlugin.ModernHorrorConfig(
            breathing = true,
            trembling = true,
            walking = true,
            handGestures = true,
            autoSpeakerZoom = true,
            cameraPan = true,
            cameraShake = true
        )
        val silentPose = ModernHorrorPlugin.computeRigPose(0.5f, speechAmp = 0.0f, cfg = cfg)
        val talkingPose = ModernHorrorPlugin.computeRigPose(0.5f, speechAmp = 0.9f, cfg = cfg)
        assertNotEquals(silentPose.leftArmAngleDeg, talkingPose.leftArmAngleDeg)
        assertTrue(talkingPose.walkCycleBobPx <= 0f)

        val wideCam = ModernHorrorPlugin.computeCinematicCamera(1.0f, 560f, 420f, speechAmp = 0.0f, trauma = 0.0f, timeSec = 1.0f, cfg = cfg)
        val closeCam = ModernHorrorPlugin.computeCinematicCamera(1.0f, 560f, 420f, speechAmp = 0.85f, trauma = 0.9f, timeSec = 1.0f, cfg = cfg)
        assertTrue(closeCam.zoomScale > wideCam.zoomScale)
        assertTrue(kotlin.math.abs(closeCam.shakeOffsetX) > 0f || kotlin.math.abs(closeCam.shakeOffsetY) > 0f)
        assertEquals(0f, wideCam.shakeOffsetX, 0.001f)
    }
}
