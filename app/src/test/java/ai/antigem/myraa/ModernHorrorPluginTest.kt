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
        assertTrue(html.contains("setHybridAssets"))
        assertTrue(html.contains("renderHybridScene"))
        assertTrue(html.contains("solve2BoneIK"))
        assertTrue(html.contains("renderPuppetLayersSheet"))
        assertTrue(html.contains("sliceHybridCutoutParts"))
        assertTrue(html.contains("EYE BLINK (OPEN / HALF / CLOSED)"))
        assertTrue(html.contains("LIP-SYNC (CLOSED / AH / OH / EE)"))
    }

    @Test
    fun pythonRigAndRenderOptInHookExistCleanly() {
        val modernPy = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/scripts/hk_modern_rig.py").readText()
        assertTrue(modernPy.contains("class RiggedCharAssets"))
        assertTrue(modernPy.contains("def solve_2bone_ik"))
        assertTrue(modernPy.contains("def _draw_leg_sprite"))
        assertTrue(modernPy.contains("half_blink_img"))
        assertTrue(modernPy.contains("def extract_lipsync_timeline"))
        assertTrue(modernPy.contains("def build_flashlight_sprite"))
        assertTrue(modernPy.contains("def build_fog_strip"))
        assertTrue(modernPy.contains("def render_modern_shot"))

        val hybridPy = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/scripts/hk_hybrid_comic.py").readText()
        assertTrue(hybridPy.contains("def is_hybrid_enabled"))
        assertTrue(hybridPy.contains("def slice_cutout_into_puppet_parts"))
        assertTrue(hybridPy.contains("half_blink_patch"))
        assertTrue(hybridPy.contains("def render_hybrid_shot"))

        val renderPy = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/scripts/hk_render.py").readText()
        assertTrue(renderPy.contains("import hk_modern_rig as MR"))
        assertTrue(renderPy.contains("import hk_hybrid_comic as HC"))
        assertTrue(renderPy.contains("import hk_ai_video_pipeline as AI_VID"))
        assertTrue(renderPy.contains("MR.is_modern_enabled(st, sh)"))
        assertTrue(renderPy.contains("HC.is_hybrid_enabled(st, sh)"))
        assertTrue(renderPy.contains("AI_VID.is_ai_video_enabled(st, sh)"))
        // Legacy fallback path preserved verbatim
        assertTrue(renderPy.contains("build_still(st, sh, swap=bool(sh.get(\"swap\")))"))

        val aiVidPy = resolveRepoFile("app/src/main/assets/cinecode_motion_skills/desi-horror-kahani-video/scripts/hk_ai_video_pipeline.py").readText()
        assertTrue(aiVidPy.contains("def is_ai_video_enabled"))
        assertTrue(aiVidPy.contains("def _video_has_real_motion"))
        assertTrue(aiVidPy.contains("def render_ai_video_shot"))
        assertTrue(aiVidPy.contains("def _run_offline_fallback"))
        assertTrue(aiVidPy.contains("ltx-video-distilled"))
        assertTrue(aiVidPy.contains("wav2lip"))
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

    @Test
    fun hybridAiConfigRoundTripAndPromptBuildersWork() {
        val custom = ModernHorrorPlugin.ModernHorrorConfig(
            enabled = true,
            hybridMode = true,
            hybridPresetId = HybridHorrorAiEngine.HorrorComicPreset.POLICE_FLASHLIGHT.id,
            hybridCustomPrompt = "पुरानी हवेली के कमरे से लाल आंखें चमक रही हैं",
            comicScenePath = "/data/user/0/ai.cinecod/files/comic_scene.jpg",
            comicCharCutoutPath = "/data/user/0/ai.cinecod/files/comic_char.png",
            faceMouthX = 0.44f,
            faceMouthY = 0.56f,
            faceEyesY = 0.41f
        )
        val restored = ModernHorrorPlugin.ModernHorrorConfig.fromJsonString(custom.toJsonString())
        assertTrue(restored.hybridMode)
        assertEquals("police_haveli_corridor", restored.hybridPresetId)
        assertEquals("पुरानी हवेली के कमरे से लाल आंखें चमक रही हैं", restored.hybridCustomPrompt)
        assertEquals("/data/user/0/ai.cinecod/files/comic_scene.jpg", restored.comicScenePath)
        assertEquals(0.44f, restored.faceMouthX, 0.01f)
        assertEquals(0.56f, restored.faceMouthY, 0.01f)
        assertEquals(0.41f, restored.faceEyesY, 0.01f)

        val shortsPrompt = HybridHorrorAiEngine.buildComicHorrorPrompt(
            presetId = HybridHorrorAiEngine.HorrorComicPreset.SCARED_MOTHER.id,
            customInput = "",
            aspectRatio = "9:16"
        )
        assertTrue(shortsPrompt.contains("Indian horror comic book graphic novel art style"))
        assertTrue(shortsPrompt.contains("vertical 9:16"))
        assertTrue(shortsPrompt.contains("no subtitles"))
        assertEquals(576 to 1024, HybridHorrorAiEngine.dimensionsForAspect("9:16"))
        assertEquals(1024 to 576, HybridHorrorAiEngine.dimensionsForAspect("16:9"))
    }

    @Test
    fun fullBodyAiVideoAndLipSyncConfigRoundTripAndPromptWork() {
        val cfg = ModernHorrorPlugin.ModernHorrorConfig(
            enabled = true,
            characterKind = ModernHorrorPlugin.CharacterKind.BOY.id,
            hybridMode = true,
            aiMotionVideoEnabled = true,
            aiLipSyncVideoEnabled = false,
            aiVideoMotionPrompt = "trembling hands holding blanket tightly in misty dark room",
            animatedClipPath = "/data/user/0/ai.cinecod/files/ai_i2v_clip.mp4",
            offlineFallbackOnly = true
        )
        val restored = ModernHorrorPlugin.ModernHorrorConfig.fromJsonString(cfg.toJsonString())
        assertTrue(restored.aiMotionVideoEnabled)
        assertFalse(restored.aiLipSyncVideoEnabled)
        assertTrue(restored.offlineFallbackOnly)
        assertEquals("trembling hands holding blanket tightly in misty dark room", restored.aiVideoMotionPrompt)
        assertEquals("/data/user/0/ai.cinecod/files/ai_i2v_clip.mp4", restored.animatedClipPath)

        val defaultPrompt = ModernHorrorPlugin.buildDefaultMotionPrompt("chudail", "")
        assertTrue(defaultPrompt.contains("chudail"))
        assertTrue(defaultPrompt.contains("fog"))
        val customPrompt = ModernHorrorPlugin.buildDefaultMotionPrompt("boy", "custom eerie sway")
        assertEquals("custom eerie sway", customPrompt)
    }
}
