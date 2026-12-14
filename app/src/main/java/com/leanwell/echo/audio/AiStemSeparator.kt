package com.leanwell.echo.audio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.echo_core.KaraokeRuntimeStatus
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * AI Stem Separation engine (`UVR-MDX-NET-Inst_HQ_3.onnx`) matching
 * `ECHO_ANDROID_PORT_SPEC.md` Section 5:
 * - On-demand ~70 MB ONNX model download (GitHub primary, Hugging Face fallback)
 * - ONNX Runtime Android with NNAPI attempt -> CPU/XNNPACK fallback + 90s idle unload
 * - Exact MDX-Net STFT/ISTFT (`N_FFT=7680`, `HOP=1024`, `DIM_F=3072`, `DIM_T=256`,
 *   `CHUNK_SAMPLES=261_120`, 25% overlap-add, `COMPENSATE=1.021`)
 * - Caches stereo 16-bit 44.1 kHz WAV stems in `cacheDir/echo-karaoke-stems/` (8 files / 1 GB cap)
 */
class AiStemSeparator(
    context: Context,
) {
    private val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
    private val stemsDir = File(context.cacheDir, "echo-karaoke-stems").apply { mkdirs() }
    val modelFile = File(modelsDir, MODEL_FILE_NAME)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    private val sepMutex = Mutex()

    private val _isModelDownloaded = MutableStateFlow(isValidModelPresent())
    val isModelDownloaded: StateFlow<Boolean> = _isModelDownloaded.asStateFlow()

    private val _status = MutableStateFlow<KaraokeRuntimeStatus>(
        if (isValidModelPresent()) KaraokeRuntimeStatus.Off else KaraokeRuntimeStatus.AiModelMissing,
    )
    val status: StateFlow<KaraokeRuntimeStatus> = _status.asStateFlow()

    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var activeBackendLabel: String = "CPU"
    private var idleUnloadJob: Job? = null
    private var downloadJob: Job? = null

    init {
        pruneStemCache()
    }

    fun getCachedStemFile(trackId: String): File? {
        val f = stemFileForTrack(trackId)
        return if (f.exists() && f.length() > 44L) {
            f.setLastModified(System.currentTimeMillis())
            f
        } else {
            null
        }
    }

    fun downloadModel() {
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            _status.value = KaraokeRuntimeStatus.AiDownloadingModel(0f)
            val part = File(modelsDir, "$MODEL_FILE_NAME.part")
            var ok = downloadFromUrl(PRIMARY_MODEL_URL, part)
            if (!ok) {
                ok = downloadFromUrl(FALLBACK_MODEL_URL, part)
            }
            if (ok && part.exists() && part.length() > MIN_MODEL_BYTES) {
                if (modelFile.exists()) modelFile.delete()
                part.renameTo(modelFile)
                _isModelDownloaded.value = true
                _status.value = KaraokeRuntimeStatus.Off
            } else {
                part.delete()
                _isModelDownloaded.value = isValidModelPresent()
                _status.value = KaraokeRuntimeStatus.Error("Failed to download MDX-Net ONNX model")
            }
        }
    }

    fun deleteModel() {
        downloadJob?.cancel()
        scope.launch {
            unloadSession()
            modelFile.delete()
            File(modelsDir, "$MODEL_FILE_NAME.part").delete()
            _isModelDownloaded.value = false
            _status.value = KaraokeRuntimeStatus.AiModelMissing
        }
    }

    fun clearStemCache() {
        stemsDir.listFiles()?.forEach { it.delete() }
    }

    fun unloadSession() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        runCatching { ortSession?.close() }
        ortSession = null
    }

    suspend fun separateTrack(
        trackId: String,
        inputAudioPath: String,
        usingPreviewDsp: Boolean = true,
    ): File? = withContext(Dispatchers.IO) {
        val existing = getCachedStemFile(trackId)
        if (existing != null) {
            _status.value = KaraokeRuntimeStatus.AiReady(trackId = trackId, backend = activeBackendLabel)
            return@withContext existing
        }
        if (!isValidModelPresent()) {
            _isModelDownloaded.value = false
            _status.value = KaraokeRuntimeStatus.AiModelMissing
            return@withContext null
        }

        sepMutex.withLock {
            val recheck = getCachedStemFile(trackId)
            if (recheck != null) {
                _status.value = KaraokeRuntimeStatus.AiReady(trackId = trackId, backend = activeBackendLabel)
                return@withLock recheck
            }

            try {
                val (session, backend) = ensureSession()
                _status.value = KaraokeRuntimeStatus.AiSeparating(
                    progress = 0.02f,
                    usingPreview = usingPreviewDsp,
                    backend = backend,
                )

                val stereo44k = decodeToStereo44k(inputAudioPath)
                    ?: run {
                        _status.value = KaraokeRuntimeStatus.Error("Failed to decode audio for AI separation")
                        return@withLock null
                    }
                val leftIn = stereo44k.first
                val rightIn = stereo44k.second
                val totalFrames = leftIn.size
                if (totalFrames <= 0) return@withLock null

                val leftOut = FloatArray(totalFrames)
                val rightOut = FloatArray(totalFrames)
                val weightSum = FloatArray(totalFrames)

                val starts = buildChunkStarts(totalFrames)
                val env = ortEnv ?: OrtEnvironment.getEnvironment()
                val inputName = session.inputNames.first()
                val tensorSize = 1 * 4 * DIM_F * DIM_T
                val inputTensorData = FloatArray(tensorSize)
                val chunkL = FloatArray(PADDED_CHUNK_SAMPLES)
                val chunkR = FloatArray(PADDED_CHUNK_SAMPLES)
                val outL = FloatArray(PADDED_CHUNK_SAMPLES)
                val outR = FloatArray(PADDED_CHUNK_SAMPLES)

                val fft = MdxStftProcessor()

                for ((chunkIdx, start) in starts.withIndex()) {
                    chunkL.fill(0f)
                    chunkR.fill(0f)
                    for (i in 0 until PADDED_CHUNK_SAMPLES) {
                        val srcIdx = start - PAD + i
                        if (srcIdx in 0 until totalFrames) {
                            chunkL[i] = leftIn[srcIdx]
                            chunkR[i] = rightIn[srcIdx]
                        }
                    }

                    fft.stftToTensor(chunkL, chunkR, inputTensorData)

                    val inTensor = OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(inputTensorData),
                        longArrayOf(1L, 4L, DIM_F.toLong(), DIM_T.toLong()),
                    )
                    try {
                        session.run(Collections.singletonMap(inputName, inTensor)).use { results ->
                            val outTensor = results[0] as? OnnxTensor
                                ?: throw IllegalStateException("Unexpected ONNX output tensor type")
                            val outBuf = outTensor.floatBuffer
                            val flatOut = FloatArray(tensorSize)
                            outBuf.get(flatOut)
                            fft.tensorToIstft(flatOut, outL, outR)
                        }
                    } finally {
                        inTensor.close()
                    }

                    val validEnd = (start + CHUNK_SAMPLES).coerceAtMost(totalFrames)
                    val chunkValidLen = validEnd - start
                    for (i in 0 until chunkValidLen) {
                        var w = 1f
                        if (chunkIdx > 0 && i < OVERLAP_SAMPLES) {
                            w = (i + 1).toFloat() / OVERLAP_SAMPLES.toFloat()
                        }
                        if (chunkIdx < starts.lastIndex && i >= chunkValidLen - OVERLAP_SAMPLES) {
                            val tailW = (chunkValidLen - i).toFloat() / OVERLAP_SAMPLES.toFloat()
                            w = minOf(w, tailW)
                        }
                        val dst = start + i
                        val sampleIdx = PAD + i
                        leftOut[dst] += outL[sampleIdx] * w
                        rightOut[dst] += outR[sampleIdx] * w
                        weightSum[dst] += w
                    }

                    val prog = ((chunkIdx + 1).toFloat() / starts.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 0.98f)
                    _status.value = KaraokeRuntimeStatus.AiSeparating(
                        progress = prog,
                        usingPreview = usingPreviewDsp,
                        backend = backend,
                    )
                }

                for (i in 0 until totalFrames) {
                    val norm = weightSum[i].coerceAtLeast(1e-6f)
                    leftOut[i] = (leftOut[i] / norm).coerceIn(-1f, 1f)
                    rightOut[i] = (rightOut[i] / norm).coerceIn(-1f, 1f)
                }

                val targetWav = stemFileForTrack(trackId)
                val partWav = File(stemsDir, "${targetWav.name}.part")
                writeWav16Stereo(partWav, TARGET_SR, leftOut, rightOut)
                if (targetWav.exists()) targetWav.delete()
                partWav.renameTo(targetWav)
                pruneStemCache()
                scheduleIdleUnload()

                _status.value = KaraokeRuntimeStatus.AiReady(trackId = trackId, backend = backend)
                return@withLock targetWav
            } catch (t: Throwable) {
                _status.value = KaraokeRuntimeStatus.Error(t.message ?: "AI stem separation failed")
                return@withLock null
            }
        }
    }

    private suspend fun ensureSession(): Pair<OrtSession, String> = sessionMutex.withLock {
        val existing = ortSession
        if (existing != null) {
            scheduleIdleUnload()
            return@withLock existing to activeBackendLabel
        }
        val env = ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }
        var backend = "CPU"
        val session = try {
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(4)
                addNnapi()
            }
            backend = "NNAPI"
            env.createSession(modelFile.absolutePath, opts)
        } catch (_: Throwable) {
            backend = "CPU"
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(4)
            }
            env.createSession(modelFile.absolutePath, opts)
        }
        ortSession = session
        activeBackendLabel = backend
        scheduleIdleUnload()
        session to backend
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(IDLE_UNLOAD_MS)
            sessionMutex.withLock {
                runCatching { ortSession?.close() }
                ortSession = null
            }
        }
    }

    private fun isValidModelPresent(): Boolean =
        modelFile.exists() && modelFile.length() > MIN_MODEL_BYTES

    private fun stemFileForTrack(trackId: String): File {
        val safe = trackId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(stemsDir, "$safe.wav")
    }

    private fun pruneStemCache() {
        val files = stemsDir.listFiles() ?: return
        files.filter { it.name.endsWith(".part") }.forEach { it.delete() }
        val active = files.filter { it.isFile && it.name.endsWith(".wav") }
            .sortedBy { it.lastModified() }
            .toMutableList()
        var total = active.sumOf { it.length() }
        while ((active.size > MAX_STEM_FILES || total > MAX_STEM_BYTES) && active.isNotEmpty()) {
            val oldest = active.removeAt(0)
            total -= oldest.length()
            oldest.delete()
        }
    }

    private fun downloadFromUrl(urlStr: String, partFile: File): Boolean {
        val conn = (URL(urlStr).openConnection() as? HttpURLConnection) ?: return false
        return try {
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (conn.responseCode !in 200..299) return false
            val totalLen = conn.contentLengthLong
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        downloaded += read
                        if (totalLen > 0L) {
                            _status.value = KaraokeRuntimeStatus.AiDownloadingModel(
                                (downloaded.toFloat() / totalLen.toFloat()).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
            downloaded > MIN_MODEL_BYTES
        } catch (_: Throwable) {
            false
        } finally {
            conn.disconnect()
        }
    }

    private fun buildChunkStarts(totalFrames: Int): List<Int> {
        if (totalFrames <= CHUNK_SAMPLES) return listOf(0)
        val starts = ArrayList<Int>()
        var s = 0
        while (s < totalFrames) {
            starts += s
            if (s + CHUNK_SAMPLES >= totalFrames) break
            s += OVERLAP_STEP
        }
        return starts
    }

    private fun decodeToStereo44k(audioPath: String): Pair<FloatArray, FloatArray>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(audioPath)
            var audioTrackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    format = f
                    break
                }
            }
            if (audioTrackIdx < 0 || format == null) return null
            extractor.selectTrack(audioTrackIdx)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val leftList = ArrayList<Float>(sampleRate * 30)
            val rightList = ArrayList<Float>(sampleRate * 30)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx) ?: continue
                        val read = extractor.readSampleData(buf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val nShorts = shortBuf.remaining()
                            val frames = nShorts / channels.coerceAtLeast(1)
                            for (f in 0 until frames) {
                                val l = shortBuf.get() / 32768f
                                val r = if (channels >= 2) shortBuf.get() / 32768f else l
                                for (c in 2 until channels) shortBuf.get()
                                leftList.add(l)
                                rightList.add(r)
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawL = leftList.toFloatArray()
            val rawR = rightList.toFloatArray()
            return if (sampleRate == TARGET_SR) {
                rawL to rawR
            } else {
                resampleLinear(rawL, sampleRate, TARGET_SR) to resampleLinear(rawR, sampleRate, TARGET_SR)
            }
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resampleLinear(input: FloatArray, srcSr: Int, dstSr: Int): FloatArray {
        if (input.isEmpty() || srcSr <= 0 || srcSr == dstSr) return input
        val outLen = ((input.size.toLong() * dstSr.toLong()) / srcSr.toLong()).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        val ratio = srcSr.toDouble() / dstSr.toDouble()
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = floor(srcPos).toInt().coerceIn(0, input.lastIndex)
            val idx1 = (idx0 + 1).coerceAtMost(input.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            out[i] = input[idx0] + (input[idx1] - input[idx0]) * frac
        }
        return out
    }

    private fun writeWav16Stereo(outFile: File, sampleRate: Int, left: FloatArray, right: FloatArray) {
        val frames = minOf(left.size, right.size)
        val dataBytes = frames * 4
        BufferedOutputStream(FileOutputStream(outFile), 65_536).use { bos ->
            val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + dataBytes)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16) // PCM fmt chunk size
                putShort(1) // PCM format
                putShort(2) // Stereo
                putInt(sampleRate)
                putInt(sampleRate * 4)
                putShort(4) // Block align
                putShort(16) // Bits per sample
                put("data".toByteArray())
                putInt(dataBytes)
            }
            bos.write(hdr.array())
            val buf = ByteBuffer.allocate(16_384).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until frames) {
                if (buf.remaining() < 4) {
                    bos.write(buf.array(), 0, buf.position())
                    buf.clear()
                }
                val l = (left[i].coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                val r = (right[i].coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                buf.putShort(l)
                buf.putShort(r)
            }
            if (buf.position() > 0) {
                bos.write(buf.array(), 0, buf.position())
            }
        }
    }

    companion object {
        const val MODEL_FILE_NAME = "UVR-MDX-NET-Inst_HQ_3.onnx"
        private const val PRIMARY_MODEL_URL =
            "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/UVR-MDX-NET-Inst_HQ_3.onnx"
        private const val FALLBACK_MODEL_URL =
            "https://huggingface.co/seanghay/uvr_models/resolve/main/UVR-MDX-NET-Inst_HQ_3.onnx"

        private const val TARGET_SR = 44_100
        private const val N_FFT = 7680
        private const val HOP_LENGTH = 1024
        private const val DIM_F = 3072
        private const val DIM_T = 256
        private const val PAD = N_FFT / 2 // 3840
        private const val CHUNK_SAMPLES = HOP_LENGTH * (DIM_T - 1) // 261_120
        private const val PADDED_CHUNK_SAMPLES = CHUNK_SAMPLES + 2 * PAD // 268_800
        private const val OVERLAP_STEP = (CHUNK_SAMPLES * 3) / 4 // 195_840
        private const val OVERLAP_SAMPLES = CHUNK_SAMPLES - OVERLAP_STEP // 65_280
        private const val COMPENSATE = 1.021f

        private const val MIN_MODEL_BYTES = 10L * 1024L * 1024L
        private const val IDLE_UNLOAD_MS = 90_000L
        private const val MAX_STEM_FILES = 8
        private const val MAX_STEM_BYTES = 1024L * 1024L * 1024L
    }
}

/**
 * Exact O(N log N) mixed-radix FFT/IFFT for `N_FFT = 7680 = 15 * 512` (no JNI needed).
 */
internal class MdxStftProcessor {
    private val nFft = 7680
    private val n15 = 15
    private val n512 = 512
    private val halfDim = 3072
    private val dimT = 256
    private val hop = 1024
    private val compensate = 1.021f

    private val hann = FloatArray(nFft) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n / nFft))).toFloat()
    }

    private val subRe = FloatArray(n512)
    private val subIm = FloatArray(n512)
    private val fullRe = FloatArray(nFft)
    private val fullIm = FloatArray(nFft)
    private val colRe = FloatArray(n15)
    private val colIm = FloatArray(n15)
    private val stageRe = FloatArray(nFft)
    private val stageIm = FloatArray(nFft)
    private val winSum = FloatArray(nFft + (dimT - 1) * hop)

    // Precomputed twiddle tables
    private val dft15Cos = Array(n15) { k -> DoubleArray(n15) { m -> cos(2.0 * PI * k * m / n15) } }
    private val dft15Sin = Array(n15) { k -> DoubleArray(n15) { m -> sin(2.0 * PI * k * m / n15) } }
    private val fullTwCos = FloatArray(nFft) { i -> cos(2.0 * PI * i / nFft).toFloat() }
    private val fullTwSin = FloatArray(nFft) { i -> sin(2.0 * PI * i / nFft).toFloat() }

    private val bitRev512 = IntArray(n512) { i ->
        var x = i
        var r = 0
        for (b in 0 until 9) {
            r = (r shl 1) or (x and 1)
            x = x ushr 1
        }
        r
    }

    fun stftToTensor(chunkL: FloatArray, chunkR: FloatArray, tensorOut: FloatArray) {
        val ftStride = halfDim * dimT
        for (t in 0 until dimT) {
            val offset = t * hop
            // Left channel -> channels 0 (re) and 1 (im)
            forwardReal7680(chunkL, offset)
            for (f in 0 until halfDim) {
                val idx = f * dimT + t
                tensorOut[idx] = fullRe[f]
                tensorOut[ftStride + idx] = fullIm[f]
            }
            // Right channel -> channels 2 (re) and 3 (im)
            forwardReal7680(chunkR, offset)
            for (f in 0 until halfDim) {
                val idx = f * dimT + t
                tensorOut[2 * ftStride + idx] = fullRe[f]
                tensorOut[3 * ftStride + idx] = fullIm[f]
            }
        }
    }

    fun tensorToIstft(tensorIn: FloatArray, outL: FloatArray, outR: FloatArray) {
        outL.fill(0f)
        outR.fill(0f)
        winSum.fill(0f)
        val ftStride = halfDim * dimT

        for (t in 0 until dimT) {
            val offset = t * hop
            // Left IFFT
            fullRe.fill(0f)
            fullIm.fill(0f)
            for (f in 0 until halfDim) {
                val idx = f * dimT + t
                val re = tensorIn[idx]
                val im = tensorIn[ftStride + idx]
                fullRe[f] = re
                fullIm[f] = im
                if (f > 0) {
                    val sym = nFft - f
                    fullRe[sym] = re
                    fullIm[sym] = -im
                }
            }
            inverse7680()
            for (n in 0 until nFft) {
                val pos = offset + n
                if (pos < outL.size) {
                    val w = hann[n]
                    outL[pos] += fullRe[n] * w * compensate
                    winSum[pos] += w * w
                }
            }

            // Right IFFT
            fullRe.fill(0f)
            fullIm.fill(0f)
            for (f in 0 until halfDim) {
                val idx = f * dimT + t
                val re = tensorIn[2 * ftStride + idx]
                val im = tensorIn[3 * ftStride + idx]
                fullRe[f] = re
                fullIm[f] = im
                if (f > 0) {
                    val sym = nFft - f
                    fullRe[sym] = re
                    fullIm[sym] = -im
                }
            }
            inverse7680()
            for (n in 0 until nFft) {
                val pos = offset + n
                if (pos < outR.size) {
                    outR[pos] += fullRe[n] * hann[n] * compensate
                }
            }
        }

        val limit = minOf(outL.size, winSum.size)
        for (i in 0 until limit) {
            val w = winSum[i]
            if (w > 1e-8f) {
                outL[i] /= w
                outR[i] /= w
            }
        }
    }

    private fun forwardReal7680(input: FloatArray, offset: Int) {
        // Cooley-Tukey decimation in time: index n = n1 + 15*n2 (n1 in 0..14, n2 in 0..511)
        for (n1 in 0 until n15) {
            for (n2 in 0 until n512) {
                val idx = n1 + n15 * n2
                val sample = if (offset + idx < input.size) input[offset + idx] else 0f
                subRe[n2] = sample * hann[idx]
                subIm[n2] = 0f
            }
            fft512(invert = false)
            for (k2 in 0 until n512) {
                stageRe[n1 * n512 + k2] = subRe[k2]
                stageIm[n1 * n512 + k2] = subIm[k2]
            }
        }
        // Combine along n1 -> k = k2 + 512*k1
        for (k2 in 0 until n512) {
            for (n1 in 0 until n15) {
                val twIdx = (n1 * k2) % nFft
                val c = fullTwCos[twIdx]
                val s = -fullTwSin[twIdx] // e^(-i 2pi n1 k2 / 7680)
                val re = stageRe[n1 * n512 + k2]
                val im = stageIm[n1 * n512 + k2]
                colRe[n1] = re * c - im * s
                colIm[n1] = re * s + im * c
            }
            for (k1 in 0 until n15) {
                var sumRe = 0.0
                var sumIm = 0.0
                val cRow = dft15Cos[k1]
                val sRow = dft15Sin[k1]
                for (n1 in 0 until n15) {
                    val c = cRow[n1]
                    val s = -sRow[n1]
                    sumRe += colRe[n1] * c - colIm[n1] * s
                    sumIm += colRe[n1] * s + colIm[n1] * c
                }
                val k = k2 + n512 * k1
                fullRe[k] = sumRe.toFloat()
                fullIm[k] = sumIm.toFloat()
            }
        }
    }

    private fun inverse7680() {
        for (n1 in 0 until n15) {
            for (n2 in 0 until n512) {
                val idx = n1 + n15 * n2
                subRe[n2] = fullRe[idx]
                subIm[n2] = fullIm[idx]
            }
            fft512(invert = true)
            for (k2 in 0 until n512) {
                stageRe[n1 * n512 + k2] = subRe[k2]
                stageIm[n1 * n512 + k2] = subIm[k2]
            }
        }
        val invScale = 1f / nFft.toFloat()
        for (k2 in 0 until n512) {
            for (n1 in 0 until n15) {
                val twIdx = (n1 * k2) % nFft
                val c = fullTwCos[twIdx]
                val s = fullTwSin[twIdx] // e^(+i 2pi n1 k2 / 7680)
                val re = stageRe[n1 * n512 + k2]
                val im = stageIm[n1 * n512 + k2]
                colRe[n1] = re * c - im * s
                colIm[n1] = re * s + im * c
            }
            for (k1 in 0 until n15) {
                var sumRe = 0.0
                var sumIm = 0.0
                val cRow = dft15Cos[k1]
                val sRow = dft15Sin[k1]
                for (n1 in 0 until n15) {
                    val c = cRow[n1]
                    val s = sRow[n1]
                    sumRe += colRe[n1] * c - colIm[n1] * s
                    sumIm += colRe[n1] * s + colIm[n1] * c
                }
                val k = k2 + n512 * k1
                fullRe[k] = (sumRe * invScale).toFloat()
                fullIm[k] = (sumIm * invScale).toFloat()
            }
        }
    }

    private fun fft512(invert: Boolean) {
        for (i in 0 until n512) {
            val j = bitRev512[i]
            if (i < j) {
                val tr = subRe[i]
                val ti = subIm[i]
                subRe[i] = subRe[j]
                subIm[i] = subIm[j]
                subRe[j] = tr
                subIm[j] = ti
            }
        }
        var len = 2
        while (len <= n512) {
            val ang = 2.0 * PI / len * if (invert) 1.0 else -1.0
            val wlenRe = cos(ang).toFloat()
            val wlenIm = sin(ang).toFloat()
            val half = len ushr 1
            var i = 0
            while (i < n512) {
                var wRe = 1f
                var wIm = 0f
                for (j in 0 until half) {
                    val uRe = subRe[i + j]
                    val uIm = subIm[i + j]
                    val vx = subRe[i + j + half]
                    val vy = subIm[i + j + half]
                    val vRe = vx * wRe - vy * wIm
                    val vIm = vx * wIm + vy * wRe
                    subRe[i + j] = uRe + vRe
                    subIm[i + j] = uIm + vIm
                    subRe[i + j + half] = uRe - vRe
                    subIm[i + j + half] = uIm - vIm
                    val nextWRe = wRe * wlenRe - wIm * wlenIm
                    wIm = wRe * wlenIm + wIm * wlenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
