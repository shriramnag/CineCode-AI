package ai.antigem.myraa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * On-device AI Depth Matte Generator ("आगे-पीछे" Text-Behind-Subject) using
 * 100% Free Google Play Services ML Kit Subject Segmentation (`16.0.0-beta1`).
 *
 * Streams frames sequentially using a single recycled [Bitmap] (< 4 MB RAM) so 4GB RAM devices
 * never OOM, producing a temporally smoothed grayscale alpha matte video (`mask.mp4`) for
 * FFmpeg `alphamerge` + `overlay`.
 */
object MyraaSubjectMatteGenerator {

    data class MatteProgress(
        val active: Boolean = false,
        val frameIndex: Int = 0,
        val totalFrames: Int = 0,
        val message: String = ""
    )

    data class MatteResult(
        val ok: Boolean,
        val maskVideoPath: String? = null,
        val processedFrames: Int = 0,
        val fallbackReason: String? = null
    )

    private val _progress = MutableStateFlow(MatteProgress())
    val progress: StateFlow<MatteProgress> = _progress.asStateFlow()

    suspend fun generateSubjectMatteVideo(
        context: Context,
        preparedVideoPath: String,
        workDir: File,
        outWidth: Int,
        outHeight: Int,
        fps: Double,
        runShell: suspend (String, String?) -> Pair<Int, String>
    ): MatteResult = withContext(Dispatchers.IO) {
        val framesDir = File(workDir, "seg_frames").apply {
            deleteRecursively()
            mkdirs()
        }
        val rawMaskFile = File(workDir, "mask.raw")
        val maskMp4 = File(workDir, "mask.mp4")
        rawMaskFile.delete()
        maskMp4.delete()

        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)

        var reusableBitmap: Bitmap? = null
        try {
            _progress.value = MatteProgress(active = true, message = "AI सब्जेक्ट सेगमेंटेशन मॉडल जाँच रहे हैं…")
            val moduleReady = ensureSubjectModuleAvailable(context, segmenter)
            if (!moduleReady) {
                return@withContext MatteResult(
                    ok = false,
                    fallbackReason = "Google Play Services Subject Segmentation मॉडल अभी उपलब्ध नहीं है (पहली बार इंटरनेट आवश्यक हो सकता है)।"
                )
            }

            // 1. Extract lightweight 480px-max proxy frames cleanly at exact prepared FPS
            val extractScale = if (outHeight >= outWidth) "scale=480:-2" else "scale=-2:480"
            val extractCmd = "ffmpeg -y -hide_banner -loglevel error -i ${q(preparedVideoPath)} -vf \"$extractScale\" -q:v 4 ${q("${framesDir.absolutePath}/f_%06d.jpg")}"
            _progress.value = MatteProgress(active = true, message = "फ़्रेम निकाले जा रहे हैं…")
            val (extCode, extOut) = runShell(extractCmd, workDir.absolutePath)
            if (extCode != 0) {
                return@withContext MatteResult(
                    ok = false,
                    fallbackReason = "फ़्रेम निकालने में त्रुटि: ${extOut.take(180)}"
                )
            }

            val frameFiles = framesDir.listFiles { f -> f.isFile && f.name.endsWith(".jpg") }
                ?.sortedBy { it.name }
                .orEmpty()
            if (frameFiles.isEmpty()) {
                return@withContext MatteResult(ok = false, fallbackReason = "कोई वीडियो फ़्रेम नहीं मिला।")
            }

            var segW = 0
            var segH = 0
            var prevAlpha: FloatArray? = null
            var rowBytes: ByteArray? = null
            val total = frameFiles.size

            BufferedOutputStream(FileOutputStream(rawMaskFile), 65536).use { outStream ->
                for ((idx, frameFile) in frameFiles.withIndex()) {
                    val bmp = decodeReusableBitmap(frameFile, reusableBitmap) ?: continue
                    reusableBitmap = bmp

                    if (segW == 0) {
                        segW = bmp.width
                        segH = bmp.height
                        prevAlpha = FloatArray(segW * segH)
                        rowBytes = ByteArray(segW * segH)
                    }

                    val inputImage = InputImage.fromBitmap(bmp, 0)
                    val result = runCatching {
                        suspendCancellableCoroutine { cont ->
                            segmenter.process(inputImage)
                                .addOnSuccessListener { res ->
                                    if (cont.isActive) cont.resume(res)
                                }
                                .addOnFailureListener { err ->
                                    if (cont.isActive) cont.resumeWithException(err)
                                }
                        }
                    }.getOrElse { err ->
                        return@withContext MatteResult(
                            ok = false,
                            fallbackReason = "AI कटआउट त्रुटि: ${err.message ?: "Segmentation failed"}"
                        )
                    }

                    val confBuf = result.foregroundConfidenceMask
                    val bufArr = rowBytes!!
                    val prev = prevAlpha!!
                    val n = segW * segH

                    if (confBuf != null) {
                        confBuf.rewind()
                        val count = minOf(n, confBuf.remaining())
                        for (p in 0 until count) {
                            val c = confBuf.get()
                            // Smooth soft ramp around [0.28..0.72] to keep curly hair / hand edges anti-aliased
                            val feathered = ((c - 0.28f) / 0.44f).coerceIn(0f, 1f)
                            val smoothed = if (idx == 0) feathered else (0.72f * feathered + 0.28f * prev[p])
                            prev[p] = smoothed
                            bufArr[p] = (smoothed * 255f).roundToInt().coerceIn(0, 255).toByte()
                        }
                    } else {
                        bufArr.fill(0)
                    }

                    outStream.write(bufArr, 0, n)

                    if (idx == 0 || idx == total - 1 || idx % 10 == 0) {
                        val msg = "AI बैकग्राउंड कटआउट: ${idx + 1}/$total फ़्रेम"
                        _progress.value = MatteProgress(
                            active = true,
                            frameIndex = idx + 1,
                            totalFrames = total,
                            message = msg
                        )
                        if (idx == 0 || idx == total - 1 || idx % 25 == 0) {
                            val liveThumb = File(workDir, "live_matte_thumb.jpg")
                            runCatching { frameFile.copyTo(liveThumb, overwrite = true) }
                            val ratio = 0.45f + 0.35f * ((idx + 1).toFloat() / total.coerceAtLeast(1))
                            MyraaVisualTimelineTracker.pushStep(
                                progress = ratio,
                                currentActionLabel = msg,
                                iconTag = "MATTE",
                                logMessage = msg,
                                thumbPath = liveThumb.absolutePath
                            )
                        }
                    }
                }
                outStream.flush()
            }

            if (segW <= 0 || segH <= 0 || !rawMaskFile.exists() || rawMaskFile.length() == 0L) {
                return@withContext MatteResult(ok = false, fallbackReason = "अल्फा मास्क तैयार नहीं हो पाया।")
            }

            // 2. Encode raw grayscale mask directly into smooth scaled H.264 matte MP4
            val fpsStr = String.format(Locale.US, "%.3f", fps.coerceIn(10.0, 60.0))
            val encodeMaskCmd = "ffmpeg -y -hide_banner -loglevel error " +
                "-f rawvideo -pix_fmt gray -s ${segW}x${segH} -r $fpsStr -i ${q(rawMaskFile.absolutePath)} " +
                "-vf \"gblur=sigma=0.9,scale=${outWidth}:${outHeight}:flags=bilinear:in_range=full:out_range=full,format=yuvj420p\" " +
                "-color_range pc -c:v libx264 -preset ultrafast -crf 14 -an ${q(maskMp4.absolutePath)}"

            _progress.value = MatteProgress(active = true, frameIndex = total, totalFrames = total, message = "अल्फा मास्क वीडियो बन रहा है…")
            val (encCode, encOut) = runShell(encodeMaskCmd, workDir.absolutePath)
            if (encCode != 0 || !maskMp4.exists() || maskMp4.length() == 0L) {
                return@withContext MatteResult(
                    ok = false,
                    fallbackReason = "मास्क एन्कोड विफल: ${encOut.take(180)}"
                )
            }

            _progress.value = MatteProgress(active = false, frameIndex = total, totalFrames = total, message = "कटआउट मास्क तैयार")
            MatteResult(
                ok = true,
                maskVideoPath = maskMp4.absolutePath,
                processedFrames = total
            )
        } catch (t: Throwable) {
            MatteResult(ok = false, fallbackReason = t.message ?: "Subject segmentation failed")
        } finally {
            runCatching { segmenter.close() }
            runCatching { reusableBitmap?.recycle() }
            runCatching { framesDir.deleteRecursively() }
            runCatching { rawMaskFile.delete() }
            _progress.value = _progress.value.copy(active = false)
        }
    }

    private suspend fun ensureSubjectModuleAvailable(
        context: Context,
        segmenter: com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
    ): Boolean {
        val client = ModuleInstall.getClient(context)
        val already = withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine { cont ->
                client.areModulesAvailable(segmenter)
                    .addOnSuccessListener { resp ->
                        if (cont.isActive) cont.resume(resp.areModulesAvailable())
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(false)
                    }
            }
        } ?: false
        if (already) return true

        _progress.value = MatteProgress(active = true, message = "ML Kit कटआउट मॉडल डाउनलोड हो रहा है (~3-5 MB)…")
        val installed = withTimeoutOrNull(40_000L) {
            suspendCancellableCoroutine { cont ->
                val req = ModuleInstallRequest.newBuilder()
                    .addApi(segmenter)
                    .build()
                client.installModules(req)
                    .addOnSuccessListener {
                        if (cont.isActive) cont.resume(true)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(false)
                    }
            }
        } ?: false
        if (!installed) return false

        // Confirm module now reports available
        return withTimeoutOrNull(8_000L) {
            suspendCancellableCoroutine { cont ->
                client.areModulesAvailable(segmenter)
                    .addOnSuccessListener { resp ->
                        if (cont.isActive) cont.resume(resp.areModulesAvailable())
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(false)
                    }
            }
        } ?: false
    }

    private fun decodeReusableBitmap(file: File, reusable: Bitmap?): Bitmap? {
        if (reusable != null && !reusable.isRecycled) {
            val recycledAttempt = runCatching {
                val opts = BitmapFactory.Options().apply {
                    inMutable = true
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inBitmap = reusable
                }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }.getOrNull()
            if (recycledAttempt != null) return recycledAttempt
        }
        val opts = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
    }

    private fun q(arg: String): String = "'" + arg.replace("'", "'\\''") + "'"
}
