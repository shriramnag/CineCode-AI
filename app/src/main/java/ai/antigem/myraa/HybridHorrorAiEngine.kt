package ai.antigem.myraa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Option 1 Hybrid AI Engine for CineCode-AI:
 * Uses 100% free open-source cloud image generators (official Black Forest Labs FLUX.1-schnell
 * Hugging Face Space + official HF Inference Router with optional user token + Pollinations FLUX
 * zero-key backup) paired with on-device ML Kit Subject Segmentation cutout & local 4GB-RAM
 * lip-sync/blink/bone animation.
 */
object HybridHorrorAiEngine {

    private const val PREFS_NAME = "cinecode_hybrid_horror_secure"
    private const val PREF_HF_TOKEN_ENC = "hf_token_v1_enc"
    private const val KEY_ALIAS = "cinecode_hybrid_horror_aes_v1"

    private const val FLUX_SPACE_CALL_URL =
        "https://black-forest-labs-flux-1-schnell.hf.space/gradio_api/call/infer"
    private const val HF_ROUTER_FLUX_URL =
        "https://router.huggingface.co/hf-inference/models/black-forest-labs/FLUX.1-schnell"
    private const val HF_ROUTER_SDXL_URL =
        "https://router.huggingface.co/hf-inference/models/stabilityai/stable-diffusion-xl-base-1.0"
    private const val LIVE_PORTRAIT_BASE =
        "https://klingteam-liveportrait.hf.space"
    private const val LTX_DISTILLED_BASE =
        "https://lightricks-ltx-video-distilled.hf.space"
    private const val LTX_BACKUP_BASE =
        "https://deeprat-ltx-video-zerogpu-optimized.hf.space"
    private const val WAV2LIP_VIDEO_BASE =
        "https://fffiloni-latentsync.hf.space"
    private const val WAV2LIP_IMAGE_BASE =
        "https://pragnakalp-wav2lip-zerogpu.hf.space"
    private const val DEFAULT_VIDEO_NEG_PROMPT =
        "worst quality, blurry, jittery, distorted face, extra limbs, watermark, subtitles, text overlay"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(95, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    enum class HorrorComicPreset(
        val id: String,
        val labelHi: String,
        val promptEn: String,
        val defaultMouthX: Float = 0.50f,
        val defaultMouthY: Float = 0.60f,
        val defaultEyesY: Float = 0.44f,
        val preferCutout: Boolean = true
    ) {
        SCARED_MOTHER(
            id = "scared_mother_haveli",
            labelHi = "डरी हुई माँ",
            promptEn = "front portrait facing camera of a terrified Indian mother wearing maroon cotton saree and small red bindi, sweat glistening on face, dark eerie old Indian haveli hallway softly blurred behind, moonlight",
            defaultMouthX = 0.50f,
            defaultMouthY = 0.58f,
            defaultEyesY = 0.43f,
            preferCutout = true
        ),
        SCARED_BOY(
            id = "scared_boy_3am",
            labelHi = "डरा लड़का 3AM",
            promptEn = "front portrait facing camera of a frightened young Indian boy holding a glowing smartphone near his ear at 3am in dark room, light stubble and sweat drops, shadowy ghost pale woman peeking behind in mist",
            defaultMouthX = 0.48f,
            defaultMouthY = 0.62f,
            defaultEyesY = 0.46f,
            preferCutout = true
        ),
        POLICE_FLASHLIGHT(
            id = "police_haveli_corridor",
            labelHi = "पुलिस टॉर्च हवेली",
            promptEn = "dramatic scene of a brave moustache Indian policeman in khaki uniform holding a bright flashlight standing with scared Indian mother, grandfather and young boy in dark abandoned haveli corridor facing a locked iron barred wooden door with glowing red monster eyes behind bars",
            defaultMouthX = 0.44f,
            defaultMouthY = 0.52f,
            defaultEyesY = 0.41f,
            preferCutout = false
        ),
        CHUDAIL_WITCH(
            id = "chudail_witch_grin",
            labelHi = "डरावनी चुड़ैल",
            promptEn = "front portrait facing camera of a creepy pale spectral Indian Chudail witch in tattered dark red saree with glowing dark hollow eye sockets, red sindoor hairline and bindi, sinister faint smile, cold night fog behind",
            defaultMouthX = 0.50f,
            defaultMouthY = 0.59f,
            defaultEyesY = 0.42f,
            preferCutout = true
        ),
        DADAJI_ELDER(
            id = "dadaji_scared_portrait",
            labelHi = "बूढ़े दादाजी",
            promptEn = "front portrait facing camera of an alarmed elderly Indian grandfather with white beard, round spectacles, cream kurta and brown shawl, tense scared expression inside dark creepy haveli",
            defaultMouthX = 0.50f,
            defaultMouthY = 0.60f,
            defaultEyesY = 0.43f,
            preferCutout = true
        ),
        HAUNTED_BG(
            id = "haunted_haveli_backdrop",
            labelHi = "भूतिया हवेली सीन",
            promptEn = "empty haunted abandoned Indian haveli stone corridor at midnight, no people, cobwebs on arches, locked weathered wooden gate with iron bars and glowing red demon eyes inside shadows, cracked brick walls, cool moonlight mist",
            defaultMouthX = 0.50f,
            defaultMouthY = 0.58f,
            defaultEyesY = 0.43f,
            preferCutout = false
        );

        companion object {
            fun fromId(id: String): HorrorComicPreset =
                entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) } ?: SCARED_MOTHER
        }
    }

    data class HybridGenerationResult(
        val ok: Boolean,
        val sceneImagePath: String? = null,
        val cutoutCharPath: String? = null,
        val providerUsed: String = "",
        val livePortraitMouthPath: String? = null,
        val error: String? = null
    )

    data class AnimatedVideoResult(
        val ok: Boolean,
        val videoPath: String? = null,
        val providerUsed: String = "",
        val usedOfflineFallback: Boolean = false,
        val error: String? = null
    )

    /**
     * Builds an Indian Graphic-Novel Horror prompt tailored to open-source FLUX.1 / SDXL models.
     */
    fun buildComicHorrorPrompt(
        presetId: String,
        customInput: String = "",
        aspectRatio: String = "16:9"
    ): String {
        val preset = HorrorComicPreset.fromId(presetId)
        val trimmedCustom = customInput.trim()
        val subject = if (trimmedCustom.isNotBlank()) trimmedCustom else preset.promptEn
        val framing = if (aspectRatio.trim() == "9:16") {
            "vertical 9:16 cinematic composition, upper body framing"
        } else {
            "cinematic widescreen 16:9 composition"
        }
        return "Indian horror comic book graphic novel art style, clean crisp black ink linework, rich cel shading, moody midnight blue-teal shadows and warm flashlight rim contrast, $framing, $subject, atmospheric mist, high detail, no watermark, no text bubbles, no subtitles"
    }

    /** Compute Free Hugging Face / FLUX compatible dimensions divisible by 16 cleanly. */
    fun dimensionsForAspect(aspectRatio: String): Pair<Int, Int> =
        if (aspectRatio.trim() == "9:16") 576 to 1024 else 1024 to 576

    /**
     * Generate comic-novel horror artwork via free open-source cloud fallback chain +
     * optional on-device ML Kit character cutout.
     */
    suspend fun generateHybridComicScene(
        context: Context,
        presetId: String,
        customPrompt: String,
        aspectRatio: String,
        extractCutout: Boolean = true,
        workDir: File? = null
    ): HybridGenerationResult = withContext(Dispatchers.IO) {
        val outDir = (workDir ?: File(context.filesDir, "modern_horror_hybrid")).apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val sceneFile = File(outDir, "comic_scene_$stamp.jpg")
        val cutoutFile = File(outDir, "comic_char_cutout_$stamp.png")

        val preset = HorrorComicPreset.fromId(presetId)
        val prompt = buildComicHorrorPrompt(preset.id, customPrompt, aspectRatio)
        val (w, h) = dimensionsForAspect(aspectRatio)
        val token = loadHfToken(context)
        val seed = Random.nextInt(1, 999_999_999)

        var provider = ""
        var generatedBytes: ByteArray? = null
        val errors = mutableListOf<String>()

        // 1. Primary: Official Black Forest Labs FLUX.1-schnell Hugging Face Space
        val fluxRes = runCatching { callFluxSchnellSpace(prompt, w, h, seed, token) }
        fluxRes.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
            generatedBytes = it
            provider = "FLUX.1-schnell (HF Official Space)"
        } ?: fluxRes.exceptionOrNull()?.let { errors += "FLUX Space: ${it.message}" }

        // 2. Secondary (if user provided free Hugging Face token): Official HF Inference Router
        if (generatedBytes == null && !token.isNullOrBlank()) {
            for ((label, modelUrl) in listOf(
                "FLUX.1-schnell (HF Router)" to HF_ROUTER_FLUX_URL,
                "SDXL 1.0 (HF Router)" to HF_ROUTER_SDXL_URL
            )) {
                val r = runCatching { callHfInferenceRouter(modelUrl, prompt, token) }
                r.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
                    generatedBytes = it
                    provider = label
                } ?: r.exceptionOrNull()?.let { errors += "$label: ${it.message}" }
                if (generatedBytes != null) break
            }
        }

        // 3. Tertiary: Zero-Key Free Pollinations FLUX Fallback
        if (generatedBytes == null) {
            val pollRes = runCatching { callPollinationsFlux(prompt, w, h, seed) }
            pollRes.getOrNull()?.takeIf { it.isNotEmpty() }?.let {
                generatedBytes = it
                provider = "FLUX Open Backup"
            } ?: pollRes.exceptionOrNull()?.let { errors += "Backup: ${it.message}" }
        }

        val bytes = generatedBytes
            ?: return@withContext HybridGenerationResult(
                ok = false,
                error = "इमेज जेनरेट नहीं हो सकी (इंटरनेट या फ्री कोटा जांचें): ${errors.joinToString(" | ").take(180)}"
            )

        // Normalize decoded image to clean RGB JPEG on disk (compatible with both WebView & Pillow!)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: return@withContext HybridGenerationResult(ok = false, error = "प्राप्त चित्र डिकोड नहीं हो सका।")

        try {
            FileOutputStream(sceneFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
        } finally {
            bmp.recycle()
        }

        // Optional on-device ML Kit Subject Segmentation cutout for layered character rigging
        val finalCutoutPath = if (extractCutout && preset.preferCutout) {
            extractCharacterCutoutPng(context, sceneFile, cutoutFile)?.absolutePath
        } else null

        // Optional LivePortrait wide-mouth keyframe when HF token is provided
        val lpMouthPath = if (!token.isNullOrBlank() && preset.preferCutout) {
            val lpFile = File(outDir, "comic_lp_mouth_$stamp.png")
            requestLivePortraitKeyframe(sceneFile, targetLipOpen = 0.62f, targetEyesOpen = 0.25f, outFile = lpFile, hfToken = token)
                ?.absolutePath
        } else null

        HybridGenerationResult(
            ok = true,
            sceneImagePath = sceneFile.absolutePath,
            cutoutCharPath = finalCutoutPath,
            providerUsed = provider,
            livePortraitMouthPath = lpMouthPath
        )
    }

    private fun callFluxSchnellSpace(
        prompt: String,
        width: Int,
        height: Int,
        seed: Int,
        hfToken: String?
    ): ByteArray {
        val bodyJson = JSONObject().apply {
            put("data", JSONArray().apply {
                put(prompt)
                put(seed)
                put(true)
                put(width)
                put(height)
                put(4)
            })
        }.toString()

        val reqBuilder = Request.Builder()
            .url(FLUX_SPACE_CALL_URL)
            .header("User-Agent", "CineCode-AI/2.0")
            .post(bodyJson.toRequestBody(JSON_MEDIA))
        if (!hfToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $hfToken")
        }

        val eventId = httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${raw.take(120)}")
            JSONObject(raw).getString("event_id")
        }

        val streamReq = Request.Builder()
            .url("$FLUX_SPACE_CALL_URL/$eventId")
            .header("User-Agent", "CineCode-AI/2.0")
            .apply { if (!hfToken.isNullOrBlank()) header("Authorization", "Bearer $hfToken") }
            .get()
            .build()

        val sseText = httpClient.newCall(streamReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("SSE HTTP ${resp.code}")
            raw
        }

        var imageUrl: String? = null
        var isError = false
        for (line in sseText.lines()) {
            val trimmed = line.trim()
            if (trimmed == "event: error") isError = true
            if (trimmed.startsWith("data:")) {
                val payload = trimmed.removePrefix("data:").trim()
                if (payload.isBlank() || payload == "null") continue
                val arr = runCatching { JSONArray(payload) }.getOrNull() ?: continue
                val first = arr.optJSONObject(0) ?: continue
                imageUrl = first.optString("url").takeIf { it.startsWith("http") }
                    ?: first.optString("path").takeIf { it.isNotBlank() }?.let {
                        "https://black-forest-labs-flux-1-schnell.hf.space/gradio_api/file=$it"
                    }
            }
        }
        if (isError || imageUrl.isNullOrBlank()) {
            throw IllegalStateException("Space queue returned empty/error")
        }

        val dlReq = Request.Builder()
            .url(imageUrl)
            .header("User-Agent", "CineCode-AI/2.0")
            .apply { if (!hfToken.isNullOrBlank()) header("Authorization", "Bearer $hfToken") }
            .get()
            .build()
        return httpClient.newCall(dlReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Download HTTP ${resp.code}")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun callHfInferenceRouter(
        modelUrl: String,
        prompt: String,
        hfToken: String
    ): ByteArray {
        val body = JSONObject().put("inputs", prompt).toString()
        val req = Request.Builder()
            .url(modelUrl)
            .header("Authorization", "Bearer $hfToken")
            .header("User-Agent", "CineCode-AI/2.0")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val msg = resp.body?.string()?.take(120).orEmpty()
                throw IllegalStateException("HTTP ${resp.code}: $msg")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun callPollinationsFlux(
        prompt: String,
        width: Int,
        height: Int,
        seed: Int
    ): ByteArray {
        val enc = URLEncoder.encode(prompt, StandardCharsets.UTF_8.name())
        val url = "https://image.pollinations.ai/prompt/$enc?model=flux&width=$width&height=$height&nologo=true&seed=$seed"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "CineCode-AI/2.0")
            .get()
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    /**
     * Optional official KlingTeam/LivePortrait Space retargeting for eye-blink & mouth opening
     * keyframes when user provides a free Hugging Face token (`hf_...`).
     */
    fun requestLivePortraitKeyframe(
        sourceFile: File,
        targetLipOpen: Float,
        targetEyesOpen: Float,
        outFile: File,
        hfToken: String
    ): File? = try {
        val uploadReq = Request.Builder()
            .url("$LIVE_PORTRAIT_BASE/upload")
            .header("Authorization", "Bearer $hfToken")
            .header("User-Agent", "CineCode-AI/2.0")
            .post(
                MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart(
                        "files",
                        sourceFile.name,
                        sourceFile.asRequestBody("image/jpeg".toMediaType())
                    )
                    .build()
            )
            .build()

        val remotePath = httpClient.newCall(uploadReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            JSONArray(resp.body?.string().orEmpty()).optString(0)
        }.takeIf { it.isNotBlank() } ?: return null

        val fd = JSONObject()
            .put("path", remotePath)
            .put("url", "$LIVE_PORTRAIT_BASE/file=$remotePath")
            .put("orig_name", sourceFile.name)
            .put("meta", JSONObject().put("_type", "gradio.FileData"))

        val callBody = JSONObject().put(
            "data",
            JSONArray().apply {
                put(targetEyesOpen.toDouble())
                put(targetLipOpen.toDouble())
                put(fd)
                put(false)
            }
        ).toString()

        val callReq = Request.Builder()
            .url("$LIVE_PORTRAIT_BASE/call/gpu_wrapped_execute_image")
            .header("Authorization", "Bearer $hfToken")
            .header("User-Agent", "CineCode-AI/2.0")
            .post(callBody.toRequestBody(JSON_MEDIA))
            .build()

        val eventId = httpClient.newCall(callReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            JSONObject(resp.body?.string().orEmpty()).optString("event_id")
        }.takeIf { it.isNotBlank() } ?: return null

        val sseReq = Request.Builder()
            .url("$LIVE_PORTRAIT_BASE/call/gpu_wrapped_execute_image/$eventId")
            .header("Authorization", "Bearer $hfToken")
            .header("User-Agent", "CineCode-AI/2.0")
            .get()
            .build()

        val sseRaw = httpClient.newCall(sseReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }

        var outUrl: String? = null
        for (line in sseRaw.lines()) {
            val t = line.trim()
            if (t.startsWith("data:")) {
                val payload = t.removePrefix("data:").trim()
                if (payload.isBlank() || payload == "null") continue
                val arr = runCatching { JSONArray(payload) }.getOrNull() ?: continue
                val imgObj = arr.optJSONObject(1) ?: arr.optJSONObject(0) ?: continue
                outUrl = imgObj.optString("url").takeIf { it.startsWith("http") }
                    ?: imgObj.optString("path").takeIf { it.isNotBlank() }?.let { "$LIVE_PORTRAIT_BASE/file=$it" }
            }
        }
        if (outUrl.isNullOrBlank()) return null

        val dlReq = Request.Builder()
            .url(outUrl)
            .header("Authorization", "Bearer $hfToken")
            .get()
            .build()
        val imgBytes = httpClient.newCall(dlReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.bytes()
        } ?: return null

        outFile.writeBytes(imgBytes)
        outFile
    } catch (_: Throwable) {
        null
    }

    /**
     * Full-body Image-to-Video animation via 100% free Hugging Face LTX-Video Spaces
     * with automatic multi-provider rotation and zero-crash offline fallback reporting.
     */
    suspend fun animateImageToVideo(
        context: Context,
        imagePath: String,
        motionPrompt: String,
        aspectRatio: String = "16:9",
        durationSec: Int = 3,
        workDir: File? = null
    ): AnimatedVideoResult = withContext(Dispatchers.IO) {
        val srcFile = File(imagePath)
        if (!srcFile.exists()) {
            return@withContext AnimatedVideoResult(
                ok = false,
                usedOfflineFallback = true,
                error = "स्रोत चित्र नहीं मिला; ऑफ़लाइन मोशन इंजन चालू रहेगा।"
            )
        }
        val outDir = (workDir ?: File(context.filesDir, "modern_horror_hybrid")).apply { mkdirs() }
        val token = loadHfToken(context)
        val (wUi, hUi) = if (aspectRatio.trim() == "9:16") 512 to 704 else 704 to 512
        val uploadJpg = File(outDir, "i2v_src_${System.currentTimeMillis()}.jpg")
        val promptClean = motionPrompt.ifBlank {
            ModernHorrorPlugin.buildDefaultMotionPrompt("mummy")
        }
        val errors = mutableListOf<String>()

        try {
            prepareScaledJpeg(srcFile, uploadJpg, max(wUi, hUi))
            val providers = listOf(
                Triple("LTX-Video HF", LTX_DISTILLED_BASE, false),
                Triple("LTX-ZeroGPU Backup", LTX_BACKUP_BASE, true)
            )
            for ((label, base, hasSlowMoFlag) in providers) {
                val res = runCatching {
                    val remoteImg = gradioUploadFile(base, "/gradio_api", uploadJpg, "image/jpeg", token)
                    val data = JSONArray().apply {
                        put(promptClean)
                        put(DEFAULT_VIDEO_NEG_PROMPT)
                        put(JSONObject().put("path", remoteImg).put("meta", JSONObject().put("_type", "gradio.FileData")))
                        put(JSONObject.NULL)
                        put(hUi)
                        put(wUi)
                        put("image-to-video")
                        put(durationSec.coerceIn(2, 4))
                        put(9)
                        put(Random.nextInt(1, 999_999))
                        put(true)
                        put(1)
                        put(true)
                        if (hasSlowMoFlag) put(false)
                    }
                    val outMp4 = File(outDir, "ai_i2v_${System.currentTimeMillis()}.mp4")
                    gradioCallAndDownloadVideo(base, "/gradio_api", "image_to_video", data, outMp4, token)
                }
                res.getOrNull()?.takeIf { it.exists() && it.length() > 1024 }?.let { file ->
                    return@withContext AnimatedVideoResult(
                        ok = true,
                        videoPath = file.absolutePath,
                        providerUsed = label
                    )
                } ?: res.exceptionOrNull()?.let { errors += "$label: ${it.message}" }
            }
        } finally {
            runCatching { uploadJpg.delete() }
        }

        AnimatedVideoResult(
            ok = false,
            usedOfflineFallback = true,
            error = "AI वीडियो API व्यस्त/ऑफ़लाइन (${errors.joinToString(" | ").take(120)}) — ऑफ़लाइन Canvas/Python इंजन उपयोग होगा।"
        )
    }

    /**
     * Route animated clip or portrait + voiceover WAV/MP3 through free Hugging Face Wav2Lip Spaces.
     */
    suspend fun lipSyncMediaWithAudio(
        context: Context,
        mediaPath: String,
        isVideo: Boolean,
        audioPath: String,
        workDir: File? = null
    ): AnimatedVideoResult = withContext(Dispatchers.IO) {
        val mediaFile = File(mediaPath)
        val audioFile = File(audioPath)
        if (!mediaFile.exists() || !audioFile.exists()) {
            return@withContext AnimatedVideoResult(
                ok = false,
                usedOfflineFallback = true,
                error = "लिप-सिंक मीडिया या ऑडियो नहीं मिला; ऑफ़लाइन माउथ-सिंक उपयोग होगा।"
            )
        }
        val outDir = (workDir ?: File(context.filesDir, "modern_horror_hybrid")).apply { mkdirs() }
        val token = loadHfToken(context)

        val attempt = runCatching {
            val outMp4 = File(outDir, "ai_lipsync_${System.currentTimeMillis()}.mp4")
            if (isVideo) {
                val rv = gradioUploadFile(WAV2LIP_VIDEO_BASE, "/gradio_api", mediaFile, "video/mp4", token)
                val ra = gradioUploadFile(WAV2LIP_VIDEO_BASE, "/gradio_api", audioFile, "audio/wav", token)
                val data = JSONArray().apply {
                    put(JSONObject().put("path", rv).put("meta", JSONObject().put("_type", "gradio.FileData")))
                    put(JSONObject().put("path", ra).put("meta", JSONObject().put("_type", "gradio.FileData")))
                }
                gradioCallAndDownloadVideo(WAV2LIP_VIDEO_BASE, "/gradio_api", "generate_lip_sync_video", data, outMp4, token) to "LatentSync Video HF"
            } else {
                val ri = gradioUploadFile(WAV2LIP_IMAGE_BASE, "", mediaFile, "image/jpeg", token)
                val ra = gradioUploadFile(WAV2LIP_IMAGE_BASE, "", audioFile, "audio/wav", token)
                val data = JSONArray().apply {
                    put(JSONObject().put("path", ri).put("meta", JSONObject().put("_type", "gradio.FileData")))
                    put(JSONObject().put("path", ra).put("meta", JSONObject().put("_type", "gradio.FileData")))
                }
                gradioCallAndDownloadVideo(WAV2LIP_IMAGE_BASE, "/call/r", "run_infrence", data, outMp4, token, callPrefix = "") to "Wav2Lip Image HF"
            }
        }
        attempt.getOrNull()?.let { (file, provider) ->
            if (file.exists() && file.length() > 1024) {
                return@withContext AnimatedVideoResult(
                    ok = true,
                    videoPath = file.absolutePath,
                    providerUsed = provider
                )
            }
        }
        AnimatedVideoResult(
            ok = false,
            usedOfflineFallback = true,
            error = "Wav2Lip व्यस्त/चेहरा स्पष्ट नहीं (${attempt.exceptionOrNull()?.message?.take(90) ?: "fallback"}) — ऑफ़लाइन विज़ेम सक्रिय।"
        )
    }

    /**
     * One-tap orchestrator: I2V Full-Body Motion (LTX-Video) -> Voice Lip-Sync (Wav2Lip) with
     * zero-crash fallback preservation of whichever stage succeeded or local offline engine.
     */
    suspend fun generateFullBodyHorrorClip(
        context: Context,
        imagePath: String,
        motionPrompt: String,
        audioPath: String? = null,
        aspectRatio: String = "16:9",
        workDir: File? = null
    ): AnimatedVideoResult {
        val i2v = animateImageToVideo(
            context = context,
            imagePath = imagePath,
            motionPrompt = motionPrompt,
            aspectRatio = aspectRatio,
            durationSec = 3,
            workDir = workDir
        )
        val hasAudio = !audioPath.isNullOrBlank() && File(audioPath).exists()
        if (i2v.ok && !i2v.videoPath.isNullOrBlank()) {
            if (!hasAudio) return i2v
            val synced = lipSyncMediaWithAudio(
                context = context,
                mediaPath = i2v.videoPath,
                isVideo = true,
                audioPath = audioPath!!,
                workDir = workDir
            )
            return if (synced.ok) {
                synced.copy(providerUsed = "${i2v.providerUsed} + ${synced.providerUsed}")
            } else {
                // Keep full-body animated video even if Wav2Lip skipped face/quota
                i2v.copy(providerUsed = "${i2v.providerUsed} (लिप-सिंक ऑफ़लाइन बैकअप)")
            }
        }
        if (hasAudio) {
            val imgSynced = lipSyncMediaWithAudio(
                context = context,
                mediaPath = imagePath,
                isVideo = false,
                audioPath = audioPath!!,
                workDir = workDir
            )
            if (imgSynced.ok) return imgSynced
        }
        return i2v
    }

    private fun prepareScaledJpeg(src: File, dst: File, maxDim: Int) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, opts)
        var sample = 1
        while (max(opts.outWidth, opts.outHeight) / sample > maxDim * 2) {
            sample *= 2
        }
        val bmp = BitmapFactory.decodeFile(
            src.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: throw IllegalStateException("Bitmap decode failed")
        try {
            val scale = maxDim.toFloat() / max(1, max(bmp.width, bmp.height)).toFloat()
            val outBmp = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(
                    bmp,
                    max(64, (bmp.width * scale).toInt()),
                    max(64, (bmp.height * scale).toInt()),
                    true
                )
            } else bmp
            try {
                FileOutputStream(dst).use { fos -> outBmp.compress(Bitmap.CompressFormat.JPEG, 90, fos) }
            } finally {
                if (outBmp !== bmp) outBmp.recycle()
            }
        } finally {
            bmp.recycle()
        }
    }

    private fun gradioUploadFile(
        base: String,
        prefix: String,
        file: File,
        mimeType: String,
        hfToken: String?
    ): String {
        val req = Request.Builder()
            .url("$base$prefix/upload")
            .header("User-Agent", "CineCode-AI/2.0")
            .apply { if (!hfToken.isNullOrBlank()) header("Authorization", "Bearer $hfToken") }
            .post(
                MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("files", file.name, file.asRequestBody(mimeType.toMediaType()))
                    .build()
            )
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Upload HTTP ${resp.code}: ${raw.take(100)}")
            JSONArray(raw).getString(0)
        }
    }

    private fun gradioCallAndDownloadVideo(
        base: String,
        filePrefix: String,
        endpoint: String,
        dataArray: JSONArray,
        outFile: File,
        hfToken: String?,
        callPrefix: String = filePrefix
    ): File {
        val callBody = JSONObject().put("data", dataArray).toString()
        val callReq = Request.Builder()
            .url("$base$callPrefix/call/$endpoint")
            .header("User-Agent", "CineCode-AI/2.0")
            .apply { if (!hfToken.isNullOrBlank()) header("Authorization", "Bearer $hfToken") }
            .post(callBody.toRequestBody(JSON_MEDIA))
            .build()
        val eventId = httpClient.newCall(callReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Call HTTP ${resp.code}: ${raw.take(100)}")
            JSONObject(raw).getString("event_id")
        }

        val sseReq = Request.Builder()
            .url("$base$callPrefix/call/$endpoint/$eventId")
            .header("User-Agent", "CineCode-AI/2.0")
            .apply { if (!hfToken.isNullOrBlank()) header("Authorization", "Bearer $hfToken") }
            .get()
            .build()
        val sseText = httpClient.newCall(sseReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("SSE HTTP ${resp.code}")
            raw
        }

        var lastEvent = ""
        val candidates = linkedSetOf<String>()
        for (line in sseText.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("event:")) lastEvent = trimmed.removePrefix("event:").trim()
            if (trimmed.startsWith("data:")) {
                val payload = trimmed.removePrefix("data:").trim()
                if (payload.isBlank() || payload == "null") continue
                val arr = runCatching { JSONArray(payload) }.getOrNull() ?: continue
                val obj = arr.optJSONObject(0) ?: continue
                val vObj = obj.optJSONObject("video") ?: obj
                vObj.optString("url").takeIf { it.startsWith("http") }?.let { candidates += it }
                vObj.optString("path").takeIf { it.isNotBlank() }?.let { p ->
                    if (filePrefix.isNotBlank()) candidates += "$base$filePrefix/file=$p"
                    candidates += "$base/file=$p"
                    candidates += "$base/file=${p.trimStart('/')}"
                }
            }
        }
        if (lastEvent == "error" || candidates.isEmpty()) {
            throw IllegalStateException("Space $endpoint event=$lastEvent")
        }

        var lastDlErr: Exception? = null
        for (dlUrl in candidates) {
            try {
                val dlReq = Request.Builder()
                    .url(dlUrl)
                    .header("User-Agent", "CineCode-AI/2.0")
                    .apply { if (!hfToken.isNullOrBlank()) header("Authorization", "Bearer $hfToken") }
                    .get()
                    .build()
                httpClient.newCall(dlReq).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("Download HTTP ${resp.code}")
                    resp.body?.byteStream()?.use { inp ->
                        FileOutputStream(outFile).use { out -> inp.copyTo(out) }
                    } ?: throw IllegalStateException("Empty video stream")
                }
                if (outFile.exists() && outFile.length() >= 1024) return outFile
            } catch (ex: Exception) {
                lastDlErr = ex
            }
        }
        throw lastDlErr ?: IllegalStateException("Failed to download output media")
    }

    /**
     * Extract clean transparent-background character cutout PNG using already-bundled
     * Google Play Services ML Kit Subject Segmentation (4GB-RAM safe).
     */
    suspend fun extractCharacterCutoutPng(
        context: Context,
        srcImageFile: File,
        outPngFile: File
    ): File? = withContext(Dispatchers.IO) {
        val segmenter = SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder()
                .enableForegroundConfidenceMask()
                .build()
        )
        var srcBmp: Bitmap? = null
        var argbBmp: Bitmap? = null
        try {
            val client = ModuleInstall.getClient(context)
            val ready = withTimeoutOrNull(8_000L) {
                suspendCancellableCoroutine { cont ->
                    client.areModulesAvailable(segmenter)
                        .addOnSuccessListener { if (cont.isActive) cont.resume(it.areModulesAvailable()) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(false) }
                }
            } ?: false

            if (!ready) {
                val installed = withTimeoutOrNull(30_000L) {
                    suspendCancellableCoroutine { cont ->
                        client.installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build())
                            .addOnSuccessListener { if (cont.isActive) cont.resume(true) }
                            .addOnFailureListener { if (cont.isActive) cont.resume(false) }
                    }
                } ?: false
                if (!installed) return@withContext null
            }

            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(srcImageFile.absolutePath, opts)
            var sample = 1
            while (max(opts.outWidth / sample, opts.outHeight / sample) > 896) sample *= 2
            srcBmp = BitmapFactory.decodeFile(
                srcImageFile.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return@withContext null

            val w = srcBmp.width
            val h = srcBmp.height
            val res = suspendCancellableCoroutine { cont ->
                segmenter.process(InputImage.fromBitmap(srcBmp, 0))
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
            }
            val mask = res.foregroundConfidenceMask ?: return@withContext null
            mask.rewind()
            val pixels = IntArray(w * h)
            srcBmp.getPixels(pixels, 0, w, 0, 0, w, h)
            var fgCount = 0
            for (i in pixels.indices) {
                val conf = if (mask.hasRemaining()) mask.get() else 0f
                val alpha = if (conf >= 0.42f) {
                    fgCount++
                    min(255, ((conf - 0.35f) * (255f / 0.45f)).toInt()).coerceIn(0, 255)
                } else {
                    0
                }
                pixels[i] = (pixels[i] and 0x00FFFFFF) or (alpha shl 24)
            }
            // Skip unusable mask if foreground covers < 4% or > 96% (whole image background)
            val fgRatio = fgCount.toFloat() / max(1, pixels.size).toFloat()
            if (fgRatio < 0.04f || fgRatio > 0.96f) return@withContext null

            argbBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
            FileOutputStream(outPngFile).use { fos ->
                argbBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            outPngFile
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { segmenter.close() }
            runCatching { srcBmp?.recycle() }
            runCatching { argbBmp?.recycle() }
        }
    }

    // ---- AES-GCM Keystore Token Persistence for Optional Hugging Face Token ----
    fun saveHfToken(context: Context, token: String) {
        val trimmed = token.trim()
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (trimmed.isBlank()) {
            prefs.edit().remove(PREF_HF_TOKEN_ENC).apply()
            return
        }
        val enc = encryptString(trimmed)
        prefs.edit().putString(PREF_HF_TOKEN_ENC, enc).apply()
    }

    fun loadHfToken(context: Context): String? {
        val enc = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREF_HF_TOKEN_ENC, null)
            ?.trim()
            ?: return null
        if (enc.isBlank()) return null
        return decryptString(enc)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun getOrCreateAesKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            kg.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            kg.generateKey()
        }
    }.getOrNull()

    private fun encryptString(plain: String): String {
        val key = getOrCreateAesKey() ?: return "RAW:" + Base64.encodeToString(plain.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun decryptString(payload: String): String? = runCatching {
        if (payload.startsWith("RAW:")) {
            return String(Base64.decode(payload.removePrefix("RAW:"), Base64.NO_WRAP), StandardCharsets.UTF_8)
        }
        val parts = payload.split(":")
        if (parts.size != 2) return null
        val key = getOrCreateAesKey() ?: return null
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ct = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), StandardCharsets.UTF_8)
    }.getOrNull()
}
