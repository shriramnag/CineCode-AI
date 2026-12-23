package ai.antigem.myraa

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Modern 2D Horror, Animation & Lip-Sync Plugin core state, kinematics & DSP analyzer.
 *
 * 100% free & offline: drives both the HTML5 Canvas + SVG-Mesh real-time 60 FPS preview
 * studio (`assets/modern_horror_plugin/index.html`) and the offline Pillow/NumPy MP4
 * renderer (`hk_modern_rig.py`) without altering any legacy working modules.
 */
object ModernHorrorPlugin {

    private const val PREFS_NAME = "cinecode_modern_horror_plugin"
    private const val KEY_CONFIG_JSON = "config_json"

    enum class CharacterKind(val id: String, val labelHi: String) {
        MUMMY("mummy", "माँ (Mummy)"),
        BOY("boy", "लड़का (Raju)"),
        GIRL("girl", "लड़की (Chutki)"),
        PAPA("papa", "पिता (Papa)"),
        DADI("dadi", "दादी (Dadi)"),
        CHUDAIL("chudail", "चुड़ैल (Chudail)"),
        BRAHMARAKSHAS("brahmarakshas", "ब्रह्मराक्षस"),
        GHOST_CHILD("ghost_child", "प्रेत बालक");

        companion object {
            fun fromId(id: String): CharacterKind =
                entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: MUMMY
        }
    }

    enum class GlowEyeMode(val id: String, val labelHi: String) {
        OFF("off", "सामान्य"),
        RED("red", "लाल चमक"),
        BLUE("blue", "नीली चमक");

        companion object {
            fun fromId(id: String): GlowEyeMode =
                entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: RED
        }
    }

    enum class MouthViseme(val id: String, val labelHi: String) {
        CLOSED("closed", "बंद"),
        SLIGHTLY_OPEN("slightly_open", "हल्का खुला"),
        WIDE_OPEN("wide_open", "पूरा खुला"),
        ROUND_O("round_o", "गोल (O)")
    }

    data class ModernHorrorConfig(
        val enabled: Boolean = true,
        val characterKind: String = CharacterKind.MUMMY.id,
        val celShading: Boolean = true,
        val breathing: Boolean = true,
        val blinking: Boolean = true,
        val trembling: Boolean = true,
        val walking: Boolean = false,
        val handGestures: Boolean = true,
        val lipSyncEnabled: Boolean = true,
        val lipSyncSensitivity: Float = 1.35f,
        val flashlightEnabled: Boolean = true,
        val flashlightIntensity: Float = 0.78f,
        val rimLighting: Boolean = true,
        val castShadows: Boolean = true,
        val glowEyesMode: String = GlowEyeMode.RED.id,
        val fogDensity: Float = 0.62f,
        val autoSpeakerZoom: Boolean = true,
        val cameraPan: Boolean = true,
        val cameraShake: Boolean = true,
        val showSkeletonMesh: Boolean = true,
        val aspectRatio: String = "16:9",
        // Option 1 Hybrid AI Graphic-Novel Pipeline
        val hybridMode: Boolean = false,
        val hybridPresetId: String = "scared_mother_haveli",
        val hybridCustomPrompt: String = "",
        val comicScenePath: String = "",
        val comicCharCutoutPath: String = "",
        val faceMouthX: Float = 0.50f,
        val faceMouthY: Float = 0.60f,
        val faceEyesY: Float = 0.44f,
        val faceEyeSpan: Float = 0.14f,
        // Full-Body AI Image-to-Video + Wav2Lip + Offline Fallback
        val aiMotionVideoEnabled: Boolean = true,
        val aiLipSyncVideoEnabled: Boolean = true,
        val aiVideoMotionPrompt: String = "",
        val animatedClipPath: String = "",
        val offlineFallbackOnly: Boolean = false
    ) {
        /** Serialize cleanly without relying on Android `org.json` stubs in JVM unit tests. */
        fun toJsonString(): String {
            fun f(v: Float): String = String.format(Locale.US, "%.3f", v)
            fun s(v: String): String = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
            return buildString {
                append('{')
                append("\"enabled\":").append(enabled).append(',')
                append("\"characterKind\":").append(s(characterKind)).append(',')
                append("\"celShading\":").append(celShading).append(',')
                append("\"breathing\":").append(breathing).append(',')
                append("\"blinking\":").append(blinking).append(',')
                append("\"trembling\":").append(trembling).append(',')
                append("\"walking\":").append(walking).append(',')
                append("\"handGestures\":").append(handGestures).append(',')
                append("\"lipSyncEnabled\":").append(lipSyncEnabled).append(',')
                append("\"lipSyncSensitivity\":").append(f(lipSyncSensitivity)).append(',')
                append("\"flashlightEnabled\":").append(flashlightEnabled).append(',')
                append("\"flashlightIntensity\":").append(f(flashlightIntensity)).append(',')
                append("\"rimLighting\":").append(rimLighting).append(',')
                append("\"castShadows\":").append(castShadows).append(',')
                append("\"glowEyesMode\":").append(s(glowEyesMode)).append(',')
                append("\"fogDensity\":").append(f(fogDensity)).append(',')
                append("\"autoSpeakerZoom\":").append(autoSpeakerZoom).append(',')
                append("\"cameraPan\":").append(cameraPan).append(',')
                append("\"cameraShake\":").append(cameraShake).append(',')
                append("\"showSkeletonMesh\":").append(showSkeletonMesh).append(',')
                append("\"aspectRatio\":").append(s(aspectRatio)).append(',')
                append("\"hybridMode\":").append(hybridMode).append(',')
                append("\"hybridPresetId\":").append(s(hybridPresetId)).append(',')
                append("\"hybridCustomPrompt\":").append(s(hybridCustomPrompt)).append(',')
                append("\"comicScenePath\":").append(s(comicScenePath)).append(',')
                append("\"comicCharCutoutPath\":").append(s(comicCharCutoutPath)).append(',')
                append("\"faceMouthX\":").append(f(faceMouthX)).append(',')
                append("\"faceMouthY\":").append(f(faceMouthY)).append(',')
                append("\"faceEyesY\":").append(f(faceEyesY)).append(',')
                append("\"faceEyeSpan\":").append(f(faceEyeSpan)).append(',')
                append("\"aiMotionVideoEnabled\":").append(aiMotionVideoEnabled).append(',')
                append("\"aiLipSyncVideoEnabled\":").append(aiLipSyncVideoEnabled).append(',')
                append("\"aiVideoMotionPrompt\":").append(s(aiVideoMotionPrompt)).append(',')
                append("\"animatedClipPath\":").append(s(animatedClipPath)).append(',')
                append("\"offlineFallbackOnly\":").append(offlineFallbackOnly)
                append('}')
            }
        }

        companion object {
            private fun extractBool(json: String, key: String, fallback: Boolean): Boolean {
                val m = Regex("\"$key\"\\s*:\\s*(true|false)").find(json) ?: return fallback
                return m.groupValues[1] == "true"
            }

            private fun extractFloat(json: String, key: String, fallback: Float, lo: Float, hi: Float): Float {
                val m = Regex("\"$key\"\\s*:\\s*([-+]?[0-9]*\\.?[0-9]+)").find(json) ?: return fallback
                return (m.groupValues[1].toFloatOrNull() ?: fallback).coerceIn(lo, hi)
            }

            private fun extractString(json: String, key: String, fallback: String, allowEmpty: Boolean = false): String {
                val m = Regex("\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"").find(json) ?: return fallback
                val unescaped = m.groupValues[1]
                    .replace("\\n", "\n")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                return if (allowEmpty) unescaped else unescaped.ifBlank { fallback }
            }

            fun fromJsonString(json: String?): ModernHorrorConfig {
                if (json.isNullOrBlank()) return ModernHorrorConfig()
                val def = ModernHorrorConfig()
                return ModernHorrorConfig(
                    enabled = extractBool(json, "enabled", def.enabled),
                    characterKind = CharacterKind.fromId(extractString(json, "characterKind", def.characterKind)).id,
                    celShading = extractBool(json, "celShading", def.celShading),
                    breathing = extractBool(json, "breathing", def.breathing),
                    blinking = extractBool(json, "blinking", def.blinking),
                    trembling = extractBool(json, "trembling", def.trembling),
                    walking = extractBool(json, "walking", def.walking),
                    handGestures = extractBool(json, "handGestures", def.handGestures),
                    lipSyncEnabled = extractBool(json, "lipSyncEnabled", def.lipSyncEnabled),
                    lipSyncSensitivity = extractFloat(json, "lipSyncSensitivity", def.lipSyncSensitivity, 0.5f, 3.0f),
                    flashlightEnabled = extractBool(json, "flashlightEnabled", def.flashlightEnabled),
                    flashlightIntensity = extractFloat(json, "flashlightIntensity", def.flashlightIntensity, 0.0f, 1.5f),
                    rimLighting = extractBool(json, "rimLighting", def.rimLighting),
                    castShadows = extractBool(json, "castShadows", def.castShadows),
                    glowEyesMode = GlowEyeMode.fromId(extractString(json, "glowEyesMode", def.glowEyesMode)).id,
                    fogDensity = extractFloat(json, "fogDensity", def.fogDensity, 0.0f, 1.2f),
                    autoSpeakerZoom = extractBool(json, "autoSpeakerZoom", def.autoSpeakerZoom),
                    cameraPan = extractBool(json, "cameraPan", def.cameraPan),
                    cameraShake = extractBool(json, "cameraShake", def.cameraShake),
                    showSkeletonMesh = extractBool(json, "showSkeletonMesh", def.showSkeletonMesh),
                    aspectRatio = extractString(json, "aspectRatio", def.aspectRatio).let {
                        if (it == "9:16") "9:16" else "16:9"
                    },
                    hybridMode = extractBool(json, "hybridMode", def.hybridMode),
                    hybridPresetId = extractString(json, "hybridPresetId", def.hybridPresetId),
                    hybridCustomPrompt = extractString(json, "hybridCustomPrompt", def.hybridCustomPrompt, allowEmpty = true),
                    comicScenePath = extractString(json, "comicScenePath", def.comicScenePath, allowEmpty = true),
                    comicCharCutoutPath = extractString(json, "comicCharCutoutPath", def.comicCharCutoutPath, allowEmpty = true),
                    faceMouthX = extractFloat(json, "faceMouthX", def.faceMouthX, 0.15f, 0.85f),
                    faceMouthY = extractFloat(json, "faceMouthY", def.faceMouthY, 0.20f, 0.88f),
                    faceEyesY = extractFloat(json, "faceEyesY", def.faceEyesY, 0.12f, 0.72f),
                    faceEyeSpan = extractFloat(json, "faceEyeSpan", def.faceEyeSpan, 0.05f, 0.35f),
                    aiMotionVideoEnabled = extractBool(json, "aiMotionVideoEnabled", def.aiMotionVideoEnabled),
                    aiLipSyncVideoEnabled = extractBool(json, "aiLipSyncVideoEnabled", def.aiLipSyncVideoEnabled),
                    aiVideoMotionPrompt = extractString(json, "aiVideoMotionPrompt", def.aiVideoMotionPrompt, allowEmpty = true),
                    animatedClipPath = extractString(json, "animatedClipPath", def.animatedClipPath, allowEmpty = true),
                    offlineFallbackOnly = extractBool(json, "offlineFallbackOnly", def.offlineFallbackOnly)
                )
            }
        }
    }

    data class RigPoseState(
        val breathOffsetPx: Float,
        val headTiltDeg: Float,
        val trembleOffsetPx: Float,
        val leftArmAngleDeg: Float,
        val rightArmAngleDeg: Float,
        val walkCycleBobPx: Float
    )

    data class CameraFrameTransform(
        val zoomScale: Float,
        val centerX: Float,
        val centerY: Float,
        val shakeOffsetX: Float,
        val shakeOffsetY: Float
    )

    private val _configFlow = MutableStateFlow(ModernHorrorConfig())
    private var loadedFromPrefs = false

    fun getConfig(context: Context): ModernHorrorConfig {
        if (!loadedFromPrefs) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_CONFIG_JSON, null)
            _configFlow.value = ModernHorrorConfig.fromJsonString(raw)
            loadedFromPrefs = true
        }
        return _configFlow.value
    }

    fun observeConfig(context: Context): StateFlow<ModernHorrorConfig> {
        getConfig(context)
        return _configFlow.asStateFlow()
    }

    fun saveConfig(context: Context, config: ModernHorrorConfig) {
        _configFlow.value = config
        loadedFromPrefs = true
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG_JSON, config.toJsonString())
            .apply()
    }

    fun setPluginEnabled(context: Context, enabled: Boolean): ModernHorrorConfig {
        val updated = getConfig(context).copy(enabled = enabled)
        saveConfig(context, updated)
        return updated
    }

    /** Inject modern 2D rig/lip-sync/VFX/camera config directly into story.json without touching legacy fields. */
    fun applyToStoryJson(storyObj: JSONObject, config: ModernHorrorConfig) {
        val pluginObj = JSONObject(config.toJsonString())
        storyObj.put("modern_2d_plugin", pluginObj)
    }

    /** Build concise English motion prompt for free Hugging Face LTX-Video I2V Spaces. */
    fun buildDefaultMotionPrompt(kindId: String, customPrompt: String = ""): String {
        val trimmed = customPrompt.trim()
        if (trimmed.isNotEmpty()) return trimmed
        val kind = CharacterKind.fromId(kindId)
        return "2D graphic-novel horror animation of ${kind.id}, trembling shoulders and neck, blinking fearful eyes, " +
            "natural shivering hand gestures and finger movement, fluttering clothes and hair, drifting eerie cold fog, flickering moonlight"
    }

    /**
     * Zero-lag phoneme viseme classifier shared across Canvas preview & Android audio waveform analysis.
     */
    fun classifyViseme(
        smoothedAmplitude: Float,
        lowBandEnergy: Float,
        midHighBandEnergy: Float,
        lipSyncEnabled: Boolean = true
    ): MouthViseme {
        if (!lipSyncEnabled) return MouthViseme.CLOSED
        val amp = smoothedAmplitude.coerceIn(0f, 1f)
        if (amp < 0.08f) return MouthViseme.CLOSED
        if (amp < 0.27f) return MouthViseme.SLIGHTLY_OPEN
        if (lowBandEnergy > midHighBandEnergy * 0.92f && amp < 0.68f) return MouthViseme.ROUND_O
        return if (amp >= 0.42f) MouthViseme.WIDE_OPEN else MouthViseme.SLIGHTLY_OPEN
    }

    /**
     * Fast frame-by-frame PCM RMS + spectral slope lip-sync envelope generator for Android WAV streams.
     */
    fun computeLipSyncEnvelope(
        pcmSamples: ShortArray,
        sampleRate: Int,
        fps: Int = 30,
        sensitivity: Float = 1.35f,
        lipSyncEnabled: Boolean = true
    ): List<Pair<Float, MouthViseme>> {
        if (pcmSamples.isEmpty() || sampleRate <= 0 || fps <= 0) return emptyList()
        val hop = max(1, sampleRate / fps)
        val out = ArrayList<Pair<Float, MouthViseme>>((pcmSamples.size + hop - 1) / hop)
        var smoothAmp = 0f

        var i = 0
        while (i < pcmSamples.size) {
            val end = min(pcmSamples.size, i + hop)
            var sumSq = 0.0
            var zeroCrossings = 0
            var prevSign = pcmSamples[i] >= 0
            var lowEnergyAccum = 0.0
            var prevFiltered = 0.0
            val count = max(1, end - i)

            for (j in i until end) {
                val norm = pcmSamples[j] / 32768.0
                sumSq += norm * norm
                val sign = pcmSamples[j] >= 0
                if (sign != prevSign) {
                    zeroCrossings++
                    prevSign = sign
                }
                // Simple 1-pole low-pass envelope (~650Hz vowel core vs higher formants)
                prevFiltered = prevFiltered * 0.85 + norm * 0.15
                lowEnergyAccum += prevFiltered * prevFiltered
            }

            val rms = sqrt(sumSq / count).toFloat()
            val rawAmp = (rms * 3.1f * sensitivity).coerceIn(0f, 1f)
            smoothAmp = smoothAmp * 0.42f + rawAmp * 0.58f

            val zcrRatio = zeroCrossings.toFloat() / count.toFloat()
            val lowRatio = sqrt(lowEnergyAccum / count).toFloat() / max(1e-4f, rms)
            val viseme = classifyViseme(
                smoothedAmplitude = smoothAmp,
                lowBandEnergy = lowRatio,
                midHighBandEnergy = 0.45f + zcrRatio * 1.8f,
                lipSyncEnabled = lipSyncEnabled
            )
            out.add(smoothAmp to viseme)
            i = end
        }
        return out
    }

    /** Compute layered 2D bone rig offsets & arm gesture angles for any timestamp `timeSec`. */
    fun computeRigPose(
        timeSec: Float,
        speechAmp: Float,
        cfg: ModernHorrorConfig
    ): RigPoseState {
        val t = timeSec.toDouble()
        val breathOffset = if (cfg.breathing) (sin(t * 2.3) * -4.0).toFloat() else 0f
        val walkBob = if (cfg.walking) (abs(sin(t * 5.2)) * -7.0).toFloat() else 0f
        val trembleOffset = if (cfg.trembling) ((sin(t * 42.0) * 2.2 + cos(t * 27.0) * 1.4)).toFloat() else 0f
        val headTilt = (if (cfg.breathing) sin(t * 2.2) * 1.4 else 0.0) + (speechAmp * 2.5 * sin(t * 5.5))
        val walkSwing = if (cfg.walking) (sin(t * 5.2) * 12.0).toFloat() else 0f
        val talkGain = if (cfg.handGestures) speechAmp.coerceIn(0f, 1f) * 22f else 0f
        val leftArm = 10f + walkSwing - talkGain * (0.65f + 0.35f * sin(t * 6.5).toFloat())
        val rightArm = -10f - walkSwing + talkGain * (0.65f + 0.35f * cos(t * 5.9).toFloat())
        return RigPoseState(
            breathOffsetPx = breathOffset,
            headTiltDeg = headTilt.toFloat(),
            trembleOffsetPx = trembleOffset,
            leftArmAngleDeg = leftArm,
            rightArmAngleDeg = rightArm,
            walkCycleBobPx = walkBob
        )
    }

    /** Compute cinematic auto-speaker close-up zoom, smooth pan, and trauma camera shake. */
    fun computeCinematicCamera(
        baseZoom: Float,
        focusX: Float,
        focusY: Float,
        speechAmp: Float,
        trauma: Float,
        timeSec: Float,
        cfg: ModernHorrorConfig
    ): CameraFrameTransform {
        val clampedAmp = speechAmp.coerceIn(0f, 1f)
        val zoomBoost = if (cfg.autoSpeakerZoom && clampedAmp > 0.14f) 0.18f else 0f
        val finalZoom = baseZoom + zoomBoost
        val panX = if (cfg.cameraPan) (sin(timeSec.toDouble() * 0.65) * 18.0).toFloat() else 0f
        val cx = 960f + (focusX - 960f) * (zoomBoost * 1.8f) + panX
        val cy = 540f + (focusY - 540f) * (zoomBoost * 1.8f)
        val shakeMag = if (cfg.cameraShake) (trauma.coerceIn(0f, 1f).let { it * it } * 18f) else 0f
        val sx = (sin(timeSec.toDouble() * 47.0) * shakeMag).toFloat()
        val sy = (cos(timeSec.toDouble() * 39.0) * shakeMag).toFloat()
        return CameraFrameTransform(
            zoomScale = finalZoom,
            centerX = cx,
            centerY = cy,
            shakeOffsetX = sx,
            shakeOffsetY = sy
        )
    }
}
